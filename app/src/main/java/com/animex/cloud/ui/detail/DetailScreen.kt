@file:OptIn(ExperimentalMaterial3Api::class)

package com.animex.cloud.ui.detail

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.animex.cloud.core.cloudstream.Episode
import com.animex.cloud.core.cloudstream.MediaDetail
import com.animex.cloud.core.cloudstream.VideoLink
import com.animex.cloud.di.AppContainer
import com.animex.cloud.ui.AppViewModelFactory
import com.animex.cloud.ui.components.EmptyState
import com.animex.cloud.ui.components.LoadingState
import com.animex.cloud.ui.components.MetaPill
import com.animex.cloud.ui.components.Pill
import com.animex.cloud.ui.components.PosterImage
import com.animex.cloud.ui.util.formatDurationMs
import com.animex.cloud.ui.util.progressFraction
import java.util.Locale

@Composable
fun DetailRoute(
    container: AppContainer,
    sourceName: String,
    mediaUrl: String,
    onBack: () -> Unit,
    onPlayEpisode: (Episode) -> Unit,
) {
    val viewModel: DetailViewModel = viewModel(factory = AppViewModelFactory(container))
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by container.settingsRepository.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current

    fun openEpisode(episode: Episode) {
        if (settings.preferExternalPlayer) {
            viewModel.resolveExternalLink(episode) { link ->
                if (link != null) {
                    openExternally(context, link)
                } else {
                    onPlayEpisode(episode)
                }
            }
        } else {
            onPlayEpisode(episode)
        }
    }

    LaunchedEffect(sourceName, mediaUrl) {
        viewModel.load(sourceName, mediaUrl)
    }
    // Coming back from the player should refresh the resume entry and Play/Continue label.
    LaunchedEffect(Unit) {
        viewModel.refreshResume()
    }

    DetailScreen(
        state = state,
        onBack = onBack,
        onRetry = { viewModel.load(sourceName, mediaUrl) },
        onToggleFavorite = viewModel::toggleFavorite,
        onToggleSort = viewModel::toggleSort,
        onSeasonFilterChange = viewModel::setSeasonFilter,
        onPlayEpisode = ::openEpisode,
    )
}

private fun openExternally(context: Context, link: VideoLink) {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(Uri.parse(link.url), "video/*")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "Open with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@Composable
fun DetailScreen(
    state: DetailUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleSort: () -> Unit,
    onSeasonFilterChange: (Int?) -> Unit,
    onPlayEpisode: (Episode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val detail = state.detail
        when {
            detail != null -> DetailContent(
                detail = detail,
                state = state,
                onToggleFavorite = onToggleFavorite,
                onToggleSort = onToggleSort,
                onSeasonFilterChange = onSeasonFilterChange,
                onPlayEpisode = onPlayEpisode,
            )
            state.isLoading -> LoadingState(modifier = Modifier.align(Alignment.Center))
            else -> {
                EmptyState(
                    icon = Icons.Filled.Warning,
                    title = "Could not load this title",
                    message = state.errorMessage ?: "The extension did not return any details.",
                    modifier = Modifier.align(Alignment.Center),
                )
                Button(
                    onClick = onRetry,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(24.dp),
                ) {
                    Text("Try again")
                }
            }
        }
        FilledIconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(16.dp)
                .size(40.dp),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
            )
        }
    }
}

