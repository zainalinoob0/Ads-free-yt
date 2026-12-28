package com.example.streamforge.net

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.Proxy
import java.util.concurrent.TimeUnit

data class ClipFetchFile(
    val name: String,
    val detail: String = "",
    val sizeBytes: Long = 0L,
    val url: String? = null,
)

data class ClipFetchDownloadResult(
    val message: String,
    val status: String = "",
    val rawBody: String = "",
)

data class ClipFetchUiState(
    val enabled: Boolean = true,
    val autoDownloadEnabled: Boolean = true,
    val baseUrl: String = ClipFetchClient.DEFAULT_BASE_URL,
    val format: String = ClipFetchClient.DEFAULT_FORMAT,
    val quality: String = ClipFetchClient.DEFAULT_QUALITY,
    val isChecking: Boolean = false,
    val isSending: Boolean = false,
    val isConnected: Boolean? = null,
    val files: List<ClipFetchFile> = emptyList(),
    val statusMessage: String? = null,
    val lastError: String? = null,
)

/**
 * Client for a local ClipFetch bridge (default: http://127.0.0.1:8765):
 *  - POST /api/v1/youtube  {"url":"...","format":"mp4","quality":"best"}
 *  - GET  /api/v1/files
 */
class ClipFetchClient(
    context: Context,
    baseHttpClient: OkHttpClient,
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // Use NO_PROXY + fast connect timeout for local loopback so an offline ClipFetch never stalls auto-download
    private val localCheckClient: OkHttpClient = baseHttpClient.newBuilder()
        .proxy(Proxy.NO_PROXY)
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .writeTimeout(4, TimeUnit.SECONDS)
        .build()

    private val localPostClient: OkHttpClient = baseHttpClient.newBuilder()
        .proxy(Proxy.NO_PROXY)
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .build()

    private val remoteClient: OkHttpClient = baseHttpClient.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    fun isEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, true)

    fun isAutoDownloadEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_DOWNLOAD, true)

    fun getBaseUrl(): String = normalizeBaseUrl(prefs.getString(KEY_BASE_URL, DEFAULT_BASE_URL)) ?: DEFAULT_BASE_URL

    fun getFormat(): String = prefs.getString(KEY_FORMAT, DEFAULT_FORMAT)
        ?.lowercase()
        ?.takeIf { it in SUPPORTED_FORMATS }
        ?: DEFAULT_FORMAT

    fun getQuality(): String = prefs.getString(KEY_QUALITY, DEFAULT_QUALITY)
        ?.lowercase()
        ?.takeIf { it in SUPPORTED_QUALITIES }
        ?: DEFAULT_QUALITY

    fun toUiState(): ClipFetchUiState = ClipFetchUiState(
        enabled = isEnabled(),
        autoDownloadEnabled = isAutoDownloadEnabled(),
        baseUrl = getBaseUrl(),
        format = getFormat(),
        quality = getQuality(),
    )

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun setAutoDownloadEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_DOWNLOAD, enabled).apply()
    }

    fun saveConfig(
        rawBaseUrl: String,
        format: String,
        quality: String,
        enabled: Boolean,
        autoDownload: Boolean,
    ): Result<String> {
        val clean = normalizeBaseUrl(rawBaseUrl)
            ?: return Result.failure(
                IllegalArgumentException("Use http://127.0.0.1:8765, http://localhost:<port>, or an https:// URL"),
            )
        val safeFormat = format.trim().lowercase().takeIf { it in SUPPORTED_FORMATS } ?: DEFAULT_FORMAT
        val safeQuality = quality.trim().lowercase().takeIf { it in SUPPORTED_QUALITIES } ?: DEFAULT_QUALITY
        prefs.edit()
            .putString(KEY_BASE_URL, clean)
            .putString(KEY_FORMAT, safeFormat)
            .putString(KEY_QUALITY, safeQuality)
            .putBoolean(KEY_ENABLED, enabled)
            .putBoolean(KEY_AUTO_DOWNLOAD, autoDownload)
            .apply()
        return Result.success(clean)
    }

    private fun isLoopbackUrl(url: String): Boolean {
        val host = runCatching { Uri.parse(url).host.orEmpty().lowercase() }.getOrDefault("")
        return host == "127.0.0.1" || host == "localhost"
    }

    /**
     * Allow cleartext strictly for loopback (matching network_security_config.xml); require HTTPS elsewhere.
     */
    fun normalizeBaseUrl(raw: String?): String? {
        val trimmed = raw?.trim()?.trimEnd('/').orEmpty()
        if (trimmed.isEmpty()) return null
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        if (host.isBlank()) return null
        val isLoopback = host == "127.0.0.1" || host == "localhost"
        val schemeAllowed = when (scheme) {
            "https" -> true
            "http" -> isLoopback
            else -> false
        }
        if (!schemeAllowed) return null
        return trimmed.take(200)
    }

    suspend fun downloadYouTube(
        videoUrl: String,
        formatOverride: String? = null,
        qualityOverride: String? = null,
    ): Result<ClipFetchDownloadResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanVideoUrl = videoUrl.trim()
            require(SourceDetector.isSafeWebUrl(cleanVideoUrl)) { "Invalid YouTube URL" }
            val base = getBaseUrl()
            val endpoint = "$base/api/v1/youtube"
            val format = formatOverride?.lowercase()?.takeIf { it in SUPPORTED_FORMATS } ?: getFormat()
            val quality = qualityOverride?.lowercase()?.takeIf { it in SUPPORTED_QUALITIES } ?: getQuality()
            val payload = JSONObject()
                .put("url", cleanVideoUrl)
                .put("format", format)
                .put("quality", quality)
                .toString()
            val client = if (isLoopbackUrl(base)) localPostClient else remoteClient
            val req = Request.Builder()
                .url(endpoint)
                .header("Accept", "application/json")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty().take(16_000)
                if (!res.isSuccessful) {
                    val errDetail = runCatching {
                        val jo = JSONObject(body)
                        jo.optString("error").ifBlank { jo.optString("message") }
                    }.getOrDefault("")
                    error("ClipFetch HTTP ${res.code}${if (errDetail.isNotBlank()) ": $errDetail" else ""}")
                }
                val parsed = runCatching { JSONObject(body) }.getOrNull()
                val status = parsed?.optString("status").orEmpty()
                val msg = parsed?.optString("message")
                    ?.ifBlank { parsed.optString("title") }
                    ?.ifBlank { parsed.optString("filename") }
                    ?.ifBlank { parsed.optString("file") }
                    .orEmpty()
                    .ifBlank { if (status.isNotBlank()) "ClipFetch: $status" else "Sent to ClipFetch ($format / $quality)" }
                ClipFetchDownloadResult(message = msg, status = status, rawBody = body)
            }
        }
    }

    suspend fun listFiles(): Result<List<ClipFetchFile>> = withContext(Dispatchers.IO) {
        runCatching {
            val base = getBaseUrl()
            val endpoint = "$base/api/v1/files"
            val client = if (isLoopbackUrl(base)) localCheckClient else remoteClient
            val req = Request.Builder()
                .url(endpoint)
                .header("Accept", "application/json")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty().take(128_000)
                if (!res.isSuccessful) {
                    error("ClipFetch HTTP ${res.code}")
                }
                parseFilesResponse(body)
            }
        }
    }

    private fun parseFilesResponse(raw: String): List<ClipFetchFile> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        val array: JSONArray = when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            trimmed.startsWith("{") -> {
                val obj = JSONObject(trimmed)
                obj.optJSONArray("files")
                    ?: obj.optJSONArray("items")
                    ?: obj.optJSONArray("data")
                    ?: obj.optJSONArray("results")
                    ?: JSONArray()
            }
            else -> JSONArray()
        }
        return buildList {
            for (i in 0 until array.length()) {
                val entry = array.opt(i) ?: continue
                when (entry) {
                    is String -> if (entry.isNotBlank()) add(ClipFetchFile(name = entry.trim()))
                    is JSONObject -> {
                        val name = entry.optString("name")
                            .ifBlank { entry.optString("filename") }
                            .ifBlank { entry.optString("title") }
                            .ifBlank { entry.optString("path").substringAfterLast('/') }
                            .ifBlank { "file_${i + 1}" }
                        val size = entry.optLong("size", entry.optLong("sizeBytes", entry.optLong("size_bytes", 0L)))
                        val fmt = entry.optString("format").ifBlank { entry.optString("ext") }
                        val created = entry.optString("created_at").ifBlank { entry.optString("modified") }
                        val detailParts = listOfNotNull(
                            fmt.takeIf { it.isNotBlank() }?.uppercase(),
                            created.takeIf { it.isNotBlank() }?.take(19),
                        )
                        val fileUrl = entry.optString("url")
                            .ifBlank { entry.optString("download_url") }
                            .takeIf { SourceDetector.isSafeWebUrl(it) }
                        add(
                            ClipFetchFile(
                                name = name,
                                detail = detailParts.joinToString(" • "),
                                sizeBytes = size.coerceAtLeast(0L),
                                url = fileUrl,
                            ),
                        )
                    }
                }
            }
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "http://127.0.0.1:8765"
        const val DEFAULT_FORMAT = "mp4"
        const val DEFAULT_QUALITY = "best"
        val SUPPORTED_FORMATS = listOf("mp4", "m4a", "mp3", "webm")
        val SUPPORTED_QUALITIES = listOf("best", "1080p", "720p", "480p", "360p")

        private const val PREFS_NAME = "clipfetch_prefs"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_AUTO_DOWNLOAD = "auto_download"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_FORMAT = "format"
        private const val KEY_QUALITY = "quality"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
