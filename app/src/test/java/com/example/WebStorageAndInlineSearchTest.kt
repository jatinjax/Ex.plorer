package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.CloudOAuthHelper
import com.example.model.CloudProvider
import com.example.model.NodeIconType
import com.example.model.NodeRef
import com.example.model.PaneSide
import com.example.model.SearchHit
import com.example.model.ToolOverlay
import com.example.model.TreeNodeItem
import com.example.ui.components.AddCloudServerDialog
import com.example.ui.components.ChooseGoogleAccountDialog
import com.example.ui.theme.XPlorerTheme
import com.example.viewmodel.XPlorerViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class WebStorageAndInlineSearchTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun awaitCondition(timeoutMs: Long = 5_000L, check: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            shadowOf(Looper.getMainLooper()).idle()
            if (check()) return
            Thread.sleep(25L)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `inline pane search finds matching files inside nested subfolders instead of showing empty`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val rootDir = File(app.cacheDir, "inline_search_root_${System.currentTimeMillis()}").apply { mkdirs() }
        val downloadDir = File(rootDir, "Download").apply { mkdirs() }
        val tripsDir = File(rootDir, "Documents/Trips").apply { mkdirs() }
        val gpsTrack = File(downloadDir, "gps_track_2026.gpx").apply { writeText("<gpx/>") }
        val gpsNotes = File(tripsDir, "my_gps_notes.txt").apply { writeText("coordinates") }
        File(rootDir, "readme.txt").apply { writeText("unrelated") }

        val vm = XPlorerViewModel(app)
        try {
            vm.navigateInto(PaneSide.LEFT, "Internal shared storage", NodeRef.LocalFile(rootDir.absolutePath))
            shadowOf(Looper.getMainLooper()).idle()
            vm.setFilterQuery(PaneSide.LEFT, "gps")

            awaitCondition {
                val st = vm.leftPane.value
                !st.isLoading && st.items.any { it.name == gpsTrack.name } && st.items.any { it.name == gpsNotes.name }
            }

            val foundNames = vm.leftPane.value.items.map { it.name }.toSet()
            assertTrue("Expected gps_track_2026.gpx in nested Download/ to be found, got $foundNames", gpsTrack.name in foundNames)
            assertTrue("Expected my_gps_notes.txt in nested Documents/Trips/ to be found, got $foundNames", gpsNotes.name in foundNames)
            assertTrue("Unrelated file should not match", "readme.txt" !in foundNames)
        } finally {
            rootDir.deleteRecursively()
        }
    }

    @Test
    fun `add server popup displays all reference cloud providers and triggers selection`() {
        var picked: CloudProvider? = null
        composeRule.setContent {
            XPlorerTheme {
                AddCloudServerDialog(
                    connectedAccounts = emptyList(),
                    onSelectProvider = { picked = it },
                    onManageConnected = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("Add server").assertIsDisplayed()
        val expected = listOf(
            CloudProvider.GOOGLE_DRIVE to "Google Drive",
            CloudProvider.DROPBOX to "Dropbox",
            CloudProvider.ONEDRIVE to "OneDrive",
            CloudProvider.MEGA to "Mega.nz",
            CloudProvider.FILEN to "Filen.io",
            CloudProvider.BOX to "Box",
            CloudProvider.WEBDAV to "WebDav",
            CloudProvider.MEDIAFIRE to "MediaFire",
            CloudProvider.PCLOUD to "pCloud",
            CloudProvider.DEGOO to "Degoo",
            CloudProvider.NEXTCLOUD_WEBDAV to "ownCloud/Nextcloud"
        )
        expected.forEach { (provider, label) ->
            composeRule.onNodeWithTag("web_storage_provider_list")
                .performScrollToNode(hasTestTag("add_server_provider_${provider.name.lowercase()}"))
            composeRule.onNodeWithText(label).assertIsDisplayed()
        }

        composeRule.onNodeWithTag("web_storage_provider_list")
            .performScrollToNode(hasTestTag("add_server_provider_google_drive"))
        composeRule.onNodeWithTag("add_server_provider_google_drive").performClick()
        assertEquals(CloudProvider.GOOGLE_DRIVE, picked)
    }

    @Test
    fun `choose google account dialog selects account and google oauth url forwards login_hint`() {
        var confirmedEmail: String? = "UNSET"
        composeRule.setContent {
            XPlorerTheme {
                ChooseGoogleAccountDialog(
                    knownEmails = listOf("user1@gmail.com", "naturalveggies@gmail.com"),
                    onConfirmAccount = { confirmedEmail = it },
                    onUseDriveAppLink = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("Choose an account").assertIsDisplayed()
        composeRule.onNodeWithText("naturalveggies@gmail.com").performClick()
        composeRule.onNodeWithTag("choose_account_ok_btn").performClick()
        assertEquals("naturalveggies@gmail.com", confirmedEmail)

        val authUrl = CloudOAuthHelper.buildAuthorizationUrl(
            provider = CloudProvider.GOOGLE_DRIVE,
            state = "state_abc",
            codeVerifier = "verifier_012345678901234567890123456789",
            clientIdOverride = "457808790197-test.apps.googleusercontent.com",
            redirectUri = "http://127.0.0.1:8765/oauth2callback",
            useImplicitToken = true,
            loginHint = "naturalveggies@gmail.com"
        )
        assertTrue(
            "Expected login_hint in Google OAuth URL, got $authUrl",
            authUrl.contains("login_hint=naturalveggies%40gmail.com")
        )
    }

    @Test
    fun `back navigation steps through immediate parent folders instead of jumping to initial root`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val rootDir = File(app.cacheDir, "back_nav_root_${System.currentTimeMillis()}").apply { mkdirs() }
        val level1 = File(rootDir, "Projects").apply { mkdirs() }
        val level2 = File(level1, "2026").apply { mkdirs() }
        val level3 = File(level2, "Invoices").apply { mkdirs() }
        val leafFile = File(level3, "receipt.txt").apply { writeText("total=42") }

        val vm = XPlorerViewModel(app)
        try {
            awaitCondition { !vm.leftPane.value.isLoading }
            // Jump directly into deep leaf folder from VirtualRoot
            vm.navigateInto(PaneSide.LEFT, level3.name, NodeRef.LocalFile(level3.absolutePath))
            awaitCondition { vm.leftPane.value.currentRootRef == NodeRef.LocalFile(level3.absolutePath) && !vm.leftPane.value.isLoading }

            val crumbs = vm.leftPane.value.breadcrumbs.map { it.second }
            assertTrue("Expected full ancestor breadcrumbs including Projects and 2026, got $crumbs", NodeRef.LocalFile(level1.absolutePath) in crumbs)
            assertTrue(NodeRef.LocalFile(level2.absolutePath) in crumbs)
            assertEquals(NodeRef.LocalFile(level3.absolutePath), crumbs.last())

            // Back 1 -> level2 (2026), focused on level3 (Invoices)
            assertTrue(vm.navigateUp(PaneSide.LEFT))
            assertEquals(NodeRef.LocalFile(level2.absolutePath), vm.leftPane.value.currentRootRef)
            assertEquals(NodeRef.LocalFile(level3.absolutePath).stableId, vm.leftPane.value.focusedId)

            // Back 2 -> level1 (Projects), focused on level2 (2026)
            assertTrue(vm.navigateUp(PaneSide.LEFT))
            assertEquals(NodeRef.LocalFile(level1.absolutePath), vm.leftPane.value.currentRootRef)
            assertEquals(NodeRef.LocalFile(level2.absolutePath).stableId, vm.leftPane.value.focusedId)

            // Back 3 -> rootDir, focused on level1 (Projects)
            assertTrue(vm.navigateUp(PaneSide.LEFT))
            assertEquals(NodeRef.LocalFile(rootDir.absolutePath), vm.leftPane.value.currentRootRef)
            assertEquals(NodeRef.LocalFile(level1.absolutePath).stableId, vm.leftPane.value.focusedId)

            // Also verify leafFile exists for sanity
            assertTrue(leafFile.exists())
        } finally {
            rootDir.deleteRecursively()
        }
    }

    @Test
    fun `opening and closing a file keeps pane at file folder and back navigates to parent folder`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val rootDir = File(app.cacheDir, "open_file_back_${System.currentTimeMillis()}").apply { mkdirs() }
        val parentFolder = File(rootDir, "Docs").apply { mkdirs() }
        val subFolder = File(parentFolder, "Drafts").apply { mkdirs() }
        val notesFile = File(subFolder, "chapter1.txt").apply { writeText("hello chapter 1") }

        val vm = XPlorerViewModel(app)
        try {
            awaitCondition { !vm.leftPane.value.isLoading }

            val hit = SearchHit(
                name = notesFile.name,
                pathDisplay = notesFile.absolutePath,
                sizeBytes = notesFile.length(),
                lastModified = notesFile.lastModified(),
                isDirectory = false,
                mimeType = "text/plain",
                matchedLinePreview = null,
                nodeRef = NodeRef.LocalFile(notesFile.absolutePath)
            )
            // Open file directly from search hit while pane was at VirtualRoot
            vm.openSearchHit(PaneSide.LEFT, hit)
            assertTrue(vm.activeTool.value is ToolOverlay.TextEditor)

            // Closing the file viewer returns user to subFolder (Drafts) with notesFile focused
            vm.closeTool()
            assertNull(vm.activeTool.value)
            awaitCondition { !vm.leftPane.value.isLoading && vm.leftPane.value.items.isNotEmpty() }
            assertEquals(NodeRef.LocalFile(subFolder.absolutePath), vm.leftPane.value.currentRootRef)
            assertEquals(NodeRef.LocalFile(notesFile.absolutePath).stableId, vm.leftPane.value.focusedId)

            // Pressing Back from that folder goes to parentFolder (Docs), NOT VirtualRoot
            assertTrue(vm.navigateUp(PaneSide.LEFT))
            assertEquals(NodeRef.LocalFile(parentFolder.absolutePath), vm.leftPane.value.currentRootRef)
            assertEquals(NodeRef.LocalFile(subFolder.absolutePath).stableId, vm.leftPane.value.focusedId)
        } finally {
            rootDir.deleteRecursively()
        }
    }

    @Test
    fun `inline expanded folders collapse one level at a time on back press`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val rootDir = File(app.cacheDir, "inline_expand_back_${System.currentTimeMillis()}").apply { mkdirs() }
        val childDir = File(rootDir, "SubA").apply { mkdirs() }
        val grandChildDir = File(childDir, "SubB").apply { mkdirs() }
        File(grandChildDir, "data.txt").writeText("abc")

        val vm = XPlorerViewModel(app)
        try {
            vm.navigateInto(PaneSide.LEFT, "Workspace", NodeRef.LocalFile(rootDir.absolutePath))
            awaitCondition { !vm.leftPane.value.isLoading && vm.leftPane.value.items.any { it.name == "SubA" } }

            val subAItem = vm.leftPane.value.items.first { it.name == "SubA" }
            vm.toggleExpand(PaneSide.LEFT, subAItem)
            awaitCondition { !vm.leftPane.value.isLoading && vm.leftPane.value.items.any { it.name == "SubB" } }

            val subBItem = vm.leftPane.value.items.first { it.name == "SubB" }
            vm.toggleExpand(PaneSide.LEFT, subBItem)
            awaitCondition { !vm.leftPane.value.isLoading && vm.leftPane.value.items.any { it.name == "data.txt" } }

            assertTrue(vm.canNavigateUp(PaneSide.LEFT))
            assertTrue(subAItem.id in vm.leftPane.value.expandedIds)
            assertTrue(subBItem.id in vm.leftPane.value.expandedIds)

            // First Back collapses SubB, keeping SubA expanded
            assertTrue(vm.navigateUp(PaneSide.LEFT))
            assertTrue(subAItem.id in vm.leftPane.value.expandedIds)
            assertFalse(subBItem.id in vm.leftPane.value.expandedIds)
            assertEquals(subBItem.id, vm.leftPane.value.focusedId)

            // Second Back collapses SubA, keeping currentRootRef at rootDir
            assertTrue(vm.navigateUp(PaneSide.LEFT))
            assertTrue(vm.leftPane.value.expandedIds.isEmpty())
            assertEquals(subAItem.id, vm.leftPane.value.focusedId)
            assertEquals(NodeRef.LocalFile(rootDir.absolutePath), vm.leftPane.value.currentRootRef)
        } finally {
            rootDir.deleteRecursively()
        }
    }

    @Test
    fun `closing and reopening app restores last path and back navigates to immediate parent folder`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val rootDir = File(app.cacheDir, "reopen_restore_${System.currentTimeMillis()}").apply { mkdirs() }
        val parentDir = File(rootDir, "Library").apply { mkdirs() }
        val targetDir = File(parentDir, "Ebooks").apply { mkdirs() }
        val bookFile = File(targetDir, "guide.txt").apply { writeText("content") }

        val vm1 = XPlorerViewModel(app)
        try {
            // Wait for initial restore in vm1 to finish first
            awaitCondition { vm1.prefs.value.rememberLastPath && !vm1.leftPane.value.isLoading }

            val item = TreeNodeItem(
                id = NodeRef.LocalFile(bookFile.absolutePath).stableId,
                name = bookFile.name,
                subtitle = bookFile.absolutePath,
                depth = 0,
                hasVerticalGuides = emptyList(),
                isLastChild = true,
                isDirectory = false,
                isArchive = false,
                isExpandable = false,
                isExpanded = false,
                isSelected = false,
                isHidden = false,
                sizeBytes = bookFile.length(),
                lastModified = bookFile.lastModified(),
                mimeType = "text/plain",
                iconType = NodeIconType.TEXT_CODE,
                nodeRef = NodeRef.LocalFile(bookFile.absolutePath)
            )
            vm1.openFileViewer(item, side = PaneSide.RIGHT)
            awaitCondition {
                vm1.prefs.value.savedRightPath == targetDir.absolutePath &&
                    vm1.prefs.value.savedActivePane == PaneSide.RIGHT &&
                    vm1.prefs.value.savedRightFocusedId == item.id
            }

            // Simulate closing and reopening the app with a fresh ViewModel reading DataStore
            val vm2 = XPlorerViewModel(app)
            awaitCondition {
                vm2.rightPane.value.currentRootRef == NodeRef.LocalFile(targetDir.absolutePath) &&
                    !vm2.rightPane.value.isLoading
            }

            assertEquals(PaneSide.RIGHT, vm2.activePane.value)
            assertEquals(NodeRef.LocalFile(targetDir.absolutePath), vm2.rightPane.value.currentRootRef)
            assertEquals(item.id, vm2.rightPane.value.focusedId)
            val restoredCrumbs = vm2.rightPane.value.breadcrumbs.map { it.second }
            assertTrue("Expected parentDir in restored breadcrumbs, got $restoredCrumbs", NodeRef.LocalFile(parentDir.absolutePath) in restoredCrumbs)

            // Pressing Back immediately after reopen goes to parentDir (Library), NOT VirtualRoot
            assertTrue(vm2.navigateUp(PaneSide.RIGHT))
            assertEquals(NodeRef.LocalFile(parentDir.absolutePath), vm2.rightPane.value.currentRootRef)
            assertEquals(NodeRef.LocalFile(targetDir.absolutePath).stableId, vm2.rightPane.value.focusedId)
        } finally {
            rootDir.deleteRecursively()
        }
    }
}
