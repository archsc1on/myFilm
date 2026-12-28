package com.animex.cloud.core.cloudstream.plugin

import android.content.Context
import com.animex.cloud.core.cloudstream.network.GithubMirror
import com.animex.cloud.core.cloudstream.network.SecureHttpClient
import com.animex.cloud.core.cloudstream.network.UrlValidator
import com.animex.cloud.core.cloudstream.util.runSuspendCatching
import dalvik.system.DexClassLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.Request
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipFile
import javax.net.ssl.SSLException

class LoadedPlugin(
    val id: String,
    val name: String,
    val version: Int,
    val file: File,
    val classLoader: DexClassLoader,
    val mainClasses: List<String>,
    val extractorClasses: List<String>,
)

class PluginManager(
    context: Context,
    private val http: SecureHttpClient,
    private val githubMirror: () -> String = { "" },
) {
    private val appContext = context.applicationContext
    private val pluginsDir = File(appContext.filesDir, PLUGINS_DIR).apply { mkdirs() }
    private val optimizedDir = File(appContext.codeCacheDir, "plugins").apply { mkdirs() }
    private val parentClassLoader: ClassLoader =
        PluginManager::class.java.classLoader ?: ClassLoader.getSystemClassLoader()

    private val _loaded = MutableStateFlow<Map<String, LoadedPlugin>>(emptyMap())
    val loaded: StateFlow<Map<String, LoadedPlugin>> = _loaded.asStateFlow()

    suspend fun install(plugin: PluginInfo): Result<LoadedPlugin> = runSuspendCatching {
        withContext(Dispatchers.IO) {
            val downloadUrl = UrlValidator.parseHttps(plugin.downloadUrl)
                ?: throw IllegalArgumentException("Plugin download URL must use https")
            val expectedHash = plugin.fileHash?.let { raw ->
                parseSha256(raw) ?: throw IllegalArgumentException("Unsupported plugin hash format")
            }
            val pluginId = sanitizeId(plugin.internalName ?: plugin.name)
            val fileName = "$pluginId.cs3"
            val target = resolveInsidePluginsDir(fileName)
            val temp = File.createTempFile("plugin-", ".tmp", pluginsDir)
            try {
                download(downloadUrl, temp, expectedHash)
                validateArchive(temp)
                if (target.exists() && !target.delete()) throw IOException("Cannot replace existing plugin: $pluginId")
                if (!temp.renameTo(target)) throw IOException("Cannot move plugin into place: $pluginId")
            } finally {
                if (temp.exists()) temp.delete()
            }
            ensureReadOnly(target)
            unregister(pluginId)
            load(pluginId, fileName, plugin.name, plugin.version).getOrThrow()
        }
    }

    @Suppress("DEPRECATION")
    fun load(pluginId: String, fileName: String, name: String, version: Int): Result<LoadedPlugin> = runCatching {
        val file = resolveInsidePluginsDir(fileName)
        if (!file.isFile) throw FileNotFoundException("Plugin file is missing: $fileName")
        ensureReadOnly(file)
        val classLoader = DexClassLoader(file.absolutePath, optimizedDir.absolutePath, null, parentClassLoader)
        val dexClasses = DexClassScanner.scan(file)
        LoadedPlugin(
            id = pluginId,
            name = name,
            version = version,
            file = file,
            classLoader = classLoader,
            mainClasses = findSubclasses(classLoader, dexClasses, MAIN_API_CLASSES),
            extractorClasses = findSubclasses(classLoader, dexClasses, EXTRACTOR_API_CLASSES),
        ).also { loadedPlugin ->
            _loaded.update { it + (pluginId to loadedPlugin) }
        }
    }

    fun instantiateMainApis(loaded: LoadedPlugin): List<Any> =
        loaded.mainClasses.mapNotNull { className ->
            runCatching {
                val type = Class.forName(className, true, loaded.classLoader)
                type.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
            }.getOrNull()
        }

    fun unregister(pluginId: String) {
        _loaded.update { it - pluginId }
    }

    fun delete(pluginId: String): Result<Unit> = runCatching {
        unregister(pluginId)
        val file = resolveInsidePluginsDir("${sanitizeId(pluginId)}.cs3")
        if (file.exists() && !file.delete()) throw IOException("Cannot delete plugin: $pluginId")
    }

    private fun resolveInsidePluginsDir(fileName: String): File {
        val dir = pluginsDir.canonicalFile
        val candidate = File(dir, fileName).canonicalFile
        if (!candidate.path.startsWith(dir.path + File.separator)) {
            throw SecurityException("Plugin path escapes plugin directory: $fileName")
        }
        return candidate
    }

    private fun sanitizeId(raw: String): String {
        val cleaned = raw.trim().replace(INVALID_ID_CHARS, "_").trim('.', '_', '-')
        if (cleaned.isEmpty() || cleaned.length > MAX_ID_LENGTH) throw IllegalArgumentException("Invalid plugin identifier")
        return cleaned
    }

    private fun ensureReadOnly(file: File) {
        file.setReadOnly()
        if (file.canWrite()) throw IOException("Plugin file must be read-only: ${file.name}")
    }

    private fun download(url: HttpUrl, destination: File, expectedSha256: String?) {
        val mirror = githubMirror()
        val mirrored = if (mirror.isBlank()) url else GithubMirror.rewrite(url, mirror)
        if (mirrored == url) {
            downloadOnce(url, destination, expectedSha256)
            return
        }
        try {
            downloadOnce(mirrored, destination, expectedSha256)
        } catch (error: IOException) {
            downloadOnce(url, destination, expectedSha256)
        }
    }

    private fun downloadOnce(url: HttpUrl, destination: File, expectedSha256: String?) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", SecureHttpClient.BROWSER_USER_AGENT)
            .header("Accept", "application/octet-stream, */*")
            .build()
        try {
            http.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException(httpErrorMessage(response.code, url.host))
                }
                val body = response.body ?: throw IOException("Empty plugin response from ${url.host}")
                if (body.contentLength() > MAX_PLUGIN_BYTES) throw IOException("Plugin exceeds size limit")
                val digest = MessageDigest.getInstance("SHA-256")
                var total = 0L
                body.byteStream().use { input ->
                    destination.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > MAX_PLUGIN_BYTES) throw IOException("Plugin exceeds size limit")
                            digest.update(buffer, 0, read)
                            output.write(buffer, 0, read)
                        }
                    }
                }
                if (total == 0L) throw IOException("Plugin file is empty")
                if (expectedSha256 != null) {
                    val actual = digest.digest().joinToString("") { byte ->
                        (byte.toInt() and 0xff).toString(16).padStart(2, '0')
                    }
                    val matches = MessageDigest.isEqual(
                        actual.toByteArray(Charsets.US_ASCII),
                        expectedSha256.toByteArray(Charsets.US_ASCII),
                    )
                    if (!matches) throw IOException("Plugin hash mismatch")
                }
            }
        } catch (error: SocketTimeoutException) {
            throw IOException("Plugin download timed out (${url.host}). Check your connection and mirror setting.")
        } catch (error: UnknownHostException) {
            throw IOException("Cannot resolve ${url.host}. The domain may be blocked by your network or DNS.")
        } catch (error: SSLException) {
            throw IOException("Secure connection to ${url.host} failed.")
        } catch (error: InterruptedIOException) {
            throw IOException("Plugin download timed out (${url.host}). Try again.")
        }
    }

    private fun httpErrorMessage(code: Int, host: String): String = when (code) {
        403 -> "Plugin download denied by $host (HTTP 403). Try a different mirror in Settings."
        404 -> "Plugin file not found on $host (HTTP 404). The repository catalog may be out of date."
        429 -> "$host is rate limiting downloads (HTTP 429). Try again later."
        in 500..599 -> "$host returned a server error (HTTP $code). Try again later."
        else -> "Plugin download failed: HTTP $code from $host"
    }

    private fun validateArchive(file: File) {
        if (file.length() <= 4L) throw IOException("Plugin archive is too small")
        val header = ByteArray(4)
        file.inputStream().use { input ->
            if (input.read(header) != header.size) throw IOException("Plugin archive is truncated")
        }
        val isZip = header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte()
        val isDex = String(header, 0, 4, Charsets.US_ASCII) == "dex\n"
        if (!isZip && !isDex) throw IOException("Unsupported plugin archive format")
        if (isZip) {
            ZipFile(file).use { zip ->
                val hasDex = zip.entries().asSequence().any { DEX_ENTRY_NAME.matches(it.name) }
                if (!hasDex) throw IOException("Plugin archive contains no classes.dex")
            }
        }
    }

    private fun findSubclasses(
        classLoader: ClassLoader,
        classNames: List<String>,
        baseClasses: Set<String>,
    ): List<String> = classNames.filter { className ->
        runCatching {
            var current: Class<*>? = Class.forName(className, false, classLoader).superclass
            while (current != null) {
                if (current.name in baseClasses) return@runCatching true
                current = current.superclass
            }
            false
        }.getOrDefault(false)
    }

    private fun parseSha256(raw: String): String? {
        val normalized = raw.trim().lowercase(Locale.ROOT).removePrefix("sha256-")
        return normalized.takeIf { value ->
            value.length == 64 && value.all { c -> c in '0'..'9' || c in 'a'..'f' }
        }
    }

    private companion object {
        const val PLUGINS_DIR = "plugins"
        const val MAX_PLUGIN_BYTES = 25L * 1024 * 1024
        const val MAX_ID_LENGTH = 64
        val INVALID_ID_CHARS = Regex("[^A-Za-z0-9._-]")
        val DEX_ENTRY_NAME = Regex("^classes\\d*\\.dex$")
        val MAIN_API_CLASSES = setOf("com.lagradost.cloudstream3.MainAPI")
        val EXTRACTOR_API_CLASSES = setOf(
            "com.lagradost.cloudstream3.extractors.ExtractorApi",
            "com.lagradost.cloudstream3.ExtractorApi",
        )
    }
}
