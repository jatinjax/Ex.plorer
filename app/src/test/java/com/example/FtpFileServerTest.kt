package com.example

import com.example.data.FtpFileServer
import com.example.data.NetworkClients
import com.example.model.NetworkProtocol
import com.example.model.SavedNetworkServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList

class FtpFileServerTest {

    @Test
    fun `pasv ipv4 extraction strips ipv4-mapped ipv6 and scope id`() {
        assertEquals(listOf(192, 168, 1, 42), FtpFileServer.parseIpv4Octets("::ffff:192.168.1.42"))
        assertEquals(listOf(10, 0, 0, 5), FtpFileServer.parseIpv4Octets("::FFFF:10.0.0.5%wlan0"))
        assertEquals(listOf(127, 0, 0, 1), FtpFileServer.parseIpv4Octets("127.0.0.1"))
        assertNull(FtpFileServer.parseIpv4Octets("0.0.0.0"))
        assertNull(FtpFileServer.parseIpv4Octets("::ffff:0.0.0.0"))
        assertNull(FtpFileServer.parseIpv4Octets("fe80::1%wlan0"))

        val mappedBytes = byteArrayOf(
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            0xFF.toByte(), 0xFF.toByte(),
            192.toByte(), 168.toByte(), 43.toByte(), 1.toByte()
        )
        val mappedAddr = InetAddress.getByAddress(mappedBytes)
        assertEquals(listOf(192, 168, 43, 1), FtpFileServer.extractIpv4Octets(mappedAddr))

        val ipv6Loopback = InetAddress.getByName("::1")
        assertEquals(listOf(127, 0, 0, 1), FtpFileServer.extractIpv4Octets(ipv6Loopback))
    }

    @Test
    fun `list flags port and eprt parsers handle standard ftp client commands`() {
        val parsed1 = FtpFileServer.parseListArguments("-la /My Folder")
        assertTrue(parsed1.showHidden)
        assertEquals("/My Folder", parsed1.pathArg)

        val parsed2 = FtpFileServer.parseListArguments("-a -l -- -dashDir")
        assertTrue(parsed2.showHidden)
        assertEquals("-dashDir", parsed2.pathArg)

        val parsed3 = FtpFileServer.parseListArguments("/Sub/Docs")
        assertFalse(parsed3.showHidden)
        assertEquals("/Sub/Docs", parsed3.pathArg)

        val portAddr = FtpFileServer.parsePortCommand("127,0,0,1,195,149")
        assertNotNull(portAddr)
        assertEquals("127.0.0.1", portAddr!!.address.hostAddress)
        assertEquals(50069, portAddr.port)

        val eprtAddr = FtpFileServer.parseEprtCommand("|1|127.0.0.1|50069|")
        assertNotNull(eprtAddr)
        assertEquals("127.0.0.1", eprtAddr!!.address.hostAddress)
        assertEquals(50069, eprtAddr.port)
    }

