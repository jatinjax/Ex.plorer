package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.PdfNormPoint
import com.example.data.PdfPageTransform

data class PdfStampPreset(
    val label: String,
    val colorArgb: Int
)

val DEFAULT_PDF_STAMPS = listOf(
    PdfStampPreset("APPROVED", AndroidColor.rgb(22, 138, 62)),
    PdfStampPreset("CONFIDENTIAL", AndroidColor.rgb(198, 40, 40)),
    PdfStampPreset("DRAFT", AndroidColor.rgb(217, 119, 6)),
    PdfStampPreset("REVIEWED", AndroidColor.rgb(21, 101, 192)),
    PdfStampPreset("SIGNED", AndroidColor.rgb(46, 125, 50)),
    PdfStampPreset("URGENT", AndroidColor.rgb(183, 28, 28))
)

/**
 * Acrobat Fill & Sign style interactive signature pad.
 * Captures multi-stroke vector signatures normalized to 0..1 coordinates so they render crisply at any zoom.
 */
@Composable
fun PdfSignaturePadDialog(
    initialInkColor: Int = AndroidColor.rgb(16, 42, 114),
    onDismiss: () -> Unit,
    onSaveSignature: (strokes: List<List<PdfNormPoint>>, inkColorArgb: Int) -> Unit
) {
    val completedStrokes = remember { mutableStateListOf<List<PdfNormPoint>>() }
    var activeStroke by remember { mutableStateOf<List<PdfNormPoint>>(emptyList()) }
    var padSize by remember { mutableStateOf(IntSize.Zero) }
    var selectedInk by remember { mutableIntStateOf(initialInkColor) }

    val inkColors = remember {
        listOf(
            "Navy" to AndroidColor.rgb(16, 42, 114),
            "Black" to AndroidColor.rgb(20, 20, 20),
            "Crimson" to AndroidColor.rgb(180, 28, 28)
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Draw, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("Create Signature", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Sign inside the box below. After saving, tap anywhere on a PDF page to place your signature.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Ink:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    inkColors.forEach { (label, argb) ->
                        val selected = selectedInk == argb
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.4f),
                                    shape = CircleShape
                                )
                                .clickable { selectedInk = argb }
                                .testTag("pdf_sig_ink_${label.lowercase()}")
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = {
                            completedStrokes.clear()
                            activeStroke = emptyList()
                        },
                        modifier = Modifier.testTag("pdf_sig_clear")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Clear")
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White)
                        .border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                        .onSizeChanged { padSize = it }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    if (padSize.width > 0 && padSize.height > 0) {
                                        activeStroke = listOf(
                                            PdfNormPoint(
                                                (offset.x / padSize.width).coerceIn(0.01f, 0.99f),
                                                (offset.y / padSize.height).coerceIn(0.01f, 0.99f)
                                            )
                                        )
                                    }
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    if (padSize.width > 0 && padSize.height > 0) {
                                        val pt = PdfNormPoint(
                                            (change.position.x / padSize.width).coerceIn(0.01f, 0.99f),
                                            (change.position.y / padSize.height).coerceIn(0.01f, 0.99f)
                                        )
                                        activeStroke = activeStroke + pt
                                    }
                                },
                                onDragEnd = {
                                    if (activeStroke.isNotEmpty()) {
                                        completedStrokes.add(activeStroke)
                                        activeStroke = emptyList()
                                    }
                                },
                                onDragCancel = {
                                    if (activeStroke.isNotEmpty()) {
                                        completedStrokes.add(activeStroke)
                                        activeStroke = emptyList()
                                    }
                                }
                            )
                        }
                        .testTag("pdf_signature_canvas")
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        // Baseline guide
                        val baseY = size.height * 0.78f
                        drawLine(
                            color = Color(0xFFD0D5DD),
                            start = Offset(20f, baseY),
                            end = Offset(size.width - 20f, baseY),
                            strokeWidth = 2f
                        )
                        val strokeColor = Color(selectedInk)
                        val strokeStyle = Stroke(width = 5.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        val all = completedStrokes + listOfNotNull(activeStroke.takeIf { it.isNotEmpty() })
                        all.forEach { pts ->
                            if (pts.size == 1) {
                                drawCircle(
                                    color = strokeColor,
                                    radius = 3f,
                                    center = Offset(pts[0].x * size.width, pts[0].y * size.height)
                                )
                            } else if (pts.size > 1) {
                                val path = Path().apply {
                                    moveTo(pts[0].x * size.width, pts[0].y * size.height)
                                    for (i in 1 until pts.size) {
                                        lineTo(pts[i].x * size.width, pts[i].y * size.height)
                                    }
                                }
                                drawPath(path, color = strokeColor, style = strokeStyle)
                            }
                        }
                    }
                    if (completedStrokes.isEmpty() && activeStroke.isEmpty()) {
                        Text(
                            "Draw your signature here",
                            color = Color(0xFF98A2B3),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSaveSignature(completedStrokes.toList(), selectedInk) },
                enabled = completedStrokes.isNotEmpty(),
                modifier = Modifier.testTag("pdf_sig_save_btn")
            ) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Use Signature")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/**
 * Acrobat Stamp picker (APPROVED, CONFIDENTIAL, DRAFT, REVIEWED, SIGNED, URGENT) with date option.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PdfStampPickerDialog(
    selectedLabel: String,
    includeDate: Boolean,
    onDismiss: () -> Unit,
    onSelectStamp: (label: String, colorArgb: Int, includeDate: Boolean) -> Unit
) {
    var currentLabel by remember { mutableStateOf(selectedLabel) }
    var currentColor by remember {
        mutableIntStateOf(
            DEFAULT_PDF_STAMPS.firstOrNull { it.label == selectedLabel }?.colorArgb
                ?: DEFAULT_PDF_STAMPS.first().colorArgb
        )
    }
    var withDate by remember { mutableStateOf(includeDate) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose PDF Stamp", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Select a stamp, then tap anywhere on a page to place it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DEFAULT_PDF_STAMPS.forEach { preset ->
                        val selected = preset.label == currentLabel
                        val stampColor = Color(preset.colorArgb)
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) stampColor.copy(alpha = 0.16f) else Color.Transparent,
                            border = BorderStroke(if (selected) 2.dp else 1.2.dp, stampColor),
                            modifier = Modifier
                                .clickable {
                                    currentLabel = preset.label
                                    currentColor = preset.colorArgb
                                }
                                .testTag("pdf_stamp_opt_${preset.label.lowercase()}")
                        ) {
                            Text(
                                text = preset.label,
                                color = stampColor,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp,
                                letterSpacing = 0.8.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { withDate = !withDate }
                ) {
                    Checkbox(
                        checked = withDate,
                        onCheckedChange = { withDate = it },
                        modifier = Modifier.testTag("pdf_stamp_include_date")
                    )
                    Text("Include today's date under stamp", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSelectStamp(currentLabel, currentColor, withDate) },
                modifier = Modifier.testTag("pdf_stamp_apply_btn")
            ) {
                Text("Select Stamp")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/**
 * Dialog for adding or editing Acrobat Free Text (Fill & Sign typewriter) or Sticky Comment Notes.
 */
@Composable
fun PdfTextAnnotationDialog(
    isFreeText: Boolean,
    isEditingExisting: Boolean,
    initialText: String,
    initialSizeRatio: Float = 0.026f,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onConfirm: (text: String, sizeRatio: Float) -> Unit
) {
    var text by remember { mutableStateOf(initialText) }
    var sizeRatio by remember { mutableStateOf(initialSizeRatio) }
    val sizePresets = remember {
        listOf("Small" to 0.020f, "Medium" to 0.028f, "Large" to 0.040f)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    isEditingExisting && isFreeText -> "Edit Text"
                    isEditingExisting -> "Edit Sticky Note"
                    isFreeText -> "Add Text (Fill & Sign)"
                    else -> "Add Sticky Note"
                },
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(if (isFreeText) "Type form text or label" else "Comment / Note") },
                    minLines = 2,
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pdf_text_dialog_input")
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Size:", style = MaterialTheme.typography.labelMedium)
                    sizePresets.forEach { (label, ratio) ->
                        FilterChip(
                            selected = kotlin.math.abs(sizeRatio - ratio) < 0.004f,
                            onClick = { sizeRatio = ratio },
                            label = { Text(label, fontSize = 11.sp) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(text.trim(), sizeRatio) },
                enabled = text.isNotBlank(),
                modifier = Modifier.testTag("pdf_text_dialog_confirm")
            ) {
                Text(if (isEditingExisting) "Update" else "Place")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (isEditingExisting && onDelete != null) {
                    TextButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("pdf_text_dialog_delete")
                    ) {
                        Icon(
                            Icons.Default.DeleteOutline,
                            contentDescription = "Delete annotation",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

/**
 * Adobe Acrobat-style Edit Text dialog for replacing or editing text directly in place on a PDF page.
 * Supports bold, italic, alignment, font size, ink color, and seamless page-matched background cover.
 */
@Composable
fun PdfEditTextDialog(
    isEditingExisting: Boolean,
    initialText: String,
    initialFontSizeRatio: Float,
    initialColorArgb: Int,
    sampledBgColorArgb: Int,
    initialBgColorArgb: Int = sampledBgColorArgb,
    initialCoverBackground: Boolean = true,
    initialBold: Boolean = false,
    initialItalic: Boolean = false,
    initialAlign: com.example.data.PdfTextAlign = com.example.data.PdfTextAlign.LEFT,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onConfirm: (
        text: String,
        fontSizeRatio: Float,
        colorArgb: Int,
        bgColorArgb: Int,
        coverBackground: Boolean,
        bold: Boolean,
        italic: Boolean,
        align: com.example.data.PdfTextAlign
    ) -> Unit
) {
    var text by remember { mutableStateOf(initialText) }
    var fontSizeRatio by remember { mutableStateOf(initialFontSizeRatio.coerceIn(0.012f, 0.065f)) }
    var textColorArgb by remember { mutableIntStateOf(initialColorArgb) }
    var bgMode by remember {
        mutableStateOf(
            when {
                !initialCoverBackground -> "transparent"
                initialBgColorArgb == AndroidColor.WHITE && sampledBgColorArgb != AndroidColor.WHITE -> "white"
                else -> "auto"
            }
        )
    }
    var bold by remember { mutableStateOf(initialBold) }
    var italic by remember { mutableStateOf(initialItalic) }
    var align by remember { mutableStateOf(initialAlign) }

    val textColors = remember {
        listOf(
            AndroidColor.rgb(24, 24, 27),
            AndroidColor.rgb(55, 65, 81),
            AndroidColor.rgb(29, 78, 216),
            AndroidColor.rgb(220, 38, 38),
            AndroidColor.rgb(21, 128, 61),
            AndroidColor.WHITE
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isEditingExisting) "Edit PDF Text" else "Edit Text in Place",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Replacement text (leave empty to erase original)") },
                    minLines = 2,
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pdf_edit_text_input")
                )

                // Style & Alignment Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = bold,
                        onClick = { bold = !bold },
                        label = { Text("B", fontWeight = FontWeight.ExtraBold) },
                        modifier = Modifier.testTag("pdf_edit_text_bold")
                    )
                    FilterChip(
                        selected = italic,
                        onClick = { italic = !italic },
                        label = { Text("I", fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, fontWeight = FontWeight.SemiBold) },
                        modifier = Modifier.testTag("pdf_edit_text_italic")
                    )
                    FilterChip(
                        selected = align == com.example.data.PdfTextAlign.LEFT,
                        onClick = { align = com.example.data.PdfTextAlign.LEFT },
                        label = { Text("L", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = align == com.example.data.PdfTextAlign.CENTER,
                        onClick = { align = com.example.data.PdfTextAlign.CENTER },
                        label = { Text("C", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = align == com.example.data.PdfTextAlign.RIGHT,
                        onClick = { align = com.example.data.PdfTextAlign.RIGHT },
                        label = { Text("R", fontSize = 11.sp) }
                    )
                }

                // Font Size Stepper
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Size:", style = MaterialTheme.typography.labelMedium)
                    OutlinedButton(
                        onClick = { fontSizeRatio = (fontSizeRatio - 0.003f).coerceAtLeast(0.012f) },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier.testTag("pdf_edit_text_size_dec")
                    ) { Text("A-") }
                    Text(
                        text = "${(fontSizeRatio * 600f).toInt()} pt",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedButton(
                        onClick = { fontSizeRatio = (fontSizeRatio + 0.003f).coerceAtMost(0.065f) },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier.testTag("pdf_edit_text_size_inc")
                    ) { Text("A+") }
                }

                // Text Ink Color Swatches
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Ink:", style = MaterialTheme.typography.labelMedium)
                    textColors.forEachIndexed { idx, argb ->
                        val selected = textColorArgb == argb
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.5f),
                                    shape = CircleShape
                                )
                                .clickable { textColorArgb = argb }
                                .testTag("pdf_edit_text_color_$idx")
                        )
                    }
                }

                // Background Cover Mode (covers original PDF text cleanly)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Cover:", style = MaterialTheme.typography.labelMedium)
                    FilterChip(
                        selected = bgMode == "auto",
                        onClick = { bgMode = "auto" },
                        label = { Text("Match Page", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = bgMode == "white",
                        onClick = { bgMode = "white" },
                        label = { Text("White", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = bgMode == "transparent",
                        onClick = { bgMode = "transparent" },
                        label = { Text("None", fontSize = 11.sp) }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cover = bgMode != "transparent"
                    val resolvedBg = if (bgMode == "white") AndroidColor.WHITE else sampledBgColorArgb
                    onConfirm(
                        text,
                        fontSizeRatio,
                        textColorArgb,
                        resolvedBg,
                        cover,
                        bold,
                        italic,
                        align
                    )
                },
                modifier = Modifier.testTag("pdf_edit_text_confirm")
            ) {
                Text(if (isEditingExisting) "Update Text" else "Apply Text")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (isEditingExisting && onDelete != null) {
                    TextButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("pdf_edit_text_delete")
                    ) {
                        Icon(
                            Icons.Default.DeleteOutline,
                            contentDescription = "Revert edited text",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Revert", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

/**
 * Acrobat Organize Pages grid dialog: reorder, rotate, duplicate, insert blank, or delete pages visually.
 */
@Composable
fun PdfOrganizePagesDialog(
    pages: List<PdfPageTransform>,
    bitmapCache: Map<Int, Bitmap>,
    onJumpToPage: (Int) -> Unit,
    onRotatePage: (Int) -> Unit,
    onDuplicatePage: (Int) -> Unit,
    onMovePage: (from: Int, to: Int) -> Unit,
    onDeletePage: (Int) -> Unit,
    onInsertBlankEnd: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(max = 640.dp),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Organize Pages",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "${pages.size} page${if (pages.size == 1) "" else "s"} — tap thumbnail to jump",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = onInsertBlankEnd,
                        modifier = Modifier.testTag("pdf_organize_add_blank")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Blank")
                    }
                    Spacer(Modifier.width(6.dp))
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(Modifier.height(10.dp))

                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                ) {
                    itemsIndexed(pages, key = { _, p -> p.pageId }) { idx, page ->
                        val bmp = page.sourcePageIndex?.let { bitmapCache[it] }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(0.76f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color.White)
                                        .clickable {
                                            onJumpToPage(idx)
                                            onDismiss()
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (bmp != null && !bmp.isRecycled) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "Page ${idx + 1}",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .graphicsLayer { rotationZ = page.rotationDegrees.toFloat() }
                                        )
                                    } else {
                                        Text(
                                            if (page.sourcePageIndex == null) "Blank Page" else "Page ${idx + 1}",
                                            color = Color.Gray,
                                            style = MaterialTheme.typography.labelMedium,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.88f),
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(4.dp)
                                    ) {
                                        Text(
                                            "${idx + 1}",
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }

                                Spacer(Modifier.height(4.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(
                                        onClick = { onMovePage(idx, idx - 1) },
                                        enabled = idx > 0,
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Move earlier", modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(
                                        onClick = { onMovePage(idx, idx + 1) },
                                        enabled = idx < pages.lastIndex,
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Move later", modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(
                                        onClick = { onRotatePage(idx) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Rotate", modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(
                                        onClick = { onDuplicatePage(idx) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate", modifier = Modifier.size(15.dp))
                                    }
                                    IconButton(
                                        onClick = { onDeletePage(idx) },
                                        enabled = pages.size > 1,
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "Delete page",
                                            tint = if (pages.size > 1) MaterialTheme.colorScheme.error else Color.Gray,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
