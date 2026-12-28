package com.animex.cloud.core.cloudstream.plugin

import com.animex.cloud.core.cloudstream.network.SecureHttpClient
import com.animex.cloud.core.cloudstream.network.UrlValidator
import com.animex.cloud.core.cloudstream.util.runSuspendCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl
import okhttp3.Request
import java.io.IOException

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
    val plugins: List<PluginInfo>,
)

class PluginRepository(
    private val http: SecureHttpClient,
) {
    private val json = Json { isLenient = true }

    suspend fun fetchManifest(repoUrl: String): Result<PluginRepoManifest> = runSuspendCatching {
        withContext(Dispatchers.IO) {
            val baseUrl = UrlValidator.parseHttps(repoUrl)
                ?: throw IllegalArgumentException("Repository URL must use https")
            when (val root = fetchJson(baseUrl)) {
                is JsonArray -> PluginRepoManifest(
                    name = baseUrl.host,
                    description = null,
                    manifestVersion = 0,
                    plugins = mapPlugins(root, baseUrl),
                )
                is JsonObject -> parseManifestObject(root, baseUrl)
                else -> throw IllegalStateException("Unsupported repository manifest format")
            }
        }
    }

    private fun parseManifestObject(root: JsonObject, baseUrl: HttpUrl): PluginRepoManifest {
        val name = root.stringOrNull("name")?.trim()?.takeIf { it.isNotEmpty() } ?: baseUrl.host
        val inlinePlugins = (root["plugins"] as? JsonArray)?.let { mapPlugins(it, baseUrl) }.orEmpty()
        val listUrls = (root["pluginLists"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.contentOrNull }
            ?.take(MAX_PLUGIN_LISTS)
            .orEmpty()
        val remotePlugins = listUrls.flatMap { rawListUrl ->
            val listUrl = baseUrl.resolve(rawListUrl)?.takeIf { UrlValidator.isValidHttps(it.toString()) }
                ?: return@flatMap emptyList()
            runCatching {
                when (val listRoot = fetchJson(listUrl)) {
                    is JsonArray -> mapPlugins(listRoot, listUrl)
                    is JsonObject -> (listRoot["plugins"] as? JsonArray)?.let { mapPlugins(it, listUrl) }.orEmpty()
                    else -> emptyList()
                }
            }.getOrDefault(emptyList())
        }
        return PluginRepoManifest(
            name = name,
            description = root.stringOrNull("description"),
            manifestVersion = root.intOrNull("manifestVersion") ?: 0,
            plugins = (inlinePlugins + remotePlugins).distinctBy { it.downloadUrl },
        )
    }

    private fun fetchJson(url: HttpUrl): JsonElement {
        val request = Request.Builder().url(url).header("Accept", "application/json").build()
        http.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Manifest request failed: HTTP ${response.code}")
            val body = response.body ?: throw IOException("Empty manifest response")
            if (body.contentLength() > MAX_MANIFEST_BYTES) throw IOException("Manifest exceeds size limit")
            val text = body.string()
            if (text.length > MAX_MANIFEST_BYTES) throw IOException("Manifest exceeds size limit")
            return json.parseToJsonElement(text)
        }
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
