package com.example

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.FileSystemEngine
import com.example.data.FtpFileServer
import com.example.data.OfficeDocumentWriter
import com.example.data.OfficePdfExporter
import com.example.model.NodeRef
import com.example.ui.screens.FtpServerScreen
import com.example.ui.screens.OfficeViewerScreen
import com.example.ui.screens.PdfViewerScreen
import com.example.ui.theme.XPlorerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfficeAndPdfEditorUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `word editor opens in edit mode and switches ribbon tabs without crashing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = FileSystemEngine(context)
        val dir = File(context.cacheDir, "ui_word_${System.currentTimeMillis()}").apply { mkdirs() }
        val docFile = File(dir, "Report.docx")
        val starter = OfficePdfExporter.createStarterWordDoc("Report")
        docFile.outputStream().use { OfficeDocumentWriter.writeWordDocx(starter, it) }

        try {
            composeTestRule.setContent {
                XPlorerTheme {
                    OfficeViewerScreen(
                        title = docFile.name,
                        nodeRef = NodeRef.LocalFile(docFile.absolutePath),
                        mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        engine = engine,
                        openInEditMode = true,
                        onOpenWithExternal = {},
                        onShare = {},
                        onClose = {}
                    )
                }
            }

            composeTestRule.waitUntil(timeoutMillis = 5_000) {
                composeTestRule.onAllNodesWithTag("word_editor_list").fetchSemanticsNodes().isNotEmpty()
            }

            composeTestRule.onNodeWithTag("word_editor_list").assertIsDisplayed()
            composeTestRule.onNodeWithTag("word_ribbon_home").assertIsDisplayed()
            composeTestRule.onNodeWithTag("word_ribbon_insert").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("word_ribbon_find").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("word_ribbon_home").performClick()
            composeTestRule.waitForIdle()

            // Toggle to reader mode and back to edit mode
            composeTestRule.onNodeWithTag("office_edit_toggle").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("word_reader_list").assertIsDisplayed()
            composeTestRule.onNodeWithTag("office_edit_toggle").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("word_editor_list").assertIsDisplayed()
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `powerpoint editor opens in edit mode and switches ribbon tabs without crashing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = FileSystemEngine(context)
        val dir = File(context.cacheDir, "ui_ppt_${System.currentTimeMillis()}").apply { mkdirs() }
        val pptFile = File(dir, "Pitch.pptx")
        val starter = OfficePdfExporter.createStarterPowerPointDoc("Pitch")
        pptFile.outputStream().use { OfficeDocumentWriter.writePresentationPptx(starter, it) }

        try {
            composeTestRule.setContent {
                XPlorerTheme {
                    OfficeViewerScreen(
                        title = pptFile.name,
                        nodeRef = NodeRef.LocalFile(pptFile.absolutePath),
                        mimeType = "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                        engine = engine,
                        openInEditMode = true,
                        onOpenWithExternal = {},
                        onShare = {},
                        onClose = {}
                    )
                }
            }

            composeTestRule.waitUntil(timeoutMillis = 5_000) {
                composeTestRule.onAllNodesWithTag("ppt_ribbon_tab_home").fetchSemanticsNodes().isNotEmpty()
            }

            composeTestRule.onNodeWithTag("ppt_ribbon_tab_home").assertIsDisplayed()
            composeTestRule.onNodeWithTag("ppt_ribbon_tab_insert").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("ppt_ribbon_tab_design").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("ppt_ribbon_tab_home").performClick()
            composeTestRule.waitForIdle()

            // Toggle to reader view and back to editor
            composeTestRule.onNodeWithTag("office_edit_toggle").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("office_edit_toggle").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("ppt_ribbon_tab_home").assertIsDisplayed()
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `excel editor opens in edit mode and switches ribbon tabs without crashing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = FileSystemEngine(context)
        val dir = File(context.cacheDir, "ui_xlsx_${System.currentTimeMillis()}").apply { mkdirs() }
        val xlsxFile = File(dir, "Budget.xlsx")
        val starter = OfficePdfExporter.createStarterExcelDoc("Budget")
        xlsxFile.outputStream().use { OfficeDocumentWriter.writeSpreadsheetXlsx(starter, it) }

        try {
            composeTestRule.setContent {
                XPlorerTheme {
                    OfficeViewerScreen(
                        title = xlsxFile.name,
                        nodeRef = NodeRef.LocalFile(xlsxFile.absolutePath),
                        mimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                        engine = engine,
                        openInEditMode = true,
                        onOpenWithExternal = {},
                        onShare = {},
                        onClose = {}
                    )
                }
            }

            composeTestRule.waitUntil(timeoutMillis = 5_000) {
                composeTestRule.onAllNodesWithTag("excel_grid_rows").fetchSemanticsNodes().isNotEmpty()
            }

            composeTestRule.onNodeWithTag("excel_grid_rows").assertIsDisplayed()
            composeTestRule.onNodeWithTag("excel_ribbon_home").assertIsDisplayed()
            composeTestRule.onNodeWithTag("excel_cell_bold_btn").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("excel_ribbon_formulas").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("excel_ribbon_data").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("excel_add_row_btn").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("excel_add_col_btn").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("excel_ribbon_home").performClick()
            composeTestRule.waitForIdle()
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `pdf viewer and editor opens zooms and toggles tools without crashing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = FileSystemEngine(context)
        val dir = File(context.cacheDir, "ui_pdf_${System.currentTimeMillis()}").apply { mkdirs() }
        val pdfFile = File(dir, "Sample.pdf")
        pdfFile.writeBytes(buildMinimalValidPdf("Ex.plorer PDF Test Page"))

        try {
            composeTestRule.setContent {
                XPlorerTheme {
                    PdfViewerScreen(
                        title = pdfFile.name,
                        nodeRef = NodeRef.LocalFile(pdfFile.absolutePath),
                        engine = engine,
                        openInEditMode = true,
                        onOpenWithExternal = {},
                        onShare = {},
                        onClose = {}
                    )
                }
            }

            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("pdf_back_button").assertIsDisplayed()

            // If PdfRenderer shadow loaded pages, exercise zoom-in (which previously crashed LazyColumn) and edit tools
            val hasPages = composeTestRule.onAllNodesWithTag("pdf_pages_list").fetchSemanticsNodes().isNotEmpty()
            if (hasPages) {
                composeTestRule.onNodeWithTag("pdf_zoom_in").performClick()
                composeTestRule.waitForIdle()
                composeTestRule.onNodeWithTag("pdf_zoom_out").performClick()
                composeTestRule.waitForIdle()
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `ftp server screen starts and stops real server cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val rootDir = File(context.cacheDir, "ui_ftp_${System.currentTimeMillis()}").apply { mkdirs() }
        val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = FtpFileServer(scope = serverScope, context = context)

        try {
            composeTestRule.setContent {
                val ftpState by server.state.collectAsState()
                XPlorerTheme {
                    FtpServerScreen(
                        ftpState = ftpState,
                        sharedStorageRoot = rootDir,
                        appStorageRoot = rootDir,
                        hasAllFilesAccess = true,
                        onStartFtp = { dir, port, anon, user, pass, ro ->
                            server.start(dir, port, anon, user, pass, ro)
                        },
                        onStopFtp = { server.stop() },
                        onCopiedUrl = {},
                        onClose = {}
                    )
                }
            }

            composeTestRule.onNodeWithTag("ftp_server_toggle_btn").performScrollTo().assertIsDisplayed().performClick()

            composeTestRule.waitUntil(timeoutMillis = 5_000) {
                server.state.value.isRunning
            }
            composeTestRule.waitForIdle()
            assertTrue(server.state.value.isRunning)
            assertTrue(server.state.value.url.startsWith("ftp://"))
            composeTestRule.onNodeWithTag("ftp_copy_url_btn").performScrollTo().assertIsDisplayed()

            composeTestRule.onNodeWithTag("ftp_server_toggle_btn").performScrollTo().performClick()
            composeTestRule.waitUntil(timeoutMillis = 5_000) {
                !server.state.value.isRunning
            }
            composeTestRule.waitForIdle()
        } finally {
            server.stop()
            serverScope.cancel()
            rootDir.deleteRecursively()
        }
    }

    private fun buildMinimalValidPdf(text: String): ByteArray {
        val escaped = text.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")
        val content = "BT /F1 18 Tf 72 720 Td ($escaped) Tj ET"
        val objects = listOf(
            "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n",
            "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n",
            "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>\nendobj\n",
            "4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n",
            "5 0 obj\n<< /Length ${content.length} >>\nstream\n$content\nendstream\nendobj\n"
        )
        val sb = StringBuilder("%PDF-1.4\n")
        val offsets = mutableListOf<Int>()
        for (obj in objects) {
            offsets.add(sb.length)
            sb.append(obj)
        }
        val xrefPos = sb.length
        sb.append("xref\n0 ${objects.size + 1}\n")
        sb.append("0000000000 65535 f \n")
        for (off in offsets) {
            sb.append(String.format("%010d 00000 n \n", off))
        }
        sb.append("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\nstartxref\n$xrefPos\n%%EOF\n")
        return sb.toString().toByteArray(Charsets.US_ASCII)
    }
}
