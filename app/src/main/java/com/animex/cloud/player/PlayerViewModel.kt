package com.animex.cloud.player

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.ui.SubtitleView
import com.animex.cloud.core.cloudstream.Episode
import com.animex.cloud.core.cloudstream.MediaDetail
import com.animex.cloud.core.cloudstream.MediaItem
import com.animex.cloud.core.cloudstream.SourceWrapper
import com.animex.cloud.core.cloudstream.Subtitle
import com.animex.cloud.core.cloudstream.VideoLink
import com.animex.cloud.data.repository.LibraryRepository
import com.animex.cloud.data.repository.SourceRepository
import com.animex.cloud.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlaybackProgress(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedMs: Long = 0L,
)

data class PlayerUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val title: String = "",
    val episodeTitle: String = "",
    val links: List<VideoLink> = emptyList(),
    val selectedLinkUrl: String? = null,
    val subtitlesEnabled: Boolean = true,
    val nextEpisodeTitle: String? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val hasEnded: Boolean = false,
)

class PlayerViewModel(
    private val sourceRepository: SourceRepository,
    private val libraryRepository: LibraryRepository,
    private val settingsRepository: SettingsRepository,
    private val appScope: CoroutineScope,
    private val playerManager: PlayerManager,
) : ViewModel() {
    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _progress = MutableStateFlow(PlaybackProgress())
    val progress: StateFlow<PlaybackProgress> = _progress.asStateFlow()

    val player get() = playerManager.player

    private var source: SourceWrapper? = null
    private var mediaDetail: MediaDetail? = null
    private var episodes: List<Episode> = emptyList()
    private var currentEpisode: Episode? = null
    private var currentMedia: MediaItem? = null
    private var currentSubtitles: List<Subtitle> = emptyList()
    private var loadJob: Job? = null
    private var loadKey: String? = null
    private var lastSourceName: String? = null
    private var lastMediaUrl: String? = null
    private var lastEpisodeUrl: String? = null
    private var released = false
    private var lastAutoSaveAt = 0L

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _uiState.update { it.copy(isPlaying = isPlaying) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                _uiState.update {
                    it.copy(
                        isBuffering = playbackState == Player.STATE_BUFFERING,
                        hasEnded = playbackState == Player.STATE_ENDED,
                    )
                }
                if (playbackState == Player.STATE_ENDED) saveCurrentProgress()
            }

            override fun onPlayerError(error: PlaybackException) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isBuffering = false,
                        errorMessage = error.localizedMessage ?: "Playback failed.",
                    )
                }
            }
        })
        viewModelScope.launch {
            while (isActive) {
                if (released) break
                val activePlayer = playerManager.player
                val positionMs = activePlayer.currentPosition.coerceAtLeast(0L)
                val durationMs = activePlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
                _progress.value = PlaybackProgress(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    bufferedMs = activePlayer.bufferedPosition.coerceAtLeast(0L),
                )
                val now = SystemClock.elapsedRealtime()
                if (now - lastAutoSaveAt >= AUTO_SAVE_INTERVAL_MS) {
                    lastAutoSaveAt = now
                    if (activePlayer.isPlaying) saveCurrentProgress()
                }
                delay(TICK_MS)
            }
        }
    }

    fun load(sourceName: String, mediaUrl: String, episodeUrl: String) {
        val key = "$sourceName\n$mediaUrl\n$episodeUrl"
        if (key == loadKey) return
        loadKey = key
        lastSourceName = sourceName
        lastMediaUrl = mediaUrl
        lastEpisodeUrl = episodeUrl
        loadJob?.cancel()
        _uiState.value = PlayerUiState(isLoading = true, title = "", episodeTitle = "")
        loadJob = viewModelScope.launch {
            val resolvedSource = sourceRepository.sources.value[sourceName]
            if (resolvedSource == null) {
                fail("This extension is not installed or failed to load.")
                return@launch
            }
            source = resolvedSource
            val detail = resolvedSource.getDetail(mediaUrl).getOrElse { error ->
                fail(error.message ?: "Unable to load details.")
                return@launch
            }
            mediaDetail = detail
            episodes = detail.episodes
            val episode = episodes.firstOrNull { it.url == episodeUrl }
            if (episode == null) {
                fail("This episode is not available in the title.")
                return@launch
            }
            _uiState.update { it.copy(title = detail.item.title) }
            playEpisode(episode)
        }
    }

    fun retry() {
        if (released) return
        loadJob?.cancel()
        val episode = currentEpisode
        if (episode != null && mediaDetail != null && source != null) {
            loadJob = viewModelScope.launch { playEpisode(episode) }
            return
        }
        val sourceName = lastSourceName ?: return
        val mediaUrl = lastMediaUrl ?: return
        val episodeUrl = lastEpisodeUrl ?: return
        loadKey = null
        load(sourceName, mediaUrl, episodeUrl)
    }

    fun togglePlayPause() {
        if (released) return
        val activePlayer = playerManager.player
        if (activePlayer.isPlaying) {
            activePlayer.pause()
        } else {
            if (activePlayer.playbackState == Player.STATE_ENDED) activePlayer.seekTo(0L)
            activePlayer.play()
        }
    }

    fun seekTo(positionMs: Long) {
        if (released) return
        val activePlayer = playerManager.player
        val duration = activePlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET }
        val target = if (duration != null) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        activePlayer.seekTo(target)
    }

    fun seekBy(deltaMs: Long) {
        if (released) return
        seekTo(playerManager.player.currentPosition + deltaMs)
    }

    fun selectLink(link: VideoLink) {
        if (released) return
        val state = _uiState.value
        if (link.url == state.selectedLinkUrl) return
        if (!link.url.startsWith("https://", ignoreCase = true)) return
        val positionMs = playerManager.player.currentPosition.coerceAtLeast(0L)
        val settings = settingsRepository.settings.value
        _uiState.update { it.copy(selectedLinkUrl = link.url, errorMessage = null, hasEnded = false) }
        playerManager.setMedia(
            link = link,
            subtitles = currentSubtitles,
            subtitleLanguage = settings.subtitleLanguage,
            subtitlesEnabled = state.subtitlesEnabled,
            startPositionMs = positionMs,
        )
        lastAutoSaveAt = SystemClock.elapsedRealtime()
    }

    fun toggleSubtitles() {
        if (released) return
        val enabled = !_uiState.value.subtitlesEnabled
        _uiState.update { it.copy(subtitlesEnabled = enabled) }
        playerManager.setSubtitlesEnabled(enabled)
    }

    fun playNextEpisode() {
        if (released) return
        val current = currentEpisode ?: return
        val next = nextEpisodeAfter(current) ?: return
        loadJob?.cancel()
        saveCurrentProgress()
        loadJob = viewModelScope.launch { playEpisode(next) }
    }

    fun applySubtitleStyle(subtitleView: SubtitleView) {
        playerManager.applySubtitleStyle(subtitleView)
    }

    fun onLifecycleStop() {
        if (released) return
        playerManager.player.pause()
        saveCurrentProgress()
    }

    fun finish() {
        if (released) return
        val activePlayer = playerManager.player
        val positionMs = activePlayer.currentPosition.coerceAtLeast(0L)
        val durationMs = activePlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
        val episode = currentEpisode
        val media = currentMedia
        released = true
        playerManager.release()
        if (episode != null && media != null && positionMs > 0L) {
            // viewModelScope is cancelled right after this, so the last save uses the process scope.
            appScope.launch(Dispatchers.IO) {
                libraryRepository.saveProgress(episode, media, positionMs, durationMs)
            }
        }
    }

    override fun onCleared() {
        released = true
        playerManager.release()
        super.onCleared()
    }

    private suspend fun playEpisode(episode: Episode) {
        val activeSource = source ?: return
        val detail = mediaDetail ?: return
        _uiState.update {
            it.copy(
                isLoading = true,
                errorMessage = null,
                episodeTitle = episode.title,
                hasEnded = false,
            )
        }
        val episodeSources = activeSource.loadEpisode(episode).getOrElse { error ->
            fail(error.message ?: "Failed to extract sources.")
            return
        }
        // Extensions are untrusted code; never hand a cleartext stream URL to the player.
        val links = episodeSources.links.filter { it.url.startsWith("https://", ignoreCase = true) }
        if (links.isEmpty()) {
            fail("No playable links found for this episode.")
            return
        }
        val subtitles = episodeSources.subtitles
        val link = links.first()
        val resume = libraryRepository.progressFor(episode.url).getOrNull()
        val startPositionMs = resume
            ?.takeIf { it.positionMs > 0L && (it.durationMs <= 0L || it.positionMs < it.durationMs) }
            ?.positionMs
            ?: 0L
        val settings = settingsRepository.settings.value
        val subtitlesEnabled = settings.subtitleLanguage != SettingsRepository.SUBTITLE_OFF
        val next = nextEpisodeAfter(episode)
        currentEpisode = episode
        currentMedia = detail.item
        currentSubtitles = subtitles
        _uiState.update {
            it.copy(
                isLoading = false,
                errorMessage = null,
                episodeTitle = episode.title,
                links = links,
                selectedLinkUrl = link.url,
                subtitlesEnabled = subtitlesEnabled,
                nextEpisodeTitle = next?.title,
                hasEnded = false,
            )
        }
        playerManager.setMedia(
            link = link,
            subtitles = subtitles,
            subtitleLanguage = settings.subtitleLanguage,
            subtitlesEnabled = subtitlesEnabled,
            startPositionMs = startPositionMs,
        )
        lastAutoSaveAt = SystemClock.elapsedRealtime()
    }

    private fun nextEpisodeAfter(episode: Episode): Episode? {
        val ordered = episodes.sortedWith(
            compareBy<Episode> { it.season ?: 0 }.thenBy { it.number ?: Int.MAX_VALUE },
        )
        val index = ordered.indexOfFirst { it.url == episode.url }
        return if (index >= 0 && index + 1 < ordered.size) ordered[index + 1] else null
    }

    private fun saveCurrentProgress() {
        if (released) return
        val episode = currentEpisode ?: return
        val media = currentMedia ?: return
        val activePlayer = playerManager.player
        val positionMs = activePlayer.currentPosition.coerceAtLeast(0L)
        if (positionMs <= 0L) return
        val durationMs = activePlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
        viewModelScope.launch { libraryRepository.saveProgress(episode, media, positionMs, durationMs) }
    }

    private fun fail(message: String) {
        _uiState.update { it.copy(isLoading = false, isBuffering = false, errorMessage = message) }
    }

    private companion object {
        const val TICK_MS = 250L
        const val AUTO_SAVE_INTERVAL_MS = 5_000L
    }
}
