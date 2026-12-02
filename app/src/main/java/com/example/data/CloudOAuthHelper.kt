package com.example.data

import com.example.BuildConfig
import com.example.model.CloudAccount
import com.example.model.CloudAuthType
import com.example.model.CloudProvider
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID

object CloudOAuthHelper {
    const val REDIRECT_URI = "com.ex.plorer://oauth2callback"
    const val CALLBACK_SCHEME = "com.ex.plorer"
    const val CALLBACK_HOST = "oauth2callback"

    private val googleClientIdRegex = Regex("^[A-Za-z0-9._-]+\\.apps\\.googleusercontent\\.com$")
    private val uuidRegex = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
    private val alphaNumIdRegex = Regex("^[A-Za-z0-9._-]+$")

    private fun rawClientId(provider: CloudProvider): String = when (provider) {
        CloudProvider.GOOGLE_DRIVE -> {
            val envId = BuildConfig.GOOGLE_DRIVE_CLIENT_ID.trim()
            if (validateClientId(CloudProvider.GOOGLE_DRIVE, envId) == null) {
                envId
            } else {
                BuildConfig.PROVISIONED_GOOGLE_OAUTH_CLIENT_ID.trim().ifBlank { envId }
            }
        }
        CloudProvider.ONEDRIVE -> BuildConfig.ONEDRIVE_CLIENT_ID
        CloudProvider.DROPBOX -> BuildConfig.DROPBOX_APP_KEY
        CloudProvider.BOX -> BuildConfig.BOX_CLIENT_ID
        CloudProvider.PCLOUD -> BuildConfig.PCLOUD_CLIENT_ID
        CloudProvider.YANDEX_DISK -> BuildConfig.YANDEX_DISK_CLIENT_ID
        CloudProvider.MEGA,
        CloudProvider.FILEN,
        CloudProvider.WEBDAV,
        CloudProvider.MEDIAFIRE,
        CloudProvider.DEGOO,
        CloudProvider.JIOCLOUD,
        CloudProvider.NEXTCLOUD_WEBDAV -> ""
    }.trim()

    private fun isPlaceholderValue(value: String): Boolean {
        val v = value.trim()
        if (v.isBlank()) return true
        val upper = v.uppercase(Locale.US)
        return upper.startsWith("YOUR_") ||
            upper.startsWith("MY_") ||
            upper == "PLACEHOLDER" ||
            upper == "REPLACE_ME" ||
            upper == "CHANGEME" ||
            upper == "TEST" ||
            upper == "DUMMY" ||
            upper == "NONE" ||
            upper == "NULL" ||
            (v.all { it.isDigit() } && v.length < 8)
    }

    /**
     * Validates that [raw] matches the expected OAuth Client ID format for [provider].
     * Returns null when valid, or an actionable diagnostic message when invalid.
     */
    fun validateClientId(provider: CloudProvider, raw: String): String? {
        if (!provider.supportsOAuth2) return "${provider.displayName} does not use OAuth 2.0."
        val trimmed = raw.trim()
        if (isPlaceholderValue(trimmed)) {
            return when (provider) {
                CloudProvider.GOOGLE_DRIVE ->
                    "GOOGLE_DRIVE_CLIENT_ID is not configured with a real Google OAuth Client ID (must end with .apps.googleusercontent.com)."
                CloudProvider.ONEDRIVE ->
                    "ONEDRIVE_CLIENT_ID is not configured with a valid Microsoft Entra Application (UUID) Client ID."
                else ->
                    "${provider.secretKeyName} is not configured with a valid ${provider.displayName} OAuth Client ID."
            }
        }
        return when (provider) {
            CloudProvider.GOOGLE_DRIVE -> {
                if (!googleClientIdRegex.matches(trimmed)) {
                    "GOOGLE_DRIVE_CLIENT_ID must be a Google Cloud OAuth 2.0 Client ID ending in .apps.googleusercontent.com."
                } else null
            }
            CloudProvider.ONEDRIVE -> {
                if (!uuidRegex.matches(trimmed)) {
                    "ONEDRIVE_CLIENT_ID must be a valid Microsoft Azure Application (Client) ID UUID."
                } else null
            }
            CloudProvider.DROPBOX -> {
                if (trimmed.length !in 10..64 || !alphaNumIdRegex.matches(trimmed) || trimmed.none { it.isLetter() }) {
                    "DROPBOX_APP_KEY must be a valid Dropbox App Key (10+ alphanumeric characters)."
                } else null
            }
            CloudProvider.BOX -> {
                if (trimmed.length !in 16..64 || !alphaNumIdRegex.matches(trimmed)) {
                    "BOX_CLIENT_ID must be a valid Box OAuth Client ID (16+ characters)."
                } else null
            }
            CloudProvider.PCLOUD -> {
                if (trimmed.length !in 8..64 || !alphaNumIdRegex.matches(trimmed) || trimmed.none { it.isLetter() }) {
                    "PCLOUD_CLIENT_ID must be a valid pCloud OAuth Client ID."
                } else null
            }
            CloudProvider.YANDEX_DISK -> {
                if (trimmed.length !in 16..64 || !alphaNumIdRegex.matches(trimmed)) {
                    "YANDEX_DISK_CLIENT_ID must be a valid Yandex OAuth Client ID (16+ characters)."
                } else null
            }
            CloudProvider.MEGA,
            CloudProvider.FILEN,
            CloudProvider.WEBDAV,
            CloudProvider.MEDIAFIRE,
            CloudProvider.DEGOO,
            CloudProvider.JIOCLOUD,
            CloudProvider.NEXTCLOUD_WEBDAV -> null
        }
    }

