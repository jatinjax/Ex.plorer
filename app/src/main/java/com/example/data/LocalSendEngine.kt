package com.example.data

import android.content.Context
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import com.example.model.FileTransferItemProgress
import com.example.model.IncomingFileInfo
import com.example.model.IncomingSessionRequest
import com.example.model.LocalSendDeviceType
import com.example.model.LocalSendPeer
import com.example.model.LocalSendSettings
import com.example.model.QueuedSendItem
import com.example.model.QuickSaveMode
import com.example.model.SendSourceType
import com.example.model.TransferHistoryEntry
import com.example.model.TransferProgressState
import com.example.model.TransferStatus
import com.example.model.WebShareSessionState
import com.example.util.Formatters
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream
import java.net.DatagramPacket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HttpsURLConnection

class LocalSendEngine(
    private val context: Context,
    private val repo: LocalSendRepository,
    private val safHelper: SafHelper,
    private val scope: CoroutineScope
) {
    private data class ActiveReceiveSession(
        val sessionId: String,
        val senderAlias: String,
        val senderIp: String,
        val files: Map<String, IncomingFileInfo>,
        val tokens: Map<String, String>,
        val completedFileIds: MutableSet<String> = mutableSetOf(),
        val savedPaths: MutableList<String> = mutableListOf(),
        @Volatile var cancelled: Boolean = false
    )

    private data class ReceiveDestTarget(
        val stream: OutputStream?,
        val savedPath: String,
        val localFile: File? = null,
        val safTreeUri: String? = null
    )

    private val _isServerRunning = MutableStateFlow(false)
    val isServerRunning: StateFlow<Boolean> = _isServerRunning.asStateFlow()

    private val _actualPort = MutableStateFlow(repo.settings.value.port)
    val actualPort: StateFlow<Int> = _actualPort.asStateFlow()

    private val _localIpAddresses = MutableStateFlow<List<String>>(getAllLocalIpv4Addresses())
    val localIpAddresses: StateFlow<List<String>> = _localIpAddresses.asStateFlow()

    private val _peers = MutableStateFlow<List<LocalSendPeer>>(emptyList())
    val peers: StateFlow<List<LocalSendPeer>> = _peers.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _incomingRequest = MutableStateFlow<IncomingSessionRequest?>(null)
    val incomingRequest: StateFlow<IncomingSessionRequest?> = _incomingRequest.asStateFlow()

    private val _activeTransfer = MutableStateFlow<TransferProgressState?>(null)
    val activeTransfer: StateFlow<TransferProgressState?> = _activeTransfer.asStateFlow()

    private val _webShareState = MutableStateFlow(WebShareSessionState())
    val webShareState: StateFlow<WebShareSessionState> = _webShareState.asStateFlow()

    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null
    private var multicastSocket: MulticastSocket? = null
    private var multicastJob: Job? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var scanJob: Job? = null
    private var activeSendJob: Job? = null

    private val peerMap = ConcurrentHashMap<String, LocalSendPeer>()
    private val receiveSessions = ConcurrentHashMap<String, ActiveReceiveSession>()
    private var pendingApprovalDeferred: CompletableDeferred<Boolean>? = null
    @Volatile
    private var currentSendCancelled = false

    val defaultReceiveDir: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "LocalSend").apply { mkdirs() }

    private val tlsIdentity: LocalSendTlsIdentity? by lazy {
        LocalSendTlsHelper.loadOrCreateIdentity(context)
    }

    val activeFingerprint: String
        get() {
            val st = repo.settings.value
            return if (st.useHttps) tlsIdentity?.fingerprint ?: st.fingerprint else st.fingerprint
        }

    fun startAllIfNeeded() {
        _localIpAddresses.value = getAllLocalIpv4Addresses()
        if (repo.settings.value.autoStartServer && !_isServerRunning.value) {
            startServer()
        }
        if (multicastJob == null || multicastJob?.isActive != true) {
            startDiscoveryListener()
        }
    }

    fun startServer() {
        stopServer()
        val desiredPort = repo.settings.value.port
        _localIpAddresses.value = getAllLocalIpv4Addresses()
        serverJob = scope.launch(Dispatchers.IO) {
            try {
                // Warm up self-signed TLS identity off the main thread so HTTPS peers connect immediately
                tlsIdentity
                val sock = try {
                    ServerSocket(desiredPort)
                } catch (_: Exception) {
                    ServerSocket(0)
                }
                serverSocket = sock
                _actualPort.value = sock.localPort
                _isServerRunning.value = true
                while (isActive && !sock.isClosed) {
                    val client = runCatching { sock.accept() }.getOrNull() ?: break
                    launch(Dispatchers.IO) {
                        handleHttpClient(client)
                    }
                }
            } catch (_: Exception) {
                _isServerRunning.value = false
            }
        }
    }

    fun stopServer() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        serverJob?.cancel()
        serverJob = null
        _isServerRunning.value = false
    }

    fun restartServices() {
        stopServer()
        stopDiscoveryListener()
        startServer()
        startDiscoveryListener()
        scanNearbyDevices()
    }

    fun startDiscoveryListener() {
        stopDiscoveryListener()
        val settings = repo.settings.value
        multicastJob = scope.launch(Dispatchers.IO) {
            acquireMulticastLock()
            try {
                val group = InetAddress.getByName(settings.multicastAddress)
                val socket = MulticastSocket(settings.port).apply {
                    reuseAddress = true
                    runCatching { joinGroup(group) }
                }
                multicastSocket = socket
                sendMulticastAnnouncement(announce = true)

                val buf = ByteArray(8192)
                while (isActive && !socket.isClosed) {
                    val packet = DatagramPacket(buf, buf.size)
                    val ok = runCatching { socket.receive(packet) }.isSuccess
                    if (!ok) break
                    val senderIp = packet.address?.hostAddress ?: continue
                    val jsonStr = String(packet.data, 0, packet.length, Charsets.UTF_8)
                    handleAnnouncementPacket(jsonStr, senderIp)
                }
            } catch (_: Exception) {
                // Multicast may be unavailable in restricted environments; HTTP probe/scan still works.
            } finally {
                releaseMulticastLock()
            }
        }
    }

    fun stopDiscoveryListener() {
        runCatching { multicastSocket?.close() }
        multicastSocket = null
        multicastJob?.cancel()
        multicastJob = null
        releaseMulticastLock()
    }

    fun scanNearbyDevices(includeSubnetScan: Boolean = true) {
        _localIpAddresses.value = getAllLocalIpv4Addresses()
        scanJob?.cancel()
        scanJob = scope.launch(Dispatchers.IO) {
            _isScanning.value = true
            repeat(2) {
                sendMulticastAnnouncement(announce = true)
                delay(180)
            }
            if (includeSubnetScan) {
                scanLocalSubnet()
            }
            refreshPeerList()
            delay(400)
            _isScanning.value = false
        }
    }

    suspend fun probePeerByIp(host: String, port: Int = repo.settings.value.port): LocalSendPeer? {
        val cleanHost = host.trim()
        if (cleanHost.isBlank()) return null
        val targetIp = if (cleanHost.startsWith("#")) {
            val suffix = cleanHost.removePrefix("#").toIntOrNull() ?: return null
            val localIp = getAllLocalIpv4Addresses().firstOrNull() ?: return null
            val prefix = localIp.substringBeforeLast('.')
            "$prefix.$suffix"
        } else {
            cleanHost.substringBefore(':')
        }
        val targetPort = if (!cleanHost.startsWith("#") && cleanHost.contains(':')) {
            cleanHost.substringAfter(':').toIntOrNull() ?: port
        } else port

        return withContext(Dispatchers.IO) {
            val protocols = listOf("https", "http")
            for (proto in protocols) {
                val peer = fetchPeerInfo(proto, targetIp, targetPort)
                if (peer != null) {
                    upsertPeer(peer)
                    return@withContext peer
                }
            }
            null
        }
    }

    fun refreshFavoritesOnPeers() {
        val favSet = repo.settings.value.favorites.map { it.fingerprint }.toSet()
        peerMap.keys.toList().forEach { fp ->
            peerMap[fp]?.let { p ->
                peerMap[fp] = p.copy(isFavorite = fp in favSet)
            }
        }
        refreshPeerList()
    }

    fun respondToIncoming(accept: Boolean) {
        _incomingRequest.value = null
        val deferred = pendingApprovalDeferred
        pendingApprovalDeferred = null
        deferred?.complete(accept)
    }

    fun cancelActiveTransfer() {
        val current = _activeTransfer.value ?: return
        currentSendCancelled = true
        receiveSessions[current.sessionId]?.cancelled = true
        activeSendJob?.cancel()
        _activeTransfer.value = current.copy(
            status = TransferStatus.CANCELLED,
            speedBytesPerSec = 0L
        )
    }

    fun dismissTransferOverlay() {
        _activeTransfer.value = null
    }

    fun sendToPeers(
        targets: List<LocalSendPeer>,
        items: List<QueuedSendItem>,
        pin: String? = null
    ) {
        if (targets.isEmpty() || items.isEmpty()) return
        currentSendCancelled = false
        activeSendJob?.cancel()
        activeSendJob = scope.launch(Dispatchers.IO) {
            for (peer in targets) {
                if (currentSendCancelled) break
                sendSinglePeerTransfer(peer, items, pin)
            }
        }
    }

    fun startWebShare(items: List<QueuedSendItem>, pin: String = ""): WebShareSessionState {
        if (!isServerRunning.value) startServer()
        val sessionId = UUID.randomUUID().toString().take(12)
        val ip = _localIpAddresses.value.firstOrNull() ?: getAllLocalIpv4Addresses().firstOrNull() ?: "127.0.0.1"
        val port = _actualPort.value
        val pinSuffix = if (pin.isNotBlank()) "?pin=${URLEncoder.encode(pin, "UTF-8")}" else ""
        val url = "http://$ip:$port/$pinSuffix"
        val state = WebShareSessionState(
            isActive = true,
            sessionId = sessionId,
            url = url,
            pin = pin,
            files = items,
            downloadCount = 0
        )
        _webShareState.value = state
        return state
    }

    fun stopWebShare() {
        _webShareState.value = WebShareSessionState()
    }

    private suspend fun sendSinglePeerTransfer(
        peer: LocalSendPeer,
        items: List<QueuedSendItem>,
        pin: String?
    ) {
        val totalBytes = items.sumOf { it.sizeBytes.coerceAtLeast(1L) }
        val progressFiles = items.map {
            FileTransferItemProgress(it.id, it.fileName, it.sizeBytes, 0L, false)
        }.toMutableList()

        _activeTransfer.value = TransferProgressState(
            sessionId = "",
            isSending = true,
            peerAlias = peer.alias,
            peerIp = peer.ip,
            files = progressFiles.toList(),
            currentFileName = items.firstOrNull()?.fileName ?: "",
            bytesTransferred = 0L,
            totalBytes = totalBytes,
            speedBytesPerSec = 0L,
            status = TransferStatus.WAITING_ACCEPT
        )

        val settings = repo.settings.value
        val prepareBody = JSONObject().apply {
            put("info", buildDeviceInfoJson(settings))
            put("files", JSONObject().apply {
                items.forEach { item ->
                    put(item.id, JSONObject().apply {
                        put("id", item.id)
                        put("fileName", item.relativePath)
                        put("size", item.sizeBytes)
                        put("fileType", item.mimeType.ifBlank { "application/octet-stream" })
                        if (item.sourceType == SendSourceType.TEXT && item.textContent != null) {
                            put("preview", item.textContent)
                        }
                    })
                }
            })
        }

        val pinQuery = if (!pin.isNullOrBlank()) "?pin=${URLEncoder.encode(pin, "UTF-8")}" else ""
        var activeProtocol = if (peer.protocol.equals("http", ignoreCase = true)) "http" else "https"
        var activePeerFp: String? = peer.fingerprint

        fun executePrepare(proto: String, fp: String?): Pair<Int, String> {
            val url = "$proto://${peer.ip}:${peer.port}/api/localsend/v2/prepare-upload$pinQuery"
            return openPeerConnection(url, "POST", readTimeoutMs = 65000, expectedFingerprint = fp).run {
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                doOutput = true
                outputStream.use { it.write(prepareBody.toString().toByteArray(Charsets.UTF_8)) }
                val code = responseCode
                val body = (if (code in 200..299) inputStream else errorStream)?.bufferedReader()?.readText().orEmpty()
                disconnect()
                code to body
            }
        }

        val prepResp = runCatching {
            executePrepare(activeProtocol, activePeerFp)
        }.recoverCatching {
            // Peer may have restarted with a new self-signed cert or switched HTTPS/HTTP since discovery.
            val refreshed = fetchPeerInfo("https", peer.ip, peer.port) ?: fetchPeerInfo("http", peer.ip, peer.port)
            if (refreshed != null) {
                upsertPeer(refreshed)
                activeProtocol = refreshed.protocol
                activePeerFp = refreshed.fingerprint
                executePrepare(activeProtocol, activePeerFp)
            } else {
                val altProto = if (activeProtocol == "https") "http" else "https"
                activeProtocol = altProto
                executePrepare(altProto, null)
            }
        }.getOrElse { err ->
            val msg = err.message?.takeIf { it.isNotBlank() } ?: err.javaClass.simpleName
            _activeTransfer.value = _activeTransfer.value?.copy(status = TransferStatus.FAILED, errorMessage = msg)
            recordHistory(true, peer.alias, items.map { it.fileName }, totalBytes, TransferStatus.FAILED)
            return
        }

        val (prepCode, prepJsonText) = prepResp
        if (prepCode == 204) {
            _activeTransfer.value = _activeTransfer.value?.copy(
                bytesTransferred = totalBytes,
                files = progressFiles.map { it.copy(transferredBytes = it.totalBytes, done = true) },
                status = TransferStatus.COMPLETED
            )
            recordHistory(true, peer.alias, items.map { it.fileName }, totalBytes, TransferStatus.COMPLETED)
            return
        }
        if (prepCode == 401) {
            _activeTransfer.value = _activeTransfer.value?.copy(
                status = TransferStatus.FAILED,
                errorMessage = "Receiver requires a PIN (HTTP 401)"
            )
            recordHistory(true, peer.alias, items.map { it.fileName }, totalBytes, TransferStatus.FAILED)
            return
        }
        if (prepCode == 403) {
            _activeTransfer.value = _activeTransfer.value?.copy(
                status = TransferStatus.DECLINED,
                errorMessage = "Declined by ${peer.alias}"
            )
            recordHistory(true, peer.alias, items.map { it.fileName }, totalBytes, TransferStatus.DECLINED)
            return
        }
        if (prepCode !in 200..299) {
            _activeTransfer.value = _activeTransfer.value?.copy(
                status = TransferStatus.FAILED,
                errorMessage = "Peer returned HTTP $prepCode"
            )
            recordHistory(true, peer.alias, items.map { it.fileName }, totalBytes, TransferStatus.FAILED)
            return
        }

        val prepJson = runCatching { JSONObject(prepJsonText) }.getOrNull() ?: run {
            _activeTransfer.value = _activeTransfer.value?.copy(status = TransferStatus.FAILED, errorMessage = "Invalid prepare response")
            return
        }
        val sessionId = prepJson.optString("sessionId")
        val tokensObj = prepJson.optJSONObject("files") ?: JSONObject()

        var overallTransferred = 0L
        val startMs = System.currentTimeMillis()
        _activeTransfer.value = _activeTransfer.value?.copy(
            sessionId = sessionId,
            status = TransferStatus.TRANSFERRING
        )

        for ((idx, item) in items.withIndex()) {
            if (currentSendCancelled) {
                sendCancelRequest(peer, sessionId, activeProtocol, activePeerFp)
                return
            }
            val token = tokensObj.optString(item.id)
            if (token.isBlank()) {
                progressFiles[idx] = progressFiles[idx].copy(done = true)
                continue
            }

            val uploadUrl = "$activeProtocol://${peer.ip}:${peer.port}/api/localsend/v2/upload" +
                "?sessionId=${URLEncoder.encode(sessionId, "UTF-8")}" +
                "&fileId=${URLEncoder.encode(item.id, "UTF-8")}" +
                "&token=${URLEncoder.encode(token, "UTF-8")}"

            val uploadedOk = runCatching {
                openQueuedInputStream(item)?.use { input ->
                    val conn = openPeerConnection(uploadUrl, "POST", expectedFingerprint = activePeerFp)
                    conn.setRequestProperty("Content-Type", item.mimeType.ifBlank { "application/octet-stream" })
                    if (item.sizeBytes >= 0) {
                        conn.setFixedLengthStreamingMode(item.sizeBytes)
                    } else {
                        conn.setChunkedStreamingMode(16384)
                    }
                    conn.doOutput = true
                    conn.outputStream.use { out ->
                        val buf = ByteArray(16384)
                        var fileSent = 0L
                        var read: Int
                        var lastUiMs = 0L
                        while (input.read(buf).also { read = it } != -1) {
                            if (currentSendCancelled) throw InterruptedException("Cancelled")
                            out.write(buf, 0, read)
                            fileSent += read
                            overallTransferred += read
                            val now = System.currentTimeMillis()
                            if (now - lastUiMs >= 120L) {
                                lastUiMs = now
                                val elapsedSec = ((now - startMs).coerceAtLeast(100L)) / 1000.0
                                val speed = (overallTransferred / elapsedSec).toLong()
                                progressFiles[idx] = progressFiles[idx].copy(transferredBytes = fileSent)
                                _activeTransfer.value = _activeTransfer.value?.copy(
                                    files = progressFiles.toList(),
                                    currentFileName = item.fileName,
                                    bytesTransferred = overallTransferred,
                                    speedBytesPerSec = speed
                                )
                            }
                        }
                        out.flush()
                    }
                    val code = conn.responseCode
                    conn.disconnect()
                    code in 200..299
                } ?: false
            }.getOrElse { err ->
                if (currentSendCancelled) {
                    sendCancelRequest(peer, sessionId, activeProtocol, activePeerFp)
                    return
                }
                progressFiles[idx] = progressFiles[idx].copy(error = err.message)
                false
            }

            if (!uploadedOk) {
                _activeTransfer.value = _activeTransfer.value?.copy(
                    files = progressFiles.toList(),
                    status = TransferStatus.FAILED,
                    errorMessage = "Failed uploading ${item.fileName}"
                )
                recordHistory(true, peer.alias, items.map { it.fileName }, totalBytes, TransferStatus.FAILED)
                return
            }
            progressFiles[idx] = progressFiles[idx].copy(transferredBytes = item.sizeBytes, done = true)
            _activeTransfer.value = _activeTransfer.value?.copy(
                files = progressFiles.toList(),
                bytesTransferred = overallTransferred
            )
        }

        _activeTransfer.value = _activeTransfer.value?.copy(
            files = progressFiles.toList(),
            bytesTransferred = totalBytes,
            speedBytesPerSec = 0L,
            status = TransferStatus.COMPLETED
        )
        recordHistory(true, peer.alias, items.map { it.fileName }, totalBytes, TransferStatus.COMPLETED)
    }

    private fun sendCancelRequest(
        peer: LocalSendPeer,
        sessionId: String,
        protocol: String = peer.protocol,
        fingerprint: String? = peer.fingerprint
    ) {
        if (sessionId.isBlank()) return
        runCatching {
            val url = "$protocol://${peer.ip}:${peer.port}/api/localsend/v2/cancel?sessionId=${URLEncoder.encode(sessionId, "UTF-8")}"
            openPeerConnection(url, "POST", expectedFingerprint = fingerprint).apply {
                doOutput = false
                responseCode
                disconnect()
            }
        }
    }

    private suspend fun handleHttpClient(client: Socket) {
        var activeSock: Socket = client
        try {
            client.soTimeout = 30000
            val senderIp = client.inetAddress?.hostAddress ?: "unknown"
            val rawIn = client.getInputStream()
            val firstByte = runCatching { rawIn.read() }.getOrDefault(-1)
            if (firstByte == -1) return

            val inp: BufferedInputStream
            val out: BufferedOutputStream
            if (firstByte == 0x16) {
                // TLS ClientHello record detected -> upgrade seamlessly to HTTPS on the same port
                val identity = tlsIdentity ?: return
                val sslSock = runCatching {
                    LocalSendTlsHelper.upgradeAcceptedSocketToTls(identity, client, firstByte)
                }.getOrNull() ?: return
                activeSock = sslSock
                inp = BufferedInputStream(sslSock.inputStream)
                out = BufferedOutputStream(sslSock.outputStream)
            } else {
                val pushbackIn = PushbackInputStream(rawIn, 1).apply { unread(firstByte) }
                inp = BufferedInputStream(pushbackIn)
                out = BufferedOutputStream(client.getOutputStream())
            }

            val requestLine = readLineAscii(inp) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val fullTarget = parts[1]
            val path = fullTarget.substringBefore("?")
            val queryParams = parseQueryParams(fullTarget.substringAfter("?", ""))

            val headers = mutableMapOf<String, String>()
            while (true) {
                val h = readLineAscii(inp) ?: break
                if (h.isEmpty()) break
                val colon = h.indexOf(':')
                if (colon > 0) {
                    headers[h.substring(0, colon).trim().lowercase()] = h.substring(colon + 1).trim()
                }
            }

            if (headers["expect"]?.contains("100-continue", ignoreCase = true) == true) {
                out.write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray())
                out.flush()
            }

            when {
                method == "GET" && (path == "/api/localsend/v2/info" || path == "/api/localsend/v1/info") -> {
                    val info = buildDeviceInfoJson(repo.settings.value).apply {
                        put("hasWebInterface", true)
                    }
                    sendJson(out, 200, info.toString())
                }
                method == "POST" && (path == "/api/localsend/v2/register" || path == "/api/localsend/v1/register") -> {
                    val body = readRequestBodyText(inp, headers)
                    handleAnnouncementPacket(body, senderIp)
                    sendJson(out, 200, buildDeviceInfoJson(repo.settings.value).toString())
                }
                method == "POST" && (path == "/api/localsend/v2/prepare-upload" || path == "/api/localsend/v1/prepare-upload") -> {
                    val body = readRequestBodyText(inp, headers)
                    handlePrepareUpload(out, body, senderIp, queryParams["pin"])
                }
                method == "POST" && (path == "/api/localsend/v2/upload" || path == "/api/localsend/v1/upload") -> {
                    handleFileUpload(inp, out, headers, queryParams)
                }
                method == "POST" && (path == "/api/localsend/v2/cancel" || path == "/api/localsend/v1/cancel") -> {
                    val sessionId = queryParams["sessionId"].orEmpty()
                    receiveSessions[sessionId]?.let { sess ->
                        sess.cancelled = true
                        _activeTransfer.value = _activeTransfer.value?.copy(status = TransferStatus.CANCELLED)
                    }
                    sendJson(out, 200, "{}")
                }
                method == "POST" && path == "/api/localsend/v2/prepare-download" -> {
                    handlePrepareDownload(out, queryParams["pin"])
                }
                method == "GET" && path == "/api/localsend/v2/download" -> {
                    handleFileDownload(out, queryParams)
                }
                method == "GET" && path == "/" -> {
                    handleWebShareHome(out, queryParams["pin"])
                }
                else -> {
                    sendText(out, 404, "Not Found")
                }
            }
        } finally {
            runCatching { activeSock.close() }
            if (activeSock !== client) runCatching { client.close() }
        }
    }

    private suspend fun handlePrepareUpload(
        out: BufferedOutputStream,
        bodyText: String,
        senderIp: String,
        pinParam: String?
    ) {
        val settings = repo.settings.value
        if (settings.pin.isNotBlank() && pinParam != settings.pin) {
            sendJson(out, 401, """{"message":"Invalid PIN"}""")
            return
        }

        val json = runCatching { JSONObject(bodyText) }.getOrNull()
        if (json == null) {
            sendJson(out, 400, """{"message":"Invalid JSON"}""")
            return
        }
        val info = json.optJSONObject("info") ?: JSONObject()
        val senderAlias = info.optString("alias").ifBlank { "Unknown Device" }
        val senderModel = info.optString("deviceModel").ifBlank { "Device" }
        val senderFingerprint = info.optString("fingerprint").ifBlank { senderIp }
        val filesObj = json.optJSONObject("files") ?: JSONObject()

        val incomingFiles = mutableListOf<IncomingFileInfo>()
        val keys = filesObj.keys()
        while (keys.hasNext()) {
            val fid = keys.next()
            val f = filesObj.getJSONObject(fid)
            incomingFiles.add(
                IncomingFileInfo(
                    id = fid,
                    fileName = f.optString("fileName", "file_$fid"),
                    sizeBytes = f.optLong("size", 0L),
                    fileType = f.optString("fileType", "application/octet-stream"),
                    sha256 = f.optString("sha256").takeIf { it.isNotBlank() },
                    previewText = f.optString("preview").takeIf { it.isNotBlank() }
                )
            )
        }

        if (incomingFiles.isEmpty()) {
            sendJson(out, 400, """{"message":"Empty file list"}""")
            return
        }

        val isTextOnly = incomingFiles.all { it.fileType.startsWith("text/plain") && !it.previewText.isNullOrBlank() && it.sizeBytes <= 65536 }
        val isFav = settings.favorites.any { it.fingerprint == senderFingerprint }
        val autoAccept = when (settings.quickSave) {
            QuickSaveMode.ON -> true
            QuickSaveMode.FAVORITES -> isFav
            QuickSaveMode.OFF -> false
        }

        val sessionId = UUID.randomUUID().toString().replace("-", "").take(16)
        val accepted = if (autoAccept) {
            true
        } else {
            val deferred = CompletableDeferred<Boolean>()
            pendingApprovalDeferred?.complete(false)
            pendingApprovalDeferred = deferred
            _incomingRequest.value = IncomingSessionRequest(
                sessionId = sessionId,
                senderAlias = senderAlias,
                senderModel = senderModel,
                senderIp = senderIp,
                senderFingerprint = senderFingerprint,
                files = incomingFiles,
                isTextOnly = isTextOnly,
                textPreview = if (isTextOnly) incomingFiles.firstOrNull()?.previewText else null
            )
            withTimeoutOrNull(60000L) { deferred.await() } ?: false
        }
        if (_incomingRequest.value?.sessionId == sessionId) {
            _incomingRequest.value = null
        }

        if (!accepted) {
            sendJson(out, 403, """{"message":"Declined"}""")
            recordHistory(false, senderAlias, incomingFiles.map { it.fileName }, incomingFiles.sumOf { it.sizeBytes }, TransferStatus.DECLINED)
            return
        }

        if (isTextOnly) {
            val textFile = incomingFiles.first()
            val (savedPath, safTreeUri) = saveReceivedTextFile(textFile.fileName, textFile.previewText.orEmpty())
            _activeTransfer.value = TransferProgressState(
                sessionId = sessionId,
                isSending = false,
                peerAlias = senderAlias,
                peerIp = senderIp,
                files = incomingFiles.map { FileTransferItemProgress(it.id, it.fileName, it.sizeBytes, it.sizeBytes, true) },
                currentFileName = textFile.fileName,
                bytesTransferred = textFile.sizeBytes,
                totalBytes = textFile.sizeBytes,
                speedBytesPerSec = 0L,
                status = TransferStatus.COMPLETED,
                savedDestinationPath = savedPath,
                savedSafTreeUri = safTreeUri
            )
            recordHistory(false, senderAlias, incomingFiles.map { it.fileName }, textFile.sizeBytes, TransferStatus.COMPLETED, savedPath)
            sendEmpty(out, 204)
            return
        }

        val tokenMap = incomingFiles.associate { it.id to UUID.randomUUID().toString().replace("-", "").take(16) }
        val session = ActiveReceiveSession(
            sessionId = sessionId,
            senderAlias = senderAlias,
            senderIp = senderIp,
            files = incomingFiles.associateBy { it.id },
            tokens = tokenMap
        )
        receiveSessions[sessionId] = session

        val totalBytes = incomingFiles.sumOf { it.sizeBytes.coerceAtLeast(1L) }
        _activeTransfer.value = TransferProgressState(
            sessionId = sessionId,
            isSending = false,
            peerAlias = senderAlias,
            peerIp = senderIp,
            files = incomingFiles.map { FileTransferItemProgress(it.id, it.fileName, it.sizeBytes, 0L, false) },
            currentFileName = incomingFiles.first().fileName,
            bytesTransferred = 0L,
            totalBytes = totalBytes,
            speedBytesPerSec = 0L,
            status = TransferStatus.TRANSFERRING,
            savedDestinationPath = settings.destinationLabel
        )

        val respJson = JSONObject().apply {
            put("sessionId", sessionId)
            put("files", JSONObject().apply {
                tokenMap.forEach { (id, tok) -> put(id, tok) }
            })
        }
        sendJson(out, 200, respJson.toString())
    }

    private fun handleFileUpload(
        inp: BufferedInputStream,
        out: BufferedOutputStream,
        headers: Map<String, String>,
        query: Map<String, String>
    ) {
        val sessionId = query["sessionId"].orEmpty()
        val fileId = query["fileId"].orEmpty()
        val token = query["token"].orEmpty()
        val session = receiveSessions[sessionId]
        val fileInfo = session?.files?.get(fileId)

        if (session == null || fileInfo == null || session.tokens[fileId] != token) {
            sendJson(out, 403, """{"message":"Invalid session or token"}""")
            return
        }
        if (session.cancelled) {
            sendJson(out, 409, """{"message":"Session cancelled"}""")
            return
        }

        val contentLen = headers["content-length"]?.toLongOrNull() ?: fileInfo.sizeBytes
        val isChunked = headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true
        val startMs = System.currentTimeMillis()
        var receivedForFile = 0L

        val destTarget = openReceiveDestinationStream(fileInfo.fileName, fileInfo.fileType)
        val outputStream = destTarget.stream
        val savedPath = destTarget.savedPath
        if (outputStream == null) {
            sendJson(out, 500, """{"message":"Cannot create destination file"}""")
            return
        }

        var streamCompleted = false
        val writeOk = runCatching {
            outputStream.use { dest ->
                val buf = ByteArray(16384)
                var lastUiMs = 0L
                if (isChunked) {
                    while (!session.cancelled) {
                        val sizeLine = readLineAscii(inp) ?: break
                        val chunkSize = sizeLine.substringBefore(';').trim().toIntOrNull(16) ?: break
                        if (chunkSize == 0) {
                            streamCompleted = true
                            break
                        }
                        if (chunkSize < 0) break
                        var rem = chunkSize
                        while (rem > 0) {
                            val r = inp.read(buf, 0, minOf(buf.size, rem))
                            if (r == -1) break
                            dest.write(buf, 0, r)
                            rem -= r
                            receivedForFile += r
                            val now = System.currentTimeMillis()
                            if (now - lastUiMs >= 120L) {
                                lastUiMs = now
                                updateReceiveProgress(session, fileId, fileInfo.fileName, receivedForFile, startMs)
                            }
                        }
                        if (rem > 0) break
                        readLineAscii(inp) // trailing CRLF
                    }
                } else if (contentLen >= 0) {
                    var rem = contentLen
                    while (rem > 0 && !session.cancelled) {
                        val toRead = minOf(buf.size.toLong(), rem).toInt()
                        val r = inp.read(buf, 0, toRead)
                        if (r == -1) break
                        dest.write(buf, 0, r)
                        rem -= r
                        receivedForFile += r
                        val now = System.currentTimeMillis()
                        if (now - lastUiMs >= 120L) {
                            lastUiMs = now
                            updateReceiveProgress(session, fileId, fileInfo.fileName, receivedForFile, startMs)
                        }
                    }
                    streamCompleted = !session.cancelled && rem == 0L
                } else {
                    var r: Int
                    while (inp.read(buf).also { r = it } != -1 && !session.cancelled) {
                        dest.write(buf, 0, r)
                        receivedForFile += r
                    }
                    streamCompleted = !session.cancelled
                }
                dest.flush()
            }
            streamCompleted && !session.cancelled
        }.getOrDefault(false)

        if (!writeOk) {
            destTarget.localFile?.delete()
            if (!session.cancelled) {
                val cur = _activeTransfer.value
                if (cur != null && cur.sessionId == sessionId) {
                    _activeTransfer.value = cur.copy(
                        status = TransferStatus.FAILED,
                        speedBytesPerSec = 0L,
                        errorMessage = "Upload interrupted for ${fileInfo.fileName}"
                    )
                }
            }
            sendJson(out, 500, """{"message":"Upload interrupted"}""")
            return
        }

        session.completedFileIds.add(fileId)
        session.savedPaths.add(savedPath)
        val allDone = session.completedFileIds.size >= session.files.size

        val curState = _activeTransfer.value
        val savedFolderDisplay = if (destTarget.safTreeUri != null) {
            repo.settings.value.destinationLabel
        } else {
            destTarget.localFile?.parentFile?.absolutePath ?: savedPath.substringBeforeLast('/')
        }
        if (curState != null && curState.sessionId == sessionId) {
            val updatedList = curState.files.map { fp ->
                if (fp.fileId == fileId) fp.copy(transferredBytes = receivedForFile, done = true) else fp
            }
            val totalDoneBytes = updatedList.sumOf { it.transferredBytes }
            _activeTransfer.value = curState.copy(
                files = updatedList,
                currentFileName = fileInfo.fileName,
                bytesTransferred = totalDoneBytes,
                speedBytesPerSec = if (allDone) 0L else curState.speedBytesPerSec,
                status = if (allDone) TransferStatus.COMPLETED else TransferStatus.TRANSFERRING,
                savedDestinationPath = savedFolderDisplay,
                savedSafTreeUri = destTarget.safTreeUri
            )
        }

        if (allDone) {
            receiveSessions.remove(sessionId)
            val total = session.files.values.sumOf { it.sizeBytes }
            recordHistory(
                isSent = false,
                peerAlias = session.senderAlias,
                fileNames = session.files.values.map { it.fileName },
                totalBytes = total,
                status = TransferStatus.COMPLETED,
                savedFolder = savedFolderDisplay
            )
        }

        sendJson(out, 200, "{}")
    }

    private fun updateReceiveProgress(
        session: ActiveReceiveSession,
        fileId: String,
        fileName: String,
        fileTransferred: Long,
        startMs: Long
    ) {
        val cur = _activeTransfer.value ?: return
        if (cur.sessionId != session.sessionId) return
        val elapsedSec = ((System.currentTimeMillis() - startMs).coerceAtLeast(100L)) / 1000.0
        val speed = (fileTransferred / elapsedSec).toLong()
        val updatedFiles = cur.files.map { if (it.fileId == fileId) it.copy(transferredBytes = fileTransferred) else it }
        val totalTransferred = updatedFiles.sumOf { it.transferredBytes }
        _activeTransfer.value = cur.copy(
            files = updatedFiles,
            currentFileName = fileName,
            bytesTransferred = totalTransferred,
            speedBytesPerSec = speed
        )
    }

    private fun handlePrepareDownload(out: BufferedOutputStream, pinParam: String?) {
        val ws = _webShareState.value
        if (!ws.isActive || ws.files.isEmpty()) {
            sendJson(out, 404, """{"message":"No active share session"}""")
            return
        }
        if (ws.pin.isNotBlank() && pinParam != ws.pin) {
            sendJson(out, 401, """{"message":"Invalid PIN"}""")
            return
        }
        val filesJson = JSONObject()
        ws.files.forEach { item ->
            filesJson.put(item.id, JSONObject().apply {
                put("id", item.id)
                put("fileName", item.relativePath)
                put("size", item.sizeBytes)
                put("fileType", item.mimeType.ifBlank { "application/octet-stream" })
            })
        }
        val resp = JSONObject().apply {
            put("info", buildDeviceInfoJson(repo.settings.value))
            put("sessionId", ws.sessionId)
            put("files", filesJson)
        }
        sendJson(out, 200, resp.toString())
    }

    private fun handleFileDownload(out: BufferedOutputStream, query: Map<String, String>) {
        val ws = _webShareState.value
        val fileId = query["fileId"].orEmpty()
        val pinParam = query["pin"]
        if (!ws.isActive) {
            sendText(out, 404, "No active share")
            return
        }
        if (ws.pin.isNotBlank() && pinParam != ws.pin) {
            sendText(out, 401, "PIN required")
            return
        }
        val item = ws.files.firstOrNull { it.id == fileId } ?: run {
            sendText(out, 404, "File not found")
            return
        }
        val input = openQueuedInputStream(item) ?: run {
            sendText(out, 500, "Cannot read file")
            return
        }
        val mime = item.mimeType.ifBlank { "application/octet-stream" }
        val safeName = item.fileName
            .replace("\r", "")
            .replace("\n", "")
            .replace("\u0000", "")
            .replace("\"", "_")
        val header = "HTTP/1.1 200 OK\r\nContent-Type: $mime\r\n" +
            (if (item.sizeBytes >= 0) "Content-Length: ${item.sizeBytes}\r\n" else "") +
            "Content-Disposition: attachment; filename=\"$safeName\"\r\nConnection: close\r\n\r\n"
        out.write(header.toByteArray())
        input.use { inp ->
            val buf = ByteArray(16384)
            var r: Int
            while (inp.read(buf).also { r = it } != -1) {
                out.write(buf, 0, r)
            }
        }
        out.flush()
        _webShareState.value = _webShareState.value.copy(downloadCount = _webShareState.value.downloadCount + 1)
    }

    private fun handleWebShareHome(out: BufferedOutputStream, pinParam: String?) {
        val ws = _webShareState.value
        val settings = repo.settings.value
        if (!ws.isActive || ws.files.isEmpty()) {
            val safeAlias = escapeHtml(settings.alias)
            val idleHtml = """
                <!DOCTYPE html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
                <title>LocalSend - $safeAlias</title></head>
                <body style="font-family:system-ui,sans-serif;background:#0F141B;color:#E6EDF5;padding:24px;text-align:center;">
                <h2>$safeAlias (LocalSend)</h2>
                <p>No files are currently shared via Link. Enable <b>Share via Link</b> in LocalSend Send tab.</p>
                </body></html>
            """.trimIndent()
            sendHtml(out, idleHtml)
            return
        }
        if (ws.pin.isNotBlank() && pinParam != ws.pin) {
            val pinHtml = """
                <!DOCTYPE html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
                <title>PIN Required</title></head>
                <body style="font-family:system-ui,sans-serif;background:#0F141B;color:#E6EDF5;padding:32px;max-width:420px;margin:auto;">
                <h2>PIN Required</h2>
                <form method="GET" action="/">
                  <input type="password" name="pin" placeholder="Enter PIN" style="padding:10px;width:100%;margin-bottom:12px"/>
                  <button type="submit" style="padding:10px 20px;background:#00897B;color:#fff;border:none;border-radius:6px;">Unlock Files</button>
                </form></body></html>
            """.trimIndent()
            sendHtml(out, pinHtml)
            return
        }
        val pinSuffix = if (ws.pin.isNotBlank()) "&pin=${URLEncoder.encode(ws.pin, "UTF-8")}" else ""
        val rows = ws.files.joinToString("") { item ->
            val href = "/api/localsend/v2/download?sessionId=${URLEncoder.encode(ws.sessionId, "UTF-8")}&fileId=${URLEncoder.encode(item.id, "UTF-8")}$pinSuffix"
            "<tr><td>${escapeHtml(item.relativePath)}</td><td>${Formatters.formatBytes(item.sizeBytes)}</td><td><a href=\"$href\" style=\"color:#29B6F6;font-weight:bold;\">Download</a></td></tr>"
        }
        val html = """
            <!DOCTYPE html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>LocalSend • ${escapeHtml(settings.alias)}</title>
            <style>
              body{font-family:system-ui,sans-serif;background:#10161C;color:#E9EEF4;padding:24px;max-width:720px;margin:auto}
              h1{color:#00897B;margin-bottom:4px}
              table{width:100%;border-collapse:collapse;background:#18212B;border-radius:10px;overflow:hidden;margin-top:16px}
              th,td{padding:12px 14px;border-bottom:1px solid #2A3644;text-align:left}
            </style></head><body>
            <h1>LocalSend Web Share</h1>
            <div>From: <b>${escapeHtml(settings.alias)}</b> (${ws.files.size} file(s))</div>
            <table><tr><th>File</th><th>Size</th><th>Action</th></tr>$rows</table>
            </body></html>
        """.trimIndent()
        sendHtml(out, html)
    }

    private fun openReceiveDestinationStream(relativeFileName: String, mimeType: String): ReceiveDestTarget {
        val settings = repo.settings.value
        val safeParts = relativeFileName
            .replace('\\', '/')
            .split('/')
            .filter { it.isNotBlank() && it != "." && it != ".." }
        val cleanName = safeParts.lastOrNull()?.ifBlank { "received_file" } ?: "received_file"
        val subDirs = if (safeParts.size > 1) safeParts.dropLast(1) else emptyList()

        if (settings.destinationTreeUri.isNotBlank()) {
            runCatching {
                val treeUri = Uri.parse(settings.destinationTreeUri)
                var parentDocId = safHelper.getRootDocumentId(treeUri)
                for (dir in subDirs) {
                    val existing = safHelper.listChildren(settings.destinationTreeUri, parentDocId)
                        .firstOrNull { it.isDirectory && it.name == dir }
                    parentDocId = existing?.documentId
                        ?: safHelper.createDirectory(settings.destinationTreeUri, parentDocId, dir)?.documentId
                        ?: parentDocId
                }
                val created = safHelper.createFile(
                    settings.destinationTreeUri,
                    parentDocId,
                    cleanName,
                    mimeType.ifBlank { "application/octet-stream" }
                )
                if (created != null) {
                    val out = safHelper.openOutputStream(settings.destinationTreeUri, created.documentId, "wt")
                    if (out != null) {
                        return ReceiveDestTarget(
                            stream = out,
                            savedPath = "${settings.destinationLabel}/$cleanName",
                            safTreeUri = settings.destinationTreeUri
                        )
                    }
                }
            }
        }

        var targetDir = defaultReceiveDir
        for (dir in subDirs) {
            targetDir = File(targetDir, dir).apply { mkdirs() }
        }
        val destFile = resolveUniqueFile(targetDir, cleanName)
        return runCatching {
            ReceiveDestTarget(
                stream = FileOutputStream(destFile),
                savedPath = destFile.absolutePath,
                localFile = destFile
            )
        }.getOrDefault(ReceiveDestTarget(null, ""))
    }

    private fun saveReceivedTextFile(fileName: String, text: String): Pair<String, String?> {
        val safeName = if (fileName.endsWith(".txt", true)) fileName else "$fileName.txt"
        val target = openReceiveDestinationStream(safeName, "text/plain")
        target.stream?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
        val displayFolder = if (target.safTreeUri != null) {
            repo.settings.value.destinationLabel
        } else {
            target.localFile?.parentFile?.absolutePath ?: target.savedPath
        }
        return displayFolder to target.safTreeUri
    }

    private fun resolveUniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "$base ($counter)$ext")
            counter++
        }
        return candidate
    }

    private fun openQueuedInputStream(item: QueuedSendItem): InputStream? {
        return when (item.sourceType) {
            SendSourceType.LOCAL_FILE, SendSourceType.APK -> {
                val p = item.localPath ?: return null
                runCatching { FileInputStream(File(p)) }.getOrNull()
            }
            SendSourceType.SAF_URI -> {
                val u = item.uriString ?: return null
                runCatching { context.contentResolver.openInputStream(Uri.parse(u)) }.getOrNull()
            }
            SendSourceType.TEXT -> {
                (item.textContent ?: "").toByteArray(Charsets.UTF_8).inputStream()
            }
        }
    }

    private fun buildDeviceInfoJson(settings: LocalSendSettings): JSONObject {
        val identity = tlsIdentity
        val httpsActive = settings.useHttps && identity != null
        return JSONObject().apply {
            put("alias", settings.alias)
            put("version", "2.1")
            put("deviceModel", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
            put("deviceType", LocalSendDeviceType.MOBILE.wireName)
            put("fingerprint", if (httpsActive) identity.fingerprint else settings.fingerprint)
            put("port", _actualPort.value)
            put("protocol", if (httpsActive) "https" else "http")
            put("download", true)
        }
    }

    private fun sendMulticastAnnouncement(announce: Boolean) {
        val settings = repo.settings.value
        val payload = buildDeviceInfoJson(settings).apply {
            put("announce", announce)
        }.toString().toByteArray(Charsets.UTF_8)
        runCatching {
            val group = InetAddress.getByName(settings.multicastAddress)
            val pkt = DatagramPacket(payload, payload.size, group, settings.port)
            multicastSocket?.send(pkt) ?: java.net.DatagramSocket().use { ds -> ds.send(pkt) }
        }
    }

    private fun handleAnnouncementPacket(jsonStr: String, senderIp: String) {
        val obj = runCatching { JSONObject(jsonStr) }.getOrNull() ?: return
        val fp = obj.optString("fingerprint")
        val settings = repo.settings.value
        if (fp.isBlank() || fp == settings.fingerprint || fp == activeFingerprint) return

        val favSet = settings.favorites.map { it.fingerprint }.toSet()
        val rawProto = obj.optString("protocol").trim().lowercase()
        val normalizedProto = if (rawProto == "http") "http" else "https"
        val peer = LocalSendPeer(
            fingerprint = fp,
            alias = obj.optString("alias").ifBlank { "Device" },
            version = obj.optString("version").ifBlank { "2.1" },
            deviceModel = obj.optString("deviceModel").ifBlank { "Unknown" },
            deviceType = LocalSendDeviceType.fromWire(obj.optString("deviceType")),
            ip = senderIp,
            port = obj.optInt("port", settings.port),
            protocol = normalizedProto,
            hasDownload = obj.optBoolean("download", false),
            lastSeenMs = System.currentTimeMillis(),
            isFavorite = fp in favSet
        )
        upsertPeer(peer)

        if (obj.optBoolean("announce", false)) {
            sendMulticastAnnouncement(announce = false)
            scope.launch(Dispatchers.IO) {
                val payload = buildDeviceInfoJson(settings).toString().toByteArray(Charsets.UTF_8)
                val primaryOk = runCatching {
                    val regUrl = "${peer.protocol}://${peer.ip}:${peer.port}/api/localsend/v2/register"
                    openPeerConnection(regUrl, "POST", expectedFingerprint = peer.fingerprint).apply {
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                        doOutput = true
                        outputStream.use { it.write(payload) }
                        responseCode
                        disconnect()
                    }
                    true
                }.getOrDefault(false)

                if (!primaryOk) {
                    val altProto = if (peer.protocol == "https") "http" else "https"
                    runCatching {
                        val regUrl = "$altProto://${peer.ip}:${peer.port}/api/localsend/v2/register"
                        openPeerConnection(regUrl, "POST", expectedFingerprint = null).apply {
                            setRequestProperty("Content-Type", "application/json; charset=utf-8")
                            doOutput = true
                            outputStream.use { it.write(payload) }
                            responseCode
                            disconnect()
                        }
                    }
                }
            }
        }
    }

    private suspend fun scanLocalSubnet() = coroutineScope {
        val myIp = getAllLocalIpv4Addresses().firstOrNull() ?: return@coroutineScope
        val prefix = myIp.substringBeforeLast('.')
        val myLast = myIp.substringAfterLast('.').toIntOrNull()
        val port = repo.settings.value.port
        val sem = Semaphore(24)
        (1..254).filter { it != myLast }.map { hostNum ->
            async(Dispatchers.IO) {
                sem.withPermit {
                    val ip = "$prefix.$hostNum"
                    val isReachable = withTimeoutOrNull(320L) {
                        runCatching {
                            Socket().use { s ->
                                s.connect(InetSocketAddress(ip, port), 260)
                                true
                            }
                        }.getOrDefault(false)
                    } ?: false
                    if (isReachable) {
                        val peer = fetchPeerInfo("https", ip, port) ?: fetchPeerInfo("http", ip, port)
                        if (peer != null) upsertPeer(peer)
                    }
                }
            }
        }.awaitAll()
    }

    private fun fetchPeerInfo(protocol: String, ip: String, port: Int): LocalSendPeer? {
        return runCatching {
            val conn = openPeerConnection(
                urlString = "$protocol://$ip:$port/api/localsend/v2/info",
                method = "GET",
                timeoutMs = 1500,
                expectedFingerprint = null
            )
            val code = conn.responseCode
            if (code !in 200..299) {
                conn.disconnect()
                return null
            }
            val text = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            val obj = JSONObject(text)
            val fp = obj.optString("fingerprint").ifBlank { "$ip:$port" }
            if (fp == repo.settings.value.fingerprint || fp == activeFingerprint) return null
            val favSet = repo.settings.value.favorites.map { it.fingerprint }.toSet()
            LocalSendPeer(
                fingerprint = fp,
                alias = obj.optString("alias").ifBlank { ip },
                version = obj.optString("version").ifBlank { "2.1" },
                deviceModel = obj.optString("deviceModel").ifBlank { "Device" },
                deviceType = LocalSendDeviceType.fromWire(obj.optString("deviceType")),
                ip = ip,
                port = port,
                protocol = protocol,
                hasDownload = obj.optBoolean("download", false),
                lastSeenMs = System.currentTimeMillis(),
                isFavorite = fp in favSet
            )
        }.getOrNull()
    }

    private fun upsertPeer(peer: LocalSendPeer) {
        peerMap[peer.fingerprint] = peer
        refreshPeerList()
    }

    private fun refreshPeerList() {
        val now = System.currentTimeMillis()
        peerMap.entries.removeIf { now - it.value.lastSeenMs > 180_000L }
        _peers.value = peerMap.values.sortedWith(
            compareByDescending<LocalSendPeer> { it.isFavorite }
                .thenBy { it.alias.lowercase() }
        )
    }

    private fun openPeerConnection(
        urlString: String,
        method: String,
        timeoutMs: Int = 10000,
        readTimeoutMs: Int = 30000,
        expectedFingerprint: String? = null
    ): java.net.HttpURLConnection {
        val url = URL(urlString)
        val conn = url.openConnection() as java.net.HttpURLConnection
        if (conn is HttpsURLConnection && LocalSendTlsHelper.isLanOrDirectIpHost(url.host)) {
            conn.sslSocketFactory = LocalSendTlsHelper.createPeerSslContext(expectedFingerprint).socketFactory
            conn.hostnameVerifier = LocalSendTlsHelper.createPeerHostnameVerifier(url.host)
        }
        conn.requestMethod = method
        conn.connectTimeout = timeoutMs
        conn.readTimeout = readTimeoutMs
        return conn
    }

    private fun recordHistory(
        isSent: Boolean,
        peerAlias: String,
        fileNames: List<String>,
        totalBytes: Long,
        status: TransferStatus,
        savedFolder: String = ""
    ) {
        val summary = when {
            fileNames.isEmpty() -> "No files"
            fileNames.size == 1 -> fileNames.first()
            else -> "${fileNames.first()} + ${fileNames.size - 1} more"
        }
        repo.addHistoryEntry(
            TransferHistoryEntry(
                id = UUID.randomUUID().toString(),
                timestamp = System.currentTimeMillis(),
                isSent = isSent,
                peerAlias = peerAlias,
                fileSummary = summary,
                fileCount = fileNames.size,
                totalBytes = totalBytes,
                status = status,
                savedFolderPath = savedFolder
            )
        )
    }

    private fun acquireMulticastLock() {
        runCatching {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            if (wm != null && multicastLock == null) {
                multicastLock = wm.createMulticastLock("xplorer_localsend_mcast").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        }
        multicastLock = null
    }

    private fun getAllLocalIpv4Addresses(): List<String> {
        return runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList()
                ?.filter { it.isUp && !it.isLoopback }
                ?.flatMap { it.inetAddresses.toList() }
                ?.filterIsInstance<Inet4Address>()
                ?.mapNotNull { it.hostAddress }
                ?.distinct()
                ?: emptyList()
        }.getOrDefault(emptyList())
    }

    private fun readRequestBodyText(inp: BufferedInputStream, headers: Map<String, String>): String {
        val maxBytes = 2 * 1024 * 1024
        if (headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true) {
            val out = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            while (out.size() < maxBytes) {
                val sizeLine = readLineAscii(inp) ?: break
                val chunkSize = sizeLine.substringBefore(';').trim().toIntOrNull(16) ?: break
                if (chunkSize <= 0) break
                var rem = chunkSize
                while (rem > 0) {
                    val r = inp.read(buf, 0, minOf(buf.size, rem))
                    if (r == -1) break
                    val allowed = minOf(r, maxBytes - out.size())
                    if (allowed > 0) out.write(buf, 0, allowed)
                    rem -= r
                }
                readLineAscii(inp) // trailing CRLF
            }
            return out.toString(Charsets.UTF_8.name())
        }
        val len = headers["content-length"]?.toIntOrNull() ?: 0
        if (len <= 0) return ""
        val bytes = ByteArray(len.coerceAtMost(maxBytes))
        var readTotal = 0
        while (readTotal < bytes.size) {
            val r = inp.read(bytes, readTotal, bytes.size - readTotal)
            if (r == -1) break
            readTotal += r
        }
        return String(bytes, 0, readTotal, Charsets.UTF_8)
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split('&').mapNotNull { pair ->
            val eq = pair.indexOf('=')
            if (eq <= 0) null
            else {
                val k = runCatching { URLDecoder.decode(pair.substring(0, eq), "UTF-8") }.getOrNull() ?: return@mapNotNull null
                val v = runCatching { URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }.getOrDefault("")
                k to v
            }
        }.toMap()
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

    private fun sendJson(out: BufferedOutputStream, code: Int, json: String) {
        val bytes = json.toByteArray(Charsets.UTF_8)
        val status = when (code) {
            200 -> "OK"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            409 -> "Conflict"
            else -> "Error"
        }
        val header = "HTTP/1.1 $code $status\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(header.toByteArray())
        out.write(bytes)
        out.flush()
    }

    private fun sendEmpty(out: BufferedOutputStream, code: Int) {
        val header = "HTTP/1.1 $code No Content\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        out.write(header.toByteArray())
        out.flush()
    }

    private fun sendHtml(out: BufferedOutputStream, html: String) {
        val bytes = html.toByteArray(Charsets.UTF_8)
        val header = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(header.toByteArray())
        out.write(bytes)
        out.flush()
    }

    private fun sendText(out: BufferedOutputStream, code: Int, msg: String) {
        val bytes = msg.toByteArray(Charsets.UTF_8)
        val header = "HTTP/1.1 $code $msg\r\nContent-Type: text/plain\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(header.toByteArray())
        out.write(bytes)
        out.flush()
    }

    private fun escapeHtml(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
