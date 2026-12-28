package com.animex.cloud.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.animex.cloud.core.cloudstream.Episode
import com.animex.cloud.core.cloudstream.MediaDetail
import com.animex.cloud.core.cloudstream.VideoLink
import com.animex.cloud.data.db.HistoryEntity
import com.animex.cloud.data.repository.LibraryRepository
import com.animex.cloud.data.repository.SourceRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DetailUiState(
    val isLoading: Boolean = false,
    val detail: MediaDetail? = null,
    val sourceName: String = "",
    val mediaUrl: String = "",
    val isSaved: Boolean = false,
    val resume: HistoryEntity? = null,
    val sortDescending: Boolean = true,
    val seasonFilter: Int? = null,
    val errorMessage: String? = null,
)

class DetailViewModel(
    private val sourceRepository: SourceRepository,
    private val libraryRepository: LibraryRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(DetailUiState())
    val uiState: StateFlow<DetailUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var savedJob: Job? = null
    private var resumeJob: Job? = null

    fun load(sourceName: String, mediaUrl: String) {
        val current = _uiState.value
        if (current.sourceName == sourceName && current.mediaUrl == mediaUrl &&
            (current.detail != null || current.isLoading)
        ) {
            return
        }
        loadJob?.cancel()
        savedJob?.cancel()
        resumeJob?.cancel()
        _uiState.value = DetailUiState(isLoading = true, sourceName = sourceName, mediaUrl = mediaUrl)

        savedJob = viewModelScope.launch {
            libraryRepository.observeIsSaved(mediaUrl).collect { saved ->
                _uiState.update { it.copy(isSaved = saved) }
            }
        }
        resumeJob = viewModelScope.launch {
            libraryRepository.resumeFor(mediaUrl).onSuccess { resume ->
                _uiState.update { it.copy(resume = resume) }
            }
        }
        loadJob = viewModelScope.launch {
            val source = sourceRepository.sources.value[sourceName]
            if (source == null) {
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = "This extension is not installed or failed to load.")
                }
                return@launch
            }
            source.getDetail(mediaUrl)
                .onSuccess { detail ->
                    // The route key is the registry key; providers may report a different apiName.
                    val normalized = detail.copy(item = detail.item.copy(sourceName = sourceName))
                    _uiState.update { it.copy(isLoading = false, detail = normalized, errorMessage = null) }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = error.message ?: "Unable to load details.")
                    }
                }
        }
    }

    fun refreshResume() {
        val mediaUrl = _uiState.value.mediaUrl
        if (mediaUrl.isBlank()) return
        resumeJob?.cancel()
        resumeJob = viewModelScope.launch {
            libraryRepository.resumeFor(mediaUrl).onSuccess { resume ->
                _uiState.update { it.copy(resume = resume) }
            }
        }
    }

    fun toggleFavorite() {
        val item = _uiState.value.detail?.item ?: return
        viewModelScope.launch {
            libraryRepository.toggleFavorite(item)
        }
    }

    fun resolveExternalLink(episode: Episode, onResult: (VideoLink?) -> Unit) {
        val sourceName = _uiState.value.sourceName
        viewModelScope.launch {
            val source = sourceRepository.sources.value[sourceName]
            val link = source?.loadEpisode(episode)?.getOrNull()?.links
                ?.firstOrNull { it.url.startsWith("https://", ignoreCase = true) }
            onResult(link)
        }
    }

    fun toggleSort() {
        _uiState.update { it.copy(sortDescending = !it.sortDescending) }
    }

    fun setSeasonFilter(season: Int?) {
        _uiState.update { it.copy(seasonFilter = season) }
    }
}
