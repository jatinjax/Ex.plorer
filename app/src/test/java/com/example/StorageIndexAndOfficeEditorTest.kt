package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.FileSystemEngine
import com.example.data.OfficeDocumentParser
import com.example.data.OfficeDocumentWriter
import com.example.data.OfficePdfExporter
import com.example.data.UltraSearchEngine
import com.example.data.index.StorageIndexDatabase
import com.example.data.index.StorageIndexRepository
import com.example.model.AppPreferences
import com.example.model.ExcelCell
import com.example.model.NodeRef
import com.example.model.OfficeMetadata
import com.example.model.ParsedOfficeDocument
import com.example.model.SheetData
import com.example.model.SlideContent
import com.example.model.StyledTextRun
import com.example.model.TextAlignMode
import com.example.model.UltraSearchQuery
import com.example.model.UltraSearchScope
import com.example.model.WordBlock
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StorageIndexAndOfficeEditorTest {

    @Test
    fun `room storage index persists files and folders across cold reload`(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, StorageIndexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = StorageIndexRepository(db.storageIndexDao())
        val fsEngine = FileSystemEngine(context)

        val testFolder = File(fsEngine.appFilesDir, "auto_index_folder").apply { mkdirs() }
        val nestedDir = File(testFolder, "SubDocs").apply { mkdirs() }
        val sampleFile = File(nestedDir, "quarterly_plan.docx").apply { writeText("sample") }

        try {
            val engine1 = UltraSearchEngine(context, fsEngine, repo)
            val indexed = engine1.autoIndexAllStorage(prefs = AppPreferences(), forceRefresh = true)

            assertTrue("Expected indexed entries to include sample file", indexed.any { it.name == "quarterly_plan.docx" && !it.isDirectory })
            assertTrue("Expected indexed entries to include nested folder", indexed.any { it.name == "SubDocs" && it.isDirectory })
            assertTrue("Folder count should be > 0", engine1.indexStats.value.folderCount > 0)
            assertTrue("File count should be > 0", engine1.indexStats.value.fileCount > 0)

            // Cold reload into a fresh engine instance backed by the same Room DB
            val engine2 = UltraSearchEngine(context, fsEngine, repo)
            val hydrated = engine2.warmLoadPersistedIndex()
            assertTrue("Warm load should restore persisted Room entries", hydrated.isNotEmpty())
            assertTrue(engine2.indexStats.value.isPersistedCache)
            assertTrue(hydrated.any { it.name == "quarterly_plan.docx" })
            assertTrue(hydrated.any { it.name == "SubDocs" && it.isDirectory })

            // Instant query on hydrated entries finds both files and folders
            val res = engine2.executeQuery(
                entries = hydrated,
                query = UltraSearchQuery(nameQuery = "quarterly_plan", scope = UltraSearchScope.ALL_STORAGE)
            )
            assertTrue(res.hits.any { it.name == "quarterly_plan.docx" })

            // Removing an entry updates both memory cache and Room DB
            val targetRef = NodeRef.LocalFile(sampleFile.absolutePath)
            engine2.removeEntryEverywhere(targetRef)
            val remaining = repo.loadAllEntries()
            assertFalse(remaining.any { it.nodeRef.stableId == targetRef.stableId })
        } finally {
            testFolder.deleteRecursively()
            db.close()
        }
    }

    @Test
    fun `word docx writer and parser round-trip numbered lists underline strikethrough and colors`() {
        val doc = ParsedOfficeDocument.WordDocument(
            title = "Edited Word Spec",
            metadata = OfficeMetadata(title = "Edited Word Spec", author = "Ex.plorer"),
            blocks = listOf(
                WordBlock.Paragraph(
                    runs = listOf(StyledTextRun("Step One", bold = true, underline = true, colorRgb = 0x1D4ED8)),
                    listLevel = 0,
                    isNumberedList = true
                ),
                WordBlock.Paragraph(
                    runs = listOf(StyledTextRun("Deprecated item", strikethrough = true, colorRgb = 0xDC2626)),
                    listLevel = 1,
                    isNumberedList = true,
                    align = TextAlignMode.CENTER
                ),
                WordBlock.Table(
                    rows = listOf(
                        listOf("Feature", "Status"),
                        listOf("Numbered Lists", "Ready")
                    )
                )
            ),
            wordCount = 8
        )

        val out = ByteArrayOutputStream()
        OfficeDocumentWriter.writeDocument(doc, out)
        val parsed = OfficeDocumentParser.parseBytes("spec.docx", out.toByteArray()).getOrThrow()
        assertTrue(parsed is ParsedOfficeDocument.WordDocument)
        val word = parsed as ParsedOfficeDocument.WordDocument
        assertEquals(3, word.blocks.size)

        val p1 = word.blocks[0] as WordBlock.Paragraph
        assertTrue(p1.isNumberedList)
        assertEquals(0, p1.listLevel)
        assertTrue(p1.runs.first().bold)
        assertTrue(p1.runs.first().underline)
        assertEquals(0x1D4ED8, p1.runs.first().colorRgb)

        val p2 = word.blocks[1] as WordBlock.Paragraph
        assertTrue(p2.isNumberedList)
        assertEquals(1, p2.listLevel)
        assertTrue(p2.runs.first().strikethrough)
        assertEquals(0xDC2626, p2.runs.first().colorRgb)
        assertEquals(TextAlignMode.CENTER, p2.align)
    }

    @Test
    fun `excel formula engine and dynamic styles round-trip cleanly`() {
        val rawSheet = SheetData(
            name = "Budget",
            rows = listOf(
                listOf(
                    ExcelCell("Category", bold = true, bgColorRgb = 0x1E293B, textColorRgb = 0xFFFFFF, align = TextAlignMode.CENTER),
                    ExcelCell("Amount", bold = true, bgColorRgb = 0x1E293B, textColorRgb = 0xFFFFFF, align = TextAlignMode.END),
                    ExcelCell("Flag", bold = true)
                ),
                listOf(
                    ExcelCell("Travel"),
                    ExcelCell("120.556", isNumeric = true, numberFormat = "currency"),
                    ExcelCell("", formula = "=IF(B2>100,\"HIGH\",\"OK\")")
                ),
                listOf(
                    ExcelCell("Food"),
                    ExcelCell("40", isNumeric = true, numberFormat = "currency"),
                    ExcelCell("", formula = "=UPPER(A3)")
                ),
                listOf(
                    ExcelCell("Travel"),
                    ExcelCell("80", isNumeric = true, numberFormat = "currency"),
                    ExcelCell("", formula = "=ROUND(B2,1)")
                ),
                listOf(
                    ExcelCell("TravelSum"),
                    ExcelCell("", formula = "=SUMIF(A2:A4,\"Travel\",B2:B4)", bold = true, numberFormat = "currency"),
                    ExcelCell("", formula = "=COUNTIF(A2:A4,\"Travel\")")
                ),
                listOf(
                    ExcelCell("Median"),
                    ExcelCell("", formula = "=MEDIAN(B2:B4)"),
                    ExcelCell("", formula = "=ABS(-42)")
                )
            ),
            columnCount = 3
        )

        val evaluated = OfficeDocumentWriter.evaluateSheetFormulas(rawSheet)
        assertEquals("HIGH", evaluated.rows[1][2].value)
        assertEquals("FOOD", evaluated.rows[2][2].value)
        assertEquals("120.6", evaluated.rows[3][2].value)
        assertEquals("200.56", String.format(java.util.Locale.US, "%.2f", evaluated.rows[4][1].value.toDouble()))
        assertEquals("2", evaluated.rows[4][2].value)
        assertEquals("80", evaluated.rows[5][1].value)
        assertEquals("42", evaluated.rows[5][2].value)

        // Round-trip XLSX write + parse preserving styles & number formats
        val workbook = ParsedOfficeDocument.SpreadsheetDocument(
            title = "Budget",
            metadata = OfficeMetadata(title = "Budget"),
            sheets = listOf(evaluated)
        )
        val out = ByteArrayOutputStream()
        OfficeDocumentWriter.writeDocument(workbook, out)
        val parsed = OfficeDocumentParser.parseBytes("budget.xlsx", out.toByteArray()).getOrThrow()
        assertTrue(parsed is ParsedOfficeDocument.SpreadsheetDocument)
        val sheet = (parsed as ParsedOfficeDocument.SpreadsheetDocument).sheets.first()

        val headerCell = sheet.rows[0][0]
        assertTrue("Header cell should remain bold", headerCell.bold)
        assertEquals(0x1E293B, headerCell.bgColorRgb)
        assertEquals(0xFFFFFF, headerCell.textColorRgb)
        assertEquals(TextAlignMode.CENTER, headerCell.align)

        val amountCell = sheet.rows[1][1]
        assertEquals("currency", amountCell.numberFormat)
        assertEquals("=IF(B2>100,\"HIGH\",\"OK\")", sheet.rows[1][2].formula)
    }

    @Test
    fun `powerpoint pptx writer and parser round-trip slide background and colored text`() {
        val deck = ParsedOfficeDocument.PresentationDocument(
            title = "Pitch Deck",
            metadata = OfficeMetadata(title = "Pitch Deck"),
            slides = listOf(
                SlideContent(
                    number = 1,
                    title = "Dark Theme Slide",
                    subtitle = "Built-in PowerPoint Editor",
                    bodyParagraphs = listOf(
                        WordBlock.Paragraph(
                            runs = listOf(StyledTextRun("Highlighted point", bold = true, strikethrough = true, colorRgb = 0xF59E0B)),
                            listLevel = 0
                        )
                    ),
                    tables = emptyList(),
                    images = emptyList(),
                    speakerNotes = "Speak slowly on slide 1",
                    backgroundColorRgb = 0x0F172A
                )
            )
        )

        val out = ByteArrayOutputStream()
        OfficeDocumentWriter.writeDocument(deck, out)
        val parsed = OfficeDocumentParser.parseBytes("pitch.pptx", out.toByteArray()).getOrThrow()
        assertTrue(parsed is ParsedOfficeDocument.PresentationDocument)
        val slide = (parsed as ParsedOfficeDocument.PresentationDocument).slides.first()
        assertEquals("Dark Theme Slide", slide.title)
        assertEquals(0x0F172A, slide.backgroundColorRgb)
        assertEquals("Speak slowly on slide 1", slide.speakerNotes)
        val run = slide.bodyParagraphs.first().runs.first()
        assertTrue(run.bold)
        assertTrue(run.strikethrough)
        assertEquals(0xF59E0B, run.colorRgb)
    }

    @Test
    fun `office starter docs and acrobat pdf annotation models work cleanly`() {
        // Starter Word, Excel, and PowerPoint docs all serialize & parse back cleanly
        val starterWord = OfficePdfExporter.createStarterWordDoc("NewReport.docx")
        val wordOut = ByteArrayOutputStream()
        OfficeDocumentWriter.writeDocument(starterWord, wordOut)
        val parsedWord = OfficeDocumentParser.parseBytes("NewReport.docx", wordOut.toByteArray()).getOrThrow()
        assertTrue(parsedWord is ParsedOfficeDocument.WordDocument)
        assertTrue((parsedWord as ParsedOfficeDocument.WordDocument).blocks.isNotEmpty())

        val starterExcel = OfficePdfExporter.createStarterExcelDoc("Tracker.xlsx")
        val excelOut = ByteArrayOutputStream()
        OfficeDocumentWriter.writeDocument(starterExcel, excelOut)
        val parsedExcel = OfficeDocumentParser.parseBytes("Tracker.xlsx", excelOut.toByteArray()).getOrThrow()
        assertTrue(parsedExcel is ParsedOfficeDocument.SpreadsheetDocument)
        assertEquals("Sheet1", (parsedExcel as ParsedOfficeDocument.SpreadsheetDocument).sheets.first().name)

        val starterPpt = OfficePdfExporter.createStarterPowerPointDoc("Deck.pptx")
        val pptOut = ByteArrayOutputStream()
        OfficeDocumentWriter.writeDocument(starterPpt, pptOut)
        val parsedPpt = OfficeDocumentParser.parseBytes("Deck.pptx", pptOut.toByteArray()).getOrThrow()
        assertTrue(parsedPpt is ParsedOfficeDocument.PresentationDocument)
        assertEquals(1, (parsedPpt as ParsedOfficeDocument.PresentationDocument).slides.size)

        // Verify Adobe Acrobat Reader editing tools & overlay models
        assertEquals(15, com.example.data.PdfToolMode.entries.size)
        assertTrue(com.example.data.PdfToolMode.entries.contains(com.example.data.PdfToolMode.EDIT_TEXT))
        val overlay = com.example.data.PdfPageOverlayEdits(
            notes = listOf(
                com.example.data.PdfTextAnnotation(
                    id = "t1",
                    x = 0.25f,
                    y = 0.35f,
                    text = "Approved for Q4",
                    colorArgb = 0xFF1D4ED8.toInt(),
                    isFreeText = true
                )
            ),
            shapes = listOf(
                com.example.data.PdfShapeAnnotation(
                    id = "s1",
                    type = com.example.data.PdfShapeType.REDACT_BLACK,
                    startX = 0.1f,
                    startY = 0.2f,
                    endX = 0.5f,
                    endY = 0.25f,
                    colorArgb = 0xFF000000.toInt()
                )
            ),
            stamps = listOf(
                com.example.data.PdfStampAnnotation(
                    id = "st1",
                    label = "APPROVED",
                    x = 0.7f,
                    y = 0.15f,
                    colorArgb = 0xFF15803D.toInt()
                )
            ),
            signatures = listOf(
                com.example.data.PdfSignatureAnnotation(
                    id = "sig1",
                    strokes = listOf(
                        listOf(
                            com.example.data.PdfNormPoint(0.1f, 0.5f),
                            com.example.data.PdfNormPoint(0.9f, 0.4f)
                        )
                    ),
                    x = 0.6f,
                    y = 0.8f
                )
            )
        )
        assertFalse(overlay.isEmpty())
        assertEquals("APPROVED", overlay.stamps.first().label)
        assertTrue(overlay.notes.first().isFreeText)
        assertEquals(com.example.data.PdfShapeType.REDACT_BLACK, overlay.shapes.first().type)
    }

    @Test
    fun `rar compression and extraction round-trip preserves files and nested folders`() {
        val tempRoot = File(System.getProperty("java.io.tmpdir"), "rar_test_${System.currentTimeMillis()}").apply { mkdirs() }
        val srcDir = File(tempRoot, "source").apply { mkdirs() }
        val nestedDir = File(srcDir, "reports/q4").apply { mkdirs() }
        val rootFile = File(srcDir, "readme.txt").apply { writeText("Hello Ex.plorer RAR4 archive!") }
        val nestedFile = File(nestedDir, "summary.csv").apply { writeText("Month,Revenue\nOct,12500\nNov,14800\n") }
        val destRar = File(tempRoot, "bundle.rar")
        val extractDir = File(tempRoot, "extracted").apply { mkdirs() }

        try {
            val packedCount = com.example.data.RarTreeHelper.compressLocalFilesToRar(
                sources = listOf(rootFile, File(srcDir, "reports")),
                destRarFile = destRar
            )
            assertTrue("Expected at least 2 packed files, got $packedCount", packedCount >= 2)
            assertTrue("RAR file should exist and be non-empty", destRar.exists() && destRar.length() > 20L)

            // Inspect & list via junrar
            assertEquals(
                com.example.data.RarInspectStatus.OK,
                com.example.data.RarTreeHelper.inspectStatus({ destRar.inputStream() }, localFileHint = destRar)
            )
            val rootEntries = com.example.data.RarTreeHelper.listEntriesAt({ destRar.inputStream() }, "", localFileHint = destRar)
            assertTrue("Root should contain readme.txt", rootEntries.any { it.name == "readme.txt" && !it.isDirectory })
            assertTrue("Root should contain reports folder", rootEntries.any { it.name == "reports" && it.isDirectory })

            // Full extraction round-trip via junrar
            val extractedCount = com.example.data.RarTreeHelper.extractAllToLocalDir({ destRar.inputStream() }, extractDir, localFileHint = destRar)
            assertTrue("Expected extracted files >= 2, got $extractedCount", extractedCount >= 2)

            val extractedReadme = File(extractDir, "readme.txt")
            val extractedCsv = File(extractDir, "reports/q4/summary.csv")
            assertTrue("Extracted readme.txt should exist", extractedReadme.exists())
            assertTrue("Extracted reports/q4/summary.csv should exist", extractedCsv.exists())
            assertEquals("Hello Ex.plorer RAR4 archive!", extractedReadme.readText())
            assertEquals("Month,Revenue\nOct,12500\nNov,14800\n", extractedCsv.readText())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `pdf edit text extractor detects text blocks with normalized coordinates and edit overlays`() {
        val streamContent = "BT /F1 14 Tf 72 720 Td (Original Invoice Total) Tj ET\n"
        val pdfText = buildString {
            append("%PDF-1.4\n")
            append("1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n")
            append("2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n")
            append("3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R >> endobj\n")
            append("4 0 obj << /Length ${streamContent.length} >>\nstream\n")
            append(streamContent)
            append("endstream\nendobj\n")
            append("%%EOF\n")
        }

        val pages = com.example.data.PdfTextExtractor.extractAllPagesFromBytes(pdfText.toByteArray(Charsets.ISO_8859_1))
        assertEquals(1, pages.size)
        val blocks = pages[0].orEmpty()
        assertTrue("Expected detected text block on page 0", blocks.isNotEmpty())
        val firstBlock = blocks.first()
        assertEquals("Original Invoice Total", firstBlock.text)
        assertTrue("Normalized x should be in (0, 1)", firstBlock.x > 0f && firstBlock.x < 1f)
        assertTrue("Normalized y should be in (0, 1)", firstBlock.y > 0f && firstBlock.y < 1f)
        assertTrue("Normalized width should be > 0", firstBlock.width > 0f)
        assertTrue("Normalized height should be > 0", firstBlock.height > 0f)

        // Verify PdfEditTextBlock overlay marks page as edited
        val editOverlay = com.example.data.PdfPageOverlayEdits(
            editTextBlocks = listOf(
                com.example.data.PdfEditTextBlock(
                    id = "et1",
                    x = firstBlock.x,
                    y = firstBlock.y,
                    width = firstBlock.width,
                    height = firstBlock.height,
                    text = "Updated Invoice Total: $420.00",
                    fontSizeRatio = firstBlock.fontSizeRatio,
                    bold = true,
                    align = com.example.data.PdfTextAlign.LEFT
                )
            )
        )
        assertFalse(editOverlay.isEmpty())
        assertEquals("Updated Invoice Total: $420.00", editOverlay.editTextBlocks.first().text)
    }

    @Test
    fun `legacy ppt deck edits with empty slides and tables save cleanly to pptx`() {
        val legacyDeck = ParsedOfficeDocument.PresentationDocument(
            title = "LegacyDeck.ppt",
            metadata = OfficeMetadata(title = "LegacyDeck"),
            slides = listOf(
                SlideContent(
                    number = 1,
                    title = "Q4 Review",
                    subtitle = "Converted from .ppt",
                    bodyParagraphs = listOf(
                        WordBlock.Paragraph(runs = listOf(StyledTextRun("Revenue grew 24%", bold = true)), listLevel = 0)
                    ),
                    tables = listOf(
                        com.example.model.SlideTable(listOf(listOf("Region", "Growth"), listOf("NA", "+28%")))
                    ),
                    images = emptyList(),
                    speakerNotes = "Highlight NA growth",
                    backgroundColorRgb = 0x1E293B
                ),
                SlideContent(
                    number = 2,
                    title = "",
                    subtitle = "",
                    bodyParagraphs = emptyList(),
                    tables = emptyList(),
                    images = emptyList(),
                    speakerNotes = ""
                )
            ),
            isLegacyBinary = true
        )

        val out = ByteArrayOutputStream()
        OfficeDocumentWriter.writeDocument(legacyDeck, out)
        val parsed = OfficeDocumentParser.parseBytes("LegacyDeck.pptx", out.toByteArray()).getOrThrow()
        assertTrue(parsed is ParsedOfficeDocument.PresentationDocument)
        val deck = parsed as ParsedOfficeDocument.PresentationDocument
        assertEquals(2, deck.slides.size)
        assertEquals("Q4 Review", deck.slides[0].title)
        assertEquals(1, deck.slides[0].tables.size)
        assertEquals("NA", deck.slides[0].tables[0].rows[1][0])
        assertEquals(0x1E293B, deck.slides[0].backgroundColorRgb)
    }

    @Test
    fun `per-folder cache skips unchanged folders and incrementally detects modified subfolder`(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, StorageIndexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = StorageIndexRepository(db.storageIndexDao())
        val fsEngine = FileSystemEngine(context)

        val rootDir = File(fsEngine.appFilesDir, "folder_cache_test").apply {
            deleteRecursively()
            mkdirs()
        }
        val stableDir = File(rootDir, "UnchangedArchive").apply { mkdirs() }
        val changingDir = File(rootDir, "ActiveWork").apply { mkdirs() }
        val stableFile = File(stableDir, "archived_invoice.pdf").apply { writeText("old") }
        val initialWorkFile = File(changingDir, "draft_v1.txt").apply { writeText("v1") }

        // Backdate directory mtimes by 10 seconds so they are outside the 2-second hot-dir reverify window
        val oldTime = System.currentTimeMillis() - 10_000L
        stableFile.setLastModified(oldTime)
        stableDir.setLastModified(oldTime)
        initialWorkFile.setLastModified(oldTime)
        changingDir.setLastModified(oldTime)
        rootDir.setLastModified(oldTime)

        try {
            // 1. Initial full index builds per-folder Room cache
            val engine1 = UltraSearchEngine(context, fsEngine, repo)
            val firstPass = engine1.autoIndexAllStorage(prefs = AppPreferences(), forceRefresh = true)
            assertTrue(firstPass.any { it.name == "archived_invoice.pdf" })
            assertTrue(firstPass.any { it.name == "draft_v1.txt" })
            assertTrue("Expected persisted folder cache entries", repo.getCachedFolderCount() >= 3)

            // 2. Add a brand-new file ONLY inside ActiveWork and bump ActiveWork's mtime
            val newFile = File(changingDir, "final_budget_v2.xlsx").apply { writeText("v2") }
            val newerTime = System.currentTimeMillis()
            newFile.setLastModified(newerTime)
            changingDir.setLastModified(newerTime)

            // 3. Cold reload into a fresh engine and run incremental sync (forceRefresh = true still uses per-folder mtime skip!)
            val engine2 = UltraSearchEngine(context, fsEngine, repo)
            val secondPass = engine2.autoIndexAllStorage(prefs = AppPreferences(), forceRefresh = true)

            assertTrue(
                "Expected unchanged cached folders to be skipped in O(1), got skipped=${engine2.indexStats.value.skippedCachedFolders}",
                engine2.indexStats.value.skippedCachedFolders > 0
            )
            assertTrue("Unchanged archived file must remain in cache", secondPass.any { it.name == "archived_invoice.pdf" })
            assertTrue("Newly added file in modified subfolder must be detected", secondPass.any { it.name == "final_budget_v2.xlsx" })

            // 4. Instant CURRENT_FOLDER slice reuses cached folder without re-walking
            val sliced = engine2.getCachedSnapshotForScope(
                root = NodeRef.LocalFile(stableDir.absolutePath),
                scope = UltraSearchScope.CURRENT_FOLDER
            )
            assertEquals(1, sliced.size)
            assertEquals("archived_invoice.pdf", sliced.first().name)
        } finally {
            rootDir.deleteRecursively()
            db.close()
        }
    }

    @Test
    fun `exhaustive indexing reaches 30-level deep subfolders and the very last file`(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, StorageIndexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = StorageIndexRepository(db.storageIndexDao())
        val fsEngine = FileSystemEngine(context)

        val deepBase = File(fsEngine.appFilesDir, "deep_nest_root").apply {
            deleteRecursively()
            mkdirs()
        }
        var current = deepBase
        for (level in 1..30) {
            current = File(current, "lvl_$level").apply { mkdirs() }
        }
        val lastFile = File(current, "the_very_last_file_level30.txt").apply {
            writeText("deepest payload")
        }

        try {
            val engine1 = UltraSearchEngine(context, fsEngine, repo)
            val entries = engine1.autoIndexAllStorage(prefs = AppPreferences(), forceRefresh = true)
            assertTrue(
                "Expected 30-level deep last file to be indexed",
                entries.any { it.name == lastFile.name && it.fullPathDisplay == lastFile.absolutePath }
            )

            // Cold reload from Room finds the very last file instantly
            val engine2 = UltraSearchEngine(context, fsEngine, repo)
            val hydrated = engine2.warmLoadPersistedIndex()
            val res = engine2.executeQuery(
                entries = hydrated,
                query = UltraSearchQuery(nameQuery = "very_last_file_level30", scope = UltraSearchScope.ALL_STORAGE)
            )
            assertEquals(1, res.hits.size)
            assertEquals("the_very_last_file_level30.txt", res.hits.first().name)
        } finally {
            deepBase.deleteRecursively()
            db.close()
        }
    }

    @Test
    fun `surgical folder refresh and zero-wait live fallback find files even before indexing`(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, StorageIndexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = StorageIndexRepository(db.storageIndexDao())
        val fsEngine = FileSystemEngine(context)

        val liveDir = File(fsEngine.appFilesDir, "live_fallback_folder").apply {
            deleteRecursively()
            mkdirs()
        }
        val instantFile = File(liveDir, "urgent_contract_unindexed.pdf").apply {
            writeText("pdf payload")
        }

        try {
            // 1. Fresh engine with EMPTY cache & NO indexing run yet: live fallback still finds the file immediately!
            val coldEngine = UltraSearchEngine(context, fsEngine, repo)
            assertTrue(coldEngine.liveEntries.value.isEmpty())
            val liveResult = coldEngine.executeQueryWithLiveFallback(
                entries = emptyList(),
                query = UltraSearchQuery(
                    nameQuery = "urgent_contract_unindexed",
                    scope = UltraSearchScope.CURRENT_FOLDER
                ),
                root = NodeRef.LocalFile(liveDir.absolutePath),
                prefs = AppPreferences()
            )
            assertTrue(
                "Live fallback search must find file even before indexing runs",
                liveResult.hits.any { it.name == instantFile.name }
            )

            // 2. Surgical refreshFolderIncremental updates ONLY the target folder in memory & Room
            val addedAfter = File(liveDir, "newly_created_note.md").apply { writeText("hello") }
            coldEngine.refreshFolderIncremental(NodeRef.LocalFile(liveDir.absolutePath), recursive = false)
            assertTrue(
                "Surgical refresh should immediately add newly created file to liveEntries",
                coldEngine.liveEntries.value.any { it.name == addedAfter.name }
            )

            // 3. Surgical removeSubtreeEverywhere removes deleted file from memory & Room without clearing other cached entries
            addedAfter.delete()
            coldEngine.removeSubtreeEverywhere(NodeRef.LocalFile(addedAfter.absolutePath))
            assertFalse(coldEngine.liveEntries.value.any { it.name == addedAfter.name })
            assertTrue(coldEngine.liveEntries.value.any { it.name == instantFile.name })
        } finally {
            liveDir.deleteRecursively()
            db.close()
        }
    }

    @Test
    fun `interrupted initial scan resumes uncached folders cleanly without losing cached folders`(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, StorageIndexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = StorageIndexRepository(db.storageIndexDao())
        val fsEngine = FileSystemEngine(context)

        val baseDir = File(fsEngine.appFilesDir, "resume_cache_test").apply {
            deleteRecursively()
            mkdirs()
        }
        val cachedSub = File(baseDir, "CachedPart").apply { mkdirs() }
        val uncachedSub = File(baseDir, "RemainingPart").apply { mkdirs() }
        val cachedFile = File(cachedSub, "already_indexed.txt").apply { writeText("ok") }
        val missedFile = File(uncachedSub, "missed_during_interrupt.pdf").apply { writeText("pdf") }

        val oldTime = System.currentTimeMillis() - 10_000L
        cachedFile.setLastModified(oldTime)
        cachedSub.setLastModified(oldTime)
        missedFile.setLastModified(oldTime)
        uncachedSub.setLastModified(oldTime)
        baseDir.setLastModified(oldTime)

        try {
            // Simulate an interrupted scan: root & CachedPart were persisted, RemainingPart was NOT, and fullScanCompleted = false
            val engine1 = UltraSearchEngine(context, fsEngine, repo)
            engine1.refreshFolderIncremental(NodeRef.LocalFile(baseDir.absolutePath), recursive = false)
            engine1.refreshFolderIncremental(NodeRef.LocalFile(cachedSub.absolutePath), recursive = false)
            repo.updateSyncState(
                com.example.data.index.IndexSyncStateEntity(
                    fullScanCompleted = false,
                    lastCompletedAt = System.currentTimeMillis(),
                    indexedWithAllFiles = true,
                    linkedSafSignature = ""
                )
            )

            // Restart into fresh engine with forceRefresh = false: must NOT skip scan because fullScanCompleted is false!
            val engine2 = UltraSearchEngine(context, fsEngine, repo)
            val resumed = engine2.autoIndexAllStorage(prefs = AppPreferences(), forceRefresh = false)

            assertTrue(resumed.any { it.name == "already_indexed.txt" })
            assertTrue("Resumed scan must index previously missed subfolder file", resumed.any { it.name == "missed_during_interrupt.pdf" })
            assertTrue("Sync state must now record fullScanCompleted = true", repo.getSyncState()?.fullScanCompleted == true)
            assertFalse("isIndexing must be false after completion", engine2.indexStats.value.isIndexing)
        } finally {
            baseDir.deleteRecursively()
            db.close()
        }
    }

    @Test
    fun `sqlite LIKE special chars in folder names do not collide and current folder detects subfolder changes`(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, StorageIndexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = StorageIndexRepository(db.storageIndexDao())
        val fsEngine = FileSystemEngine(context)

        val baseDir = File(fsEngine.appFilesDir, "special_chars_cache_test").apply {
            deleteRecursively()
            mkdirs()
        }
        val underscoreFolder = File(baseDir, "my_folder").apply { mkdirs() }
        val siblingFolder = File(baseDir, "myXfolder").apply { mkdirs() }
        val percentFile = File(underscoreFolder, "100%_report.txt").apply { writeText("a") }
        val siblingFile = File(siblingFolder, "keep_me.txt").apply { writeText("b") }
        val nestedDir = File(siblingFolder, "SubLevel").apply { mkdirs() }

        val oldTime = System.currentTimeMillis() - 10_000L
        percentFile.setLastModified(oldTime)
        underscoreFolder.setLastModified(oldTime)
        siblingFile.setLastModified(oldTime)
        nestedDir.setLastModified(oldTime)
        siblingFolder.setLastModified(oldTime)
        baseDir.setLastModified(oldTime)

        try {
            val engine1 = UltraSearchEngine(context, fsEngine, repo)
            engine1.autoIndexAllStorage(prefs = AppPreferences(), forceRefresh = true)

            // Deleting my_folder from cache must NOT delete sibling myXfolder (SQLite '_' wildcard bug!)
            underscoreFolder.deleteRecursively()
            engine1.removeSubtreeEverywhere(NodeRef.LocalFile(underscoreFolder.absolutePath))

            val remaining = repo.loadAllEntries()
            assertFalse(remaining.any { it.name == "100%_report.txt" })
            assertTrue("Sibling folder matching LIKE '_' pattern must NOT be deleted", remaining.any { it.name == "keep_me.txt" })

            // Modifying ONLY nested subfolder inside siblingFolder (leaving siblingFolder's own mtime unchanged)
            val newNested = File(nestedDir, "added_inside_subfolder.docx").apply { writeText("doc") }
            val newTime = System.currentTimeMillis()
            newNested.setLastModified(newTime)
            nestedDir.setLastModified(newTime)
            siblingFolder.setLastModified(oldTime)

            val refreshedCurrent = engine1.ensureIndexed(
                root = NodeRef.LocalFile(siblingFolder.absolutePath),
                scope = UltraSearchScope.CURRENT_FOLDER,
                prefs = AppPreferences(),
                forceRefresh = false
            )
            assertTrue(
                "CURRENT_FOLDER incremental sync must detect new file inside subfolder even if parent mtime is unchanged",
                refreshedCurrent.any { it.name == "added_inside_subfolder.docx" }
            )
        } finally {
            baseDir.deleteRecursively()
            db.close()
        }
    }
}
