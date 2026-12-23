package com.example.streamforge.player

import android.content.res.Configuration
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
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
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.streamforge.model.DownloadItem
import com.example.streamforge.ui.components.formatBytes
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}

@OptIn(UnstableApi::class)
@Composable
internal fun OfflineVideoPlayerView(
    videos: List<DownloadItem>,
    initialIndex: Int,
    seekStepSeconds: Int,
    isInPip: Boolean,
    hasShortsToSwitch: Boolean,
    activeCommandTick: Int,
    activeCommandAction: String,
    onActiveVideoChanged: (DownloadItem, Boolean) -> Unit,
    onSwitchToShorts: () -> Unit,
    onToggleOrientation: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenExternal: (DownloadItem) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (videos.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Filled.CloudOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(44.dp))
                Text("No offline videos saved yet", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (hasShortsToSwitch) {
                        Surface(
                            onClick = onSwitchToShorts,
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.primary,
                        ) {
                            Text(
                                "Watch Shorts",
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                            )
                        }
                    }
                    Surface(
                        onClick = onBack,
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Text("Go Back", modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
                    }
                }
            }
        }
        return
    }

    val context = LocalContext.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var currentIndex by remember(videos.size) { mutableIntStateOf(initialIndex.coerceIn(0, videos.lastIndex)) }
    val currentItem = videos.getOrElse(currentIndex) { videos.first() }
    val isAudio = currentItem.isOfflineAudio()

    var isPlaying by remember { mutableStateOf(true) }
    var showControls by remember { mutableStateOf(true) }
    var speed by remember { mutableFloatStateOf(1.0f) }
    var loopOne by remember { mutableStateOf(false) }
    var autoPlayNext by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(1L) }
    var seekFeedback by remember { mutableStateOf<String?>(null) }

    val exoPlayer = remember {
        val dataSourceFactory = DefaultDataSource.Factory(context)
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                onActiveVideoChanged(currentItem, playing)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED && !loopOne && autoPlayNext && currentIndex < videos.lastIndex) {
                    currentIndex += 1
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(currentItem.id) {
        val file = File(currentItem.localPath)
        if (file.exists()) {
            exoPlayer.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
            exoPlayer.setPlaybackSpeed(speed)
            exoPlayer.repeatMode = if (loopOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            onActiveVideoChanged(currentItem, true)
        }
    }

    LaunchedEffect(loopOne) {
        exoPlayer.repeatMode = if (loopOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    LaunchedEffect(speed) {
        exoPlayer.setPlaybackSpeed(speed)
    }

    LaunchedEffect(activeCommandTick) {
        if (activeCommandTick == 0) return@LaunchedEffect
        val stepMs = seekStepSeconds * 1000L
        when (activeCommandAction) {
            "TOGGLE" -> {
                if (exoPlayer.isPlaying) {
                    exoPlayer.pause()
                    isPlaying = false
                } else {
                    exoPlayer.play()
                    isPlaying = true
                }
                onActiveVideoChanged(currentItem, isPlaying)
            }
            "PREV" -> {
                val target = (exoPlayer.currentPosition - stepMs).coerceAtLeast(0L)
                exoPlayer.seekTo(target)
                seekFeedback = "-${seekStepSeconds}s"
            }
            "NEXT" -> {
                val target = (exoPlayer.currentPosition + stepMs).coerceAtMost(exoPlayer.duration.coerceAtLeast(0L))
                exoPlayer.seekTo(target)
                seekFeedback = "+${seekStepSeconds}s"
            }
        }
    }

    LaunchedEffect(exoPlayer, currentItem.id) {
        while (true) {
            durationMs = exoPlayer.duration.coerceAtLeast(1L)
            positionMs = exoPlayer.currentPosition.coerceIn(0L, durationMs)
            delay(250L)
        }
    }

    LaunchedEffect(showControls, isPlaying) {
        if (showControls && isPlaying && !isAudio && !isInPip) {
            delay(3500L)
            showControls = false
        }
    }

    LaunchedEffect(seekFeedback) {
        if (seekFeedback != null) {
            delay(750L)
            seekFeedback = null
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(if (isLandscape || isInPip) Color.Black else MaterialTheme.colorScheme.background)
            .then(if (!isLandscape && !isInPip) Modifier.windowInsetsPadding(WindowInsets.safeDrawing) else Modifier),
    ) {
        // Video / Audio viewport
        val viewportModifier = when {
            isInPip || isLandscape -> Modifier.fillMaxSize()
            isAudio -> Modifier.fillMaxWidth().aspectRatio(16f / 10f)
            else -> Modifier.fillMaxWidth().aspectRatio(16f / 9f)
        }

        Box(
            modifier = viewportModifier
                .background(Color.Black)
                .pointerInput(isInPip, seekStepSeconds) {
                    if (isInPip) return@pointerInput
                    detectTapGestures(
                        onTap = { showControls = !showControls },
                        onDoubleTap = { offset ->
                            val stepMs = seekStepSeconds * 1000L
                            if (offset.x < size.width / 2f) {
                                exoPlayer.seekTo((exoPlayer.currentPosition - stepMs).coerceAtLeast(0L))
                                seekFeedback = "-${seekStepSeconds}s"
                            } else {
                                exoPlayer.seekTo((exoPlayer.currentPosition + stepMs).coerceAtMost(exoPlayer.duration.coerceAtLeast(0L)))
                                seekFeedback = "+${seekStepSeconds}s"
                            }
                        },
                    )
                },
        ) {
            if (isAudio) {
                val thumb = currentItem.preferredThumbModel()
                if (thumb != null) {
                    AsyncImage(
                        model = thumb,
                        contentDescription = currentItem.cleanDisplayTitle(),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.58f)))
                }
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                        shape = CircleShape,
                        modifier = Modifier.size(68.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Offline Audio", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelMedium)
                }
            } else {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            useController = false
                            player = exoPlayer
                        }
                    },
                    update = { view -> view.player = exoPlayer },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Double-tap seek badge
            androidx.compose.animation.AnimatedVisibility(
                visible = seekFeedback != null && !isInPip,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.Center),
            ) {
                Surface(color = Color.Black.copy(alpha = 0.72f), shape = RoundedCornerShape(999.dp)) {
                    Text(
                        text = seekFeedback.orEmpty(),
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                    )
                }
            }

            // Overlay controls
            androidx.compose.animation.AnimatedVisibility(
                visible = !isInPip && (showControls || isAudio || !isPlaying),
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.72f),
                                    Color.Black.copy(alpha = 0.25f),
                                    Color.Black.copy(alpha = 0.78f),
                                ),
                            ),
                        ),
                ) {
                    // Top bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("offline_video_back_btn")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = currentItem.cleanDisplayTitle(),
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "OFFLINE${if (currentItem.qualityLabel.isNotBlank()) " • ${currentItem.qualityLabel}" else ""}",
                                color = MaterialTheme.colorScheme.tertiary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        if (hasShortsToSwitch && !isLandscape) {
                            Surface(
                                onClick = onSwitchToShorts,
                                color = MaterialTheme.colorScheme.error.copy(alpha = 0.88f),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.testTag("offline_switch_to_shorts_btn"),
                            ) {
                                Text(
                                    "Shorts",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                speed = when (speed) {
                                    0.75f -> 1.0f
                                    1.0f -> 1.25f
                                    1.25f -> 1.5f
                                    1.5f -> 2.0f
                                    else -> 0.75f
                                }
                                seekFeedback = "${speed}x"
                            },
                            modifier = Modifier.testTag("offline_video_speed_btn"),
                        ) {
                            Icon(Icons.Filled.Speed, contentDescription = "Speed", tint = if (speed != 1f) MaterialTheme.colorScheme.primary else Color.White)
                        }
                        IconButton(onClick = { loopOne = !loopOne }, modifier = Modifier.testTag("offline_video_loop_btn")) {
                            Icon(
                                if (loopOne) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                                contentDescription = "Toggle loop",
                                tint = if (loopOne) MaterialTheme.colorScheme.primary else Color.White,
                            )
                        }
                        IconButton(onClick = onEnterPip, modifier = Modifier.testTag("offline_video_pip_btn")) {
                            Icon(Icons.Filled.PictureInPictureAlt, contentDescription = "Picture in picture", tint = Color.White)
                        }
                        IconButton(onClick = { onOpenExternal(currentItem) }, modifier = Modifier.testTag("offline_video_external_btn")) {
                            Icon(Icons.Filled.OpenInNew, contentDescription = "Open in external player", tint = Color.White)
                        }
                    }

                    // Center transport controls
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        IconButton(
                            onClick = { if (currentIndex > 0) currentIndex -= 1 },
                            enabled = currentIndex > 0,
                            modifier = Modifier.testTag("offline_video_prev_btn"),
                        ) {
                            Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous", tint = if (currentIndex > 0) Color.White else Color.White.copy(alpha = 0.35f), modifier = Modifier.size(30.dp))
                        }
                        IconButton(
                            onClick = {
                                exoPlayer.seekTo((exoPlayer.currentPosition - seekStepSeconds * 1000L).coerceAtLeast(0L))
                                seekFeedback = "-${seekStepSeconds}s"
                            },
                            modifier = Modifier.testTag("offline_video_rewind_btn"),
                        ) {
                            Icon(Icons.Filled.Replay10, contentDescription = "Rewind", tint = Color.White, modifier = Modifier.size(30.dp))
                        }
                        Surface(
                            onClick = {
                                if (exoPlayer.isPlaying) {
                                    exoPlayer.pause()
                                    isPlaying = false
                                } else {
                                    exoPlayer.play()
                                    isPlaying = true
                                }
                                onActiveVideoChanged(currentItem, isPlaying)
                            },
                            color = Color.Black.copy(alpha = 0.58f),
                            shape = CircleShape,
                            modifier = Modifier.size(56.dp).testTag("offline_video_play_pause_btn"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = if (isPlaying) "Pause" else "Play",
                                    tint = Color.White,
                                    modifier = Modifier.size(34.dp),
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                exoPlayer.seekTo((exoPlayer.currentPosition + seekStepSeconds * 1000L).coerceAtMost(exoPlayer.duration.coerceAtLeast(0L)))
                                seekFeedback = "+${seekStepSeconds}s"
                            },
                            modifier = Modifier.testTag("offline_video_forward_btn"),
                        ) {
                            Icon(Icons.Filled.Forward10, contentDescription = "Forward", tint = Color.White, modifier = Modifier.size(30.dp))
                        }
                        IconButton(
                            onClick = { if (currentIndex < videos.lastIndex) currentIndex += 1 },
                            enabled = currentIndex < videos.lastIndex,
                            modifier = Modifier.testTag("offline_video_next_btn"),
                        ) {
                            Icon(Icons.Filled.SkipNext, contentDescription = "Next", tint = if (currentIndex < videos.lastIndex) Color.White else Color.White.copy(alpha = 0.35f), modifier = Modifier.size(30.dp))
                        }
                    }

                    // Bottom scrubber + fullscreen toggle
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    ) {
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
                                inactiveTrackColor = Color.White.copy(alpha = 0.35f),
                            ),
                            modifier = Modifier.fillMaxWidth().height(24.dp),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "${formatDurationMs(positionMs)} / ${formatDurationMs(durationMs)}",
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                            )
                            if (!isAudio) {
                                IconButton(
                                    onClick = onToggleOrientation,
                                    modifier = Modifier.testTag("offline_video_fullscreen_btn"),
                                ) {
                                    Icon(
                                        imageVector = if (isLandscape) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                                        contentDescription = if (isLandscape) "Exit fullscreen" else "Fullscreen landscape",
                                        tint = Color.White,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Portrait info & Up Next Offline Queue
        if (!isLandscape && !isInPip) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = currentItem.cleanDisplayTitle(),
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(6.dp)) {
                                Text(
                                    "OFFLINE",
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                            if (currentItem.channelName.isNotBlank()) {
                                Text(
                                    currentItem.channelName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                "${formatBytes(currentItem.downloadedBytes)}${if (currentItem.qualityLabel.isNotBlank()) " • ${currentItem.qualityLabel}" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.VideoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Text("Offline Queue (${videos.size})", style = MaterialTheme.typography.titleSmall)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Autoplay", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Switch(checked = autoPlayNext, onCheckedChange = { autoPlayNext = it })
                            }
                        }
                    }
                }

                itemsIndexed(videos, key = { _, it -> it.id }) { idx, item ->
                    val selected = idx == currentIndex
                    Surface(
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { currentIndex = idx }
                            .testTag("offline_queue_item_${item.id}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(96.dp)
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                contentAlignment = Alignment.Center,
                            ) {
                                val thumb = item.preferredThumbModel()
                                if (thumb != null) {
                                    AsyncImage(
                                        model = thumb,
                                        contentDescription = item.cleanDisplayTitle(),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Icon(
                                        if (item.isOfflineAudio()) Icons.Filled.MusicNote else Icons.Filled.PlayArrow,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (item.durationText.isNotBlank()) {
                                    Surface(
                                        color = Color.Black.copy(alpha = 0.78f),
                                        shape = RoundedCornerShape(4.dp),
                                        modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp),
                                    ) {
                                        Text(item.durationText, color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                                    }
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = item.cleanDisplayTitle(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = buildString {
                                        if (item.channelName.isNotBlank()) {
                                            append(item.channelName)
                                            append(" • ")
                                        }
                                        append(formatBytes(item.downloadedBytes))
                                        if (item.qualityLabel.isNotBlank()) {
                                            append(" • ")
                                            append(item.qualityLabel)
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (selected) {
                                Icon(
                                    if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = "Now playing",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
