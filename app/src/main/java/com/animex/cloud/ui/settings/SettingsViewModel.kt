package com.animex.cloud.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.animex.cloud.core.cloudstream.network.GithubMirror
import com.animex.cloud.data.repository.SourceRepository
import com.animex.cloud.data.settings.SettingsRepository
import com.animex.cloud.data.settings.UserSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

data class SettingsUiState(
    val settings: UserSettings = UserSettings(),
    val repositoryCount: Int = 0,
    val cacheMessage: String? = null,
    val isClearingCache: Boolean = false,
    val githubMirrorError: String? = null,
)

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    sourceRepository: SourceRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SettingsUiState(settings = settingsRepository.settings.value))
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                _uiState.update { it.copy(settings = settings) }
            }
        }
        viewModelScope.launch {
            sourceRepository.repositories.collect { repos ->
                _uiState.update { it.copy(repositoryCount = repos.size) }
            }
        }
    }

    fun setDynamicColor(enabled: Boolean) {
        settingsRepository.setDynamicColor(enabled)
    }

    fun setPreferExternalPlayer(enabled: Boolean) {
        settingsRepository.setPreferExternalPlayer(enabled)
    }

    fun setSubtitleLanguage(language: String) {
        settingsRepository.setSubtitleLanguage(language)
    }

    fun setGithubMirror(raw: String) {
        val normalized = GithubMirror.parseMirror(raw)
        if (normalized == null) {
            _uiState.update {
                it.copy(githubMirrorError = "Enter an https:// URL, or leave empty for a direct connection.")
            }
            return
        }
        settingsRepository.setGithubMirror(normalized)
        _uiState.update { it.copy(githubMirrorError = null) }
    }

    fun clearCache() {
        if (_uiState.value.isClearingCache) return
        _uiState.update { it.copy(isClearingCache = true, cacheMessage = null) }
        viewModelScope.launch {
            settingsRepository.clearCache()
                .onSuccess { bytes ->
                    _uiState.update {
                        it.copy(isClearingCache = false, cacheMessage = "Cleared ${formatBytes(bytes)}")
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isClearingCache = false,
                            cacheMessage = error.message ?: "Could not clear cache.",
                        )
                    }
                }
        }
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
        bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024f)
        else -> "$bytes B"
    }
}
