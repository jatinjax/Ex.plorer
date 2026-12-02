package com.example.data

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.example.model.NodeRef
import com.example.model.ParsedOfficeDocument
import com.example.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale

/**
 * Native Android PrintManager bridge for printing PDFs, Office documents (Word, Excel, PowerPoint,
 * RTF), and Text/Code/Markup documents directly from Ex.plorer viewers or file context menus.
 */
object DocumentPrintHelper {

    fun findActivity(context: Context): Activity? {
        var cur: Context? = context
        while (cur is ContextWrapper) {
            if (cur is Activity) return cur
            cur = cur.baseContext
        }
        return cur as? Activity
    }

    /**
     * Prints any local PDF [pdfFile] using Android's native PrintManager.
     * Must be called with an Activity-backed [context].
     */
    fun printPdfFile(
        context: Context,
        jobTitle: String,
        pdfFile: File,
        deleteAfterPrint: Boolean = false
    ): Result<Unit> = runCatching {
        require(pdfFile.exists() && pdfFile.length() > 0L) { "PDF file is empty or unreadable" }
        val activity = findActivity(context)
            ?: error("Unable to open Android print dialog from this context")
        val printManager = activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager
            ?: error("Print service is unavailable on this device")

        val safeJobName = jobTitle.trim().ifBlank { "Ex.plorer Document" }
        val adapter = PdfFilePrintDocumentAdapter(
            documentName = safeJobName,
            pdfFile = pdfFile,
            deleteOnFinish = deleteAfterPrint
        )
        printManager.print(safeJobName, adapter, PrintAttributes.Builder().build())
        Unit
    }.onFailure {
        if (deleteAfterPrint) runCatching { pdfFile.delete() }
    }

    /**
     * Copies a [NodeRef] PDF (local, SAF, MediaItem, or archive entry) to a printable staging file
     * if needed and launches Android's print dialog on the main thread.
     */
    suspend fun printPdfNode(
        context: Context,
        engine: FileSystemEngine,
        title: String,
        nodeRef: NodeRef
    ): Result<Unit> {
        val prepared = withContext(Dispatchers.IO) {
            runCatching {
                if (nodeRef is NodeRef.LocalFile) {
                    val direct = File(nodeRef.path)
                    if (direct.exists() && direct.canRead() && direct.length() > 0L) {
                        return@runCatching direct to false
                    }
                }
                val tempPdf = createTempPrintPdfFile(context, title)
                val copied = engine.openInputStream(nodeRef)?.use { input ->
                    FileOutputStream(tempPdf).use { out ->
                        input.copyTo(out, bufferSize = 32 * 1024)
                    }
                    true
                } ?: false
                if (!copied || tempPdf.length() <= 0L) {
                    runCatching { tempPdf.delete() }
                    error("Unable to read PDF document for printing")
                }
                tempPdf to true
            }
        }
        val (file, shouldDelete) = prepared.getOrElse { return Result.failure(it) }
        return withContext(Dispatchers.Main) {
            printPdfFile(context, title, file, deleteAfterPrint = shouldDelete)
        }
    }

    /**
     * Renders an already-parsed (and possibly edited) Office document to a temporary multi-page
     * PDF on a background thread and launches Android's print dialog.
     */
    suspend fun printOfficeDocument(
        context: Context,
        title: String,
        document: ParsedOfficeDocument
    ): Result<Unit> {
        val tempPdf = withContext(Dispatchers.IO) {
            runCatching {
                val out = createTempPrintPdfFile(context, title)
                try {
                    OfficePdfExporter.renderOfficeDocumentToFile(document, out)
                    out
                } catch (t: Throwable) {
                    runCatching { out.delete() }
                    throw t
                }
            }
        }.getOrElse { return Result.failure(it) }

        return withContext(Dispatchers.Main) {
            printPdfFile(context, title, tempPdf, deleteAfterPrint = true)
        }
    }

