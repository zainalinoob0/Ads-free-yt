package com.example.streamforge.player

import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import com.example.streamforge.StreamForgeApp
import com.example.streamforge.model.MediaLaunchRequest
import com.example.streamforge.model.SponsorSegment
import com.example.streamforge.net.SourceDetector
import com.example.streamforge.ui.components.CustomDownloadDialog
import com.example.ui.theme.StreamForgeTheme
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class PlayerActivity : ComponentActivity() {

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? by mutableStateOf(null)
    private var isInPip by mutableStateOf(false)
    private var playerError by mutableStateOf<String?>(null)
    private var isBuffering by mutableStateOf(true)
    private var skippedNotice by mutableStateOf<String?>(null)
    private var sponsorSegments by mutableStateOf<List<SponsorSegment>>(emptyList())
    private var sponsorSkipEnabled by mutableStateOf(true)
    private var pipEnabled by mutableStateOf(true)
    private var currentTitle by mutableStateOf("AloneTube Player")
    private var currentSubtitle by mutableStateOf("")
    private var currentUrl by mutableStateOf("")
    private var currentSourceLabel by mutableStateOf("Stream")
    private var isLandscape by mutableStateOf(false)
    private var showDownloadDialog by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()

        val app = application as StreamForgeApp
        extractIntentData(intent)

        lifecycleScope.launch {
            val prefs = app.preferencesStore.preferences.first()
            sponsorSkipEnabled = prefs.sponsorSkipEnabled
            pipEnabled = prefs.pipEnabled
        }

        val videoId = intent.getStringExtra(EXTRA_VIDEO_ID)
        if (!videoId.isNullOrBlank()) {
            lifecycleScope.launch {
                sponsorSegments = app.innerTube.fetchSponsorSegments(videoId)
            }
        }

        setContent {
            LaunchedEffect(mediaController, sponsorSegments, sponsorSkipEnabled) {
                if (!sponsorSkipEnabled || sponsorSegments.isEmpty()) return@LaunchedEffect
                while (true) {
                    val controller = mediaController
                    if (controller != null && controller.isPlaying) {
                        val pos = controller.currentPosition
                        val hit = sponsorSegments.firstOrNull { pos in it.startMs until (it.endMs - 500L) }
                        if (hit != null) {
                            controller.seekTo(hit.endMs)
                            skippedNotice = "Skipped ${hit.category} segment"
                        }
                    }
                    delay(450L)
                }
            }
            StreamForgeTheme(darkTheme = true) {
                PlayerScreen(
                    player = mediaController,
                    title = currentTitle,
                    subtitle = currentSubtitle,
                    sourceLabel = currentSourceLabel,
                    isInPip = isInPip,
                    isBuffering = isBuffering,
                    errorMessage = playerError,
                    skippedNotice = skippedNotice,
                    sponsorCount = sponsorSegments.size,
                    onBack = { finish() },
                    onEnterPip = { enterPipIfSupported() },
                    onToggleOrientation = {
                        isLandscape = !isLandscape
                        requestedOrientation = if (isLandscape) {
                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        } else {
                            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        }
                    },
                    onDownload = {
                        if (currentUrl.isNotBlank()) {
                            showDownloadDialog = true
                        }
                    },
                )
                if (showDownloadDialog) {
                    CustomDownloadDialog(
                        initialTitle = currentTitle,
                        initialUrl = currentUrl,
                        onDismiss = { showDownloadDialog = false },
                        onConfirmDownload = { url, fileName, safUri ->
                            app.downloadManager.enqueue(url, title = fileName, safTreeUri = safUri)
                            skippedNotice = "Queued download: $fileName"
                            showDownloadDialog = false
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractIntentData(intent)
        loadCurrentMediaIntoController()
    }

    private fun extractIntentData(intent: Intent) {
        currentUrl = intent.getStringExtra(EXTRA_URL).orEmpty()
        currentTitle = intent.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() } ?: "AloneTube Player"
        currentSubtitle = intent.getStringExtra(EXTRA_SUBTITLE).orEmpty()
        currentSourceLabel = intent.getStringExtra(EXTRA_SOURCE_LABEL)?.takeIf { it.isNotBlank() } ?: "Stream"
        playerError = null
    }

    override fun onStart() {
        super.onStart()
        val sessionToken = SessionToken(this, ComponentName(this, PlayerService::class.java))
        controllerFuture = MediaController.Builder(this, sessionToken).buildAsync()
        controllerFuture?.addListener(
            {
                val controller = runCatching { controllerFuture?.get() }.getOrNull() ?: return@addListener
                mediaController = controller
                attachPlayerListener(controller)
                loadCurrentMediaIntoController()
            },
            MoreExecutors.directExecutor(),
        )
    }

    private fun attachPlayerListener(player: Player) {
        player.addListener(
            object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    isBuffering = playbackState == Player.STATE_BUFFERING
                    if (playbackState == Player.STATE_READY) {
                        playerError = null
                    }
                    updatePipParams()
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    updatePipParams()
                }

                override fun onPlayerError(error: PlaybackException) {
                    isBuffering = false
                    playerError = error.localizedMessage ?: "Playback failed for this source"
                }
            },
        )
    }

    private fun loadCurrentMediaIntoController() {
        val controller = mediaController ?: return
        if (currentUrl.isBlank() || !SourceDetector.isSafePlaybackUrl(currentUrl)) {
            playerError = "Unsupported or invalid playback URL"
            isBuffering = false
            return
        }
        val currentMediaUri = controller.currentMediaItem?.localConfiguration?.uri?.toString()
        if (currentMediaUri == currentUrl && controller.playbackState != Player.STATE_IDLE) {
            return
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(currentTitle)
            .setArtist(currentSubtitle.ifBlank { currentSourceLabel })
            .build()
        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse(currentUrl))
            .setMediaMetadata(metadata)
            .build()
        controller.setMediaItem(mediaItem)
        controller.prepare()
        controller.playWhenReady = true
    }

    private fun buildPipParams(autoEnter: Boolean): PictureInPictureParams? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    private fun updatePipParams() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val shouldAuto = pipEnabled && mediaController?.isPlaying == true
            buildPipParams(shouldAuto)?.let { runCatching { setPictureInPictureParams(it) } }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && pipEnabled && mediaController?.isPlaying == true) {
            enterPipIfSupported()
        }
    }

    private fun enterPipIfSupported() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (mediaController?.isPlaying != true) {
                skippedNotice = "Play a video first to use Picture-in-Picture"
                return
            }
            runCatching {
                buildPipParams(pipEnabled)?.let { enterPictureInPictureMode(it) }
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPip = isInPictureInPictureMode
    }

    override fun onStop() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        mediaController = null
        super.onStop()
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.statusBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    companion object {
        private const val EXTRA_URL = "extra_url"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_SUBTITLE = "extra_subtitle"
        private const val EXTRA_SOURCE_LABEL = "extra_source_label"
        private const val EXTRA_VIDEO_ID = "extra_video_id"

        fun launch(context: Context, req: MediaLaunchRequest) {
            val intent = Intent(context, PlayerActivity::class.java).apply {
                putExtra(EXTRA_URL, req.url)
                putExtra(EXTRA_TITLE, req.title)
                putExtra(EXTRA_SUBTITLE, req.subtitle)
                putExtra(EXTRA_SOURCE_LABEL, req.sourceLabel)
                putExtra(EXTRA_VIDEO_ID, req.videoId)
            }
            context.startActivity(intent)
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun PlayerScreen(
    player: Player?,
    title: String,
    subtitle: String,
    sourceLabel: String,
    isInPip: Boolean,
    isBuffering: Boolean,
    errorMessage: String?,
    skippedNotice: String?,
    sponsorCount: Int,
    onBack: () -> Unit,
    onEnterPip: () -> Unit,
    onToggleOrientation: () -> Unit,
    onDownload: () -> Unit,
) {
    val context = LocalContext.current
    var controlsLocked by remember { mutableStateOf(false) }
    var showUnlockPill by remember { mutableStateOf(true) }
    var unlockRevealCounter by remember { mutableStateOf(0) }
    var speed by remember { mutableFloatStateOf(1.0f) }
    var localBanner by remember(skippedNotice) { mutableStateOf(skippedNotice) }

    BackHandler(enabled = controlsLocked) {
        // Pressing Back while locked reveals the Unlock / Lock control pill
        showUnlockPill = true
        unlockRevealCounter += 1
    }

    LaunchedEffect(controlsLocked, unlockRevealCounter) {
        if (controlsLocked && showUnlockPill) {
            delay(3500L)
            showUnlockPill = false
        }
    }

    LaunchedEffect(localBanner) {
        if (localBanner != null) {
            delay(2600)
            localBanner = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        if (player != null) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        useController = !controlsLocked
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    }
                },
                update = { view ->
                    view.player = player
                    view.useController = !controlsLocked && !isInPip
                },
                modifier = Modifier.fillMaxSize(),
            )
            DisposableEffect(player) {
                onDispose { /* Lifecycle managed by MediaSessionService */ }
            }
        }

        if (controlsLocked && !isInPip) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.changes.any { it.pressed && !it.previousPressed }) {
                                    showUnlockPill = true
                                    unlockRevealCounter += 1
                                }
                                event.changes.forEach { it.consume() }
                            }
                        }
                    },
            )
        }

        if (isBuffering && errorMessage == null) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(44.dp),
            )
        }

        if (errorMessage != null) {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Unable to play stream",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Top overlay chrome (hidden in PiP; only Unlock button remains while locked)
        AnimatedVisibility(
            visible = !isInPip,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            if (controlsLocked) {
                AnimatedVisibility(
                    visible = showUnlockPill,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Surface(
                            onClick = { controlsLocked = false },
                            color = Color.Black.copy(alpha = 0.82f),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .testTag("player_lock_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.LockOpen,
                                    contentDescription = "Unlock controls",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text("Locked • Tap to Unlock", color = Color.White, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent),
                            ),
                        )
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("player_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                                    shape = RoundedCornerShape(6.dp),
                                ) {
                                    Text(
                                        text = sourceLabel.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                                if (subtitle.isNotBlank()) {
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (sponsorCount > 0) {
                                    Text(
                                        text = "• $sponsorCount skip segments",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.tertiary,
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = {
                                speed = when (speed) {
                                    1.0f -> 1.25f
                                    1.25f -> 1.5f
                                    1.5f -> 2.0f
                                    else -> 1.0f
                                }
                                player?.setPlaybackSpeed(speed)
                                localBanner = "Speed: ${speed}x"
                            },
                            modifier = Modifier.testTag("player_speed_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Speed,
                                contentDescription = "Playback speed",
                                tint = if (speed > 1f) MaterialTheme.colorScheme.primary else Color.White,
                            )
                        }
                        IconButton(
                            onClick = onDownload,
                            modifier = Modifier.testTag("player_download_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Download,
                                contentDescription = "Download stream",
                                tint = Color.White,
                            )
                        }
                        IconButton(
                            onClick = onEnterPip,
                            modifier = Modifier.testTag("player_pip_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PictureInPictureAlt,
                                contentDescription = "Picture in picture",
                                tint = Color.White,
                            )
                        }
                        IconButton(
                            onClick = onToggleOrientation,
                            modifier = Modifier.testTag("player_rotate_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ScreenRotation,
                                contentDescription = "Rotate screen",
                                tint = Color.White,
                            )
                        }
                        FilledTonalIconButton(
                            onClick = {
                                controlsLocked = true
                                showUnlockPill = true
                                unlockRevealCounter += 1
                            },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = Color.White.copy(alpha = 0.16f),
                                contentColor = Color.White,
                            ),
                            modifier = Modifier.testTag("player_lock_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = "Lock controls",
                            )
                        }
                    }
                }
            }
        }

        // Transient sponsor-skip / speed notice badge
        AnimatedVisibility(
            visible = localBanner != null && !isInPip,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 96.dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                shape = RoundedCornerShape(999.dp),
                tonalElevation = 4.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.FastForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = localBanner.orEmpty(),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}
