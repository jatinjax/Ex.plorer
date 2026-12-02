package com.example.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import com.example.ui.theme.bottomAndImeSafeInsets
import com.example.ui.theme.bottomBarSafeInsets
import com.example.ui.theme.topBarSafeInsets
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Approval
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowOutward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.HideSource
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FileSystemEngine
import com.example.data.PdfDetectedTextBlock
import com.example.data.PdfEditTextBlock
import com.example.data.PdfEditorHelper
import com.example.data.PdfNormPoint
import com.example.data.PdfPageOverlayEdits
import com.example.data.PdfPageTransform
import com.example.data.PdfShapeAnnotation
import com.example.data.PdfShapeType
import com.example.data.PdfSignatureAnnotation
import com.example.data.PdfStampAnnotation
import com.example.data.PdfStrokeAnnotation
import com.example.data.PdfTextAlign
import com.example.data.PdfTextAnnotation
import com.example.data.PdfTextExtractor
import com.example.data.PdfToolMode
import com.example.data.RarTreeHelper
import com.example.data.SavedPdfResult
import com.example.data.SevenZipTreeHelper
import com.example.data.ZipTreeHelper
import com.example.model.NodeRef
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private class PdfSession(
    val renderer: PdfRenderer,
    val pfd: ParcelFileDescriptor,
    val tempFile: File?,
    val pageRatios: List<Float>,
    val detectedTextByPage: Map<Int, List<PdfDetectedTextBlock>> = emptyMap()
) {
    val pageCount: Int = renderer.pageCount
    val mutex = Mutex()
    @Volatile
    var isClosed: Boolean = false

    suspend fun closeSafely() {
        isClosed = true
        mutex.withLock {
            runCatching { renderer.close() }
            runCatching { pfd.close() }
            runCatching { tempFile?.delete() }
        }
    }

    fun close() {
        isClosed = true
        runCatching { renderer.close() }
        runCatching { pfd.close() }
        runCatching { tempFile?.delete() }
    }
}

private fun readBytesCapped(input: java.io.InputStream, maxBytes: Int = 16 * 1024 * 1024): ByteArray? {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    var total = 0
    while (true) {
        val n = input.read(buf)
        if (n <= 0) break
        total += n
        if (total > maxBytes) return null
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}

private fun openPdfSession(
    context: Context,
    engine: FileSystemEngine,
    nodeRef: NodeRef
): Result<PdfSession> = runCatching {
    var stagedTempFile: File? = null
    val (pfd, renderer) = when (nodeRef) {
        is NodeRef.LocalFile -> {
            val f = File(nodeRef.path)
            require(f.exists() && f.canRead()) { "PDF file cannot be read" }
            val fd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
            val r = try {
                PdfRenderer(fd)
            } catch (t: Throwable) {
                runCatching { fd.close() }
                throw t
            }
            fd to r
        }
        is NodeRef.SafDoc -> {
            val uri = engine.safHelper.buildDocumentUri(nodeRef.treeUri, nodeRef.documentId)
            openRendererOrStage(context, uri, { engine.openInputStream(nodeRef) }) { stagedTempFile = it }
        }
        is NodeRef.MediaItem -> {
            val uri = Uri.parse(nodeRef.contentUri)
            openRendererOrStage(context, uri, { engine.openInputStream(nodeRef) }) { stagedTempFile = it }
        }
        is NodeRef.ZipArchive -> {
            val tmp = File(context.cacheDir, "pdf_preview_${System.currentTimeMillis()}.pdf")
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
            require(ok && tmp.length() > 0L) { "Unable to extract PDF from archive" }
            stagedTempFile = tmp
            val fd = ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY)
            val r = try {
                PdfRenderer(fd)
            } catch (t: Throwable) {
                runCatching { fd.close() }
                runCatching { tmp.delete() }
                throw t
            }
            fd to r
        }
        else -> {
            val tmp = File(context.cacheDir, "pdf_preview_${System.currentTimeMillis()}.pdf")
            val ok = engine.openInputStream(nodeRef)?.use { inp ->
                tmp.outputStream().use { out -> inp.copyTo(out) }
                true
            } ?: false
            require(ok && tmp.length() > 0L) { "Unable to read PDF document" }
            stagedTempFile = tmp
            val fd = ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY)
            val r = try {
                PdfRenderer(fd)
            } catch (t: Throwable) {
                runCatching { fd.close() }
                runCatching { tmp.delete() }
                throw t
            }
            fd to r
        }
    }

    val ratios = buildList(renderer.pageCount) {
        for (i in 0 until renderer.pageCount) {
            renderer.openPage(i).use { page ->
                val w = page.width.coerceAtLeast(1)
                val h = page.height.coerceAtLeast(1)
                add(w.toFloat() / h.toFloat())
            }
        }
    }
    val detectedBlocks = runCatching {
        val directFile = (nodeRef as? NodeRef.LocalFile)?.let { File(it.path) } ?: stagedTempFile
        if (directFile != null && directFile.exists() && directFile.canRead()) {
            PdfTextExtractor.extractAllPagesTextBlocks(directFile)
        } else {
            engine.openInputStream(nodeRef)?.use { inp ->
                readBytesCapped(inp)?.let { PdfTextExtractor.extractAllPagesFromBytes(it) }.orEmpty()
            }.orEmpty()
        }
    }.getOrDefault(emptyMap())
    PdfSession(renderer, pfd, stagedTempFile, ratios, detectedBlocks)
}

private fun openRendererOrStage(
    context: Context,
    uri: Uri,
    fallbackStream: () -> java.io.InputStream?,
    onTempCreated: (File) -> Unit
): Pair<ParcelFileDescriptor, PdfRenderer> {
    val direct = runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
    if (direct != null) {
        val directRenderer = runCatching { PdfRenderer(direct) }.getOrNull()
        if (directRenderer != null) {
            return direct to directRenderer
        }
        runCatching { direct.close() }
    }
    val tmp = File(context.cacheDir, "pdf_uri_${System.currentTimeMillis()}.pdf")
    val ok = fallbackStream()?.use { inp ->
        tmp.outputStream().use { out -> inp.copyTo(out) }
        true
    } ?: false
    require(ok && tmp.length() > 0L) { "Unable to read PDF stream" }
    onTempCreated(tmp)
    val stagedFd = ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY)
    val stagedRenderer = try {
        PdfRenderer(stagedFd)
    } catch (t: Throwable) {
        runCatching { stagedFd.close() }
        runCatching { tmp.delete() }
        throw t
    }
    return stagedFd to stagedRenderer
}

private val PDF_ANNOTATION_COLORS = listOf(
    AndroidColor.rgb(229, 57, 53),   // Red
    AndroidColor.rgb(30, 136, 229),  // Blue
    AndroidColor.rgb(33, 33, 33),    // Ink Black
    AndroidColor.rgb(67, 160, 71),   // Green
    AndroidColor.rgb(253, 216, 53)   // Highlighter Yellow
)

private data class PendingPdfTextDialog(
    val pageId: String,
    val xNorm: Float,
    val yNorm: Float,
    val isFreeText: Boolean,
    val editingExisting: PdfTextAnnotation? = null
)

private data class PendingPdfEditTextDialog(
    val pageId: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val initialText: String,
    val initialFontSizeRatio: Float,
    val sampledBgColorArgb: Int,
    val editingExisting: PdfEditTextBlock? = null
)

