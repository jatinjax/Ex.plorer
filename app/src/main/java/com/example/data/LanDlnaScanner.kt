package com.example.data

import android.content.Context
import com.example.model.DiscoveredLanHost
import com.example.model.NetworkProtocol
import com.example.model.RemoteFileItem
import com.example.model.SavedNetworkServer
import com.example.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.Locale

object LanDlnaScanner {

    fun probeTcpService(host: String, port: Int, serviceLabel: String): RemoteOpResult<String> {
        val cleanHost = host.trim()
        if (cleanHost.isEmpty()) return RemoteOpResult(false, message = "Host cannot be empty")
        return runCatching {
            Socket().use { sock ->
                sock.connect(InetSocketAddress(cleanHost, port), 3500)
                RemoteOpResult(true, data = "Open", message = "$serviceLabel reachable at $cleanHost:$port")
            }
        }.getOrElse { e ->
            RemoteOpResult(false, message = "Cannot reach $cleanHost:$port (${e.message ?: "timeout"})")
        }
    }

    fun probeSshBanner(host: String, port: Int): RemoteOpResult<String> {
        val cleanHost = host.trim()
        if (cleanHost.isEmpty()) return RemoteOpResult(false, message = "Host cannot be empty")
        return runCatching {
            Socket().use { sock ->
                sock.connect(InetSocketAddress(cleanHost, port), 4000)
                sock.soTimeout = 4000
                val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                val banner = reader.readLine()?.trim().orEmpty()
                if (banner.startsWith("SSH-", ignoreCase = true)) {
                    RemoteOpResult(true, data = banner, message = "SSH reachable: $banner")
                } else {
                    RemoteOpResult(true, data = banner.ifBlank { "TCP open" }, message = "Port $port open (${banner.ifBlank { "no SSH banner" }})")
                }
            }
        }.getOrElse { e ->
            RemoteOpResult(false, message = "SSH connection failed: ${e.message ?: "timeout"}")
        }
    }

    /**
     * Fast parallel LAN subnet scanner probing SMB (445), FTP (21/2121), Wi-Fi Share (8088), SSH (22), and WebDAV/HTTP (80/443).
     */
    suspend fun scanLanHosts(context: Context?): List<DiscoveredLanHost> = withContext(Dispatchers.IO) {
        val myIp = WifiFileServer.getReachableIpv4Addresses(context).firstOrNull() ?: return@withContext emptyList()
        val parts = myIp.split('.')
        if (parts.size != 4) return@withContext emptyList()
        val prefix = "${parts[0]}.${parts[1]}.${parts[2]}"
        val myLast = parts[3].toIntOrNull() ?: -1
        val portsToCheck = listOf(445, 8088, 2121, 21, 22)
        val sem = Semaphore(32)

        coroutineScope {
            (1..254).filter { it != myLast }.map { octet ->
                async(Dispatchers.IO) {
                    sem.withPermit {
                        val ip = "$prefix.$octet"
                        val open = mutableListOf<Int>()
                        for (port in portsToCheck) {
                            val ok = runCatching {
                                Socket().use { s ->
                                    s.connect(InetSocketAddress(ip, port), 180)
                                    true
                                }
                            }.getOrDefault(false)
                            if (ok) open.add(port)
                        }
                        if (open.isEmpty()) {
                            null
                        } else {
                            val hostName = runCatching {
                                InetAddress.getByName(ip).canonicalHostName
                            }.getOrDefault(ip)
                            val suggested = when {
                                8088 in open -> NetworkProtocol.WIFI_DEVICE
                                2121 in open || 21 in open -> NetworkProtocol.FTP
                                445 in open -> NetworkProtocol.LAN_SMB
                                22 in open -> NetworkProtocol.SSH_SFTP
                                else -> NetworkProtocol.LAN_SMB
                            }
                            DiscoveredLanHost(
                                ip = ip,
                                hostName = hostName,
                                openPorts = open,
                                suggestedProtocol = suggested,
                                label = if (hostName != ip) "$hostName ($ip)" else ip
                            )
                        }
                    }
                }
            }.awaitAll().filterNotNull()
        }
    }

