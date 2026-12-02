package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.WrapText
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FileOperationsHelper
import com.example.model.NodeRef
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalXPlorerPalette
import com.example.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun TextEditorScreen(
    title: String,
    nodeRef: NodeRef,
    readOnly: Boolean,
    ops: FileOperationsHelper,
    textEncoding: String = "utf-8",
    onSaved: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var content by remember { mutableStateOf("") }
    var isTruncated by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var isPrinting by remember { mutableStateOf(false) }
    var isEditing by remember { mutableStateOf(false) }
    var wordWrap by remember { mutableStateOf(true) }
    var showFind by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var isDirty by remember { mutableStateOf(false) }
    var showDiscardPrompt by remember { mutableStateOf(false) }

    val attemptClose = {
        if (isDirty) showDiscardPrompt = true else onClose()
    }
    BackHandler(onBack = attemptClose)

    LaunchedEffect(nodeRef, textEncoding) {
        isLoading = true
        val (loadedText, truncated) = withContext(Dispatchers.IO) {
            ops.readTextContentWithInfo(nodeRef, charsetName = textEncoding)
        }
        content = loadedText
        isTruncated = truncated
        isLoading = false
        isDirty = false
    }

    val effectiveReadOnly = readOnly || isTruncated
    val lines = remember(content) { content.split('\n') }
    val matchCount = remember(content, findQuery) {
        if (findQuery.isBlank()) 0
        else Regex(Regex.escape(findQuery), RegexOption.IGNORE_CASE).findAll(content).count()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
                Column(modifier = Modifier.topBarSafeInsets()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = attemptClose, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close editor")
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title + if (isDirty) " *" else "",
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${lines.size} lines • ${content.length} chars • $textEncoding" + when {
                                    isTruncated -> " (512 KB preview • Read-only)"
                                    readOnly -> " (Read-only)"
                                    else -> ""
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { showFind = !showFind }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Search, contentDescription = "Find in file")
                        }
                        IconButton(
                            onClick = {
                                if (!isLoading && !isPrinting) {
                                    isPrinting = true
                                    scope.launch {
                                        val res = com.example.data.DocumentPrintHelper.printTextContent(
                                            context = context,
                                            title = title,
                                            text = content
                                        )
                                        isPrinting = false
                                        res.onFailure { err ->
                                            onSaved(err.message ?: "Unable to print $title")
                                        }
                                    }
                                }
                            },
                            enabled = !isLoading && !isPrinting,
                            modifier = Modifier.size(48.dp).testTag("editor_print_btn")
                        ) {
                            Icon(Icons.Default.Print, contentDescription = "Print document")
                        }
                        IconButton(onClick = { wordWrap = !wordWrap }, modifier = Modifier.size(48.dp)) {
                            Icon(
                                Icons.AutoMirrored.Filled.WrapText,
                                contentDescription = "Toggle word wrap",
                                tint = if (wordWrap) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!effectiveReadOnly) {
                            if (isEditing) {
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            val ok = withContext(Dispatchers.IO) {
                                                ops.writeTextContent(nodeRef, content, charsetName = textEncoding)
                                            }
                                            if (ok) {
                                                isDirty = false
                                                isEditing = false
                                                onSaved("Saved $title")
                                            } else {
                                                onSaved("Failed to save $title")
                                            }
                                        }
                                    },
                                    modifier = Modifier.size(48.dp).testTag("editor_save_btn")
                                ) {
                                    Icon(Icons.Default.Save, contentDescription = "Save file", tint = MaterialTheme.colorScheme.primary)
                                }
                            } else {
                                IconButton(
                                    onClick = { isEditing = true },
                                    modifier = Modifier.size(48.dp).testTag("editor_edit_btn")
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit file")
                                }
                            }
                        }
                    }
                    if (showFind) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = findQuery,
                                onValueChange = { findQuery = it },
                                placeholder = { Text("Find text...") },
                                singleLine = true,
                                trailingIcon = {
                                    if (findQuery.isNotEmpty()) {
                                        IconButton(onClick = { findQuery = "" }) {
                                            Icon(Icons.Default.Close, contentDescription = "Clear")
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "$matchCount hits",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .bottomAndImeSafeInsets()
        ) {
            if (isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else if (isEditing) {
                val hScroll = rememberScrollState()
                val vScroll = rememberScrollState()
                val editorStyle = TextStyle(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onBackground
                )
                BasicTextField(
                    value = content,
                    onValueChange = {
                        content = it
                        isDirty = true
                    },
                    textStyle = editorStyle,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(vScroll)
                        .then(if (wordWrap) Modifier else Modifier.horizontalScroll(hScroll))
                        .padding(14.dp)
                        .testTag("editor_text_field")
                )
            } else {
                val hScroll = rememberScrollState()
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (wordWrap) Modifier else Modifier.horizontalScroll(hScroll))
                ) {
                    itemsIndexed(lines) { index, line ->
                        val isMatch = findQuery.isNotBlank() && line.contains(findQuery, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (isMatch) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    else MaterialTheme.colorScheme.background
                                )
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = String.format(Locale.US, "%4d", index + 1),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.width(42.dp)
                            )
                            Text(
                                text = line,
                                style = TextStyle(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    color = MaterialTheme.colorScheme.onBackground
                                ),
                                softWrap = wordWrap
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDiscardPrompt) {
        AlertDialog(
            onDismissRequest = { showDiscardPrompt = false },
            title = { Text("Discard Unsaved Changes?") },
            text = { Text("You have unsaved edits in $title.") },
            dismissButton = {
                TextButton(onClick = { showDiscardPrompt = false }) { Text("Keep Editing") }
            },
            confirmButton = {
                TextButton(onClick = {
                    showDiscardPrompt = false
                    onClose()
                }) {
                    Text("Discard", color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }
}

@Composable
fun HexViewerScreen(
    title: String,
    nodeRef: NodeRef,
    ops: FileOperationsHelper,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    val palette = LocalXPlorerPalette.current
    var rawBytes by remember { mutableStateOf(ByteArray(0)) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(nodeRef) {
        isLoading = true
        rawBytes = withContext(Dispatchers.IO) { ops.readHexSlice(nodeRef, 32 * 1024) }
        isLoading = false
    }

    val rows = remember(rawBytes) {
        val list = mutableListOf<HexRowData>()
        var offset = 0
        while (offset < rawBytes.size) {
            val end = (offset + 16).coerceAtMost(rawBytes.size)
            val slice = rawBytes.sliceArray(offset until end)
            val hexPart = buildString {
                for (i in 0 until 16) {
                    if (i == 8) append(' ')
                    if (i < slice.size) {
                        append(String.format(Locale.US, "%02X ", slice[i].toInt() and 0xFF))
                    } else {
                        append("   ")
                    }
                }
            }
            val asciiPart = buildString {
                slice.forEach { b ->
                    val c = b.toInt() and 0xFF
                    append(if (c in 32..126) c.toChar() else '.')
                }
            }
            list.add(HexRowData(String.format(Locale.US, "%08X", offset), hexPart.trimEnd(), asciiPart))
            offset += 16
        }
        list
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .topBarSafeInsets()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close hex viewer")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Hex: $title",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Showing ${Formatters.formatBytes(rawBytes.size.toLong())} (${rows.size} rows)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .bottomBarSafeInsets()
        ) {
            if (isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("OFFSET", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text("00 01 02 03 04 05 06 07  08 09 0A 0B 0C 0D 0E 0F", style = MaterialTheme.typography.labelSmall, color = palette.folderAmber)
                    Text("ASCII", style = MaterialTheme.typography.labelSmall, color = palette.mediaTeal)
                }
                HorizontalDivider()
                val hScroll = rememberScrollState()
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .horizontalScroll(hScroll)
                ) {
                    itemsIndexed(rows) { idx, row ->
                        Row(
                            modifier = Modifier
                                .background(
                                    if (idx % 2 == 0) MaterialTheme.colorScheme.background
                                    else MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)
                                )
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = row.offsetHex,
                                style = TextStyle(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = row.hexBytes,
                                style = TextStyle(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = row.ascii,
                                style = TextStyle(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    color = palette.mediaTeal
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class HexRowData(
    val offsetHex: String,
    val hexBytes: String,
    val ascii: String
)
