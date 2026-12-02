package com.example.data

import android.util.Base64
import com.example.model.NetworkProtocol
import com.example.model.RemoteFileItem
import com.example.model.SavedNetworkServer
import com.example.util.Formatters
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.Locale

data class RemoteOpResult<T>(
    val success: Boolean,
    val data: T? = null,
    val message: String = ""
)

object NetworkClients {

    fun listDirectory(server: SavedNetworkServer, remotePath: String): RemoteOpResult<List<RemoteFileItem>> {
        val normPath = normalizePath(remotePath.ifBlank { server.basePath })
        return when (server.protocol) {
            NetworkProtocol.FTP -> ftpList(server, normPath)
            NetworkProtocol.WEBDAV -> webDavList(server, normPath)
            NetworkProtocol.WIFI_DEVICE -> wifiDeviceList(server, normPath)
            NetworkProtocol.DLNA -> LanDlnaScanner.dlnaBrowse(server, remotePath.ifBlank { "0" })
            NetworkProtocol.LAN_SMB -> lanSmbProbeDirectory(server)
            NetworkProtocol.SSH_SFTP -> sshSftpProbeDirectory(server)
        }
    }

    fun testConnection(server: SavedNetworkServer): RemoteOpResult<String> {
        return when (server.protocol) {
            NetworkProtocol.FTP -> ftpTest(server)
            NetworkProtocol.WEBDAV -> webDavTest(server)
            NetworkProtocol.WIFI_DEVICE -> wifiDeviceTest(server)
            NetworkProtocol.DLNA -> LanDlnaScanner.dlnaTest(server)
            NetworkProtocol.LAN_SMB -> LanDlnaScanner.probeTcpService(server.host, server.port, "SMB/LAN")
            NetworkProtocol.SSH_SFTP -> LanDlnaScanner.probeSshBanner(server.host, server.port)
        }
    }

    fun downloadFile(server: SavedNetworkServer, item: RemoteFileItem, destFile: File): RemoteOpResult<File> {
        return when (server.protocol) {
            NetworkProtocol.FTP -> ftpDownload(server, item.path, destFile)
            NetworkProtocol.WEBDAV -> webDavDownload(server, item.path, destFile)
            NetworkProtocol.WIFI_DEVICE -> wifiDeviceDownload(server, item, destFile)
            NetworkProtocol.DLNA -> httpDownloadDirect(item.downloadUrl, destFile, null)
            NetworkProtocol.LAN_SMB, NetworkProtocol.SSH_SFTP ->
                RemoteOpResult(false, message = "Direct file transfer for ${server.protocol.shortLabel} requires an FTP, WebDAV, or Wi-Fi endpoint")
        }
    }

    fun uploadFile(server: SavedNetworkServer, remoteDir: String, localFile: File): RemoteOpResult<Unit> {
        val normDir = normalizePath(remoteDir.ifBlank { server.basePath })
        return when (server.protocol) {
            NetworkProtocol.FTP -> ftpUpload(server, normDir, localFile)
            NetworkProtocol.WEBDAV -> webDavUpload(server, normDir, localFile)
            NetworkProtocol.WIFI_DEVICE -> wifiDeviceUpload(server, normDir, localFile)
            else -> RemoteOpResult(false, message = "Upload is not supported for ${server.protocol.shortLabel}")
        }
    }

    fun createDirectory(server: SavedNetworkServer, remoteDir: String, folderName: String): RemoteOpResult<Unit> {
        val clean = folderName.trim()
        if (clean.isEmpty() || clean.contains('/')) return RemoteOpResult(false, message = "Invalid folder name")
        val normDir = normalizePath(remoteDir.ifBlank { server.basePath })
        return when (server.protocol) {
            NetworkProtocol.FTP -> ftpMkdir(server, joinRemotePath(normDir, clean))
            NetworkProtocol.WEBDAV -> webDavMkcol(server, joinRemotePath(normDir, clean))
            NetworkProtocol.WIFI_DEVICE -> wifiDeviceMkdir(server, normDir, clean)
            else -> RemoteOpResult(false, message = "Create folder is not supported for ${server.protocol.shortLabel}")
        }
    }

    fun deleteItem(server: SavedNetworkServer, item: RemoteFileItem): RemoteOpResult<Unit> {
        return when (server.protocol) {
            NetworkProtocol.FTP -> ftpDelete(server, item.path, item.isDirectory)
            NetworkProtocol.WEBDAV -> webDavDelete(server, item.path)
            NetworkProtocol.WIFI_DEVICE -> wifiDeviceDelete(server, item.path)
            else -> RemoteOpResult(false, message = "Delete is not supported for ${server.protocol.shortLabel}")
        }
    }

    // ==================== FTP CLIENT (RFC 959 / RFC 2428 Passive Mode) ====================

