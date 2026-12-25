package com.example.streamforge.net

import com.example.streamforge.model.CaptionTrack
import com.example.streamforge.model.SponsorSegment
import com.example.streamforge.model.VideoFormat
import com.example.streamforge.model.VideoInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class BatchResolveResult(
    val sourceTitle: String,
    val sourceKind: String,
    val items: List<VideoInfo>,
)

/**
 * YouTube InnerTube API client routed through the shared AdBlockInterceptor-equipped OkHttpClient.
 * Supports /youtubei/v1/player metadata + direct stream extraction, /youtubei/v1/search,
 * playlist/channel /youtubei/v1/browse batch lookup, SRT caption extraction,
 * and SponsorBlock skip segment lookup.
 */
class InnerTube(
    private val httpClient: OkHttpClient,
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val userAgent = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    private val resolveHttpClient: OkHttpClient = httpClient.newBuilder()
        .connectTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    companion object {
        const val ANDROID_USER_AGENT = "com.google.android.youtube/20.10.38 (Linux; U; Android 14)"
        const val ANDROID_VR_USER_AGENT = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        const val IOS_USER_AGENT = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"

        private const val MAX_CAPTION_BYTES = 2 * 1024 * 1024
        private val PLAYLIST_ID_REGEX = Regex("[?&]list=([A-Za-z0-9_-]{10,})", RegexOption.IGNORE_CASE)
        private val CHANNEL_ID_REGEX = Regex("youtube\\.com/channel/(UC[A-Za-z0-9_-]{20,})", RegexOption.IGNORE_CASE)
        private val CHANNEL_HANDLE_REGEX = Regex("youtube\\.com/(@[A-Za-z0-9._-]+|c/[A-Za-z0-9._-]+|user/[A-Za-z0-9._-]+)", RegexOption.IGNORE_CASE)

        @Volatile
        var lastActiveUserAgent: String = ANDROID_VR_USER_AGENT

        val fallbackUserAgents = listOf(
            ANDROID_VR_USER_AGENT,
            ANDROID_USER_AGENT,
            IOS_USER_AGENT,
        )

        fun extractPlaylistId(rawUrl: String): String? =
            PLAYLIST_ID_REGEX.find(rawUrl.trim())?.groupValues?.getOrNull(1)

        fun extractChannelId(rawUrl: String): String? =
            CHANNEL_ID_REGEX.find(rawUrl.trim())?.groupValues?.getOrNull(1)

        fun isPlaylistOrChannelUrl(rawUrl: String): Boolean {
            val trimmed = rawUrl.trim()
            if (trimmed.contains("youtube.com/playlist?", ignoreCase = true)) return true
            if (extractPlaylistId(trimmed) != null && !trimmed.contains("watch?", ignoreCase = true)) return true
            if (extractChannelId(trimmed) != null) return true
            return CHANNEL_HANDLE_REGEX.containsMatchIn(trimmed)
        }
    }

    private data class ClientSpec(
        val clientName: String,
        val clientVersion: String,
        val userAgent: String,
        val androidSdkVersion: Int? = null,
        val deviceModel: String? = null,
    )

    private val playerClients = listOf(
        ClientSpec(
            clientName = "ANDROID_VR",
            clientVersion = "1.60.19",
            userAgent = ANDROID_VR_USER_AGENT,
            androidSdkVersion = 32,
        ),
        ClientSpec(
            clientName = "ANDROID",
            clientVersion = "20.10.38",
            userAgent = ANDROID_USER_AGENT,
            androidSdkVersion = 34,
        ),
        ClientSpec(
            clientName = "IOS",
            clientVersion = "20.10.4",
            userAgent = IOS_USER_AGENT,
            deviceModel = "iPhone16,2",
        ),
    )

    private fun buildContextJson(spec: ClientSpec): JSONObject {
        val client = JSONObject()
            .put("clientName", spec.clientName)
            .put("clientVersion", spec.clientVersion)
            .put("hl", "en")
            .put("gl", "US")
        spec.androidSdkVersion?.let { client.put("androidSdkVersion", it) }
        spec.deviceModel?.let { client.put("deviceModel", it) }
        return JSONObject().put("client", client)
    }

    private fun buildContextJson(useAndroidClient: Boolean): JSONObject {
        val client = JSONObject()
        if (useAndroidClient) {
            client.put("clientName", "ANDROID")
            client.put("clientVersion", "20.10.38")
            client.put("androidSdkVersion", 34)
            client.put("hl", "en")
            client.put("gl", "US")
        } else {
            client.put("clientName", "WEB")
            client.put("clientVersion", "2.20250115.01.00")
            client.put("hl", "en")
            client.put("gl", "US")
        }
        return JSONObject().put("client", client)
    }

    suspend fun player(videoId: String, includeSponsors: Boolean = true): Result<VideoInfo> = withContext(Dispatchers.IO) {
        runCatching {
            var lastRoot: JSONObject? = null
            var bestFormats: List<VideoFormat> = emptyList()
            var lastError: String? = null

            for (spec in playerClients) {
                val payload = JSONObject()
                    .put("context", buildContextJson(spec))
                    .put("videoId", videoId)
                    .put("contentCheckOk", true)
                    .put("racyCheckOk", true)

                val request = Request.Builder()
                    .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                    .header("User-Agent", spec.userAgent)
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .build()

                val respResult = runCatching {
                    resolveHttpClient.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            error("InnerTube player HTTP ${response.code}")
                        }
                        JSONObject(response.body?.string().orEmpty())
                    }
                }
                val root = respResult.getOrElse {
                    lastError = it.localizedMessage
                    continue
                }
                lastRoot = root
                val streamingData = root.optJSONObject("streamingData")
                val candidate = mutableListOf<VideoFormat>()
                streamingData?.optJSONArray("formats")?.let { parseFormats(it, candidate, spec.userAgent) }
                streamingData?.optJSONArray("adaptiveFormats")?.let { parseFormats(it, candidate, spec.userAgent) }
                if (candidate.isNotEmpty()) {
                    bestFormats = candidate
                    lastActiveUserAgent = spec.userAgent
                    // Prefer clients that yield muxed (video+audio) streams right away
                    if (candidate.any { it.hasVideo && it.hasAudio }) break
                }
            }

            val root = lastRoot ?: error(lastError ?: "Could not reach YouTube player API")
            val playability = root.optJSONObject("playabilityStatus")
            val status = playability?.optString("status").orEmpty().ifEmpty { "UNKNOWN" }
            val reason = playability?.optString("reason")?.takeIf { it.isNotBlank() }

            val details = root.optJSONObject("videoDetails")
            val title = details?.optString("title").orEmpty().ifEmpty { "YouTube Video ($videoId)" }
            val author = details?.optString("author").orEmpty().ifEmpty { "Unknown Channel" }
            val durationSec = details?.optString("lengthSeconds")?.toLongOrNull() ?: 0L
            val viewCountRaw = details?.optString("viewCount")?.toLongOrNull() ?: 0L
            val description = details?.optString("shortDescription").orEmpty()

            val thumbUrl = pickBestThumbnail(details?.optJSONObject("thumbnail"))
                .ifEmpty { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" }

            val sponsors = if (includeSponsors) fetchSponsorSegments(videoId) else emptyList()
            val captions = parseCaptions(root)

            VideoInfo(
                videoId = videoId,
                title = title,
                channelName = author,
                viewCountText = formatViews(viewCountRaw),
                durationText = formatDuration(durationSec),
                durationSeconds = durationSec,
                thumbnailUrl = thumbUrl,
                description = description.take(600),
                formats = bestFormats.sortedWith(
                    compareByDescending<VideoFormat> { it.hasVideo && it.hasAudio }
                        .thenByDescending { it.hasVideo }
                        .thenByDescending { parseResolutionHeight(it.qualityLabel) }
                        .thenByDescending { it.bitrate },
                ),
                sponsorSegments = sponsors,
                captions = captions,
                playabilityStatus = status,
                playabilityReason = reason,
            )
        }
    }

    suspend fun search(query: String): Result<List<VideoInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject()
                .put("context", buildContextJson(useAndroidClient = false))
                .put("query", query.trim())

            val request = Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/search?prettyPrint=false")
                .header("User-Agent", userAgent)
                .header("Accept-Language", "en-US,en;q=0.9")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            val bodyString = httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("InnerTube search HTTP ${response.code}")
                }
                response.body?.string().orEmpty()
            }

            val root = JSONObject(bodyString)
            val results = mutableListOf<VideoInfo>()
            collectVideoRenderers(root, results)
            results.distinctBy { it.videoId }.take(20)
        }
    }

    suspend fun fetchSponsorSegments(videoId: String): List<SponsorSegment> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("https://sponsor.ajay.app/api/skipSegments?videoID=$videoId&categories=[\"sponsor\",\"intro\",\"outro\",\"selfpromo\"]")
                .header("User-Agent", "AloneTube/1.0")
                .get()
                .build()

            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@runCatching emptyList()
                val text = res.body?.string().orEmpty()
                val arr = JSONArray(text)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val cat = obj.optString("category", "sponsor")
                        val seg = obj.optJSONArray("segment") ?: continue
                        if (seg.length() >= 2) {
                            val startMs = (seg.optDouble(0, 0.0) * 1000).toLong()
                            val endMs = (seg.optDouble(1, 0.0) * 1000).toLong()
                            if (endMs > startMs) add(SponsorSegment(cat, startMs, endMs))
                        }
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Resolves a YouTube playlist URL, channel URL (@handle or /channel/UC...),
     * single video/Short URL, or plain search query into a selectable batch list.
     */
    suspend fun resolveBatchInput(rawInput: String): Result<BatchResolveResult> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = rawInput.trim()
            if (trimmed.isEmpty()) error("Enter a video, playlist, channel URL, or search query")

            val playlistId = extractPlaylistId(trimmed)
            if (playlistId != null && (trimmed.contains("playlist?", true) || SourceDetector.detect(trimmed).videoId.isNullOrBlank())) {
                val browse = fetchBrowse("VL$playlistId")
                val items = mutableListOf<VideoInfo>()
                collectVideoRenderers(browse, items, maxItems = 100)
                val headerTitle = readPlaylistOrChannelTitle(browse).ifEmpty { "Playlist ($playlistId)" }
                if (items.isNotEmpty()) {
                    return@runCatching BatchResolveResult(headerTitle, "PLAYLIST", items.distinctBy { it.videoId })
                }
            }

            val channelId = extractChannelId(trimmed)
            if (channelId != null) {
                val uploadsId = if (channelId.startsWith("UC")) "UU" + channelId.drop(2) else channelId
                val browse = runCatching { fetchBrowse("VL$uploadsId") }.getOrElse { fetchBrowse(channelId) }
                val items = mutableListOf<VideoInfo>()
                collectVideoRenderers(browse, items, maxItems = 80)
                val title = readPlaylistOrChannelTitle(browse).ifEmpty { "Channel ($channelId)" }
                if (items.isNotEmpty()) {
                    return@runCatching BatchResolveResult(title, "CHANNEL", items.distinctBy { it.videoId })
                }
            }

            val handleMatch = CHANNEL_HANDLE_REGEX.find(trimmed)
            if (handleMatch != null) {
                val resolvedId = resolveBrowseIdFromUrl(trimmed)
                if (!resolvedId.isNullOrBlank()) {
                    val uploadsId = if (resolvedId.startsWith("UC")) "UU" + resolvedId.drop(2) else resolvedId
                    val browse = runCatching { fetchBrowse("VL$uploadsId") }.getOrElse { fetchBrowse(resolvedId) }
                    val items = mutableListOf<VideoInfo>()
                    collectVideoRenderers(browse, items, maxItems = 80)
                    val title = readPlaylistOrChannelTitle(browse).ifEmpty { handleMatch.groupValues[1] }
                    if (items.isNotEmpty()) {
                        return@runCatching BatchResolveResult(title, "CHANNEL", items.distinctBy { it.videoId })
                    }
                }
                val fallbackQuery = handleMatch.groupValues[1].substringAfterLast('/').removePrefix("@")
                val searchItems = search(fallbackQuery).getOrDefault(emptyList())
                if (searchItems.isNotEmpty()) {
                    return@runCatching BatchResolveResult("@$fallbackQuery", "CHANNEL", searchItems)
                }
            }

            val videoId = SourceDetector.detect(trimmed).videoId
            if (videoId != null) {
                val info = player(videoId, includeSponsors = false).getOrThrow()
                return@runCatching BatchResolveResult(info.title, "VIDEO", listOf(info))
            }

            val results = search(trimmed).getOrThrow()
            BatchResolveResult("Search: $trimmed", "SEARCH", results)
        }
    }

    suspend fun fetchSubtitlesAsSrt(track: CaptionTrack): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (!SourceDetector.isSafeWebUrl(track.baseUrl)) error("Invalid caption URL")
            val sep = if (track.baseUrl.contains("?")) "&" else "?"
            val jsonUrl = if (track.baseUrl.contains("fmt=")) track.baseUrl else "${track.baseUrl}${sep}fmt=json3"
            val req = Request.Builder()
                .url(jsonUrl)
                .header("User-Agent", userAgent)
                .build()
            resolveHttpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) error("Captions HTTP ${res.code}")
                val body = res.body ?: error("Empty captions response")
                val bytes = readBounded(body.byteStream(), MAX_CAPTION_BYTES)
                val raw = String(bytes, Charsets.UTF_8)
                convertJson3ToSrt(raw).ifBlank { error("No timed captions found") }
            }
        }
    }

    private fun fetchBrowse(browseId: String): JSONObject {
        val payload = JSONObject()
            .put("context", buildContextJson(useAndroidClient = false))
            .put("browseId", browseId)
        val req = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/browse?prettyPrint=false")
            .header("User-Agent", userAgent)
            .header("Accept-Language", "en-US,en;q=0.9")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()
        return resolveHttpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) error("InnerTube browse HTTP ${res.code}")
            JSONObject(res.body?.string().orEmpty())
        }
    }

    private fun resolveBrowseIdFromUrl(url: String): String? = runCatching {
        val payload = JSONObject()
            .put("context", buildContextJson(useAndroidClient = false))
            .put("url", url)
        val req = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/navigation/resolve_url?prettyPrint=false")
            .header("User-Agent", userAgent)
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()
        resolveHttpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return@runCatching null
            val root = JSONObject(res.body?.string().orEmpty())
            root.optJSONObject("endpoint")
                ?.optJSONObject("browseEndpoint")
                ?.optString("browseId")
                ?.takeIf { it.isNotBlank() }
        }
    }.getOrNull()

    private fun parseCaptions(root: JSONObject): List<CaptionTrack> {
        val arr = root.optJSONObject("captions")
            ?.optJSONObject("playerCaptionsTracklistRenderer")
            ?.optJSONArray("captionTracks")
            ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val baseUrl = obj.optString("baseUrl")
                if (!SourceDetector.isSafeWebUrl(baseUrl)) continue
                val lang = obj.optString("languageCode", "en")
                val name = readText(obj.optJSONObject("name")).ifEmpty { lang.uppercase() }
                val isAuto = obj.optString("kind").equals("asr", ignoreCase = true)
                add(CaptionTrack(lang, name, baseUrl, isAuto))
            }
        }
    }

    private fun readPlaylistOrChannelTitle(root: JSONObject): String {
        val meta = root.optJSONObject("metadata")?.optJSONObject("playlistMetadataRenderer")
            ?: root.optJSONObject("metadata")?.optJSONObject("channelMetadataRenderer")
        val metaTitle = meta?.optString("title").orEmpty()
        if (metaTitle.isNotBlank()) return metaTitle
        val header = root.optJSONObject("header")
        return readText(header?.optJSONObject("playlistHeaderRenderer")?.optJSONObject("title"))
            .ifEmpty { header?.optJSONObject("c4TabbedHeaderRenderer")?.optString("title").orEmpty() }
            .ifEmpty { header?.optJSONObject("pageHeaderRenderer")?.optString("pageTitle").orEmpty() }
    }

    private fun convertJson3ToSrt(raw: String): String = runCatching {
        val events = JSONObject(raw).optJSONArray("events") ?: return ""
        val out = StringBuilder()
        var index = 1
        for (i in 0 until events.length()) {
            val ev = events.optJSONObject(i) ?: continue
            val segs = ev.optJSONArray("segs") ?: continue
            val text = buildString {
                for (j in 0 until segs.length()) {
                    append(segs.optJSONObject(j)?.optString("utf8").orEmpty())
                }
            }.replace("\n", " ").trim()
            if (text.isEmpty()) continue
            val startMs = ev.optLong("tStartMs", 0L)
            val durMs = ev.optLong("dDurationMs", 2500L).coerceAtLeast(500L)
            out.append(index++).append('\n')
                .append(formatSrtTime(startMs)).append(" --> ").append(formatSrtTime(startMs + durMs)).append('\n')
                .append(text).append("\n\n")
        }
        out.toString()
    }.getOrDefault("")

    private fun formatSrtTime(totalMs: Long): String {
        val safe = totalMs.coerceAtLeast(0L)
        val hours = safe / 3_600_000L
        val mins = (safe % 3_600_000L) / 60_000L
        val secs = (safe % 60_000L) / 1000L
        val ms = safe % 1000L
        return "%02d:%02d:%02d,%03d".format(hours, mins, secs, ms)
    }

    private fun readBounded(stream: java.io.InputStream, maxBytes: Int): ByteArray {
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

    private fun parseFormats(
        arr: JSONArray,
        out: MutableList<VideoFormat>,
        clientUserAgent: String,
    ) {
        for (i in 0 until arr.length()) {
            val f = arr.optJSONObject(i) ?: continue
            val url = f.optString("url")
            if (url.isBlank() || !SourceDetector.isSafeWebUrl(url)) continue
            val mime = f.optString("mimeType").substringBefore(';').trim()
            val hasVideo = mime.startsWith("video/")
            val hasAudio = mime.startsWith("audio/") || f.has("audioQuality") || f.optInt("audioChannels", 0) > 0
            val quality = f.optString("qualityLabel").ifBlank {
                if (hasAudio && !hasVideo) "Audio ${f.optInt("bitrate") / 1000}kbps" else f.optString("quality", "Auto")
            }
            out.add(
                VideoFormat(
                    itag = f.optInt("itag"),
                    mimeType = mime,
                    qualityLabel = quality,
                    bitrate = f.optInt("bitrate"),
                    url = url,
                    hasVideo = hasVideo,
                    hasAudio = hasAudio,
                    contentLengthBytes = f.optString("contentLength").toLongOrNull(),
                    clientUserAgent = clientUserAgent,
                ),
            )
        }
    }

    private fun collectVideoRenderers(node: Any?, out: MutableList<VideoInfo>, maxItems: Int = 24) {
        if (out.size >= maxItems || node == null) return
        when (node) {
            is JSONObject -> {
                val renderer = node.optJSONObject("videoRenderer")
                    ?: node.optJSONObject("playlistVideoRenderer")
                    ?: node.optJSONObject("playlistPanelVideoRenderer")
                if (renderer != null) {
                    val videoId = renderer.optString("videoId")
                    if (videoId.isNotBlank()) {
                        val title = readText(renderer.optJSONObject("title"))
                        val channel = readText(renderer.optJSONObject("ownerText"))
                            .ifEmpty { readText(renderer.optJSONObject("shortBylineText")) }
                            .ifEmpty { readText(renderer.optJSONObject("longBylineText")) }
                        val views = readText(renderer.optJSONObject("shortViewCountText"))
                            .ifEmpty { readText(renderer.optJSONObject("viewCountText")) }
                        val lengthText = readText(renderer.optJSONObject("lengthText"))
                        val durationSec = renderer.optString("lengthSeconds").toLongOrNull() ?: 0L
                        val thumb = pickBestThumbnail(renderer.optJSONObject("thumbnail"))
                            .ifEmpty { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" }
                        if (title.isNotBlank()) {
                            out.add(
                                VideoInfo(
                                    videoId = videoId,
                                    title = title,
                                    channelName = channel.ifEmpty { "YouTube" },
                                    viewCountText = views,
                                    durationText = lengthText.ifEmpty { if (durationSec > 0) formatDuration(durationSec) else "Video" },
                                    durationSeconds = durationSec,
                                    thumbnailUrl = thumb,
                                ),
                            )
                        }
                    }
                    return
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    collectVideoRenderers(node.opt(k), out, maxItems)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectVideoRenderers(node.opt(i), out, maxItems)
                }
            }
        }
    }

    private fun readText(obj: JSONObject?): String {
        if (obj == null) return ""
        val simple = obj.optString("simpleText")
        if (simple.isNotBlank()) return simple
        val runs = obj.optJSONArray("runs") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text").orEmpty())
        }
        return sb.toString()
    }

    private fun pickBestThumbnail(thumbnailObj: JSONObject?): String {
        val arr = thumbnailObj?.optJSONArray("thumbnails") ?: return ""
        if (arr.length() == 0) return ""
        var bestUrl = ""
        var bestWidth = -1
        for (i in 0 until arr.length()) {
            val t = arr.optJSONObject(i) ?: continue
            val u = t.optString("url")
            val w = t.optInt("width", 0)
            if (u.startsWith("http") && w >= bestWidth) {
                bestWidth = w
                bestUrl = u
            }
        }
        return bestUrl
    }

    private fun formatViews(count: Long): String = when {
        count >= 1_000_000_000L -> "${count / 1_000_000_000L}.${(count % 1_000_000_000L) / 100_000_000L}B views"
        count >= 1_000_000L -> "${count / 1_000_000L}.${(count % 1_000_000L) / 100_000L}M views"
        count >= 1_000L -> "${count / 1_000L}K views"
        count > 0L -> "$count views"
        else -> ""
    }

    private fun parseResolutionHeight(qualityLabel: String): Int {
        val match = Regex("(\\d{3,4})p").find(qualityLabel.lowercase())
        return match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: when {
            qualityLabel.contains("8k", ignoreCase = true) -> 4320
            qualityLabel.contains("4k", ignoreCase = true) -> 2160
            qualityLabel.contains("2k", ignoreCase = true) -> 1440
            else -> 0
        }
    }

    private fun formatDuration(totalSec: Long): String {
        if (totalSec <= 0L) return "Live / Unknown"
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }
}