@Composable
fun PdfViewerScreen(
    title: String,
    nodeRef: NodeRef,
    engine: FileSystemEngine,
    openInEditMode: Boolean = false,
    onOpenWithExternal: () -> Unit,
    onShare: () -> Unit,
    onSaved: (SavedPdfResult) -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var session by remember { mutableStateOf<PdfSession?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var showJumpDialog by remember { mutableStateOf(false) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    var isEditMode by remember(nodeRef, openInEditMode) { mutableStateOf(openInEditMode) }
    var toolMode by remember { mutableStateOf(PdfToolMode.EDIT_TEXT) }
    var selectedColorArgb by remember { mutableIntStateOf(PDF_ANNOTATION_COLORS[0]) }
    var penWidthRatio by remember { mutableFloatStateOf(0.006f) }
    var hasUnsavedEdits by remember(nodeRef) { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var isPrinting by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }

    // Acrobat Fill & Sign / Stamp / Organize Pages state
    var savedSignatureStrokes by remember { mutableStateOf<List<List<PdfNormPoint>>>(emptyList()) }
    var savedSignatureColorArgb by remember { mutableIntStateOf(AndroidColor.rgb(16, 42, 114)) }
    var showSignatureDialog by remember { mutableStateOf(false) }

    var selectedStampLabel by remember { mutableStateOf(DEFAULT_PDF_STAMPS.first().label) }
    var selectedStampColorArgb by remember { mutableIntStateOf(DEFAULT_PDF_STAMPS.first().colorArgb) }
    var selectedStampIncludeDate by remember { mutableStateOf(true) }
    var showStampDialog by remember { mutableStateOf(false) }

    var showOrganizePagesDialog by remember { mutableStateOf(false) }

    val pageOps = remember(nodeRef, reloadNonce) { mutableStateListOf<PdfPageTransform>() }
    val pageEdits = remember(nodeRef, reloadNonce) { mutableStateMapOf<String, PdfPageOverlayEdits>() }
    val pageUndoStacks = remember(nodeRef, reloadNonce) { mutableStateMapOf<String, List<PdfPageOverlayEdits>>() }
    val pageRedoStacks = remember(nodeRef, reloadNonce) { mutableStateMapOf<String, List<PdfPageOverlayEdits>>() }
    val pageThumbnails = remember(nodeRef, reloadNonce) { mutableStateMapOf<Int, Bitmap>() }
    var pendingTextDialog by remember { mutableStateOf<PendingPdfTextDialog?>(null) }
    var pendingEditTextDialog by remember { mutableStateOf<PendingPdfEditTextDialog?>(null) }

    val canEdit = nodeRef is NodeRef.LocalFile || nodeRef is NodeRef.SafDoc

    fun mutatePageEdits(pageId: String, transform: (PdfPageOverlayEdits) -> PdfPageOverlayEdits) {
        val current = pageEdits[pageId] ?: PdfPageOverlayEdits()
        val updated = transform(current)
        if (updated == current) return
        val undoList = (pageUndoStacks[pageId].orEmpty() + current).takeLast(30)
        pageUndoStacks[pageId] = undoList
        pageRedoStacks[pageId] = emptyList()
        if (updated.isEmpty()) {
            pageEdits.remove(pageId)
        } else {
            pageEdits[pageId] = updated
        }
        hasUnsavedEdits = true
    }

    fun undoActivePage(pageId: String) {
        val stack = pageUndoStacks[pageId].orEmpty()
        if (stack.isEmpty()) return
        val current = pageEdits[pageId] ?: PdfPageOverlayEdits()
        val prev = stack.last()
        pageUndoStacks[pageId] = stack.dropLast(1)
        pageRedoStacks[pageId] = (pageRedoStacks[pageId].orEmpty() + current).takeLast(30)
        if (prev.isEmpty()) pageEdits.remove(pageId) else pageEdits[pageId] = prev
        hasUnsavedEdits = true
    }

    fun redoActivePage(pageId: String) {
        val stack = pageRedoStacks[pageId].orEmpty()
        if (stack.isEmpty()) return
        val current = pageEdits[pageId] ?: PdfPageOverlayEdits()
        val next = stack.last()
        pageRedoStacks[pageId] = stack.dropLast(1)
        pageUndoStacks[pageId] = (pageUndoStacks[pageId].orEmpty() + current).takeLast(30)
        if (next.isEmpty()) pageEdits.remove(pageId) else pageEdits[pageId] = next
        hasUnsavedEdits = true
    }

    fun rotatePageAt(idx: Int) {
        val cur = pageOps.getOrNull(idx) ?: return
        pageOps[idx] = cur.copy(
            rotationDegrees = (cur.rotationDegrees + 90) % 360,
            aspectRatio = (1f / cur.aspectRatio.coerceAtLeast(0.1f)).coerceIn(0.35f, 2.5f)
        )
        pageEdits[cur.pageId]?.let { existing ->
            mutatePageEdits(cur.pageId) {
                existing.copy(
                    strokes = existing.strokes.map { st ->
                        st.copy(points = st.points.map { p -> PdfNormPoint(1f - p.y, p.x) })
                    },
                    notes = existing.notes.map { n ->
                        n.copy(x = 1f - n.y, y = n.x)
                    },
                    shapes = existing.shapes.map { sh ->
                        sh.copy(
                            startX = 1f - sh.startY,
                            startY = sh.startX,
                            endX = 1f - sh.endY,
                            endY = sh.endX
                        )
                    },
                    stamps = existing.stamps.map { st ->
                        st.copy(x = 1f - st.y, y = st.x)
                    },
                    signatures = existing.signatures.map { sg ->
                        sg.copy(x = 1f - sg.y, y = sg.x)
                    },
                    editTextBlocks = existing.editTextBlocks.map { blk ->
                        blk.copy(
                            x = (1f - (blk.y + blk.height)).coerceIn(0f, 0.92f),
                            y = blk.x.coerceIn(0f, 0.92f),
                            width = blk.height.coerceIn(0.05f, 0.95f),
                            height = blk.width.coerceIn(0.03f, 0.95f)
                        )
                    }
                )
            }
        }
        hasUnsavedEdits = true
    }

    fun duplicatePageAt(idx: Int) {
        val cur = pageOps.getOrNull(idx) ?: return
        val copyId = "dup_${UUID.randomUUID().toString().take(8)}"
        val copyOp = cur.copy(pageId = copyId)
        pageOps.add(idx + 1, copyOp)
        pageEdits[cur.pageId]?.let { pageEdits[copyId] = it }
        hasUnsavedEdits = true
        scope.launch { listState.animateScrollToItem(idx + 1) }
    }

    fun movePage(fromIdx: Int, toIdx: Int) {
        if (fromIdx !in pageOps.indices || toIdx !in pageOps.indices || fromIdx == toIdx) return
        val item = pageOps.removeAt(fromIdx)
        pageOps.add(toIdx, item)
        hasUnsavedEdits = true
    }

    fun deletePageAt(idx: Int) {
        if (pageOps.size <= 1 || idx !in pageOps.indices) return
        val removed = pageOps.removeAt(idx)
        pageEdits.remove(removed.pageId)
        pageUndoStacks.remove(removed.pageId)
        pageRedoStacks.remove(removed.pageId)
        hasUnsavedEdits = true
    }

    fun insertBlankPageAfter(idx: Int) {
        val blank = PdfPageTransform(
            pageId = "blank_${UUID.randomUUID().toString().take(8)}",
            sourcePageIndex = null,
            rotationDegrees = 0,
            aspectRatio = 595f / 842f
        )
        val insertPos = (idx + 1).coerceIn(0, pageOps.size)
        pageOps.add(insertPos, blank)
        hasUnsavedEdits = true
        scope.launch { listState.animateScrollToItem(insertPos) }
    }

    fun handleAttemptClose() {
        if (hasUnsavedEdits) {
            showDiscardDialog = true
        } else {
            onClose()
        }
    }

    BackHandler(onBack = ::handleAttemptClose)

    val bitmapCache = remember(nodeRef, reloadNonce) {
        val maxKb = (Runtime.getRuntime().maxMemory() / 1024L / 8L).toInt().coerceIn(12 * 1024, 48 * 1024)
        object : LruCache<String, Bitmap>(maxKb) {
            override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    LaunchedEffect(nodeRef, reloadNonce) {
        isLoading = true
        errorMessage = null
        val prevSession = session
        prevSession?.isClosed = true
        session = null
        if (prevSession != null) {
            withContext(Dispatchers.IO) { prevSession.closeSafely() }
        }
        pageOps.clear()
        pageEdits.clear()
        pageUndoStacks.clear()
        pageRedoStacks.clear()
        pageThumbnails.clear()
        hasUnsavedEdits = false
        val opened = withContext(Dispatchers.IO) {
            openPdfSession(context, engine, nodeRef)
        }
        opened.onSuccess { pdfSession ->
            if (pdfSession.pageCount == 0) {
                withContext(Dispatchers.IO) { pdfSession.closeSafely() }
                errorMessage = "This PDF has no pages."
            } else {
                session = pdfSession
                for (i in 0 until pdfSession.pageCount) {
                    pageOps.add(
                        PdfPageTransform(
                            pageId = "src_${i}_${reloadNonce}",
                            sourcePageIndex = i,
                            rotationDegrees = 0,
                            aspectRatio = pdfSession.pageRatios.getOrElse(i) { 0.707f }
                        )
                    )
                }
            }
        }.onFailure { err ->
            errorMessage = when {
                err is SecurityException -> "This PDF is password-protected and cannot be previewed inline."
                else -> err.message ?: "Unable to render PDF document."
            }
        }
        isLoading = false
    }

    DisposableEffect(Unit) {
        onDispose {
            bitmapCache.evictAll()
            val closing = session
            closing?.isClosed = true
            session = null
            if (closing != null) {
                CoroutineScope(Dispatchers.IO).launch { closing.closeSafely() }
            }
        }
    }

    fun triggerSave(saveAsCopy: Boolean, closeAfter: Boolean = false) {
        if (isSaving || pageOps.isEmpty()) return
        isSaving = true
        val opsSnapshot = pageOps.toList()
        val editsSnapshot = pageEdits.toMap()
        val sessionToClose = if (!saveAsCopy) {
            bitmapCache.evictAll()
            session?.also {
                it.isClosed = true
                session = null
            }
        } else null
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                PdfEditorHelper.saveEditedPdf(
                    context = context,
                    engine = engine,
                    originalRef = nodeRef,
                    originalTitle = title,
                    pageOps = opsSnapshot,
                    pageEdits = editsSnapshot,
                    saveAsCopy = saveAsCopy,
                    beforeOverwriteOriginal = {
                        sessionToClose?.let { s ->
                            runBlocking { s.closeSafely() }
                        }
                    }
                )
            }
            isSaving = false
            res.onSuccess { saved ->
                hasUnsavedEdits = false
                isEditMode = false
                onSaved(saved)
                if (closeAfter) {
                    onClose()
                } else {
                    reloadNonce++
                }
            }.onFailure { err ->
                onShowMessage(err.message ?: "Failed to save PDF")
                reloadNonce++
            }
        }
    }

    fun triggerPrint() {
        if (isPrinting || pageOps.isEmpty()) return
        isPrinting = true
        val edited = hasUnsavedEdits
        val opsSnapshot = pageOps.toList()
        val editsSnapshot = pageEdits.toMap()
        scope.launch {
            val res = if (edited && opsSnapshot.isNotEmpty()) {
                val tempOut = withContext(Dispatchers.IO) {
                    val dir = File(context.cacheDir, "print_jobs").apply { mkdirs() }
                    val file = File(dir, "pdf_print_${System.currentTimeMillis()}.pdf")
                    PdfEditorHelper.renderEditedPdfToFile(
                        context = context,
                        engine = engine,
                        originalRef = nodeRef,
                        pageOps = opsSnapshot,
                        pageEdits = editsSnapshot,
                        outputFile = file
                    )
                }
                tempOut.fold(
                    onSuccess = { rendered ->
                        withContext(Dispatchers.Main) {
                            com.example.data.DocumentPrintHelper.printPdfFile(
                                context = context,
                                jobTitle = title,
                                pdfFile = rendered,
                                deleteAfterPrint = true
                            )
                        }
                    },
                    onFailure = { Result.failure(it) }
                )
            } else {
                com.example.data.DocumentPrintHelper.printPdfNode(
                    context = context,
                    engine = engine,
                    title = title,
                    nodeRef = nodeRef
                )
            }
            isPrinting = false
            res.onFailure { err ->
                onShowMessage(err.message ?: "Unable to print PDF")
            }
        }
    }

    val currentPageIndex by remember {
        derivedStateOf { listState.firstVisibleItemIndex.coerceIn(0, (pageOps.size - 1).coerceAtLeast(0)) }
    }
    val totalPages = pageOps.size

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 4.dp,
                shadowElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .topBarSafeInsets()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = ::handleAttemptClose,
                            modifier = Modifier.size(48.dp).testTag("pdf_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close PDF viewer")
                        }
                        Icon(
                            imageVector = Icons.Default.PictureAsPdf,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (totalPages > 0) {
                                Text(
                                    text = buildString {
                                        append("Page ${currentPageIndex + 1} of $totalPages • ${(zoomScale * 100).roundToInt()}%")
                                        if (hasUnsavedEdits) append(" • Unsaved")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (hasUnsavedEdits) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("pdf_page_counter")
                                )
                            }
                        }

                        if (totalPages > 0 && canEdit) {
                            IconButton(
                                onClick = { isEditMode = !isEditMode },
                                modifier = Modifier.size(44.dp).testTag("pdf_edit_toggle")
                            ) {
                                Icon(
                                    imageVector = if (isEditMode) Icons.Default.Visibility else Icons.Default.Edit,
                                    contentDescription = if (isEditMode) "Switch to reading mode" else "Edit or annotate PDF",
                                    tint = if (isEditMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }

                            if (isEditMode || hasUnsavedEdits) {
                                IconButton(
                                    onClick = { triggerSave(saveAsCopy = false) },
                                    enabled = !isSaving,
                                    modifier = Modifier.size(44.dp).testTag("pdf_save_btn")
                                ) {
                                    if (isSaving) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.Save,
                                            contentDescription = "Save PDF",
                                            tint = if (hasUnsavedEdits) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { triggerSave(saveAsCopy = true) },
                                    enabled = !isSaving,
                                    modifier = Modifier.size(42.dp).testTag("pdf_save_copy_btn")
                                ) {
                                    Icon(Icons.Default.FileCopy, contentDescription = "Save PDF copy")
                                }
                            }
                        }

                        if (totalPages > 0 && !isEditMode) {
                            IconButton(
                                onClick = { zoomScale = (zoomScale - 0.25f).coerceAtLeast(0.75f) },
                                enabled = zoomScale > 0.75f,
                                modifier = Modifier.size(42.dp).testTag("pdf_zoom_out")
                            ) {
                                Icon(Icons.Default.ZoomOut, contentDescription = "Zoom out")
                            }
                            IconButton(
                                onClick = { zoomScale = (zoomScale + 0.25f).coerceAtMost(2.5f) },
                                enabled = zoomScale < 2.5f,
                                modifier = Modifier.size(42.dp).testTag("pdf_zoom_in")
                            ) {
                                Icon(Icons.Default.ZoomIn, contentDescription = "Zoom in")
                            }
                            IconButton(
                                onClick = { showJumpDialog = true },
                                modifier = Modifier.size(42.dp).testTag("pdf_jump_page")
                            ) {
                                Icon(Icons.Default.FindInPage, contentDescription = "Go to page")
                            }
                        }
                        if (totalPages > 0) {
                            IconButton(
                                onClick = ::triggerPrint,
                                enabled = !isPrinting,
                                modifier = Modifier.size(42.dp).testTag("pdf_print")
                            ) {
                                if (isPrinting) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Default.Print, contentDescription = "Print PDF")
                                }
                            }
                        }
                        if (!isEditMode && (nodeRef is NodeRef.LocalFile || nodeRef is NodeRef.SafDoc || nodeRef is NodeRef.MediaItem)) {
                            IconButton(
                                onClick = onOpenWithExternal,
                                modifier = Modifier.size(42.dp).testTag("pdf_open_external")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open with external app")
                            }
                            IconButton(
                                onClick = onShare,
                                modifier = Modifier.size(42.dp).testTag("pdf_share")
                            ) {
                                Icon(Icons.Default.Share, contentDescription = "Share PDF")
                            }
                        }
                    }

                    // Acrobat Reader Annotation, Fill & Sign, Redaction & Organize Pages Toolbar
                    AnimatedVisibility(visible = isEditMode && totalPages > 0) {
                        val activePageOp = pageOps.getOrNull(currentPageIndex)
                        val activePid = activePageOp?.pageId
                        val canUndo = activePid != null && pageUndoStacks[activePid].orEmpty().isNotEmpty()
                        val canRedo = activePid != null && pageRedoStacks[activePid].orEmpty().isNotEmpty()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            // Row 1: Acrobat Tools
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = toolMode == PdfToolMode.VIEW,
                                    onClick = { toolMode = PdfToolMode.VIEW },
                                    label = { Text("Pan", fontSize = 12.sp) },
                                    leadingIcon = { Icon(Icons.Default.OpenWith, null, modifier = Modifier.size(16.dp)) },
                                    modifier = Modifier.testTag("pdf_tool_view")
                                )
                                FilterChip(
                                    selected = toolMode == PdfToolMode.EDIT_TEXT,
                                    onClick = { toolMode = PdfToolMode.EDIT_TEXT },
                                    label = { Text("Edit Text", fontSize = 12.sp) },
                                    leadingIcon = { Icon(Icons.Default.Edit, null, modifier = Modifier.size(16.dp)) },
                                    modifier = Modifier.testTag("pdf_tool_edit_text")
                                )
                                FilterChip(
                                    selected = toolMode == PdfToolMode.PEN,
                                    onClick = { toolMode = PdfToolMode.PEN },
                                    label = { Text("Pen", fontSize = 12.sp) },
                                    leadingIcon = { Icon(Icons.Default.Draw, null, modifier = Modifier.size(16.dp)) },
                                    modifier = Modifier.testTag("pdf_tool_pen")
                                )
                                FilterChip(
                                    selected = toolMode == PdfToolMode.HIGHLIGHT,
                                    onClick = {
                                        toolMode = PdfToolMode.HIGHLIGHT
                                        if (selectedColorArgb == PDF_ANNOTATION_COLORS[2]) {
                                            selectedColorArgb = PDF_ANNOTATION_COLORS[4]
                                        }
                                    },
                                    label = { Text("Highlight", fontSize = 12.sp) },
                                    leadingIcon = { Icon(Icons.Default.Brush, null, modifier = Modifier.size(16.dp)) },
                                    modifier = Modifier.testTag("pdf_tool_highlight")
                                )
                                FilterChip(
                                    selected = toolMode == PdfToolMode.UNDERLINE,
                                    onClick = { toolMode = PdfToolMode.UNDERLINE },
                                    label = { Text("Underline", fontSize = 12.sp) },
                                    leadingIcon = { Icon(Icons.Default.FormatUnderlined, null, modifier = Modifier.size(16.dp)) },
                                    modifier = Modifier.testTag("pdf_tool_underline")
                                )
                                FilterChip(
                                    selected = toolMode == PdfToolMode.STRIKETHROUGH,
                                    onClick = { toolMode = PdfToolMode.STRIKETHROUGH },
                                    label = { Text("Strike", fontSize = 12.sp) },
                                    leadingIcon = { Icon(Icons.Default.FormatStrikethrough, null, modifier = Modifier.size(16.dp)) },
                                    modifier = Modifier.testTag("pdf_tool_strike")
                                )
                                FilterChip(
                                    selected = toolMode == PdfToolMode.FREE_TEXT,
                                    onClick = { toolMode = PdfToolMode.FREE_TEXT },
                                    label = { Text("Add Text", fontSize = 12.sp) },
                                    leadingIcon = { Icon(Icons.Default.TextFields, null, modifier = Modifier.size(16.dp)) },
                                    modifier = Modifier.testTag("pdf_tool_free_text")
                                )
                                FilterChip(
                                    selected = toolMode == PdfToolMode.TEXT_NOTE,
                                    onClick = { toolMode = PdfToolMode.TEXT_NOTE },
                                    label = { Text("Note", fontSize = 12.sp) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.StickyNote2, null, modifier = Modifier.size(16.dp)) },
                                    modifier = Modifier.testTag("pdf_tool_note")
                                )
                                FilterChip(
                                    selected = toolMode == PdfToolMode.SIGNATURE,
                                    onClick = {
                                        toolMode = PdfToolMode.SIGNATURE
                                        if (savedSignatureStrokes.isEmpty()) {
                                            showSignatureDialog = true
                                        }
                                    },
                                    label = { Text("Sign", fontSize = 12.sp) },
                                    leadingIcon = { Icon(Icons.Default.Gesture, null, modifier = Modifier.size(16.dp)) },
                                    modifier = Modifier.testTag("pdf_tool_signature")
                                )
                                FilterChip(
                                    selected = toolMode == PdfToolMode.STAMP,
                                    onClick = {
                                        toolMode = PdfToolMode.STAMP
                                        showStampDialog = true
                                    },
                                    label = { Text("Stamp", fontSize = 12.sp) },
                                    leadingIcon = { Icon(Icons.Default.Approval, null, modifier = Modifier.size(16.dp)) },
                                    modifier = Modifier.testTag("pdf_tool_stamp")
                                )
                                FilterChip(
                                    selected = toolMode == PdfToolMode.SHAPE_RECT,
                                    onClick = { toolMode = PdfToolMode.SHAPE_RECT },
                                    label = { Text("Rect", fontSize = 12.sp) },
                                    leadingIcon = { Icon(Icons.Default.CropSquare, null, modifier = Modifier.size(16.dp)) },
                                    modifier = Modifier.testTag("pdf_tool_rect")
                                )
                                FilterChip(
                                    selected = toolMode == PdfToolMode.SHAPE_ARROW,
                                    onClick = { toolMode = PdfToolMode.SHAPE_ARROW },
                                    label = { Text("Arrow", fontSize = 12.sp) },
                                    leadingIcon = { Icon(Icons.Default.ArrowOutward, null, modifier = Modifier.size(16.dp)) },
                                    modifier = Modifier.testTag("pdf_tool_arrow")
                                )
                                FilterChip(
                                    selected = toolMode == PdfToolMode.REDACT,
                                    onClick = { toolMode = PdfToolMode.REDACT },
                                    label = { Text("Redact", fontSize = 12.sp) },
                                    leadingIcon = { Icon(Icons.Default.Block, null, modifier = Modifier.size(16.dp)) },
                                    modifier = Modifier.testTag("pdf_tool_redact")
                                )
                                FilterChip(
                                    selected = toolMode == PdfToolMode.WHITEOUT,
                                    onClick = { toolMode = PdfToolMode.WHITEOUT },
                                    label = { Text("Whiteout", fontSize = 12.sp) },
                                    leadingIcon = { Icon(Icons.Default.HideSource, null, modifier = Modifier.size(16.dp)) },
                                    modifier = Modifier.testTag("pdf_tool_whiteout")
                                )
                                FilterChip(
                                    selected = toolMode == PdfToolMode.ERASER,
                                    onClick = { toolMode = PdfToolMode.ERASER },
                                    label = { Text("Eraser", fontSize = 12.sp) },
                                    leadingIcon = { Icon(Icons.Default.AutoFixHigh, null, modifier = Modifier.size(16.dp)) },
                                    modifier = Modifier.testTag("pdf_tool_eraser")
                                )
                            }

                            // Row 2: Color Swatches, Stroke Weight, Undo/Redo, Organize Pages & Page Ops
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                PDF_ANNOTATION_COLORS.forEachIndexed { cIdx, argb ->
                                    val selected = selectedColorArgb == argb
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(Color(argb))
                                            .border(
                                                width = if (selected) 2.5.dp else 1.dp,
                                                color = if (selected) MaterialTheme.colorScheme.onSurface else Color.White,
                                                shape = CircleShape
                                            )
                                            .clickable { selectedColorArgb = argb }
                                            .testTag("pdf_color_$cIdx")
                                    )
                                }

                                // Pen / shape stroke thickness presets
                                listOf("S" to 0.004f, "M" to 0.006f, "L" to 0.011f).forEach { (lbl, ratio) ->
                                    val sel = abs(penWidthRatio - ratio) < 0.001f
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (sel) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                        border = BorderStroke(
                                            1.dp,
                                            if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier.clickable { penWidthRatio = ratio }
                                    ) {
                                        Text(
                                            lbl,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = { activePid?.let(::undoActivePage) },
                                    enabled = canUndo,
                                    modifier = Modifier.size(36.dp).testTag("pdf_undo_btn")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { activePid?.let(::redoActivePage) },
                                    enabled = canRedo,
                                    modifier = Modifier.size(36.dp).testTag("pdf_redo_btn")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo", modifier = Modifier.size(18.dp))
                                }
                                TextButton(
                                    onClick = { showOrganizePagesDialog = true },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.testTag("pdf_organize_pages_btn")
                                ) {
                                    Icon(Icons.Default.GridView, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Pages", fontSize = 12.sp)
                                }
                                TextButton(
                                    onClick = { rotatePageAt(currentPageIndex) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.testTag("pdf_rotate_page_btn")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Rotate", fontSize = 12.sp)
                                }
                                TextButton(
                                    onClick = { duplicatePageAt(currentPageIndex) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.testTag("pdf_duplicate_page_btn")
                                ) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Dup", fontSize = 12.sp)
                                }
                                TextButton(
                                    onClick = { insertBlankPageAfter(currentPageIndex) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.testTag("pdf_insert_blank_btn")
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text("Blank", fontSize = 12.sp)
                                }
                                TextButton(
                                    onClick = {
                                        activePid?.let { pid ->
                                            if (pageEdits.containsKey(pid)) {
                                                mutatePageEdits(pid) { PdfPageOverlayEdits() }
                                            }
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.testTag("pdf_clear_page_btn")
                                ) {
                                    Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text("Clear", fontSize = 12.sp)
                                }
                                IconButton(
                                    onClick = {
                                        val idx = currentPageIndex
                                        if (idx > 0) {
                                            movePage(idx, idx - 1)
                                            scope.launch { listState.animateScrollToItem(idx - 1) }
                                        }
                                    },
                                    enabled = currentPageIndex > 0,
                                    modifier = Modifier.size(34.dp).testTag("pdf_move_page_up_btn")
                                ) {
                                    Icon(Icons.Default.ArrowUpward, contentDescription = "Move page up", modifier = Modifier.size(17.dp))
                                }
                                IconButton(
                                    onClick = {
                                        val idx = currentPageIndex
                                        if (idx < pageOps.lastIndex) {
                                            movePage(idx, idx + 1)
                                            scope.launch { listState.animateScrollToItem(idx + 1) }
                                        }
                                    },
                                    enabled = currentPageIndex < pageOps.lastIndex,
                                    modifier = Modifier.size(34.dp).testTag("pdf_move_page_down_btn")
                                ) {
                                    Icon(Icons.Default.ArrowDownward, contentDescription = "Move page down", modifier = Modifier.size(17.dp))
                                }
                                IconButton(
                                    onClick = { deletePageAt(currentPageIndex) },
                                    enabled = pageOps.size > 1,
                                    modifier = Modifier.size(34.dp).testTag("pdf_delete_page_btn")
                                ) {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = "Delete page",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }

                            // Contextual Acrobat helper strip for Edit Text / Signature / Stamp / Eraser
                            when (toolMode) {
                                PdfToolMode.EDIT_TEXT -> Text(
                                    "Tap any blue text box or drag over existing PDF text to edit it in place",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                PdfToolMode.SIGNATURE -> Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        if (savedSignatureStrokes.isEmpty()) "Draw your signature first to place it"
                                        else "Tap anywhere on a page to place your signature",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    TextButton(
                                        onClick = { showSignatureDialog = true },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                    ) {
                                        Text(if (savedSignatureStrokes.isEmpty()) "Create Signature" else "Redraw", fontSize = 11.sp)
                                    }
                                }
                                PdfToolMode.STAMP -> Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "Tap page to stamp \"$selectedStampLabel\"${if (selectedStampIncludeDate) " + Date" else ""}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(selectedStampColorArgb)
                                    )
                                    TextButton(
                                        onClick = { showStampDialog = true },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                    ) {
                                        Text("Change Stamp", fontSize = 11.sp)
                                    }
                                }
                                PdfToolMode.ERASER -> Text(
                                    "Tap any stroke, shape, stamp, signature, or text annotation to erase it",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                else -> Unit
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                }
            }
        },
        bottomBar = {
            if (totalPages > 1) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 4.dp,
                    shadowElevation = 4.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .bottomBarSafeInsets()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                val prev = (currentPageIndex - 1).coerceAtLeast(0)
                                scope.launch { listState.animateScrollToItem(prev) }
                            },
                            enabled = currentPageIndex > 0,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous page")
                        }
                        Slider(
                            value = currentPageIndex.toFloat(),
                            onValueChange = { target ->
                                val idx = target.roundToInt().coerceIn(0, totalPages - 1)
                                scope.launch { listState.scrollToItem(idx) }
                            },
                            valueRange = 0f..(totalPages - 1).toFloat(),
                            modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
                        )
                        TextButton(onClick = { showJumpDialog = true }) {
                            Text("${currentPageIndex + 1}/$totalPages")
                        }
                        IconButton(
                            onClick = {
                                val next = (currentPageIndex + 1).coerceAtMost(totalPages - 1)
                                scope.launch { listState.animateScrollToItem(next) }
                            },
                            enabled = currentPageIndex < totalPages - 1,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next page")
                        }
                    }
                }
            }
        }
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .then(
                    if (totalPages <= 1) Modifier.bottomAndImeSafeInsets()
                    else Modifier
                )
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                .then(
                    if (!isEditMode) {
                        Modifier.pointerInput(Unit) {
                            detectTapGestures(
                                onDoubleTap = {
                                    zoomScale = if (zoomScale > 1.15f) 1f else 1.75f
                                }
                            )
                        }
                    } else Modifier
                )
        ) {
            val containerWidthDp = maxWidth
            val density = LocalDensity.current
            val baseRenderWidthPx = with(density) { (containerWidthDp - 24.dp).toPx() }
                .roundToInt()
                .coerceIn(480, 1440)

            when {
                isLoading -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Opening PDF…", style = MaterialTheme.typography.bodyMedium)
                    }
                }

                errorMessage != null -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = errorMessage ?: "Unable to display PDF",
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (nodeRef is NodeRef.LocalFile || nodeRef is NodeRef.SafDoc || nodeRef is NodeRef.MediaItem) {
                                Button(onClick = onOpenWithExternal) {
                                    Text("Open with another app")
                                }
                            }
                            OutlinedButton(onClick = onClose) {
                                Text("Close")
                            }
                        }
                    }
                }

                pageOps.isNotEmpty() -> {
                    val activeSession = session
                    val scaledPageWidthDp = (containerWidthDp - 24.dp).coerceAtLeast(220.dp) * zoomScale
                    val renderWidthPx = (baseRenderWidthPx * zoomScale.coerceAtMost(2f))
                        .roundToInt()
                        .coerceIn(480, 2200)
                    val horizontalScrollState = rememberScrollState()
                    val allowListScroll = !isEditMode || toolMode in setOf(
                        PdfToolMode.VIEW,
                        PdfToolMode.TEXT_NOTE,
                        PdfToolMode.FREE_TEXT,
                        PdfToolMode.SIGNATURE,
                        PdfToolMode.STAMP,
                        PdfToolMode.ERASER
                    )

                    val isZoomed = zoomScale > 1.01f
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (isZoomed) Modifier.horizontalScroll(horizontalScrollState)
                                else Modifier
                            )
                    ) {
                        LazyColumn(
                            state = listState,
                            userScrollEnabled = allowListScroll,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = (if (isZoomed) {
                                Modifier.width(scaledPageWidthDp + 24.dp).fillMaxHeight()
                            } else {
                                Modifier.fillMaxSize()
                            }).testTag("pdf_pages_list")
                        ) {
                        itemsIndexed(
                            items = pageOps,
                            key = { _, op -> op.pageId }
                        ) { idx, op ->
                            val detectedForPage = if (op.rotationDegrees % 360 == 0 && op.sourcePageIndex != null) {
                                activeSession?.detectedTextByPage?.get(op.sourcePageIndex).orEmpty()
                            } else emptyList()
                            PdfPageCard(
                                session = activeSession,
                                pageOp = op,
                                displayIndex = idx,
                                totalPages = pageOps.size,
                                renderWidthPx = renderWidthPx,
                                bitmapCache = bitmapCache,
                                isEditMode = isEditMode,
                                toolMode = toolMode,
                                selectedColorArgb = selectedColorArgb,
                                penWidthRatio = penWidthRatio,
                                overlayEdits = pageEdits[op.pageId] ?: PdfPageOverlayEdits(),
                                detectedTextBlocks = detectedForPage,
                                onThumbnailRendered = { srcIdx, bmp ->
                                    if (!pageThumbnails.containsKey(srcIdx) && !bmp.isRecycled) {
                                        // Downscale to compact RGB_565 thumbnail (~25 KB) instead of retaining
                                        // full-resolution ARGB_8888 page bitmaps (10-20 MB each) which causes OOM on large PDFs.
                                        val thumb = runCatching {
                                            val maxThumbW = 160
                                            val w = bmp.width.coerceAtLeast(1)
                                            val h = bmp.height.coerceAtLeast(1)
                                            val scale = (maxThumbW.toFloat() / w.toFloat()).coerceAtMost(1f)
                                            val tw = (w * scale).roundToInt().coerceAtLeast(1)
                                            val th = (h * scale).roundToInt().coerceAtLeast(1)
                                            val scaled = Bitmap.createScaledBitmap(bmp, tw, th, true)
                                            val compact = scaled.copy(Bitmap.Config.RGB_565, false)
                                            if (scaled !== bmp && scaled !== compact) scaled.recycle()
                                            compact ?: scaled
                                        }.getOrNull()
                                        if (thumb != null) {
                                            if (pageThumbnails.size >= 100) {
                                                val oldestKey = pageThumbnails.keys.firstOrNull()
                                                if (oldestKey != null) pageThumbnails.remove(oldestKey)
                                            }
                                            pageThumbnails[srcIdx] = thumb
                                        }
                                    }
                                },
                                onAddStroke = { stroke ->
                                    mutatePageEdits(op.pageId) { cur ->
                                        cur.copy(strokes = cur.strokes + stroke)
                                    }
                                },
                                onAddShape = { shape ->
                                    mutatePageEdits(op.pageId) { cur ->
                                        cur.copy(shapes = cur.shapes + shape)
                                    }
                                },
                                onRequestEditTextRegion = { x, y, w, h, initialText, fontRatio, sampledBg ->
                                    pendingEditTextDialog = PendingPdfEditTextDialog(
                                        pageId = op.pageId,
                                        x = x,
                                        y = y,
                                        width = w,
                                        height = h,
                                        initialText = initialText,
                                        initialFontSizeRatio = fontRatio,
                                        sampledBgColorArgb = sampledBg,
                                        editingExisting = null
                                    )
                                },
                                onTapExistingEditBlock = { existingBlock ->
                                    if (!isEditMode) return@PdfPageCard
                                    if (toolMode == PdfToolMode.ERASER) {
                                        mutatePageEdits(op.pageId) { cur ->
                                            cur.copy(editTextBlocks = cur.editTextBlocks.filterNot { it.id == existingBlock.id })
                                        }
                                    } else {
                                        pendingEditTextDialog = PendingPdfEditTextDialog(
                                            pageId = op.pageId,
                                            x = existingBlock.x,
                                            y = existingBlock.y,
                                            width = existingBlock.width,
                                            height = existingBlock.height,
                                            initialText = existingBlock.text,
                                            initialFontSizeRatio = existingBlock.fontSizeRatio,
                                            sampledBgColorArgb = existingBlock.bgColorArgb,
                                            editingExisting = existingBlock
                                        )
                                    }
                                },
                                onTapPage = { xNorm, yNorm ->
                                    when (toolMode) {
                                        PdfToolMode.TEXT_NOTE -> {
                                            pendingTextDialog = PendingPdfTextDialog(op.pageId, xNorm, yNorm, isFreeText = false)
                                        }
                                        PdfToolMode.FREE_TEXT -> {
                                            pendingTextDialog = PendingPdfTextDialog(op.pageId, xNorm, yNorm, isFreeText = true)
                                        }
                                        PdfToolMode.SIGNATURE -> {
                                            if (savedSignatureStrokes.isEmpty()) {
                                                showSignatureDialog = true
                                            } else {
                                                val sig = PdfSignatureAnnotation(
                                                    id = UUID.randomUUID().toString().take(8),
                                                    strokes = savedSignatureStrokes,
                                                    x = xNorm,
                                                    y = yNorm,
                                                    colorArgb = savedSignatureColorArgb
                                                )
                                                mutatePageEdits(op.pageId) { cur ->
                                                    cur.copy(signatures = cur.signatures + sig)
                                                }
                                            }
                                        }
                                        PdfToolMode.STAMP -> {
                                            val stamp = PdfStampAnnotation(
                                                id = UUID.randomUUID().toString().take(8),
                                                label = selectedStampLabel,
                                                x = xNorm,
                                                y = yNorm,
                                                colorArgb = selectedStampColorArgb,
                                                includeDate = selectedStampIncludeDate
                                            )
                                            mutatePageEdits(op.pageId) { cur ->
                                                cur.copy(stamps = cur.stamps + stamp)
                                            }
                                        }
                                        PdfToolMode.ERASER -> {
                                            mutatePageEdits(op.pageId) { cur ->
                                                eraseNearestAnnotation(cur, xNorm, yNorm)
                                            }
                                        }
                                        else -> Unit
                                    }
                                },
                                onTapExistingText = { existingNote ->
                                    if (!isEditMode) return@PdfPageCard
                                    if (toolMode == PdfToolMode.ERASER) {
                                        mutatePageEdits(op.pageId) { cur ->
                                            cur.copy(notes = cur.notes.filterNot { it.id == existingNote.id })
                                        }
                                    } else {
                                        pendingTextDialog = PendingPdfTextDialog(
                                            pageId = op.pageId,
                                            xNorm = existingNote.x,
                                            yNorm = existingNote.y,
                                            isFreeText = existingNote.isFreeText,
                                            editingExisting = existingNote
                                        )
                                    }
                                },
                                modifier = Modifier.width(scaledPageWidthDp)
                            )
                        }
                    }
                    }
                }
            }
        }
    }

    if (showJumpDialog && totalPages > 0) {
        var pageInput by remember { mutableStateOf("${currentPageIndex + 1}") }
        AlertDialog(
            onDismissRequest = { showJumpDialog = false },
            title = { Text("Go to page") },
            text = {
                OutlinedTextField(
                    value = pageInput,
                    onValueChange = { input -> pageInput = input.filter { it.isDigit() } },
                    label = { Text("Page (1 - $totalPages)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = pageInput.toIntOrNull()?.coerceIn(1, totalPages)
                        if (target != null) {
                            scope.launch { listState.scrollToItem(target - 1) }
                        }
                        showJumpDialog = false
                    }
                ) {
                    Text("Jump")
                }
            },
            dismissButton = {
                TextButton(onClick = { showJumpDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    pendingTextDialog?.let { target ->
        PdfTextAnnotationDialog(
            isFreeText = target.isFreeText,
            isEditingExisting = target.editingExisting != null,
            initialText = target.editingExisting?.text.orEmpty(),
            initialSizeRatio = target.editingExisting?.sizeRatio ?: if (target.isFreeText) 0.024f else 0.028f,
            onDismiss = { pendingTextDialog = null },
            onDelete = target.editingExisting?.let { existing ->
                {
                    mutatePageEdits(target.pageId) { cur ->
                        cur.copy(notes = cur.notes.filterNot { it.id == existing.id })
                    }
                    pendingTextDialog = null
                }
            },
            onConfirm = { newText, sizeRatio ->
                val existing = target.editingExisting
                if (existing != null) {
                    mutatePageEdits(target.pageId) { cur ->
                        cur.copy(
                            notes = cur.notes.map {
                                if (it.id == existing.id) it.copy(text = newText, sizeRatio = sizeRatio) else it
                            }
                        )
                    }
                } else {
                    val added = PdfTextAnnotation(
                        id = UUID.randomUUID().toString().take(8),
                        x = target.xNorm,
                        y = target.yNorm,
                        text = newText,
                        colorArgb = selectedColorArgb,
                        sizeRatio = sizeRatio,
                        isFreeText = target.isFreeText
                    )
                    mutatePageEdits(target.pageId) { cur ->
                        cur.copy(notes = cur.notes + added)
                    }
                }
                pendingTextDialog = null
            }
        )
    }

    pendingEditTextDialog?.let { target ->
        val existing = target.editingExisting
        PdfEditTextDialog(
            isEditingExisting = existing != null,
            initialText = target.initialText,
            initialFontSizeRatio = target.initialFontSizeRatio,
            initialColorArgb = existing?.colorArgb ?: AndroidColor.rgb(24, 24, 27),
            sampledBgColorArgb = target.sampledBgColorArgb,
            initialBgColorArgb = existing?.bgColorArgb ?: target.sampledBgColorArgb,
            initialCoverBackground = existing?.coverBackground ?: true,
            initialBold = existing?.bold ?: false,
            initialItalic = existing?.italic ?: false,
            initialAlign = existing?.align ?: PdfTextAlign.LEFT,
            onDismiss = { pendingEditTextDialog = null },
            onDelete = existing?.let { blk ->
                {
                    mutatePageEdits(target.pageId) { cur ->
                        cur.copy(editTextBlocks = cur.editTextBlocks.filterNot { it.id == blk.id })
                    }
                    pendingEditTextDialog = null
                }
            },
            onConfirm = { newText, fontSizeRatio, colorArgb, bgColorArgb, coverBg, bold, italic, align ->
                if (existing != null) {
                    mutatePageEdits(target.pageId) { cur ->
                        cur.copy(
                            editTextBlocks = cur.editTextBlocks.map {
                                if (it.id == existing.id) {
                                    it.copy(
                                        text = newText,
                                        fontSizeRatio = fontSizeRatio,
                                        colorArgb = colorArgb,
                                        bgColorArgb = bgColorArgb,
                                        coverBackground = coverBg,
                                        bold = bold,
                                        italic = italic,
                                        align = align
                                    )
                                } else it
                            }
                        )
                    }
                } else {
                    val created = PdfEditTextBlock(
                        id = "edtxt_${UUID.randomUUID().toString().take(8)}",
                        x = target.x,
                        y = target.y,
                        width = target.width,
                        height = target.height,
                        text = newText,
                        colorArgb = colorArgb,
                        bgColorArgb = bgColorArgb,
                        coverBackground = coverBg,
                        fontSizeRatio = fontSizeRatio,
                        bold = bold,
                        italic = italic,
                        align = align
                    )
                    mutatePageEdits(target.pageId) { cur ->
                        cur.copy(editTextBlocks = cur.editTextBlocks + created)
                    }
                }
                pendingEditTextDialog = null
            }
        )
    }

    if (showSignatureDialog) {
        PdfSignaturePadDialog(
            initialInkColor = savedSignatureColorArgb,
            onDismiss = { showSignatureDialog = false },
            onSaveSignature = { strokes, inkArgb ->
                savedSignatureStrokes = strokes
                savedSignatureColorArgb = inkArgb
                toolMode = PdfToolMode.SIGNATURE
                showSignatureDialog = false
                onShowMessage("Signature ready — tap anywhere on a page to place it")
            }
        )
    }

    if (showStampDialog) {
        PdfStampPickerDialog(
            selectedLabel = selectedStampLabel,
            includeDate = selectedStampIncludeDate,
            onDismiss = { showStampDialog = false },
            onSelectStamp = { label, colorArgb, withDate ->
                selectedStampLabel = label
                selectedStampColorArgb = colorArgb
                selectedStampIncludeDate = withDate
                toolMode = PdfToolMode.STAMP
                showStampDialog = false
            }
        )
    }

    if (showOrganizePagesDialog) {
        PdfOrganizePagesDialog(
            pages = pageOps.toList(),
            bitmapCache = pageThumbnails.toMap(),
            onJumpToPage = { idx -> scope.launch { listState.animateScrollToItem(idx) } },
            onRotatePage = ::rotatePageAt,
            onDuplicatePage = ::duplicatePageAt,
            onMovePage = ::movePage,
            onDeletePage = ::deletePageAt,
            onInsertBlankEnd = { insertBlankPageAfter(pageOps.lastIndex) },
            onDismiss = { showOrganizePagesDialog = false }
        )
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text("Unsaved PDF edits") },
            text = { Text("Save annotations and page edits before closing?") },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardDialog = false
                        triggerSave(saveAsCopy = false, closeAfter = true)
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            showDiscardDialog = false
                            onClose()
                        }
                    ) {
                        Text("Discard", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { showDiscardDialog = false }) {
                        Text("Keep Editing")
                    }
                }
            }
        )
    }
}

