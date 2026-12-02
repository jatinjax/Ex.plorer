package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.example.model.NodeRef
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

enum class PdfToolMode {
    VIEW,
    EDIT_TEXT,
    PEN,
    HIGHLIGHT,
    UNDERLINE,
    STRIKETHROUGH,
    TEXT_NOTE,
    FREE_TEXT,
    SIGNATURE,
    STAMP,
    SHAPE_RECT,
    SHAPE_ARROW,
    REDACT,
    WHITEOUT,
    ERASER
}

enum class PdfTextAlign {
    LEFT,
    CENTER,
    RIGHT
}

enum class PdfShapeType {
    UNDERLINE,
    STRIKETHROUGH,
    RECTANGLE,
    ARROW,
    REDACT_BLACK,
    WHITEOUT
}

data class PdfNormPoint(
    val x: Float,
    val y: Float
)

data class PdfStrokeAnnotation(
    val points: List<PdfNormPoint>,
    val colorArgb: Int,
    val widthRatio: Float = 0.005f,
    val isHighlight: Boolean = false
)

data class PdfTextAnnotation(
    val id: String,
    val x: Float,
    val y: Float,
    val text: String,
    val colorArgb: Int,
    val sizeRatio: Float = 0.028f,
    val isFreeText: Boolean = false
)

data class PdfShapeAnnotation(
    val id: String,
    val type: PdfShapeType,
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    val colorArgb: Int,
    val strokeWidthRatio: Float = 0.005f
)

data class PdfStampAnnotation(
    val id: String,
    val label: String,
    val x: Float,
    val y: Float,
    val colorArgb: Int,
    val includeDate: Boolean = true
)

data class PdfSignatureAnnotation(
    val id: String,
    val strokes: List<List<PdfNormPoint>>, // normalized 0..1 inside the signature box
    val x: Float, // center X on page (0..1)
    val y: Float, // center Y on page (0..1)
    val widthRatio: Float = 0.28f,
    val heightRatio: Float = 0.11f,
    val colorArgb: Int = Color.rgb(16, 42, 114)
)

data class PdfPageTransform(
    val pageId: String,
    val sourcePageIndex: Int?, // null = newly inserted blank page
    val rotationDegrees: Int = 0,
    val aspectRatio: Float = 0.707f
) {
    fun rotatedAspectRatio(): Float = aspectRatio.coerceIn(0.35f, 2.5f)
}

data class PdfEditTextBlock(
    val id: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val text: String,
    val colorArgb: Int = Color.rgb(24, 24, 27),
    val bgColorArgb: Int = Color.WHITE,
    val coverBackground: Boolean = true,
    val fontSizeRatio: Float = 0.022f,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val align: PdfTextAlign = PdfTextAlign.LEFT
)

data class PdfPageOverlayEdits(
    val strokes: List<PdfStrokeAnnotation> = emptyList(),
    val notes: List<PdfTextAnnotation> = emptyList(),
    val shapes: List<PdfShapeAnnotation> = emptyList(),
    val stamps: List<PdfStampAnnotation> = emptyList(),
    val signatures: List<PdfSignatureAnnotation> = emptyList(),
    val editTextBlocks: List<PdfEditTextBlock> = emptyList()
) {
    fun isEmpty(): Boolean =
        strokes.isEmpty() && notes.isEmpty() && shapes.isEmpty() &&
            stamps.isEmpty() && signatures.isEmpty() && editTextBlocks.isEmpty()
}

data class SavedPdfResult(
    val title: String,
    val nodeRef: NodeRef,
    val createdNewCopy: Boolean
)

object PdfEditorHelper {

