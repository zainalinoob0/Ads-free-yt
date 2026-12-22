package com.example.streamforge.model

enum class SourceType {
    MAGNET,
    TORRENT_FILE,
    YOUTUBE,
    DIRECT_HTTP,
    PLUGIN_SCHEME,
    UNKNOWN,
}

data class DetectedSource(
    val rawInput: String,
    val type: SourceType,
    val normalizedValue: String,
    val displayHint: String,
    val videoId: String? = null,
    val infoHash: String? = null,
)

data class MediaLaunchRequest(
    val url: String,
    val title: String,
    val subtitle: String = "",
    val artworkUrl: String = "",
    val sourceLabel: String = "Stream",
    val videoId: String? = null,
    val isLocalTorrent: Boolean = false,
)

data class VideoFormat(
    val itag: Int,
    val mimeType: String,
    val qualityLabel: String,
    val bitrate: Int,
    val url: String,
    val hasVideo: Boolean,
    val hasAudio: Boolean,
    val contentLengthBytes: Long?,
    val clientUserAgent: String? = null,
)

data class SponsorSegment(
    val category: String,
    val startMs: Long,
    val endMs: Long,
)

data class VideoInfo(
    val videoId: String,
    val title: String,
    val channelName: String,
    val viewCountText: String,
    val durationText: String,
    val durationSeconds: Long,
    val thumbnailUrl: String,
    val description: String = "",
    val formats: List<VideoFormat> = emptyList(),
    val sponsorSegments: List<SponsorSegment> = emptyList(),
    val playabilityStatus: String = "OK",
    val playabilityReason: String? = null,
    val watchUrl: String = "https://www.youtube.com/watch?v=$videoId",
)

enum class PieceState {
    MISSING,
    FETCHING,
    READY,
}

enum class TorrentStatus {
    CHECKING_PEERS,
    RESOLVING_METADATA,
    STREAMING_WEBSEED,
    DOWNLOADING,
    PAUSED,
    AWAITING_LIBTORRENT_PEERS,
    COMPLETED,
    ERROR,
}

data class TorrentFileEntry(
    val name: String,
    val sizeBytes: Long,
)

data class TorrentItem(
    val id: String,
    val infoHash: String,
    val name: String,
    val magnetOrSource: String,
    val status: TorrentStatus,
    val statusMessage: String,
    val totalSizeBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val seeders: Int = 0,
    val leechers: Int = 0,
    val trackers: List<String> = emptyList(),
    val webSeeds: List<String> = emptyList(),
    val files: List<TorrentFileEntry> = emptyList(),
    val pieceCount: Int = 48,
    val pieceLengthBytes: Long = 0L,
    val pieceStates: List<PieceState> = List(48) { PieceState.MISSING },
    val prefetchHeadPiece: Int = 0,
    val localStreamUrl: String? = null,
    val addedAtMs: Long = System.currentTimeMillis(),
)

enum class DownloadScheme {
    HTTP,
    TORRENT,
    PLUGIN,
}

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELED,
}

data class DownloadItem(
    val id: String,
    val title: String,
    val url: String,
    val scheme: DownloadScheme,
    val status: DownloadStatus,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val speedBytesPerSec: Long = 0L,
    val localPath: String = "",
    val safTreeUri: String? = null,
    val etag: String? = null,
    val errorMessage: String? = null,
    val supportsResume: Boolean = false,
    val isShort: Boolean = false,
    val isAutoSaved: Boolean = false,
    val qualityLabel: String = "",
    val sourceUrl: String = "",
    val userAgent: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
)

data class PluginRuleRewrite(
    val matchPattern: String,
    val replaceWith: String,
    val label: String = "",
)

data class PluginInfo(
    val id: String,
    val name: String,
    val version: String,
    val author: String = "Community",
    val description: String = "",
    val entryFile: String = "main.json",
    val hooks: List<String> = emptyList(),
    val enabled: Boolean = true,
    val isBuiltInSample: Boolean = false,
    val blockRules: List<String> = emptyList(),
    val resolveRewrites: List<PluginRuleRewrite> = emptyList(),
    val downloadSchemes: List<String> = emptyList(),
    val scriptPreview: String = "",
    val installDirPath: String = "",
    val installedAtMs: Long = System.currentTimeMillis(),
)