private fun eraseNearestAnnotation(
    edits: PdfPageOverlayEdits,
    xNorm: Float,
    yNorm: Float
): PdfPageOverlayEdits {
    val hitRadius = 0.08f
    // Check in-place edited text blocks first
    val editBlockIdx = edits.editTextBlocks.indexOfLast { blk ->
        xNorm in (blk.x - 0.02f)..(blk.x + blk.width + 0.02f) &&
            yNorm in (blk.y - 0.02f)..(blk.y + blk.height + 0.02f)
    }
    if (editBlockIdx >= 0) {
        return edits.copy(editTextBlocks = edits.editTextBlocks.filterIndexed { i, _ -> i != editBlockIdx })
    }
    // Check stamps
    val stampIdx = edits.stamps.indexOfLast { hypot(it.x - xNorm, it.y - yNorm) <= hitRadius * 1.4f }
    if (stampIdx >= 0) {
        return edits.copy(stamps = edits.stamps.filterIndexed { i, _ -> i != stampIdx })
    }
    // Check signatures
    val sigIdx = edits.signatures.indexOfLast {
        abs(it.x - xNorm) <= it.widthRatio * 0.65f && abs(it.y - yNorm) <= it.heightRatio * 0.75f
    }
    if (sigIdx >= 0) {
        return edits.copy(signatures = edits.signatures.filterIndexed { i, _ -> i != sigIdx })
    }
    // Check notes / free text
    val noteIdx = edits.notes.indexOfLast { hypot(it.x - xNorm, it.y - yNorm) <= hitRadius * 1.3f }
    if (noteIdx >= 0) {
        return edits.copy(notes = edits.notes.filterIndexed { i, _ -> i != noteIdx })
    }
    // Check shapes / redactions / underline / strike
    val shapeIdx = edits.shapes.indexOfLast { sh ->
        val minX = min(sh.startX, sh.endX) - 0.04f
        val maxX = max(sh.startX, sh.endX) + 0.04f
        val minY = min(sh.startY, sh.endY) - 0.04f
        val maxY = max(sh.startY, sh.endY) + 0.04f
        xNorm in minX..maxX && yNorm in minY..maxY
    }
    if (shapeIdx >= 0) {
        return edits.copy(shapes = edits.shapes.filterIndexed { i, _ -> i != shapeIdx })
    }
    // Check freehand strokes
    val strokeIdx = edits.strokes.indexOfLast { st ->
        st.points.any { p -> hypot(p.x - xNorm, p.y - yNorm) <= hitRadius }
    }
    if (strokeIdx >= 0) {
        return edits.copy(strokes = edits.strokes.filterIndexed { i, _ -> i != strokeIdx })
    }
    return edits
}

