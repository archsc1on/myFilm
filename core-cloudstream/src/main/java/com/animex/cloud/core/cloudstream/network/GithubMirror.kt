package com.animex.cloud.core.cloudstream.network

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Locale

/**
 * Rewrites GitHub-hosted repository URLs through a user-configurable mirror or CDN.
 * Supported mirror values (https only, empty means direct):
 *  - prefix proxy:   https://ghproxy.net          -> https://ghproxy.net/https://raw.githubusercontent.com/...
 *  - jsDelivr:       https://cdn.jsdelivr.net     -> https://cdn.jsdelivr.net/gh/<owner>/<repo>@<ref>/<path>
 *  - raw host swap:  https://raw.gitmirror.com    -> https://raw.gitmirror.com/<owner>/<repo>/<ref>/<path>
 */
object GithubMirror {
    private val JSDELIVR_HOSTS = setOf(
        "cdn.jsdelivr.net",
        "gcore.jsdelivr.net",
        "fastly.jsdelivr.net",
        "testingcf.jsdelivr.net",
    )
    private val RAW_HOSTS = setOf("raw.githubusercontent.com", "raw.github.com")
    private const val GITHUB_HOST = "github.com"
    private const val CODELOAD_HOST = "codeload.github.com"
    private const val GITHUBUSERCONTENT_SUFFIX = ".githubusercontent.com"

    fun parseMirror(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        if (trimmed.equals("direct", ignoreCase = true)) return ""
        val parsed = trimmed.toHttpUrlOrNull() ?: return null
        if (!parsed.isHttps || parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return null
        return parsed.toString().trimEnd('/')
    }

    fun rewrite(url: HttpUrl, mirrorRaw: String): HttpUrl {
        val mirror = parseMirror(mirrorRaw)?.takeIf { it.isNotEmpty() }?.toHttpUrlOrNull() ?: return url
        val host = url.host.lowercase(Locale.ROOT)
        val mirrorHost = mirror.host.lowercase(Locale.ROOT)
        if (host in JSDELIVR_HOSTS || mirrorHost == host) return url
        val isJsdelivr = mirrorHost in JSDELIVR_HOSTS
        val isRawHostSwap = mirror.encodedPath == "/" && mirrorHost.startsWith("raw.")
        return when {
            host in RAW_HOSTS && isJsdelivr -> rewriteJsdelivr(url, mirror) ?: url
            host in RAW_HOSTS && isRawHostSwap -> url.newBuilder()
                .scheme("https")
                .host(mirror.host)
                .port(mirror.port)
                .build()
            host in RAW_HOSTS || host == GITHUB_HOST || host == CODELOAD_HOST ||
                host.endsWith(GITHUBUSERCONTENT_SUFFIX) -> {
                // CDN and host-swap mirrors cannot serve release assets or redirected downloads.
                if (isJsdelivr || isRawHostSwap) url else prefixProxy(url, mirror)
            }
            else -> url
        }
    }

    private fun prefixProxy(url: HttpUrl, mirror: HttpUrl): HttpUrl {
        val candidate = mirror.toString().trimEnd('/') + "/" + url.toString()
        return candidate.toHttpUrlOrNull() ?: url
    }

    private fun rewriteJsdelivr(url: HttpUrl, mirror: HttpUrl): HttpUrl? {
        val segments = url.encodedPathSegments.filter { it.isNotEmpty() }
        if (segments.size < 4) return null
        val owner = segments[0]
        val repo = segments[1]
        val rest = segments.drop(2)
        val ref: String
        val pathParts: List<String>
        when {
            rest.size >= 4 && rest[0] == "refs" && (rest[1] == "heads" || rest[1] == "tags") -> {
                ref = rest[2]
                pathParts = rest.drop(3)
            }
            else -> {
                ref = rest[0]
                pathParts = rest.drop(1)
            }
        }
        if (ref.isEmpty() || pathParts.isEmpty()) return null
        // jsDelivr addresses a ref as one path segment, so branch names containing '/' cannot be mapped.
        if (ref.contains('/')) return null
        return mirror.newBuilder()
            .encodedPath("/")
            .addEncodedPathSegment("gh")
            .addEncodedPathSegment(owner)
            .addEncodedPathSegment("$repo@$ref")
            .apply { pathParts.forEach { addEncodedPathSegment(it) } }
            .build()
    }
}
