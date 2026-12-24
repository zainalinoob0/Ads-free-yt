package com.example.streamforge.live

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Persists live stream setup preferences while encrypting the sensitive RTMP stream key
 * at rest using Android Keystore AES-256-GCM.
 */
class LivePreferences(context: Context) {
    private val prefs = context.getSharedPreferences("alonetube_live_prefs", Context.MODE_PRIVATE)

    fun load(): LiveStreamConfig {
        val platform = runCatching {
            LivePlatformPreset.valueOf(prefs.getString(KEY_PLATFORM, LivePlatformPreset.YOUTUBE.name)!!)
        }.getOrDefault(LivePlatformPreset.YOUTUBE)
        val quality = runCatching {
            LiveQualityPreset.valueOf(prefs.getString(KEY_QUALITY, LiveQualityPreset.P720_60.name)!!)
        }.getOrDefault(LiveQualityPreset.P720_60)
        val orientation = runCatching {
            LiveOrientation.valueOf(prefs.getString(KEY_ORIENTATION, LiveOrientation.LANDSCAPE.name)!!)
        }.getOrDefault(LiveOrientation.LANDSCAPE)
        val mode = runCatching {
            LiveBroadcastMode.valueOf(prefs.getString(KEY_MODE, LiveBroadcastMode.RTMP_LIVE.name)!!)
        }.getOrDefault(LiveBroadcastMode.RTMP_LIVE)
        val savedKeyEnc = prefs.getString(KEY_STREAM_KEY_ENC, "").orEmpty()
        val decodedKey = if (savedKeyEnc.isNotBlank()) decrypt(savedKeyEnc).orEmpty() else ""

        return LiveStreamConfig(
            title = prefs.getString(KEY_TITLE, "Gaming Live Stream").orEmpty().ifBlank { "Gaming Live Stream" },
            category = prefs.getString(KEY_CATEGORY, "Gaming").orEmpty().ifBlank { "Gaming" },
            platform = platform,
            rtmpUrl = prefs.getString(KEY_RTMP_URL, platform.defaultRtmpUrl).orEmpty(),
            streamKey = decodedKey,
            quality = quality,
            orientation = orientation,
            mode = mode,
            micEnabled = prefs.getBoolean(KEY_MIC_ENABLED, true),
            saveLocalCopy = prefs.getBoolean(KEY_SAVE_LOCAL, true),
            shieldAutoMuteMic = prefs.getBoolean(KEY_SHIELD_AUTO_MUTE, true),
            autoReconnect = prefs.getBoolean(KEY_AUTO_RECONNECT, true),
            countdownEnabled = prefs.getBoolean(KEY_COUNTDOWN_ENABLED, true),
        )
    }

    fun save(config: LiveStreamConfig) {
        val encKey = if (config.streamKey.isNotBlank()) encrypt(config.streamKey).orEmpty() else ""
        prefs.edit()
            .putString(KEY_TITLE, config.title)
            .putString(KEY_CATEGORY, config.category)
            .putString(KEY_PLATFORM, config.platform.name)
            .putString(KEY_RTMP_URL, config.rtmpUrl)
            .putString(KEY_STREAM_KEY_ENC, encKey)
            .putString(KEY_QUALITY, config.quality.name)
            .putString(KEY_ORIENTATION, config.orientation.name)
            .putString(KEY_MODE, config.mode.name)
            .putBoolean(KEY_MIC_ENABLED, config.micEnabled)
            .putBoolean(KEY_SAVE_LOCAL, config.saveLocalCopy)
            .putBoolean(KEY_SHIELD_AUTO_MUTE, config.shieldAutoMuteMic)
            .putBoolean(KEY_AUTO_RECONNECT, config.autoReconnect)
            .putBoolean(KEY_COUNTDOWN_ENABLED, config.countdownEnabled)
            .apply()
    }

    private fun getOrCreateSecretKey(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey) ?: run {
            val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            val spec = KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            kg.init(spec)
            kg.generateKey()
        }
    }.getOrNull()

    private fun encrypt(plain: String): String? = runCatching {
        val key = getOrCreateSecretKey() ?: return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val packed = ByteArray(1 + iv.size + ct.size)
        packed[0] = iv.size.toByte()
        System.arraycopy(iv, 0, packed, 1, iv.size)
        System.arraycopy(ct, 0, packed, 1 + iv.size, ct.size)
        Base64.encodeToString(packed, Base64.NO_WRAP)
    }.getOrNull()

    private fun decrypt(encoded: String): String? = runCatching {
        val key = getOrCreateSecretKey() ?: return null
        val packed = Base64.decode(encoded, Base64.NO_WRAP)
        val ivLen = packed[0].toInt() and 0xFF
        val iv = packed.copyOfRange(1, 1 + ivLen)
        val ct = packed.copyOfRange(1 + ivLen, packed.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        String(cipher.doFinal(ct), Charsets.UTF_8)
    }.getOrNull()

    companion object {
        private const val KEYSTORE_ALIAS = "alonetube_live_stream_key_aes"
        private const val KEY_TITLE = "title"
        private const val KEY_CATEGORY = "category"
        private const val KEY_PLATFORM = "platform"
        private const val KEY_RTMP_URL = "rtmp_url"
        private const val KEY_STREAM_KEY_ENC = "stream_key_enc"
        private const val KEY_QUALITY = "quality"
        private const val KEY_ORIENTATION = "orientation"
        private const val KEY_MODE = "mode"
        private const val KEY_MIC_ENABLED = "mic_enabled"
        private const val KEY_SAVE_LOCAL = "save_local"
        private const val KEY_SHIELD_AUTO_MUTE = "shield_auto_mute"
        private const val KEY_AUTO_RECONNECT = "auto_reconnect"
        private const val KEY_COUNTDOWN_ENABLED = "countdown_enabled"
    }
}
