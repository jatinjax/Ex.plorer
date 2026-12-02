package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.model.ExcelCell
import com.example.model.NodeRef
import com.example.model.OfficeDocKind
import com.example.model.OfficeMetadata
import com.example.model.ParsedOfficeDocument
import com.example.model.SheetData
import com.example.model.SlideContent
import com.example.model.SlideTable
import com.example.model.StyledTextRun
import com.example.model.TextAlignMode
import com.example.model.WordBlock
import com.example.util.Formatters
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipInputStream
import kotlin.math.floor
import kotlin.math.max

/**
 * Pure-Kotlin OOXML (.docx, .pptx, .xlsx) + OLE2 (.doc, .ppt, .xls) Office document parser.
 * Zero external library dependencies; safe against malformed XML, zip bombs, and OOM bitmaps.
 */
object OfficeDocumentParser {
    private const val MAX_FILE_BYTES = 40 * 1024 * 1024 // 40 MB safety cap
    private const val MAX_XML_ENTRY_BYTES = 12 * 1024 * 1024
    private const val MAX_MEDIA_ENTRY_BYTES = 8 * 1024 * 1024
    private const val MAX_EMBEDDED_IMAGES = 24
    private const val MAX_EXCEL_ROWS = 2000
    private const val MAX_EXCEL_COLS = 80

    fun parseFromNode(
        context: Context,
        engine: FileSystemEngine,
        title: String,
        nodeRef: NodeRef,
        mimeType: String = ""
    ): Result<ParsedOfficeDocument> = runCatching {
        val bytes = readNodeBytes(context, engine, nodeRef)
            ?: throw IllegalStateException("Unable to read document file.")
        require(bytes.isNotEmpty()) { "Document file is empty." }
        parseBytes(title = title, bytes = bytes, mimeType = mimeType).getOrThrow()
    }

    fun parseBytes(
        title: String,
        bytes: ByteArray,
        mimeType: String = ""
    ): Result<ParsedOfficeDocument> = runCatching {
        val hintedKind = detectKindFromNameOrMime(title, mimeType)

        if (isZipBytes(bytes)) {
            val zipEntries = readZipEntries(bytes)
            val resolvedKind = when {
                zipEntries.containsKey("word/document.xml") -> OfficeDocKind.WORD
                zipEntries.keys.any { it.startsWith("ppt/slides/slide") && it.endsWith(".xml") } ||
                    zipEntries.containsKey("ppt/presentation.xml") -> OfficeDocKind.POWERPOINT
                zipEntries.containsKey("xl/workbook.xml") ||
                    zipEntries.keys.any { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") } -> OfficeDocKind.EXCEL
                else -> hintedKind
            }
            val metadata = parseCoreMetadata(zipEntries["docProps/core.xml"])
            return@runCatching when (resolvedKind) {
                OfficeDocKind.WORD -> parseDocx(title, metadata, zipEntries)
                OfficeDocKind.POWERPOINT -> parsePptx(title, metadata, zipEntries)
                OfficeDocKind.EXCEL -> parseXlsx(title, metadata, zipEntries)
            }
        }

        if (Ole2LegacyParser.isOle2Bytes(bytes)) {
            if (Ole2LegacyParser.isEncryptedOfficeContainer(bytes)) {
                throw SecurityException("This Office document is password-protected and cannot be previewed inline.")
            }
            return@runCatching when (hintedKind) {
                OfficeDocKind.WORD -> Ole2LegacyParser.parseLegacyWord(title, bytes).getOrThrow()
                OfficeDocKind.POWERPOINT -> Ole2LegacyParser.parseLegacyPowerPoint(title, bytes).getOrThrow()
                OfficeDocKind.EXCEL -> Ole2LegacyParser.parseLegacyExcel(title, bytes).getOrThrow()
            }
        }

        // Plain RTF fallback for .rtf files
        if (title.endsWith(".rtf", ignoreCase = true) || bytes.take(5).toByteArray().decodeToString() == "{\\rtf") {
            val text = stripBasicRtf(bytes.toString(Charsets.UTF_8))
            val paragraphs = text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
            val blocks = paragraphs.map { WordBlock.Paragraph(listOf(StyledTextRun(it))) }
            val words = paragraphs.sumOf { it.split(Regex("\\s+")).count { w -> w.isNotBlank() } }
            return@runCatching ParsedOfficeDocument.WordDocument(
                title = title,
                metadata = OfficeMetadata(),
                blocks = blocks,
                wordCount = words,
                isLegacyBinary = false
            )
        }

        throw IllegalArgumentException("Unsupported or corrupted Office document format.")
    }

    fun columnIndexToLetters(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (n >= 0) {
            sb.append(('A'.code + (n % 26)).toChar())
            n = (n / 26) - 1
        }
        return sb.reverse().toString()
    }

    private fun detectKindFromNameOrMime(name: String, mimeType: String): OfficeDocKind = when {
        Formatters.isPowerPointName(name, mimeType) -> OfficeDocKind.POWERPOINT
        Formatters.isExcelName(name, mimeType) -> OfficeDocKind.EXCEL
        else -> OfficeDocKind.WORD
    }

    private fun readNodeBytes(context: Context, engine: FileSystemEngine, nodeRef: NodeRef): ByteArray? {
        return when (nodeRef) {
            is NodeRef.ZipArchive -> {
                val tmp = File(context.cacheDir, "office_preview_${System.currentTimeMillis()}.tmp")
                try {
                    val ok = when {
                        engine.isRarArchiveRef(nodeRef.archiveRef) -> RarTreeHelper.extractEntryToFile(
                            openArchiveStream = { engine.openInputStream(nodeRef.archiveRef) },
                            targetEntryPath = nodeRef.entryPath,
                            destFile = tmp,
                            localFileHint = engine.localFileHint(nodeRef.archiveRef)
                        )
                        engine.is7zArchiveRef(nodeRef.archiveRef) -> SevenZipTreeHelper.extractEntryToFile(
                            openArchiveStream = { engine.openInputStream(nodeRef.archiveRef) },
                            targetEntryPath = nodeRef.entryPath,
                            destFile = tmp,
                            localFileHint = engine.localFileHint(nodeRef.archiveRef)
                        )
                        else -> ZipTreeHelper.extractEntryToFile(
                            openArchiveStream = { engine.openInputStream(nodeRef.archiveRef) },
                            targetEntryPath = nodeRef.entryPath,
                            destFile = tmp
                        )
                    }
                    if (!ok || !tmp.exists()) null
                    else tmp.inputStream().use { readCappedBytes(it, MAX_FILE_BYTES) }
                } finally {
                    runCatching { tmp.delete() }
                }
            }
            else -> engine.openInputStream(nodeRef)?.use { readCappedBytes(it, MAX_FILE_BYTES) }
        }
    }

    private fun readCappedBytes(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16384)
        var total = 0
        while (true) {
            val r = input.read(buf)
            if (r <= 0) break
            total += r
            if (total > maxBytes) {
                throw IllegalArgumentException("Document exceeds the ${maxBytes / (1024 * 1024)} MB inline preview limit.")
            }
            out.write(buf, 0, r)
        }
        return out.toByteArray()
    }

