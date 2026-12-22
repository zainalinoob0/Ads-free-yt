package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OndemandVideo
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.streamforge.model.CustomDownloadSite
import com.example.streamforge.model.MediaLaunchRequest
import com.example.streamforge.model.SourceType
import com.example.streamforge.model.ToolbarAction
import com.example.streamforge.model.ToolbarPosition
import com.example.streamforge.ui.HubSubTab
import com.example.streamforge.ui.MainTab
import com.example.streamforge.ui.StreamForgeViewModel
import com.example.streamforge.ui.YouTubeMode
import com.example.streamforge.ui.components.CustomDownloadDialog
import com.example.streamforge.ui.screens.AccountsManagerSheet
import com.example.streamforge.ui.screens.AdFreeYouTubeWebView
import com.example.streamforge.ui.screens.FeedsScreen
import com.example.streamforge.ui.screens.HubScreen
import com.example.streamforge.ui.screens.WebCommandType
import com.example.streamforge.ui.screens.YOUTUBE_MUSIC_HOME_URL
import com.example.streamforge.ui.screens.YouTubeScreen
import com.example.streamforge.ui.screens.iconVector
import com.example.ui.theme.StreamForgeTheme
import java.io.File

class MainActivity : ComponentActivity() {

    private val viewModel: StreamForgeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val prefs by viewModel.preferences.collectAsStateWithLifecycle()
            StreamForgeTheme(darkTheme = prefs.darkTheme) {
                StreamForgeRoot(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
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

@Composable
private fun StreamForgeRoot(viewModel: StreamForgeViewModel) {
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
    val lastHookLog by viewModel.lastHookLog.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val authAccount by viewModel.authAccount.collectAsStateWithLifecycle()
    val showAccountSheet by viewModel.showAccountSheet.collectAsStateWithLifecycle()
    val customDownloadState by viewModel.customDownloadState.collectAsStateWithLifecycle()
    val youtubeMode by viewModel.youtubeMode.collectAsStateWithLifecycle()
    val youtubeWebUrl by viewModel.youtubeWebUrl.collectAsStateWithLifecycle()
    val youtubeReloadToken by viewModel.youtubeReloadToken.collectAsStateWithLifecycle()
    val musicWebUrl by viewModel.musicWebUrl.collectAsStateWithLifecycle()
    val musicReloadToken by viewModel.musicReloadToken.collectAsStateWithLifecycle()
    val videoCommandEvent by viewModel.videoCommandEvent.collectAsStateWithLifecycle()
    val musicCommandEvent by viewModel.musicCommandEvent.collectAsStateWithLifecycle()
    val sleepTimerMin by viewModel.sleepTimerMinutesLeft.collectAsStateWithLifecycle()
    val rssChannels by viewModel.rssChannels.collectAsStateWithLifecycle()
    val customDownloadSites by viewModel.customDownloadSites.collectAsStateWithLifecycle()
    val rssFeedResult by viewModel.rssFeedResult.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    var showOpenUrlDialog by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }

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

    val compactToolbar: @Composable () -> Unit = {
        CompactNouTubeToolbar(
            buttons = prefs.toolbarButtons,
            selectedTab = selectedTab,
            sleepTimerMin = sleepTimerMin,
            desktopSite = prefs.desktopSite,
            adBlockedCount = adBlockStats.blockedCount,
            customDownloadSites = customDownloadSites,
            isTopBar = prefs.toolbarPosition == ToolbarPosition.TOP,
            isActionActive = ::isActionActive,
            onActionClick = ::handleToolbarAction,
            onOpenDownloadQueue = {
                viewModel.selectHubSubTab(HubSubTab.DOWNLOADS)
                viewModel.selectTab(MainTab.FORGE)
            },
            onOpenCustomDownloadSite = { site ->
                viewModel.openCustomDownloadSite(site, currentActiveMediaUrl())
            },
        )
    }

    // Hide toolbar & floating menu when full-screen Settings hub is open so it matches the clean NouTube settings screenshots
    val showToolbar = !(selectedTab == MainTab.FORGE && selectedHubTab == HubSubTab.SETTINGS)

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (showToolbar && prefs.toolbarPosition == ToolbarPosition.TOP) compactToolbar()
        },
        bottomBar = {
            if (showToolbar && prefs.toolbarPosition == ToolbarPosition.BOTTOM) compactToolbar()
        },
    ) { innerPadding ->
        // Keep Video & Music WebViews simultaneously alive in memory for seamless background audio
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            val videoActive = selectedTab == MainTab.VIDEO
            val musicActive = selectedTab == MainTab.MUSIC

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
                    viewModel.enqueueDownload(fmt.url, "${info.title}_${fmt.qualityLabel}.mp4")
                },
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(if (videoActive) 2f else 0f)
                    .alpha(if (videoActive) 1f else 0f),
            )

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
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(if (musicActive) 2f else 0f)
                    .alpha(if (musicActive) 1f else 0f),
            )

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
                        lastHookLog = lastHookLog,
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
                            requestNotificationsIfNeeded()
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
                        onInstallSamplePlugin = viewModel::installSamplePlugin,
                        onTogglePlugin = viewModel::togglePlugin,
                        onRemovePlugin = viewModel::removePlugin,
                        onEnqueueDownload = { url ->
                            requestNotificationsIfNeeded()
                            viewModel.enqueueDownload(url)
                        },
                        onPauseDownload = viewModel::pauseDownload,
                        onResumeDownload = viewModel::resumeDownload,
                        onRemoveDownload = viewModel::removeDownload,
                        onPlayDownload = { item ->
                            val path = item.localPath
                            if (path.isNotBlank() && File(path).exists()) {
                                viewModel.launchPlayer(
                                    context,
                                    MediaLaunchRequest(
                                        url = "file://$path",
                                        title = item.title,
                                        subtitle = "Offline Download",
                                        sourceLabel = "Local",
                                    ),
                                )
                            } else {
                                viewModel.postBanner("File not found on disk")
                            }
                        },
                        onToggleAdBlock = viewModel::setAdBlockEnabled,
                        onToggleHtmlStrip = viewModel::setHtmlStripEnabled,
                        onAddCustomRule = viewModel::addCustomBlockRule,
                        onRemoveCustomRule = viewModel::removeCustomBlockRule,
                        onTestAdBlockUrl = viewModel::testAdBlockUrl,
                        onClearAdLogs = viewModel::clearAdBlockLogs,
                        onToggleDarkTheme = viewModel::setDarkTheme,
                        onToggleSponsorSkip = viewModel::setSponsorSkip,
                        onTogglePip = viewModel::setPipEnabled,
                        onToggleBackgroundPlay = viewModel::setBackgroundPlayEnabled,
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
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 780.dp),
                    )
                }
            }

            // Always-accessible floating 3-dot all-options menu in the top-right corner when toolbar is at Bottom
            if (showToolbar && prefs.toolbarPosition == ToolbarPosition.BOTTOM) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 6.dp, end = 6.dp)
                        .zIndex(10f),
                ) {
                    TopRightAllOptionsMenu(
                        selectedTab = selectedTab,
                        sleepTimerMin = sleepTimerMin,
                        desktopSite = prefs.desktopSite,
                        adBlockedCount = adBlockStats.blockedCount,
                        customDownloadSites = customDownloadSites,
                        useFloatingBackdrop = true,
                        onActionClick = ::handleToolbarAction,
                        onOpenDownloadQueue = {
                            viewModel.selectHubSubTab(HubSubTab.DOWNLOADS)
                            viewModel.selectTab(MainTab.FORGE)
                        },
                        onOpenCustomDownloadSite = { site ->
                            viewModel.openCustomDownloadSite(site, currentActiveMediaUrl())
                        },
                    )
                }
            }
        }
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

    customDownloadState?.let { dlState ->
        CustomDownloadDialog(
            initialTitle = dlState.initialTitle,
            initialUrl = dlState.initialUrl,
            availableFormats = dlState.videoInfo?.formats.orEmpty(),
            isLoadingFormats = dlState.isLoadingFormats,
            formatError = dlState.formatError,
            videoInfo = dlState.videoInfo,
            customSites = customDownloadSites,
            onOpenCustomSite = { site, mediaUrl -> viewModel.openCustomDownloadSite(site, mediaUrl) },
            onAddCustomSite = viewModel::addCustomDownloadSite,
            onDismiss = viewModel::closeCustomDownload,
            onConfirmDownload = { url, fileName, safUri ->
                requestNotificationsIfNeeded()
                viewModel.enqueueDownload(url, fileName, safUri)
                viewModel.closeCustomDownload()
            },
        )
    }
}

