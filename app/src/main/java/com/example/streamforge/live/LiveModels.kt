package com.example.streamforge.live

enum class LivePlatformPreset(
    val label: String,
    val defaultRtmpUrl: String,
    val studioHelpUrl: String,
    val requirementNote: String,
) {
    YOUTUBE(
        label = "YouTube Live",
        defaultRtmpUrl = "rtmp://a.rtmp.youtube.com/live2",
        studioHelpUrl = "https://studio.youtube.com",
        requirementNote = "Requires verified channel with Live Streaming enabled (up to 24h activation). Paste your Stream Key from YouTube Studio → Go Live.",
    ),
    TWITCH(
        label = "Twitch",
        defaultRtmpUrl = "rtmp://live.twitch.tv/app",
        studioHelpUrl = "https://dashboard.twitch.tv/settings/stream",
        requirementNote = "Paste your Primary Stream Key from Twitch Creator Dashboard → Settings → Stream.",
    ),
    KICK(
        label = "Kick",
        defaultRtmpUrl = "rtmps://fa723fc1b171.global-contribute.live-video.net/app",
        studioHelpUrl = "https://kick.com/dashboard/settings/stream",
        requirementNote = "Paste your RTMPS Stream Key from Kick Creator Dashboard → Settings → Stream URL and Key.",
    ),
    FACEBOOK(
        label = "Facebook Live",
        defaultRtmpUrl = "rtmps://live-api-s.facebook.com:443/rtmp/",
        studioHelpUrl = "https://www.facebook.com/live/producer",
        requirementNote = "Paste the persistent or session Stream Key from Facebook Live Producer.",
    ),
    CUSTOM(
        label = "Custom RTMP",
        defaultRtmpUrl = "",
        studioHelpUrl = "",
        requirementNote = "Enter any RTMP or RTMPS ingest URL and stream key provided by your streaming server.",
    ),
}

enum class LiveQualityPreset(
    val label: String,
    val shortLabel: String,
    val shortSide: Int,
    val longSide: Int,
    val fps: Int,
    val videoBitrateBps: Int,
    val audioBitrateBps: Int,
    val minUploadKbps: Int,
) {
    P1080_60(
        label = "1080p HD • 60 FPS (Gaming Pro)",
        shortLabel = "1080p60",
        shortSide = 1080,
        longSide = 1920,
        fps = 60,
        videoBitrateBps = 6_500_000,
        audioBitrateBps = 128_000,
        minUploadKbps = 8_000,
    ),
    P1080_30(
        label = "1080p HD • 30 FPS (Sharp)",
        shortLabel = "1080p30",
        shortSide = 1080,
        longSide = 1920,
        fps = 30,
        videoBitrateBps = 4_500_000,
        audioBitrateBps = 128_000,
        minUploadKbps = 5_500,
    ),
    P720_60(
        label = "720p • 60 FPS (Smooth Gaming)",
        shortLabel = "720p60",
        shortSide = 720,
        longSide = 1280,
        fps = 60,
        videoBitrateBps = 4_000_000,
        audioBitrateBps = 128_000,
        minUploadKbps = 5_000,
    ),
    P720_30(
        label = "720p • 30 FPS (Balanced)",
        shortLabel = "720p30",
        shortSide = 720,
        longSide = 1280,
        fps = 30,
        videoBitrateBps = 2_500_000,
        audioBitrateBps = 96_000,
        minUploadKbps = 3_200,
    ),
    P480_30(
        label = "480p • 30 FPS (Data Saver)",
        shortLabel = "480p30",
        shortSide = 480,
        longSide = 854,
        fps = 30,
        videoBitrateBps = 1_200_000,
        audioBitrateBps = 96_000,
        minUploadKbps = 1_600,
    ),
}

enum class LiveOrientation(val label: String) {
    LANDSCAPE("Landscape (16:9 Gaming)"),
    PORTRAIT("Portrait (9:16 Vertical)"),
}

enum class LiveBroadcastMode(val label: String) {
    RTMP_LIVE("Go Live (RTMP/RTMPS)"),
    LOCAL_RECORD("Screen Record Only (MP4)"),
}

enum class LiveStatus {
    IDLE,
    CONNECTING,
    LIVE,
    PAUSED,
    STOPPING,
    ERROR,
}

data class LiveStreamConfig(
    val title: String = "Gaming Live Stream",
    val category: String = "Gaming",
    val platform: LivePlatformPreset = LivePlatformPreset.YOUTUBE,
    val rtmpUrl: String = LivePlatformPreset.YOUTUBE.defaultRtmpUrl,
    val streamKey: String = "",
    val quality: LiveQualityPreset = LiveQualityPreset.P720_60,
    val orientation: LiveOrientation = LiveOrientation.LANDSCAPE,
    val mode: LiveBroadcastMode = LiveBroadcastMode.RTMP_LIVE,
    val micEnabled: Boolean = true,
    val saveLocalCopy: Boolean = true,
    val shieldAutoMuteMic: Boolean = true,
    val autoReconnect: Boolean = true,
    val countdownEnabled: Boolean = true,
) {
    fun resolvedWidth(): Int =
        if (orientation == LiveOrientation.LANDSCAPE) quality.longSide else quality.shortSide

    fun resolvedHeight(): Int =
        if (orientation == LiveOrientation.LANDSCAPE) quality.shortSide else quality.longSide
}

data class LiveTelemetry(
    val status: LiveStatus = LiveStatus.IDLE,
    val mode: LiveBroadcastMode = LiveBroadcastMode.RTMP_LIVE,
    val title: String = "",
    val elapsedSeconds: Long = 0L,
    val bitrateKbps: Int = 0,
    val fps: Int = 0,
    val bytesSent: Long = 0L,
    val framesSent: Long = 0L,
    val droppedFrames: Long = 0L,
    val micMuted: Boolean = false,
    val shieldActive: Boolean = false,
    val statusMessage: String = "Ready to go live",
    val errorMessage: String? = null,
    val lastRecordingPath: String? = null,
)

data class LiveCriterion(
    val id: String,
    val label: String,
    val detail: String,
    val passed: Boolean,
    val required: Boolean = true,
    val actionLabel: String? = null,
)

val LIVE_CATEGORIES = listOf(
    "Gaming",
    "Esports",
    "Just Chatting",
    "Music",
    "Tutorial",
    "IRL",
    "Sports",
)
