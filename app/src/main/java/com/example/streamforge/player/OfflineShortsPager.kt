package com.example.streamforge.player

import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.streamforge.model.DownloadItem
import com.example.streamforge.ui.components.formatBytes
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@OptIn(UnstableApi::class)
@Composable
internal fun OfflineShortsPager(
    shorts: List<DownloadItem>,
    initialIndex: Int,
    isInPip: Boolean,
    hasVideosToSwitch: Boolean,
    activeCommandTick: Int,
    activeCommandAction: String,
    onActiveShortChanged: (DownloadItem, Boolean) -> Unit,
    onSwitchToVideos: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenExternal: (DownloadItem) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (shorts.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Filled.CloudOff, contentDescription = null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(44.dp))
                Text("No offline Shorts saved yet", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Surface(
                    onClick = onBack,
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primary,
                ) {
                    Text(
                        "Go Back",
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                    )
                }
            }
        }
        return
    }

    val safeStart = initialIndex.coerceIn(0, shorts.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeStart, pageCount = { shorts.size })
    val scope = rememberCoroutineScope()
    var muted by remember { mutableStateOf(false) }
    var speed by remember { mutableFloatStateOf(1.0f) }
    var userPausedMap by remember { mutableStateOf(emptySet<String>()) }

    LaunchedEffect(activeCommandTick) {
        if (activeCommandTick == 0) return@LaunchedEffect
        when (activeCommandAction) {
            "PREV" -> {
                val target = (pagerState.currentPage - 1).coerceAtLeast(0)
                pagerState.animateScrollToPage(target)
            }
            "NEXT" -> {
                val target = (pagerState.currentPage + 1).coerceAtMost(shorts.lastIndex)
                pagerState.animateScrollToPage(target)
            }
            "TOGGLE" -> {
                val current = shorts.getOrNull(pagerState.currentPage) ?: return@LaunchedEffect
                userPausedMap = if (current.id in userPausedMap) {
                    userPausedMap - current.id
                } else {
                    userPausedMap + current.id
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        VerticalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize().testTag("offline_shorts_pager"),
        ) { page ->
            val item = shorts[page]
            val isActivePage = pagerState.currentPage == page
            val isPausedByUser = item.id in userPausedMap

            OfflineShortPage(
                item = item,
                isActive = isActivePage,
                isPaused = isPausedByUser,
                muted = muted,
                speed = speed,
                isInPip = isInPip,
                canGoPrev = page > 0,
                canGoNext = page < shorts.lastIndex,
                onTogglePause = {
                    userPausedMap = if (item.id in userPausedMap) {
                        userPausedMap - item.id
                    } else {
                        userPausedMap + item.id
                    }
                },
                onPlayingStateChanged = { playing ->
                    if (isActivePage) {
                        onActiveShortChanged(item, playing)
                    }
                },
                onPrev = {
                    scope.launch { pagerState.animateScrollToPage((page - 1).coerceAtLeast(0)) }
                },
                onNext = {
                    scope.launch { pagerState.animateScrollToPage((page + 1).coerceAtMost(shorts.lastIndex)) }
                },
                onToggleMute = { muted = !muted },
                onCycleSpeed = {
                    speed = when (speed) {
                        1.0f -> 1.5f
                        1.5f -> 2.0f
                        else -> 1.0f
                    }
                },
                onEnterPip = onEnterPip,
                onOpenExternal = { onOpenExternal(item) },
            )
        }

        // Top overlay chrome (hidden in PiP)
        if (!isInPip) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent),
                        ),
                    )
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .align(Alignment.TopCenter),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("offline_shorts_back_btn"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                    )
                }
                Surface(
                    color = Color.White.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(Icons.Filled.CloudOff, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                        Text(
                            text = "Offline Shorts • ${pagerState.currentPage + 1}/${shorts.size}",
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                if (hasVideosToSwitch) {
                    Surface(
                        onClick = onSwitchToVideos,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.testTag("offline_switch_to_videos_btn"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(Icons.Filled.VideoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Videos",
                                color = MaterialTheme.colorScheme.onPrimary,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun OfflineShortPage(
    item: DownloadItem,
    isActive: Boolean,
    isPaused: Boolean,
    muted: Boolean,
    speed: Float,
    isInPip: Boolean,
    canGoPrev: Boolean,
    canGoNext: Boolean,
    onTogglePause: () -> Unit,
    onPlayingStateChanged: (Boolean) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onToggleMute: () -> Unit,
    onCycleSpeed: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenExternal: () -> Unit,
) {
    val context = LocalContext.current
    var showTapPulse by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(1L) }

    val exoPlayer = remember(item.id) {
        val dataSourceFactory = DefaultDataSource.Factory(context)
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttributes, true)
            .build()
            .apply {
                repeatMode = Player.REPEAT_MODE_ONE
                val file = File(item.localPath)
                if (file.exists()) {
                    setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                    prepare()
                }
            }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                onPlayingStateChanged(isPlaying)
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(isActive, isPaused) {
        val shouldPlay = isActive && !isPaused
        exoPlayer.playWhenReady = shouldPlay
        if (!shouldPlay) {
            exoPlayer.pause()
        } else {
            exoPlayer.play()
        }
        if (isActive) {
            onPlayingStateChanged(shouldPlay)
        }
    }

    LaunchedEffect(muted) {
        exoPlayer.volume = if (muted) 0f else 1f
    }

    LaunchedEffect(speed) {
        exoPlayer.setPlaybackSpeed(speed)
    }

    LaunchedEffect(exoPlayer, isActive) {
        if (!isActive) return@LaunchedEffect
        while (true) {
            durationMs = exoPlayer.duration.coerceAtLeast(1L)
            positionMs = exoPlayer.currentPosition.coerceIn(0L, durationMs)
            delay(200L)
        }
    }

    LaunchedEffect(showTapPulse) {
        if (showTapPulse) {
            delay(650L)
            showTapPulse = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                onTogglePause()
                showTapPulse = true
            },
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    player = exoPlayer
                }
            },
            update = { view ->
                view.player = exoPlayer
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Centered Pause / Play pulse feedback
        AnimatedVisibility(
            visible = !isInPip && (isPaused || showTapPulse),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.56f),
                shape = CircleShape,
                modifier = Modifier.size(72.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                        contentDescription = if (isPaused) "Paused" else "Playing",
                        tint = Color.White,
                        modifier = Modifier.size(40.dp),
                    )
                }
            }
        }

        if (!isInPip) {
            // Right-side vertical controls rail
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 8.dp)
                    .padding(top = 64.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ShortRailButton(
                    icon = Icons.Filled.KeyboardArrowUp,
                    label = "Prev",
                    enabled = canGoPrev,
                    onClick = onPrev,
                    testTag = "offline_short_prev_btn",
                )
                ShortRailButton(
                    icon = Icons.Filled.KeyboardArrowDown,
                    label = "Next",
                    enabled = canGoNext,
                    onClick = onNext,
                    testTag = "offline_short_next_btn",
                )
                ShortRailButton(
                    icon = if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    label = if (muted) "Muted" else "Sound",
                    onClick = onToggleMute,
                    testTag = "offline_short_mute_btn",
                )
                ShortRailButton(
                    icon = Icons.Filled.Speed,
                    label = if (speed == 1.0f) "1x" else "${speed}x",
                    onClick = onCycleSpeed,
                    testTag = "offline_short_speed_btn",
                )
                ShortRailButton(
                    icon = Icons.Filled.PictureInPictureAlt,
                    label = "PiP",
                    onClick = onEnterPip,
                    testTag = "offline_short_pip_btn",
                )
                ShortRailButton(
                    icon = Icons.Filled.OpenInNew,
                    label = "Ext",
                    onClick = onOpenExternal,
                    testTag = "offline_short_external_btn",
                )
            }

            // Bottom gradient info & seek bar
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)),
                        ),
                    )
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(start = 16.dp, end = 72.dp, top = 24.dp, bottom = 10.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.88f),
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = "OFFLINE SHORT",
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    if (item.qualityLabel.isNotBlank()) {
                        Surface(
                            color = Color.White.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text(
                                text = item.qualityLabel,
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = formatBytes(item.downloadedBytes),
                        color = Color.White.copy(alpha = 0.72f),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                if (item.channelName.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "@${item.channelName}",
                        color = Color.White.copy(alpha = 0.92f),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = item.title.removePrefix("Short_").substringBeforeLast('.').replace('_', ' '),
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                Slider(
                    value = progress,
                    onValueChange = { frac ->
                        val target = (frac * durationMs).toLong()
                        exoPlayer.seekTo(target)
                        positionMs = target
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                    ),
                    modifier = Modifier.fillMaxWidth().height(24.dp),
                )
            }
        }
    }
}

@Composable
private fun ShortRailButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    testTag: String,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.5f),
            modifier = Modifier.size(48.dp).testTag(testTag),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (enabled) Color.White else Color.White.copy(alpha = 0.35f),
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = if (enabled) Color.White.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.4f),
            style = MaterialTheme.typography.labelSmall,
        )
    }
}