    fun renderEditedPdfToFile(
        context: Context,
        engine: FileSystemEngine,
        originalRef: NodeRef,
        pageOps: List<PdfPageTransform>,
        pageEdits: Map<String, PdfPageOverlayEdits>,
        outputFile: File,
        beforeRender: () -> Unit = {}
    ): Result<File> = runCatching {
        require(pageOps.isNotEmpty()) { "PDF must contain at least one page." }

        val stageSrc = File(context.cacheDir, "pdf_edit_src_${System.currentTimeMillis()}.pdf")
        var srcPfd: ParcelFileDescriptor? = null
        var srcRenderer: PdfRenderer? = null

        try {
            val hasSourcePages = pageOps.any { it.sourcePageIndex != null }
            if (hasSourcePages) {
                val copiedSrc = copySourcePdfToFile(engine, originalRef, stageSrc)
                require(copiedSrc && stageSrc.length() > 0L) { "Unable to read source PDF" }
                srcPfd = ParcelFileDescriptor.open(stageSrc, ParcelFileDescriptor.MODE_READ_ONLY)
                srcRenderer = PdfRenderer(srcPfd)
            }

            beforeRender()

            val pdfDoc = PdfDocument()
            try {
                pageOps.forEachIndexed { outIdx, op ->
                    val overlays = pageEdits[op.pageId]
                    val srcIdx = op.sourcePageIndex
                    if (srcIdx != null && srcRenderer != null && srcIdx in 0 until srcRenderer.pageCount) {
                        srcRenderer.openPage(srcIdx).use { srcPage ->
                            val rawW = srcPage.width.coerceAtLeast(100)
                            val rawH = srcPage.height.coerceAtLeast(100)
                            val rot = ((op.rotationDegrees % 360) + 360) % 360
                            val swapped = rot == 90 || rot == 270
                            val outW = if (swapped) rawH else rawW
                            val outH = if (swapped) rawW else rawH

                            // Render source page at 2x resolution capped to avoid OOM
                            val scale = (1600f / maxOf(rawW, rawH)).coerceIn(1.0f, 2.2f)
                            val bmpW = (rawW * scale).roundToInt().coerceIn(200, 2200)
                            val bmpH = (rawH * scale).roundToInt().coerceIn(200, 2200)
                            val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                            Canvas(bmp).drawColor(Color.WHITE)
                            srcPage.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)

                            val pageInfo = PdfDocument.PageInfo.Builder(outW, outH, outIdx + 1).create()
                            val outPage = pdfDoc.startPage(pageInfo)
                            val canvas = outPage.canvas
                            canvas.drawColor(Color.WHITE)

                            val m = Matrix().apply {
                                postTranslate(-bmpW / 2f, -bmpH / 2f)
                                if (rot != 0) postRotate(rot.toFloat())
                                val targetScaleX = outW.toFloat() / (if (swapped) bmpH else bmpW).toFloat()
                                val targetScaleY = outH.toFloat() / (if (swapped) bmpW else bmpH).toFloat()
                                postScale(targetScaleX, targetScaleY)
                                postTranslate(outW / 2f, outH / 2f)
                            }
                            canvas.drawBitmap(bmp, m, Paint(Paint.FILTER_BITMAP_FLAG))
                            bmp.recycle()

                            if (overlays != null) {
                                drawOverlaysOnPdfCanvas(canvas, outW.toFloat(), outH.toFloat(), overlays)
                            }
                            pdfDoc.finishPage(outPage)
                        }
                    } else {
                        // Inserted blank A4 page (595 x 842 pt)
                        val outW = 595
                        val outH = 842
                        val pageInfo = PdfDocument.PageInfo.Builder(outW, outH, outIdx + 1).create()
                        val outPage = pdfDoc.startPage(pageInfo)
                        outPage.canvas.drawColor(Color.WHITE)
                        if (overlays != null) {
                            drawOverlaysOnPdfCanvas(outPage.canvas, outW.toFloat(), outH.toFloat(), overlays)
                        }
                        pdfDoc.finishPage(outPage)
                    }
                }

                FileOutputStream(outputFile).use { fos ->
                    pdfDoc.writeTo(fos)
                }
            } finally {
                pdfDoc.close()
            }

            require(outputFile.length() > 0L) { "Generated PDF output was empty" }
            outputFile
        } finally {
            runCatching { srcRenderer?.close() }
            runCatching { srcPfd?.close() }
            runCatching { stageSrc.delete() }
        }
    }

    fun saveEditedPdf(
        context: Context,
        engine: FileSystemEngine,
        originalRef: NodeRef,
        originalTitle: String,
        pageOps: List<PdfPageTransform>,
        pageEdits: Map<String, PdfPageOverlayEdits>,
        saveAsCopy: Boolean = false,
        beforeOverwriteOriginal: () -> Unit = {}
    ): Result<SavedPdfResult> = runCatching {
        val stageOut = File(context.cacheDir, "pdf_edit_out_${System.currentTimeMillis()}.pdf")
        try {
            renderEditedPdfToFile(
                context = context,
                engine = engine,
                originalRef = originalRef,
                pageOps = pageOps,
                pageEdits = pageEdits,
                outputFile = stageOut,
                beforeRender = beforeOverwriteOriginal
            ).getOrThrow()
            writePdfResultToDestination(engine, originalRef, originalTitle, stageOut, saveAsCopy)
        } finally {
            runCatching { stageOut.delete() }
        }
    }

    private fun drawOverlaysOnPdfCanvas(
        canvas: Canvas,
        width: Float,
        height: Float,
        edits: PdfPageOverlayEdits
    ) {
        // 1. Redaction / Whiteout / Geometric Shapes & Markup lines
        edits.shapes.forEach { shape ->
            val sx = shape.startX * width
            val sy = shape.startY * height
            val ex = shape.endX * width
            val ey = shape.endY * height
            val strokePx = (shape.strokeWidthRatio * width).coerceAtLeast(2f)
            when (shape.type) {
                PdfShapeType.REDACT_BLACK -> {
                    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.BLACK
                        style = Paint.Style.FILL
                    }
                    canvas.drawRect(min(sx, ex), min(sy, ey), max(sx, ex), max(sy, ey), fillPaint)
                }
                PdfShapeType.WHITEOUT -> {
                    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.WHITE
                        style = Paint.Style.FILL
                    }
                    canvas.drawRect(min(sx, ex), min(sy, ey), max(sx, ex), max(sy, ey), fillPaint)
                }
                PdfShapeType.RECTANGLE -> {
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = shape.colorArgb
                        style = Paint.Style.STROKE
                        strokeWidth = strokePx
                    }
                    canvas.drawRect(min(sx, ex), min(sy, ey), max(sx, ex), max(sy, ey), paint)
                }
                PdfShapeType.UNDERLINE, PdfShapeType.STRIKETHROUGH -> {
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = shape.colorArgb
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                        strokeWidth = strokePx.coerceAtLeast(2.4f)
                    }
                    val lineY = (sy + ey) / 2f
                    canvas.drawLine(sx, lineY, ex, lineY, paint)
                }
                PdfShapeType.ARROW -> {
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = shape.colorArgb
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                        strokeJoin = Paint.Join.ROUND
                        strokeWidth = strokePx
                    }
                    canvas.drawLine(sx, sy, ex, ey, paint)
                    val angle = atan2((ey - sy).toDouble(), (ex - sx).toDouble())
                    val headLen = (strokePx * 4.5f).coerceIn(10f, 28f)
                    val a1 = angle - Math.PI / 6.0
                    val a2 = angle + Math.PI / 6.0
                    canvas.drawLine(ex, ey, ex - (headLen * cos(a1)).toFloat(), ey - (headLen * sin(a1)).toFloat(), paint)
                    canvas.drawLine(ex, ey, ex - (headLen * cos(a2)).toFloat(), ey - (headLen * sin(a2)).toFloat(), paint)
                }
            }
        }

        // 2. Freehand Ink & Highlighter Strokes
        edits.strokes.forEach { stroke ->
            if (stroke.points.isEmpty()) return@forEach
            val baseColor = stroke.colorArgb
            val finalColor = if (stroke.isHighlight) {
                Color.argb(96, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
            } else {
                baseColor
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = finalColor
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                strokeWidth = (stroke.widthRatio * width).coerceAtLeast(2f)
            }
            if (stroke.points.size == 1) {
                val p = stroke.points.first()
                canvas.drawPoint(p.x * width, p.y * height, paint)
            } else {
                val path = Path()
                val p0 = stroke.points.first()
                path.moveTo(p0.x * width, p0.y * height)
                for (i in 1 until stroke.points.size) {
                    val p = stroke.points[i]
                    path.lineTo(p.x * width, p.y * height)
                }
                canvas.drawPath(path, paint)
            }
        }

        // 3. Vector Fill & Sign Signatures
        edits.signatures.forEach { sig ->
            val boxW = sig.widthRatio * width
            val boxH = sig.heightRatio * height
            val left = (sig.x * width - boxW / 2f).coerceIn(4f, (width - boxW - 4f).coerceAtLeast(4f))
            val top = (sig.y * height - boxH / 2f).coerceIn(4f, (height - boxH - 4f).coerceAtLeast(4f))
            val sigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = sig.colorArgb
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                strokeWidth = (width * 0.0045f).coerceIn(1.8f, 4.5f)
            }
            sig.strokes.forEach { pts ->
                if (pts.isEmpty()) return@forEach
                if (pts.size == 1) {
                    canvas.drawPoint(left + pts[0].x * boxW, top + pts[0].y * boxH, sigPaint)
                } else {
                    val path = Path()
                    path.moveTo(left + pts[0].x * boxW, top + pts[0].y * boxH)
                    for (i in 1 until pts.size) {
                        path.lineTo(left + pts[i].x * boxW, top + pts[i].y * boxH)
                    }
                    canvas.drawPath(path, sigPaint)
                }
            }
        }

        // 4. Acrobat Stamps (APPROVED / CONFIDENTIAL / DRAFT / SIGNED / etc.)
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        edits.stamps.forEach { stamp ->
            val labelText = stamp.label.uppercase(Locale.US)
            val mainSize = (width * 0.032f).coerceIn(13f, 34f)
            val dateSize = (mainSize * 0.48f).coerceIn(8f, 16f)
            val mainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = stamp.colorArgb
                textSize = mainSize
                isFakeBoldText = true
                letterSpacing = 0.08f
            }
            val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = stamp.colorArgb
                textSize = dateSize
            }
            val mainW = mainPaint.measureText(labelText)
            val dateW = if (stamp.includeDate) datePaint.measureText(todayStr) else 0f
            val contentW = max(mainW, dateW)
            val padX = mainSize * 0.7f
            val padY = mainSize * 0.45f
            val totalH = mainSize + (if (stamp.includeDate) dateSize * 1.35f else 0f) + padY * 2f
            val totalW = contentW + padX * 2f
            val cx = (stamp.x * width).coerceIn(totalW / 2f + 6f, (width - totalW / 2f - 6f).coerceAtLeast(totalW / 2f + 6f))
            val cy = (stamp.y * height).coerceIn(totalH / 2f + 6f, (height - totalH / 2f - 6f).coerceAtLeast(totalH / 2f + 6f))

            canvas.save()
            canvas.rotate(-7f, cx, cy)
            val rect = RectF(cx - totalW / 2f, cy - totalH / 2f, cx + totalW / 2f, cy + totalH / 2f)
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(26, Color.red(stamp.colorArgb), Color.green(stamp.colorArgb), Color.blue(stamp.colorArgb))
                style = Paint.Style.FILL
            }
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = stamp.colorArgb
                style = Paint.Style.STROKE
                strokeWidth = 2.6f
            }
            canvas.drawRoundRect(rect, 8f, 8f, bgPaint)
            canvas.drawRoundRect(rect, 8f, 8f, borderPaint)
            val innerRect = RectF(rect.left + 4f, rect.top + 4f, rect.right - 4f, rect.bottom - 4f)
            borderPaint.strokeWidth = 1.0f
            canvas.drawRoundRect(innerRect, 5f, 5f, borderPaint)

            val mainBaseline = rect.top + padY + mainSize * 0.85f
            canvas.drawText(labelText, cx - mainW / 2f, mainBaseline, mainPaint)
            if (stamp.includeDate) {
                canvas.drawText(todayStr, cx - dateW / 2f, mainBaseline + dateSize * 1.25f, datePaint)
            }
            canvas.restore()
        }

        // 5. Free Text (Fill & Sign Typewriter) & Sticky Notes
        edits.notes.forEach { note ->
            val lines = note.text.split('\n').filter { it.isNotBlank() }
            if (lines.isEmpty()) return@forEach
            val textSizePx = (note.sizeRatio * width).coerceIn(11f, 44f)
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = note.colorArgb
                textSize = textSizePx
                isFakeBoldText = !note.isFreeText
            }
            val maxLineW = lines.maxOf { textPaint.measureText(it) }
            val lineH = textSizePx * 1.25f
            val pad = textSizePx * 0.45f
            val xPx = (note.x * width).coerceIn(pad, (width - maxLineW - pad * 2f).coerceAtLeast(pad))
            val yPx = (note.y * height).coerceIn(textSizePx + pad, (height - lineH * lines.size - pad).coerceAtLeast(textSizePx))

            if (!note.isFreeText) {
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(225, 255, 253, 232)
                    style = Paint.Style.FILL
                }
                val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = note.colorArgb
                    style = Paint.Style.STROKE
                    strokeWidth = 1.5f
                }
                val rect = RectF(
                    xPx - pad,
                    yPx - textSizePx - pad * 0.5f,
                    xPx + maxLineW + pad,
                    yPx + (lines.size - 1) * lineH + pad * 0.9f
                )
                canvas.drawRoundRect(rect, 6f, 6f, bgPaint)
                canvas.drawRoundRect(rect, 6f, 6f, borderPaint)
            }
            lines.forEachIndexed { idx, line ->
                canvas.drawText(line, xPx, yPx + idx * lineH, textPaint)
            }
        }

        // 6. Acrobat In-Place Edited Text Blocks (opaque background cover + formatted wrapped text)
        edits.editTextBlocks.forEach { block ->
            val left = (block.x * width).coerceIn(0f, width - 4f)
            val top = (block.y * height).coerceIn(0f, height - 4f)
            val boxW = (block.width * width).coerceIn(24f, width - left)
            val boxH = (block.height * height).coerceIn(14f, height - top)

            if (block.coverBackground) {
                val coverPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = block.bgColorArgb
                    style = Paint.Style.FILL
                }
                canvas.drawRect(left - 1f, top - 1f, left + boxW + 1f, top + boxH + 1f, coverPaint)
            }

            if (block.text.isNotBlank()) {
                val textSizePx = (block.fontSizeRatio * width).coerceIn(8f, 54f)
                val tfStyle = when {
                    block.bold && block.italic -> android.graphics.Typeface.BOLD_ITALIC
                    block.bold -> android.graphics.Typeface.BOLD
                    block.italic -> android.graphics.Typeface.ITALIC
                    else -> android.graphics.Typeface.NORMAL
                }
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = block.colorArgb
                    textSize = textSizePx
                    typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, tfStyle)
                }
                val padX = (textSizePx * 0.15f).coerceIn(1f, 6f)
                val availW = (boxW - padX * 2f).coerceAtLeast(textSizePx)
                val wrappedLines = wrapPdfTextLines(block.text, paint, availW)
                val lineH = textSizePx * 1.24f
                var baselineY = top + textSizePx * 0.95f
                wrappedLines.forEach { line ->
                    val lineW = paint.measureText(line)
                    val drawX = when (block.align) {
                        PdfTextAlign.LEFT -> left + padX
                        PdfTextAlign.CENTER -> left + (boxW - lineW) / 2f
                        PdfTextAlign.RIGHT -> left + boxW - padX - lineW
                    }
                    canvas.drawText(line, drawX, baselineY, paint)
                    baselineY += lineH
                }
            }
        }
    }

    private fun wrapPdfTextLines(text: String, paint: Paint, maxWidthPx: Float): List<String> {
        val out = mutableListOf<String>()
        for (rawPara in text.split('\n')) {
            if (rawPara.isEmpty()) {
                out.add("")
                continue
            }
            val words = rawPara.split(' ')
            var cur = StringBuilder()
            for (w in words) {
                val candidate = if (cur.isEmpty()) w else "$cur $w"
                if (paint.measureText(candidate) <= maxWidthPx || cur.isEmpty()) {
                    cur = StringBuilder(candidate)
                } else {
                    out.add(cur.toString())
                    cur = StringBuilder(w)
                }
            }
            if (cur.isNotEmpty()) out.add(cur.toString())
        }
        return out
    }

    private fun copySourcePdfToFile(
        engine: FileSystemEngine,
        nodeRef: NodeRef,
        dest: File
    ): Boolean {
        return when (nodeRef) {
            is NodeRef.ZipArchive -> when {
                engine.isRarArchiveRef(nodeRef.archiveRef) -> RarTreeHelper.extractEntryToFile(
                    openArchiveStream = { engine.openInputStream(nodeRef.archiveRef) },
                    targetEntryPath = nodeRef.entryPath,
                    destFile = dest,
                    localFileHint = engine.localFileHint(nodeRef.archiveRef)
                )
                engine.is7zArchiveRef(nodeRef.archiveRef) -> SevenZipTreeHelper.extractEntryToFile(
                    openArchiveStream = { engine.openInputStream(nodeRef.archiveRef) },
                    targetEntryPath = nodeRef.entryPath,
                    destFile = dest,
                    localFileHint = engine.localFileHint(nodeRef.archiveRef)
                )
                else -> ZipTreeHelper.extractEntryToFile(
                    openArchiveStream = { engine.openInputStream(nodeRef.archiveRef) },
                    targetEntryPath = nodeRef.entryPath,
                    destFile = dest
                )
            }
            else -> engine.openInputStream(nodeRef)?.use { inp ->
                dest.outputStream().use { out -> inp.copyTo(out) }
                true
            } ?: false
        }
    }

    private fun writePdfResultToDestination(
        engine: FileSystemEngine,
        originalRef: NodeRef,
        originalTitle: String,
        stageOut: File,
        saveAsCopy: Boolean
    ): SavedPdfResult {
        return when (originalRef) {
            is NodeRef.LocalFile -> {
                val orig = File(originalRef.path)
                val parent = orig.parentFile ?: engine.appFilesDir
                if (!parent.exists()) parent.mkdirs()
                val target = if (!saveAsCopy) orig else {
                    val base = orig.name.substringBeforeLast('.').ifBlank { "document" }
                    uniquePdfFile(parent, "${base}_edited.pdf")
                }
                FileInputStream(stageOut).use { inp ->
                    FileOutputStream(target, false).use { out -> inp.copyTo(out) }
                }
                SavedPdfResult(
                    title = target.name,
                    nodeRef = NodeRef.LocalFile(target.absolutePath),
                    createdNewCopy = saveAsCopy
                )
            }

            is NodeRef.SafDoc -> {
                if (!saveAsCopy) {
                    val out = engine.openOutputStream(originalRef)
                        ?: throw IllegalStateException("Cannot write PDF to linked folder")
                    FileInputStream(stageOut).use { inp -> out.use { inp.copyTo(it) } }
                    SavedPdfResult(originalTitle, originalRef, createdNewCopy = false)
                } else {
                    val base = originalTitle.substringBeforeLast('.').ifBlank { "document" }
                    val targetName = "${base}_edited.pdf"
                    val rootDocId = runCatching {
                        engine.safHelper.getRootDocumentId(Uri.parse(originalRef.treeUri))
                    }.getOrNull()
                    val parentDocId = originalRef.documentId.substringBeforeLast('/', rootDocId ?: "")
                    val created = if (parentDocId.isNotBlank()) {
                        engine.safHelper.createFile(originalRef.treeUri, parentDocId, targetName, "application/pdf")
                            ?: rootDocId?.let { engine.safHelper.createFile(originalRef.treeUri, it, targetName, "application/pdf") }
                    } else null
                    if (created != null) {
                        val newRef = NodeRef.SafDoc(created.treeUri, created.documentId, created.name, false, "application/pdf")
                        val out = engine.openOutputStream(newRef)
                            ?: throw IllegalStateException("Cannot open created PDF copy")
                        FileInputStream(stageOut).use { inp -> out.use { inp.copyTo(it) } }
                        SavedPdfResult(created.name, newRef, createdNewCopy = true)
                    } else {
                        val fallbackDir = engine.getPrimarySharedStorageDir().takeIf { it.canWrite() } ?: engine.appFilesDir
                        val target = uniquePdfFile(fallbackDir, targetName)
                        FileInputStream(stageOut).use { inp ->
                            FileOutputStream(target, false).use { out -> inp.copyTo(out) }
                        }
                        SavedPdfResult(target.name, NodeRef.LocalFile(target.absolutePath), createdNewCopy = true)
                    }
                }
            }

            else -> {
                val base = originalTitle.substringBeforeLast('.').ifBlank { "document" }
                val fallbackDir = engine.getPrimarySharedStorageDir().takeIf { it.canWrite() } ?: engine.appFilesDir
                val target = uniquePdfFile(fallbackDir, "${base}_edited.pdf")
                FileInputStream(stageOut).use { inp ->
                    FileOutputStream(target, false).use { out -> inp.copyTo(out) }
                }
                SavedPdfResult(target.name, NodeRef.LocalFile(target.absolutePath), createdNewCopy = true)
            }
        }
    }

    private fun uniquePdfFile(dir: File, desiredName: String): File {
        var candidate = File(dir, desiredName)
        if (!candidate.exists()) return candidate
        val base = desiredName.substringBeforeLast('.', desiredName)
        var idx = 1
        while (candidate.exists()) {
            candidate = File(dir, "$base ($idx).pdf")
            idx++
        }
        return candidate
    }
}
