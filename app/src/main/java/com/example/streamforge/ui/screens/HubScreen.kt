package com.example.streamforge.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.streamforge.util.BatteryOptimizationHelper
import com.example.streamforge.model.AdBlockStats
import com.example.streamforge.model.AppFocusMode
import com.example.streamforge.model.AppPreferences
import com.example.streamforge.model.AuthAccount
import com.example.streamforge.model.CategoryPreset
import com.example.streamforge.model.CuratedSampleStream
import com.example.streamforge.model.CustomDownloadSite
import com.example.streamforge.model.DownloadItem
import com.example.streamforge.model.DownloadQuality
import com.example.streamforge.model.DownloadStatus
import com.example.streamforge.model.HistoryEntry
import com.example.streamforge.model.PluginInfo
import com.example.streamforge.model.PluginRuleRewrite
import com.example.streamforge.model.StorageMode
import com.example.streamforge.model.ToolbarAction
import com.example.streamforge.model.ToolbarPosition
import com.example.streamforge.model.TorrentItem
import com.example.streamforge.model.VideoInfo
import com.example.streamforge.model.VideoQualityCap
import com.example.streamforge.net.DiscoveredMediaLink
import com.example.streamforge.net.ProxyProtocol
import com.example.streamforge.net.ProxyUiState
import com.example.streamforge.ui.HubSubTab
import com.example.streamforge.ui.MainTab
import com.example.streamforge.ui.components.EmptyStateCard
import com.example.streamforge.ui.components.StatusPill
import com.example.streamforge.ui.components.formatBytes
import com.example.streamforge.ui.components.formatSpeed

