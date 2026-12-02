package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.DocumentsContract
import com.example.model.ExcelCell
import com.example.model.NodeRef
import com.example.model.OfficeDocKind
import com.example.model.OfficeMetadata
import com.example.model.ParsedOfficeDocument
import com.example.model.SheetData
import com.example.model.SlideContent
import com.example.model.StyledTextRun
import com.example.model.TextAlignMode
import com.example.model.WordBlock
import com.example.util.Formatters
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class SavedOfficeResult(
    val title: String,
    val nodeRef: NodeRef,
    val mimeType: String,
    val createdNewCopy: Boolean
)

/**
 * Pure-Kotlin OOXML (.docx, .xlsx, .pptx) writer + lightweight spreadsheet formula evaluator.
 * Produces ECMA-376 compatible packages that round-trip cleanly through [OfficeDocumentParser].
 */
object OfficeDocumentWriter {

    fun writeDocument(document: ParsedOfficeDocument, output: OutputStream) {
        when (document) {
            is ParsedOfficeDocument.WordDocument -> writeWordDocx(document, output)
            is ParsedOfficeDocument.SpreadsheetDocument -> writeSpreadsheetXlsx(document, output)
            is ParsedOfficeDocument.PresentationDocument -> writePresentationPptx(document, output)
        }
    }

    fun saveOfficeDocument(
        context: Context,
        engine: FileSystemEngine,
        originalRef: NodeRef,
        originalTitle: String,
        document: ParsedOfficeDocument,
        saveAsCopy: Boolean = false
    ): Result<SavedOfficeResult> = runCatching {
        val targetExt = when (document.kind) {
            OfficeDocKind.WORD -> "docx"
            OfficeDocKind.POWERPOINT -> "pptx"
            OfficeDocKind.EXCEL -> "xlsx"
        }
        val targetMime = Formatters.guessMimeType("doc.$targetExt")
        val origExt = originalTitle.substringAfterLast('.', "").lowercase(Locale.US)
        val mustConvertToModern = saveAsCopy || document.isLegacyBinary || origExt != targetExt

        val nowIso = isoTimestampNow()
        val updatedMeta = document.metadata.copy(modified = nowIso.take(10))
        val docToWrite: ParsedOfficeDocument = when (document) {
            is ParsedOfficeDocument.WordDocument -> document.copy(metadata = updatedMeta, isLegacyBinary = false)
            is ParsedOfficeDocument.PresentationDocument -> document.copy(metadata = updatedMeta, isLegacyBinary = false)
            is ParsedOfficeDocument.SpreadsheetDocument -> document.copy(
                metadata = updatedMeta,
                sheets = document.sheets.map { evaluateSheetFormulas(it) },
                isLegacyBinary = false
            )
        }

        // Render OOXML bytes into staging temp file first so cancellation or failure never corrupts original.
        val stageFile = File(context.cacheDir, "office_save_${System.currentTimeMillis()}.$targetExt")
        try {
            FileOutputStream(stageFile).use { fos ->
                writeDocument(docToWrite, fos)
            }
            require(stageFile.length() > 0L) { "Generated empty document" }

            when (originalRef) {
                is NodeRef.LocalFile -> {
                    val origFile = File(originalRef.path)
                    val parent = origFile.parentFile ?: engine.appFilesDir
                    if (!parent.exists()) parent.mkdirs()

                    val targetFile: File = if (!mustConvertToModern) {
                        origFile
                    } else {
                        val base = origFile.name.substringBeforeLast('.').ifBlank { "document" }
                        val candidateName = if (saveAsCopy) "${base}_edited.$targetExt" else "$base.$targetExt"
                        uniqueLocalFile(parent, candidateName)
                    }

                    // Atomic-ish overwrite: copy temp into target (rename only if same filesystem succeeds, else stream)
                    FileInputStream(stageFile).use { inp ->
                        FileOutputStream(targetFile, false).use { out ->
                            inp.copyTo(out)
                        }
                    }
                    SavedOfficeResult(
                        title = targetFile.name,
                        nodeRef = NodeRef.LocalFile(targetFile.absolutePath),
                        mimeType = targetMime,
                        createdNewCopy = mustConvertToModern
                    )
                }

                is NodeRef.SafDoc -> {
                    if (!mustConvertToModern) {
                        val out = engine.openOutputStream(originalRef)
                            ?: throw IllegalStateException("Cannot open document for writing")
                        FileInputStream(stageFile).use { inp ->
                            out.use { inp.copyTo(it) }
                        }
                        SavedOfficeResult(
                            title = originalTitle,
                            nodeRef = originalRef,
                            mimeType = targetMime,
                            createdNewCopy = false
                        )
                    } else {
                        val base = originalTitle.substringBeforeLast('.').ifBlank { "document" }
                        val targetName = if (saveAsCopy) "${base}_edited.$targetExt" else "$base.$targetExt"
                        val rootDocId = runCatching {
                            engine.safHelper.getRootDocumentId(Uri.parse(originalRef.treeUri))
                        }.getOrNull()
                        val parentDocId = originalRef.documentId.substringBeforeLast('/', rootDocId ?: "")
                        val created = if (parentDocId.isNotBlank()) {
                            engine.safHelper.createFile(originalRef.treeUri, parentDocId, targetName, targetMime)
                                ?: rootDocId?.let { engine.safHelper.createFile(originalRef.treeUri, it, targetName, targetMime) }
                        } else null

                        if (created != null) {
                            val newRef = NodeRef.SafDoc(
                                treeUri = created.treeUri,
                                documentId = created.documentId,
                                displayName = created.name,
                                isDirectory = false,
                                mimeType = targetMime
                            )
                            val out = engine.openOutputStream(newRef)
                                ?: throw IllegalStateException("Cannot write converted document")
                            FileInputStream(stageFile).use { inp ->
                                out.use { inp.copyTo(it) }
                            }
                            SavedOfficeResult(
                                title = created.name,
                                nodeRef = newRef,
                                mimeType = targetMime,
                                createdNewCopy = true
                            )
                        } else {
                            // Fallback to local app storage if SAF parent doesn't permit new file creation
                            val fallbackDir = engine.getPrimarySharedStorageDir().takeIf { it.canWrite() } ?: engine.appFilesDir
                            val targetFile = uniqueLocalFile(fallbackDir, targetName)
                            FileInputStream(stageFile).use { inp ->
                                FileOutputStream(targetFile, false).use { out -> inp.copyTo(out) }
                            }
                            SavedOfficeResult(
                                title = targetFile.name,
                                nodeRef = NodeRef.LocalFile(targetFile.absolutePath),
                                mimeType = targetMime,
                                createdNewCopy = true
                            )
                        }
                    }
                }

                else -> throw IllegalStateException("This file location is read-only. Use Save Copy or copy it to local storage first.")
            }
        } finally {
            runCatching { stageFile.delete() }
        }
    }

    private fun uniqueLocalFile(dir: File, desiredName: String): File {
        var candidate = File(dir, desiredName)
        if (!candidate.exists()) return candidate
        val base = desiredName.substringBeforeLast('.', desiredName)
        val ext = desiredName.substringAfterLast('.', "")
        var idx = 1
        while (candidate.exists()) {
            val next = if (ext.isNotEmpty()) "$base ($idx).$ext" else "$base ($idx)"
            candidate = File(dir, next)
            idx++
        }
        return candidate
    }

    // ==================== WORD (.docx) WRITER ====================

