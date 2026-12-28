package com.animex.cloud

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.animex.cloud.ui.AppNavigation
import com.animex.cloud.ui.theme.AnimeXTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app is dark-first regardless of system theme, so system bar icons stay light.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        val container = (application as AnimeXApp).container
        setContent {
            val settings by container.settingsRepository.settings.collectAsStateWithLifecycle()
            AnimeXTheme(dynamicColor = settings.dynamicColor) {
                AppNavigation(container)
            }
        }
    }
}
