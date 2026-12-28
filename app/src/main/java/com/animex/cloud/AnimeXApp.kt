package com.animex.cloud

import android.app.Application
import com.animex.cloud.di.AppContainer
import kotlinx.coroutines.launch

class AnimeXApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.applicationScope.launch {
            container.sourceRepository.restoreInstalledPlugins()
        }
    }
}
