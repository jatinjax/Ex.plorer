package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.FileOperationsHelper
import com.example.data.FileSystemEngine
import com.example.data.UltraSearchEngine
import com.example.data.index.StorageIndexDatabase
import com.example.data.index.StorageIndexRepository
import com.example.model.AppPreferences
import com.example.model.NodeRef
import com.example.model.UltraSearchScope
import com.example.ui.screens.UltraSearchScreen
import com.example.ui.theme.XPlorerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class UltraSearchMultiDeleteUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `instant search multi-select deletes selected files in a single click and supports select all`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, StorageIndexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = StorageIndexRepository(db.storageIndexDao())
        val fsEngine = FileSystemEngine(context)
        val ops = FileOperationsHelper(context, fsEngine)
        val ultraEngine = UltraSearchEngine(context, fsEngine, repo)

        val testRoot = File(context.cacheDir, "ultra_multidel_${System.currentTimeMillis()}").apply { mkdirs() }
        val file1 = File(testRoot, "invoice_alpha.txt").apply { writeText("alpha") }
        val file2 = File(testRoot, "invoice_beta.txt").apply { writeText("beta") }
        val file3 = File(testRoot, "invoice_gamma.txt").apply { writeText("gamma") }

        val rootRef = NodeRef.LocalFile(testRoot.absolutePath)
        val ref1 = NodeRef.LocalFile(file1.absolutePath)
        val ref2 = NodeRef.LocalFile(file2.absolutePath)
        val ref3 = NodeRef.LocalFile(file3.absolutePath)
        val messages = mutableListOf<String>()

        try {
            val preIndexed = runBlocking {
                ultraEngine.ensureIndexed(
                    root = rootRef,
                    scope = UltraSearchScope.CURRENT_FOLDER,
                    prefs = AppPreferences(useRecycleBin = false),
                    forceRefresh = true
                )
            }
            assertEquals("Expected all 3 test files indexed", 3, preIndexed.size)

            composeTestRule.setContent {
                XPlorerTheme {
                    UltraSearchScreen(
                        rootRef = rootRef,
                        rootTitle = testRoot.name,
                        prefs = AppPreferences(useRecycleBin = false),
                        ultraEngine = ultraEngine,
                        recentQueries = emptyList(),
                        onRecordQuery = {},
                        onClearRecentQueries = {},
                        onHitClick = {},
                        onLocateHit = {},
                        onShareHit = {},
                        onSendHitLocalSend = {},
                        onPropertiesHit = {},
                        onDeleteHit = { hit ->
                            withContext(Dispatchers.IO) {
                                ops.deleteNode(hit.nodeRef, useRecycleBin = false)
                            }
                        },
                        onDeleteHits = { hits ->
                            withContext(Dispatchers.IO) {
                                val deleted = LinkedHashSet<String>()
                                for (hit in hits.sortedByDescending { it.pathDisplay.length }) {
                                    if (ops.deleteNode(hit.nodeRef, useRecycleBin = false)) {
                                        ultraEngine.removeSubtreeEverywhere(hit.nodeRef)
                                        deleted.add(hit.nodeRef.stableId)
                                    }
                                }
                                deleted
                            }
                        },
                        onShowMessage = { messages.add(it) },
                        onClose = {}
                    )
                }
            }

            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("ultrasearch_query_input").performClick()
            composeTestRule.onNodeWithTag("ultrasearch_query_input").performTextInput("invoice")
            composeTestRule.mainClock.advanceTimeBy(250L)

            // Wait for all three indexed hits to render
            composeTestRule.waitUntil(timeoutMillis = 5_000) {
                composeTestRule.mainClock.advanceTimeBy(100L)
                composeTestRule.onAllNodesWithTag("ultrasearch_item_checkbox_${ref1.stableId}")
                    .fetchSemanticsNodes().isNotEmpty() &&
                    composeTestRule.onAllNodesWithTag("ultrasearch_item_checkbox_${ref2.stableId}")
                        .fetchSemanticsNodes().isNotEmpty() &&
                    composeTestRule.onAllNodesWithTag("ultrasearch_item_checkbox_${ref3.stableId}")
                        .fetchSemanticsNodes().isNotEmpty()
            }

            // Selection bar should not be shown before selecting anything
            assertTrue(
                composeTestRule.onAllNodesWithTag("ultrasearch_selection_bar").fetchSemanticsNodes().isEmpty()
            )

            // Select file1 and file2 using checkboxes
            composeTestRule.onNodeWithTag("ultrasearch_item_checkbox_${ref1.stableId}").performClick()
            composeTestRule.onNodeWithTag("ultrasearch_item_checkbox_${ref2.stableId}").performClick()
            composeTestRule.waitForIdle()

            // Verify bottom single-click delete bar appears with Delete (2)
            composeTestRule.onNodeWithTag("ultrasearch_selection_bar").assertIsDisplayed()
            composeTestRule.onNodeWithTag("ultrasearch_batch_delete_btn").assertIsDisplayed()
            composeTestRule.onNodeWithText("Delete (2)").assertIsDisplayed()

            // Single click deletes both selected files immediately without an extra modal
            composeTestRule.onNodeWithTag("ultrasearch_batch_delete_btn").performClick()

            composeTestRule.waitUntil(timeoutMillis = 5_000) {
                !file1.exists() && !file2.exists() &&
                    composeTestRule.onAllNodesWithTag("ultrasearch_selection_bar").fetchSemanticsNodes().isEmpty()
            }

            composeTestRule.waitForIdle()
            assertFalse("file1 should be deleted", file1.exists())
            assertFalse("file2 should be deleted", file2.exists())
            assertTrue("file3 should remain", file3.exists())
            assertTrue(
                "file1 row should be gone",
                composeTestRule.onAllNodesWithTag("ultrasearch_item_checkbox_${ref1.stableId}")
                    .fetchSemanticsNodes().isEmpty()
            )
            assertTrue(
                "file2 row should be gone",
                composeTestRule.onAllNodesWithTag("ultrasearch_item_checkbox_${ref2.stableId}")
                    .fetchSemanticsNodes().isEmpty()
            )
            assertTrue(
                "file3 row should still be visible",
                composeTestRule.onAllNodesWithTag("ultrasearch_item_checkbox_${ref3.stableId}")
                    .fetchSemanticsNodes().isNotEmpty()
            )
            assertEquals("Deleted 2 items", messages.lastOrNull())

            // Use Select all pill to select remaining file3 and delete in one click
            composeTestRule.onNodeWithTag("ultrasearch_select_all").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithText("Delete (1)").assertIsDisplayed()
            composeTestRule.onNodeWithTag("ultrasearch_batch_delete_btn").performClick()

            composeTestRule.waitUntil(timeoutMillis = 5_000) {
                !file3.exists() &&
                    composeTestRule.onAllNodesWithTag("ultrasearch_item_checkbox_${ref3.stableId}")
                        .fetchSemanticsNodes().isEmpty()
            }

            assertFalse("file3 should be deleted after select-all batch delete", file3.exists())
            assertEquals("Deleted 1 item", messages.lastOrNull())
        } finally {
            db.close()
            testRoot.deleteRecursively()
        }
    }
}
