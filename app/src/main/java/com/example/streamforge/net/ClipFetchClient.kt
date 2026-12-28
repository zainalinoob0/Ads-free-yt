package com.example.streamforge.net

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.Proxy
import java.net.URLEncoder
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class ClipFetchFile(
    val name: String,
    val detail: String = "",
    val sizeBytes: Long = 0L,
    val url: String? = null,
)

data class ClipFetchJob(
    val id: String,
    val title: String,
    val status: String,
    val progress: Int? = null,
    val error: String? = null,
)

data class ClipFetchStatus(
    val summary: String,
    val rawBody: String = "",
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
    val hasApiKey: Boolean = false,
    val maskedApiKey: String = "",
    val isChecking: Boolean = false,
    val isSending: Boolean = false,
    val isConnected: Boolean? = null,
    val serverStatus: String? = null,
    val jobs: List<ClipFetchJob> = emptyList(),
    val files: List<ClipFetchFile> = emptyList(),
    val statusMessage: String? = null,
    val lastError: String? = null,
)

/**
 * Full client for ClipFetch API Control (default: http://127.0.0.1:8765):
 *  - POST /api/v1/youtube           {"url":"...","format":"mp4","quality":"best"}
 *  - POST /api/v1/control           {"action":"..."}
 *  - GET  /api/v1/status
 *  - GET  /api/v1/jobs
 *  - POST /api/v1/jobs/{id}/retry
 *  - GET  /api/v1/files
 *  - GET  /api/v1/files/{name}
 *
 * Optional API Control Key is encrypted at rest via Android Keystore AES-256-GCM
 * and sent exclusively in the `Authorization: Bearer <key>` header.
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

    fun hasApiKey(): Boolean = !getApiKey().isNullOrBlank()

    fun getMaskedApiKey(): String {
        val last4 = prefs.getString(KEY_API_KEY_LAST4, "").orEmpty()
        return if (last4.isBlank()) "" else "kc_••••$last4"
    }

    fun getAuthorizationHeader(): String? {
        val key = getApiKey()?.takeIf { it.isNotBlank() } ?: return null
        return "Bearer $key"
    }

    fun toUiState(): ClipFetchUiState = ClipFetchUiState(
        enabled = isEnabled(),
        autoDownloadEnabled = isAutoDownloadEnabled(),
        baseUrl = getBaseUrl(),
        format = getFormat(),
        quality = getQuality(),
        hasApiKey = hasApiKey(),
        maskedApiKey = getMaskedApiKey(),
    )

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun setAutoDownloadEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_DOWNLOAD, enabled).apply()
    }

    fun clearApiKey() {
        prefs.edit()
            .remove(KEY_API_KEY_ENC)
            .remove(KEY_API_KEY_LAST4)
            .apply()
    }

    fun saveConfig(
        rawBaseUrl: String,
        format: String,
        quality: String,
        enabled: Boolean,
        autoDownload: Boolean,
        rawApiKey: String? = null,
    ): Result<String> {
        val clean = normalizeBaseUrl(rawBaseUrl)
            ?: return Result.failure(
                IllegalArgumentException("Use http://127.0.0.1:8765, http://localhost:<port>, or an https:// URL"),
            )
        val safeFormat = format.trim().lowercase().takeIf { it in SUPPORTED_FORMATS } ?: DEFAULT_FORMAT
        val safeQuality = quality.trim().lowercase().takeIf { it in SUPPORTED_QUALITIES } ?: DEFAULT_QUALITY
        val editor = prefs.edit()
            .putString(KEY_BASE_URL, clean)
            .putString(KEY_FORMAT, safeFormat)
            .putString(KEY_QUALITY, safeQuality)
            .putBoolean(KEY_ENABLED, enabled)
            .putBoolean(KEY_AUTO_DOWNLOAD, autoDownload)

        val cleanedKey = rawApiKey?.trim().orEmpty()
        if (cleanedKey.isNotEmpty()) {
            if (cleanedKey.contains(' ') || cleanedKey.length > 256) {
                return Result.failure(IllegalArgumentException("Invalid API Control Key format"))
            }
            val enc = runCatching { encryptKey(cleanedKey) }.getOrNull()
                ?: return Result.failure(IllegalStateException("Could not encrypt API Control Key on this device"))
            editor.putString(KEY_API_KEY_ENC, enc)
            editor.putString(KEY_API_KEY_LAST4, cleanedKey.takeLast(4))
        }
        editor.apply()
        return Result.success(clean)
    }

    private fun Request.Builder.withAuthHeader(): Request.Builder {
        getAuthorizationHeader()?.let { header("Authorization", it) }
        return this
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

    fun buildFileDownloadUrl(file: ClipFetchFile): String? {
        file.url?.takeIf { SourceDetector.isSafeWebUrl(it) }?.let { return it }
        val encodedName = URLEncoder.encode(file.name, "UTF-8").replace("+", "%20")
        val candidate = "${getBaseUrl()}/api/v1/files/$encodedName"
        return candidate.takeIf { SourceDetector.isSafeWebUrl(it) }
    }

    suspend fun getStatus(): Result<ClipFetchStatus> = withContext(Dispatchers.IO) {
        runCatching {
            val base = getBaseUrl()
            val client = if (isLoopbackUrl(base)) localCheckClient else remoteClient
            val req = Request.Builder()
                .url("$base/api/v1/status")
                .header("Accept", "application/json")
                .withAuthHeader()
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty().take(16_000)
                if (!res.isSuccessful) {
                    error(formatHttpError(res.code, body))
                }
                val jo = runCatching { JSONObject(body) }.getOrNull()
                val summary = if (jo != null) {
                    val state = jo.optString("status").ifBlank { jo.optString("state") }
                    val version = jo.optString("version")
                    val active = if (jo.has("active_jobs")) "${jo.optInt("active_jobs")} active" else ""
                    listOf(state, version.takeIf { it.isNotBlank() }?.let { "v$it" }.orEmpty(), active)
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                        .ifBlank { "Online" }
                } else {
                    "Online"
                }
                ClipFetchStatus(summary = summary, rawBody = body)
            }
        }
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
            val format = formatOverride?.lowercase()?.takeIf { it in SUPPORTED_FORMATS } ?: getFormat()
            val quality = qualityOverride?.lowercase()?.takeIf { it in SUPPORTED_QUALITIES } ?: getQuality()
            val payload = JSONObject()
                .put("url", cleanVideoUrl)
                .put("format", format)
                .put("quality", quality)
                .toString()
            val client = if (isLoopbackUrl(base)) localPostClient else remoteClient
            val req = Request.Builder()
                .url("$base/api/v1/youtube")
                .header("Accept", "application/json")
                .withAuthHeader()
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty().take(16_000)
                if (!res.isSuccessful) {
                    error(formatHttpError(res.code, body))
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

    suspend fun sendControl(action: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanAction = action.trim().take(64)
            require(cleanAction.isNotEmpty()) { "Enter a control action" }
            val base = getBaseUrl()
            val payload = JSONObject().put("action", cleanAction).toString()
            val client = if (isLoopbackUrl(base)) localCheckClient else remoteClient
            val req = Request.Builder()
                .url("$base/api/v1/control")
                .header("Accept", "application/json")
                .withAuthHeader()
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty().take(16_000)
                if (!res.isSuccessful) {
                    error(formatHttpError(res.code, body))
                }
                val jo = runCatching { JSONObject(body) }.getOrNull()
                jo?.optString("message")
                    ?.ifBlank { jo.optString("status") }
                    ?.takeIf { it.isNotBlank() }
                    ?: "Control sent: $cleanAction"
            }
        }
    }

    suspend fun listJobs(): Result<List<ClipFetchJob>> = withContext(Dispatchers.IO) {
        runCatching {
            val base = getBaseUrl()
            val client = if (isLoopbackUrl(base)) localCheckClient else remoteClient
            val req = Request.Builder()
                .url("$base/api/v1/jobs")
                .header("Accept", "application/json")
                .withAuthHeader()
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty().take(128_000)
                if (!res.isSuccessful) {
                    error(formatHttpError(res.code, body))
                }
                parseJobsResponse(body)
            }
        }
    }

    suspend fun retryJob(jobId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanId = jobId.trim()
            require(JOB_ID_REGEX.matches(cleanId)) { "Invalid job ID" }
            val base = getBaseUrl()
            val client = if (isLoopbackUrl(base)) localCheckClient else remoteClient
            val req = Request.Builder()
                .url("$base/api/v1/jobs/${URLEncoder.encode(cleanId, "UTF-8")}/retry")
                .header("Accept", "application/json")
                .withAuthHeader()
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                .build()
            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty().take(16_000)
                if (!res.isSuccessful) {
                    error(formatHttpError(res.code, body))
                }
                "Retried job $cleanId"
            }
        }
    }

    suspend fun listFiles(): Result<List<ClipFetchFile>> = withContext(Dispatchers.IO) {
        runCatching {
            val base = getBaseUrl()
            val client = if (isLoopbackUrl(base)) localCheckClient else remoteClient
            val req = Request.Builder()
                .url("$base/api/v1/files")
                .header("Accept", "application/json")
                .withAuthHeader()
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty().take(128_000)
                if (!res.isSuccessful) {
                    error(formatHttpError(res.code, body))
                }
                parseFilesResponse(body)
            }
        }
    }

    private fun formatHttpError(code: Int, body: String): String {
        val errDetail = runCatching {
            val jo = JSONObject(body)
            jo.optString("error").ifBlank { jo.optString("message") }
        }.getOrDefault("")
        val authHint = if (code == 401 || code == 403) " — check API Control Key" else ""
        return "ClipFetch HTTP $code$authHint${if (errDetail.isNotBlank()) ": $errDetail" else ""}"
    }

    private fun parseJobsResponse(raw: String): List<ClipFetchJob> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        val array: JSONArray = when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            trimmed.startsWith("{") -> {
                val obj = JSONObject(trimmed)
                obj.optJSONArray("jobs")
                    ?: obj.optJSONArray("items")
                    ?: obj.optJSONArray("data")
                    ?: JSONArray()
            }
            else -> JSONArray()
        }
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { obj.optString("job_id") }.ifBlank { continue }
                val title = obj.optString("title")
                    .ifBlank { obj.optString("filename") }
                    .ifBlank { obj.optString("url") }
                    .ifBlank { id }
                val status = obj.optString("status").ifBlank { obj.optString("state") }.ifBlank { "unknown" }
                val progress = if (obj.has("progress")) obj.optDouble("progress", -1.0).toInt().takeIf { it in 0..100 } else null
                val error = obj.optString("error").takeIf { it.isNotBlank() }
                add(ClipFetchJob(id = id, title = title, status = status, progress = progress, error = error))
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

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    private fun encryptKey(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ciphertext, Base64.NO_WRAP)
    }

    private fun getApiKey(): String? {
        val raw = prefs.getString(KEY_API_KEY_ENC, null) ?: return null
        return runCatching {
            val parts = raw.split(':')
            if (parts.size != 2) return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val ct = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        }.getOrNull()
    }

    companion object {
        const val DEFAULT_BASE_URL = "http://127.0.0.1:8765"
        const val DEFAULT_FORMAT = "mp4"
        const val DEFAULT_QUALITY = "best"
        val SUPPORTED_FORMATS = listOf("mp4", "m4a", "mp3", "webm")
        val SUPPORTED_QUALITIES = listOf("best", "1080p", "720p", "480p", "360p")

        private const val PREFS_NAME = "clipfetch_secure_prefs"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_AUTO_DOWNLOAD = "auto_download"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_FORMAT = "format"
        private const val KEY_QUALITY = "quality"
        private const val KEY_API_KEY_ENC = "api_key_enc"
        private const val KEY_API_KEY_LAST4 = "api_key_last4"
        private const val KEYSTORE_ALIAS = "alonetube_clipfetch_api_key"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val GCM_TAG_BITS = 128
        private val JOB_ID_REGEX = Regex("^[A-Za-z0-9._~-]{1,128}$")
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
