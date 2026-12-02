package com.example.data

import android.content.Context
import android.net.wifi.WifiManager
import com.example.util.Formatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.PushbackInputStream
import java.io.RandomAccessFile
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class WifiSecurityConfig(
    val requireAuth: Boolean = false,
    val passcode: String = "",
    val readOnly: Boolean = false,
    val requireApproval: Boolean = false,
    val requireHttps: Boolean = false,
    val autoStopMinutes: Int = 0
) {
    companion object {
        fun secureDefault(): WifiSecurityConfig = WifiSecurityConfig(
            requireAuth = true,
            passcode = WifiFileServer.generateRandomPin(),
            readOnly = true,
            requireApproval = false,
            requireHttps = false,
            autoStopMinutes = 30
        )
    }
}

data class WifiClientInfo(
    val ip: String,
    val deviceLabel: String,
    val firstSeenMs: Long,
    val lastSeenMs: Long,
    val requestCount: Int = 1,
    val isApproved: Boolean = true,
    val isBlocked: Boolean = false
)

data class WifiServerState(
    val isRunning: Boolean = false,
    val url: String = "",
    val allUrls: List<String> = emptyList(),
    val port: Int = 8088,
    val sharedDirPath: String = "",
    val sharedSingleFileName: String? = null,
    val logs: List<String> = emptyList(),
    val error: String? = null,
    val security: WifiSecurityConfig = WifiSecurityConfig(),
    val activePasscode: String = "",
    val tlsFingerprintShort: String = "",
    val connectedClients: List<WifiClientInfo> = emptyList(),
    val pendingApprovals: List<WifiClientInfo> = emptyList(),
    val blockedIps: Set<String> = emptySet(),
    val lockedOutIps: Set<String> = emptySet(),
    val autoStopRemainingSec: Int = 0
)

