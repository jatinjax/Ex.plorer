package com.example.data

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import com.example.model.ExcelCell
import com.example.model.NodeRef
import com.example.model.OfficeMetadata
import com.example.model.ParsedOfficeDocument
import com.example.model.SheetData
import com.example.model.SlideContent
import com.example.model.StyledTextRun
import com.example.model.TextAlignMode
import com.example.model.WordBlock
import java.io.File
import java.io.FileOutputStream

/**
 * Exports edited Word / PowerPoint / Excel documents to PDF and generates clean starter
 * documents (.docx, .xlsx, .pptx, .pdf) so users can author new files directly in Ex.plorer.
 */
object OfficePdfExporter {

    fun createStarterWordDoc(title: String): ParsedOfficeDocument.WordDocument =
        ParsedOfficeDocument.WordDocument(
            title = title.substringBeforeLast('.').ifBlank { "Untitled Document" },
            metadata = OfficeMetadata(title = title.substringBeforeLast('.'), author = "Ex.plorer"),
            blocks = listOf(
                WordBlock.Paragraph(
                    runs = listOf(StyledTextRun(title.substringBeforeLast('.').ifBlank { "Untitled Document" }, bold = true)),
                    headingLevel = 1
                ),
                WordBlock.Paragraph(
                    runs = listOf(StyledTextRun("Start writing your document here."))
                )
            ),
            wordCount = 7
        )

    fun createStarterExcelDoc(title: String): ParsedOfficeDocument.SpreadsheetDocument =
        ParsedOfficeDocument.SpreadsheetDocument(
            title = title.substringBeforeLast('.').ifBlank { "Untitled Workbook" },
            metadata = OfficeMetadata(title = title.substringBeforeLast('.'), author = "Ex.plorer"),
            sheets = listOf(
                SheetData(
                    name = "Sheet1",
                    rows = listOf(
                        listOf(
                            ExcelCell("Item", bold = true, bgColorRgb = 0xE8F3EE),
                            ExcelCell("Qty", bold = true, bgColorRgb = 0xE8F3EE),
                            ExcelCell("Price", bold = true, bgColorRgb = 0xE8F3EE),
                            ExcelCell("Total", bold = true, bgColorRgb = 0xE8F3EE)
                        ),
                        listOf(
                            ExcelCell("Sample Row"),
                            ExcelCell("1", isNumeric = true),
                            ExcelCell("100", isNumeric = true, numberFormat = "currency"),
                            ExcelCell("100", isNumeric = true, formula = "=B2*C2", numberFormat = "currency")
                        ),
                        listOf(
                            ExcelCell("Total", bold = true),
                            ExcelCell(""),
                            ExcelCell(""),
                            ExcelCell("100", isNumeric = true, formula = "=SUM(D2:D2)", bold = true, numberFormat = "currency")
                        )
                    ),
                    columnCount = 4
                )
            )
        )

    fun createStarterPowerPointDoc(title: String): ParsedOfficeDocument.PresentationDocument =
        ParsedOfficeDocument.PresentationDocument(
            title = title.substringBeforeLast('.').ifBlank { "Untitled Presentation" },
            metadata = OfficeMetadata(title = title.substringBeforeLast('.'), author = "Ex.plorer"),
            slides = listOf(
                SlideContent(
                    number = 1,
                    title = title.substringBeforeLast('.').ifBlank { "Presentation Title" },
                    subtitle = "Created with Ex.plorer Office Studio",
                    bodyParagraphs = listOf(
                        WordBlock.Paragraph(listOf(StyledTextRun("Add your key takeaway here")), listLevel = 0)
                    ),
                    tables = emptyList(),
                    images = emptyList(),
                    speakerNotes = ""
                )
            )
        )