    private fun isZipBytes(bytes: ByteArray): Boolean {
        return bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            (bytes[2] == 0x03.toByte() || bytes[2] == 0x05.toByte())
    }

    private fun readZipEntries(bytes: ByteArray): Map<String, ByteArray> {
        val map = LinkedHashMap<String, ByteArray>()
        var totalRead = 0L
        val maxTotal = 64L * 1024L * 1024L
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name.replace('\\', '/').trimStart('/')
                if (!entry.isDirectory && isUsefulOfficeEntry(name)) {
                    val cap = if (name.contains("/media/", ignoreCase = true)) MAX_MEDIA_ENTRY_BYTES else MAX_XML_ENTRY_BYTES
                    val baos = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var entryBytes = 0
                    var exceeded = false
                    while (true) {
                        val r = zis.read(buf)
                        if (r <= 0) break
                        entryBytes += r
                        totalRead += r
                        if (entryBytes > cap || totalRead > maxTotal) {
                            exceeded = true
                            break
                        }
                        baos.write(buf, 0, r)
                    }
                    if (!exceeded) {
                        map[name] = baos.toByteArray()
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return map
    }

    private fun isUsefulOfficeEntry(name: String): Boolean {
        val low = name.lowercase(Locale.US)
        if (low.endsWith(".xml") || low.endsWith(".rels")) return true
        if (low.contains("/media/") && (
                low.endsWith(".png") || low.endsWith(".jpg") ||
                    low.endsWith(".jpeg") || low.endsWith(".webp") || low.endsWith(".bmp")
                )
        ) return true
        return false
    }

    private fun newXmlParser(bytes: ByteArray): XmlPullParser {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = true
        }
        return factory.newPullParser().apply {
            setInput(ByteArrayInputStream(bytes), "UTF-8")
        }
    }

    private fun parseCoreMetadata(coreXml: ByteArray?): OfficeMetadata {
        if (coreXml == null) return OfficeMetadata()
        var docTitle = ""
        var creator = ""
        var modified = ""
        runCatching {
            val parser = newXmlParser(coreXml)
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    when (parser.name.lowercase(Locale.US)) {
                        "title" -> docTitle = parser.nextText().trim()
                        "creator" -> creator = parser.nextText().trim()
                        "modified" -> modified = parser.nextText().trim().take(10)
                    }
                }
                event = parser.next()
            }
        }
        return OfficeMetadata(title = docTitle, author = creator, modified = modified)
    }

    private fun parseRelationships(relsXml: ByteArray?, baseDir: String): Map<String, String> {
        if (relsXml == null) return emptyMap()
        val rels = HashMap<String, String>()
        runCatching {
            val parser = newXmlParser(relsXml)
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name.equals("Relationship", ignoreCase = true)) {
                    val id = parser.getAttributeValue(null, "Id")
                    val target = parser.getAttributeValue(null, "Target")
                    if (!id.isNullOrBlank() && !target.isNullOrBlank()) {
                        rels[id] = resolveZipTarget(baseDir, target)
                    }
                }
                event = parser.next()
            }
        }
        return rels
    }

    private fun resolveZipTarget(baseDir: String, target: String): String {
        val clean = target.replace('\\', '/')
        if (clean.startsWith("http://") || clean.startsWith("https://") || clean.startsWith("mailto:")) {
            return clean
        }
        if (clean.startsWith("/")) return clean.trimStart('/')
        val combined = if (baseDir.isEmpty()) clean else "$baseDir/$clean"
        val stack = ArrayDeque<String>()
        combined.split('/').forEach { part ->
            when (part) {
                "", "." -> Unit
                ".." -> if (stack.isNotEmpty()) stack.removeLast()
                else -> stack.addLast(part)
            }
        }
        return stack.joinToString("/")
    }

    private fun decodeBitmapSafe(bytes: ByteArray?, maxDim: Int = 1280): Bitmap? {
        if (bytes == null || bytes.isEmpty()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val w = bounds.outWidth
            val h = bounds.outHeight
            if (w <= 0 || h <= 0) return@runCatching null
            var sample = 1
            while (max(w / sample, h / sample) > maxDim) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }.getOrNull()
    }

    // ==================== WORD (.docx) ====================

    private fun parseDocx(
        title: String,
        metadata: OfficeMetadata,
        entries: Map<String, ByteArray>
    ): ParsedOfficeDocument.WordDocument {
        val docXml = entries["word/document.xml"]
            ?: throw IllegalArgumentException("Missing word/document.xml in Word document.")
        val rels = parseRelationships(entries["word/_rels/document.xml.rels"], "word")
        val numberedNumIds = parseDocxNumberedNumIds(entries["word/numbering.xml"])
        val blocks = mutableListOf<WordBlock>()
        var decodedImageCount = 0

        val parser = newXmlParser(docXml)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "p" -> {
                        val (para, imgIds, hasPageBreak) = readDocxParagraph(parser, numberedNumIds)
                        if (para != null) blocks.add(para)
                        for (relId in imgIds) {
                            if (decodedImageCount >= MAX_EMBEDDED_IMAGES) break
                            val mediaPath = rels[relId] ?: continue
                            val bmp = decodeBitmapSafe(entries[mediaPath])
                            if (bmp != null) {
                                decodedImageCount++
                                blocks.add(WordBlock.EmbeddedImage(bmp))
                            }
                        }
                        if (hasPageBreak) blocks.add(WordBlock.PageBreak)
                    }
                    "tbl" -> {
                        val table = readDocxTable(parser)
                        if (table.rows.isNotEmpty()) blocks.add(table)
                    }
                }
            }
            event = parser.next()
        }

        val wordCount = blocks.sumOf { block ->
            when (block) {
                is WordBlock.Paragraph -> block.plainText.split(Regex("\\s+")).count { it.isNotBlank() }
                is WordBlock.Table -> block.rows.sumOf { row ->
                    row.sumOf { cell -> cell.split(Regex("\\s+")).count { it.isNotBlank() } }
                }
                else -> 0
            }
        }

        return ParsedOfficeDocument.WordDocument(
            title = metadata.title.ifBlank { title },
            metadata = metadata,
            blocks = blocks,
            wordCount = wordCount,
            isLegacyBinary = false
        )
    }

    private data class DocxParagraphResult(
        val paragraph: WordBlock.Paragraph?,
        val imageRelIds: List<String>,
        val hasPageBreak: Boolean
    )

    private fun parseDocxNumberedNumIds(numberingXml: ByteArray?): Set<String> {
        if (numberingXml == null) return setOf("2")
        val orderedAbstractIds = HashSet<String>()
        val numIdToAbstract = HashMap<String, String>()
        runCatching {
            val parser = newXmlParser(numberingXml)
            var currentAbstractId: String? = null
            var currentNumId: String? = null
            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "abstractNum" -> currentAbstractId = getAttrAnyNs(parser, "abstractNumId")
                        "numFmt" -> {
                            val fmt = getAttrAnyNs(parser, "val").orEmpty().lowercase(Locale.US)
                            val absId = currentAbstractId
                            if (absId != null && fmt.isNotEmpty() && fmt != "bullet" && fmt != "none") {
                                orderedAbstractIds.add(absId)
                            }
                        }
                        "num" -> currentNumId = getAttrAnyNs(parser, "numId")
                        "abstractNumId" -> {
                            val nId = currentNumId
                            val absId = getAttrAnyNs(parser, "val")
                            if (nId != null && absId != null) {
                                numIdToAbstract[nId] = absId
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> when (parser.name) {
                        "abstractNum" -> currentAbstractId = null
                        "num" -> currentNumId = null
                    }
                }
                ev = parser.next()
            }
        }
        val result = HashSet<String>()
        numIdToAbstract.forEach { (numId, absId) ->
            if (absId in orderedAbstractIds) result.add(numId)
        }
        if (result.isEmpty()) result.add("2")
        return result
    }

    private fun readDocxParagraph(
        parser: XmlPullParser,
        numberedNumIds: Set<String> = setOf("2")
    ): DocxParagraphResult {
        val runs = mutableListOf<StyledTextRun>()
        val imageRelIds = mutableListOf<String>()
        var headingLevel = 0
        var listLevel = -1
        var isNumberedList = false
        var align = TextAlignMode.START
        var hasPageBreak = false

        var inRun = false
        var bold = false
        var italic = false
        var underline = false
        var strike = false
        var fontSizeSp: Float? = null
        var colorRgb: Int? = null
        val runText = StringBuilder()

        fun flushRun() {
            if (runText.isNotEmpty()) {
                runs.add(
                    StyledTextRun(
                        text = runText.toString(),
                        bold = bold,
                        italic = italic,
                        underline = underline,
                        strikethrough = strike,
                        fontSizeSp = fontSizeSp,
                        colorRgb = colorRgb
                    )
                )
                runText.setLength(0)
            }
        }

        var depth = 1
        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            when (ev) {
                XmlPullParser.START_TAG -> {
                    depth++
                    when (parser.name) {
                        "pStyle" -> {
                            val styleVal = getAttrAnyNs(parser, "val").orEmpty()
                            headingLevel = mapHeadingStyle(styleVal)
                        }
                        "numPr" -> if (listLevel < 0) listLevel = 0
                        "numId" -> {
                            val nId = getAttrAnyNs(parser, "val")
                            if (nId != null && nId in numberedNumIds) {
                                isNumberedList = true
                            }
                        }
                        "ilvl" -> {
                            val lvl = getAttrAnyNs(parser, "val")?.toIntOrNull()
                            if (lvl != null) listLevel = lvl.coerceIn(0, 4)
                        }
                        "jc" -> {
                            align = when (getAttrAnyNs(parser, "val")?.lowercase(Locale.US)) {
                                "center" -> TextAlignMode.CENTER
                                "right", "end" -> TextAlignMode.END
                                else -> TextAlignMode.START
                            }
                        }
                        "r" -> {
                            inRun = true
                            bold = false
                            italic = false
                            underline = false
                            strike = false
                            fontSizeSp = null
                            colorRgb = null
                            runText.setLength(0)
                        }
                        "b" -> if (inRun) bold = !isXmlOff(getAttrAnyNs(parser, "val"))
                        "i" -> if (inRun) italic = !isXmlOff(getAttrAnyNs(parser, "val"))
                        "u" -> if (inRun) {
                            val v = getAttrAnyNs(parser, "val")
                            underline = v == null || !v.equals("none", ignoreCase = true)
                        }
                        "strike", "dstrike" -> if (inRun) strike = !isXmlOff(getAttrAnyNs(parser, "val"))
                        "sz" -> if (inRun) {
                            val halfPts = getAttrAnyNs(parser, "val")?.toFloatOrNull()
                            if (halfPts != null && halfPts in 10f..144f) {
                                fontSizeSp = (halfPts / 2f).coerceIn(10f, 36f)
                            }
                        }
                        "color" -> if (inRun) {
                            colorRgb = parseHexRgb(getAttrAnyNs(parser, "val"))
                        }
                        "t" -> {
                            if (inRun) {
                                runText.append(parser.nextText())
                                depth--
                            }
                        }
                        "tab" -> if (inRun) runText.append("    ")
                        "br" -> {
                            val brType = getAttrAnyNs(parser, "type")
                            if (brType.equals("page", ignoreCase = true)) {
                                hasPageBreak = true
                            } else if (inRun) {
                                runText.append('\n')
                            }
                        }
                        "blip" -> {
                            val embed = getAttrAnyNs(parser, "embed")
                            if (!embed.isNullOrBlank()) imageRelIds.add(embed)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "r" && inRun) {
                        flushRun()
                        inRun = false
                    }
                    depth--
                }
            }
        }

        val hasText = runs.any { it.text.isNotBlank() }
        val paragraph = if (hasText) {
            WordBlock.Paragraph(
                runs = mergeAdjacentRuns(runs),
                headingLevel = headingLevel,
                listLevel = listLevel,
                isNumberedList = listLevel >= 0 && isNumberedList,
                align = align
            )
        } else null
        return DocxParagraphResult(paragraph, imageRelIds, hasPageBreak)
    }

    private fun readDocxTable(parser: XmlPullParser): WordBlock.Table {
        val rows = mutableListOf<List<String>>()
        var currentRow: MutableList<String>? = null
        var currentCellText: StringBuilder? = null
        var cellHasContent = false

        var depth = 1
        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            when (ev) {
                XmlPullParser.START_TAG -> {
                    depth++
                    when (parser.name) {
                        "tr" -> currentRow = mutableListOf()
                        "tc" -> {
                            currentCellText = StringBuilder()
                            cellHasContent = false
                        }
                        "p" -> {
                            if (currentCellText != null && cellHasContent) {
                                currentCellText.append('\n')
                            }
                        }
                        "t" -> {
                            val txt = parser.nextText()
                            depth--
                            if (currentCellText != null && txt.isNotEmpty()) {
                                currentCellText.append(txt)
                                cellHasContent = true
                            }
                        }
                        "br" -> currentCellText?.append('\n')
                        "tab" -> currentCellText?.append(' ')
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "tc" -> {
                            currentRow?.add(currentCellText?.toString()?.trim().orEmpty())
                            currentCellText = null
                        }
                        "tr" -> {
                            val r = currentRow
                            if (r != null && r.isNotEmpty()) rows.add(r)
                            currentRow = null
                        }
                    }
                    depth--
                }
            }
        }
        return WordBlock.Table(rows)
    }

    // ==================== POWERPOINT (.pptx) ====================

    private fun parsePptx(
        title: String,
        metadata: OfficeMetadata,
        entries: Map<String, ByteArray>
    ): ParsedOfficeDocument.PresentationDocument {
        val slidePaths = resolvePptxSlideOrder(entries)
        require(slidePaths.isNotEmpty()) { "No slides found in this PowerPoint presentation." }

        val slides = mutableListOf<SlideContent>()
        var decodedImageCount = 0

        slidePaths.forEachIndexed { idx, slidePath ->
            val slideXml = entries[slidePath] ?: return@forEachIndexed
            val slideFileName = slidePath.substringAfterLast('/')
            val slideDir = slidePath.substringBeforeLast('/', "ppt/slides")
            val relsPath = "$slideDir/_rels/$slideFileName.rels"
            val slideRels = parseRelationships(entries[relsPath], slideDir)

            val parsed = parsePptxSlideXml(slideXml)
            val images = mutableListOf<Bitmap>()
            for (relId in parsed.imageRelIds) {
                if (decodedImageCount >= MAX_EMBEDDED_IMAGES) break
                val mediaPath = slideRels[relId] ?: continue
                val bmp = decodeBitmapSafe(entries[mediaPath], maxDim = 1080)
                if (bmp != null) {
                    decodedImageCount++
                    images.add(bmp)
                }
            }

            val notesPath = slideRels.values.firstOrNull {
                it.contains("notesSlides/", ignoreCase = true) && it.endsWith(".xml", ignoreCase = true)
            }
            val speakerNotes = if (notesPath != null) extractPptxNotesText(entries[notesPath]) else ""

            slides.add(
                SlideContent(
                    number = idx + 1,
                    title = parsed.title,
                    subtitle = parsed.subtitle,
                    bodyParagraphs = parsed.bodyParagraphs,
                    tables = parsed.tables,
                    images = images,
                    speakerNotes = speakerNotes,
                    backgroundColorRgb = parsed.backgroundColorRgb
                )
            )
        }

        return ParsedOfficeDocument.PresentationDocument(
            title = metadata.title.ifBlank { title },
            metadata = metadata,
            slides = slides,
            isLegacyBinary = false
        )
    }

    private fun resolvePptxSlideOrder(entries: Map<String, ByteArray>): List<String> {
        val presXml = entries["ppt/presentation.xml"]
        val presRels = parseRelationships(entries["ppt/_rels/presentation.xml.rels"], "ppt")
        val ordered = mutableListOf<String>()

        if (presXml != null && presRels.isNotEmpty()) {
            runCatching {
                val parser = newXmlParser(presXml)
                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG && parser.name == "sldId") {
                        val rId = getRelIdAttr(parser)
                        val target = if (rId != null) presRels[rId] else null
                        if (target != null && entries.containsKey(target)) {
                            ordered.add(target)
                        }
                    }
                    ev = parser.next()
                }
            }
        }
        if (ordered.isNotEmpty()) return ordered

        val slideRegex = Regex("^ppt/slides/slide(\\d+)\\.xml$", RegexOption.IGNORE_CASE)
        return entries.keys
            .mapNotNull { key ->
                val m = slideRegex.matchEntire(key) ?: return@mapNotNull null
                (m.groupValues[1].toIntOrNull() ?: Int.MAX_VALUE) to key
            }
            .sortedBy { it.first }
            .map { it.second }
    }

    private data class ParsedSlideRaw(
        val title: String,
        val subtitle: String,
        val bodyParagraphs: List<WordBlock.Paragraph>,
        val tables: List<SlideTable>,
        val imageRelIds: List<String>,
        val backgroundColorRgb: Int? = null
    )

    private fun parsePptxSlideXml(slideXml: ByteArray): ParsedSlideRaw {
        var slideTitle = ""
        var slideSubtitle = ""
        val bodyParagraphs = mutableListOf<WordBlock.Paragraph>()
        val tables = mutableListOf<SlideTable>()
        val imageRelIds = mutableListOf<String>()
        var backgroundColorRgb: Int? = null
        var inSlideBg = false

        val parser = newXmlParser(slideXml)
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "bg" -> inSlideBg = true
                    "srgbClr" -> if (inSlideBg && backgroundColorRgb == null) {
                        backgroundColorRgb = parseHexRgbAllowDark(getAttrAnyNs(parser, "val"))
                    }
                    "sp" -> {
                        val (phType, paragraphs) = readPptxShape(parser)
                        val joined = paragraphs.joinToString("\n") { it.plainText }.trim()
                        when (phType) {
                            "title", "ctrTitle" -> if (slideTitle.isBlank() && joined.isNotBlank()) slideTitle = joined
                            "subTitle" -> if (slideSubtitle.isBlank() && joined.isNotBlank()) slideSubtitle = joined
                            "sldNum", "ftr", "dt" -> Unit // skip slide number / footer chrome
                            else -> {
                                if (slideTitle.isBlank() && paragraphs.size == 1 && joined.length in 1..90 && bodyParagraphs.isEmpty()) {
                                    slideTitle = joined
                                } else {
                                    bodyParagraphs.addAll(paragraphs)
                                }
                            }
                        }
                    }
                    "tbl" -> {
                        val t = readDrawingMlTable(parser)
                        if (t.rows.isNotEmpty()) tables.add(t)
                    }
                    "blip" -> {
                        val embed = getAttrAnyNs(parser, "embed")
                        if (!embed.isNullOrBlank()) imageRelIds.add(embed)
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "bg") inSlideBg = false
                }
            }
            ev = parser.next()
        }
        return ParsedSlideRaw(slideTitle, slideSubtitle, bodyParagraphs, tables, imageRelIds, backgroundColorRgb)
    }

    private fun readPptxShape(parser: XmlPullParser): Pair<String, List<WordBlock.Paragraph>> {
        var phType = ""
        val paragraphs = mutableListOf<WordBlock.Paragraph>()
        var depth = 1
        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            when (ev) {
                XmlPullParser.START_TAG -> {
                    depth++
                    when (parser.name) {
                        "ph" -> phType = getAttrAnyNs(parser, "type").orEmpty()
                        "p" -> {
                            val para = readDrawingMlParagraph(parser)
                            depth-- // readDrawingMlParagraph consumes </p>
                            if (para != null) paragraphs.add(para)
                        }
                    }
                }
                XmlPullParser.END_TAG -> depth--
            }
        }
        return phType to paragraphs
    }

    private fun readDrawingMlParagraph(parser: XmlPullParser): WordBlock.Paragraph? {
        val runs = mutableListOf<StyledTextRun>()
        var level = -1
        var align = TextAlignMode.START
        var hasBullet = false

        var inRun = false
        var inRPr = false
        var bold = false
        var italic = false
        var underline = false
        var strike = false
        var fontSizeSp: Float? = null
        var colorRgb: Int? = null
        val runText = StringBuilder()

        fun flushRun() {
            if (runText.isNotEmpty()) {
                runs.add(
                    StyledTextRun(
                        text = runText.toString(),
                        bold = bold,
                        italic = italic,
                        underline = underline,
                        strikethrough = strike,
                        fontSizeSp = fontSizeSp,
                        colorRgb = colorRgb
                    )
                )
                runText.setLength(0)
            }
        }

        var depth = 1
        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            when (ev) {
                XmlPullParser.START_TAG -> {
                    depth++
                    when (parser.name) {
                        "pPr" -> {
                            val lvl = getAttrAnyNs(parser, "lvl")?.toIntOrNull()
                            if (lvl != null) {
                                level = lvl.coerceIn(0, 4)
                                hasBullet = true
                            }
                            align = when (getAttrAnyNs(parser, "algn")?.lowercase(Locale.US)) {
                                "ctr" -> TextAlignMode.CENTER
                                "r" -> TextAlignMode.END
                                else -> TextAlignMode.START
                            }
                        }
                        "buChar", "buAutoNum" -> {
                            hasBullet = true
                            if (level < 0) level = 0
                        }
                        "buNone" -> hasBullet = false
                        "r" -> {
                            inRun = true
                            inRPr = false
                            bold = false
                            italic = false
                            underline = false
                            strike = false
                            fontSizeSp = null
                            colorRgb = null
                            runText.setLength(0)
                        }
                        "rPr" -> if (inRun) {
                            inRPr = true
                            bold = getAttrAnyNs(parser, "b") == "1" || getAttrAnyNs(parser, "b").equals("true", true)
                            italic = getAttrAnyNs(parser, "i") == "1" || getAttrAnyNs(parser, "i").equals("true", true)
                            val u = getAttrAnyNs(parser, "u")
                            underline = u != null && !u.equals("none", ignoreCase = true)
                            val st = getAttrAnyNs(parser, "strike")
                            strike = st != null && !st.equals("noStrike", ignoreCase = true)
                            val szHundredths = getAttrAnyNs(parser, "sz")?.toFloatOrNull()
                            if (szHundredths != null && szHundredths in 600f..7200f) {
                                fontSizeSp = (szHundredths / 100f).coerceIn(11f, 32f)
                            }
                        }
                        "srgbClr" -> if (inRun && inRPr && colorRgb == null) {
                            colorRgb = parseHexRgb(getAttrAnyNs(parser, "val"))
                        }
                        "t" -> {
                            val txt = parser.nextText()
                            depth--
                            if (inRun) runText.append(txt)
                            else if (txt.isNotEmpty()) runs.add(StyledTextRun(txt))
                        }
                        "br" -> if (inRun) runText.append('\n')
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "rPr" -> inRPr = false
                        "r" -> if (inRun) {
                            flushRun()
                            inRun = false
                            inRPr = false
                        }
                    }
                    depth--
                }
            }
        }
        val merged = mergeAdjacentRuns(runs)
        if (merged.none { it.text.isNotBlank() }) return null
        return WordBlock.Paragraph(
            runs = merged,
            listLevel = if (hasBullet) level.coerceAtLeast(0) else -1,
            align = align
        )
    }

    private fun readDrawingMlTable(parser: XmlPullParser): SlideTable {
        val rows = mutableListOf<List<String>>()
        var currentRow: MutableList<String>? = null
        var currentCell: StringBuilder? = null
        var depth = 1
        while (depth > 0) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            when (ev) {
                XmlPullParser.START_TAG -> {
                    depth++
                    when (parser.name) {
                        "tr" -> currentRow = mutableListOf()
                        "tc" -> currentCell = StringBuilder()
                        "t" -> {
                            val txt = parser.nextText()
                            depth--
                            if (currentCell != null && txt.isNotEmpty()) {
                                if (currentCell.isNotEmpty()) currentCell.append(' ')
                                currentCell.append(txt)
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "tc" -> {
                            currentRow?.add(currentCell?.toString()?.trim().orEmpty())
                            currentCell = null
                        }
                        "tr" -> {
                            val r = currentRow
                            if (r != null && r.isNotEmpty()) rows.add(r)
                            currentRow = null
                        }
                    }
                    depth--
                }
            }
        }
        return SlideTable(rows)
    }

    private fun extractPptxNotesText(notesXml: ByteArray?): String {
        if (notesXml == null) return ""
        val lines = mutableListOf<String>()
        runCatching {
            val parser = newXmlParser(notesXml)
            val paraBuf = StringBuilder()
            var inBody = false
            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "txBody" -> inBody = true
                        "p" -> paraBuf.setLength(0)
                        "t" -> if (inBody) paraBuf.append(parser.nextText())
                    }
                    XmlPullParser.END_TAG -> when (parser.name) {
                        "p" -> {
                            val line = paraBuf.toString().trim()
                            // Skip standalone slide number placeholders at bottom of notes
                            if (line.isNotEmpty() && !(line.length <= 3 && line.all { it.isDigit() })) {
                                lines.add(line)
                            }
                            paraBuf.setLength(0)
                        }
                        "txBody" -> inBody = false
                    }
                }
                ev = parser.next()
            }
        }
        return lines.joinToString("\n")
    }

    // ==================== EXCEL (.xlsx) ====================

    private fun parseXlsx(
        title: String,
        metadata: OfficeMetadata,
        entries: Map<String, ByteArray>
    ): ParsedOfficeDocument.SpreadsheetDocument {
        val sharedStrings = parseXlsxSharedStrings(entries["xl/sharedStrings.xml"])
        val parsedStyles = parseXlsxStyles(entries["xl/styles.xml"])
        val sheetRefs = resolveXlsxSheets(entries)
        require(sheetRefs.isNotEmpty()) { "No worksheets found in this Excel workbook." }

        val sheets = sheetRefs.map { (sheetName, sheetPath) ->
            val xml = entries[sheetPath]
            if (xml != null) parseXlsxSheet(sheetName, xml, sharedStrings, parsedStyles)
            else SheetData(name = sheetName, rows = emptyList(), columnCount = 0)
        }

        return ParsedOfficeDocument.SpreadsheetDocument(
            title = metadata.title.ifBlank { title },
            metadata = metadata,
            sheets = sheets,
            isLegacyBinary = false
        )
    }

    private fun parseXlsxSharedStrings(xml: ByteArray?): List<String> {
        if (xml == null) return emptyList()
        val list = mutableListOf<String>()
        runCatching {
            val parser = newXmlParser(xml)
            var ev = parser.eventType
            var inSi = false
            var inPhonetic = false
            val sb = StringBuilder()
            while (ev != XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "si" -> {
                            inSi = true
                            sb.setLength(0)
                        }
                        "rPh" -> inPhonetic = true
                        "t" -> if (inSi && !inPhonetic) sb.append(parser.nextText())
                    }
                    XmlPullParser.END_TAG -> when (parser.name) {
                        "rPh" -> inPhonetic = false
                        "si" -> {
                            list.add(sb.toString())
                            inSi = false
                        }
                    }
                }
                ev = parser.next()
            }
        }
        return list
    }

    private data class ExcelFontMeta(
        val bold: Boolean = false,
        val italic: Boolean = false,
        val textColorRgb: Int? = null
    )

    private data class ExcelStyleMeta(
        val bold: Boolean = false,
        val italic: Boolean = false,
        val textColorRgb: Int? = null,
        val bgColorRgb: Int? = null,
        val align: TextAlignMode? = null,
        val numberFormat: String? = null
    )

    private data class ParsedExcelStyles(
        val dateStyleIndices: Set<Int> = emptySet(),
        val cellStyles: Map<Int, ExcelStyleMeta> = emptyMap()
    )

    private fun parseXlsxStyles(stylesXml: ByteArray?): ParsedExcelStyles {
        if (stylesXml == null) return ParsedExcelStyles()
        val builtInDateIds = setOf(14, 15, 16, 17, 18, 19, 20, 21, 22, 45, 46, 47)
        val builtInPercentIds = setOf(9, 10)
        val builtInCurrencyIds = setOf(5, 6, 7, 8, 42, 44)
        val builtInDecimalIds = setOf(2, 4)

        val customDateIds = HashSet<Int>()
        val customFormatKinds = HashMap<Int, String>()
        val fonts = mutableListOf<ExcelFontMeta>()
        val fills = mutableListOf<Int?>()
        val dateStyleIndices = HashSet<Int>()
        val cellStyles = HashMap<Int, ExcelStyleMeta>()

        runCatching {
            val parser = newXmlParser(stylesXml)
            var inFonts = false
            var inFont = false
            var fontBold = false
            var fontItalic = false
            var fontColor: Int? = null

            var inFills = false
            var inFill = false
            var fillPatternSolid = false
            var fillBgColor: Int? = null

            var inCellXfs = false
            var inXf = false
            var xfIndex = 0
            var xfNumFmtId = 0
            var xfFontId = 0
            var xfFillId = 0
            var xfAlign: TextAlignMode? = null

            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "numFmt" -> {
                            val id = getAttrAnyNs(parser, "numFmtId")?.toIntOrNull()
                            val code = getAttrAnyNs(parser, "formatCode").orEmpty().lowercase(Locale.US)
                            if (id != null) {
                                when {
                                    looksLikeDateFormat(code) -> customDateIds.add(id)
                                    code.contains('%') -> customFormatKinds[id] = "percent"
                                    code.contains('$') || code.contains('€') || code.contains('£') || code.contains('₹') ->
                                        customFormatKinds[id] = "currency"
                                    code.contains("0.00") -> customFormatKinds[id] = "decimal"
                                }
                            }
                        }
                        "fonts" -> inFonts = true
                        "font" -> if (inFonts) {
                            inFont = true
                            fontBold = false
                            fontItalic = false
                            fontColor = null
                        }
                        "b" -> if (inFont) fontBold = !isXmlOff(getAttrAnyNs(parser, "val"))
                        "i" -> if (inFont) fontItalic = !isXmlOff(getAttrAnyNs(parser, "val"))
                        "color" -> if (inFont) {
                            fontColor = parseArgbOrRgbHex(getAttrAnyNs(parser, "rgb"), skipNearBlack = true)
                        }
                        "fills" -> inFills = true
                        "fill" -> if (inFills) {
                            inFill = true
                            fillPatternSolid = false
                            fillBgColor = null
                        }
                        "patternFill" -> if (inFill) {
                            val pt = getAttrAnyNs(parser, "patternType")
                            fillPatternSolid = pt.equals("solid", ignoreCase = true)
                        }
                        "fgColor" -> if (inFill && fillPatternSolid) {
                            fillBgColor = parseArgbOrRgbHex(getAttrAnyNs(parser, "rgb"), skipNearBlack = false)
                        }
                        "cellXfs" -> {
                            inCellXfs = true
                            xfIndex = 0
                        }
                        "xf" -> if (inCellXfs) {
                            inXf = true
                            xfNumFmtId = getAttrAnyNs(parser, "numFmtId")?.toIntOrNull() ?: 0
                            xfFontId = getAttrAnyNs(parser, "fontId")?.toIntOrNull() ?: 0
                            xfFillId = getAttrAnyNs(parser, "fillId")?.toIntOrNull() ?: 0
                            xfAlign = null
                        }
                        "alignment" -> if (inXf) {
                            xfAlign = when (getAttrAnyNs(parser, "horizontal")?.lowercase(Locale.US)) {
                                "center" -> TextAlignMode.CENTER
                                "right" -> TextAlignMode.END
                                "left" -> TextAlignMode.START
                                else -> null
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> when (parser.name) {
                        "font" -> if (inFont) {
                            fonts.add(ExcelFontMeta(fontBold, fontItalic, fontColor))
                            inFont = false
                        }
                        "fonts" -> inFonts = false
                        "fill" -> if (inFill) {
                            fills.add(if (fillPatternSolid) fillBgColor else null)
                            inFill = false
                        }
                        "fills" -> inFills = false
                        "xf" -> if (inXf) {
                            if (xfNumFmtId in builtInDateIds || xfNumFmtId in customDateIds) {
                                dateStyleIndices.add(xfIndex)
                            }
                            val numFmtKind = customFormatKinds[xfNumFmtId] ?: when (xfNumFmtId) {
                                in builtInPercentIds -> "percent"
                                in builtInCurrencyIds -> "currency"
                                in builtInDecimalIds -> "decimal"
                                else -> null
                            }
                            val font = fonts.getOrNull(xfFontId)
                            val fillColor = fills.getOrNull(xfFillId)
                            if (font?.bold == true || font?.italic == true || font?.textColorRgb != null ||
                                fillColor != null || xfAlign != null || numFmtKind != null
                            ) {
                                cellStyles[xfIndex] = ExcelStyleMeta(
                                    bold = font?.bold ?: false,
                                    italic = font?.italic ?: false,
                                    textColorRgb = font?.textColorRgb,
                                    bgColorRgb = fillColor,
                                    align = xfAlign,
                                    numberFormat = numFmtKind
                                )
                            }
                            xfIndex++
                            inXf = false
                        }
                        "cellXfs" -> inCellXfs = false
                    }
                }
                ev = parser.next()
            }
        }
        return ParsedExcelStyles(dateStyleIndices = dateStyleIndices, cellStyles = cellStyles)
    }

    private fun parseArgbOrRgbHex(raw: String?, skipNearBlack: Boolean): Int? {
        if (raw.isNullOrBlank()) return null
        val hex = raw.trim().removePrefix("#")
        val rgbHex = when (hex.length) {
            8 -> hex.substring(2) // strip AA from AARRGGBB
            6 -> hex
            else -> return null
        }
        return if (skipNearBlack) parseHexRgb(rgbHex) else parseHexRgbAllowDark(rgbHex)
    }

    private fun looksLikeDateFormat(code: String): Boolean {
        val cleaned = code.replace(Regex("\"[^\"]*\""), "").replace(Regex("\\[[^]]*]"), "")
        return (cleaned.contains('y') || cleaned.contains('d')) &&
            (cleaned.contains('/') || cleaned.contains('-') || cleaned.contains('m'))
    }

    private fun resolveXlsxSheets(entries: Map<String, ByteArray>): List<Pair<String, String>> {
        val wbXml = entries["xl/workbook.xml"]
        val wbRels = parseRelationships(entries["xl/_rels/workbook.xml.rels"], "xl")
        val sheets = mutableListOf<Pair<String, String>>()

        if (wbXml != null) {
            runCatching {
                val parser = newXmlParser(wbXml)
                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG && parser.name == "sheet") {
                        val name = getAttrAnyNs(parser, "name").orEmpty().ifBlank { "Sheet${sheets.size + 1}" }
                        val rId = getRelIdAttr(parser)
                        val target = if (rId != null) wbRels[rId] else null
                        if (target != null && entries.containsKey(target)) {
                            sheets.add(name to target)
                        }
                    }
                    ev = parser.next()
                }
            }
        }
        if (sheets.isNotEmpty()) return sheets

        val sheetRegex = Regex("^xl/worksheets/sheet(\\d+)\\.xml$", RegexOption.IGNORE_CASE)
        return entries.keys
            .mapNotNull { key ->
                val m = sheetRegex.matchEntire(key) ?: return@mapNotNull null
                val num = m.groupValues[1].toIntOrNull() ?: Int.MAX_VALUE
                Triple(num, "Sheet$num", key)
            }
            .sortedBy { it.first }
            .map { it.second to it.third }
    }

    private fun parseXlsxSheet(
        sheetName: String,
        sheetXml: ByteArray,
        sharedStrings: List<String>,
        parsedStyles: ParsedExcelStyles
    ): SheetData {
        val rowMap = LinkedHashMap<Int, MutableMap<Int, ExcelCell>>()
        var maxRow = -1
        var maxCol = -1
        var truncatedRows = false
        var truncatedCols = false

        runCatching {
            val parser = newXmlParser(sheetXml)
            var currentRowIdx = -1
            var currentColIdx = -1
            var cellType = ""
            var cellStyleIdx = -1
            var cellFormula: String? = null
            var cellRawValue = StringBuilder()
            var inlineStrBuf = StringBuilder()
            var inCell = false
            var inInlineStr = false

            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "row" -> {
                            val rAttr = getAttrAnyNs(parser, "r")?.toIntOrNull()
                            currentRowIdx = if (rAttr != null) (rAttr - 1).coerceAtLeast(0) else currentRowIdx + 1
                            currentColIdx = -1
                        }
                        "c" -> {
                            inCell = true
                            inInlineStr = false
                            cellType = getAttrAnyNs(parser, "t").orEmpty()
                            cellStyleIdx = getAttrAnyNs(parser, "s")?.toIntOrNull() ?: -1
                            cellFormula = null
                            cellRawValue.setLength(0)
                            inlineStrBuf.setLength(0)

                            val ref = getAttrAnyNs(parser, "r")
                            if (!ref.isNullOrBlank()) {
                                val (parsedRow, parsedCol) = parseCellRef(ref)
                                if (parsedRow >= 0) currentRowIdx = parsedRow
                                currentColIdx = if (parsedCol >= 0) parsedCol else currentColIdx + 1
                            } else {
                                currentColIdx++
                            }
                        }
                        "f" -> if (inCell) {
                            val fText = parser.nextText().trim()
                            if (fText.isNotEmpty()) cellFormula = "=$fText"
                        }
                        "v" -> if (inCell) {
                            cellRawValue.append(parser.nextText())
                        }
                        "is" -> if (inCell) inInlineStr = true
                        "t" -> if (inCell && inInlineStr) {
                            inlineStrBuf.append(parser.nextText())
                        }
                    }
                    XmlPullParser.END_TAG -> when (parser.name) {
                        "is" -> inInlineStr = false
                        "c" -> {
                            if (inCell && currentRowIdx >= 0 && currentColIdx >= 0) {
                                if (currentRowIdx >= MAX_EXCEL_ROWS) {
                                    truncatedRows = true
                                } else if (currentColIdx >= MAX_EXCEL_COLS) {
                                    truncatedCols = true
                                } else {
                                    val cell = resolveXlsxCell(
                                        cellType = cellType,
                                        rawValue = cellRawValue.toString(),
                                        inlineValue = inlineStrBuf.toString(),
                                        styleIdx = cellStyleIdx,
                                        formula = cellFormula,
                                        sharedStrings = sharedStrings,
                                        parsedStyles = parsedStyles
                                    )
                                    if (cell.value.isNotEmpty() || cell.formula != null || cell.bgColorRgb != null) {
                                        rowMap.getOrPut(currentRowIdx) { HashMap() }[currentColIdx] = cell
                                        if (currentRowIdx > maxRow) maxRow = currentRowIdx
                                        if (currentColIdx > maxCol) maxCol = currentColIdx
                                    }
                                }
                            }
                            inCell = false
                        }
                    }
                }
                ev = parser.next()
            }
        }

        if (maxRow < 0 || maxCol < 0) {
            return SheetData(name = sheetName, rows = emptyList(), columnCount = 0)
        }
        val totalRows = (maxRow + 1).coerceAtMost(MAX_EXCEL_ROWS)
        val totalCols = (maxCol + 1).coerceAtMost(MAX_EXCEL_COLS)
        val rows = List(totalRows) { r ->
            val cols = rowMap[r]
            List(totalCols) { c ->
                cols?.get(c) ?: ExcelCell("")
            }
        }
        return SheetData(
            name = sheetName,
            rows = rows,
            columnCount = totalCols,
            truncatedRows = truncatedRows,
            truncatedCols = truncatedCols
        )
    }

    private fun resolveXlsxCell(
        cellType: String,
        rawValue: String,
        inlineValue: String,
        styleIdx: Int,
        formula: String?,
        sharedStrings: List<String>,
        parsedStyles: ParsedExcelStyles
    ): ExcelCell {
        val style = parsedStyles.cellStyles[styleIdx]
        val base = when (cellType) {
            "s" -> {
                val idx = rawValue.trim().toIntOrNull()
                val text = if (idx != null) sharedStrings.getOrElse(idx) { "" } else ""
                ExcelCell(value = text, isNumeric = false, formula = formula)
            }
            "inlineStr" -> ExcelCell(value = inlineValue, isNumeric = false, formula = formula)
            "str" -> ExcelCell(value = rawValue, isNumeric = false, formula = formula)
            "b" -> ExcelCell(
                value = if (rawValue.trim() == "1" || rawValue.equals("true", true)) "TRUE" else "FALSE",
                isNumeric = false,
                formula = formula
            )
            "e" -> ExcelCell(value = rawValue.ifBlank { "#ERR" }, isNumeric = false, formula = formula)
            else -> {
                val num = rawValue.trim().toDoubleOrNull()
                if (num != null) {
                    if (styleIdx in parsedStyles.dateStyleIndices && num in 1.0..2958465.0) {
                        ExcelCell(value = formatExcelSerialDate(num), isNumeric = false, formula = formula)
                    } else {
                        ExcelCell(value = formatExcelNumber(num), isNumeric = true, formula = formula)
                    }
                } else {
                    ExcelCell(value = rawValue, isNumeric = false, formula = formula)
                }
            }
        }
        return if (style == null) base else base.copy(
            bold = style.bold,
            italic = style.italic,
            bgColorRgb = style.bgColorRgb,
            textColorRgb = style.textColorRgb,
            align = style.align,
            numberFormat = style.numberFormat
        )
    }

    private fun parseCellRef(ref: String): Pair<Int, Int> {
        var col = 0
        var row = 0
        var hasCol = false
        var hasRow = false
        for (ch in ref) {
            when {
                ch in 'A'..'Z' -> {
                    col = col * 26 + (ch - 'A' + 1)
                    hasCol = true
                }
                ch in 'a'..'z' -> {
                    col = col * 26 + (ch - 'a' + 1)
                    hasCol = true
                }
                ch in '0'..'9' -> {
                    row = row * 10 + (ch - '0')
                    hasRow = true
                }
            }
        }
        val rIdx = if (hasRow && row > 0) row - 1 else -1
        val cIdx = if (hasCol && col > 0) col - 1 else -1
        return rIdx to cIdx
    }

    private fun formatExcelNumber(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return ""
        return if (floor(value) == value && value in -1e15..1e15) {
            value.toLong().toString()
        } else {
            String.format(Locale.US, "%.6f", value).trimEnd('0').trimEnd('.')
        }
    }

    private fun formatExcelSerialDate(serial: Double): String {
        val days = floor(serial).toInt()
        // Excel epoch: 1899-12-30 (accounting for Lotus 1-2-3 1900 leap year bug)
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(1899, Calendar.DECEMBER, 30, 0, 0, 0)
            add(Calendar.DAY_OF_YEAR, days)
        }
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(cal.time)
    }

    // ==================== XML & TEXT HELPERS ====================

    private fun getAttrAnyNs(parser: XmlPullParser, localName: String): String? {
        for (i in 0 until parser.attributeCount) {
            if (parser.getAttributeName(i) == localName) {
                return parser.getAttributeValue(i)
            }
        }
        return null
    }

    private fun getRelIdAttr(parser: XmlPullParser): String? {
        var fallback: String? = null
        for (i in 0 until parser.attributeCount) {
            if (parser.getAttributeName(i) == "id") {
                val ns = parser.getAttributeNamespace(i).orEmpty()
                val value = parser.getAttributeValue(i)
                if (ns.contains("relationships", ignoreCase = true) || value.startsWith("rId")) {
                    return value
                }
                if (fallback == null) fallback = value
            }
        }
        return fallback
    }

    private fun isXmlOff(valStr: String?): Boolean {
        return valStr == "0" || valStr.equals("false", ignoreCase = true)
    }

    private fun mapHeadingStyle(styleVal: String): Int {
        val low = styleVal.lowercase(Locale.US)
        return when {
            low == "title" || low == "heading1" || low == "heading 1" || low == "h1" -> 1
            low == "subtitle" -> -1
            low == "heading2" || low == "heading 2" || low == "h2" -> 2
            low == "heading3" || low == "heading 3" || low == "h3" -> 3
            low.startsWith("heading") -> 4
            else -> 0
        }
    }

    private fun parseHexRgb(raw: String?): Int? {
        if (raw.isNullOrBlank() || raw.equals("auto", ignoreCase = true)) return null
        val hex = raw.trim().removePrefix("#")
        if (hex.length != 6) return null
        val rgb = hex.toIntOrNull(16) ?: return null
        // Skip near-black so dark mode stays legible automatically
        val r = (rgb shr 16) and 0xFF
        val g = (rgb shr 8) and 0xFF
        val b = rgb and 0xFF
        if (r < 35 && g < 35 && b < 35) return null
        return rgb
    }

    private fun parseHexRgbAllowDark(raw: String?): Int? {
        if (raw.isNullOrBlank() || raw.equals("auto", ignoreCase = true)) return null
        val hex = raw.trim().removePrefix("#")
        if (hex.length != 6) return null
        return hex.toIntOrNull(16)
    }

    private fun mergeAdjacentRuns(runs: List<StyledTextRun>): List<StyledTextRun> {
        if (runs.size <= 1) return runs
        val merged = mutableListOf<StyledTextRun>()
        for (run in runs) {
            val prev = merged.lastOrNull()
            if (prev != null &&
                prev.bold == run.bold &&
                prev.italic == run.italic &&
                prev.underline == run.underline &&
                prev.strikethrough == run.strikethrough &&
                prev.fontSizeSp == run.fontSizeSp &&
                prev.colorRgb == run.colorRgb
            ) {
                merged[merged.lastIndex] = prev.copy(text = prev.text + run.text)
            } else {
                merged.add(run)
            }
        }
        return merged
    }

    private fun stripBasicRtf(rtf: String): String {
        val out = StringBuilder()
        var i = 0
        var groupDepth = 0
        var skipGroupDepth = -1
        while (i < rtf.length) {
            val c = rtf[i]
            when (c) {
                '{' -> {
                    groupDepth++
                    i++
                }
                '}' -> {
                    if (groupDepth == skipGroupDepth) skipGroupDepth = -1
                    groupDepth = (groupDepth - 1).coerceAtLeast(0)
                    i++
                }
                '\\' -> {
                    if (i + 1 >= rtf.length) break
                    val next = rtf[i + 1]
                    when {
                        next == '\\' || next == '{' || next == '}' -> {
                            if (skipGroupDepth == -1) out.append(next)
                            i += 2
                        }
                        next == '\'' && i + 3 < rtf.length -> {
                            val code = rtf.substring(i + 2, i + 4).toIntOrNull(16)
                            if (code != null && skipGroupDepth == -1) out.append(code.toChar())
                            i += 4
                        }
                        next == '*' -> {
                            if (skipGroupDepth == -1) skipGroupDepth = groupDepth
                            i += 2
                        }
                        else -> {
                            var j = i + 1
                            while (j < rtf.length && rtf[j].isLetter()) j++
                            val word = rtf.substring(i + 1, j)
                            if (j < rtf.length && (rtf[j] == '-' || rtf[j].isDigit())) {
                                j++
                                while (j < rtf.length && rtf[j].isDigit()) j++
                            }
                            if (j < rtf.length && rtf[j] == ' ') j++
                            if (word in setOf("fonttbl", "colortbl", "stylesheet", "info", "pict", "header", "footer")) {
                                if (skipGroupDepth == -1) skipGroupDepth = groupDepth
                            } else if (skipGroupDepth == -1) {
                                when (word) {
                                    "par", "line" -> out.append('\n')
                                    "tab" -> out.append("    ")
                                }
                            }
                            i = j
                        }
                    }
                }
                '\r', '\n' -> i++
                else -> {
                    if (skipGroupDepth == -1) out.append(c)
                    i++
                }
            }
        }
        return out.toString()
    }
}