class WifiFileServer(
    private val scope: CoroutineScope,
    private val context: Context? = null
) {
    private val _state = MutableStateFlow(WifiServerState())
    val state: StateFlow<WifiServerState> = _state.asStateFlow()

    @Volatile
    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null
    private var autoStopJob: Job? = null

    @Volatile
    private var sharedRoot: File = File("/")

    @Volatile
    private var sharedSingleFile: File? = null

    @Volatile
    private var tlsIdentity: LocalSendTlsIdentity? = null

    @Volatile
    private var activeSecurity: WifiSecurityConfig = WifiSecurityConfig()

    @Volatile
    private var passcodeSalt: ByteArray = ByteArray(0)

    @Volatile
    private var passcodeHash: ByteArray = ByteArray(0)

    @Volatile
    private var autoStopDeadlineMs: Long = 0L

    private data class SessionRecord(
        val token: String,
        val csrfToken: String,
        val clientIp: String,
        val expiresAtMs: Long
    )

    private data class FailureRecord(
        val timestamps: MutableList<Long> = mutableListOf(),
        var lockedUntilMs: Long = 0L
    )

    private val sessions = ConcurrentHashMap<String, SessionRecord>()
    private val failedAttempts = ConcurrentHashMap<String, FailureRecord>()
    private val blockedIps = ConcurrentHashMap.newKeySet<String>()
    private val approvedIps = ConcurrentHashMap.newKeySet<String>()
    private val pendingApprovals = ConcurrentHashMap<String, WifiClientInfo>()
    private val connectedClients = ConcurrentHashMap<String, WifiClientInfo>()

    fun start(
        rootOrFile: File,
        port: Int = 8088,
        security: WifiSecurityConfig = WifiSecurityConfig()
    ) {
        stop()
        val isSingle = rootOrFile.isFile
        sharedSingleFile = if (isSingle) rootOrFile else null
        sharedRoot = if (isSingle) (rootOrFile.parentFile ?: rootOrFile) else rootOrFile
        val requestedPort = if (port == 0) 0 else port.coerceIn(1024, 65535)

        val effectivePasscode = if (security.requireAuth) {
            security.passcode.trim().ifBlank { generateRandomPin() }
        } else {
            ""
        }
        val normalizedSecurity = security.copy(
            passcode = "",
            autoStopMinutes = security.autoStopMinutes.coerceIn(0, 240)
        )
        activeSecurity = normalizedSecurity
        if (normalizedSecurity.requireAuth) {
            storeHashedPasscode(effectivePasscode)
        } else {
            passcodeSalt = ByteArray(0)
            passcodeHash = ByteArray(0)
        }

        sessions.clear()
        failedAttempts.clear()
        blockedIps.clear()
        approvedIps.clear()
        pendingApprovals.clear()
        connectedClients.clear()

        serverJob = scope.launch(Dispatchers.IO) {
            try {
                if (context != null && tlsIdentity == null) {
                    tlsIdentity = runCatching { LocalSendTlsHelper.loadOrCreateIdentity(context) }.getOrNull()
                }
                val canUseTls = tlsIdentity != null
                val effectiveHttpsOnly = normalizedSecurity.requireHttps && canUseTls
                activeSecurity = normalizedSecurity.copy(requireHttps = effectiveHttpsOnly)

                val socket = bindServerSocket(requestedPort)
                serverSocket = socket
                val actualPort = socket.localPort
                val ips = getReachableIpv4Addresses(context)
                val primaryIp = ips.firstOrNull() ?: "127.0.0.1"
                val scheme = if (effectiveHttpsOnly) "https" else "http"
                val urls = (if (ips.isEmpty()) listOf("127.0.0.1") else ips).map { "$scheme://$it:$actualPort" }
                val primaryUrl = "$scheme://$primaryIp:$actualPort"
                val fpShort = tlsIdentity?.fingerprint?.let(::formatShortFingerprint).orEmpty()

                val initialLogs = buildList {
                    add("Server listening on 0.0.0.0:$actualPort")
                    add("Open in browser: $primaryUrl")
                    if (activeSecurity.requireAuth) add("Security: Passcode protection enabled")
                    if (activeSecurity.readOnly) add("Security: Read-Only mode active")
                    if (activeSecurity.requireApproval) add("Security: Manual device approval enabled")
                    if (effectiveHttpsOnly) add("Security: HTTPS-Only (TLS) enforced")
                    if (normalizedSecurity.requireHttps && !canUseTls) {
                        add("Security notice: TLS certificate unavailable; using HTTP")
                    }
                }

                val remainingSec = if (activeSecurity.autoStopMinutes > 0) activeSecurity.autoStopMinutes * 60 else 0
                autoStopDeadlineMs = if (remainingSec > 0) System.currentTimeMillis() + remainingSec * 1000L else 0L

                _state.value = WifiServerState(
                    isRunning = true,
                    url = primaryUrl,
                    allUrls = urls,
                    port = actualPort,
                    sharedDirPath = rootOrFile.absolutePath,
                    sharedSingleFileName = if (isSingle) rootOrFile.name else null,
                    logs = initialLogs,
                    error = null,
                    security = activeSecurity,
                    activePasscode = effectivePasscode,
                    tlsFingerprintShort = fpShort,
                    autoStopRemainingSec = remainingSec
                )

                if (remainingSec > 0) {
                    startAutoStopCountdown()
                }

                while (isActive && !socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    launch(Dispatchers.IO) {
                        handleClientSafe(client)
                    }
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isRunning = false,
                        error = e.message ?: "Failed to start Wi-Fi server"
                    )
                }
            }
        }
    }

    private fun startAutoStopCountdown() {
        autoStopJob?.cancel()
        autoStopJob = scope.launch(Dispatchers.Default) {
            while (isActive && _state.value.isRunning && autoStopDeadlineMs > 0L) {
                val remSec = ((autoStopDeadlineMs - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0)
                _state.update { st ->
                    if (!st.isRunning) st else st.copy(autoStopRemainingSec = remSec)
                }
                if (remSec <= 0) {
                    appendLog("Security: Auto-stop timer expired — shutting down server")
                    stop()
                    break
                }
                delay(1000L)
            }
        }
    }

    fun extendAutoStop(extraMinutes: Int) {
        if (!_state.value.isRunning || extraMinutes <= 0) return
        val base = maxOf(System.currentTimeMillis(), autoStopDeadlineMs)
        autoStopDeadlineMs = base + extraMinutes * 60_000L
        val remSec = ((autoStopDeadlineMs - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0)
        _state.update { st ->
            if (!st.isRunning) st else st.copy(autoStopRemainingSec = remSec)
        }
        appendLog("Security: Extended auto-stop timer by ${extraMinutes}m")
        if (autoStopJob?.isActive != true) {
            startAutoStopCountdown()
        }
    }

    fun rotatePasscode(): String {
        val nextPin = generateRandomPin()
        activeSecurity = activeSecurity.copy(requireAuth = true)
        storeHashedPasscode(nextPin)
        sessions.clear()
        _state.update {
            it.copy(
                security = activeSecurity,
                activePasscode = nextPin
            )
        }
        appendLog("Security: Passcode rotated & all browser sessions signed out")
        return nextPin
    }

    fun setReadOnly(enabled: Boolean) {
        activeSecurity = activeSecurity.copy(readOnly = enabled)
        _state.update { it.copy(security = activeSecurity) }
        if (_state.value.isRunning) {
            appendLog(if (enabled) "Security: Switched to Read-Only mode" else "Security: Uploads & modifications allowed")
        }
    }

    fun setRequireApproval(enabled: Boolean) {
        activeSecurity = activeSecurity.copy(requireApproval = enabled)
        if (!enabled) {
            pendingApprovals.clear()
        }
        _state.update { it.copy(security = activeSecurity) }
        publishSecurityLists()
        if (_state.value.isRunning) {
            appendLog(if (enabled) "Security: Manual device approval enabled" else "Security: Manual device approval disabled")
        }
    }

    fun approveClient(ip: String) {
        if (ip.isBlank()) return
        blockedIps.remove(ip)
        approvedIps.add(ip)
        val pending = pendingApprovals.remove(ip)
        if (pending != null) {
            connectedClients[ip] = pending.copy(isApproved = true, isBlocked = false, lastSeenMs = System.currentTimeMillis())
        }
        publishSecurityLists()
        appendLog("Security: Approved device $ip")
    }

    fun blockClient(ip: String) {
        if (ip.isBlank()) return
        blockedIps.add(ip)
        approvedIps.remove(ip)
        pendingApprovals.remove(ip)
        connectedClients.remove(ip)
        sessions.entries.removeIf { it.value.clientIp == ip }
        publishSecurityLists()
        appendLog("Security: Blocked device $ip & revoked its sessions")
    }

    fun unblockClient(ip: String) {
        if (ip.isBlank()) return
        blockedIps.remove(ip)
        failedAttempts.remove(ip)
        publishSecurityLists()
        appendLog("Security: Unblocked device $ip")
    }

    fun revokeAllSessions() {
        sessions.clear()
        approvedIps.clear()
        connectedClients.clear()
        publishSecurityLists()
        appendLog("Security: Disconnected all active sessions")
    }

    private fun storeHashedPasscode(passcode: String) {
        val salt = ByteArray(16).also { secureRandom.nextBytes(it) }
        passcodeSalt = salt
        passcodeHash = derivePasscodeHash(passcode, salt)
    }

    private fun verifyPasscode(candidate: String): Boolean {
        val salt = passcodeSalt
        val expected = passcodeHash
        if (salt.isEmpty() || expected.isEmpty()) return false
        val actual = derivePasscodeHash(candidate, salt)
        return MessageDigest.isEqual(actual, expected)
    }

    private fun derivePasscodeHash(passcode: String, salt: ByteArray): ByteArray {
        return runCatching {
            val spec = PBEKeySpec(passcode.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        }.getOrElse {
            val md = MessageDigest.getInstance("SHA-256")
            md.update(salt)
            md.update(passcode.toByteArray(Charsets.UTF_8))
            md.digest()
        }
    }

    private fun bindServerSocket(preferredPort: Int): ServerSocket {
        return try {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress("0.0.0.0", preferredPort), 50)
            }
        } catch (_: Exception) {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress("0.0.0.0", 0), 50)
            }
        }
    }

    fun stop() {
        autoStopJob?.cancel()
        autoStopJob = null
        autoStopDeadlineMs = 0L
        runCatching { serverSocket?.close() }
        serverSocket = null
        serverJob?.cancel()
        serverJob = null
        sharedSingleFile = null
        sessions.clear()
        failedAttempts.clear()
        pendingApprovals.clear()
        connectedClients.clear()
        passcodeSalt = ByteArray(0)
        passcodeHash = ByteArray(0)
        _state.update {
            it.copy(
                isRunning = false,
                url = "",
                allUrls = emptyList(),
                sharedSingleFileName = null,
                activePasscode = "",
                connectedClients = emptyList(),
                pendingApprovals = emptyList(),
                lockedOutIps = emptySet(),
                autoStopRemainingSec = 0,
                error = null
            )
        }
    }

    private fun appendLog(line: String) {
        _state.update { current ->
            current.copy(logs = (current.logs + line).takeLast(60))
        }
    }

    private fun publishSecurityLists() {
        val now = System.currentTimeMillis()
        val locked = failedAttempts.entries
            .filter { it.value.lockedUntilMs > now }
            .map { it.key }
            .toSet()
        _state.update {
            it.copy(
                connectedClients = connectedClients.values.sortedByDescending { c -> c.lastSeenMs },
                pendingApprovals = pendingApprovals.values.sortedBy { c -> c.firstSeenMs },
                blockedIps = blockedIps.toSet(),
                lockedOutIps = locked
            )
        }
    }

    private fun handleClientSafe(rawClient: Socket) {
        runCatching {
            rawClient.soTimeout = 15_000
            rawClient.tcpNoDelay = true
            val pushback = PushbackInputStream(rawClient.getInputStream(), 1)
            val firstByte = runCatching { pushback.read() }.getOrDefault(-1)
            if (firstByte == -1) {
                runCatching { rawClient.close() }
                return
            }

            // Support browsers with HTTPS-Only mode or HTTPS-Required security mode
            if (firstByte == 0x16) {
                val id = tlsIdentity
                if (id != null) {
                    val tlsSocket = LocalSendTlsHelper.upgradeAcceptedSocketToTls(id, rawClient, firstByte)
                    tlsSocket.use { sock ->
                        handleHttpStream(
                            clientIp = sock.inetAddress?.hostAddress ?: "client",
                            inp = BufferedInputStream(sock.getInputStream()),
                            out = BufferedOutputStream(sock.getOutputStream()),
                            isTls = true
                        )
                    }
                    return
                }
                runCatching { rawClient.close() }
                return
            }

            pushback.unread(firstByte)
            rawClient.use { sock ->
                handleHttpStream(
                    clientIp = sock.inetAddress?.hostAddress ?: "client",
                    inp = BufferedInputStream(pushback),
                    out = BufferedOutputStream(sock.getOutputStream()),
                    isTls = false
                )
            }
        }
    }

    private fun handleHttpStream(
        clientIp: String,
        inp: BufferedInputStream,
        out: BufferedOutputStream,
        isTls: Boolean
    ) {
        val requestLine = readLineAscii(inp) ?: return
        if (requestLine.isBlank()) return
        val parts = requestLine.trim().split(" ")
        if (parts.size < 2) return
        val method = parts[0].uppercase(Locale.US)
        val fullTarget = parts[1]
        val rawPath = fullTarget.substringBefore("?")
        val rawQuery = fullTarget.substringAfter("?", "")

        val headers = mutableMapOf<String, String>()
        var headerCount = 0
        while (headerCount < 100) {
            val h = readLineAscii(inp) ?: break
            if (h.isEmpty()) break
            headerCount++
            val colon = h.indexOf(':')
            if (colon > 0) {
                headers[h.substring(0, colon).trim().lowercase(Locale.US)] = h.substring(colon + 1).trim()
            }
        }

        if (headers["expect"]?.contains("100-continue", ignoreCase = true) == true) {
            out.write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray(Charsets.US_ASCII))
            out.flush()
        }

        val security = activeSecurity
        val allowOpenCors = !security.requireAuth && !security.requireApproval
        val isApiRoute = rawPath.startsWith("/api/")

        if (rawPath == "/favicon.ico") {
            out.write("HTTP/1.1 204 No Content\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
            out.flush()
            return
        }

        if (method == "OPTIONS") {
            val corsHeader = if (allowOpenCors) "Access-Control-Allow-Origin: *\r\n" else ""
            val resp = "HTTP/1.1 204 No Content\r\n" +
                corsHeader +
                "Access-Control-Allow-Methods: GET, HEAD, POST, DELETE, OPTIONS\r\n" +
                "Access-Control-Allow-Headers: Content-Type, Range, Authorization\r\n" +
                "Connection: close\r\n\r\n"
            out.write(resp.toByteArray(Charsets.US_ASCII))
            out.flush()
            return
        }

        // 1. Blocked IP enforcement
        if (blockedIps.contains(clientIp)) {
            if (isApiRoute) {
                sendText(out, 403, "Forbidden — This device has been blocked by the host")
            } else {
                sendHtmlStatus(out, 403, "Forbidden", buildStatusNoticeHtml("Access Blocked", "This device ($clientIp) has been blocked by the host."))
            }
            return
        }

        // 2. HTTPS-Only enforcement
        if (security.requireHttps && !isTls) {
            val host = headers["host"]?.takeIf { isValidHostHeader(it) } ?: "device:${_state.value.port}"
            val httpsUrl = "https://$host$fullTarget"
            if (isApiRoute) {
                sendText(out, 426, "Upgrade Required — Use HTTPS ($httpsUrl)")
            } else {
                sendHtmlStatus(
                    out,
                    426,
                    "Upgrade Required",
                    buildStatusNoticeHtml(
                        "HTTPS Encryption Required",
                        "This Wi-Fi server requires an encrypted HTTPS connection.",
                        actionUrl = httpsUrl,
                        actionLabel = "Open via HTTPS"
                    )
                )
            }
            return
        }

        // 3. Authentication & Session Routes (/_auth, /_logout)
        if (rawPath == "/_auth" && method == "POST") {
            handleLoginPost(clientIp, headers, inp, out, isTls)
            return
        }

        if (rawPath == "/_logout" && method == "POST") {
            handleLogoutPost(clientIp, headers, inp, out, isTls)
            return
        }

        // 4. Enforce Authentication on all protected routes
        var activeSession: SessionRecord? = null
        var authenticatedViaBasic = false
        if (security.requireAuth) {
            val lockoutRemainingSec = getLockoutRemainingSeconds(clientIp)
            if (lockoutRemainingSec > 0) {
                sendTooManyRequests(out, lockoutRemainingSec, isApiRoute)
                return
            }

            val cookieToken = parseCookie(headers["cookie"], SESSION_COOKIE_NAME)
            val validSession = cookieToken?.let { lookupValidSession(it, clientIp) }
            if (validSession != null) {
                activeSession = validSession
            } else {
                val authHeader = headers["authorization"]
                if (!authHeader.isNullOrBlank()) {
                    if (verifyBasicAuthHeader(authHeader)) {
                        authenticatedViaBasic = true
                        clearFailures(clientIp)
                    } else {
                        val lockedSec = recordFailedAttempt(clientIp)
                        appendLog("Security: Failed PIN/password attempt from $clientIp")
                        if (lockedSec > 0) {
                            sendTooManyRequests(out, lockedSec, isApiRoute)
                        } else {
                            sendUnauthorized(out, isApiRoute, "Invalid access PIN or password", rawPath)
                        }
                        return
                    }
                } else {
                    sendUnauthorized(out, isApiRoute, null, rawPath)
                    return
                }
            }
        }

        val deviceLabel = parseDeviceLabel(headers["user-agent"])

        // 5. Enforce Manual Device Approval gate
        if (security.requireApproval && !approvedIps.contains(clientIp)) {
            val now = System.currentTimeMillis()
            val existing = pendingApprovals[clientIp]
            if (existing == null) {
                pendingApprovals[clientIp] = WifiClientInfo(
                    ip = clientIp,
                    deviceLabel = deviceLabel,
                    firstSeenMs = now,
                    lastSeenMs = now,
                    requestCount = 1,
                    isApproved = false,
                    isBlocked = false
                )
                publishSecurityLists()
                appendLog("Security: Device $clientIp ($deviceLabel) waiting for approval")
            } else {
                pendingApprovals[clientIp] = existing.copy(
                    lastSeenMs = now,
                    requestCount = existing.requestCount + 1
                )
                publishSecurityLists()
            }
            if (isApiRoute) {
                sendText(out, 403, "Waiting for host device approval")
            } else {
                sendHtmlStatus(
                    out,
                    403,
                    "Forbidden",
                    buildPendingApprovalHtml(clientIp, deviceLabel)
                )
            }
            return
        }

        // Track active connected client
        recordConnectedClient(clientIp, deviceLabel)

        // 6. JSON API for Ex.plorer Wi-Fi peer device browsing
        if (rawPath == "/api/list") {
            val queryParams = parseQueryParams(rawQuery)
            val rel = decodePercentPath(queryParams["path"] ?: "").trimStart('/')
            handleApiList(out, rel, method == "HEAD", allowOpenCors)
            return
        }

        if (rawPath == "/api/mkdir" && method == "POST") {
            if (security.readOnly) {
                sendText(out, 403, "Forbidden — Server is in Read-Only mode")
                return
            }
            if (!verifyMutationOriginOrBasic(headers, authenticatedViaBasic)) {
                sendText(out, 403, "Forbidden — Invalid request origin")
                return
            }
            val queryParams = parseQueryParams(rawQuery)
            val rel = decodePercentPath(queryParams["path"] ?: "").trimStart('/')
            val name = decodePercentPath(queryParams["name"] ?: "").trim()
            handleApiMkdir(out, rel, name, clientIp, allowOpenCors)
            return
        }

        if (rawPath == "/api/delete" && method == "POST") {
            if (security.readOnly) {
                sendText(out, 403, "Forbidden — Server is in Read-Only mode")
                return
            }
            if (!verifyMutationOriginOrBasic(headers, authenticatedViaBasic)) {
                sendText(out, 403, "Forbidden — Invalid request origin")
                return
            }
            val queryParams = parseQueryParams(rawQuery)
            val rel = decodePercentPath(queryParams["path"] ?: "").trimStart('/')
            handleApiDelete(out, rel, clientIp, allowOpenCors)
            return
        }

        // 7. Single-file share mode
        val singleFile = sharedSingleFile
        if (singleFile != null) {
            if (rawPath == "/" || rawPath.isEmpty()) {
                if (rawQuery.contains("download=1")) {
                    serveFile(out, singleFile, headers, headOnly = method == "HEAD", forceDownload = true, allowOpenCors = allowOpenCors)
                } else {
                    val html = buildSingleFileHtml(singleFile, security, activeSession?.csrfToken)
                    sendHtml(out, html, headOnly = method == "HEAD")
                }
                return
            }
            val decodedSingle = decodePercentPath(rawPath).trimStart('/')
            if (decodedSingle == singleFile.name) {
                serveFile(out, singleFile, headers, headOnly = method == "HEAD", forceDownload = rawQuery.contains("download=1"), allowOpenCors = allowOpenCors)
                return
            }
            sendText(out, 404, "Not Found")
            return
        }

        val decodedPath = decodePercentPath(rawPath).trimStart('/')
        if (containsPrivateSegment(decodedPath)) {
            sendText(out, 403, "Forbidden")
            return
        }

        val rootCanonical = sharedRoot.canonicalFile
        val targetFile = File(rootCanonical, decodedPath).canonicalFile
        if (targetFile.path != rootCanonical.path && !targetFile.path.startsWith(rootCanonical.path + File.separator)) {
            sendText(out, 403, "Forbidden")
            return
        }

        if (method == "POST") {
            if (security.readOnly) {
                sendText(out, 403, "Forbidden — Server is in Read-Only mode")
                return
            }
            if (!verifyMutationOriginOrBasic(headers, authenticatedViaBasic)) {
                sendText(out, 403, "Forbidden — Cross-origin request rejected")
                return
            }
            val contentType = headers["content-type"].orEmpty()
            val contentLen = headers["content-length"]?.toLongOrNull() ?: 0L
            if (contentType.contains("multipart/form-data", ignoreCase = true)) {
                val boundary = contentType.substringAfter("boundary=", "").substringBefore(';').trim().trim('"')
                val maxUploadBytes = 64L * 1024L * 1024L
                if (contentLen > maxUploadBytes) {
                    sendText(out, 413, "Payload Too Large")
                    return
                }
                if (contentLen > 0 && boundary.isNotEmpty() && targetFile.isDirectory) {
                    val uploadResult = handleMultipartUpload(
                        inp = inp,
                        contentLength = contentLen.toInt(),
                        boundary = boundary,
                        destDir = targetFile,
                        expectedCsrf = activeSession?.csrfToken
                    )
                    if (!uploadResult.csrfValid) {
                        sendText(out, 403, "Forbidden — Invalid CSRF token")
                        return
                    }
                    if (uploadResult.savedNames.isNotEmpty()) {
                        appendLog("Uploaded ${uploadResult.savedNames.joinToString()} to /$decodedPath ($clientIp)")
                    }
                }
                val redirect = "/" + encodePathSegments(decodedPath)
                val resp = "HTTP/1.1 303 See Other\r\nLocation: $redirect\r\nConnection: close\r\n\r\n"
                out.write(resp.toByteArray(Charsets.US_ASCII))
                out.flush()
                return
            } else if (contentType.contains("application/x-www-form-urlencoded", ignoreCase = true)) {
                val body = readFixedBytes(inp, contentLen.toInt().coerceIn(0, 65536)).toString(Charsets.UTF_8)
                val params = parseQueryParams(body, plusAsSpace = true)
                if (activeSession != null) {
                    val csrf = decodePercentPath(params["csrf"] ?: "")
                    if (!constantTimeEquals(csrf, activeSession.csrfToken)) {
                        sendText(out, 403, "Forbidden — Invalid CSRF token")
                        return
                    }
                }
                val folderName = decodePercentPath(params["mkdir"] ?: "").trim()
                if (folderName.isNotEmpty() &&
                    !folderName.contains('/') &&
                    !folderName.contains('\\') &&
                    folderName != "." &&
                    folderName != ".." &&
                    !isPrivateName(folderName)
                ) {
                    val newDir = File(targetFile, folderName).canonicalFile
                    if (newDir.parentFile == targetFile.canonicalFile && newDir.mkdirs()) {
                        appendLog("Created folder /$decodedPath/$folderName ($clientIp)")
                    }
                }
                val redirect = "/" + encodePathSegments(decodedPath)
                val resp = "HTTP/1.1 303 See Other\r\nLocation: $redirect\r\nConnection: close\r\n\r\n"
                out.write(resp.toByteArray(Charsets.US_ASCII))
                out.flush()
                return
            }
        }

        if (targetFile.isDirectory) {
            appendLog("$method /$decodedPath ($clientIp)")
            val html = buildDirectoryHtml(decodedPath, targetFile, security, activeSession?.csrfToken)
            sendHtml(out, html, headOnly = method == "HEAD")
        } else if (targetFile.isFile && targetFile.canRead()) {
            val forceDownload = rawQuery.contains("download=1")
            appendLog("Download ${targetFile.name} (${Formatters.formatBytes(targetFile.length())}) [$clientIp]")
            serveFile(out, targetFile, headers, headOnly = method == "HEAD", forceDownload = forceDownload, allowOpenCors = allowOpenCors)
        } else {
            sendText(out, 404, "Not Found")
        }
    }

    private fun handleLoginPost(
        clientIp: String,
        headers: Map<String, String>,
        inp: BufferedInputStream,
        out: BufferedOutputStream,
        isTls: Boolean
    ) {
        val lockoutRemaining = getLockoutRemainingSeconds(clientIp)
        if (lockoutRemaining > 0) {
            sendTooManyRequests(out, lockoutRemaining, isApiRoute = false)
            return
        }
        val contentLen = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 8192) ?: 0
        val body = readFixedBytes(inp, contentLen).toString(Charsets.UTF_8)
        val params = parseQueryParams(body, plusAsSpace = true)
        val passcode = decodePercentPath(params["passcode"] ?: "").trim()
        val nextPath = sanitizeRedirectPath(decodePercentPath(params["next"] ?: "/"))

        if (!activeSecurity.requireAuth || verifyPasscode(passcode)) {
            clearFailures(clientIp)
            val session = createSession(clientIp)
            val secureAttr = if (isTls) "; Secure" else ""
            val cookie = "$SESSION_COOKIE_NAME=${session.token}; Path=/; HttpOnly; SameSite=Strict$secureAttr"
            appendLog("Security: Authenticated browser session from $clientIp")
            val resp = "HTTP/1.1 303 See Other\r\n" +
                "Location: $nextPath\r\n" +
                "Set-Cookie: $cookie\r\n" +
                "Cache-Control: no-store\r\n" +
                "X-Content-Type-Options: nosniff\r\n" +
                "Connection: close\r\n\r\n"
            out.write(resp.toByteArray(Charsets.US_ASCII))
            out.flush()
        } else {
            val lockedSec = recordFailedAttempt(clientIp)
            appendLog("Security: Failed browser login from $clientIp")
            if (lockedSec > 0) {
                sendTooManyRequests(out, lockedSec, isApiRoute = false)
            } else {
                val html = buildLoginHtml(
                    errorMessage = "Incorrect PIN or password. Please try again.",
                    nextPath = nextPath
                )
                sendHtmlStatus(out, 401, "Unauthorized", html)
            }
        }
    }

    private fun handleLogoutPost(
        clientIp: String,
        headers: Map<String, String>,
        inp: BufferedInputStream,
        out: BufferedOutputStream,
        isTls: Boolean
    ) {
        val contentLen = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 4096) ?: 0
        val body = if (contentLen > 0) readFixedBytes(inp, contentLen).toString(Charsets.UTF_8) else ""
        val cookieToken = parseCookie(headers["cookie"], SESSION_COOKIE_NAME)
        val existingSession = cookieToken?.let { lookupValidSession(it, clientIp) }
        if (existingSession != null) {
            val params = parseQueryParams(body, plusAsSpace = true)
            val csrf = decodePercentPath(params["csrf"] ?: "")
            val originValid = verifyMutationOriginOrBasic(headers, authenticatedViaBasic = false)
            if (!originValid || !constantTimeEquals(csrf, existingSession.csrfToken)) {
                sendText(out, 403, "Forbidden — Invalid CSRF token")
                return
            }
            sessions.remove(cookieToken)
        }
        val secureAttr = if (isTls) "; Secure" else ""
        val clearCookie = "$SESSION_COOKIE_NAME=; Path=/; Max-Age=0; HttpOnly; SameSite=Strict$secureAttr"
        appendLog("Security: Session signed out ($clientIp)")
        val resp = "HTTP/1.1 303 See Other\r\n" +
            "Location: /\r\n" +
            "Set-Cookie: $clearCookie\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n\r\n"
        out.write(resp.toByteArray(Charsets.US_ASCII))
        out.flush()
    }

    private fun createSession(clientIp: String): SessionRecord {
        val tokenBytes = ByteArray(32).also { secureRandom.nextBytes(it) }
        val csrfBytes = ByteArray(24).also { secureRandom.nextBytes(it) }
        val token = bytesToHex(tokenBytes)
        val csrf = bytesToHex(csrfBytes)
        val record = SessionRecord(
            token = token,
            csrfToken = csrf,
            clientIp = clientIp,
            expiresAtMs = System.currentTimeMillis() + SESSION_TTL_MS
        )
        // Evict expired sessions if map grows
        if (sessions.size > 64) {
            val now = System.currentTimeMillis()
            sessions.entries.removeIf { it.value.expiresAtMs < now }
        }
        sessions[token] = record
        return record
    }

    private fun lookupValidSession(token: String, clientIp: String): SessionRecord? {
        val record = sessions[token] ?: return null
        val now = System.currentTimeMillis()
        if (record.expiresAtMs < now || record.clientIp != clientIp) {
            if (record.expiresAtMs < now) sessions.remove(token)
            return null
        }
        return record
    }

    private fun verifyBasicAuthHeader(authHeader: String): Boolean {
        if (!authHeader.startsWith("Basic ", ignoreCase = true)) return false
        val encoded = authHeader.substring(6).trim()
        val decodedBytes = decodeBase64Compat(encoded) ?: return false
        val decoded = String(decodedBytes, Charsets.UTF_8)
        val colon = decoded.indexOf(':')
        if (colon < 0) return false
        val suppliedPasscode = decoded.substring(colon + 1)
        return verifyPasscode(suppliedPasscode)
    }

    private fun bytesToHex(bytes: ByteArray): String {
        val hexChars = "0123456789abcdef"
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(hexChars[v ushr 4])
            sb.append(hexChars[v and 0x0F])
        }
        return sb.toString()
    }

    private fun decodeBase64Compat(input: String): ByteArray? {
        return runCatching {
            android.util.Base64.decode(input, android.util.Base64.DEFAULT)
        }.getOrElse {
            // Pure-JVM fallback for unit tests without Android Base64 runtime
            runCatching { decodeBase64Pure(input) }.getOrNull()
        }
    }

    private fun decodeBase64Pure(input: String): ByteArray {
        val table = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val clean = input.filter { it == '=' || table.indexOf(it) >= 0 }
        val out = ByteArrayOutputStream((clean.length * 3) / 4)
        var i = 0
        while (i + 3 < clean.length) {
            val c0 = table.indexOf(clean[i])
            val c1 = table.indexOf(clean[i + 1])
            val c2 = if (clean[i + 2] == '=') -1 else table.indexOf(clean[i + 2])
            val c3 = if (clean[i + 3] == '=') -1 else table.indexOf(clean[i + 3])
            if (c0 < 0 || c1 < 0) break
            out.write((c0 shl 2) or (c1 ushr 4))
            if (c2 >= 0) out.write(((c1 and 0x0F) shl 4) or (c2 ushr 2))
            if (c3 >= 0) out.write(((c2 and 0x03) shl 6) or c3)
            i += 4
        }
        return out.toByteArray()
    }

    private fun verifyMutationOriginOrBasic(headers: Map<String, String>, authenticatedViaBasic: Boolean): Boolean {
        if (authenticatedViaBasic) return true
        val host = headers["host"]?.lowercase(Locale.US)?.trim().orEmpty()
        val origin = headers["origin"]?.trim()
        if (!origin.isNullOrEmpty()) {
            val originHost = extractHostPortFromUrl(origin)?.lowercase(Locale.US).orEmpty()
            return host.isNotEmpty() && originHost == host
        }
        val referer = headers["referer"]?.trim()
        if (!referer.isNullOrEmpty()) {
            val refHost = extractHostPortFromUrl(referer)?.lowercase(Locale.US).orEmpty()
            return host.isNotEmpty() && refHost == host
        }
        // Non-browser native clients (e.g., Ex.plorer peer without Origin/Referer)
        return !activeSecurity.requireAuth
    }

    private fun getLockoutRemainingSeconds(clientIp: String): Int {
        val rec = failedAttempts[clientIp] ?: return 0
        val now = System.currentTimeMillis()
        synchronized(rec) {
            if (rec.lockedUntilMs > now) {
                return ((rec.lockedUntilMs - now + 999L) / 1000L).toInt().coerceAtLeast(1)
            }
            return 0
        }
    }

    private fun recordFailedAttempt(clientIp: String): Int {
        val now = System.currentTimeMillis()
        val rec = failedAttempts.computeIfAbsent(clientIp) { FailureRecord() }
        var lockedSec = 0
        synchronized(rec) {
            rec.timestamps.removeAll { now - it > BRUTE_FORCE_WINDOW_MS }
            rec.timestamps.add(now)
            if (rec.timestamps.size >= MAX_FAILED_ATTEMPTS) {
                rec.lockedUntilMs = now + LOCKOUT_DURATION_MS
                rec.timestamps.clear()
                lockedSec = (LOCKOUT_DURATION_MS / 1000L).toInt()
            }
        }
        if (lockedSec > 0) {
            appendLog("Security: Locked out $clientIp for ${lockedSec}s after repeated failed attempts")
            publishSecurityLists()
        }
        return lockedSec
    }

    private fun clearFailures(clientIp: String) {
        if (failedAttempts.remove(clientIp) != null) {
            publishSecurityLists()
        }
    }

    private fun recordConnectedClient(clientIp: String, deviceLabel: String) {
        val now = System.currentTimeMillis()
        val existing = connectedClients[clientIp]
        if (existing == null) {
            connectedClients[clientIp] = WifiClientInfo(
                ip = clientIp,
                deviceLabel = deviceLabel,
                firstSeenMs = now,
                lastSeenMs = now,
                requestCount = 1,
                isApproved = true,
                isBlocked = false
            )
            publishSecurityLists()
        } else {
            val updated = existing.copy(
                deviceLabel = if (deviceLabel != "Unknown Device") deviceLabel else existing.deviceLabel,
                lastSeenMs = now,
                requestCount = existing.requestCount + 1
            )
            connectedClients[clientIp] = updated
            if (updated.requestCount % 5 == 0 || now - existing.lastSeenMs > 5_000L) {
                publishSecurityLists()
            }
        }
    }

    private fun sendUnauthorized(out: BufferedOutputStream, isApiRoute: Boolean, errorMsg: String?, rawPath: String) {
        if (isApiRoute) {
            val msg = errorMsg ?: "Unauthorized"
            val bytes = msg.toByteArray(Charsets.UTF_8)
            val header = "HTTP/1.1 401 Unauthorized\r\n" +
                "WWW-Authenticate: Basic realm=\"Ex.plorer Wi-Fi Share\"\r\n" +
                "Content-Type: text/plain; charset=utf-8\r\n" +
                "Content-Length: ${bytes.size}\r\n" +
                "Cache-Control: no-store\r\n" +
                "X-Content-Type-Options: nosniff\r\n" +
                "Connection: close\r\n\r\n"
            out.write(header.toByteArray(Charsets.US_ASCII))
            out.write(bytes)
            out.flush()
        } else {
            val html = buildLoginHtml(errorMessage = errorMsg, nextPath = sanitizeRedirectPath(rawPath))
            sendHtmlStatus(out, 401, "Unauthorized", html)
        }
    }

    private fun sendTooManyRequests(out: BufferedOutputStream, retryAfterSec: Int, isApiRoute: Boolean) {
        if (isApiRoute) {
            val msg = "Too many failed attempts. Retry in ${retryAfterSec}s."
            val bytes = msg.toByteArray(Charsets.UTF_8)
            val header = "HTTP/1.1 429 Too Many Requests\r\n" +
                "Retry-After: $retryAfterSec\r\n" +
                "Content-Type: text/plain; charset=utf-8\r\n" +
                "Content-Length: ${bytes.size}\r\n" +
                "Cache-Control: no-store\r\n" +
                "Connection: close\r\n\r\n"
            out.write(header.toByteArray(Charsets.US_ASCII))
            out.write(bytes)
            out.flush()
        } else {
            val html = buildStatusNoticeHtml(
                "Temporarily Locked",
                "Too many incorrect PIN attempts from this device. Please wait $retryAfterSec seconds before trying again."
            )
            val bytes = html.toByteArray(Charsets.UTF_8)
            val header = "HTTP/1.1 429 Too Many Requests\r\n" +
                "Retry-After: $retryAfterSec\r\n" +
                "Content-Type: text/html; charset=utf-8\r\n" +
                "Content-Length: ${bytes.size}\r\n" +
                "Cache-Control: no-store\r\n" +
                "X-Content-Type-Options: nosniff\r\n" +
                "X-Frame-Options: DENY\r\n" +
                "Connection: close\r\n\r\n"
            out.write(header.toByteArray(Charsets.US_ASCII))
            out.write(bytes)
            out.flush()
        }
    }

    private fun handleApiList(out: BufferedOutputStream, relPath: String, headOnly: Boolean, allowOpenCors: Boolean) {
        if (containsPrivateSegment(relPath)) {
            sendText(out, 403, "Forbidden")
            return
        }
        val single = sharedSingleFile
        val rootCanonical = sharedRoot.canonicalFile
        val json = JSONObject()
        val arr = JSONArray()
        if (single != null) {
            json.put("path", "/")
            arr.put(JSONObject().apply {
                put("name", single.name)
                put("path", "/${single.name}")
                put("isDirectory", false)
                put("size", single.length())
                put("lastModified", single.lastModified())
                put("mimeType", Formatters.guessMimeType(single.name))
                put("url", "/${encodePathSegments(single.name)}?download=1")
            })
        } else {
            val target = File(rootCanonical, relPath).canonicalFile
            if (target.path != rootCanonical.path && !target.path.startsWith(rootCanonical.path + File.separator)) {
                sendText(out, 403, "Forbidden")
                return
            }
            if (!target.exists() || !target.isDirectory) {
                sendText(out, 404, "Not Found")
                return
            }
            json.put("path", if (relPath.isEmpty()) "/" else "/$relPath")
            val children = target.listFiles()
                ?.filterNot { isPrivateName(it.name) }
                ?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) }))
                ?: emptyList()
            for (f in children) {
                val childRel = if (relPath.isEmpty()) f.name else "$relPath/${f.name}"
                arr.put(JSONObject().apply {
                    put("name", f.name)
                    put("path", "/$childRel")
                    put("isDirectory", f.isDirectory)
                    put("size", if (f.isDirectory) 0L else f.length())
                    put("lastModified", f.lastModified())
                    put("mimeType", if (f.isDirectory) "" else Formatters.guessMimeType(f.name))
                    put("url", "/" + encodePathSegments(childRel))
                })
            }
        }
        json.put("items", arr)
        json.put("readOnly", activeSecurity.readOnly)
        sendJson(out, json.toString(), headOnly, allowOpenCors)
    }

    private fun handleApiMkdir(
        out: BufferedOutputStream,
        relPath: String,
        name: String,
        clientIp: String,
        allowOpenCors: Boolean
    ) {
        if (sharedSingleFile != null ||
            name.isBlank() ||
            name.contains('/') ||
            name.contains('\\') ||
            name == "." ||
            name == ".." ||
            isPrivateName(name) ||
            containsPrivateSegment(relPath)
        ) {
            sendText(out, 400, "Bad Request")
            return
        }
        val rootCanonical = sharedRoot.canonicalFile
        val parent = File(rootCanonical, relPath).canonicalFile
        if (parent.path != rootCanonical.path && !parent.path.startsWith(rootCanonical.path + File.separator)) {
            sendText(out, 403, "Forbidden")
            return
        }
        val newDir = File(parent, name).canonicalFile
        if (newDir.parentFile != parent) {
            sendText(out, 403, "Forbidden")
            return
        }
        val ok = newDir.mkdirs()
        if (ok) appendLog("API mkdir /$relPath/$name ($clientIp)")
        sendJson(out, JSONObject().put("ok", ok).toString(), headOnly = false, allowOpenCors = allowOpenCors)
    }

    private fun handleApiDelete(
        out: BufferedOutputStream,
        relPath: String,
        clientIp: String,
        allowOpenCors: Boolean
    ) {
        if (sharedSingleFile != null || relPath.isBlank() || containsPrivateSegment(relPath)) {
            sendText(out, 400, "Bad Request")
            return
        }
        val rootCanonical = sharedRoot.canonicalFile
        val target = File(rootCanonical, relPath).canonicalFile
        if (target.path == rootCanonical.path || !target.path.startsWith(rootCanonical.path + File.separator)) {
            sendText(out, 403, "Forbidden")
            return
        }
        val ok = target.deleteRecursively()
        if (ok) appendLog("API delete /$relPath ($clientIp)")
        sendJson(out, JSONObject().put("ok", ok).toString(), headOnly = false, allowOpenCors = allowOpenCors)
    }

    private fun serveFile(
        out: BufferedOutputStream,
        file: File,
        headers: Map<String, String>,
        headOnly: Boolean,
        forceDownload: Boolean,
        allowOpenCors: Boolean
    ) {
        val totalLen = file.length()
        val mime = Formatters.guessMimeType(file.name)
        val safeName = sanitizeDispositionFilename(file.name)
        val disposition = if (forceDownload) "attachment" else "inline"
        val rangeHeader = headers["range"]
        val corsHeader = if (allowOpenCors) "Access-Control-Allow-Origin: *\r\n" else ""

        if (rangeHeader != null && rangeHeader.startsWith("bytes=", ignoreCase = true) && totalLen > 0) {
            val spec = rangeHeader.substring(6).substringBefore(',').trim()
            val dash = spec.indexOf('-')
            if (dash >= 0) {
                val startPart = spec.substring(0, dash).trim()
                val endPart = spec.substring(dash + 1).trim()
                val start: Long
                val end: Long
                if (startPart.isEmpty()) {
                    val suffix = endPart.toLongOrNull() ?: 0L
                    start = (totalLen - suffix).coerceAtLeast(0L)
                    end = totalLen - 1
                } else {
                    start = startPart.toLongOrNull() ?: 0L
                    end = (endPart.toLongOrNull() ?: (totalLen - 1)).coerceAtMost(totalLen - 1)
                }
                if (start in 0..end && end < totalLen) {
                    val contentLen = end - start + 1
                    val header = "HTTP/1.1 206 Partial Content\r\n" +
                        "Content-Type: $mime\r\n" +
                        "Content-Length: $contentLen\r\n" +
                        "Content-Range: bytes $start-$end/$totalLen\r\n" +
                        "Accept-Ranges: bytes\r\n" +
                        corsHeader +
                        "X-Content-Type-Options: nosniff\r\n" +
                        "Content-Disposition: $disposition; filename=\"$safeName\"\r\n" +
                        "Connection: close\r\n\r\n"
                    out.write(header.toByteArray(Charsets.US_ASCII))
                    if (!headOnly) {
                        RandomAccessFile(file, "r").use { raf ->
                            raf.seek(start)
                            val buf = ByteArray(16384)
                            var remaining = contentLen
                            while (remaining > 0) {
                                val read = raf.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                                if (read <= 0) break
                                out.write(buf, 0, read)
                                remaining -= read
                            }
                        }
                    }
                    out.flush()
                    return
                } else {
                    val header = "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$totalLen\r\nConnection: close\r\n\r\n"
                    out.write(header.toByteArray(Charsets.US_ASCII))
                    out.flush()
                    return
                }
            }
        }

        val header = "HTTP/1.1 200 OK\r\n" +
            "Content-Type: $mime\r\n" +
            "Content-Length: $totalLen\r\n" +
            "Accept-Ranges: bytes\r\n" +
            corsHeader +
            "X-Content-Type-Options: nosniff\r\n" +
            "Content-Disposition: $disposition; filename=\"$safeName\"\r\n" +
            "Connection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.US_ASCII))
        if (!headOnly) {
            FileInputStream(file).use { fis ->
                val buf = ByteArray(16384)
                var read: Int
                while (fis.read(buf).also { read = it } != -1) {
                    out.write(buf, 0, read)
                }
            }
        }
        out.flush()
    }

    private data class MultipartUploadResult(
        val savedNames: List<String>,
        val csrfValid: Boolean
    )

    private fun handleMultipartUpload(
        inp: BufferedInputStream,
        contentLength: Int,
        boundary: String,
        destDir: File,
        expectedCsrf: String? = null
    ): MultipartUploadResult {
        val bodyBytes = readFixedBytes(inp, contentLength)
        val markerBytes = "--$boundary".toByteArray(Charsets.ISO_8859_1)
        val nextMarkerBytes = "\r\n--$boundary".toByteArray(Charsets.ISO_8859_1)
        val headerSepBytes = "\r\n\r\n".toByteArray(Charsets.ISO_8859_1)
        val destCanonical = destDir.canonicalFile

        val pendingFiles = mutableListOf<Triple<String, Int, Int>>()
        var submittedCsrf: String? = null
        var searchPos = 0

        while (true) {
            val partStart = indexOfBytes(bodyBytes, markerBytes, searchPos)
            if (partStart < 0) break
            val afterMarker = partStart + markerBytes.size
            if (afterMarker + 2 <= bodyBytes.size &&
                bodyBytes[afterMarker] == '-'.code.toByte() &&
                bodyBytes[afterMarker + 1] == '-'.code.toByte()
            ) {
                break
            }
            val nextPart = indexOfBytes(bodyBytes, nextMarkerBytes, afterMarker)
            if (nextPart < 0) break
            searchPos = nextPart + 2

            val headerEnd = indexOfBytes(bodyBytes, headerSepBytes, afterMarker, nextPart)
            if (headerEnd < 0 || headerEnd >= nextPart) continue
            val headersBlock = String(bodyBytes, afterMarker, headerEnd - afterMarker, Charsets.UTF_8)
            val dataStart = headerEnd + 4
            val dataEnd = nextPart
            if (dataEnd < dataStart) continue

            val filenameMarker = "filename=\""
            val fnIdx = headersBlock.indexOf(filenameMarker)
            if (fnIdx >= 0) {
                val fnEnd = headersBlock.indexOf("\"", fnIdx + filenameMarker.length)
                if (fnEnd < 0) continue
                val rawName = headersBlock.substring(fnIdx + filenameMarker.length, fnEnd)
                    .substringAfterLast('/')
                    .substringAfterLast('\\')
                    .trim()
                if (rawName.isBlank() ||
                    rawName == "." ||
                    rawName == ".." ||
                    rawName.contains("..") ||
                    rawName.contains('\u0000') ||
                    isPrivateName(rawName)
                ) continue
                pendingFiles.add(Triple(rawName, dataStart, dataEnd))
            } else if (headersBlock.contains("name=\"csrf\"")) {
                submittedCsrf = String(bodyBytes, dataStart, (dataEnd - dataStart).coerceAtMost(256), Charsets.UTF_8).trim()
            }
        }

        if (expectedCsrf != null && !constantTimeEquals(submittedCsrf.orEmpty(), expectedCsrf)) {
            return MultipartUploadResult(savedNames = emptyList(), csrfValid = false)
        }

        val savedNames = mutableListOf<String>()
        for ((rawName, dataStart, dataEnd) in pendingFiles) {
            val outFile = File(destCanonical, rawName).canonicalFile
            if (outFile.parentFile != destCanonical) continue
            FileOutputStream(outFile).use { fos ->
                fos.write(bodyBytes, dataStart, dataEnd - dataStart)
            }
            savedNames.add(rawName)
        }
        return MultipartUploadResult(savedNames = savedNames, csrfValid = true)
    }

    private fun indexOfBytes(
        haystack: ByteArray,
        needle: ByteArray,
        fromIndex: Int = 0,
        endIndex: Int = haystack.size
    ): Int {
        if (needle.isEmpty()) return fromIndex
        val limit = minOf(endIndex, haystack.size) - needle.size
        if (fromIndex < 0 || fromIndex > limit) return -1
        val first = needle[0]
        var i = fromIndex
        while (i <= limit) {
            if (haystack[i] == first) {
                var j = 1
                while (j < needle.size && haystack[i + j] == needle[j]) {
                    j++
                }
                if (j == needle.size) return i
            }
            i++
        }
        return -1
    }

    private fun readFixedBytes(inp: BufferedInputStream, length: Int): ByteArray {
        val out = ByteArray(length)
        var readTotal = 0
        while (readTotal < length) {
            val r = inp.read(out, readTotal, length - readTotal)
            if (r == -1) break
            readTotal += r
        }
        return if (readTotal == length) out else out.copyOf(readTotal)
    }

    private fun buildLoginHtml(errorMessage: String?, nextPath: String): String {
        val safeNext = escapeHtml(nextPath)
        val errHtml = if (!errorMessage.isNullOrBlank()) {
            "<div class=\"err\">${escapeHtml(errorMessage)}</div>"
        } else ""
        return """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8"/>
              <meta name="viewport" content="width=device-width,initial-scale=1"/>
              <title>Ex.plorer Wi-Fi Share — Sign In</title>
              <style>
                body{font-family:system-ui,-apple-system,sans-serif;background:#0F172A;color:#E2E8F0;padding:24px;max-width:440px;margin:auto}
                .card{background:#1E293B;border:1px solid #334155;border-radius:16px;padding:28px;margin-top:42px;box-shadow:0 12px 32px rgba(0,0,0,0.35)}
                .badge{display:inline-block;background:#0C4A6E;color:#38BDF8;font-size:12px;font-weight:700;padding:4px 10px;border-radius:999px;margin-bottom:12px}
                h1{color:#F8FAFC;font-size:21px;margin:0 0 6px}
                p{color:#94A3B8;font-size:14px;margin:0 0 18px;line-height:1.45}
                label{display:block;font-size:13px;color:#CBD5E1;margin-bottom:6px;font-weight:600}
                input[type=password]{width:100%;box-sizing:border-box;padding:12px 14px;border-radius:10px;border:1px solid #475569;background:#0F172A;color:#F8FAFC;font-size:16px;letter-spacing:2px;margin-bottom:16px}
                button{width:100%;background:#0EA5E9;color:#082F49;border:none;border-radius:10px;padding:12px;font-size:15px;font-weight:700;cursor:pointer}
                .err{background:#450A0A;border:1px solid #DC2626;color:#FCA5A5;padding:10px 12px;border-radius:8px;font-size:13px;margin-bottom:14px}
              </style>
            </head>
            <body>
              <div class="card">
                <div class="badge">&#x1F512; Protected Wi-Fi Share</div>
                <h1>Ex.plorer File Server</h1>
                <p>Enter the access PIN or password shown on the host phone to browse shared files.</p>
                $errHtml
                <form method="POST" action="/_auth">
                  <input type="hidden" name="next" value="$safeNext"/>
                  <label for="pin">Access PIN / Password</label>
                  <input id="pin" type="password" name="passcode" autocomplete="current-password" placeholder="Enter PIN or password" required autofocus/>
                  <button type="submit">Unlock Files</button>
                </form>
              </div>
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildPendingApprovalHtml(clientIp: String, deviceLabel: String): String {
        return """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8"/>
              <meta name="viewport" content="width=device-width,initial-scale=1"/>
              <meta http-equiv="refresh" content="3"/>
              <title>Waiting for Host Approval — Ex.plorer</title>
              <style>
                body{font-family:system-ui,-apple-system,sans-serif;background:#0F172A;color:#E2E8F0;padding:24px;max-width:460px;margin:auto}
                .card{background:#1E293B;border:1px solid #F59E0B;border-radius:16px;padding:28px;margin-top:42px;text-align:center}
                h1{color:#FBBF24;font-size:20px;margin:0 0 10px}
                p{color:#CBD5E1;font-size:14px;line-height:1.5;margin:0 0 14px}
                .meta{font-family:monospace;font-size:13px;color:#94A3B8;background:#0F172A;padding:10px;border-radius:8px}
              </style>
            </head>
            <body>
              <div class="card">
                <h1>&#x23F3; Waiting for Host Approval</h1>
                <p>Tap <strong>Approve</strong> on the host phone's Ex.plorer Wi-Fi Server screen to grant access. This page refreshes automatically.</p>
                <div class="meta">${escapeHtml(deviceLabel)} • ${escapeHtml(clientIp)}</div>
              </div>
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildStatusNoticeHtml(
        title: String,
        message: String,
        actionUrl: String? = null,
        actionLabel: String? = null
    ): String {
        val btnHtml = if (!actionUrl.isNullOrBlank() && !actionLabel.isNullOrBlank() &&
            (actionUrl.startsWith("https://") || actionUrl.startsWith("http://"))
        ) {
            "<a class=\"btn\" href=\"${escapeHtml(actionUrl)}\">${escapeHtml(actionLabel)}</a>"
        } else ""
        return """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8"/>
              <meta name="viewport" content="width=device-width,initial-scale=1"/>
              <title>${escapeHtml(title)} — Ex.plorer</title>
              <style>
                body{font-family:system-ui,-apple-system,sans-serif;background:#0F172A;color:#E2E8F0;padding:24px;max-width:480px;margin:auto}
                .card{background:#1E293B;border:1px solid #334155;border-radius:16px;padding:28px;margin-top:42px}
                h1{color:#F87171;font-size:20px;margin:0 0 10px}
                p{color:#CBD5E1;font-size:14px;line-height:1.5;margin:0 0 18px}
                a.btn{display:inline-block;background:#0EA5E9;color:#082F49;font-weight:700;padding:10px 18px;border-radius:8px;text-decoration:none}
              </style>
            </head>
            <body>
              <div class="card">
                <h1>${escapeHtml(title)}</h1>
                <p>${escapeHtml(message)}</p>
                $btnHtml
              </div>
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildSingleFileHtml(
        file: File,
        security: WifiSecurityConfig,
        csrfToken: String?
    ): String {
        val encoded = encodePathSegments(file.name)
        val safeName = escapeHtml(file.name)
        val sizeStr = Formatters.formatBytes(file.length())
        val logoutBtn = if (security.requireAuth && csrfToken != null) {
            """<form method="POST" action="/_logout" style="display:inline;margin-left:10px"><input type="hidden" name="csrf" value="${escapeHtml(csrfToken)}"/><button class="out" type="submit">Sign Out</button></form>"""
        } else ""
        return """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8"/>
              <meta name="viewport" content="width=device-width,initial-scale=1"/>
              <title>Ex.plorer Wi-Fi Share — $safeName</title>
              <style>
                body{font-family:system-ui,-apple-system,sans-serif;background:#0F172A;color:#E2E8F0;padding:24px;max-width:640px;margin:auto}
                .card{background:#1E293B;border:1px solid #334155;border-radius:14px;padding:24px;margin-top:24px}
                h1{color:#38BDF8;font-size:20px;margin:0 0 8px}
                .name{font-size:18px;font-weight:600;word-break:break-all;margin:12px 0 4px}
                .meta{color:#94A3B8;font-size:14px;margin-bottom:20px}
                a.btn{display:inline-block;background:#0EA5E9;color:#082F49;font-weight:700;padding:12px 22px;border-radius:10px;text-decoration:none}
                button.out{background:transparent;color:#94A3B8;border:1px solid #475569;padding:10px 14px;border-radius:10px;cursor:pointer}
              </style>
            </head>
            <body>
              <div class="card">
                <h1>Ex.plorer Wi-Fi Share</h1>
                <div class="name">$safeName</div>
                <div class="meta">$sizeStr</div>
                <a class="btn" href="/$encoded?download=1">Download File</a>
                $logoutBtn
              </div>
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildDirectoryHtml(
        relPath: String,
        dir: File,
        security: WifiSecurityConfig,
        csrfToken: String?
    ): String {
        val children = dir.listFiles()
            ?.filterNot { isPrivateName(it.name) }
            ?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) }))
            ?: emptyList()
        val rows = buildString {
            if (relPath.isNotEmpty()) {
                val parentRel = relPath.trimEnd('/').substringBeforeLast('/', "")
                val encodedParent = encodePathSegments(parentRel)
                append("<tr><td><a class=\"dir\" href=\"/$encodedParent\">&#x1F4C1; .. (Parent Directory)</a></td><td>-</td><td></td></tr>")
            }
            children.forEach { f ->
                val childRel = if (relPath.isEmpty()) f.name else "$relPath/${f.name}"
                val encoded = encodePathSegments(childRel)
                val label = escapeHtml(if (f.isDirectory) "${f.name}/" else f.name)
                val size = if (f.isDirectory) "Folder" else Formatters.formatBytes(f.length())
                val icon = if (f.isDirectory) "&#x1F4C1;" else "&#x1F4C4;"
                val dlCell = if (f.isDirectory) "" else "<a class=\"dl\" href=\"/$encoded?download=1\">Download</a>"
                append("<tr><td><a class=\"${if (f.isDirectory) "dir" else "file"}\" href=\"/$encoded\">$icon $label</a></td><td>$size</td><td>$dlCell</td></tr>")
            }
        }
        val currentAction = "/" + encodePathSegments(relPath)
        val csrfInput = if (csrfToken != null) "<input type=\"hidden\" name=\"csrf\" value=\"${escapeHtml(csrfToken)}\"/>" else ""
        val logoutHtml = if (security.requireAuth && csrfToken != null) {
            """<form method="POST" action="/_logout" style="margin:0"><input type="hidden" name="csrf" value="${escapeHtml(csrfToken)}"/><button class="out" type="submit">Sign Out</button></form>"""
        } else ""
        val badgesHtml = buildString {
            if (security.requireAuth) append("<span class=\"pill ok\">&#x1F512; Protected</span>")
            if (security.readOnly) append("<span class=\"pill warn\">Read-Only</span>")
        }
        val toolbarHtml = if (security.readOnly) {
            """<div class="ro-banner">&#x1F6E1; Read-Only Mode is enabled on the host device. Downloads are available; uploads and folder edits are disabled.</div>"""
        } else {
            """
              <div class="toolbar">
                <form class="panel" method="POST" action="$currentAction" enctype="multipart/form-data">
                  $csrfInput
                  <label>Upload files to this folder</label>
                  <input type="file" name="file" multiple required />
                  <button type="submit">Upload</button>
                </form>
                <form class="panel" method="POST" action="$currentAction">
                  $csrfInput
                  <label>Create new folder</label>
                  <input type="text" name="mkdir" placeholder="Folder name" required />
                  <button type="submit">Create</button>
                </form>
              </div>
            """.trimIndent()
        }
        return """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8"/>
              <meta name="viewport" content="width=device-width,initial-scale=1"/>
              <title>Ex.plorer Wi-Fi File Server</title>
              <style>
                body{font-family:system-ui,-apple-system,sans-serif;background:#0F172A;color:#E2E8F0;padding:18px;max-width:920px;margin:auto}
                .topbar{display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:8px;margin-bottom:6px}
                h1{color:#38BDF8;margin:0;font-size:22px}
                .pills{display:flex;gap:8px;align-items:center}
                .pill{font-size:12px;font-weight:700;padding:4px 10px;border-radius:999px}
                .pill.ok{background:#064E3B;color:#6EE7B7}
                .pill.warn{background:#451A03;color:#FCD34D}
                button.out{background:transparent;color:#CBD5E1;border:1px solid #475569;border-radius:6px;padding:6px 12px;font-size:12px;cursor:pointer}
                .path{color:#F59E0B;font-family:monospace;font-size:14px;margin-bottom:14px;word-break:break-all}
                .ro-banner{padding:11px 14px;background:#1E293B;border:1px solid #475569;border-radius:10px;color:#CBD5E1;font-size:13px;margin-bottom:14px}
                .toolbar{display:flex;flex-wrap:wrap;gap:12px;margin-bottom:16px}
                .panel{flex:1;min-width:240px;padding:12px;background:#1E293B;border:1px solid #334155;border-radius:10px}
                .panel label{display:block;font-size:12px;color:#94A3B8;margin-bottom:6px}
                input[type=text]{padding:8px 10px;border-radius:6px;border:1px solid #475569;background:#0F172A;color:#E2E8F0;width:62%}
                button{background:#0EA5E9;color:#082F49;border:none;border-radius:6px;padding:8px 14px;font-weight:700;cursor:pointer}
                table{width:100%;border-collapse:collapse;background:#1E293B;border-radius:10px;overflow:hidden}
                th,td{padding:11px 12px;border-bottom:1px solid #334155;text-align:left;font-size:14px}
                th{color:#94A3B8;font-weight:600;background:#172033}
                a{color:#E2E8F0;text-decoration:none} a:hover{color:#38BDF8}
                a.dir{color:#FBBF24;font-weight:600}
                a.dl{color:#38BDF8;font-size:12px;border:1px solid #0284C7;padding:4px 8px;border-radius:6px}
              </style>
            </head>
            <body>
              <div class="topbar">
                <h1>Ex.plorer Wi-Fi File Server</h1>
                <div class="pills">$badgesHtml$logoutHtml</div>
              </div>
              <div class="path">/${escapeHtml(relPath)}</div>
              $toolbarHtml
              <table>
                <tr><th>Name</th><th>Size</th><th>Action</th></tr>
                $rows
              </table>
            </body>
            </html>
        """.trimIndent()
    }

    private fun readLineAscii(inp: BufferedInputStream, maxLen: Int = 16_384): String? {
        val baos = ByteArrayOutputStream()
        while (true) {
            val b = inp.read()
            if (b == -1) return if (baos.size() == 0) null else baos.toString("ISO-8859-1")
            if (b == '\n'.code) break
            if (b != '\r'.code) {
                if (baos.size() >= maxLen) return null
                baos.write(b)
            }
        }
        return baos.toString("ISO-8859-1")
    }

    private fun sendHtml(out: BufferedOutputStream, html: String, headOnly: Boolean) {
        sendHtmlStatus(out, 200, "OK", html, headOnly)
    }

    private fun sendHtmlStatus(
        out: BufferedOutputStream,
        code: Int,
        statusText: String,
        html: String,
        headOnly: Boolean = false
    ) {
        val bytes = html.toByteArray(Charsets.UTF_8)
        val header = "HTTP/1.1 $code $statusText\r\n" +
            "Content-Type: text/html; charset=utf-8\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            "X-Content-Type-Options: nosniff\r\n" +
            "X-Frame-Options: DENY\r\n" +
            "Referrer-Policy: no-referrer\r\n" +
            "Connection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.US_ASCII))
        if (!headOnly) out.write(bytes)
        out.flush()
    }

    private fun sendJson(out: BufferedOutputStream, json: String, headOnly: Boolean, allowOpenCors: Boolean) {
        val bytes = json.toByteArray(Charsets.UTF_8)
        val corsHeader = if (allowOpenCors) "Access-Control-Allow-Origin: *\r\n" else ""
        val header = "HTTP/1.1 200 OK\r\n" +
            "Content-Type: application/json; charset=utf-8\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            corsHeader +
            "Cache-Control: no-store\r\n" +
            "X-Content-Type-Options: nosniff\r\n" +
            "Connection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.US_ASCII))
        if (!headOnly) out.write(bytes)
        out.flush()
    }

    private fun sendText(out: BufferedOutputStream, code: Int, msg: String) {
        val bytes = msg.toByteArray(Charsets.UTF_8)
        val reason = when (code) {
            400 -> "Bad Request"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            413 -> "Payload Too Large"
            426 -> "Upgrade Required"
            429 -> "Too Many Requests"
            else -> "Error"
        }
        val header = "HTTP/1.1 $code $reason\r\n" +
            "Content-Type: text/plain; charset=utf-8\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "X-Content-Type-Options: nosniff\r\n" +
            "Connection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.US_ASCII))
        out.write(bytes)
        out.flush()
    }

    private fun parseQueryParams(query: String, plusAsSpace: Boolean = false): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val map = mutableMapOf<String, String>()
        query.split('&').forEach { pair ->
            val eq = pair.indexOf('=')
            if (eq > 0) {
                val k = pair.substring(0, eq)
                val rawVal = pair.substring(eq + 1)
                val v = if (plusAsSpace) rawVal.replace('+', ' ') else rawVal
                map[k] = v
            }
        }
        return map
    }

    private fun parseCookie(cookieHeader: String?, name: String): String? {
        if (cookieHeader.isNullOrBlank()) return null
        val prefix = "$name="
        return cookieHeader.split(';')
            .map { it.trim() }
            .firstOrNull { it.startsWith(prefix) }
            ?.substring(prefix.length)
            ?.takeIf { it.isNotBlank() }
    }

    private fun parseDeviceLabel(userAgent: String?): String {
        val ua = userAgent.orEmpty()
        if (ua.isBlank()) return "Unknown Device"
        if (ua.contains("Ex.plorer", ignoreCase = true) || ua.contains("Dalvik", ignoreCase = true)) {
            return "Ex.plorer / Android"
        }
        val os = when {
            ua.contains("Windows", ignoreCase = true) -> "Windows"
            ua.contains("iPhone", ignoreCase = true) -> "iPhone"
            ua.contains("iPad", ignoreCase = true) -> "iPad"
            ua.contains("Mac OS", ignoreCase = true) -> "macOS"
            ua.contains("Android", ignoreCase = true) -> "Android"
            ua.contains("Linux", ignoreCase = true) -> "Linux"
            else -> ""
        }
        val browser = when {
            ua.contains("Edg/", ignoreCase = true) -> "Edge"
            ua.contains("Firefox/", ignoreCase = true) -> "Firefox"
            ua.contains("Chrome/", ignoreCase = true) -> "Chrome"
            ua.contains("Safari/", ignoreCase = true) -> "Safari"
            ua.contains("curl/", ignoreCase = true) -> "curl"
            else -> "Browser"
        }
        return if (os.isNotEmpty()) "$browser on $os" else browser
    }

    private fun isPrivateName(name: String): Boolean =
        name.equals(".xplorer_trash", ignoreCase = true) ||
            name.equals(".xplorer_vault", ignoreCase = true)

    private fun containsPrivateSegment(relPath: String): Boolean {
        if (relPath.isBlank()) return false
        return relPath.split('/', '\\').any { isPrivateName(it) }
    }

    private fun sanitizeDispositionFilename(name: String): String =
        name.replace(Regex("[\\r\\n\";]"), "_").ifBlank { "file" }

    private fun sanitizeRedirectPath(path: String): String {
        if (path.isBlank() || !path.startsWith("/") || path.startsWith("//") || path.contains('\r') || path.contains('\n')) {
            return "/"
        }
        return path
    }

    private fun isValidHostHeader(host: String): Boolean =
        host.isNotBlank() && host.length <= 128 && !host.contains('\r') && !host.contains('\n') && !host.contains('/') && !host.contains(' ')

    private fun extractHostPortFromUrl(rawUrl: String): String? {
        return runCatching {
            val u = java.net.URL(rawUrl)
            val port = if (u.port > 0) ":${u.port}" else ""
            "${u.host}$port"
        }.getOrNull()
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
    }

    private fun formatShortFingerprint(hex: String): String {
        val clean = hex.uppercase(Locale.US).take(16)
        return clean.chunked(2).joinToString(":")
    }

    private fun escapeHtml(text: String): String =
        text.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")

    companion object {
        private const val SESSION_COOKIE_NAME = "ex_wifi_sid"
        private const val SESSION_TTL_MS = 4L * 60L * 60L * 1000L
        private const val PBKDF2_ITERATIONS = 10_000
        private const val MAX_FAILED_ATTEMPTS = 5
        private const val BRUTE_FORCE_WINDOW_MS = 2L * 60L * 1000L
        private const val LOCKOUT_DURATION_MS = 60L * 1000L
        private val secureRandom = SecureRandom()

        fun generateRandomPin(digits: Int = 6): String {
            val sb = StringBuilder(digits)
            repeat(digits) {
                sb.append(secureRandom.nextInt(10))
            }
            return sb.toString()
        }

        /**
         * Percent-decodes URL path segments without converting literal '+' characters to spaces.
         */
        fun decodePercentPath(raw: String): String {
            val out = ByteArrayOutputStream(raw.length)
            var i = 0
            while (i < raw.length) {
                val c = raw[i]
                if (c == '%' && i + 2 < raw.length) {
                    val hi = Character.digit(raw[i + 1], 16)
                    val lo = Character.digit(raw[i + 2], 16)
                    if (hi >= 0 && lo >= 0) {
                        out.write((hi shl 4) or lo)
                        i += 3
                        continue
                    }
                }
                val bytes = c.toString().toByteArray(Charsets.UTF_8)
                out.write(bytes)
                i++
            }
            return out.toString("UTF-8")
        }

        fun encodePathSegments(relPath: String): String {
            if (relPath.isBlank()) return ""
            return relPath.split("/")
                .filter { it.isNotEmpty() }
                .joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        }

        /**
         * Returns local IPv4 addresses sorted with Wi-Fi / Hotspot / Ethernet LAN interfaces first
         * and cellular (rmnet/ccmni/pdp) interfaces deprioritized so clients on the same LAN connect reliably.
         */
        fun getReachableIpv4Addresses(context: Context? = null): List<String> {
            val scored = mutableListOf<Pair<Int, String>>()

            // 1. Check ConnectivityManager active/all networks LinkProperties (works on Android 12+ without location permission)
            if (context != null) {
                runCatching {
                    val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
                    if (cm != null) {
                        val activeNet = cm.activeNetwork
                        val networks = buildList {
                            if (activeNet != null) add(activeNet)
                            @Suppress("DEPRECATION")
                            cm.allNetworks.forEach { if (it != activeNet) add(it) }
                        }
                        for (net in networks) {
                            val caps = cm.getNetworkCapabilities(net) ?: continue
                            val lp = cm.getLinkProperties(net) ?: continue
                            val baseScore = when {
                                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> 105
                                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) -> 95
                                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) -> -30
                                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> -75
                                else -> 10
                            }
                            for (linkAddr in lp.linkAddresses) {
                                val addr = linkAddr.address
                                if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                                    val host = addr.hostAddress ?: continue
                                    if (host != "0.0.0.0" && !host.startsWith("127.")) {
                                        val bonus = if (addr.isSiteLocalAddress) 25 else 0
                                        scored.add((baseScore + bonus) to host)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Check WifiManager connection info as high-priority hint when available
            if (context != null) {
                runCatching {
                    val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                    @Suppress("DEPRECATION")
                    val ipInt = wm?.connectionInfo?.ipAddress ?: 0
                    if (ipInt != 0) {
                        val ipStr = String.format(
                            Locale.US,
                            "%d.%d.%d.%d",
                            ipInt and 0xFF,
                            (ipInt shr 8) and 0xFF,
                            (ipInt shr 16) and 0xFF,
                            (ipInt shr 24) and 0xFF
                        )
                        if (ipStr != "0.0.0.0" && !ipStr.startsWith("127.")) {
                            scored.add(100 to ipStr)
                        }
                    }
                }
            }

            // 3. Enumerate active non-loopback IPv4 interfaces (also captures Wi-Fi Hotspot / USB tether)
            runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                for (iface in interfaces) {
                    val isUp = runCatching { iface.isUp }.getOrDefault(false)
                    val isLoopback = runCatching { iface.isLoopback }.getOrDefault(true)
                    if (!isUp || isLoopback) continue
                    val name = iface.name.lowercase(Locale.US)
                    for (addr in iface.inetAddresses.toList()) {
                        if (addr !is Inet4Address || addr.isLoopbackAddress || addr.isLinkLocalAddress) continue
                        val host = addr.hostAddress ?: continue
                        if (host == "0.0.0.0" || host.startsWith("127.")) continue
                        scored.add(scoreInterface(name, addr) to host)
                    }
                }
            }

            return scored
                .sortedByDescending { it.first }
                .map { it.second }
                .distinct()
        }

        internal fun scoreInterface(ifaceName: String, addr: InetAddress): Int {
            val lower = ifaceName.lowercase(Locale.US)
            var score = 0
            when {
                lower.startsWith("wlan") || lower.startsWith("wifi") -> score += 80
                lower.startsWith("ap") || lower.startsWith("swlan") || lower.startsWith("softap") ||
                    lower.startsWith("tether") || lower.startsWith("br") || lower.startsWith("bridge") -> score += 75
                lower.startsWith("eth") || lower.startsWith("en") -> score += 70
                lower.startsWith("rndis") || lower.startsWith("usb") -> score += 50
                lower.startsWith("rmnet") || lower.startsWith("ccmni") || lower.startsWith("pdp") || lower.startsWith("wwan") -> score -= 80
                lower.startsWith("tun") || lower.startsWith("tap") || lower.startsWith("wg") -> score -= 40
                lower.startsWith("dummy") || lower.startsWith("v4-") -> score -= 90
            }
            if (addr.isSiteLocalAddress) {
                score += 30
            }
            return score
        }
    }
}