@Composable
fun HubScreen(
    selectedSubTab: HubSubTab,
    pasteInput: String,
    curatedStreams: List<CuratedSampleStream>,
    history: List<HistoryEntry>,
    torrents: List<TorrentItem>,
    torrentServerRunning: Boolean,
    torrentServerPort: Int?,
    plugins: List<PluginInfo>,
    allExtensionsEnabled: Boolean,
    lastHookLog: String?,
    extensionTestResult: String?,
    apifyState: ApifyUiState,
    clipFetchState: com.example.streamforge.net.ClipFetchUiState,
    proxyState: ProxyUiState,
    batchQueryState: BatchQueryUiState,
    discoveredSiteMedia: List<DiscoveredMediaLink>,
    isScanningSite: Boolean,
    downloads: List<DownloadItem>,
    adBlockStats: AdBlockStats,
    customRules: List<String>,
    bundledHosts: List<String>,
    adTestResult: String?,
    accounts: List<AuthAccount>,
    authAccount: AuthAccount?,
    rssChannelCount: Int,
    customDownloadSites: List<CustomDownloadSite>,
    preferences: AppPreferences,
    onCloseToVideo: () -> Unit,
    onSelectSubTab: (HubSubTab) -> Unit,
    onNavigateTab: (MainTab) -> Unit,
    onPasteInputChange: (String) -> Unit,
    onSubmitSmartInput: (String) -> Unit,
    onPlayCurated: (CuratedSampleStream) -> Unit,
    onDownloadCurated: (CuratedSampleStream) -> Unit,
    onOpenHistory: (HistoryEntry) -> Unit,
    onOpenAccountManager: () -> Unit,
    onAddDownloadSite: (name: String, urlTemplate: String, useForManual: Boolean, useForAuto: Boolean) -> Unit,
    onUpdateDownloadSiteFlags: (id: String, useForManual: Boolean, useForAuto: Boolean) -> Unit,
    onRemoveDownloadSite: (String) -> Unit,
    onOpenDownloadSite: (CustomDownloadSite) -> Unit,
    onAddMagnet: (String) -> Unit,
    onImportTorrentFile: (Uri) -> Unit,
    onStreamTorrent: (TorrentItem) -> Unit,
    onPauseResumeTorrent: (String) -> Unit,
    onRemoveTorrent: (String) -> Unit,
    onLoadDemoWebSeed: () -> Unit,
    onImportPlugin: (Uri) -> Unit,
    onImportPluginUrl: (String) -> Unit,
    onInstallSamplePlugin: () -> Unit,
    onSetAllExtensionsEnabled: (Boolean) -> Unit,
    onTogglePlugin: (String, Boolean) -> Unit,
    onTogglePluginHook: (String, String, Boolean) -> Unit,
    onUpdatePluginDetails: (String, String, String, String) -> Unit,
    onAddPluginFilterRule: (String, String) -> Unit,
    onRemovePluginFilterRule: (String, String) -> Unit,
    onAddPluginRewriteRule: (String, String, String, String) -> Unit,
    onRemovePluginRewriteRule: (String, PluginRuleRewrite) -> Unit,
    onUpdatePluginFromSource: (String) -> Unit,
    onCleanBrokenExtensions: () -> Unit,
    onClearAllExtensions: () -> Unit,
    onSyncExtensionsNow: () -> Unit,
    onTestExtensionUrl: (String) -> Unit,
    onRemovePlugin: (String) -> Unit,
    onSaveApifyConfig: (token: String, taskId: String, enabled: Boolean, autoFallback: Boolean) -> Unit,
    onToggleApifyEnabled: (Boolean) -> Unit,
    onToggleApifyAutoFallback: (Boolean) -> Unit,
    onRefreshApifyUsage: () -> Unit,
    onClearApifyToken: () -> Unit,
    onSaveClipFetchConfig: (
        baseUrl: String,
        format: String,
        quality: String,
        enabled: Boolean,
        autoDownload: Boolean,
        apiKey: String?,
    ) -> Unit,
    onClearClipFetchApiKey: () -> Unit,
    onToggleClipFetchEnabled: (Boolean) -> Unit,
    onToggleClipFetchAuto: (Boolean) -> Unit,
    onRefreshClipFetchFiles: () -> Unit,
    onSendUrlToClipFetch: (String) -> Unit,
    onSendClipFetchControl: (String) -> Unit,
    onRetryClipFetchJob: (String) -> Unit,
    onPullClipFetchFile: (com.example.streamforge.net.ClipFetchFile) -> Unit,
    onOpenInClipFetch: (String) -> Unit,
    onSelectProxyProfile: (String?) -> Unit,
    onSaveProxyProfile: (
        existingId: String?,
        label: String,
        location: String,
        protocol: ProxyProtocol,
        host: String,
        port: String,
        username: String,
        password: String?,
    ) -> Unit,
    onDeleteProxyProfile: (String) -> Unit,
    onTestProxyConnection: (String?) -> Unit,
    onScanWebsiteForMedia: (String) -> Unit,
    onDownloadDiscoveredMedia: (DiscoveredMediaLink) -> Unit,
    onDownloadAllDiscovered: () -> Unit,
    onPlayDiscoveredMedia: (DiscoveredMediaLink) -> Unit,
    onClearDiscoveredMedia: () -> Unit,
    onResolveBatchQuery: (String) -> Unit,
    onAutoDownloadBatchQuery: (String) -> Unit,
    onChangeFileNameTemplate: (String) -> Unit,
    onToggleAutoSubtitles: (Boolean) -> Unit,
    onDownloadBatchSelection: (List<VideoInfo>, DownloadQuality, Boolean) -> Unit,
    onDismissBatchDialog: () -> Unit,
    onEnqueueDownload: (String) -> Unit,
    onEnqueueBulkDownloads: (String) -> Unit,
    onPauseDownload: (String) -> Unit,
    onResumeDownload: (String) -> Unit,
    onRemoveDownload: (String) -> Unit,
    onPlayDownload: (DownloadItem) -> Unit,
    onExtractAudio: (DownloadItem) -> Unit,
    onToggleAdBlock: (Boolean) -> Unit,
    onToggleHtmlStrip: (Boolean) -> Unit,
    onAddCustomRule: (String) -> Unit,
    onRemoveCustomRule: (String) -> Unit,
    onTestAdBlockUrl: (String) -> Unit,
    onClearAdLogs: () -> Unit,
    onToggleDarkTheme: (Boolean) -> Unit,
    onToggleSponsorSkip: (Boolean) -> Unit,
    onTogglePip: (Boolean) -> Unit,
    onSetPipSeekSeconds: (Int) -> Unit,
    onToggleOfflineMode: (Boolean) -> Unit,
    onToggleAutoOfflineDownload: (Boolean) -> Unit,
    onToggleAutoDownloadWifiOnly: (Boolean) -> Unit,
    onToggleAutoDownloadVideos: (Boolean) -> Unit,
    onToggleAutoDownloadShorts: (Boolean) -> Unit,
    onSyncSmartDownloads: () -> Unit,
    onOpenOfflineVideos: () -> Unit,
    onOpenOfflineShorts: () -> Unit,
    onSetAutoDownloadQuality: (DownloadQuality) -> Unit,
    onSetAutoDownloadStorageMode: (StorageMode) -> Unit,
    onSetSmartStorageLimitMb: (Int) -> Unit,
    onPickCustomDownloadFolder: (Uri) -> Unit,
    onRevokeCustomDownloadFolder: () -> Unit,
    hasCustomFolderPermission: Boolean,
    deviceFreeBytes: Long,
    deviceTotalBytes: Long,
    onExportDownloadToDevice: (DownloadItem) -> Unit,
    onClearAutoSavedDownloads: () -> Unit,
    onClearAllDownloads: () -> Unit,
    onSetFocusMode: (AppFocusMode) -> Unit,
    onSelectCategory: (CategoryPreset) -> Unit,
    onSetPreferredMaxQuality: (VideoQualityCap) -> Unit,
    onToggleBackgroundPlay: (Boolean) -> Unit,
    onToggleUseExternalPlayer: (Boolean) -> Unit,
    onToggleBlockShorts: (Boolean) -> Unit,
    onToggleHideShortsNavbar: (Boolean) -> Unit,
    onToggleHideHomeFeed: (Boolean) -> Unit,
    onToggleHideRelated: (Boolean) -> Unit,
    onToggleHideEndScreens: (Boolean) -> Unit,
    onToggleHideMixPlaylist: (Boolean) -> Unit,
    onToggleHideCommunityPosts: (Boolean) -> Unit,
    onToggleHideAskAi: (Boolean) -> Unit,
    onToggleHideComments: (Boolean) -> Unit,
    onToggleDisableAutoplay: (Boolean) -> Unit,
    onToggleDesktopSite: (Boolean) -> Unit,
    onSetTextZoom: (Int) -> Unit,
    onSetToolbarPosition: (ToolbarPosition) -> Unit,
    onToggleToolbarButton: (ToolbarAction) -> Unit,
    onAddBlockedKeyword: (String) -> Unit,
    onRemoveBlockedKeyword: (String) -> Unit,
    onSaveCustomCss: (String) -> Unit,
    onExportBackup: (Uri) -> Unit,
    onImportBackup: (Uri) -> Unit,
    onClearHistory: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // When Settings is active, show the full-screen clean NouTube-style grouped SettingsHubScreen directly
    if (selectedSubTab == HubSubTab.SETTINGS) {
        SettingsHubScreen(
            preferences = preferences,
            accounts = accounts,
            authAccount = authAccount,
            adBlockedCount = adBlockStats.blockedCount,
            pluginCount = plugins.size,
            torrentCount = torrents.size,
            downloadCount = downloads.size,
            rssChannelCount = rssChannelCount,
            customDownloadSites = customDownloadSites,
            onClose = onCloseToVideo,
            onOpenAccountManager = onOpenAccountManager,
            onOpenTool = onSelectSubTab,
            onAddDownloadSite = onAddDownloadSite,
            onUpdateDownloadSiteFlags = onUpdateDownloadSiteFlags,
            onRemoveDownloadSite = onRemoveDownloadSite,
            onOpenDownloadSite = onOpenDownloadSite,
            onToggleDarkTheme = onToggleDarkTheme,
            onToggleSponsorSkip = onToggleSponsorSkip,
            onToggleAdBlock = onToggleAdBlock,
            onToggleBlockShorts = onToggleBlockShorts,
            onToggleHideShortsNavbar = onToggleHideShortsNavbar,
            onToggleHideHomeFeed = onToggleHideHomeFeed,
            onToggleHideRelated = onToggleHideRelated,
            onToggleHideEndScreens = onToggleHideEndScreens,
            onToggleHideMixPlaylist = onToggleHideMixPlaylist,
            onToggleHideCommunityPosts = onToggleHideCommunityPosts,
            onToggleHideAskAi = onToggleHideAskAi,
            onToggleHideComments = onToggleHideComments,
            onToggleDisableAutoplay = onToggleDisableAutoplay,
            onToggleBackgroundPlay = onToggleBackgroundPlay,
            onToggleUseExternalPlayer = onToggleUseExternalPlayer,
            onTogglePip = onTogglePip,
            onSetPipSeekSeconds = onSetPipSeekSeconds,
            onToggleOfflineMode = onToggleOfflineMode,
            onToggleAutoOfflineDownload = onToggleAutoOfflineDownload,
            onToggleAutoDownloadWifiOnly = onToggleAutoDownloadWifiOnly,
            onToggleAutoDownloadVideos = onToggleAutoDownloadVideos,
            onToggleAutoDownloadShorts = onToggleAutoDownloadShorts,
            onSyncSmartDownloads = onSyncSmartDownloads,
            onOpenOfflinePlayer = onOpenOfflineVideos,
            onSetAutoDownloadQuality = onSetAutoDownloadQuality,
            onSetAutoDownloadStorageMode = onSetAutoDownloadStorageMode,
            onSetSmartStorageLimitMb = onSetSmartStorageLimitMb,
            onPickCustomDownloadFolder = onPickCustomDownloadFolder,
            onRevokeCustomDownloadFolder = onRevokeCustomDownloadFolder,
            hasCustomFolderPermission = hasCustomFolderPermission,
            deviceFreeBytes = deviceFreeBytes,
            deviceTotalBytes = deviceTotalBytes,
            onClearAutoSavedDownloads = onClearAutoSavedDownloads,
            onClearAllDownloads = onClearAllDownloads,
            onSetFocusMode = onSetFocusMode,
            onSelectCategory = onSelectCategory,
            onSetPreferredMaxQuality = onSetPreferredMaxQuality,
            onToggleDesktopSite = onToggleDesktopSite,
            onSetTextZoom = onSetTextZoom,
            onSetToolbarPosition = onSetToolbarPosition,
            onToggleToolbarButton = onToggleToolbarButton,
            onAddBlockedKeyword = onAddBlockedKeyword,
            onRemoveBlockedKeyword = onRemoveBlockedKeyword,
            onSaveCustomCss = onSaveCustomCss,
            onExportBackup = onExportBackup,
            onImportBackup = onImportBackup,
            onClearHistory = onClearHistory,
            modifier = modifier,
        )
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        PrimaryScrollableTabRow(
            selectedTabIndex = HubSubTab.entries.indexOf(selectedSubTab),
            edgePadding = 16.dp,
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(end = 92.dp),
        ) {
            HubSubTab.entries.forEach { tab ->
                Tab(
                    selected = selectedSubTab == tab,
                    onClick = { onSelectSubTab(tab) },
                    text = { Text(tab.label) },
                    modifier = Modifier.testTag("hub_tab_${tab.name.lowercase()}"),
                )
            }
        }

        when (selectedSubTab) {
            HubSubTab.HOME -> HomeScreen(
                pasteInput = pasteInput,
                adBlockStats = adBlockStats,
                activeTorrentCount = torrents.size,
                torrentServerPort = torrentServerPort,
                activePluginCount = plugins.count { it.enabled },
                activeDownloadCount = downloads.size,
                authAccount = authAccount,
                accountCount = accounts.size,
                curatedStreams = curatedStreams,
                history = history,
                onPasteInputChange = onPasteInputChange,
                onSubmitInput = onSubmitSmartInput,
                onPlayCurated = onPlayCurated,
                onDownloadCurated = onDownloadCurated,
                onOpenHistory = onOpenHistory,
                onClearHistory = onClearHistory,
                onOpenAccountManager = onOpenAccountManager,
                onNavigateTab = onNavigateTab,
                onNavigateHubSub = onSelectSubTab,
            )
            HubSubTab.LIVE -> LiveStreamingScreen(
                authAccount = authAccount,
                onOpenAccountManager = onOpenAccountManager,
                onOpenDownloadsTab = { onSelectSubTab(HubSubTab.DOWNLOADS) },
                onShowMessage = onShowMessage,
            )
            HubSubTab.TORRENT -> TorrentScreen(
                torrents = torrents,
                serverRunning = torrentServerRunning,
                serverPort = torrentServerPort,
                onAddMagnet = onAddMagnet,
                onImportTorrentFile = onImportTorrentFile,
                onStreamTorrent = onStreamTorrent,
                onPauseResume = onPauseResumeTorrent,
                onRemove = onRemoveTorrent,
                onLoadDemoWebSeed = onLoadDemoWebSeed,
            )
            HubSubTab.PLUGINS -> PluginsSection(
                plugins = plugins,
                allExtensionsEnabled = allExtensionsEnabled,
                lastHookLog = lastHookLog,
                extensionTestResult = extensionTestResult,
                onImportPlugin = onImportPlugin,
                onImportPluginUrl = onImportPluginUrl,
                onInstallSamplePlugin = onInstallSamplePlugin,
                onSetAllExtensionsEnabled = onSetAllExtensionsEnabled,
                onTogglePlugin = onTogglePlugin,
                onTogglePluginHook = onTogglePluginHook,
                onUpdatePluginDetails = onUpdatePluginDetails,
                onAddPluginFilterRule = onAddPluginFilterRule,
                onRemovePluginFilterRule = onRemovePluginFilterRule,
                onAddPluginRewriteRule = onAddPluginRewriteRule,
                onRemovePluginRewriteRule = onRemovePluginRewriteRule,
                onUpdatePluginFromSource = onUpdatePluginFromSource,
                onCleanBrokenExtensions = onCleanBrokenExtensions,
                onClearAllExtensions = onClearAllExtensions,
                onSyncExtensionsNow = onSyncExtensionsNow,
                onTestExtensionUrl = onTestExtensionUrl,
                onRemovePlugin = onRemovePlugin,
            )
            HubSubTab.DOWNLOADS -> DownloadsSection(
                downloads = downloads,
                apifyState = apifyState,
                clipFetchState = clipFetchState,
                proxyState = proxyState,
                batchQueryState = batchQueryState,
                discoveredSiteMedia = discoveredSiteMedia,
                isScanningSite = isScanningSite,
                preferences = preferences,
                customDownloadSites = customDownloadSites,
                onAddDownloadSite = onAddDownloadSite,
                onUpdateDownloadSiteFlags = onUpdateDownloadSiteFlags,
                onRemoveDownloadSite = onRemoveDownloadSite,
                onOpenDownloadSite = onOpenDownloadSite,
                onSaveApifyConfig = onSaveApifyConfig,
                onToggleApifyEnabled = onToggleApifyEnabled,
                onToggleApifyAutoFallback = onToggleApifyAutoFallback,
                onRefreshApifyUsage = onRefreshApifyUsage,
                onClearApifyToken = onClearApifyToken,
                onSaveClipFetchConfig = onSaveClipFetchConfig,
                onClearClipFetchApiKey = onClearClipFetchApiKey,
                onToggleClipFetchEnabled = onToggleClipFetchEnabled,
                onToggleClipFetchAuto = onToggleClipFetchAuto,
                onRefreshClipFetchFiles = onRefreshClipFetchFiles,
                onSendUrlToClipFetch = onSendUrlToClipFetch,
                onSendClipFetchControl = onSendClipFetchControl,
                onRetryClipFetchJob = onRetryClipFetchJob,
                onPullClipFetchFile = onPullClipFetchFile,
                onOpenInClipFetch = onOpenInClipFetch,
                onSelectProxyProfile = onSelectProxyProfile,
                onSaveProxyProfile = onSaveProxyProfile,
                onDeleteProxyProfile = onDeleteProxyProfile,
                onTestProxyConnection = onTestProxyConnection,
                onScanWebsiteForMedia = onScanWebsiteForMedia,
                onDownloadDiscoveredMedia = onDownloadDiscoveredMedia,
                onDownloadAllDiscovered = onDownloadAllDiscovered,
                onPlayDiscoveredMedia = onPlayDiscoveredMedia,
                onClearDiscoveredMedia = onClearDiscoveredMedia,
                onResolveBatchQuery = onResolveBatchQuery,
                onAutoDownloadBatchQuery = onAutoDownloadBatchQuery,
                onChangeFileNameTemplate = onChangeFileNameTemplate,
                onToggleAutoSubtitles = onToggleAutoSubtitles,
                onDownloadBatchSelection = onDownloadBatchSelection,
                onDismissBatchDialog = onDismissBatchDialog,
                onToggleOfflineMode = onToggleOfflineMode,
                onToggleAutoOfflineDownload = onToggleAutoOfflineDownload,
                onToggleAutoDownloadWifiOnly = onToggleAutoDownloadWifiOnly,
                onToggleAutoDownloadVideos = onToggleAutoDownloadVideos,
                onToggleAutoDownloadShorts = onToggleAutoDownloadShorts,
                onSyncSmartDownloads = onSyncSmartDownloads,
                onOpenOfflineVideos = onOpenOfflineVideos,
                onOpenOfflineShorts = onOpenOfflineShorts,
                onSetAutoDownloadQuality = onSetAutoDownloadQuality,
                onSetAutoDownloadStorageMode = onSetAutoDownloadStorageMode,
                onSetSmartStorageLimitMb = onSetSmartStorageLimitMb,
                onPickCustomDownloadFolder = onPickCustomDownloadFolder,
                onRevokeCustomDownloadFolder = onRevokeCustomDownloadFolder,
                hasCustomFolderPermission = hasCustomFolderPermission,
                deviceFreeBytes = deviceFreeBytes,
                deviceTotalBytes = deviceTotalBytes,
                onExportToDevice = onExportDownloadToDevice,
                onClearAutoSaved = onClearAutoSavedDownloads,
                onClearAll = onClearAllDownloads,
                onEnqueue = onEnqueueDownload,
                onEnqueueBulk = onEnqueueBulkDownloads,
                onPause = onPauseDownload,
                onResume = onResumeDownload,
                onRemove = onRemoveDownload,
                onPlay = onPlayDownload,
                onExtractAudio = onExtractAudio,
            )
            HubSubTab.ADBLOCK -> AdBlockSection(
                stats = adBlockStats,
                customRules = customRules,
                bundledHosts = bundledHosts,
                testResult = adTestResult,
                onToggleAdBlock = onToggleAdBlock,
                onToggleHtmlStrip = onToggleHtmlStrip,
                onAddRule = onAddCustomRule,
                onRemoveRule = onRemoveCustomRule,
                onTestUrl = onTestAdBlockUrl,
                onClearLogs = onClearAdLogs,
            )
            HubSubTab.SETTINGS -> Unit
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PluginsSection(
    plugins: List<PluginInfo>,
    allExtensionsEnabled: Boolean,
    lastHookLog: String?,
    extensionTestResult: String?,
    onImportPlugin: (Uri) -> Unit,
    onImportPluginUrl: (String) -> Unit,
    onInstallSamplePlugin: () -> Unit,
    onSetAllExtensionsEnabled: (Boolean) -> Unit,
    onTogglePlugin: (String, Boolean) -> Unit,
    onTogglePluginHook: (String, String, Boolean) -> Unit,
    onUpdatePluginDetails: (String, String, String, String) -> Unit,
    onAddPluginFilterRule: (String, String) -> Unit,
    onRemovePluginFilterRule: (String, String) -> Unit,
    onAddPluginRewriteRule: (String, String, String, String) -> Unit,
    onRemovePluginRewriteRule: (String, PluginRuleRewrite) -> Unit,
    onUpdatePluginFromSource: (String) -> Unit,
    onCleanBrokenExtensions: () -> Unit,
    onClearAllExtensions: () -> Unit,
    onSyncExtensionsNow: () -> Unit,
    onTestExtensionUrl: (String) -> Unit,
    onRemovePlugin: (String) -> Unit,
) {
    var extensionUrlInput by remember { mutableStateOf("") }
    var testUrlInput by remember { mutableStateOf("") }
    var managingPluginId by remember { mutableStateOf<String?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val pluginPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onImportPlugin(uri)
    }

    val activeExtensionsCount = if (allExtensionsEnabled) plugins.count { it.enabled } else 0
    val activeRulesCount = if (allExtensionsEnabled) {
        plugins.filter { it.enabled && it.disabledHooks.none { h -> h.equals("filter", true) } }
            .sumOf { it.blockRules.size }
    } else 0
    val activeRewritesCount = if (allExtensionsEnabled) {
        plugins.filter { p ->
            p.enabled &&
                (p.disabledHooks.none { h -> h.equals("resolve", true) } ||
                    p.disabledHooks.none { h -> h.equals("download", true) })
        }.sumOf { it.resolveRewrites.size }
    } else 0
    val activeCssCount = if (allExtensionsEnabled) {
        plugins.count { it.enabled && it.customCss.isNotBlank() && it.disabledHooks.none { h -> h.equals("style", true) } }
    } else 0

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Extension Controls",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = if (allExtensionsEnabled) {
                                    "Running declaratively alongside built-in AdBlock"
                                } else {
                                    "Paused — built-in AdBlock stays ON"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = allExtensionsEnabled,
                            onCheckedChange = onSetAllExtensionsEnabled,
                            modifier = Modifier.testTag("extensions_master_switch"),
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        StatusPill(text = "$activeExtensionsCount ACTIVE", color = MaterialTheme.colorScheme.primary)
                        StatusPill(text = "$activeRulesCount RULES", color = MaterialTheme.colorScheme.tertiary)
                        StatusPill(text = "$activeRewritesCount ROUTES", color = MaterialTheme.colorScheme.secondary)
                        StatusPill(text = "$activeCssCount CSS", color = MaterialTheme.colorScheme.primary)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = onSyncExtensionsNow,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("extensions_sync_btn"),
                        ) {
                            Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Sync", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = onCleanBrokenExtensions,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("extensions_clean_btn"),
                        ) {
                            Icon(Icons.Filled.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Clean", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = { showClearConfirm = true },
                            enabled = plugins.isNotEmpty(),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("extensions_clear_btn"),
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Clear", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        item {
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Supports .zip, .sfplugin, .css, .json, .js rules, .txt, .hosts & GitHub repo links. HTML store pages and executables (.dex, .jar, .so, .apk) are blocked automatically so playback & auto-downloads stay safe.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
            }
        }

        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Link,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Install Extension from Link",
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = extensionUrlInput,
                            onValueChange = { extensionUrlInput = it },
                            placeholder = { Text("https://.../ext.zip, .css, or github repo", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("plugin_url_input"),
                        )
                        Button(
                            onClick = {
                                val trimmed = extensionUrlInput.trim()
                                if (trimmed.isNotEmpty()) {
                                    onImportPluginUrl(trimmed)
                                    extensionUrlInput = ""
                                }
                            },
                            enabled = extensionUrlInput.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                            modifier = Modifier.testTag("plugin_url_install_btn"),
                        ) {
                            Text("Install", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = { pluginPicker.launch(arrayOf("*/*")) },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    modifier = Modifier
                        .weight(1.3f)
                        .testTag("plugin_import_button"),
                ) {
                    Icon(Icons.Filled.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import ZIP / File", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onInstallSamplePlugin,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    modifier = Modifier
                        .weight(0.9f)
                        .testTag("plugin_install_sample_button"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Sample", maxLines = 1, softWrap = false)
                }
            }
        }

        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Test URL Against Extensions",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = testUrlInput,
                            onValueChange = { testUrlInput = it },
                            placeholder = { Text("https://... or plugin://...", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("extension_test_url_input"),
                        )
                        OutlinedButton(
                            onClick = { onTestExtensionUrl(testUrlInput) },
                            enabled = testUrlInput.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                            modifier = Modifier.testTag("extension_test_url_btn"),
                        ) {
                            Text("Test", maxLines = 1, softWrap = false)
                        }
                    }
                    if (!extensionTestResult.isNullOrBlank()) {
                        Text(
                            text = extensionTestResult,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
            }
        }

        if (!lastHookLog.isNullOrBlank()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = lastHookLog,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
        }

        if (plugins.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.Extension,
                    title = "No extensions installed",
                    message = "Paste a direct file or GitHub repo link, import a .zip / .sfplugin / .css / .json / .js / .hosts file, or try the CleanStream Shield sample.",
                    accent = MaterialTheme.colorScheme.primary,
                )
            }
        } else {
            items(plugins, key = { it.id }) { plugin ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${plugin.name} v${plugin.version}",
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "by ${plugin.author} • ${plugin.entryFile}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Switch(
                                checked = plugin.enabled,
                                onCheckedChange = { onTogglePlugin(plugin.id, it) },
                                modifier = Modifier.testTag("plugin_switch_${plugin.id}"),
                            )
                        }
                        if (plugin.description.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = plugin.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            val originLabel = when {
                                plugin.isBuiltInSample -> "SAMPLE"
                                plugin.sourceUrl.isNotBlank() -> "LINK"
                                else -> "LOCAL"
                            }
                            StatusPill(text = originLabel, color = MaterialTheme.colorScheme.secondary)
                            StatusPill(text = "${plugin.blockRules.size} RULES", color = MaterialTheme.colorScheme.tertiary)
                            if (plugin.resolveRewrites.isNotEmpty()) {
                                StatusPill(text = "${plugin.resolveRewrites.size} ROUTES", color = MaterialTheme.colorScheme.primary)
                            }
                            if (plugin.customCss.isNotBlank()) {
                                StatusPill(text = "CSS", color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        if (plugin.hooks.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                plugin.hooks.distinct().forEach { hook ->
                                    val hookActive = plugin.disabledHooks.none { it.equals(hook, ignoreCase = true) }
                                    FilterChip(
                                        selected = hookActive,
                                        onClick = { onTogglePluginHook(plugin.id, hook, !hookActive) },
                                        label = { Text(hook.uppercase(), maxLines = 1) },
                                        modifier = Modifier.testTag("plugin_hook_${plugin.id}_${hook}"),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = { managingPluginId = plugin.id },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("plugin_manage_btn_${plugin.id}"),
                            ) {
                                Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Manage", maxLines = 1, softWrap = false)
                            }
                            if (plugin.sourceUrl.isNotBlank()) {
                                OutlinedButton(
                                    onClick = { onUpdatePluginFromSource(plugin.id) },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("plugin_update_btn_${plugin.id}"),
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Update", maxLines = 1, softWrap = false)
                                }
                            }
                            IconButton(
                                onClick = { onRemovePlugin(plugin.id) },
                                modifier = Modifier.testTag("plugin_remove_btn_${plugin.id}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = "Remove extension",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                        if (plugin.scriptPreview.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = plugin.scriptPreview,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val managingPlugin = managingPluginId?.let { id -> plugins.firstOrNull { it.id == id } }
    if (managingPlugin != null) {
        ExtensionManagerDialog(
            plugin = managingPlugin,
            onDismiss = { managingPluginId = null },
            onSaveDetails = { newName, newDesc, newCss ->
                onUpdatePluginDetails(managingPlugin.id, newName, newDesc, newCss)
            },
            onToggleHook = { hook, enabled ->
                onTogglePluginHook(managingPlugin.id, hook, enabled)
            },
            onAddFilterRule = { rule ->
                onAddPluginFilterRule(managingPlugin.id, rule)
            },
            onRemoveFilterRule = { rule ->
                onRemovePluginFilterRule(managingPlugin.id, rule)
            },
            onAddRewriteRule = { match, replace, label ->
                onAddPluginRewriteRule(managingPlugin.id, match, replace, label)
            },
            onRemoveRewriteRule = { rw ->
                onRemovePluginRewriteRule(managingPlugin.id, rw)
            },
            onUpdateFromSource = {
                onUpdatePluginFromSource(managingPlugin.id)
            },
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear all extensions?") },
            text = { Text("This removes all installed extensions and custom rules. Built-in AdBlock stays enabled.") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirm = false
                        onClearAllExtensions()
                    },
                    modifier = Modifier.testTag("extensions_clear_confirm_btn"),
                ) {
                    Text("Clear All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DownloadsSection(
    downloads: List<DownloadItem>,
    apifyState: ApifyUiState,
    clipFetchState: com.example.streamforge.net.ClipFetchUiState,
    proxyState: ProxyUiState,
    batchQueryState: BatchQueryUiState,
    discoveredSiteMedia: List<DiscoveredMediaLink>,
    isScanningSite: Boolean,
    preferences: AppPreferences,
    customDownloadSites: List<CustomDownloadSite>,
    onAddDownloadSite: (name: String, urlTemplate: String, useForManual: Boolean, useForAuto: Boolean) -> Unit,
    onUpdateDownloadSiteFlags: (id: String, useForManual: Boolean, useForAuto: Boolean) -> Unit,
    onRemoveDownloadSite: (String) -> Unit,
    onOpenDownloadSite: (CustomDownloadSite) -> Unit,
    onSaveApifyConfig: (token: String, taskId: String, enabled: Boolean, autoFallback: Boolean) -> Unit,
    onToggleApifyEnabled: (Boolean) -> Unit,
    onToggleApifyAutoFallback: (Boolean) -> Unit,
    onRefreshApifyUsage: () -> Unit,
    onClearApifyToken: () -> Unit,
    onSaveClipFetchConfig: (
        baseUrl: String,
        format: String,
        quality: String,
        enabled: Boolean,
        autoDownload: Boolean,
        apiKey: String?,
    ) -> Unit,
    onClearClipFetchApiKey: () -> Unit,
    onToggleClipFetchEnabled: (Boolean) -> Unit,
    onToggleClipFetchAuto: (Boolean) -> Unit,
    onRefreshClipFetchFiles: () -> Unit,
    onSendUrlToClipFetch: (String) -> Unit,
    onSendClipFetchControl: (String) -> Unit,
    onRetryClipFetchJob: (String) -> Unit,
    onPullClipFetchFile: (com.example.streamforge.net.ClipFetchFile) -> Unit,
    onOpenInClipFetch: (String) -> Unit,
    onSelectProxyProfile: (String?) -> Unit,
    onSaveProxyProfile: (
        existingId: String?,
        label: String,
        location: String,
        protocol: ProxyProtocol,
        host: String,
        port: String,
        username: String,
        password: String?,
    ) -> Unit,
    onDeleteProxyProfile: (String) -> Unit,
    onTestProxyConnection: (String?) -> Unit,
    onScanWebsiteForMedia: (String) -> Unit,
    onDownloadDiscoveredMedia: (DiscoveredMediaLink) -> Unit,
    onDownloadAllDiscovered: () -> Unit,
    onPlayDiscoveredMedia: (DiscoveredMediaLink) -> Unit,
    onClearDiscoveredMedia: () -> Unit,
    onResolveBatchQuery: (String) -> Unit,
    onAutoDownloadBatchQuery: (String) -> Unit,
    onChangeFileNameTemplate: (String) -> Unit,
    onToggleAutoSubtitles: (Boolean) -> Unit,
    onDownloadBatchSelection: (List<VideoInfo>, DownloadQuality, Boolean) -> Unit,
    onDismissBatchDialog: () -> Unit,
    onToggleOfflineMode: (Boolean) -> Unit,
    onToggleAutoOfflineDownload: (Boolean) -> Unit,
    onToggleAutoDownloadWifiOnly: (Boolean) -> Unit,
    onToggleAutoDownloadVideos: (Boolean) -> Unit,
    onToggleAutoDownloadShorts: (Boolean) -> Unit,
    onSyncSmartDownloads: () -> Unit,
    onOpenOfflineVideos: () -> Unit,
    onOpenOfflineShorts: () -> Unit,
    onSetAutoDownloadQuality: (DownloadQuality) -> Unit,
    onSetAutoDownloadStorageMode: (StorageMode) -> Unit,
    onSetSmartStorageLimitMb: (Int) -> Unit,
    onPickCustomDownloadFolder: (Uri) -> Unit,
    onRevokeCustomDownloadFolder: () -> Unit,
    hasCustomFolderPermission: Boolean,
    deviceFreeBytes: Long,
    deviceTotalBytes: Long,
    onExportToDevice: (DownloadItem) -> Unit,
    onClearAutoSaved: () -> Unit,
    onClearAll: () -> Unit,
    onEnqueue: (String) -> Unit,
    onEnqueueBulk: (String) -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onRemove: (String) -> Unit,
    onPlay: (DownloadItem) -> Unit,
    onExtractAudio: (DownloadItem) -> Unit,
) {
    val offlineModeEnabled = preferences.offlineModeEnabled
    val autoOfflineDownloadEnabled = preferences.autoOfflineDownloadEnabled
    var linkInput by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf("ALL") }
    var showClearAllConfirm by remember { mutableStateOf(false) }
    var showBulkDialog by remember { mutableStateOf(false) }
    var bulkInput by remember { mutableStateOf("") }
    var showCustomCapDialog by remember { mutableStateOf(false) }
    var customCapText by remember { mutableStateOf("") }
    var customCapInGb by remember { mutableStateOf(true) }
    var customCapError by remember { mutableStateOf<String?>(null) }
    val offlineReadyCount = downloads.count { it.status == DownloadStatus.COMPLETED }
    val autoSavedCount = downloads.count { it.status == DownloadStatus.COMPLETED && it.isAutoSaved }
    val usedBytes = remember(downloads) {
        downloads.filter { it.status == DownloadStatus.COMPLETED }.sumOf { it.downloadedBytes }
    }
    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) onPickCustomDownloadFolder(uri)
    }

    fun isAudioItem(item: DownloadItem): Boolean {
        val lower = (item.title + " " + item.localPath).lowercase()
        return lower.endsWith(".m4a") || lower.endsWith(".mp3") || lower.endsWith(".aac") ||
            lower.endsWith(".ogg") || lower.endsWith(".opus") || lower.contains("audio")
    }

    fun isShortItem(item: DownloadItem): Boolean =
        item.isShort || item.title.startsWith("Short_", ignoreCase = true)

    val visibleDownloads = remember(downloads) {
        downloads.filterNot {
            it.status == DownloadStatus.FAILED &&
                (
                    it.errorMessage?.contains("HTTP 403", ignoreCase = true) == true ||
                        (it.isAutoSaved && it.errorMessage?.contains("HTTP ", ignoreCase = true) == true)
                    )
        }
    }

    val filteredDownloads = remember(visibleDownloads, filterMode) {
        when (filterMode) {
            "VIDEO" -> visibleDownloads.filter { !isAudioItem(it) && !isShortItem(it) && it.status == DownloadStatus.COMPLETED }
            "SHORTS" -> visibleDownloads.filter { !isAudioItem(it) && isShortItem(it) && it.status == DownloadStatus.COMPLETED }
            "AUDIO" -> visibleDownloads.filter { isAudioItem(it) }
            "SAVING" -> visibleDownloads.filter { it.status != DownloadStatus.COMPLETED }
            else -> visibleDownloads
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Surface(
                color = if (offlineModeEnabled) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = if (offlineModeEnabled) Icons.Filled.CloudOff else Icons.Filled.OfflinePin,
                        contentDescription = null,
                        tint = if (offlineModeEnabled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (offlineModeEnabled) "Offline Mode Active" else "Offline Library",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = "$offlineReadyCount video(s) saved for zero-data offline playback",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = offlineModeEnabled,
                        onCheckedChange = onToggleOfflineMode,
                        modifier = Modifier.testTag("downloads_offline_mode_switch"),
                    )
                }
            }
        }

        if (offlineReadyCount > 0) {
            item {
                val hasVideos = downloads.any { it.status == DownloadStatus.COMPLETED && !isShortItem(it) }
                val hasShorts = downloads.any { it.status == DownloadStatus.COMPLETED && isShortItem(it) && !isAudioItem(it) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onOpenOfflineVideos,
                        enabled = hasVideos,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("downloads_open_offline_videos_btn"),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Offline Player", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onOpenOfflineShorts,
                        enabled = hasShorts,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("downloads_open_offline_shorts_btn"),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Shorts Player", maxLines = 1)
                    }
                }
            }
        }

        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Download From Any Link",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = linkInput,
                            onValueChange = { linkInput = it },
                            singleLine = true,
                            placeholder = { Text("YouTube, Shorts, any website URL, .mp4, magnet:, plugin://") },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("download_url_input"),
                        )
                        Button(
                            onClick = {
                                onEnqueue(linkInput)
                                linkInput = ""
                            },
                            enabled = linkInput.isNotBlank() && !isScanningSite,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(56.dp)
                                .testTag("download_add_button"),
                        ) {
                            if (isScanningSite) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            } else {
                                Icon(Icons.Filled.Download, contentDescription = "Download or scan link")
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = {
                                onScanWebsiteForMedia(linkInput)
                                linkInput = ""
                            },
                            enabled = linkInput.isNotBlank() && !isScanningSite,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("download_scan_site_btn"),
                        ) {
                            Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Scan Site", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = { showBulkDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("download_bulk_open_btn"),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Bulk Links", maxLines = 1, softWrap = false)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (apifyState.enabled && apifyState.hasToken) {
                            "Paste any website, YouTube, Short, .mp4, magnet:, or plugin:// link. Scans pages through your active proxy and uses Apify for YouTube/Shorts."
                        } else {
                            "Paste any website, YouTube, Short, .mp4, magnet:, or plugin:// link. Website pages are scanned automatically through your active proxy."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (isScanningSite || discoveredSiteMedia.isNotEmpty()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.52f),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Filled.Public, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                            Text(
                                text = if (isScanningSite) "Scanning website…" else "Discovered Site Media (${discoveredSiteMedia.size})",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                            if (!isScanningSite && discoveredSiteMedia.isNotEmpty()) {
                                TextButton(
                                    onClick = onClearDiscoveredMedia,
                                    modifier = Modifier.testTag("discovered_media_clear_btn"),
                                ) {
                                    Text("Clear")
                                }
                            }
                        }
                        if (isScanningSite) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        } else {
                            val progressiveCount = discoveredSiteMedia.count { !it.isHls }
                            if (progressiveCount > 0) {
                                Button(
                                    onClick = onDownloadAllDiscovered,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("discovered_media_download_all_btn"),
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Download All Files ($progressiveCount)")
                                }
                            }
                            discoveredSiteMedia.take(12).forEach { media ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        StatusPill(
                                            text = media.formatLabel,
                                            color = if (media.isHls) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                                        )
                                        Text(
                                            text = media.title,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(
                                            onClick = { onPlayDiscoveredMedia(media) },
                                            modifier = Modifier.testTag("discovered_play_${media.formatLabel.lowercase()}"),
                                        ) {
                                            Icon(Icons.Filled.PlayArrow, contentDescription = "Play ${media.title}")
                                        }
                                        if (!media.isHls) {
                                            IconButton(
                                                onClick = { onDownloadDiscoveredMedia(media) },
                                                modifier = Modifier.testTag("discovered_dl_${media.formatLabel.lowercase()}"),
                                            ) {
                                                Icon(Icons.Filled.Download, contentDescription = "Download ${media.title}")
                                            }
                                        }
                                    }
                                }
                            }
                            if (discoveredSiteMedia.size > 12) {
                                Text(
                                    text = "Showing first 12 of ${discoveredSiteMedia.size} items (Download All queues every direct file).",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            BatchDownloaderCard(
                state = batchQueryState,
                fileNameTemplate = preferences.fileNameTemplate,
                autoDownloadSubtitles = preferences.autoDownloadSubtitles,
                preferredQuality = preferences.autoDownloadQuality,
                onResolveQuery = onResolveBatchQuery,
                onAutoDownloadQuery = onAutoDownloadBatchQuery,
                onChangeTemplate = onChangeFileNameTemplate,
                onToggleSubtitles = onToggleAutoSubtitles,
                onDownloadSelected = onDownloadBatchSelection,
                onDismissDialog = onDismissBatchDialog,
            )
        }

        item {
            ClipFetchSettingsCard(
                state = clipFetchState,
                onSaveConfig = onSaveClipFetchConfig,
                onClearApiKey = onClearClipFetchApiKey,
                onToggleEnabled = onToggleClipFetchEnabled,
                onToggleAutoDownload = onToggleClipFetchAuto,
                onRefreshFiles = onRefreshClipFetchFiles,
                onSendTestUrl = onSendUrlToClipFetch,
                onSendControl = onSendClipFetchControl,
                onRetryJob = onRetryClipFetchJob,
                onPullFile = onPullClipFetchFile,
                onOpenDeepLink = onOpenInClipFetch,
            )
        }

        item {
            ApifySettingsCard(
                state = apifyState,
                onSaveConfig = onSaveApifyConfig,
                onToggleEnabled = onToggleApifyEnabled,
                onToggleAutoFallback = onToggleApifyAutoFallback,
                onRefreshUsage = onRefreshApifyUsage,
                onClearToken = onClearApifyToken,
            )
        }

        item {
            ProxySettingsCard(
                state = proxyState,
                onSelectProfile = onSelectProxyProfile,
                onSaveProfile = onSaveProxyProfile,
                onDeleteProfile = onDeleteProxyProfile,
                onTestConnection = onTestProxyConnection,
            )
        }

        item {
            CustomSitesCard(
                sites = customDownloadSites,
                onAddSite = onAddDownloadSite,
                onUpdateFlags = onUpdateDownloadSiteFlags,
                onRemoveSite = onRemoveDownloadSite,
                onOpenSite = onOpenDownloadSite,
            )
        }

        item {
            Surface(
                color = if (autoOfflineDownloadEnabled) {
                    MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                },
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FileDownload,
                            contentDescription = null,
                            tint = if (autoOfflineDownloadEnabled) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Smart Downloads (Premium Style)",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = if (preferences.autoDownloadWifiOnly) {
                                    "Auto-saves videos & Shorts offline on Wi-Fi only"
                                } else {
                                    "Auto-saves videos & Shorts from feed to fit your storage"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = autoOfflineDownloadEnabled,
                            onCheckedChange = onToggleAutoOfflineDownload,
                            modifier = Modifier.testTag("downloads_auto_save_switch"),
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilterChip(
                            selected = preferences.autoDownloadVideos,
                            onClick = { onToggleAutoDownloadVideos(!preferences.autoDownloadVideos) },
                            label = { Text("Videos") },
                            modifier = Modifier.testTag("dl_scope_videos"),
                        )
                        FilterChip(
                            selected = preferences.autoDownloadShorts,
                            onClick = { onToggleAutoDownloadShorts(!preferences.autoDownloadShorts) },
                            label = { Text("Shorts") },
                            modifier = Modifier.testTag("dl_scope_shorts"),
                        )
                        FilterChip(
                            selected = preferences.autoDownloadWifiOnly,
                            onClick = { onToggleAutoDownloadWifiOnly(!preferences.autoDownloadWifiOnly) },
                            label = { Text("Wi-Fi only") },
                            modifier = Modifier.testTag("dl_wifi_only_chip"),
                        )
                    }

                    val savedVideosCount = visibleDownloads.count { !isAudioItem(it) && !isShortItem(it) && it.status == DownloadStatus.COMPLETED }
                    val savedShortsCount = visibleDownloads.count { !isAudioItem(it) && isShortItem(it) && it.status == DownloadStatus.COMPLETED }
                    val activeSavingCount = visibleDownloads.count { it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "Saved folders: Downloaded Videos ($savedVideosCount) • Downloaded Shorts ($savedShortsCount)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = when {
                                    activeSavingCount > 0 ->
                                        "Auto-downloading $activeSavingCount item(s) in background…"
                                    autoOfflineDownloadEnabled ->
                                        "Scanning feeds & Shorts automatically for allowed downloads (HTTP-blocked items are skipped silently)"
                                    else ->
                                        "Turn ON Smart Downloads to auto-save allowed videos & Shorts"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onSyncSmartDownloads,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dl_sync_smart_now_btn"),
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Download Videos & Shorts Now")
                    }

                    Text(
                        text = "Download quality: ${preferences.autoDownloadQuality.label}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        DownloadQuality.entries.forEach { q ->
                            FilterChip(
                                selected = preferences.autoDownloadQuality == q,
                                onClick = { onSetAutoDownloadQuality(q) },
                                label = { Text(q.label) },
                                modifier = Modifier.testTag("dl_quality_${q.name.lowercase()}"),
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Filled.Storage, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(
                            text = "Storage (${formatBytes(usedBytes)} saved)",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        StorageMode.entries.forEachIndexed { idx, mode ->
                            SegmentedButton(
                                selected = preferences.autoDownloadStorageMode == mode,
                                onClick = { onSetAutoDownloadStorageMode(mode) },
                                shape = SegmentedButtonDefaults.itemShape(idx, StorageMode.entries.size),
                                modifier = Modifier.testTag("dl_storage_${mode.name.lowercase()}"),
                            ) {
                                Text(mode.label, maxLines = 1)
                            }
                        }
                    }

                    if (preferences.autoDownloadStorageMode == StorageMode.SMART) {
                        val capBytes = preferences.smartStorageLimitMb.toLong() * 1024L * 1024L
                        if (preferences.smartStorageLimitMb > 0) {
                            val ratio = (usedBytes.toFloat() / capBytes.toFloat()).coerceIn(0f, 1f)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                LinearProgressIndicator(
                                    progress = { ratio },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = if (ratio >= 0.95f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
                                )
                                Text(
                                    text = "${formatBytes(usedBytes)} / ${formatBytes(capBytes)} filled • $autoSavedCount auto-saved (packs max videos that fit)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            Text(
                                text = "Unlimited storage • $autoSavedCount auto-saved video/Short(s) (${formatBytes(usedBytes)})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            val presets = listOf(
                                500 to "500 MB",
                                1024 to "1 GB",
                                2048 to "2 GB",
                                5120 to "5 GB",
                                0 to "Unlimited",
                            )
                            val isCustomCap = presets.none { it.first == preferences.smartStorageLimitMb }
                            presets.forEach { (mb, label) ->
                                FilterChip(
                                    selected = preferences.smartStorageLimitMb == mb,
                                    onClick = { onSetSmartStorageLimitMb(mb) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("dl_cap_$mb"),
                                )
                            }
                            FilterChip(
                                selected = isCustomCap,
                                onClick = {
                                    val curMb = preferences.smartStorageLimitMb
                                    if (curMb >= 1024 && curMb % 1024 == 0) {
                                        customCapInGb = true
                                        customCapText = (curMb / 1024).toString()
                                    } else {
                                        customCapInGb = false
                                        customCapText = if (curMb > 0) curMb.toString() else "750"
                                    }
                                    customCapError = null
                                    showCustomCapDialog = true
                                },
                                label = {
                                    Text(
                                        if (isCustomCap) {
                                            val curMb = preferences.smartStorageLimitMb
                                            if (curMb >= 1024 && curMb % 1024 == 0) "Custom (${curMb / 1024} GB)"
                                            else "Custom ($curMb MB)"
                                        } else {
                                            "Custom"
                                        },
                                    )
                                },
                                modifier = Modifier.testTag("dl_cap_custom"),
                            )
                        }
                    } else {
                        OutlinedButton(
                            onClick = { folderPicker.launch(null) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dl_pick_custom_folder_btn"),
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Folder: ${preferences.customDownloadFolderLabel}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        item {
            val deviceUsedRatio = if (deviceTotalBytes > 0L) {
                ((deviceTotalBytes - deviceFreeBytes).toFloat() / deviceTotalBytes.toFloat()).coerceIn(0f, 1f)
            } else 0f
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = if (hasCustomFolderPermission) Icons.Filled.VerifiedUser else Icons.Filled.FolderOpen,
                            contentDescription = null,
                            tint = if (hasCustomFolderPermission) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Storage Access & Management",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = if (hasCustomFolderPermission) {
                                    "Folder permission granted: ${preferences.customDownloadFolderLabel}"
                                } else {
                                    "App private storage active — grant a folder to save offline copies anywhere"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        StatusPill(
                            text = if (hasCustomFolderPermission) "GRANTED" else "APP ONLY",
                            color = if (hasCustomFolderPermission) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                        )
                    }

                    if (deviceTotalBytes > 0L) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LinearProgressIndicator(
                                progress = { deviceUsedRatio },
                                modifier = Modifier.fillMaxWidth(),
                                color = if (deviceUsedRatio > 0.9f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "AloneTube: ${formatBytes(usedBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "${formatBytes(deviceFreeBytes)} free of ${formatBytes(deviceTotalBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { folderPicker.launch(null) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dl_grant_folder_permission_btn"),
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (hasCustomFolderPermission) "Change Folder" else "Grant Folder", maxLines = 1)
                        }
                        if (hasCustomFolderPermission) {
                            OutlinedButton(
                                onClick = onRevokeCustomDownloadFolder,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("dl_revoke_folder_permission_btn"),
                            ) {
                                Text("Revoke", maxLines = 1)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = onClearAutoSaved,
                            enabled = autoSavedCount > 0,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dl_clear_autosaved_btn"),
                        ) {
                            Text("Free Auto ($autoSavedCount)", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { showClearAllConfirm = true },
                            enabled = offlineReadyCount > 0,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dl_clear_all_btn"),
                        ) {
                            Text("Clear All ($offlineReadyCount)", maxLines = 1)
                        }
                    }
                }
            }
        }

        item {
            val dlContext = LocalContext.current
            val dlLifecycle = LocalLifecycleOwner.current
            var batteryTick by remember { mutableIntStateOf(0) }
            DisposableEffect(dlLifecycle) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) batteryTick++
                }
                dlLifecycle.lifecycle.addObserver(observer)
                onDispose { dlLifecycle.lifecycle.removeObserver(observer) }
            }
            val isUnrestricted = remember(batteryTick) {
                BatteryOptimizationHelper.isIgnoringBatteryOptimizations(dlContext)
            }
            Surface(
                color = if (isUnrestricted) {
                    MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                },
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.BatterySaver,
                            contentDescription = null,
                            tint = if (isUnrestricted) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Background Battery Optimization",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = if (isUnrestricted) {
                                    "Unrestricted — downloads keep running cleanly in the background."
                                } else {
                                    "Android may pause or kill background download workers while optimized. Set AloneTube to Unrestricted for best results."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        StatusPill(
                            text = if (isUnrestricted) "UNRESTRICTED" else "OPTIMIZED",
                            color = if (isUnrestricted) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                        )
                    }
                    OutlinedButton(
                        onClick = { BatteryOptimizationHelper.openBatterySettings(dlContext) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dl_battery_opt_btn"),
                    ) {
                        Icon(Icons.Filled.BatterySaver, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isUnrestricted) "Review Battery Settings" else "Open Battery Optimization Settings")
                    }
                }
            }
        }

        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(
                    "ALL" to "All (${visibleDownloads.size})",
                    "VIDEO" to "Downloaded Videos (${visibleDownloads.count { !isAudioItem(it) && !isShortItem(it) && it.status == DownloadStatus.COMPLETED }})",
                    "SHORTS" to "Downloaded Shorts (${visibleDownloads.count { !isAudioItem(it) && isShortItem(it) && it.status == DownloadStatus.COMPLETED }})",
                    "AUDIO" to "Audio (${visibleDownloads.count { isAudioItem(it) }})",
                    "SAVING" to "Saving (${visibleDownloads.count { it.status != DownloadStatus.COMPLETED }})",
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = filterMode == key,
                        onClick = { filterMode = key },
                        label = { Text(label) },
                        modifier = Modifier.testTag("downloads_filter_${key.lowercase()}"),
                    )
                }
            }
        }

        if (filteredDownloads.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.Download,
                    title = if (visibleDownloads.isEmpty()) "Download queue is empty" else "No matching items",
                    message = "Queue any direct HTTP(S) media file, magnet link, or plugin:// URI from Library, YouTube, or the box above.",
                    accent = MaterialTheme.colorScheme.error,
                )
            }
        } else {
            items(filteredDownloads, key = { it.id }) { item ->
                val progress = if (item.totalBytes > 0L) {
                    (item.downloadedBytes.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f)
                } else 0f
                val badgeColor = when (item.status) {
                    DownloadStatus.COMPLETED -> MaterialTheme.colorScheme.tertiary
                    DownloadStatus.DOWNLOADING -> MaterialTheme.colorScheme.secondary
                    DownloadStatus.FAILED -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.primary
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    StatusPill(
                                        text = if (isShortItem(item)) "SHORT" else if (isAudioItem(item)) "AUDIO" else item.scheme.name,
                                        color = if (isShortItem(item)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                    )
                                    StatusPill(text = item.status.name, color = badgeColor)
                                    if (item.qualityLabel.isNotBlank()) {
                                        StatusPill(text = item.qualityLabel, color = MaterialTheme.colorScheme.secondary)
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (item.status == DownloadStatus.COMPLETED) {
                                IconButton(onClick = { onPlay(item) }) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = "Play downloaded file", tint = MaterialTheme.colorScheme.tertiary)
                                }
                            } else if (item.status == DownloadStatus.DOWNLOADING) {
                                IconButton(onClick = { onPause(item.id) }) {
                                    Icon(Icons.Filled.Pause, contentDescription = "Pause download")
                                }
                            } else if (item.status == DownloadStatus.FAILED) {
                                IconButton(onClick = { onResume(item.id) }) {
                                    Icon(Icons.Filled.Refresh, contentDescription = "Retry download", tint = MaterialTheme.colorScheme.secondary)
                                }
                            } else {
                                IconButton(onClick = { onResume(item.id) }) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = "Resume download")
                                }
                            }
                            IconButton(onClick = { onRemove(item.id) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Remove download", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth(),
                            color = badgeColor,
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "${formatBytes(item.downloadedBytes)} / ${if (item.totalBytes > 0) formatBytes(item.totalBytes) else "Unknown"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = if (item.speedBytesPerSec > 0) formatSpeed(item.speedBytesPerSec) else if (item.supportsResume) "Resumable" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeColor,
                            )
                        }
                        if (item.status == DownloadStatus.COMPLETED) {
                            val isAudio = isAudioItem(item)
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedButton(
                                    onClick = { onPlay(item) },
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("download_play_offline_${item.id}"),
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "Play",
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (!isAudio) {
                                    OutlinedButton(
                                        onClick = { onExtractAudio(item) },
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("download_extract_audio_${item.id}"),
                                    ) {
                                        Icon(Icons.Filled.MusicNote, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = "Audio",
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onExportToDevice(item) },
                                    modifier = Modifier.testTag("download_export_device_${item.id}"),
                                ) {
                                    Icon(
                                        Icons.Filled.FileDownload,
                                        contentDescription = "Save copy to device Downloads/AloneTube",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                        if (!item.errorMessage.isNullOrBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = item.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showClearAllConfirm) {
        AlertDialog(
            onDismissRequest = { showClearAllConfirm = false },
            title = { Text("Clear all offline files?") },
            text = {
                Text("This removes $offlineReadyCount completed offline download(s) from AloneTube app storage to free up space. Copies exported to your Downloads folder or custom folder stay safe.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearAllConfirm = false
                        onClearAll()
                    },
                    modifier = Modifier.testTag("confirm_clear_all_offline_btn"),
                ) {
                    Text("Clear All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllConfirm = false }) { Text("Cancel") }
            },
        )
    }

    if (showBulkDialog) {
        val detectedCount = bulkInput
            .lineSequence()
            .flatMap { it.trim().split(Regex("\\s+")).asSequence() }
            .count { it.isNotBlank() }
        AlertDialog(
            onDismissRequest = { showBulkDialog = false },
            title = { Text("Bulk Add Allowed Links") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Paste one allowed URL per line (http(s)://, magnet:, or plugin://). Items restricted with HTTP 403 will fail cleanly without blocking the rest of the queue.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = bulkInput,
                        onValueChange = { bulkInput = it },
                        minLines = 5,
                        maxLines = 9,
                        placeholder = {
                            Text("https://example.com/video1.mp4\nhttps://example.com/video2.mp4")
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("download_bulk_input"),
                    )
                    Text(
                        text = if (detectedCount == 0) "0 links entered" else "$detectedCount link(s) detected",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val payload = bulkInput
                        showBulkDialog = false
                        bulkInput = ""
                        onEnqueueBulk(payload)
                    },
                    enabled = detectedCount > 0,
                    modifier = Modifier.testTag("download_bulk_submit_btn"),
                ) {
                    Text("Queue All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showCustomCapDialog) {
        AlertDialog(
            onDismissRequest = { showCustomCapDialog = false },
            title = { Text("Custom Storage Limit") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Set the maximum storage Smart Downloads and bulk queues should use.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = !customCapInGb,
                            onClick = {
                                customCapInGb = false
                                customCapError = null
                            },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            modifier = Modifier.testTag("dl_cap_unit_mb"),
                        ) { Text("MB") }
                        SegmentedButton(
                            selected = customCapInGb,
                            onClick = {
                                customCapInGb = true
                                customCapError = null
                            },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            modifier = Modifier.testTag("dl_cap_unit_gb"),
                        ) { Text("GB") }
                    }
                    OutlinedTextField(
                        value = customCapText,
                        onValueChange = { next ->
                            customCapText = next.filter { ch -> ch.isDigit() || ch == '.' }
                            customCapError = null
                        },
                        singleLine = true,
                        label = { Text(if (customCapInGb) "Limit in GB" else "Limit in MB") },
                        placeholder = { Text(if (customCapInGb) "e.g. 3 or 10" else "e.g. 750") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        isError = customCapError != null,
                        supportingText = customCapError?.let { msg -> { Text(msg) } },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dl_cap_custom_input"),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val value = customCapText.trim().toDoubleOrNull()
                        val computedMb = if (value == null || value <= 0.0) {
                            null
                        } else if (customCapInGb) {
                            (value * 1024.0).toInt()
                        } else {
                            value.toInt()
                        }
                        if (computedMb == null || computedMb < 50 || computedMb > 512000) {
                            customCapError = "Enter a limit between 50 MB and 500 GB"
                        } else {
                            showCustomCapDialog = false
                            onSetSmartStorageLimitMb(computedMb)
                        }
                    },
                    modifier = Modifier.testTag("dl_cap_custom_apply_btn"),
                ) {
                    Text("Apply")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomCapDialog = false }) { Text("Cancel") }
            },
        )
    }
}
