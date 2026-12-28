package com.animex.cloud.ui.extensions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.animex.cloud.core.cloudstream.plugin.PluginInfo
import com.animex.cloud.data.db.ExtensionEntity
import com.animex.cloud.data.db.InstalledPluginEntity
import com.animex.cloud.data.repository.SourceRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RepoCatalogState(
    val repoUrl: String,
    val plugins: List<PluginInfo> = emptyList(),
    val isLoading: Boolean = false,
    val loaded: Boolean = false,
    val errorMessage: String? = null,
)

data class ExtensionsUiState(
    val repos: List<ExtensionEntity> = emptyList(),
    val installed: List<InstalledPluginEntity> = emptyList(),
    val repoUrlInput: String = "",
    val isAddingRepo: Boolean = false,
    val addRepoError: String? = null,
    val catalogs: Map<String, RepoCatalogState> = emptyMap(),
    val pendingInstallUrls: Set<String> = emptySet(),
    val pendingUninstallIds: Set<String> = emptySet(),
    val message: String? = null,
)

class ExtensionsViewModel(
    private val sourceRepository: SourceRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(ExtensionsUiState())
    val uiState: StateFlow<ExtensionsUiState> = _uiState.asStateFlow()

    private val catalogJobs = mutableMapOf<String, Job>()

    init {
        viewModelScope.launch {
            sourceRepository.repositories.collect { repos ->
                val activeUrls = repos.map { it.repoUrl }.toSet()
                _uiState.update { state ->
                    state.copy(
                        repos = repos,
                        catalogs = state.catalogs.filterKeys { it in activeUrls },
                    )
                }
                repos.forEach { repo -> loadCatalog(repo.repoUrl, force = false) }
            }
        }
        viewModelScope.launch {
            sourceRepository.installedPlugins.collect { installed ->
                _uiState.update { it.copy(installed = installed) }
            }
        }
    }

    fun onRepoUrlChange(value: String) {
        _uiState.update { it.copy(repoUrlInput = value, addRepoError = null) }
    }

    fun addRepository() {
        val state = _uiState.value
        val raw = state.repoUrlInput.trim()
        if (raw.isEmpty() || state.isAddingRepo) return
        _uiState.update { it.copy(isAddingRepo = true, addRepoError = null) }
        viewModelScope.launch {
            sourceRepository.addRepository(raw)
                .onSuccess {
                    _uiState.update { current ->
                        current.copy(
                            isAddingRepo = false,
                            repoUrlInput = "",
                            addRepoError = null,
                            message = "Repository added",
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update { current ->
                        current.copy(
                            isAddingRepo = false,
                            addRepoError = error.message ?: "Could not load that repository.",
                        )
                    }
                }
        }
    }

    fun refreshCatalog(repoUrl: String) {
        loadCatalog(repoUrl, force = true)
    }

    fun removeRepository(repoUrl: String) {
        catalogJobs.remove(repoUrl)?.cancel()
        viewModelScope.launch {
            sourceRepository.removeRepository(repoUrl)
                .onSuccess {
                    _uiState.update { state ->
                        state.copy(
                            catalogs = state.catalogs - repoUrl,
                            message = "Repository removed",
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update { state ->
                        state.copy(message = error.message ?: "Failed to remove repository.")
                    }
                }
        }
    }

    fun installPlugin(repoUrl: String, plugin: PluginInfo) {
        val key = plugin.downloadUrl
        if (key in _uiState.value.pendingInstallUrls) return
        _uiState.update { it.copy(pendingInstallUrls = it.pendingInstallUrls + key, message = null) }
        viewModelScope.launch {
            sourceRepository.installPlugin(repoUrl, plugin)
                .onSuccess {
                    _uiState.update { state ->
                        state.copy(
                            pendingInstallUrls = state.pendingInstallUrls - key,
                            message = "${plugin.name} installed",
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update { state ->
                        state.copy(
                            pendingInstallUrls = state.pendingInstallUrls - key,
                            message = error.message ?: "Failed to install ${plugin.name}.",
                        )
                    }
                }
        }
    }

    fun uninstallPlugin(pluginId: String) {
        if (pluginId in _uiState.value.pendingUninstallIds) return
        _uiState.update { it.copy(pendingUninstallIds = it.pendingUninstallIds + pluginId, message = null) }
        viewModelScope.launch {
            sourceRepository.uninstallPlugin(pluginId)
                .onSuccess {
                    _uiState.update { state ->
                        state.copy(
                            pendingUninstallIds = state.pendingUninstallIds - pluginId,
                            message = "Plugin uninstalled",
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update { state ->
                        state.copy(
                            pendingUninstallIds = state.pendingUninstallIds - pluginId,
                            message = error.message ?: "Failed to uninstall plugin.",
                        )
                    }
                }
        }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }

    private fun loadCatalog(repoUrl: String, force: Boolean) {
        val current = _uiState.value.catalogs[repoUrl]
        if (current?.isLoading == true) return
        if (!force && current?.loaded == true) return
        catalogJobs[repoUrl]?.cancel()
        _uiState.update { state ->
            val previous = state.catalogs[repoUrl]
            state.copy(
                catalogs = state.catalogs + (
                    repoUrl to (previous ?: RepoCatalogState(repoUrl)).copy(
                        isLoading = true,
                        errorMessage = null,
                    )
                    ),
            )
        }
        catalogJobs[repoUrl] = viewModelScope.launch {
            sourceRepository.fetchPlugins(repoUrl)
                .onSuccess { plugins ->
                    _uiState.update { state ->
                        state.copy(
                            catalogs = state.catalogs + (
                                repoUrl to RepoCatalogState(
                                    repoUrl = repoUrl,
                                    plugins = plugins,
                                    isLoading = false,
                                    loaded = true,
                                    errorMessage = null,
                                )
                                ),
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update { state ->
                        val previous = state.catalogs[repoUrl]
                        state.copy(
                            catalogs = state.catalogs + (
                                repoUrl to RepoCatalogState(
                                    repoUrl = repoUrl,
                                    plugins = previous?.plugins.orEmpty(),
                                    isLoading = false,
                                    loaded = false,
                                    errorMessage = error.message ?: "Failed to load repository.",
                                )
                                ),
                        )
                    }
                }
        }
    }
}
