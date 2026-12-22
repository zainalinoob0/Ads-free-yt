package com.example.streamforge.auth

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.webkit.CookieManager
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialException
import com.example.R
import com.example.streamforge.model.AccountProvider
import com.example.streamforge.model.AuthAccount
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Multi-account vault supporting Google Sign-In (Credential Manager), YouTube Web login
 * sessions with isolated per-account cookies, and local workspace profiles.
 * All accounts, tokens, and cookie snapshots are encrypted at rest with Android Keystore AES-256-GCM.
 */
class GoogleAuth(private val context: Context) {

    private val credentialManager = CredentialManager.create(context)
    private val prefs = context.getSharedPreferences("streamforge_auth_vault", Context.MODE_PRIVATE)

    private val _accounts = MutableStateFlow<List<AuthAccount>>(emptyList())
    val accounts: StateFlow<List<AuthAccount>> = _accounts.asStateFlow()

    private val _account = MutableStateFlow<AuthAccount?>(null)
    val account: StateFlow<AuthAccount?> = _account.asStateFlow()

    val configuredClientId: String
        get() = context.getString(R.string.google_client_id).trim()

    val isClientIdConfigured: Boolean
        get() = configuredClientId.isNotBlank() &&
            !configuredClientId.startsWith("YOUR_GOOGLE_WEB_CLIENT_ID")

    init {
        loadVault()
    }