    fun getClientId(
        provider: CloudProvider,
        customCredentials: CustomOAuthCredentials? = null
    ): String {
        val customId = customCredentials?.clientId?.trim().orEmpty()
        if (customId.isNotBlank() && validateClientId(provider, customId) == null) {
            return customId
        }
        val raw = rawClientId(provider)
        return if (validateClientId(provider, raw) == null) raw else ""
    }

    fun getClientIdValidationMessage(
        provider: CloudProvider,
        customCredentials: CustomOAuthCredentials? = null
    ): String? {
        val customId = customCredentials?.clientId?.trim().orEmpty()
        if (customId.isNotBlank()) {
            return validateClientId(provider, customId)
        }
        return validateClientId(provider, rawClientId(provider))
    }

    fun getClientSecret(
        provider: CloudProvider,
        customCredentials: CustomOAuthCredentials? = null
    ): String {
        val customId = customCredentials?.clientId?.trim().orEmpty()
        if (customId.isNotBlank() && validateClientId(provider, customId) == null) {
            return customCredentials?.clientSecret?.trim().orEmpty()
        }
        val raw = when (provider) {
            CloudProvider.GOOGLE_DRIVE -> BuildConfig.GOOGLE_DRIVE_CLIENT_SECRET
            else -> ""
        }.trim()
        if (isPlaceholderValue(raw) || raw.length < 8) return ""
        return raw
    }

    fun isOAuthConfigured(
        provider: CloudProvider,
        customCredentials: CustomOAuthCredentials? = null
    ): Boolean = provider.supportsOAuth2 && getClientId(provider, customCredentials).isNotBlank()