    /**
     * Real UDP SSDP M-SEARCH multicast discovery for DLNA / UPnP MediaServer devices on the local network.
     */
    suspend fun scanDlnaDevices(): List<SavedNetworkServer> = withContext(Dispatchers.IO) {
        val foundLocations = linkedSetOf<String>()
        val searchPayload = (
            "M-SEARCH * HTTP/1.1\r\n" +
                "HOST: 239.255.255.250:1900\r\n" +
                "MAN: \"ssdp:discover\"\r\n" +
                "MX: 2\r\n" +
                "ST: urn:schemas-upnp-org:device:MediaServer:1\r\n\r\n"
            ).toByteArray(Charsets.UTF_8)

        runCatching {
            DatagramSocket().use { socket ->
                socket.soTimeout = 2200
                socket.broadcast = true
                val group = InetAddress.getByName("239.255.255.250")
                val packet = DatagramPacket(searchPayload, searchPayload.size, group, 1900)
                socket.send(packet)
                val buf = ByteArray(4096)
                val deadline = System.currentTimeMillis() + 2400L
                while (System.currentTimeMillis() < deadline) {
                    val resp = DatagramPacket(buf, buf.size)
                    val ok = runCatching { socket.receive(resp); true }.getOrDefault(false)
                    if (!ok) break
                    val text = String(resp.data, 0, resp.length, Charsets.UTF_8)
                    val locLine = text.lineSequence().firstOrNull {
                        it.startsWith("LOCATION:", ignoreCase = true)
                    }
                    val location = locLine?.substringAfter(':')?.trim()
                    if (!location.isNullOrBlank()) {
                        foundLocations.add(location)
                    }
                }
            }
        }

        foundLocations.mapNotNull { loc -> fetchDlnaDescriptor(loc) }
    }

