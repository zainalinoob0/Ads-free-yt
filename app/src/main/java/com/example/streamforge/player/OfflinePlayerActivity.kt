package com.example.streamforge.player

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.drawable.Icon as AndroidIcon
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.R
import com.example.streamforge.StreamForgeApp
import com.example.streamforge.model.AppPreferences
import com.example.streamforge.model.DownloadItem
import com.example.streamforge.model.DownloadStatus
import com.example.streamforge.model.MediaLaunchRequest
import com.example.streamforge.ui.screens.hideSystemBarsForImmersive
import com.example.streamforge.ui.screens.showSystemBarsAfterImmersive
import com.example.ui.theme.StreamForgeTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

fun DownloadItem.isOfflineAudio(): Boolean {
    val lower = (title + " " + localPath).lowercase()
    return lower.endsWith(".m4a") || lower.endsWith(".mp3") || lower.endsWith(".aac") ||
        lower.endsWith(".ogg") || lower.endsWith(".opus") ||
        qualityLabel.equals("Audio", ignoreCase = true)
}

fun DownloadItem.isOfflineShort(): Boolean =
    !isOfflineAudio() && (isShort || title.startsWith("Short_", ignoreCase = true))

fun DownloadItem.cleanDisplayTitle(): String =
    title
        .removePrefix("Video_")
        .removePrefix("Short_")
        .substringBeforeLast('.')
        .replace(Regex("_[A-Za-z0-9_-]{11}$"), "")
        .replace('_', ' ')
        .trim()
        .ifEmpty { title }

fun DownloadItem.preferredThumbModel(): Any? {
    if (localThumbPath.isNotBlank()) {
        val f = File(localThumbPath)
        if (f.exists() && f.length() > 0L) return f
    }
    return thumbnailUrl.takeIf { it.isNotBlank() }
}

/**
 * Dedicated standalone player for offline YouTube videos, Shorts, and audio files.
 * Works 100% offline using Media3 ExoPlayer + DefaultDataSource directly from device storage.
 * - Videos/Audio mode: cinema viewport, double-tap seek, scrubber, speed, loop, and Up Next queue.
 * - Shorts mode: vertical-swipe pager with tap-to-pause, rail controls, and looping.
 * - Hides mobile system bars (time, battery, nav buttons) ONLY in landscape orientation.
 */
class OfflinePlayerActivity : ComponentActivity() {

    companion object {
        const val EXTRA_DOWNLOAD_ID = "extra_download_id"
        const val EXTRA_START_MODE = "extra_start_mode"
        const val MODE_VIDEOS = "VIDEOS"
        const val MODE_SHORTS = "SHORTS"

        private const val ACTION_OFFLINE_PIP_TOGGLE = "com.example.alonetube.OFFLINE_PIP_TOGGLE"
        private const val ACTION_OFFLINE_PIP_PREV = "com.example.alonetube.OFFLINE_PIP_PREV"
        private const val ACTION_OFFLINE_PIP_NEXT = "com.example.alonetube.OFFLINE_PIP_NEXT"

        fun launch(
            context: Context,
            downloadId: String? = null,
            startMode: String? = null,
        ) {
            val intent = Intent(context, OfflinePlayerActivity::class.java).apply {
                if (!downloadId.isNullOrBlank()) putExtra(EXTRA_DOWNLOAD_ID, downloadId)
                if (!startMode.isNullOrBlank()) putExtra(EXTRA_START_MODE, startMode)
            }
            context.startActivity(intent)
        }
    }

    private var isInPip by mutableStateOf(false)
    private var currentMode by mutableStateOf(MODE_VIDEOS)
    private var selectedDownloadId by mutableStateOf<String?>(null)
    private var isCurrentlyPlaying by mutableStateOf(false)
    private var pipEnabled by mutableStateOf(true)
    private var seekSeconds by mutableIntStateOf(10)
    private var isLandscapeLocked by mutableStateOf(false)
    private var pipCommandTick by mutableIntStateOf(0)
    private var pipCommandAction by mutableStateOf("")
    private var pipReceiverRegistered = false