    fun buildAuthorizationUrl(
        provider: CloudProvider,
        state: String,
        codeVerifier: String,
        useEuRegion: Boolean = false,
        clientIdOverride: String? = null,
        redirectUri: String = REDIRECT_URI,
        useImplicitToken: Boolean = false,
        loginHint: String? = null
    ): String {
        val clientId = (clientIdOverride?.takeIf { it.isNotBlank() } ?: getClientId(provider)).trim()
        val validationError = validateClientId(provider, clientId)
        require(validationError == null) { validationError ?: "OAuth Client ID not configured for ${provider.displayName}" }
        val challenge = CloudAccountsRepository.computePkceChallengeS256(codeVerifier)

        return when (provider) {
            CloudProvider.GOOGLE_DRIVE -> {
                val params = LinkedHashMap<String, String>().apply {
                    put("client_id", clientId)
                    put("redirect_uri", redirectUri)
                    put("scope", "https://www.googleapis.com/auth/drive https://www.googleapis.com/auth/userinfo.email")
                    put("state", state)
                    if (useImplicitToken) {
                        put("response_type", "token")
                        put("include_granted_scopes", "true")
                        put("prompt", if (loginHint.isNullOrBlank()) "select_account consent" else "consent")
                    } else {
                        put("response_type", "code")
                        put("access_type", "offline")
                        put("prompt", if (loginHint.isNullOrBlank()) "select_account consent" else "consent")
                        put("code_challenge", challenge)
                        put("code_challenge_method", "S256")
                    }
                    if (!loginHint.isNullOrBlank()) {
                        put("login_hint", loginHint.trim())
                    }
                }
                buildUrl("https://accounts.google.com/o/oauth2/v2/auth", params)
            }
            CloudProvider.ONEDRIVE -> buildUrl(
                "https://login.microsoftonline.com/common/oauth2/v2.0/authorize",
                mapOf(
                    "client_id" to clientId,
                    "redirect_uri" to REDIRECT_URI,
                    "response_type" to "code",
                    "scope" to "Files.ReadWrite.All User.Read offline_access",
                    "state" to state,
                    "code_challenge" to challenge,
                    "code_challenge_method" to "S256"
                )
            )
            CloudProvider.DROPBOX -> buildUrl(
                "https://www.dropbox.com/oauth2/authorize",
                mapOf(
                    "client_id" to clientId,
                    "redirect_uri" to REDIRECT_URI,
                    "response_type" to "code",
                    "token_access_type" to "offline",
                    "state" to state,
                    "code_challenge" to challenge,
                    "code_challenge_method" to "S256"
                )
            )
            CloudProvider.BOX -> buildUrl(
                "https://account.box.com/api/oauth2/authorize",
                mapOf(
                    "client_id" to clientId,
                    "redirect_uri" to REDIRECT_URI,
                    "response_type" to "code",
                    "state" to state,
                    "code_challenge" to challenge,
                    "code_challenge_method" to "S256"
                )
            )
            CloudProvider.PCLOUD -> {
                val base = if (useEuRegion) "https://my.pcloud.com/oauth2/authorize" else "https://my.pcloud.com/oauth2/authorize"
                buildUrl(
                    base,
                    mapOf(
                        "client_id" to clientId,
                        "redirect_uri" to REDIRECT_URI,
                        "response_type" to "code",
                        "state" to state
                    )
                )
            }
            CloudProvider.YANDEX_DISK -> buildUrl(
                "https://oauth.yandex.com/authorize",
                mapOf(
                    "client_id" to clientId,
                    "redirect_uri" to REDIRECT_URI,
                    "response_type" to "code",
                    "state" to state,
                    "code_challenge" to challenge,
                    "code_challenge_method" to "S256"
                )
            )
            CloudProvider.MEGA,
            CloudProvider.FILEN,
            CloudProvider.WEBDAV,
            CloudProvider.MEDIAFIRE,
            CloudProvider.DEGOO,
            CloudProvider.JIOCLOUD,
            CloudProvider.NEXTCLOUD_WEBDAV -> error("${provider.displayName} uses Android provider or WebDAV login")
        }
    }

    fun exchangeAuthorizationCode(
        provider: CloudProvider,
        code: String,
        codeVerifier: String,
        useEuRegion: Boolean = false,
        redirectUri: String = REDIRECT_URI,
        clientIdOverride: String? = null,
        clientSecret: String = ""
    ): Result<CloudAccount> = runCatching {
        val clientId = (clientIdOverride?.takeIf { it.isNotBlank() } ?: getClientId(provider)).trim()
        require(clientId.isNotBlank()) { "OAuth Client ID not configured for ${provider.displayName}" }
        val cleanCode = code.trim()
        require(cleanCode.isNotBlank()) { "Authorization code missing" }

        val tokenUrl = when (provider) {
            CloudProvider.GOOGLE_DRIVE -> "https://oauth2.googleapis.com/token"
            CloudProvider.ONEDRIVE -> "https://login.microsoftonline.com/common/oauth2/v2.0/token"
            CloudProvider.DROPBOX -> "https://api.dropboxapi.com/oauth2/token"
            CloudProvider.BOX -> "https://api.box.com/oauth2/token"
            CloudProvider.PCLOUD -> if (useEuRegion) "https://eapi.pcloud.com/oauth2_token" else "https://api.pcloud.com/oauth2_token"
            CloudProvider.YANDEX_DISK -> "https://oauth.yandex.com/token"
            else -> error("OAuth not supported for ${provider.displayName}")
        }

        val resolvedSecret = clientSecret.trim().ifBlank { getClientSecret(provider) }
        val formParams = LinkedHashMap<String, String>().apply {
            put("grant_type", "authorization_code")
            put("code", cleanCode)
            put("client_id", clientId)
            if (resolvedSecret.isNotBlank()) {
                put("client_secret", resolvedSecret)
            }
            put("redirect_uri", redirectUri)
            if (provider != CloudProvider.PCLOUD) {
                put("code_verifier", codeVerifier)
            }
        }

        val respJson = postFormJson(tokenUrl, formParams)
        val accessToken = respJson.optString("access_token", "").trim()
        if (accessToken.isBlank()) {
            val errDesc = respJson.optString("error_description")
                .ifBlank { respJson.optString("error", "Token exchange failed") }
            error(errDesc)
        }
        val refreshToken = respJson.optString("refresh_token", "").trim()
        val expiresInSec = respJson.optLong("expires_in", 3600L).coerceAtLeast(60L)
        val expiresAtMs = System.currentTimeMillis() + (expiresInSec - 60L).coerceAtLeast(30L) * 1000L
        val endpoint = when (provider) {
            CloudProvider.PCLOUD -> {
                val locId = respJson.optInt("locationid", if (useEuRegion) 2 else 1)
                if (locId == 2 || useEuRegion) "https://eapi.pcloud.com" else "https://api.pcloud.com"
            }
            else -> ""
        }

        val profile = fetchUserProfile(provider, accessToken, endpoint)
        CloudAccount(
            id = "${provider.name.lowercase(Locale.US)}_${UUID.randomUUID().toString().take(12)}",
            provider = provider,
            authType = CloudAuthType.OAUTH2,
            displayName = profile.displayName.ifBlank { provider.displayName },
            accountEmail = profile.email,
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresAtMs = expiresAtMs,
            endpointUrl = endpoint,
            quotaUsedBytes = profile.quotaUsedBytes,
            quotaTotalBytes = profile.quotaTotalBytes,
            connectedAtMs = System.currentTimeMillis()
        )
    }