@Composable
private fun PdfPageCard(
    session: PdfSession?,
    pageOp: PdfPageTransform,
    displayIndex: Int,
    totalPages: Int,
    renderWidthPx: Int,
    bitmapCache: LruCache<String, Bitmap>,
    isEditMode: Boolean,
    toolMode: PdfToolMode,
    selectedColorArgb: Int,
    penWidthRatio: Float,
    overlayEdits: PdfPageOverlayEdits,
    detectedTextBlocks: List<PdfDetectedTextBlock>,
    onThumbnailRendered: (Int, Bitmap) -> Unit,
    onAddStroke: (PdfStrokeAnnotation) -> Unit,
    onAddShape: (PdfShapeAnnotation) -> Unit,
    onRequestEditTextRegion: (x: Float, y: Float, w: Float, h: Float, initialText: String, fontRatio: Float, sampledBg: Int) -> Unit,
    onTapExistingEditBlock: (PdfEditTextBlock) -> Unit,
    onTapPage: (Float, Float) -> Unit,
    onTapExistingText: (PdfTextAnnotation) -> Unit,
    modifier: Modifier = Modifier
) {
    val srcIdx = pageOp.sourcePageIndex
    val rot = ((pageOp.rotationDegrees % 360) + 360) % 360
    val cacheKey = if (srcIdx != null) "$srcIdx@$renderWidthPx@r$rot" else "blank"
    var bitmap by remember(cacheKey) {
        mutableStateOf(
            if (srcIdx != null) bitmapCache.get(cacheKey)?.takeUnless { it.isRecycled } else null
        )
    }

    if (srcIdx != null && session != null) {
        LaunchedEffect(session, cacheKey) {
            val cached = bitmapCache.get(cacheKey)?.takeUnless { it.isRecycled }
            if (cached != null) {
                bitmap = cached
                onThumbnailRendered(srcIdx, cached)
                return@LaunchedEffect
            }
            val rendered = withContext(Dispatchers.IO) {
                if (session.isClosed) return@withContext null
                session.mutex.withLock {
                    if (session.isClosed || srcIdx !in 0 until session.pageCount) return@withLock null
                    try {
                        session.renderer.openPage(srcIdx).use { page ->
                            val targetW = renderWidthPx.coerceIn(320, 2048)
                            val targetH = ((targetW.toFloat() / page.width.coerceAtLeast(1)) * page.height.coerceAtLeast(1))
                                .roundToInt()
                                .coerceIn(240, 3200)
                            val rawBmp = try {
                                Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                            } catch (_: OutOfMemoryError) {
                                bitmapCache.trimToSize(bitmapCache.size() / 2)
                                Bitmap.createBitmap((targetW / 2).coerceAtLeast(240), (targetH / 2).coerceAtLeast(180), Bitmap.Config.RGB_565)
                            }
                            Canvas(rawBmp).drawColor(AndroidColor.WHITE)
                            page.render(rawBmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            if (rot == 0) {
                                rawBmp
                            } else {
                                val mat = Matrix().apply { postRotate(rot.toFloat()) }
                                val rotBmp = Bitmap.createBitmap(rawBmp, 0, 0, rawBmp.width, rawBmp.height, mat, true)
                                rawBmp.recycle()
                                rotBmp
                            }
                        }
                    } catch (_: OutOfMemoryError) {
                        bitmapCache.evictAll()
                        null
                    } catch (_: Throwable) {
                        null
                    }
                }
            }
            if (rendered != null) {
                bitmapCache.put(cacheKey, rendered)
                bitmap = rendered
                onThumbnailRendered(srcIdx, rendered)
            }
        }
    }

    var boxSize by remember { mutableStateOf(IntSize(1, 1)) }
    val activeDragPoints = remember { mutableStateListOf<PdfNormPoint>() }
    var activeShapeDraft by remember { mutableStateOf<PdfShapeAnnotation?>(null) }
    var editTextDragBox by remember { mutableStateOf<Pair<PdfNormPoint, PdfNormPoint>?>(null) }
    val todayStr = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    val density = LocalDensity.current

    val shapeModeType = when (toolMode) {
        PdfToolMode.UNDERLINE -> PdfShapeType.UNDERLINE
        PdfToolMode.STRIKETHROUGH -> PdfShapeType.STRIKETHROUGH
        PdfToolMode.SHAPE_RECT -> PdfShapeType.RECTANGLE
        PdfToolMode.SHAPE_ARROW -> PdfShapeType.ARROW
        PdfToolMode.REDACT -> PdfShapeType.REDACT_BLACK
        PdfToolMode.WHITEOUT -> PdfShapeType.WHITEOUT
        else -> null
    }

    val isTapTool = toolMode in setOf(
        PdfToolMode.TEXT_NOTE,
        PdfToolMode.FREE_TEXT,
        PdfToolMode.SIGNATURE,
        PdfToolMode.STAMP,
        PdfToolMode.ERASER
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = RoundedCornerShape(4.dp),
            color = Color.White,
            shadowElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(pageOp.rotatedAspectRatio())
                .onSizeChanged { boxSize = it }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        when {
                            isEditMode && toolMode == PdfToolMode.EDIT_TEXT -> {
                                Modifier
                                    .pointerInput(pageOp.pageId, boxSize, detectedTextBlocks, bitmap) {
                                        detectDragGestures(
                                            onDragStart = { offset ->
                                                val w = boxSize.width.coerceAtLeast(1).toFloat()
                                                val h = boxSize.height.coerceAtLeast(1).toFloat()
                                                val pt = PdfNormPoint(
                                                    (offset.x / w).coerceIn(0f, 1f),
                                                    (offset.y / h).coerceIn(0f, 1f)
                                                )
                                                editTextDragBox = pt to pt
                                            },
                                            onDrag = { change, _ ->
                                                change.consume()
                                                val w = boxSize.width.coerceAtLeast(1).toFloat()
                                                val h = boxSize.height.coerceAtLeast(1).toFloat()
                                                val cur = editTextDragBox ?: return@detectDragGestures
                                                editTextDragBox = cur.first to PdfNormPoint(
                                                    (change.position.x / w).coerceIn(0f, 1f),
                                                    (change.position.y / h).coerceIn(0f, 1f)
                                                )
                                            },
                                            onDragEnd = {
                                                val box = editTextDragBox
                                                editTextDragBox = null
                                                if (box != null) {
                                                    val left = min(box.first.x, box.second.x).coerceIn(0.01f, 0.88f)
                                                    val top = min(box.first.y, box.second.y).coerceIn(0.01f, 0.93f)
                                                    val bw = abs(box.second.x - box.first.x)
                                                    val bh = abs(box.second.y - box.first.y)
                                                    if (bw > 0.03f && bh > 0.015f) {
                                                        val maxW = (0.98f - left).coerceAtLeast(0.08f)
                                                        val maxH = (0.98f - top).coerceAtLeast(0.03f)
                                                        val clampedW = bw.coerceIn(0.08f, maxW)
                                                        val clampedH = bh.coerceIn(0.03f, maxH)
                                                        // Pre-fill with any detected PDF text overlapping the dragged marquee
                                                        val overlapping = detectedTextBlocks.filter { det ->
                                                            val overlapX = min(left + clampedW, det.x + det.width) - max(left, det.x)
                                                            val overlapY = min(top + clampedH, det.y + det.height) - max(top, det.y)
                                                            overlapX > 0f && overlapY > 0f
                                                        }.sortedWith(compareBy<PdfDetectedTextBlock> { it.y }.thenBy { it.x })
                                                        val initialText = overlapping.joinToString("\n") { it.text }
                                                        val fontRatio = overlapping.firstOrNull()?.fontSizeRatio
                                                            ?: (clampedH * 0.55f).coerceIn(0.018f, 0.036f)
                                                        val bg = PdfTextExtractor.sampleBitmapBackgroundColor(
                                                            bitmap, left, top, clampedW, clampedH
                                                        )
                                                        onRequestEditTextRegion(left, top, clampedW, clampedH, initialText, fontRatio, bg)
                                                    }
                                                }
                                            },
                                            onDragCancel = { editTextDragBox = null }
                                        )
                                    }
                                    .pointerInput(pageOp.pageId, boxSize, detectedTextBlocks, bitmap) {
                                        detectTapGestures { offset ->
                                            val w = boxSize.width.coerceAtLeast(1).toFloat()
                                            val h = boxSize.height.coerceAtLeast(1).toFloat()
                                            val nx = (offset.x / w).coerceIn(0.01f, 0.94f)
                                            val ny = (offset.y / h).coerceIn(0.01f, 0.94f)
                                            val hit = detectedTextBlocks.firstOrNull { det ->
                                                nx in (det.x - 0.015f)..(det.x + det.width + 0.015f) &&
                                                    ny in (det.y - 0.015f)..(det.y + det.height + 0.015f)
                                            }
                                            if (hit != null) {
                                                val bg = PdfTextExtractor.sampleBitmapBackgroundColor(
                                                    bitmap, hit.x, hit.y, hit.width, hit.height
                                                )
                                                onRequestEditTextRegion(
                                                    hit.x, hit.y, hit.width, hit.height,
                                                    hit.text, hit.fontSizeRatio, bg
                                                )
                                            } else {
                                                val safeX = nx.coerceIn(0.01f, 0.80f)
                                                val safeY = ny.coerceIn(0.01f, 0.92f)
                                                val defaultW = 0.45f.coerceAtMost(0.98f - safeX).coerceAtLeast(0.16f)
                                                val defaultH = 0.045f.coerceAtMost(0.98f - safeY).coerceAtLeast(0.03f)
                                                val bg = PdfTextExtractor.sampleBitmapBackgroundColor(
                                                    bitmap, safeX, safeY, defaultW, defaultH
                                                )
                                                onRequestEditTextRegion(safeX, safeY, defaultW, defaultH, "", 0.022f, bg)
                                            }
                                        }
                                    }
                            }
                            isEditMode && (toolMode == PdfToolMode.PEN || toolMode == PdfToolMode.HIGHLIGHT) -> {
                                Modifier.pointerInput(pageOp.pageId, toolMode, selectedColorArgb, penWidthRatio, boxSize) {
                                    detectDragGestures(
                                        onDragStart = { offset ->
                                            val w = boxSize.width.coerceAtLeast(1).toFloat()
                                            val h = boxSize.height.coerceAtLeast(1).toFloat()
                                            activeDragPoints.clear()
                                            activeDragPoints.add(
                                                PdfNormPoint(
                                                    x = (offset.x / w).coerceIn(0f, 1f),
                                                    y = (offset.y / h).coerceIn(0f, 1f)
                                                )
                                            )
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            val w = boxSize.width.coerceAtLeast(1).toFloat()
                                            val h = boxSize.height.coerceAtLeast(1).toFloat()
                                            activeDragPoints.add(
                                                PdfNormPoint(
                                                    x = (change.position.x / w).coerceIn(0f, 1f),
                                                    y = (change.position.y / h).coerceIn(0f, 1f)
                                                )
                                            )
                                        },
                                        onDragEnd = {
                                            if (activeDragPoints.isNotEmpty()) {
                                                val isHi = toolMode == PdfToolMode.HIGHLIGHT
                                                onAddStroke(
                                                    PdfStrokeAnnotation(
                                                        points = activeDragPoints.toList(),
                                                        colorArgb = selectedColorArgb,
                                                        widthRatio = if (isHi) (penWidthRatio * 4.2f).coerceIn(0.02f, 0.045f) else penWidthRatio,
                                                        isHighlight = isHi
                                                    )
                                                )
                                                activeDragPoints.clear()
                                            }
                                        },
                                        onDragCancel = { activeDragPoints.clear() }
                                    )
                                }
                            }
                            isEditMode && shapeModeType != null -> {
                                Modifier.pointerInput(pageOp.pageId, shapeModeType, selectedColorArgb, penWidthRatio, boxSize) {
                                    detectDragGestures(
                                        onDragStart = { offset ->
                                            val w = boxSize.width.coerceAtLeast(1).toFloat()
                                            val h = boxSize.height.coerceAtLeast(1).toFloat()
                                            val nx = (offset.x / w).coerceIn(0f, 1f)
                                            val ny = (offset.y / h).coerceIn(0f, 1f)
                                            activeShapeDraft = PdfShapeAnnotation(
                                                id = UUID.randomUUID().toString().take(8),
                                                type = shapeModeType,
                                                startX = nx,
                                                startY = ny,
                                                endX = nx,
                                                endY = ny,
                                                colorArgb = selectedColorArgb,
                                                strokeWidthRatio = penWidthRatio
                                            )
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            val w = boxSize.width.coerceAtLeast(1).toFloat()
                                            val h = boxSize.height.coerceAtLeast(1).toFloat()
                                            val nx = (change.position.x / w).coerceIn(0f, 1f)
                                            val ny = (change.position.y / h).coerceIn(0f, 1f)
                                            activeShapeDraft = activeShapeDraft?.copy(endX = nx, endY = ny)
                                        },
                                        onDragEnd = {
                                            activeShapeDraft?.let { sh ->
                                                if (hypot(sh.endX - sh.startX, sh.endY - sh.startY) > 0.015f) {
                                                    onAddShape(sh)
                                                }
                                            }
                                            activeShapeDraft = null
                                        },
                                        onDragCancel = { activeShapeDraft = null }
                                    )
                                }
                            }
                            isEditMode && isTapTool -> {
                                Modifier.pointerInput(pageOp.pageId, toolMode, boxSize) {
                                    detectTapGestures { offset ->
                                        val w = boxSize.width.coerceAtLeast(1).toFloat()
                                        val h = boxSize.height.coerceAtLeast(1).toFloat()
                                        onTapPage(
                                            (offset.x / w).coerceIn(0.03f, 0.94f),
                                            (offset.y / h).coerceIn(0.03f, 0.94f)
                                        )
                                    }
                                }
                            }
                            else -> Modifier
                        }
                    )
            ) {
                    val activeBmp = bitmap?.takeUnless { it.isRecycled }
                    when {
                        srcIdx == null -> {
                            Box(modifier = Modifier.fillMaxSize().background(Color.White)) {
                                if (overlayEdits.isEmpty()) {
                                    Text(
                                        text = "Blank Page",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color(0xFF9CA3AF),
                                        modifier = Modifier.align(Alignment.Center)
                                    )
                                }
                            }
                        }
                        activeBmp != null -> {
                            Image(
                                bitmap = activeBmp.asImageBitmap(),
                                contentDescription = "PDF page ${displayIndex + 1} of $totalPages",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    else -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                        }
                    }
                }

                // Vector shapes, redaction, strokes & signatures overlay
                Canvas(modifier = Modifier.fillMaxSize()) {
                    fun drawShapeOverlay(sh: PdfShapeAnnotation) {
                        val sx = sh.startX * size.width
                        val sy = sh.startY * size.height
                        val ex = sh.endX * size.width
                        val ey = sh.endY * size.height
                        val strokeW = (sh.strokeWidthRatio * size.width).coerceAtLeast(3f)
                        val left = min(sx, ex)
                        val top = min(sy, ey)
                        val rectW = abs(ex - sx)
                        val rectH = abs(ey - sy)
                        when (sh.type) {
                            PdfShapeType.REDACT_BLACK -> {
                                drawRect(color = Color.Black, topLeft = Offset(left, top), size = Size(rectW, rectH))
                            }
                            PdfShapeType.WHITEOUT -> {
                                drawRect(color = Color.White, topLeft = Offset(left, top), size = Size(rectW, rectH))
                                drawRect(
                                    color = Color(0xFFD0D5DD),
                                    topLeft = Offset(left, top),
                                    size = Size(rectW, rectH),
                                    style = Stroke(width = 1.5f)
                                )
                            }
                            PdfShapeType.RECTANGLE -> {
                                drawRect(
                                    color = Color(sh.colorArgb),
                                    topLeft = Offset(left, top),
                                    size = Size(rectW, rectH),
                                    style = Stroke(width = strokeW)
                                )
                            }
                            PdfShapeType.UNDERLINE, PdfShapeType.STRIKETHROUGH -> {
                                val lineY = (sy + ey) / 2f
                                drawLine(
                                    color = Color(sh.colorArgb),
                                    start = Offset(sx, lineY),
                                    end = Offset(ex, lineY),
                                    strokeWidth = strokeW.coerceAtLeast(3.5f),
                                    cap = StrokeCap.Round
                                )
                            }
                            PdfShapeType.ARROW -> {
                                val c = Color(sh.colorArgb)
                                drawLine(c, Offset(sx, sy), Offset(ex, ey), strokeWidth = strokeW, cap = StrokeCap.Round)
                                val angle = atan2((ey - sy).toDouble(), (ex - sx).toDouble())
                                val headLen = (strokeW * 4.5f).coerceIn(14f, 34f)
                                val a1 = angle - Math.PI / 6.0
                                val a2 = angle + Math.PI / 6.0
                                drawLine(
                                    c,
                                    Offset(ex, ey),
                                    Offset(ex - (headLen * cos(a1)).toFloat(), ey - (headLen * sin(a1)).toFloat()),
                                    strokeWidth = strokeW,
                                    cap = StrokeCap.Round
                                )
                                drawLine(
                                    c,
                                    Offset(ex, ey),
                                    Offset(ex - (headLen * cos(a2)).toFloat(), ey - (headLen * sin(a2)).toFloat()),
                                    strokeWidth = strokeW,
                                    cap = StrokeCap.Round
                                )
                            }
                        }
                    }

                    overlayEdits.shapes.forEach(::drawShapeOverlay)
                    activeShapeDraft?.let(::drawShapeOverlay)

                    val drawStroke: (List<PdfNormPoint>, Int, Float, Boolean) -> Unit = { pts, colorArgb, widthRatio, isHi ->
                        if (pts.isNotEmpty()) {
                            val c = if (isHi) Color(colorArgb).copy(alpha = 0.38f) else Color(colorArgb)
                            val strokeW = (widthRatio * size.width).coerceAtLeast(3f)
                            if (pts.size == 1) {
                                drawCircle(
                                    color = c,
                                    radius = strokeW / 2f,
                                    center = Offset(pts[0].x * size.width, pts[0].y * size.height)
                                )
                            } else {
                                val path = Path().apply {
                                    moveTo(pts[0].x * size.width, pts[0].y * size.height)
                                    for (i in 1 until pts.size) {
                                        lineTo(pts[i].x * size.width, pts[i].y * size.height)
                                    }
                                }
                                drawPath(
                                    path = path,
                                    color = c,
                                    style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }
                        }
                    }

                    overlayEdits.strokes.forEach { st ->
                        drawStroke(st.points, st.colorArgb, st.widthRatio, st.isHighlight)
                    }
                    if (activeDragPoints.isNotEmpty()) {
                        val isHi = toolMode == PdfToolMode.HIGHLIGHT
                        drawStroke(
                            activeDragPoints,
                            selectedColorArgb,
                            if (isHi) (penWidthRatio * 4.2f).coerceIn(0.02f, 0.045f) else penWidthRatio,
                            isHi
                        )
                    }

                    // Render vector Fill & Sign signatures
                    overlayEdits.signatures.forEach { sig ->
                        val boxW = sig.widthRatio * size.width
                        val boxH = sig.heightRatio * size.height
                        val left = (sig.x * size.width - boxW / 2f).coerceIn(4f, (size.width - boxW - 4f).coerceAtLeast(4f))
                        val top = (sig.y * size.height - boxH / 2f).coerceIn(4f, (size.height - boxH - 4f).coerceAtLeast(4f))
                        val sigColor = Color(sig.colorArgb)
                        val sigW = (size.width * 0.0045f).coerceIn(2.5f, 6f)
                        sig.strokes.forEach { pts ->
                            if (pts.size == 1) {
                                drawCircle(sigColor, sigW / 2f, Offset(left + pts[0].x * boxW, top + pts[0].y * boxH))
                            } else if (pts.size > 1) {
                                val path = Path().apply {
                                    moveTo(left + pts[0].x * boxW, top + pts[0].y * boxH)
                                    for (i in 1 until pts.size) {
                                        lineTo(left + pts[i].x * boxW, top + pts[i].y * boxH)
                                    }
                                }
                                drawPath(path, sigColor, style = Stroke(sigW, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            }
                        }
                    }

                    // Acrobat Edit Text mode: highlight detected PDF text boxes & active drag marquee
                    if (isEditMode && toolMode == PdfToolMode.EDIT_TEXT) {
                        val dashStroke = Stroke(
                            width = 2.2f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                        )
                        val acrobatBlue = Color(0xFF2563EB)
                        detectedTextBlocks.forEach { det ->
                            val alreadyEdited = overlayEdits.editTextBlocks.any { eb ->
                                val ox = min(eb.x + eb.width, det.x + det.width) - max(eb.x, det.x)
                                val oy = min(eb.y + eb.height, det.y + det.height) - max(eb.y, det.y)
                                ox > det.width * 0.4f && oy > det.height * 0.4f
                            }
                            if (!alreadyEdited) {
                                val tl = Offset(det.x * size.width, det.y * size.height)
                                val sz = Size(det.width * size.width, det.height * size.height)
                                drawRect(color = acrobatBlue.copy(alpha = 0.06f), topLeft = tl, size = sz)
                                drawRect(color = acrobatBlue.copy(alpha = 0.55f), topLeft = tl, size = sz, style = dashStroke)
                            }
                        }
                        editTextDragBox?.let { (p1, p2) ->
                            val l = min(p1.x, p2.x) * size.width
                            val t = min(p1.y, p2.y) * size.height
                            val rw = abs(p2.x - p1.x) * size.width
                            val rh = abs(p2.y - p1.y) * size.height
                            drawRect(color = acrobatBlue.copy(alpha = 0.14f), topLeft = Offset(l, t), size = Size(rw, rh))
                            drawRect(color = acrobatBlue, topLeft = Offset(l, t), size = Size(rw, rh), style = dashStroke)
                        }
                    }
                }

                // In-Place Acrobat Edited Text Blocks (matched background cover + styled wrapped text)
                overlayEdits.editTextBlocks.forEach { blk ->
                    val pxX = (blk.x * boxSize.width).roundToInt()
                    val pxY = (blk.y * boxSize.height).roundToInt()
                    val blkWidthDp = with(density) { (blk.width * boxSize.width).coerceAtLeast(36f).toDp() }
                    val blkMinHeightDp = with(density) { (blk.height * boxSize.height).coerceAtLeast(18f).toDp() }
                    val scaledSp = with(density) {
                        (blk.fontSizeRatio * boxSize.width).coerceIn(10f, 72f).toSp()
                    }
                    val textAlign = when (blk.align) {
                        PdfTextAlign.LEFT -> TextAlign.Start
                        PdfTextAlign.CENTER -> TextAlign.Center
                        PdfTextAlign.RIGHT -> TextAlign.End
                    }
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(pxX, pxY) }
                            .width(blkWidthDp)
                            .then(
                                Modifier
                                    .background(if (blk.coverBackground) Color(blk.bgColorArgb) else Color.Transparent)
                                    .then(
                                        if (isEditMode && toolMode == PdfToolMode.EDIT_TEXT) {
                                            Modifier.border(1.dp, Color(0xFF2563EB).copy(alpha = 0.7f))
                                        } else Modifier
                                    )
                                    .then(
                                        if (isEditMode) Modifier.clickable { onTapExistingEditBlock(blk) }
                                        else Modifier
                                    )
                            )
                            .heightIn(min = blkMinHeightDp)
                            .padding(horizontal = 2.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = blk.text,
                            color = Color(blk.colorArgb),
                            fontSize = scaledSp,
                            lineHeight = scaledSp * 1.2f,
                            fontWeight = if (blk.bold) FontWeight.Bold else FontWeight.Normal,
                            fontStyle = if (blk.italic) FontStyle.Italic else FontStyle.Normal,
                            textAlign = textAlign,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Acrobat Stamp overlays
                overlayEdits.stamps.forEach { stamp ->
                    val pxX = (stamp.x * boxSize.width).roundToInt()
                    val pxY = (stamp.y * boxSize.height).roundToInt()
                    val stampColor = Color(stamp.colorArgb)
                    Surface(
                        color = stampColor.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(2.dp, stampColor),
                        modifier = Modifier
                            .offset { IntOffset((pxX - 58).coerceAtLeast(4), (pxY - 22).coerceAtLeast(4)) }
                            .graphicsLayer { rotationZ = -7f }
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = stamp.label.uppercase(Locale.US),
                                color = stampColor,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp,
                                letterSpacing = 1.sp
                            )
                            if (stamp.includeDate) {
                                Text(
                                    text = todayStr,
                                    color = stampColor,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                // Free Text (Fill & Sign) & Sticky Note overlays (tappable to edit/delete)
                overlayEdits.notes.forEach { note ->
                    val pxX = (note.x * boxSize.width).roundToInt()
                    val pxY = (note.y * boxSize.height).roundToInt()
                    val scaledSp = (note.sizeRatio * 460f).coerceIn(10f, 24f).sp
                    if (note.isFreeText) {
                        Text(
                            text = note.text,
                            color = Color(note.colorArgb),
                            fontSize = scaledSp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .offset { IntOffset(pxX, pxY) }
                                .then(
                                    if (isEditMode) Modifier.clickable { onTapExistingText(note) }
                                    else Modifier
                                )
                                .padding(horizontal = 2.dp, vertical = 1.dp)
                        )
                    } else {
                        Surface(
                            color = Color(0xE8FFFDE8),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, Color(note.colorArgb)),
                            modifier = Modifier
                                .offset { IntOffset(pxX, pxY) }
                                .then(
                                    if (isEditMode) Modifier.clickable { onTapExistingText(note) }
                                    else Modifier
                                )
                        ) {
                            Text(
                                text = note.text,
                                color = Color(note.colorArgb),
                                fontSize = scaledSp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Page ${displayIndex + 1} / $totalPages",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
