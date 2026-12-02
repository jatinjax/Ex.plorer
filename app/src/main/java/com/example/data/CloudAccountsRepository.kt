package com.example.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.model.CloudAccount
import com.example.model.CloudAuthType
import com.example.model.CloudProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class CustomOAuthCredentials(
    val clientId: String = "",
    val clientSecret: String = ""
)

data class PendingOAuthSession(
    val provider: CloudProvider,
    val state: String,
    val codeVerifier: String,
    val redirectUri: String = CloudOAuthHelper.REDIRECT_URI,
    val useEuRegion: Boolean = false,
    val clientId: String = "",
    val clientSecret: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

class CloudAccountsRepository(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val crypto = CloudSecretCipher()

    private val _accounts = MutableStateFlow(loadAccounts())
    val accounts: StateFlow<List<CloudAccount>> = _accounts.asStateFlow()

    private val _customOAuthCredentials = MutableStateFlow(loadCustomOAuthCredentials())
    val customOAuthCredentials: StateFlow<Map<CloudProvider, CustomOAuthCredentials>> =
        _customOAuthCredentials.asStateFlow()

    @Volatile
    private var pendingOAuthSession: PendingOAuthSession? = null

    fun getAccountById(id: String): CloudAccount? = _accounts.value.firstOrNull { it.id == id }

    fun upsertAccount(account: CloudAccount) {
        val list = _accounts.value.toMutableList()
        val idx = list.indexOfFirst { it.id == account.id }
        if (idx >= 0) list[idx] = account else list.add(account)
        _accounts.value = list
        saveAccounts(list)
    }

    fun updateTokens(
        accountId: String,
        accessToken: String,
        refreshToken: String? = null,
        expiresAtMs: Long
    ) {
        val current = getAccountById(accountId) ?: return
        upsertAccount(
            current.copy(
                accessToken = accessToken,
                refreshToken = refreshToken?.takeIf { it.isNotBlank() } ?: current.refreshToken,
                expiresAtMs = expiresAtMs
            )
        )
    }

    fun removeAccount(accountId: String) {
        val next = _accounts.value.filterNot { it.id == accountId }
        _accounts.value = next
        saveAccounts(next)
    }

    fun getCustomOAuthCredentials(provider: CloudProvider): CustomOAuthCredentials? =
        _customOAuthCredentials.value[provider]

    fun saveCustomOAuthCredentials(provider: CloudProvider, clientId: String, clientSecret: String = "") {
        val next = _customOAuthCredentials.value.toMutableMap()
        val cleanId = clientId.trim()
        val cleanSecret = clientSecret.trim()
        if (cleanId.isBlank()) {
            next.remove(provider)
        } else {
            next[provider] = CustomOAuthCredentials(clientId = cleanId, clientSecret = cleanSecret)
        }
        _customOAuthCredentials.value = next
        persistCustomOAuthCredentials(next)
    }

    fun clearCustomOAuthCredentials(provider: CloudProvider) {
        val next = _customOAuthCredentials.value.toMutableMap()
        next.remove(provider)
        _customOAuthCredentials.value = next
        persistCustomOAuthCredentials(next)
    }

    fun createPendingOAuthSession(
        provider: CloudProvider,
        useEuRegion: Boolean = false,
        redirectUri: String = CloudOAuthHelper.REDIRECT_URI,
        clientId: String = "",
        clientSecret: String = ""
    ): PendingOAuthSession {
        val rng = SecureRandom()
        val verifierBytes = ByteArray(32).also { rng.nextBytes(it) }
        val stateBytes = ByteArray(24).also { rng.nextBytes(it) }
        val codeVerifier = Base64.encodeToString(verifierBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val state = Base64.encodeToString(stateBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val session = PendingOAuthSession(
            provider = provider,
            state = state,
            codeVerifier = codeVerifier,
            redirectUri = redirectUri,
            useEuRegion = useEuRegion,
            clientId = clientId,
            clientSecret = clientSecret
        )
        pendingOAuthSession = session
        return session
    }

    fun consumePendingOAuthSession(returnedState: String): PendingOAuthSession? {
        val current = pendingOAuthSession ?: return null
        pendingOAuthSession = null
        val ageMs = System.currentTimeMillis() - current.createdAtMs
        if (ageMs > OAUTH_SESSION_TTL_MS) return null
        if (!MessageDigest.isEqual(current.state.toByteArray(Charsets.UTF_8), returnedState.toByteArray(Charsets.UTF_8))) {
            return null
        }
        return current
    }

    fun clearPendingOAuthSession() {
        pendingOAuthSession = null
    }

    private fun loadAccounts(): List<CloudAccount> {
        val raw = prefs.getString(KEY_ACCOUNTS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val provider = runCatching {
                        CloudProvider.valueOf(obj.getString("provider"))
                    }.getOrNull() ?: continue
                    val authType = runCatching {
                        CloudAuthType.valueOf(obj.getString("authType"))
                    }.getOrNull() ?: CloudAuthType.OAUTH2
                    add(
                        CloudAccount(
                            id = obj.getString("id"),
                            provider = provider,
                            authType = authType,
                            displayName = obj.optString("displayName", provider.displayName),
                            accountEmail = obj.optString("accountEmail", ""),
                            accessToken = crypto.decrypt(obj.optString("accessTokenEnc", "")),
                            refreshToken = crypto.decrypt(obj.optString("refreshTokenEnc", "")),
                            expiresAtMs = obj.optLong("expiresAtMs", 0L),
                            endpointUrl = obj.optString("endpointUrl", ""),
                            username = obj.optString("username", ""),
                            password = crypto.decrypt(obj.optString("passwordEnc", "")),
                            safTreeUri = obj.optString("safTreeUri", ""),
                            safRootDocId = obj.optString("safRootDocId", ""),
                            quotaUsedBytes = obj.optLong("quotaUsedBytes", -1L),
                            quotaTotalBytes = obj.optLong("quotaTotalBytes", -1L),
                            connectedAtMs = obj.optLong("connectedAtMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveAccounts(list: List<CloudAccount>) {
        val arr = JSONArray()
        list.forEach { acc ->
            arr.put(JSONObject().apply {
                put("id", acc.id)
                put("provider", acc.provider.name)
                put("authType", acc.authType.name)
                put("displayName", acc.displayName)
                put("accountEmail", acc.accountEmail)
                put("accessTokenEnc", crypto.encrypt(acc.accessToken))
                put("refreshTokenEnc", crypto.encrypt(acc.refreshToken))
                put("expiresAtMs", acc.expiresAtMs)
                put("endpointUrl", acc.endpointUrl)
                put("username", acc.username)
                put("passwordEnc", crypto.encrypt(acc.password))
                put("safTreeUri", acc.safTreeUri)
                put("safRootDocId", acc.safRootDocId)
                put("quotaUsedBytes", acc.quotaUsedBytes)
                put("quotaTotalBytes", acc.quotaTotalBytes)
                put("connectedAtMs", acc.connectedAtMs)
            })
        }
        prefs.edit().putString(KEY_ACCOUNTS, arr.toString()).apply()
    }

    private fun loadCustomOAuthCredentials(): Map<CloudProvider, CustomOAuthCredentials> {
        val raw = prefs.getString(KEY_CUSTOM_OAUTH, null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                obj.keys().forEach { key ->
                    val provider = runCatching { CloudProvider.valueOf(key) }.getOrNull() ?: return@forEach
                    val entry = obj.optJSONObject(key) ?: return@forEach
                    val cid = crypto.decrypt(entry.optString("clientIdEnc", "")).trim()
                    val csec = crypto.decrypt(entry.optString("clientSecretEnc", "")).trim()
                    if (cid.isNotBlank()) {
                        put(provider, CustomOAuthCredentials(clientId = cid, clientSecret = csec))
                    }
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun persistCustomOAuthCredentials(map: Map<CloudProvider, CustomOAuthCredentials>) {
        val root = JSONObject()
        map.forEach { (provider, creds) ->
            root.put(
                provider.name,
                JSONObject().apply {
                    put("clientIdEnc", crypto.encrypt(creds.clientId))
                    put("clientSecretEnc", crypto.encrypt(creds.clientSecret))
                }
            )
        }
        prefs.edit().putString(KEY_CUSTOM_OAUTH, root.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "xplorer_cloud_accounts_secure"
        private const val KEY_ACCOUNTS = "cloud_accounts_v1"
        private const val KEY_CUSTOM_OAUTH = "cloud_custom_oauth_v1"
        private const val OAUTH_SESSION_TTL_MS = 10 * 60 * 1000L

        fun computePkceChallengeS256(codeVerifier: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(codeVerifier.toByteArray(Charsets.US_ASCII))
            return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        }
    }
}

/**
 * Encrypts cloud OAuth tokens and WebDAV passwords using Android Keystore AES-256-GCM.
 * Gracefully degrades to Base64 obfuscation only in non-Keystore JVM unit test sandboxes.
 */
private class CloudSecretCipher {
    private val keyAlias = "xplorer_cloud_token_aes_key"

    private fun getOrCreateKey(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(keyAlias, null) as? SecretKey)?.let { return@runCatching it }
        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        keyGen.generateKey()
    }.getOrNull()

    fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        val key = getOrCreateKey()
        if (key != null) {
            return runCatching {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key)
                val iv = cipher.iv
                val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
                val combined = ByteArray(1 + iv.size + encrypted.size)
                combined[0] = iv.size.toByte()
                System.arraycopy(iv, 0, combined, 1, iv.size)
                System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
                "ks:" + Base64.encodeToString(combined, Base64.NO_WRAP)
            }.getOrElse { "" }
        }
        return "jvm:" + Base64.encodeToString(plain.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
    }

    fun decrypt(stored: String): String {
        if (stored.isEmpty()) return ""
        if (stored.startsWith("ks:")) {
            val key = getOrCreateKey() ?: return ""
            return runCatching {
                val combined = Base64.decode(stored.removePrefix("ks:"), Base64.NO_WRAP)
                if (combined.size < 14) return@runCatching ""
                val ivLen = combined[0].toInt() and 0xFF
                if (combined.size <= 1 + ivLen) return@runCatching ""
                val iv = combined.copyOfRange(1, 1 + ivLen)
                val cipherBytes = combined.copyOfRange(1 + ivLen, combined.size)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
            }.getOrDefault("")
        }
        if (stored.startsWith("jvm:")) {
            return runCatching {
                String(Base64.decode(stored.removePrefix("jvm:"), Base64.NO_WRAP), Charsets.UTF_8)
            }.getOrDefault("")
        }
        return ""
    }
}
