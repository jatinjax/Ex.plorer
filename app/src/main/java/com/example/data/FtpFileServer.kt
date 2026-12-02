package com.example.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.RandomAccessFile
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class FtpServerState(
    val isRunning: Boolean = false,
    val url: String = "",
    val allUrls: List<String> = emptyList(),
    val primaryHost: String = "",
    val port: Int = 2121,
    val sharedDirPath: String = "",
    val allowAnonymous: Boolean = true,
    val username: String = "explorer",
    val readOnly: Boolean = false,
    val activeClients: Int = 0,
    val isLocalOnlyNetwork: Boolean = false,
    val logs: List<String> = emptyList(),
    val error: String? = null
)

class FtpFileServer(
    private val scope: CoroutineScope,
    private val context: Context? = null,
    private val onFileSystemChanged: ((File) -> Unit)? = null
) {
    private val _state = MutableStateFlow(FtpServerState())
    val state: StateFlow<FtpServerState> = _state.asStateFlow()

    @Volatile
    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null
    @Volatile
    private var sharedRoot: File = File("/")
    @Volatile
    private var allowAnonymous: Boolean = true
    @Volatile
    private var username: String = "explorer"
    @Volatile
    private var password: String = "explorer"
    @Volatile
    private var readOnly: Boolean = false
    @Volatile
    private var advertisedIp: String = "127.0.0.1"

    private val activeClientCount = AtomicInteger(0)
    private val activeClientSockets = ConcurrentHashMap.newKeySet<Socket>()
    private val activeDataServers = ConcurrentHashMap.newKeySet<ServerSocket>()

    fun start(
        rootDir: File,
        port: Int = 2121,
        allowAnonymous: Boolean = true,
        username: String = "explorer",
        password: String = "explorer",
        readOnly: Boolean = false
    ) {
        stop()
        this.allowAnonymous = allowAnonymous
        this.username = username.ifBlank { "explorer" }
        this.password = password
        this.readOnly = readOnly
        val requestedPort = if (port == 0) 0 else port.coerceIn(1024, 65535)

        serverJob = scope.launch(Dispatchers.IO) {
            try {
                val resolvedRoot = runCatching { rootDir.canonicalFile }.getOrElse { rootDir.absoluteFile }
                if (!resolvedRoot.exists()) {
                    runCatching { resolvedRoot.mkdirs() }
                }
                if (!resolvedRoot.exists() || !resolvedRoot.isDirectory) {
                    _state.update {
                        it.copy(
                            isRunning = false,
                            error = "Selected folder does not exist: ${resolvedRoot.absolutePath}"
                        )
                    }
                    return@launch
                }
                if (!resolvedRoot.canRead()) {
                    _state.update {
                        it.copy(
                            isRunning = false,
                            error = "Cannot read folder (${resolvedRoot.absolutePath}). Grant All Files Access or choose App Storage."
                        )
                    }
                    return@launch
                }
                sharedRoot = resolvedRoot

                var usedFallbackPort = false
                val socket = runCatching {
                    ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress(requestedPort), 32)
                    }
                }.recoverCatching {
                    ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress("0.0.0.0", requestedPort), 32)
                    }
                }.getOrElse {
                    usedFallbackPort = requestedPort != 0
                    ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress(0), 32)
                    }
                }
                serverSocket = socket
                val actualPort = socket.localPort
                val ips = WifiFileServer.getReachableIpv4Addresses(context)
                val primaryIp = ips.firstOrNull() ?: "127.0.0.1"
                val localOnly = ips.isEmpty()
                advertisedIp = primaryIp
                val urls = (if (ips.isEmpty()) listOf("127.0.0.1") else ips).map { "ftp://$it:$actualPort" }
                val primaryUrl = "ftp://$primaryIp:$actualPort"

                val initLogs = buildList {
                    add("FTP server listening on 0.0.0.0:$actualPort ($primaryUrl)")
                    if (usedFallbackPort) {
                        add("Port $requestedPort was busy — automatically bound to port $actualPort")
                    }
                    if (localOnly) {
                        add("No Wi-Fi/LAN IP detected — connect to Wi-Fi or enable Hotspot, then tap Refresh IP")
                    }
                    if (resolvedRoot.listFiles() == null) {
                        add("Warning: storage access limited for ${resolvedRoot.absolutePath}. Grant All Files Access if folders appear empty.")
                    }
                }

                _state.value = FtpServerState(
                    isRunning = true,
                    url = primaryUrl,
                    allUrls = urls,
                    primaryHost = primaryIp,
                    port = actualPort,
                    sharedDirPath = sharedRoot.absolutePath,
                    allowAnonymous = allowAnonymous,
                    username = this@FtpFileServer.username,
                    readOnly = readOnly,
                    activeClients = 0,
                    isLocalOnlyNetwork = localOnly,
                    logs = initLogs,
                    error = null
                )

                while (isActive && !socket.isClosed) {
                    val client = try {
                        socket.accept()
                    } catch (e: SocketException) {
                        if (socket.isClosed || !isActive) break
                        appendLog("Accept warning: ${e.message ?: "socket reset"}")
                        continue
                    } catch (e: Exception) {
                        if (socket.isClosed || !isActive) break
                        appendLog("Accept error: ${e.message ?: "connection interrupted"}")
                        continue
                    }
                    launch(Dispatchers.IO) {
                        handleFtpSession(client)
                    }
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isRunning = false,
                        activeClients = 0,
                        error = e.message ?: "Failed to start FTP server"
                    )
                }
            }
        }
    }

    fun refreshNetworkAddresses() {
        val current = _state.value
        if (!current.isRunning || current.port <= 0) return
        scope.launch(Dispatchers.IO) {
            val ips = WifiFileServer.getReachableIpv4Addresses(context)
            val primaryIp = ips.firstOrNull() ?: "127.0.0.1"
            advertisedIp = primaryIp
            val localOnly = ips.isEmpty()
            val urls = (if (ips.isEmpty()) listOf("127.0.0.1") else ips).map { "ftp://$it:${current.port}" }
            val primaryUrl = "ftp://$primaryIp:${current.port}"
            _state.update { st ->
                if (!st.isRunning) st
                else st.copy(
                    url = primaryUrl,
                    allUrls = urls,
                    primaryHost = primaryIp,
                    isLocalOnlyNetwork = localOnly,
                    logs = (st.logs + "Refreshed network address: $primaryUrl").takeLast(80)
                )
            }
        }
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        activeDataServers.forEach { runCatching { it.close() } }
        activeDataServers.clear()
        activeClientSockets.forEach { runCatching { it.close() } }
        activeClientSockets.clear()
        activeClientCount.set(0)
        serverJob?.cancel()
        serverJob = null
        _state.update {
            it.copy(
                isRunning = false,
                url = "",
                allUrls = emptyList(),
                primaryHost = "",
                activeClients = 0,
                isLocalOnlyNetwork = false,
                error = null
            )
        }
    }

    private fun appendLog(line: String) {
        _state.update { current ->
            current.copy(logs = (current.logs + line).takeLast(80))
        }
    }

    private fun updateClientCount(delta: Int) {
        val count = activeClientCount.addAndGet(delta).coerceAtLeast(0)
        _state.update { it.copy(activeClients = count) }
    }

    private fun notifyChanged(file: File) {
        val dir = if (file.isDirectory) file else (file.parentFile ?: sharedRoot)
        runCatching { onFileSystemChanged?.invoke(dir) }
    }

    private fun handleFtpSession(client: Socket) {
        val clientIp = normalizeIpString(client.inetAddress?.hostAddress) ?: "client"
        var pasvServer: ServerSocket? = null
        var activeTarget: InetSocketAddress? = null
        activeClientSockets.add(client)
        updateClientCount(1)

        fun closePendingData() {
            pasvServer?.let { srv ->
                activeDataServers.remove(srv)
                runCatching { srv.close() }
            }
            pasvServer = null
            activeTarget = null
        }

        fun openDataSocket(): Socket? {
            val passive = pasvServer
            val active = activeTarget
            pasvServer = null
            activeTarget = null
            return try {
                when {
                    passive != null -> {
                        try {
                            passive.accept().apply {
                                soTimeout = 30_000
                                tcpNoDelay = true
                            }
                        } finally {
                            activeDataServers.remove(passive)
                            runCatching { passive.close() }
                        }
                    }
                    active != null -> {
                        Socket().apply {
                            soTimeout = 30_000
                            tcpNoDelay = true
                            connect(active, 10_000)
                        }
                    }
                    else -> null
                }
            } catch (e: Exception) {
                appendLog("Data connection failed ($clientIp): ${e.message ?: "timeout"}")
                null
            }
        }

        try {
            client.soTimeout = 180_000
            client.tcpNoDelay = true
            val reader = BufferedReader(InputStreamReader(client.getInputStream(), Charsets.UTF_8))
            val writer = BufferedWriter(OutputStreamWriter(client.getOutputStream(), Charsets.UTF_8))

            fun send(line: String) {
                writer.write(line)
                writer.write("\r\n")
                writer.flush()
            }

            var currentDir = sharedRoot
            var pendingUser: String? = null
            var authenticated = false
            var renameFrom: File? = null
            var restartOffset = 0L

            send("220 Ex.plorer FTP Server Ready")
            appendLog("Client connected ($clientIp)")

            while (true) {
                val rawLine = try {
                    reader.readLine()
                } catch (_: SocketTimeoutException) {
                    send("421 Idle timeout, closing control connection")
                    break
                } ?: break

                val trimmedLine = rawLine.trimEnd('\r', '\n')
                if (trimmedLine.isBlank()) continue
                val space = trimmedLine.indexOf(' ')
                val cmd = (if (space > 0) trimmedLine.substring(0, space) else trimmedLine).uppercase(Locale.US)
                val arg = if (space > 0) trimmedLine.substring(space + 1).trim() else ""

                when (cmd) {
                    "USER" -> {
                        authenticated = false
                        pendingUser = arg
                        renameFrom = null
                        restartOffset = 0L
                        if (allowAnonymous) {
                            send("331 Guest login ok, send any password")
                        } else {
                            send("331 Password required for ${arg.ifBlank { "user" }}")
                        }
                    }
                    "PASS" -> {
                        if (allowAnonymous) {
                            authenticated = true
                            appendLog("Login OK: ${pendingUser.orEmpty().ifBlank { "anonymous" }} ($clientIp)")
                            send("230 Anonymous login successful")
                        } else if (pendingUser == username && arg == password) {
                            authenticated = true
                            appendLog("Login OK: $username ($clientIp)")
                            send("230 User logged in")
                        } else {
                            authenticated = false
                            appendLog("Login rejected for '${pendingUser.orEmpty()}' ($clientIp)")
                            send("530 Login incorrect")
                        }
                    }
                    "SYST" -> send("215 UNIX Type: L8")
                    "FEAT" -> {
                        writer.write(
                            "211-Features:\r\n" +
                                " UTF8\r\n" +
                                " SIZE\r\n" +
                                " MDTM\r\n" +
                                " MLST type*;size*;modify*;perm*;\r\n" +
                                " MLSD\r\n" +
                                " REST STREAM\r\n" +
                                " PASV\r\n" +
                                " EPSV\r\n" +
                                " EPRT\r\n" +
                                " TVFS\r\n" +
                                "211 End\r\n"
                        )
                        writer.flush()
                    }
                    "OPTS" -> {
                        if (arg.equals("UTF8 ON", ignoreCase = true) || arg.equals("UTF-8 ON", ignoreCase = true)) {
                            send("200 UTF8 mode enabled")
                        } else {
                            send("200 OK")
                        }
                    }
                    "CLNT" -> send("200 Noted")
                    "AUTH", "PBSZ", "PROT" -> send("502 TLS not enabled on this server; use plain FTP")
                    "NOOP" -> send("200 NOOP ok")
                    "TYPE" -> {
                        val upperType = arg.uppercase(Locale.US)
                        if (upperType.startsWith("I") || upperType.startsWith("A") || upperType.startsWith("L")) {
                            send("200 Type set to $arg")
                        } else {
                            send("504 Command not implemented for that parameter")
                        }
                    }
                    "MODE" -> {
                        if (arg.equals("S", ignoreCase = true)) send("200 Mode set to S")
                        else send("504 Only Stream mode (S) is supported")
                    }
                    "STRU" -> {
                        if (arg.equals("F", ignoreCase = true)) send("200 Structure set to F")
                        else send("504 Only File structure (F) is supported")
                    }
                    "ALLO" -> send("202 ALLO command ignored")
                    "ABOR" -> {
                        closePendingData()
                        restartOffset = 0L
                        send("226 Abort successful")
                    }
                    "QUIT" -> {
                        send("221 Goodbye")
                        break
                    }
                    else -> {
                        if (!authenticated) {
                            send("530 Please login with USER and PASS")
                            continue
                        }
                        when (cmd) {
                            "PWD", "XPWD" -> {
                                val rel = toVirtualPath(currentDir)
                                send("257 \"${rel.replace("\"", "\"\"")}\" is current directory")
                            }
                            "CWD", "XCWD" -> {
                                restartOffset = 0L
                                val target = resolveSafeFile(currentDir, arg)
                                if (target != null && target.exists() && target.isDirectory) {
                                    currentDir = target
                                    send("250 Directory changed to ${toVirtualPath(currentDir)}")
                                } else {
                                    send("550 Failed to change directory")
                                }
                            }
                            "CDUP", "XCUP" -> {
                                restartOffset = 0L
                                val parent = currentDir.parentFile?.canonicalFile
                                if (parent != null && isInsideRoot(parent)) {
                                    currentDir = parent
                                }
                                send("250 Directory changed to ${toVirtualPath(currentDir)}")
                            }
                            "PASV" -> {
                                closePendingData()
                                val dataSrv = ServerSocket().apply {
                                    reuseAddress = true
                                    bind(InetSocketAddress(0), 8)
                                    soTimeout = 20_000
                                }
                                pasvServer = dataSrv
                                activeDataServers.add(dataSrv)
                                val p = dataSrv.localPort
                                val octets = resolvePasvIpv4Octets(client.localAddress)
                                send("227 Entering Passive Mode (${octets[0]},${octets[1]},${octets[2]},${octets[3]},${p / 256},${p % 256})")
                            }
                            "EPSV" -> {
                                closePendingData()
                                val dataSrv = ServerSocket().apply {
                                    reuseAddress = true
                                    bind(InetSocketAddress(0), 8)
                                    soTimeout = 20_000
                                }
                                pasvServer = dataSrv
                                activeDataServers.add(dataSrv)
                                send("229 Entering Extended Passive Mode (|||${dataSrv.localPort}|)")
                            }
                            "PORT" -> {
                                closePendingData()
                                val target = parsePortCommand(arg)
                                if (target != null) {
                                    activeTarget = target
                                    send("200 PORT command successful")
                                } else {
                                    send("501 Syntax error in PORT parameters")
                                }
                            }
                            "EPRT" -> {
                                closePendingData()
                                val target = parseEprtCommand(arg)
                                if (target != null) {
                                    activeTarget = target
                                    send("200 EPRT command successful")
                                } else {
                                    send("501 Syntax error in EPRT parameters")
                                }
                            }
                            "REST" -> {
                                val off = arg.toLongOrNull()
                                if (off != null && off >= 0L) {
                                    restartOffset = off
                                    send("350 Restarting at $off. Send STORE or RETRIEVE to initiate transfer")
                                } else {
                                    send("501 Invalid restart position")
                                }
                            }
                            "LIST", "NLST", "MLSD" -> {
                                if (pasvServer == null && activeTarget == null) {
                                    send("425 Use PASV, EPSV, or PORT first")
                                    continue
                                }
                                val parsedList = if (cmd == "MLSD") {
                                    ParsedListArgs(showHidden = true, pathArg = arg)
                                } else {
                                    parseListArguments(arg)
                                }
                                val target = if (parsedList.pathArg.isEmpty()) {
                                    currentDir
                                } else {
                                    resolveSafeFile(currentDir, parsedList.pathArg)
                                }
                                if (target == null || !target.exists()) {
                                    closePendingData()
                                    send("550 Path not found")
                                    continue
                                }
                                send("150 Opening data connection for directory listing")
                                val dataSock = openDataSocket()
                                if (dataSock == null) {
                                    send("425 Can't open data connection")
                                    continue
                                }
                                activeClientSockets.add(dataSock)
                                val transferOk = try {
                                    dataSock.use { sock ->
                                        val out = BufferedWriter(OutputStreamWriter(sock.getOutputStream(), Charsets.UTF_8))
                                        val rawChildren = if (target.isDirectory) target.listFiles() else arrayOf(target)
                                        if (target.isDirectory && rawChildren == null) {
                                            appendLog("Permission denied reading ${toVirtualPath(target)}")
                                        }
                                        val entries = rawChildren
                                            ?.asSequence()
                                            ?.filterNot { it.name == ".xplorer_trash" || it.name == ".xplorer_vault" }
                                            ?.filter { parsedList.showHidden || !it.name.startsWith(".") }
                                            ?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) }))
                                            ?.toList()
                                            ?: emptyList()

                                        when (cmd) {
                                            "NLST" -> {
                                                for (f in entries) {
                                                    out.write("${f.name}\r\n")
                                                }
                                            }
                                            "MLSD" -> {
                                                val utcFmt = createMdtmFormat()
                                                for (f in entries) {
                                                    out.write(formatMlsEntry(f, utcFmt, readOnly))
                                                    out.write("\r\n")
                                                }
                                            }
                                            else -> {
                                                val recentFmt = SimpleDateFormat("MMM dd HH:mm", Locale.US)
                                                val oldFmt = SimpleDateFormat("MMM dd  yyyy", Locale.US)
                                                val sixMonthsMs = 180L * 24L * 60L * 60L * 1000L
                                                val nowMs = System.currentTimeMillis()
                                                for (f in entries) {
                                                    out.write(formatUnixListLine(f, recentFmt, oldFmt, nowMs, sixMonthsMs))
                                                    out.write("\r\n")
                                                }
                                            }
                                        }
                                        out.flush()
                                    }
                                    true
                                } catch (e: Exception) {
                                    appendLog("$cmd error ($clientIp): ${e.message ?: "aborted"}")
                                    false
                                } finally {
                                    activeClientSockets.remove(dataSock)
                                }
                                if (transferOk) {
                                    send("226 Transfer complete")
                                } else {
                                    send("426 Connection closed; transfer aborted")
                                }
                            }
                            "MLST" -> {
                                val target = if (arg.isEmpty()) currentDir else resolveSafeFile(currentDir, arg)
                                if (target == null || !target.exists()) {
                                    send("550 Path not found")
                                } else {
                                    val utcFmt = createMdtmFormat()
                                    val line = formatMlsEntry(target, utcFmt, readOnly, useVirtualPath = target == sharedRoot)
                                    writer.write("250-Listing ${toVirtualPath(target)}\r\n $line\r\n250 End\r\n")
                                    writer.flush()
                                }
                            }
                            "STAT" -> {
                                if (arg.isEmpty()) {
                                    writer.write(
                                        "211-Ex.plorer FTP Server status:\r\n" +
                                            " Connected from $clientIp\r\n" +
                                            " Current directory: ${toVirtualPath(currentDir)}\r\n" +
                                            "211 End of status\r\n"
                                    )
                                    writer.flush()
                                } else {
                                    val parsed = parseListArguments(arg)
                                    val target = if (parsed.pathArg.isEmpty()) currentDir else resolveSafeFile(currentDir, parsed.pathArg)
                                    if (target == null || !target.exists()) {
                                        send("550 Path not found")
                                    } else {
                                        val recentFmt = SimpleDateFormat("MMM dd HH:mm", Locale.US)
                                        val oldFmt = SimpleDateFormat("MMM dd  yyyy", Locale.US)
                                        val sixMonthsMs = 180L * 24L * 60L * 60L * 1000L
                                        val nowMs = System.currentTimeMillis()
                                        val entries = if (target.isDirectory) {
                                            target.listFiles()
                                                ?.filterNot { it.name == ".xplorer_trash" || it.name == ".xplorer_vault" }
                                                ?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) }))
                                                ?: emptyList()
                                        } else {
                                            listOf(target)
                                        }
                                        writer.write("213-Status of ${toVirtualPath(target)}:\r\n")
                                        for (f in entries) {
                                            writer.write(" ${formatUnixListLine(f, recentFmt, oldFmt, nowMs, sixMonthsMs)}\r\n")
                                        }
                                        writer.write("213 End of status\r\n")
                                        writer.flush()
                                    }
                                }
                            }
                            "SIZE" -> {
                                val target = resolveSafeFile(currentDir, arg)
                                if (target != null && target.isFile) {
                                    send("213 ${target.length()}")
                                } else {
                                    send("550 File not found")
                                }
                            }
                            "MDTM" -> {
                                val target = resolveSafeFile(currentDir, arg)
                                if (target != null && target.exists()) {
                                    val ts = createMdtmFormat().format(Date(target.lastModified()))
                                    send("213 $ts")
                                } else {
                                    send("550 File not found")
                                }
                            }
                            "RETR" -> {
                                val offset = restartOffset
                                restartOffset = 0L
                                if (pasvServer == null && activeTarget == null) {
                                    send("425 Use PASV, EPSV, or PORT first")
                                    continue
                                }
                                val target = resolveSafeFile(currentDir, arg)
                                if (target == null || !target.isFile || !target.canRead()) {
                                    closePendingData()
                                    send("550 File not found")
                                    continue
                                }
                                send("150 Opening binary mode data connection for ${target.name} (${target.length()} bytes)")
                                val dataSock = openDataSocket()
                                if (dataSock == null) {
                                    send("425 Can't open data connection")
                                    continue
                                }
                                activeClientSockets.add(dataSock)
                                val transferOk = try {
                                    dataSock.use { sock ->
                                        val bos = BufferedOutputStream(sock.getOutputStream())
                                        if (offset > 0L) {
                                            RandomAccessFile(target, "r").use { raf ->
                                                raf.seek(offset.coerceAtMost(target.length()))
                                                val buf = ByteArray(16384)
                                                while (true) {
                                                    val r = raf.read(buf)
                                                    if (r <= 0) break
                                                    bos.write(buf, 0, r)
                                                }
                                            }
                                        } else {
                                            FileInputStream(target).use { fis ->
                                                fis.copyTo(bos, 16384)
                                            }
                                        }
                                        bos.flush()
                                    }
                                    true
                                } catch (e: Exception) {
                                    appendLog("RETR ${target.name} failed ($clientIp): ${e.message ?: "aborted"}")
                                    false
                                } finally {
                                    activeClientSockets.remove(dataSock)
                                }
                                if (transferOk) {
                                    appendLog("RETR ${target.name} ($clientIp)")
                                    send("226 Transfer complete")
                                } else {
                                    send("426 Connection closed; transfer aborted")
                                }
                            }
                            "STOR", "APPE" -> {
                                val offset = if (cmd == "STOR") restartOffset else 0L
                                restartOffset = 0L
                                if (readOnly) {
                                    closePendingData()
                                    send("550 Server is read-only")
                                    continue
                                }
                                if (pasvServer == null && activeTarget == null) {
                                    send("425 Use PASV, EPSV, or PORT first")
                                    continue
                                }
                                val target = resolveSafeFile(currentDir, arg)
                                if (target == null || target.isDirectory || target == sharedRoot) {
                                    closePendingData()
                                    send("550 Invalid upload path")
                                    continue
                                }
                                send("150 Ok to send data")
                                val dataSock = openDataSocket()
                                if (dataSock == null) {
                                    send("425 Can't open data connection")
                                    continue
                                }
                                activeClientSockets.add(dataSock)
                                val transferOk = try {
                                    dataSock.use { sock ->
                                        target.parentFile?.mkdirs()
                                        val bis = BufferedInputStream(sock.getInputStream())
                                        if (cmd == "STOR" && offset > 0L) {
                                            RandomAccessFile(target, "rw").use { raf ->
                                                raf.seek(offset)
                                                val buf = ByteArray(16384)
                                                while (true) {
                                                    val r = bis.read(buf)
                                                    if (r <= 0) break
                                                    raf.write(buf, 0, r)
                                                }
                                                raf.setLength(raf.filePointer)
                                            }
                                        } else {
                                            FileOutputStream(target, cmd == "APPE").use { fos ->
                                                bis.copyTo(fos, 16384)
                                            }
                                        }
                                    }
                                    true
                                } catch (e: Exception) {
                                    appendLog("$cmd ${target.name} failed ($clientIp): ${e.message ?: "aborted"}")
                                    false
                                } finally {
                                    activeClientSockets.remove(dataSock)
                                }
                                if (transferOk) {
                                    appendLog("$cmd ${target.name} ($clientIp)")
                                    notifyChanged(target)
                                    send("226 Transfer complete")
                                } else {
                                    send("451 Local error in processing upload")
                                }
                            }
                            "DELE" -> {
                                if (readOnly) {
                                    send("550 Server is read-only")
                                } else {
                                    val target = resolveSafeFile(currentDir, arg)
                                    if (target != null && target != sharedRoot && target.isFile && target.delete()) {
                                        appendLog("DELE ${target.name} ($clientIp)")
                                        notifyChanged(target)
                                        send("250 Deleted")
                                    } else {
                                        send("550 Delete failed")
                                    }
                                }
                            }
                            "MKD", "XMKD" -> {
                                if (readOnly) {
                                    send("550 Server is read-only")
                                } else {
                                    val target = resolveSafeFile(currentDir, arg)
                                    if (target != null && !target.exists() && target.mkdirs()) {
                                        appendLog("MKD ${target.name} ($clientIp)")
                                        notifyChanged(target)
                                        send("257 \"${toVirtualPath(target)}\" created")
                                    } else {
                                        send("550 Create directory failed")
                                    }
                                }
                            }
                            "RMD", "XRMD" -> {
                                if (readOnly) {
                                    send("550 Server is read-only")
                                } else {
                                    val target = resolveSafeFile(currentDir, arg)
                                    if (target != null && target != sharedRoot && target.isDirectory && target.deleteRecursively()) {
                                        appendLog("RMD ${target.name} ($clientIp)")
                                        notifyChanged(target.parentFile ?: sharedRoot)
                                        send("250 Removed directory")
                                    } else {
                                        send("550 Remove directory failed")
                                    }
                                }
                            }
                            "RNFR" -> {
                                if (readOnly) {
                                    send("550 Server is read-only")
                                } else {
                                    val target = resolveSafeFile(currentDir, arg)
                                    if (target != null && target.exists() && target != sharedRoot) {
                                        renameFrom = target
                                        send("350 Ready for RNTO")
                                    } else {
                                        send("550 File not found")
                                    }
                                }
                            }
                            "RNTO" -> {
                                val src = renameFrom
                                renameFrom = null
                                val dst = resolveSafeFile(currentDir, arg)
                                if (readOnly || src == null || dst == null || dst == sharedRoot) {
                                    send("550 Rename failed")
                                } else {
                                    dst.parentFile?.mkdirs()
                                    if (src.renameTo(dst)) {
                                        appendLog("RENAME ${src.name} -> ${dst.name} ($clientIp)")
                                        notifyChanged(src)
                                        notifyChanged(dst)
                                        send("250 Rename successful")
                                    } else {
                                        send("550 Rename failed")
                                    }
                                }
                            }
                            else -> send("502 Command not implemented")
                        }
                    }
                }
            }
        } catch (e: Exception) {
            if (_state.value.isRunning) {
                val msg = e.message
                if (!msg.isNullOrBlank() && !msg.contains("Socket closed", ignoreCase = true)) {
                    appendLog("Session ended ($clientIp): $msg")
                }
            }
        } finally {
            closePendingData()
            activeClientSockets.remove(client)
            runCatching { client.close() }
            updateClientCount(-1)
        }
    }

    private fun resolvePasvIpv4Octets(localAddr: InetAddress?): List<Int> {
        extractIpv4Octets(localAddr)?.let { return it }
        val fallback = if (advertisedIp == "127.0.0.1") {
            WifiFileServer.getReachableIpv4Addresses(context).firstOrNull()?.also { advertisedIp = it } ?: advertisedIp
        } else {
            advertisedIp
        }
        return parseIpv4Octets(fallback) ?: listOf(127, 0, 0, 1)
    }

    private fun isInsideRoot(candidate: File): Boolean {
        val cPath = candidate.canonicalFile.path
        val rPath = sharedRoot.canonicalFile.path
        return cPath == rPath || cPath.startsWith(rPath + File.separator)
    }

    private fun resolveSafeFile(currentDir: File, arg: String): File? {
        val cleaned = arg.trim().trim('"').replace('\\', '/')
        if (cleaned.isEmpty()) return currentDir
        val raw = if (cleaned.startsWith("/")) {
            File(sharedRoot, cleaned.trimStart('/'))
        } else {
            File(currentDir, cleaned)
        }
        val canon = runCatching { raw.canonicalFile }.getOrNull() ?: return null
        return if (isInsideRoot(canon)) canon else null
    }

    private fun toVirtualPath(dir: File): String {
        val cPath = dir.canonicalFile.path
        val rPath = sharedRoot.canonicalFile.path
        if (cPath == rPath) return "/"
        val rel = cPath.removePrefix(rPath).replace(File.separatorChar, '/')
        return if (rel.startsWith("/")) rel else "/$rel"
    }

    companion object {
        internal data class ParsedListArgs(val showHidden: Boolean, val pathArg: String)

        internal fun parseListArguments(rawArg: String): ParsedListArgs {
            var remaining = rawArg.trim()
            var showHidden = false
            while (remaining.startsWith("-")) {
                val spaceIdx = remaining.indexOf(' ')
                val flagToken = if (spaceIdx > 0) remaining.substring(0, spaceIdx) else remaining
                if (flagToken == "--") {
                    remaining = if (spaceIdx > 0) remaining.substring(spaceIdx + 1).trimStart() else ""
                    break
                }
                if (flagToken.length > 1 && flagToken.substring(1).all { it.isLetter() }) {
                    if (flagToken.contains('a', ignoreCase = true)) showHidden = true
                    remaining = if (spaceIdx > 0) remaining.substring(spaceIdx + 1).trimStart() else ""
                } else {
                    break
                }
            }
            return ParsedListArgs(showHidden = showHidden, pathArg = remaining)
        }

        internal fun extractIpv4Octets(addr: InetAddress?): List<Int>? {
            if (addr == null) return null
            if (addr is Inet4Address) {
                val b = addr.address
                if (b.size == 4) {
                    val octets = b.map { it.toInt() and 0xFF }
                    if (octets.any { it != 0 }) return octets
                }
            }
            if (addr is Inet6Address) {
                val b = addr.address
                // IPv4-mapped IPv6 address ::ffff:a.b.c.d
                if (b.size == 16 &&
                    (0..9).all { b[it] == 0.toByte() } &&
                    b[10] == 0xFF.toByte() &&
                    b[11] == 0xFF.toByte()
                ) {
                    val octets = listOf(
                        b[12].toInt() and 0xFF,
                        b[13].toInt() and 0xFF,
                        b[14].toInt() and 0xFF,
                        b[15].toInt() and 0xFF
                    )
                    if (octets.any { it != 0 }) return octets
                }
                if (addr.isLoopbackAddress) {
                    return listOf(127, 0, 0, 1)
                }
            }
            return parseIpv4Octets(addr.hostAddress)
        }

        internal fun normalizeIpString(raw: String?): String? {
            if (raw.isNullOrBlank()) return null
            var cleaned = raw.trim().substringBefore('%')
            if (cleaned.startsWith("::ffff:", ignoreCase = true)) {
                cleaned = cleaned.substring(7)
            }
            return cleaned
        }

        internal fun parseIpv4Octets(raw: String?): List<Int>? {
            val cleaned = normalizeIpString(raw) ?: return null
            val parts = cleaned.split('.')
            if (parts.size != 4) return null
            val nums = parts.map { it.toIntOrNull() ?: return null }
            if (nums.any { it !in 0..255 }) return null
            if (nums.all { it == 0 }) return null
            return nums
        }

        internal fun parsePortCommand(arg: String): InetSocketAddress? {
            val parts = arg.trim().split(',').map { it.trim().toIntOrNull() ?: return null }
            if (parts.size != 6) return null
            if (parts.any { it !in 0..255 }) return null
            val ip = "${parts[0]}.${parts[1]}.${parts[2]}.${parts[3]}"
            val port = parts[4] * 256 + parts[5]
            if (port !in 1..65535) return null
            return InetSocketAddress(ip, port)
        }

        internal fun parseEprtCommand(arg: String): InetSocketAddress? {
            val trimmed = arg.trim()
            if (trimmed.length < 7) return null
            val delim = trimmed[0]
            val parts = trimmed.split(delim)
            // Expected: ["", proto, addr, port, ""]
            if (parts.size < 4) return null
            val proto = parts[1]
            val host = parts[2]
            val port = parts[3].toIntOrNull() ?: return null
            if ((proto != "1" && proto != "2") || host.isBlank() || port !in 1..65535) return null
            return InetSocketAddress(host, port)
        }

        private fun createMdtmFormat(): SimpleDateFormat {
            return SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
        }

        private fun formatUnixListLine(
            f: File,
            recentFmt: SimpleDateFormat,
            oldFmt: SimpleDateFormat,
            nowMs: Long,
            sixMonthsMs: Long
        ): String {
            val perms = if (f.isDirectory) "drwxr-xr-x" else "-rw-r--r--"
            val links = if (f.isDirectory) 2 else 1
            val size = if (f.isDirectory) 0L else f.length()
            val mod = f.lastModified()
            val dt = if (kotlin.math.abs(nowMs - mod) > sixMonthsMs) {
                oldFmt.format(Date(mod))
            } else {
                recentFmt.format(Date(mod))
            }
            return "$perms $links owner group $size $dt ${f.name}"
        }

        private fun formatMlsEntry(
            f: File,
            utcFmt: SimpleDateFormat,
            readOnly: Boolean,
            useVirtualPath: Boolean = false
        ): String {
            val modify = utcFmt.format(Date(f.lastModified()))
            val displayName = if (useVirtualPath) "/" else f.name
            return if (f.isDirectory) {
                val perm = if (readOnly) "el" else "elcmpdf"
                "type=dir;modify=$modify;perm=$perm; $displayName"
            } else {
                val perm = if (readOnly) "r" else "adfrw"
                "type=file;size=${f.length()};modify=$modify;perm=$perm; $displayName"
            }
        }
    }
}
