@file:OptIn(ExperimentalMaterial3Api::class)

package com.animex.cloud.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.animex.cloud.core.cloudstream.MediaItem
import com.animex.cloud.data.db.HistoryEntity
import com.animex.cloud.di.AppContainer
import com.animex.cloud.ui.AppViewModelFactory
import com.animex.cloud.ui.components.EmptyState
import com.animex.cloud.ui.components.LoadingState
import com.animex.cloud.ui.components.MediaCard
import com.animex.cloud.ui.components.PosterImage
import com.animex.cloud.ui.components.SectionTitle
import com.animex.cloud.ui.util.progressFraction

@Composable
fun HomeRoute(
    container: AppContainer,
    onOpenDetail: (sourceName: String, url: String) -> Unit,
) {
    val viewModel: HomeViewModel = viewModel(factory = AppViewModelFactory(container))
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HomeScreen(
        state = state,
        onQueryChange = viewModel::onQueryChange,
        onRefresh = viewModel::refresh,
        onOpenDetail = onOpenDetail,
    )
}

@Composable
fun HomeScreen(
    state: HomeUiState,
    onQueryChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenDetail: (sourceName: String, url: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "home_header") {
            HomeHeader(
                query = state.query,
                isRefreshing = state.isRefreshing,
                isSearching = state.isSearching,
                onQueryChange = onQueryChange,
                onRefresh = onRefresh,
            )
        }

        if (state.query.isNotBlank()) {
            when {
                state.isSearching && state.searchResults.isEmpty() -> item(key = "search_loading") {
                    LoadingState()
                }
                state.searchResults.isEmpty() -> item(key = "search_empty") {
                    EmptyState(
                        icon = Icons.Filled.Search,
                        title = "No matches",
                        message = if (state.activeSourceCount == 0) {
                            "Install an extension first, then search across all of them from here."
                        } else {
                            "No extension returned a result for \"${state.query.trim()}\"."
                        },
                    )
                }
                else -> items(
                    items = state.searchResults,
                    key = { "search_${it.sourceName}_${it.url}" },
                ) { item ->
                    SearchResultRow(
                        item = item,
                        onClick = { onOpenDetail(item.sourceName, item.url) },
                    )
                }
            }
        } else {
            if (state.continueWatching.isNotEmpty()) {
                item(key = "continue_title") {
                    SectionTitle(
                        title = "Continue Watching",
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
                item(key = "continue_row") {
                    ContinueWatchingRow(
                        entries = state.continueWatching,
                        onOpenDetail = onOpenDetail,
                    )
                }
            }

            when {
                state.activeSourceCount == 0 -> item(key = "home_no_sources") {
                    EmptyState(
                        icon = Icons.Filled.Build,
                        title = "No extensions yet",
                        message = "Add a CloudStream repository in the Extensions tab and install an extension to start browsing.",
                    )
                }
                state.sections.isEmpty() && state.isLoading -> item(key = "home_loading") {
                    LoadingState()
                }
                state.sections.isEmpty() -> item(key = "home_empty") {
                    EmptyState(
                        icon = Icons.Filled.Warning,
                        title = "Nothing to show",
                        message = state.errorMessage
                            ?: "No feeds loaded from active extensions. Pull refresh to try again.",
                    )
                }
                else -> state.sections.forEach { section ->
                    item(key = "section_title_${section.sourceName}") {
                        SectionTitle(
                            title = section.sourceName,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                    item(key = "section_row_${section.sourceName}") {
                        MediaRow(mediaItems = section.items, onOpenDetail = onOpenDetail)
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeHeader(
    query: String,
    isRefreshing: Boolean,
    isSearching: Boolean,
    onQueryChange: (String) -> Unit,
    onRefresh: () -> Unit,
) {
    Column(modifier = Modifier.padding(top = 8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "AnimeX",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "Discover across your extensions",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onRefresh, enabled = !isRefreshing) {
                if (isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Refresh feed",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .height(52.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search anime, donghua, movies...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (isSearching) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                if (query.isNotEmpty()) {
                    IconButton(
                        onClick = { onQueryChange("") },
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Clear,
                            contentDescription = "Clear search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContinueWatchingRow(
    entries: List<HistoryEntity>,
    onOpenDetail: (sourceName: String, url: String) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(items = entries, key = { it.episodeUrl }) { entry ->
            ContinueWatchingCard(
                entry = entry,
                onClick = { onOpenDetail(entry.sourceName, entry.mediaUrl) },
            )
        }
    }
}

@Composable
private fun ContinueWatchingCard(
    entry: HistoryEntity,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(220.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        PosterImage(
            url = entry.posterUrl,
            contentDescription = entry.mediaTitle,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f),
            cornerRadius = 12.dp,
        )
        Spacer(modifier = Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { progressFraction(entry.positionMs, entry.durationMs) },
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp)),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = entry.mediaTitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = entry.episodeTitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MediaRow(
    mediaItems: List<MediaItem>,
    onOpenDetail: (sourceName: String, url: String) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(items = mediaItems, key = { it.url }) { item ->
            MediaCard(
                item = item,
                onClick = { onOpenDetail(item.sourceName, item.url) },
            )
        }
    }
}

@Composable
private fun SearchResultRow(
    item: MediaItem,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PosterImage(
            url = item.posterUrl,
            contentDescription = item.title,
            modifier = Modifier
                .width(56.dp)
                .height(84.dp),
            cornerRadius = 8.dp,
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = item.sourceName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