    private fun resolveFtpHostAndPort(server: SavedNetworkServer): Pair<String, Int> {
        var host = server.host.trim()
        if (host.startsWith("ftp://", ignoreCase = true)) {
            host = host.substring(6)
        } else if (host.startsWith("ftps://", ignoreCase = true)) {
            host = host.substring(7)
        }
        // Strip optional credentials (user:pass@) and trailing path
        if ('@' in host) host = host.substringAfterLast('@')
        host = host.substringBefore('/')
        var port = server.port
        if (host.startsWith("[")) {
            val closing = host.indexOf(']')
            if (closing > 0) {
                val after = host.substring(closing + 1)
                if (after.startsWith(":")) {
                    after.substring(1).toIntOrNull()?.takeIf { it in 1..65535 }?.let { port = it }
                }
                host = host.substring(1, closing)
            }
        } else if (host.count { it == ':' } == 1) {
            val portPart = host.substringAfter(':').toIntOrNull()
            if (portPart != null && portPart in 1..65535) {
                port = portPart
                host = host.substringBefore(':')
            }
        }
        return host.trim() to port
    }

    private fun <T> withFtpSession(
        server: SavedNetworkServer,
        block: (readResp: () -> String, sendCmd: (String) -> String, cleanHost: String) -> RemoteOpResult<T>
    ): RemoteOpResult<T> {
        val (cleanHost, cleanPort) = resolveFtpHostAndPort(server)
        if (cleanHost.isBlank()) {
            return RemoteOpResult(false, message = "Invalid FTP host address")
        }
        return runCatching {
            Socket().use { sock ->
                sock.connect(InetSocketAddress(cleanHost, cleanPort), 6000)
                sock.soTimeout = 15_000
                val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                val writer = BufferedWriter(OutputStreamWriter(sock.getOutputStream(), Charsets.UTF_8))

                fun readResp(): String {
                    val first = reader.readLine() ?: return ""
                    if (first.length >= 4 && first[3] == '-') {
                        val code = first.substring(0, 3)
                        val sb = StringBuilder(first)
                        while (true) {
                            val next = reader.readLine() ?: break
                            sb.append('\n').append(next)
                            if (next.startsWith("$code ")) break
                        }
                        return sb.toString()
                    }
                    return first
                }

                fun sendCmd(cmd: String): String {
                    writer.write(cmd)
                    writer.write("\r\n")
                    writer.flush()
                    return readResp()
                }

                val banner = readResp()
                if (!banner.startsWith("220")) {
                    return RemoteOpResult(false, message = "Unexpected FTP banner: $banner")
                }
                val user = server.username.ifBlank { "anonymous" }
                val userResp = sendCmd("USER $user")
                if (userResp.startsWith("331")) {
                    val passResp = sendCmd("PASS ${server.password.ifBlank { "explorer@local" }}")
                    if (!passResp.startsWith("230")) {
                        return RemoteOpResult(false, message = "FTP login failed: $passResp")
                    }
                } else if (!userResp.startsWith("230")) {
                    return RemoteOpResult(false, message = "FTP user rejected: $userResp")
                }

                runCatching { sendCmd("OPTS UTF8 ON") }
                sendCmd("TYPE I")
                val result = block(::readResp, ::sendCmd, cleanHost)
                runCatching { sendCmd("QUIT") }
                result
            }
        }.getOrElse { e ->
            RemoteOpResult(false, message = e.message ?: "FTP connection failed")
        }
    }

    private fun openFtpPasv(cleanHost: String, sendCmd: (String) -> String): Pair<String, Int>? {
        val resp = sendCmd("PASV")
        if (resp.startsWith("227")) {
            val match = Regex("""\((\d+),(\d+),(\d+),(\d+),(\d+),(\d+)\)""").find(resp)
            if (match != null) {
                val g = match.groupValues
                val ip = "${g[1]}.${g[2]}.${g[3]}.${g[4]}"
                val port = g[5].toInt() * 256 + g[6].toInt()
                val isLoopbackClient = cleanHost == "127.0.0.1" || cleanHost.equals("localhost", ignoreCase = true)
                val connectHost = if (isLoopbackClient || ip == "0.0.0.0" || ip == "127.0.0.1") cleanHost else ip
                if (port in 1..65535) return connectHost to port
            }
        }
        // Fallback to RFC 2428 EPSV
        val epsvResp = sendCmd("EPSV")
        if (epsvResp.startsWith("229")) {
            val match = Regex("""\(\|\|\|(\d+)\|\)""").find(epsvResp)
            val port = match?.groupValues?.get(1)?.toIntOrNull()
            if (port != null && port in 1..65535) {
                return cleanHost to port
            }
        }
        return null
    }

