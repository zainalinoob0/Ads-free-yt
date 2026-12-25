package com.example.streamforge.net

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Authenticator
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class ProxyProtocol(val label: String) {
    HTTP("HTTP"),
    SOCKS("SOCKS5"),
}

data class ProxyServerProfile(
    val id: String,
    val label: String,
    val location: String,
    val protocol: ProxyProtocol,
    val host: String,
    val port: Int,
    val username: String = "",
    val hasPassword: Boolean = false,
)

data class ProxyTestResult(
    val ok: Boolean,
    val exitIp: String = "",
    val locationText: String = "",
    val latencyMs: Long = 0L,
    val error: String = "",
)

data class ProxyUiState(
    val profiles: List<ProxyServerProfile> = emptyList(),
    val activeProfileId: String? = null,
    val isTesting: Boolean = false,
    val lastTestResult: ProxyTestResult? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
) {
    val activeProfile: ProxyServerProfile?
        get() = activeProfileId?.let { id -> profiles.firstOrNull { it.id == id } }
}

/**
 * BYO-Proxy server manager with Android Keystore AES/GCM credential storage.
 * Provides a dynamic ProxySelector + OkHttp Authenticator so switching server locations
 * immediately routes all app downloads, API lookups, RSS feeds, and extensions through
 * the selected proxy while bypassing loopback (127.0.0.1:8888 TorrentStreamServer).
 */
class ProxyConfigManager(context: Context) {

    companion object {
        private const val PREFS_NAME = "proxy_secure_prefs"
        private const val KEY_PROFILES_JSON = "profiles_json"
        private const val KEY_ACTIVE_ID = "active_profile_id"
        private const val KEY_PWD_PREFIX = "pwd_enc_"
        private const val KEYSTORE_ALIAS = "alonetube_proxy_secret_key"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val GCM_TAG_BITS = 128

        val LOCATION_PRESETS = listOf(
            "United States",
            "United Kingdom",
            "Germany",
            "Netherlands",
            "Singapore",
            "Japan",
            "Canada",
            "France",
        )
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var cachedProfiles: List<ProxyServerProfile> = loadProfilesFromDisk()

    @Volatile
    private var cachedActiveId: String? = prefs.getString(KEY_ACTIVE_ID, null)
        ?.takeIf { id -> cachedProfiles.any { it.id == id } }

    fun getProfiles(): List<ProxyServerProfile> = cachedProfiles

    fun getActiveProfileId(): String? = cachedActiveId

    fun getActiveProfile(): ProxyServerProfile? =
        cachedActiveId?.let { id -> cachedProfiles.firstOrNull { it.id == id } }

    val proxySelector: ProxySelector = object : ProxySelector() {
        override fun select(uri: URI?): List<Proxy> {
            val host = uri?.host?.lowercase().orEmpty()
            if (isLoopbackHost(host)) return listOf(Proxy.NO_PROXY)
            val active = getActiveProfile() ?: return listOf(Proxy.NO_PROXY)
            val type = when (active.protocol) {
                ProxyProtocol.HTTP -> Proxy.Type.HTTP
                ProxyProtocol.SOCKS -> Proxy.Type.SOCKS
            }
            return listOf(Proxy(type, InetSocketAddress.createUnresolved(active.host, active.port)))
        }

        override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) {
            // Failures surface directly to the caller via OkHttp exceptions.
        }
    }

    val proxyAuthenticator: Authenticator = Authenticator { _: Route?, response: Response ->
        if (response.code != 407) return@Authenticator null
        if (responseCount(response) >= 2) return@Authenticator null
        val active = getActiveProfile() ?: return@Authenticator null
        val user = active.username.trim()
        val pwd = getPassword(active.id).orEmpty()
        if (user.isEmpty() && pwd.isEmpty()) return@Authenticator null
        val credential = Credentials.basic(user, pwd)
        response.request.newBuilder()
            .header("Proxy-Authorization", credential)
            .build()
    }

