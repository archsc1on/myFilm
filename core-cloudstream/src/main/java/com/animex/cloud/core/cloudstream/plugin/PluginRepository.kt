package com.animex.cloud.core.cloudstream.plugin

import com.animex.cloud.core.cloudstream.network.GithubMirror
import com.animex.cloud.core.cloudstream.network.SecureHttpClient
import com.animex.cloud.core.cloudstream.network.UrlValidator
import com.animex.cloud.core.cloudstream.util.runSuspendCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import javax.net.ssl.SSLException

data class PluginInfo(
    val name: String,
    val internalName: String?,
    val description: String?,
    val version: Int,
    val authors: List<String>,
    val language: String?,
    val tvTypes: List<String>,
    val iconUrl: String?,
    val downloadUrl: String,
    val repositoryUrl: String?,
    val fileHash: String?,
    val apiVersion: Int?,
    val status: Int?,
)

data class PluginRepoManifest(
    val name: String,
    val description: String?,
    val manifestVersion: Int,
    val resolvedUrl: String,
    val plugins: List<PluginInfo>,
)

class PluginRepository(
    private val http: SecureHttpClient,
    private val githubMirror: () -> String = { "" },
) {
    private val json = Json { isLenient = true }

    suspend fun fetchManifest(repoUrl: String): Result<PluginRepoManifest> = runSuspendCatching {
        withContext(Dispatchers.IO) {
            val candidates = repoUrlCandidates(repoUrl)
            if (candidates.isEmpty()) {
                throw IllegalArgumentException("Repository URL must be an https:// link to repo.json")
            }
            var lastError: IOException? = null
            for (candidate in candidates) {
                try {
                    return@withContext parseManifest(candidate)
                } catch (error: IOException) {
                    lastError = error
                }
            }
            throw lastError ?: IOException("Could not load that repository.")
        }
    }

    private fun parseManifest(baseUrl: HttpUrl): PluginRepoManifest =
        when (val root = fetchJsonWithMirror(baseUrl)) {
            is JsonArray -> PluginRepoManifest(
                name = baseUrl.host,
                description = null,
                manifestVersion = 0,
                resolvedUrl = baseUrl.toString(),
                plugins = mapPlugins(root, baseUrl),
            )
            is JsonObject -> parseManifestObject(root, baseUrl)
            else -> throw IOException("Unsupported repository manifest format")
        }

    private fun parseManifestObject(root: JsonObject, baseUrl: HttpUrl): PluginRepoManifest {
        val name = root.stringOrNull("name")?.trim()?.takeIf { it.isNotEmpty() } ?: baseUrl.host
        val inlinePlugins = (root["plugins"] as? JsonArray)?.let { mapPlugins(it, baseUrl) }.orEmpty()
        val listUrls = (root["pluginLists"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.contentOrNull }
            ?.take(MAX_PLUGIN_LISTS)
            .orEmpty()
        val remotePlugins = ArrayList<PluginInfo>()
        var firstListError: IOException? = null
        var loadedLists = 0
        for (rawListUrl in listUrls) {
            val listUrl = baseUrl.resolve(rawListUrl)?.takeIf { UrlValidator.isValidHttps(it.toString()) }
            if (listUrl == null) {
                if (firstListError == null) firstListError = IOException("Plugin list URL must use https")
                continue
            }
            try {
                val plugins = when (val listRoot = fetchJsonWithMirror(listUrl)) {
                    is JsonArray -> mapPlugins(listRoot, listUrl)
                    is JsonObject -> (listRoot["plugins"] as? JsonArray)?.let { mapPlugins(it, listUrl) }.orEmpty()
                    else -> emptyList()
                }
                remotePlugins += plugins
                loadedLists++
            } catch (error: IOException) {
                if (firstListError == null) firstListError = error
            }
        }
        // A repo that lists plugin files but loads none of them is broken, not empty; surface why.
        if (listUrls.isNotEmpty() && loadedLists == 0) {
            throw firstListError ?: IOException("Plugin lists could not be loaded")
        }
        return PluginRepoManifest(
            name = name,
            description = root.stringOrNull("description"),
            manifestVersion = root.intOrNull("manifestVersion") ?: 0,
            resolvedUrl = baseUrl.toString(),
            plugins = (inlinePlugins + remotePlugins).distinctBy { it.downloadUrl },
        )
    }

    private fun repoUrlCandidates(raw: String): List<HttpUrl> {
        val trimmed = raw.trim()
        val base = normalizeGithubPageUrl(trimmed)?.let { UrlValidator.parseHttps(it) }
            ?: UrlValidator.parseHttps(trimmed)
            ?: return emptyList()
        val candidates = ArrayList<HttpUrl>(2)
        candidates += base
        // Users often paste the repository directory; CloudStream serves repo.json inside it.
        if (!base.encodedPath.lowercase(Locale.ROOT).endsWith(".json")) {
            candidates += base.newBuilder().addPathSegment("repo.json").build()
        }
        return candidates.distinctBy { it.toString() }
    }

    private fun normalizeGithubPageUrl(raw: String): String? {
        val parsed = raw.toHttpUrlOrNull() ?: return null
        if (!parsed.isHttps) return null
        val host = parsed.host.lowercase(Locale.ROOT)
        if (host != "github.com" && host != "www.github.com") return null
        val segments = parsed.encodedPathSegments.filter { it.isNotEmpty() }
        // /owner/repo/blob/<ref>/<path> and /owner/repo/raw/<ref>/<path> serve the raw file.
        if (segments.size < 5) return null
        val kind = segments[2]
        if (kind != "blob" && kind != "raw") return null
        val owner = segments[0]
        val repo = segments[1]
        val ref = segments[3]
        val rest = segments.drop(4).joinToString("/")
        return "https://raw.githubusercontent.com/$owner/$repo/$ref/$rest"
    }

    private fun fetchJsonWithMirror(url: HttpUrl): JsonElement {
        val mirror = githubMirror()
        val mirrored = if (mirror.isBlank()) url else GithubMirror.rewrite(url, mirror)
        if (mirrored == url) return fetchJson(url)
        return try {
            fetchJson(mirrored)
        } catch (error: IOException) {
            // A dead mirror should not hide a reachable GitHub connection.
            fetchJson(url)
        }
    }

    private fun fetchJson(url: HttpUrl): JsonElement {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", SecureHttpClient.BROWSER_USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()
        try {
            http.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException(httpErrorMessage(response.code, url.host))
                val body = response.body ?: throw IOException("Empty response from ${url.host}")
                if (body.contentLength() > MAX_MANIFEST_BYTES) throw IOException("Repository file exceeds size limit")
                val text = body.string()
                if (text.length > MAX_MANIFEST_BYTES) throw IOException("Repository file exceeds size limit")
                return try {
                    json.parseToJsonElement(text)
                } catch (error: SerializationException) {
                    throw IOException("${url.host} did not return valid repository JSON")
                }
            }
        } catch (error: SocketTimeoutException) {
            throw IOException("Timed out connecting to ${url.host}. Check your connection and try again.")
        } catch (error: UnknownHostException) {
            throw IOException("Cannot resolve ${url.host}. The domain may be blocked by your network or DNS.")
        } catch (error: SSLException) {
            throw IOException("Secure connection to ${url.host} failed.")
        } catch (error: InterruptedIOException) {
            throw IOException("Request to ${url.host} timed out. Try again.")
        }
    }

    private fun httpErrorMessage(code: Int, host: String): String = when (code) {
        403 -> "Access denied by $host (HTTP 403). The host may be blocking this app or your network; try another repository mirror."
        404 -> "Repository file not found on $host (HTTP 404). Check that the URL points to repo.json."
        429 -> "$host is rate limiting requests (HTTP 429). Try again later."
        in 500..599 -> "$host returned a server error (HTTP $code). Try again later."
        else -> "$host returned HTTP $code."
    }

    private fun mapPlugins(array: JsonArray, baseUrl: HttpUrl): List<PluginInfo> =
        array.mapNotNull { element -> runCatching { parsePlugin(element, baseUrl) }.getOrNull() }

    private fun parsePlugin(element: JsonElement, baseUrl: HttpUrl): PluginInfo? {
        val obj = element as? JsonObject ?: return null
        val rawUrl = obj.stringOrNull("url") ?: return null
        val downloadUrl = baseUrl.resolve(rawUrl)?.takeIf { UrlValidator.isValidHttps(it.toString()) } ?: return null
        val name = obj.stringOrNull("name")?.trim()?.takeIf { it.isNotEmpty() }
            ?: obj.stringOrNull("internalName")?.trim()?.takeIf { it.isNotEmpty() }
            ?: return null
        val iconUrl = obj.stringOrNull("iconUrl")
            ?.let { baseUrl.resolve(it)?.toString() }
            ?.takeIf { UrlValidator.isValidHttps(it) }
        val repositoryUrl = obj.stringOrNull("repositoryUrl")
            ?.let { baseUrl.resolve(it)?.toString() }
            ?.takeIf { UrlValidator.isValidHttps(it) }
        return PluginInfo(
            name = name,
            internalName = obj.stringOrNull("internalName"),
            description = obj.stringOrNull("description"),
            version = obj.intOrNull("version") ?: 0,
            authors = obj.stringList("authors"),
            language = obj.stringOrNull("language"),
            tvTypes = obj.stringList("tvTypes"),
            iconUrl = iconUrl,
            downloadUrl = downloadUrl.toString(),
            repositoryUrl = repositoryUrl,
            fileHash = obj.stringOrNull("fileHash"),
            apiVersion = obj.intOrNull("apiVersion"),
            status = obj.intOrNull("status"),
        )
    }

    private companion object {
        const val MAX_MANIFEST_BYTES = 2 * 1024 * 1024
        const val MAX_PLUGIN_LISTS = 20
    }
}

private fun JsonObject.stringOrNull(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

private fun JsonObject.intOrNull(key: String): Int? =
    (this[key] as? JsonPrimitive)?.intOrNull

private fun JsonObject.stringList(key: String): List<String> =
    (this[key] as? JsonArray)
        ?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.contentOrNull }
        .orEmpty()