    /**
     * Renders plain text / markdown / code / CSV / HTML / JSON documents into a clean paginated
     * A4 PDF with headers and page numbers, then launches Android's print dialog.
     */
    suspend fun printTextContent(
        context: Context,
        title: String,
        text: String
    ): Result<Unit> {
        val tempPdf = withContext(Dispatchers.IO) {
            runCatching {
                val out = createTempPrintPdfFile(context, title)
                try {
                    renderTextToPdfFile(title = title, text = text, outputFile = out)
                    out
                } catch (t: Throwable) {
                    runCatching { out.delete() }
                    throw t
                }
            }
        }.getOrElse { return Result.failure(it) }

        return withContext(Dispatchers.Main) {
            printPdfFile(context, title, tempPdf, deleteAfterPrint = true)
        }
    }

    /**
     * Auto-dispatches printing for any printable document [NodeRef] (PDF, Word/Excel/PowerPoint/RTF,
     * or Text/Code/Markup) straight from the file browser context menu.
     */
    suspend fun printDocumentNode(
        context: Context,
        engine: FileSystemEngine,
        ops: FileOperationsHelper,
        title: String,
        nodeRef: NodeRef,
        mimeType: String
    ): Result<Unit> {
        val resolvedMime = mimeType.ifBlank { Formatters.guessMimeType(title) }
        return when {
            Formatters.isPdfName(title, resolvedMime) -> {
                printPdfNode(context, engine, title, nodeRef)
            }
            Formatters.isOfficeDocumentName(title, resolvedMime) -> {
                val parsed = withContext(Dispatchers.IO) {
                    OfficeDocumentParser.parseFromNode(context, engine, title, nodeRef, resolvedMime)
                }
                val doc = parsed.getOrElse { return Result.failure(it) }
                printOfficeDocument(context, title, doc)
            }
            Formatters.isTextName(title, resolvedMime) -> {
                val content = withContext(Dispatchers.IO) {
                    ops.readTextContentWithInfo(nodeRef).first
                }
                printTextContent(context, title, content)
            }
            else -> Result.failure(IllegalArgumentException("Printing is supported for document files (PDF, Office, and text)."))
        }
    }

    private fun createTempPrintPdfFile(context: Context, title: String): File {
        val dir = File(context.cacheDir, "print_jobs").apply { mkdirs() }
        // Clean stale temp print jobs older than 1 hour
        val cutoff = System.currentTimeMillis() - 60L * 60L * 1000L
        dir.listFiles()?.forEach { old ->
            if (old.isFile && old.lastModified() < cutoff) runCatching { old.delete() }
        }
        val cleanBase = title.substringBeforeLast('.')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .take(40)
            .ifBlank { "document" }
        return File(dir, "${cleanBase}_${System.currentTimeMillis()}.pdf")
    }

    internal fun renderTextToPdfFile(
        title: String,
        text: String,
        outputFile: File
    ) {
        val pageW = 595 // A4 width in PostScript points (72 dpi)
        val pageH = 842 // A4 height in PostScript points
        val marginX = 44f
        val marginTop = 52f
        val marginBottom = 46f
        val contentW = pageW - marginX * 2f

        val ext = title.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val useMonospace = ext in setOf(
            "kt", "kts", "java", "py", "js", "ts", "tsx", "jsx", "c", "cpp", "h", "hpp",
            "rs", "go", "sh", "bash", "json", "xml", "yaml", "yml", "toml", "ini", "cfg",
            "conf", "log", "properties", "gradle", "sql", "csv", "css", "html", "htm"
        )

        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 11.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = Color.rgb(30, 41, 59)
        }
        val dividerPaint = Paint().apply {
            color = Color.rgb(203, 213, 225)
            strokeWidth = 0.8f
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = if (useMonospace) 9.5f else 11f
            typeface = if (useMonospace) Typeface.MONOSPACE else Typeface.DEFAULT
            color = Color.rgb(20, 24, 30)
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9f
            color = Color.rgb(100, 116, 139)
        }

