@file:OptIn(ExperimentalMaterial3Api::class)

package com.animex.cloud.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.animex.cloud.data.db.HistoryEntity
import com.animex.cloud.data.db.LibraryEntity
import com.animex.cloud.di.AppContainer
import com.animex.cloud.ui.AppViewModelFactory
import com.animex.cloud.ui.components.EmptyState
import com.animex.cloud.ui.components.PosterImage
import com.animex.cloud.ui.util.formatDurationMs
import com.animex.cloud.ui.util.progressFraction

@Composable
fun LibraryRoute(
    container: AppContainer,
    onOpenDetail: (sourceName: String, url: String) -> Unit,
) {
    val viewModel: LibraryViewModel = viewModel(factory = AppViewModelFactory(container))
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LibraryScreen(
        state = state,
        onSelectTab = viewModel::selectTab,
        onOpenDetail = onOpenDetail,
        onRemoveHistory = viewModel::removeHistory,
        onClearHistory = viewModel::clearHistory,
    )
}

@Composable
fun LibraryScreen(
    state: LibraryUiState,
    onSelectTab: (Int) -> Unit,
    onOpenDetail: (sourceName: String, url: String) -> Unit,
    onRemoveHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Text(
            text = "Library",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
        )
        TabRow(
            selectedTabIndex = state.selectedTab,
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.primary,
        ) {
            Tab(
                selected = state.selectedTab == 0,
                onClick = { onSelectTab(0) },
                text = { Text("Collection") },
            )
            Tab(
                selected = state.selectedTab == 1,
                onClick = { onSelectTab(1) },
                text = { Text("History") },
            )
        }
        if (state.selectedTab == 0) {
            CollectionTab(
                favorites = state.favorites,
                onOpenDetail = onOpenDetail,
                modifier = Modifier.weight(1f),
            )
        } else {
            HistoryTab(
                history = state.history,
                onOpenDetail = onOpenDetail,
                onRemoveHistory = onRemoveHistory,
                onClearHistory = onClearHistory,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun CollectionTab(
    favorites: List<LibraryEntity>,
    onOpenDetail: (sourceName: String, url: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (favorites.isEmpty()) {
        EmptyState(
            icon = Icons.Filled.FavoriteBorder,
            title = "Your collection is empty",
            message = "Tap Save on any title and it will be waiting for you here.",
            modifier = modifier.padding(top = 24.dp),
        )
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 132.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(items = favorites, key = { it.url }) { entry ->
            LibraryCard(
                entry = entry,
                onClick = { onOpenDetail(entry.sourceName, entry.url) },
            )
        }
    }
}

@Composable
private fun LibraryCard(
    entry: LibraryEntity,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        PosterImage(
            url = entry.posterUrl,
            contentDescription = entry.title,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f),
            cornerRadius = 12.dp,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = entry.title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = entry.sourceName,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HistoryTab(
    history: List<HistoryEntity>,
    onOpenDetail: (sourceName: String, url: String) -> Unit,
    onRemoveHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (history.isEmpty()) {
        EmptyState(
            icon = Icons.Filled.FavoriteBorder,
            title = "No watch history yet",
            message = "Episodes you play will show up here with your progress.",
            modifier = modifier.padding(top = 24.dp),
        )
        return
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${history.size} watched",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onClearHistory) {
                Text("Clear history")
            }
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(items = history, key = { it.episodeUrl }) { entry ->
                HistoryRow(
                    entry = entry,
                    onClick = { onOpenDetail(entry.sourceName, entry.mediaUrl) },
                    onRemove = { onRemoveHistory(entry.episodeUrl) },
                )
            }
        }
    }
}

@Composable
private fun HistoryRow(
    entry: HistoryEntity,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        PosterImage(
            url = entry.posterUrl,
            contentDescription = entry.mediaTitle,
            modifier = Modifier
                .width(64.dp)
                .height(92.dp),
            cornerRadius = 8.dp,
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = entry.mediaTitle,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = entry.episodeTitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            val fraction = progressFraction(entry.positionMs, entry.durationMs)
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            Text(
                text = "${(fraction * 100).toInt()}% - ${formatDurationMs(entry.positionMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onRemove) {
            Icon(
                imageVector = Icons.Filled.Delete,
                contentDescription = "Remove from history",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
