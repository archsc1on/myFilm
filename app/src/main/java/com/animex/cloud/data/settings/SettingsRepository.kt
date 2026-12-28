package com.animex.cloud.data.settings

import android.content.Context
import com.animex.cloud.core.cloudstream.network.GithubMirror
import com.animex.cloud.core.cloudstream.util.runSuspendCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

data class UserSettings(
    val dynamicColor: Boolean = false,
    val preferExternalPlayer: Boolean = false,
    val subtitleLanguage: String = SettingsRepository.DEFAULT_SUBTITLE_LANGUAGE,
    val githubMirror: String = SettingsRepository.DEFAULT_GITHUB_MIRROR,
)

class SettingsRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<UserSettings> = _settings.asStateFlow()

    fun setDynamicColor(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DYNAMIC_COLOR, enabled).apply()
        _settings.value = _settings.value.copy(dynamicColor = enabled)
    }

    fun setPreferExternalPlayer(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_EXTERNAL_PLAYER, enabled).apply()
        _settings.value = _settings.value.copy(preferExternalPlayer = enabled)
    }

    fun setSubtitleLanguage(language: String) {
        val safeLanguage = language.takeIf { it in SUPPORTED_SUBTITLE_LANGUAGES }
            ?: DEFAULT_SUBTITLE_LANGUAGE
        prefs.edit().putString(KEY_SUBTITLE_LANGUAGE, safeLanguage).apply()
        _settings.value = _settings.value.copy(subtitleLanguage = safeLanguage)
    }

    fun setGithubMirror(mirror: String) {
        prefs.edit().putString(KEY_GITHUB_MIRROR, mirror).apply()
        _settings.value = _settings.value.copy(githubMirror = mirror)
    }

    suspend fun clearCache(): Result<Long> = runSuspendCatching {
        withContext(Dispatchers.IO) {
            var freed = 0L
            appContext.cacheDir.listFiles().orEmpty().forEach { child ->
                val size = child.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
                if (child.deleteRecursively()) freed += size
            }
            freed
        }
    }

    private fun readSettings(): UserSettings = UserSettings(
        dynamicColor = prefs.getBoolean(KEY_DYNAMIC_COLOR, false),
        preferExternalPlayer = prefs.getBoolean(KEY_EXTERNAL_PLAYER, false),
        subtitleLanguage = prefs.getString(KEY_SUBTITLE_LANGUAGE, DEFAULT_SUBTITLE_LANGUAGE)
            ?.takeIf { it in SUPPORTED_SUBTITLE_LANGUAGES }
            ?: DEFAULT_SUBTITLE_LANGUAGE,
        githubMirror = prefs.getString(KEY_GITHUB_MIRROR, DEFAULT_GITHUB_MIRROR)
            ?.let(GithubMirror::parseMirror)
            ?: DEFAULT_GITHUB_MIRROR,
    )

    companion object {
        const val DEFAULT_SUBTITLE_LANGUAGE = "id"
        const val SUBTITLE_OFF = "off"
        const val DEFAULT_GITHUB_MIRROR = "https://ghproxy.net/"
        val SUPPORTED_SUBTITLE_LANGUAGES = listOf("id", "en", SUBTITLE_OFF)
        private const val PREFS_NAME = "animex_settings"
        private const val KEY_DYNAMIC_COLOR = "dynamic_color"
        private const val KEY_EXTERNAL_PLAYER = "external_player"
        private const val KEY_SUBTITLE_LANGUAGE = "subtitle_language"
        private const val KEY_GITHUB_MIRROR = "github_mirror"
    }
}
