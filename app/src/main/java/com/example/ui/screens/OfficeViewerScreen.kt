package com.example.ui.screens

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import com.example.ui.theme.bottomAndImeSafeInsets
import com.example.ui.theme.bottomBarSafeInsets
import com.example.ui.theme.topBarSafeInsets
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.filled.FormatIndentIncrease
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.TextDecrease
import androidx.compose.material.icons.filled.TextIncrease
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material.icons.filled.Visibility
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FileSystemEngine
import com.example.data.OfficeDocumentParser
import com.example.data.OfficeDocumentWriter
import com.example.data.OfficePdfExporter
import com.example.data.SavedOfficeResult
import com.example.data.SavedPdfResult
import com.example.model.NodeRef
import com.example.model.OfficeDocKind
import com.example.model.ParsedOfficeDocument
import com.example.model.StyledTextRun
import com.example.model.TextAlignMode
import com.example.model.WordBlock
import com.example.ui.theme.LocalXPlorerPalette
import com.example.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun OfficeViewerScreen(
    title: String,
    nodeRef: NodeRef,
    mimeType: String,
    engine: FileSystemEngine,
    openInEditMode: Boolean = false,
    onOpenWithExternal: () -> Unit,
    onShare: () -> Unit,
    onCopiedCell: (String) -> Unit = {},
    onSaved: (SavedOfficeResult) -> Unit = {},
    onExportedPdf: (SavedPdfResult) -> Unit = {},
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalXPlorerPalette.current
    val scope = rememberCoroutineScope()

    var document by remember { mutableStateOf<ParsedOfficeDocument?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var fontScale by remember { mutableFloatStateOf(1.0f) }
    var paperMode by remember { mutableStateOf(false) }
    var pptOverviewMode by remember { mutableStateOf(false) }
    var currentSlideIndex by remember { mutableIntStateOf(0) }
    var activeSheetIndex by remember { mutableIntStateOf(0) }

    var isEditing by remember(nodeRef, openInEditMode) { mutableStateOf(openInEditMode) }
    var hasUnsavedChanges by remember(nodeRef) { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var isExportingPdf by remember { mutableStateOf(false) }
    var isPrinting by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }

    val undoStack = rememberOfficeUndoStack<ParsedOfficeDocument>(nodeRef)
    val canEditDocument = nodeRef is NodeRef.LocalFile || nodeRef is NodeRef.SafDoc

    fun applyDocumentEdit(updated: ParsedOfficeDocument) {
        document?.let { undoStack.pushSnapshot(it) }
        document = updated
        hasUnsavedChanges = true
    }

    // Hoisted unconditional zero-permission Photo Picker so neither Word nor PowerPoint
    // ever registers an ActivityResultLauncher inside conditional blocks or HorizontalPager.
    var pendingPhotoTargetSlide by remember { mutableStateOf<Int?>(null) }
    val officePhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val targetSlideIdx = pendingPhotoTargetSlide
        pendingPhotoTargetSlide = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bmp = withContext(Dispatchers.IO) {
                runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, bounds)
                    }
                    var sample = 1
                    while (maxOf(bounds.outWidth / sample, bounds.outHeight / sample) > 1200) sample *= 2
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(
                            stream,
                            null,
                            BitmapFactory.Options().apply {
                                inSampleSize = sample
                                inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                            }
                        )
                    }
                }.getOrNull()
            } ?: return@launch
            when (val cur = document) {
                is ParsedOfficeDocument.WordDocument -> {
                    applyDocumentEdit(cur.copy(blocks = cur.blocks + WordBlock.EmbeddedImage(bmp, "Inserted photo")))
                }
                is ParsedOfficeDocument.PresentationDocument -> {
                    val idx = (targetSlideIdx ?: currentSlideIndex).coerceIn(0, (cur.slides.size - 1).coerceAtLeast(0))
                    val target = cur.slides.getOrNull(idx) ?: return@launch
                    val updatedSlides = cur.slides.toMutableList().apply {
                        set(idx, target.copy(images = target.images + bmp))
                    }
                    applyDocumentEdit(cur.copy(slides = updatedSlides))
                }
                else -> Unit
            }
        }
    }

    fun launchOfficePhotoPicker(slideIndex: Int? = null) {
        pendingPhotoTargetSlide = slideIndex
        runCatching {
            officePhotoPicker.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }.onFailure {
            pendingPhotoTargetSlide = null
            onCopiedCell("Unable to open photo picker")
        }
    }

    fun handleAttemptClose() {
        if (hasUnsavedChanges) {
            showDiscardDialog = true
        } else {
            onClose()
        }
    }

    BackHandler(onBack = ::handleAttemptClose)

    LaunchedEffect(nodeRef) {
        isLoading = true
        errorMessage = null
        document = null
        undoStack.clear()
        currentSlideIndex = 0
        activeSheetIndex = 0
        val parsed = withContext(Dispatchers.IO) {
            OfficeDocumentParser.parseFromNode(context, engine, title, nodeRef, mimeType)
        }
        parsed.onSuccess { doc ->
            document = doc
        }.onFailure { err ->
            errorMessage = err.message ?: "Unable to preview this Office document."
        }
        isLoading = false
    }

    fun triggerExportPdf() {
        val currentDoc = document ?: return
        if (isExportingPdf) return
        isExportingPdf = true
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                OfficePdfExporter.exportOfficeDocumentToPdf(
                    context = context,
                    engine = engine,
                    sourceRef = nodeRef,
                    sourceTitle = title,
                    document = currentDoc
                )
            }
            isExportingPdf = false
            res.onSuccess { savedPdf ->
                onExportedPdf(savedPdf)
                onCopiedCell("Exported PDF: ${savedPdf.title}")
            }.onFailure { err ->
                onCopiedCell(err.message ?: "PDF export failed")
            }
        }
    }

    fun triggerPrint() {
        val currentDoc = document ?: return
        if (isPrinting) return
        isPrinting = true
        scope.launch {
            val res = com.example.data.DocumentPrintHelper.printOfficeDocument(
                context = context,
                title = title,
                document = currentDoc
            )
            isPrinting = false
            res.onFailure { err ->
                onCopiedCell(err.message ?: "Unable to print document")
            }
        }
    }

    fun triggerSave(saveAsCopy: Boolean, closeAfter: Boolean = false) {
        val currentDoc = document ?: return
        if (isSaving) return
        isSaving = true
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                OfficeDocumentWriter.saveOfficeDocument(
                    context = context,
                    engine = engine,
                    originalRef = nodeRef,
                    originalTitle = title,
                    document = currentDoc,
                    saveAsCopy = saveAsCopy
                )
            }
            isSaving = false
            res.onSuccess { saved ->
                hasUnsavedChanges = false
                if (!saveAsCopy) {
                    isEditing = false
                }
                onSaved(saved)
                if (closeAfter) {
                    onClose()
                }
            }.onFailure { err ->
                onCopiedCell(err.message ?: "Failed to save document")
            }
        }
    }

    val detectedKind = document?.kind ?: when {
        Formatters.isPowerPointName(title, mimeType) -> OfficeDocKind.POWERPOINT
        Formatters.isExcelName(title, mimeType) -> OfficeDocKind.EXCEL
        else -> OfficeDocKind.WORD
    }

    val kindAccent = when (detectedKind) {
        OfficeDocKind.WORD -> palette.expandTriangle
        OfficeDocKind.POWERPOINT -> palette.apkOrange
        OfficeDocKind.EXCEL -> palette.successEmerald
    }
    val kindIcon = when (detectedKind) {
        OfficeDocKind.WORD -> Icons.AutoMirrored.Filled.Article
        OfficeDocKind.POWERPOINT -> Icons.Default.Slideshow
        OfficeDocKind.EXCEL -> Icons.Default.TableChart
    }

    val subtitleText = when (val doc = document) {
        is ParsedOfficeDocument.WordDocument -> buildString {
            append(if (isEditing) "Editing Word" else "Word")
            if (doc.wordCount > 0) append(" • ${doc.wordCount} words")
            if (doc.isLegacyBinary) append(" • Legacy .doc")
            if (hasUnsavedChanges) append(" • Unsaved")
        }
        is ParsedOfficeDocument.PresentationDocument -> buildString {
            append(if (isEditing) "Editing PowerPoint" else "PowerPoint")
            append(" • Slide ${(currentSlideIndex + 1).coerceAtMost(doc.slides.size.coerceAtLeast(1))} of ${doc.slides.size}")
            if (doc.isLegacyBinary) append(" • Legacy .ppt")
            if (hasUnsavedChanges) append(" • Unsaved")
        }
        is ParsedOfficeDocument.SpreadsheetDocument -> {
            val activeSheet = doc.sheets.getOrNull(activeSheetIndex)
            buildString {
                append(if (isEditing) "Editing Excel" else "Excel")
                append(" • ${doc.sheets.size} sheet${if (doc.sheets.size == 1) "" else "s"}")
                if (activeSheet != null) {
                    append(" • ${activeSheet.rows.size}×${activeSheet.columnCount}")
                }
                if (doc.isLegacyBinary) append(" • Legacy .xls")
                if (hasUnsavedChanges) append(" • Unsaved")
            }
        }
        null -> "${detectedKind.label} Reader"
    }

    val searchMatchCount = remember(document, searchQuery, activeSheetIndex) {
        val q = searchQuery.trim()
        if (q.isEmpty()) 0
        else when (val doc = document) {
            is ParsedOfficeDocument.WordDocument -> doc.blocks.sumOf { block ->
                when (block) {
                    is WordBlock.Paragraph -> countOccurrences(block.plainText, q)
                    is WordBlock.Table -> block.rows.sumOf { row -> row.sumOf { countOccurrences(it, q) } }
                    else -> 0
                }
            }
            is ParsedOfficeDocument.PresentationDocument -> doc.slides.count {
                it.searchableText().contains(q, ignoreCase = true)
            }
            is ParsedOfficeDocument.SpreadsheetDocument -> {
                val sheet = doc.sheets.getOrNull(activeSheetIndex)
                sheet?.rows?.sumOf { row -> row.count { it.value.contains(q, ignoreCase = true) } } ?: 0
            }
            null -> 0
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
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
                            modifier = Modifier.size(48.dp).testTag("office_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close document reader")
                        }
                        Surface(
                            color = kindAccent.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.size(32.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = kindIcon,
                                    contentDescription = detectedKind.label,
                                    tint = kindAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (hasUnsavedChanges) kindAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("office_subtitle")
                            )
                        }

                        if (document != null && canEditDocument) {
                            if (isEditing) {
                                IconButton(
                                    onClick = {
                                        val cur = document ?: return@IconButton
                                        undoStack.undo(cur)?.let { prev ->
                                            document = prev
                                            hasUnsavedChanges = true
                                        }
                                    },
                                    enabled = undoStack.canUndo,
                                    modifier = Modifier.size(38.dp).testTag("office_undo_btn")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = {
                                        val cur = document ?: return@IconButton
                                        undoStack.redo(cur)?.let { next ->
                                            document = next
                                            hasUnsavedChanges = true
                                        }
                                    },
                                    enabled = undoStack.canRedo,
                                    modifier = Modifier.size(38.dp).testTag("office_redo_btn")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo", modifier = Modifier.size(18.dp))
                                }
                            }

                            IconButton(
                                onClick = { isEditing = !isEditing },
                                modifier = Modifier.size(42.dp).testTag("office_edit_toggle")
                            ) {
                                Icon(
                                    imageVector = if (isEditing) Icons.Default.Visibility else Icons.Default.Edit,
                                    contentDescription = if (isEditing) "Switch to preview mode" else "Edit document",
                                    tint = if (isEditing) kindAccent else MaterialTheme.colorScheme.onSurface
                                )
                            }

                            if (isEditing || hasUnsavedChanges) {
                                IconButton(
                                    onClick = { triggerSave(saveAsCopy = false) },
                                    enabled = !isSaving,
                                    modifier = Modifier.size(42.dp).testTag("office_save_btn")
                                ) {
                                    if (isSaving) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.Save,
                                            contentDescription = "Save document",
                                            tint = if (hasUnsavedChanges) kindAccent else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { triggerSave(saveAsCopy = true) },
                                    enabled = !isSaving,
                                    modifier = Modifier.size(38.dp).testTag("office_save_copy_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.FileCopy,
                                        contentDescription = "Save a copy",
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { triggerExportPdf() },
                                    enabled = !isExportingPdf,
                                    modifier = Modifier.size(38.dp).testTag("office_export_pdf_btn")
                                ) {
                                    if (isExportingPdf) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.PictureAsPdf,
                                            contentDescription = "Export as PDF",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (document != null && !isEditing) {
                            IconButton(
                                onClick = {
                                    showSearchBar = !showSearchBar
                                    if (!showSearchBar) searchQuery = ""
                                },
                                modifier = Modifier.size(44.dp).testTag("office_search_toggle")
                            ) {
                                Icon(
                                    imageVector = if (showSearchBar) Icons.Default.Close else Icons.Default.Search,
                                    contentDescription = "Find in document"
                                )
                            }

                            document?.let { currentDoc ->
                                when (currentDoc) {
                                    is ParsedOfficeDocument.WordDocument -> {
                                        IconButton(
                                            onClick = { fontScale = (fontScale - 0.15f).coerceAtLeast(0.75f) },
                                            enabled = fontScale > 0.76f,
                                            modifier = Modifier.size(42.dp).testTag("office_font_decrease")
                                        ) {
                                            Icon(Icons.Default.TextDecrease, contentDescription = "Decrease text size")
                                        }
                                        IconButton(
                                            onClick = { fontScale = (fontScale + 0.15f).coerceAtMost(1.6f) },
                                            enabled = fontScale < 1.59f,
                                            modifier = Modifier.size(42.dp).testTag("office_font_increase")
                                        ) {
                                            Icon(Icons.Default.TextIncrease, contentDescription = "Increase text size")
                                        }
                                        IconButton(
                                            onClick = { paperMode = !paperMode },
                                            modifier = Modifier.size(42.dp).testTag("office_paper_toggle")
                                        ) {
                                            Icon(
                                                imageVector = if (paperMode) Icons.Default.DarkMode else Icons.Default.LightMode,
                                                contentDescription = "Toggle paper view"
                                            )
                                        }
                                    }
                                    is ParsedOfficeDocument.PresentationDocument -> {
                                        IconButton(
                                            onClick = { pptOverviewMode = !pptOverviewMode },
                                            modifier = Modifier.size(44.dp).testTag("office_ppt_mode_toggle")
                                        ) {
                                            Icon(
                                                imageVector = if (pptOverviewMode) Icons.Default.ViewCarousel else Icons.Default.ViewAgenda,
                                                contentDescription = if (pptOverviewMode) "Slide pager view" else "All slides overview"
                                            )
                                        }
                                    }
                                    is ParsedOfficeDocument.SpreadsheetDocument -> {
                                        IconButton(
                                            onClick = { fontScale = (fontScale - 0.15f).coerceAtLeast(0.8f) },
                                            enabled = fontScale > 0.81f,
                                            modifier = Modifier.size(42.dp)
                                        ) {
                                            Icon(Icons.Default.TextDecrease, contentDescription = "Smaller cells")
                                        }
                                        IconButton(
                                            onClick = { fontScale = (fontScale + 0.15f).coerceAtMost(1.45f) },
                                            enabled = fontScale < 1.44f,
                                            modifier = Modifier.size(42.dp)
                                        ) {
                                            Icon(Icons.Default.TextIncrease, contentDescription = "Larger cells")
                                        }
                                    }
                                }
                            }
                        }

                        if (document != null) {
                            IconButton(
                                onClick = { triggerPrint() },
                                enabled = !isPrinting,
                                modifier = Modifier.size(42.dp).testTag("office_print")
                            ) {
                                if (isPrinting) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Default.Print, contentDescription = "Print document")
                                }
                            }
                        }

                        if (!isEditing && (nodeRef is NodeRef.LocalFile || nodeRef is NodeRef.SafDoc || nodeRef is NodeRef.MediaItem)) {
                            IconButton(
                                onClick = onOpenWithExternal,
                                modifier = Modifier.size(44.dp).testTag("office_open_external")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open with external app")
                            }
                            IconButton(
                                onClick = onShare,
                                modifier = Modifier.size(44.dp).testTag("office_share")
                            ) {
                                Icon(Icons.Default.Share, contentDescription = "Share document")
                            }
                        }
                    }

                    if (isEditing && document?.isLegacyBinary == true) {
                        Surface(
                            color = kindAccent.copy(alpha = 0.12f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Legacy binary format — saving will create a modern .docx / .xlsx / .pptx file alongside the original.",
                                style = MaterialTheme.typography.labelSmall,
                                color = kindAccent,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }

                    AnimatedVisibility(visible = showSearchBar && document != null && !isEditing) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Find in ${detectedKind.label}…") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("office_search_input"),
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                                        }
                                    }
                                }
                            )
                            if (searchQuery.isNotBlank()) {
                                val unitLabel = when (document) {
                                    is ParsedOfficeDocument.PresentationDocument -> "slide"
                                    is ParsedOfficeDocument.SpreadsheetDocument -> "cell"
                                    else -> "hit"
                                }
                                Surface(
                                    color = kindAccent.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        text = "$searchMatchCount $unitLabel${if (searchMatchCount == 1) "" else "s"}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = kindAccent,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            when {
                isLoading -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(color = kindAccent)
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Opening ${detectedKind.label} document…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                errorMessage != null -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp)
                            .widthIn(max = 420.dp),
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
                            text = errorMessage ?: "Unable to preview document",
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(18.dp))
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

                else -> when (val doc = document) {
                    is ParsedOfficeDocument.WordDocument -> {
                        if (isEditing) {
                            WordDocumentEditorView(
                                doc = doc,
                                accentColor = Color(0xFF2B579A),
                                onRequestInsertPhoto = { launchOfficePhotoPicker(null) },
                                onUpdateDocument = ::applyDocumentEdit
                            )
                        } else {
                            WordDocumentReaderView(
                                doc = doc,
                                accentColor = kindAccent,
                                fontScale = fontScale,
                                paperMode = paperMode,
                                searchQuery = searchQuery.trim()
                            )
                        }
                    }
                    is ParsedOfficeDocument.PresentationDocument -> PowerPointReaderView(
                        doc = doc,
                        accentColor = Color(0xFFD24726),
                        overviewMode = pptOverviewMode,
                        isEditing = isEditing,
                        searchQuery = searchQuery.trim(),
                        currentSlideIndex = currentSlideIndex,
                        onSlideChanged = { currentSlideIndex = it },
                        onExitOverviewToSlide = { idx ->
                            currentSlideIndex = idx
                            pptOverviewMode = false
                        },
                        onRequestInsertPhoto = { slideIdx -> launchOfficePhotoPicker(slideIdx) },
                        onUpdateDocument = ::applyDocumentEdit
                    )
                    is ParsedOfficeDocument.SpreadsheetDocument -> ExcelReaderView(
                        doc = doc,
                        accentColor = Color(0xFF217346),
                        fontScale = fontScale,
                        isEditing = isEditing,
                        searchQuery = searchQuery.trim(),
                        activeSheetIndex = activeSheetIndex,
                        onSelectSheet = { activeSheetIndex = it },
                        onCopiedCell = onCopiedCell,
                        onUpdateDocument = ::applyDocumentEdit
                    )
                    null -> Unit
                }
            }
        }
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text("Unsaved changes") },
            text = { Text("Save your changes to this document before closing?") },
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

