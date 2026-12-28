package com.animex.cloud.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.animex.cloud.core.cloudstream.MediaItem
import com.animex.cloud.data.db.HistoryEntity
import com.animex.cloud.data.repository.LibraryRepository
import com.animex.cloud.data.repository.SourceRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeSection(
    val sourceName: String,
    val items: List<MediaItem>,
)

data class HomeUiState(
    val continueWatching: List<HistoryEntity> = emptyList(),
    val sections: List<HomeSection> = emptyList(),
    val activeSourceCount: Int = 0,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    val query: String = "",
    val searchResults: List<MediaItem> = emptyList(),
    val isSearching: Boolean = false,
)

class HomeViewModel(
    private val sourceRepository: SourceRepository,
    libraryRepository: LibraryRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var homeJob: Job? = null
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            libraryRepository.continueWatching.collect { entries ->
                _uiState.update { it.copy(continueWatching = entries) }
            }
        }
        viewModelScope.launch {
            sourceRepository.sources.collect { sources ->
                _uiState.update { it.copy(activeSourceCount = sources.size) }
                loadHome()
            }
        }
    }

    fun refresh() {
        loadHome(userInitiated = true)
    }

    fun onQueryChange(query: String) {
        _uiState.update { it.copy(query = query) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _uiState.update { it.copy(searchResults = emptyList(), isSearching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            val sources = sourceRepository.sources.value.values.toList()
            if (sources.isEmpty()) {
                _uiState.update { it.copy(searchResults = emptyList(), isSearching = false) }
                return@launch
            }
            _uiState.update { it.copy(isSearching = true) }
            val trimmed = query.trim()
            val results = sources.map { source ->
                async {
                    source.search(trimmed).getOrDefault(emptyList())
                        .map { item -> item.copy(sourceName = source.providerName) }
                }
            }.awaitAll().flatten().distinctBy { it.sourceName to it.url }
            _uiState.update { it.copy(searchResults = results, isSearching = false) }
        }
    }

    private fun loadHome(userInitiated: Boolean = false) {
        homeJob?.cancel()
        val sources = sourceRepository.sources.value.values.toList()
        if (sources.isEmpty()) {
            _uiState.update {
                it.copy(
                    sections = emptyList(),
                    isLoading = false,
                    isRefreshing = false,
                    errorMessage = null,
                )
            }
            return
        }
        homeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = !userInitiated && it.sections.isEmpty(),
                    isRefreshing = userInitiated,
                    errorMessage = null,
                )
            }
            val sections = sources.map { source ->
                async {
                    source.getHome().getOrDefault(emptyList())
                        .map { item -> item.copy(sourceName = source.providerName) }
                        .takeIf { it.isNotEmpty() }
                        ?.let { HomeSection(source.providerName, it) }
                }
            }.awaitAll().filterNotNull()
            _uiState.update {
                it.copy(
                    sections = sections,
                    isLoading = false,
                    isRefreshing = false,
                    errorMessage = if (sections.isEmpty()) "No feeds loaded from active extensions." else null,
                )
            }
        }
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 300L
    }
}