    suspend fun signIn(activityContext: Context): Result<AuthAccount> {
        if (!isClientIdConfigured) {
            return Result.failure(
                IllegalStateException(
                    "Add your Google OAuth Web Client ID in strings.xml (google_client_id), or use 'Add YouTube Web Login' to sign into YouTube directly inside the built-in browser.",
                ),
            )
        }
        return runCatching {
            val nonceBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val nonce = Base64.encodeToString(nonceBytes, Base64.URL_SAFE or Base64.NO_WRAP)

            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(configuredClientId)
                .setAutoSelectEnabled(false)
                .setNonce(nonce)
                .build()

            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()

            val response = credentialManager.getCredential(
                context = activityContext,
                request = request,
            )

            val cred = response.credential
            if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
                val token = googleCred.idToken
                val masked = "encrypted-keystore"

                saveCurrentCookiesForActiveAccount()

                val existing = _accounts.value.firstOrNull {
                    it.email.equals(googleCred.id, ignoreCase = true) && it.provider == AccountProvider.GOOGLE_OAUTH
                }
                val newAccount = AuthAccount(
                    id = existing?.id ?: UUID.randomUUID().toString(),
                    idTokenPreview = masked,
                    email = googleCred.id,
                    displayName = googleCred.displayName ?: googleCred.id.substringBefore('@'),
                    photoUrl = googleCred.profilePictureUri?.toString(),
                    provider = AccountProvider.GOOGLE_OAUTH,
                    isActive = true,
                    scopes = listOf("openid", "email", "profile"),
                )

                val updated = (_accounts.value.filterNot { it.id == newAccount.id } + newAccount)
                    .map { it.copy(isActive = it.id == newAccount.id) }
                setAndPersistVault(updated, newAccount.id, mapOf(newAccount.id to token))
                restoreCookiesForAccount(newAccount.id)
                newAccount
            } else {
                error("Unexpected credential type returned by Credential Manager")
            }
        }.recoverCatching { err ->
            if (err is GetCredentialException) {
                throw IllegalStateException(err.errorMessage?.toString() ?: "Sign-in canceled or unavailable")
            }
            throw err
        }
    }

    fun addWebSessionAccount(displayName: String, emailHint: String): AuthAccount {
        saveCurrentCookiesForActiveAccount()
        val cleanName = displayName.trim().ifEmpty { "YouTube Account ${_accounts.value.size + 1}" }
        val cleanEmail = emailHint.trim().ifEmpty { "Web login session" }
        val account = AuthAccount(
            id = UUID.randomUUID().toString(),
            idTokenPreview = "cookie-vault",
            email = cleanEmail,
            displayName = cleanName,
            provider = AccountProvider.YOUTUBE_WEB,
            isActive = true,
            scopes = listOf("youtube.web"),
        )
        val updated = (_accounts.value + account).map { it.copy(isActive = it.id == account.id) }
        // Start with clean cookie jar for the new YouTube login session
        clearBrowserCookiesOnly()
        setAndPersistVault(updated, account.id)
        return account
    }

    fun addLocalProfile(displayName: String, emailHint: String): AuthAccount {
        saveCurrentCookiesForActiveAccount()
        val cleanName = displayName.trim().ifEmpty { "Profile ${_accounts.value.size + 1}" }
        val cleanEmail = emailHint.trim().ifEmpty { "local@alonetube.app" }
        val account = AuthAccount(
            id = UUID.randomUUID().toString(),
            idTokenPreview = "local",
            email = cleanEmail,
            displayName = cleanName,
            provider = AccountProvider.LOCAL_PROFILE,
            isActive = true,
            scopes = listOf("local"),
        )
        val updated = (_accounts.value + account).map { it.copy(isActive = it.id == account.id) }
        clearBrowserCookiesOnly()
        setAndPersistVault(updated, account.id)
        return account
    }

    fun switchAccount(accountId: String): AuthAccount? {
        val target = _accounts.value.firstOrNull { it.id == accountId } ?: return null
        if (_account.value?.id == accountId) return target
        saveCurrentCookiesForActiveAccount()
        val updated = _accounts.value.map { it.copy(isActive = it.id == accountId) }
        setAndPersistVault(updated, accountId)
        restoreCookiesForAccount(accountId)
        return updated.firstOrNull { it.id == accountId }
    }

    fun renameAccount(accountId: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        val updated = _accounts.value.map {
            if (it.id == accountId) it.copy(displayName = trimmed) else it
        }
        val activeId = _account.value?.id
        setAndPersistVault(updated, activeId)
    }

    fun removeAccount(accountId: String) {
        val wasActive = _account.value?.id == accountId
        val remaining = _accounts.value.filterNot { it.id == accountId }
        prefs.edit()
            .remove("$KEY_COOKIES_PREFIX$accountId")
            .remove("$KEY_TOKEN_PREFIX$accountId")
            .apply()

        val nextActiveId = when {
            remaining.isEmpty() -> null
            wasActive -> remaining.first().id
            else -> _account.value?.id
        }
        val updated = remaining.map { it.copy(isActive = it.id == nextActiveId) }
        setAndPersistVault(updated, nextActiveId)

        if (wasActive) {
            if (nextActiveId != null) {
                restoreCookiesForAccount(nextActiveId)
            } else {
                clearBrowserCookiesOnly()
            }
        }
    }

    suspend fun signOut() {
        val active = _account.value
        if (active != null) {
            removeAccount(active.id)
        }
        runCatching {
            credentialManager.clearCredentialState(ClearCredentialStateRequest())
        }
    }

    suspend fun signOutAll() {
        runCatching {
            credentialManager.clearCredentialState(ClearCredentialStateRequest())
        }
        clearBrowserCookiesOnly()
        prefs.edit().clear().commit()
        runCatching {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (ks.containsAlias(KEYSTORE_ALIAS)) {
                ks.deleteEntry(KEYSTORE_ALIAS)
            }
        }
        _accounts.value = emptyList()
        _account.value = null
    }

    fun saveCurrentCookiesForActiveAccount() {
        val activeId = _account.value?.id ?: return
        runCatching {
            val cm = CookieManager.getInstance()
            val ytCookies = cm.getCookie("https://www.youtube.com").orEmpty()
            val mYtCookies = cm.getCookie("https://m.youtube.com").orEmpty()
            val musicCookies = cm.getCookie("https://music.youtube.com").orEmpty()
            val googleCookies = cm.getCookie("https://accounts.google.com").orEmpty()
            val payload = JSONObject()
                .put("yt", ytCookies)
                .put("myt", mYtCookies)
                .put("music", musicCookies)
                .put("google", googleCookies)
                .toString()
            val key = "$KEY_COOKIES_PREFIX$activeId"
            prefs.edit().putString(key, encryptWithKeystore(payload, key)).apply()
            cm.flush()
        }
    }

    private fun restoreCookiesForAccount(accountId: String) {
        runCatching {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies {
                runCatching {
                    val key = "$KEY_COOKIES_PREFIX$accountId"
                    val encoded = prefs.getString(key, null)
                    if (encoded != null) {
                        val json = JSONObject(decryptWithKeystore(encoded, key))
                        applyCookieHeader(cm, "https://www.youtube.com", json.optString("yt"))
                        applyCookieHeader(cm, "https://m.youtube.com", json.optString("myt"))
                        applyCookieHeader(cm, "https://music.youtube.com", json.optString("music"))
                        applyCookieHeader(cm, "https://accounts.google.com", json.optString("google"))
                    }
                    cm.flush()
                }
            }
        }
    }

    private fun clearBrowserCookiesOnly() {
        runCatching {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies(null)
            cm.flush()
        }
    }

    private fun applyCookieHeader(cm: CookieManager, url: String, rawHeader: String) {
        if (rawHeader.isBlank()) return
        rawHeader.split(';').forEach { pair ->
            val trimmed = pair.trim()
            if (trimmed.contains('=')) {
                cm.setCookie(url, trimmed)
            }
        }
    }

    private fun setAndPersistVault(
        list: List<AuthAccount>,
        activeId: String?,
        newTokens: Map<String, String> = emptyMap(),
    ) {
        val activeAcc = list.firstOrNull { it.id == activeId } ?: list.firstOrNull()
        val normalized = list.map { it.copy(isActive = it.id == activeAcc?.id) }
        _accounts.value = normalized
        _account.value = activeAcc

        runCatching {
            val arr = JSONArray()
            normalized.forEach { acc ->
                arr.put(
                    JSONObject()
                        .put("id", acc.id)
                        .put("email", acc.email)
                        .put("displayName", acc.displayName)
                        .put("photoUrl", acc.photoUrl.orEmpty())
                        .put("provider", acc.provider.name)
                        .put("idTokenPreview", acc.idTokenPreview)
                        .put("scopes", JSONArray(acc.scopes))
                        .put("signedInAtMs", acc.signedInAtMs),
                )
            }
            val vaultJson = JSONObject()
                .put("activeId", activeAcc?.id.orEmpty())
                .put("accounts", arr)
                .toString()

            val editor = prefs.edit().putString(KEY_VAULT_JSON, encryptWithKeystore(vaultJson, KEY_VAULT_JSON))
            newTokens.forEach { (id, token) ->
                val tokKey = "$KEY_TOKEN_PREFIX$id"
                editor.putString(tokKey, encryptWithKeystore(token, tokKey))
            }
            editor.apply()
        }
    }

    private fun loadVault() {
        runCatching {
            val encoded = prefs.getString(KEY_VAULT_JSON, null) ?: return
            val root = JSONObject(decryptWithKeystore(encoded, KEY_VAULT_JSON))
            val activeId = root.optString("activeId")
            val arr = root.optJSONArray("accounts") ?: return
            val loaded = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").ifBlank { UUID.randomUUID().toString() }
                    val scopesArr = o.optJSONArray("scopes")
                    val scopes = buildList {
                        if (scopesArr != null) {
                            for (j in 0 until scopesArr.length()) {
                                add(scopesArr.optString(j))
                            }
                        }
                    }.ifEmpty { listOf("openid", "email", "profile") }
                    add(
                        AuthAccount(
                            id = id,
                            email = o.optString("email"),
                            displayName = o.optString("displayName", o.optString("email")),
                            photoUrl = o.optString("photoUrl").takeIf { it.isNotBlank() },
                            provider = runCatching {
                                AccountProvider.valueOf(o.optString("provider"))
                            }.getOrDefault(AccountProvider.GOOGLE_OAUTH),
                            idTokenPreview = o.optString("idTokenPreview"),
                            isActive = id == activeId,
                            scopes = scopes,
                            signedInAtMs = o.optLong("signedInAtMs", System.currentTimeMillis()),
                        ),
                    )
                }
            }
            val activeAcc = loaded.firstOrNull { it.isActive } ?: loaded.firstOrNull()
            _accounts.value = loaded.map { it.copy(isActive = it.id == activeAcc?.id) }
            _account.value = activeAcc
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey)?.let { return it }

        fun generate(strongBox: Boolean): SecretKey {
            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            val builder = KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .setKeySize(256)
            if (strongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                builder.setIsStrongBoxBacked(true)
            }
            keyGen.init(builder.build())
            return keyGen.generateKey()
        }

        // Prefer dedicated StrongBox HSM when available, falling back smoothly to hardware TEE Keystore
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { generate(strongBox = true) }.getOrElse { generate(strongBox = false) }
        } else {
            generate(strongBox = false)
        }
    }

    private fun encryptWithKeystore(plainText: String, aadLabel: String): String {
        val plainBytes = plainText.toByteArray(Charsets.UTF_8)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            cipher.updateAAD(aadLabel.toByteArray(Charsets.UTF_8))
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(plainBytes)
            val combined = ByteArray(2 + iv.size + cipherBytes.size)
            combined[0] = VAULT_FORMAT_V2
            combined[1] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 2, iv.size)
            System.arraycopy(cipherBytes, 0, combined, 2 + iv.size, cipherBytes.size)
            Base64.encodeToString(combined, Base64.NO_WRAP)
        } finally {
            plainBytes.fill(0)
        }
    }

    private fun decryptWithKeystore(base64Payload: String, aadLabel: String): String {
        val combined = Base64.decode(base64Payload, Base64.NO_WRAP)
        require(combined.size > 16) { "Corrupted encrypted vault entry" }
        val isV2 = combined[0] == VAULT_FORMAT_V2
        val headerOffset = if (isV2) 2 else 1
        val ivLen = combined[if (isV2) 1 else 0].toInt() and 0xFF
        require(ivLen in 12..16 && combined.size > headerOffset + ivLen + 16) { "Invalid IV header" }
        val iv = combined.copyOfRange(headerOffset, headerOffset + ivLen)
        val cipherBytes = combined.copyOfRange(headerOffset + ivLen, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        if (isV2) {
            cipher.updateAAD(aadLabel.toByteArray(Charsets.UTF_8))
        }
        val plainBytes = cipher.doFinal(cipherBytes)
        return try {
            String(plainBytes, Charsets.UTF_8)
        } finally {
            plainBytes.fill(0)
        }
    }

    companion object {
        private const val VAULT_FORMAT_V2: Byte = 2
        private const val KEYSTORE_ALIAS = "streamforge_auth_aes_key"
        private const val KEY_VAULT_JSON = "enc_multi_account_vault"
        private const val KEY_TOKEN_PREFIX = "enc_tok_"
        private const val KEY_COOKIES_PREFIX = "enc_cookies_"
    }
}
