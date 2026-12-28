@file:OptIn(ExperimentalMaterial3Api::class, UnstableApi::class)

package com.animex.cloud.player

import android.app.Activity
import android.media.AudioManager
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import com.animex.cloud.core.cloudstream.VideoLink
import com.animex.cloud.di.AppContainer
import com.animex.cloud.ui.AppViewModelFactory
import com.animex.cloud.ui.util.formatDurationMs
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private sealed interface GestureHud {
    data class Brightness(val fraction: Float) : GestureHud
    data class Volume(val fraction: Float) : GestureHud
    data class Seek(val deltaMs: Long) : GestureHud
}

@Composable
fun PlayerRoute(
    container: AppContainer,
    sourceName: String,
    mediaUrl: String,
    episodeUrl: String,
    onBack: () -> Unit,
) {
    val viewModel: PlayerViewModel = viewModel(factory = AppViewModelFactory(container))
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(sourceName, mediaUrl, episodeUrl) {
        viewModel.load(sourceName, mediaUrl, episodeUrl)
    }

    DisposableEffect(view, lifecycleOwner) {
        val window = (context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) viewModel.onLifecycleStop()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window?.let { playerWindow ->
                WindowCompat.getInsetsController(playerWindow, view)
                    .show(WindowInsetsCompat.Type.systemBars())
                playerWindow.attributes = playerWindow.attributes.apply {
                    screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
            }
            viewModel.finish()
        }
    }

    PlayerScreen(
        state = state,
        progress = progress,
        player = viewModel.player,
        onStyleSubtitles = viewModel::applySubtitleStyle,
        onBack = onBack,
        onTogglePlayPause = viewModel::togglePlayPause,
        onSeekTo = viewModel::seekTo,
        onSeekBy = viewModel::seekBy,
        onSelectLink = viewModel::selectLink,
        onToggleSubtitles = viewModel::toggleSubtitles,
        onNextEpisode = viewModel::playNextEpisode,
        onRetry = viewModel::retry,
    )
}