    fun ftpTest(server: SavedNetworkServer): RemoteOpResult<String> {
        return withFtpSession(server) { _, sendCmd, _ ->
            val pwd = sendCmd("PWD")
            RemoteOpResult(true, data = pwd, message = "Connected to FTP server ($pwd)")
        }
    }

    fun ftpList(server: SavedNetworkServer, remotePath: String): RemoteOpResult<List<RemoteFileItem>> {
        return withFtpSession(server) { readResp, sendCmd, cleanHost ->
            if (remotePath != "/") {
                val cwd = sendCmd("CWD $remotePath")
                if (!cwd.startsWith("250")) {
                    return@withFtpSession RemoteOpResult(false, message = "Cannot open $remotePath: $cwd")
                }
            }
            val pasv = openFtpPasv(cleanHost, sendCmd)
                ?: return@withFtpSession RemoteOpResult(false, message = "FTP server declined PASV/EPSV mode")

            val listResp = sendCmd("LIST")
            if (!listResp.startsWith("150") && !listResp.startsWith("125")) {
                return@withFtpSession RemoteOpResult(false, message = "FTP LIST failed: $listResp")
            }

            val lines = mutableListOf<String>()
            Socket().use { dataSock ->
                dataSock.connect(InetSocketAddress(pasv.first, pasv.second), 6000)
                dataSock.soTimeout = 15_000
                BufferedReader(InputStreamReader(dataSock.getInputStream(), Charsets.UTF_8)).use { dr ->
                    while (true) {
                        val line = dr.readLine() ?: break
                        if (line.isNotBlank()) lines.add(line)
                    }
                }
            }
            readResp() // 226 Transfer complete

            val items = lines.mapNotNull { parseFtpListLine(it, remotePath) }
                .sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) }))
            RemoteOpResult(true, data = items)
        }
    }

    fun ftpDownload(server: SavedNetworkServer, remotePath: String, destFile: File): RemoteOpResult<File> {
        return withFtpSession(server) { readResp, sendCmd, cleanHost ->
            val pasv = openFtpPasv(cleanHost, sendCmd)
                ?: return@withFtpSession RemoteOpResult(false, message = "PASV/EPSV mode failed")
            val retrResp = sendCmd("RETR $remotePath")
            if (!retrResp.startsWith("150") && !retrResp.startsWith("125")) {
                return@withFtpSession RemoteOpResult(false, message = "FTP RETR failed: $retrResp")
            }
            destFile.parentFile?.mkdirs()
            Socket().use { dataSock ->
                dataSock.connect(InetSocketAddress(pasv.first, pasv.second), 6000)
                dataSock.soTimeout = 20_000
                BufferedInputStream(dataSock.getInputStream()).use { inp ->
                    FileOutputStream(destFile).use { fos -> inp.copyTo(fos, 16384) }
                }
            }
            val finalResp = readResp()
            if (finalResp.startsWith("226") || finalResp.startsWith("250") || finalResp.isEmpty()) {
                RemoteOpResult(true, data = destFile, message = "Downloaded ${destFile.name}")
            } else {
                RemoteOpResult(false, message = "FTP download finished with: $finalResp")
            }
        }
    }

    fun ftpUpload(server: SavedNetworkServer, remoteDir: String, localFile: File): RemoteOpResult<Unit> {
        return withFtpSession(server) { readResp, sendCmd, cleanHost ->
            val targetPath = joinRemotePath(remoteDir, localFile.name)
            val pasv = openFtpPasv(cleanHost, sendCmd)
                ?: return@withFtpSession RemoteOpResult(false, message = "PASV/EPSV mode failed")
            val storResp = sendCmd("STOR $targetPath")
            if (!storResp.startsWith("150") && !storResp.startsWith("125")) {
                return@withFtpSession RemoteOpResult(false, message = "FTP STOR failed: $storResp")
            }
            Socket().use { dataSock ->
                dataSock.connect(InetSocketAddress(pasv.first, pasv.second), 6000)
                dataSock.soTimeout = 20_000
                FileInputStream(localFile).use { fis ->
                    val out = BufferedOutputStream(dataSock.getOutputStream())
                    fis.copyTo(out, 16384)
                    out.flush()
                }
            }
            val finalResp = readResp()
            if (finalResp.startsWith("226") || finalResp.startsWith("250")) {
                RemoteOpResult(true, data = Unit, message = "Uploaded ${localFile.name}")
            } else {
                RemoteOpResult(false, message = "FTP upload finished with: $finalResp")
            }
        }
    }

    fun ftpMkdir(server: SavedNetworkServer, fullPath: String): RemoteOpResult<Unit> {
        return withFtpSession(server) { _, sendCmd, _ ->
            val resp = sendCmd("MKD $fullPath")
            if (resp.startsWith("257") || resp.startsWith("250")) {
                RemoteOpResult(true, data = Unit, message = "Created folder")
            } else {
                RemoteOpResult(false, message = resp)
            }
        }
    }

    fun ftpDelete(server: SavedNetworkServer, fullPath: String, isDir: Boolean): RemoteOpResult<Unit> {
        return withFtpSession(server) { _, sendCmd, _ ->
            val resp = sendCmd(if (isDir) "RMD $fullPath" else "DELE $fullPath")
            if (resp.startsWith("250")) {
                RemoteOpResult(true, data = Unit, message = "Deleted")
            } else {
                RemoteOpResult(false, message = resp)
            }
        }
    }

    internal fun parseFtpListLine(line: String, parentPath: String): RemoteFileItem? {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("total ")) return null
        // Unix format: drwxr-xr-x 2 owner group 4096 Nov 19 10:00 Folder Name
        val unixRegex = Regex("""^([d\-l])[rwxstST\-]{9}[+@.]?\s+\d+\s+\S+\s+\S+\s+(\d+)\s+\w+\s+\d+\s+[\d:]+\s+(.+)$""")
        val unixMatch = unixRegex.find(trimmed)
        if (unixMatch != null) {
            val typeChar = unixMatch.groupValues[1]
            val isDir = typeChar == "d"
            val size = unixMatch.groupValues[2].toLongOrNull() ?: 0L
            var name = unixMatch.groupValues[3].trim()
            if (typeChar == "l" && " -> " in name) {
                name = name.substringBefore(" -> ").trim()
            }
            if (name == "." || name == "..") return null
            return RemoteFileItem(
                name = name,
                path = joinRemotePath(parentPath, name),
                isDirectory = isDir,
                sizeBytes = if (isDir) 0L else size,
                mimeType = if (isDir) "" else Formatters.guessMimeType(name)
            )
        }
        // DOS format: 11-19-26  07:30PM       <DIR>          FolderName
        val dosRegex = Regex("""^\S+\s+\S+\s+(<DIR>|\d+)\s+(.+)$""")
        val dosMatch = dosRegex.find(trimmed)
        if (dosMatch != null) {
            val sizeOrDir = dosMatch.groupValues[1]
            val isDir = sizeOrDir.equals("<DIR>", ignoreCase = true)
            val name = dosMatch.groupValues[2].trim()
            if (name == "." || name == "..") return null
            return RemoteFileItem(
                name = name,
                path = joinRemotePath(parentPath, name),
                isDirectory = isDir,
                sizeBytes = if (isDir) 0L else (sizeOrDir.toLongOrNull() ?: 0L),
                mimeType = if (isDir) "" else Formatters.guessMimeType(name)
            )
        }
        return null
    }

    // ==================== WEBDAV / WEB STORAGE CLIENT ====================

    private fun buildWebDavBaseUrl(server: SavedNetworkServer): String {
        val rawHost = server.host.trim()
        if (rawHost.startsWith("http://", ignoreCase = true) || rawHost.startsWith("https://", ignoreCase = true)) {
            return rawHost.trimEnd('/')
        }
        val scheme = if (server.useTls) "https" else "http"
        val defaultPort = if (server.useTls) 443 else 80
        val portSuffix = if (server.port == defaultPort) "" else ":${server.port}"
        return "$scheme://$rawHost$portSuffix"
    }

    private fun buildBasicAuth(server: SavedNetworkServer): String? {
        if (server.username.isBlank() && server.password.isBlank()) return null
        val token = "${server.username}:${server.password}".toByteArray(Charsets.UTF_8)
        return "Basic " + Base64.encodeToString(token, Base64.NO_WRAP)
    }

    fun webDavTest(server: SavedNetworkServer): RemoteOpResult<String> {
        val listRes = webDavList(server, normalizePath(server.basePath))
        return if (listRes.success) {
            RemoteOpResult(true, data = "OK", message = "WebDAV connected (${listRes.data?.size ?: 0} items)")
        } else {
            RemoteOpResult(false, message = listRes.message)
        }
    }

    private fun sendRawWebDavRequest(
        fullUrl: String,
        method: String,
        headers: Map<String, String> = emptyMap(),
        body: ByteArray? = null
    ): Pair<Int, String> {
        val url = URL(fullUrl)
        val isHttps = url.protocol.equals("https", ignoreCase = true)
        val port = if (url.port > 0) url.port else if (isHttps) 443 else 80
        val path = buildString {
            append(url.path.ifEmpty { "/" })
            if (!url.query.isNullOrEmpty()) append("?").append(url.query)
        }
        val hostHeader = if ((isHttps && port == 443) || (!isHttps && port == 80)) url.host else "${url.host}:$port"

        val socket: Socket = if (isHttps) {
            javax.net.ssl.SSLSocketFactory.getDefault().createSocket()
        } else {
            Socket()
        }
        socket.use { sock ->
            sock.connect(InetSocketAddress(url.host, port), 6000)
            sock.soTimeout = 10_000
            if (sock is javax.net.ssl.SSLSocket) {
                sock.startHandshake()
            }
            val out = BufferedOutputStream(sock.getOutputStream())
            val req = StringBuilder()
                .append("$method $path HTTP/1.1\r\n")
                .append("Host: $hostHeader\r\n")
                .append("User-Agent: Ex.plorer/1.0\r\n")
                .append("Connection: close\r\n")
            headers.forEach { (k, v) -> req.append("$k: $v\r\n") }
            if (body != null) {
                req.append("Content-Length: ${body.size}\r\n")
            }
            req.append("\r\n")
            out.write(req.toString().toByteArray(Charsets.US_ASCII))
            if (body != null && body.isNotEmpty()) {
                out.write(body)
            }
            out.flush()

            val inp = BufferedInputStream(sock.getInputStream())
            val headerBytes = java.io.ByteArrayOutputStream()
            var prev3 = 0
            var prev2 = 0
            var prev1 = 0
            while (true) {
                val b = inp.read()
                if (b == -1) break
                headerBytes.write(b)
                if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) break
                prev3 = prev2
                prev2 = prev1
                prev1 = b
            }
            val headerText = headerBytes.toString("ISO-8859-1")
            val lines = headerText.split("\r\n")
            val statusLine = lines.firstOrNull().orEmpty()
            val statusCode = statusLine.split(" ").getOrNull(1)?.toIntOrNull() ?: 500
            val respHeaders = mutableMapOf<String, String>()
            for (i in 1 until lines.size) {
                val line = lines[i]
                val colon = line.indexOf(':')
                if (colon > 0) {
                    respHeaders[line.substring(0, colon).trim().lowercase(Locale.US)] =
                        line.substring(colon + 1).trim()
                }
            }
            val rawBody = inp.readBytes()
            val isChunked = respHeaders["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true
            val decodedBody = if (isChunked) decodeChunkedBody(rawBody) else rawBody
            return statusCode to String(decodedBody, Charsets.UTF_8)
        }
    }

    private fun decodeChunkedBody(raw: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        var pos = 0
        while (pos < raw.size) {
            var crlf = pos
            while (crlf + 1 < raw.size && !(raw[crlf] == '\r'.code.toByte() && raw[crlf + 1] == '\n'.code.toByte())) {
                crlf++
            }
            if (crlf + 1 >= raw.size) break
            val sizeStr = String(raw, pos, crlf - pos, Charsets.US_ASCII).substringBefore(';').trim()
            val chunkSize = sizeStr.toIntOrNull(16) ?: break
            pos = crlf + 2
            if (chunkSize == 0) break
            val toRead = minOf(chunkSize, raw.size - pos)
            out.write(raw, pos, toRead)
            pos += toRead + 2
        }
        return out.toByteArray()
    }

    fun webDavList(server: SavedNetworkServer, remotePath: String): RemoteOpResult<List<RemoteFileItem>> {
        return runCatching {
            val baseUrl = buildWebDavBaseUrl(server)
            val normPath = normalizePath(remotePath)
            val encodedPath = if (normPath == "/") "/" else "/" + WifiFileServer.encodePathSegments(normPath.trimStart('/')) + "/"
            val fullUrl = "$baseUrl$encodedPath"
            val propBody = """<?xml version="1.0" encoding="utf-8"?><D:propfind xmlns:D="DAV:"><D:allprop/></D:propfind>"""
                .toByteArray(Charsets.UTF_8)
            val headers = linkedMapOf(
                "Depth" to "1",
                "Content-Type" to "application/xml; charset=utf-8"
            )
            buildBasicAuth(server)?.let { headers["Authorization"] = it }

            val (code, xml) = sendRawWebDavRequest(fullUrl, "PROPFIND", headers, propBody)
            if (code !in 200..299) {
                return RemoteOpResult(false, message = "WebDAV PROPFIND HTTP $code")
            }
            val items = parseWebDavPropfindXml(xml, normPath, baseUrl)
            RemoteOpResult(true, data = items)
        }.getOrElse { e ->
            RemoteOpResult(false, message = e.message ?: "WebDAV request failed")
        }
    }

    internal fun parseWebDavPropfindXml(xml: String, requestedPath: String, baseUrl: String): List<RemoteFileItem> {
        val items = mutableListOf<RemoteFileItem>()
        val normalizedReq = requestedPath.trimEnd('/')
        val responseRegex = Regex("""<(?:\w+:)?response\b[^>]*>(.*?)</(?:\w+:)?response>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val hrefRegex = Regex("""<(?:\w+:)?href\b[^>]*>(.*?)</(?:\w+:)?href>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val lenRegex = Regex("""<(?:\w+:)?getcontentlength\b[^>]*>(\d+)</(?:\w+:)?getcontentlength>""", RegexOption.IGNORE_CASE)
        val colRegex = Regex("""<(?:\w+:)?collection\s*/?>""", RegexOption.IGNORE_CASE)

        for (match in responseRegex.findAll(xml)) {
            val block = match.groupValues[1]
            val rawHref = hrefRegex.find(block)?.groupValues?.get(1)?.trim() ?: continue
            val hrefPath = runCatching {
                if (rawHref.startsWith("http://") || rawHref.startsWith("https://")) URL(rawHref).path else rawHref
            }.getOrDefault(rawHref)
            val decoded = WifiFileServer.decodePercentPath(hrefPath).trimEnd('/')
            if (decoded == normalizedReq || decoded.isEmpty()) continue
            val name = decoded.substringAfterLast('/')
            if (name.isBlank()) continue
            val isDir = colRegex.containsMatchIn(block) || rawHref.endsWith("/")
            val size = lenRegex.find(block)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            items.add(
                RemoteFileItem(
                    name = name,
                    path = if (decoded.startsWith("/")) decoded else "/$decoded",
                    isDirectory = isDir,
                    sizeBytes = if (isDir) 0L else size,
                    mimeType = if (isDir) "" else Formatters.guessMimeType(name),
                    downloadUrl = if (rawHref.startsWith("http")) rawHref else "$baseUrl$hrefPath"
                )
            )
        }
        return items.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) }))
    }

    fun webDavDownload(server: SavedNetworkServer, remotePath: String, destFile: File): RemoteOpResult<File> {
        val baseUrl = buildWebDavBaseUrl(server)
        val encoded = "/" + WifiFileServer.encodePathSegments(remotePath.trimStart('/'))
        return httpDownloadDirect("$baseUrl$encoded", destFile, buildBasicAuth(server))
    }

    fun webDavUpload(server: SavedNetworkServer, remoteDir: String, localFile: File): RemoteOpResult<Unit> {
        return runCatching {
            val baseUrl = buildWebDavBaseUrl(server)
            val targetPath = joinRemotePath(remoteDir, localFile.name)
            val encoded = "/" + WifiFileServer.encodePathSegments(targetPath.trimStart('/'))
            val conn = (URL("$baseUrl$encoded").openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 20_000
                requestMethod = "PUT"
                doOutput = true
                setFixedLengthStreamingMode(localFile.length())
                setRequestProperty("Content-Type", Formatters.guessMimeType(localFile.name))
                buildBasicAuth(server)?.let { setRequestProperty("Authorization", it) }
            }
            FileInputStream(localFile).use { fis ->
                conn.outputStream.use { out -> fis.copyTo(out, 16384) }
            }
            val code = conn.responseCode
            if (code in 200..299) RemoteOpResult(true, data = Unit, message = "Uploaded ${localFile.name}")
            else RemoteOpResult(false, message = "WebDAV PUT HTTP $code")
        }.getOrElse { e -> RemoteOpResult(false, message = e.message ?: "WebDAV upload failed") }
    }

    fun webDavMkcol(server: SavedNetworkServer, fullPath: String): RemoteOpResult<Unit> {
        return runCatching {
            val baseUrl = buildWebDavBaseUrl(server)
            val encoded = "/" + WifiFileServer.encodePathSegments(fullPath.trimStart('/'))
            val headers = linkedMapOf<String, String>()
            buildBasicAuth(server)?.let { headers["Authorization"] = it }
            val (code, _) = sendRawWebDavRequest("$baseUrl$encoded", "MKCOL", headers, null)
            if (code in 200..299) RemoteOpResult(true, data = Unit, message = "Folder created")
            else RemoteOpResult(false, message = "WebDAV MKCOL HTTP $code")
        }.getOrElse { e -> RemoteOpResult(false, message = e.message ?: "MKCOL failed") }
    }

    fun webDavDelete(server: SavedNetworkServer, fullPath: String): RemoteOpResult<Unit> {
        return runCatching {
            val baseUrl = buildWebDavBaseUrl(server)
            val encoded = "/" + WifiFileServer.encodePathSegments(fullPath.trimStart('/'))
            val conn = (URL("$baseUrl$encoded").openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 8000
                requestMethod = "DELETE"
                buildBasicAuth(server)?.let { setRequestProperty("Authorization", it) }
            }
            val code = conn.responseCode
            if (code in 200..299) RemoteOpResult(true, data = Unit, message = "Deleted")
            else RemoteOpResult(false, message = "WebDAV DELETE HTTP $code")
        }.getOrElse { e -> RemoteOpResult(false, message = e.message ?: "DELETE failed") }
    }

    // ==================== WI-FI PEER DEVICE CLIENT (Ex.plorer WifiFileServer) ====================

    private fun buildWifiPeerBaseUrl(server: SavedNetworkServer): String {
        val raw = server.host.trim()
        if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
            return raw.trimEnd('/')
        }
        val scheme = if (server.useTls) "https" else "http"
        return "$scheme://$raw:${server.port}"
    }

    private fun buildWifiPeerAuthHeader(server: SavedNetworkServer): String? {
        if (server.password.isBlank()) return null
        val user = server.username.ifBlank { "explorer" }
        val encoded = Base64.encodeToString("$user:${server.password}".toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        return "Basic $encoded"
    }

    private fun wifiErrorMessage(code: Int, fallback: String): String = when (code) {
        401 -> "Authentication required — enter the host Wi-Fi PIN or password"
        403 -> "Access denied (Read-Only, Blocked, or waiting for host approval)"
        426 -> "Host requires HTTPS — enable Use HTTPS / TLS in device settings"
        429 -> "Too many failed PIN attempts — wait 60 seconds and retry"
        else -> fallback
    }

    fun wifiDeviceTest(server: SavedNetworkServer): RemoteOpResult<String> {
        val res = wifiDeviceList(server, "/")
        return if (res.success) {
            RemoteOpResult(true, data = "OK", message = "Connected to Wi-Fi device (${res.data?.size ?: 0} items)")
        } else {
            RemoteOpResult(false, message = res.message)
        }
    }

    fun wifiDeviceList(server: SavedNetworkServer, remotePath: String): RemoteOpResult<List<RemoteFileItem>> {
        return runCatching {
            val baseUrl = buildWifiPeerBaseUrl(server)
            val normPath = normalizePath(remotePath)
            val apiUrl = "$baseUrl/api/list?path=${WifiFileServer.encodePathSegments(normPath.trimStart('/'))}"
            val authHeader = buildWifiPeerAuthHeader(server)
            val conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 8000
                requestMethod = "GET"
                if (authHeader != null) setRequestProperty("Authorization", authHeader)
            }
            val code = conn.responseCode
            if (code in 200..299) {
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val json = JSONObject(body)
                val arr = json.optJSONArray("items")
                val list = buildList {
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            val name = o.getString("name")
                            val relUrl = o.optString("url", "")
                            add(
                                RemoteFileItem(
                                    name = name,
                                    path = o.optString("path", joinRemotePath(normPath, name)),
                                    isDirectory = o.optBoolean("isDirectory", false),
                                    sizeBytes = o.optLong("size", 0L),
                                    lastModified = o.optLong("lastModified", 0L),
                                    mimeType = o.optString("mimeType", ""),
                                    downloadUrl = if (relUrl.startsWith("http")) relUrl else "$baseUrl$relUrl"
                                )
                            )
                        }
                    }
                }
                RemoteOpResult(true, data = list)
            } else {
                RemoteOpResult(false, message = wifiErrorMessage(code, "Wi-Fi server returned HTTP $code"))
            }
        }.getOrElse { e ->
            RemoteOpResult(false, message = e.message ?: "Unable to connect to Wi-Fi device")
        }
    }

    fun wifiDeviceDownload(server: SavedNetworkServer, item: RemoteFileItem, destFile: File): RemoteOpResult<File> {
        val baseUrl = buildWifiPeerBaseUrl(server)
        val url = item.downloadUrl.ifBlank {
            "$baseUrl/${WifiFileServer.encodePathSegments(item.path.trimStart('/'))}?download=1"
        }
        return httpDownloadDirect(url, destFile, buildWifiPeerAuthHeader(server))
    }

    fun wifiDeviceUpload(server: SavedNetworkServer, remoteDir: String, localFile: File): RemoteOpResult<Unit> {
        return runCatching {
            val baseUrl = buildWifiPeerBaseUrl(server)
            val encodedDir = WifiFileServer.encodePathSegments(remoteDir.trimStart('/'))
            val boundary = "ExPlorerBound${System.currentTimeMillis()}"
            val authHeader = buildWifiPeerAuthHeader(server)
            val conn = (URL("$baseUrl/$encodedDir").openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 20_000
                requestMethod = "POST"
                doOutput = true
                instanceFollowRedirects = false
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                if (authHeader != null) setRequestProperty("Authorization", authHeader)
            }
            conn.outputStream.use { out ->
                val header = "--$boundary\r\n" +
                    "Content-Disposition: form-data; name=\"file\"; filename=\"${localFile.name}\"\r\n" +
                    "Content-Type: application/octet-stream\r\n\r\n"
                out.write(header.toByteArray(Charsets.UTF_8))
                FileInputStream(localFile).use { it.copyTo(out, 16384) }
                out.write("\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8))
            }
            val code = conn.responseCode
            if (code in 200..399) RemoteOpResult(true, data = Unit, message = "Uploaded ${localFile.name}")
            else RemoteOpResult(false, message = wifiErrorMessage(code, "Upload HTTP $code"))
        }.getOrElse { e -> RemoteOpResult(false, message = e.message ?: "Upload failed") }
    }

    fun wifiDeviceMkdir(server: SavedNetworkServer, remoteDir: String, folderName: String): RemoteOpResult<Unit> {
        return runCatching {
            val baseUrl = buildWifiPeerBaseUrl(server)
            val p = WifiFileServer.encodePathSegments(remoteDir.trimStart('/'))
            val n = WifiFileServer.encodePathSegments(folderName)
            val authHeader = buildWifiPeerAuthHeader(server)
            val conn = (URL("$baseUrl/api/mkdir?path=$p&name=$n").openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 8000
                requestMethod = "POST"
                if (authHeader != null) setRequestProperty("Authorization", authHeader)
            }
            val code = conn.responseCode
            if (code in 200..299) RemoteOpResult(true, data = Unit, message = "Folder created")
            else RemoteOpResult(false, message = wifiErrorMessage(code, "HTTP $code"))
        }.getOrElse { e -> RemoteOpResult(false, message = e.message ?: "Mkdir failed") }
    }

    fun wifiDeviceDelete(server: SavedNetworkServer, remotePath: String): RemoteOpResult<Unit> {
        return runCatching {
            val baseUrl = buildWifiPeerBaseUrl(server)
            val p = WifiFileServer.encodePathSegments(remotePath.trimStart('/'))
            val authHeader = buildWifiPeerAuthHeader(server)
            val conn = (URL("$baseUrl/api/delete?path=$p").openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 8000
                requestMethod = "POST"
                if (authHeader != null) setRequestProperty("Authorization", authHeader)
            }
            val code = conn.responseCode
            if (code in 200..299) RemoteOpResult(true, data = Unit, message = "Deleted")
            else RemoteOpResult(false, message = wifiErrorMessage(code, "HTTP $code"))
        }.getOrElse { e -> RemoteOpResult(false, message = e.message ?: "Delete failed") }
    }

    private fun lanSmbProbeDirectory(server: SavedNetworkServer): RemoteOpResult<List<RemoteFileItem>> {
        val probe = LanDlnaScanner.probeTcpService(server.host, server.port, "SMB/LAN")
        return if (probe.success) {
            RemoteOpResult(
                true,
                data = emptyList(),
                message = "Host ${server.host}:${server.port} is online (SMB reachable). Use FTP, WebDAV, or Wi-Fi Server on this host for direct browsing."
            )
        } else {
            RemoteOpResult(false, message = probe.message)
        }
    }

    private fun sshSftpProbeDirectory(server: SavedNetworkServer): RemoteOpResult<List<RemoteFileItem>> {
        val probe = LanDlnaScanner.probeSshBanner(server.host, server.port)
        return if (probe.success) {
            RemoteOpResult(
                true,
                data = emptyList(),
                message = "SSH host online: ${probe.data ?: "SSH-2.0"}. Profile saved & verified."
            )
        } else {
            RemoteOpResult(false, message = probe.message)
        }
    }

    fun httpDownloadDirect(urlStr: String, destFile: File, authHeader: String?): RemoteOpResult<File> {
        if (urlStr.isBlank()) return RemoteOpResult(false, message = "No download URL")
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 20_000
                requestMethod = "GET"
                if (authHeader != null) setRequestProperty("Authorization", authHeader)
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return RemoteOpResult(false, message = "Download HTTP $code")
            }
            destFile.parentFile?.mkdirs()
            BufferedInputStream(conn.inputStream).use { inp ->
                FileOutputStream(destFile).use { fos -> inp.copyTo(fos, 16384) }
            }
            RemoteOpResult(true, data = destFile, message = "Downloaded ${destFile.name}")
        }.getOrElse { e ->
            RemoteOpResult(false, message = e.message ?: "Download failed")
        }
    }

    fun normalizePath(path: String): String {
        val trimmed = path.trim()
        if (trimmed.isEmpty() || trimmed == "/") return "/"
        val leading = if (trimmed.startsWith("/")) trimmed else "/$trimmed"
        return leading.replace(Regex("/+"), "/").trimEnd('/').ifEmpty { "/" }
    }

    fun joinRemotePath(parent: String, name: String): String {
        val p = normalizePath(parent)
        val clean = name.trimStart('/')
        return if (p == "/") "/$clean" else "$p/$clean"
    }
}