    fun completeDirectTokenLogin(
        provider: CloudProvider,
        accessToken: String,
        expiresInSec: Long = 3600L,
        useEuRegion: Boolean = false
    ): Result<CloudAccount> = runCatching {
        val cleanToken = accessToken.trim()
        require(cleanToken.isNotBlank()) { "Access token missing" }
        val expiresAtMs = System.currentTimeMillis() + (expiresInSec.coerceAtLeast(60L) - 60L).coerceAtLeast(30L) * 1000L
        val endpoint = when (provider) {
            CloudProvider.PCLOUD -> if (useEuRegion) "https://eapi.pcloud.com" else "https://api.pcloud.com"
            else -> ""
        }
        val profile = fetchUserProfile(provider, cleanToken, endpoint)
        CloudAccount(
            id = "${provider.name.lowercase(Locale.US)}_${UUID.randomUUID().toString().take(12)}",
            provider = provider,
            authType = CloudAuthType.OAUTH2,
            displayName = profile.displayName.ifBlank { provider.displayName },
            accountEmail = profile.email,
            accessToken = cleanToken,
            refreshToken = "",
            expiresAtMs = expiresAtMs,
            endpointUrl = endpoint,
            quotaUsedBytes = profile.quotaUsedBytes,
            quotaTotalBytes = profile.quotaTotalBytes,
            connectedAtMs = System.currentTimeMillis()
        )
    }

    fun refreshAccessTokenIfNeeded(
        account: CloudAccount,
        repo: CloudAccountsRepository
    ): CloudAccount {
        if (account.authType != CloudAuthType.OAUTH2) return account
        if (account.refreshToken.isBlank()) return account
        val now = System.currentTimeMillis()
        if (account.expiresAtMs > 0L && now < account.expiresAtMs - 60_000L) {
            return account
        }
        val customCreds = repo.getCustomOAuthCredentials(account.provider)
        val clientId = getClientId(account.provider, customCreds)
        if (clientId.isBlank()) return account

        val tokenUrl = when (account.provider) {
            CloudProvider.GOOGLE_DRIVE -> "https://oauth2.googleapis.com/token"
            CloudProvider.ONEDRIVE -> "https://login.microsoftonline.com/common/oauth2/v2.0/token"
            CloudProvider.DROPBOX -> "https://api.dropboxapi.com/oauth2/token"
            CloudProvider.BOX -> "https://api.box.com/oauth2/token"
            CloudProvider.YANDEX_DISK -> "https://oauth.yandex.com/token"
            else -> return account
        }
        val clientSecret = getClientSecret(account.provider, customCreds)
        val form = LinkedHashMap<String, String>().apply {
            put("grant_type", "refresh_token")
            put("refresh_token", account.refreshToken)
            put("client_id", clientId)
            if (clientSecret.isNotBlank()) {
                put("client_secret", clientSecret)
            }
        }
        return runCatching {
            val json = postFormJson(tokenUrl, form)
            val newAccess = json.optString("access_token", "").trim()
            if (newAccess.isBlank()) return@runCatching account
            val newRefresh = json.optString("refresh_token", "").trim().ifBlank { account.refreshToken }
            val expiresIn = json.optLong("expires_in", 3600L).coerceAtLeast(60L)
            val newExpiry = System.currentTimeMillis() + (expiresIn - 60L).coerceAtLeast(30L) * 1000L
            repo.updateTokens(account.id, newAccess, newRefresh, newExpiry)
            account.copy(accessToken = newAccess, refreshToken = newRefresh, expiresAtMs = newExpiry)
        }.getOrDefault(account)
    }

