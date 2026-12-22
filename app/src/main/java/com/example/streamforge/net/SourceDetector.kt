package com.example.streamforge.net

import android.net.Uri
import com.example.streamforge.model.DetectedSource
import com.example.streamforge.model.SourceType

object SourceDetector {

    private val YT_ID_REGEX = Regex(
        pattern = "(?:youtube\\.com/(?:watch\\?.*?v=|embed/|shorts/|live/)|youtu\\.be/)([A-Za-z0-9_-]{11})",
        option = RegexOption.IGNORE_CASE,
    )

    private val BTIH_REGEX = Regex(
        pattern = "urn:btih:([A-Fa-f0-9]{40}|[A-Za-z2-7]{32})",
        option = RegexOption.IGNORE_CASE,
    )

    fun detect(raw: String): DetectedSource {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return DetectedSource(raw, SourceType.UNKNOWN, "", "Enter a magnet, YouTube URL, or HTTP link")
        }

        if (trimmed.startsWith("magnet:", ignoreCase = true)) {
            val hash = BTIH_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.lowercase()
            return DetectedSource(
                rawInput = trimmed,
                type = SourceType.MAGNET,
                normalizedValue = trimmed,
                displayHint = if (hash != null) "Torrent • ${hash.take(10)}…" else "Magnet link",
                infoHash = hash,
            )
        }

        if (trimmed.startsWith("plugin://", ignoreCase = true)) {
            return DetectedSource(
                rawInput = trimmed,
                type = SourceType.PLUGIN_SCHEME,
                normalizedValue = trimmed,
                displayHint = "Plugin scheme route",
            )
        }

        val ytMatch = YT_ID_REGEX.find(trimmed)
        if (ytMatch != null) {
            val videoId = ytMatch.groupValues[1]
            return DetectedSource(
                rawInput = trimmed,
                type = SourceType.YOUTUBE,
                normalizedValue = "https://www.youtube.com/watch?v=$videoId",
                displayHint = "YouTube • $videoId",
                videoId = videoId,
            )
        }

        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            val host = runCatching { Uri.parse(trimmed).host.orEmpty() }.getOrDefault("")
            val isTorrentUrl = trimmed.substringBefore('?').endsWith(".torrent", ignoreCase = true)
            return if (isTorrentUrl) {
                DetectedSource(
                    rawInput = trimmed,
                    type = SourceType.TORRENT_FILE,
                    normalizedValue = trimmed,
                    displayHint = "Torrent file • $host",
                )
            } else {
                DetectedSource(
                    rawInput = trimmed,
                    type = SourceType.DIRECT_HTTP,
                    normalizedValue = trimmed,
                    displayHint = if (host.isNotBlank()) "Direct stream • $host" else "Direct HTTP(S)",
                )
            }
        }

        return DetectedSource(
            rawInput = trimmed,
            type = SourceType.UNKNOWN,
            normalizedValue = trimmed,
            displayHint = "Search YouTube or paste a valid URL",
        )
    }

    fun isSafeWebUrl(url: String): Boolean {
        val scheme = runCatching { Uri.parse(url.trim()).scheme?.lowercase() }.getOrNull()
        return scheme == "https" || scheme == "http"
    }

    fun isSafePlaybackUrl(url: String): Boolean {
        val parsed = runCatching { Uri.parse(url.trim()) }.getOrNull() ?: return false
        val scheme = parsed.scheme?.lowercase() ?: return false
        return scheme == "https" || scheme == "http" || scheme == "content" || scheme == "file"
    }
}