data class AdBlockEvent(
    val url: String,
    val host: String,
    val reason: String,
    val blocked: Boolean,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class AdBlockStats(
    val enabled: Boolean = true,
    val htmlScriptStripEnabled: Boolean = true,
    val loadedHostCount: Int = 0,
    val customRuleCount: Int = 0,
    val blockedCount: Int = 0,
    val allowedCount: Int = 0,
    val recentEvents: List<AdBlockEvent> = emptyList(),
)

enum class AccountProvider {
    GOOGLE_OAUTH,
    YOUTUBE_WEB,
    LOCAL_PROFILE,
}

data class AuthAccount(
    val id: String = java.util.UUID.randomUUID().toString(),
    val idTokenPreview: String = "",
    val email: String,
    val displayName: String,
    val photoUrl: String? = null,
    val provider: AccountProvider = AccountProvider.GOOGLE_OAUTH,
    val isActive: Boolean = false,
    val scopes: List<String> = listOf("openid", "email", "profile"),
    val signedInAtMs: Long = System.currentTimeMillis(),
)

data class HistoryEntry(
    val id: String,
    val title: String,
    val url: String,
    val sourceType: SourceType,
    val subtitle: String = "",
    val artworkUrl: String = "",
    val timestampMs: Long = System.currentTimeMillis(),
)

data class CuratedSampleStream(
    val id: String,
    val title: String,
    val creator: String,
    val duration: String,
    val badge: String,
    val url: String,
    val isTorrentDemo: Boolean = false,
    val magnetOrSource: String? = null,
    val description: String = "",
)

data class RssChannel(
    val id: String,
    val name: String,
    val channelId: String,
    val feedUrl: String,
    val addedAtMs: Long = System.currentTimeMillis(),
)

data class RssVideoItem(
    val videoId: String,
    val title: String,
    val channelName: String,
    val publishedText: String,
    val thumbnailUrl: String,
    val watchUrl: String,
)

data class CustomDownloadSite(
    val id: String,
    val name: String,
    val urlTemplate: String,
    val addedAtMs: Long = System.currentTimeMillis(),
)

enum class ToolbarPosition(val label: String) {
    TOP("Top"),
    BOTTOM("Bottom"),
}

enum class ToolbarAction(val label: String, val group: String) {
    LIBRARY("Library", "Core"),
    FEEDS("Channels feed", "Core"),
    SWITCH_YT_MUSIC("YouTube / Music", "Core"),
    DOWNLOADS("Downloads", "Core"),
    SETTINGS("Settings", "Core"),
    TORRENT("Torrents", "Custom"),
    PLUGINS("Plugins", "Custom"),
    ADBLOCK("AdBlock", "Custom"),
    INNERTUBE("InnerTube API", "Custom"),
    ACCOUNTS("Accounts", "Custom"),
    BACK("Back", "Browser"),
    FORWARD("Forward", "Browser"),
    RELOAD("Reload", "Browser"),
    HOME("Home", "Browser"),
    DESKTOP("Desktop site", "Browser"),
    OPEN_URL("Open URL", "Browser"),
    SHARE("Share", "Browser"),
    SLEEP_TIMER("Sleep timer", "Player"),
}

val DEFAULT_TOOLBAR_BUTTONS: List<ToolbarAction> = listOf(
    ToolbarAction.LIBRARY,
    ToolbarAction.FEEDS,
    ToolbarAction.SWITCH_YT_MUSIC,
    ToolbarAction.DOWNLOADS,
    ToolbarAction.SETTINGS,
)

enum class VideoQualityCap(val label: String, val ytQualityKey: String, val maxHeight: Int) {
    AUTO("Auto", "auto", 0),
    HD720("720p", "hd720", 720),
    HD1080("1080p", "hd1080", 1080),
    HD1440("1440p", "hd1440", 1440),
    UHD4K("4K", "hd2160", 2160),
    UHD8K("8K Max", "highres", 4320),
}

enum class StorageMode(val label: String) {
    SMART("Smart Storage"),
    CUSTOM("Custom Folder"),
}

enum class DownloadQuality(val label: String, val maxHeight: Int, val audioOnly: Boolean = false) {
    AUDIO_ONLY("Audio", 0, audioOnly = true),
    SD360("360p", 360),
    SD480("480p", 480),
    HD720("720p", 720),
    HD1080("1080p", 1080),
    QHD1440("2K", 1440),
    UHD4K("4K", 2160),
}

data class AppPreferences(
    val darkTheme: Boolean = true,
    // Content & Ad Shield
    val sponsorSkipEnabled: Boolean = true,
    val adBlockEnabled: Boolean = true,
    val htmlStripEnabled: Boolean = true,
    val blockedKeywords: List<String> = emptyList(),
    // Distraction-Free
    val blockShortsEnabled: Boolean = true,
    val hideShortsNavbar: Boolean = false,
    val hideHomeFeed: Boolean = false,
    val hideRelatedVideos: Boolean = false,
    val hideEndScreens: Boolean = true,
    val hideMixPlaylist: Boolean = false,
    val hideCommunityPosts: Boolean = true,
    val hideAskAiButton: Boolean = false,
    val hideCommentsEnabled: Boolean = false,
    // Playback & Display
    val disableAutoplay: Boolean = true,
    val backgroundPlayEnabled: Boolean = true,
    val pipEnabled: Boolean = true,
    val offlineModeEnabled: Boolean = false,
    val autoOfflineDownloadEnabled: Boolean = false,
    val autoDownloadQuality: DownloadQuality = DownloadQuality.HD720,
    val autoDownloadStorageMode: StorageMode = StorageMode.SMART,
    val smartStorageLimitMb: Int = 1024,
    val customDownloadFolderUri: String? = null,
    val customDownloadFolderLabel: String = "App Storage",
    val preferredMaxQuality: VideoQualityCap = VideoQualityCap.UHD8K,
    val desktopSite: Boolean = false,
    val textZoomPercent: Int = 100,
    // Toolbar & Styling
    val toolbarPosition: ToolbarPosition = ToolbarPosition.BOTTOM,
    val toolbarButtons: List<ToolbarAction> = DEFAULT_TOOLBAR_BUTTONS,
    val customCss: String = "",
)

sealed class UiResult<out T> {
    data object Idle : UiResult<Nothing>()
    data object Loading : UiResult<Nothing>()
    data class Success<T>(val data: T) : UiResult<T>()
    data class Error(val message: String) : UiResult<Nothing>()
}
