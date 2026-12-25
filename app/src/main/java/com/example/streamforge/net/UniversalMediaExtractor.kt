package com.example.streamforge.net

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.URI
import java.util.Locale

data class DiscoveredMediaLink(
    val url: String,
    val title: String,
    val formatLabel: String,
    val isAudioOnly: Boolean = false,
    val isHls: Boolean = false,
)

/**
 * Fetches any public HTTP(S) webpage through the app's proxy-equipped OkHttpClient and extracts
 * downloadable direct video/audio streams plus HLS (.m3u8) streams while skipping ads and
 * rejecting loopback/private network destinations.
 */
class UniversalMediaExtractor(
    private val httpClient: OkHttpClient,
    private val adBlockInterceptor: AdBlockInterceptor,
) {
    companion object {
        private const val MAX_HTML_BYTES = 2 * 1024 * 1024
        private const val MAX_RESULTS = 50
        private const val BROWSER_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        private val VIDEO_EXTS = setOf("mp4", "webm", "m4v", "mov", "mkv", "avi", "3gp")
        private val AUDIO_EXTS = setOf("m4a", "mp3", "wav", "ogg", "opus", "aac", "flac")
        private val STREAM_EXTS = setOf("m3u8", "mpd")

        private val META_TAG_REGEX = Regex(
            pattern = """<meta\b[^>]*?(?:property|name)\s*=\s*["'](?:og:video|og:video:url|og:video:secure_url|og:audio|twitter:player:stream)["'][^>]*?content\s*=\s*["']([^"']+)["'][^>]*>""",
            options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        private val META_TAG_REV_REGEX = Regex(
            pattern = """<meta\b[^>]*?content\s*=\s*["']([^"']+)["'][^>]*?(?:property|name)\s*=\s*["'](?:og:video|og:video:url|og:video:secure_url|og:audio|twitter:player:stream)["'][^>]*>""",
            options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        private val MEDIA_SRC_REGEX = Regex(
            pattern = """<(?:video|source|audio)\b[^>]*?\b(?:src|data-src)\s*=\s*["']([^"']+)["']""",
            options = setOf(RegexOption.IGNORE_CASE),
        )
        private val RAW_MEDIA_URL_REGEX = Regex(
            pattern = """https?(?:\\?:/){2}[A-Za-z0-9._~:/?#\[\]@!$&'()*+,;=%\\-]+\.(?:mp4|webm|m4v|mov|mkv|m4a|mp3|ogg|opus|aac|flac|m3u8|mpd)(?:\?[A-Za-z0-9._~:/?#\[\]@!$&'()*+,;=%\\-]*)?""",
            options = setOf(RegexOption.IGNORE_CASE),
        )
        private val TITLE_REGEX = Regex(
            pattern = """<title[^>]*>(.*?)</title>""",
            options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )

        fun isDirectMediaUrl(rawUrl: String): Boolean {
            val ext = extensionOf(rawUrl)
            return ext in VIDEO_EXTS || ext in AUDIO_EXTS
        }

        fun isHlsOrDashUrl(rawUrl: String): Boolean = extensionOf(rawUrl) in STREAM_EXTS

        fun extensionOf(rawUrl: String): String {
            val path = rawUrl.substringBefore('#').substringBefore('?')
            return path.substringAfterLast('.', "").lowercase(Locale.ROOT)
        }
    }

    suspend fun extractFromUrl(rawUrl: String): Result<List<DiscoveredMediaLink>> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = rawUrl.trim()
            if (!SourceDetector.isSafeWebUrl(trimmed)) {
                error("Enter a valid http:// or https:// link")
            }
            if (!isPublicExternalHost(trimmed)) {
                error("Private or local network URLs are not allowed")
            }

            if (isDirectMediaUrl(trimmed) || isHlsOrDashUrl(trimmed)) {
                val ext = extensionOf(trimmed)
                return@runCatching listOf(
                    DiscoveredMediaLink(
                        url = trimmed,
                        title = deriveTitle(trimmed, ""),
                        formatLabel = ext.uppercase(Locale.ROOT).ifBlank { "MEDIA" },
                        isAudioOnly = ext in AUDIO_EXTS,
                        isHls = ext in STREAM_EXTS,
                    ),
                )
            }

            val req = Request.Builder()
                .url(trimmed)
                .header("User-Agent", BROWSER_UA)
                .header("Accept", "text/html,application/xhtml+xml,video/*,audio/*,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()

            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    error("Website returned HTTP ${res.code}")
                }
                val finalUrl = res.request.url.toString()
                if (!SourceDetector.isSafeWebUrl(finalUrl) || !isPublicExternalHost(finalUrl)) {
                    error("Redirected to a blocked or private network URL")
                }
                val contentType = res.header("Content-Type").orEmpty().lowercase(Locale.ROOT)

                if (contentType.startsWith("video/") || contentType.startsWith("audio/")) {
                    val isAudio = contentType.startsWith("audio/")
                    val ext = extensionOf(finalUrl).ifBlank {
                        when {
                            contentType.contains("webm") -> "webm"
                            contentType.contains("mpeg") && isAudio -> "mp3"
                            isAudio -> "m4a"
                            else -> "mp4"
                        }
                    }
                    return@runCatching listOf(
                        DiscoveredMediaLink(
                            url = finalUrl,
                            title = deriveTitle(finalUrl, ""),
                            formatLabel = ext.uppercase(Locale.ROOT),
                            isAudioOnly = isAudio,
                        ),
                    )
                }

                if (contentType.contains("mpegurl") || contentType.contains("dash+xml")) {
                    val label = if (contentType.contains("dash")) "MPD" else "HLS"
                    return@runCatching listOf(
                        DiscoveredMediaLink(
                            url = finalUrl,
                            title = deriveTitle(finalUrl, ""),
                            formatLabel = label,
                            isHls = true,
                        ),
                    )
                }

                val body = res.body ?: error("Website returned an empty page")
                val bytes = readBoundedBytes(body.byteStream(), MAX_HTML_BYTES)
                val html = String(bytes, Charsets.UTF_8)
                val pageTitle = TITLE_REGEX.find(html)?.groupValues?.getOrNull(1)
                    ?.replace(Regex("<[^>]+>"), " ")
                    ?.replace(Regex("\\s+"), " ")
                    ?.trim()
                    ?.take(72)
                    .orEmpty()

                val found = LinkedHashMap<String, DiscoveredMediaLink>()

                fun addCandidate(rawCandidate: String) {
                    if (found.size >= MAX_RESULTS) return
                    val unescaped = rawCandidate
                        .replace("\\/", "/")
                        .replace("\\u0026", "&")
                        .replace("\\u003d", "=")
                        .replace("&amp;", "&")
                        .trim()
                    if (unescaped.isEmpty() || unescaped.startsWith("blob:") || unescaped.startsWith("data:")) return
                    val resolved = resolveUrl(finalUrl, unescaped) ?: return
                    if (!SourceDetector.isSafeWebUrl(resolved)) return
                    if (!isPublicExternalHost(resolved)) return
                    val (blocked, _) = adBlockInterceptor.inspectUrl(resolved)
                    if (blocked) return
                    val ext = extensionOf(resolved)
                    val isVideo = ext in VIDEO_EXTS
                    val isAudio = ext in AUDIO_EXTS
                    val isStream = ext in STREAM_EXTS
                    if (!isVideo && !isAudio && !isStream) return
                    if (resolved in found) return

                    val label = when {
                        isStream -> if (ext == "mpd") "DASH" else "HLS"
                        ext.isNotBlank() -> ext.uppercase(Locale.ROOT)
                        else -> "MEDIA"
                    }
                    found[resolved] = DiscoveredMediaLink(
                        url = resolved,
                        title = deriveTitle(resolved, pageTitle),
                        formatLabel = label,
                        isAudioOnly = isAudio,
                        isHls = isStream,
                    )
                }

                META_TAG_REGEX.findAll(html).forEach { addCandidate(it.groupValues[1]) }
                META_TAG_REV_REGEX.findAll(html).forEach { addCandidate(it.groupValues[1]) }
                MEDIA_SRC_REGEX.findAll(html).forEach { addCandidate(it.groupValues[1]) }
                RAW_MEDIA_URL_REGEX.findAll(html).forEach { addCandidate(it.value) }

                found.values.toList()
            }
        }
    }

    private fun readBoundedBytes(stream: java.io.InputStream, maxBytes: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        stream.use { input ->
            while (total < maxBytes) {
                val read = input.read(buf, 0, minOf(buf.size, maxBytes - total))
                if (read <= 0) break
                out.write(buf, 0, read)
                total += read
            }
        }
        return out.toByteArray()
    }

    private fun resolveUrl(baseUrl: String, candidate: String): String? =
        runCatching {
            val base = URI(baseUrl)
            val resolved = if (candidate.startsWith("//")) "${base.scheme}:$candidate" else candidate
            base.resolve(resolved).toString().substringBefore('#')
        }.getOrNull()

    private fun deriveTitle(url: String, pageTitle: String): String {
        val segment = runCatching { Uri.parse(url).lastPathSegment.orEmpty() }.getOrDefault("")
            .substringBefore('?')
            .replace(Regex("[^A-Za-z0-9._ -]"), "_")
            .trim()
        val ext = extensionOf(url).ifBlank { "mp4" }
        val stem = when {
            pageTitle.isNotBlank() -> pageTitle.replace(Regex("[^A-Za-z0-9._ -]"), "_").trim().take(52)
            segment.isNotBlank() -> segment.substringBeforeLast('.').take(52)
            else -> "web_media"
        }.ifBlank { "web_media" }
        return if (ext in STREAM_EXTS) stem else "$stem.$ext"
    }

    private fun isPublicExternalHost(rawUrl: String): Boolean {
        val host = runCatching { URI(rawUrl).host?.lowercase(Locale.ROOT).orEmpty() }.getOrDefault("")
        if (host.isBlank()) return false
        if (host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "0.0.0.0") return false
        if (host.endsWith(".local") || host.endsWith(".internal")) return false
        // Fast literal private IP check (without DNS lookup blocking UI/leaking DNS)
        if (host.startsWith("10.") || host.startsWith("127.") || host.startsWith("169.254.") || host.startsWith("192.168.")) {
            return false
        }
        if (host.startsWith("172.")) {
            val second = host.split('.').getOrNull(1)?.toIntOrNull()
            if (second != null && second in 16..31) return false
        }
        if (Regex("^\\d+\\.\\d+\\.\\d+\\.\\d+$").matches(host)) {
            val addr = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return false
            if (addr.isLoopbackAddress || addr.isLinkLocalAddress || addr.isSiteLocalAddress || addr.isAnyLocalAddress) {
                return false
            }
        }
        return true
    }
}
