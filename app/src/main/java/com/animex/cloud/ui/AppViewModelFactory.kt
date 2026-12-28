package com.animex.cloud.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.animex.cloud.di.AppContainer
import com.animex.cloud.ui.detail.DetailViewModel
import com.animex.cloud.ui.extensions.ExtensionsViewModel
import com.animex.cloud.ui.home.HomeViewModel
import com.animex.cloud.ui.library.LibraryViewModel
import com.animex.cloud.ui.settings.SettingsViewModel
import com.animex.cloud.player.PlayerViewModel

class AppViewModelFactory(
    private val container: AppContainer,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
        modelClass.isAssignableFrom(HomeViewModel::class.java) -> HomeViewModel(
            sourceRepository = container.sourceRepository,
            libraryRepository = container.libraryRepository,
        )
        modelClass.isAssignableFrom(DetailViewModel::class.java) -> DetailViewModel(
            sourceRepository = container.sourceRepository,
            libraryRepository = container.libraryRepository,
        )
        modelClass.isAssignableFrom(LibraryViewModel::class.java) -> LibraryViewModel(
            libraryRepository = container.libraryRepository,
        )
        modelClass.isAssignableFrom(ExtensionsViewModel::class.java) -> ExtensionsViewModel(
            sourceRepository = container.sourceRepository,
        )
        modelClass.isAssignableFrom(SettingsViewModel::class.java) -> SettingsViewModel(
            settingsRepository = container.settingsRepository,
            sourceRepository = container.sourceRepository,
        )
        modelClass.isAssignableFrom(PlayerViewModel::class.java) -> PlayerViewModel(
            sourceRepository = container.sourceRepository,
            libraryRepository = container.libraryRepository,
            settingsRepository = container.settingsRepository,
            appScope = container.applicationScope,
            playerManager = container.createPlayerManager(),
        )
        else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    } as T
}
