package com.example.streamforge.ui

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.streamforge.StreamForgeApp
import com.example.streamforge.model.AdBlockStats
import com.example.streamforge.model.AppPreferences
import com.example.streamforge.model.AuthAccount
import com.example.streamforge.model.CuratedSampleStream
import com.example.streamforge.model.CustomDownloadSite
import com.example.streamforge.model.DownloadItem
import com.example.streamforge.model.DownloadStatus
import com.example.streamforge.model.HistoryEntry
import com.example.streamforge.model.MediaLaunchRequest
import com.example.streamforge.model.PluginInfo
import com.example.streamforge.model.PluginRuleRewrite
import com.example.streamforge.model.RssChannel
import com.example.streamforge.model.RssVideoItem
import com.example.streamforge.model.SourceType
import com.example.streamforge.model.ToolbarAction
import com.example.streamforge.model.ToolbarPosition
import com.example.streamforge.model.TorrentItem
import com.example.streamforge.model.UiResult
import com.example.streamforge.model.VideoFormat
import com.example.streamforge.model.VideoInfo
import com.example.streamforge.model.VideoQualityCap
import com.example.streamforge.model.DownloadQuality
import com.example.streamforge.net.ClipFetchFile
import com.example.streamforge.net.DiscoveredMediaLink
import com.example.streamforge.net.InnerTube
import com.example.streamforge.net.ProxyProtocol
import com.example.streamforge.net.ProxyUiState
import com.example.streamforge.net.SourceDetector
import com.example.streamforge.net.UniversalMediaExtractor
import com.example.streamforge.player.ExternalPlayerLauncher
import com.example.streamforge.player.PlayerActivity
import com.example.streamforge.ui.screens.ApifyUiState
import com.example.streamforge.ui.screens.BatchQueryUiState
import com.example.streamforge.ui.screens.WebCommandEvent
import com.example.streamforge.ui.screens.WebCommandType
import com.example.streamforge.util.FileNameTemplate
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.net.URLEncoder
import java.util.UUID

enum class MainTab(val label: String) {
    VIDEO("Video"),
    MUSIC("Music"),
    FEEDS("Feeds"),
    FORGE("Forge"),
}

enum class HubSubTab(val label: String) {
    HOME("Launcher"),
    LIVE("Live"),
    TORRENT("Torrent"),
    DOWNLOADS("Downloads"),
    ADBLOCK("AdBlock"),
    PLUGINS("Plugins"),
    SETTINGS("Settings"),
}

enum class YouTubeMode(val label: String) {
    AD_FREE_WEB("Ad-Free YT"),
    INNERTUBE("InnerTube API"),
}

data class CustomSiteBrowserState(
    val siteName: String,
    val siteUrl: String,
    val mediaUrl: String? = null,
)

data class CustomDownloadSheetState(
    val initialTitle: String = "",
    val initialUrl: String = "",
    val initialAudioOnly: Boolean = false,
    val isLoadingFormats: Boolean = false,
    val videoInfo: VideoInfo? = null,
    val formatError: String? = null,
)

class StreamForgeViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as StreamForgeApp
    private val adBlock = app.adBlockInterceptor
    private val innerTube = app.innerTube
    private val rssFeedClient = app.rssFeedClient
    private val torrentEngine = app.torrentEngine
    private val pluginLoader = app.pluginLoader
    private val downloadManager = app.downloadManager
    private val googleAuth = app.googleAuth
    private val prefsStore = app.preferencesStore
    private val apifyClient = app.apifyClient
    private val clipFetchClient = app.clipFetchClient
    private val proxyManager = app.proxyConfigManager
    private val universalExtractor = app.universalMediaExtractor
    private val apifyRunSemaphore = Semaphore(1)

    private val _apifyState = MutableStateFlow(
        ApifyUiState(
            hasToken = apifyClient.hasToken(),
            maskedToken = apifyClient.getMaskedToken(),
            taskId = apifyClient.getTaskId(),
            enabled = apifyClient.isEnabled(),
            autoFallback = apifyClient.isAutoFallbackEnabled(),
        ),
    )
    val apifyState: StateFlow<ApifyUiState> = _apifyState.asStateFlow()

    private val _clipFetchState = MutableStateFlow(clipFetchClient.toUiState())
    val clipFetchState: StateFlow<com.example.streamforge.net.ClipFetchUiState> = _clipFetchState.asStateFlow()

    private val _proxyState = MutableStateFlow(
        ProxyUiState(
            profiles = proxyManager.getProfiles(),
            activeProfileId = proxyManager.getActiveProfileId(),
        ),
    )
    val proxyState: StateFlow<ProxyUiState> = _proxyState.asStateFlow()

    private val _discoveredSiteMedia = MutableStateFlow<List<DiscoveredMediaLink>>(emptyList())
    val discoveredSiteMedia: StateFlow<List<DiscoveredMediaLink>> = _discoveredSiteMedia.asStateFlow()

    private val _isScanningSite = MutableStateFlow(false)
    val isScanningSite: StateFlow<Boolean> = _isScanningSite.asStateFlow()

    private val _batchQueryState = MutableStateFlow(BatchQueryUiState())
    val batchQueryState: StateFlow<BatchQueryUiState> = _batchQueryState.asStateFlow()

    val adBlockStats: StateFlow<AdBlockStats> = adBlock.stats
    val customRules: StateFlow<List<String>> = adBlock.customRules
    val bundledHosts: StateFlow<List<String>> = adBlock.sampleHosts
    val torrents: StateFlow<List<TorrentItem>> = torrentEngine.torrents
    val torrentServerPort: StateFlow<Int?> = torrentEngine.serverPort
    val torrentServerRunning: StateFlow<Boolean> = torrentEngine.serverRunning
    val plugins: StateFlow<List<PluginInfo>> = pluginLoader.plugins
    val allExtensionsEnabled: StateFlow<Boolean> = pluginLoader.allExtensionsEnabled
    val lastHookLog: StateFlow<String?> = pluginLoader.lastHookLog
    private val _extensionTestResult = MutableStateFlow<String?>(null)
    val extensionTestResult: StateFlow<String?> = _extensionTestResult.asStateFlow()
    val adBlockInterceptor get() = adBlock
    val downloads: StateFlow<List<DownloadItem>> = downloadManager.downloads
    val accounts: StateFlow<List<AuthAccount>> = googleAuth.accounts
    val authAccount: StateFlow<AuthAccount?> = googleAuth.account
    val isGoogleClientIdConfigured: Boolean get() = googleAuth.isClientIdConfigured

    val preferences: StateFlow<AppPreferences> = prefsStore.preferences.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        AppPreferences(),
    )

    val history: StateFlow<List<HistoryEntry>> = prefsStore.history.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList(),
    )

    val rssChannels: StateFlow<List<RssChannel>> = prefsStore.rssChannels.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        com.example.streamforge.net.RssFeedClient.starterChannels,
    )

    val customDownloadSites: StateFlow<List<CustomDownloadSite>> = prefsStore.customDownloadSites.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList(),
    )

    private val _rssFeedResult = MutableStateFlow<UiResult<List<RssVideoItem>>>(UiResult.Idle)
    val rssFeedResult: StateFlow<UiResult<List<RssVideoItem>>> = _rssFeedResult.asStateFlow()

    private val _selectedTab = MutableStateFlow(MainTab.VIDEO)
    val selectedTab: StateFlow<MainTab> = _selectedTab.asStateFlow()

    private val _selectedHubTab = MutableStateFlow(HubSubTab.HOME)
    val selectedHubTab: StateFlow<HubSubTab> = _selectedHubTab.asStateFlow()

    private val _pasteInput = MutableStateFlow("")
    val pasteInput: StateFlow<String> = _pasteInput.asStateFlow()

    private val _youtubeQuery = MutableStateFlow("")
    val youtubeQuery: StateFlow<String> = _youtubeQuery.asStateFlow()

    private val _youtubePlayerResult = MutableStateFlow<UiResult<VideoInfo>>(UiResult.Idle)
    val youtubePlayerResult: StateFlow<UiResult<VideoInfo>> = _youtubePlayerResult.asStateFlow()

    private val _youtubeSearchResult = MutableStateFlow<UiResult<List<VideoInfo>>>(UiResult.Idle)
    val youtubeSearchResult: StateFlow<UiResult<List<VideoInfo>>> = _youtubeSearchResult.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _adTestResult = MutableStateFlow<String?>(null)
    val adTestResult: StateFlow<String?> = _adTestResult.asStateFlow()

    private val _youtubeMode = MutableStateFlow(YouTubeMode.AD_FREE_WEB)
    val youtubeMode: StateFlow<YouTubeMode> = _youtubeMode.asStateFlow()

    private val _youtubeWebUrl = MutableStateFlow("https://m.youtube.com")
    val youtubeWebUrl: StateFlow<String> = _youtubeWebUrl.asStateFlow()

    private val _youtubeReloadToken = MutableStateFlow(0)
    val youtubeReloadToken: StateFlow<Int> = _youtubeReloadToken.asStateFlow()

    private val _musicWebUrl = MutableStateFlow("https://music.youtube.com")
    val musicWebUrl: StateFlow<String> = _musicWebUrl.asStateFlow()

    private val _musicReloadToken = MutableStateFlow(0)
    val musicReloadToken: StateFlow<Int> = _musicReloadToken.asStateFlow()

    private val _youtubeAdsBlocked = MutableStateFlow(0)
    val youtubeAdsBlocked: StateFlow<Int> = _youtubeAdsBlocked.asStateFlow()

    private val _showAccountSheet = MutableStateFlow(false)
    val showAccountSheet: StateFlow<Boolean> = _showAccountSheet.asStateFlow()

    private val _customDownloadState = MutableStateFlow<CustomDownloadSheetState?>(null)
    val customDownloadState: StateFlow<CustomDownloadSheetState?> = _customDownloadState.asStateFlow()

    private val _customSiteBrowserState = MutableStateFlow<CustomSiteBrowserState?>(null)
    val customSiteBrowserState: StateFlow<CustomSiteBrowserState?> = _customSiteBrowserState.asStateFlow()

    private val _videoCommandEvent = MutableStateFlow<WebCommandEvent?>(null)
    val videoCommandEvent: StateFlow<WebCommandEvent?> = _videoCommandEvent.asStateFlow()

    private val _musicCommandEvent = MutableStateFlow<WebCommandEvent?>(null)
    val musicCommandEvent: StateFlow<WebCommandEvent?> = _musicCommandEvent.asStateFlow()

    private val _sleepTimerMinutesLeft = MutableStateFlow<Int?>(null)
    val sleepTimerMinutesLeft: StateFlow<Int?> = _sleepTimerMinutesLeft.asStateFlow()

    private val _isPlayerLocked = MutableStateFlow(false)
    val isPlayerLocked: StateFlow<Boolean> = _isPlayerLocked.asStateFlow()

    private val _isMediaPlaying = MutableStateFlow(false)
    val isMediaPlaying: StateFlow<Boolean> = _isMediaPlaying.asStateFlow()

    private val _isWatchOrShortsPage = MutableStateFlow(false)
    val isWatchOrShortsPage: StateFlow<Boolean> = _isWatchOrShortsPage.asStateFlow()

    private val _isPlayingShort = MutableStateFlow(false)
    val isPlayingShort: StateFlow<Boolean> = _isPlayingShort.asStateFlow()

    private var sleepTimerJob: Job? = null
    private val autoQueuedVideoIds = mutableSetOf<String>()
    private val autoOversizedVideoIds = mutableSetOf<String>()
    private val autoUnavailableVideoIds = mutableSetOf<String>()
    private val autoResolveSemaphore = Semaphore(5)
    private var storageCapNotified = false
    @Volatile
    private var pendingManualSyncFeedback = false
    @Volatile
    private var forceManualDownloadScan = false

    val curatedStreams: List<CuratedSampleStream> = listOf(
        CuratedSampleStream(
            id = "bbb_direct",
            title = "Big Buck Bunny",
            creator = "Blender Open Movie",
            duration = "9:56",
            badge = "DIRECT MP4",
            url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
            description = "Public-domain animated short for testing ExoPlayer, PiP & ranged downloads.",
        ),
        CuratedSampleStream(
            id = "sintel_ws",
            title = "Sintel (WebSeed Torrent)",
            creator = "Blender Foundation",
            duration = "14:48",
            badge = "MAGNET + WS",
            url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
            isTorrentDemo = true,
            magnetOrSource = buildWebSeedMagnet(
                name = "Sintel (Open Movie)",
                hash = "08ada5a7a6183aae1e09d831df6748d566095a10",
                webSeedUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
            ),
            description = "Streams sequentially through local TorrentStreamServer (127.0.0.1:8888).",
        ),
        CuratedSampleStream(
            id = "tos_direct",
            title = "Tears of Steel",
            creator = "Blender VFX Lab",
            duration = "12:14",
            badge = "DIRECT MP4",
            url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",
            description = "Sci-fi open movie ideal for verifying high-bitrate seeking and speed controls.",
        ),
        CuratedSampleStream(
            id = "elephants_dream",
            title = "Elephants Dream",
            creator = "Orange Open Movie",
            duration = "10:53",
            badge = "MAGNET + WS",
            url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4",
            isTorrentDemo = true,
            magnetOrSource = buildWebSeedMagnet(
                name = "Elephants Dream",
                hash = "b415c913643e5ff49fe37d304bbb5e6e11ad5101",
                webSeedUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4",
            ),
            description = "Classic open cinema stream via BEP-19 WebSeed sequential prefetch.",
        ),
    )

    init {
        viewModelScope.launch {
            preferences.collect { prefs ->
                adBlock.setEnabled(prefs.adBlockEnabled)
                adBlock.setHtmlStripEnabled(prefs.htmlStripEnabled)
            }
        }
        com.example.streamforge.ui.screens.ActiveWebViewController.extensionCssProvider = {
            pluginLoader.onCustomCss()
        }
        if (apifyClient.hasToken()) {
            refreshApifyUsage(silent = true)
        }
        com.example.streamforge.live.LiveBroadcastService.onRecordingCompleted = { file, title ->
            downloadManager.registerCompletedLocalFile(file, title)
            _statusBanner.value = "Live recording saved to Downloaded Videos: $title"
        }
        downloadManager.onAutoDownloadSkipped = { sourceUrl ->
            val vid = SourceDetector.detect(sourceUrl).videoId
            if (vid != null) {
                autoUnavailableVideoIds.add(vid)
                autoQueuedVideoIds.remove(vid)
            }
            val prefs = preferences.value
            val now = System.currentTimeMillis()
            if (prefs.autoOfflineDownloadEnabled && !prefs.offlineModeEnabled && now - lastAutoRescanMs >= 2500L) {
                lastAutoRescanMs = now
                viewModelScope.launch {
                    kotlinx.coroutines.delay(500L)
                    val latest = preferences.value
                    if (latest.autoOfflineDownloadEnabled && !latest.offlineModeEnabled) {
                        com.example.streamforge.ui.screens.ActiveWebViewController.triggerRecommendedScan(
                            enabled = true,
                            allowVideos = latest.autoDownloadVideos,
                            allowShorts = latest.autoDownloadShorts,
                        )
                    }
                }
            }
        }
    }

    private var lastAutoRescanMs: Long = 0L

    fun selectTab(tab: MainTab) {
        _selectedTab.value = tab
    }

    fun selectHubSubTab(subTab: HubSubTab) {
        _selectedHubTab.value = subTab
    }

    fun selectYouTubeMode(mode: YouTubeMode) {
        _youtubeMode.value = mode
    }

    fun updateYouTubeWebUrl(url: String) {
        _youtubeWebUrl.value = url
    }

    fun updateMusicWebUrl(url: String) {
        _musicWebUrl.value = url
    }

    fun openVideoInNouTube(url: String) {
        _youtubeWebUrl.value = url
        _youtubeMode.value = YouTubeMode.AD_FREE_WEB
        _selectedTab.value = MainTab.VIDEO
        _youtubeReloadToken.value += 1
    }

    fun refreshRssFeeds() {
        val currentChannels = rssChannels.value
        if (currentChannels.isEmpty()) {
            _rssFeedResult.value = UiResult.Success(emptyList())
            return
        }
        viewModelScope.launch {
            _rssFeedResult.value = UiResult.Loading
            val merged = mutableListOf<RssVideoItem>()
            var lastError: String? = null
            for (ch in currentChannels.take(8)) {
                rssFeedClient.fetchChannelFeed(ch)
                    .onSuccess { items -> merged.addAll(items) }
                    .onFailure { err -> lastError = err.localizedMessage }
            }
            if (merged.isNotEmpty()) {
                _rssFeedResult.value = UiResult.Success(
                    merged.distinctBy { it.videoId }.sortedByDescending { it.publishedText },
                )
            } else if (lastError != null) {
                _rssFeedResult.value = UiResult.Error(lastError ?: "Could not load RSS feeds")
            } else {
                _rssFeedResult.value = UiResult.Success(emptyList())
            }
        }
    }

    fun addRssChannel(name: String, idOrUrl: String) {
        val ch = rssFeedClient.normalizeChannelToFeed(idOrUrl, name)
        if (ch == null) {
            _statusBanner.value = "Enter a valid YouTube Channel ID (UC…) or feeds/videos.xml URL"
            return
        }
        viewModelScope.launch {
            prefsStore.addRssChannel(ch)
            _statusBanner.value = "Following ${ch.name}"
            refreshRssFeeds()
        }
    }

    fun removeRssChannel(channelId: String) {
        viewModelScope.launch {
            prefsStore.removeRssChannel(channelId)
            _statusBanner.value = "Unfollowed channel"
        }
    }

    fun incrementYouTubeAdsBlocked() {
        _youtubeAdsBlocked.value = _youtubeAdsBlocked.value + 1
    }

    fun openAccountSheet() {
        _showAccountSheet.value = true
    }

    fun closeAccountSheet() {
        _showAccountSheet.value = false
    }

    fun saveBrowserCookies() {
        googleAuth.saveCurrentCookiesForActiveAccount()
    }

    fun updatePasteInput(value: String) {
        _pasteInput.value = value
    }

    fun updateYoutubeQuery(value: String) {
        _youtubeQuery.value = value
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun postBanner(msg: String) {
        _statusBanner.value = msg
    }

    fun handleIncomingSharedOrMagnet(raw: String, context: Context) {
        _pasteInput.value = raw
        submitSmartInput(raw, context)
    }

    fun submitSmartInput(rawInput: String, context: Context) {
        val cleaned = rawInput.trim()
        if (cleaned.isEmpty()) return
        val resolved = pluginLoader.onResolve(cleaned)
        val detected = SourceDetector.detect(resolved)

        when (detected.type) {
            SourceType.MAGNET -> {
                val item = torrentEngine.addMagnet(detected.normalizedValue)
                if (item != null) {
                    recordHistory(item.name, detected.normalizedValue, SourceType.MAGNET, "Magnet • ${item.infoHash.take(10)}")
                    _selectedTab.value = MainTab.FORGE
                    _selectedHubTab.value = HubSubTab.TORRENT
                    _statusBanner.value = "Added torrent: ${item.name}"
                }
            }
            SourceType.TORRENT_FILE -> {
                enqueueDownload(detected.normalizedValue, "torrent_file.torrent")
                _selectedTab.value = MainTab.FORGE
                _selectedHubTab.value = HubSubTab.DOWNLOADS
            }
            SourceType.YOUTUBE -> {
                val vid = detected.videoId ?: return
                _youtubeQuery.value = detected.normalizedValue
                _selectedTab.value = MainTab.VIDEO
                _youtubeMode.value = YouTubeMode.INNERTUBE
                loadYouTubeVideo(vid)
            }
            SourceType.PLUGIN_SCHEME -> {
                val target = pluginLoader.onDownload(detected.normalizedValue)
                if (target != null && SourceDetector.isSafeWebUrl(target)) {
                    launchPlayer(
                        context = context,
                        req = MediaLaunchRequest(
                            url = target,
                            title = "Plugin Stream",
                            subtitle = detected.normalizedValue,
                            sourceLabel = "Plugin",
                        ),
                    )
                    recordHistory("Plugin Stream", target, SourceType.PLUGIN_SCHEME, "Routed via plugin")
                } else {
                    _statusBanner.value = "No active plugin handles '${detected.normalizedValue}'. Install the sample plugin in Forge."
                    _selectedTab.value = MainTab.FORGE
                    _selectedHubTab.value = HubSubTab.PLUGINS
                }
            }
            SourceType.DIRECT_HTTP -> {
                launchPlayer(
                    context = context,
                    req = MediaLaunchRequest(
                        url = detected.normalizedValue,
                        title = Uri.parse(detected.normalizedValue).lastPathSegment ?: "Direct Stream",
                        subtitle = Uri.parse(detected.normalizedValue).host.orEmpty(),
                        sourceLabel = "Direct",
                    ),
                )
                recordHistory(
                    Uri.parse(detected.normalizedValue).lastPathSegment ?: "Direct Stream",
                    detected.normalizedValue,
                    SourceType.DIRECT_HTTP,
                    Uri.parse(detected.normalizedValue).host.orEmpty(),
                )
            }
            SourceType.UNKNOWN -> {
                _youtubeQuery.value = cleaned
                _selectedTab.value = MainTab.VIDEO
                _youtubeMode.value = YouTubeMode.INNERTUBE
                searchYouTube(cleaned)
            }
        }
    }

    fun playCuratedStream(stream: CuratedSampleStream, context: Context) {
        if (stream.isTorrentDemo && stream.magnetOrSource != null) {
            val item = torrentEngine.addMagnet(stream.magnetOrSource)
            recordHistory(stream.title, stream.magnetOrSource, SourceType.MAGNET, "WebSeed • ${stream.creator}")
            _selectedTab.value = MainTab.FORGE
            _selectedHubTab.value = HubSubTab.TORRENT
            if (item?.localStreamUrl != null) {
                launchPlayer(
                    context,
                    MediaLaunchRequest(
                        url = item.localStreamUrl,
                        title = stream.title,
                        subtitle = stream.creator,
                        sourceLabel = "Torrent WS",
                        isLocalTorrent = true,
                    ),
                )
            } else {
                _statusBanner.value = "Preparing sequential stream for ${stream.title}…"
            }
        } else {
            recordHistory(stream.title, stream.url, SourceType.DIRECT_HTTP, stream.creator)
            launchPlayer(
                context,
                MediaLaunchRequest(
                    url = stream.url,
                    title = stream.title,
                    subtitle = stream.creator,
                    sourceLabel = "Direct",
                ),
            )
        }
    }

    fun launchPlayer(context: Context, req: MediaLaunchRequest) {
        if (preferences.value.useExternalPlayer) {
            val openedExternal = ExternalPlayerLauncher.open(context, req)
            if (!openedExternal) {
                _statusBanner.value = "No external video player found — playing inside AloneTube"
            }
        } else {
            PlayerActivity.launch(context, req)
        }
    }

    fun loadYouTubeVideo(videoIdOrUrl: String) {
        val detected = SourceDetector.detect(videoIdOrUrl)
        val vid = detected.videoId ?: videoIdOrUrl.trim().takeIf { it.length == 11 }
        if (vid == null) {
            searchYouTube(videoIdOrUrl)
            return
        }
        viewModelScope.launch {
            _youtubePlayerResult.value = UiResult.Loading
            innerTube.player(vid)
                .onSuccess { info ->
                    _youtubePlayerResult.value = UiResult.Success(info)
                    recordHistory(info.title, info.watchUrl, SourceType.YOUTUBE, info.channelName, info.thumbnailUrl)
                }
                .onFailure { err ->
                    _youtubePlayerResult.value = UiResult.Error(err.localizedMessage ?: "Could not reach InnerTube")
                }
        }
    }

    fun searchYouTube(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        viewModelScope.launch {
            _youtubeSearchResult.value = UiResult.Loading
            innerTube.search(q)
                .onSuccess { results ->
                    _youtubeSearchResult.value = UiResult.Success(results)
                }
                .onFailure { err ->
                    _youtubeSearchResult.value = UiResult.Error(err.localizedMessage ?: "Search failed")
                }
        }
    }

    fun addMagnet(magnet: String) {
        val item = torrentEngine.addMagnet(magnet)
        if (item != null) {
            recordHistory(item.name, magnet, SourceType.MAGNET, "InfoHash ${item.infoHash.take(8)}")
            _statusBanner.value = "Queued torrent: ${item.name}"
        } else {
            _statusBanner.value = "Please enter a valid magnet:?xt= URI"
        }
    }

    fun importTorrentFile(uri: Uri) {
        viewModelScope.launch {
            torrentEngine.importTorrentFile(uri)
                .onSuccess { item ->
                    _statusBanner.value = "Imported .torrent: ${item.name}"
                }
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Failed to read .torrent"
                }
        }
    }

    fun pauseOrResumeTorrent(id: String) = torrentEngine.pauseOrResume(id)
    fun removeTorrent(id: String) = torrentEngine.removeTorrent(id)

    fun importSfPlugin(uri: Uri) {
        viewModelScope.launch {
            pluginLoader.importSfPlugin(uri)
                .onSuccess { p ->
                    if (p.customCss.isNotBlank()) {
                        _youtubeReloadToken.value += 1
                        _musicReloadToken.value += 1
                    }
                    _statusBanner.value = "Installed extension '${p.name}' v${p.version}"
                }
                .onFailure { err -> _statusBanner.value = err.localizedMessage ?: "Invalid extension file" }
        }
    }

    fun importExtensionFromUrl(rawUrl: String) {
        viewModelScope.launch {
            pluginLoader.importFromUrl(rawUrl)
                .onSuccess { p ->
                    if (p.customCss.isNotBlank()) {
                        _youtubeReloadToken.value += 1
                        _musicReloadToken.value += 1
                    }
                    _statusBanner.value = "Installed extension '${p.name}' v${p.version}"
                }
                .onFailure { err -> _statusBanner.value = err.localizedMessage ?: "Failed to install extension link" }
        }
    }

    fun installSamplePlugin() {
        pluginLoader.installSamplePlugin()
        _statusBanner.value = "Installed CleanStream Shield sample extension"
    }

    fun setAllExtensionsEnabled(enabled: Boolean) {
        pluginLoader.setAllExtensionsEnabled(enabled)
        _youtubeReloadToken.value += 1
        _musicReloadToken.value += 1
        _statusBanner.value = if (enabled) "Extensions active" else "All extensions paused (AdBlock still ON)"
    }

    fun togglePluginHook(id: String, hook: String, enabled: Boolean) {
        pluginLoader.togglePluginHook(id, hook, enabled)
        if (hook.equals("style", ignoreCase = true)) {
            _youtubeReloadToken.value += 1
            _musicReloadToken.value += 1
        }
    }

    fun updatePluginDetails(id: String, name: String, description: String, customCss: String) {
        val oldCss = pluginLoader.plugins.value.firstOrNull { it.id == id }?.customCss.orEmpty()
        pluginLoader.updatePluginDetails(id, name, description, customCss)
        if (oldCss != customCss.trim()) {
            _youtubeReloadToken.value += 1
            _musicReloadToken.value += 1
        }
        _statusBanner.value = "Saved extension changes"
    }

    fun addPluginFilterRule(id: String, rule: String) {
        pluginLoader.addPluginFilterRule(id, rule)
            .onSuccess { _statusBanner.value = "Added extension filter rule" }
            .onFailure { _statusBanner.value = it.localizedMessage ?: "Invalid filter rule" }
    }

    fun removePluginFilterRule(id: String, rule: String) {
        pluginLoader.removePluginFilterRule(id, rule)
    }

    fun addPluginRewriteRule(id: String, matchPattern: String, replaceWith: String, label: String) {
        pluginLoader.addPluginRewriteRule(id, matchPattern, replaceWith, label)
            .onSuccess { _statusBanner.value = "Added URL rewrite route" }
            .onFailure { _statusBanner.value = it.localizedMessage ?: "Invalid rewrite rule" }
    }

    fun removePluginRewriteRule(id: String, rewrite: PluginRuleRewrite) {
        pluginLoader.removePluginRewriteRule(id, rewrite)
    }

    fun updatePluginFromSource(id: String) {
        viewModelScope.launch {
            pluginLoader.updatePluginFromSource(id)
                .onSuccess { p ->
                    if (p.customCss.isNotBlank()) {
                        _youtubeReloadToken.value += 1
                        _musicReloadToken.value += 1
                    }
                    _statusBanner.value = "Updated '${p.name}' v${p.version}"
                }
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to update extension" }
        }
    }

    fun cleanBrokenExtensions() {
        val count = pluginLoader.removeBrokenOrEmptyPlugins()
        _statusBanner.value = if (count > 0) {
            "Cleaned $count broken/empty extension(s)"
        } else {
            "All installed extensions are clean"
        }
    }

    fun clearAllExtensions() {
        val hadCss = pluginLoader.plugins.value.any { it.customCss.isNotBlank() }
        pluginLoader.clearAllPlugins()
        if (hadCss) {
            _youtubeReloadToken.value += 1
            _musicReloadToken.value += 1
        }
        _statusBanner.value = "Cleared all extensions"
    }

    fun syncExtensionsNow() {
        pluginLoader.syncNow()
        _youtubeReloadToken.value += 1
        _musicReloadToken.value += 1
        _statusBanner.value = "Synced extensions & refreshed rules"
    }

    fun testExtensionUrl(rawUrl: String) {
        _extensionTestResult.value = pluginLoader.testUrlAgainstExtensions(rawUrl)
    }

    fun togglePlugin(id: String, enabled: Boolean) {
        val hasCss = pluginLoader.plugins.value.firstOrNull { it.id == id }?.customCss?.isNotBlank() == true
        pluginLoader.togglePlugin(id, enabled)
        if (hasCss) {
            _youtubeReloadToken.value += 1
            _musicReloadToken.value += 1
        }
    }

    fun removePlugin(id: String) {
        val hasCss = pluginLoader.plugins.value.firstOrNull { it.id == id }?.customCss?.isNotBlank() == true
        pluginLoader.removePlugin(id)
        if (hasCss) {
            _youtubeReloadToken.value += 1
            _musicReloadToken.value += 1
        }
    }

    fun enqueueDownload(
        url: String,
        title: String? = null,
        safTreeUri: Uri? = null,
        isShort: Boolean = false,
        sourceUrl: String = "",
        qualityLabel: String = "",
        userAgent: String? = null,
        audioUrl: String? = null,
        audioUserAgent: String? = null,
        fallbackMuxedUrl: String? = null,
        thumbnailUrl: String = "",
        channelName: String = "",
        durationSeconds: Long = 0L,
        durationText: String = "",
        refererHeader: String? = null,
        cookieHeader: String? = null,
    ) {
        val prefs = preferences.value
        val effectiveSaf = safTreeUri ?: if (prefs.autoDownloadStorageMode == com.example.streamforge.model.StorageMode.CUSTOM) {
            prefs.customDownloadFolderUri?.let { Uri.parse(it) }
        } else null
        if (apifyClient.isEnabled() && SourceDetector.detect(url).videoId != null) {
            downloadWithApify(
                rawUrl = url,
                isShort = isShort || url.contains("/shorts/", ignoreCase = true),
                isAudioOnly = prefs.autoDownloadQuality.audioOnly,
                safTreeUri = effectiveSaf,
            )
            return
        }
        val trimmedUrl = url.trim()
        if (InnerTube.isPlaylistOrChannelUrl(trimmedUrl) && title == null) {
            resolveBatchInput(trimmedUrl)
            return
        }
        val detectedUrl = SourceDetector.detect(trimmedUrl)
        // Never hand a raw YouTube watch/shorts HTML page to OkHttp as if it were an .mp4 file
        if (detectedUrl.type == SourceType.YOUTUBE && !trimmedUrl.contains("googlevideo.com/", ignoreCase = true)) {
            if (clipFetchClient.isEnabled()) {
                val clipUrl = detectedUrl.videoId?.let { "https://youtu.be/$it" } ?: trimmedUrl
                val fmt = if (preferences.value.autoDownloadQuality.audioOnly) "m4a" else clipFetchClient.getFormat()
                viewModelScope.launch {
                    _clipFetchState.value = _clipFetchState.value.copy(isSending = true, lastError = null, statusMessage = null)
                    val res = clipFetchClient.downloadYouTube(clipUrl, formatOverride = fmt, qualityOverride = clipFetchClient.getQuality())
                    res.onSuccess { out ->
                        _clipFetchState.value = _clipFetchState.value.copy(
                            isSending = false,
                            isConnected = true,
                            statusMessage = out.message,
                            lastError = null,
                        )
                        _statusBanner.value = out.message
                        refreshClipFetchFiles(silent = true)
                    }.onFailure { err ->
                        _clipFetchState.value = _clipFetchState.value.copy(
                            isSending = false,
                            isConnected = false,
                            lastError = err.localizedMessage ?: "ClipFetch unreachable",
                        )
                        val fallbackSite = customDownloadSites.value.firstOrNull { it.useForManual }
                            ?: customDownloadSites.value.firstOrNull()
                        if (fallbackSite != null) {
                            openCustomDownloadSite(fallbackSite, trimmedUrl)
                            _statusBanner.value = "ClipFetch offline — opened ${fallbackSite.name} with Shields"
                        } else {
                            _statusBanner.value = "ClipFetch offline (${clipFetchClient.getBaseUrl()}) — start ClipFetch or add a custom site"
                        }
                    }
                }
                return
            }
            val fallbackSite = customDownloadSites.value.firstOrNull { it.useForManual }
                ?: customDownloadSites.value.firstOrNull()
            if (fallbackSite != null) {
                openCustomDownloadSite(fallbackSite, trimmedUrl)
                _statusBanner.value = "YouTube required verification — opened ${fallbackSite.name} with Shields"
            } else {
                _statusBanner.value = "YouTube blocked direct download — enable ClipFetch, add a custom site, or set Apify API"
            }
            return
        }
        val isGeneralWebpage = detectedUrl.type == SourceType.DIRECT_HTTP &&
            !UniversalMediaExtractor.isDirectMediaUrl(trimmedUrl) &&
            !UniversalMediaExtractor.isHlsOrDashUrl(trimmedUrl) &&
            !trimmedUrl.contains("googlevideo.com/", ignoreCase = true) &&
            userAgent == null &&
            audioUrl == null &&
            title == null
        if (isGeneralWebpage) {
            scanAndDownloadAnyUrl(trimmedUrl)
            return
        }
        val item = downloadManager.enqueue(
            rawUrl = url,
            title = title,
            safTreeUri = effectiveSaf,
            isShort = isShort,
            isAutoSaved = false,
            qualityLabel = qualityLabel,
            sourceUrl = sourceUrl.ifBlank { url },
            userAgent = userAgent,
            audioUrl = audioUrl,
            audioUserAgent = audioUserAgent,
            fallbackMuxedUrl = fallbackMuxedUrl,
            thumbnailUrl = thumbnailUrl,
            channelName = channelName,
            durationSeconds = durationSeconds,
            durationText = durationText,
            refererHeader = refererHeader,
            cookieHeader = cookieHeader,
        )
        _statusBanner.value = if (item != null) {
            "Download queued: ${item.title}"
        } else {
            "Enter a valid http(s)://, magnet:, or plugin:// link"
        }
    }

    fun saveApifyConfig(rawToken: String, rawTaskId: String, enabled: Boolean, autoFallback: Boolean) {
        val result = apifyClient.saveConfig(rawToken, rawTaskId, enabled, autoFallback)
        result.onSuccess {
            _apifyState.value = _apifyState.value.copy(
                hasToken = apifyClient.hasToken(),
                maskedToken = apifyClient.getMaskedToken(),
                taskId = apifyClient.getTaskId(),
                enabled = apifyClient.isEnabled(),
                autoFallback = apifyClient.isAutoFallbackEnabled(),
                isBusy = true,
                statusMessage = "Verifying token & fetching usage…",
                errorMessage = null,
            )
            refreshApifyUsage(silent = false)
        }.onFailure { err ->
            _apifyState.value = _apifyState.value.copy(
                isBusy = false,
                errorMessage = err.localizedMessage ?: "Invalid Apify configuration",
            )
        }
    }

    fun toggleApifyEnabled(enabled: Boolean) {
        apifyClient.setEnabled(enabled)
        _apifyState.value = _apifyState.value.copy(
            enabled = apifyClient.isEnabled(),
            autoFallback = apifyClient.isAutoFallbackEnabled(),
        )
        _statusBanner.value = if (enabled) "Apify API enabled for video & Short links" else "Apify API paused"
    }

    fun toggleApifyAutoFallback(enabled: Boolean) {
        apifyClient.setAutoFallback(enabled)
        _apifyState.value = _apifyState.value.copy(
            autoFallback = apifyClient.isAutoFallbackEnabled(),
        )
        _statusBanner.value = if (enabled) {
            "Auto-download will use Apify fallback when direct streams fail"
        } else {
            "Auto-download Apify fallback turned off"
        }
    }

    fun refreshApifyUsage(silent: Boolean = false) {
        if (!apifyClient.hasToken()) {
            _apifyState.value = _apifyState.value.copy(
                hasToken = false,
                maskedToken = "",
                enabled = false,
                autoFallback = false,
                usage = null,
                isBusy = false,
                errorMessage = if (silent) null else "Enter your Apify API token first",
            )
            return
        }
        viewModelScope.launch {
            if (!silent) {
                _apifyState.value = _apifyState.value.copy(
                    isBusy = true,
                    statusMessage = "Checking Apify account & usage…",
                    errorMessage = null,
                )
            }
            apifyClient.fetchAccountAndUsage()
                .onSuccess { info ->
                    _apifyState.value = _apifyState.value.copy(
                        hasToken = true,
                        maskedToken = apifyClient.getMaskedToken(),
                        taskId = apifyClient.getTaskId(),
                        enabled = apifyClient.isEnabled(),
                        autoFallback = apifyClient.isAutoFallbackEnabled(),
                        usage = info,
                        isBusy = false,
                        statusMessage = if (silent) null else "Connected as @${info.username}",
                        errorMessage = null,
                    )
                    if (!silent) _statusBanner.value = "Apify connected as @${info.username}"
                }
                .onFailure { err ->
                    _apifyState.value = _apifyState.value.copy(
                        isBusy = false,
                        statusMessage = null,
                        errorMessage = err.localizedMessage ?: "Failed to check Apify usage",
                    )
                    if (!silent) _statusBanner.value = err.localizedMessage ?: "Apify check failed"
                }
        }
    }

    fun clearApifyToken() {
        apifyClient.clearToken()
        _apifyState.value = ApifyUiState(
            hasToken = false,
            maskedToken = "",
            taskId = apifyClient.getTaskId(),
            enabled = false,
            autoFallback = false,
            usage = null,
            statusMessage = "Apify token removed",
            errorMessage = null,
        )
        _statusBanner.value = "Apify token removed from device"
    }

    fun downloadWithApify(
        rawUrl: String,
        isShort: Boolean = false,
        isAudioOnly: Boolean = false,
        safTreeUri: Uri? = null,
    ) {
        if (!apifyClient.hasToken()) {
            _statusBanner.value = "Add your Apify API token first in Downloads"
            return
        }
        viewModelScope.launch {
            _apifyState.value = _apifyState.value.copy(
                isBusy = true,
                statusMessage = "Running Apify task for ${if (isShort) "Short" else "video"}…",
                errorMessage = null,
            )
            _statusBanner.value = "Running Apify task — this may take up to 2 minutes"
            apifyRunSemaphore.withPermit {
                apifyClient.resolveVideoViaTask(rawUrl, preferAudioOnly = isAudioOnly)
                    .onSuccess { media ->
                        val vid = SourceDetector.detect(rawUrl).videoId ?: UUID.randomUUID().toString().take(8)
                        val prefix = if (isShort) "Short" else "Video"
                        val stem = media.title.replace(Regex("[^A-Za-z0-9._ -]"), "_").trim().take(56).ifEmpty { vid }
                        val ext = if (media.isAudioOnly) "m4a" else "mp4"
                        val item = downloadManager.enqueue(
                            rawUrl = media.mediaUrl,
                            title = "${prefix}_${stem}_${vid}.$ext",
                            safTreeUri = safTreeUri,
                            isShort = isShort,
                            isAutoSaved = false,
                            qualityLabel = media.qualityLabel.ifBlank { if (media.isAudioOnly) "Audio" else "Apify" },
                            sourceUrl = rawUrl,
                            thumbnailUrl = media.thumbnailUrl,
                            durationSeconds = media.durationSeconds,
                        )
                        _apifyState.value = _apifyState.value.copy(
                            isBusy = false,
                            statusMessage = if (item != null) "Queued via Apify: ${item.title}" else null,
                            errorMessage = if (item == null) "Returned URL could not be queued" else null,
                        )
                        _statusBanner.value = if (item != null) {
                            "Queued via Apify: ${item.title}"
                        } else {
                            "Apify returned an invalid download link"
                        }
                        refreshApifyUsage(silent = true)
                    }
                    .onFailure { err ->
                        val msg = err.localizedMessage ?: "Apify download failed"
                        _apifyState.value = _apifyState.value.copy(
                            isBusy = false,
                            statusMessage = null,
                            errorMessage = msg,
                        )
                        _statusBanner.value = msg
                    }
            }
        }
    }

    fun enqueueBulkDownloads(rawText: String) {
        val prefs = preferences.value
        val effectiveSaf = if (prefs.autoDownloadStorageMode == com.example.streamforge.model.StorageMode.CUSTOM) {
            prefs.customDownloadFolderUri?.let { Uri.parse(it) }
        } else null
        val isSmartCapActive = prefs.autoDownloadStorageMode == com.example.streamforge.model.StorageMode.SMART &&
            prefs.smartStorageLimitMb > 0
        if (isSmartCapActive) {
            val limitBytes = prefs.smartStorageLimitMb.toLong() * 1024L * 1024L
            val remaining = downloadManager.estimateRemainingBytes(limitBytes)
            if (remaining < 1024L * 1024L) {
                _statusBanner.value = "Storage limit reached (${prefs.smartStorageLimitMb} MB) — free space or raise limit"
                return
            }
        }

        val tokens = rawText
            .lineSequence()
            .flatMap { line -> line.trim().split(Regex("\\s+")).asSequence() }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()

        if (tokens.isEmpty()) {
            _statusBanner.value = "Paste one or more allowed http(s)://, magnet:, or plugin:// links"
            return
        }

        val seen = LinkedHashSet<String>()
        var duplicates = 0
        var invalid = 0
        var queued = 0

        var scannedPages = 0
        for (candidate in tokens) {
            val key = candidate.lowercase()
            if (!seen.add(key)) {
                duplicates += 1
                continue
            }
            val detected = SourceDetector.detect(candidate)
            val isGeneralPage = detected.type == SourceType.YOUTUBE || (
                detected.type == SourceType.DIRECT_HTTP &&
                    !UniversalMediaExtractor.isDirectMediaUrl(candidate) &&
                    !UniversalMediaExtractor.isHlsOrDashUrl(candidate) &&
                    !candidate.contains("googlevideo.com/", ignoreCase = true)
                )
            if (isGeneralPage) {
                scannedPages += 1
                scanAndDownloadAnyUrl(candidate)
                continue
            }
            val item = downloadManager.enqueue(
                rawUrl = candidate,
                safTreeUri = effectiveSaf,
                isShort = candidate.contains("/shorts/", ignoreCase = true),
                isAutoSaved = false,
                sourceUrl = candidate,
            )
            if (item != null) {
                queued += 1
            } else {
                invalid += 1
            }
        }

        val extras = buildList {
            if (duplicates > 0) add("$duplicates duplicate")
            if (invalid > 0) add("$invalid invalid")
        }
        _statusBanner.value = when {
            queued == 0 && scannedPages > 0 -> "Scanning $scannedPages link${if (scannedPages == 1) "" else "s"} for videos…"
            queued == 0 -> "No valid http(s)://, magnet:, or plugin:// links found"
            scannedPages > 0 -> "Queued $queued direct download${if (queued == 1) "" else "s"} & scanning $scannedPages page${if (scannedPages == 1) "" else "s"}"
            extras.isEmpty() -> "Queued $queued download${if (queued == 1) "" else "s"}"
            else -> "Queued $queued download${if (queued == 1) "" else "s"} (${extras.joinToString(", ")} skipped)"
        }
    }

    // region Proxy Server Locations
    fun saveProxyServer(
        existingId: String?,
        label: String,
        location: String,
        protocol: ProxyProtocol,
        host: String,
        port: String,
        username: String,
        password: String?,
    ) {
        proxyManager.addOrUpdateProfile(
            existingId = existingId,
            rawLabel = label,
            rawLocation = location,
            protocol = protocol,
            rawHost = host,
            rawPort = port,
            rawUsername = username,
            rawPassword = password,
            activateImmediately = true,
        ).onSuccess { profile ->
            _proxyState.value = _proxyState.value.copy(
                profiles = proxyManager.getProfiles(),
                activeProfileId = proxyManager.getActiveProfileId(),
                lastTestResult = null,
                statusMessage = "Active server: ${profile.location} • ${profile.label}",
                errorMessage = null,
            )
            _statusBanner.value = "Proxy active: ${profile.location} (${profile.protocol.label})"
            testProxyConnection(profile.id)
        }.onFailure { err ->
            val msg = err.localizedMessage ?: "Invalid proxy server settings"
            _proxyState.value = _proxyState.value.copy(errorMessage = msg, statusMessage = null)
            _statusBanner.value = msg
        }
    }

    fun selectProxyServer(profileId: String?) {
        if (!proxyManager.selectActiveProfile(profileId)) return
        val active = proxyManager.getActiveProfile()
        _proxyState.value = _proxyState.value.copy(
            profiles = proxyManager.getProfiles(),
            activeProfileId = proxyManager.getActiveProfileId(),
            lastTestResult = null,
            errorMessage = null,
            statusMessage = if (active != null) {
                "Switched to ${active.location} • ${active.label}"
            } else {
                "Switched to direct connection"
            },
        )
        _statusBanner.value = if (active != null) {
            "Proxy switched to ${active.location} (${active.label})"
        } else {
            "Proxy turned off — using direct connection"
        }
    }

    fun deleteProxyServer(profileId: String) {
        proxyManager.deleteProfile(profileId)
        _proxyState.value = _proxyState.value.copy(
            profiles = proxyManager.getProfiles(),
            activeProfileId = proxyManager.getActiveProfileId(),
            lastTestResult = null,
            errorMessage = null,
            statusMessage = "Proxy server removed",
        )
        _statusBanner.value = "Proxy server removed"
    }

    fun testProxyConnection(profileId: String? = proxyManager.getActiveProfileId()) {
        viewModelScope.launch {
            _proxyState.value = _proxyState.value.copy(
                isTesting = true,
                errorMessage = null,
                statusMessage = "Testing route…",
            )
            val result = proxyManager.testConnection(profileId)
            _proxyState.value = _proxyState.value.copy(
                isTesting = false,
                lastTestResult = result,
                statusMessage = if (result.ok) "Connected via ${result.locationText}" else null,
                errorMessage = if (!result.ok) result.error else null,
            )
            _statusBanner.value = if (result.ok) {
                "Route OK • ${result.locationText} • IP ${result.exitIp} (${result.latencyMs} ms)"
            } else {
                "Proxy test failed: ${result.error}"
            }
        }
    }
    // endregion

    // region Universal Website Video Extractor
    fun scanAndDownloadAnyUrl(rawUrl: String) {
        val cleaned = rawUrl.trim()
        if (cleaned.isEmpty()) return
        val prefs = preferences.value
        val effectiveSaf = if (prefs.autoDownloadStorageMode == com.example.streamforge.model.StorageMode.CUSTOM) {
            prefs.customDownloadFolderUri?.let { Uri.parse(it) }
        } else null
        val detected = SourceDetector.detect(cleaned)
        when (detected.type) {
            SourceType.MAGNET, SourceType.PLUGIN_SCHEME, SourceType.TORRENT_FILE -> {
                val item = downloadManager.enqueue(rawUrl = cleaned, safTreeUri = effectiveSaf, sourceUrl = cleaned)
                _statusBanner.value = if (item != null) "Download queued: ${item.title}" else "Could not queue link"
                return
            }
            SourceType.YOUTUBE -> {
                if (apifyClient.isEnabled() && apifyClient.hasToken()) {
                    downloadWithApify(
                        rawUrl = cleaned,
                        isShort = cleaned.contains("/shorts/", ignoreCase = true),
                        isAudioOnly = prefs.autoDownloadQuality.audioOnly,
                        safTreeUri = effectiveSaf,
                    )
                } else {
                    autoDownloadSingle(rawUrl = cleaned, announce = true, ignorePrefGate = true)
                }
                return
            }
            SourceType.UNKNOWN -> {
                _statusBanner.value = "Enter a valid http(s)://, magnet:, or plugin:// link"
                return
            }
            SourceType.DIRECT_HTTP -> {
                if (UniversalMediaExtractor.isDirectMediaUrl(cleaned)) {
                    val item = downloadManager.enqueue(rawUrl = cleaned, safTreeUri = effectiveSaf, sourceUrl = cleaned)
                    _statusBanner.value = if (item != null) "Download queued: ${item.title}" else "Could not queue link"
                    return
                }
            }
        }

        viewModelScope.launch {
            _isScanningSite.value = true
            _statusBanner.value = "Scanning website for videos & audio…"
            universalExtractor.extractFromUrl(cleaned)
                .onSuccess { items ->
                    _isScanningSite.value = false
                    if (items.isEmpty()) {
                        if (apifyClient.isEnabled() && apifyClient.hasToken()) {
                            _statusBanner.value = "No direct media found — trying Apify API…"
                            downloadWithApify(cleaned, isShort = false, isAudioOnly = prefs.autoDownloadQuality.audioOnly, safTreeUri = effectiveSaf)
                        } else {
                            _discoveredSiteMedia.value = emptyList()
                            _statusBanner.value = "No direct video/audio found on that page. Try switching proxy location or adding Apify API."
                        }
                        return@onSuccess
                    }
                    _discoveredSiteMedia.value = items
                    val progressive = items.filterNot { it.isHls }
                    var queued = 0
                    progressive.forEach { media ->
                        val enq = downloadManager.enqueue(
                            rawUrl = media.url,
                            title = media.title,
                            safTreeUri = effectiveSaf,
                            isShort = false,
                            isAutoSaved = false,
                            qualityLabel = media.formatLabel,
                            sourceUrl = cleaned,
                        )
                        if (enq != null) queued += 1
                    }
                    val hlsCount = items.count { it.isHls }
                    _statusBanner.value = when {
                        queued > 0 && hlsCount > 0 ->
                            "Started $queued download${if (queued == 1) "" else "s"} + found $hlsCount stream${if (hlsCount == 1) "" else "s"} ready to play"
                        queued > 0 ->
                            "Found ${items.size} media link${if (items.size == 1) "" else "s"} — started $queued download${if (queued == 1) "" else "s"}"
                        hlsCount > 0 ->
                            "Found $hlsCount HLS/DASH stream${if (hlsCount == 1) "" else "s"} — tap Play below"
                        else -> "Found ${items.size} media link${if (items.size == 1) "" else "s"}"
                    }
                }
                .onFailure { err ->
                    _isScanningSite.value = false
                    _statusBanner.value = err.localizedMessage ?: "Failed to scan website"
                }
        }
    }

    fun downloadDiscoveredMedia(media: DiscoveredMediaLink) {
        if (media.isHls) {
            _statusBanner.value = "HLS/DASH streams are ready to play directly — tap Play"
            return
        }
        val prefs = preferences.value
        val effectiveSaf = if (prefs.autoDownloadStorageMode == com.example.streamforge.model.StorageMode.CUSTOM) {
            prefs.customDownloadFolderUri?.let { Uri.parse(it) }
        } else null
        val item = downloadManager.enqueue(
            rawUrl = media.url,
            title = media.title,
            safTreeUri = effectiveSaf,
            isShort = false,
            isAutoSaved = false,
            qualityLabel = media.formatLabel,
            sourceUrl = media.url,
        )
        _statusBanner.value = if (item != null) "Download queued: ${item.title}" else "Could not queue media"
    }

    fun downloadAllDiscoveredProgressive() {
        val progressive = _discoveredSiteMedia.value.filterNot { it.isHls }
        if (progressive.isEmpty()) {
            _statusBanner.value = "No downloadable direct files in list — tap Play on HLS/DASH streams"
            return
        }
        val prefs = preferences.value
        val effectiveSaf = if (prefs.autoDownloadStorageMode == com.example.streamforge.model.StorageMode.CUSTOM) {
            prefs.customDownloadFolderUri?.let { Uri.parse(it) }
        } else null
        var queued = 0
        progressive.forEach { media ->
            val enq = downloadManager.enqueue(
                rawUrl = media.url,
                title = media.title,
                safTreeUri = effectiveSaf,
                isShort = false,
                isAutoSaved = false,
                qualityLabel = media.formatLabel,
                sourceUrl = media.url,
            )
            if (enq != null) queued += 1
        }
        _statusBanner.value = "Queued $queued download${if (queued == 1) "" else "s"} from discovered site media"
    }

    fun clearDiscoveredMedia() {
        _discoveredSiteMedia.value = emptyList()
    }
    // endregion

    // region Playlist / Channel / Batch Downloader (YoutubeDownloader-style)
    fun setFileNameTemplate(template: String) {
        viewModelScope.launch {
            prefsStore.setFileNameTemplate(template)
        }
    }

    fun setAutoDownloadSubtitles(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setAutoDownloadSubtitles(enabled)
        }
    }

    fun resolveBatchInput(rawInput: String) {
        val cleaned = rawInput.trim()
        if (cleaned.isEmpty()) return
        viewModelScope.launch {
            _batchQueryState.value = BatchQueryUiState(isLoading = true)
            innerTube.resolveBatchInput(cleaned)
                .onSuccess { result ->
                    if (result.items.isEmpty()) {
                        _batchQueryState.value = BatchQueryUiState(
                            isLoading = false,
                            errorMessage = "No videos found for that link or search query",
                        )
                        _statusBanner.value = "No videos found — try a different URL or query"
                    } else {
                        _batchQueryState.value = BatchQueryUiState(
                            isLoading = false,
                            sourceTitle = result.sourceTitle,
                            sourceKind = result.sourceKind,
                            items = result.items,
                            showDialog = true,
                        )
                        _statusBanner.value = "Found ${result.items.size} video${if (result.items.size == 1) "" else "s"} — select items to download"
                    }
                }
                .onFailure { err ->
                    val msg = err.localizedMessage ?: "Failed to resolve playlist, channel, or query"
                    _batchQueryState.value = BatchQueryUiState(isLoading = false, errorMessage = msg)
                    _statusBanner.value = msg
                }
        }
    }

    fun dismissBatchDialog() {
        _batchQueryState.value = _batchQueryState.value.copy(showDialog = false)
    }

    fun downloadBatchSelection(
        videos: List<VideoInfo>,
        quality: DownloadQuality,
        saveCaptions: Boolean,
    ) {
        if (videos.isEmpty()) return
        _batchQueryState.value = _batchQueryState.value.copy(showDialog = false)
        val prefs = preferences.value
        val template = prefs.fileNameTemplate
        val total = videos.size
        val effectiveSaf = if (prefs.autoDownloadStorageMode == com.example.streamforge.model.StorageMode.CUSTOM) {
            prefs.customDownloadFolderUri?.let { Uri.parse(it) }
        } else null

        _statusBanner.value = "Starting batch download for $total video${if (total == 1) "" else "s"}…"
        val queuedCount = java.util.concurrent.atomic.AtomicInteger(0)
        val captionsSaved = java.util.concurrent.atomic.AtomicInteger(0)
        val doneCount = java.util.concurrent.atomic.AtomicInteger(0)
        val failedCount = java.util.concurrent.atomic.AtomicInteger(0)

        videos.forEachIndexed { idx, summary ->
            val position = idx + 1
            viewModelScope.launch {
                autoResolveSemaphore.withPermit {
                    val info = innerTube.player(summary.videoId, includeSponsors = false).getOrNull()
                    if (info != null) {
                        val isAudioOnly = quality.audioOnly
                        val cap = quality.maxHeight
                        val chosen: VideoFormat?
                        val companionAudio: VideoFormat?
                        val muxedFallback = pickBestMuxedFallback(info)
                        if (isAudioOnly) {
                            chosen = info.formats
                                .filter { it.hasAudio && !it.hasVideo }
                                .maxByOrNull { it.bitrate }
                                ?: info.formats.filter { it.hasAudio }.maxByOrNull { it.bitrate }
                            companionAudio = null
                        } else {
                            val bestMuxed = info.formats
                                .filter { it.hasVideo && it.hasAudio }
                                .sortedWith(
                                    compareByDescending<VideoFormat> { parseFormatHeight(it.qualityLabel) <= cap || cap == 0 }
                                        .thenByDescending { parseFormatHeight(it.qualityLabel) }
                                        .thenByDescending { it.bitrate },
                                )
                                .firstOrNull()
                            val bestAdaptive = info.formats
                                .filter { it.hasVideo && !it.hasAudio }
                                .sortedWith(
                                    compareByDescending<VideoFormat> { parseFormatHeight(it.qualityLabel) <= cap || cap == 0 }
                                        .thenByDescending { parseFormatHeight(it.qualityLabel) }
                                        .thenByDescending { it.bitrate },
                                )
                                .firstNotNullOfOrNull { v ->
                                    val a = pickCompanionAudio(info, v) ?: return@firstNotNullOfOrNull null
                                    v to a
                                }
                            val adaptiveH = bestAdaptive?.first?.let { parseFormatHeight(it.qualityLabel) } ?: 0
                            val muxedH = bestMuxed?.let { parseFormatHeight(it.qualityLabel) } ?: 0
                            if (bestAdaptive != null && (bestMuxed == null || adaptiveH > muxedH)) {
                                chosen = bestAdaptive.first
                                companionAudio = bestAdaptive.second
                            } else {
                                chosen = bestMuxed
                                companionAudio = null
                            }
                        }

                        if (chosen != null) {
                            val ext = when {
                                isAudioOnly || (chosen.hasAudio && !chosen.hasVideo) ->
                                    if (chosen.mimeType.contains("webm", true)) "webm" else "m4a"
                                chosen.mimeType.contains("webm", true) -> "webm"
                                else -> "mp4"
                            }
                            val fileName = FileNameTemplate.format(
                                template = template,
                                title = info.title,
                                author = info.channelName,
                                videoId = info.videoId,
                                index = position,
                                totalCount = total,
                                quality = if (isAudioOnly) "Audio" else chosen.qualityLabel,
                                extension = ext,
                            )
                            val enqueued = downloadManager.enqueue(
                                rawUrl = chosen.url,
                                title = fileName,
                                safTreeUri = effectiveSaf,
                                isShort = info.watchUrl.contains("/shorts/", ignoreCase = true),
                                isAutoSaved = false,
                                qualityLabel = if (isAudioOnly) "Audio" else chosen.qualityLabel,
                                sourceUrl = info.watchUrl,
                                userAgent = chosen.clientUserAgent,
                                audioUrl = companionAudio?.url,
                                audioUserAgent = companionAudio?.clientUserAgent,
                                fallbackMuxedUrl = muxedFallback?.url,
                                thumbnailUrl = info.thumbnailUrl,
                                channelName = info.channelName,
                                durationSeconds = info.durationSeconds,
                                durationText = info.durationText,
                            )
                            if (enqueued != null) queuedCount.incrementAndGet() else failedCount.incrementAndGet()

                            if (saveCaptions && info.captions.isNotEmpty()) {
                                if (saveCaptionsIfEnabled(info, position, total, template)) {
                                    captionsSaved.incrementAndGet()
                                }
                            }
                        } else if (apifyClient.isAutoFallbackEnabled() && apifyClient.hasToken()) {
                            downloadWithApify(
                                rawUrl = summary.watchUrl,
                                isShort = summary.watchUrl.contains("/shorts/", true),
                                isAudioOnly = isAudioOnly,
                                safTreeUri = effectiveSaf,
                            )
                            queuedCount.incrementAndGet()
                        } else {
                            failedCount.incrementAndGet()
                        }
                    } else if (apifyClient.isAutoFallbackEnabled() && apifyClient.hasToken()) {
                        downloadWithApify(
                            rawUrl = summary.watchUrl,
                            isShort = summary.watchUrl.contains("/shorts/", true),
                            isAudioOnly = quality.audioOnly,
                            safTreeUri = effectiveSaf,
                        )
                        queuedCount.incrementAndGet()
                    } else {
                        failedCount.incrementAndGet()
                    }

                    val finished = doneCount.incrementAndGet()
                    if (finished == total) {
                        val q = queuedCount.get()
                        val c = captionsSaved.get()
                        val f = failedCount.get()
                        val parts = buildList {
                            add("Queued $q/$total")
                            if (c > 0) add("$c .srt saved")
                            if (f > 0) add("$f unavailable")
                        }
                        _statusBanner.value = parts.joinToString(" • ")
                    }
                }
            }
        }
    }

    fun autoDownloadBatchFromQuery(rawInput: String) {
        val cleaned = rawInput.trim()
        if (cleaned.isEmpty()) return
        val prefs = preferences.value
        if (!isNetworkAllowedForAutoDownload()) {
            _statusBanner.value = "Connect to Wi-Fi or turn off 'Wi-Fi only' to auto-download"
            return
        }
        viewModelScope.launch {
            _batchQueryState.value = BatchQueryUiState(isLoading = true)
            _statusBanner.value = "Resolving playlist, channel, or query for auto-download…"
            innerTube.resolveBatchInput(cleaned)
                .onSuccess { result ->
                    _batchQueryState.value = BatchQueryUiState(isLoading = false)
                    if (result.items.isEmpty()) {
                        _statusBanner.value = "No videos found for auto-download"
                        return@onSuccess
                    }
                    if (!prefs.autoOfflineDownloadEnabled) {
                        prefsStore.setAutoOfflineDownload(true)
                    }
                    storageCapNotified = false
                    wifiPausedNotified = false
                    pendingManualSyncFeedback = true
                    forceManualDownloadScan = true
                    _statusBanner.value = "Auto-downloading ${result.items.size} video${if (result.items.size == 1) "" else "s"} from ${result.sourceTitle}"
                    autoDownloadRecommended(result.items.map { it.watchUrl })
                }
                .onFailure { err ->
                    val msg = err.localizedMessage ?: "Failed to resolve link for auto-download"
                    _batchQueryState.value = BatchQueryUiState(isLoading = false, errorMessage = msg)
                    _statusBanner.value = msg
                }
        }
    }

    private suspend fun saveCaptionsIfEnabled(
        info: VideoInfo,
        index: Int,
        totalCount: Int,
        template: String,
    ): Boolean {
        if (info.captions.isEmpty()) return false
        val track = info.captions.firstOrNull { it.languageCode.startsWith("en") && !it.isAutoGenerated }
            ?: info.captions.firstOrNull { it.languageCode.startsWith("en") }
            ?: info.captions.first()
        val srt = innerTube.fetchSubtitlesAsSrt(track).getOrNull() ?: return false
        val subName = FileNameTemplate.format(
            template = template,
            title = info.title,
            author = info.channelName,
            videoId = info.videoId,
            index = index,
            totalCount = totalCount,
            quality = track.languageCode,
            extension = "srt",
        )
        val subDir = java.io.File(downloadManager.getDownloadsDirectory(), "Subtitles").apply { mkdirs() }
        return runCatching {
            java.io.File(subDir, subName).writeText(srt, Charsets.UTF_8)
            true
        }.getOrDefault(false)
    }
    // endregion

    fun enqueueVideoFormatDownload(
        info: VideoInfo,
        selectedFormat: VideoFormat,
        fileName: String? = null,
        safTreeUri: Uri? = null,
        audioOnly: Boolean = false,
    ) {
        val isShort = info.watchUrl.contains("/shorts/", ignoreCase = true)
        val ext = when {
            audioOnly || (selectedFormat.hasAudio && !selectedFormat.hasVideo) ->
                if (selectedFormat.mimeType.contains("webm", true)) "webm" else "m4a"
            selectedFormat.mimeType.contains("webm", true) -> "webm"
            else -> "mp4"
        }
        val defaultStem = info.title.replace(Regex("[^A-Za-z0-9._ -]"), "_").trim().take(56).ifEmpty { info.videoId }
        val resolvedTitle = fileName?.takeIf { it.isNotBlank() } ?: "${defaultStem}_${selectedFormat.qualityLabel}.$ext"

        if (audioOnly || (selectedFormat.hasAudio && !selectedFormat.hasVideo) || selectedFormat.hasAudio) {
            enqueueDownload(
                url = selectedFormat.url,
                title = resolvedTitle,
                safTreeUri = safTreeUri,
                isShort = isShort,
                sourceUrl = info.watchUrl,
                qualityLabel = if (audioOnly) "Audio" else selectedFormat.qualityLabel,
                userAgent = selectedFormat.clientUserAgent,
                thumbnailUrl = info.thumbnailUrl,
                channelName = info.channelName,
                durationSeconds = info.durationSeconds,
                durationText = info.durationText,
            )
            return
        }

        // Video-only adaptive format: pair with matching audio-only track so BOTH video and audio are saved
        val companionAudio = pickCompanionAudio(info, selectedFormat)
        val muxedFallback = pickBestMuxedFallback(info)
        if (companionAudio != null) {
            enqueueDownload(
                url = selectedFormat.url,
                title = resolvedTitle,
                safTreeUri = safTreeUri,
                isShort = isShort,
                sourceUrl = info.watchUrl,
                qualityLabel = selectedFormat.qualityLabel,
                userAgent = selectedFormat.clientUserAgent,
                audioUrl = companionAudio.url,
                audioUserAgent = companionAudio.clientUserAgent,
                fallbackMuxedUrl = muxedFallback?.url,
                thumbnailUrl = info.thumbnailUrl,
                channelName = info.channelName,
                durationSeconds = info.durationSeconds,
                durationText = info.durationText,
            )
        } else if (muxedFallback != null) {
            enqueueDownload(
                url = muxedFallback.url,
                title = resolvedTitle,
                safTreeUri = safTreeUri,
                isShort = isShort,
                sourceUrl = info.watchUrl,
                qualityLabel = muxedFallback.qualityLabel,
                userAgent = muxedFallback.clientUserAgent,
                thumbnailUrl = info.thumbnailUrl,
                channelName = info.channelName,
                durationSeconds = info.durationSeconds,
                durationText = info.durationText,
            )
        } else {
            enqueueDownload(
                url = selectedFormat.url,
                title = resolvedTitle,
                safTreeUri = safTreeUri,
                isShort = isShort,
                sourceUrl = info.watchUrl,
                qualityLabel = selectedFormat.qualityLabel,
                userAgent = selectedFormat.clientUserAgent,
                thumbnailUrl = info.thumbnailUrl,
                channelName = info.channelName,
                durationSeconds = info.durationSeconds,
                durationText = info.durationText,
            )
        }
    }

    private fun pickCompanionAudio(info: VideoInfo, videoFmt: VideoFormat): VideoFormat? {
        if (videoFmt.hasAudio && videoFmt.hasVideo) return null
        val wantWebm = videoFmt.mimeType.contains("webm", ignoreCase = true)
        val audioOnlyTracks = info.formats.filter { it.hasAudio && !it.hasVideo }
        val sameContainer = audioOnlyTracks.filter {
            if (wantWebm) it.mimeType.contains("webm", ignoreCase = true)
            else it.mimeType.contains("mp4", ignoreCase = true)
        }
        return sameContainer.maxByOrNull { it.bitrate }
            ?: audioOnlyTracks.maxByOrNull { it.bitrate }
    }

    private fun pickBestMuxedFallback(info: VideoInfo): VideoFormat? {
        return info.formats
            .filter { it.hasVideo && it.hasAudio }
            .sortedWith(
                compareByDescending<VideoFormat> { parseFormatHeight(it.qualityLabel) }
                    .thenByDescending { it.bitrate },
            )
            .firstOrNull()
    }

    fun openCustomDownloadForUrl(
        rawUrl: String,
        fallbackTitle: String = "AloneTube Video",
        audioOnly: Boolean = false,
    ) {
        val detected = SourceDetector.detect(rawUrl)
        val vid = detected.videoId
        if (vid != null) {
            _customDownloadState.value = CustomDownloadSheetState(
                initialTitle = fallbackTitle,
                initialUrl = rawUrl,
                initialAudioOnly = audioOnly,
                isLoadingFormats = true,
            )
            viewModelScope.launch {
                innerTube.player(vid)
                    .onSuccess { info ->
                        val cap = preferences.value.preferredMaxQuality.maxHeight
                        val ranked = info.formats.sortedWith(
                            compareByDescending<com.example.streamforge.model.VideoFormat> { it.hasVideo && it.hasAudio }
                                .thenByDescending { it.hasVideo }
                                .thenByDescending { parseFormatHeight(it.qualityLabel) <= cap || cap == 0 }
                                .thenByDescending { parseFormatHeight(it.qualityLabel) }
                                .thenByDescending { it.bitrate },
                        )
                        val infoSorted = info.copy(formats = ranked)
                        val hasDirect = infoSorted.formats.isNotEmpty()
                        val bestUrl = if (audioOnly) {
                            infoSorted.formats.firstOrNull { it.hasAudio && !it.hasVideo }?.url
                                ?: infoSorted.formats.firstOrNull { it.hasAudio }?.url
                                ?: rawUrl
                        } else {
                            infoSorted.formats.firstOrNull { it.hasVideo && it.hasAudio }?.url
                                ?: infoSorted.formats.firstOrNull()?.url
                                ?: rawUrl
                        }
                        _customDownloadState.value = CustomDownloadSheetState(
                            initialTitle = infoSorted.title,
                            initialUrl = bestUrl,
                            initialAudioOnly = audioOnly,
                            isLoadingFormats = false,
                            videoInfo = infoSorted,
                            formatError = if (hasDirect) null else (
                                infoSorted.playabilityReason
                                    ?: "No direct MP4/WebM URL returned for this YouTube video. Paste a custom mirror or magnet link below."
                                ),
                        )
                    }
                    .onFailure { err ->
                        _customDownloadState.value = CustomDownloadSheetState(
                            initialTitle = fallbackTitle,
                            initialUrl = rawUrl,
                            initialAudioOnly = audioOnly,
                            isLoadingFormats = false,
                            formatError = err.localizedMessage ?: "Could not fetch YouTube formats. Paste a direct URL below.",
                        )
                    }
            }
        } else {
            _customDownloadState.value = CustomDownloadSheetState(
                initialTitle = fallbackTitle,
                initialAudioOnly = audioOnly,
                initialUrl = if (SourceDetector.isSafeWebUrl(rawUrl) && !rawUrl.contains("m.youtube.com")) rawUrl else "",
            )
        }
    }

    fun autoDownloadIfEligible(rawUrl: String) {
        autoDownloadSingle(rawUrl, announce = true)
    }

    private fun isAdVideoUrl(rawUrl: String): Boolean {
        val lower = rawUrl.lowercase()
        return lower.contains("googleadservices") ||
            lower.contains("doubleclick") ||
            lower.contains("pagead") ||
            lower.contains("adurl=") ||
            lower.contains("ad_type=") ||
            lower.contains("/aclk") ||
            lower.contains("youtube.com/ads")
    }

    private enum class AutoEnqueueResult {
        STARTED,
        ALREADY_SAVED,
        DISABLED_TYPE,
        WAITING_WIFI,
        STORAGE_FULL,
        SKIPPED_RECENT,
    }

    private enum class AutoFinishOutcome {
        QUEUED,
        SPONSORED,
        OVERSIZED,
        UNAVAILABLE,
        ERROR,
    }

    fun autoDownloadRecommended(urls: List<String>) {
        val prefs = preferences.value
        val forceScan = forceManualDownloadScan
        forceManualDownloadScan = false
        if ((!prefs.autoOfflineDownloadEnabled && !forceScan) || prefs.offlineModeEnabled) return
        val manualSync = pendingManualSyncFeedback || forceScan
        pendingManualSyncFeedback = false

        val cleanUrls = urls
            .filterNot { isAdVideoUrl(it) }
            .distinctBy { SourceDetector.detect(it).videoId ?: it }
        if (cleanUrls.isEmpty()) {
            if (manualSync) {
                _statusBanner.value = "0 videos or Shorts detected on this page — scroll YouTube Home and retry"
            }
            return
        }

        val detectedTotal = cleanUrls.size
        val pendingCount = java.util.concurrent.atomic.AtomicInteger(0)
        val checkedCount = java.util.concurrent.atomic.AtomicInteger(0)
        val videoEnqueued = java.util.concurrent.atomic.AtomicInteger(0)
        val shortEnqueued = java.util.concurrent.atomic.AtomicInteger(0)
        val unavailableCount = java.util.concurrent.atomic.AtomicInteger(0)
        val oversizedCount = java.util.concurrent.atomic.AtomicInteger(0)
        val errorCount = java.util.concurrent.atomic.AtomicInteger(0)
        val sponsoredCount = java.util.concurrent.atomic.AtomicInteger(0)

        var alreadySaved = 0
        var disabledType = 0
        var waitingWifi = 0
        var storageFull = 0
        var dispatched = 0

        for ((idx, rawUrl) in cleanUrls.withIndex()) {
            if (UniversalMediaExtractor.isDirectMediaUrl(rawUrl)) {
                val enq = downloadManager.enqueue(
                    rawUrl = rawUrl,
                    isAutoSaved = !forceScan,
                    qualityLabel = UniversalMediaExtractor.extensionOf(rawUrl).uppercase(),
                    sourceUrl = rawUrl,
                )
                if (enq != null) {
                    val vTotal = videoEnqueued.incrementAndGet()
                    _statusBanner.value = "Downloading $vTotal video${if (vTotal == 1) "" else "s"} from page"
                }
                continue
            }
            val isShortUrl = rawUrl.contains("/shorts/", ignoreCase = true)
            pendingCount.incrementAndGet()
            val result = autoDownloadSingle(
                rawUrl = rawUrl,
                announce = false,
                ignorePrefGate = forceScan,
                batchIndex = idx + 1,
                batchTotal = detectedTotal,
                onFinished = { outcome ->
                    val checkedNow = checkedCount.incrementAndGet()
                    when (outcome) {
                        AutoFinishOutcome.QUEUED -> {
                            val vTotal = if (isShortUrl) videoEnqueued.get() else videoEnqueued.incrementAndGet()
                            val sTotal = if (isShortUrl) shortEnqueued.incrementAndGet() else shortEnqueued.get()
                            val parts = buildList {
                                if (vTotal > 0) add("$vTotal video${if (vTotal == 1) "" else "s"}")
                                if (sTotal > 0) add("$sTotal Short${if (sTotal == 1) "" else "s"}")
                            }
                            if (parts.isNotEmpty()) {
                                _statusBanner.value = "Downloading ${parts.joinToString(" & ")} ($checkedNow/$detectedTotal checked)"
                            }
                        }
                        AutoFinishOutcome.SPONSORED -> sponsoredCount.incrementAndGet()
                        AutoFinishOutcome.OVERSIZED -> oversizedCount.incrementAndGet()
                        AutoFinishOutcome.UNAVAILABLE -> unavailableCount.incrementAndGet()
                        AutoFinishOutcome.ERROR -> errorCount.incrementAndGet()
                    }
                    val remaining = pendingCount.decrementAndGet()
                    val totalStarted = videoEnqueued.get() + shortEnqueued.get()
                    if (remaining > 0 && manualSync && totalStarted == 0 && checkedNow % 4 == 0) {
                        _statusBanner.value = "Checked $checkedNow/$detectedTotal videos — still checking streams…"
                    } else if (remaining == 0 && totalStarted == 0 && manualSync) {
                        val reasons = buildList {
                            if (alreadySaved > 0) add("$alreadySaved already saved")
                            if (unavailableCount.get() > 0) add("${unavailableCount.get()} without direct stream")
                            if (oversizedCount.get() > 0) add("${oversizedCount.get()} over storage limit")
                            if (errorCount.get() > 0) add("${errorCount.get()} failed to load")
                            if (sponsoredCount.get() > 0) add("${sponsoredCount.get()} ad skipped")
                        }
                        val hint = if (unavailableCount.get() > 0 && !apifyClient.isAutoFallbackEnabled()) {
                            " • Enable Apify fallback in Downloads"
                        } else ""
                        _statusBanner.value = if (reasons.isNotEmpty()) {
                            "Checked all $detectedTotal — ${reasons.joinToString(", ")}$hint"
                        } else {
                            "Checked all $detectedTotal — no playable streams available$hint"
                        }
                    } else if (remaining == 0 && totalStarted > 0 && manualSync) {
                        val vFinal = videoEnqueued.get()
                        val sFinal = shortEnqueued.get()
                        val parts = buildList {
                            if (vFinal > 0) add("$vFinal video${if (vFinal == 1) "" else "s"}")
                            if (sFinal > 0) add("$sFinal Short${if (sFinal == 1) "" else "s"}")
                        }
                        val skipped = unavailableCount.get() + errorCount.get() + oversizedCount.get() + sponsoredCount.get()
                        val skipSuffix = if (skipped > 0) " ($skipped skipped)" else ""
                        _statusBanner.value = "Started ${parts.joinToString(" & ")}$skipSuffix — open Downloads to watch progress"
                    }
                },
            )
            when (result) {
                AutoEnqueueResult.STARTED -> dispatched += 1
                AutoEnqueueResult.ALREADY_SAVED -> {
                    alreadySaved += 1
                    pendingCount.decrementAndGet()
                }
                AutoEnqueueResult.DISABLED_TYPE -> {
                    disabledType += 1
                    pendingCount.decrementAndGet()
                }
                AutoEnqueueResult.WAITING_WIFI -> {
                    waitingWifi += 1
                    pendingCount.decrementAndGet()
                }
                AutoEnqueueResult.STORAGE_FULL -> {
                    storageFull += 1
                    pendingCount.decrementAndGet()
                }
                AutoEnqueueResult.SKIPPED_RECENT -> pendingCount.decrementAndGet()
            }
        }
        if (dispatched == 0 && manualSync) {
            _statusBanner.value = when {
                waitingWifi > 0 -> "Smart Downloads waiting for Wi-Fi ($detectedTotal detected)"
                storageFull > 0 -> "Storage limit reached (${prefs.smartStorageLimitMb} MB) — free space or raise limit"
                alreadySaved > 0 -> "Detected $detectedTotal on page — all $alreadySaved already saved or queued"
                disabledType == detectedTotal -> "Detected $detectedTotal on page — enable Videos/Shorts in Smart Downloads"
                else -> "Detected $detectedTotal on page — all items were already checked; scroll for more"
            }
        } else if (dispatched > 0 && manualSync) {
            _statusBanner.value = "Detected $detectedTotal on page — checking streams & starting downloads…"
        }
    }

    private fun estimateFormatSizeBytes(fmt: VideoFormat, durationSeconds: Long): Long {
        val declared = fmt.contentLengthBytes ?: 0L
        if (declared > 0L) return declared
        val dur = durationSeconds.coerceAtLeast(1L)
        if (fmt.bitrate > 0) return (fmt.bitrate.toLong() * dur) / 8L
        return if (fmt.hasVideo) 12L * 1024L * 1024L else 3L * 1024L * 1024L
    }

    fun isNetworkAllowedForAutoDownload(): Boolean {
        val prefs = preferences.value
        if (!prefs.autoDownloadWifiOnly) return true
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
            ?: return true
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) ||
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    private var wifiPausedNotified = false

    private fun autoDownloadSingle(
        rawUrl: String,
        announce: Boolean,
        ignorePrefGate: Boolean = false,
        batchIndex: Int = 1,
        batchTotal: Int = 1,
        onFinished: ((AutoFinishOutcome) -> Unit)? = null,
    ): AutoEnqueueResult {
        val prefs = preferences.value
        if ((!prefs.autoOfflineDownloadEnabled && !ignorePrefGate) || prefs.offlineModeEnabled) return AutoEnqueueResult.SKIPPED_RECENT
        if (isAdVideoUrl(rawUrl)) return AutoEnqueueResult.SKIPPED_RECENT
        val isShortUrl = rawUrl.contains("/shorts/", ignoreCase = true)
        if (isShortUrl && !prefs.autoDownloadShorts) return AutoEnqueueResult.DISABLED_TYPE
        if (!isShortUrl && !prefs.autoDownloadVideos) return AutoEnqueueResult.DISABLED_TYPE
        if (!isNetworkAllowedForAutoDownload()) {
            if (!wifiPausedNotified && announce) {
                wifiPausedNotified = true
                _statusBanner.value = "Smart Downloads waiting for Wi-Fi"
            }
            return AutoEnqueueResult.WAITING_WIFI
        }
        wifiPausedNotified = false
        val detected = SourceDetector.detect(rawUrl)
        val vid = detected.videoId ?: return AutoEnqueueResult.SKIPPED_RECENT

        val isSmartCapActive = prefs.autoDownloadStorageMode == com.example.streamforge.model.StorageMode.SMART &&
            prefs.smartStorageLimitMb > 0
        val limitBytes = if (isSmartCapActive) prefs.smartStorageLimitMb.toLong() * 1024L * 1024L else 0L
        if (isSmartCapActive) {
            val preRemaining = downloadManager.estimateRemainingBytes(limitBytes)
            if (preRemaining < 2L * 1024L * 1024L) {
                if (!storageCapNotified) {
                    storageCapNotified = true
                    val saved = downloadManager.getCompletedAutoSavedCount()
                    _statusBanner.value = "Storage limit reached (${prefs.smartStorageLimitMb} MB) — $saved auto-saved video/Short(s) ready"
                }
                return AutoEnqueueResult.STORAGE_FULL
            }
        }

        if (vid in autoOversizedVideoIds || vid in autoUnavailableVideoIds) return AutoEnqueueResult.SKIPPED_RECENT
        if (downloadManager.hasDownloadMatching(vid)) return AutoEnqueueResult.ALREADY_SAVED
        if (!autoQueuedVideoIds.add(vid)) return AutoEnqueueResult.ALREADY_SAVED

        viewModelScope.launch {
            autoResolveSemaphore.withPermit {
                if (clipFetchClient.isEnabled() && clipFetchClient.isAutoDownloadEnabled()) {
                    val clipUrl = "https://youtu.be/$vid"
                    val fmt = if (prefs.autoDownloadQuality.audioOnly) "m4a" else clipFetchClient.getFormat()
                    val clipQuality = clipFetchClient.getQuality()
                    val clipRes = clipFetchClient.downloadYouTube(
                        videoUrl = clipUrl,
                        formatOverride = fmt,
                        qualityOverride = clipQuality,
                    )
                    if (clipRes.isSuccess) {
                        val out = clipRes.getOrNull()
                        _clipFetchState.value = _clipFetchState.value.copy(
                            isConnected = true,
                            statusMessage = out?.message ?: "Sent to ClipFetch",
                            lastError = null,
                        )
                        if (announce) {
                            _statusBanner.value = out?.message ?: "Auto-sent to ClipFetch: $vid"
                        }
                        refreshClipFetchFiles(silent = true)
                        onFinished?.invoke(AutoFinishOutcome.QUEUED)
                        return@withPermit
                    } else {
                        _clipFetchState.value = _clipFetchState.value.copy(
                            isConnected = false,
                            lastError = clipRes.exceptionOrNull()?.localizedMessage ?: "ClipFetch offline — using fallback",
                        )
                    }
                }
                val result = innerTube.player(vid, includeSponsors = false)
                result.onSuccess { info ->
                    val titleLower = info.title.trim().lowercase()
                    if (titleLower == "sponsored" || titleLower == "advertisement" || titleLower.startsWith("sponsored ad")) {
                        autoUnavailableVideoIds.add(vid)
                        onFinished?.invoke(AutoFinishOutcome.SPONSORED)
                        return@onSuccess
                    }
                    val dlQuality = prefs.autoDownloadQuality
                    val isAudioMode = dlQuality.audioOnly
                    val cap = dlQuality.maxHeight
                    val remaining = if (isSmartCapActive) {
                        downloadManager.estimateRemainingBytes(limitBytes)
                    } else Long.MAX_VALUE

                    if (isSmartCapActive && remaining < 1024L * 1024L) {
                        autoQueuedVideoIds.remove(vid)
                        onFinished?.invoke(AutoFinishOutcome.OVERSIZED)
                        return@onSuccess
                    }

                    val chosenVideo: VideoFormat?
                    val companionAudio: VideoFormat?
                    val muxedFallback = pickBestMuxedFallback(info)

                    if (isAudioMode) {
                        val audioCandidates = info.formats
                            .filter { it.hasAudio && !it.hasVideo }
                            .sortedByDescending { it.bitrate }
                            .ifEmpty { info.formats.filter { it.hasAudio }.sortedByDescending { it.bitrate } }
                        chosenVideo = audioCandidates.firstOrNull {
                            !isSmartCapActive || estimateFormatSizeBytes(it, info.durationSeconds) <= remaining
                        }
                        companionAudio = null
                    } else {
                        // Build ranked candidates up to requested cap, plus lower resolutions so we fit maximum videos in storage
                        val muxedRanked = info.formats
                            .filter { it.hasVideo && it.hasAudio }
                            .sortedWith(
                                compareByDescending<VideoFormat> { parseFormatHeight(it.qualityLabel) <= cap || cap == 0 }
                                    .thenByDescending { parseFormatHeight(it.qualityLabel) }
                                    .thenByDescending { it.bitrate },
                            )
                        val adaptiveRanked = info.formats
                            .filter { it.hasVideo && !it.hasAudio }
                            .sortedWith(
                                compareByDescending<VideoFormat> { parseFormatHeight(it.qualityLabel) <= cap || cap == 0 }
                                    .thenByDescending { parseFormatHeight(it.qualityLabel) }
                                    .thenByDescending { it.bitrate },
                            )
                            .mapNotNull { vFmt ->
                                val aFmt = pickCompanionAudio(info, vFmt) ?: return@mapNotNull null
                                vFmt to aFmt
                            }

                        // Find best adaptive pair and best muxed format that fit inside remaining storage
                        val bestMuxedFit = muxedRanked.firstOrNull {
                            !isSmartCapActive || estimateFormatSizeBytes(it, info.durationSeconds) <= remaining
                        }
                        val bestAdaptiveFit = adaptiveRanked.firstOrNull { (vFmt, aFmt) ->
                            val totalEst = estimateFormatSizeBytes(vFmt, info.durationSeconds) +
                                estimateFormatSizeBytes(aFmt, info.durationSeconds)
                            !isSmartCapActive || totalEst <= remaining
                        }

                        val adaptiveHeight = bestAdaptiveFit?.first?.let { parseFormatHeight(it.qualityLabel) } ?: 0
                        val muxedHeight = bestMuxedFit?.let { parseFormatHeight(it.qualityLabel) } ?: 0

                        if (bestAdaptiveFit != null && (bestMuxedFit == null || adaptiveHeight > muxedHeight)) {
                            chosenVideo = bestAdaptiveFit.first
                            companionAudio = bestAdaptiveFit.second
                        } else if (bestMuxedFit != null) {
                            chosenVideo = bestMuxedFit
                            companionAudio = null
                        } else {
                            chosenVideo = null
                            companionAudio = null
                        }
                    }

                    if (chosenVideo != null) {
                        val isShort = rawUrl.contains("/shorts/", ignoreCase = true)
                        val ext = when {
                            isAudioMode || (chosenVideo.hasAudio && !chosenVideo.hasVideo) ->
                                if (chosenVideo.mimeType.contains("webm", true)) "webm" else "m4a"
                            chosenVideo.mimeType.contains("webm", true) -> "webm"
                            else -> "mp4"
                        }
                        val formattedTitle = FileNameTemplate.format(
                            template = prefs.fileNameTemplate,
                            title = info.title,
                            author = info.channelName,
                            videoId = vid,
                            index = batchIndex,
                            totalCount = batchTotal,
                            quality = if (isAudioMode) "Audio" else chosenVideo.qualityLabel,
                            extension = ext,
                        )
                        val safUri = if (prefs.autoDownloadStorageMode == com.example.streamforge.model.StorageMode.CUSTOM) {
                            prefs.customDownloadFolderUri?.let { Uri.parse(it) }
                        } else null
                        val enqueued = downloadManager.enqueue(
                            rawUrl = chosenVideo.url,
                            title = formattedTitle,
                            safTreeUri = safUri,
                            isShort = isShort,
                            isAutoSaved = true,
                            qualityLabel = if (isAudioMode) "Audio" else chosenVideo.qualityLabel,
                            sourceUrl = rawUrl,
                            userAgent = chosenVideo.clientUserAgent,
                            audioUrl = companionAudio?.url,
                            audioUserAgent = companionAudio?.clientUserAgent,
                            fallbackMuxedUrl = muxedFallback?.url,
                            thumbnailUrl = info.thumbnailUrl,
                            channelName = info.channelName,
                            durationSeconds = info.durationSeconds,
                            durationText = info.durationText,
                        )
                        if (enqueued != null) {
                            if (prefs.autoDownloadSubtitles) {
                                saveCaptionsIfEnabled(info, batchIndex, batchTotal, prefs.fileNameTemplate)
                            }
                            if (announce) {
                                _statusBanner.value = "Auto-saving ${if (isShort) "Short" else "video"} (${if (isAudioMode) "Audio" else chosenVideo.qualityLabel}): ${info.title}"
                            }
                            onFinished?.invoke(AutoFinishOutcome.QUEUED)
                        } else {
                            autoUnavailableVideoIds.add(vid)
                            onFinished?.invoke(AutoFinishOutcome.UNAVAILABLE)
                        }
                    } else {
                        val shouldTryApify = !(isSmartCapActive && info.formats.isNotEmpty()) && apifyClient.isAutoFallbackEnabled()
                        if (shouldTryApify) {
                            val isShort = rawUrl.contains("/shorts/", ignoreCase = true)
                            val safUri = if (prefs.autoDownloadStorageMode == com.example.streamforge.model.StorageMode.CUSTOM) {
                                prefs.customDownloadFolderUri?.let { Uri.parse(it) }
                            } else null
                            val apifyRes = apifyRunSemaphore.withPermit {
                                apifyClient.resolveVideoViaTask(rawUrl, preferAudioOnly = isAudioMode)
                            }
                            val queued = apifyRes.getOrNull()?.let { media ->
                                val ext = if (media.isAudioOnly) "m4a" else "mp4"
                                val formattedTitle = FileNameTemplate.format(
                                    template = prefs.fileNameTemplate,
                                    title = media.title.ifBlank { info.title },
                                    author = info.channelName,
                                    videoId = vid,
                                    index = batchIndex,
                                    totalCount = batchTotal,
                                    quality = media.qualityLabel.ifBlank { if (media.isAudioOnly) "Audio" else "Apify" },
                                    extension = ext,
                                )
                                downloadManager.enqueue(
                                    rawUrl = media.mediaUrl,
                                    title = formattedTitle,
                                    safTreeUri = safUri,
                                    isShort = isShort,
                                    isAutoSaved = true,
                                    qualityLabel = media.qualityLabel.ifBlank { if (media.isAudioOnly) "Audio" else "Apify" },
                                    sourceUrl = rawUrl,
                                    thumbnailUrl = media.thumbnailUrl.ifBlank { info.thumbnailUrl },
                                    channelName = info.channelName,
                                    durationSeconds = if (media.durationSeconds > 0L) media.durationSeconds else info.durationSeconds,
                                )
                            }
                            if (queued != null) {
                                if (prefs.autoDownloadSubtitles) {
                                    saveCaptionsIfEnabled(info, batchIndex, batchTotal, prefs.fileNameTemplate)
                                }
                                refreshApifyUsage(silent = true)
                                onFinished?.invoke(AutoFinishOutcome.QUEUED)
                            } else {
                                val customQueued = tryAutoDownloadViaCustomSites(
                                    rawUrl = rawUrl,
                                    vid = vid,
                                    title = info.title,
                                    author = info.channelName,
                                    thumbnailUrl = info.thumbnailUrl,
                                    durationSeconds = info.durationSeconds,
                                    isShort = isShort,
                                    isAudioMode = isAudioMode,
                                    prefs = prefs,
                                    batchIndex = batchIndex,
                                    batchTotal = batchTotal,
                                    safUri = safUri,
                                )
                                if (customQueued) {
                                    if (prefs.autoDownloadSubtitles) {
                                        saveCaptionsIfEnabled(info, batchIndex, batchTotal, prefs.fileNameTemplate)
                                    }
                                    onFinished?.invoke(AutoFinishOutcome.QUEUED)
                                } else {
                                    autoUnavailableVideoIds.add(vid)
                                    onFinished?.invoke(AutoFinishOutcome.UNAVAILABLE)
                                }
                            }
                        } else {
                            if (isSmartCapActive && info.formats.isNotEmpty()) {
                                autoOversizedVideoIds.add(vid)
                                onFinished?.invoke(AutoFinishOutcome.OVERSIZED)
                            } else {
                                val isShort = rawUrl.contains("/shorts/", ignoreCase = true)
                                val safUri = if (prefs.autoDownloadStorageMode == com.example.streamforge.model.StorageMode.CUSTOM) {
                                    prefs.customDownloadFolderUri?.let { Uri.parse(it) }
                                } else null
                                val customQueued = tryAutoDownloadViaCustomSites(
                                    rawUrl = rawUrl,
                                    vid = vid,
                                    title = info.title,
                                    author = info.channelName,
                                    thumbnailUrl = info.thumbnailUrl,
                                    durationSeconds = info.durationSeconds,
                                    isShort = isShort,
                                    isAudioMode = isAudioMode,
                                    prefs = prefs,
                                    batchIndex = batchIndex,
                                    batchTotal = batchTotal,
                                    safUri = safUri,
                                )
                                if (customQueued) {
                                    if (prefs.autoDownloadSubtitles) {
                                        saveCaptionsIfEnabled(info, batchIndex, batchTotal, prefs.fileNameTemplate)
                                    }
                                    onFinished?.invoke(AutoFinishOutcome.QUEUED)
                                } else {
                                    autoUnavailableVideoIds.add(vid)
                                    onFinished?.invoke(AutoFinishOutcome.UNAVAILABLE)
                                }
                            }
                        }
                    }
                }.onFailure {
                    if (apifyClient.isAutoFallbackEnabled()) {
                        val isShort = rawUrl.contains("/shorts/", ignoreCase = true)
                        val isAudioMode = prefs.autoDownloadQuality.audioOnly
                        val safUri = if (prefs.autoDownloadStorageMode == com.example.streamforge.model.StorageMode.CUSTOM) {
                            prefs.customDownloadFolderUri?.let { Uri.parse(it) }
                        } else null
                        val apifyRes = apifyRunSemaphore.withPermit {
                            apifyClient.resolveVideoViaTask(rawUrl, preferAudioOnly = isAudioMode)
                        }
                        val queued = apifyRes.getOrNull()?.let { media ->
                            val ext = if (media.isAudioOnly) "m4a" else "mp4"
                            val formattedTitle = FileNameTemplate.format(
                                template = prefs.fileNameTemplate,
                                title = media.title.ifBlank { vid },
                                author = "",
                                videoId = vid,
                                index = batchIndex,
                                totalCount = batchTotal,
                                quality = media.qualityLabel.ifBlank { if (media.isAudioOnly) "Audio" else "Apify" },
                                extension = ext,
                            )
                            downloadManager.enqueue(
                                rawUrl = media.mediaUrl,
                                title = formattedTitle,
                                safTreeUri = safUri,
                                isShort = isShort,
                                isAutoSaved = true,
                                qualityLabel = media.qualityLabel.ifBlank { if (media.isAudioOnly) "Audio" else "Apify" },
                                sourceUrl = rawUrl,
                                thumbnailUrl = media.thumbnailUrl,
                                durationSeconds = media.durationSeconds,
                            )
                        }
                        if (queued != null) {
                            refreshApifyUsage(silent = true)
                            onFinished?.invoke(AutoFinishOutcome.QUEUED)
                        } else {
                            val customQueued = tryAutoDownloadViaCustomSites(
                                rawUrl = rawUrl,
                                vid = vid,
                                title = vid,
                                author = "",
                                thumbnailUrl = "",
                                durationSeconds = 0L,
                                isShort = isShort,
                                isAudioMode = isAudioMode,
                                prefs = prefs,
                                batchIndex = batchIndex,
                                batchTotal = batchTotal,
                                safUri = safUri,
                            )
                            if (customQueued) {
                                onFinished?.invoke(AutoFinishOutcome.QUEUED)
                            } else {
                                autoUnavailableVideoIds.add(vid)
                                onFinished?.invoke(AutoFinishOutcome.ERROR)
                            }
                        }
                    } else {
                        val isShort = rawUrl.contains("/shorts/", ignoreCase = true)
                        val isAudioMode = prefs.autoDownloadQuality.audioOnly
                        val safUri = if (prefs.autoDownloadStorageMode == com.example.streamforge.model.StorageMode.CUSTOM) {
                            prefs.customDownloadFolderUri?.let { Uri.parse(it) }
                        } else null
                        val customQueued = tryAutoDownloadViaCustomSites(
                            rawUrl = rawUrl,
                            vid = vid,
                            title = vid,
                            author = "",
                            thumbnailUrl = "",
                            durationSeconds = 0L,
                            isShort = isShort,
                            isAudioMode = isAudioMode,
                            prefs = prefs,
                            batchIndex = batchIndex,
                            batchTotal = batchTotal,
                            safUri = safUri,
                        )
                        if (customQueued) {
                            onFinished?.invoke(AutoFinishOutcome.QUEUED)
                        } else {
                            autoUnavailableVideoIds.add(vid)
                            onFinished?.invoke(AutoFinishOutcome.ERROR)
                        }
                    }
                }
            }
        }
        return AutoEnqueueResult.STARTED
    }

    fun extractAudioFromDownload(item: DownloadItem) {
        val source = java.io.File(item.localPath)
        if (!source.exists()) {
            _statusBanner.value = "Source video file not found on disk"
            return
        }
        val stem = item.title.substringBeforeLast('.').ifBlank { "audio" }
        val outFile = java.io.File(downloadManager.getDownloadsDirectory(), "${stem}_audio.m4a")
        _statusBanner.value = "Extracting audio from ${item.title}…"
        viewModelScope.launch {
            com.example.streamforge.download.AudioExtractor.extractAudioToM4a(source, outFile)
                .onSuccess { audioFile ->
                    downloadManager.registerCompletedLocalFile(audioFile, "${stem}.m4a")
                    _statusBanner.value = "Saved offline audio: ${stem}.m4a"
                }
                .onFailure { err ->
                    _statusBanner.value = "Audio extraction failed: ${err.localizedMessage ?: "Unsupported codec"}"
                }
        }
    }

    fun openCurrentInBackgroundPlayer(context: Context, rawUrl: String) {
        val detected = SourceDetector.detect(rawUrl)
        val vid = detected.videoId
        if (vid == null) {
            if (SourceDetector.isSafePlaybackUrl(rawUrl) && !rawUrl.contains("youtube.com", ignoreCase = true)) {
                launchPlayer(
                    context,
                    MediaLaunchRequest(url = rawUrl, title = "Background Stream", sourceLabel = "Background"),
                )
            } else {
                _statusBanner.value = "Open a video or Short first to switch to the Background Player"
            }
            return
        }
        _statusBanner.value = if (preferences.value.useExternalPlayer) "Opening in External Player…" else "Opening in Background Player…"
        viewModelScope.launch {
            innerTube.player(vid)
                .onSuccess { info ->
                    val best = info.formats.firstOrNull { it.hasVideo && it.hasAudio }
                        ?: info.formats.firstOrNull { it.hasAudio }
                        ?: info.formats.firstOrNull()
                    if (best != null) {
                        launchPlayer(
                            context,
                            MediaLaunchRequest(
                                url = best.url,
                                title = info.title,
                                subtitle = "${info.channelName} • ${best.qualityLabel}",
                                artworkUrl = info.thumbnailUrl,
                                sourceLabel = "Background",
                                videoId = info.videoId,
                            ),
                        )
                    } else {
                        _statusBanner.value = info.playabilityReason ?: "No direct stream available for Background Player"
                    }
                }
                .onFailure { err ->
                    _statusBanner.value = "Background Player error: ${err.localizedMessage ?: "Try again"}"
                }
        }
    }

    fun closeCustomDownload() {
        _customDownloadState.value = null
    }

    fun pauseDownload(id: String) = downloadManager.pause(id)

    fun resumeDownload(id: String) {
        val item = downloads.value.firstOrNull { it.id == id } ?: return
        val needsFreshYtUrl = item.status == DownloadStatus.FAILED &&
            (item.url.contains("googlevideo.com", ignoreCase = true) ||
                item.sourceUrl.contains("youtube.com", ignoreCase = true) ||
                item.sourceUrl.contains("youtu.be", ignoreCase = true))
        val videoId = if (needsFreshYtUrl) {
            SourceDetector.detect(item.sourceUrl).videoId
                ?: Regex("_([A-Za-z0-9_-]{11})\\.[A-Za-z0-9]+$").find(item.title)?.groupValues?.getOrNull(1)
        } else null

        if (videoId != null) {
            _statusBanner.value = "Refreshing video link & retrying…"
            viewModelScope.launch {
                innerTube.player(videoId)
                    .onSuccess { info ->
                        val dlQuality = preferences.value.autoDownloadQuality
                        val cap = dlQuality.maxHeight
                        val best = info.formats
                            .filter { it.hasVideo && it.hasAudio }
                            .sortedWith(
                                compareByDescending<com.example.streamforge.model.VideoFormat> { parseFormatHeight(it.qualityLabel) <= cap || cap == 0 }
                                    .thenByDescending { parseFormatHeight(it.qualityLabel) }
                                    .thenByDescending { it.bitrate },
                            )
                            .firstOrNull()
                            ?: info.formats.firstOrNull()
                        if (best != null) {
                            downloadManager.updateUrlAndResume(id, best.url, best.clientUserAgent, best.qualityLabel)
                        } else {
                            downloadManager.resume(id)
                        }
                    }
                    .onFailure {
                        downloadManager.resume(id)
                    }
            }
        } else {
            downloadManager.resume(id)
        }
    }

    fun removeDownload(id: String) = downloadManager.cancelAndRemove(id)

    fun addCustomBlockRule(rule: String) {
        if (adBlock.addCustomRule(rule)) {
            _statusBanner.value = "Added filter rule: $rule"
        } else {
            _statusBanner.value = "Rule invalid or already exists"
        }
    }

    fun removeCustomBlockRule(rule: String) = adBlock.removeCustomRule(rule)

    fun testAdBlockUrl(url: String) {
        val normalized = if (!url.startsWith("http")) "https://$url" else url
        val (blocked, reason) = adBlock.inspectUrl(normalized)
        _adTestResult.value = if (blocked) {
            "BLOCKED • $reason"
        } else {
            "ALLOWED • No matching host or regex rule"
        }
    }

    fun clearAdBlockLogs() {
        adBlock.clearLogs()
        _statusBanner.value = "Cleared AdBlock telemetry logs"
    }

    fun signInWithGoogle(activityContext: Context) {
        viewModelScope.launch {
            googleAuth.signIn(activityContext)
                .onSuccess { acc ->
                    _statusBanner.value = "Signed in as ${acc.displayName}"
                    _youtubeReloadToken.value += 1
                }
                .onFailure { err -> _statusBanner.value = err.localizedMessage ?: "Sign-in unavailable" }
        }
    }

    fun addWebYouTubeAccount(displayName: String, emailHint: String) {
        val acc = googleAuth.addWebSessionAccount(displayName, emailHint)
        _youtubeWebUrl.value = "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fm.youtube.com%2F"
        _youtubeMode.value = YouTubeMode.AD_FREE_WEB
        _selectedTab.value = MainTab.VIDEO
        _youtubeReloadToken.value += 1
        _musicReloadToken.value += 1
        _statusBanner.value = "Opened YouTube login slot: ${acc.displayName}"
    }

    fun addLocalProfile(displayName: String, emailHint: String) {
        val acc = googleAuth.addLocalProfile(displayName, emailHint)
        _youtubeReloadToken.value += 1
        _musicReloadToken.value += 1
        _statusBanner.value = "Added profile: ${acc.displayName}"
    }

    fun switchAccount(accountId: String) {
        val switched = googleAuth.switchAccount(accountId)
        if (switched != null) {
            _youtubeWebUrl.value = "https://m.youtube.com"
            _musicWebUrl.value = "https://music.youtube.com"
            _youtubeReloadToken.value += 1
            _musicReloadToken.value += 1
            _statusBanner.value = "Switched to ${switched.displayName}"
        }
    }

    fun removeAccount(accountId: String) {
        googleAuth.removeAccount(accountId)
        _youtubeReloadToken.value += 1
        _musicReloadToken.value += 1
        _statusBanner.value = "Account removed"
    }

    fun signOutGoogle() {
        viewModelScope.launch {
            googleAuth.signOut()
            _youtubeReloadToken.value += 1
            _musicReloadToken.value += 1
            _statusBanner.value = "Signed out active account"
        }
    }

    fun signOutAllAccounts() {
        viewModelScope.launch {
            googleAuth.signOutAll()
            _youtubeWebUrl.value = "https://m.youtube.com"
            _musicWebUrl.value = "https://music.youtube.com"
            _youtubeReloadToken.value += 1
            _musicReloadToken.value += 1
            _statusBanner.value = "Cleared all accounts"
        }
    }

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setDarkTheme(enabled) }
    }

    fun setSponsorSkip(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setSponsorSkip(enabled) }
    }

    fun setPipEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setPipEnabled(enabled) }
    }

    fun setPipSeekSeconds(seconds: Int) {
        val clamped = when (seconds) {
            5, 10, 15 -> seconds
            else -> 10
        }
        viewModelScope.launch { prefsStore.setPipSeekSeconds(clamped) }
    }

    fun setAdBlockEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setAdBlockEnabled(enabled) }
    }

    fun setHtmlStripEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setHtmlStripEnabled(enabled) }
    }

    fun setBackgroundPlayEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setBackgroundPlay(enabled) }
    }

    fun setBlockShortsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setBlockShorts(enabled) }
    }

    fun setHideCommentsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setHideComments(enabled) }
    }

    fun setHideShortsNavbar(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setHideShortsNavbar(enabled) }
    }

    fun setHideHomeFeed(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setHideHomeFeed(enabled) }
    }

    fun setHideRelatedVideos(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setHideRelatedVideos(enabled) }
    }

    fun setHideEndScreens(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setHideEndScreens(enabled) }
    }

    fun setHideMixPlaylist(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setHideMixPlaylist(enabled) }
    }

    fun setHideCommunityPosts(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setHideCommunityPosts(enabled) }
    }

    fun setHideAskAiButton(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setHideAskAiButton(enabled) }
    }

    fun setDisableAutoplay(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setDisableAutoplay(enabled) }
    }

    fun setDesktopSite(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setDesktopSite(enabled)
            _statusBanner.value = if (enabled) "Desktop site enabled" else "Mobile site enabled"
        }
    }

    fun setOfflineModeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setOfflineMode(enabled)
            _statusBanner.value = if (enabled) "Offline mode ON — using cache & offline downloads" else "Online mode restored"
        }
    }

    fun setAutoOfflineDownloadEnabled(enabled: Boolean) {
        storageCapNotified = false
        wifiPausedNotified = false
        val currentPrefs = preferences.value
        com.example.streamforge.ui.screens.ActiveWebViewController.syncAutoDownloadPrefs(
            enabled = enabled && !currentPrefs.offlineModeEnabled,
            allowVideos = currentPrefs.autoDownloadVideos,
            allowShorts = currentPrefs.autoDownloadShorts,
        )
        viewModelScope.launch {
            prefsStore.setAutoOfflineDownload(enabled)
            _statusBanner.value = if (enabled) {
                "Smart Downloads ON — scanning feed for videos & Shorts"
            } else {
                "Smart Downloads OFF"
            }
            if (enabled) {
                autoQueuedVideoIds.clear()
                autoOversizedVideoIds.clear()
                autoUnavailableVideoIds.clear()
                pendingManualSyncFeedback = true
                forceManualDownloadScan = true
                val firstDispatch = com.example.streamforge.ui.screens.ActiveWebViewController.triggerRecommendedScan(
                    enabled = true,
                    allowVideos = currentPrefs.autoDownloadVideos,
                    allowShorts = currentPrefs.autoDownloadShorts,
                )
                if (!firstDispatch) {
                    _videoCommandEvent.value = WebCommandEvent(id = System.nanoTime(), type = WebCommandType.SCAN_RECOMMENDED)
                }
            }
        }
    }

    fun downloadAllVideosOnCurrentPage() {
        syncSmartDownloadsNow()
    }

    fun setAutoDownloadWifiOnly(enabled: Boolean) {
        wifiPausedNotified = false
        viewModelScope.launch {
            prefsStore.setAutoDownloadWifiOnly(enabled)
            _statusBanner.value = if (enabled) "Smart Downloads: Wi-Fi only" else "Smart Downloads: Wi-Fi & Mobile Data"
        }
    }

    fun setAutoDownloadVideos(enabled: Boolean) {
        val prefs = preferences.value
        com.example.streamforge.ui.screens.ActiveWebViewController.syncAutoDownloadPrefs(
            enabled = prefs.autoOfflineDownloadEnabled && !prefs.offlineModeEnabled,
            allowVideos = enabled,
            allowShorts = prefs.autoDownloadShorts,
        )
        viewModelScope.launch {
            prefsStore.setAutoDownloadVideos(enabled)
            _statusBanner.value = if (enabled) "Auto-save long videos: ON" else "Auto-save long videos: OFF"
            if (enabled && prefs.autoOfflineDownloadEnabled && !prefs.offlineModeEnabled) {
                autoQueuedVideoIds.clear()
                com.example.streamforge.ui.screens.ActiveWebViewController.triggerRecommendedScan(
                    enabled = true,
                    allowVideos = true,
                    allowShorts = prefs.autoDownloadShorts,
                )
            }
        }
    }

    fun setAutoDownloadShorts(enabled: Boolean) {
        val prefs = preferences.value
        com.example.streamforge.ui.screens.ActiveWebViewController.syncAutoDownloadPrefs(
            enabled = prefs.autoOfflineDownloadEnabled && !prefs.offlineModeEnabled,
            allowVideos = prefs.autoDownloadVideos,
            allowShorts = enabled,
        )
        viewModelScope.launch {
            prefsStore.setAutoDownloadShorts(enabled)
            _statusBanner.value = if (enabled) "Auto-save Shorts: ON" else "Auto-save Shorts: OFF"
            if (enabled && prefs.autoOfflineDownloadEnabled && !prefs.offlineModeEnabled) {
                autoQueuedVideoIds.clear()
                com.example.streamforge.ui.screens.ActiveWebViewController.triggerRecommendedScan(
                    enabled = true,
                    allowVideos = prefs.autoDownloadVideos,
                    allowShorts = true,
                )
            }
        }
    }

    fun syncSmartDownloadsNow() {
        storageCapNotified = false
        wifiPausedNotified = false
        val prefs = preferences.value
        if (!prefs.autoOfflineDownloadEnabled) {
            setAutoOfflineDownloadEnabled(true)
            return
        }
        if (!isNetworkAllowedForAutoDownload()) {
            _statusBanner.value = "Connect to Wi-Fi or turn off 'Wi-Fi only' to download now"
            return
        }
        autoQueuedVideoIds.clear()
        autoOversizedVideoIds.clear()
        autoUnavailableVideoIds.clear()
        val activeUrl = _youtubeWebUrl.value
        if (InnerTube.isPlaylistOrChannelUrl(activeUrl)) {
            autoDownloadBatchFromQuery(activeUrl)
            return
        }
        pendingManualSyncFeedback = true
        forceManualDownloadScan = true
        val dispatched = com.example.streamforge.ui.screens.ActiveWebViewController.triggerRecommendedScan(
            enabled = true,
            allowVideos = prefs.autoDownloadVideos,
            allowShorts = prefs.autoDownloadShorts,
        )
        if (!dispatched) {
            _videoCommandEvent.value = WebCommandEvent(id = System.nanoTime(), type = WebCommandType.SCAN_RECOMMENDED)
        }
        _statusBanner.value = "Scanning page for videos & Shorts…"
    }

    fun setAutoDownloadQuality(quality: com.example.streamforge.model.DownloadQuality) {
        viewModelScope.launch {
            prefsStore.setAutoDownloadQuality(quality)
            _statusBanner.value = "Auto-download quality: ${quality.label}"
        }
    }

    fun setAutoDownloadStorageMode(mode: com.example.streamforge.model.StorageMode) {
        viewModelScope.launch {
            prefsStore.setAutoDownloadStorageMode(mode)
            _statusBanner.value = if (mode == com.example.streamforge.model.StorageMode.SMART) {
                "Smart Storage active (${preferences.value.smartStorageLimitMb} MB cap)"
            } else {
                "Custom Folder: ${preferences.value.customDownloadFolderLabel}"
            }
        }
    }

    fun setSmartStorageLimitMb(limitMb: Int) {
        storageCapNotified = false
        autoOversizedVideoIds.clear()
        viewModelScope.launch {
            prefsStore.setSmartStorageLimitMb(limitMb)
            if (limitMb > 0) {
                downloadManager.enforceSmartStorageCap(limitMb.toLong() * 1024L * 1024L)
                _statusBanner.value = "Smart Storage limit: ${if (limitMb >= 1024) "${limitMb / 1024} GB" else "$limitMb MB"} — fills with max videos that fit"
            } else {
                _statusBanner.value = "Smart Storage limit: Unlimited"
            }
        }
    }

    fun setCustomDownloadFolder(context: Context, uri: Uri) {
        val granted = runCatching {
            val flags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
            com.example.streamforge.download.StorageAccessHelper.hasPersistedFolderPermission(context, uri.toString())
        }.getOrDefault(false)
        if (!granted) {
            _statusBanner.value = "Folder access was not granted — choose a writable folder to save offline copies"
            return
        }
        val oldUri = preferences.value.customDownloadFolderUri
        if (!oldUri.isNullOrBlank() && oldUri != uri.toString()) {
            com.example.streamforge.download.StorageAccessHelper.revokePersistedFolderPermission(context, oldUri)
        }
        val label = uri.lastPathSegment?.substringAfterLast(':')?.ifBlank { "Custom Folder" } ?: "Custom Folder"
        viewModelScope.launch {
            prefsStore.setCustomDownloadFolder(uri.toString(), label)
            prefsStore.setAutoDownloadStorageMode(com.example.streamforge.model.StorageMode.CUSTOM)
            _statusBanner.value = "Folder permission granted: $label"
        }
    }

    fun revokeCustomDownloadFolder(context: Context) {
        val oldUri = preferences.value.customDownloadFolderUri
        com.example.streamforge.download.StorageAccessHelper.revokePersistedFolderPermission(context, oldUri)
        viewModelScope.launch {
            prefsStore.setCustomDownloadFolder("", "App Storage (default)")
            prefsStore.setAutoDownloadStorageMode(com.example.streamforge.model.StorageMode.SMART)
            _statusBanner.value = "Custom folder access removed — using Smart App Storage"
        }
    }

    fun hasCustomFolderPermission(context: Context): Boolean =
        com.example.streamforge.download.StorageAccessHelper.hasPersistedFolderPermission(
            context,
            preferences.value.customDownloadFolderUri,
        )

    fun getDeviceFreeStorageBytes(context: Context): Long =
        com.example.streamforge.download.StorageAccessHelper.getAvailableDeviceBytes(context)

    fun getDeviceTotalStorageBytes(context: Context): Long =
        com.example.streamforge.download.StorageAccessHelper.getTotalDeviceBytes(context)

    fun exportDownloadToDeviceDownloads(context: Context, item: DownloadItem) {
        val file = java.io.File(item.localPath)
        if (!file.exists()) {
            _statusBanner.value = "Offline file not found on disk"
            return
        }
        _statusBanner.value = "Saving copy to Downloads/AloneTube…"
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            com.example.streamforge.download.StorageAccessHelper
                .exportToPublicDownloads(context, file, item.title)
                .onSuccess { dest ->
                    _statusBanner.value = "Saved to $dest"
                }
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Could not export file"
                }
        }
    }

    fun clearAutoSavedOfflineFiles() {
        storageCapNotified = false
        autoQueuedVideoIds.clear()
        autoOversizedVideoIds.clear()
        autoUnavailableVideoIds.clear()
        val count = downloadManager.clearAutoSavedDownloads()
        _statusBanner.value = if (count > 0) {
            "Cleared $count auto-saved offline file(s)"
        } else {
            "No auto-saved offline files to clear"
        }
    }

    fun clearAllOfflineFiles() {
        storageCapNotified = false
        autoQueuedVideoIds.clear()
        autoOversizedVideoIds.clear()
        autoUnavailableVideoIds.clear()
        val count = downloadManager.clearAllCompletedDownloads()
        _statusBanner.value = if (count > 0) {
            "Cleared $count offline download(s)"
        } else {
            "No completed offline downloads to clear"
        }
    }

    fun getOfflineUsedBytes(): Long = downloadManager.getTotalUsedBytes()

    fun setMediaPlaying(playing: Boolean, isWatchOrShort: Boolean = false, isShort: Boolean = false) {
        _isMediaPlaying.value = playing
        _isWatchOrShortsPage.value = isWatchOrShort
        _isPlayingShort.value = isShort
    }

    fun setFocusMode(mode: com.example.streamforge.model.AppFocusMode) {
        viewModelScope.launch {
            prefsStore.setFocusMode(mode)
            val cats = com.example.streamforge.model.categoriesForMode(mode)
            val firstCat = cats.firstOrNull()
            when (mode) {
                com.example.streamforge.model.AppFocusMode.KIDS -> {
                    prefsStore.setBlockShorts(true)
                    prefsStore.setHideShortsNavbar(true)
                    prefsStore.setHideComments(true)
                    prefsStore.setHideAskAiButton(true)
                    prefsStore.setHideEndScreens(true)
                    prefsStore.setDisableAutoplay(true)
                    if (firstCat != null) {
                        prefsStore.setSelectedCategory(firstCat.id)
                        _youtubeWebUrl.value = firstCat.url
                        _youtubeReloadToken.value += 1
                    }
                    _statusBanner.value = "Kids Mode ON — safe categories, Shorts & comments hidden"
                }
                com.example.streamforge.model.AppFocusMode.STUDY -> {
                    prefsStore.setBlockShorts(true)
                    prefsStore.setHideShortsNavbar(true)
                    prefsStore.setHideHomeFeed(true)
                    prefsStore.setHideRelatedVideos(true)
                    prefsStore.setHideComments(true)
                    prefsStore.setHideEndScreens(true)
                    prefsStore.setHideMixPlaylist(true)
                    prefsStore.setDisableAutoplay(true)
                    if (firstCat != null) {
                        prefsStore.setSelectedCategory(firstCat.id)
                        _youtubeWebUrl.value = firstCat.url
                        _youtubeReloadToken.value += 1
                    }
                    _statusBanner.value = "Study Mode ON — distraction-free learning feed"
                }
                com.example.streamforge.model.AppFocusMode.STANDARD -> {
                    prefsStore.setHideHomeFeed(false)
                    prefsStore.setHideRelatedVideos(false)
                    prefsStore.setHideComments(false)
                    prefsStore.setHideShortsNavbar(false)
                    prefsStore.setSelectedCategory("all")
                    _youtubeWebUrl.value = "https://m.youtube.com"
                    _youtubeReloadToken.value += 1
                    _statusBanner.value = "Standard Mode active — all categories enabled"
                }
            }
            _youtubeMode.value = YouTubeMode.AD_FREE_WEB
            _selectedTab.value = MainTab.VIDEO
        }
    }

    fun selectCategory(preset: com.example.streamforge.model.CategoryPreset) {
        viewModelScope.launch {
            prefsStore.setSelectedCategory(preset.id)
            if (preset.id == "shorts") {
                prefsStore.setBlockShorts(false)
            }
            _youtubeWebUrl.value = preset.url
            _youtubeMode.value = YouTubeMode.AD_FREE_WEB
            _selectedTab.value = MainTab.VIDEO
            _youtubeReloadToken.value += 1
            _statusBanner.value = "Category: ${preset.label}"
        }
    }

    fun setPreferredMaxQuality(quality: VideoQualityCap) {
        viewModelScope.launch {
            prefsStore.setPreferredMaxQuality(quality)
            _statusBanner.value = "Preferred max quality: ${quality.label} (on available videos)"
        }
    }

    fun setUseExternalPlayer(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setUseExternalPlayer(enabled)
            _statusBanner.value = if (enabled) {
                "Videos will open in your external player"
            } else {
                "Videos will play inside AloneTube"
            }
        }
    }

    fun togglePlayerLock() {
        val next = !_isPlayerLocked.value
        _isPlayerLocked.value = next
        _statusBanner.value = if (next) "Screen locked — press Back or tap to unlock" else "Screen unlocked"
    }

    fun setPlayerLocked(locked: Boolean) {
        _isPlayerLocked.value = locked
    }

    fun setTextZoom(percent: Int) {
        viewModelScope.launch { prefsStore.setTextZoom(percent) }
    }

    fun setToolbarPosition(position: ToolbarPosition) {
        viewModelScope.launch { prefsStore.setToolbarPosition(position) }
    }

    fun toggleToolbarButton(action: ToolbarAction) {
        viewModelScope.launch {
            val current = preferences.value.toolbarButtons.toMutableList()
            if (current.contains(action)) {
                if (current.size > 2) current.remove(action)
                else {
                    _statusBanner.value = "Keep at least 2 buttons in the toolbar"
                    return@launch
                }
            } else {
                current.add(action)
            }
            prefsStore.setToolbarButtons(current)
        }
    }

    fun addBlockedKeyword(keyword: String) {
        viewModelScope.launch {
            if (prefsStore.addBlockedKeyword(keyword)) {
                _statusBanner.value = "Added '$keyword' to video blocklist"
            } else {
                _statusBanner.value = "Keyword empty or already blocked"
            }
        }
    }

    fun removeBlockedKeyword(keyword: String) {
        viewModelScope.launch { prefsStore.removeBlockedKeyword(keyword) }
    }

    fun sendWebCommand(type: WebCommandType) {
        val event = WebCommandEvent(id = System.nanoTime(), type = type)
        if (_selectedTab.value == MainTab.MUSIC) {
            _musicCommandEvent.value = event
        } else {
            _videoCommandEvent.value = event
        }
    }

    fun toggleVideoMusic() {
        _selectedTab.value = if (_selectedTab.value == MainTab.MUSIC) MainTab.VIDEO else MainTab.MUSIC
    }

    fun startSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            _sleepTimerMinutesLeft.value = null
            _statusBanner.value = "Sleep timer canceled"
            return
        }
        _sleepTimerMinutesLeft.value = minutes
        _statusBanner.value = "Sleep timer set for $minutes min"
        sleepTimerJob = viewModelScope.launch {
            var remaining = minutes
            while (remaining > 0) {
                delay(60_000L)
                remaining -= 1
                _sleepTimerMinutesLeft.value = if (remaining > 0) remaining else null
            }
            val pauseEvt = WebCommandEvent(id = System.nanoTime(), type = WebCommandType.PAUSE_MEDIA)
            _videoCommandEvent.value = pauseEvt
            _musicCommandEvent.value = pauseEvt
            _statusBanner.value = "Sleep timer finished — playback paused"
        }
    }

    fun exportBackupToUri(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val json = prefsStore.exportBackupJson()
                app.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                } ?: error("Could not open destination file")
            }.onSuccess {
                _statusBanner.value = "Backup exported successfully"
            }.onFailure { err ->
                _statusBanner.value = "Export failed: ${err.localizedMessage}"
            }
        }
    }

    fun importBackupFromUri(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val raw = app.contentResolver.openInputStream(uri)?.use { inp ->
                    inp.readBytes().toString(Charsets.UTF_8)
                } ?: error("Could not read backup file")
                prefsStore.importBackupJson(raw).getOrThrow()
            }.onSuccess { msg ->
                _statusBanner.value = msg
            }.onFailure { err ->
                _statusBanner.value = "Import failed: ${err.localizedMessage}"
            }
        }
    }

    fun saveCustomCss(css: String) {
        viewModelScope.launch {
            prefsStore.setCustomCss(css)
            _statusBanner.value = "Custom CSS applied to YouTube & Music"
        }
    }

    private suspend fun tryAutoDownloadViaCustomSites(
        rawUrl: String,
        vid: String,
        title: String,
        author: String,
        thumbnailUrl: String,
        durationSeconds: Long,
        isShort: Boolean,
        isAudioMode: Boolean,
        prefs: AppPreferences,
        batchIndex: Int,
        batchTotal: Int,
        safUri: Uri?,
    ): Boolean {
        val autoSites = customDownloadSites.value.filter { it.useForAuto }
        if (autoSites.isEmpty()) return false
        for (site in autoSites) {
            val targetUrl = resolveCustomSiteUrl(site, rawUrl) ?: continue
            val items = universalExtractor.extractFromUrl(targetUrl).getOrNull().orEmpty()
            val progressive = items.filterNot { it.isHls }
            val chosen = if (isAudioMode) {
                progressive.firstOrNull { it.isAudioOnly } ?: progressive.firstOrNull()
            } else {
                progressive.firstOrNull { !it.isAudioOnly } ?: progressive.firstOrNull()
            } ?: continue
            if (!SourceDetector.isSafeWebUrl(chosen.url)) continue
            val ext = when {
                chosen.isAudioOnly -> "m4a"
                chosen.url.contains(".webm", ignoreCase = true) -> "webm"
                else -> "mp4"
            }
            val formattedTitle = FileNameTemplate.format(
                template = prefs.fileNameTemplate,
                title = title.ifBlank { chosen.title.ifBlank { vid } },
                author = author,
                videoId = vid,
                index = batchIndex,
                totalCount = batchTotal,
                quality = chosen.formatLabel.ifBlank { site.name },
                extension = ext,
            )
            val enqueued = downloadManager.enqueue(
                rawUrl = chosen.url,
                title = formattedTitle,
                safTreeUri = safUri,
                isShort = isShort,
                isAutoSaved = true,
                qualityLabel = chosen.formatLabel.ifBlank { site.name },
                sourceUrl = rawUrl,
                thumbnailUrl = thumbnailUrl,
                channelName = author,
                durationSeconds = durationSeconds,
            )
            if (enqueued != null) return true
        }
        return false
    }

    fun resolveCustomSiteUrl(site: CustomDownloadSite, rawMediaUrl: String?): String? {
        val cleanMedia = rawMediaUrl?.trim().orEmpty()
        val videoId = if (cleanMedia.isNotBlank()) SourceDetector.detect(cleanMedia).videoId.orEmpty() else ""
        val encodedUrl = if (cleanMedia.isNotBlank() && SourceDetector.isSafeWebUrl(cleanMedia)) {
            URLEncoder.encode(cleanMedia, "UTF-8")
        } else {
            ""
        }
        val encodedId = if (videoId.isNotBlank()) URLEncoder.encode(videoId, "UTF-8") else ""
        val candidate = site.urlTemplate
            .replace("{url}", encodedUrl)
            .replace("{id}", encodedId)
            .trim()
        return candidate.takeIf { SourceDetector.isSafeWebUrl(it) }
    }

    fun addCustomDownloadSite(
        name: String,
        rawUrlTemplate: String,
        useForManual: Boolean = true,
        useForAuto: Boolean = false,
    ) {
        val trimmed = rawUrlTemplate.trim()
        if (trimmed.isBlank()) return
        val withScheme = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val probeUrl = withScheme
            .replace("{url}", "https://www.youtube.com/watch?v=dQw4w9WgXcQ")
            .replace("{id}", "dQw4w9WgXcQ")
        if (!SourceDetector.isSafeWebUrl(probeUrl)) {
            _statusBanner.value = "Enter a valid http(s):// website URL (supports {url} or {id})"
            return
        }
        val displayName = name.trim().take(40).ifEmpty {
            runCatching { Uri.parse(probeUrl).host?.removePrefix("www.").orEmpty() }
                .getOrDefault("Download Site")
                .ifBlank { "Download Site" }
        }
        viewModelScope.launch {
            prefsStore.addCustomDownloadSite(
                CustomDownloadSite(
                    id = UUID.randomUUID().toString(),
                    name = displayName,
                    urlTemplate = withScheme.take(300),
                    useForManual = useForManual,
                    useForAuto = useForAuto,
                ),
            )
            _statusBanner.value = "Saved download website: $displayName"
        }
    }

    fun updateCustomDownloadSiteFlags(
        id: String,
        useForManual: Boolean,
        useForAuto: Boolean,
    ) {
        viewModelScope.launch {
            prefsStore.updateCustomDownloadSiteFlags(id, useForManual, useForAuto)
        }
    }

    fun removeCustomDownloadSite(id: String) {
        viewModelScope.launch {
            prefsStore.removeCustomDownloadSite(id)
            _statusBanner.value = "Removed download website"
        }
    }

    fun openCustomDownloadSiteById(siteId: String, mediaUrl: String?) {
        val site = customDownloadSites.value.firstOrNull { it.id == siteId } ?: return
        openCustomDownloadSite(site, mediaUrl)
    }

    fun openCustomDownloadSite(site: CustomDownloadSite, currentMediaUrl: String? = null) {
        val target = resolveCustomSiteUrl(site, currentMediaUrl)
        if (target == null) {
            _statusBanner.value = "Blocked unsafe website URL"
            return
        }
        val cleanMedia = currentMediaUrl?.trim()?.takeIf { SourceDetector.isSafeWebUrl(it) }
        _customDownloadState.value = null
        _customSiteBrowserState.value = CustomSiteBrowserState(
            siteName = site.name,
            siteUrl = target,
            mediaUrl = cleanMedia,
        )
    }

    fun closeCustomSiteBrowser() {
        _customSiteBrowserState.value = null
    }

    fun downloadFromCustomBrowser(
        downloadUrl: String,
        suggestedFileName: String?,
        referer: String?,
        cookies: String?,
        userAgent: String?,
    ) {
        val trimmed = downloadUrl.trim()
        if (!SourceDetector.isSafeWebUrl(trimmed)) return
        val prefs = preferences.value
        val effectiveSaf = if (prefs.autoDownloadStorageMode == com.example.streamforge.model.StorageMode.CUSTOM) {
            prefs.customDownloadFolderUri?.let { Uri.parse(it) }
        } else null
        val item = downloadManager.enqueue(
            rawUrl = trimmed,
            title = suggestedFileName?.takeIf { it.isNotBlank() },
            safTreeUri = effectiveSaf,
            isShort = _customSiteBrowserState.value?.mediaUrl?.contains("/shorts/", ignoreCase = true) == true,
            isAutoSaved = false,
            qualityLabel = _customSiteBrowserState.value?.siteName ?: "Web",
            sourceUrl = _customSiteBrowserState.value?.mediaUrl ?: referer ?: trimmed,
            userAgent = userAgent?.takeIf { it.isNotBlank() },
            refererHeader = referer,
            cookieHeader = cookies,
        )
        _statusBanner.value = if (item != null) {
            "Started download: ${item.title}"
        } else {
            "Could not start download for that link"
        }
    }

    fun saveClipFetchConfig(
        baseUrl: String,
        format: String,
        quality: String,
        enabled: Boolean,
        autoDownload: Boolean,
        rawApiKey: String? = null,
    ) {
        val res = clipFetchClient.saveConfig(baseUrl, format, quality, enabled, autoDownload, rawApiKey)
        res.onSuccess { cleanUrl ->
            _clipFetchState.value = clipFetchClient.toUiState().copy(
                statusMessage = "Saved ClipFetch ($cleanUrl) — connecting…",
                lastError = null,
            )
            _statusBanner.value = "Saved ClipFetch server: $cleanUrl"
            refreshClipFetchFiles(silent = false)
        }.onFailure { err ->
            val msg = err.localizedMessage ?: "Invalid ClipFetch configuration"
            _clipFetchState.value = _clipFetchState.value.copy(lastError = msg, statusMessage = null)
            _statusBanner.value = msg
        }
    }

    fun clearClipFetchApiKey() {
        clipFetchClient.clearApiKey()
        _clipFetchState.value = _clipFetchState.value.copy(
            hasApiKey = false,
            maskedApiKey = "",
            statusMessage = "Cleared saved API Control Key",
            lastError = null,
        )
        _statusBanner.value = "ClipFetch API key cleared"
    }

    fun toggleClipFetchEnabled(enabled: Boolean) {
        clipFetchClient.setEnabled(enabled)
        _clipFetchState.value = _clipFetchState.value.copy(
            enabled = enabled,
            lastError = if (!enabled) null else _clipFetchState.value.lastError,
        )
        if (enabled) refreshClipFetchFiles(silent = true)
    }

    fun toggleClipFetchAutoDownload(enabled: Boolean) {
        clipFetchClient.setAutoDownloadEnabled(enabled)
        _clipFetchState.value = _clipFetchState.value.copy(autoDownloadEnabled = enabled)
        _statusBanner.value = if (enabled) {
            "ClipFetch auto-download enabled"
        } else {
            "ClipFetch auto-download paused"
        }
    }

    fun refreshClipFetchFiles(silent: Boolean = false) {
        if (!clipFetchClient.isEnabled()) return
        viewModelScope.launch {
            _clipFetchState.value = _clipFetchState.value.copy(isChecking = true, lastError = null)
            val statusRes = clipFetchClient.getStatus()
            val jobsRes = clipFetchClient.listJobs()
            val filesRes = clipFetchClient.listFiles()

            val anySuccess = statusRes.isSuccess || jobsRes.isSuccess || filesRes.isSuccess
            if (anySuccess) {
                val statusText = statusRes.getOrNull()?.summary ?: _clipFetchState.value.serverStatus ?: "Online"
                val jobs = jobsRes.getOrNull() ?: _clipFetchState.value.jobs
                val files = filesRes.getOrNull() ?: _clipFetchState.value.files
                val authErr = listOfNotNull(
                    statusRes.exceptionOrNull(),
                    jobsRes.exceptionOrNull(),
                    filesRes.exceptionOrNull(),
                ).firstOrNull { it.message?.contains("HTTP 401") == true || it.message?.contains("HTTP 403") == true }
                _clipFetchState.value = _clipFetchState.value.copy(
                    isChecking = false,
                    isConnected = true,
                    serverStatus = statusText,
                    jobs = jobs,
                    files = files,
                    statusMessage = "Connected • ${jobs.size} job${if (jobs.size == 1) "" else "s"} • ${files.size} file${if (files.size == 1) "" else "s"}",
                    lastError = authErr?.localizedMessage,
                )
                if (!silent) {
                    _statusBanner.value = "ClipFetch synced ($statusText)"
                }
            } else {
                val err = statusRes.exceptionOrNull()
                    ?: filesRes.exceptionOrNull()
                    ?: jobsRes.exceptionOrNull()
                val msg = err?.localizedMessage ?: "Could not reach ${clipFetchClient.getBaseUrl()}"
                _clipFetchState.value = _clipFetchState.value.copy(
                    isChecking = false,
                    isConnected = false,
                    serverStatus = null,
                    lastError = "Offline: $msg",
                )
                if (!silent) {
                    _statusBanner.value = "ClipFetch offline — check ${clipFetchClient.getBaseUrl()}"
                }
            }
        }
    }

    fun sendUrlToClipFetch(rawUrl: String) {
        val trimmed = rawUrl.trim()
        if (!SourceDetector.isSafeWebUrl(trimmed)) {
            _statusBanner.value = "Enter a valid YouTube URL"
            return
        }
        val normalized = SourceDetector.detect(trimmed).videoId?.let { "https://youtu.be/$it" } ?: trimmed
        viewModelScope.launch {
            _clipFetchState.value = _clipFetchState.value.copy(isSending = true, lastError = null, statusMessage = null)
            clipFetchClient.downloadYouTube(normalized)
                .onSuccess { out ->
                    _clipFetchState.value = _clipFetchState.value.copy(
                        isSending = false,
                        isConnected = true,
                        statusMessage = out.message,
                        lastError = null,
                    )
                    _statusBanner.value = out.message
                    refreshClipFetchFiles(silent = true)
                }
                .onFailure { err ->
                    val msg = err.localizedMessage ?: "ClipFetch request failed"
                    _clipFetchState.value = _clipFetchState.value.copy(
                        isSending = false,
                        isConnected = false,
                        lastError = msg,
                    )
                    _statusBanner.value = msg
                }
        }
    }

    fun sendClipFetchControl(action: String) {
        val cleanAction = action.trim()
        if (cleanAction.isEmpty()) return
        viewModelScope.launch {
            _clipFetchState.value = _clipFetchState.value.copy(isSending = true, lastError = null)
            clipFetchClient.sendControl(cleanAction)
                .onSuccess { msg ->
                    _clipFetchState.value = _clipFetchState.value.copy(
                        isSending = false,
                        isConnected = true,
                        statusMessage = msg,
                        lastError = null,
                    )
                    _statusBanner.value = msg
                    refreshClipFetchFiles(silent = true)
                }
                .onFailure { err ->
                    val msg = err.localizedMessage ?: "Control action failed"
                    _clipFetchState.value = _clipFetchState.value.copy(
                        isSending = false,
                        lastError = msg,
                    )
                    _statusBanner.value = msg
                }
        }
    }

    fun retryClipFetchJob(jobId: String) {
        viewModelScope.launch {
            _clipFetchState.value = _clipFetchState.value.copy(isSending = true, lastError = null)
            clipFetchClient.retryJob(jobId)
                .onSuccess { msg ->
                    _clipFetchState.value = _clipFetchState.value.copy(
                        isSending = false,
                        isConnected = true,
                        statusMessage = msg,
                        lastError = null,
                    )
                    _statusBanner.value = msg
                    refreshClipFetchFiles(silent = true)
                }
                .onFailure { err ->
                    val msg = err.localizedMessage ?: "Could not retry job"
                    _clipFetchState.value = _clipFetchState.value.copy(
                        isSending = false,
                        lastError = msg,
                    )
                    _statusBanner.value = msg
                }
        }
    }

    fun pullClipFetchFile(file: ClipFetchFile) {
        val url = clipFetchClient.buildFileDownloadUrl(file)
        if (url == null) {
            _statusBanner.value = "Invalid ClipFetch file URL"
            return
        }
        val prefs = preferences.value
        val effectiveSaf = if (prefs.autoDownloadStorageMode == com.example.streamforge.model.StorageMode.CUSTOM) {
            prefs.customDownloadFolderUri?.let { Uri.parse(it) }
        } else null
        val item = downloadManager.enqueue(
            rawUrl = url,
            title = file.name,
            safTreeUri = effectiveSaf,
            qualityLabel = "ClipFetch",
            sourceUrl = url,
            authorizationHeader = clipFetchClient.getAuthorizationHeader(),
        )
        _statusBanner.value = if (item != null) {
            "Pulling from ClipFetch: ${file.name}"
        } else {
            "Could not start download for ${file.name}"
        }
    }

    fun openInClipFetchApp(context: Context, rawUrl: String) {
        val trimmed = rawUrl.trim()
        if (!SourceDetector.isSafeWebUrl(trimmed)) {
            _statusBanner.value = "Enter a valid YouTube URL"
            return
        }
        val normalized = SourceDetector.detect(trimmed).videoId?.let { "https://youtu.be/$it" } ?: trimmed
        val deepLink = Uri.Builder()
            .scheme("clipfetch")
            .authority("download")
            .appendQueryParameter("url", normalized)
            .appendQueryParameter("format", clipFetchClient.getFormat())
            .appendQueryParameter("quality", clipFetchClient.getQuality())
            .build()
        val intent = Intent(Intent.ACTION_VIEW, deepLink).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
            _statusBanner.value = "Opened in ClipFetch"
        } catch (_: ActivityNotFoundException) {
            _statusBanner.value = "ClipFetch app isn’t installed or clipfetch:// is disabled"
        } catch (err: Exception) {
            _statusBanner.value = err.localizedMessage ?: "Could not open ClipFetch link"
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            prefsStore.clearHistory()
            _statusBanner.value = "History cleared"
        }
    }

    private fun recordHistory(
        title: String,
        url: String,
        type: SourceType,
        subtitle: String,
        artworkUrl: String = "",
    ) {
        viewModelScope.launch {
            prefsStore.recordHistory(
                HistoryEntry(
                    id = UUID.randomUUID().toString(),
                    title = title,
                    url = url,
                    sourceType = type,
                    subtitle = subtitle,
                    artworkUrl = artworkUrl,
                ),
            )
        }
    }

    private fun parseFormatHeight(label: String): Int {
        val match = Regex("(\\d{3,4})p").find(label.lowercase())
        return match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: when {
            label.contains("8k", ignoreCase = true) -> 4320
            label.contains("4k", ignoreCase = true) -> 2160
            label.contains("2k", ignoreCase = true) -> 1440
            else -> 0
        }
    }

    companion object {
        private fun buildWebSeedMagnet(name: String, hash: String, webSeedUrl: String): String {
            val dn = URLEncoder.encode(name, "UTF-8")
            val ws = URLEncoder.encode(webSeedUrl, "UTF-8")
            return "magnet:?xt=urn:btih:$hash&dn=$dn&tr=udp%3A%2F%2Ftracker.opentrackr.org%3A1337%2Fannounce&ws=$ws"
        }
    }
}