@Composable
private fun DetailContent(
    detail: MediaDetail,
    state: DetailUiState,
    onToggleFavorite: () -> Unit,
    onToggleSort: () -> Unit,
    onSeasonFilterChange: (Int?) -> Unit,
    onPlayEpisode: (Episode) -> Unit,
) {
    val episodes = detail.episodes
    val synopsis = detail.description
    val genres = detail.genres
    val resume = state.resume
    val seasons = remember(episodes) {
        episodes.mapNotNull { it.season }.distinct().sorted()
    }
    val visibleEpisodes = remember(episodes, state.sortDescending, state.seasonFilter) {
        episodes
            .filter { state.seasonFilter == null || it.season == state.seasonFilter }
            .let { list -> if (state.sortDescending) list.reversed() else list }
    }
    val primaryEpisode = resume?.let { saved -> episodes.firstOrNull { it.url == saved.episodeUrl } }
        ?: visibleEpisodes.firstOrNull()
        ?: episodes.firstOrNull()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "backdrop") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp),
            ) {
                PosterImage(
                    url = detail.item.posterUrl,
                    contentDescription = detail.item.title,
                    modifier = Modifier.fillMaxSize(),
                    cornerRadius = 0.dp,
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.55f),
                                    MaterialTheme.colorScheme.background,
                                ),
                            ),
                        ),
                )
            }
        }

        item(key = "info") {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = detail.item.title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MetaPill(text = if (detail.isSeries) "Series" else "Movie")
                    detail.year?.let { year -> MetaPill(text = year.toString()) }
                    detail.rating?.takeIf { it > 0.0 }?.let { rating ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = String.format(Locale.US, "%.1f", rating),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    detail.durationMinutes?.takeIf { it > 0 }?.let { minutes ->
                        Text(
                            text = "$minutes min",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        item(key = "actions") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = { primaryEpisode?.let(onPlayEpisode) },
                    enabled = primaryEpisode != null,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (resume != null) "Continue Watching" else "Play",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FilledTonalButton(
                    onClick = onToggleFavorite,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    modifier = Modifier.height(48.dp),
                ) {
                    Icon(
                        imageVector = if (state.isSaved) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = if (state.isSaved) "Saved" else "Save", maxLines = 1)
                }
            }
        }

        if (resume != null) {
            item(key = "resume_progress") {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    LinearProgressIndicator(
                        progress = { progressFraction(resume.positionMs, resume.durationMs) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                    Text(
                        text = "Resume ${formatDurationMs(resume.positionMs)} - ${resume.episodeTitle}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (genres.isNotEmpty()) {
            item(key = "genres") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(items = genres, key = { it }) { genre ->
                        MetaPill(text = genre)
                    }
                }
            }
        }

        if (!synopsis.isNullOrBlank()) {
            item(key = "synopsis") {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Synopsis",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = synopsis,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item(key = "episodes_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (episodes.isEmpty()) "Episodes" else "Episodes (${episodes.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )
                if (episodes.size > 1) {
                    TextButton(
                        onClick = onToggleSort,
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Icon(
                            imageVector = if (state.sortDescending) {
                                Icons.Filled.KeyboardArrowDown
                            } else {
                                Icons.Filled.KeyboardArrowUp
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (state.sortDescending) "Descending" else "Ascending")
                    }
                }
            }
        }

        if (seasons.size > 1) {
            item(key = "season_filter") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "season_all") {
                        Pill(
                            text = "All",
                            selected = state.seasonFilter == null,
                            onClick = { onSeasonFilterChange(null) },
                        )
                    }
                    items(items = seasons, key = { "season_$it" }) { season ->
                        Pill(
                            text = "Season $season",
                            selected = state.seasonFilter == season,
                            onClick = { onSeasonFilterChange(season) },
                        )
                    }
                }
            }
        }

        if (episodes.isEmpty()) {
            item(key = "episodes_empty") {
                EmptyState(
                    icon = Icons.Filled.PlayArrow,
                    title = "No episodes listed",
                    message = "This extension did not return any playable episodes for this title.",
                )
            }
        } else {
            itemsIndexed(
                items = visibleEpisodes,
                key = { _, episode -> episode.url },
            ) { index, episode ->
                EpisodeRow(
                    episode = episode,
                    displayNumber = episode.number ?: (index + 1),
                    isResumeTarget = resume?.episodeUrl == episode.url,
                    onClick = { onPlayEpisode(episode) },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
    }
}

@Composable
private fun EpisodeRow(
    episode: Episode,
    displayNumber: Int,
    isResumeTarget: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (isResumeTarget) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = displayNumber.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = episode.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = listOfNotNull(
                    episode.season?.let { "Season $it" },
                    episode.number?.let { "Episode $it" },
                ).joinToString(" - ")
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
