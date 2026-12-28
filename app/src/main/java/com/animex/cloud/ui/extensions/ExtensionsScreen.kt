@file:OptIn(ExperimentalMaterial3Api::class)

package com.animex.cloud.ui.extensions

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.animex.cloud.core.cloudstream.plugin.PluginInfo
import com.animex.cloud.data.db.ExtensionEntity
import com.animex.cloud.data.db.InstalledPluginEntity
import com.animex.cloud.di.AppContainer
import com.animex.cloud.ui.AppViewModelFactory
import com.animex.cloud.ui.components.EmptyState
import com.animex.cloud.ui.components.ScreenHeader
import com.animex.cloud.ui.components.SectionTitle
import java.util.Locale

@Composable
fun ExtensionsRoute(container: AppContainer) {
    val viewModel: ExtensionsViewModel = viewModel(factory = AppViewModelFactory(container))
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ExtensionsScreen(
        state = state,
        onRepoUrlChange = viewModel::onRepoUrlChange,
        onAddRepository = viewModel::addRepository,
        onRefreshCatalog = viewModel::refreshCatalog,
        onRemoveRepository = viewModel::removeRepository,
        onInstallPlugin = viewModel::installPlugin,
        onUninstallPlugin = viewModel::uninstallPlugin,
        onDismissMessage = viewModel::consumeMessage,
    )
}

@Composable
fun ExtensionsScreen(
    state: ExtensionsUiState,
    onRepoUrlChange: (String) -> Unit,
    onAddRepository: () -> Unit,
    onRefreshCatalog: (String) -> Unit,
    onRemoveRepository: (String) -> Unit,
    onInstallPlugin: (repoUrl: String, plugin: PluginInfo) -> Unit,
    onUninstallPlugin: (pluginId: String) -> Unit,
    onDismissMessage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val message = state.message
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "extensions_header") {
            ScreenHeader(
                title = "Extensions",
                subtitle = "CloudStream plugin repositories",
            )
        }

        if (message != null) {
            item(key = "extensions_message") {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 16.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 8.dp),
                        )
                        IconButton(onClick = onDismissMessage) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Dismiss message",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        item(key = "add_repository") {
            AddRepoCard(
                url = state.repoUrlInput,
                isAdding = state.isAddingRepo,
                errorMessage = state.addRepoError,
                onUrlChange = onRepoUrlChange,
                onAdd = onAddRepository,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        if (state.installed.isNotEmpty()) {
            item(key = "installed_title") {
                SectionTitle(
                    title = "Installed (${state.installed.size})",
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            items(items = state.installed, key = { "installed_${it.id}" }) { plugin ->
                InstalledPluginRow(
                    plugin = plugin,
                    isUninstalling = plugin.id in state.pendingUninstallIds,
                    onUninstall = { onUninstallPlugin(plugin.id) },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }

        if (state.repos.isEmpty()) {
            item(key = "no_repositories") {
                EmptyState(
                    icon = Icons.Filled.Build,
                    title = "No repositories yet",
                    message = "Add a CloudStream repo JSON URL above to browse and install extensions.",
                )
            }
        }

        state.repos.forEach { repo ->
            val catalog = state.catalogs[repo.repoUrl]
            item(key = "repo_header_${repo.repoUrl}") {
                RepoHeader(
                    repo = repo,
                    isLoading = catalog?.isLoading == true,
                    onRefresh = { onRefreshCatalog(repo.repoUrl) },
                    onRemove = { onRemoveRepository(repo.repoUrl) },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            if (catalog == null || (catalog.isLoading && catalog.plugins.isEmpty())) {
                item(key = "repo_loading_${repo.repoUrl}") {
                    LoadingRow()
                }
            } else if (catalog.errorMessage != null && catalog.plugins.isEmpty()) {
                item(key = "repo_error_${repo.repoUrl}") {
                    RepoError(
                        message = catalog.errorMessage,
                        onRetry = { onRefreshCatalog(repo.repoUrl) },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            } else if (catalog.plugins.isEmpty()) {
                item(key = "repo_empty_${repo.repoUrl}") {
                    Text(
                        text = "This repository has no plugins.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            } else {
                items(
                    items = catalog.plugins,
                    key = { "plugin_${repo.repoUrl}_${it.downloadUrl}" },
                ) { plugin ->
                    val installedPlugin = state.installed.firstOrNull {
                        it.repoUrl == repo.repoUrl && it.name == plugin.name
                    } ?: state.installed.firstOrNull { it.name == plugin.name }
                    PluginRow(
                        plugin = plugin,
                        installed = installedPlugin,
                        isInstalling = plugin.downloadUrl in state.pendingInstallUrls,
                        isUninstalling = installedPlugin?.id?.let { it in state.pendingUninstallIds } == true,
                        onInstall = { onInstallPlugin(repo.repoUrl, plugin) },
                        onUninstall = { installedPlugin?.let { onUninstallPlugin(it.id) } },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AddRepoCard(
    url: String,
    isAdding: Boolean,
    errorMessage: String?,
    onUrlChange: (String) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Add repository",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            OutlinedTextField(
                value = url,
                onValueChange = onUrlChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Repository JSON URL") },
                placeholder = { Text("https://example.com/repo.json") },
                isError = errorMessage != null,
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = { if (url.isNotBlank() && !isAdding) onAdd() },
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
                onClick = onAdd,
                enabled = url.isNotBlank() && !isAdding,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                if (isAdding) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                } else {
                    Text("Add repository")
                }
            }
        }
    }
}

@Composable
private fun RepoHeader(
    repo: ExtensionEntity,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = repo.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = repo.repoUrl,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onRefresh, enabled = !isLoading) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Refresh repository",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = "Remove repository",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun InstalledPluginRow(
    plugin: InstalledPluginEntity,
    isUninstalling: Boolean,
    onUninstall: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = plugin.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "v${plugin.version} - ${plugin.repoUrl}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            if (isUninstalling) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(8.dp)
                        .size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                TextButton(onClick = onUninstall) {
                    Text("Uninstall", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun PluginRow(
    plugin: PluginInfo,
    installed: InstalledPluginEntity?,
    isInstalling: Boolean,
    isUninstalling: Boolean,
    onInstall: () -> Unit,
    onUninstall: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = plugin.description
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (plugin.iconUrl != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(plugin.iconUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Build,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = plugin.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!description.isNullOrBlank()) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val meta = buildList {
                    add("v${plugin.version}")
                    if (plugin.authors.isNotEmpty()) {
                        add(plugin.authors.joinToString(", ").take(40))
                    }
                    plugin.language?.takeIf { it.isNotBlank() }?.let { add(it.uppercase(Locale.ROOT)) }
                }.joinToString(" - ")
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            when {
                isInstalling -> CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
                installed == null -> FilledTonalButton(
                    onClick = onInstall,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                ) {
                    Text("Install")
                }
                plugin.version > installed.version -> FilledTonalButton(
                    onClick = onInstall,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                ) {
                    Text("Update")
                }
                else -> Column(horizontalAlignment = Alignment.End) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Installed",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                    TextButton(
                        onClick = onUninstall,
                        enabled = !isUninstalling,
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text(
                            text = if (isUninstalling) "Removing..." else "Uninstall",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadingRow() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(24.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun RepoError(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
        TextButton(onClick = onRetry, contentPadding = PaddingValues(horizontal = 8.dp)) {
            Text("Try again")
        }
    }
}