@Composable
fun PlayerScreen(
    state: PlayerUiState,
    progress: PlaybackProgress,
    player: ExoPlayer,
    onStyleSubtitles: (SubtitleView) -> Unit,
    onBack: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onSelectLink: (VideoLink) -> Unit,
    onToggleSubtitles: () -> Unit,
    onNextEpisode: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val window = (context as? Activity)?.window
    val audioManager = remember(context) { context.getSystemService(AudioManager::class.java) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var controlsVisible by remember { mutableStateOf(true) }
    var sliderFraction by remember { mutableStateOf<Float?>(null) }
    var showLinkSheet by remember { mutableStateOf(false) }
    var gestureHud by remember { mutableStateOf<GestureHud?>(null) }
    var brightness by remember {
        mutableStateOf(window?.attributes?.screenBrightness?.takeIf { it >= 0f } ?: DEFAULT_BRIGHTNESS)
    }
    var volumeFraction by remember {
        val max = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 1
        val current = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
        mutableStateOf(current.toFloat() / max.toFloat())
    }

    fun applyBrightness(value: Float) {
        val clamped = value.coerceIn(MIN_BRIGHTNESS, 1f)
        brightness = clamped
        window?.let { playerWindow ->
            playerWindow.attributes = playerWindow.attributes.apply { screenBrightness = clamped }
        }
    }

    fun applyVolume(value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        volumeFraction = clamped
        val manager = audioManager ?: return
        val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val target = (clamped * max).roundToInt().coerceIn(0, max)
        manager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
    }

    LaunchedEffect(controlsVisible, state.isPlaying, sliderFraction) {
        if (controlsVisible && state.isPlaying && sliderFraction == null) {
            delay(CONTROLS_TIMEOUT_MS)
            controlsVisible = false
        }
    }

    LaunchedEffect(gestureHud) {
        if (gestureHud != null) {
            delay(HUD_TIMEOUT_MS)
            gestureHud = null
        }
    }

    val playbackActive = !state.isLoading && state.errorMessage == null

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        AndroidView(
            factory = { ctx ->
                val exoPlayer = player
                PlayerView(ctx).apply {
                    useController = false
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    setKeepContentOnPlayerReset(true)
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT)
                    subtitleView?.let(onStyleSubtitles)
                    this.player = exoPlayer
                }
            },
            update = { view ->
                if (view.player !== player) view.player = player
            },
            onRelease = { view -> view.player = null },
            modifier = Modifier.fillMaxSize(),
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { controlsVisible = !controlsVisible },
                        onDoubleTap = { offset ->
                            val width = size.width.toFloat()
                            when {
                                offset.x < width * LEFT_ZONE_FRACTION -> {
                                    onSeekBy(-SEEK_STEP_MS)
                                    gestureHud = GestureHud.Seek(-SEEK_STEP_MS)
                                }
                                offset.x > width * RIGHT_ZONE_FRACTION -> {
                                    onSeekBy(SEEK_STEP_MS)
                                    gestureHud = GestureHud.Seek(SEEK_STEP_MS)
                                }
                                else -> controlsVisible = !controlsVisible
                            }
                        },
                    )
                }
                .pointerInput(Unit) {
                    var adjustBrightness = true
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            adjustBrightness = offset.x < size.width / 2f
                            gestureHud = if (adjustBrightness) {
                                GestureHud.Brightness(brightness)
                            } else {
                                GestureHud.Volume(volumeFraction)
                            }
                        },
                        onDragEnd = { gestureHud = null },
                        onDragCancel = { gestureHud = null },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            val delta = -dragAmount / size.height.coerceAtLeast(1).toFloat()
                            if (adjustBrightness) {
                                applyBrightness(brightness + delta)
                                gestureHud = GestureHud.Brightness(brightness)
                            } else {
                                applyVolume(volumeFraction + delta)
                                gestureHud = GestureHud.Volume(volumeFraction)
                            }
                        },
                    )
                },
        )

        gestureHud?.let { hud ->
            GestureHudOverlay(hud = hud, modifier = Modifier.align(Alignment.Center))
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                PlayerTopBar(
                    title = state.title,
                    episodeTitle = state.episodeTitle,
                    onBack = onBack,
                    modifier = Modifier.align(Alignment.TopStart),
                )
                if (playbackActive) {
                    PlayerCenterButton(
                        state = state,
                        onTogglePlayPause = onTogglePlayPause,
                        modifier = Modifier.align(Alignment.Center),
                    )
                    PlayerBottomBar(
                        state = state,
                        progress = progress,
                        sliderFraction = sliderFraction,
                        onSliderChange = { sliderFraction = it },
                        onSliderFinished = {
                            val target = sliderFraction
                            sliderFraction = null
                            val duration = progress.durationMs
                            if (target != null && duration > 0L) onSeekTo((target * duration).toLong())
                        },
                        onToggleSubtitles = onToggleSubtitles,
                        onNextEpisode = onNextEpisode,
                        onOpenLinks = { showLinkSheet = true },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }

        if (state.isLoading || (state.isBuffering && state.errorMessage == null)) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        val error = state.errorMessage
        if (!state.isLoading && error != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onRetry, shape = RoundedCornerShape(12.dp)) {
                        Text("Try again")
                    }
                    TextButton(onClick = onBack) {
                        Text("Back", color = Color.White)
                    }
                }
            }
        }

        if (showLinkSheet) {
            ModalBottomSheet(
                onDismissRequest = { showLinkSheet = false },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surface,
            ) {
                LinkSelectionSheet(
                    links = state.links,
                    selectedLinkUrl = state.selectedLinkUrl,
                    onSelect = { link ->
                        onSelectLink(link)
                        showLinkSheet = false
                    },
                )
            }
        }
    }
}