    @Test
    fun `full ftp session supports pasv epsv active port mlsd rest appe rename and client url paste`() = runBlocking {
        val rootDir = Files.createTempDirectory("ftp_server_root_").toFile()
        val workDir = Files.createTempDirectory("ftp_client_work_").toFile()
        val subDir = File(rootDir, "Sub Folder").apply { mkdirs() }
        File(rootDir, "hello.txt").writeText("0123456789ABCDEF")
        File(subDir, "inside.txt").writeText("Inside sub folder")
        File(subDir, ".hidden.txt").writeText("Hidden file")

        val changedDirs = CopyOnWriteArrayList<String>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = FtpFileServer(scope, context = null) { dir ->
            changedDirs.add(dir.canonicalPath)
        }

        try {
            server.start(
                rootDir = rootDir,
                port = 0,
                allowAnonymous = true,
                readOnly = false
            )
            val port = awaitRunningPort(server)
            assertTrue("FTP server failed to start", port > 0)

            // 1. Raw RFC 959 / RFC 2428 / RFC 3659 protocol session
            Socket().use { ctrl ->
                ctrl.connect(InetSocketAddress("127.0.0.1", port), 5000)
                ctrl.soTimeout = 10_000
                val reader = BufferedReader(InputStreamReader(ctrl.getInputStream(), Charsets.UTF_8))
                val writer = BufferedWriter(OutputStreamWriter(ctrl.getOutputStream(), Charsets.UTF_8))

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

                fun cmd(line: String): String {
                    writer.write(line)
                    writer.write("\r\n")
                    writer.flush()
                    return readResp()
                }

                assertTrue(readResp().startsWith("220"))
                // AUTH TLS must cleanly reject so FileZilla falls back to plain FTP
                assertTrue(cmd("AUTH TLS").startsWith("502"))
                // RFC 959 USER -> 331 -> PASS -> 230
                assertTrue(cmd("USER anonymous").startsWith("331"))
                assertTrue(cmd("PASS user@example.com").startsWith("230"))

                val feat = cmd("FEAT")
                assertTrue(feat.contains("MLSD"))
                assertTrue(feat.contains("UTF8"))
                assertTrue(feat.contains("REST STREAM"))
                assertTrue(cmd("OPTS UTF8 ON").startsWith("200"))
                assertTrue(cmd("CLNT ExPlorerTest").startsWith("200"))
                assertTrue(cmd("MDTM /hello.txt").startsWith("213 "))
                assertEquals("213 16", cmd("SIZE /hello.txt"))

                // PASV response must have strict IPv4 octets (never ::ffff:)
                val pasvResp = cmd("PASV")
                assertTrue("Invalid PASV reply: $pasvResp", pasvResp.startsWith("227"))
                assertFalse("PASV must never leak IPv4-mapped IPv6", pasvResp.contains("::ffff:", ignoreCase = true))
                val pasvMatch = Regex("""\((\d+),(\d+),(\d+),(\d+),(\d+),(\d+)\)""").find(pasvResp)
                assertNotNull("PASV tuple missing: $pasvResp", pasvMatch)
                val pasvPort = pasvMatch!!.groupValues[5].toInt() * 256 + pasvMatch.groupValues[6].toInt()

                // LIST -la with path argument containing space!
                assertTrue(cmd("LIST -la /Sub Folder").startsWith("150"))
                val listOutput = Socket().use { data ->
                    data.connect(InetSocketAddress("127.0.0.1", pasvPort), 5000)
                    data.getInputStream().bufferedReader(Charsets.UTF_8).readText()
                }
                assertTrue(readResp().startsWith("226"))
                assertTrue("Expected inside.txt in LIST -la /Sub Folder, got:\n$listOutput", listOutput.contains("inside.txt"))
                assertTrue("Expected .hidden.txt with -a flag, got:\n$listOutput", listOutput.contains(".hidden.txt"))

                // EPSV + MLSD
                val epsvResp = cmd("EPSV")
                assertTrue(epsvResp.startsWith("229"))
                val epsvPort = Regex("""\(\|\|\|(\d+)\|\)""").find(epsvResp)!!.groupValues[1].toInt()
                assertTrue(cmd("MLSD").startsWith("150"))
                val mlsdOutput = Socket().use { data ->
                    data.connect(InetSocketAddress("127.0.0.1", epsvPort), 5000)
                    data.getInputStream().bufferedReader(Charsets.UTF_8).readText()
                }
                assertTrue(readResp().startsWith("226"))
                assertTrue("MLSD missing file entry:\n$mlsdOutput", mlsdOutput.contains("type=file;size=16;") && mlsdOutput.contains("hello.txt"))
                assertTrue("MLSD missing dir entry:\n$mlsdOutput", mlsdOutput.contains("type=dir;") && mlsdOutput.contains("Sub Folder"))

                // MLST over control channel
                val mlstResp = cmd("MLST /hello.txt")
                assertTrue(mlstResp.startsWith("250-") && mlstResp.contains("type=file;size=16;"))

                // REST + EPSV + RETR (resume from byte 10 -> "ABCDEF")
                val epsv2 = cmd("EPSV")
                val epsvPort2 = Regex("""\(\|\|\|(\d+)\|\)""").find(epsv2)!!.groupValues[1].toInt()
                assertTrue(cmd("REST 10").startsWith("350"))
                assertTrue(cmd("RETR /hello.txt").startsWith("150"))
                val resumed = Socket().use { data ->
                    data.connect(InetSocketAddress("127.0.0.1", epsvPort2), 5000)
                    data.getInputStream().bufferedReader(Charsets.UTF_8).readText()
                }
                assertTrue(readResp().startsWith("226"))
                assertEquals("ABCDEF", resumed)

                // Active mode (PORT) RETR
                ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { activeListener ->
                    activeListener.soTimeout = 5000
                    val lp = activeListener.localPort
                    assertTrue(cmd("PORT 127,0,0,1,${lp / 256},${lp % 256}").startsWith("200"))
                    assertTrue(cmd("RETR /hello.txt").startsWith("150"))
                    val activePayload = activeListener.accept().use { data ->
                        data.getInputStream().bufferedReader(Charsets.UTF_8).readText()
                    }
                    assertTrue(readResp().startsWith("226"))
                    assertEquals("0123456789ABCDEF", activePayload)
                }

                // APPE append to file
                val epsv3 = cmd("EPSV")
                val epsvPort3 = Regex("""\(\|\|\|(\d+)\|\)""").find(epsv3)!!.groupValues[1].toInt()
                assertTrue(cmd("APPE /hello.txt").startsWith("150"))
                Socket().use { data ->
                    data.connect(InetSocketAddress("127.0.0.1", epsvPort3), 5000)
                    data.getOutputStream().write("!".toByteArray(Charsets.UTF_8))
                    data.getOutputStream().flush()
                }
                assertTrue(readResp().startsWith("226"))
                assertEquals("0123456789ABCDEF!", File(rootDir, "hello.txt").readText())

                // DELE must reject directories (use RMD instead)
                assertTrue(cmd("DELE /Sub Folder").startsWith("550"))
                assertTrue(subDir.exists())

                // RNFR / RNTO rename
                assertTrue(cmd("RNFR /hello.txt").startsWith("350"))
                assertTrue(cmd("RNTO /renamed.txt").startsWith("250"))
                assertTrue(File(rootDir, "renamed.txt").exists())
                assertTrue("onFileSystemChanged should fire on FTP writes", changedDirs.isNotEmpty())

                assertTrue(cmd("QUIT").startsWith("221"))
            }

            // 2. NetworkClients interop when user pastes full "ftp://127.0.0.1:<port>" URL in host field
            val pastedUrlServer = SavedNetworkServer(
                id = "ftp_pasted_url",
                protocol = NetworkProtocol.FTP,
                label = "Local FTP",
                host = "ftp://127.0.0.1:$port",
                port = 21 // overridden by explicit port in pasted URL
            )
            val listRes = NetworkClients.ftpList(pastedUrlServer, "/")
            assertTrue("NetworkClients ftpList with pasted ftp:// URL failed: ${listRes.message}", listRes.success)
            assertTrue(listRes.data!!.any { it.name == "renamed.txt" })

            val uploadSrc = File(workDir, "up.txt").apply { writeText("Uploaded via NetworkClients") }
            val upRes = NetworkClients.ftpUpload(pastedUrlServer, "/Sub Folder", uploadSrc)
            assertTrue("Upload failed: ${upRes.message}", upRes.success)
            assertEquals("Uploaded via NetworkClients", File(subDir, "up.txt").readText())

            // 3. Read-only mode blocks mutations
            server.start(rootDir = rootDir, port = 0, allowAnonymous = true, readOnly = true)
            val roPort = awaitRunningPort(server)
            val roServer = SavedNetworkServer(
                id = "ftp_ro",
                protocol = NetworkProtocol.FTP,
                label = "RO FTP",
                host = "127.0.0.1",
                port = roPort
            )
            assertFalse(NetworkClients.ftpMkdir(roServer, "/ShouldFail").success)
            assertFalse(NetworkClients.ftpDelete(roServer, "/renamed.txt", isDir = false).success)
            assertFalse(NetworkClients.ftpUpload(roServer, "/", uploadSrc).success)
        } finally {
            server.stop()
            scope.cancel()
            rootDir.deleteRecursively()
            workDir.deleteRecursively()
        }
    }

    private suspend fun awaitRunningPort(server: FtpFileServer): Int {
        repeat(60) {
            val st = server.state.value
            if (st.isRunning && st.port > 0) return st.port
            delay(30)
        }
        return 0
    }
}
