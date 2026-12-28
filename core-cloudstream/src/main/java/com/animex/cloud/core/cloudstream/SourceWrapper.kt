package com.animex.cloud.core.cloudstream

import com.animex.cloud.core.cloudstream.network.UrlValidator
import com.animex.cloud.core.cloudstream.util.runSuspendCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.reflect.KFunction
import kotlin.reflect.KParameter
import kotlin.reflect.full.callSuspend
import java.util.Collections

data class MediaItem(
    val url: String,
    val title: String,
    val posterUrl: String? = null,
    val sourceName: String = "",
    val quality: String? = null,
)

data class Episode(
    val url: String,
    val title: String,
    val season: Int? = null,
    val number: Int? = null,
    val posterUrl: String? = null,
    val description: String? = null,
    val date: Long? = null,
)

data class MediaDetail(
    val item: MediaItem,
    val description: String? = null,
    val year: Int? = null,
    val genres: List<String> = emptyList(),
    val rating: Double? = null,
    val durationMinutes: Int? = null,
    val episodes: List<Episode> = emptyList(),
    val isSeries: Boolean = false,
)

data class VideoLink(
    val url: String,
    val sourceName: String,
    val quality: String? = null,
    val isHls: Boolean = false,
    val referer: String? = null,
    val headers: Map<String, String> = emptyMap(),
)

data class Subtitle(
    val url: String,
    val language: String,
    val headers: Map<String, String> = emptyMap(),
)

data class EpisodeSources(
    val links: List<VideoLink> = emptyList(),
    val subtitles: List<Subtitle> = emptyList(),
)

interface SourceWrapper {
    val pluginId: String
    val providerName: String
    suspend fun getHome(): Result<List<MediaItem>>
    suspend fun search(query: String): Result<List<MediaItem>>
    suspend fun getDetail(url: String): Result<MediaDetail>
    suspend fun loadEpisode(episode: Episode): Result<EpisodeSources>
}

/**
 * Adapts a CloudStream MainAPI instance without a compile-time dependency on the engine jar,
 * so the host module can be built before the engine classes are linked in.
 */