@Composable
private fun CompactNouTubeToolbar(
    buttons: List<ToolbarAction>,
    selectedTab: MainTab,
    sleepTimerMin: Int?,
    desktopSite: Boolean,
    adBlockedCount: Int,
    customDownloadSites: List<CustomDownloadSite>,
    isTopBar: Boolean,
    isActionActive: (ToolbarAction) -> Boolean,
    onActionClick: (ToolbarAction) -> Unit,
    onOpenDownloadQueue: () -> Unit,
    onOpenCustomDownloadSite: (CustomDownloadSite) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        androidx.compose.foundation.layout.Column {
            if (!isTopBar) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Scrollable row of crisp icon-only buttons just like NouTube!
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    buttons.forEach { action ->
                        val active = isActionActive(action)
                        val icon = when (action) {
                            ToolbarAction.SWITCH_YT_MUSIC -> {
                                if (selectedTab == MainTab.MUSIC) Icons.Filled.OndemandVideo else Icons.Filled.MusicNote
                            }
                            else -> action.iconVector()
                        }
                        IconButton(
                            onClick = { onActionClick(action) },
                            modifier = Modifier.testTag("tb_${action.name.lowercase()}"),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .background(
                                        color = if (active) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent,
                                        shape = CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = action.label,
                                    tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }

                // When toolbar is positioned at TOP, host the unified top-right 3-dot menu right here
                if (isTopBar) {
                    TopRightAllOptionsMenu(
                        selectedTab = selectedTab,
                        sleepTimerMin = sleepTimerMin,
                        desktopSite = desktopSite,
                        adBlockedCount = adBlockedCount,
                        customDownloadSites = customDownloadSites,
                        useFloatingBackdrop = false,
                        onActionClick = onActionClick,
                        onOpenDownloadQueue = onOpenDownloadQueue,
                        onOpenCustomDownloadSite = onOpenCustomDownloadSite,
                    )
                }
            }
            if (isTopBar) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            }
        }
    }
}