    fun addOrUpdateProfile(
        existingId: String?,
        rawLabel: String,
        rawLocation: String,
        protocol: ProxyProtocol,
        rawHost: String,
        rawPort: String,
        rawUsername: String,
        rawPassword: String?,
        activateImmediately: Boolean = true,
    ): Result<ProxyServerProfile> = runCatching {
        val cleanedHost = sanitizeHost(rawHost)
        if (cleanedHost.isBlank()) error("Enter a valid proxy hostname or IP")
        if (isLoopbackHost(cleanedHost.lowercase())) {
            error("Proxy host cannot be localhost or loopback")
        }
        val port = rawPort.trim().toIntOrNull()
        if (port == null || port !in 1..65535) error("Enter a valid port between 1 and 65535")

        val label = rawLabel.trim().take(48).ifEmpty { "$cleanedHost:$port" }
        val location = rawLocation.trim().take(40).ifEmpty { "Custom" }
        val username = rawUsername.trim().take(120)
        val id = existingId?.takeIf { old -> cachedProfiles.any { it.id == old } }
            ?: UUID.randomUUID().toString().take(12)

        val editor = prefs.edit()
        val existingHasPwd = cachedProfiles.firstOrNull { it.id == id }?.hasPassword == true
        val newPassword = rawPassword?.takeIf { it.isNotEmpty() }
        val hasPassword = when {
            newPassword != null -> {
                editor.putString(KEY_PWD_PREFIX + id, encryptSecret(newPassword))
                true
            }
            username.isEmpty() -> {
                editor.remove(KEY_PWD_PREFIX + id)
                false
            }
            else -> existingHasPwd
        }

        val profile = ProxyServerProfile(
            id = id,
            label = label,
            location = location,
            protocol = protocol,
            host = cleanedHost,
            port = port,
            username = username,
            hasPassword = hasPassword,
        )

        val updatedList = if (existingId != null && cachedProfiles.any { it.id == existingId }) {
            cachedProfiles.map { if (it.id == existingId) profile else it }
        } else {
            cachedProfiles + profile
        }
        cachedProfiles = updatedList
        editor.putString(KEY_PROFILES_JSON, serializeProfiles(updatedList))
        if (activateImmediately) {
            cachedActiveId = profile.id
            editor.putString(KEY_ACTIVE_ID, profile.id)
        }
        editor.apply()
        profile
    }

    fun selectActiveProfile(profileId: String?): Boolean {
        if (profileId == null) {
            cachedActiveId = null
            prefs.edit().remove(KEY_ACTIVE_ID).apply()
            return true
        }
        if (cachedProfiles.none { it.id == profileId }) return false
        cachedActiveId = profileId
        prefs.edit().putString(KEY_ACTIVE_ID, profileId).apply()
        return true
    }

    fun deleteProfile(profileId: String) {
        val updated = cachedProfiles.filterNot { it.id == profileId }
        cachedProfiles = updated
        val editor = prefs.edit()
            .putString(KEY_PROFILES_JSON, serializeProfiles(updated))
            .remove(KEY_PWD_PREFIX + profileId)
        if (cachedActiveId == profileId) {
            cachedActiveId = null
            editor.remove(KEY_ACTIVE_ID)
        }
        editor.apply()
    }

