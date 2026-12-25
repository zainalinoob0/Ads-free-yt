package com.example.streamforge.net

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

/**
 * YouTube InnerTube API client routed through the shared AdBlockInterceptor-equipped OkHttpClient.
 * Supports /youtubei/v1/player metadata + direct stream extraction, /youtubei/v1/search,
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

        @Volatile
        var lastActiveUserAgent: String = ANDROID_VR_USER_AGENT

        val fallbackUserAgents = listOf(
            ANDROID_VR_USER_AGENT,
            ANDROID_USER_AGENT,
            IOS_USER_AGENT,
        )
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

    private fun collectVideoRenderers(node: Any?, out: MutableList<VideoInfo>) {
        if (out.size >= 24 || node == null) return
        when (node) {
            is JSONObject -> {
                val renderer = node.optJSONObject("videoRenderer")
                if (renderer != null) {
                    val videoId = renderer.optString("videoId")
                    if (videoId.isNotBlank()) {
                        val title = readText(renderer.optJSONObject("title"))
                        val channel = readText(renderer.optJSONObject("ownerText"))
                            .ifEmpty { readText(renderer.optJSONObject("shortBylineText")) }
                        val views = readText(renderer.optJSONObject("shortViewCountText"))
                            .ifEmpty { readText(renderer.optJSONObject("viewCountText")) }
                        val lengthText = readText(renderer.optJSONObject("lengthText"))
                        val thumb = pickBestThumbnail(renderer.optJSONObject("thumbnail"))
                            .ifEmpty { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" }
                        if (title.isNotBlank()) {
                            out.add(
                                VideoInfo(
                                    videoId = videoId,
                                    title = title,
                                    channelName = channel.ifEmpty { "YouTube" },
                                    viewCountText = views,
                                    durationText = lengthText.ifEmpty { "Live" },
                                    durationSeconds = 0L,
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
                    collectVideoRenderers(node.opt(k), out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectVideoRenderers(node.opt(i), out)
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