private enum class WordRibbonTab(val label: String) {
    HOME("Home"),
    INSERT("Insert"),
    FIND("Find")
}

@Composable
private fun WordDocumentEditorView(
    doc: ParsedOfficeDocument.WordDocument,
    accentColor: Color,
    onRequestInsertPhoto: () -> Unit,
    onUpdateDocument: (ParsedOfficeDocument.WordDocument) -> Unit
) {
    var activeTab by remember { mutableStateOf(WordRibbonTab.HOME) }
    var focusedBlockIndex by remember { mutableIntStateOf(0) }
    var showDocProperties by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }

    // Ensure at least one editable paragraph exists on the page so user can type immediately
    val blocks = doc.blocks
    val safeFocusIdx = focusedBlockIndex.coerceIn(0, (blocks.size - 1).coerceAtLeast(0))
    val focusedBlock = blocks.getOrNull(safeFocusIdx)
    val focusedPara = focusedBlock as? WordBlock.Paragraph
    val focusedFirstRun = focusedPara?.runs?.firstOrNull()

    fun updateBlocks(
        newBlocks: List<WordBlock>,
        newTitle: String = doc.title,
        newAuthor: String = doc.metadata.author
    ) {
        val wordCount = newBlocks.sumOf { block ->
            when (block) {
                is WordBlock.Paragraph -> block.plainText.split(Regex("\\s+")).count { it.isNotBlank() }
                is WordBlock.Table -> block.rows.sumOf { row ->
                    row.sumOf { cell -> cell.split(Regex("\\s+")).count { it.isNotBlank() } }
                }
                else -> 0
            }
        }
        onUpdateDocument(
            doc.copy(
                title = newTitle,
                metadata = doc.metadata.copy(title = newTitle, author = newAuthor),
                blocks = newBlocks,
                wordCount = wordCount
            )
        )
    }

    fun insertBlockAfterFocus(newBlock: WordBlock) {
        val next = blocks.toMutableList()
        val insertPos = if (blocks.isEmpty()) 0 else (safeFocusIdx + 1).coerceAtMost(blocks.size)
        next.add(insertPos, newBlock)
        focusedBlockIndex = insertPos
        updateBlocks(next)
    }

    fun mutateFocusedParagraph(
        bold: Boolean = focusedFirstRun?.bold ?: false,
        italic: Boolean = focusedFirstRun?.italic ?: false,
        underline: Boolean = focusedFirstRun?.underline ?: false,
        strike: Boolean = focusedFirstRun?.strikethrough ?: false,
        sizeSp: Float? = focusedFirstRun?.fontSizeSp,
        colorRgb: Int? = focusedFirstRun?.colorRgb,
        headingLevel: Int = focusedPara?.headingLevel ?: 0,
        listLevel: Int = focusedPara?.listLevel ?: -1,
        numbered: Boolean = focusedPara?.isNumberedList ?: false,
        align: TextAlignMode = focusedPara?.align ?: TextAlignMode.START
    ) {
        val target = focusedPara ?: return
        if (safeFocusIdx !in blocks.indices) return
        val next = blocks.toMutableList()
        next[safeFocusIdx] = target.copy(
            runs = listOf(
                StyledTextRun(
                    text = target.plainText,
                    bold = bold,
                    italic = italic,
                    underline = underline,
                    strikethrough = strike,
                    fontSizeSp = sizeSp,
                    colorRgb = colorRgb
                )
            ),
            headingLevel = headingLevel,
            listLevel = listLevel,
            isNumberedList = listLevel >= 0 && numbered,
            align = align
        )
        updateBlocks(next)
    }

    val findMatchCount = remember(blocks, findQuery) {
        val q = findQuery.trim()
        if (q.isEmpty()) 0
        else blocks.sumOf { b ->
            when (b) {
                is WordBlock.Paragraph -> countOccurrences(b.plainText, q)
                is WordBlock.Table -> b.rows.sumOf { row -> row.sumOf { countOccurrences(it, q) } }
                else -> 0
            }
        }
    }

    fun performWordReplace(replaceAll: Boolean) {
        val q = findQuery
        if (q.isEmpty()) return
        var replacedOnce = false
        val regex = Regex(Regex.escape(q), RegexOption.IGNORE_CASE)
        val updated = blocks.map { block ->
            if (!replaceAll && replacedOnce) return@map block
            when (block) {
                is WordBlock.Paragraph -> {
                    val text = block.plainText
                    if (!text.contains(q, ignoreCase = true)) block
                    else {
                        val newText = if (replaceAll) regex.replace(text, replaceQuery)
                        else {
                            replacedOnce = true
                            regex.replaceFirst(text, replaceQuery)
                        }
                        val firstRun = block.runs.firstOrNull()
                        block.copy(
                            runs = listOf(
                                StyledTextRun(
                                    text = newText,
                                    bold = firstRun?.bold ?: false,
                                    italic = firstRun?.italic ?: false,
                                    underline = firstRun?.underline ?: false,
                                    strikethrough = firstRun?.strikethrough ?: false,
                                    fontSizeSp = firstRun?.fontSizeSp,
                                    colorRgb = firstRun?.colorRgb
                                )
                            )
                        )
                    }
                }
                is WordBlock.Table -> {
                    val newRows = block.rows.map { row ->
                        row.map { cell ->
                            if (!replaceAll && replacedOnce) cell
                            else if (!cell.contains(q, ignoreCase = true)) cell
                            else if (replaceAll) regex.replace(cell, replaceQuery)
                            else {
                                replacedOnce = true
                                regex.replaceFirst(cell, replaceQuery)
                            }
                        }
                    }
                    WordBlock.Table(newRows)
                }
                else -> block
            }
        }
        updateBlocks(updated)
    }

    val paperBg = Color.White
    val paperInk = Color(0xFF1F2937)
    val paperHint = Color(0xFF9CA3AF)
    val paperBorder = Color(0xFFD1D5DB)

    Column(modifier = Modifier.fillMaxSize()) {
        // Microsoft Word Docked Ribbon (Home | Insert | Find)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Ribbon Tab Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(accentColor.copy(alpha = 0.08f))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WordRibbonTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (selected) accentColor else Color.Transparent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { activeTab = tab }
                                .testTag("word_ribbon_${tab.name.lowercase()}")
                        ) {
                            Text(
                                text = tab.label,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    // Quick Move / Delete for active block
                    if (blocks.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                if (safeFocusIdx > 0) {
                                    val next = blocks.toMutableList()
                                    val tmp = next[safeFocusIdx]
                                    next[safeFocusIdx] = next[safeFocusIdx - 1]
                                    next[safeFocusIdx - 1] = tmp
                                    focusedBlockIndex = safeFocusIdx - 1
                                    updateBlocks(next)
                                }
                            },
                            enabled = safeFocusIdx > 0,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.ArrowUpward, contentDescription = "Move paragraph up", modifier = Modifier.size(16.dp))
                        }
                        IconButton(
                            onClick = {
                                if (safeFocusIdx < blocks.lastIndex) {
                                    val next = blocks.toMutableList()
                                    val tmp = next[safeFocusIdx]
                                    next[safeFocusIdx] = next[safeFocusIdx + 1]
                                    next[safeFocusIdx + 1] = tmp
                                    focusedBlockIndex = safeFocusIdx + 1
                                    updateBlocks(next)
                                }
                            },
                            enabled = safeFocusIdx < blocks.lastIndex,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.ArrowDownward, contentDescription = "Move paragraph down", modifier = Modifier.size(16.dp))
                        }
                        IconButton(
                            onClick = {
                                if (safeFocusIdx in blocks.indices) {
                                    val next = blocks.toMutableList().apply { removeAt(safeFocusIdx) }
                                    focusedBlockIndex = (safeFocusIdx - 1).coerceAtLeast(0)
                                    updateBlocks(next)
                                }
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                Icons.Default.DeleteOutline,
                                contentDescription = "Delete selected block",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                // Active Ribbon Controls
                when (activeTab) {
                    WordRibbonTab.HOME -> {
                        val isBold = focusedFirstRun?.bold == true
                        val isItalic = focusedFirstRun?.italic == true
                        val isUnderline = focusedFirstRun?.underline == true
                        val isStrike = focusedFirstRun?.strikethrough == true
                        val curHeading = focusedPara?.headingLevel ?: 0
                        val curListLvl = focusedPara?.listLevel ?: -1
                        val isBullet = curListLvl >= 0 && focusedPara?.isNumberedList == false
                        val isNumbered = curListLvl >= 0 && focusedPara?.isNumberedList == true
                        val curAlign = focusedPara?.align ?: TextAlignMode.START
                        val curSize = focusedFirstRun?.fontSizeSp
                        val hasPara = focusedPara != null

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            // Style presets (Normal, H1, H2, H3, Sub)
                            listOf(0 to "Normal", 1 to "H1", 2 to "H2", 3 to "H3", -1 to "Sub").forEach { (lvl, lbl) ->
                                val sel = hasPara && curHeading == lvl
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (sel) accentColor.copy(alpha = 0.16f) else Color.Transparent,
                                    border = BorderStroke(1.dp, if (sel) accentColor else MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(enabled = hasPara) { mutateFocusedParagraph(headingLevel = lvl) }
                                ) {
                                    Text(
                                        lbl,
                                        fontSize = 11.sp,
                                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                        color = if (sel) accentColor else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            IconButton(
                                onClick = { mutateFocusedParagraph(bold = !isBold) },
                                enabled = hasPara,
                                modifier = Modifier.size(34.dp).testTag("word_fmt_bold")
                            ) {
                                Icon(
                                    Icons.Default.FormatBold,
                                    contentDescription = "Bold",
                                    tint = if (isBold) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            IconButton(
                                onClick = { mutateFocusedParagraph(italic = !isItalic) },
                                enabled = hasPara,
                                modifier = Modifier.size(34.dp).testTag("word_fmt_italic")
                            ) {
                                Icon(
                                    Icons.Default.FormatItalic,
                                    contentDescription = "Italic",
                                    tint = if (isItalic) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            IconButton(
                                onClick = { mutateFocusedParagraph(underline = !isUnderline) },
                                enabled = hasPara,
                                modifier = Modifier.size(34.dp).testTag("word_fmt_underline")
                            ) {
                                Icon(
                                    Icons.Default.FormatUnderlined,
                                    contentDescription = "Underline",
                                    tint = if (isUnderline) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            IconButton(
                                onClick = { mutateFocusedParagraph(strike = !isStrike) },
                                enabled = hasPara,
                                modifier = Modifier.size(34.dp).testTag("word_fmt_strike")
                            ) {
                                Icon(
                                    Icons.Default.FormatStrikethrough,
                                    contentDescription = "Strikethrough",
                                    tint = if (isStrike) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(19.dp)
                                )
                            }

                            // Font size stepper
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(enabled = hasPara) {
                                        val sizes = listOf<Float?>(null, 11f, 14f, 18f, 22f, 26f)
                                        val nextSize = sizes[(sizes.indexOf(curSize) + 1) % sizes.size]
                                        mutateFocusedParagraph(sizeSp = nextSize)
                                    }
                            ) {
                                Text(
                                    text = curSize?.toInt()?.let { "${it}pt" } ?: "Auto",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    mutateFocusedParagraph(
                                        listLevel = if (isBullet) -1 else curListLvl.coerceAtLeast(0),
                                        numbered = false
                                    )
                                },
                                enabled = hasPara,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.FormatListBulleted,
                                    contentDescription = "Bulleted list",
                                    tint = if (isBullet) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    mutateFocusedParagraph(
                                        listLevel = if (isNumbered) -1 else curListLvl.coerceAtLeast(0),
                                        numbered = !isNumbered
                                    )
                                },
                                enabled = hasPara,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    Icons.Default.FormatListNumbered,
                                    contentDescription = "Numbered list",
                                    tint = if (isNumbered) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            if (curListLvl >= 0) {
                                IconButton(
                                    onClick = { mutateFocusedParagraph(listLevel = (curListLvl - 1).coerceAtLeast(0)) },
                                    enabled = curListLvl > 0,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.FormatIndentDecrease, contentDescription = "Outdent", modifier = Modifier.size(17.dp))
                                }
                                IconButton(
                                    onClick = { mutateFocusedParagraph(listLevel = (curListLvl + 1).coerceAtMost(4)) },
                                    enabled = curListLvl < 4,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.FormatIndentIncrease, contentDescription = "Indent", modifier = Modifier.size(17.dp))
                                }
                            }

                            IconButton(
                                onClick = {
                                    val nextAlign = when (curAlign) {
                                        TextAlignMode.START -> TextAlignMode.CENTER
                                        TextAlignMode.CENTER -> TextAlignMode.END
                                        TextAlignMode.END -> TextAlignMode.START
                                    }
                                    mutateFocusedParagraph(align = nextAlign)
                                },
                                enabled = hasPara,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = when (curAlign) {
                                        TextAlignMode.CENTER -> Icons.Default.FormatAlignCenter
                                        TextAlignMode.END -> Icons.AutoMirrored.Filled.FormatAlignRight
                                        TextAlignMode.START -> Icons.AutoMirrored.Filled.FormatAlignLeft
                                    },
                                    contentDescription = "Cycle text alignment",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            OfficeColorSwatchRow(
                                label = "Ink:",
                                swatches = OFFICE_TEXT_COLORS,
                                selectedRgb = focusedFirstRun?.colorRgb,
                                onSelect = { rgb -> if (hasPara) mutateFocusedParagraph(colorRgb = rgb) }
                            )
                        }
                    }

                    WordRibbonTab.INSERT -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { insertBlockAfterFocus(WordBlock.Paragraph(listOf(StyledTextRun("")))) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("word_add_paragraph_btn")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Paragraph", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    insertBlockAfterFocus(WordBlock.Paragraph(listOf(StyledTextRun("Heading")), headingLevel = 1))
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("+ Heading", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    insertBlockAfterFocus(WordBlock.Paragraph(listOf(StyledTextRun("")), listLevel = 0, isNumberedList = false))
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.FormatListBulleted, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Bullet", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    insertBlockAfterFocus(WordBlock.Paragraph(listOf(StyledTextRun("")), listLevel = 0, isNumberedList = true))
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("word_add_numbered_btn")
                            ) {
                                Icon(Icons.Default.FormatListNumbered, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("1. List", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    insertBlockAfterFocus(WordBlock.Table(listOf(listOf("Column 1", "Column 2"), listOf("", ""))))
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("word_add_table_btn")
                            ) {
                                Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Table", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = onRequestInsertPhoto,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("word_insert_photo_btn")
                            ) {
                                Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Photo", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = { insertBlockAfterFocus(WordBlock.PageBreak) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("Page Break", fontSize = 12.sp)
                            }
                            FilterChip(
                                selected = showDocProperties,
                                onClick = { showDocProperties = !showDocProperties },
                                label = { Text("Doc Info", fontSize = 11.sp) }
                            )
                        }
                    }

                    WordRibbonTab.FIND -> {
                        OfficeFindReplaceBar(
                            findQuery = findQuery,
                            replaceQuery = replaceQuery,
                            matchCount = findMatchCount,
                            onFindChange = { findQuery = it },
                            onReplaceChange = { replaceQuery = it },
                            onReplaceNext = { performWordReplace(replaceAll = false) },
                            onReplaceAll = { performWordReplace(replaceAll = true) },
                            onClose = { activeTab = WordRibbonTab.HOME },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

        // Microsoft Word White Document Page Canvas
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
                    .testTag("word_editor_list")
            ) {
                item(key = "word_paper_sheet") {
                    Surface(
                        color = paperBg,
                        shape = RoundedCornerShape(4.dp),
                        shadowElevation = 4.dp,
                        border = BorderStroke(0.5.dp, paperBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 22.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Editable Document Title directly at top of page (Word style)
                            BasicTextField(
                                value = doc.title,
                                onValueChange = { updateBlocks(blocks, newTitle = it) },
                                textStyle = TextStyle(
                                    color = paperInk,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                cursorBrush = SolidColor(accentColor),
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("word_title_input"),
                                decorationBox = { inner ->
                                    if (doc.title.isEmpty()) {
                                        Text("Document Title", color = paperHint, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                                    }
                                    inner()
                                }
                            )

                            AnimatedVisibility(visible = showDocProperties) {
                                OutlinedTextField(
                                    value = doc.metadata.author,
                                    onValueChange = { updateBlocks(blocks, newAuthor = it) },
                                    label = { Text("Author") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("word_author_input")
                                )
                            }

                            HorizontalDivider(color = paperBorder.copy(alpha = 0.7f))

                            if (blocks.isEmpty()) {
                                TextButton(
                                    onClick = { updateBlocks(listOf(WordBlock.Paragraph(listOf(StyledTextRun(""))))) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Tap here to start typing on the page…", color = paperHint)
                                }
                            }

                            var numberedCounter = 0
                            blocks.forEachIndexed { index, block ->
                                val isFocused = index == safeFocusIdx
                                when (block) {
                                    is WordBlock.Paragraph -> {
                                        if (block.listLevel >= 0 && block.isNumberedList) {
                                            numberedCounter++
                                        } else {
                                            numberedCounter = 0
                                        }
                                        val firstRun = block.runs.firstOrNull()
                                        val isBold = firstRun?.bold == true || block.headingLevel in 1..4
                                        val isItalic = firstRun?.italic == true
                                        val isUnderline = firstRun?.underline == true
                                        val isStrike = firstRun?.strikethrough == true
                                        val textSizeSp = firstRun?.fontSizeSp ?: when (block.headingLevel) {
                                            1 -> 21f
                                            2 -> 18f
                                            3 -> 16f
                                            4 -> 15f
                                            -1 -> 15f
                                            else -> 14.5f
                                        }
                                        val textColor = firstRun?.colorRgb?.let { Color(0xFF000000.toInt() or it) }
                                            ?: when {
                                                block.headingLevel in 1..2 -> accentColor
                                                block.headingLevel == -1 -> Color(0xFF4B5563)
                                                else -> paperInk
                                            }
                                        val align = when (block.align) {
                                            TextAlignMode.CENTER -> TextAlign.Center
                                            TextAlignMode.END -> TextAlign.End
                                            TextAlignMode.START -> TextAlign.Start
                                        }
                                        val decoration = when {
                                            isUnderline && isStrike -> TextDecoration.combine(
                                                listOf(TextDecoration.Underline, TextDecoration.LineThrough)
                                            )
                                            isUnderline -> TextDecoration.Underline
                                            isStrike -> TextDecoration.LineThrough
                                            else -> TextDecoration.None
                                        }
                                        val indentDp = if (block.listLevel >= 0) (14 + block.listLevel * 18).dp else 0.dp

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(
                                                    if (isFocused) accentColor.copy(alpha = 0.05f) else Color.Transparent,
                                                    RoundedCornerShape(4.dp)
                                                )
                                                .clickable { focusedBlockIndex = index }
                                                .padding(vertical = 3.dp),
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            // Subtle Word-blue active paragraph indicator bar
                                            Box(
                                                modifier = Modifier
                                                    .width(3.dp)
                                                    .height(22.dp)
                                                    .background(
                                                        if (isFocused) accentColor else Color.Transparent,
                                                        RoundedCornerShape(2.dp)
                                                    )
                                            )
                                            Spacer(Modifier.width(6.dp + indentDp))
                                            if (block.listLevel >= 0) {
                                                Text(
                                                    text = if (block.isNumberedList) "$numberedCounter." else "•",
                                                    color = accentColor,
                                                    fontSize = textSizeSp.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(end = 8.dp)
                                                )
                                            }
                                            BasicTextField(
                                                value = block.plainText,
                                                onValueChange = { updatedText ->
                                                    val updatedRun = StyledTextRun(
                                                        text = updatedText,
                                                        bold = firstRun?.bold ?: false,
                                                        italic = firstRun?.italic ?: false,
                                                        underline = firstRun?.underline ?: false,
                                                        strikethrough = firstRun?.strikethrough ?: false,
                                                        fontSizeSp = firstRun?.fontSizeSp,
                                                        colorRgb = firstRun?.colorRgb
                                                    )
                                                    val next = blocks.toMutableList()
                                                    next[index] = block.copy(runs = listOf(updatedRun))
                                                    updateBlocks(next)
                                                },
                                                textStyle = TextStyle(
                                                    color = textColor,
                                                    fontSize = textSizeSp.sp,
                                                    lineHeight = (textSizeSp * 1.42f).sp,
                                                    fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
                                                    fontStyle = if (isItalic) FontStyle.Italic else FontStyle.Normal,
                                                    textDecoration = decoration,
                                                    textAlign = align
                                                ),
                                                cursorBrush = SolidColor(accentColor),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .defaultMinSize(minHeight = 26.dp)
                                                    .onFocusChanged { if (it.isFocused) focusedBlockIndex = index }
                                                    .testTag("word_para_input_$index"),
                                                decorationBox = { inner ->
                                                    if (block.plainText.isEmpty()) {
                                                        Text(
                                                            text = if (block.headingLevel > 0) "Type heading…" else "Type text…",
                                                            color = paperHint,
                                                            fontSize = textSizeSp.sp
                                                        )
                                                    }
                                                    inner()
                                                }
                                            )
                                        }
                                    }

                                    is WordBlock.Table -> {
                                        numberedCounter = 0
                                        val cols = block.rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { focusedBlockIndex = index }
                                                .padding(vertical = 4.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            if (isFocused) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text("Table:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = accentColor)
                                                    TextButton(
                                                        onClick = {
                                                            val next = blocks.toMutableList()
                                                            next[index] = block.copy(rows = block.rows + listOf(List(cols) { "" }))
                                                            updateBlocks(next)
                                                        },
                                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                                    ) { Text("+Row", fontSize = 11.sp) }
                                                    TextButton(
                                                        onClick = {
                                                            if (block.rows.size > 1) {
                                                                val next = blocks.toMutableList()
                                                                next[index] = block.copy(rows = block.rows.dropLast(1))
                                                                updateBlocks(next)
                                                            }
                                                        },
                                                        enabled = block.rows.size > 1,
                                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                                    ) { Text("-Row", fontSize = 11.sp) }
                                                    TextButton(
                                                        onClick = {
                                                            val next = blocks.toMutableList()
                                                            next[index] = block.copy(rows = block.rows.map { it + "" })
                                                            updateBlocks(next)
                                                        },
                                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                                    ) { Text("+Col", fontSize = 11.sp) }
                                                    TextButton(
                                                        onClick = {
                                                            if (cols > 1) {
                                                                val next = blocks.toMutableList()
                                                                next[index] = block.copy(rows = block.rows.map { if (it.size > 1) it.dropLast(1) else it })
                                                                updateBlocks(next)
                                                            }
                                                        },
                                                        enabled = cols > 1,
                                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                                    ) { Text("-Col", fontSize = 11.sp) }
                                                }
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState())
                                                    .border(
                                                        width = if (isFocused) 1.5.dp else 1.dp,
                                                        color = if (isFocused) accentColor else paperBorder
                                                    )
                                            ) {
                                                Column {
                                                    block.rows.forEachIndexed { rIdx, row ->
                                                        Row {
                                                            for (cIdx in 0 until cols) {
                                                                val cellVal = row.getOrElse(cIdx) { "" }
                                                                Box(
                                                                    modifier = Modifier
                                                                        .width(126.dp)
                                                                        .defaultMinSize(minHeight = 36.dp)
                                                                        .background(if (rIdx == 0) accentColor.copy(alpha = 0.10f) else Color.White)
                                                                        .border(0.5.dp, paperBorder)
                                                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                                                ) {
                                                                    BasicTextField(
                                                                        value = cellVal,
                                                                        onValueChange = { updatedText ->
                                                                            val mutableRows = block.rows.map { it.toMutableList() }.toMutableList()
                                                                            while (mutableRows[rIdx].size <= cIdx) mutableRows[rIdx].add("")
                                                                            mutableRows[rIdx][cIdx] = updatedText
                                                                            val next = blocks.toMutableList()
                                                                            next[index] = WordBlock.Table(mutableRows.map { it.toList() })
                                                                            updateBlocks(next)
                                                                        },
                                                                        textStyle = TextStyle(
                                                                            color = paperInk,
                                                                            fontSize = 13.sp,
                                                                            fontWeight = if (rIdx == 0) FontWeight.SemiBold else FontWeight.Normal
                                                                        ),
                                                                        cursorBrush = SolidColor(accentColor),
                                                                        modifier = Modifier
                                                                            .fillMaxWidth()
                                                                            .onFocusChanged { if (it.isFocused) focusedBlockIndex = index },
                                                                        decorationBox = { inner ->
                                                                            if (cellVal.isEmpty()) Text("…", color = paperHint, fontSize = 12.sp)
                                                                            inner()
                                                                        }
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    is WordBlock.EmbeddedImage -> {
                                        numberedCounter = 0
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 6.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .border(
                                                    width = if (isFocused) 2.dp else 0.5.dp,
                                                    color = if (isFocused) accentColor else paperBorder,
                                                    shape = RoundedCornerShape(6.dp)
                                                )
                                                .clickable { focusedBlockIndex = index }
                                        ) {
                                            if (!block.bitmap.isRecycled) {
                                                Image(
                                                    bitmap = block.bitmap.asImageBitmap(),
                                                    contentDescription = block.description,
                                                    contentScale = ContentScale.Fit,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(180.dp)
                                                        .padding(4.dp)
                                                )
                                            }
                                        }
                                    }

                                    WordBlock.PageBreak -> {
                                        numberedCounter = 0
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { focusedBlockIndex = index }
                                                .padding(vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            HorizontalDivider(modifier = Modifier.weight(1f), color = accentColor.copy(alpha = 0.45f))
                                            Text(
                                                text = "  PAGE BREAK  ",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = accentColor
                                            )
                                            HorizontalDivider(modifier = Modifier.weight(1f), color = accentColor.copy(alpha = 0.45f))
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(12.dp))
                            // Tap bottom of paper to add a new paragraph effortlessly (like Word)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .clickable {
                                        val next = blocks + WordBlock.Paragraph(listOf(StyledTextRun("")))
                                        focusedBlockIndex = next.lastIndex
                                        updateBlocks(next)
                                    },
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text(
                                    text = "+ Tap here to add a new paragraph…",
                                    fontSize = 13.sp,
                                    color = paperHint
                                )
                            }
                        }
                    }
                }
            }
        }

        // Microsoft Word Status Bar
        Surface(
            color = accentColor,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .bottomAndImeSafeInsets()
                    .padding(horizontal = 14.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Word • ${doc.wordCount} word${if (doc.wordCount == 1) "" else "s"} • ${blocks.size} block${if (blocks.size == 1) "" else "s"}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White
                )
                Text(
                    text = "Tap text on page to edit",
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.85f)
                )
            }
        }
    }
}

@Composable
private fun WordDocumentReaderView(
    doc: ParsedOfficeDocument.WordDocument,
    accentColor: Color,
    fontScale: Float,
    paperMode: Boolean,
    searchQuery: String
) {
    val listState = rememberLazyListState()
    val paperBg = if (paperMode) Color.White else MaterialTheme.colorScheme.surface
    val paperFg = if (paperMode) Color(0xFF1A1C1E) else MaterialTheme.colorScheme.onSurface
    val mutedFg = if (paperMode) Color(0xFF5A6068) else MaterialTheme.colorScheme.onSurfaceVariant
    val borderColor = if (paperMode) Color(0xFFDDE2E8) else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val highlightBg = MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 780.dp)
                .bottomBarSafeInsets()
                .testTag("word_reader_list")
        ) {
                if (doc.metadata.author.isNotBlank() || doc.metadata.modified.isNotBlank() || doc.isLegacyBinary) {
                    item(key = "word_meta_banner") {
                        Surface(
                            color = accentColor.copy(alpha = 0.10f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.24f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    if (doc.metadata.author.isNotBlank()) {
                                        Text(
                                            text = "Author: ${doc.metadata.author}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    if (doc.metadata.modified.isNotBlank()) {
                                        Text(
                                            text = "Updated ${doc.metadata.modified}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (doc.isLegacyBinary) {
                                        Text(
                                            text = "Legacy .doc binary text preview",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = accentColor
                                        )
                                    }
                                }
                                Text(
                                    text = "${doc.wordCount} words",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = accentColor
                                )
                            }
                        }
                    }
                }

                item(key = "word_sheet_top_cap") {
                    Surface(
                        color = paperBg,
                        shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
                        border = BorderStroke(1.dp, borderColor),
                        modifier = Modifier.fillMaxWidth().height(12.dp)
                    ) {}
                }

                if (doc.blocks.isEmpty()) {
                    item(key = "word_empty") {
                        Surface(
                            color = paperBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "This document has no readable text blocks.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = mutedFg,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(32.dp)
                            )
                        }
                    }
                } else {
                    itemsIndexed(
                        items = doc.blocks,
                        key = { index, _ -> "wb_$index" }
                    ) { blockIdx, block ->
                        val numberedOrdinal = if (block is WordBlock.Paragraph && block.listLevel >= 0 && block.isNumberedList) {
                            var ord = 1
                            var p = blockIdx - 1
                            while (p >= 0) {
                                val prev = doc.blocks[p]
                                if (prev is WordBlock.Paragraph && prev.listLevel >= 0 && prev.isNumberedList) {
                                    if (prev.listLevel == block.listLevel) ord++
                                    p--
                                } else break
                            }
                            ord
                        } else null
                        Surface(
                            color = paperBg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(width = 0.dp, color = Color.Transparent)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 5.dp)
                            ) {
                                when (block) {
                                    is WordBlock.Paragraph -> SelectionContainer {
                                        WordParagraphRow(
                                            paragraph = block,
                                            defaultColor = paperFg,
                                            mutedColor = mutedFg,
                                            accentColor = accentColor,
                                            fontScale = fontScale,
                                            searchQuery = searchQuery,
                                            highlightBg = highlightBg,
                                            numberedOrdinal = numberedOrdinal
                                        )
                                    }
                                    is WordBlock.Table -> OfficeTableBlock(
                                        rows = block.rows,
                                        textColor = paperFg,
                                        headerBg = accentColor.copy(alpha = 0.13f),
                                        borderColor = borderColor,
                                        fontScale = fontScale,
                                        searchQuery = searchQuery,
                                        highlightBg = highlightBg
                                    )
                                    is WordBlock.EmbeddedImage -> {
                                        if (!block.bitmap.isRecycled) {
                                            Image(
                                                bitmap = block.bitmap.asImageBitmap(),
                                                contentDescription = block.description,
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 8.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .border(1.dp, borderColor, RoundedCornerShape(8.dp))
                                            )
                                        }
                                    }
                                    WordBlock.PageBreak -> {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            HorizontalDivider(modifier = Modifier.weight(1f), color = borderColor)
                                            Text(
                                                text = "  Page break  ",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = mutedFg
                                            )
                                            HorizontalDivider(modifier = Modifier.weight(1f), color = borderColor)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "word_sheet_bottom_cap") {
                    Surface(
                        color = paperBg,
                        shape = RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp),
                        border = BorderStroke(1.dp, borderColor),
                        modifier = Modifier.fillMaxWidth().height(18.dp)
                    ) {}
                }
            }
    }
}

@Composable
internal fun WordParagraphRow(
    paragraph: WordBlock.Paragraph,
    defaultColor: Color,
    mutedColor: Color,
    accentColor: Color,
    fontScale: Float,
    searchQuery: String,
    highlightBg: Color,
    numberedOrdinal: Int? = null
) {
    val baseSizeSp = when (paragraph.headingLevel) {
        1 -> 22f
        2 -> 18.5f
        3 -> 16.5f
        4 -> 15.5f
        -1 -> 16f
        else -> 14.5f
    } * fontScale

    val baseWeight = when {
        paragraph.headingLevel in 1..4 -> FontWeight.Bold
        else -> FontWeight.Normal
    }

    val baseColor = when {
        paragraph.headingLevel == 1 -> accentColor
        paragraph.headingLevel == -1 -> mutedColor
        else -> defaultColor
    }

    val textAlign = when (paragraph.align) {
        TextAlignMode.CENTER -> TextAlign.Center
        TextAlignMode.END -> TextAlign.End
        TextAlignMode.START -> TextAlign.Start
    }

    val annotated = remember(paragraph.runs, fontScale, baseSizeSp, baseWeight, baseColor, searchQuery) {
        buildStyledAnnotatedString(
            runs = paragraph.runs,
            baseSizeSp = baseSizeSp,
            baseWeight = baseWeight,
            baseColor = baseColor,
            fontScale = fontScale,
            searchQuery = searchQuery,
            highlightBg = highlightBg
        )
    }

    val topSpace = when (paragraph.headingLevel) {
        1 -> 10.dp
        2 -> 8.dp
        3, 4 -> 6.dp
        else -> 0.dp
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = if (paragraph.listLevel >= 0) ((paragraph.listLevel * 14) + 6).dp else 0.dp,
                top = topSpace
            ),
        verticalAlignment = Alignment.Top
    ) {
        if (paragraph.listLevel >= 0) {
            val prefixGlyph = if (paragraph.isNumberedList && numberedOrdinal != null) {
                "$numberedOrdinal."
            } else {
                when (paragraph.listLevel % 3) {
                    0 -> "•"
                    1 -> "◦"
                    else -> "▪"
                }
            }
            Text(
                text = prefixGlyph,
                color = accentColor,
                fontSize = baseSizeSp.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(end = 8.dp)
            )
        }
        Text(
            text = annotated,
            textAlign = textAlign,
            lineHeight = (baseSizeSp * 1.48f).sp,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
internal fun OfficeTableBlock(
    rows: List<List<String>>,
    textColor: Color,
    headerBg: Color,
    borderColor: Color,
    fontScale: Float,
    searchQuery: String,
    highlightBg: Color
) {
    val maxCols = rows.maxOfOrNull { it.size } ?: 0
    if (maxCols == 0) return
    val hScroll = rememberScrollState()
    val cellWidth = (130f * fontScale).coerceIn(100f, 200f).dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .horizontalScroll(hScroll)
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, borderColor, RoundedCornerShape(8.dp))
        ) {
            rows.forEachIndexed { rIdx, row ->
                val isHeader = rIdx == 0 && rows.size > 1
                Row(
                    modifier = Modifier.background(if (isHeader) headerBg else Color.Transparent)
                ) {
                    for (c in 0 until maxCols) {
                        val cellText = row.getOrElse(c) { "" }
                        Box(
                            modifier = Modifier
                                .width(cellWidth)
                                .border(0.5.dp, borderColor)
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = highlightPlainText(cellText, searchQuery, highlightBg),
                                color = textColor,
                                fontSize = (13f * fontScale).sp,
                                fontWeight = if (isHeader) FontWeight.SemiBold else FontWeight.Normal,
                                lineHeight = (18f * fontScale).sp
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun buildStyledAnnotatedString(
    runs: List<StyledTextRun>,
    baseSizeSp: Float,
    baseWeight: FontWeight,
    baseColor: Color,
    fontScale: Float,
    searchQuery: String,
    highlightBg: Color
): AnnotatedString = buildAnnotatedString {
    val fullText = StringBuilder()
    runs.forEach { run ->
        val decorations = buildList {
            if (run.underline) add(TextDecoration.Underline)
            if (run.strikethrough) add(TextDecoration.LineThrough)
        }
        val decoration = when (decorations.size) {
            0 -> TextDecoration.None
            1 -> decorations.first()
            else -> TextDecoration.combine(decorations)
        }
        val runColor = run.colorRgb?.let { Color(0xFF000000.toInt() or it) } ?: baseColor
        val runSize = run.fontSizeSp?.let { (it * fontScale).sp } ?: baseSizeSp.sp
        val style = SpanStyle(
            color = runColor,
            fontSize = runSize,
            fontWeight = if (run.bold) FontWeight.Bold else baseWeight,
            fontStyle = if (run.italic) FontStyle.Italic else FontStyle.Normal,
            textDecoration = decoration
        )
        withStyle(style) {
            append(run.text)
        }
        fullText.append(run.text)
    }

    if (searchQuery.isNotBlank()) {
        val hay = fullText.toString().lowercase(Locale.US)
        val needle = searchQuery.lowercase(Locale.US)
        var start = hay.indexOf(needle)
        while (start >= 0) {
            addStyle(SpanStyle(background = highlightBg), start, start + needle.length)
            start = hay.indexOf(needle, start + needle.length)
        }
    }
}

internal fun highlightPlainText(
    text: String,
    searchQuery: String,
    highlightBg: Color
): AnnotatedString {
    if (searchQuery.isBlank() || text.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        val hay = text.lowercase(Locale.US)
        val needle = searchQuery.lowercase(Locale.US)
        var start = hay.indexOf(needle)
        while (start >= 0) {
            addStyle(SpanStyle(background = highlightBg, fontWeight = FontWeight.Bold), start, start + needle.length)
            start = hay.indexOf(needle, start + needle.length)
        }
    }
}

private fun countOccurrences(haystack: String, needle: String): Int {
    if (needle.isEmpty() || haystack.isEmpty()) return 0
    val hay = haystack.lowercase(Locale.US)
    val q = needle.lowercase(Locale.US)
    var count = 0
    var idx = hay.indexOf(q)
    while (idx >= 0) {
        count++
        idx = hay.indexOf(q, idx + q.length)
    }
    return count
}