    fun writeWordDocx(doc: ParsedOfficeDocument.WordDocument, output: OutputStream) {
        val imageItems = mutableListOf<Pair<String, ByteArray>>() // rId -> png bytes
        var nextImgNum = 1

        val bodyXml = StringBuilder()
        doc.blocks.forEach { block ->
            when (block) {
                is WordBlock.Paragraph -> appendDocxParagraphXml(bodyXml, block)
                is WordBlock.Table -> appendDocxTableXml(bodyXml, block.rows)
                is WordBlock.EmbeddedImage -> {
                    val pngBytes = encodeBitmapPng(block.bitmap)
                    if (pngBytes.isNotEmpty()) {
                        val rId = "rIdImg$nextImgNum"
                        nextImgNum++
                        imageItems.add(rId to pngBytes)
                        val wEmu = (block.bitmap.width.coerceIn(100, 600) * 9525L)
                        val hEmu = (block.bitmap.height.coerceIn(80, 500) * 9525L)
                        bodyXml.append("<w:p><w:r><w:drawing><wp:inline>")
                        bodyXml.append("<wp:extent cx=\"$wEmu\" cy=\"$hEmu\"/>")
                        bodyXml.append("<wp:docPr id=\"$nextImgNum\" name=\"Picture $nextImgNum\"/>")
                        bodyXml.append("<a:graphic xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\">")
                        bodyXml.append("<a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">")
                        bodyXml.append("<pic:pic xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">")
                        bodyXml.append("<pic:nvPicPr><pic:cNvPr id=\"$nextImgNum\" name=\"img$nextImgNum.png\"/><pic:cNvPicPr/></pic:nvPicPr>")
                        bodyXml.append("<pic:blipFill><a:blip r:embed=\"$rId\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>")
                        bodyXml.append("<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"$wEmu\" cy=\"$hEmu\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr>")
                        bodyXml.append("</pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>")
                    }
                }
                WordBlock.PageBreak -> {
                    bodyXml.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
                }
            }
        }
        if (doc.blocks.isEmpty()) {
            bodyXml.append("<w:p><w:r><w:t></w:t></w:r></w:p>")
        }

        val documentXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
                        xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                        xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing">
              <w:body>
                $bodyXml
                <w:sectPr>
                  <w:pgSz w:w="12240" w:h="15840"/>
                  <w:pgMar w:top="1440" w:right="1440" w:bottom="1440" w:left="1440"/>
                </w:sectPr>
              </w:body>
            </w:document>
        """.trimIndent()

        val docRelsXml = buildString {
            appendLine("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            appendLine("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
            appendLine("""  <Relationship Id="rIdStyles" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
            appendLine("""  <Relationship Id="rIdNum" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/numbering" Target="numbering.xml"/>""")
            imageItems.forEachIndexed { idx, (rId, _) ->
                appendLine("""  <Relationship Id="$rId" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/image${idx + 1}.png"/>""")
            }
            appendLine("</Relationships>")
        }

        val contentTypesXml = buildString {
            appendLine("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            appendLine("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
            appendLine("""  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
            appendLine("""  <Default Extension="xml" ContentType="application/xml"/>""")
            if (imageItems.isNotEmpty()) {
                appendLine("""  <Default Extension="png" ContentType="image/png"/>""")
            }
            appendLine("""  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>""")
            appendLine("""  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>""")
            appendLine("""  <Override PartName="/word/numbering.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.numbering+xml"/>""")
            appendLine("""  <Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>""")
            appendLine("</Types>")
        }

        val rootRelsXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
              <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>
            </Relationships>
        """.trimIndent()

        ZipOutputStream(output).use { zos ->
            putZipText(zos, "[Content_Types].xml", contentTypesXml)
            putZipText(zos, "_rels/.rels", rootRelsXml)
            putZipText(zos, "docProps/core.xml", buildCorePropsXml(doc.title, doc.metadata))
            putZipText(zos, "word/document.xml", documentXml)
            putZipText(zos, "word/styles.xml", WORD_STYLES_XML)
            putZipText(zos, "word/numbering.xml", WORD_NUMBERING_XML)
            putZipText(zos, "word/_rels/document.xml.rels", docRelsXml)
            imageItems.forEachIndexed { idx, (_, bytes) ->
                putZipBytes(zos, "word/media/image${idx + 1}.png", bytes)
            }
        }
    }

    private fun appendDocxParagraphXml(out: StringBuilder, para: WordBlock.Paragraph) {
        out.append("<w:p>")
        val hasPPr = para.headingLevel != 0 || para.listLevel >= 0 || para.align != TextAlignMode.START
        if (hasPPr) {
            out.append("<w:pPr>")
            when (para.headingLevel) {
                1 -> out.append("""<w:pStyle w:val="Heading1"/>""")
                2 -> out.append("""<w:pStyle w:val="Heading2"/>""")
                3 -> out.append("""<w:pStyle w:val="Heading3"/>""")
                4 -> out.append("""<w:pStyle w:val="Heading4"/>""")
                -1 -> out.append("""<w:pStyle w:val="Subtitle"/>""")
            }
            if (para.listLevel >= 0) {
                val numId = if (para.isNumberedList) 2 else 1
                out.append("""<w:numPr><w:ilvl w:val="${para.listLevel.coerceIn(0, 4)}"/><w:numId w:val="$numId"/></w:numPr>""")
            }
            when (para.align) {
                TextAlignMode.CENTER -> out.append("""<w:jc w:val="center"/>""")
                TextAlignMode.END -> out.append("""<w:jc w:val="right"/>""")
                TextAlignMode.START -> Unit
            }
            out.append("</w:pPr>")
        }
        val runs = if (para.runs.isEmpty()) listOf(StyledTextRun("")) else para.runs
        runs.forEach { run ->
            out.append("<w:r>")
            val hasRPr = run.bold || run.italic || run.underline || run.strikethrough ||
                run.fontSizeSp != null || run.colorRgb != null
            if (hasRPr) {
                out.append("<w:rPr>")
                if (run.bold) out.append("<w:b/>")
                if (run.italic) out.append("<w:i/>")
                if (run.underline) out.append("""<w:u w:val="single"/>""")
                if (run.strikethrough) out.append("<w:strike/>")
                run.colorRgb?.let { rgb ->
                    out.append("""<w:color w:val="${"%06X".format(rgb and 0xFFFFFF)}"/>""")
                }
                run.fontSizeSp?.let { sp ->
                    val halfPts = (sp * 2f).toInt().coerceIn(10, 144)
                    out.append("""<w:sz w:val="$halfPts"/>""")
                }
                out.append("</w:rPr>")
            }
            val lines = run.text.split('\n')
            lines.forEachIndexed { idx, line ->
                if (idx > 0) out.append("<w:br/>")
                out.append("""<w:t xml:space="preserve">${escapeXml(line)}</w:t>""")
            }
            out.append("</w:r>")
        }
        out.append("</w:p>")
    }

    private fun appendDocxTableXml(out: StringBuilder, rows: List<List<String>>) {
        if (rows.isEmpty()) return
        out.append("<w:tbl><w:tblPr><w:tblBorders>")
        listOf("top", "left", "bottom", "right", "insideH", "insideV").forEach { edge ->
            out.append("""<w:$edge w:val="single" w:sz="4" w:space="0" w:color="CCCCCC"/>""")
        }
        out.append("</w:tblBorders></w:tblPr>")
        rows.forEach { row ->
            out.append("<w:tr>")
            row.forEach { cell ->
                out.append("<w:tc><w:p>")
                val parts = cell.split('\n')
                parts.forEachIndexed { idx, part ->
                    if (idx > 0) out.append("<w:r><w:br/></w:r>")
                    out.append("""<w:r><w:t xml:space="preserve">${escapeXml(part)}</w:t></w:r>""")
                }
                out.append("</w:p></w:tc>")
            }
            out.append("</w:tr>")
        }
        out.append("</w:tbl>")
    }

    // ==================== EXCEL (.xlsx) WRITER + FORMULA ENGINE ====================

    fun evaluateSheetFormulas(sheet: SheetData): SheetData {
        val maxCols = sheet.columnCount.coerceAtLeast(sheet.rows.maxOfOrNull { it.size } ?: 0)
        if (sheet.rows.isEmpty() || maxCols == 0) return sheet

        val mutableRows = sheet.rows.map { row ->
            MutableList(maxCols) { c -> row.getOrElse(c) { ExcelCell("") } }
        }
        // Two passes handle one level of cross-cell formula dependency simply & safely.
        repeat(2) {
            val snapshot = SheetData(
                name = sheet.name,
                rows = mutableRows.map { it.toList() },
                columnCount = maxCols
            )
            for (r in mutableRows.indices) {
                for (c in 0 until maxCols) {
                    val cell = mutableRows[r][c]
                    val f = cell.formula
                    if (!f.isNullOrBlank()) {
                        val (resVal, isNum) = evaluateExcelFormula(f, snapshot)
                        mutableRows[r][c] = cell.copy(value = resVal, isNumeric = isNum, formula = f)
                    }
                }
            }
        }
        return sheet.copy(
            rows = mutableRows.map { it.toList() },
            columnCount = maxCols
        )
    }

    fun evaluateExcelFormula(rawFormula: String, sheet: SheetData): Pair<String, Boolean> {
        val expr = rawFormula.trim().removePrefix("=").trim()
        if (expr.isEmpty()) return "" to false

        val funcRegex = Regex("^([A-Za-z]+)\\((.*)\\)$")
        val m = funcRegex.matchEntire(expr)
        if (m != null) {
            val fn = m.groupValues[1].uppercase(Locale.US)
            val args = splitFormulaArgsRespectingQuotes(m.groupValues[2])
            when (fn) {
                "TODAY" -> {
                    val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                    return today to false
                }
                "NOW" -> {
                    val now = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
                    return now to false
                }
                "IF" -> {
                    if (args.size >= 2) {
                        val condMet = evaluateCondition(args[0], sheet)
                        val chosen = if (condMet) args[1] else args.getOrElse(2) { "FALSE" }
                        return resolveSingleExpression(chosen, sheet)
                    }
                }
                "COUNTIF" -> {
                    if (args.size >= 2) {
                        val rangeVals = resolveFormulaArgValues(args[0], sheet)
                        val crit = args[1].trim().removeSurrounding("\"")
                        val count = rangeVals.count { matchesCriterion(it, crit) }
                        return count.toString() to true
                    }
                }
                "SUMIF" -> {
                    if (args.size >= 2) {
                        val rangeVals = resolveFormulaArgValues(args[0], sheet)
                        val crit = args[1].trim().removeSurrounding("\"")
                        val sumVals = if (args.size >= 3) resolveFormulaArgValues(args[2], sheet) else rangeVals
                        var sum = 0.0
                        rangeVals.forEachIndexed { i, v ->
                            if (matchesCriterion(v, crit)) {
                                sum += sumVals.getOrNull(i)?.toDoubleOrNull() ?: 0.0
                            }
                        }
                        return formatCalcNumber(sum) to true
                    }
                }
                "ROUND" -> {
                    val num = args.getOrNull(0)?.let { resolveSingleExpression(it, sheet).first.toDoubleOrNull() } ?: 0.0
                    val digits = args.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 8) ?: 0
                    val factor = Math.pow(10.0, digits.toDouble())
                    return formatCalcNumber(kotlin.math.round(num * factor) / factor) to true
                }
                "ABS" -> {
                    val num = args.getOrNull(0)?.let { resolveSingleExpression(it, sheet).first.toDoubleOrNull() } ?: 0.0
                    return formatCalcNumber(kotlin.math.abs(num)) to true
                }
                "SQRT" -> {
                    val num = args.getOrNull(0)?.let { resolveSingleExpression(it, sheet).first.toDoubleOrNull() } ?: 0.0
                    return formatCalcNumber(if (num >= 0.0) kotlin.math.sqrt(num) else 0.0) to true
                }
                "POWER" -> {
                    val base = args.getOrNull(0)?.let { resolveSingleExpression(it, sheet).first.toDoubleOrNull() } ?: 0.0
                    val exp = args.getOrNull(1)?.let { resolveSingleExpression(it, sheet).first.toDoubleOrNull() } ?: 1.0
                    return formatCalcNumber(Math.pow(base, exp)) to true
                }
                "UPPER" -> {
                    val txt = args.getOrNull(0)?.let { resolveSingleExpression(it, sheet).first }.orEmpty()
                    return txt.uppercase(Locale.US) to false
                }
                "LOWER" -> {
                    val txt = args.getOrNull(0)?.let { resolveSingleExpression(it, sheet).first }.orEmpty()
                    return txt.lowercase(Locale.US) to false
                }
                "TRIM" -> {
                    val txt = args.getOrNull(0)?.let { resolveSingleExpression(it, sheet).first }.orEmpty()
                    return txt.trim().replace(Regex("\\s+"), " ") to false
                }
                "LEN" -> {
                    val txt = args.getOrNull(0)?.let { resolveSingleExpression(it, sheet).first }.orEmpty()
                    return txt.length.toString() to true
                }
                "LEFT" -> {
                    val txt = args.getOrNull(0)?.let { resolveSingleExpression(it, sheet).first }.orEmpty()
                    val n = args.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(0) ?: 1
                    return txt.take(n) to false
                }
                "RIGHT" -> {
                    val txt = args.getOrNull(0)?.let { resolveSingleExpression(it, sheet).first }.orEmpty()
                    val n = args.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(0) ?: 1
                    return txt.takeLast(n) to false
                }
            }
            val values = args.flatMap { resolveFormulaArgValues(it, sheet) }
            val numbers = values.mapNotNull { it.toDoubleOrNull() }
            return when (fn) {
                "SUM" -> formatCalcNumber(numbers.sum()) to true
                "AVERAGE", "AVG" -> {
                    val avg = if (numbers.isEmpty()) 0.0 else numbers.sum() / numbers.size
                    formatCalcNumber(avg) to true
                }
                "MEDIAN" -> {
                    if (numbers.isEmpty()) "0" to true else {
                        val s = numbers.sorted()
                        val med = if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2.0
                        formatCalcNumber(med) to true
                    }
                }
                "PRODUCT" -> {
                    val prod = if (numbers.isEmpty()) 0.0 else numbers.fold(1.0) { acc, v -> acc * v }
                    formatCalcNumber(prod) to true
                }
                "MIN" -> formatCalcNumber(numbers.minOrNull() ?: 0.0) to true
                "MAX" -> formatCalcNumber(numbers.maxOrNull() ?: 0.0) to true
                "COUNT" -> numbers.size.toString() to true
                "COUNTA" -> values.count { it.isNotBlank() }.toString() to true
                "CONCAT", "CONCATENATE" -> values.joinToString("") to false
                else -> expr to false
            }
        }

        // Arithmetic expression with cell references e.g. A1+B1*2
        val substituted = Regex("\\$?([A-Za-z]{1,3})\\$?(\\d+)").replace(expr) { match ->
            val col = lettersToColIndex(match.groupValues[1])
            val row = match.groupValues[2].toIntOrNull()?.minus(1) ?: -1
            val v = sheet.rows.getOrNull(row)?.getOrNull(col)?.value?.trim().orEmpty()
            (v.toDoubleOrNull() ?: 0.0).toString()
        }
        val eval = evalSimpleArithmetic(substituted)
        return if (eval != null) formatCalcNumber(eval) to true else expr to false
    }

    private fun splitFormulaArgsRespectingQuotes(raw: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var parenDepth = 0
        for (ch in raw) {
            when {
                ch == '"' -> { inQuotes = !inQuotes; cur.append(ch) }
                !inQuotes && ch == '(' -> { parenDepth++; cur.append(ch) }
                !inQuotes && ch == ')' -> { parenDepth = (parenDepth - 1).coerceAtLeast(0); cur.append(ch) }
                !inQuotes && parenDepth == 0 && (ch == ',' || ch == ';') -> {
                    out.add(cur.toString().trim())
                    cur.setLength(0)
                }
                else -> cur.append(ch)
            }
        }
        if (cur.isNotEmpty()) out.add(cur.toString().trim())
        return out.filter { it.isNotEmpty() }
    }

    private fun resolveSingleExpression(expr: String, sheet: SheetData): Pair<String, Boolean> {
        val trimmed = expr.trim()
        if (trimmed.startsWith("\"") && trimmed.endsWith("\"") && trimmed.length >= 2) {
            return trimmed.substring(1, trimmed.length - 1) to false
        }
        trimmed.toDoubleOrNull()?.let { return formatCalcNumber(it) to true }
        val coord = parseCellCoordinate(trimmed)
        if (coord != null) {
            val cell = sheet.rows.getOrNull(coord.first)?.getOrNull(coord.second)
            val v = cell?.value.orEmpty()
            return v to (v.toDoubleOrNull() != null)
        }
        return evaluateExcelFormula(trimmed, sheet)
    }

    private fun evaluateCondition(condExpr: String, sheet: SheetData): Boolean {
        val ops = listOf(">=", "<=", "<>", "!=", "=", ">", "<")
        for (op in ops) {
            val idx = condExpr.indexOf(op)
            if (idx > 0) {
                val lhs = resolveSingleExpression(condExpr.substring(0, idx), sheet).first
                val rhs = resolveSingleExpression(condExpr.substring(idx + op.length), sheet).first
                val ln = lhs.toDoubleOrNull()
                val rn = rhs.toDoubleOrNull()
                return if (ln != null && rn != null) {
                    when (op) {
                        ">=" -> ln >= rn
                        "<=" -> ln <= rn
                        "<>", "!=" -> kotlin.math.abs(ln - rn) > 1e-9
                        "=" -> kotlin.math.abs(ln - rn) <= 1e-9
                        ">" -> ln > rn
                        "<" -> ln < rn
                        else -> false
                    }
                } else {
                    when (op) {
                        "=" -> lhs.equals(rhs, ignoreCase = true)
                        "<>", "!=" -> !lhs.equals(rhs, ignoreCase = true)
                        ">" -> lhs > rhs
                        "<" -> lhs < rhs
                        ">=" -> lhs >= rhs
                        "<=" -> lhs <= rhs
                        else -> false
                    }
                }
            }
        }
        val single = resolveSingleExpression(condExpr, sheet).first
        return single.equals("TRUE", ignoreCase = true) || (single.toDoubleOrNull()?.let { it != 0.0 } == true)
    }

    private fun matchesCriterion(cellVal: String, criterion: String): Boolean {
        val trimmed = criterion.trim()
        val ops = listOf(">=", "<=", "<>", ">", "<", "=")
        for (op in ops) {
            if (trimmed.startsWith(op)) {
                val rhs = trimmed.removePrefix(op).trim()
                val ln = cellVal.trim().toDoubleOrNull()
                val rn = rhs.toDoubleOrNull()
                return if (ln != null && rn != null) {
                    when (op) {
                        ">=" -> ln >= rn
                        "<=" -> ln <= rn
                        "<>" -> kotlin.math.abs(ln - rn) > 1e-9
                        "=" -> kotlin.math.abs(ln - rn) <= 1e-9
                        ">" -> ln > rn
                        "<" -> ln < rn
                        else -> false
                    }
                } else {
                    if (op == "<>") !cellVal.equals(rhs, ignoreCase = true) else cellVal.equals(rhs, ignoreCase = true)
                }
            }
        }
        return cellVal.trim().equals(trimmed, ignoreCase = true)
    }

    private fun splitFormulaArgs(raw: String): List<String> {
        return raw.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun resolveFormulaArgValues(arg: String, sheet: SheetData): List<String> {
        val rangeParts = arg.split(':')
        if (rangeParts.size == 2) {
            val p1 = parseCellCoordinate(rangeParts[0])
            val p2 = parseCellCoordinate(rangeParts[1])
            if (p1 != null && p2 != null) {
                val rStart = minOf(p1.first, p2.first).coerceAtLeast(0)
                val rEnd = maxOf(p1.first, p2.first).coerceAtMost(sheet.rows.lastIndex)
                val cStart = minOf(p1.second, p2.second).coerceAtLeast(0)
                val cEnd = maxOf(p1.second, p2.second).coerceAtMost((sheet.columnCount - 1).coerceAtLeast(0))
                val out = mutableListOf<String>()
                for (r in rStart..rEnd) {
                    val row = sheet.rows.getOrNull(r) ?: continue
                    for (c in cStart..cEnd) {
                        val v = row.getOrNull(c)?.value.orEmpty()
                        if (v.isNotEmpty()) out.add(v)
                    }
                }
                return out
            }
        }
        val single = parseCellCoordinate(arg)
        if (single != null) {
            val v = sheet.rows.getOrNull(single.first)?.getOrNull(single.second)?.value.orEmpty()
            return if (v.isNotEmpty()) listOf(v) else emptyList()
        }
        return listOf(arg.trim().removeSurrounding("\""))
    }

    private fun parseCellCoordinate(ref: String): Pair<Int, Int>? {
        val m = Regex("^\\$?([A-Za-z]{1,3})\\$?(\\d+)$").matchEntire(ref.trim()) ?: return null
        val col = lettersToColIndex(m.groupValues[1])
        val row = (m.groupValues[2].toIntOrNull() ?: return null) - 1
        return if (row >= 0 && col >= 0) row to col else null
    }

    private fun lettersToColIndex(letters: String): Int {
        var acc = 0
        for (ch in letters.uppercase(Locale.US)) {
            if (ch !in 'A'..'Z') return -1
            acc = acc * 26 + (ch.code - 'A'.code + 1)
        }
        return acc - 1
    }

    private fun evalSimpleArithmetic(expr: String): Double? {
        val clean = expr.replace(" ", "")
        if (clean.isEmpty()) return null
        return runCatching {
            var pos = 0
            fun peek(): Char? = clean.getOrNull(pos)
            fun parseNumber(): Double {
                val start = pos
                if (peek() == '+' || peek() == '-') pos++
                while (peek()?.let { it.isDigit() || it == '.' } == true) pos++
                if (pos == start) throw IllegalArgumentException("NaN")
                return clean.substring(start, pos).toDouble()
            }
            lateinit var parseExpr: () -> Double
            fun parseFactor(): Double {
                return if (peek() == '(') {
                    pos++
                    val v = parseExpr()
                    if (peek() == ')') pos++
                    v
                } else {
                    parseNumber()
                }
            }
            fun parseTerm(): Double {
                var v = parseFactor()
                while (true) {
                    when (peek()) {
                        '*' -> { pos++; v *= parseFactor() }
                        '/' -> {
                            pos++
                            val d = parseFactor()
                            v = if (d == 0.0) 0.0 else v / d
                        }
                        else -> return v
                    }
                }
            }
            parseExpr = {
                var v = parseTerm()
                while (true) {
                    when (peek()) {
                        '+' -> { pos++; v += parseTerm() }
                        '-' -> { pos++; v -= parseTerm() }
                        else -> break
                    }
                }
                v
            }
            val res = parseExpr()
            if (pos != clean.length) throw IllegalArgumentException("Trailing chars")
            res
        }.getOrNull()
    }

    private fun formatCalcNumber(v: Double): String {
        val asLong = v.toLong()
        return if (kotlin.math.abs(v - asLong.toDouble()) < 1e-9) {
            asLong.toString()
        } else {
            String.format(Locale.US, "%.4f", v).trimEnd('0').trimEnd('.')
        }
    }

    fun writeSpreadsheetXlsx(doc: ParsedOfficeDocument.SpreadsheetDocument, output: OutputStream) {
        val sheets = doc.sheets.ifEmpty {
            listOf(SheetData(name = "Sheet1", rows = listOf(listOf(ExcelCell(""))), columnCount = 1))
        }
        val sharedStrings = LinkedHashMap<String, Int>()
        fun internString(text: String): Int {
            return sharedStrings.getOrPut(text) { sharedStrings.size }
        }

        data class FontSpec(val bold: Boolean, val italic: Boolean, val colorRgb: Int?)
        data class XfSpec(val fontId: Int, val fillId: Int, val numFmtId: Int, val align: TextAlignMode?)

        val fonts = LinkedHashMap<FontSpec, Int>().apply { put(FontSpec(false, false, null), 0) }
        val fills = LinkedHashMap<Int?, Int>().apply { put(null, 0); put(-1, 1) } // 0=none, 1=gray125 per OOXML spec
        val xfs = LinkedHashMap<XfSpec, Int>().apply { put(XfSpec(0, 0, 0, null), 0) }

        fun styleIndexFor(cell: ExcelCell): Int {
            val hasCustom = cell.bold || cell.italic || cell.bgColorRgb != null ||
                cell.textColorRgb != null || cell.align != null || cell.numberFormat != null
            if (!hasCustom) return 0
            val fontId = fonts.getOrPut(FontSpec(cell.bold, cell.italic, cell.textColorRgb)) { fonts.size }
            val fillId = if (cell.bgColorRgb != null) fills.getOrPut(cell.bgColorRgb) { fills.size } else 0
            val numFmtId = when (cell.numberFormat) {
                "currency" -> 164
                "percent" -> 10
                "decimal" -> 4
                else -> 0
            }
            return xfs.getOrPut(XfSpec(fontId, fillId, numFmtId, cell.align)) { xfs.size }
        }

        val sheetXmls = sheets.map { rawSheet ->
            val sheet = evaluateSheetFormulas(rawSheet)
            buildString {
                appendLine("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                appendLine("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
                appendLine("  <sheetData>")
                sheet.rows.forEachIndexed { rIdx, rowCells ->
                    val nonEmptyCells = rowCells.mapIndexedNotNull { cIdx, cell ->
                        if (cell.value.isNotEmpty() || !cell.formula.isNullOrBlank() || cell.bgColorRgb != null) cIdx to cell else null
                    }
                    if (nonEmptyCells.isNotEmpty()) {
                        val excelRowNum = rIdx + 1
                        append("""    <row r="$excelRowNum">""")
                        nonEmptyCells.forEach { (cIdx, cell) ->
                            val ref = "${OfficeDocumentParser.columnIndexToLetters(cIdx)}$excelRowNum"
                            val styleIdx = styleIndexFor(cell)
                            val sAttr = if (styleIdx > 0) """ s="$styleIdx"""" else ""
                            val formulaBody = cell.formula?.trim()?.removePrefix("=")
                            val numericVal = cell.value.trim().toDoubleOrNull()
                            if (!formulaBody.isNullOrBlank()) {
                                if (cell.isNumeric || numericVal != null) {
                                    append("""<c r="$ref"$sAttr><f>${escapeXml(formulaBody)}</f><v>${escapeXml(cell.value)}</v></c>""")
                                } else {
                                    append("""<c r="$ref"$sAttr t="str"><f>${escapeXml(formulaBody)}</f><v>${escapeXml(cell.value)}</v></c>""")
                                }
                            } else if (cell.isNumeric && numericVal != null) {
                                append("""<c r="$ref"$sAttr><v>${escapeXml(cell.value)}</v></c>""")
                            } else if (cell.value.isNotEmpty()) {
                                val ssIdx = internString(cell.value)
                                append("""<c r="$ref"$sAttr t="s"><v>$ssIdx</v></c>""")
                            } else {
                                append("""<c r="$ref"$sAttr/>""")
                            }
                        }
                        appendLine("</row>")
                    }
                }
                appendLine("  </sheetData>")
                appendLine("</worksheet>")
            }
        }

        val dynamicStylesXml = buildString {
            appendLine("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            appendLine("""<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
            appendLine("""  <numFmts count="1"><numFmt numFmtId="164" formatCode="$#,##0.00"/></numFmts>""")
            appendLine("""  <fonts count="${fonts.size}">""")
            fonts.keys.forEach { f ->
                append("    <font>")
                if (f.bold) append("<b/>")
                if (f.italic) append("<i/>")
                append("""<sz val="11"/>""")
                f.colorRgb?.let { rgb -> append("""<color rgb="FF${"%06X".format(rgb and 0xFFFFFF)}"/>""") }
                appendLine("""<name val="Calibri"/></font>""")
            }
            appendLine("  </fonts>")
            appendLine("""  <fills count="${fills.size}">""")
            fills.keys.forEach { rgb ->
                when (rgb) {
                    null -> appendLine("""    <fill><patternFill patternType="none"/></fill>""")
                    -1 -> appendLine("""    <fill><patternFill patternType="gray125"/></fill>""")
                    else -> appendLine("""    <fill><patternFill patternType="solid"><fgColor rgb="FF${"%06X".format(rgb and 0xFFFFFF)}"/><bgColor indexed="64"/></patternFill></fill>""")
                }
            }
            appendLine("  </fills>")
            appendLine("""  <borders count="1"><border/></borders>""")
            appendLine("""  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""")
            appendLine("""  <cellXfs count="${xfs.size}">""")
            xfs.keys.forEach { xf ->
                val applyFont = if (xf.fontId > 0) """ applyFont="1"""" else ""
                val applyFill = if (xf.fillId > 0) """ applyFill="1"""" else ""
                val applyNumFmt = if (xf.numFmtId > 0) """ applyNumberFormat="1"""" else ""
                val alignAttr = when (xf.align) {
                    TextAlignMode.CENTER -> "center"
                    TextAlignMode.END -> "right"
                    TextAlignMode.START -> "left"
                    null -> null
                }
                if (alignAttr != null) {
                    appendLine("""    <xf numFmtId="${xf.numFmtId}" fontId="${xf.fontId}" fillId="${xf.fillId}" borderId="0" xfId="0"$applyFont$applyFill$applyNumFmt applyAlignment="1"><alignment horizontal="$alignAttr"/></xf>""")
                } else {
                    appendLine("""    <xf numFmtId="${xf.numFmtId}" fontId="${xf.fontId}" fillId="${xf.fillId}" borderId="0" xfId="0"$applyFont$applyFill$applyNumFmt/>""")
                }
            }
            appendLine("  </cellXfs>")
            appendLine("</styleSheet>")
        }

        val sharedStringsXml = buildString {
            appendLine("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            appendLine("""<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="${sharedStrings.size}" uniqueCount="${sharedStrings.size}">""")
            sharedStrings.keys.forEach { s ->
                appendLine("""  <si><t xml:space="preserve">${escapeXml(s)}</t></si>""")
            }
            appendLine("</sst>")
        }

        val workbookXml = buildString {
            appendLine("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            appendLine("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
            appendLine("  <sheets>")
            sheets.forEachIndexed { idx, sheet ->
                appendLine("""    <sheet name="${escapeXml(sheet.name.ifBlank { "Sheet${idx + 1}" }.take(31))}" sheetId="${idx + 1}" r:id="rIdSheet${idx + 1}"/>""")
            }
            appendLine("  </sheets>")
            appendLine("</workbook>")
        }

        val wbRelsXml = buildString {
            appendLine("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            appendLine("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
            sheets.forEachIndexed { idx, _ ->
                appendLine("""  <Relationship Id="rIdSheet${idx + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${idx + 1}.xml"/>""")
            }
            appendLine("""  <Relationship Id="rIdStyles" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
            appendLine("""  <Relationship Id="rIdSst" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings" Target="sharedStrings.xml"/>""")
            appendLine("</Relationships>")
        }

        val contentTypesXml = buildString {
            appendLine("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            appendLine("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
            appendLine("""  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
            appendLine("""  <Default Extension="xml" ContentType="application/xml"/>""")
            appendLine("""  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
            sheets.forEachIndexed { idx, _ ->
                appendLine("""  <Override PartName="/xl/worksheets/sheet${idx + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
            }
            appendLine("""  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
            appendLine("""  <Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"/>""")
            appendLine("""  <Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>""")
            appendLine("</Types>")
        }

        val rootRelsXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
              <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>
            </Relationships>
        """.trimIndent()

        ZipOutputStream(output).use { zos ->
            putZipText(zos, "[Content_Types].xml", contentTypesXml)
            putZipText(zos, "_rels/.rels", rootRelsXml)
            putZipText(zos, "docProps/core.xml", buildCorePropsXml(doc.title, doc.metadata))
            putZipText(zos, "xl/workbook.xml", workbookXml)
            putZipText(zos, "xl/_rels/workbook.xml.rels", wbRelsXml)
            putZipText(zos, "xl/styles.xml", dynamicStylesXml)
            putZipText(zos, "xl/sharedStrings.xml", sharedStringsXml)
            sheetXmls.forEachIndexed { idx, xml ->
                putZipText(zos, "xl/worksheets/sheet${idx + 1}.xml", xml)
            }
        }
    }

    // ==================== POWERPOINT (.pptx) WRITER ====================

    fun writePresentationPptx(doc: ParsedOfficeDocument.PresentationDocument, output: OutputStream) {
        val slides = doc.slides.ifEmpty {
            listOf(
                SlideContent(
                    number = 1,
                    title = doc.title.substringBeforeLast('.'),
                    subtitle = "",
                    bodyParagraphs = emptyList(),
                    tables = emptyList(),
                    images = emptyList(),
                    speakerNotes = ""
                )
            )
        }

        val mediaFiles = mutableListOf<Pair<String, ByteArray>>() // zipPath -> bytes
        val notesEntries = mutableListOf<Pair<String, String>>() // zipPath -> xml
        val slideFiles = mutableListOf<Triple<String, String, String>>() // slidePath, slideXml, slideRelsXml
        var mediaCounter = 1
        var notesCounter = 1

        slides.forEachIndexed { idx, slide ->
            val slideNum = idx + 1
            val slidePath = "ppt/slides/slide$slideNum.xml"
            val slideRelsPath = "ppt/slides/_rels/slide$slideNum.xml.rels"

            val relsEntries = mutableListOf<String>()
            relsEntries.add("""<Relationship Id="rIdLayout" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>""")

            val imgRelIds = mutableListOf<String>()
            slide.images.forEach { bmp ->
                val png = encodeBitmapPng(bmp)
                if (png.isNotEmpty()) {
                    val mName = "image$mediaCounter.png"
                    val rId = "rIdImg$mediaCounter"
                    mediaCounter++
                    mediaFiles.add("ppt/media/$mName" to png)
                    relsEntries.add("""<Relationship Id="$rId" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="../media/$mName"/>""")
                    imgRelIds.add(rId)
                }
            }

            if (slide.speakerNotes.isNotBlank()) {
                val notesFileName = "notesSlide$notesCounter.xml"
                notesCounter++
                relsEntries.add("""<Relationship Id="rIdNotes" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/notesSlide" Target="../notesSlides/$notesFileName"/>""")
                notesEntries.add("ppt/notesSlides/$notesFileName" to buildNotesXml(slide.speakerNotes))
            }

            val slideXml = buildSlideXml(slide, imgRelIds)
            val slideRelsXml = buildString {
                appendLine("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                appendLine("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
                relsEntries.forEach { appendLine("  $it") }
                appendLine("</Relationships>")
            }
            slideFiles.add(Triple(slidePath, slideXml, slideRelsXml))
        }

        val presXml = buildString {
            appendLine("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            appendLine("""<p:presentation xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">""")
            appendLine("""  <p:sldMasterIdLst><p:sldMasterId id="2147483648" r:id="rIdMaster1"/></p:sldMasterIdLst>""")
            appendLine("  <p:sldIdLst>")
            slides.forEachIndexed { idx, _ ->
                appendLine("""    <p:sldId id="${256 + idx}" r:id="rIdSlide${idx + 1}"/>""")
            }
            appendLine("  </p:sldIdLst>")
            appendLine("""  <p:sldSz cx="9144000" cy="6858000" type="screen4x3"/>""")
            appendLine("""  <p:notesSz cx="6858000" cy="9144000"/>""")
            appendLine("</p:presentation>")
        }

        val presRelsXml = buildString {
            appendLine("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            appendLine("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
            appendLine("""  <Relationship Id="rIdMaster1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="slideMasters/slideMaster1.xml"/>""")
            appendLine("""  <Relationship Id="rIdTheme1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="theme/theme1.xml"/>""")
            slides.forEachIndexed { idx, _ ->
                appendLine("""  <Relationship Id="rIdSlide${idx + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide${idx + 1}.xml"/>""")
            }
            appendLine("</Relationships>")
        }

        val contentTypesXml = buildString {
            appendLine("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            appendLine("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
            appendLine("""  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
            appendLine("""  <Default Extension="xml" ContentType="application/xml"/>""")
            if (mediaFiles.isNotEmpty()) {
                appendLine("""  <Default Extension="png" ContentType="image/png"/>""")
            }
            appendLine("""  <Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>""")
            appendLine("""  <Override PartName="/ppt/slideMasters/slideMaster1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml"/>""")
            appendLine("""  <Override PartName="/ppt/slideLayouts/slideLayout1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml"/>""")
            appendLine("""  <Override PartName="/ppt/theme/theme1.xml" ContentType="application/vnd.openxmlformats-officedocument.theme+xml"/>""")
            slides.forEachIndexed { idx, _ ->
                appendLine("""  <Override PartName="/ppt/slides/slide${idx + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>""")
            }
            notesEntries.forEach { (path, _) ->
                appendLine("""  <Override PartName="/$path" ContentType="application/vnd.openxmlformats-officedocument.presentationml.notesSlide+xml"/>""")
            }
            appendLine("""  <Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>""")
            appendLine("</Types>")
        }

        val rootRelsXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>
              <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>
            </Relationships>
        """.trimIndent()

        ZipOutputStream(output).use { zos ->
            putZipText(zos, "[Content_Types].xml", contentTypesXml)
            putZipText(zos, "_rels/.rels", rootRelsXml)
            putZipText(zos, "docProps/core.xml", buildCorePropsXml(doc.title, doc.metadata))
            putZipText(zos, "ppt/presentation.xml", presXml)
            putZipText(zos, "ppt/_rels/presentation.xml.rels", presRelsXml)
            putZipText(zos, "ppt/theme/theme1.xml", PPT_THEME_XML)
            putZipText(zos, "ppt/slideMasters/slideMaster1.xml", PPT_MASTER_XML)
            putZipText(zos, "ppt/slideMasters/_rels/slideMaster1.xml.rels", PPT_MASTER_RELS_XML)
            putZipText(zos, "ppt/slideLayouts/slideLayout1.xml", PPT_LAYOUT_XML)
            putZipText(zos, "ppt/slideLayouts/_rels/slideLayout1.xml.rels", PPT_LAYOUT_RELS_XML)
            slideFiles.forEachIndexed { idx, (path, xml, relsXml) ->
                putZipText(zos, path, xml)
                putZipText(zos, "ppt/slides/_rels/slide${idx + 1}.xml.rels", relsXml)
            }
            notesEntries.forEach { (path, xml) ->
                putZipText(zos, path, xml)
            }
            mediaFiles.forEach { (path, bytes) ->
                putZipBytes(zos, path, bytes)
            }
        }
    }

    private fun buildSlideXml(slide: SlideContent, imageRelIds: List<String>): String {
        var nextShapeId = 2
        val shapes = StringBuilder()

        if (slide.title.isNotBlank()) {
            shapes.append(buildPptTextShape(nextShapeId++, "Title", "title", 457200, 274638, 8229600, 900000, listOf(
                WordBlock.Paragraph(listOf(StyledTextRun(slide.title, bold = true)))
            )))
        }
        if (slide.subtitle.isNotBlank()) {
            shapes.append(buildPptTextShape(nextShapeId++, "Subtitle", "subTitle", 457200, 1200000, 8229600, 600000, listOf(
                WordBlock.Paragraph(listOf(StyledTextRun(slide.subtitle)))
            )))
        }
        if (slide.bodyParagraphs.isNotEmpty()) {
            shapes.append(buildPptTextShape(nextShapeId++, "Content", "body", 457200, 1850000, 8229600, 3800000, slide.bodyParagraphs))
        }
        slide.tables.forEach { tbl ->
            if (tbl.rows.isNotEmpty()) {
                val id = nextShapeId++
                shapes.append("""<p:graphicFrame><p:nvGraphicFramePr><p:cNvPr id="$id" name="Table $id"/><p:cNvGraphicFramePr/><p:nvPr/></p:nvGraphicFramePr>""")
                shapes.append("""<p:xfrm><a:off x="457200" y="3800000"/><a:ext cx="8229600" cy="2000000"/></p:xfrm>""")
                shapes.append("""<a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/table"><a:tbl><a:tblPr/><a:tblGrid>""")
                val colCount = tbl.rows.maxOfOrNull { it.size } ?: 1
                val colWidth = 8229600 / colCount.coerceAtLeast(1)
                repeat(colCount) { shapes.append("""<a:gridCol w="$colWidth"/>""") }
                shapes.append("</a:tblGrid>")
                tbl.rows.forEach { row ->
                    shapes.append("""<a:tr h="370840">""")
                    for (c in 0 until colCount) {
                        val txt = row.getOrElse(c) { "" }
                        shapes.append("""<a:tc><a:txBody><a:bodyPr/><a:lstStyle/><a:p><a:r><a:t>${escapeXml(txt)}</a:t></a:r></a:p></a:txBody><a:tcPr/></a:tc>""")
                    }
                    shapes.append("</a:tr>")
                }
                shapes.append("</a:tbl></a:graphicData></a:graphic></p:graphicFrame>")
            }
        }
        imageRelIds.forEachIndexed { idx, rId ->
            val id = nextShapeId++
            val topY = 2000000 + idx * 1400000
            shapes.append("""<p:pic><p:nvPicPr><p:cNvPr id="$id" name="Picture $id"/><p:cNvPicPr/><p:nvPr/></p:nvPicPr>""")
            shapes.append("""<p:blipFill><a:blip r:embed="$rId"/><a:stretch><a:fillRect/></a:stretch></p:blipFill>""")
            shapes.append("""<p:spPr><a:xfrm><a:off x="1200000" y="$topY"/><a:ext cx="5000000" cy="2800000"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr></p:pic>""")
        }

        val bgXml = slide.backgroundColorRgb?.let { rgb ->
            """<p:bg><p:bgPr><a:solidFill><a:srgbClr val="${"%06X".format(rgb and 0xFFFFFF)}"/></a:solidFill><a:effectLst/></p:bgPr></p:bg>"""
        }.orEmpty()

        return """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                   xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                   xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
              <p:cSld>
                $bgXml
                <p:spTree>
                  <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
                  <p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>
                  $shapes
                </p:spTree>
              </p:cSld>
            </p:sld>
        """.trimIndent()
    }

    private fun buildPptTextShape(
        id: Int,
        name: String,
        phType: String,
        x: Long,
        y: Long,
        cx: Long,
        cy: Long,
        paragraphs: List<WordBlock.Paragraph>
    ): String = buildString {
        append("""<p:sp><p:nvSpPr><p:cNvPr id="$id" name="$name"/><p:cNvSpPr><a:spLocks noGrp="1"/></p:cNvSpPr>""")
        append("""<p:nvPr><p:ph type="$phType"/></p:nvPr></p:nvSpPr>""")
        append("""<p:spPr><a:xfrm><a:off x="$x" y="$y"/><a:ext cx="$cx" cy="$cy"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr>""")
        append("<p:txBody><a:bodyPr/><a:lstStyle/>")
        paragraphs.forEach { para ->
            append("<a:p>")
            val algn = when (para.align) {
                TextAlignMode.CENTER -> """ algn="ctr""""
                TextAlignMode.END -> """ algn="r""""
                TextAlignMode.START -> ""
            }
            if (para.listLevel >= 0) {
                append("""<a:pPr lvl="${para.listLevel.coerceIn(0, 4)}"$algn><a:buChar char="•"/></a:pPr>""")
            } else {
                append("""<a:pPr$algn><a:buNone/></a:pPr>""")
            }
            val runs = if (para.runs.isEmpty()) listOf(StyledTextRun("")) else para.runs
            runs.forEach { run ->
                append("<a:r><a:rPr")
                if (run.bold) append(""" b="1"""")
                if (run.italic) append(""" i="1"""")
                if (run.underline) append(""" u="sng"""")
                if (run.strikethrough) append(""" strike="sngStrike"""")
                run.fontSizeSp?.let { append(""" sz="${(it * 100f).toInt().coerceIn(800, 7200)}"""") }
                if (run.colorRgb != null) {
                    append("""><a:solidFill><a:srgbClr val="${"%06X".format(run.colorRgb and 0xFFFFFF)}"/></a:solidFill></a:rPr>""")
                } else {
                    append("/>")
                }
                val lines = run.text.split('\n')
                lines.forEachIndexed { idx, line ->
                    if (idx > 0) append("<a:br/>")
                    append("<a:t>${escapeXml(line)}</a:t>")
                }
                append("</a:r>")
            }
            append("</a:p>")
        }
        append("</p:txBody></p:sp>")
    }

    private fun buildNotesXml(notesText: String): String {
        val paras = notesText.split('\n').joinToString("") { line ->
            "<a:p><a:r><a:t>${escapeXml(line)}</a:t></a:r></a:p>"
        }
        return """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <p:notes xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                     xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                     xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
              <p:cSld>
                <p:spTree>
                  <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
                  <p:grpSpPr/>
                  <p:sp>
                    <p:nvSpPr><p:cNvPr id="2" name="Notes"/><p:cNvSpPr/><p:nvPr><p:ph type="body" idx="1"/></p:nvPr></p:nvSpPr>
                    <p:spPr/>
                    <p:txBody><a:bodyPr/><a:lstStyle/>$paras</p:txBody>
                  </p:sp>
                </p:spTree>
              </p:cSld>
            </p:notes>
        """.trimIndent()
    }

    // ==================== COMMON XML / ZIP HELPERS ====================

    private fun buildCorePropsXml(title: String, metadata: OfficeMetadata): String {
        val ts = isoTimestampNow()
        val effectiveTitle = metadata.title.ifBlank { title.substringBeforeLast('.') }
        val author = metadata.author.ifBlank { "Ex.plorer" }
        return """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties"
                               xmlns:dc="http://purl.org/dc/elements/1.1/"
                               xmlns:dcterms="http://purl.org/dc/terms/"
                               xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
              <dc:title>${escapeXml(effectiveTitle)}</dc:title>
              <dc:creator>${escapeXml(author)}</dc:creator>
              <dcterms:modified xsi:type="dcterms:W3CDTF">$ts</dcterms:modified>
            </cp:coreProperties>
        """.trimIndent()
    }

    private fun isoTimestampNow(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }

    private fun encodeBitmapPng(bitmap: Bitmap): ByteArray {
        if (bitmap.isRecycled) return ByteArray(0)
        return runCatching {
            val baos = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 95, baos)
            baos.toByteArray()
        }.getOrDefault(ByteArray(0))
    }

    private fun putZipText(zos: ZipOutputStream, name: String, text: String) {
        putZipBytes(zos, name, text.toByteArray(Charsets.UTF_8))
    }

    private fun putZipBytes(zos: ZipOutputStream, name: String, bytes: ByteArray) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(bytes)
        zos.closeEntry()
    }

    private fun escapeXml(input: String): String {
        if (input.isEmpty()) return ""
        val sb = StringBuilder(input.length + 12)
        for (ch in input) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> {
                    // Strip invalid XML 1.0 control characters
                    val code = ch.code
                    if (code == 0x9 || code == 0xA || code == 0xD || code >= 0x20) {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }

    private val WORD_STYLES_XML = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
          <w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/></w:style>
          <w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:rPr><w:b/><w:sz w:val="40"/></w:rPr></w:style>
          <w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/><w:rPr><w:b/><w:sz w:val="32"/></w:rPr></w:style>
          <w:style w:type="paragraph" w:styleId="Heading3"><w:name w:val="heading 3"/><w:rPr><w:b/><w:sz w:val="28"/></w:rPr></w:style>
          <w:style w:type="paragraph" w:styleId="Heading4"><w:name w:val="heading 4"/><w:rPr><w:b/><w:sz w:val="26"/></w:rPr></w:style>
          <w:style w:type="paragraph" w:styleId="Subtitle"><w:name w:val="Subtitle"/><w:rPr><w:i/><w:sz w:val="28"/></w:rPr></w:style>
        </w:styles>
    """.trimIndent()

    private val WORD_NUMBERING_XML = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <w:numbering xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
          <w:abstractNum w:abstractNumId="1">
            <w:lvl w:ilvl="0"><w:numFmt w:val="bullet"/><w:lvlText w:val="•"/></w:lvl>
          </w:abstractNum>
          <w:abstractNum w:abstractNumId="2">
            <w:lvl w:ilvl="0"><w:start w:val="1"/><w:numFmt w:val="decimal"/><w:lvlText w:val="%1."/></w:lvl>
          </w:abstractNum>
          <w:num w:numId="1"><w:abstractNumId w:val="1"/></w:num>
          <w:num w:numId="2"><w:abstractNumId w:val="2"/></w:num>
        </w:numbering>
    """.trimIndent()

    private val EXCEL_MINIMAL_STYLES_XML = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
          <fonts count="1"><font><sz val="11"/><name val="Calibri"/></font></fonts>
          <fills count="1"><fill><patternFill patternType="none"/></fill></fills>
          <borders count="1"><border/></borders>
          <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
          <cellXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/></cellXfs>
        </styleSheet>
    """.trimIndent()

    private val PPT_THEME_XML = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" name="Ex.plorer">
          <a:themeElements>
            <a:clrScheme name="Ex.plorer">
              <a:dk1><a:sysClr val="windowText" lastClr="000000"/></a:dk1>
              <a:lt1><a:sysClr val="window" lastClr="FFFFFF"/></a:lt1>
              <a:dk2><a:srgbClr val="1F2937"/></a:dk2>
              <a:lt2><a:srgbClr val="F3F4F6"/></a:lt2>
              <a:accent1><a:srgbClr val="2563EB"/></a:accent1>
              <a:accent2><a:srgbClr val="10B981"/></a:accent2>
              <a:accent3><a:srgbClr val="F59E0B"/></a:accent3>
              <a:accent4><a:srgbClr val="EF4444"/></a:accent4>
              <a:accent5><a:srgbClr val="8B5CF6"/></a:accent5>
              <a:accent6><a:srgbClr val="06B6D4"/></a:accent6>
              <a:hlink><a:srgbClr val="2563EB"/></a:hlink>
              <a:folHlink><a:srgbClr val="7C3AED"/></a:folHlink>
            </a:clrScheme>
            <a:fontScheme name="Ex.plorer">
              <a:majorFont><a:latin typeface="Calibri"/><a:ea typeface=""/><a:cs typeface=""/></a:majorFont>
              <a:minorFont><a:latin typeface="Calibri"/><a:ea typeface=""/><a:cs typeface=""/></a:minorFont>
            </a:fontScheme>
            <a:fmtScheme name="Ex.plorer">
              <a:fillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:fillStyleLst>
              <a:lnStyleLst><a:ln w="9525"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln><a:ln w="19050"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln><a:ln w="25400"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln></a:lnStyleLst>
              <a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst>
              <a:bgFillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:bgFillStyleLst>
            </a:fmtScheme>
          </a:themeElements>
        </a:theme>
    """.trimIndent()

    private val PPT_MASTER_XML = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <p:sldMaster xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
          <p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/></p:spTree></p:cSld>
          <p:sldLayoutIdLst><p:sldLayoutId id="2147483649" r:id="rId1"/></p:sldLayoutIdLst>
        </p:sldMaster>
    """.trimIndent()

    private val PPT_MASTER_RELS_XML = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
          <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="../theme/theme1.xml"/>
        </Relationships>
    """.trimIndent()

    private val PPT_LAYOUT_XML = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <p:sldLayout xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" type="obj">
          <p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/></p:spTree></p:cSld>
        </p:sldLayout>
    """.trimIndent()

    private val PPT_LAYOUT_RELS_XML = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="../slideMasters/slideMaster1.xml"/>
        </Relationships>
    """.trimIndent()
}