@Composable
private fun PlayerTopBar(
    title: String,
    episodeTitle: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent),
                ),
            )
            .padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = Color.White,
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Column(modifier = Modifier.weight(1f)) {
            if (title.isNotBlank()) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (episodeTitle.isNotBlank()) {
                Text(
                    text = episodeTitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PlayerCenterButton(
    state: PlayerUiState,
    onTogglePlayPause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledIconButton(
        onClick = onTogglePlayPause,
        modifier = modifier.size(64.dp),
        shape = CircleShape,
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = Color.Black.copy(alpha = 0.55f),
            contentColor = Color.White,
        ),
    ) {
        Icon(
            imageVector = when {
                state.hasEnded -> Icons.Filled.Refresh
                state.isPlaying -> PauseIcon
                else -> Icons.Filled.PlayArrow
            },
            contentDescription = if (state.isPlaying) "Pause" else "Play",
            modifier = Modifier.size(32.dp),
        )
    }
}

@Composable
private fun PlayerBottomBar(
    state: PlayerUiState,
    progress: PlaybackProgress,
    sliderFraction: Float?,
    onSliderChange: (Float) -> Unit,
    onSliderFinished: () -> Unit,
    onToggleSubtitles: () -> Unit,
    onNextEpisode: () -> Unit,
    onOpenLinks: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val durationMs = progress.durationMs
    val fraction = sliderFraction ?: if (durationMs > 0L) {
        (progress.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val selectedLink = state.links.firstOrNull { it.url == state.selectedLinkUrl }
    val linkLabel = selectedLink
        ?.let { link -> listOfNotNull(link.quality, link.sourceName).distinct().joinToString(" / ") }
        ?.takeIf { it.isNotBlank() }
        ?: "Server"
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f)),
                ),
            )
            .padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 16.dp),
    ) {
        Slider(
            value = fraction,
            onValueChange = onSliderChange,
            onValueChangeFinished = onSliderFinished,
            enabled = durationMs > 0L,
            modifier = Modifier.fillMaxWidth(),
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = Color.White.copy(alpha = 0.25f),
            ),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${formatDurationMs(progress.positionMs)} / ${formatDurationMs(durationMs)}",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.85f),
            )
            Spacer(modifier = Modifier.weight(1f))
            TextButton(
                onClick = onToggleSubtitles,
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
                Text(
                    text = if (state.subtitlesEnabled) "Subtitle On" else "Subtitle Off",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (state.subtitlesEnabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        Color.White.copy(alpha = 0.8f)
                    },
                )
            }
            TextButton(
                onClick = onOpenLinks,
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
                Text(
                    text = linkLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 96.dp),
                )
            }
            if (state.nextEpisodeTitle != null) {
                IconButton(onClick = onNextEpisode) {
                    Icon(
                        imageVector = SkipNextIcon,
                        contentDescription = "Next episode",
                        tint = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun GestureHudOverlay(
    hud: GestureHud,
    modifier: Modifier = Modifier,
) {
    val label: String
    val fraction: Float?
    when (hud) {
        is GestureHud.Brightness -> {
            label = "Brightness"
            fraction = hud.fraction
        }
        is GestureHud.Volume -> {
            label = "Volume"
            fraction = hud.fraction
        }
        is GestureHud.Seek -> {
            label = if (hud.deltaMs >= 0L) "+10s" else "-10s"
            fraction = null
        }
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.Black.copy(alpha = 0.72f),
        contentColor = Color.White,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
            )
            if (fraction != null) {
                val shownFraction = fraction
                LinearProgressIndicator(
                    progress = { shownFraction },
                    modifier = Modifier
                        .width(120.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.25f),
                )
                Text(
                    text = "${(shownFraction * 100f).roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.8f),
                )
            }
        }
    }
}

@Composable
private fun LinkSelectionSheet(
    links: List<VideoLink>,
    selectedLinkUrl: String?,
    onSelect: (VideoLink) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Resolution & Server",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        links.forEach { link ->
            val selected = link.url == selectedLinkUrl
            Surface(
                onClick = { onSelect(link) },
                shape = RoundedCornerShape(12.dp),
                color = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = link.sourceName,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = listOfNotNull(link.quality, if (link.isHls) "HLS" else null)
                            .joinToString(" - ")
                        if (meta.isNotEmpty()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                    if (selected) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = "Selected",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

private const val DEFAULT_BRIGHTNESS = 0.5f
private const val MIN_BRIGHTNESS = 0.01f
private const val CONTROLS_TIMEOUT_MS = 3_500L
private const val HUD_TIMEOUT_MS = 900L
private const val SEEK_STEP_MS = 10_000L
private const val LEFT_ZONE_FRACTION = 0.35f
private const val RIGHT_ZONE_FRACTION = 0.65f