    private val pipReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_OFFLINE_PIP_TOGGLE -> {
                    pipCommandAction = "TOGGLE"
                    pipCommandTick += 1
                    window?.decorView?.postDelayed({ syncPipParams() }, 180L)
                }
                ACTION_OFFLINE_PIP_PREV -> {
                    pipCommandAction = "PREV"
                    pipCommandTick += 1
                }
                ACTION_OFFLINE_PIP_NEXT -> {
                    pipCommandAction = "NEXT"
                    pipCommandTick += 1
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val app = application as StreamForgeApp
        applyIntent(intent, app.downloadManager.downloads.value)

        lifecycleScope.launch {
            val prefs = app.preferencesStore.preferences.first()
            pipEnabled = prefs.pipEnabled
            seekSeconds = prefs.pipSeekSeconds
            syncPipParams()
        }

        val filter = IntentFilter().apply {
            addAction(ACTION_OFFLINE_PIP_TOGGLE)
            addAction(ACTION_OFFLINE_PIP_PREV)
            addAction(ACTION_OFFLINE_PIP_NEXT)
        }
        ContextCompat.registerReceiver(this, pipReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        pipReceiverRegistered = true

        syncSystemBars()

        setContent {
            val allDownloads by app.downloadManager.downloads.collectAsStateWithLifecycle()
            val prefs by app.preferencesStore.preferences.collectAsStateWithLifecycle(initialValue = AppPreferences())

            LaunchedEffect(prefs.pipEnabled, prefs.pipSeekSeconds) {
                pipEnabled = prefs.pipEnabled
                seekSeconds = prefs.pipSeekSeconds
                syncPipParams()
            }

            val completed = remember(allDownloads) {
                allDownloads.filter {
                    it.status == DownloadStatus.COMPLETED &&
                        it.localPath.isNotBlank() &&
                        File(it.localPath).exists()
                }
            }
            val offlineVideos = remember(completed) { completed.filter { !it.isOfflineShort() } }
            val offlineShorts = remember(completed) { completed.filter { it.isOfflineShort() } }

            StreamForgeTheme(darkTheme = true) {
                if (currentMode == MODE_SHORTS) {
                    val startShortIdx = remember(offlineShorts, selectedDownloadId) {
                        offlineShorts.indexOfFirst { it.id == selectedDownloadId }.coerceAtLeast(0)
                    }
                    OfflineShortsPager(
                        shorts = offlineShorts,
                        initialIndex = startShortIdx,
                        isInPip = isInPip,
                        hasVideosToSwitch = offlineVideos.isNotEmpty(),
                        activeCommandTick = pipCommandTick,
                        activeCommandAction = pipCommandAction,
                        onActiveShortChanged = { item, playing ->
                            selectedDownloadId = item.id
                            isCurrentlyPlaying = playing
                            syncPipParams()
                        },
                        onSwitchToVideos = {
                            currentMode = MODE_VIDEOS
                            selectedDownloadId = offlineVideos.firstOrNull()?.id
                            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                            isLandscapeLocked = false
                            syncSystemBars()
                            syncPipParams()
                        },
                        onEnterPip = { enterPipIfPossible() },
                        onOpenExternal = { item -> openInExternalPlayer(item) },
                        onBack = { finish() },
                    )
                } else {
                    val startVideoIdx = remember(offlineVideos, selectedDownloadId) {
                        offlineVideos.indexOfFirst { it.id == selectedDownloadId }.coerceAtLeast(0)
                    }
                    OfflineVideoPlayerView(
                        videos = offlineVideos,
                        initialIndex = startVideoIdx,
                        seekStepSeconds = seekSeconds,
                        isInPip = isInPip,
                        hasShortsToSwitch = offlineShorts.isNotEmpty(),
                        activeCommandTick = pipCommandTick,
                        activeCommandAction = pipCommandAction,
                        onActiveVideoChanged = { item, playing ->
                            selectedDownloadId = item.id
                            isCurrentlyPlaying = playing
                            syncPipParams()
                        },
                        onSwitchToShorts = {
                            currentMode = MODE_SHORTS
                            selectedDownloadId = offlineShorts.firstOrNull()?.id
                            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                            isLandscapeLocked = false
                            syncSystemBars()
                            syncPipParams()
                        },
                        onToggleOrientation = {
                            isLandscapeLocked = !isLandscapeLocked
                            requestedOrientation = if (isLandscapeLocked) {
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            } else {
                                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                            }
                        },
                        onEnterPip = { enterPipIfPossible() },
                        onOpenExternal = { item -> openInExternalPlayer(item) },
                        onBack = { finish() },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val app = application as StreamForgeApp
        applyIntent(intent, app.downloadManager.downloads.value)
        syncSystemBars()
        syncPipParams()
    }

    private fun applyIntent(intent: Intent?, allDownloads: List<DownloadItem>) {
        val reqId = intent?.getStringExtra(EXTRA_DOWNLOAD_ID)
        val reqMode = intent?.getStringExtra(EXTRA_START_MODE)
        val targetItem = reqId?.let { id -> allDownloads.firstOrNull { it.id == id } }
        selectedDownloadId = targetItem?.id ?: reqId
        currentMode = when {
            reqMode == MODE_SHORTS -> MODE_SHORTS
            reqMode == MODE_VIDEOS -> MODE_VIDEOS
            targetItem?.isOfflineShort() == true -> MODE_SHORTS
            else -> MODE_VIDEOS
        }
    }

    private fun openInExternalPlayer(item: DownloadItem) {
        val f = File(item.localPath)
        if (!f.exists()) return
        ExternalPlayerLauncher.open(
            this,
            MediaLaunchRequest(
                url = "file://${f.absolutePath}",
                title = item.cleanDisplayTitle(),
                subtitle = item.channelName.ifBlank { "Offline Download" },
                sourceLabel = "Offline",
            ),
        )
    }

    /**
     * Hide mobile system bars (time, battery, signal, nav buttons) ONLY in landscape.
     * In portrait, always show system bars cleanly.
     */
    private fun syncSystemBars() {
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (isLandscape && !isInPip && currentMode == MODE_VIDEOS) {
            hideSystemBarsForImmersive(window)
        } else {
            showSystemBarsAfterImmersive(window)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        syncSystemBars()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) syncSystemBars()
    }

    private fun createPipAction(iconRes: Int, title: String, action: String, reqCode: Int): RemoteAction {
        val intent = Intent(action).setPackage(packageName)
        val pending = PendingIntent.getBroadcast(
            this,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return RemoteAction(AndroidIcon.createWithResource(this, iconRes), title, title, pending)
    }

    private fun buildPipParams(): PictureInPictureParams? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        val isShort = currentMode == MODE_SHORTS
        val ratio = if (isShort) Rational(9, 16) else Rational(16, 9)
        val playPause = if (isCurrentlyPlaying) {
            createPipAction(R.drawable.ic_pip_pause, "Pause", ACTION_OFFLINE_PIP_TOGGLE, 302)
        } else {
            createPipAction(R.drawable.ic_pip_play, "Play", ACTION_OFFLINE_PIP_TOGGLE, 302)
        }
        val actions = if (isShort) {
            listOf(
                createPipAction(R.drawable.ic_pip_prev, "Prev", ACTION_OFFLINE_PIP_PREV, 301),
                playPause,
                createPipAction(R.drawable.ic_pip_next, "Next", ACTION_OFFLINE_PIP_NEXT, 303),
            )
        } else {
            listOf(
                createPipAction(R.drawable.ic_pip_rewind, "-${seekSeconds}s", ACTION_OFFLINE_PIP_PREV, 311),
                playPause,
                createPipAction(R.drawable.ic_pip_forward, "+${seekSeconds}s", ACTION_OFFLINE_PIP_NEXT, 313),
            )
        }
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(ratio)
            .setActions(actions)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(pipEnabled && isCurrentlyPlaying)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    private fun syncPipParams() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            buildPipParams()?.let { runCatching { setPictureInPictureParams(it) } }
        }
    }

    private fun enterPipIfPossible() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !isInPip) {
            buildPipParams()?.let { runCatching { enterPictureInPictureMode(it) } }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && pipEnabled && isCurrentlyPlaying) {
            enterPipIfPossible()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPip = isInPictureInPictureMode
        syncSystemBars()
    }

    override fun onDestroy() {
        if (pipReceiverRegistered) {
            runCatching { unregisterReceiver(pipReceiver) }
            pipReceiverRegistered = false
        }
        super.onDestroy()
    }
}