    suspend fun testConnection(profileId: String?): ProxyTestResult = withContext(Dispatchers.IO) {
        val profile = profileId?.let { id -> cachedProfiles.firstOrNull { it.id == id } }
        val testClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .apply {
                if (profile != null) {
                    val type = when (profile.protocol) {
                        ProxyProtocol.HTTP -> Proxy.Type.HTTP
                        ProxyProtocol.SOCKS -> Proxy.Type.SOCKS
                    }
                    proxy(Proxy(type, InetSocketAddress.createUnresolved(profile.host, profile.port)))
                    val user = profile.username.trim()
                    val pwd = getPassword(profile.id).orEmpty()
                    if (user.isNotEmpty() || pwd.isNotEmpty()) {
                        proxyAuthenticator { _, res ->
                            if (res.code != 407 || responseCount(res) >= 2) null
                            else res.request.newBuilder()
                                .header("Proxy-Authorization", Credentials.basic(user, pwd))
                                .build()
                        }
                    }
                } else {
                    proxy(Proxy.NO_PROXY)
                }
            }
            .build()

        val startedAt = System.currentTimeMillis()
        runCatching {
            val req = Request.Builder()
                .url("https://ipwho.is/")
                .header("Accept", "application/json")
                .header("User-Agent", "AloneTube/1.0")
                .build()
            testClient.newCall(req).execute().use { res ->
                val latency = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
                if (res.code == 407) error("Proxy authentication required (HTTP 407)")
                if (!res.isSuccessful) error("Check returned HTTP ${res.code}")
                val json = JSONObject(res.body?.string().orEmpty())
                val ip = json.optString("ip").ifBlank { error("Invalid IP check response") }
                val city = json.optString("city")
                val country = json.optString("country")
                val loc = listOf(city, country).filter { it.isNotBlank() }.joinToString(", ")
                ProxyTestResult(
                    ok = true,
                    exitIp = ip,
                    locationText = loc.ifBlank { "Location unknown" },
                    latencyMs = latency,
                )
            }
        }.getOrElse { primaryErr ->
            // Fallback IP-only check if ipwho.is is rate-limited
            runCatching {
                val req = Request.Builder()
                    .url("https://api.ipify.org?format=json")
                    .header("Accept", "application/json")
                    .build()
                testClient.newCall(req).execute().use { res ->
                    val latency = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
                    if (res.code == 407) error("Proxy authentication required (HTTP 407)")
                    if (!res.isSuccessful) error("HTTP ${res.code}")
                    val ip = JSONObject(res.body?.string().orEmpty()).optString("ip")
                    if (ip.isBlank()) error("Empty IP response")
                    ProxyTestResult(
                        ok = true,
                        exitIp = ip,
                        locationText = profile?.location ?: "Direct network",
                        latencyMs = latency,
                    )
                }
            }.getOrElse {
                ProxyTestResult(
                    ok = false,
                    error = primaryErr.localizedMessage ?: "Proxy unreachable",
                )
            }
        }
    }

    private fun sanitizeHost(raw: String): String {
        var cleaned = raw.trim()
        cleaned = cleaned.removePrefix("http://")
            .removePrefix("https://")
            .removePrefix("socks5://")
            .removePrefix("socks4://")
            .removePrefix("socks://")
            .substringBefore('/')
            .substringBefore('?')
        // Remove optional trailing :port if user pasted host:port into host box
        if (cleaned.count { it == ':' } == 1 && !cleaned.startsWith("[")) {
            cleaned = cleaned.substringBefore(':')
        }
        if (cleaned.contains(' ') || cleaned.length > 253) return ""
        return cleaned
    }

    private fun isLoopbackHost(host: String): Boolean =
        host == "127.0.0.1" || host == "localhost" || host == "::1" || host.startsWith("127.")

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }

    private fun getPassword(profileId: String): String? {
        val stored = prefs.getString(KEY_PWD_PREFIX + profileId, null) ?: return null
        return runCatching { decryptSecret(stored) }.getOrNull()
    }

    private fun loadProfilesFromDisk(): List<ProxyServerProfile> {
        val raw = prefs.getString(KEY_PROFILES_JSON, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val host = o.optString("host").takeIf { it.isNotBlank() } ?: continue
                    val port = o.optInt("port", 0)
                    if (port !in 1..65535) continue
                    val proto = runCatching { ProxyProtocol.valueOf(o.optString("protocol", "HTTP")) }
                        .getOrDefault(ProxyProtocol.HTTP)
                    add(
                        ProxyServerProfile(
                            id = id,
                            label = o.optString("label", "$host:$port"),
                            location = o.optString("location", "Custom"),
                            protocol = proto,
                            host = host,
                            port = port,
                            username = o.optString("username", ""),
                            hasPassword = o.optBoolean("hasPassword", false),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun serializeProfiles(list: List<ProxyServerProfile>): String {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("label", p.label)
                    .put("location", p.location)
                    .put("protocol", p.protocol.name)
                    .put("host", p.host)
                    .put("port", p.port)
                    .put("username", p.username)
                    .put("hasPassword", p.hasPassword),
            )
        }
        return arr.toString()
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

    private fun encryptSecret(plain: String): String {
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

    private fun decryptSecret(encoded: String): String {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        val ivLen = combined[0].toInt() and 0xFF
        val iv = combined.copyOfRange(1, 1 + ivLen)
        val ct = combined.copyOfRange(1 + ivLen, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }
}
