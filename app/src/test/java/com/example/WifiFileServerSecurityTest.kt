package com.example

import com.example.data.WifiFileServer
import com.example.data.WifiSecurityConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.util.Base64

class WifiFileServerSecurityTest {

    private suspend fun awaitPort(server: WifiFileServer): Int {
        for (i in 0 until 60) {
            if (server.state.value.isRunning && server.state.value.port > 0) {
                return server.state.value.port
            }
            delay(30)
        }
        return 0
    }

    @Test
    fun pinAuth_basicAuth_readOnly_privateVault_and_bruteForceLockout() = runBlocking {
        val rootDir = Files.createTempDirectory("wifi_sec_test").toFile()
        val sampleFile = File(rootDir, "hello.txt").apply { writeText("secret-lan-file") }
        val vaultDir = File(rootDir, ".xplorer_vault").apply { mkdirs() }
        File(vaultDir, "locked.txt").writeText("must-never-expose")

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = WifiFileServer(scope, context = null)
        try {
            server.start(
                rootOrFile = rootDir,
                port = 0,
                security = WifiSecurityConfig(
                    requireAuth = true,
                    passcode = "739204",
                    readOnly = true,
                    requireApproval = false,
                    requireHttps = false,
                    autoStopMinutes = 15
                )
            )
            val port = awaitPort(server)
            assertTrue("Server should bind ephemeral port", port > 0)

            // 1. Unauthenticated GET / returns 401 login page and does not leak files
            val unauthConn = URL("http://127.0.0.1:$port/").openConnection() as HttpURLConnection
            assertEquals(401, unauthConn.responseCode)
            val loginHtml = unauthConn.errorStream.bufferedReader().readText()
            assertTrue(loginHtml.contains("Protected Wi-Fi Share"))
            assertFalse(loginHtml.contains("hello.txt"))

            // 2. Unauthenticated /api/list returns 401
            val unauthApi = URL("http://127.0.0.1:$port/api/list").openConnection() as HttpURLConnection
            assertEquals(401, unauthApi.responseCode)

            // 3. Authenticated Basic Auth can read files
            val validAuth = "Basic " + Base64.getEncoder().encodeToString("explorer:739204".toByteArray())
            val authConn = (URL("http://127.0.0.1:$port/hello.txt").openConnection() as HttpURLConnection).apply {
                setRequestProperty("Authorization", validAuth)
            }
            assertEquals(200, authConn.responseCode)
            assertEquals("secret-lan-file", authConn.inputStream.bufferedReader().readText())

            // 4. Private .xplorer_vault path is blocked even when authenticated
            val vaultConn = (URL("http://127.0.0.1:$port/.xplorer_vault/locked.txt").openConnection() as HttpURLConnection).apply {
                setRequestProperty("Authorization", validAuth)
            }
            assertEquals(403, vaultConn.responseCode)

            // 5. Read-Only mode blocks /api/mkdir and /api/delete server-side
            val mkdirConn = (URL("http://127.0.0.1:$port/api/mkdir?path=&name=NewDir").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Authorization", validAuth)
            }
            assertEquals(403, mkdirConn.responseCode)
            assertFalse(File(rootDir, "NewDir").exists())

            val deleteConn = (URL("http://127.0.0.1:$port/api/delete?path=hello.txt").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Authorization", validAuth)
            }
            assertEquals(403, deleteConn.responseCode)
            assertTrue(sampleFile.exists())

            // 6. Browser form login issues HttpOnly session cookie
            val loginPost = (URL("http://127.0.0.1:$port/_auth").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                instanceFollowRedirects = false
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            }
            loginPost.outputStream.use { it.write("passcode=739204&next=/".toByteArray()) }
            assertEquals(303, loginPost.responseCode)
            val setCookie = loginPost.getHeaderField("Set-Cookie")
            assertNotNull(setCookie)
            assertTrue(setCookie.contains("HttpOnly"))
            assertTrue(setCookie.contains("SameSite=Strict"))
            val cookiePair = setCookie.substringBefore(';')

            val cookieFileConn = (URL("http://127.0.0.1:$port/hello.txt").openConnection() as HttpURLConnection).apply {
                setRequestProperty("Cookie", cookiePair)
            }
            assertEquals(200, cookieFileConn.responseCode)

            // 7. Rotating PIN invalidates existing browser sessions immediately
            val rotatedPin = server.rotatePasscode()
            assertTrue(rotatedPin.length == 6)
            val staleCookieConn = (URL("http://127.0.0.1:$port/hello.txt").openConnection() as HttpURLConnection).apply {
                setRequestProperty("Cookie", cookiePair)
            }
            assertEquals(401, staleCookieConn.responseCode)

            // 8. Brute-force protection locks IP on 5th failed attempt (429 Too Many Requests)
            val badAuth = "Basic " + Base64.getEncoder().encodeToString("explorer:000000".toByteArray())
            var lastCode = 0
            for (attempt in 1..5) {
                val c = (URL("http://127.0.0.1:$port/api/list").openConnection() as HttpURLConnection).apply {
                    setRequestProperty("Authorization", badAuth)
                }
                lastCode = c.responseCode
            }
            assertEquals(429, lastCode)
        } finally {
            server.stop()
            rootDir.deleteRecursively()
        }
    }

    @Test
    fun deviceApprovalGate_approveAndBlockFlow() = runBlocking {
        val rootDir = Files.createTempDirectory("wifi_approval_test").toFile()
        File(rootDir, "readme.txt").writeText("approved-only")

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = WifiFileServer(scope, context = null)
        try {
            server.start(
                rootOrFile = rootDir,
                port = 0,
                security = WifiSecurityConfig(
                    requireAuth = false,
                    readOnly = true,
                    requireApproval = true
                )
            )
            val port = awaitPort(server)
            assertTrue(port > 0)

            // First connection is held pending approval (403)
            val pendingConn = URL("http://127.0.0.1:$port/api/list").openConnection() as HttpURLConnection
            assertEquals(403, pendingConn.responseCode)
            assertTrue(server.state.value.pendingApprovals.any { it.ip == "127.0.0.1" })

            // Host approves IP -> now allowed (200)
            server.approveClient("127.0.0.1")
            val okConn = URL("http://127.0.0.1:$port/readme.txt").openConnection() as HttpURLConnection
            assertEquals(200, okConn.responseCode)
            assertEquals("approved-only", okConn.inputStream.bufferedReader().readText())

            // Host blocks IP -> immediately rejected (403)
            server.blockClient("127.0.0.1")
            val blockedConn = URL("http://127.0.0.1:$port/readme.txt").openConnection() as HttpURLConnection
            assertEquals(403, blockedConn.responseCode)
        } finally {
            server.stop()
            rootDir.deleteRecursively()
        }
    }
}
