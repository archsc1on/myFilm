@file:OptIn(UnstableApi::class)

package com.animex.cloud.player

import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.util.TypedValue
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import com.animex.cloud.core.cloudstream.Subtitle
import com.animex.cloud.core.cloudstream.VideoLink
import com.animex.cloud.data.settings.SettingsRepository
import java.util.Locale

class PlayerManager(context: Context) {
    private val appContext = context.applicationContext
    private var released = false
    private var preferredSubtitleLanguage = SettingsRepository.DEFAULT_SUBTITLE_LANGUAGE

    val player: ExoPlayer = ExoPlayer.Builder(appContext)
        .setHandleAudioBecomingNoisy(true)
        .build()

    fun setMedia(
        link: VideoLink,
        subtitles: List<Subtitle>,
        subtitleLanguage: String,
        subtitlesEnabled: Boolean,
        startPositionMs: Long,
    ) {
        if (released) return
        preferredSubtitleLanguage = subtitleLanguage
            .takeIf { it.isNotBlank() && it != SettingsRepository.SUBTITLE_OFF }
            ?: SettingsRepository.DEFAULT_SUBTITLE_LANGUAGE
        applySubtitleSelection(enabled = subtitlesEnabled)
        player.setMediaSource(buildMediaSource(link, subtitles), startPositionMs.coerceAtLeast(0L))
        player.prepare()
        player.playWhenReady = true
    }

    fun setSubtitlesEnabled(enabled: Boolean) {
        if (!released) applySubtitleSelection(enabled)
    }

    fun applySubtitleStyle(subtitleView: SubtitleView) {
        subtitleView.setStyle(
            CaptionStyleCompat(
                Color.WHITE,
                Color.argb(0xB3, 0, 0, 0),
                Color.TRANSPARENT,
                CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                Color.BLACK,
                null,
            ),
        )
        subtitleView.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, SUBTITLE_TEXT_SIZE_SP)
        // Embedded SSA/ASS styling can force tiny or brightly coloured text over the video.
        subtitleView.setApplyEmbeddedStyles(false)
        subtitleView.setApplyEmbeddedFontSizes(false)
        subtitleView.setBottomPaddingFraction(SUBTITLE_BOTTOM_PADDING_FRACTION)
    }

    fun release() {
        if (released) return
        released = true
        player.release()
    }

    private fun applySubtitleSelection(enabled: Boolean) {
        val parameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !enabled)
            .setSelectUndeterminedTextLanguage(enabled)
            .setPreferredTextLanguage(preferredSubtitleLanguage)
            .build()
        player.trackSelectionParameters = parameters
    }

    private fun buildMediaSource(link: VideoLink, subtitles: List<Subtitle>): MediaSource {
        val dataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(Util.getUserAgent(appContext, APP_NAME))
            .setDefaultRequestProperties(sanitizeHeaders(link))
            .setConnectTimeoutMs(CONNECT_TIMEOUT_MS)
            .setReadTimeoutMs(READ_TIMEOUT_MS)
            .setAllowCrossProtocolRedirects(false)
        val mediaItem = buildMediaItem(link, subtitles)
        val path = link.url.substringBefore('?').lowercase(Locale.ROOT)
        return when {
            link.isHls || path.contains(".m3u8") -> HlsMediaSource.Factory(dataSourceFactory)
                .setAllowChunklessPreparation(true)
                .createMediaSource(mediaItem)
            path.contains(".mpd") -> DashMediaSource.Factory(dataSourceFactory)
                .createMediaSource(mediaItem)
            else -> ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(mediaItem)
        }
    }

    private fun buildMediaItem(link: VideoLink, subtitles: List<Subtitle>): MediaItem {
        val builder = MediaItem.Builder().setUri(link.url)
        val subtitleConfigurations = subtitles.mapNotNull { it.toSubtitleConfiguration() }
        if (subtitleConfigurations.isNotEmpty()) {
            builder.setSubtitleConfigurations(subtitleConfigurations)
        }
        return builder.build()
    }

    private fun Subtitle.toSubtitleConfiguration(): MediaItem.SubtitleConfiguration? {
        if (!url.startsWith("https://", ignoreCase = true)) return null
        val path = url.substringBefore('?').lowercase(Locale.ROOT)
        val mimeType = when {
            path.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            path.endsWith(".srt") -> MimeTypes.APPLICATION_SUBRIP
            path.endsWith(".ass") || path.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            else -> MimeTypes.TEXT_VTT
        }
        val languageTag = language.trim().lowercase(Locale.ROOT).take(MAX_LANGUAGE_TAG_LENGTH)
            .ifBlank { "und" }
        return MediaItem.SubtitleConfiguration.Builder(Uri.parse(url))
            .setMimeType(mimeType)
            .setLanguage(languageTag)
            .setLabel(subtitleLabel(languageTag))
            .setId("ext-$languageTag-${url.hashCode()}")
            .build()
    }

    private fun subtitleLabel(languageTag: String): String =
        when (languageTag.substringBefore('-')) {
            "id" -> "Indonesian"
            "en" -> "English"
            "ja" -> "Japanese"
            "ko" -> "Korean"
            "zh" -> "Chinese"
            else -> languageTag.uppercase(Locale.ROOT)
        }

    /**
     * Extension-provided headers are untrusted: drop hop-by-hop/framing headers and anything
     * that is not a well-formed single-line header, so a plugin cannot corrupt the HTTP request.
     */
    private fun sanitizeHeaders(link: VideoLink): Map<String, String> {
        val sanitized = LinkedHashMap<String, String>()
        for ((rawName, rawValue) in link.headers) {
            if (sanitized.size >= MAX_HEADERS) break
            val name = rawName.trim()
            val value = rawValue.trim()
            if (name.length !in 1..MAX_HEADER_NAME_LENGTH || !HEADER_NAME.matches(name)) continue
            if (value.isEmpty() || value.length > MAX_HEADER_VALUE_LENGTH) continue
            if (value.any { it == '\r' || it == '\n' || (it.code < 0x20 && it != '\t') }) continue
            if (name.lowercase(Locale.ROOT) in BLOCKED_HEADERS) continue
            if (sanitized.keys.any { it.equals(name, ignoreCase = true) }) continue
            sanitized[name] = value
        }
        link.referer
            ?.trim()
            ?.takeIf { it.startsWith("https://", ignoreCase = true) && it.length <= MAX_HEADER_VALUE_LENGTH }
            ?.let { referer ->
                if (sanitized.keys.none { it.equals("Referer", ignoreCase = true) }) {
                    sanitized["Referer"] = referer
                }
            }
        return sanitized
    }

    private companion object {
        const val APP_NAME = "AnimeX Cloud"
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 25_000
        const val SUBTITLE_TEXT_SIZE_SP = 18f
        const val SUBTITLE_BOTTOM_PADDING_FRACTION = 0.08f
        const val MAX_HEADERS = 16
        const val MAX_HEADER_NAME_LENGTH = 64
        const val MAX_HEADER_VALUE_LENGTH = 1024
        const val MAX_LANGUAGE_TAG_LENGTH = 16
        val HEADER_NAME = Regex("^[A-Za-z0-9_-]+$")
        val BLOCKED_HEADERS = setOf(
            "host",
            "connection",
            "content-length",
            "transfer-encoding",
            "upgrade",
            "te",
            "trailer",
            "keep-alive",
            "accept-encoding",
            "range",
            "proxy-connection",
            "proxy-authorization",
        )
    }
}
