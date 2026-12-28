package com.animex.cloud.ui.settings

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.animex.cloud.BuildConfig
import com.animex.cloud.di.AppContainer
import com.animex.cloud.ui.AppViewModelFactory
import com.animex.cloud.ui.components.Pill
import com.animex.cloud.ui.components.ScreenHeader

@Composable
fun SettingsRoute(
    container: AppContainer,
    onManageRepositories: () -> Unit,
) {
    val viewModel: SettingsViewModel = viewModel(factory = AppViewModelFactory(container))
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SettingsScreen(
        state = state,
        onDynamicColorChange = viewModel::setDynamicColor,
        onPreferExternalChange = viewModel::setPreferExternalPlayer,
        onSubtitleLanguageChange = viewModel::setSubtitleLanguage,
        onGithubMirrorChange = viewModel::setGithubMirror,
        onClearCache = viewModel::clearCache,
        onManageRepositories = onManageRepositories,
    )
}

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onDynamicColorChange: (Boolean) -> Unit,
    onPreferExternalChange: (Boolean) -> Unit,
    onSubtitleLanguageChange: (String) -> Unit,
    onGithubMirrorChange: (String) -> Unit,
    onClearCache: () -> Unit,
    onManageRepositories: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings = state.settings
    val supportsDynamicColor = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "settings_header") {
            ScreenHeader(
                title = "Settings",
                subtitle = "Player, appearance, network and storage",
            )
        }

        item(key = "settings_appearance") {
            SettingsSection(title = "Appearance") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Dynamic color",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (supportsDynamicColor) {
                                "Tint the app from your wallpaper using Material You."
                            } else {
                                "Requires Android 12 or newer. The earth-tone palette stays active."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Switch(
                        checked = settings.dynamicColor && supportsDynamicColor,
                        onCheckedChange = onDynamicColorChange,
                        enabled = supportsDynamicColor,
                    )
                }
            }
        }

        item(key = "settings_playback") {
            SettingsSection(title = "Playback") {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Default player",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Pill(
                                text = "Internal",
                                selected = !settings.preferExternalPlayer,
                                onClick = { onPreferExternalChange(false) },
                            )
                            Pill(
                                text = "External",
                                selected = settings.preferExternalPlayer,
                                onClick = { onPreferExternalChange(true) },
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Subtitle language",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SUBTITLE_OPTIONS.forEach { (code, label) ->
                                Pill(
                                    text = label,
                                    selected = settings.subtitleLanguage == code,
                                    onClick = { onSubtitleLanguageChange(code) },
                                )
                            }
                        }
                        Text(
                            text = "Applied automatically when matching subtitles are available.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        item(key = "settings_network") {
            SettingsSection(title = "Extensions network") {
                GithubMirrorSetting(
                    current = settings.githubMirror,
                    errorMessage = state.githubMirrorError,
                    onSave = onGithubMirrorChange,
                )
            }
        }

        item(key = "settings_storage") {
            SettingsSection(title = "Storage & extensions") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onManageRepositories)
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Manage repositories",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "${state.repositoryCount} repositories configured",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !state.isClearingCache, onClick = onClearCache)
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Clear cache",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = state.cacheMessage ?: "Remove temporary images and downloads",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (state.isClearingCache) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        item(key = "settings_about") {
            SettingsSection(title = "About") {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "AnimeX Cloud",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Version ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Extensions are downloaded from repositories you add and run locally on this device. Install only from sources you trust.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(content = content)
        }
    }
}

@Composable
private fun GithubMirrorSetting(
    current: String,
    errorMessage: String?,
    onSave: (String) -> Unit,
) {
    var input by rememberSaveable(current) { mutableStateOf(current) }
    Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "GitHub mirror / CDN",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "Used to fetch repository JSON and plugin files hosted on GitHub. Pick a preset, enter a custom mirror, or use Direct to connect to GitHub without a mirror. Mirrors are third-party services; plugin files are still checked against their SHA-256 hash when available.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MIRROR_PRESETS.forEach { (label, value) ->
                Pill(
                    text = label,
                    selected = current == value,
                    onClick = { onSave(value) },
                )
            }
        }
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Mirror base URL") },
            placeholder = { Text("https://ghproxy.net/") },
            isError = errorMessage != null,
            shape = RoundedCornerShape(12.dp),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(
                onDone = { if (input.trim() != current) onSave(input) },
            ),
        )
        if (errorMessage != null) {
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Button(
            onClick = { onSave(input) },
            enabled = input.trim() != current,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Text("Save mirror")
        }
    }
}

private val MIRROR_PRESETS = listOf(
    "ghproxy.net" to "https://ghproxy.net/",
    "gh-proxy.com" to "https://gh-proxy.com/",
    "jsDelivr" to "https://cdn.jsdelivr.net",
    "Direct" to "",
)

private val SUBTITLE_OPTIONS = listOf(
    "id" to "Indonesian",
    "en" to "English",
    "off" to "Off",
)