@Composable
private fun TopRightAllOptionsMenu(
    selectedTab: MainTab,
    sleepTimerMin: Int?,
    desktopSite: Boolean,
    adBlockedCount: Int,
    customDownloadSites: List<CustomDownloadSite>,
    useFloatingBackdrop: Boolean,
    onActionClick: (ToolbarAction) -> Unit,
    onOpenDownloadQueue: () -> Unit,
    onOpenCustomDownloadSite: (CustomDownloadSite) -> Unit,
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
                        .size(36.dp)
                        .background(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                            shape = CircleShape,
                        )
                } else {
                    Modifier.size(34.dp)
                },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "All options",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
        ) {
            // Core playback & navigation
            DropdownMenuItem(
                text = { Text(if (selectedTab == MainTab.MUSIC) "Switch to YouTube" else "Switch to YouTube Music") },
                leadingIcon = { Icon(Icons.Filled.SwapHoriz, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onActionClick(ToolbarAction.SWITCH_YT_MUSIC)
                },
            )
            DropdownMenuItem(
                text = { Text("Custom Download Current") },
                leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onActionClick(ToolbarAction.DOWNLOADS)
                },
            )
            DropdownMenuItem(
                text = { Text("Downloads Queue") },
                leadingIcon = { Icon(Icons.Filled.FolderOpen, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onOpenDownloadQueue()
                },
            )
            customDownloadSites.forEach { site ->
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
