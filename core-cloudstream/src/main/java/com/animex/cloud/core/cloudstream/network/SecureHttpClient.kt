package com.animex.cloud.core.cloudstream.network

import okhttp3.ConnectionSpec
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

class SecureHttpClient(
    connectTimeoutSeconds: Long = 15,
    readTimeoutSeconds: Long = 25,
    writeTimeoutSeconds: Long = 25,
    callTimeoutSeconds: Long = 60,
) {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(connectTimeoutSeconds, TimeUnit.SECONDS)
        .readTimeout(readTimeoutSeconds, TimeUnit.SECONDS)
        .writeTimeout(writeTimeoutSeconds, TimeUnit.SECONDS)
        .callTimeout(callTimeoutSeconds, TimeUnit.SECONDS)
        .followRedirects(true)
        // Blocks https -> http downgrades; every hop is also re-checked by the interceptor below.
        .followSslRedirects(false)
        .retryOnConnectionFailure(true)
        .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
        .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
        .dns(PublicOnlyDns)
        .addNetworkInterceptor { chain ->
            val url = chain.request().url
            if (!url.isHttps || UrlValidator.isPrivateHost(url.host)) {
                throw IOException("Blocked request to non-TLS or non-public host: ${url.host}")
            }
            chain.proceed(chain.request())
        }
        .build()

    fun isValidUrl(url: String?): Boolean = UrlValidator.isValidHttps(url)

    companion object {
        // CDN/Cloudflare fronts often reject OkHttp's default agent with 403 or an endless challenge.
        const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/126.0.0.0 Mobile Safari/537.36"
    }
}

private object PublicOnlyDns : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val resolved = Dns.SYSTEM.lookup(hostname)
        val allowed = resolved.filterNot { it.isNonPublic() }
        if (allowed.isEmpty()) throw UnknownHostException("Blocked non-public address for $hostname")
        return allowed
    }
}
