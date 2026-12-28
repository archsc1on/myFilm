package com.animex.cloud.di

import android.content.Context
import com.animex.cloud.core.cloudstream.SourceRegistry
import com.animex.cloud.core.cloudstream.network.SecureHttpClient
import com.animex.cloud.core.cloudstream.plugin.PluginManager
import com.animex.cloud.core.cloudstream.plugin.PluginRepository
import com.animex.cloud.data.db.AppDatabase
import com.animex.cloud.data.repository.LibraryRepository
import com.animex.cloud.data.repository.SourceRepository
import com.animex.cloud.data.settings.SettingsRepository
import com.animex.cloud.player.PlayerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    // Process-lifetime scope for work that must outlive a screen (plugin restore, final progress save).
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val settingsRepository: SettingsRepository by lazy { SettingsRepository(appContext) }
    val httpClient: SecureHttpClient by lazy { SecureHttpClient() }
    val pluginRepository: PluginRepository by lazy {
        PluginRepository(httpClient) { settingsRepository.settings.value.githubMirror }
    }
    val pluginManager: PluginManager by lazy {
        PluginManager(appContext, httpClient) { settingsRepository.settings.value.githubMirror }
    }
    val sourceRegistry: SourceRegistry by lazy { SourceRegistry() }
    val database: AppDatabase by lazy { AppDatabase.create(appContext) }
    val libraryRepository: LibraryRepository by lazy {
        LibraryRepository(database.libraryDao(), database.historyDao())
    }
    val sourceRepository: SourceRepository by lazy {
        SourceRepository(pluginManager, pluginRepository, database.extensionDao(), sourceRegistry)
    }

    // Each player session owns its ExoPlayer instance; it is released when the player screen leaves.
    fun createPlayerManager(): PlayerManager = PlayerManager(appContext)
}
