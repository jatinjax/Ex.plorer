package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.CloudAccountsRepository
import com.example.data.CloudOAuthHelper
import com.example.data.CloudOAuthLoopbackServer
import com.example.data.CloudResponseParsers
import com.example.data.CloudStorageClient
import com.example.data.FileOperationsHelper
import com.example.data.FileSystemEngine
import com.example.data.SafHelper
import com.example.model.AppPreferences
import com.example.model.CloudAccount
import com.example.model.CloudAuthType
import com.example.model.CloudProvider
import com.example.model.NetworkProtocol
import com.example.model.NodeRef
import com.example.model.PaneSide
import com.example.model.SortBy
import com.example.ui.screens.CloudStorageScreen
import com.example.ui.theme.XPlorerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CloudStorageIntegrationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun repositoryPersistsEncryptedTokensAndValidatesPkceState() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val repo = CloudAccountsRepository(ctx)
        val acc = CloudAccount(
            id = "gd_test_1",
            provider = CloudProvider.GOOGLE_DRIVE,
            authType = CloudAuthType.OAUTH2,
            displayName = "Google Drive (alex@example.com)",
            accountEmail = "alex@example.com",
            accessToken = "ya29.secret_access_token",
            refreshToken = "1//secret_refresh_token",
            expiresAtMs = System.currentTimeMillis() + 3600_000L,
            quotaUsedBytes = 4L * 1024 * 1024 * 1024,
            quotaTotalBytes = 15L * 1024 * 1024 * 1024
        )
        repo.upsertAccount(acc)

        // Reload in a fresh repository instance to verify persistence + decryption
        val reloaded = CloudAccountsRepository(ctx)
        val loaded = reloaded.getAccountById("gd_test_1")
        assertNotNull(loaded)
        assertEquals("ya29.secret_access_token", loaded?.accessToken)
        assertEquals("1//secret_refresh_token", loaded?.refreshToken)
        assertEquals("alex@example.com", loaded?.accountEmail)

        // Verify PKCE S256 & single-use CSRF state validation
        val session = reloaded.createPendingOAuthSession(CloudProvider.DROPBOX)
        assertTrue(session.codeVerifier.length >= 32)
        val challenge = CloudAccountsRepository.computePkceChallengeS256(session.codeVerifier)
        assertTrue(challenge.isNotBlank())
        assertFalse(challenge.contains('='))
        assertNull("Mismatched state must be rejected", reloaded.consumePendingOAuthSession("wrong_state"))

        val session2 = reloaded.createPendingOAuthSession(CloudProvider.ONEDRIVE)
        val consumed = reloaded.consumePendingOAuthSession(session2.state)
        assertNotNull(consumed)
        assertEquals(CloudProvider.ONEDRIVE, consumed?.provider)
        assertNull("State must be single-use", reloaded.consumePendingOAuthSession(session2.state))

        reloaded.removeAccount("gd_test_1")
        assertNull(reloaded.getAccountById("gd_test_1"))

        // Verify encrypted custom OAuth credentials persist and override invalid placeholders
        val validGoogleId = "1234567890-customclient.apps.googleusercontent.com"
        reloaded.saveCustomOAuthCredentials(CloudProvider.GOOGLE_DRIVE, validGoogleId, "GOCSPX-testsecret123")
        val reloadedCreds = CloudAccountsRepository(ctx).getCustomOAuthCredentials(CloudProvider.GOOGLE_DRIVE)
        assertNotNull(reloadedCreds)
        assertEquals(validGoogleId, CloudOAuthHelper.getClientId(CloudProvider.GOOGLE_DRIVE, reloadedCreds))
        assertEquals("GOCSPX-testsecret123", CloudOAuthHelper.getClientSecret(CloudProvider.GOOGLE_DRIVE, reloadedCreds))
        assertTrue(CloudOAuthHelper.isOAuthConfigured(CloudProvider.GOOGLE_DRIVE, reloadedCreds))
        reloaded.clearCustomOAuthCredentials(CloudProvider.GOOGLE_DRIVE)
        assertNull(CloudAccountsRepository(ctx).getCustomOAuthCredentials(CloudProvider.GOOGLE_DRIVE))
    }

    @Test
    fun oauthUrlBuilderAndWebDavUrlValidatorEnforceSecurity() {
        // Placeholder / dummy client IDs like "9870" must be rejected so broken auth URLs are never opened
        assertNotNull(CloudOAuthHelper.validateClientId(CloudProvider.GOOGLE_DRIVE, "9870"))
        assertNotNull(CloudOAuthHelper.validateClientId(CloudProvider.GOOGLE_DRIVE, "YOUR_GOOGLE_DRIVE_CLIENT_ID"))
        assertNotNull(CloudOAuthHelper.validateClientId(CloudProvider.GOOGLE_DRIVE, "not-a-google-client-id"))
        assertNull(CloudOAuthHelper.validateClientId(CloudProvider.GOOGLE_DRIVE, "1234567890-abcdef123456.apps.googleusercontent.com"))
        assertNotNull(CloudOAuthHelper.validateClientId(CloudProvider.ONEDRIVE, "9870"))
        assertNull(CloudOAuthHelper.validateClientId(CloudProvider.ONEDRIVE, "123e4567-e89b-12d3-a456-426614174000"))
        assertNotNull(CloudOAuthHelper.validateClientId(CloudProvider.DROPBOX, "9870"))
        assertNull(CloudOAuthHelper.validateClientId(CloudProvider.DROPBOX, "abc123456789xyz"))

        val loopbackUri = "http://127.0.0.1:43210/oauth2callback"
        val gdUrl = CloudOAuthHelper.buildAuthorizationUrl(
            provider = CloudProvider.GOOGLE_DRIVE,
            state = "state123",
            codeVerifier = "verifier_abc_1234567890_abcdefghijklmnopqrstuvwxyz",
            clientIdOverride = "1234567890-abcdef123456.apps.googleusercontent.com",
            redirectUri = loopbackUri
        )
        assertTrue(gdUrl.startsWith("https://accounts.google.com/o/oauth2/v2/auth?"))
        assertTrue(gdUrl.contains("code_challenge_method=S256"))
        assertTrue(gdUrl.contains("state=state123"))
        assertTrue(gdUrl.contains("redirect_uri=http%3A%2F%2F127.0.0.1%3A43210%2Foauth2callback"))
        assertTrue("Scopes must use RFC 3986 %20 encoding", gdUrl.contains("%20"))

        val odUrl = CloudOAuthHelper.buildAuthorizationUrl(
            provider = CloudProvider.ONEDRIVE,
            state = "st_od",
            codeVerifier = "verifier_abc_1234567890_abcdefghijklmnopqrstuvwxyz",
            clientIdOverride = "123e4567-e89b-12d3-a456-426614174000"
        )
        assertTrue(odUrl.startsWith("https://login.microsoftonline.com/common/oauth2/v2.0/authorize?"))

        val dbxUrl = CloudOAuthHelper.buildAuthorizationUrl(
            provider = CloudProvider.DROPBOX,
            state = "st_dbx",
            codeVerifier = "verifier_abc_1234567890_abcdefghijklmnopqrstuvwxyz",
            clientIdOverride = "dbxAppKey123456"
        )
        assertTrue(dbxUrl.startsWith("https://www.dropbox.com/oauth2/authorize?"))

        val boxUrl = CloudOAuthHelper.buildAuthorizationUrl(
            provider = CloudProvider.BOX,
            state = "st_box",
            codeVerifier = "verifier_abc_1234567890_abcdefghijklmnopqrstuvwxyz",
            clientIdOverride = "boxclientid1234567890abcdef"
        )
        assertTrue(boxUrl.startsWith("https://account.box.com/api/oauth2/authorize?"))

        // WebDAV URL validation: allows HTTPS, blocks dangerous schemes & metadata endpoints
        assertTrue(CloudOAuthHelper.validateWebDavUrl("https://cloud.example.com/remote.php/dav/files/user/").isSuccess)
        assertTrue(CloudOAuthHelper.validateWebDavUrl("http://192.168.1.50:8080/dav", allowLocalHttp = true).isSuccess)
        assertTrue(CloudOAuthHelper.validateWebDavUrl("http://public.example.com/dav", allowLocalHttp = true).isFailure)
        assertTrue(CloudOAuthHelper.validateWebDavUrl("http://169.254.169.254/latest/meta-data/", allowLocalHttp = true).isFailure)
        assertTrue(CloudOAuthHelper.validateWebDavUrl("javascript:alert(1)").isFailure)
        assertTrue(CloudOAuthHelper.validateWebDavUrl("file:///etc/passwd").isFailure)

        // Provisioned firebase-applet-config.json oAuthClientId must auto-enable Google Drive OAuth even when BuildConfig.GOOGLE_DRIVE_CLIENT_ID is invalid ("9870")
        assertTrue(
            "Provisioned Google Drive OAuth Client ID should auto-configure Google Drive",
            CloudOAuthHelper.isOAuthConfigured(CloudProvider.GOOGLE_DRIVE)
        )
        assertTrue(
            CloudOAuthHelper.getClientId(CloudProvider.GOOGLE_DRIVE).endsWith(".apps.googleusercontent.com")
        )

        val gdImplicitUrl = CloudOAuthHelper.buildAuthorizationUrl(
            provider = CloudProvider.GOOGLE_DRIVE,
            state = "state_imp",
            codeVerifier = "verifier_abc_1234567890_abcdefghijklmnopqrstuvwxyz",
            redirectUri = loopbackUri,
            useImplicitToken = true
        )
        assertTrue(gdImplicitUrl.contains("response_type=token"))
        assertFalse(gdImplicitUrl.contains("access_type=offline"))

        // Path traversal sanitization
        assertEquals("cloud_file", CloudOAuthHelper.sanitizeCloudName("../../etc/passwd"))
        assertEquals("report.pdf", CloudOAuthHelper.sanitizeCloudName("report.pdf"))
    }

    @Test
    fun loopbackOAuthServerReceivesGoogleDriveCodeAndState() {
        val latch = java.util.concurrent.CountDownLatch(1)
        var capturedCode: String? = null
        var capturedState: String? = null
        val server = CloudOAuthLoopbackServer(preferredPort = 0) { uri ->
            capturedCode = uri.getQueryParameter("code")
            capturedState = uri.getQueryParameter("state")
            latch.countDown()
        }
        server.start()
        try {
            assertTrue(server.redirectUri.startsWith("http://127.0.0.1:"))
            assertTrue(server.redirectUri.endsWith("/oauth2callback"))
            val url = java.net.URL("${server.redirectUri}?code=4%2F0AfJohTestCode&state=csrf_state_99")
            val conn = (url.openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
            }
            val code = conn.responseCode
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()

            assertEquals(200, code)
            assertTrue(body.contains("com.ex.plorer://oauth2callback?loopback=1"))
            assertTrue(latch.await(5, java.util.concurrent.TimeUnit.SECONDS))
            assertEquals("4/0AfJohTestCode", capturedCode)
            assertEquals("csrf_state_99", capturedState)
        } finally {
            server.stop()
        }

        // Verify implicit #fragment bridge receives access_token & state on /oauth2callback/fragment
        val tokenLatch = java.util.concurrent.CountDownLatch(1)
        var capturedToken: String? = null
        var capturedTokenState: String? = null
        val server2 = CloudOAuthLoopbackServer(preferredPort = 0) { uri ->
            capturedToken = uri.getQueryParameter("access_token")
            capturedTokenState = uri.getQueryParameter("state")
            tokenLatch.countDown()
        }
        server2.start()
        try {
            val bridgeConn = (java.net.URL(server2.redirectUri).openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
            }
            assertEquals(200, bridgeConn.responseCode)
            val bridgeHtml = bridgeConn.inputStream.bufferedReader().use { it.readText() }
            bridgeConn.disconnect()
            assertTrue(bridgeHtml.contains("/oauth2callback/fragment?"))

            val fragUrl = java.net.URL("${server2.redirectUri}/fragment?access_token=ya29.direct_tok&expires_in=3599&state=st_frag")
            val fragConn = (fragUrl.openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
            }
            assertEquals(200, fragConn.responseCode)
            fragConn.disconnect()
            assertTrue(tokenLatch.await(5, java.util.concurrent.TimeUnit.SECONDS))
            assertEquals("ya29.direct_tok", capturedToken)
            assertEquals("st_frag", capturedTokenState)
        } finally {
            server2.stop()
        }
    }

    @Test
    fun parsersHandleAllSixCloudRestProviders() {
        val gd = CloudResponseParsers.parseGoogleDriveFiles(
            """{"files":[{"id":"f1","name":"Work","mimeType":"application/vnd.google-apps.folder"},{"id":"f2","name":"Notes","mimeType":"application/vnd.google-apps.document","modifiedTime":"2025-05-01T10:00:00Z"}]}""",
            "acc1",
            "root"
        )
        assertEquals(2, gd.size)
        assertTrue(gd[0].isDirectory)
        assertEquals("Notes.docx", gd[1].name)

        val od = CloudResponseParsers.parseOneDriveItems(
            """{"value":[{"id":"od1","name":"Photos","folder":{"childCount":3}},{"id":"od2","name":"budget.xlsx","size":4096,"file":{"mimeType":"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"}}]}""",
            "acc2",
            "root"
        )
        assertEquals(2, od.size)
        assertTrue(od[0].isDirectory)
        assertEquals(4096L, od[1].sizeBytes)

        val dbx = CloudResponseParsers.parseDropboxEntries(
            """{"entries":[{".tag":"folder","name":"Projects","path_display":"/Projects","id":"id:1"},{".tag":"file","name":"readme.md","path_display":"/readme.md","id":"id:2","size":512}]}""",
            "acc3",
            ""
        )
        assertEquals(2, dbx.size)
        assertTrue(dbx[0].isDirectory)
        assertEquals("/readme.md", dbx[1].remotePath)

        val box = CloudResponseParsers.parseBoxItems(
            """{"entries":[{"type":"folder","id":"101","name":"Archive"},{"type":"file","id":"202","name":"contract.pdf","size":12345}]}""",
            "acc4",
            "0"
        )
        assertEquals(2, box.size)
        assertEquals("Archive", box[0].name)
        assertEquals("contract.pdf", box[1].name)

        val pc = CloudResponseParsers.parsePCloudEntries(
            """{"metadata":{"contents":[{"isfolder":true,"folderid":55,"name":"Music","path":"/Music"},{"isfolder":false,"fileid":77,"name":"song.mp3","path":"/song.mp3","size":9000}]}}""",
            "acc5",
            "0"
        )
        assertEquals(2, pc.size)
        assertEquals("55", pc[0].remoteId)
        assertEquals("77", pc[1].remoteId)

        val yd = CloudResponseParsers.parseYandexDiskItems(
            """{"_embedded":{"items":[{"type":"dir","name":"Docs","path":"disk:/Docs"},{"type":"file","name":"slide.pptx","path":"disk:/slide.pptx","size":2048}]}}""",
            "acc6",
            "disk:/"
        )
        assertEquals(2, yd.size)
        assertTrue(yd[0].isDirectory)
        assertEquals("disk:/slide.pptx", yd[1].remotePath)
    }

    @Test
    fun loggedInCloudAccountExpandsNestedFoldersAndFilesInTreeView() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val running = AtomicBoolean(true)
        val serverSocket = ServerSocket(0)
        val port = serverSocket.localPort
        val pool = Executors.newCachedThreadPool()

        pool.execute {
            while (running.get()) {
                val sock = runCatching { serverSocket.accept() }.getOrNull() ?: break
                pool.execute {
                    sock.use { s ->
                        val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                        val reqLine = reader.readLine() ?: return@use
                        var contentLen = 0
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                            if (line.startsWith("Content-Length:", ignoreCase = true)) {
                                contentLen = line.substringAfter(':').trim().toIntOrNull() ?: 0
                            }
                        }
                        if (contentLen > 0) {
                            val chars = CharArray(contentLen)
                            reader.read(chars)
                        }
                        val parts = reqLine.split(' ')
                        val method = parts.getOrNull(0).orEmpty()
                        val path = parts.getOrNull(1).orEmpty()
                        val out = s.getOutputStream()

                        if (method == "PROPFIND" && (path == "/dav/" || path == "/dav")) {
                            val xml = """<?xml version="1.0" encoding="utf-8"?>
                                <d:multistatus xmlns:d="DAV:">
                                  <d:response><d:href>/dav/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>
                                  <d:response><d:href>/dav/Documents/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>
                                  <d:response><d:href>/dav/welcome.txt</d:href><d:propstat><d:prop><d:resourcetype/><d:getcontentlength>18</d:getcontentlength></d:prop></d:propstat></d:response>
                                </d:multistatus>""".trimIndent()
                            val bytes = xml.toByteArray(Charsets.UTF_8)
                            out.write("HTTP/1.1 207 Multi-Status\r\nContent-Type: application/xml\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                            out.write(bytes)
                        } else if (method == "PROPFIND" && path.startsWith("/dav/Documents")) {
                            val xml = """<?xml version="1.0" encoding="utf-8"?>
                                <d:multistatus xmlns:d="DAV:">
                                  <d:response><d:href>/dav/Documents/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>
                                  <d:response><d:href>/dav/Documents/Q4_Plan.pdf</d:href><d:propstat><d:prop><d:resourcetype/><d:getcontentlength>4096</d:getcontentlength></d:prop></d:propstat></d:response>
                                </d:multistatus>""".trimIndent()
                            val bytes = xml.toByteArray(Charsets.UTF_8)
                            out.write("HTTP/1.1 207 Multi-Status\r\nContent-Type: application/xml\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                            out.write(bytes)
                        } else if (method == "GET" && path == "/dav/welcome.txt") {
                            val bytes = "Hello Cloud Tree!!".toByteArray(Charsets.UTF_8)
                            out.write("HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                            out.write(bytes)
                        } else {
                            out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                        }
                        out.flush()
                    }
                }
            }
        }

        try {
            val repo = CloudAccountsRepository(ctx)
            val account = CloudAccount(
                id = "cloud_tree_test",
                provider = CloudProvider.NEXTCLOUD_WEBDAV,
                authType = CloudAuthType.WEBDAV,
                displayName = "My Nextcloud",
                endpointUrl = "http://127.0.0.1:$port/dav",
                username = "tester",
                password = "secret"
            )
            repo.upsertAccount(account)

            val client = CloudStorageClient(ctx, repo, SafHelper(ctx))
            val engine = FileSystemEngine(
                context = ctx,
                cloudAccountsProvider = { repo.accounts.value },
                cloudClient = client
            )
            val ops = FileOperationsHelper(ctx, engine, client)

            val webSectionId = NodeRef.NetworkSection(NetworkProtocol.WEBDAV).stableId
            val accRootId = NodeRef.CloudAccountRoot(account.id, account.provider).stableId
            val docsItemId = NodeRef.CloudItem(
                accountId = account.id,
                provider = account.provider,
                remoteId = "/Documents",
                remotePath = "/Documents",
                displayName = "Documents",
                isDirectory = true
            ).stableId

            val tree = engine.buildFlattenedTree(
                rootRef = NodeRef.VirtualRoot,
                expandedIds = setOf(webSectionId, accRootId, docsItemId),
                selectedIds = emptySet(),
                prefs = AppPreferences(),
                sortBy = SortBy.NAME,
                sortAscending = true,
                filterQuery = "",
                paneSide = PaneSide.RIGHT
            )

            val webRow = tree.firstOrNull { it.name == "Web storage" }
            val accRow = tree.firstOrNull { it.name == "My Nextcloud" }
            val docsRow = tree.firstOrNull { it.name == "Documents" }
            val pdfRow = tree.firstOrNull { it.name == "Q4_Plan.pdf" }
            val txtRow = tree.firstOrNull { it.name == "welcome.txt" }

            assertNotNull("Web storage section must appear in Right pane", webRow)
            assertNotNull("Logged-in cloud account must appear under Web storage", accRow)
            assertEquals(1, accRow?.depth)
            assertTrue("Cloud account row must be expandable in tree", accRow?.isExpandable == true)

            assertNotNull("Cloud subfolder must expand under cloud account", docsRow)
            assertEquals(2, docsRow?.depth)

            assertNotNull("Nested file inside cloud subfolder must expand in tree", pdfRow)
            assertEquals(3, pdfRow?.depth)

            assertNotNull("Root cloud file must appear in tree", txtRow)
            assertEquals(2, txtRow?.depth)

            // Verify downloading cloud file to local storage works end-to-end
            val localDest = File(ctx.cacheDir, "cloud_dl_test_${System.nanoTime()}").apply { mkdirs() }
            try {
                val downloaded = ops.copyNodeTo(txtRow!!.nodeRef, NodeRef.LocalFile(localDest.absolutePath), txtRow.name)
                assertTrue("Cloud file download to local folder must succeed", downloaded)
                assertEquals("Hello Cloud Tree!!", File(localDest, "welcome.txt").readText())
            } finally {
                localDest.deleteRecursively()
            }

            repo.removeAccount(account.id)
        } finally {
            running.set(false)
            runCatching { serverSocket.close() }
            pool.shutdownNow()
        }
    }

    @Test
    fun cloudStorageScreenRendersAllProvidersAndConnectedAccountActions() {
        var browsedId: String? = null
        var safRequestedProvider: CloudProvider? = null
        val sampleAcc = CloudAccount(
            id = "acc_demo_1",
            provider = CloudProvider.GOOGLE_DRIVE,
            authType = CloudAuthType.OAUTH2,
            displayName = "Google Drive (user@example.com)",
            accountEmail = "user@example.com",
            quotaUsedBytes = 2L * 1024 * 1024 * 1024,
            quotaTotalBytes = 15L * 1024 * 1024 * 1024
        )

        composeRule.setContent {
            XPlorerTheme {
                CloudStorageScreen(
                    accounts = listOf(sampleAcc),
                    onStartOAuth = { _, _ -> },
                    onLinkViaSafProvider = { safRequestedProvider = it },
                    onConnectWebDav = { _, _, _, _, _, _ -> },
                    onBrowseAccountInTree = { browsedId = it },
                    onRefreshAccount = {},
                    onDisconnectAccount = {},
                    onClose = {}
                )
            }
        }

        composeRule.onNodeWithText("Connected Accounts").assertIsDisplayed()
        composeRule.onNodeWithTag("cloud_browse_tree_acc_demo_1").performClick()
        assertEquals("acc_demo_1", browsedId)

        // Select JioCloud and verify Android provider + WebDAV gateway options are shown
        composeRule.onNodeWithTag("cloud_storage_list")
            .performScrollToNode(hasTestTag("cloud_provider_jiocloud"))
        composeRule.onNodeWithTag("cloud_provider_jiocloud").performClick()

        composeRule.onNodeWithTag("cloud_storage_list")
            .performScrollToNode(hasTestTag("cloud_saf_link_btn"))
        composeRule.onNodeWithTag("cloud_saf_link_btn").performClick()
        assertEquals(CloudProvider.JIOCLOUD, safRequestedProvider)

        // Select Nextcloud / WebDAV and verify URL field is displayed
        composeRule.onNodeWithTag("cloud_storage_list")
            .performScrollToNode(hasTestTag("cloud_provider_nextcloud_webdav"))
        composeRule.onNodeWithTag("cloud_provider_nextcloud_webdav").performClick()

        composeRule.onNodeWithTag("cloud_storage_list")
            .performScrollToNode(hasTestTag("cloud_webdav_url_input"))
        composeRule.onNodeWithTag("cloud_webdav_url_input").assertIsDisplayed()
    }
}
