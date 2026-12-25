package com.example.streamforge.net

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class ApifyUsageInfo(
    val username: String,
    val email: String = "",
    val planName: String = "",
    val monthlyUsageUsd: Double? = null,
    val maxMonthlyUsageUsd: Double? = null,
    val computeUnitsUsed: Double? = null,
    val cycleEndDate: String = "",
    val checkedAtMs: Long = System.currentTimeMillis(),
)

data class ApifyMediaResult(
    val mediaUrl: String,
    val title: String = "",
    val qualityLabel: String = "",
    val thumbnailUrl: String = "",
    val durationSeconds: Long = 0L,
    val isAudioOnly: Boolean = false,
)

/**
 * Bring-Your-Own-Key (BYOK) Apify REST API client for running the user's own Apify Actor Task
 * and viewing account/usage quotas. Tokens are encrypted at rest with Android Keystore AES/GCM
 * and sent exclusively via `Authorization: Bearer` headers (never in URL query strings).
 */
class ApifyDownloaderClient(
    context: Context,
    baseHttpClient: OkHttpClient,
) {
    companion object {
        const val DEFAULT_TASK_ID = "ehCX66DAz1aTRnfUb"
        private const val APIFY_BASE = "https://api.apify.com/v2"
        private const val PREFS_NAME = "apify_secure_prefs"
        private const val KEY_TOKEN_ENC = "token_enc"
        private const val KEY_TOKEN_LAST4 = "token_last4"
        private const val KEY_TASK_ID = "task_id"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_AUTO_FALLBACK = "auto_fallback"
        private const val KEYSTORE_ALIAS = "alonetube_apify_token_key"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val GCM_TAG_BITS = 128
        private val TASK_ID_REGEX = Regex("^[A-Za-z0-9._~-]{4,120}$")
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val httpClient: OkHttpClient = baseHttpClient.newBuilder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(135, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    fun hasToken(): Boolean = !getToken().isNullOrBlank()

    fun getMaskedToken(): String {
        val last4 = prefs.getString(KEY_TOKEN_LAST4, "").orEmpty()
        return if (last4.isBlank()) "" else "apify_api_••••$last4"
    }

    fun getTaskId(): String =
        prefs.getString(KEY_TASK_ID, DEFAULT_TASK_ID)?.trim()?.takeIf { it.isNotBlank() } ?: DEFAULT_TASK_ID

    fun isEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, false) && hasToken()

    fun isAutoFallbackEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_FALLBACK, false) && isEnabled()

    fun saveConfig(
        rawToken: String?,
        rawTaskId: String,
        enabled: Boolean,
        autoFallback: Boolean,
    ): Result<Unit> = runCatching {
        val taskId = rawTaskId.trim().ifEmpty { DEFAULT_TASK_ID }
        if (!TASK_ID_REGEX.matches(taskId)) {
            error("Invalid Actor Task ID format")
        }
        val editor = prefs.edit()
            .putString(KEY_TASK_ID, taskId)
            .putBoolean(KEY_ENABLED, enabled)
            .putBoolean(KEY_AUTO_FALLBACK, autoFallback)

        val cleanedToken = rawToken?.trim().orEmpty()
        if (cleanedToken.isNotEmpty()) {
            if (cleanedToken.length < 12 || cleanedToken.contains(' ')) {
                error("Enter a valid Apify API token")
            }
            val encrypted = encryptToken(cleanedToken)
            editor.putString(KEY_TOKEN_ENC, encrypted)
            editor.putString(KEY_TOKEN_LAST4, cleanedToken.takeLast(4))
        } else if (!hasToken()) {
            error("Enter your Apify API token first")
        }
        editor.apply()
    }

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun setAutoFallback(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_FALLBACK, enabled).apply()
    }

    fun clearToken() {
        prefs.edit()
            .remove(KEY_TOKEN_ENC)
            .remove(KEY_TOKEN_LAST4)
            .putBoolean(KEY_ENABLED, false)
            .putBoolean(KEY_AUTO_FALLBACK, false)
            .apply()
    }

    private fun getToken(): String? {
        val stored = prefs.getString(KEY_TOKEN_ENC, null) ?: return null
        return runCatching { decryptToken(stored) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    suspend fun fetchAccountAndUsage(tokenOverride: String? = null): Result<ApifyUsageInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = tokenOverride?.trim()?.takeIf { it.isNotEmpty() }
                    ?: getToken()
                    ?: error("Apify API token is not set")

                val meReq = Request.Builder()
                    .url("$APIFY_BASE/users/me")
                    .header("Authorization", "Bearer $token")
                    .header("Accept", "application/json")
                    .build()

                val meData = httpClient.newCall(meReq).execute().use { res ->
                    when (res.code) {
                        401 -> error("Invalid Apify API token (HTTP 401)")
                        403 -> error("Apify token lacks account permission (HTTP 403)")
                        429 -> error("Apify rate limit reached (HTTP 429)")
                        else -> if (!res.isSuccessful) error("Apify account check failed (HTTP ${res.code})")
                    }
                    val body = res.body?.string().orEmpty()
                    JSONObject(body).optJSONObject("data") ?: error("Unexpected Apify response")
                }

                val username = meData.optString("username").ifBlank { meData.optString("id", "Apify User") }
                val email = meData.optString("email", "")
                val planObj = meData.optJSONObject("plan")
                val planName = planObj?.optString("id")?.ifBlank { planObj.optString("name", "") }.orEmpty()
                var maxUsd: Double? = planObj?.optDouble("maxMonthlyUsageUsd")?.takeIf { !it.isNaN() && it > 0.0 }
                var usedUsd: Double? = null
                var computeUnits: Double? = null
                var cycleEnd = ""

                // Best-effort fetch of live spending limits
                runCatching {
                    val limitsReq = Request.Builder()
                        .url("$APIFY_BASE/users/me/limits")
                        .header("Authorization", "Bearer $token")
                        .header("Accept", "application/json")
                        .build()
                    httpClient.newCall(limitsReq).execute().use { res ->
                        if (res.isSuccessful) {
                            val d = JSONObject(res.body?.string().orEmpty()).optJSONObject("data")
                            if (d != null) {
                                d.optJSONObject("current")?.optDouble("monthlyUsageUsd")
                                    ?.takeIf { !it.isNaN() }?.let { usedUsd = it }
                                d.optJSONObject("limits")?.optDouble("maxMonthlyUsageUsd")
                                    ?.takeIf { !it.isNaN() && it > 0.0 }?.let { maxUsd = it }
                                d.optJSONObject("monthlyUsageCycle")?.optString("endAt")
                                    ?.takeIf { it.isNotBlank() }?.let { cycleEnd = it.substringBefore('T') }
                            }
                        }
                    }
                }

                // Best-effort fetch of monthly compute units / credits breakdown
                runCatching {
                    val usageReq = Request.Builder()
                        .url("$APIFY_BASE/users/me/usage/monthly")
                        .header("Authorization", "Bearer $token")
                        .header("Accept", "application/json")
                        .build()
                    httpClient.newCall(usageReq).execute().use { res ->
                        if (res.isSuccessful) {
                            val d = JSONObject(res.body?.string().orEmpty()).optJSONObject("data")
                            if (d != null) {
                                if (usedUsd == null) {
                                    d.optDouble("totalUsageCreditsUsdAfterVolumeDiscount")
                                        .takeIf { !it.isNaN() }?.let { usedUsd = it }
                                        ?: d.optDouble("totalUsageCreditsUsdBeforeVolumeDiscount")
                                            .takeIf { !it.isNaN() }?.let { usedUsd = it }
                                }
                                d.optJSONObject("monthlyServiceUsage")
                                    ?.optJSONObject("ACTOR_COMPUTE_UNITS")
                                    ?.optDouble("quantity")
                                    ?.takeIf { !it.isNaN() }?.let { computeUnits = it }
                                if (cycleEnd.isBlank()) {
                                    d.optJSONObject("usageCycle")?.optString("endAt")
                                        ?.takeIf { it.isNotBlank() }?.let { cycleEnd = it.substringBefore('T') }
                                }
                            }
                        }
                    }
                }

                ApifyUsageInfo(
                    username = username,
                    email = email,
                    planName = planName,
                    monthlyUsageUsd = usedUsd,
                    maxMonthlyUsageUsd = maxUsd,
                    computeUnitsUsed = computeUnits,
                    cycleEndDate = cycleEnd,
                )
            }
        }

    suspend fun resolveVideoViaTask(
        targetUrl: String,
        preferAudioOnly: Boolean = false,
    ): Result<ApifyMediaResult> = withContext(Dispatchers.IO) {
        try {
            val token = getToken() ?: error("Apify API token is not set")
            val taskId = getTaskId()
            if (!TASK_ID_REGEX.matches(taskId)) error("Invalid Apify Actor Task ID")
            if (!SourceDetector.isSafeWebUrl(targetUrl)) error("Enter a valid https:// video or Short link")

            val payload = JSONObject()
                .put("url", targetUrl)
                .put("videoUrl", targetUrl)
                .put("startUrls", JSONArray().put(JSONObject().put("url", targetUrl)))
                .put("videos", JSONArray().put(targetUrl))
                .put("audioOnly", preferAudioOnly)

            val runReq = Request.Builder()
                .url("$APIFY_BASE/actor-tasks/$taskId/runs?waitForFinish=120")
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            var runData = httpClient.newCall(runReq).execute().use { res ->
                when (res.code) {
                    401 -> error("Invalid Apify API token (HTTP 401)")
                    402 -> error("Apify quota or credits exceeded (HTTP 402)")
                    404 -> error("Apify Actor Task '$taskId' not found (HTTP 404)")
                    429 -> error("Apify rate limit reached (HTTP 429)")
                    else -> if (!res.isSuccessful) error("Apify task failed to start (HTTP ${res.code})")
                }
                JSONObject(res.body?.string().orEmpty()).optJSONObject("data")
                    ?: error("Unexpected Apify run response")
            }

            val runId = runData.optString("id")
            var status = runData.optString("status")
            var datasetId = runData.optString("defaultDatasetId")

            // Poll briefly if the Actor run is still running after waitForFinish
            var polls = 0
            while ((status == "READY" || status == "RUNNING") && runId.isNotBlank() && polls < 8) {
                delay(5_000L)
                polls += 1
                val pollReq = Request.Builder()
                    .url("$APIFY_BASE/actor-runs/$runId")
                    .header("Authorization", "Bearer $token")
                    .header("Accept", "application/json")
                    .build()
                runData = httpClient.newCall(pollReq).execute().use { res ->
                    if (!res.isSuccessful) error("Apify run check failed (HTTP ${res.code})")
                    JSONObject(res.body?.string().orEmpty()).optJSONObject("data") ?: runData
                }
                status = runData.optString("status")
                datasetId = runData.optString("defaultDatasetId").ifBlank { datasetId }
            }

            if (status != "SUCCEEDED") {
                error("Apify task ended with status: $status")
            }
            if (datasetId.isBlank()) {
                error("Apify task succeeded but returned no dataset")
            }

            val itemsReq = Request.Builder()
                .url("$APIFY_BASE/datasets/$datasetId/items?format=json&clean=true&limit=20")
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .build()

            val items = httpClient.newCall(itemsReq).execute().use { res ->
                if (!res.isSuccessful) error("Failed to fetch Apify dataset (HTTP ${res.code})")
                JSONArray(res.body?.string().orEmpty())
            }

            if (items.length() == 0) {
                error("Apify task returned an empty dataset for this link")
            }

            val extracted = extractBestMedia(items, preferAudioOnly)
            if (extracted != null) {
                Result.success(extracted)
            } else {
                val sampleKeys = items.optJSONObject(0)?.keys()?.asSequence()?.take(8)?.joinToString(", ").orEmpty()
                Result.failure(
                    IllegalStateException(
                        if (sampleKeys.isNotBlank()) {
                            "Apify task finished, but no direct media URL was found (fields: $sampleKeys)"
                        } else {
                            "Apify task finished, but no direct media URL was found in output"
                        },
                    ),
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    private fun extractBestMedia(items: JSONArray, preferAudioOnly: Boolean): ApifyMediaResult? {
        for (i in 0 until items.length()) {
            val obj = items.optJSONObject(i) ?: continue
            extractFromObject(obj, preferAudioOnly)?.let { return it }
        }
        return null
    }

    private fun extractFromObject(obj: JSONObject, preferAudioOnly: Boolean): ApifyMediaResult? {
        val title = listOf("title", "videoTitle", "name", "filename")
            .firstNotNullOfOrNull { k -> obj.optString(k).trim().takeIf { it.isNotEmpty() } }
            .orEmpty()
        val thumb = listOf("thumbnailUrl", "thumbnail", "thumb", "cover", "image")
            .firstNotNullOfOrNull { k -> obj.optString(k).trim().takeIf { SourceDetector.isSafeWebUrl(it) } }
            .orEmpty()
        val durationSec = obj.optLong("durationSeconds", 0L).takeIf { it > 0L }
            ?: obj.optLong("duration", 0L).takeIf { it > 0L }
            ?: 0L

        val preferredKeys = if (preferAudioOnly) {
            listOf("audioUrl", "audio_url", "mp3", "m4a", "downloadUrl", "download_url", "mediaUrl", "media_url", "fileUrl", "directUrl", "direct_url", "videoUrl", "video_url", "mp4", "url")
        } else {
            listOf("downloadUrl", "download_url", "videoUrl", "video_url", "directUrl", "direct_url", "mediaUrl", "media_url", "fileUrl", "mp4", "audioUrl", "audio_url", "url")
        }

        for (key in preferredKeys) {
            val candidate = obj.optString(key).trim()
            if (isPlayableDirectMediaUrl(candidate)) {
                val quality = listOf("qualityLabel", "quality", "resolution", "format")
                    .firstNotNullOfOrNull { k -> obj.optString(k).trim().takeIf { it.isNotEmpty() && it.length <= 20 } }
                    .orEmpty()
                return ApifyMediaResult(
                    mediaUrl = candidate,
                    title = title,
                    qualityLabel = quality,
                    thumbnailUrl = thumb,
                    durationSeconds = durationSec,
                    isAudioOnly = preferAudioOnly || key.contains("audio", true) || key == "mp3" || key == "m4a",
                )
            }
        }

        // Check nested format/media arrays common in YouTube downloader actors
        for (arrKey in listOf("formats", "medias", "videos", "downloadLinks", "streams", "links", "items")) {
            val arr = obj.optJSONArray(arrKey) ?: continue
            var bestFallback: ApifyMediaResult? = null
            for (j in 0 until arr.length()) {
                val entry = arr.optJSONObject(j) ?: continue
                val url = listOf("url", "downloadUrl", "directUrl", "mediaUrl", "src")
                    .firstNotNullOfOrNull { k -> entry.optString(k).trim().takeIf { isPlayableDirectMediaUrl(it) } }
                    ?: continue
                val mime = entry.optString("mimeType", entry.optString("mime", entry.optString("ext", ""))).lowercase()
                val quality = entry.optString("qualityLabel", entry.optString("quality", entry.optString("resolution", ""))).trim()
                val hasAudio = entry.optBoolean("hasAudio", !mime.contains("video-only"))
                val isAudio = mime.contains("audio") || mime == "mp3" || mime == "m4a"
                val candidate = ApifyMediaResult(
                    mediaUrl = url,
                    title = title.ifBlank { entry.optString("title", "") },
                    qualityLabel = quality.take(20),
                    thumbnailUrl = thumb,
                    durationSeconds = durationSec,
                    isAudioOnly = isAudio,
                )
                if (preferAudioOnly && isAudio) return candidate
                if (!preferAudioOnly && !isAudio && hasAudio) return candidate
                if (bestFallback == null) bestFallback = candidate
            }
            if (bestFallback != null) return bestFallback
        }

        return null
    }

    private fun isPlayableDirectMediaUrl(raw: String): Boolean {
        if (!SourceDetector.isSafeWebUrl(raw)) return false
        val lower = raw.lowercase()
        // Reject non-media web pages and ad URLs
        if (lower.contains("googleadservices") || lower.contains("doubleclick") || lower.contains("pagead")) return false
        val host = runCatching { java.net.URI(raw).host?.lowercase().orEmpty() }.getOrDefault("")
        if (host.endsWith("youtube.com") || host == "youtu.be" || host.endsWith("apify.com") && !lower.contains("/key-value-stores/")) {
            return false
        }
        return true
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    private fun encryptToken(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + ct.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ct, 0, combined, 1 + iv.size, ct.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decryptToken(encoded: String): String {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        val ivLen = combined[0].toInt() and 0xFF
        val iv = combined.copyOfRange(1, 1 + ivLen)
        val ct = combined.copyOfRange(1 + ivLen, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }
}
