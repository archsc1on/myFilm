package com.animex.cloud.core.cloudstream.network

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.Inet6Address
import java.net.InetAddress
import java.util.Locale

object UrlValidator {
    private val IPV4_LITERAL = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")
    private val BLOCKED_SUFFIXES = listOf(".localhost", ".local", ".internal", ".lan", ".home.arpa")

    fun parseHttps(raw: String?): HttpUrl? {
        val candidate = raw?.trim().orEmpty()
        if (!candidate.startsWith("https://", ignoreCase = true)) return null
        val parsed = candidate.toHttpUrlOrNull() ?: return null
        if (!parsed.isHttps || parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return null
        if (isPrivateHost(parsed.host)) return null
        return parsed
    }

    fun isValidHttps(raw: String?): Boolean = parseHttps(raw) != null

    fun isPrivateHost(host: String): Boolean {
        val normalized = host.trim().trimEnd('.').lowercase(Locale.ROOT)
        if (normalized.isEmpty() || normalized == "localhost") return true
        if (BLOCKED_SUFFIXES.any { normalized.endsWith(it) }) return true
        val literal = normalized.substringBefore('%')
        if (!IPV4_LITERAL.matches(literal) && !literal.contains(':')) return false
        val address = runCatching { InetAddress.getByName(literal) }.getOrNull() ?: return true
        return address.isNonPublic()
    }
}

internal fun InetAddress.isNonPublic(): Boolean {
    if (isAnyLocalAddress || isLoopbackAddress || isLinkLocalAddress || isSiteLocalAddress || isMulticastAddress) {
        return true
    }
    val bytes = address
    if (this is Inet6Address) {
        val first = bytes[0].toInt() and 0xff
        return (first and 0xfe) == 0xfc
    }
    val b0 = bytes[0].toInt() and 0xff
    val b1 = bytes[1].toInt() and 0xff
    return when {
        b0 == 0 || b0 == 10 || b0 == 127 -> true
        b0 == 169 && b1 == 254 -> true
        b0 == 172 && b1 in 16..31 -> true
        b0 == 192 && b1 == 168 -> true
        b0 == 100 && b1 in 64..127 -> true
        b0 >= 224 -> true
        else -> false
    }
}