    /**
     * Validates a user-entered WebDAV cloud URL:
     * - Enforces HTTPS by default; HTTP is permitted only for private LAN/loopback hosts when explicitly allowed.
     * - Rejects dangerous schemes (file:, javascript:, data:) and cloud metadata IPs (169.254.169.254, etc.).
     */
    fun validateWebDavUrl(rawUrl: String, allowLocalHttp: Boolean = false): Result<String> = runCatching {
        val trimmed = rawUrl.trim()
        require(trimmed.isNotBlank()) { "Enter a WebDAV server URL" }
        val lower = trimmed.lowercase(Locale.US)
        require(!lower.startsWith("javascript:") && !lower.startsWith("file:") && !lower.startsWith("data:")) {
            "Unsupported URL scheme"
        }
        val withScheme = if ("://" in trimmed) trimmed else "https://$trimmed"
        val uri = URI(withScheme)
        val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
        val host = uri.host?.lowercase(Locale.US).orEmpty()
        require(host.isNotBlank()) { "Invalid server host" }

        // Block link-local & cloud metadata endpoints
        require(!isBlockedMetadataHost(host)) {
            "Blocked internal metadata host"
        }

        when (scheme) {
            "https" -> Unit
            "http" -> {
                val isPrivateLan = isPrivateLanOrLoopbackHost(host)
                require(allowLocalHttp && isPrivateLan) {
                    "HTTPS is required for cloud WebDAV servers (HTTP allowed only for private LAN)"
                }
            }
            else -> error("Only HTTPS URLs are allowed")
        }
        uri.toASCIIString().trimEnd('/')
    }

    fun sanitizeCloudName(raw: String, fallback: String = "cloud_file"): String {
        val cleaned = raw
            .replace('\u0000', '_')
            .replace('\\', '_')
            .replace('/', '_')
            .trim()
        if (cleaned.isBlank() || cleaned == "." || cleaned == ".." || cleaned.contains("..")) {
            return fallback
        }
        return cleaned.take(180)
    }

    private fun isBlockedMetadataHost(host: String): Boolean {
        val h = host.trim('[', ']').lowercase(Locale.US)
        return h == "169.254.169.254" ||
            h.startsWith("169.254.") ||
            h == "metadata.google.internal" ||
            h == "metadata" ||
            h == "fd00:ec2::254"
    }

    private fun isPrivateLanOrLoopbackHost(host: String): Boolean {
        val h = host.trim('[', ']').lowercase(Locale.US)
        if (h == "localhost" || h == "127.0.0.1" || h == "::1" || h.endsWith(".local")) return true
        if (h.startsWith("10.") || h.startsWith("192.168.")) return true
        if (h.startsWith("172.")) {
            val second = h.split('.').getOrNull(1)?.toIntOrNull() ?: return false
            if (second in 16..31) return true
        }
        return false
    }

    private data class UserProfileInfo(
        val displayName: String = "",
        val email: String = "",
        val quotaUsedBytes: Long = -1L,
        val quotaTotalBytes: Long = -1L
    )

