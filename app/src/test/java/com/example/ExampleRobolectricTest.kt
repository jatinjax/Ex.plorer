package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.FileOperationsHelper
import com.example.data.FileSystemEngine
import com.example.model.NodeRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name and package match Ex plorer release identity`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Ex.plorer", appName)
        assertEquals("com.ex.plorer", context.packageName)
    }

    @Test
    fun `file operations copy delete trash and restore work`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = FileSystemEngine(context)
        val ops = FileOperationsHelper(context, engine)

        val srcDir = File(context.filesDir, "unit_src").apply { mkdirs() }
        val dstDir = File(context.filesDir, "unit_dst").apply { mkdirs() }
        val sample = File(srcDir, "hello.txt").apply { writeText("xplorer test") }

        val copied = ops.copyNodeTo(NodeRef.LocalFile(sample.absolutePath), NodeRef.LocalFile(dstDir.absolutePath))
        assertTrue(copied)
        val copiedFile = File(dstDir, "hello.txt")
        assertTrue(copiedFile.exists())
        assertEquals("xplorer test", copiedFile.readText())

        val trashed = ops.deleteNode(NodeRef.LocalFile(copiedFile.absolutePath), useRecycleBin = true)
        assertTrue(trashed)
        assertTrue(!copiedFile.exists())

        val trashEntries = ops.loadTrashEntries()
        assertTrue(trashEntries.any { it.originalName == "hello.txt" })
        val entry = trashEntries.first { it.originalName == "hello.txt" }
        assertTrue(ops.restoreFromTrash(entry))
        assertTrue(copiedFile.exists())

        srcDir.deleteRecursively()
        dstDir.deleteRecursively()
        ops.emptyTrash()
    }

    @Test
    fun `virtual root contains X-plore classic entries`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = FileSystemEngine(context)
        val prefs = com.example.model.AppPreferences()

        // Main Screen (Left Pane - Screenshot 1)
        val leftItems = engine.listChildrenForRef(
            ref = NodeRef.VirtualRoot,
            prefs = prefs,
            sortBy = com.example.model.SortBy.NAME,
            sortAscending = true,
            filterQuery = "",
            paneSide = com.example.model.PaneSide.LEFT
        )
        val leftNames = leftItems.map { it.name }
        assertTrue(leftNames.contains("Internal shared storage"))
        assertTrue(leftNames.contains("Recent files"))
        assertTrue(leftNames.contains("App manager"))
        assertTrue(leftNames.contains("Show"))
        assertTrue(!leftNames.contains("LAN"))

        // Other Screen (Right Pane - Screenshot 2)
        val rightItems = engine.listChildrenForRef(
            ref = NodeRef.VirtualRoot,
            prefs = prefs,
            sortBy = com.example.model.SortBy.NAME,
            sortAscending = true,
            filterQuery = "",
            paneSide = com.example.model.PaneSide.RIGHT
        )
        val rightNames = rightItems.map { it.name }
        assertTrue(rightNames.contains("Internal shared storage"))
        assertTrue(rightNames.contains("LAN"))
        assertTrue(rightNames.contains("FTP"))
        assertTrue(rightNames.contains("Web storage"))
        assertTrue(rightNames.contains("SSH File Transfer"))
        assertTrue(rightNames.contains("WiFi file sharing"))
        assertTrue(rightNames.contains("DLNA"))
        assertTrue(rightNames.contains("Vault"))
        assertTrue(rightNames.contains("Show"))
        assertTrue(!rightNames.contains("Recent files"))
        assertTrue(!rightNames.contains("App manager"))

        val showItems = engine.listChildrenForRef(
            ref = NodeRef.ShowSection,
            prefs = prefs,
            sortBy = com.example.model.SortBy.NAME,
            sortAscending = true,
            filterQuery = ""
        ).map { it.name }
        assertTrue(showItems.contains("Recent files"))
        assertTrue(showItems.contains("App manager"))
        assertEquals(com.example.model.ThemeMode.XPLORE_SAGE, prefs.themeMode)
        assertEquals(1.0f, prefs.resolutionScale, 0.001f)
    }

    @Test
    fun `preferences repository persists resolution scale and layout mode`() = kotlinx.coroutines.test.runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = com.example.data.PreferencesRepository(context)
        repo.setResolutionScale(0.85f)
        repo.setPaneLayoutMode(com.example.model.PaneLayoutMode.SIDE_BY_SIDE)
        var captured: com.example.model.AppPreferences? = null
        kotlinx.coroutines.flow.FlowCollector<com.example.model.AppPreferences> { value ->
            captured = value
            throw kotlinx.coroutines.CancellationException()
        }.let { collector ->
            runCatching { repo.preferences.collect(collector) }
        }
        assertEquals(0.85f, captured!!.resolutionScale, 0.001f)
        assertEquals(com.example.model.PaneLayoutMode.SIDE_BY_SIDE, captured!!.paneLayoutMode)
    }

    @Test
    fun `localsend engine loopback prepare upload and save file succeeds`(): Unit = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val safHelper = com.example.data.SafHelper(context)
        val repo = com.example.data.LocalSendRepository(context)
        repo.updateSettings {
            it.copy(
                port = 0,
                quickSave = com.example.model.QuickSaveMode.ON,
                pin = "",
                saveHistory = true
            )
        }
        val scope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
        )
        val engine = com.example.data.LocalSendEngine(context, repo, safHelper, scope)
        try {
            engine.startServer()
            var port = 0
            for (attempt in 0 until 40) {
                if (engine.isServerRunning.value && engine.actualPort.value > 0) {
                    port = engine.actualPort.value
                    break
                }
                kotlinx.coroutines.delay(50)
            }
            assertTrue("LocalSend server should start", port > 0)

            val infoConn = java.net.URL("http://127.0.0.1:$port/api/localsend/v2/info").openConnection() as java.net.HttpURLConnection
            assertEquals(200, infoConn.responseCode)
            val infoBody = infoConn.inputStream.bufferedReader().readText()
            assertTrue(infoBody.contains(repo.settings.value.alias))

            val payload = "LocalSend loopback payload!".toByteArray(Charsets.UTF_8)
            val prepareBody = org.json.JSONObject().apply {
                put("info", org.json.JSONObject().apply {
                    put("alias", "Test Peer")
                    put("version", "2.1")
                    put("deviceModel", "UnitTest")
                    put("deviceType", "mobile")
                    put("fingerprint", "peerfp123")
                    put("port", port)
                    put("protocol", "http")
                })
                put("files", org.json.JSONObject().apply {
                    put("file1", org.json.JSONObject().apply {
                        put("id", "file1")
                        put("fileName", "loopback_note.txt")
                        put("size", payload.size)
                        put("fileType", "text/plain")
                    })
                })
            }.toString()

            val prepConn = (java.net.URL("http://127.0.0.1:$port/api/localsend/v2/prepare-upload").openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                outputStream.use { it.write(prepareBody.toByteArray()) }
            }
            assertEquals(200, prepConn.responseCode)
            val prepJson = org.json.JSONObject(prepConn.inputStream.bufferedReader().readText())
            val sessionId = prepJson.getString("sessionId")
            val token = prepJson.getJSONObject("files").getString("file1")

            val upConn = (java.net.URL("http://127.0.0.1:$port/api/localsend/v2/upload?sessionId=$sessionId&fileId=file1&token=$token").openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/octet-stream")
                outputStream.use { it.write(payload) }
            }
            assertEquals(200, upConn.responseCode)

            val savedFile = File(engine.defaultReceiveDir, "loopback_note.txt")
            assertTrue("Saved file should exist", savedFile.exists())
            assertEquals("LocalSend loopback payload!", savedFile.readText())
            assertTrue(repo.history.value.any { it.peerAlias == "Test Peer" && it.fileSummary == "loopback_note.txt" })

            savedFile.delete()
        } finally {
            engine.stopServer()
            engine.stopDiscoveryListener()
        }
        Unit
    }

    @Test
    fun `localsend https tls loopback upload and fingerprint pinning succeed`(): Unit = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val safHelper = com.example.data.SafHelper(context)
        val repo = com.example.data.LocalSendRepository(context)
        repo.updateSettings {
            it.copy(
                port = 0,
                useHttps = true,
                quickSave = com.example.model.QuickSaveMode.ON,
                pin = "",
                saveHistory = true
            )
        }
        val scope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
        )
        val engine = com.example.data.LocalSendEngine(context, repo, safHelper, scope)
        try {
            engine.startServer()
            var port = 0
            for (attempt in 0 until 60) {
                if (engine.isServerRunning.value && engine.actualPort.value > 0) {
                    port = engine.actualPort.value
                    break
                }
                kotlinx.coroutines.delay(50)
            }
            assertTrue("LocalSend HTTPS server should start", port > 0)

            val expectedFp = engine.activeFingerprint
            assertEquals(64, expectedFp.length)

            // 1. HTTPS GET /info with matching SHA-256 fingerprint succeeds
            val infoConn = (java.net.URL("https://127.0.0.1:$port/api/localsend/v2/info").openConnection() as javax.net.ssl.HttpsURLConnection).apply {
                sslSocketFactory = com.example.data.LocalSendTlsHelper.createPeerSslContext(expectedFp).socketFactory
                hostnameVerifier = com.example.data.LocalSendTlsHelper.createPeerHostnameVerifier("127.0.0.1")
            }
            assertEquals(200, infoConn.responseCode)
            val infoJson = org.json.JSONObject(infoConn.inputStream.bufferedReader().readText())
            assertEquals("https", infoJson.getString("protocol"))
            assertEquals(expectedFp, infoJson.getString("fingerprint"))
            infoConn.disconnect()

            // 2. HTTPS GET /info with WRONG SHA-256 fingerprint must be rejected by TrustManager
            val wrongFp = "0".repeat(64)
            val rejected = runCatching {
                val badConn = (java.net.URL("https://127.0.0.1:$port/api/localsend/v2/info").openConnection() as javax.net.ssl.HttpsURLConnection).apply {
                    sslSocketFactory = com.example.data.LocalSendTlsHelper.createPeerSslContext(wrongFp).socketFactory
                    hostnameVerifier = com.example.data.LocalSendTlsHelper.createPeerHostnameVerifier("127.0.0.1")
                }
                badConn.responseCode
            }.isFailure
            assertTrue("Mismatched SHA-256 fingerprint must fail TLS handshake", rejected)

            // 3. Full HTTPS prepare-upload + upload roundtrip on the same dual-mode port
            val payload = "Encrypted LocalSend HTTPS payload!".toByteArray(Charsets.UTF_8)
            val prepareBody = org.json.JSONObject().apply {
                put("info", org.json.JSONObject().apply {
                    put("alias", "HTTPS Peer")
                    put("version", "2.1")
                    put("deviceModel", "Desktop")
                    put("deviceType", "desktop")
                    put("fingerprint", "peer_https_fp")
                    put("port", port)
                    put("protocol", "https")
                })
                put("files", org.json.JSONObject().apply {
                    put("f_tls", org.json.JSONObject().apply {
                        put("id", "f_tls")
                        put("fileName", "https_note.txt")
                        put("size", payload.size)
                        put("fileType", "text/plain")
                    })
                })
            }.toString()

            val prepConn = (java.net.URL("https://127.0.0.1:$port/api/localsend/v2/prepare-upload").openConnection() as javax.net.ssl.HttpsURLConnection).apply {
                sslSocketFactory = com.example.data.LocalSendTlsHelper.createPeerSslContext(expectedFp).socketFactory
                hostnameVerifier = com.example.data.LocalSendTlsHelper.createPeerHostnameVerifier("127.0.0.1")
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                outputStream.use { it.write(prepareBody.toByteArray()) }
            }
            assertEquals(200, prepConn.responseCode)
            val prepJson = org.json.JSONObject(prepConn.inputStream.bufferedReader().readText())
            val sessionId = prepJson.getString("sessionId")
            val token = prepJson.getJSONObject("files").getString("f_tls")
            prepConn.disconnect()

            val upConn = (java.net.URL("https://127.0.0.1:$port/api/localsend/v2/upload?sessionId=$sessionId&fileId=f_tls&token=$token").openConnection() as javax.net.ssl.HttpsURLConnection).apply {
                sslSocketFactory = com.example.data.LocalSendTlsHelper.createPeerSslContext(expectedFp).socketFactory
                hostnameVerifier = com.example.data.LocalSendTlsHelper.createPeerHostnameVerifier("127.0.0.1")
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/octet-stream")
                outputStream.use { it.write(payload) }
            }
            assertEquals(200, upConn.responseCode)
            upConn.disconnect()

            val savedFile = File(engine.defaultReceiveDir, "https_note.txt")
            assertTrue("HTTPS received file should exist", savedFile.exists())
            assertEquals("Encrypted LocalSend HTTPS payload!", savedFile.readText())
            savedFile.delete()
        } finally {
            engine.stopServer()
            engine.stopDiscoveryListener()
        }
        Unit
    }

    @Test
    fun `file operations reject copying directory into itself or child and flag truncated text`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = FileSystemEngine(context)
        val ops = FileOperationsHelper(context, engine)

        val parentDir = File(context.filesDir, "self_copy_parent").apply { mkdirs() }
        val childDir = File(parentDir, "nested").apply { mkdirs() }
        val bigFile = File(parentDir, "big.txt").apply { writeText("A".repeat(256)) }

        try {
            assertTrue(!ops.copyNodeTo(NodeRef.LocalFile(parentDir.absolutePath), NodeRef.LocalFile(parentDir.absolutePath)))
            assertTrue(!ops.copyNodeTo(NodeRef.LocalFile(parentDir.absolutePath), NodeRef.LocalFile(childDir.absolutePath)))

            val (partial, truncated) = ops.readTextContentWithInfo(NodeRef.LocalFile(bigFile.absolutePath), maxBytes = 64)
            assertEquals(64, partial.length)
            assertTrue(truncated)

            val (full, notTruncated) = ops.readTextContentWithInfo(NodeRef.LocalFile(bigFile.absolutePath), maxBytes = 512)
            assertEquals(256, full.length)
            assertTrue(!notTruncated)
        } finally {
            parentDir.deleteRecursively()
        }
    }

    @Test
    fun `wifi file server blocks sibling prefix traversal and rejects oversized upload`(): Unit = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val rootDir = File(context.filesDir, "wifi_share_root").apply { mkdirs() }
        val siblingDir = File(context.filesDir, "wifi_share_root_secret").apply { mkdirs() }
        File(siblingDir, "secret.txt").writeText("top secret")
        File(rootDir, "public.txt").writeText("hello wifi")

        val scope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
        )
        val server = com.example.data.WifiFileServer(scope)
        try {
            server.start(rootDir, port = 0)
            var url = ""
            for (i in 0 until 40) {
                if (server.state.value.isRunning && server.state.value.url.isNotEmpty()) {
                    url = server.state.value.url
                    break
                }
                kotlinx.coroutines.delay(50)
            }
            assertTrue(url.isNotEmpty())

            val port = url.substringAfterLast(':').toInt()
            // Attempt sibling directory traversal via raw socket to avoid client path normalization
            java.net.Socket("127.0.0.1", port).use { sock ->
                sock.getOutputStream().write("GET /../wifi_share_root_secret/secret.txt HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n".toByteArray())
                sock.getOutputStream().flush()
                val statusLine = sock.getInputStream().bufferedReader().readLine()
                assertTrue("Expected 403 Forbidden, got $statusLine", statusLine.contains("403"))
            }

            // Oversized upload Content-Length must return 413 instead of allocating buffer
            java.net.Socket("127.0.0.1", port).use { sock ->
                sock.getOutputStream().write(
                    ("POST / HTTP/1.1\r\nHost: 127.0.0.1\r\nContent-Type: multipart/form-data; boundary=abc\r\n" +
                        "Content-Length: 99999999\r\n\r\n").toByteArray()
                )
                sock.getOutputStream().flush()
                val statusLine = sock.getInputStream().bufferedReader().readLine()
                assertTrue("Expected 413 Payload Too Large, got $statusLine", statusLine.contains("413"))
            }
        } finally {
            server.stop()
            rootDir.deleteRecursively()
            siblingDir.deleteRecursively()
        }
        Unit
    }

    @Test
    fun `localsend incomplete upload fails and deletes partial destination file`(): Unit = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val safHelper = com.example.data.SafHelper(context)
        val repo = com.example.data.LocalSendRepository(context)
        repo.updateSettings {
            it.copy(
                port = 0,
                quickSave = com.example.model.QuickSaveMode.ON,
                pin = "",
                destinationTreeUri = ""
            )
        }
        val scope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
        )
        val engine = com.example.data.LocalSendEngine(context, repo, safHelper, scope)
        val expectedFile = File(engine.defaultReceiveDir, "incomplete_test.bin")
        expectedFile.delete()
        try {
            engine.startServer()
            var port = 0
            for (attempt in 0 until 40) {
                if (engine.isServerRunning.value && engine.actualPort.value > 0) {
                    port = engine.actualPort.value
                    break
                }
                kotlinx.coroutines.delay(50)
            }
            assertTrue(port > 0)

            val prepareBody = org.json.JSONObject().apply {
                put("info", org.json.JSONObject().apply {
                    put("alias", "Sender")
                    put("version", "2.1")
                    put("fingerprint", "senderfp_inc")
                })
                put("files", org.json.JSONObject().apply {
                    put("f1", org.json.JSONObject().apply {
                        put("id", "f1")
                        put("fileName", "incomplete_test.bin")
                        put("size", 1000)
                        put("fileType", "application/octet-stream")
                    })
                })
            }.toString()

            val prepConn = (java.net.URL("http://127.0.0.1:$port/api/localsend/v2/prepare-upload").openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                outputStream.use { it.write(prepareBody.toByteArray()) }
            }
            assertEquals(200, prepConn.responseCode)
            val prepJson = org.json.JSONObject(prepConn.inputStream.bufferedReader().readText())
            val sessionId = prepJson.getString("sessionId")
            val token = prepJson.getJSONObject("files").getString("f1")

            java.net.Socket("127.0.0.1", port).use { sock ->
                val req = "POST /api/localsend/v2/upload?sessionId=$sessionId&fileId=f1&token=$token HTTP/1.1\r\n" +
                    "Host: 127.0.0.1\r\nContent-Length: 1000\r\n\r\npartial"
                sock.getOutputStream().write(req.toByteArray())
                sock.getOutputStream().flush()
                sock.shutdownOutput()
                val statusLine = sock.getInputStream().bufferedReader().readLine()
                assertTrue("Expected 500 on truncated upload, got $statusLine", statusLine.contains("500"))
            }

            assertTrue("Partial file should be deleted on failed upload", !expectedFile.exists())
        } finally {
            expectedFile.delete()
            engine.stopServer()
            engine.stopDiscoveryListener()
        }
        Unit
    }

    @Test
    fun `permission helper reports missing access and builds settings intent safely`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val status = com.example.util.PermissionHelper.checkAccessStatus(context, linkedSafCount = 0)
        assertTrue(!status.allRequiredGranted)
        val missingRuntime = com.example.util.PermissionHelper.getMissingRuntimePermissions(context)
        assertTrue(missingRuntime.contains(android.Manifest.permission.POST_NOTIFICATIONS))
        assertTrue(missingRuntime.contains(android.Manifest.permission.NEARBY_WIFI_DEVICES))
        val allFilesIntent = com.example.util.PermissionHelper.buildAllFilesAccessIntent(context)
        assertTrue(allFilesIntent.action != null)
    }

    @Test
    fun `file operations duplicateNode clones file and folder cleanly in place`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = FileSystemEngine(context)
        val ops = FileOperationsHelper(context, engine)

        val workDir = File(context.filesDir, "dup_test_dir").apply { mkdirs() }
        val original = File(workDir, "notes.txt").apply { writeText("hello duplicate") }
        val subDir = File(workDir, "Photos").apply { mkdirs() }
        File(subDir, "shot.jpg").writeText("imgbytes")

        try {
            assertTrue(ops.duplicateNode(NodeRef.LocalFile(original.absolutePath)))
            val dupFile = File(workDir, "notes (1).txt")
            assertTrue(dupFile.exists())
            assertEquals("hello duplicate", dupFile.readText())

            assertTrue(ops.duplicateNode(NodeRef.LocalFile(subDir.absolutePath)))
            val dupDir = File(workDir, "Photos (1)")
            assertTrue(dupDir.isDirectory)
            assertEquals("imgbytes", File(dupDir, "shot.jpg").readText())
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test
    fun `formatters identify pdf and rar files accurately`() {
        assertTrue(com.example.util.Formatters.isPdfName("manual.PDF"))
        assertTrue(com.example.util.Formatters.isPdfName("doc", "application/pdf"))
        assertEquals("application/pdf", com.example.util.Formatters.guessMimeType("guide.pdf"))
        assertEquals(com.example.model.NodeIconType.PDF_DOC, com.example.util.Formatters.classifyFileIcon("guide.pdf", false))

        assertTrue(com.example.util.Formatters.isRarName("backup.RAR"))
        assertTrue(com.example.util.Formatters.isArchiveName("backup.rar"))
        assertEquals("application/vnd.rar", com.example.util.Formatters.guessMimeType("backup.rar"))
        assertEquals(com.example.model.NodeIconType.ARCHIVE, com.example.util.Formatters.classifyFileIcon("backup.rar", false))
    }

    @Test
    fun `rar4 and rar5 archives browse read and extract cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = FileSystemEngine(context)
        val ops = FileOperationsHelper(context, engine)

        val workDir = File(context.filesDir, "rar_test_dir").apply { mkdirs() }
        val rar4File = File(workDir, "sample_v4.rar")
        val rar5File = File(workDir, "sample_v5.rar")
        val extractOut = File(workDir, "extracted").apply { mkdirs() }

        try {
            // 1. Build a valid RAR 4.x Stored archive with nested folder + file
            rar4File.writeBytes(buildMinimalRar4Archive("docs\\readme.txt", "Hello from RAR4!".toByteArray()))

            val rar4Ref = NodeRef.LocalFile(rar4File.absolutePath)
            assertTrue(engine.isRarArchiveRef(rar4Ref))

            val rootChildren4 = engine.listChildrenForRef(
                ref = NodeRef.ZipArchive(rar4Ref, "", true),
                prefs = com.example.model.AppPreferences(),
                sortBy = com.example.model.SortBy.NAME,
                sortAscending = true,
                filterQuery = ""
            )
            assertEquals(1, rootChildren4.size)
            assertEquals("docs", rootChildren4[0].name)
            assertTrue(rootChildren4[0].isDirectory)

            val nestedChildren4 = engine.listChildrenForRef(
                ref = rootChildren4[0].nodeRef,
                prefs = com.example.model.AppPreferences(),
                sortBy = com.example.model.SortBy.NAME,
                sortAscending = true,
                filterQuery = ""
            )
            assertEquals(1, nestedChildren4.size)
            assertEquals("readme.txt", nestedChildren4[0].name)
            val content4 = ops.readTextContent(nestedChildren4[0].nodeRef)
            assertEquals("Hello from RAR4!", content4)

            // Verify inline tree expansion on RAR archive file itself
            val expandedTree = engine.buildFlattenedTree(
                rootRef = NodeRef.LocalFile(workDir.absolutePath),
                expandedIds = setOf(rar4Ref.stableId),
                selectedIds = emptySet(),
                prefs = com.example.model.AppPreferences(),
                sortBy = com.example.model.SortBy.NAME,
                sortAscending = true,
                filterQuery = ""
            )
            assertTrue(expandedTree.any { it.name == "docs" && it.depth == 1 })

            val (extracted4, _) = ops.extractArchiveWithMessage(rar4Ref, NodeRef.LocalFile(extractOut.absolutePath))
            assertEquals(1, extracted4)
            assertEquals("Hello from RAR4!", File(extractOut, "sample_v4/docs/readme.txt").readText())

            // 2. Build a valid RAR 5.0 Stored archive with nested folder + file
            rar5File.writeBytes(buildMinimalRar5Archive("notes/info.txt", "Hello from RAR5!".toByteArray()))
            val rar5Ref = NodeRef.LocalFile(rar5File.absolutePath)
            assertTrue(engine.isRarArchiveRef(rar5Ref))

            val rootChildren5 = engine.listChildrenForRef(
                ref = NodeRef.ZipArchive(rar5Ref, "", true),
                prefs = com.example.model.AppPreferences(),
                sortBy = com.example.model.SortBy.NAME,
                sortAscending = true,
                filterQuery = ""
            )
            assertEquals(1, rootChildren5.size)
            assertEquals("notes", rootChildren5[0].name)

            val nestedChildren5 = engine.listChildrenForRef(
                ref = rootChildren5[0].nodeRef,
                prefs = com.example.model.AppPreferences(),
                sortBy = com.example.model.SortBy.NAME,
                sortAscending = true,
                filterQuery = ""
            )
            assertEquals(1, nestedChildren5.size)
            assertEquals("info.txt", nestedChildren5[0].name)
            assertEquals("Hello from RAR5!", ops.readTextContent(nestedChildren5[0].nodeRef))

            val (extracted5, _) = ops.extractArchiveWithMessage(rar5Ref, NodeRef.LocalFile(extractOut.absolutePath))
            assertEquals(1, extracted5)
            assertEquals("Hello from RAR5!", File(extractOut, "sample_v5/notes/info.txt").readText())
        } finally {
            workDir.deleteRecursively()
        }
    }

    private fun buildMinimalRar4Archive(entryPath: String, data: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        // RAR4 signature
        out.write(byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x00))

        // Main archive header (type 0x73, flags 0, size 13)
        val mainBody = java.io.ByteArrayOutputStream().apply {
            write(0x73)
            writeLe16(0x0000)
            writeLe16(13)
            writeLe16(0x0000)
            writeLe32(0)
        }.toByteArray()
        out.writeLe16(crc16(mainBody))
        out.write(mainBody)

        // File header (type 0x74, method 0x30 = Store)
        val nameBytes = entryPath.toByteArray(Charsets.UTF_8)
        val headerSize = 32 + nameBytes.size
        val dataCrc = java.util.zip.CRC32().apply { update(data) }.value.toInt()
        val fileBody = java.io.ByteArrayOutputStream().apply {
            write(0x74)
            writeLe16(0x8000) // LONG_BLOCK flag
            writeLe16(headerSize)
            writeLe32(data.size) // PACK_SIZE
            writeLe32(data.size) // UNP_SIZE
            write(0x02) // HOST_OS = Win32
            writeLe32(dataCrc) // FILE_CRC
            writeLe32(0) // FTIME
            write(20) // UNP_VER = 2.0
            write(0x30) // METHOD = Store
            writeLe16(nameBytes.size) // NAME_SIZE
            writeLe32(0x20) // ATTR
            write(nameBytes)
        }.toByteArray()
        out.writeLe16(crc16(fileBody))
        out.write(fileBody)
        out.write(data)

        // End-of-archive header (type 0x7B, flags 0x4000, size 7)
        val endBody = java.io.ByteArrayOutputStream().apply {
            write(0x7B)
            writeLe16(0x4000)
            writeLe16(7)
        }.toByteArray()
        out.writeLe16(crc16(endBody))
        out.write(endBody)
        return out.toByteArray()
    }

    private fun buildMinimalRar5Archive(entryPath: String, data: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        // RAR5 signature
        out.write(byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x01, 0x00))

        // Main archive header (type 1, flags 0, archiveFlags 0)
        writeRar5Block(out, byteArrayOf(1, 0, 0), ByteArray(0))

        // File header (type 2, flags 0x02 = has data area)
        val nameBytes = entryPath.toByteArray(Charsets.UTF_8)
        val fileHdr = java.io.ByteArrayOutputStream().apply {
            writeVint(2) // header type: File
            writeVint(0x02) // header flags: data area present
            writeVint(data.size.toLong()) // data size
            writeVint(0x00) // file flags: regular file, no mtime/crc
            writeVint(data.size.toLong()) // unpacked size
            writeVint(0x20) // attributes
            writeVint(0) // compression info: method 0 (Store)
            writeVint(0) // host OS
            writeVint(nameBytes.size.toLong())
            write(nameBytes)
        }.toByteArray()
        writeRar5Block(out, fileHdr, data)

        // End-of-archive header (type 5, flags 0, endFlags 0)
        writeRar5Block(out, byteArrayOf(5, 0, 0), ByteArray(0))
        return out.toByteArray()
    }

    private fun writeRar5Block(out: java.io.ByteArrayOutputStream, headerBytes: ByteArray, dataBytes: ByteArray) {
        val sizeVint = java.io.ByteArrayOutputStream().apply { writeVint(headerBytes.size.toLong()) }.toByteArray()
        val crc = java.util.zip.CRC32().apply {
            update(sizeVint)
            update(headerBytes)
        }.value.toInt()
        out.writeLe32(crc)
        out.write(sizeVint)
        out.write(headerBytes)
        if (dataBytes.isNotEmpty()) out.write(dataBytes)
    }

    private fun crc16(bytes: ByteArray): Int {
        return (java.util.zip.CRC32().apply { update(bytes) }.value and 0xFFFFL).toInt()
    }

    private fun java.io.ByteArrayOutputStream.writeLe16(v: Int) {
        write(v and 0xFF)
        write((v ushr 8) and 0xFF)
    }

    private fun java.io.ByteArrayOutputStream.writeLe32(v: Int) {
        write(v and 0xFF)
        write((v ushr 8) and 0xFF)
        write((v ushr 16) and 0xFF)
        write((v ushr 24) and 0xFF)
    }

    private fun java.io.ByteArrayOutputStream.writeVint(value: Long) {
        var v = value
        while (true) {
            var b = (v and 0x7FL).toInt()
            v = v ushr 7
            if (v != 0L) {
                b = b or 0x80
                write(b)
            } else {
                write(b)
                break
            }
        }
    }

    @Test
    fun `formatters classify word powerpoint and excel files accurately`() {
        assertTrue(com.example.util.Formatters.isWordName("report.DOCX"))
        assertTrue(com.example.util.Formatters.isWordName("legacy.doc"))
        assertTrue(com.example.util.Formatters.isPowerPointName("deck.pptx"))
        assertTrue(com.example.util.Formatters.isPowerPointName("slides.ppt"))
        assertTrue(com.example.util.Formatters.isExcelName("budget.xlsx"))
        assertTrue(com.example.util.Formatters.isExcelName("old.xls"))
        assertTrue(com.example.util.Formatters.isOfficeDocumentName("budget.xlsx"))

        assertEquals(com.example.model.NodeIconType.WORD_DOC, com.example.util.Formatters.classifyFileIcon("report.docx", false))
        assertEquals(com.example.model.NodeIconType.PPT_DOC, com.example.util.Formatters.classifyFileIcon("deck.pptx", false))
        assertEquals(com.example.model.NodeIconType.EXCEL_DOC, com.example.util.Formatters.classifyFileIcon("budget.xlsx", false))
    }

    @Test
    fun `office parser reads docx word paragraphs formatting and tables`() {
        val docxBytes = buildZipBytes(
            mapOf(
                "docProps/core.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties"
                        xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>Q4 Launch Plan</dc:title>
                        <dc:creator>Alex</dc:creator>
                    </cp:coreProperties>
                """.trimIndent(),
                "word/document.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                      <w:body>
                        <w:p>
                          <w:pPr><w:pStyle w:val="Heading1"/></w:pPr>
                          <w:r><w:t>Executive Summary</w:t></w:r>
                        </w:p>
                        <w:p>
                          <w:pPr><w:numPr><w:ilvl w:val="0"/></w:numPr></w:pPr>
                          <w:r><w:rPr><w:b/></w:rPr><w:t>Fast</w:t></w:r>
                          <w:r><w:t> offline reader</w:t></w:r>
                        </w:p>
                        <w:tbl>
                          <w:tr>
                            <w:tc><w:p><w:r><w:t>Metric</w:t></w:r></w:p></w:tc>
                            <w:tc><w:p><w:r><w:t>Target</w:t></w:r></w:p></w:tc>
                          </w:tr>
                          <w:tr>
                            <w:tc><w:p><w:r><w:t>Latency</w:t></w:r></w:p></w:tc>
                            <w:tc><w:p><w:r><w:t>50ms</w:t></w:r></w:p></w:tc>
                          </w:tr>
                        </w:tbl>
                      </w:body>
                    </w:document>
                """.trimIndent()
            )
        )

        val parsed = com.example.data.OfficeDocumentParser.parseBytes("plan.docx", docxBytes).getOrThrow()
        assertTrue(parsed is com.example.model.ParsedOfficeDocument.WordDocument)
        val word = parsed as com.example.model.ParsedOfficeDocument.WordDocument
        assertEquals("Q4 Launch Plan", word.title)
        assertEquals("Alex", word.metadata.author)
        assertTrue(word.wordCount >= 6)

        val heading = word.blocks[0] as com.example.model.WordBlock.Paragraph
        assertEquals(1, heading.headingLevel)
        assertEquals("Executive Summary", heading.plainText)

        val bullet = word.blocks[1] as com.example.model.WordBlock.Paragraph
        assertEquals(0, bullet.listLevel)
        assertTrue(bullet.runs.first().bold)
        assertEquals("Fast offline reader", bullet.plainText)

        val table = word.blocks[2] as com.example.model.WordBlock.Table
        assertEquals(2, table.rows.size)
        assertEquals(listOf("Latency", "50ms"), table.rows[1])
    }

    @Test
    fun `office parser reads pptx slides in order with speaker notes and tables`() {
        val pptxBytes = buildZipBytes(
            mapOf(
                "ppt/presentation.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                        xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <p:sldIdLst>
                        <p:sldId id="256" r:id="rId2"/>
                        <p:sldId id="257" r:id="rId1"/>
                      </p:sldIdLst>
                    </p:presentation>
                """.trimIndent(),
                "ppt/_rels/presentation.xml.rels" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Target="slides/slide2.xml"/>
                      <Relationship Id="rId2" Target="slides/slide1.xml"/>
                    </Relationships>
                """.trimIndent(),
                "ppt/slides/slide1.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                        xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                      <p:cSld><p:spTree>
                        <p:sp>
                          <p:nvSpPr><p:nvPr><p:ph type="ctrTitle"/></p:nvPr></p:nvSpPr>
                          <p:txBody><a:p><a:r><a:t>Welcome Deck</a:t></a:r></a:p></p:txBody>
                        </p:sp>
                        <p:sp>
                          <p:nvSpPr><p:nvPr><p:ph type="subTitle"/></p:nvPr></p:nvSpPr>
                          <p:txBody><a:p><a:r><a:t>2026 Roadmap</a:t></a:r></a:p></p:txBody>
                        </p:sp>
                      </p:spTree></p:cSld>
                    </p:sld>
                """.trimIndent(),
                "ppt/slides/_rels/slide1.xml.rels" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rIdNotes" Target="../notesSlides/notesSlide1.xml"/>
                    </Relationships>
                """.trimIndent(),
                "ppt/notesSlides/notesSlide1.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <p:notes xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                        xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                      <p:cSld><p:spTree><p:sp><p:txBody>
                        <a:p><a:r><a:t>Remind audience about offline mode.</a:t></a:r></a:p>
                      </p:txBody></p:sp></p:spTree></p:cSld>
                    </p:notes>
                """.trimIndent(),
                "ppt/slides/slide2.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                        xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                      <p:cSld><p:spTree>
                        <p:sp>
                          <p:nvSpPr><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr>
                          <p:txBody><a:p><a:r><a:t>Key Highlights</a:t></a:r></a:p></p:txBody>
                        </p:sp>
                        <p:sp>
                          <p:nvSpPr><p:nvPr/></p:nvSpPr>
                          <p:txBody>
                            <a:p><a:pPr lvl="0"/><a:r><a:t>Zero cloud dependency</a:t></a:r></a:p>
                          </p:txBody>
                        </p:sp>
                      </p:spTree></p:cSld>
                    </p:sld>
                """.trimIndent()
            )
        )

        val parsed = com.example.data.OfficeDocumentParser.parseBytes("roadmap.pptx", pptxBytes).getOrThrow()
        assertTrue(parsed is com.example.model.ParsedOfficeDocument.PresentationDocument)
        val deck = parsed as com.example.model.ParsedOfficeDocument.PresentationDocument
        assertEquals(2, deck.slides.size)
        assertEquals("Welcome Deck", deck.slides[0].title)
        assertEquals("2026 Roadmap", deck.slides[0].subtitle)
        assertEquals("Remind audience about offline mode.", deck.slides[0].speakerNotes)
        assertEquals("Key Highlights", deck.slides[1].title)
        assertEquals("Zero cloud dependency", deck.slides[1].bodyParagraphs.first().plainText)
    }

    @Test
    fun `office parser reads xlsx multi-sheet workbook with shared strings formulas and dates`() {
        val xlsxBytes = buildZipBytes(
            mapOf(
                "xl/workbook.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                        xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <sheets>
                        <sheet name="Revenue" sheetId="1" r:id="rId1"/>
                        <sheet name="Notes" sheetId="2" r:id="rId2"/>
                      </sheets>
                    </workbook>
                """.trimIndent(),
                "xl/_rels/workbook.xml.rels" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Target="worksheets/sheet1.xml"/>
                      <Relationship Id="rId2" Target="worksheets/sheet2.xml"/>
                    </Relationships>
                """.trimIndent(),
                "xl/sharedStrings.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <si><t>Quarter</t></si>
                      <si><t>Amount</t></si>
                      <si><t>Q1</t></si>
                    </sst>
                """.trimIndent(),
                "xl/styles.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <cellXfs count="2">
                        <xf numFmtId="0"/>
                        <xf numFmtId="14"/>
                      </cellXfs>
                    </styleSheet>
                """.trimIndent(),
                "xl/worksheets/sheet1.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <sheetData>
                        <row r="1">
                          <c r="A1" t="s"><v>0</v></c>
                          <c r="B1" t="s"><v>1</v></c>
                          <c r="C1" t="inlineStr"><is><t>Date</t></is></c>
                        </row>
                        <row r="2">
                          <c r="A2" t="s"><v>2</v></c>
                          <c r="B2"><f>SUM(100,250)</f><v>350</v></c>
                          <c r="C2" s="1"><v>45321</v></c>
                        </row>
                      </sheetData>
                    </worksheet>
                """.trimIndent(),
                "xl/worksheets/sheet2.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <sheetData>
                        <row r="1">
                          <c r="A1" t="inlineStr"><is><t>Reviewed</t></is></c>
                          <c r="B1" t="b"><v>1</v></c>
                        </row>
                      </sheetData>
                    </worksheet>
                """.trimIndent()
            )
        )

        val parsed = com.example.data.OfficeDocumentParser.parseBytes("finance.xlsx", xlsxBytes).getOrThrow()
        assertTrue(parsed is com.example.model.ParsedOfficeDocument.SpreadsheetDocument)
        val wb = parsed as com.example.model.ParsedOfficeDocument.SpreadsheetDocument
        assertEquals(2, wb.sheets.size)
        assertEquals("Revenue", wb.sheets[0].name)
        assertEquals("Quarter", wb.sheets[0].rows[0][0].value)
        assertEquals("Date", wb.sheets[0].rows[0][2].value)
        assertEquals("350", wb.sheets[0].rows[1][1].value)
        assertTrue(wb.sheets[0].rows[1][1].isNumeric)
        assertEquals("=SUM(100,250)", wb.sheets[0].rows[1][1].formula)
        assertEquals("2024-01-30", wb.sheets[0].rows[1][2].value)

        assertEquals("Notes", wb.sheets[1].name)
        assertEquals("Reviewed", wb.sheets[1].rows[0][0].value)
        assertEquals("TRUE", wb.sheets[1].rows[0][1].value)
    }

    private fun buildZipBytes(entries: Map<String, String>): ByteArray {
        val baos = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(baos).use { zos ->
            entries.forEach { (name, content) ->
                zos.putNextEntry(java.util.zip.ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    @Test
    fun `ultrasearch engine indexes and filters wildcards boolean regex office content and exports csv`() = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fsEngine = FileSystemEngine(context)
        val ultra = com.example.data.UltraSearchEngine(context, fsEngine)

        val dir = File(context.filesDir, "ultrasearch_test_dir").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            File(dir, "report_2026.pdf").writeBytes(ByteArray(2048))
            File(dir, "report_draft.tmp").writeText("temporary draft")
            File(dir, "notes.txt").writeText("Hello from UltraSearch test\nQuarterly revenue grew 40%")
            val sub = File(dir, "cache").apply { mkdirs() }
            File(sub, "cached_report.pdf").writeBytes(ByteArray(512))

            val docxBytes = buildZipBytes(
                mapOf(
                    "word/document.xml" to """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                          <w:body>
                            <w:p><w:r><w:t>Confidential Launch Milestone Alpha</w:t></w:r></w:p>
                          </w:body>
                        </w:document>
                    """.trimIndent()
                )
            )
            File(dir, "milestone.docx").writeBytes(docxBytes)

            val entries = ultra.ensureIndexed(
                root = NodeRef.LocalFile(dir.absolutePath),
                scope = com.example.model.UltraSearchScope.CURRENT_FOLDER,
                prefs = com.example.model.AppPreferences(),
                forceRefresh = true
            )
            assertTrue(entries.size >= 5)

            // 1. Wildcard + exclusion pattern
            val wildRes = ultra.executeQuery(
                entries,
                com.example.model.UltraSearchQuery(
                    nameQuery = "*.pdf",
                    excludePattern = "cache"
                )
            )
            assertEquals(1, wildRes.totalMatchedCount)
            assertEquals("report_2026.pdf", wildRes.hits.first().name)

            // 2. Boolean OR + negative term
            val boolRes = ultra.executeQuery(
                entries,
                com.example.model.UltraSearchQuery(nameQuery = "report -draft OR milestone")
            )
            assertTrue(boolRes.hits.any { it.name == "report_2026.pdf" })
            assertTrue(boolRes.hits.any { it.name == "milestone.docx" })
            assertTrue(boolRes.hits.none { it.name == "report_draft.tmp" })

            // 3. Regex mode & invalid regex handling
            val regexRes = ultra.executeQuery(
                entries,
                com.example.model.UltraSearchQuery(nameQuery = "^report_\\d{4}\\.pdf$", useRegex = true)
            )
            assertEquals(1, regexRes.totalMatchedCount)
            val badRegex = ultra.executeQuery(
                entries,
                com.example.model.UltraSearchQuery(nameQuery = "[unclosed", useRegex = true)
            )
            assertTrue(badRegex.regexError != null)

            // 4. Deep content search inside DOCX Word file
            val officeContentRes = ultra.executeQuery(
                entries,
                com.example.model.UltraSearchQuery(contentQuery = "Milestone Alpha")
            )
            assertEquals(1, officeContentRes.totalMatchedCount)
            assertEquals("milestone.docx", officeContentRes.hits.first().name)
            assertTrue(officeContentRes.hits.first().matchedLinePreview?.contains("Milestone Alpha") == true)

            // 5. CSV & TXT export
            val csv = ultra.buildCsvExport(boolRes.hits)
            assertTrue(csv.startsWith("Name,Path,Type,SizeBytes,SizeFormatted,Modified"))
            assertTrue(csv.contains("milestone.docx"))
            val txt = ultra.buildTxtExport(boolRes.hits)
            assertTrue(txt.contains("report_2026.pdf"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `wifi file server serves browser html range requests head options favicon plus filenames single file mode and ranks wifi above cellular`(): Unit = kotlinx.coroutines.runBlocking {
        // 1. Verify interface priority scoring puts Wi-Fi / Hotspot strictly above cellular / VPN
        val lanIp = java.net.InetAddress.getByName("192.168.1.42")
        val cellIp = java.net.InetAddress.getByName("10.120.5.12")
        val wifiScore = com.example.data.WifiFileServer.scoreInterface("wlan0", lanIp)
        val apScore = com.example.data.WifiFileServer.scoreInterface("ap0", lanIp)
        val cellScore = com.example.data.WifiFileServer.scoreInterface("rmnet_data0", cellIp)
        val tunScore = com.example.data.WifiFileServer.scoreInterface("tun0", lanIp)
        assertTrue("wlan0 ($wifiScore) must outrank rmnet_data0 ($cellScore)", wifiScore > cellScore)
        assertTrue("ap0 ($apScore) must outrank rmnet_data0 ($cellScore)", apScore > cellScore)
        assertTrue("wlan0 ($wifiScore) must outrank tun0 ($tunScore)", wifiScore > tunScore)

        // 2. Verify percent decoding preserves literal '+'
        assertEquals("a+b c.txt", com.example.data.WifiFileServer.decodePercentPath("a+b%20c.txt"))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val rootDir = File(context.filesDir, "wifi_full_test_root").apply {
            deleteRecursively()
            mkdirs()
        }
        val plusFile = File(rootDir, "notes+2026.txt").apply { writeText("0123456789ABCDEF") }
        val scope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
        )
        val server = com.example.data.WifiFileServer(scope, context)
        try {
            server.start(rootDir, port = 0)
            var port = 0
            for (i in 0 until 50) {
                if (server.state.value.isRunning && server.state.value.port > 0) {
                    port = server.state.value.port
                    break
                }
                kotlinx.coroutines.delay(40)
            }
            assertTrue("WifiFileServer should bind ephemeral port", port > 0)

            // GET / HTML listing
            val rootConn = java.net.URL("http://127.0.0.1:$port/").openConnection() as java.net.HttpURLConnection
            assertEquals(200, rootConn.responseCode)
            val html = rootConn.inputStream.bufferedReader().readText()
            assertTrue(html.contains("Ex.plorer Wi-Fi"))
            assertTrue(html.contains("notes+2026.txt"))

            // GET /notes+2026.txt preserves '+'
            val plusConn = java.net.URL("http://127.0.0.1:$port/notes+2026.txt").openConnection() as java.net.HttpURLConnection
            assertEquals(200, plusConn.responseCode)
            assertEquals("0123456789ABCDEF", plusConn.inputStream.bufferedReader().readText())

            // GET with Range: bytes=2-6 returns 206 Partial Content
            val rangeConn = (java.net.URL("http://127.0.0.1:$port/notes+2026.txt").openConnection() as java.net.HttpURLConnection).apply {
                setRequestProperty("Range", "bytes=2-6")
            }
            assertEquals(206, rangeConn.responseCode)
            assertEquals("bytes 2-6/16", rangeConn.getHeaderField("Content-Range"))
            assertEquals("23456", rangeConn.inputStream.bufferedReader().readText())

            // HEAD returns 200 with empty body
            val headConn = (java.net.URL("http://127.0.0.1:$port/notes+2026.txt").openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "HEAD"
            }
            assertEquals(200, headConn.responseCode)
            assertEquals(0, headConn.inputStream.readBytes().size)

            // /favicon.ico returns 204
            val favConn = java.net.URL("http://127.0.0.1:$port/favicon.ico").openConnection() as java.net.HttpURLConnection
            assertEquals(204, favConn.responseCode)

            // OPTIONS returns 204
            val optConn = (java.net.URL("http://127.0.0.1:$port/").openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "OPTIONS"
            }
            assertEquals(204, optConn.responseCode)

            // Single-file share mode
            server.start(plusFile, port = 0)
            var singlePort = 0
            for (i in 0 until 50) {
                if (server.state.value.isRunning && server.state.value.sharedSingleFileName == "notes+2026.txt") {
                    singlePort = server.state.value.port
                    break
                }
                kotlinx.coroutines.delay(40)
            }
            assertTrue(singlePort > 0)
            val singleConn = java.net.URL("http://127.0.0.1:$singlePort/").openConnection() as java.net.HttpURLConnection
            assertEquals(200, singleConn.responseCode)
            assertTrue(singleConn.inputStream.bufferedReader().readText().contains("notes+2026.txt"))
        } finally {
            server.stop()
            rootDir.deleteRecursively()
        }
        Unit
    }

    @Test
    fun `wifi peer device client loopback list mkdir upload download and delete against WifiFileServer`(): Unit = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val rootDir = File(context.filesDir, "wifi_peer_root").apply {
            deleteRecursively()
            mkdirs()
        }
        val localWork = File(context.filesDir, "wifi_peer_local").apply {
            deleteRecursively()
            mkdirs()
        }
        File(rootDir, "existing.txt").writeText("existing content")
        val uploadSrc = File(localWork, "pushed.txt").apply { writeText("uploaded over wifi peer!") }

        val scope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
        )
        val server = com.example.data.WifiFileServer(scope, context)
        try {
            server.start(rootDir, port = 0)
            var port = 0
            for (i in 0 until 50) {
                if (server.state.value.isRunning && server.state.value.port > 0) {
                    port = server.state.value.port
                    break
                }
                kotlinx.coroutines.delay(40)
            }
            assertTrue(port > 0)

            val peer = com.example.model.SavedNetworkServer(
                id = "peer_test",
                protocol = com.example.model.NetworkProtocol.WIFI_DEVICE,
                label = "Loopback Phone",
                host = "127.0.0.1",
                port = port
            )

            assertTrue(com.example.data.NetworkClients.wifiDeviceTest(peer).success)

            val list1 = com.example.data.NetworkClients.wifiDeviceList(peer, "/")
            assertTrue(list1.success)
            assertTrue(list1.data!!.any { it.name == "existing.txt" })

            // Mkdir
            val mk = com.example.data.NetworkClients.wifiDeviceMkdir(peer, "/", "Uploads")
            assertTrue("wifiDeviceMkdir failed: ${mk.message}", mk.success)
            assertTrue(File(rootDir, "Uploads").isDirectory)

            // Upload into /Uploads
            val up = com.example.data.NetworkClients.wifiDeviceUpload(peer, "/Uploads", uploadSrc)
            assertTrue("wifiDeviceUpload failed: ${up.message}", up.success)
            assertEquals("uploaded over wifi peer!", File(rootDir, "Uploads/pushed.txt").readText())

            // List /Uploads and download
            val subList = com.example.data.NetworkClients.wifiDeviceList(peer, "/Uploads")
            assertTrue(subList.success)
            val remoteFile = subList.data!!.first { it.name == "pushed.txt" }
            val dlDest = File(localWork, "downloaded.txt")
            val dl = com.example.data.NetworkClients.wifiDeviceDownload(peer, remoteFile, dlDest)
            assertTrue("wifiDeviceDownload failed: ${dl.message}", dl.success)
            assertEquals("uploaded over wifi peer!", dlDest.readText())

            // Delete remote file
            val del = com.example.data.NetworkClients.wifiDeviceDelete(peer, remoteFile.path)
            assertTrue("wifiDeviceDelete failed: ${del.message}", del.success)
            assertTrue(!File(rootDir, "Uploads/pushed.txt").exists())

            // Verify literal '+' in folder/file names works through /api/list & /api/mkdir
            val plusMk = com.example.data.NetworkClients.wifiDeviceMkdir(peer, "/", "C++Docs")
            assertTrue("wifiDeviceMkdir with '+' failed: ${plusMk.message}", plusMk.success)
            File(rootDir, "C++Docs/hello+1.txt").writeText("plus ok")
            val plusList = com.example.data.NetworkClients.wifiDeviceList(peer, "/C++Docs")
            assertTrue("wifiDeviceList with '+' failed: ${plusList.message}", plusList.success)
            assertTrue(plusList.data!!.any { it.name == "hello+1.txt" })
        } finally {
            server.stop()
            rootDir.deleteRecursively()
            localWork.deleteRecursively()
        }
        Unit
    }

    @Test
    fun `ftp server and ftp client loopback anonymous and authenticated list mkdir upload download delete and traversal block`(): Unit = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val rootDir = File(context.filesDir, "ftp_srv_root").apply {
            deleteRecursively()
            mkdirs()
        }
        val localWork = File(context.filesDir, "ftp_client_work").apply {
            deleteRecursively()
            mkdirs()
        }
        File(rootDir, "welcome.txt").writeText("Hello FTP World")
        val upFile = File(localWork, "report.txt").apply { writeText("Quarterly FTP payload 12345") }

        val scope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
        )
        val ftpServer = com.example.data.FtpFileServer(scope, context)
        try {
            // 1. Authenticated mode
            ftpServer.start(
                rootDir = rootDir,
                port = 0,
                allowAnonymous = false,
                username = "admin",
                password = "secret",
                readOnly = false
            )
            var port = 0
            for (i in 0 until 50) {
                if (ftpServer.state.value.isRunning && ftpServer.state.value.port > 0) {
                    port = ftpServer.state.value.port
                    break
                }
                kotlinx.coroutines.delay(40)
            }
            assertTrue("FTP server should start", port > 0)

            // Wrong credentials must fail
            val badCreds = com.example.model.SavedNetworkServer(
                id = "ftp_bad",
                protocol = com.example.model.NetworkProtocol.FTP,
                label = "Bad FTP",
                host = "127.0.0.1",
                port = port,
                username = "admin",
                password = "wrong"
            )
            assertTrue(!com.example.data.NetworkClients.ftpTest(badCreds).success)

            // Valid credentials succeed
            val goodServer = badCreds.copy(id = "ftp_good", password = "secret")
            val testOk = com.example.data.NetworkClients.ftpTest(goodServer)
            assertTrue("FTP login should succeed: ${testOk.message}", testOk.success)

            // List root
            val listRes = com.example.data.NetworkClients.ftpList(goodServer, "/")
            assertTrue("FTP list failed: ${listRes.message}", listRes.success)
            assertTrue(listRes.data!!.any { it.name == "welcome.txt" && !it.isDirectory })

            // MKD
            val mkRes = com.example.data.NetworkClients.ftpMkdir(goodServer, "/Archive")
            assertTrue("FTP MKD failed: ${mkRes.message}", mkRes.success)
            assertTrue(File(rootDir, "Archive").isDirectory)

            // STOR upload
            val storRes = com.example.data.NetworkClients.ftpUpload(goodServer, "/Archive", upFile)
            assertTrue("FTP STOR failed: ${storRes.message}", storRes.success)
            assertEquals("Quarterly FTP payload 12345", File(rootDir, "Archive/report.txt").readText())

            // RETR download
            val dlFile = File(localWork, "from_ftp.txt")
            val retrRes = com.example.data.NetworkClients.ftpDownload(goodServer, "/Archive/report.txt", dlFile)
            assertTrue("FTP RETR failed: ${retrRes.message}", retrRes.success)
            assertEquals("Quarterly FTP payload 12345", dlFile.readText())

            // DELE file & RMD folder
            assertTrue(com.example.data.NetworkClients.ftpDelete(goodServer, "/Archive/report.txt", isDir = false).success)
            assertTrue(!File(rootDir, "Archive/report.txt").exists())
            assertTrue(com.example.data.NetworkClients.ftpDelete(goodServer, "/Archive", isDir = true).success)
            assertTrue(!File(rootDir, "Archive").exists())

            // Path traversal attempt must fail cleanly (confined inside rootDir)
            val escape = com.example.data.NetworkClients.ftpDownload(goodServer, "/../../etc/hosts", File(localWork, "nope.txt"))
            assertTrue("Traversal RETR must fail", !escape.success)

            // 2. Anonymous mode
            ftpServer.start(rootDir = rootDir, port = 0, allowAnonymous = true)
            var anonPort = 0
            for (i in 0 until 50) {
                if (ftpServer.state.value.isRunning && ftpServer.state.value.allowAnonymous) {
                    anonPort = ftpServer.state.value.port
                    break
                }
                kotlinx.coroutines.delay(40)
            }
            val anonServer = com.example.model.SavedNetworkServer(
                id = "ftp_anon",
                protocol = com.example.model.NetworkProtocol.FTP,
                label = "Anon FTP",
                host = "127.0.0.1",
                port = anonPort
            )
            assertTrue(com.example.data.NetworkClients.ftpList(anonServer, "/").success)
        } finally {
            ftpServer.stop()
            rootDir.deleteRecursively()
            localWork.deleteRecursively()
        }
        Unit
    }

    @Test
    fun `webdav client loopback propfind list mkcol upload download delete and xml parsing`(): Unit = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val localWork = File(context.filesDir, "webdav_work").apply {
            deleteRecursively()
            mkdirs()
        }
        val storedFiles = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()
        storedFiles["/docs/readme.txt"] = "WebDAV Hello!".toByteArray(Charsets.UTF_8)
        val createdCols = java.util.Collections.synchronizedSet(mutableSetOf<String>())
        val deletedPaths = java.util.Collections.synchronizedSet(mutableSetOf<String>())

        val srv = java.net.ServerSocket(0)
        val port = srv.localPort
        val running = java.util.concurrent.atomic.AtomicBoolean(true)
        val serverThread = Thread {
            while (running.get() && !srv.isClosed) {
                val sock = runCatching { srv.accept() }.getOrNull() ?: break
                try {
                    sock.soTimeout = 3000
                    val inp = java.io.BufferedInputStream(sock.getInputStream())
                    val hdrBuf = java.io.ByteArrayOutputStream()
                    var p3 = 0; var p2 = 0; var p1 = 0
                    while (true) {
                        val b = inp.read()
                        if (b == -1) break
                        hdrBuf.write(b)
                        if (p3 == '\r'.code && p2 == '\n'.code && p1 == '\r'.code && b == '\n'.code) break
                        p3 = p2; p2 = p1; p1 = b
                    }
                    val hdrLines = hdrBuf.toString("ISO-8859-1").split("\r\n")
                    val reqParts = hdrLines.firstOrNull().orEmpty().split(" ")
                    val method = reqParts.getOrNull(0).orEmpty()
                    val path = reqParts.getOrNull(1).orEmpty()
                    val contentLen = hdrLines.firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
                        ?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
                    val reqBody = ByteArray(contentLen)
                    var read = 0
                    while (read < contentLen) {
                        val n = inp.read(reqBody, read, contentLen - read)
                        if (n <= 0) break
                        read += n
                    }
                    val out = sock.getOutputStream()
                    when (method) {
                        "PROPFIND" -> {
                            val xml = """
                                <?xml version="1.0" encoding="utf-8"?>
                                <D:multistatus xmlns:D="DAV:">
                                  <D:response>
                                    <D:href>/</D:href>
                                    <D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat>
                                  </D:response>
                                  <D:response>
                                    <D:href>/docs/</D:href>
                                    <D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat>
                                  </D:response>
                                  <D:response>
                                    <D:href>/docs/readme.txt</D:href>
                                    <D:propstat><D:prop><D:getcontentlength>13</D:getcontentlength></D:prop></D:propstat>
                                  </D:response>
                                </D:multistatus>
                            """.trimIndent().toByteArray(Charsets.UTF_8)
                            out.write(("HTTP/1.1 207 Multi-Status\r\nContent-Type: application/xml\r\nContent-Length: ${xml.size}\r\nConnection: close\r\n\r\n").toByteArray())
                            out.write(xml)
                        }
                        "MKCOL" -> {
                            createdCols.add(path)
                            out.write("HTTP/1.1 201 Created\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                        }
                        "PUT" -> {
                            storedFiles[path] = reqBody
                            out.write("HTTP/1.1 201 Created\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                        }
                        "GET" -> {
                            val data = storedFiles[path]
                            if (data != null) {
                                out.write(("HTTP/1.1 200 OK\r\nContent-Length: ${data.size}\r\nConnection: close\r\n\r\n").toByteArray())
                                out.write(data)
                            } else {
                                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                            }
                        }
                        "DELETE" -> {
                            deletedPaths.add(path)
                            storedFiles.remove(path)
                            out.write("HTTP/1.1 204 No Content\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                        }
                    }
                    out.flush()
                } catch (_: Exception) {
                } finally {
                    runCatching { sock.close() }
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val server = com.example.model.SavedNetworkServer(
                id = "wd_1",
                protocol = com.example.model.NetworkProtocol.WEBDAV,
                label = "Local WebDAV",
                host = "127.0.0.1",
                port = port,
                username = "u",
                password = "p",
                useTls = false
            )

            // PROPFIND list
            val listRes = com.example.data.NetworkClients.webDavList(server, "/")
            assertTrue("WebDAV PROPFIND failed: ${listRes.message}", listRes.success)
            assertEquals(2, listRes.data!!.size)
            assertTrue(listRes.data!!.any { it.name == "docs" && it.isDirectory })
            assertTrue(listRes.data!!.any { it.name == "readme.txt" && it.sizeBytes == 13L })

            // MKCOL
            val mk = com.example.data.NetworkClients.webDavMkcol(server, "/NewFolder")
            assertTrue("WebDAV MKCOL failed: ${mk.message}", mk.success)
            assertTrue("/NewFolder" in createdCols)

            // PUT upload
            val upSrc = File(localWork, "note.txt").apply { writeText("Cloud sync payload") }
            val putRes = com.example.data.NetworkClients.webDavUpload(server, "/NewFolder", upSrc)
            assertTrue("WebDAV PUT failed: ${putRes.message}", putRes.success)
            assertEquals("Cloud sync payload", String(storedFiles["/NewFolder/note.txt"]!!, Charsets.UTF_8))

            // GET download
            val dlDest = File(localWork, "dl_readme.txt")
            val getRes = com.example.data.NetworkClients.webDavDownload(server, "/docs/readme.txt", dlDest)
            assertTrue("WebDAV GET failed: ${getRes.message}", getRes.success)
            assertEquals("WebDAV Hello!", dlDest.readText())

            // DELETE
            val delRes = com.example.data.NetworkClients.webDavDelete(server, "/NewFolder/note.txt")
            assertTrue("WebDAV DELETE failed: ${delRes.message}", delRes.success)
            assertTrue("/NewFolder/note.txt" in deletedPaths)
        } finally {
            running.set(false)
            runCatching { srv.close() }
            serverThread.join(1000)
            localWork.deleteRecursively()
        }
        Unit
    }

    @Test
    fun `ssh banner probe and dlna upnp xml control url extraction and browse`() {
        // 1. SSH-2.0 Banner probe against loopback socket
        val sshSrv = java.net.ServerSocket(0)
        val sshPort = sshSrv.localPort
        val sshThread = Thread {
            runCatching {
                sshSrv.accept().use { sock ->
                    sock.getOutputStream().write("SSH-2.0-OpenSSH_9.6p1 Ubuntu\r\n".toByteArray(Charsets.US_ASCII))
                    sock.getOutputStream().flush()
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val res = com.example.data.LanDlnaScanner.probeSshBanner("127.0.0.1", sshPort)
            assertTrue("SSH probe should succeed: ${res.message}", res.success)
            assertEquals("SSH-2.0-OpenSSH_9.6p1 Ubuntu", res.data)
        } finally {
            runCatching { sshSrv.close() }
            sshThread.join(1000)
        }

        // 2. DLNA UPnP ContentDirectory controlURL extraction
        val sampleDeviceXml = """
            <root xmlns="urn:schemas-upnp-org:device-1-0">
              <device>
                <friendlyName>Living Room Media</friendlyName>
                <serviceList>
                  <service>
                    <serviceType>urn:schemas-upnp-org:service:ContentDirectory:1</serviceType>
                    <controlURL>/ctl/ContentDir</controlURL>
                  </service>
                </serviceList>
              </device>
            </root>
        """.trimIndent()
        val ctrlUrl = com.example.data.LanDlnaScanner.extractContentDirectoryControlUrl(
            sampleDeviceXml,
            java.net.URL("http://192.168.1.50:8200/rootDesc.xml")
        )
        assertEquals("http://192.168.1.50:8200/ctl/ContentDir", ctrlUrl)

        // 3. DLNA SOAP Browse loopback
        val dlnaSrv = java.net.ServerSocket(0)
        val dlnaPort = dlnaSrv.localPort
        val dlnaThread = Thread {
            runCatching {
                dlnaSrv.accept().use { sock ->
                    val inp = java.io.BufferedInputStream(sock.getInputStream())
                    val buf = ByteArray(2048)
                    inp.read(buf)
                    val soapResp = """
                        <?xml version="1.0" encoding="utf-8"?>
                        <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/">
                          <s:Body>
                            <u:BrowseResponse xmlns:u="urn:schemas-upnp-org:service:ContentDirectory:1">
                              <Result>&lt;DIDL-Lite&gt;&lt;container id="1"&gt;&lt;dc:title&gt;Movies&lt;/dc:title&gt;&lt;/container&gt;&lt;item id="2"&gt;&lt;dc:title&gt;trailer.mp4&lt;/dc:title&gt;&lt;res size="4096"&gt;http://127.0.0.1:$dlnaPort/media/trailer.mp4&lt;/res&gt;&lt;/item&gt;&lt;/DIDL-Lite&gt;</Result>
                            </u:BrowseResponse>
                          </s:Body>
                        </s:Envelope>
                    """.trimIndent().toByteArray(Charsets.UTF_8)
                    val out = sock.getOutputStream()
                    out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/xml\r\nContent-Length: ${soapResp.size}\r\nConnection: close\r\n\r\n").toByteArray())
                    out.write(soapResp)
                    out.flush()
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val dlnaServer = com.example.model.SavedNetworkServer(
                id = "dlna_1",
                protocol = com.example.model.NetworkProtocol.DLNA,
                label = "Living Room Media",
                host = "http://127.0.0.1:$dlnaPort",
                port = dlnaPort,
                basePath = "/ctl/ContentDir"
            )
            val browse = com.example.data.LanDlnaScanner.dlnaBrowse(dlnaServer, "0")
            assertTrue("DLNA browse should succeed: ${browse.message}", browse.success)
            assertEquals(2, browse.data!!.size)
            assertEquals("Movies", browse.data!![0].name)
            assertTrue(browse.data!![0].isDirectory)
            assertEquals("trailer.mp4", browse.data!![1].name)
            assertEquals(4096L, browse.data!![1].sizeBytes)
        } finally {
            runCatching { dlnaSrv.close() }
            dlnaThread.join(1000)
        }
    }

    @Test
    fun `network servers repository persists all protocols and browsing history`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo1 = com.example.data.NetworkServersRepository(context)
        repo1.clearHistory()

        val allProtoServers = com.example.model.NetworkProtocol.entries.mapIndexed { idx, proto ->
            com.example.model.SavedNetworkServer(
                id = "srv_$idx",
                protocol = proto,
                label = "${proto.shortLabel} Box",
                host = "192.168.1.${10 + idx}",
                port = proto.defaultPort,
                username = "user$idx",
                password = "pw$idx"
            )
        }
        allProtoServers.forEach { repo1.upsertServer(it) }
        repo1.recordHistory(
            com.example.model.HistoryEntry(
                id = "h1",
                title = "Downloads",
                subtitle = "/storage/emulated/0/Download",
                timestamp = System.currentTimeMillis(),
                isDirectory = true,
                refType = com.example.model.HistoryRefType.LOCAL,
                pathOrUri = "/storage/emulated/0/Download"
            )
        )

        // Fresh repository reads persisted data
        val repo2 = com.example.data.NetworkServersRepository(context)
        assertEquals(6, repo2.servers.value.size)
        for (proto in com.example.model.NetworkProtocol.entries) {
            assertTrue(repo2.servers.value.any { it.protocol == proto })
        }
        assertEquals(1, repo2.history.value.size)
        assertEquals("Downloads", repo2.history.value.first().title)

        // Delete & clear
        repo2.deleteServer("srv_0")
        assertEquals(5, repo2.servers.value.size)
        repo2.clearHistory()
        assertTrue(repo2.history.value.isEmpty())
        allProtoServers.forEach { repo2.deleteServer(it.id) }
    }

    @Test
    fun `file operations hide and unhide files and folders and respect showHiddenFiles toggle`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = FileSystemEngine(context)
        val ops = FileOperationsHelper(context, engine)

        val workDir = File(context.filesDir, "hide_unhide_test").apply {
            deleteRecursively()
            mkdirs()
        }
        val secretFile = File(workDir, "diary.txt").apply { writeText("private notes") }
        val secretDir = File(workDir, "PrivatePhotos").apply { mkdirs() }
        File(secretDir, "pic.jpg").writeText("jpgdata")

        try {
            // Hide file
            val (hiddenFileOk, _) = ops.hideNode(NodeRef.LocalFile(secretFile.absolutePath))
            assertTrue("hideNode file should succeed", hiddenFileOk)
            val hiddenFile = File(workDir, ".diary.txt")
            assertTrue(hiddenFile.exists())
            assertTrue(!secretFile.exists())

            // Hide folder
            val (hiddenDirOk, _) = ops.hideNode(NodeRef.LocalFile(secretDir.absolutePath))
            assertTrue("hideNode folder should succeed", hiddenDirOk)
            val hiddenDir = File(workDir, ".PrivatePhotos")
            assertTrue(hiddenDir.isDirectory)

            // With showHiddenFiles = false, both are invisible
            val visibleWhenOff = engine.listChildrenForRef(
                ref = NodeRef.LocalFile(workDir.absolutePath),
                prefs = com.example.model.AppPreferences(showHiddenFiles = false),
                sortBy = com.example.model.SortBy.NAME,
                sortAscending = true,
                filterQuery = ""
            )
            assertTrue(visibleWhenOff.isEmpty())

            // With showHiddenFiles = true, both appear with isHidden = true
            val visibleWhenOn = engine.listChildrenForRef(
                ref = NodeRef.LocalFile(workDir.absolutePath),
                prefs = com.example.model.AppPreferences(showHiddenFiles = true),
                sortBy = com.example.model.SortBy.NAME,
                sortAscending = true,
                filterQuery = ""
            )
            assertEquals(2, visibleWhenOn.size)
            assertTrue(visibleWhenOn.all { it.isHidden })

            // Unhide both back to original names
            assertTrue(ops.unhideNode(NodeRef.LocalFile(hiddenFile.absolutePath)).first)
            assertTrue(ops.unhideNode(NodeRef.LocalFile(hiddenDir.absolutePath)).first)
            assertTrue(secretFile.exists())
            assertEquals("private notes", secretFile.readText())
            assertTrue(secretDir.isDirectory)
            assertEquals("jpgdata", File(secretDir, "pic.jpg").readText())
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test
    fun `virtual root tree expands wifi file sharing with server status row and saved network sections`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sampleFtp = com.example.model.SavedNetworkServer(
            id = "ftp_nas",
            protocol = com.example.model.NetworkProtocol.FTP,
            label = "Home NAS",
            host = "192.168.1.99",
            port = 2121
        )
        val wifiState = com.example.data.WifiServerState(
            isRunning = true,
            url = "http://192.168.1.10:8088",
            port = 8088
        )
        val engine = FileSystemEngine(
            context = context,
            savedServersProvider = { listOf(sampleFtp) },
            wifiServerStateProvider = { wifiState }
        )
        val expanded = setOf(
            NodeRef.WifiSharingSection.stableId,
            NodeRef.NetworkSection(com.example.model.NetworkProtocol.FTP).stableId
        )
        val tree = engine.buildFlattenedTree(
            rootRef = NodeRef.VirtualRoot,
            expandedIds = expanded,
            selectedIds = emptySet(),
            prefs = com.example.model.AppPreferences(),
            sortBy = com.example.model.SortBy.NAME,
            sortAscending = true,
            filterQuery = "",
            paneSide = com.example.model.PaneSide.RIGHT
        )
        val serverRow = tree.firstOrNull { it.name == "Server" && it.depth == 1 }
        assertTrue("WiFi Server status row should be visible when expanded", serverRow != null)
        assertEquals(true, serverRow!!.toggleActive)
        assertEquals("http://192.168.1.10:8088", serverRow.subtitle)
        assertTrue(tree.any { it.name == "Add device" && it.depth == 1 })
        assertTrue(tree.any { it.name == "Home NAS" && it.depth == 1 })
    }

    @Test
    fun `preferences repository persists independent per-pane root visibility and hidden rail buttons`() = kotlinx.coroutines.test.runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = com.example.data.PreferencesRepository(context)
        repo.updatePaneRootVisibility(com.example.model.PaneSide.LEFT) {
            it.copy(showLan = true, showRecentFiles = false)
        }
        repo.updatePaneRootVisibility(com.example.model.PaneSide.RIGHT) {
            it.copy(showAppManager = true, showVault = false)
        }
        repo.setHiddenRailButtons(setOf("ftp_server", "themes"))

        var captured: com.example.model.AppPreferences? = null
        kotlinx.coroutines.flow.FlowCollector<com.example.model.AppPreferences> { value ->
            captured = value
            throw kotlinx.coroutines.CancellationException()
        }.let { collector ->
            runCatching { repo.preferences.collect(collector) }
        }
        val prefs = captured!!
        assertTrue(prefs.leftRootVisibility.showLan)
        assertTrue(!prefs.leftRootVisibility.showRecentFiles)
        assertTrue(prefs.rightRootVisibility.showAppManager)
        assertTrue(!prefs.rightRootVisibility.showVault)
        assertEquals(setOf("ftp_server", "themes"), prefs.hiddenRailButtons)
    }

    @Test
    fun `search directly from main screen virtual root finds any file and folder with live updates`() = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = FileSystemEngine(context)
        val ultra = com.example.data.UltraSearchEngine(context, engine)

        val userDir = File(engine.appFilesDir, "MainSearchProject").apply {
            deleteRecursively()
            mkdirs()
        }
        val nestedDir = File(userDir, "Invoices2026").apply { mkdirs() }
        val nestedFile = File(nestedDir, "quarterly_budget_alpha.txt").apply {
            writeText("Main screen search verification payload")
        }

        try {
            val partialCounts = mutableListOf<Int>()
            val entries = ultra.ensureIndexed(
                root = NodeRef.VirtualRoot,
                scope = com.example.model.UltraSearchScope.ALL_STORAGE,
                prefs = com.example.model.AppPreferences(),
                forceRefresh = true,
                onPartialUpdate = { snap -> partialCounts.add(snap.size) }
            )
            assertTrue("Expected partial streaming snapshots while indexing from VirtualRoot", partialCounts.isNotEmpty())

            // 1. Find folder directly from Main Screen
            val folderRes = ultra.executeQuery(
                entries = entries,
                query = com.example.model.UltraSearchQuery(
                    nameQuery = "Invoices2026",
                    scope = com.example.model.UltraSearchScope.ALL_STORAGE
                )
            )
            assertTrue(
                "Folder Invoices2026 should be found from Main Screen",
                folderRes.hits.any { it.name == "Invoices2026" && it.isDirectory }
            )

            // 2. Find nested file directly from Main Screen
            val fileRes = ultra.executeQuery(
                entries = entries,
                query = com.example.model.UltraSearchQuery(
                    nameQuery = "quarterly_budget_alpha",
                    scope = com.example.model.UltraSearchScope.ALL_STORAGE
                )
            )
            assertTrue(
                "Nested file quarterly_budget_alpha.txt should be found from Main Screen",
                fileRes.hits.any { it.name == "quarterly_budget_alpha.txt" && !it.isDirectory }
            )
        } finally {
            userDir.deleteRecursively()
            ultra.invalidateCache()
        }
        Unit
    }

    @Test
    fun `7z compress browse read extract and zip slip guard work end to end`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = FileSystemEngine(context)
        val ops = FileOperationsHelper(context, engine)

        val workDir = File(context.filesDir, "sevenzip_backtest").apply {
            deleteRecursively()
            mkdirs()
        }
        val srcDir = File(workDir, "src").apply { mkdirs() }
        val nestedDir = File(srcDir, "reports").apply { mkdirs() }
        val fileA = File(srcDir, "hello.txt").apply { writeText("Hello 7-Zip LZMA2!") }
        val fileB = File(nestedDir, "summary.txt").apply { writeText("Nested 7z content") }
        val extractDest = File(workDir, "out").apply { mkdirs() }

        try {
            assertTrue(com.example.util.Formatters.is7zName("backup.7z"))
            assertTrue(com.example.util.Formatters.isArchiveName("backup.7z"))
            assertEquals("application/x-7z-compressed", com.example.util.Formatters.guessMimeType("backup.7z"))

            // Compress both folder and single file into .7z via FileOperationsHelper
            val compressed = ops.compressToArchive(
                sources = listOf(NodeRef.LocalFile(fileA.absolutePath), NodeRef.LocalFile(nestedDir.absolutePath)),
                destDirRef = NodeRef.LocalFile(workDir.absolutePath),
                archiveName = "bundle",
                format = com.example.data.ArchiveCompressionFormat.SEVEN_ZIP
            )
            assertTrue("7z compression should succeed", compressed)
            val archiveFile = File(workDir, "bundle.7z")
            assertTrue("bundle.7z should exist and be non-empty", archiveFile.exists() && archiveFile.length() > 0L)

            val archiveRef = NodeRef.LocalFile(archiveFile.absolutePath)
            assertTrue(engine.is7zArchiveRef(archiveRef))
            assertEquals(
                com.example.data.SevenZipInspectStatus.OK,
                com.example.data.SevenZipTreeHelper.inspectStatus({ archiveFile.inputStream() }, archiveFile)
            )

            // Browse root and subfolder inside .7z via FileSystemEngine
            val rootChildren = engine.listChildrenForRef(
                ref = NodeRef.ZipArchive(archiveRef, "", true),
                prefs = com.example.model.AppPreferences(),
                sortBy = com.example.model.SortBy.NAME,
                sortAscending = true,
                filterQuery = ""
            )
            assertTrue(rootChildren.any { it.name == "hello.txt" && !it.isDirectory })
            assertTrue(rootChildren.any { it.name == "reports" && it.isDirectory })

            val subChildren = engine.listChildrenForRef(
                ref = NodeRef.ZipArchive(archiveRef, "reports", true),
                prefs = com.example.model.AppPreferences(),
                sortBy = com.example.model.SortBy.NAME,
                sortAscending = true,
                filterQuery = ""
            )
            assertEquals(1, subChildren.size)
            assertEquals("summary.txt", subChildren[0].name)

            // Direct read of entry bytes
            val readContent = ops.readTextContent(subChildren[0].nodeRef)
            assertEquals("Nested 7z content", readContent)

            // Extract full archive
            val (extractedCount, msg) = ops.extractArchiveWithMessage(archiveRef, NodeRef.LocalFile(extractDest.absolutePath))
            assertEquals("Extracted count should be 2: $msg", 2, extractedCount)
            assertEquals("Hello 7-Zip LZMA2!", File(extractDest, "bundle/hello.txt").readText())
            assertEquals("Nested 7z content", File(extractDest, "bundle/reports/summary.txt").readText())
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test
    fun `office writer edits and round trips word excel and powerpoint with formulas`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = FileSystemEngine(context)
        val workDir = File(context.filesDir, "office_edit_backtest").apply {
            deleteRecursively()
            mkdirs()
        }

        try {
            // 1. Word .docx write + save + round-trip parse
            val wordFile = File(workDir, "spec.docx")
            val wordDoc = com.example.model.ParsedOfficeDocument.WordDocument(
                title = "Project Spec",
                metadata = com.example.model.OfficeMetadata(title = "Project Spec", author = "Alice"),
                blocks = listOf(
                    com.example.model.WordBlock.Paragraph(
                        runs = listOf(com.example.model.StyledTextRun("Architecture", bold = true)),
                        headingLevel = 1
                    ),
                    com.example.model.WordBlock.Paragraph(
                        runs = listOf(com.example.model.StyledTextRun("Bullet item one")),
                        listLevel = 0
                    ),
                    com.example.model.WordBlock.Table(
                        rows = listOf(listOf("Module", "Status"), listOf("7z", "Ready"))
                    ),
                    com.example.model.WordBlock.PageBreak
                ),
                wordCount = 7
            )
            val savedWord = com.example.data.OfficeDocumentWriter.saveOfficeDocument(
                context = context,
                engine = engine,
                originalRef = NodeRef.LocalFile(wordFile.absolutePath),
                originalTitle = "spec.docx",
                document = wordDoc,
                saveAsCopy = false
            )
            assertTrue("Word save should succeed", savedWord.isSuccess)
            val parsedWord = com.example.data.OfficeDocumentParser.parseBytes(
                "spec.docx",
                wordFile.readBytes()
            ).getOrThrow() as com.example.model.ParsedOfficeDocument.WordDocument
            assertEquals("Project Spec", parsedWord.title)
            assertEquals("Alice", parsedWord.metadata.author)
            val wordParas = parsedWord.blocks.filterIsInstance<com.example.model.WordBlock.Paragraph>()
            assertEquals(1, wordParas[0].headingLevel)
            assertEquals("Architecture", wordParas[0].plainText)
            assertEquals(0, wordParas[1].listLevel)
            assertEquals("Bullet item one", wordParas[1].plainText)
            val tables = parsedWord.blocks.filterIsInstance<com.example.model.WordBlock.Table>()
            assertEquals("7z", tables[0].rows[1][0])
            assertTrue(parsedWord.blocks.any { it == com.example.model.WordBlock.PageBreak })

            // 2. Excel .xlsx write + formula evaluation + round-trip parse
            val xlsxFile = File(workDir, "budget.xlsx")
            val excelDoc = com.example.model.ParsedOfficeDocument.SpreadsheetDocument(
                title = "Budget",
                metadata = com.example.model.OfficeMetadata(title = "Budget", author = "Bob"),
                sheets = listOf(
                    com.example.model.SheetData(
                        name = "Q1",
                        rows = listOf(
                            listOf(com.example.model.ExcelCell("Item"), com.example.model.ExcelCell("Cost")),
                            listOf(com.example.model.ExcelCell("Host"), com.example.model.ExcelCell("120", isNumeric = true)),
                            listOf(com.example.model.ExcelCell("Domain"), com.example.model.ExcelCell("30", isNumeric = true)),
                            listOf(com.example.model.ExcelCell("Total"), com.example.model.ExcelCell("", isNumeric = true, formula = "=SUM(B2:B3)"))
                        ),
                        columnCount = 2
                    ),
                    com.example.model.SheetData(
                        name = "Notes",
                        rows = listOf(listOf(com.example.model.ExcelCell("Approved"))),
                        columnCount = 1
                    )
                )
            )
            val savedXlsx = com.example.data.OfficeDocumentWriter.saveOfficeDocument(
                context = context,
                engine = engine,
                originalRef = NodeRef.LocalFile(xlsxFile.absolutePath),
                originalTitle = "budget.xlsx",
                document = excelDoc,
                saveAsCopy = false
            )
            assertTrue("Excel save should succeed", savedXlsx.isSuccess)
            val parsedXlsx = com.example.data.OfficeDocumentParser.parseBytes(
                "budget.xlsx",
                xlsxFile.readBytes()
            ).getOrThrow() as com.example.model.ParsedOfficeDocument.SpreadsheetDocument
            assertEquals(2, parsedXlsx.sheets.size)
            assertEquals("Q1", parsedXlsx.sheets[0].name)
            assertEquals("150", parsedXlsx.sheets[0].rows[3][1].value)
            assertEquals("=SUM(B2:B3)", parsedXlsx.sheets[0].rows[3][1].formula)
            assertEquals("Approved", parsedXlsx.sheets[1].rows[0][0].value)

            // 3. PowerPoint .pptx write + round-trip parse
            val pptxFile = File(workDir, "deck.pptx")
            val pptDoc = com.example.model.ParsedOfficeDocument.PresentationDocument(
                title = "Launch",
                metadata = com.example.model.OfficeMetadata(title = "Launch", author = "Carol"),
                slides = listOf(
                    com.example.model.SlideContent(
                        number = 1,
                        title = "Welcome",
                        subtitle = "2026 Roadmap",
                        bodyParagraphs = listOf(
                            com.example.model.WordBlock.Paragraph(listOf(com.example.model.StyledTextRun("Ship fast", bold = true)), listLevel = 0)
                        ),
                        tables = listOf(com.example.model.SlideTable(listOf(listOf("K", "V"), listOf("A", "1")))),
                        images = emptyList(),
                        speakerNotes = "Greet the team"
                    )
                )
            )
            val savedPptx = com.example.data.OfficeDocumentWriter.saveOfficeDocument(
                context = context,
                engine = engine,
                originalRef = NodeRef.LocalFile(pptxFile.absolutePath),
                originalTitle = "deck.pptx",
                document = pptDoc,
                saveAsCopy = false
            )
            assertTrue("PowerPoint save should succeed", savedPptx.isSuccess)
            val parsedPptx = com.example.data.OfficeDocumentParser.parseBytes(
                "deck.pptx",
                pptxFile.readBytes()
            ).getOrThrow() as com.example.model.ParsedOfficeDocument.PresentationDocument
            assertEquals(1, parsedPptx.slides.size)
            assertEquals("Welcome", parsedPptx.slides[0].title)
            assertEquals("2026 Roadmap", parsedPptx.slides[0].subtitle)
            assertEquals("Ship fast", parsedPptx.slides[0].bodyParagraphs[0].plainText)
            assertEquals("Greet the team", parsedPptx.slides[0].speakerNotes)
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test
    @Config(
        shadows = [
            ShadowTestPdfDocument::class,
            ShadowTestPdfDocumentPage::class,
            ShadowTestPdfRenderer::class,
            ShadowTestPdfRendererPage::class
        ]
    )
    fun `pdf editor rotates pages inserts blank page adds strokes and notes and saves valid pdf`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = FileSystemEngine(context)
        val workDir = File(context.filesDir, "pdf_edit_backtest").apply {
            deleteRecursively()
            mkdirs()
        }
        val srcPdf = File(workDir, "contract.pdf")

        try {
            // Create a valid 2-page PDF using Android PdfDocument
            val initialPdf = android.graphics.pdf.PdfDocument()
            for (p in 1..2) {
                val info = android.graphics.pdf.PdfDocument.PageInfo.Builder(400, 600, p).create()
                val page = initialPdf.startPage(info)
                page.canvas.drawColor(android.graphics.Color.WHITE)
                initialPdf.finishPage(page)
            }
            srcPdf.outputStream().use { initialPdf.writeTo(it) }
            initialPdf.close()
            assertTrue(srcPdf.exists() && srcPdf.length() > 0L)

            val ops = listOf(
                com.example.data.PdfPageTransform(
                    pageId = "p0",
                    sourcePageIndex = 0,
                    rotationDegrees = 90,
                    aspectRatio = 600f / 400f
                ),
                com.example.data.PdfPageTransform(
                    pageId = "blank1",
                    sourcePageIndex = null,
                    rotationDegrees = 0,
                    aspectRatio = 595f / 842f
                ),
                com.example.data.PdfPageTransform(
                    pageId = "p1",
                    sourcePageIndex = 1,
                    rotationDegrees = 0,
                    aspectRatio = 400f / 600f
                )
            )
            val edits = mapOf(
                "p0" to com.example.data.PdfPageOverlayEdits(
                    strokes = listOf(
                        com.example.data.PdfStrokeAnnotation(
                            points = listOf(
                                com.example.data.PdfNormPoint(0.1f, 0.2f),
                                com.example.data.PdfNormPoint(0.8f, 0.4f)
                            ),
                            colorArgb = android.graphics.Color.RED,
                            widthRatio = 0.01f,
                            isHighlight = false
                        )
                    ),
                    notes = listOf(
                        com.example.data.PdfTextAnnotation(
                            id = "n1",
                            x = 0.2f,
                            y = 0.5f,
                            text = "Signed OK",
                            colorArgb = android.graphics.Color.BLUE
                        )
                    )
                )
            )

            // Save as copy first
            val copyRes = com.example.data.PdfEditorHelper.saveEditedPdf(
                context = context,
                engine = engine,
                originalRef = NodeRef.LocalFile(srcPdf.absolutePath),
                originalTitle = "contract.pdf",
                pageOps = ops,
                pageEdits = edits,
                saveAsCopy = true
            )
            assertTrue("PDF save copy should succeed: ${copyRes.exceptionOrNull()}", copyRes.isSuccess)
            val copySaved = copyRes.getOrThrow()
            assertEquals("contract_edited.pdf", copySaved.title)
            val copyFile = File((copySaved.nodeRef as NodeRef.LocalFile).path)
            assertTrue(copyFile.exists() && copyFile.length() > 0L)
            assertEquals("%PDF-", copyFile.inputStream().use { ByteArray(5).apply { it.read(this) }.decodeToString() })

            // Verify saved copy has 3 pages with expected rotated + blank dimensions
            android.os.ParcelFileDescriptor.open(copyFile, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                android.graphics.pdf.PdfRenderer(pfd).use { renderer ->
                    assertEquals(3, renderer.pageCount)
                    renderer.openPage(0).use { p0 ->
                        assertEquals(600, p0.width)
                        assertEquals(400, p0.height)
                    }
                    renderer.openPage(1).use { p1 ->
                        assertEquals(595, p1.width)
                        assertEquals(842, p1.height)
                    }
                    renderer.openPage(2).use { p2 ->
                        assertEquals(400, p2.width)
                        assertEquals(600, p2.height)
                    }
                }
            }

            // In-place save also succeeds cleanly
            val overwriteRes = com.example.data.PdfEditorHelper.saveEditedPdf(
                context = context,
                engine = engine,
                originalRef = NodeRef.LocalFile(srcPdf.absolutePath),
                originalTitle = "contract.pdf",
                pageOps = ops,
                pageEdits = edits,
                saveAsCopy = false
            )
            assertTrue("PDF overwrite save should succeed: ${overwriteRes.exceptionOrNull()}", overwriteRes.isSuccess)
            assertEquals("%PDF-", srcPdf.inputStream().use { ByteArray(5).apply { it.read(this) }.decodeToString() })
        } finally {
            workDir.deleteRecursively()
        }
    }

    @org.robolectric.annotation.Implements(android.graphics.pdf.PdfDocument::class)
    class ShadowTestPdfDocument {
        private val pages = mutableListOf<android.graphics.pdf.PdfDocument.PageInfo>()
        private var closed = false

        @org.robolectric.annotation.Implementation
        protected fun __constructor__() {
            closed = false
        }

        @org.robolectric.annotation.Implementation
        protected fun startPage(pageInfo: android.graphics.pdf.PdfDocument.PageInfo?): android.graphics.pdf.PdfDocument.Page {
            check(!closed) { "document is closed!" }
            val info = requireNotNull(pageInfo)
            val bmp = android.graphics.Bitmap.createBitmap(
                info.pageWidth.coerceAtLeast(1),
                info.pageHeight.coerceAtLeast(1),
                android.graphics.Bitmap.Config.ARGB_8888
            )
            val canvas = android.graphics.Canvas(bmp)
            val page = org.robolectric.shadow.api.Shadow.newInstanceOf(android.graphics.pdf.PdfDocument.Page::class.java)
            val shadowPage = org.robolectric.shadow.api.Shadow.extract<ShadowTestPdfDocumentPage>(page)
            shadowPage.canvas = canvas
            shadowPage.info = info
            pages.add(info)
            return page
        }

        @org.robolectric.annotation.Implementation
        protected fun finishPage(page: android.graphics.pdf.PdfDocument.Page?) {
            check(!closed) { "document is closed!" }
        }

        @org.robolectric.annotation.Implementation
        protected fun getPages(): MutableList<android.graphics.pdf.PdfDocument.PageInfo> = pages

        @org.robolectric.annotation.Implementation
        protected fun writeTo(out: java.io.OutputStream?) {
            check(!closed) { "document is closed!" }
            val dims = pages.joinToString(",") { "${it.pageWidth}x${it.pageHeight}" }
            val payload = "%PDF-1.4\n%XPLORE_PAGES:$dims\n1 0 obj\n<< /Type /Catalog >>\nendobj\n%%EOF\n"
            out?.write(payload.toByteArray(Charsets.UTF_8))
        }

        @org.robolectric.annotation.Implementation
        protected fun close() {
            closed = true
        }
    }

    @org.robolectric.annotation.Implements(android.graphics.pdf.PdfDocument.Page::class)
    class ShadowTestPdfDocumentPage {
        @JvmField var canvas: android.graphics.Canvas? = null
        @JvmField var info: android.graphics.pdf.PdfDocument.PageInfo? = null

        @org.robolectric.annotation.Implementation
        protected fun getCanvas(): android.graphics.Canvas = requireNotNull(canvas)

        @org.robolectric.annotation.Implementation
        protected fun getInfo(): android.graphics.pdf.PdfDocument.PageInfo = requireNotNull(info)
    }

    @org.robolectric.annotation.Implements(android.graphics.pdf.PdfRenderer::class)
    class ShadowTestPdfRenderer {
        private var dims: List<Pair<Int, Int>> = emptyList()
        private var closed = false

        @org.robolectric.annotation.Implementation
        protected fun __constructor__(input: android.os.ParcelFileDescriptor?) {
            val fd = requireNotNull(input)
            val text = java.io.FileInputStream(fd.fileDescriptor).readBytes().toString(Charsets.UTF_8)
            val marker = Regex("%XPLORE_PAGES:([^\\n]+)").find(text)?.groupValues?.getOrNull(1).orEmpty()
            dims = if (marker.isBlank()) {
                listOf(595 to 842)
            } else {
                marker.split(',').mapNotNull { token ->
                    val parts = token.split('x')
                    if (parts.size == 2) {
                        val w = parts[0].trim().toIntOrNull()
                        val h = parts[1].trim().toIntOrNull()
                        if (w != null && h != null) w to h else null
                    } else null
                }.ifEmpty { listOf(595 to 842) }
            }
        }

        @org.robolectric.annotation.Implementation
        protected fun getPageCount(): Int = dims.size

        @org.robolectric.annotation.Implementation
        protected fun openPage(index: Int): android.graphics.pdf.PdfRenderer.Page {
            check(!closed) { "Already closed" }
            val (w, h) = dims[index]
            val page = org.robolectric.shadow.api.Shadow.newInstanceOf(android.graphics.pdf.PdfRenderer.Page::class.java)
            val shadow = org.robolectric.shadow.api.Shadow.extract<ShadowTestPdfRendererPage>(page)
            shadow.pageIndex = index
            shadow.pageWidth = w
            shadow.pageHeight = h
            return page
        }

        @org.robolectric.annotation.Implementation
        protected fun close() {
            closed = true
        }
    }

    @org.robolectric.annotation.Implements(android.graphics.pdf.PdfRenderer.Page::class)
    class ShadowTestPdfRendererPage {
        var pageIndex: Int = 0
        var pageWidth: Int = 595
        var pageHeight: Int = 842

        @org.robolectric.annotation.Implementation
        protected fun getIndex(): Int = pageIndex

        @org.robolectric.annotation.Implementation
        protected fun getWidth(): Int = pageWidth

        @org.robolectric.annotation.Implementation
        protected fun getHeight(): Int = pageHeight

        @org.robolectric.annotation.Implementation
        protected fun render(
            destination: android.graphics.Bitmap?,
            destClip: android.graphics.Rect?,
            transform: android.graphics.Matrix?,
            renderMode: Int
        ) {
            destination?.let {
                android.graphics.Canvas(it).drawColor(android.graphics.Color.WHITE)
            }
        }

        @org.robolectric.annotation.Implementation
        protected fun close() {}
    }

    @Test
    fun `rar5 stored archive browse read and extract work end to end and detect encrypted or compressed status`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = FileSystemEngine(context)
        val ops = FileOperationsHelper(context, engine)

        val workDir = File(context.filesDir, "rar5_backtest").apply {
            deleteRecursively()
            mkdirs()
        }
        val extractDest = File(workDir, "out").apply { mkdirs() }

        fun encodeVint(value: Long): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            var v = value
            while (true) {
                var b = (v and 0x7FL).toInt()
                v = v ushr 7
                if (v != 0L) b = b or 0x80
                out.write(b)
                if (v == 0L) break
            }
            return out.toByteArray()
        }

        fun buildRar5ArchiveBytes(
            entryName: String,
            payload: ByteArray,
            compressionMethod: Int = 0,
            encryptedHeader: Boolean = false
        ): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            // RAR5 magic
            out.write(byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x01, 0x00))

            if (encryptedHeader) {
                val hdr = byteArrayOf(4, 0) // headerType=4 (encrypted header), flags=0
                out.write(ByteArray(4))
                out.write(encodeVint(hdr.size.toLong()))
                out.write(hdr)
                return out.toByteArray()
            }

            // File header (type 2, flags = 0x0002 -> dataPresent)
            val nameBytes = entryName.toByteArray(Charsets.UTF_8)
            val body = java.io.ByteArrayOutputStream().apply {
                write(encodeVint(2L)) // headerType
                write(encodeVint(0x0002L)) // headerFlags (has data)
                write(encodeVint(payload.size.toLong())) // dataSize
                write(encodeVint(0L)) // fileFlags
                write(encodeVint(payload.size.toLong())) // unpackedSize
                write(encodeVint(0L)) // attributes
                write(encodeVint(((compressionMethod and 0x07) shl 7).toLong())) // compInfo
                write(encodeVint(0L)) // hostOs
                write(encodeVint(nameBytes.size.toLong()))
                write(nameBytes)
            }.toByteArray()
            out.write(ByteArray(4)) // header CRC placeholder
            out.write(encodeVint(body.size.toLong()))
            out.write(body)
            out.write(payload)

            // End of archive (type 5)
            val endHdr = byteArrayOf(5, 0)
            out.write(ByteArray(4))
            out.write(encodeVint(endHdr.size.toLong()))
            out.write(endHdr)
            return out.toByteArray()
        }

        try {
            assertTrue(com.example.util.Formatters.isRarName("package.rar"))
            assertTrue(com.example.util.Formatters.isArchiveName("package.rar"))
            assertEquals("application/vnd.rar", com.example.util.Formatters.guessMimeType("package.rar"))

            // 1. Valid stored RAR5 browse + read + extract
            val rarFile = File(workDir, "sample.rar")
            rarFile.writeBytes(buildRar5ArchiveBytes("docs/readme.txt", "Hello RAR5 Stored!".toByteArray(Charsets.UTF_8)))
            val rarRef = NodeRef.LocalFile(rarFile.absolutePath)
            assertTrue(engine.isRarArchiveRef(rarRef))
            assertEquals(
                com.example.data.RarInspectStatus.OK,
                com.example.data.RarTreeHelper.inspectStatus({ rarFile.inputStream() }, rarFile)
            )

            val rootEntries = engine.listChildrenForRef(
                ref = NodeRef.ZipArchive(rarRef, "", true),
                prefs = com.example.model.AppPreferences(),
                sortBy = com.example.model.SortBy.NAME,
                sortAscending = true,
                filterQuery = ""
            )
            assertEquals(1, rootEntries.size)
            assertEquals("docs", rootEntries[0].name)
            assertTrue(rootEntries[0].isDirectory)

            val docEntries = engine.listChildrenForRef(
                ref = NodeRef.ZipArchive(rarRef, "docs", true),
                prefs = com.example.model.AppPreferences(),
                sortBy = com.example.model.SortBy.NAME,
                sortAscending = true,
                filterQuery = ""
            )
            assertEquals(1, docEntries.size)
            assertEquals("readme.txt", docEntries[0].name)
            assertEquals("Hello RAR5 Stored!", ops.readTextContent(docEntries[0].nodeRef))

            val (count, msg) = ops.extractArchiveWithMessage(rarRef, NodeRef.LocalFile(extractDest.absolutePath))
            assertEquals("Expected 1 extracted RAR file: $msg", 1, count)
            assertEquals("Hello RAR5 Stored!", File(extractDest, "sample/docs/readme.txt").readText())

            // 2. RAR5 compressed status reporting
            val compRar = File(workDir, "compressed.rar")
            compRar.writeBytes(buildRar5ArchiveBytes("a.bin", byteArrayOf(1, 2, 3), compressionMethod = 3))
            val (compCount, compMsg) = ops.extractArchiveWithMessage(
                NodeRef.LocalFile(compRar.absolutePath),
                NodeRef.LocalFile(extractDest.absolutePath)
            )
            assertEquals(0, compCount)
            assertTrue("Expected RAR5 compressed status message, got: $compMsg", compMsg.contains("RAR5 compressed"))

            // 3. Encrypted RAR header status reporting
            val encRar = File(workDir, "secret.rar")
            encRar.writeBytes(buildRar5ArchiveBytes("x.txt", byteArrayOf(), encryptedHeader = true))
            val (encCount, encMsg) = ops.extractArchiveWithMessage(
                NodeRef.LocalFile(encRar.absolutePath),
                NodeRef.LocalFile(extractDest.absolutePath)
            )
            assertEquals(0, encCount)
            assertTrue("Expected encrypted RAR status message, got: $encMsg", encMsg.contains("Password-protected"))
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test
    fun `custom name copy text encoding and configuration preferences work end to end`() = kotlinx.coroutines.test.runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = FileSystemEngine(context)
        val ops = FileOperationsHelper(context, engine)
        val repo = com.example.data.PreferencesRepository(context)

        val workDir = File(context.filesDir, "config_ops_backtest").apply {
            deleteRecursively()
            mkdirs()
        }
        val destDir = File(workDir, "dest").apply { mkdirs() }
        val srcFile = File(workDir, "original.txt").apply {
            // Latin-1 encoded character (e.g. 'é' = 0xE9)
            writeBytes("Caf\u00E9".toByteArray(java.nio.charset.Charset.forName("iso-8859-1")))
        }
        val apkFile = File(workDir, "sample.apk").apply { writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04)) }

        try {
            // 1. Custom renamed copy (like pencil edit in Copy-to-opposite dialog)
            val copied = ops.copyNodeTo(
                NodeRef.LocalFile(srcFile.absolutePath),
                NodeRef.LocalFile(destDir.absolutePath),
                sourceName = "renamed_copy.txt"
            )
            assertTrue(copied)
            val destCopy = File(destDir, "renamed_copy.txt")
            assertTrue(destCopy.exists())

            // 2. Reading with ISO-8859-1 text encoding
            val decoded = ops.readTextContent(NodeRef.LocalFile(destCopy.absolutePath), charsetName = "iso-8859-1")
            assertEquals("Caf\u00E9", decoded)

            // 3. openApkAsZip flag controls APK archive flag in listing & Formatters
            assertTrue(!com.example.util.Formatters.isArchiveName("sample.apk", openApkAsZip = false))
            assertTrue(com.example.util.Formatters.isArchiveName("sample.apk", openApkAsZip = true))
            val listDefault = engine.listChildrenForRef(
                ref = NodeRef.LocalFile(workDir.absolutePath),
                prefs = com.example.model.AppPreferences(openApkAsZip = false, sortReversed = false),
                sortBy = com.example.model.SortBy.NAME,
                sortAscending = true,
                filterQuery = ""
            )
            assertTrue(!listDefault.first { it.name == apkFile.name }.isArchive)
            val listApkZip = engine.listChildrenForRef(
                ref = NodeRef.LocalFile(workDir.absolutePath),
                prefs = com.example.model.AppPreferences(openApkAsZip = true, sortReversed = true),
                sortBy = com.example.model.SortBy.NAME,
                sortAscending = true,
                filterQuery = ""
            )
            assertTrue(listApkZip.first { it.name == apkFile.name }.isArchive)

            // 4. PreferencesRepository Configuration setters persist accurately
            repo.setRootAccessMode(com.example.model.RootAccessMode.SUPERUSER)
            repo.setGridMode(com.example.model.GridModeOption.ENABLED)
            repo.setSortMediaBy(com.example.model.SortMediaBy.DATE)
            repo.setSortReversed(true)
            repo.setSortFoldersBy(com.example.model.SortFoldersBy.SIZE)
            repo.setTextEncoding("iso-8859-1")
            repo.setRecycleBinMode(com.example.model.RecycleBinMode.ASK)
            repo.setDarkThemeOption(com.example.model.DarkThemeOption.DARK)
            repo.setRailLongPressActions(mapOf("copy" to "move", "paste" to "clear_clipboard"))
            repo.setPortraitToolbarButtons(
                setOf(com.example.model.PortraitToolbarButton.FIND, com.example.model.PortraitToolbarButton.SWITCH_PANE)
            )

            var captured: com.example.model.AppPreferences? = null
            kotlinx.coroutines.flow.FlowCollector<com.example.model.AppPreferences> { value ->
                captured = value
                throw kotlinx.coroutines.CancellationException()
            }.let { collector ->
                runCatching { repo.preferences.collect(collector) }
            }
            val saved = captured!!
            assertEquals(com.example.model.RootAccessMode.SUPERUSER, saved.rootAccessMode)
            assertEquals(com.example.model.GridModeOption.ENABLED, saved.gridMode)
            assertEquals(com.example.model.SortMediaBy.DATE, saved.sortMediaBy)
            assertTrue(saved.sortReversed)
            assertEquals(com.example.model.SortFoldersBy.SIZE, saved.sortFoldersBy)
            assertEquals("iso-8859-1", saved.textEncoding)
            assertEquals(com.example.model.RecycleBinMode.ASK, saved.recycleBinMode)
            assertEquals(com.example.model.DarkThemeOption.DARK, saved.darkThemeOption)
            assertEquals("clear_clipboard", saved.railLongPressActions["paste"])
            assertTrue(com.example.model.PortraitToolbarButton.FIND in saved.portraitToolbarButtons)
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test
    fun `multi select copies all selected files via opposite pane context menu filter and clipboard`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val workDir = File(app.filesDir, "multi_select_copy_regression").apply {
            deleteRecursively()
            mkdirs()
        }
        val srcDir = File(workDir, "src").apply { mkdirs() }
        val dstDir = File(workDir, "dst").apply { mkdirs() }
        val pasteDir = File(workDir, "paste_dst").apply { mkdirs() }

        File(srcDir, "alpha.txt").writeText("content-alpha")
        File(srcDir, "beta.txt").writeText("content-beta")
        File(srcDir, "gamma.txt").writeText("content-gamma")
        File(srcDir, "delta.txt").writeText("content-delta")

        val vm = com.example.viewmodel.XPlorerViewModel(app)

        fun awaitCondition(timeoutMs: Long = 5000L, predicate: () -> Boolean) {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                if (predicate()) return
                Thread.sleep(25)
            }
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        }

        try {
            vm.navigateInto(com.example.model.PaneSide.LEFT, "src", NodeRef.LocalFile(srcDir.absolutePath))
            vm.navigateInto(com.example.model.PaneSide.RIGHT, "dst", NodeRef.LocalFile(dstDir.absolutePath))
            awaitCondition {
                vm.leftPane.value.items.size == 4 &&
                    vm.rightPane.value.currentRootRef == NodeRef.LocalFile(dstDir.absolutePath) &&
                    !vm.leftPane.value.isLoading &&
                    !vm.rightPane.value.isLoading
            }

            val itemsByName = vm.leftPane.value.items.associateBy { it.name }
            val alpha = itemsByName.getValue("alpha.txt")
            val beta = itemsByName.getValue("beta.txt")
            val gamma = itemsByName.getValue("gamma.txt")
            val delta = itemsByName.getValue("delta.txt")

            // Select alpha and beta via checkbox toggle, and gamma via row tap while in multi-select mode
            vm.toggleSelect(com.example.model.PaneSide.LEFT, alpha)
            vm.toggleSelect(com.example.model.PaneSide.LEFT, beta)
            vm.openNode(com.example.model.PaneSide.LEFT, gamma)

            // Synchronous selection state check (no IO refresh lag)
            val expectedNames = setOf("alpha.txt", "beta.txt", "gamma.txt")
            assertEquals(3, vm.leftPane.value.selectedIds.size)
            assertEquals(
                expectedNames,
                vm.leftPane.value.items.filter { it.isSelected }.map { it.name }.toSet()
            )
            assertEquals(
                expectedNames,
                vm.getSelectedItems(com.example.model.PaneSide.LEFT).map { it.name }.toSet()
            )
            assertEquals(
                expectedNames,
                vm.getActionTargets(com.example.model.PaneSide.LEFT).map { it.name }.toSet()
            )

            // Context-menu target resolution preserves ALL selected items even when long-pressing another row
            assertEquals(
                expectedNames,
                vm.resolveContextActionTargets(com.example.model.PaneSide.LEFT, gamma).map { it.name }.toSet()
            )
            assertEquals(
                expectedNames,
                vm.resolveContextActionTargets(com.example.model.PaneSide.LEFT, delta).map { it.name }.toSet()
            )

            // Filtering to only "gamma" must still retain alpha and beta in selected items
            vm.setFilterQuery(com.example.model.PaneSide.LEFT, "gamma")
            awaitCondition {
                vm.leftPane.value.items.size == 1 && !vm.leftPane.value.isLoading
            }
            assertEquals(
                expectedNames,
                vm.getSelectedItems(com.example.model.PaneSide.LEFT).map { it.name }.toSet()
            )

            // Copy to opposite pane must copy ALL 3 selected files (not just the last selected)
            vm.copyOrMoveToOpposite(com.example.model.PaneSide.LEFT, isMove = false)
            awaitCondition {
                File(dstDir, "alpha.txt").exists() &&
                    File(dstDir, "beta.txt").exists() &&
                    File(dstDir, "gamma.txt").exists() &&
                    vm.leftPane.value.selectedIds.isEmpty()
            }

            assertEquals("content-alpha", File(dstDir, "alpha.txt").readText())
            assertEquals("content-beta", File(dstDir, "beta.txt").readText())
            assertEquals("content-gamma", File(dstDir, "gamma.txt").readText())
            assertTrue("Unselected file must not be copied", !File(dstDir, "delta.txt").exists())

            // When nothing is selected, context-menu target falls back to clicked item
            assertEquals(
                listOf("delta.txt"),
                vm.resolveContextActionTargets(com.example.model.PaneSide.LEFT, delta).map { it.name }
            )

            // Clear filter, re-select 3 files, copy to clipboard, and paste into pasteDir on right pane
            vm.setFilterQuery(com.example.model.PaneSide.LEFT, "")
            vm.navigateInto(com.example.model.PaneSide.RIGHT, "paste_dst", NodeRef.LocalFile(pasteDir.absolutePath))
            awaitCondition {
                vm.leftPane.value.items.size == 4 &&
                    vm.rightPane.value.currentRootRef == NodeRef.LocalFile(pasteDir.absolutePath) &&
                    !vm.leftPane.value.isLoading &&
                    !vm.rightPane.value.isLoading
            }

            val refreshed = vm.leftPane.value.items.associateBy { it.name }
            vm.toggleSelect(com.example.model.PaneSide.LEFT, refreshed.getValue("alpha.txt"))
            vm.toggleSelect(com.example.model.PaneSide.LEFT, refreshed.getValue("beta.txt"))
            vm.toggleSelect(com.example.model.PaneSide.LEFT, refreshed.getValue("delta.txt"))

            vm.copyToClipboard(com.example.model.PaneSide.LEFT)
            assertEquals(3, vm.clipboardItems.value.size)

            vm.pasteFromClipboard(com.example.model.PaneSide.RIGHT)
            awaitCondition {
                File(pasteDir, "alpha.txt").exists() &&
                    File(pasteDir, "beta.txt").exists() &&
                    File(pasteDir, "delta.txt").exists() &&
                    vm.clipboardItems.value.isEmpty()
            }

            assertEquals("content-alpha", File(pasteDir, "alpha.txt").readText())
            assertEquals("content-beta", File(pasteDir, "beta.txt").readText())
            assertEquals("content-delta", File(pasteDir, "delta.txt").readText())
            assertTrue("Unselected gamma.txt must not be pasted", !File(pasteDir, "gamma.txt").exists())
        } finally {
            vm.clearSelection(com.example.model.PaneSide.LEFT)
            workDir.deleteRecursively()
        }
    }

    @Test
    fun `auto link sd card discovers removable volume deduplicates saf root and indexes for search`() = kotlinx.coroutines.test.runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fakeSdRoot = File(context.filesDir, "SD9A-4B2C").apply {
            deleteRecursively()
            mkdirs()
        }
        val sdPhotosDir = File(fakeSdRoot, "DCIM").apply { mkdirs() }
        val sdFile = File(sdPhotosDir, "vacation_sdcard_note.txt").apply {
            writeText("Stored on external SD card")
        }

        try {
            val engine = FileSystemEngine(
                context = context,
                extraRemovableRootsProvider = { listOf(fakeSdRoot) }
            )
            val sdTreeUri = "content://com.android.externalstorage.documents/tree/SD9A-4B2C%3A"
            val primaryTreeUri = "content://com.android.externalstorage.documents/tree/primary%3ADownload"

            // 1. SAF volume UUID extraction distinguishes removable SD card roots from primary storage
            assertEquals("SD9A-4B2C", engine.safHelper.extractRemovableVolumeUuid(sdTreeUri))
            assertTrue(engine.safHelper.isRemovableVolumeRootUri(sdTreeUri))
            assertEquals(null, engine.safHelper.extractRemovableVolumeUuid(primaryTreeUri))
            assertTrue(!engine.safHelper.isRemovableVolumeRootUri(primaryTreeUri))

            // 2. Auto-discovery finds the removable SD card and links matching SAF tree without duplicates
            val prefsWithMatchingSaf = com.example.model.AppPreferences(
                linkedFolders = listOf(com.example.model.LinkedSafFolder(sdTreeUri, "SD Card (SD9A-4B2C)"))
            )
            val discovered = engine.discoverRemovableStorageVolumes(prefsWithMatchingSaf)
            val sdVol = discovered.firstOrNull { it.uuid == "SD9A-4B2C" }
            assertTrue("Expected SD card volume SD9A-4B2C to be auto-discovered", sdVol != null)
            assertTrue(sdVol!!.isAutoLinked)
            assertTrue(sdVol.isLocallyReadable)
            assertEquals(sdTreeUri, sdVol.matchedSafTreeUri)

            // 3. Virtual root auto-displays the SD card right under Internal shared storage without duplicating SAF entry
            val rootItems = engine.listChildrenForRef(
                ref = NodeRef.VirtualRoot,
                prefs = prefsWithMatchingSaf,
                sortBy = com.example.model.SortBy.NAME,
                sortAscending = true,
                filterQuery = "",
                paneSide = com.example.model.PaneSide.LEFT
            )
            val sdRows = rootItems.filter { it.iconType == com.example.model.NodeIconType.ROOT_SD_CARD }
            assertEquals("SD card should appear once without duplicating SAF entry", 1, sdRows.size)
            assertEquals(NodeRef.LocalFile(fakeSdRoot.absolutePath), sdRows.first().nodeRef)

            // 4. UltraSearchEngine ALL_STORAGE automatically indexes files on the auto-linked SD card
            val searchEngine = com.example.data.UltraSearchEngine(context, engine)
            val indexed = searchEngine.ensureIndexed(
                root = NodeRef.VirtualRoot,
                scope = com.example.model.UltraSearchScope.ALL_STORAGE,
                prefs = com.example.model.AppPreferences(),
                forceRefresh = true
            )
            assertTrue(
                "Expected SD card file to be indexed in ALL_STORAGE search",
                indexed.any { it.name == sdFile.name }
            )

            // 5. Safe computeStorageStats never throws on missing/ejected directories
            val (usedMissing, totalMissing) = engine.computeStorageStats(File(context.filesDir, "nonexistent_sd_volume"))
            assertEquals(0L, usedMissing)
            assertEquals(0L, totalMissing)

            // 6. Targeted SD card OpenDocumentTree intent is built cleanly
            val intent = engine.safHelper.buildRemovableVolumeTreeIntent("SD9A-4B2C")
            assertEquals(android.content.Intent.ACTION_OPEN_DOCUMENT_TREE, intent.action)
        } finally {
            fakeSdRoot.deleteRecursively()
        }
    }
}