class MainApiSourceWrapper(
    private val api: Any,
    override val pluginId: String,
) : SourceWrapper {

    override val providerName: String by lazy {
        api.readString("name")?.takeIf { it.isNotBlank() }
            ?: api::class.simpleName
            ?: "Unknown"
    }

    override suspend fun getHome(): Result<List<MediaItem>> = runSuspendCatching {
        withContext(Dispatchers.IO) {
            val mainPage = api.readValue("mainPage") as? List<*> ?: return@withContext emptyList<MediaItem>()
            val request = mainPage.firstOrNull() ?: return@withContext emptyList<MediaItem>()
            val response = api.invokeSuspend("getMainPage", 1, request) ?: return@withContext emptyList<MediaItem>()
            val sections = response.readValue("items") as? List<*> ?: emptyList<Any>()
            sections.flatMap { section ->
                val entries = section?.readValue("list") as? List<*> ?: emptyList<Any>()
                entries.mapNotNull { it.toMediaItem() }
            }.distinctBy { it.url }
        }
    }

    override suspend fun search(query: String): Result<List<MediaItem>> = runSuspendCatching {
        withContext(Dispatchers.IO) {
            val safeQuery = query.trim().take(MAX_QUERY_LENGTH)
            if (safeQuery.isEmpty()) return@withContext emptyList<MediaItem>()
            val results = api.invokeSuspend("search", safeQuery) as? List<*> ?: emptyList<Any>()
            results.mapNotNull { it.toMediaItem() }.distinctBy { it.url }
        }
    }

    override suspend fun getDetail(url: String): Result<MediaDetail> = runSuspendCatching {
        withContext(Dispatchers.IO) {
            if (url.isBlank()) throw IllegalArgumentException("Media URL is blank")
            val response = api.invokeSuspend("load", url) ?: throw IllegalStateException("Provider returned no detail")
            val title = response.readString("name")?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Provider detail has no title")
            val episodes = (response.readValue("episodes") as? List<*>).orEmpty()
                .mapIndexedNotNull { index, raw -> raw.toEpisode(index) }
            MediaDetail(
                item = MediaItem(
                    url = response.readString("url")?.takeIf { it.isNotBlank() } ?: url,
                    title = title,
                    posterUrl = response.readString("posterUrl")?.takeIf { UrlValidator.isValidHttps(it) },
                    sourceName = response.readString("apiName") ?: providerName,
                ),
                description = response.readString("plot")?.takeIf { it.isNotBlank() },
                year = response.readInt("year"),
                genres = (response.readValue("tags") as? List<*>).orEmpty()
                    .mapNotNull { (it as? String)?.takeIf { tag -> tag.isNotBlank() } },
                rating = (response.readValue("rating") as? Number)?.toDouble(),
                durationMinutes = response.readInt("duration"),
                episodes = episodes,
                isSeries = episodes.size > 1 || response::class.simpleName?.contains("TvSeries") == true,
            )
        }
    }

    override suspend fun loadEpisode(episode: Episode): Result<EpisodeSources> = runSuspendCatching {
        withContext(Dispatchers.IO) {
            if (episode.url.isBlank()) throw IllegalArgumentException("Episode data is blank")
            val links = Collections.synchronizedList(mutableListOf<VideoLink>())
            val subtitles = Collections.synchronizedList(mutableListOf<Subtitle>())
            api.invokeSuspend(
                "loadLinks",
                episode.url,
                false,
                { raw: Any? -> raw.toSubtitle()?.let(subtitles::add) },
                { raw: Any? -> raw.toVideoLink()?.let(links::add) },
            )
            EpisodeSources(
                links = synchronized(links) { links.toList() }.distinctBy { it.url },
                subtitles = synchronized(subtitles) { subtitles.toList() }.distinctBy { it.url },
            )
        }
    }

    private fun Any?.toMediaItem(): MediaItem? {
        val obj = this ?: return null
        val url = obj.readString("url")?.takeIf { it.isNotBlank() } ?: return null
        val title = obj.readString("name")?.takeIf { it.isNotBlank() } ?: return null
        return MediaItem(
            url = url,
            title = title,
            posterUrl = obj.readString("posterUrl")?.takeIf { UrlValidator.isValidHttps(it) },
            sourceName = obj.readString("apiName")?.takeIf { it.isNotBlank() } ?: providerName,
            quality = obj.readString("quality")?.takeIf { it.isNotBlank() },
        )
    }

    private fun Any?.toEpisode(index: Int): Episode? {
        val obj = this ?: return null
        val data = obj.readString("data")?.takeIf { it.isNotBlank() } ?: return null
        return Episode(
            url = data,
            title = obj.readString("name")?.takeIf { it.isNotBlank() } ?: "Episode ${index + 1}",
            season = obj.readInt("season"),
            number = obj.readInt("episode"),
            posterUrl = obj.readString("posterUrl")?.takeIf { UrlValidator.isValidHttps(it) },
            description = obj.readString("description")?.takeIf { it.isNotBlank() },
            date = obj.readLong("date"),
        )
    }

    private fun Any?.toVideoLink(): VideoLink? {
        val obj = this ?: return null
        val url = obj.readString("url")?.takeIf { UrlValidator.isValidHttps(it) } ?: return null
        val declaredType = obj.readValue("type")
        val typeIsHls = (declaredType as? Enum<*>)?.name?.contains("M3U8", ignoreCase = true) == true ||
            (declaredType as? String)?.contains("m3u8", ignoreCase = true) == true
        val isHls = (obj.readValue("isM3u8") as? Boolean)
            ?: typeIsHls || url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)
        return VideoLink(
            url = url,
            sourceName = obj.readString("source")?.takeIf { it.isNotBlank() } ?: providerName,
            quality = obj.readString("quality")?.takeIf { it.isNotBlank() },
            isHls = isHls,
            referer = obj.readString("referer")?.takeIf { UrlValidator.isValidHttps(it) },
            headers = obj.readStringMap("headers"),
        )
    }

    private fun Any?.toSubtitle(): Subtitle? {
        val obj = this ?: return null
        val url = obj.readString("url")?.takeIf { UrlValidator.isValidHttps(it) } ?: return null
        return Subtitle(
            url = url,
            language = obj.readString("lang")?.takeIf { it.isNotBlank() } ?: "und",
            headers = obj.readStringMap("headers"),
        )
    }

    private companion object {
        const val MAX_QUERY_LENGTH = 200
    }
}

private suspend fun Any.invokeSuspend(methodName: String, vararg args: Any?): Any? {
    val function = this::class.members.firstOrNull { member ->
        member.name == methodName &&
            member is KFunction<*> &&
            member.parameters.count { it.kind == KParameter.Kind.VALUE } == args.size
    } as? KFunction<*> ?: return null
    return function.callSuspend(this, *args)
}

private fun Any.readValue(propertyName: String): Any? = runCatching {
    val suffix = propertyName.replaceFirstChar { it.uppercaseChar() }
    val getter = javaClass.methods.firstOrNull { it.name == "get$suffix" && it.parameterCount == 0 }
    if (getter != null) {
        getter.isAccessible = true
        return@runCatching getter.invoke(this)
    }
    val booleanGetter = javaClass.methods.firstOrNull { it.name == "is$suffix" && it.parameterCount == 0 }
    booleanGetter?.apply { isAccessible = true }?.invoke(this)
}.getOrNull()

private fun Any.readString(name: String): String? = readValue(name) as? String

private fun Any.readInt(name: String): Int? = (readValue(name) as? Number)?.toInt()

private fun Any.readLong(name: String): Long? = (readValue(name) as? Number)?.toLong()

private fun Any.readStringMap(name: String): Map<String, String> =
    (readValue(name) as? Map<*, *>)
        ?.mapNotNull { (key, value) -> if (key is String && value is String) key to value else null }
        ?.toMap()
        ?: emptyMap()