    private fun fetchDlnaDescriptor(locationUrl: String): SavedNetworkServer? {
        return runCatching {
            val url = URL(locationUrl)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 3000
                readTimeout = 4000
            }
            val xml = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val friendlyName = Regex("""<friendlyName>(.*?)</friendlyName>""", RegexOption.IGNORE_CASE)
                .find(xml)?.groupValues?.get(1)?.trim()
                ?: url.host
            val controlUrl = extractContentDirectoryControlUrl(xml, url) ?: "/"
            SavedNetworkServer(
                id = "dlna_${url.host}_${url.port.coerceAtLeast(80)}",
                protocol = NetworkProtocol.DLNA,
                label = friendlyName,
                host = "${url.protocol}://${url.host}${if (url.port > 0) ":${url.port}" else ""}",
                port = if (url.port > 0) url.port else 8200,
                basePath = controlUrl,
                notes = locationUrl
            )
        }.getOrNull()
    }

    internal fun extractContentDirectoryControlUrl(xml: String, baseUrl: URL): String? {
        val serviceRegex = Regex("""<service\b[^>]*>(.*?)</service>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val ctrlRegex = Regex("""<controlURL>(.*?)</controlURL>""", RegexOption.IGNORE_CASE)
        for (m in serviceRegex.findAll(xml)) {
            val block = m.groupValues[1]
            if (block.contains("ContentDirectory", ignoreCase = true)) {
                val ctrl = ctrlRegex.find(block)?.groupValues?.get(1)?.trim() ?: continue
                return if (ctrl.startsWith("http")) ctrl else {
                    val prefix = if (ctrl.startsWith("/")) "" else "/"
                    "${baseUrl.protocol}://${baseUrl.host}${if (baseUrl.port > 0) ":${baseUrl.port}" else ""}$prefix$ctrl"
                }
            }
        }
        return null
    }

    fun dlnaTest(server: SavedNetworkServer): RemoteOpResult<String> {
        val res = dlnaBrowse(server, "0")
        return if (res.success) {
            RemoteOpResult(true, data = "OK", message = "DLNA server responded (${res.data?.size ?: 0} items)")
        } else {
            RemoteOpResult(false, message = res.message)
        }
    }

    fun dlnaBrowse(server: SavedNetworkServer, objectId: String): RemoteOpResult<List<RemoteFileItem>> {
        return runCatching {
            val controlUrl = when {
                server.basePath.startsWith("http://") || server.basePath.startsWith("https://") -> server.basePath
                server.host.startsWith("http://") || server.host.startsWith("https://") ->
                    server.host.trimEnd('/') + "/" + server.basePath.trimStart('/')
                else -> "http://${server.host.trim()}:${server.port}/${server.basePath.trimStart('/')}"
            }
            val soapBody = """
                <?xml version="1.0" encoding="utf-8"?>
                <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
                  <s:Body>
                    <u:Browse xmlns:u="urn:schemas-upnp-org:service:ContentDirectory:1">
                      <ObjectID>$objectId</ObjectID>
                      <BrowseFlag>BrowseDirectChildren</BrowseFlag>
                      <Filter>*</Filter>
                      <StartingIndex>0</StartingIndex>
                      <RequestedCount>100</RequestedCount>
                      <SortCriteria></SortCriteria>
                    </u:Browse>
                  </s:Body>
                </s:Envelope>
            """.trimIndent()

            val conn = (URL(controlUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 8000
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
                setRequestProperty("SOAPACTION", "\"urn:schemas-upnp-org:service:ContentDirectory:1#Browse\"")
            }
            conn.outputStream.use { it.write(soapBody.toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) {
                return RemoteOpResult(false, message = "DLNA Browse HTTP ${conn.responseCode}")
            }
            val respXml = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val resultBlock = Regex("""<Result>(.*?)</Result>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                .find(respXml)?.groupValues?.get(1)
                ?.replace("&lt;", "<")
                ?.replace("&gt;", ">")
                ?.replace("&quot;", "\"")
                ?.replace("&amp;", "&")
                .orEmpty()

            val items = mutableListOf<RemoteFileItem>()
            val containerRegex = Regex("""<container\b[^>]*id="([^"]+)"[^>]*>(.*?)</container>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            val titleRegex = Regex("""<dc:title>(.*?)</dc:title>""", RegexOption.IGNORE_CASE)
            for (c in containerRegex.findAll(resultBlock)) {
                val id = c.groupValues[1]
                val title = titleRegex.find(c.groupValues[2])?.groupValues?.get(1)?.trim() ?: id
                items.add(RemoteFileItem(name = title, path = id, isDirectory = true))
            }
            val itemRegex = Regex("""<item\b[^>]*id="([^"]+)"[^>]*>(.*?)</item>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            val resRegex = Regex("""<res\b[^>]*>(.*?)</res>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            val sizeAttrRegex = Regex("""size="(\d+)"""", RegexOption.IGNORE_CASE)
            for (it in itemRegex.findAll(resultBlock)) {
                val id = it.groupValues[1]
                val body = it.groupValues[2]
                val title = titleRegex.find(body)?.groupValues?.get(1)?.trim() ?: id
                val resMatch = resRegex.find(body)
                val url = resMatch?.groupValues?.get(1)?.trim().orEmpty()
                val size = sizeAttrRegex.find(body)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                items.add(
                    RemoteFileItem(
                        name = title,
                        path = id,
                        isDirectory = false,
                        sizeBytes = size,
                        mimeType = Formatters.guessMimeType(title),
                        downloadUrl = url
                    )
                )
            }
            RemoteOpResult(true, data = items.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) })))
        }.getOrElse { e ->
            RemoteOpResult(false, message = e.message ?: "DLNA browse failed")
        }
    }
}