        val lineHeight = bodyPaint.textSize * 1.48f
        val normalizedText = text.replace("\r\n", "\n").replace("\r", "\n").replace("\t", "    ")
        val wrappedLines = ArrayList<String>(256)
        for (rawLine in normalizedText.split('\n')) {
            if (rawLine.isEmpty()) {
                wrappedLines.add("")
                continue
            }
            var start = 0
            while (start < rawLine.length) {
                val count = bodyPaint.breakText(rawLine, start, rawLine.length, true, contentW, null)
                    .coerceAtLeast(1)
                var end = start + count
                if (end < rawLine.length && !useMonospace) {
                    val lastSpace = rawLine.lastIndexOf(' ', end - 1)
                    if (lastSpace > start + count / 2) {
                        end = lastSpace + 1
                    }
                }
                wrappedLines.add(rawLine.substring(start, end).trimEnd())
                start = end
            }
        }
        if (wrappedLines.isEmpty()) {
            wrappedLines.add("")
        }

        val bodyStartY = marginTop + 20f
        val maxBodyY = pageH - marginBottom
        val linesPerPage = ((maxBodyY - bodyStartY) / lineHeight).toInt().coerceAtLeast(1)
        val totalPages = ((wrappedLines.size + linesPerPage - 1) / linesPerPage).coerceAtLeast(1)

        val pdfDoc = PdfDocument()
        try {
            for (pageIdx in 0 until totalPages) {
                val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, pageIdx + 1).create()
                val page = pdfDoc.startPage(pageInfo)
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)

                // Title header
                canvas.drawText(title.take(72), marginX, marginTop - 8f, headerPaint)
                canvas.drawLine(marginX, marginTop, pageW - marginX, marginTop, dividerPaint)

                // Body lines
                var y = bodyStartY
                val from = pageIdx * linesPerPage
                val to = minOf(from + linesPerPage, wrappedLines.size)
                for (i in from until to) {
                    canvas.drawText(wrappedLines[i], marginX, y, bodyPaint)
                    y += lineHeight
                }

                // Footer page counter
                val footer = "Page ${pageIdx + 1} of $totalPages"
                val footerW = footerPaint.measureText(footer)
                canvas.drawText(footer, pageW - marginX - footerW, pageH - 22f, footerPaint)

                pdfDoc.finishPage(page)
            }
            FileOutputStream(outputFile).use { fos -> pdfDoc.writeTo(fos) }
        } finally {
            pdfDoc.close()
        }
        require(outputFile.length() > 0L) { "Generated print PDF was empty" }
    }

    private class PdfFilePrintDocumentAdapter(
        private val documentName: String,
        private val pdfFile: File,
        private val deleteOnFinish: Boolean
    ) : PrintDocumentAdapter() {

        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback,
            extras: Bundle?
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback.onLayoutCancelled()
                return
            }
            if (!pdfFile.exists() || !pdfFile.canRead()) {
                callback.onLayoutFailed("Document file is no longer available")
                return
            }
            val info = PrintDocumentInfo.Builder(documentName)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                .build()
            callback.onLayoutFinished(info, true)
        }

        override fun onWrite(
            pages: Array<out PageRange>,
            destination: ParcelFileDescriptor,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback.onWriteCancelled()
                return
            }
            try {
                FileInputStream(pdfFile).use { input ->
                    FileOutputStream(destination.fileDescriptor).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            if (cancellationSignal?.isCanceled == true) {
                                callback.onWriteCancelled()
                                return
                            }
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                }
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                callback.onWriteFailed(e.message ?: "Failed to send document to printer")
            }
        }

        override fun onFinish() {
            super.onFinish()
            if (deleteOnFinish) {
                runCatching { pdfFile.delete() }
            }
        }
    }
}
