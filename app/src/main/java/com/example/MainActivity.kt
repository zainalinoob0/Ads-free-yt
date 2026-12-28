package com.example

import android.Manifest
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.Icon as AndroidIcon
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.streamforge.model.AppFocusMode
import com.example.streamforge.model.CustomDownloadSite
import com.example.streamforge.model.DownloadItem
import com.example.streamforge.model.DownloadStatus
import com.example.streamforge.model.MediaLaunchRequest
import com.example.streamforge.model.SourceType
import com.example.streamforge.model.ToolbarAction
import com.example.streamforge.model.VideoQualityCap
import com.example.streamforge.player.OfflinePlayerActivity
import com.example.streamforge.ui.HubSubTab
import com.example.streamforge.ui.MainTab
import com.example.streamforge.ui.StreamForgeViewModel
import com.example.streamforge.ui.YouTubeMode
import com.example.streamforge.ui.components.CustomDownloadDialog
import com.example.streamforge.ui.screens.AccountsManagerSheet
import com.example.streamforge.ui.screens.ActiveWebViewController
import com.example.streamforge.ui.screens.ActivityFullscreenVideoOverlay
import com.example.streamforge.ui.screens.AdFreeYouTubeWebView
import com.example.streamforge.ui.screens.CustomSiteBrowserDialog
import com.example.streamforge.ui.screens.FeedsScreen
import com.example.streamforge.ui.screens.FullscreenOverlayHost
import com.example.streamforge.ui.screens.HubScreen
import com.example.streamforge.ui.screens.OfflineLibraryScreen
import com.example.streamforge.ui.screens.WebCommandType
import com.example.streamforge.ui.screens.YOUTUBE_MUSIC_HOME_URL
import com.example.streamforge.ui.screens.YouTubeScreen
import com.example.streamforge.ui.screens.hideSystemBarsForImmersive
import com.example.streamforge.ui.screens.showSystemBarsAfterImmersive
import com.example.ui.theme.StreamForgeTheme
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    companion object {
        private const val ACTION_PIP_TOGGLE_PLAY = "com.example.alonetube.PIP_TOGGLE_PLAY"
        private const val ACTION_PIP_PREV_SHORT = "com.example.alonetube.PIP_PREV_SHORT"
        private const val ACTION_PIP_NEXT_SHORT = "com.example.alonetube.PIP_NEXT_SHORT"
        private const val ACTION_PIP_SEEK_BACK = "com.example.alonetube.PIP_SEEK_BACK"
        private const val ACTION_PIP_SEEK_FORWARD = "com.example.alonetube.PIP_SEEK_FORWARD"
    }

    private val viewModel: StreamForgeViewModel by viewModels()
    private var isInPip by mutableStateOf(false)
    private var pipReceiverRegistered = false
    private var immersivePlaybackActive = false
    private val pendingPipRunnables = mutableListOf<Runnable>()

    private fun schedulePipRunnable(delayMs: Long, block: () -> Unit) {
        val r = Runnable { block() }
        pendingPipRunnables.add(r)
        window?.decorView?.postDelayed(r, delayMs)
    }

    private fun cancelPendingPipResumes() {
        val decor = window?.decorView
        pendingPipRunnables.forEach { decor?.removeCallbacks(it) }
        pendingPipRunnables.clear()
    }

    private val pipActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val isMusic = viewModel.selectedTab.value == MainTab.MUSIC
            val step = viewModel.preferences.value.pipSeekSeconds
            val dispatch = { cmd: WebCommandType ->
                if (!ActiveWebViewController.dispatchCommand(isMusic, cmd)) {
                    viewModel.sendWebCommand(cmd)
                }
            }
            when (intent?.action) {
                ACTION_PIP_TOGGLE_PLAY -> {
                    cancelPendingPipResumes()
                    dispatch(WebCommandType.TOGGLE_PLAY_PAUSE)
                    window?.decorView?.postDelayed({ syncPipParams() }, 200L)
                    window?.decorView?.postDelayed({ syncPipParams() }, 500L)
                }
                ACTION_PIP_PREV_SHORT -> dispatch(WebCommandType.PREV_SHORT)
                ACTION_PIP_NEXT_SHORT -> dispatch(WebCommandType.NEXT_SHORT)
                ACTION_PIP_SEEK_BACK -> {
                    val cmd = when (step) {
                        5 -> WebCommandType.SEEK_BACK_5
                        15 -> WebCommandType.SEEK_BACK_15
                        else -> WebCommandType.SEEK_BACK_10
                    }
                    dispatch(cmd)
                }
                ACTION_PIP_SEEK_FORWARD -> {
                    val cmd = when (step) {
                        5 -> WebCommandType.SEEK_FORWARD_5
                        15 -> WebCommandType.SEEK_FORWARD_15
                        else -> WebCommandType.SEEK_FORWARD_10
                    }
                    dispatch(cmd)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        val filter = IntentFilter().apply {
            addAction(ACTION_PIP_TOGGLE_PLAY)
            addAction(ACTION_PIP_PREV_SHORT)
            addAction(ACTION_PIP_NEXT_SHORT)
            addAction(ACTION_PIP_SEEK_BACK)
            addAction(ACTION_PIP_SEEK_FORWARD)
        }
        ContextCompat.registerReceiver(this, pipActionReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        pipReceiverRegistered = true

        ActiveWebViewController.setDirectPlaybackListener { playing, isWatchOrShort, isShort ->
            viewModel.setMediaPlaying(playing, isWatchOrShort, isShort)
            syncPipParams()
        }

        setContent {
            val prefs by viewModel.preferences.collectAsStateWithLifecycle()
            StreamForgeTheme(darkTheme = prefs.darkTheme) {
                LaunchedEffect(prefs.pipEnabled, prefs.pipSeekSeconds) { syncPipParams() }
                StreamForgeRoot(
                    viewModel = viewModel,
                    isInPip = isInPip,
                    onEnterPip = ::enterAppPip,
                    onSyncPip = ::syncPipParams,
                )
            }
        }
    }

    override fun onDestroy() {
        cancelPendingPipResumes()
        ActiveWebViewController.setDirectPlaybackListener(null)
        if (pipReceiverRegistered) {
            runCatching { unregisterReceiver(pipActionReceiver) }
            pipReceiverRegistered = false
        }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun createPipAction(
        iconRes: Int,
        title: String,
        action: String,
        requestCode: Int,
    ): RemoteAction {
        val intent = Intent(action).setPackage(packageName)
        val pending = PendingIntent.getBroadcast(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return RemoteAction(AndroidIcon.createWithResource(this, iconRes), title, title, pending)
    }

    private fun buildPipParams(
        autoEnter: Boolean,
        isShort: Boolean = false,
        isPlaying: Boolean = true,
        seekSeconds: Int = 10,
    ): PictureInPictureParams? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        val step = when (seekSeconds) {
            5, 10, 15 -> seekSeconds
            else -> 10
        }
        val ratio = if (isShort) Rational(9, 16) else Rational(16, 9)
        val playPauseAction = if (isPlaying) {
            createPipAction(R.drawable.ic_pip_pause, "Pause", ACTION_PIP_TOGGLE_PLAY, if (isShort) 102 else 202)
        } else {
            createPipAction(R.drawable.ic_pip_play, "Play", ACTION_PIP_TOGGLE_PLAY, if (isShort) 102 else 202)
        }
        val actions = if (isShort) {
            listOf(
                createPipAction(R.drawable.ic_pip_prev, "Back", ACTION_PIP_PREV_SHORT, 101),
                playPauseAction,
                createPipAction(R.drawable.ic_pip_next, "Next", ACTION_PIP_NEXT_SHORT, 103),
            )
        } else {
            listOf(
                createPipAction(R.drawable.ic_pip_rewind, "-${step}s", ACTION_PIP_SEEK_BACK, 201),
                playPauseAction,
                createPipAction(R.drawable.ic_pip_forward, "+${step}s", ACTION_PIP_SEEK_FORWARD, 203),
            )
        }
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(ratio)
            .setActions(actions)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    private fun canEnterPipNow(): Boolean {
        val prefs = viewModel.preferences.value
        val tab = viewModel.selectedTab.value
        val playing = viewModel.isMediaPlaying.value
        val onWatchOrShort = viewModel.isWatchOrShortsPage.value
        return prefs.pipEnabled && playing && onWatchOrShort && (tab == MainTab.VIDEO || tab == MainTab.MUSIC)
    }

    fun syncPipParams() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val shouldAuto = canEnterPipNow()
            buildPipParams(
                autoEnter = shouldAuto,
                isShort = viewModel.isPlayingShort.value,
                isPlaying = viewModel.isMediaPlaying.value,
                seekSeconds = viewModel.preferences.value.pipSeekSeconds,
            )?.let { runCatching { setPictureInPictureParams(it) } }
        }
    }

    private fun syncImmersiveBars() {
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val tab = viewModel.selectedTab.value
        val onWatchOrShort = viewModel.isWatchOrShortsPage.value
        val inFullscreen = FullscreenOverlayHost.isActive
        // Hide time, battery, and nav bar ONLY in landscape fullscreen or landscape watch/Shorts;
        // always keep them visible in portrait! Do NOT pop bars back up when pausing in landscape.
        val shouldHide = isLandscape && !isInPip && (
            inFullscreen || (onWatchOrShort && (tab == MainTab.VIDEO || tab == MainTab.MUSIC))
            )
        immersivePlaybackActive = shouldHide
        if (shouldHide) {
            hideSystemBarsForImmersive(window)
        } else {
            showSystemBarsAfterImmersive(window)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        syncImmersiveBars()
        window?.decorView?.postDelayed({ syncImmersiveBars() }, 150L)
    }

    override fun onResume() {
        super.onResume()
        if (!isInPip) {
            cancelPendingPipResumes()
            val isMusic = viewModel.selectedTab.value == MainTab.MUSIC
            ActiveWebViewController.setPipActive(isMusic, false)
            ActiveWebViewController.clearTransitionGuard(isMusic)
            syncImmersiveBars()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            syncImmersiveBars()
        }
    }

    override fun onPause() {
        super.onPause()
        val prefs = viewModel.preferences.value
        val isMusic = viewModel.selectedTab.value == MainTab.MUSIC
        if (isInPip || canEnterPipNow() || (prefs.backgroundPlayEnabled && viewModel.isMediaPlaying.value)) {
            cancelPendingPipResumes()
            ActiveWebViewController.protectTransition(isMusic, 1800L)
            listOf(150L, 450L).forEach { delayMs ->
                schedulePipRunnable(delayMs) {
                    ActiveWebViewController.dispatchCommand(isMusic, WebCommandType.RESUME_IF_ACTIVE)
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        val prefs = viewModel.preferences.value
        val isMusic = viewModel.selectedTab.value == MainTab.MUSIC
        if (isInPip || (prefs.backgroundPlayEnabled && viewModel.isMediaPlaying.value)) {
            ActiveWebViewController.protectTransition(isMusic, 1800L)
            schedulePipRunnable(220L) {
                ActiveWebViewController.dispatchCommand(isMusic, WebCommandType.RESUME_IF_ACTIVE)
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val isMusic = viewModel.selectedTab.value == MainTab.MUSIC
        if (canEnterPipNow() || (viewModel.preferences.value.backgroundPlayEnabled && viewModel.isMediaPlaying.value)) {
            ActiveWebViewController.protectTransition(isMusic, 1800L)
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && !isInPip && canEnterPipNow()) {
            enterAppPip()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPip = isInPictureInPictureMode
        val isMusic = viewModel.selectedTab.value == MainTab.MUSIC
        cancelPendingPipResumes()
        ActiveWebViewController.setPipActive(isMusic, isInPictureInPictureMode)
        syncImmersiveBars()
        if (isInPictureInPictureMode) {
            ActiveWebViewController.protectTransition(isMusic, 1800L)
            syncPipParams()
            listOf(160L, 480L).forEach { delayMs ->
                schedulePipRunnable(delayMs) {
                    ActiveWebViewController.dispatchCommand(isMusic, WebCommandType.RESUME_IF_ACTIVE)
                    syncPipParams()
                }
            }
        }
    }

    fun enterAppPip() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !isInPip) {
            if (!viewModel.isMediaPlaying.value || !viewModel.isWatchOrShortsPage.value) {
                viewModel.postBanner("Play a video or Short first to use Picture-in-Picture")
                return
            }
            runCatching {
                val params = buildPipParams(
                    autoEnter = canEnterPipNow(),
                    isShort = viewModel.isPlayingShort.value,
                    isPlaying = viewModel.isMediaPlaying.value,
                    seekSeconds = viewModel.preferences.value.pipSeekSeconds,
                ) ?: return
                enterPictureInPictureMode(params)
            }.onFailure {
                viewModel.postBanner("Picture-in-Picture is not supported on this device")
            }
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                intent.dataString?.takeIf { it.isNotBlank() }?.let { raw ->
                    viewModel.handleIncomingSharedOrMagnet(raw, this)
                }
            }
            Intent.ACTION_SEND -> {
                if (intent.type == "text/plain") {
                    intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }?.let { raw ->
                        viewModel.handleIncomingSharedOrMagnet(raw, this)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StreamForgeRoot(
    viewModel: StreamForgeViewModel,
    isInPip: Boolean,
    onEnterPip: () -> Unit,
    onSyncPip: () -> Unit,
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val selectedHubTab by viewModel.selectedHubTab.collectAsStateWithLifecycle()
    val pasteInput by viewModel.pasteInput.collectAsStateWithLifecycle()
    val youtubeQuery by viewModel.youtubeQuery.collectAsStateWithLifecycle()
    val youtubePlayerResult by viewModel.youtubePlayerResult.collectAsStateWithLifecycle()
    val youtubeSearchResult by viewModel.youtubeSearchResult.collectAsStateWithLifecycle()
    val adBlockStats by viewModel.adBlockStats.collectAsStateWithLifecycle()
    val customRules by viewModel.customRules.collectAsStateWithLifecycle()
    val bundledHosts by viewModel.bundledHosts.collectAsStateWithLifecycle()
    val adTestResult by viewModel.adTestResult.collectAsStateWithLifecycle()
    val torrents by viewModel.torrents.collectAsStateWithLifecycle()
    val serverPort by viewModel.torrentServerPort.collectAsStateWithLifecycle()
    val serverRunning by viewModel.torrentServerRunning.collectAsStateWithLifecycle()
    val plugins by viewModel.plugins.collectAsStateWithLifecycle()
    val allExtensionsEnabled by viewModel.allExtensionsEnabled.collectAsStateWithLifecycle()
    val lastHookLog by viewModel.lastHookLog.collectAsStateWithLifecycle()
    val extensionTestResult by viewModel.extensionTestResult.collectAsStateWithLifecycle()
    val apifyState by viewModel.apifyState.collectAsStateWithLifecycle()
    val proxyState by viewModel.proxyState.collectAsStateWithLifecycle()
    val batchQueryState by viewModel.batchQueryState.collectAsStateWithLifecycle()
    val discoveredSiteMedia by viewModel.discoveredSiteMedia.collectAsStateWithLifecycle()
    val isScanningSite by viewModel.isScanningSite.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val authAccount by viewModel.authAccount.collectAsStateWithLifecycle()
    val showAccountSheet by viewModel.showAccountSheet.collectAsStateWithLifecycle()
    val customDownloadState by viewModel.customDownloadState.collectAsStateWithLifecycle()
    val customSiteBrowserState by viewModel.customSiteBrowserState.collectAsStateWithLifecycle()
    val youtubeMode by viewModel.youtubeMode.collectAsStateWithLifecycle()
    val youtubeWebUrl by viewModel.youtubeWebUrl.collectAsStateWithLifecycle()
    val youtubeReloadToken by viewModel.youtubeReloadToken.collectAsStateWithLifecycle()
    val musicWebUrl by viewModel.musicWebUrl.collectAsStateWithLifecycle()
    val musicReloadToken by viewModel.musicReloadToken.collectAsStateWithLifecycle()
    val videoCommandEvent by viewModel.videoCommandEvent.collectAsStateWithLifecycle()
    val musicCommandEvent by viewModel.musicCommandEvent.collectAsStateWithLifecycle()
    val sleepTimerMin by viewModel.sleepTimerMinutesLeft.collectAsStateWithLifecycle()
    val isMediaPlaying by viewModel.isMediaPlaying.collectAsStateWithLifecycle()
    val isWatchOrShortsPage by viewModel.isWatchOrShortsPage.collectAsStateWithLifecycle()
    val isPlayingShort by viewModel.isPlayingShort.collectAsStateWithLifecycle()
    val rssChannels by viewModel.rssChannels.collectAsStateWithLifecycle()
    val customDownloadSites by viewModel.customDownloadSites.collectAsStateWithLifecycle()
    val rssFeedResult by viewModel.rssFeedResult.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    var showOpenUrlDialog by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var hasOpenedMusic by remember { mutableStateOf(false) }
    var menuFracX by remember { mutableFloatStateOf(1f) }
    var menuFracY by remember { mutableFloatStateOf(0f) }

    fun playLocalDownload(item: DownloadItem) {
        val path = item.localPath
        if (path.isNotBlank() && File(path).exists()) {
            OfflinePlayerActivity.launch(
                context = context,
                downloadId = item.id,
            )
        } else {
            viewModel.postBanner("File not found on disk")
        }
    }

    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isFullscreenActive = FullscreenOverlayHost.isActive
    LaunchedEffect(selectedTab, prefs.pipEnabled, prefs.pipSeekSeconds, isMediaPlaying, isWatchOrShortsPage, isPlayingShort, isInPip, isLandscape, isFullscreenActive) {
        if (selectedTab == MainTab.MUSIC) {
            hasOpenedMusic = true
        }
        onSyncPip()
        (context as? MainActivity)?.let { act ->
            val shouldHide = isLandscape && !isInPip && (
                isFullscreenActive || (isWatchOrShortsPage && (selectedTab == MainTab.VIDEO || selectedTab == MainTab.MUSIC))
                )
            if (shouldHide) {
                hideSystemBarsForImmersive(act.window)
            } else if (!isInPip) {
                showSystemBarsAfterImmersive(act.window)
            }
        }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { /* Continue gracefully */ }

    fun requestNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun currentActiveMediaUrl(): String =
        if (selectedTab == MainTab.MUSIC) musicWebUrl else youtubeWebUrl

    fun shareCurrentUrl() {
        val url = currentActiveMediaUrl()
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, url)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share link"))
    }

    fun handleToolbarAction(action: ToolbarAction) {
        when (action) {
            ToolbarAction.LIBRARY -> {
                viewModel.selectHubSubTab(HubSubTab.HOME)
                viewModel.selectTab(MainTab.FORGE)
            }
            ToolbarAction.FEEDS -> viewModel.selectTab(MainTab.FEEDS)
            ToolbarAction.SWITCH_YT_MUSIC -> viewModel.toggleVideoMusic()
            ToolbarAction.DOWNLOADS -> {
                if (selectedTab == MainTab.VIDEO || selectedTab == MainTab.MUSIC) {
                    requestNotificationsIfNeeded()
                    viewModel.openCustomDownloadForUrl(
                        currentActiveMediaUrl(),
                        if (selectedTab == MainTab.MUSIC) "YouTube Music" else "YouTube Video",
                    )
                } else {
                    viewModel.selectHubSubTab(HubSubTab.DOWNLOADS)
                    viewModel.selectTab(MainTab.FORGE)
                }
            }
            ToolbarAction.SETTINGS -> {
                viewModel.selectHubSubTab(HubSubTab.SETTINGS)
                viewModel.selectTab(MainTab.FORGE)
            }
            ToolbarAction.TORRENT -> {
                viewModel.selectHubSubTab(HubSubTab.TORRENT)
                viewModel.selectTab(MainTab.FORGE)
            }
            ToolbarAction.PLUGINS -> {
                viewModel.selectHubSubTab(HubSubTab.PLUGINS)
                viewModel.selectTab(MainTab.FORGE)
            }
            ToolbarAction.ADBLOCK -> {
                viewModel.selectHubSubTab(HubSubTab.ADBLOCK)
                viewModel.selectTab(MainTab.FORGE)
            }
            ToolbarAction.INNERTUBE -> {
                viewModel.selectYouTubeMode(
                    if (selectedTab == MainTab.VIDEO && youtubeMode == YouTubeMode.INNERTUBE) {
                        YouTubeMode.AD_FREE_WEB
                    } else {
                        YouTubeMode.INNERTUBE
                    },
                )
                viewModel.selectTab(MainTab.VIDEO)
            }
            ToolbarAction.ACCOUNTS -> viewModel.openAccountSheet()
            ToolbarAction.BACK -> viewModel.sendWebCommand(WebCommandType.BACK)
            ToolbarAction.FORWARD -> viewModel.sendWebCommand(WebCommandType.FORWARD)
            ToolbarAction.RELOAD -> viewModel.sendWebCommand(WebCommandType.RELOAD)
            ToolbarAction.HOME -> viewModel.sendWebCommand(WebCommandType.HOME)
            ToolbarAction.DESKTOP -> viewModel.setDesktopSite(!prefs.desktopSite)
            ToolbarAction.OPEN_URL -> showOpenUrlDialog = true
            ToolbarAction.SHARE -> shareCurrentUrl()
            ToolbarAction.SLEEP_TIMER -> showSleepTimerDialog = true
        }
    }

    fun isActionActive(action: ToolbarAction): Boolean = when (action) {
        ToolbarAction.LIBRARY -> selectedTab == MainTab.FORGE && selectedHubTab == HubSubTab.HOME
        ToolbarAction.FEEDS -> selectedTab == MainTab.FEEDS
        ToolbarAction.SWITCH_YT_MUSIC -> selectedTab == MainTab.MUSIC
        ToolbarAction.DOWNLOADS -> selectedTab == MainTab.FORGE && selectedHubTab == HubSubTab.DOWNLOADS
        ToolbarAction.SETTINGS -> selectedTab == MainTab.FORGE && selectedHubTab == HubSubTab.SETTINGS
        ToolbarAction.TORRENT -> selectedTab == MainTab.FORGE && selectedHubTab == HubSubTab.TORRENT
        ToolbarAction.PLUGINS -> selectedTab == MainTab.FORGE && selectedHubTab == HubSubTab.PLUGINS
        ToolbarAction.ADBLOCK -> selectedTab == MainTab.FORGE && selectedHubTab == HubSubTab.ADBLOCK
        ToolbarAction.INNERTUBE -> selectedTab == MainTab.VIDEO && youtubeMode == YouTubeMode.INNERTUBE
        ToolbarAction.DESKTOP -> prefs.desktopSite
        ToolbarAction.SLEEP_TIMER -> sleepTimerMin != null
        else -> false
    }

    LaunchedEffect(statusBanner) {
        val msg = statusBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearBanner()
    }

    BackHandler(enabled = selectedTab != MainTab.VIDEO || youtubeMode == YouTubeMode.INNERTUBE) {
        if (selectedTab == MainTab.VIDEO && youtubeMode == YouTubeMode.INNERTUBE) {
            viewModel.selectYouTubeMode(YouTubeMode.AD_FREE_WEB)
        } else {
            viewModel.selectTab(MainTab.VIDEO)
        }
    }

    // Never close an actively playing video or Short on Back press: enter PiP or keep playing in background
    val keepAliveOnBack = selectedTab == MainTab.VIDEO &&
        youtubeMode == YouTubeMode.AD_FREE_WEB &&
        isWatchOrShortsPage &&
        isMediaPlaying &&
        !isInPip
    BackHandler(enabled = keepAliveOnBack) {
        if (prefs.pipEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            onEnterPip()
        } else if (prefs.backgroundPlayEnabled) {
            (context as? android.app.Activity)?.moveTaskToBack(true)
        } else {
            viewModel.sendWebCommand(WebCommandType.BACK)
        }
    }

    // Keep the 3-dot menu (Download Video/Audio, PiP, Auto-Save, Quality) visible in portrait playback.
    // Hide only in PiP, Settings, or immersive landscape fullscreen/watch mode.
    val showMenu = !isInPip &&
        !(isLandscape && (isFullscreenActive || isWatchOrShortsPage)) &&
        !(selectedTab == MainTab.FORGE && selectedHubTab == HubSubTab.SETTINGS)
    val offlineReadyCount = downloads.count { it.status == DownloadStatus.COMPLETED }

    val scaffoldInsets = if (isInPip || (isLandscape && (isFullscreenActive || isWatchOrShortsPage))) {
        WindowInsets(0, 0, 0, 0)
    } else {
        WindowInsets.safeDrawing
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        contentWindowInsets = scaffoldInsets,
        snackbarHost = { if (!isInPip) SnackbarHost(hostState = snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            val videoActive = selectedTab == MainTab.VIDEO
            val musicActive = selectedTab == MainTab.MUSIC
            val containerWidthPx = constraints.maxWidth.toFloat()
            val containerHeightPx = constraints.maxHeight.toFloat()
            val density = LocalDensity.current
            val menuTouchWidthPx = with(density) { 48.dp.toPx() }
            val menuTouchHeightPx = with(density) { 48.dp.toPx() }
            val menuMarginPx = with(density) { 6.dp.toPx() }

            YouTubeScreen(
                mode = youtubeMode,
                webUrl = youtubeWebUrl,
                reloadToken = youtubeReloadToken,
                preferences = prefs,
                adBlockInterceptor = viewModel.adBlockInterceptor,
                commandEvent = videoCommandEvent,
                query = youtubeQuery,
                playerResult = youtubePlayerResult,
                searchResult = youtubeSearchResult,
                onSelectMode = viewModel::selectYouTubeMode,
                onWebUrlChange = viewModel::updateYouTubeWebUrl,
                onAdBlocked = viewModel::incrementYouTubeAdsBlocked,
                onOpenCustomDownload = { url ->
                    requestNotificationsIfNeeded()
                    viewModel.openCustomDownloadForUrl(url)
                },
                onSaveCookies = viewModel::saveBrowserCookies,
                onQueryChange = viewModel::updateYoutubeQuery,
                onSubmitQuery = { q ->
                    if (q.contains("youtube.com", ignoreCase = true) || q.contains("youtu.be", ignoreCase = true)) {
                        viewModel.loadYouTubeVideo(q)
                    } else {
                        viewModel.searchYouTube(q)
                    }
                },
                onSelectVideo = { video -> viewModel.loadYouTubeVideo(video.videoId) },
                onPlayFormat = { info, fmt ->
                    viewModel.launchPlayer(
                        context,
                        MediaLaunchRequest(
                            url = fmt.url,
                            title = info.title,
                            subtitle = "${info.channelName} • ${fmt.qualityLabel}",
                            artworkUrl = info.thumbnailUrl,
                            sourceLabel = "YouTube",
                            videoId = info.videoId,
                        ),
                    )
                },
                onDownloadFormat = { info, fmt ->
                    requestNotificationsIfNeeded()
                    viewModel.enqueueVideoFormatDownload(info, fmt)
                },
                onEnterPip = onEnterPip,
                onOpenInAppPlayer = { url -> viewModel.openCurrentInBackgroundPlayer(context, url) },
                onPlaybackStateChanged = { playing -> viewModel.setMediaPlaying(playing, isWatchOrShortsPage, isPlayingShort) },
                onPlaybackContextChanged = viewModel::setMediaPlaying,
                onVideoOpenedForAutoDownload = viewModel::autoDownloadIfEligible,
                onRecommendedVideosFound = viewModel::autoDownloadRecommended,
                onSetFocusMode = viewModel::setFocusMode,
                onSelectCategory = viewModel::selectCategory,
                customDownloadSites = customDownloadSites,
                onOpenCustomDownloadSite = { siteId, mediaUrl ->
                    requestNotificationsIfNeeded()
                    viewModel.openCustomDownloadSiteById(siteId, mediaUrl)
                },
                isInPip = isInPip,
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(if (videoActive) 2f else 0f)
                    .alpha(if (videoActive) 1f else 0f),
            )

            // Lazy-mount Music WebView only after first visit so cold launch stays fast
            if (hasOpenedMusic) {
                AdFreeYouTubeWebView(
                    targetUrl = musicWebUrl,
                    homeUrl = YOUTUBE_MUSIC_HOME_URL,
                    isMusicMode = true,
                    preferences = prefs,
                    adBlockInterceptor = viewModel.adBlockInterceptor,
                    reloadToken = musicReloadToken,
                    commandEvent = musicCommandEvent,
                    onAdBlocked = viewModel::incrementYouTubeAdsBlocked,
                    onUrlChanged = viewModel::updateMusicWebUrl,
                    onOpenCustomDownload = { url ->
                        requestNotificationsIfNeeded()
                        viewModel.openCustomDownloadForUrl(url, "YouTube Music")
                    },
                    onSaveCookies = viewModel::saveBrowserCookies,
                    onEnterPip = onEnterPip,
                    onOpenInAppPlayer = { url -> viewModel.openCurrentInBackgroundPlayer(context, url) },
                    onPlaybackStateChanged = { playing -> viewModel.setMediaPlaying(playing, isWatchOrShortsPage, isPlayingShort) },
                    onPlaybackContextChanged = viewModel::setMediaPlaying,
                    onVideoOpenedForAutoDownload = viewModel::autoDownloadIfEligible,
                    isInPip = isInPip,
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(if (musicActive) 2f else 0f)
                        .alpha(if (musicActive) 1f else 0f),
                )
            }

            if (prefs.offlineModeEnabled && videoActive && !isInPip) {
                val offlineUsedBytes = remember(downloads) { viewModel.getOfflineUsedBytes() }
                val deviceFreeBytes = remember(downloads) { viewModel.getDeviceFreeStorageBytes(context) }
                val hasFolderPermission = remember(prefs.customDownloadFolderUri) {
                    viewModel.hasCustomFolderPermission(context)
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .zIndex(4f),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    OfflineLibraryScreen(
                        downloads = downloads,
                        preferences = prefs,
                        usedBytes = offlineUsedBytes,
                        deviceFreeBytes = deviceFreeBytes,
                        hasCustomFolderPermission = hasFolderPermission,
                        onPlayOffline = ::playLocalDownload,
                        onOpenOfflineVideos = {
                            OfflinePlayerActivity.launch(context, startMode = OfflinePlayerActivity.MODE_VIDEOS)
                        },
                        onOpenOfflineShorts = {
                            OfflinePlayerActivity.launch(context, startMode = OfflinePlayerActivity.MODE_SHORTS)
                        },
                        onExtractAudio = viewModel::extractAudioFromDownload,
                        onExportToDevice = { item -> viewModel.exportDownloadToDeviceDownloads(context, item) },
                        onOpenDownloadsManager = {
                            viewModel.selectHubSubTab(HubSubTab.DOWNLOADS)
                            viewModel.selectTab(MainTab.FORGE)
                        },
                        onGoOnline = { viewModel.setOfflineModeEnabled(false) },
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 780.dp),
                    )
                }
            }

            if (selectedTab == MainTab.FEEDS) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .zIndex(3f),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    FeedsScreen(
                        channels = rssChannels,
                        feedResult = rssFeedResult,
                        onRefreshFeeds = viewModel::refreshRssFeeds,
                        onAddChannel = viewModel::addRssChannel,
                        onRemoveChannel = viewModel::removeRssChannel,
                        onWatchInVideoTab = { item -> viewModel.openVideoInNouTube(item.watchUrl) },
                        onOpenNativePlayer = { item ->
                            viewModel.updateYoutubeQuery(item.watchUrl)
                            viewModel.selectYouTubeMode(YouTubeMode.INNERTUBE)
                            viewModel.selectTab(MainTab.VIDEO)
                            viewModel.loadYouTubeVideo(item.videoId)
                        },
                        onDownloadVideo = { item ->
                            requestNotificationsIfNeeded()
                            viewModel.openCustomDownloadForUrl(item.watchUrl, item.title)
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 780.dp),
                    )
                }
            }

            if (selectedTab == MainTab.FORGE) {
                ForgeHubPane(
                    viewModel = viewModel,
                    context = context,
                    onRequestNotifications = { requestNotificationsIfNeeded() },
                    currentActiveMediaUrl = ::currentActiveMediaUrl,
                    onPlayLocalDownload = ::playLocalDownload,
                )
            }

            // Subtle offline status pill when Offline Mode is enabled on Music tab
            if (prefs.offlineModeEnabled && !isInPip && musicActive) {
                Surface(
                    onClick = {
                        viewModel.selectHubSubTab(HubSubTab.DOWNLOADS)
                        viewModel.selectTab(MainTab.FORGE)
                    },
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.94f),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 10.dp, top = 8.dp)
                        .zIndex(8f)
                        .testTag("offline_mode_pill"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CloudOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Offline ($offlineReadyCount saved)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }

            // Moveable floating 3-dot all-options menu
            if (showMenu) {
                val maxOffsetX = (containerWidthPx - menuTouchWidthPx - menuMarginPx).coerceAtLeast(menuMarginPx)
                val maxOffsetY = (containerHeightPx - menuTouchHeightPx - menuMarginPx).coerceAtLeast(menuMarginPx)
                val currentX = (menuMarginPx + (maxOffsetX - menuMarginPx) * menuFracX).coerceIn(menuMarginPx, maxOffsetX)
                val currentY = (menuMarginPx + (maxOffsetY - menuMarginPx) * menuFracY).coerceIn(menuMarginPx, maxOffsetY)

                Box(
                    modifier = Modifier
                        .offset { IntOffset(currentX.roundToInt(), currentY.roundToInt()) }
                        .zIndex(10f)
                        .pointerInput(maxOffsetX, maxOffsetY) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                val spanX = (maxOffsetX - menuMarginPx).coerceAtLeast(1f)
                                val spanY = (maxOffsetY - menuMarginPx).coerceAtLeast(1f)
                                menuFracX = (menuFracX + dragAmount.x / spanX).coerceIn(0f, 1f)
                                menuFracY = (menuFracY + dragAmount.y / spanY).coerceIn(0f, 1f)
                            }
                        },
                ) {
                    TopRightAllOptionsMenu(
                        selectedTab = selectedTab,
                        sleepTimerMin = sleepTimerMin,
                        desktopSite = prefs.desktopSite,
                        backgroundPlayEnabled = prefs.backgroundPlayEnabled,
                        useExternalPlayer = prefs.useExternalPlayer,
                        offlineModeEnabled = prefs.offlineModeEnabled,
                        autoOfflineDownloadEnabled = prefs.autoOfflineDownloadEnabled,
                        offlineReadyCount = offlineReadyCount,
                        preferredMaxQuality = prefs.preferredMaxQuality,
                        focusMode = prefs.focusMode,
                        adBlockedCount = adBlockStats.blockedCount,
                        customDownloadSites = customDownloadSites,
                        useFloatingBackdrop = true,
                        onActionClick = ::handleToolbarAction,
                        onSetFocusMode = viewModel::setFocusMode,
                        onDownloadAudio = {
                            requestNotificationsIfNeeded()
                            viewModel.openCustomDownloadForUrl(
                                currentActiveMediaUrl(),
                                if (selectedTab == MainTab.MUSIC) "YouTube Music Audio" else "YouTube Audio",
                                audioOnly = true,
                            )
                        },
                        onDownloadAllPageVideos = {
                            requestNotificationsIfNeeded()
                            viewModel.downloadAllVideosOnCurrentPage()
                        },
                        onOpenBackgroundPlayer = {
                            viewModel.openCurrentInBackgroundPlayer(context, currentActiveMediaUrl())
                        },
                        onOpenOfflineLibrary = {
                            viewModel.selectHubSubTab(HubSubTab.DOWNLOADS)
                            viewModel.selectTab(MainTab.FORGE)
                        },
                        onToggleOfflineMode = { viewModel.setOfflineModeEnabled(!prefs.offlineModeEnabled) },
                        onToggleAutoOfflineDownload = {
                            requestNotificationsIfNeeded()
                            viewModel.setAutoOfflineDownloadEnabled(!prefs.autoOfflineDownloadEnabled)
                        },
                        onToggleBackgroundPlay = { viewModel.setBackgroundPlayEnabled(!prefs.backgroundPlayEnabled) },
                        onEnterPip = onEnterPip,
                        onOpenQualityDialog = { showQualityDialog = true },
                        onOpenCustomDownloadSite = { site ->
                            viewModel.openCustomDownloadSite(site, currentActiveMediaUrl())
                        },
                        onOpenLiveStudio = {
                            viewModel.selectHubSubTab(HubSubTab.LIVE)
                            viewModel.selectTab(MainTab.FORGE)
                        },
                    )
                }
            }
        }
    }

    // Full-screen HTML5 video overlay hosted directly inside the Activity window (zero Dialog bugs, crisp PiP)
    ActivityFullscreenVideoOverlay(isInPip = isInPip)
    }

    if (showAccountSheet) {
        AccountsManagerSheet(
            accounts = accounts,
            activeAccount = authAccount,
            isClientIdConfigured = viewModel.isGoogleClientIdConfigured,
            onDismiss = viewModel::closeAccountSheet,
            onAddGoogleAccount = { viewModel.signInWithGoogle(context) },
            onAddWebYouTubeAccount = viewModel::addWebYouTubeAccount,
            onAddLocalProfile = viewModel::addLocalProfile,
            onSwitchAccount = viewModel::switchAccount,
            onRemoveAccount = viewModel::removeAccount,
            onSignOutAll = viewModel::signOutAllAccounts,
        )
    }

    if (showOpenUrlDialog) {
        var urlInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showOpenUrlDialog = false },
            title = { Text("Open URL or Magnet") },
            text = {
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    singleLine = true,
                    placeholder = { Text("YouTube, magnet:?xt=, http(s), plugin://") },
                    modifier = Modifier.fillMaxWidth().testTag("open_url_dialog_input"),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.submitSmartInput(urlInput, context)
                        showOpenUrlDialog = false
                    },
                    enabled = urlInput.isNotBlank(),
                ) {
                    Text("Open")
                }
            },
            dismissButton = {
                TextButton(onClick = { showOpenUrlDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showSleepTimerDialog) {
        AlertDialog(
            onDismissRequest = { showSleepTimerDialog = false },
            title = { Text(if (sleepTimerMin != null) "Sleep Timer ($sleepTimerMin min left)" else "Sleep Timer") },
            text = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(0 to "Off", 15 to "15m", 30 to "30m", 60 to "60m").forEach { (min, label) ->
                        TextButton(
                            onClick = {
                                viewModel.startSleepTimer(min)
                                showSleepTimerDialog = false
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(label)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSleepTimerDialog = false }) { Text("Close") }
            },
        )
    }

    if (showQualityDialog) {
        AlertDialog(
            onDismissRequest = { showQualityDialog = false },
            title = { Text("Max Video Quality") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Requests your chosen ceiling automatically when a video supports that quality (up to 8K where available).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        VideoQualityCap.entries.forEach { cap ->
                            FilterChip(
                                selected = prefs.preferredMaxQuality == cap,
                                onClick = {
                                    viewModel.setPreferredMaxQuality(cap)
                                    showQualityDialog = false
                                },
                                label = { Text(cap.label) },
                                modifier = Modifier.testTag("quality_chip_${cap.name.lowercase()}"),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showQualityDialog = false }) { Text("Close") }
            },
        )
    }

    customDownloadState?.let { dlState ->
        CustomDownloadDialog(
            initialTitle = dlState.initialTitle,
            initialUrl = dlState.initialUrl,
            availableFormats = dlState.videoInfo?.formats.orEmpty(),
            isLoadingFormats = dlState.isLoadingFormats,
            formatError = dlState.formatError,
            videoInfo = dlState.videoInfo,
            initialAudioOnly = dlState.initialAudioOnly,
            customSites = customDownloadSites,
            onOpenCustomSite = { site, mediaUrl -> viewModel.openCustomDownloadSite(site, mediaUrl) },
            onAddCustomSite = viewModel::addCustomDownloadSite,
            onDismiss = viewModel::closeCustomDownload,
            onConfirmDownload = { url, fileName, safUri ->
                requestNotificationsIfNeeded()
                viewModel.enqueueDownload(url, fileName, safUri)
                viewModel.closeCustomDownload()
            },
            onConfirmWithFormat = { url, fileName, safUri, fmt, audioOnly ->
                requestNotificationsIfNeeded()
                val info = dlState.videoInfo
                if (info != null && fmt != null) {
                    viewModel.enqueueVideoFormatDownload(
                        info = info,
                        selectedFormat = fmt,
                        fileName = fileName,
                        safTreeUri = safUri,
                        audioOnly = audioOnly,
                    )
                } else {
                    viewModel.enqueueDownload(url, fileName, safUri)
                }
                viewModel.closeCustomDownload()
            },
        )
    }

    customSiteBrowserState?.let { browserState ->
        CustomSiteBrowserDialog(
            state = browserState,
            adBlockInterceptor = viewModel.adBlockInterceptor,
            onAdBlocked = viewModel::incrementYouTubeAdsBlocked,
            onDownloadCaptured = { dlUrl, suggestedName, referer, cookies, ua ->
                requestNotificationsIfNeeded()
                viewModel.downloadFromCustomBrowser(
                    downloadUrl = dlUrl,
                    suggestedFileName = suggestedName,
                    referer = referer,
                    cookies = cookies,
                    userAgent = ua,
                )
            },
            onClose = viewModel::closeCustomSiteBrowser,
        )
    }
}

@Composable
private fun TopRightAllOptionsMenu(
    selectedTab: MainTab,
    sleepTimerMin: Int?,
    desktopSite: Boolean,
    backgroundPlayEnabled: Boolean,
    useExternalPlayer: Boolean,
    offlineModeEnabled: Boolean,
    autoOfflineDownloadEnabled: Boolean,
    offlineReadyCount: Int,
    preferredMaxQuality: VideoQualityCap,
    focusMode: AppFocusMode,
    adBlockedCount: Int,
    customDownloadSites: List<CustomDownloadSite>,
    useFloatingBackdrop: Boolean,
    onActionClick: (ToolbarAction) -> Unit,
    onSetFocusMode: (AppFocusMode) -> Unit,
    onDownloadAudio: () -> Unit,
    onDownloadAllPageVideos: () -> Unit,
    onOpenBackgroundPlayer: () -> Unit,
    onOpenOfflineLibrary: () -> Unit,
    onToggleOfflineMode: () -> Unit,
    onToggleAutoOfflineDownload: () -> Unit,
    onToggleBackgroundPlay: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenQualityDialog: () -> Unit,
    onOpenCustomDownloadSite: (CustomDownloadSite) -> Unit,
    onOpenLiveStudio: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Box {
        IconButton(
            onClick = { menuExpanded = true },
            modifier = Modifier.testTag("top_right_overflow_menu"),
        ) {
            Box(
                modifier = if (useFloatingBackdrop) {
                    Modifier
                        .size(38.dp)
                        .background(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f),
                            shape = CircleShape,
                        )
                } else {
                    Modifier.size(34.dp)
                },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "Moveable all options menu",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
        ) {
            // Focus modes: Standard, Kids, Study
            AppFocusMode.entries.forEach { fMode ->
                DropdownMenuItem(
                    text = { Text("${if (focusMode == fMode) "✓ " else ""}${fMode.label}") },
                    leadingIcon = { Icon(Icons.Filled.Shield, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onSetFocusMode(fMode)
                    },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Go Live (Gaming / Screen)") },
                leadingIcon = { Icon(Icons.Filled.Podcasts, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                onClick = {
                    menuExpanded = false
                    onOpenLiveStudio()
                },
            )
            HorizontalDivider()
            // Core playback & quick controls
            DropdownMenuItem(
                text = { Text(if (selectedTab == MainTab.MUSIC) "Switch to YouTube" else "Switch to YouTube Music") },
                leadingIcon = { Icon(Icons.Filled.SwapHoriz, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onActionClick(ToolbarAction.SWITCH_YT_MUSIC)
                },
            )
            DropdownMenuItem(
                text = { Text("Picture-in-Picture (PiP)") },
                leadingIcon = { Icon(Icons.Filled.PictureInPictureAlt, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onEnterPip()
                },
            )
            DropdownMenuItem(
                text = { Text("Max Quality: ${preferredMaxQuality.label}") },
                leadingIcon = { Icon(Icons.Filled.HighQuality, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onOpenQualityDialog()
                },
            )
            DropdownMenuItem(
                text = { Text(if (backgroundPlayEnabled) "Background Play: ON" else "Background Play: OFF") },
                leadingIcon = { Icon(Icons.Filled.Headphones, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onToggleBackgroundPlay()
                },
            )
            DropdownMenuItem(
                text = { Text(if (useExternalPlayer) "Open in External Player" else "Play in Background Player") },
                leadingIcon = { Icon(Icons.Filled.SmartDisplay, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onOpenBackgroundPlayer()
                },
            )
            HorizontalDivider()
            // Downloads & Offline
            DropdownMenuItem(
                text = { Text("Download Video") },
                leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onActionClick(ToolbarAction.DOWNLOADS)
                },
            )
            DropdownMenuItem(
                text = { Text("Download All Page Videos") },
                leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                onClick = {
                    menuExpanded = false
                    onDownloadAllPageVideos()
                },
            )
            DropdownMenuItem(
                text = { Text("Download Audio (M4A)") },
                leadingIcon = { Icon(Icons.Filled.MusicNote, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onDownloadAudio()
                },
            )
            DropdownMenuItem(
                text = { Text(if (autoOfflineDownloadEnabled) "Auto-Save Offline: ON" else "Auto-Save Offline: OFF") },
                leadingIcon = { Icon(Icons.Filled.OfflinePin, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onToggleAutoOfflineDownload()
                },
            )
            DropdownMenuItem(
                text = { Text("Downloads, Proxy & Apify ($offlineReadyCount)") },
                leadingIcon = { Icon(Icons.Filled.FolderOpen, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onOpenOfflineLibrary()
                },
            )
            DropdownMenuItem(
                text = { Text(if (offlineModeEnabled) "Offline Mode: ON" else "Offline Mode: OFF") },
                leadingIcon = { Icon(Icons.Filled.CloudOff, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onToggleOfflineMode()
                },
            )
            customDownloadSites.filter { it.useForManual }.forEach { site ->
                DropdownMenuItem(
                    text = { Text("Site: ${site.name}") },
                    leadingIcon = { Icon(Icons.Filled.Language, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onOpenCustomDownloadSite(site)
                    },
                )
            }
            HorizontalDivider()
            // Browser controls
            DropdownMenuItem(
                text = { Text("Back") },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onActionClick(ToolbarAction.BACK)
                },
            )
            DropdownMenuItem(
                text = { Text("Forward") },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onActionClick(ToolbarAction.FORWARD)
                },
            )
            DropdownMenuItem(
                text = { Text("Reload") },
                leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onActionClick(ToolbarAction.RELOAD)
                },
            )
            DropdownMenuItem(
                text = { Text("Home") },
                leadingIcon = { Icon(Icons.Filled.Home, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onActionClick(ToolbarAction.HOME)
                },
            )
            DropdownMenuItem(
                text = { Text("Open URL / Magnet") },
                leadingIcon = { Icon(Icons.Filled.Link, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onActionClick(ToolbarAction.OPEN_URL)
                },
            )
            DropdownMenuItem(
                text = { Text("Share Current Link") },
                leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onActionClick(ToolbarAction.SHARE)
                },
            )
            DropdownMenuItem(
                text = { Text(if (desktopSite) "Desktop Site: ON" else "Desktop Site: OFF") },
                leadingIcon = { Icon(Icons.Filled.DesktopWindows, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onActionClick(ToolbarAction.DESKTOP)
                },
            )
            DropdownMenuItem(
                text = { Text(if (sleepTimerMin != null) "Sleep Timer ($sleepTimerMin min)" else "Sleep Timer") },
                leadingIcon = { Icon(Icons.Filled.Bedtime, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onActionClick(ToolbarAction.SLEEP_TIMER)
                },
            )
            HorizontalDivider()
            // Custom StreamForge engines
            DropdownMenuItem(
                text = { Text("InnerTube API Player") },
                leadingIcon = { Icon(Icons.Filled.SmartDisplay, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onActionClick(ToolbarAction.INNERTUBE)
                },
            )
            DropdownMenuItem(
                text = { Text("Library & Launcher") },
                leadingIcon = { Icon(Icons.Filled.VideoLibrary, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onActionClick(ToolbarAction.LIBRARY)
                },
            )
            DropdownMenuItem(
                text = { Text("RSS Channels Feed") },
                leadingIcon = { Icon(Icons.Filled.RssFeed, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onActionClick(ToolbarAction.FEEDS)
                },
            )
            DropdownMenuItem(
                text = { Text("Torrent Streaming") },
                leadingIcon = { Icon(Icons.Filled.Public, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onActionClick(ToolbarAction.TORRENT)
                },
            )
            DropdownMenuItem(
                text = { Text("Ad Blocker ($adBlockedCount blocked)") },
                leadingIcon = { Icon(Icons.Filled.Shield, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onActionClick(ToolbarAction.ADBLOCK)
                },
            )
            DropdownMenuItem(
                text = { Text("Plugins (.sfplugin)") },
                leadingIcon = { Icon(Icons.Filled.Extension, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onActionClick(ToolbarAction.PLUGINS)
                },
            )
            DropdownMenuItem(
                text = { Text("Accounts & Profiles") },
                leadingIcon = { Icon(Icons.Filled.AccountCircle, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onActionClick(ToolbarAction.ACCOUNTS)
                },
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Settings") },
                leadingIcon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onActionClick(ToolbarAction.SETTINGS)
                },
            )
        }
    }
}

@Composable
private fun ForgeHubPane(
    viewModel: StreamForgeViewModel,
    context: android.content.Context,
    onRequestNotifications: () -> Unit,
    currentActiveMediaUrl: () -> String,
    onPlayLocalDownload: (com.example.streamforge.model.DownloadItem) -> Unit,
) {
    val selectedHubTab by viewModel.selectedHubTab.collectAsStateWithLifecycle()
    val pasteInput by viewModel.pasteInput.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val torrents by viewModel.torrents.collectAsStateWithLifecycle()
    val serverPort by viewModel.torrentServerPort.collectAsStateWithLifecycle()
    val serverRunning by viewModel.torrentServerRunning.collectAsStateWithLifecycle()
    val plugins by viewModel.plugins.collectAsStateWithLifecycle()
    val allExtensionsEnabled by viewModel.allExtensionsEnabled.collectAsStateWithLifecycle()
    val lastHookLog by viewModel.lastHookLog.collectAsStateWithLifecycle()
    val extensionTestResult by viewModel.extensionTestResult.collectAsStateWithLifecycle()
    val apifyState by viewModel.apifyState.collectAsStateWithLifecycle()
    val clipFetchState by viewModel.clipFetchState.collectAsStateWithLifecycle()
    val proxyState by viewModel.proxyState.collectAsStateWithLifecycle()
    val batchQueryState by viewModel.batchQueryState.collectAsStateWithLifecycle()
    val discoveredSiteMedia by viewModel.discoveredSiteMedia.collectAsStateWithLifecycle()
    val isScanningSite by viewModel.isScanningSite.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val adBlockStats by viewModel.adBlockStats.collectAsStateWithLifecycle()
    val customRules by viewModel.customRules.collectAsStateWithLifecycle()
    val bundledHosts by viewModel.bundledHosts.collectAsStateWithLifecycle()
    val adTestResult by viewModel.adTestResult.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val authAccount by viewModel.authAccount.collectAsStateWithLifecycle()
    val rssChannels by viewModel.rssChannels.collectAsStateWithLifecycle()
    val customDownloadSites by viewModel.customDownloadSites.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .zIndex(3f),
        contentAlignment = Alignment.TopCenter,
    ) {
        HubScreen(
            selectedSubTab = selectedHubTab,
            pasteInput = pasteInput,
            curatedStreams = viewModel.curatedStreams,
            history = history,
            torrents = torrents,
            torrentServerRunning = serverRunning,
            torrentServerPort = serverPort,
            plugins = plugins,
            allExtensionsEnabled = allExtensionsEnabled,
            lastHookLog = lastHookLog,
            extensionTestResult = extensionTestResult,
            apifyState = apifyState,
            clipFetchState = clipFetchState,
            proxyState = proxyState,
            batchQueryState = batchQueryState,
            discoveredSiteMedia = discoveredSiteMedia,
            isScanningSite = isScanningSite,
            downloads = downloads,
            adBlockStats = adBlockStats,
            customRules = customRules,
            bundledHosts = bundledHosts,
            adTestResult = adTestResult,
            accounts = accounts,
            authAccount = authAccount,
            rssChannelCount = rssChannels.size,
            customDownloadSites = customDownloadSites,
            preferences = prefs,
            onCloseToVideo = { viewModel.selectTab(MainTab.VIDEO) },
            onSelectSubTab = viewModel::selectHubSubTab,
            onNavigateTab = viewModel::selectTab,
            onPasteInputChange = viewModel::updatePasteInput,
            onSubmitSmartInput = { input -> viewModel.submitSmartInput(input, context) },
            onPlayCurated = { stream -> viewModel.playCuratedStream(stream, context) },
            onDownloadCurated = { stream ->
                onRequestNotifications()
                viewModel.enqueueDownload(stream.url, stream.title)
            },
            onOpenHistory = { entry ->
                when (entry.sourceType) {
                    SourceType.YOUTUBE, SourceType.MAGNET -> viewModel.submitSmartInput(entry.url, context)
                    else -> viewModel.launchPlayer(
                        context,
                        MediaLaunchRequest(
                            url = entry.url,
                            title = entry.title,
                            subtitle = entry.subtitle,
                            sourceLabel = entry.sourceType.name,
                        ),
                    )
                }
            },
            onOpenAccountManager = viewModel::openAccountSheet,
            onAddDownloadSite = viewModel::addCustomDownloadSite,
            onUpdateDownloadSiteFlags = viewModel::updateCustomDownloadSiteFlags,
            onRemoveDownloadSite = viewModel::removeCustomDownloadSite,
            onOpenDownloadSite = { site -> viewModel.openCustomDownloadSite(site, currentActiveMediaUrl()) },
            onAddMagnet = viewModel::addMagnet,
            onImportTorrentFile = viewModel::importTorrentFile,
            onStreamTorrent = { item ->
                val streamUrl = item.localStreamUrl ?: return@HubScreen
                viewModel.launchPlayer(
                    context,
                    MediaLaunchRequest(
                        url = streamUrl,
                        title = item.name,
                        subtitle = "127.0.0.1:${serverPort ?: 8888}",
                        sourceLabel = "Torrent",
                        isLocalTorrent = true,
                    ),
                )
            },
            onPauseResumeTorrent = viewModel::pauseOrResumeTorrent,
            onRemoveTorrent = viewModel::removeTorrent,
            onLoadDemoWebSeed = {
                val sintel = viewModel.curatedStreams.firstOrNull { it.isTorrentDemo }
                if (sintel != null) viewModel.playCuratedStream(sintel, context)
            },
            onImportPlugin = viewModel::importSfPlugin,
            onImportPluginUrl = viewModel::importExtensionFromUrl,
            onInstallSamplePlugin = viewModel::installSamplePlugin,
            onSetAllExtensionsEnabled = viewModel::setAllExtensionsEnabled,
            onTogglePlugin = viewModel::togglePlugin,
            onTogglePluginHook = viewModel::togglePluginHook,
            onUpdatePluginDetails = viewModel::updatePluginDetails,
            onAddPluginFilterRule = viewModel::addPluginFilterRule,
            onRemovePluginFilterRule = viewModel::removePluginFilterRule,
            onAddPluginRewriteRule = viewModel::addPluginRewriteRule,
            onRemovePluginRewriteRule = viewModel::removePluginRewriteRule,
            onUpdatePluginFromSource = viewModel::updatePluginFromSource,
            onCleanBrokenExtensions = viewModel::cleanBrokenExtensions,
            onClearAllExtensions = viewModel::clearAllExtensions,
            onSyncExtensionsNow = viewModel::syncExtensionsNow,
            onTestExtensionUrl = viewModel::testExtensionUrl,
            onRemovePlugin = viewModel::removePlugin,
            onSaveApifyConfig = viewModel::saveApifyConfig,
            onToggleApifyEnabled = viewModel::toggleApifyEnabled,
            onToggleApifyAutoFallback = viewModel::toggleApifyAutoFallback,
            onRefreshApifyUsage = { viewModel.refreshApifyUsage(silent = false) },
            onClearApifyToken = viewModel::clearApifyToken,
            onSaveClipFetchConfig = viewModel::saveClipFetchConfig,
            onClearClipFetchApiKey = viewModel::clearClipFetchApiKey,
            onToggleClipFetchEnabled = viewModel::toggleClipFetchEnabled,
            onToggleClipFetchAuto = viewModel::toggleClipFetchAutoDownload,
            onRefreshClipFetchFiles = { viewModel.refreshClipFetchFiles(silent = false) },
            onSendUrlToClipFetch = viewModel::sendUrlToClipFetch,
            onSendClipFetchControl = viewModel::sendClipFetchControl,
            onRetryClipFetchJob = viewModel::retryClipFetchJob,
            onPullClipFetchFile = { file ->
                onRequestNotifications()
                viewModel.pullClipFetchFile(file)
            },
            onOpenInClipFetch = { url -> viewModel.openInClipFetchApp(context, url) },
            onSelectProxyProfile = viewModel::selectProxyServer,
            onSaveProxyProfile = viewModel::saveProxyServer,
            onDeleteProxyProfile = viewModel::deleteProxyServer,
            onTestProxyConnection = viewModel::testProxyConnection,
            onScanWebsiteForMedia = { url ->
                onRequestNotifications()
                viewModel.scanAndDownloadAnyUrl(url)
            },
            onDownloadDiscoveredMedia = { media ->
                onRequestNotifications()
                viewModel.downloadDiscoveredMedia(media)
            },
            onDownloadAllDiscovered = {
                onRequestNotifications()
                viewModel.downloadAllDiscoveredProgressive()
            },
            onPlayDiscoveredMedia = { media ->
                viewModel.launchPlayer(
                    context,
                    MediaLaunchRequest(
                        url = media.url,
                        title = media.title,
                        subtitle = media.formatLabel,
                        sourceLabel = if (media.isHls) "HLS" else "Web",
                    ),
                )
            },
            onClearDiscoveredMedia = viewModel::clearDiscoveredMedia,
            onResolveBatchQuery = viewModel::resolveBatchInput,
            onAutoDownloadBatchQuery = { q ->
                onRequestNotifications()
                viewModel.autoDownloadBatchFromQuery(q)
            },
            onChangeFileNameTemplate = viewModel::setFileNameTemplate,
            onToggleAutoSubtitles = viewModel::setAutoDownloadSubtitles,
            onDownloadBatchSelection = { videos, quality, saveCaptions ->
                onRequestNotifications()
                viewModel.downloadBatchSelection(videos, quality, saveCaptions)
            },
            onDismissBatchDialog = viewModel::dismissBatchDialog,
            onEnqueueDownload = { url ->
                onRequestNotifications()
                viewModel.enqueueDownload(url)
            },
            onEnqueueBulkDownloads = { rawText ->
                onRequestNotifications()
                viewModel.enqueueBulkDownloads(rawText)
            },
            onPauseDownload = viewModel::pauseDownload,
            onResumeDownload = viewModel::resumeDownload,
            onRemoveDownload = viewModel::removeDownload,
            onPlayDownload = onPlayLocalDownload,
            onExtractAudio = viewModel::extractAudioFromDownload,
            onToggleAdBlock = viewModel::setAdBlockEnabled,
            onToggleHtmlStrip = viewModel::setHtmlStripEnabled,
            onAddCustomRule = viewModel::addCustomBlockRule,
            onRemoveCustomRule = viewModel::removeCustomBlockRule,
            onTestAdBlockUrl = viewModel::testAdBlockUrl,
            onClearAdLogs = viewModel::clearAdBlockLogs,
            onToggleDarkTheme = viewModel::setDarkTheme,
            onToggleSponsorSkip = viewModel::setSponsorSkip,
            onTogglePip = viewModel::setPipEnabled,
            onSetPipSeekSeconds = viewModel::setPipSeekSeconds,
            onToggleOfflineMode = viewModel::setOfflineModeEnabled,
            onToggleAutoOfflineDownload = viewModel::setAutoOfflineDownloadEnabled,
            onToggleAutoDownloadWifiOnly = viewModel::setAutoDownloadWifiOnly,
            onToggleAutoDownloadVideos = viewModel::setAutoDownloadVideos,
            onToggleAutoDownloadShorts = viewModel::setAutoDownloadShorts,
            onSyncSmartDownloads = {
                onRequestNotifications()
                viewModel.syncSmartDownloadsNow()
            },
            onOpenOfflineVideos = {
                OfflinePlayerActivity.launch(context, startMode = OfflinePlayerActivity.MODE_VIDEOS)
            },
            onOpenOfflineShorts = {
                OfflinePlayerActivity.launch(context, startMode = OfflinePlayerActivity.MODE_SHORTS)
            },
            onSetAutoDownloadQuality = viewModel::setAutoDownloadQuality,
            onSetAutoDownloadStorageMode = viewModel::setAutoDownloadStorageMode,
            onSetSmartStorageLimitMb = viewModel::setSmartStorageLimitMb,
            onPickCustomDownloadFolder = { uri -> viewModel.setCustomDownloadFolder(context, uri) },
            onRevokeCustomDownloadFolder = { viewModel.revokeCustomDownloadFolder(context) },
            hasCustomFolderPermission = remember(prefs.customDownloadFolderUri) {
                viewModel.hasCustomFolderPermission(context)
            },
            deviceFreeBytes = remember(downloads) { viewModel.getDeviceFreeStorageBytes(context) },
            deviceTotalBytes = remember(downloads) { viewModel.getDeviceTotalStorageBytes(context) },
            onExportDownloadToDevice = { item -> viewModel.exportDownloadToDeviceDownloads(context, item) },
            onClearAutoSavedDownloads = viewModel::clearAutoSavedOfflineFiles,
            onClearAllDownloads = viewModel::clearAllOfflineFiles,
            onSetFocusMode = viewModel::setFocusMode,
            onSelectCategory = viewModel::selectCategory,
            onSetPreferredMaxQuality = viewModel::setPreferredMaxQuality,
            onToggleBackgroundPlay = viewModel::setBackgroundPlayEnabled,
            onToggleUseExternalPlayer = viewModel::setUseExternalPlayer,
            onToggleBlockShorts = viewModel::setBlockShortsEnabled,
            onToggleHideShortsNavbar = viewModel::setHideShortsNavbar,
            onToggleHideHomeFeed = viewModel::setHideHomeFeed,
            onToggleHideRelated = viewModel::setHideRelatedVideos,
            onToggleHideEndScreens = viewModel::setHideEndScreens,
            onToggleHideMixPlaylist = viewModel::setHideMixPlaylist,
            onToggleHideCommunityPosts = viewModel::setHideCommunityPosts,
            onToggleHideAskAi = viewModel::setHideAskAiButton,
            onToggleHideComments = viewModel::setHideCommentsEnabled,
            onToggleDisableAutoplay = viewModel::setDisableAutoplay,
            onToggleDesktopSite = viewModel::setDesktopSite,
            onSetTextZoom = viewModel::setTextZoom,
            onSetToolbarPosition = viewModel::setToolbarPosition,
            onToggleToolbarButton = viewModel::toggleToolbarButton,
            onAddBlockedKeyword = viewModel::addBlockedKeyword,
            onRemoveBlockedKeyword = viewModel::removeBlockedKeyword,
            onSaveCustomCss = viewModel::saveCustomCss,
            onExportBackup = viewModel::exportBackupToUri,
            onImportBackup = viewModel::importBackupFromUri,
            onClearHistory = viewModel::clearHistory,
            onShowMessage = viewModel::postBanner,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 780.dp),
        )
    }
}
