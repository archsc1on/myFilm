package com.animex.cloud.data.repository

import com.animex.cloud.core.cloudstream.MainApiSourceWrapper
import com.animex.cloud.core.cloudstream.SourceRegistry
import com.animex.cloud.core.cloudstream.SourceWrapper
import com.animex.cloud.core.cloudstream.network.UrlValidator
import com.animex.cloud.core.cloudstream.plugin.LoadedPlugin
import com.animex.cloud.core.cloudstream.plugin.PluginInfo
import com.animex.cloud.core.cloudstream.plugin.PluginManager
import com.animex.cloud.core.cloudstream.plugin.PluginRepository
import com.animex.cloud.core.cloudstream.util.runSuspendCatching
import com.animex.cloud.data.db.ExtensionDao
import com.animex.cloud.data.db.ExtensionEntity
import com.animex.cloud.data.db.InstalledPluginEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

class SourceRepository(
    private val pluginManager: PluginManager,
    private val pluginRepository: PluginRepository,
    private val extensionDao: ExtensionDao,
    private val registry: SourceRegistry,
) {
    val sources: StateFlow<Map<String, SourceWrapper>> = registry.sources
    val repositories: Flow<List<ExtensionEntity>> = extensionDao.observeRepos()
    val installedPlugins: Flow<List<InstalledPluginEntity>> = extensionDao.observeInstalledPlugins()

    suspend fun restoreInstalledPlugins(): Result<Unit> = runSuspendCatching {
        withContext(Dispatchers.IO) {
            registry.clear()
            extensionDao.getInstalledPlugins().forEach { record ->
                pluginManager.load(record.fileName, record.id, record.name, record.version)
                    .onSuccess { loaded -> registerWrappers(loaded) }
            }
        }
    }

    suspend fun addRepository(rawUrl: String): Result<ExtensionEntity> = runSuspendCatching {
        val parsed = UrlValidator.parseHttps(rawUrl)
            ?: throw IllegalArgumentException("Repository URL must use https")
        val manifest = pluginRepository.fetchManifest(parsed.toString()).getOrThrow()
        val resolved = UrlValidator.parseHttps(manifest.resolvedUrl) ?: parsed
        val entity = ExtensionEntity(
            repoUrl = resolved.toString(),
            name = manifest.name.ifBlank { parsed.host },
            addedAt = System.currentTimeMillis(),
        )
        extensionDao.upsertRepo(entity)
        entity
    }

    suspend fun removeRepository(repoUrl: String): Result<Unit> = runSuspendCatching {
        extensionDao.deleteRepo(repoUrl)
    }

    suspend fun fetchPlugins(repoUrl: String): Result<List<PluginInfo>> =
        pluginRepository.fetchManifest(repoUrl).map { it.plugins }

    suspend fun installPlugin(rawRepoUrl: String, plugin: PluginInfo): Result<List<SourceWrapper>> =
        runSuspendCatching {
            val repoUrl = UrlValidator.parseHttps(rawRepoUrl)?.toString()
                ?: throw IllegalArgumentException("Repository URL must use https")
            val loaded = pluginManager.install(plugin).getOrThrow()
            extensionDao.upsertPlugin(
                InstalledPluginEntity(
                    id = loaded.id,
                    name = loaded.name,
                    version = loaded.version,
                    repoUrl = repoUrl,
                    fileName = loaded.file.name,
                    installedAt = System.currentTimeMillis(),
                ),
            )
            registry.unregisterPlugin(loaded.id)
            registerWrappers(loaded)
        }

    suspend fun uninstallPlugin(pluginId: String): Result<Unit> = runSuspendCatching {
        registry.unregisterPlugin(pluginId)
        pluginManager.delete(pluginId).getOrThrow()
        extensionDao.deletePlugin(pluginId)
    }

    private fun registerWrappers(loaded: LoadedPlugin): List<SourceWrapper> {
        val wrappers = pluginManager.instantiateMainApis(loaded).map { api ->
            MainApiSourceWrapper(api, pluginId = loaded.id)
        }
        wrappers.forEach(registry::register)
        return wrappers
    }
}