    fun writeBlankPdf(outputFile: File, title: String = "New Document") {
        val pdf = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
            val page = pdf.startPage(pageInfo)
            page.canvas.drawColor(Color.WHITE)
            if (title.isNotBlank()) {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(30, 41, 59)
                    textSize = 20f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                page.canvas.drawText(title.substringBeforeLast('.'), 48f, 72f, paint)
            }
            pdf.finishPage(page)
            FileOutputStream(outputFile).use { fos -> pdf.writeTo(fos) }
        } finally {
            pdf.close()
        }
    }

    /**
     * Renders a Word, PowerPoint, or Excel document directly to [outputFile] as a multi-page PDF.
     * Used by both Export-to-PDF and Android PrintManager document printing.
     */
    fun renderOfficeDocumentToFile(
        document: ParsedOfficeDocument,
        outputFile: File
    ) {
        val pdfDoc = PdfDocument()
        try {
            when (document) {
                is ParsedOfficeDocument.WordDocument -> renderWordToPdf(pdfDoc, document)
                is ParsedOfficeDocument.PresentationDocument -> renderPptToPdf(pdfDoc, document)
                is ParsedOfficeDocument.SpreadsheetDocument -> renderExcelToPdf(pdfDoc, document)
            }
            FileOutputStream(outputFile).use { fos -> pdfDoc.writeTo(fos) }
        } finally {
            pdfDoc.close()
        }
        require(outputFile.length() > 0L) { "Exported PDF was empty" }
    }

    /**
     * Exports a Word, PowerPoint, or Excel document to a crisp PDF alongside the source file.
     */
    fun exportOfficeDocumentToPdf(
        context: Context,
        engine: FileSystemEngine,
        sourceRef: NodeRef,
        sourceTitle: String,
        document: ParsedOfficeDocument
    ): Result<SavedPdfResult> = runCatching {
        val baseName = sourceTitle.substringBeforeLast('.').ifBlank { "document" }
        val pdfFileName = "${baseName}_export.pdf"
        val stageOut = File(context.cacheDir, "office_pdf_export_${System.currentTimeMillis()}.pdf")

        try {
            renderOfficeDocumentToFile(document, stageOut)
            writeExportedPdf(engine, sourceRef, pdfFileName, stageOut)
        } finally {
            runCatching { stageOut.delete() }
        }
    }

    private fun renderWordToPdf(pdfDoc: PdfDocument, doc: ParsedOfficeDocument.WordDocument) {
        val pageW = 595
        val pageH = 842
        val margin = 48f
        val contentW = pageW - margin * 2
        var pageNum = 1
        var page = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
        var canvas = page.canvas
        canvas.drawColor(Color.WHITE)
        var y = margin + 12f

        fun nextPage() {
            pdfDoc.finishPage(page)
            pageNum++
            page = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
            canvas = page.canvas
            canvas.drawColor(Color.WHITE)
            y = margin + 12f
        }

        var numberedCounter = 0
        for (block in doc.blocks) {
            when (block) {
                WordBlock.PageBreak -> {
                    numberedCounter = 0
                    nextPage()
                }
                is WordBlock.Paragraph -> {
                    val firstRun = block.runs.firstOrNull()
                    val baseSize = when (block.headingLevel) {
                        1 -> 20f
                        2 -> 16f
                        3 -> 14f
                        -1 -> 13f
                        else -> firstRun?.fontSizeSp?.coerceIn(9f, 28f) ?: 11.5f
                    }
                    val style = when {
                        (block.headingLevel > 0 || firstRun?.bold == true) && firstRun?.italic == true -> Typeface.BOLD_ITALIC
                        block.headingLevel > 0 || firstRun?.bold == true -> Typeface.BOLD
                        firstRun?.italic == true -> Typeface.ITALIC
                        else -> Typeface.NORMAL
                    }
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        textSize = baseSize
                        typeface = Typeface.create(Typeface.DEFAULT, style)
                        color = firstRun?.colorRgb?.let { 0xFF000000.toInt() or it } ?: Color.rgb(24, 28, 32)
                        isUnderlineText = firstRun?.underline == true
                        isStrikeThruText = firstRun?.strikethrough == true
                    }
                    val indent = if (block.listLevel >= 0) (block.listLevel + 1) * 16f else 0f
                    val prefix = when {
                        block.listLevel >= 0 && block.isNumberedList -> "${++numberedCounter}. "
                        block.listLevel >= 0 -> {
                            numberedCounter = 0
                            "• "
                        }
                        else -> {
                            numberedCounter = 0
                            ""
                        }
                    }
                    val wrapped = wrapText(prefix + block.plainText, paint, contentW - indent)
                    val lineH = baseSize * 1.45f
                    for (line in wrapped) {
                        if (y + lineH > pageH - margin) nextPage()
                        val textW = paint.measureText(line)
                        val x = when (block.align) {
                            TextAlignMode.CENTER -> margin + indent + ((contentW - indent - textW) / 2f).coerceAtLeast(0f)
                            TextAlignMode.END -> (pageW - margin - textW).coerceAtLeast(margin + indent)
                            TextAlignMode.START -> margin + indent
                        }
                        canvas.drawText(line, x, y, paint)
                        y += lineH
                    }
                    y += if (block.headingLevel > 0) 8f else 5f
                }
                is WordBlock.Table -> {
                    numberedCounter = 0
                    val cols = block.rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
                    val colW = contentW / cols
                    val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        textSize = 10f
                        color = Color.rgb(30, 35, 40)
                    }
                    val borderPaint = Paint().apply {
                        color = Color.rgb(190, 198, 206)
                        style = Paint.Style.STROKE
                        strokeWidth = 0.8f
                    }
                    val headerBg = Paint().apply {
                        color = Color.rgb(235, 242, 240)
                        style = Paint.Style.FILL
                    }
                    block.rows.forEachIndexed { rIdx, row ->
                        val rowH = 22f
                        if (y + rowH > pageH - margin) nextPage()
                        for (c in 0 until cols) {
                            val rect = RectF(margin + c * colW, y, margin + (c + 1) * colW, y + rowH)
                            if (rIdx == 0) canvas.drawRect(rect, headerBg)
                            canvas.drawRect(rect, borderPaint)
                            val txt = row.getOrElse(c) { "" }.take(28)
                            cellPaint.typeface = Typeface.create(Typeface.DEFAULT, if (rIdx == 0) Typeface.BOLD else Typeface.NORMAL)
                            canvas.drawText(txt, rect.left + 4f, rect.top + 15f, cellPaint)
                        }
                        y += rowH
                    }
                    y += 10f
                }
                is WordBlock.EmbeddedImage -> {
                    numberedCounter = 0
                    if (!block.bitmap.isRecycled) {
                        val maxImgH = 240f
                        val scale = minOf(contentW / block.bitmap.width.coerceAtLeast(1), maxImgH / block.bitmap.height.coerceAtLeast(1), 1f)
                        val drawW = block.bitmap.width * scale
                        val drawH = block.bitmap.height * scale
                        if (y + drawH > pageH - margin) nextPage()
                        val dst = RectF(margin, y, margin + drawW, y + drawH)
                        canvas.drawBitmap(block.bitmap, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
                        y += drawH + 12f
                    }
                }
            }
        }
        pdfDoc.finishPage(page)
    }

    private fun renderPptToPdf(pdfDoc: PdfDocument, doc: ParsedOfficeDocument.PresentationDocument) {
        val pageW = 842 // Landscape 16:10-ish slide
        val pageH = 595
        val slides = doc.slides.ifEmpty {
            listOf(SlideContent(1, doc.title, "", emptyList(), emptyList(), emptyList(), ""))
        }
        slides.forEachIndexed { idx, slide ->
            val page = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create())
            val canvas = page.canvas
            val bgRgb = slide.backgroundColorRgb
            val bgColor = if (bgRgb != null) (0xFF000000.toInt() or bgRgb) else Color.WHITE
            canvas.drawColor(bgColor)
            val isDarkBg = bgRgb != null && isDarkColor(bgRgb)
            val primaryTextColor = if (isDarkBg) Color.WHITE else Color.rgb(20, 26, 32)
            val mutedTextColor = if (isDarkBg) Color.rgb(200, 212, 224) else Color.rgb(90, 100, 112)

            var y = 66f
            if (slide.title.isNotBlank()) {
                val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 28f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    color = primaryTextColor
                }
                for (line in wrapText(slide.title, titlePaint, pageW - 96f)) {
                    canvas.drawText(line, 48f, y, titlePaint)
                    y += 36f
                }
            }
            if (slide.subtitle.isNotBlank()) {
                val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 16f
                    color = mutedTextColor
                }
                canvas.drawText(slide.subtitle.take(90), 48f, y, subPaint)
                y += 28f
            }
            y += 10f
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 15f
                color = primaryTextColor
            }
            for (para in slide.bodyParagraphs) {
                val prefix = if (para.listLevel >= 0) "• " else ""
                val firstRun = para.runs.firstOrNull()
                bodyPaint.typeface = Typeface.create(
                    Typeface.DEFAULT,
                    if (firstRun?.bold == true) Typeface.BOLD else Typeface.NORMAL
                )
                for (line in wrapText(prefix + para.plainText, bodyPaint, pageW - 110f)) {
                    if (y > pageH - 48f) break
                    canvas.drawText(line, 56f, y, bodyPaint)
                    y += 22f
                }
                y += 4f
            }
            slide.images.firstOrNull { !it.isRecycled }?.let { bmp ->
                if (y < pageH - 120f) {
                    val availH = (pageH - 54f - y).coerceAtMost(220f)
                    val availW = pageW - 112f
                    val scale = minOf(availW / bmp.width.coerceAtLeast(1), availH / bmp.height.coerceAtLeast(1), 1f)
                    val dst = RectF(56f, y, 56f + bmp.width * scale, y + bmp.height * scale)
                    canvas.drawBitmap(bmp, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
                }
            }
            val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 10f
                color = mutedTextColor
            }
            canvas.drawText("Slide ${idx + 1} / ${slides.size}", pageW - 108f, pageH - 22f, footerPaint)
            pdfDoc.finishPage(page)
        }
    }

    private fun renderExcelToPdf(pdfDoc: PdfDocument, doc: ParsedOfficeDocument.SpreadsheetDocument) {
        val pageW = 842
        val pageH = 595
        val margin = 36f
        val rowH = 20f
        var pageNum = 1
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = Color.rgb(20, 48, 38)
        }
        val border = Paint().apply {
            color = Color.rgb(200, 206, 210)
            style = Paint.Style.STROKE
            strokeWidth = 0.7f
        }
        val cellText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.5f
            color = Color.rgb(25, 30, 35)
        }

        val sheets = doc.sheets.ifEmpty { listOf(SheetData("Sheet1", emptyList(), 1)) }
        sheets.forEach { sheet ->
            val cols = sheet.columnCount.coerceIn(1, 10)
            val colW = (pageW - margin * 2) / cols
            val rowsPerPage = ((pageH - margin * 2 - 28f) / rowH).toInt().coerceAtLeast(1)
            val boundedRows = sheet.rows.take(1_200)
            val totalChunks = if (boundedRows.isEmpty()) 1 else ((boundedRows.size + rowsPerPage - 1) / rowsPerPage)

            for (chunkIdx in 0 until totalChunks) {
                val page = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum++).create())
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)
                val suffix = if (totalChunks > 1) " (${chunkIdx + 1}/$totalChunks)" else ""
                canvas.drawText("${doc.title} — ${sheet.name}$suffix", margin, margin + 12f, titlePaint)
                var y = margin + 28f
                val startRow = chunkIdx * rowsPerPage
                val endRow = minOf(startRow + rowsPerPage, boundedRows.size)
                for (rIdx in startRow until endRow) {
                    val row = boundedRows[rIdx]
                    for (c in 0 until cols) {
                        val cell = row.getOrElse(c) { ExcelCell("") }
                        val rect = RectF(margin + c * colW, y, margin + (c + 1) * colW, y + rowH)
                        val bgRgb = cell.bgColorRgb ?: if (rIdx == 0) 0xE8F3EE else null
                        if (bgRgb != null) {
                            canvas.drawRect(rect, Paint().apply { color = 0xFF000000.toInt() or bgRgb; style = Paint.Style.FILL })
                        }
                        canvas.drawRect(rect, border)
                        cellText.typeface = Typeface.create(
                            Typeface.DEFAULT,
                            if (cell.bold || rIdx == 0) Typeface.BOLD else Typeface.NORMAL
                        )
                        cellText.color = cell.textColorRgb?.let { 0xFF000000.toInt() or it } ?: Color.rgb(25, 30, 35)
                        canvas.drawText(cell.value.take(20), rect.left + 4f, rect.top + 13.5f, cellText)
                    }
                    y += rowH
                }
                pdfDoc.finishPage(page)
            }
        }
    }

    private fun isDarkColor(rgb: Int): Boolean {
        val r = (rgb shr 16) and 0xFF
        val g = (rgb shr 8) and 0xFF
        val b = rgb and 0xFF
        val lum = 0.299 * r + 0.587 * g + 0.114 * b
        return lum < 130.0
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        if (text.isEmpty()) return listOf("")
        val out = mutableListOf<String>()
        for (rawLine in text.split('\n')) {
            val words = rawLine.split(' ')
            var cur = StringBuilder()
            for (w in words) {
                val candidate = if (cur.isEmpty()) w else "$cur $w"
                if (paint.measureText(candidate) <= maxWidth || cur.isEmpty()) {
                    cur = StringBuilder(candidate)
                } else {
                    out.add(cur.toString())
                    cur = StringBuilder(w)
                }
            }
            out.add(cur.toString())
        }
        return out
    }

    private fun writeExportedPdf(
        engine: FileSystemEngine,
        sourceRef: NodeRef,
        fileName: String,
        stageFile: File
    ): SavedPdfResult {
        return when (sourceRef) {
            is NodeRef.LocalFile -> {
                val parent = File(sourceRef.path).parentFile ?: engine.appFilesDir
                if (!parent.exists()) parent.mkdirs()
                val dest = uniqueFile(parent, fileName)
                stageFile.copyTo(dest, overwrite = true)
                SavedPdfResult(dest.name, NodeRef.LocalFile(dest.absolutePath), createdNewCopy = true)
            }
            is NodeRef.SafDoc -> {
                val rootDocId = runCatching { engine.safHelper.getRootDocumentId(Uri.parse(sourceRef.treeUri)) }.getOrNull()
                val parentDocId = sourceRef.documentId.substringBeforeLast('/', rootDocId ?: "")
                val created = if (parentDocId.isNotBlank()) {
                    engine.safHelper.createFile(sourceRef.treeUri, parentDocId, fileName, "application/pdf")
                        ?: rootDocId?.let { engine.safHelper.createFile(sourceRef.treeUri, it, fileName, "application/pdf") }
                } else null
                if (created != null) {
                    val newRef = NodeRef.SafDoc(created.treeUri, created.documentId, created.name, false, "application/pdf")
                    engine.openOutputStream(newRef)?.use { out -> stageFile.inputStream().use { it.copyTo(out) } }
                    SavedPdfResult(created.name, newRef, createdNewCopy = true)
                } else {
                    val fallbackDir = engine.getPrimarySharedStorageDir().takeIf { it.canWrite() } ?: engine.appFilesDir
                    val dest = uniqueFile(fallbackDir, fileName)
                    stageFile.copyTo(dest, overwrite = true)
                    SavedPdfResult(dest.name, NodeRef.LocalFile(dest.absolutePath), createdNewCopy = true)
                }
            }
            else -> {
                val fallbackDir = engine.getPrimarySharedStorageDir().takeIf { it.canWrite() } ?: engine.appFilesDir
                val dest = uniqueFile(fallbackDir, fileName)
                stageFile.copyTo(dest, overwrite = true)
                SavedPdfResult(dest.name, NodeRef.LocalFile(dest.absolutePath), createdNewCopy = true)
            }
        }
    }

    private fun uniqueFile(dir: File, desiredName: String): File {
        var candidate = File(dir, desiredName)
        if (!candidate.exists()) return candidate
        val base = desiredName.substringBeforeLast('.', desiredName)
        val ext = desiredName.substringAfterLast('.', "pdf")
        var idx = 1
        while (candidate.exists()) {
            candidate = File(dir, "$base ($idx).$ext")
            idx++
        }
        return candidate
    }
}
