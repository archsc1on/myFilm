package com.animex.cloud.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.animex.cloud.data.db.HistoryEntity
import com.animex.cloud.data.db.LibraryEntity
import com.animex.cloud.data.repository.LibraryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LibraryUiState(
    val favorites: List<LibraryEntity> = emptyList(),
    val history: List<HistoryEntity> = emptyList(),
    val selectedTab: Int = 0,
)

class LibraryViewModel(
    private val libraryRepository: LibraryRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            libraryRepository.favorites.collect { favorites ->
                _uiState.update { it.copy(favorites = favorites) }
            }
        }
        viewModelScope.launch {
            libraryRepository.history.collect { history ->
                _uiState.update { it.copy(history = history) }
            }
        }
    }

    fun selectTab(index: Int) {
        _uiState.update { it.copy(selectedTab = index) }
    }

    fun removeHistory(episodeUrl: String) {
        viewModelScope.launch {
            libraryRepository.removeHistory(episodeUrl)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            libraryRepository.clearHistory()
        }
    }
}