    private fun fetchUserProfile(
        provider: CloudProvider,
        accessToken: String,
        endpointUrl: String
    ): UserProfileInfo = runCatching {
        when (provider) {
            CloudProvider.GOOGLE_DRIVE -> {
                val json = getJson(
                    "https://www.googleapis.com/drive/v3/about?fields=user(displayName,emailAddress),storageQuota(usage,limit)",
                    accessToken
                )
                val user = json.optJSONObject("user")
                val quota = json.optJSONObject("storageQuota")
                val email = user?.optString("emailAddress", "").orEmpty()
                val name = user?.optString("displayName", "").orEmpty().ifBlank { email }
                UserProfileInfo(
                    displayName = if (name.isNotBlank()) "Google Drive ($name)" else "Google Drive",
                    email = email,
                    quotaUsedBytes = quota?.optString("usage", "")?.toLongOrNull() ?: -1L,
                    quotaTotalBytes = quota?.optString("limit", "")?.toLongOrNull() ?: -1L
                )
            }
            CloudProvider.ONEDRIVE -> {
                val me = getJson("https://graph.microsoft.com/v1.0/me", accessToken)
                val drive = runCatching { getJson("https://graph.microsoft.com/v1.0/me/drive", accessToken) }.getOrNull()
                val quota = drive?.optJSONObject("quota")
                val email = me.optString("mail", "").ifBlank { me.optString("userPrincipalName", "") }
                val name = me.optString("displayName", "").ifBlank { email }
                UserProfileInfo(
                    displayName = if (name.isNotBlank()) "OneDrive ($name)" else "OneDrive",
                    email = email,
                    quotaUsedBytes = quota?.optLong("used", -1L) ?: -1L,
                    quotaTotalBytes = quota?.optLong("total", -1L) ?: -1L
                )
            }
            CloudProvider.DROPBOX -> {
                val acc = postJson("https://api.dropboxapi.com/2/users/get_current_account", accessToken, "null")
                val space = runCatching {
                    postJson("https://api.dropboxapi.com/2/users/get_space_usage", accessToken, "null")
                }.getOrNull()
                val email = acc.optString("email", "")
                val name = acc.optJSONObject("name")?.optString("display_name", "").orEmpty().ifBlank { email }
                val total = space?.optJSONObject("allocation")?.optLong("allocated", -1L) ?: -1L
                val used = space?.optLong("used", -1L) ?: -1L
                UserProfileInfo(
                    displayName = if (name.isNotBlank()) "Dropbox ($name)" else "Dropbox",
                    email = email,
                    quotaUsedBytes = used,
                    quotaTotalBytes = total
                )
            }
            CloudProvider.BOX -> {
                val me = getJson("https://api.box.com/2.0/users/me", accessToken)
                val email = me.optString("login", "")
                val name = me.optString("name", "").ifBlank { email }
                UserProfileInfo(
                    displayName = if (name.isNotBlank()) "Box ($name)" else "Box",
                    email = email,
                    quotaUsedBytes = me.optLong("space_used", -1L),
                    quotaTotalBytes = me.optLong("space_amount", -1L)
                )
            }
            CloudProvider.PCLOUD -> {
                val base = endpointUrl.ifBlank { "https://api.pcloud.com" }
                val info = getJson("$base/userinfo", accessToken)
                val email = info.optString("email", "")
                UserProfileInfo(
                    displayName = if (email.isNotBlank()) "pCloud ($email)" else "pCloud",
                    email = email,
                    quotaUsedBytes = info.optLong("usedquota", -1L),
                    quotaTotalBytes = info.optLong("quota", -1L)
                )
            }
            CloudProvider.YANDEX_DISK -> {
                val disk = getJson("https://cloud-api.yandex.net/v1/disk/", accessToken, authScheme = "OAuth")
                val user = disk.optJSONObject("user")
                val login = user?.optString("login", "").orEmpty()
                val name = user?.optString("display_name", "").orEmpty().ifBlank { login }
                UserProfileInfo(
                    displayName = if (name.isNotBlank()) "Yandex Disk ($name)" else "Yandex Disk",
                    email = login,
                    quotaUsedBytes = disk.optLong("used_space", -1L),
                    quotaTotalBytes = disk.optLong("total_space", -1L)
                )
            }
            else -> UserProfileInfo(displayName = provider.displayName)
        }
    }.getOrDefault(UserProfileInfo(displayName = provider.displayName))

    private fun buildUrl(base: String, params: Map<String, String>): String {
        val qs = params.entries.joinToString("&") { (k, v) ->
            val ek = URLEncoder.encode(k, "UTF-8").replace("+", "%20")
            val ev = URLEncoder.encode(v, "UTF-8").replace("+", "%20")
            "$ek=$ev"
        }
        return "$base?$qs"
    }

    private fun postFormJson(url: String, params: Map<String, String>): JSONObject {
        val body = params.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }.toByteArray(Charsets.UTF_8)
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            conn.outputStream.use { it.write(body) }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val text = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            if (text.isBlank()) JSONObject() else JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    private fun getJson(url: String, token: String, authScheme: String = "Bearer"): JSONObject {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Authorization", "$authScheme $token")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val stream = if (conn.responseCode in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val text = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            if (text.isBlank()) JSONObject() else JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    private fun postJson(url: String, token: String, jsonBody: String): JSONObject {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val text = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            if (text.isBlank()) JSONObject() else JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }
}
