package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.AppPreferences
import com.example.model.FileOperationProgress
import com.example.model.FilePropertiesInfo
import com.example.model.PaneLayoutMode
import com.example.model.ThemeMode
import com.example.model.TreeNodeItem
import com.example.ui.theme.themePreviewSwatch
import com.example.util.Formatters
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun TextInputDialog(
    title: String,
    label: String,
    initialValue: String,
    confirmText: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var value by remember { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(value.trim()) },
                enabled = value.trim().isNotEmpty()
            ) {
                Text(confirmText)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ArchiveCreateDialog(
    defaultBaseName: String,
    itemCount: Int,
    onConfirm: (archiveName: String, format: com.example.data.ArchiveCompressionFormat) -> Unit,
    onDismiss: () -> Unit
) {
    var format by remember { mutableStateOf(com.example.data.ArchiveCompressionFormat.ZIP) }
    var name by remember { mutableStateOf("$defaultBaseName.${format.extension}") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Compress $itemCount item${if (itemCount == 1) "" else "s"}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Archive format",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    com.example.data.ArchiveCompressionFormat.entries.forEach { option ->
                        val selected = format == option
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    val base = name.trim()
                                        .removeSuffix(".zip")
                                        .removeSuffix(".7z")
                                        .removeSuffix(".rar")
                                        .ifBlank { defaultBaseName }
                                    format = option
                                    name = "$base.${option.extension}"
                                }
                                .testTag("archive_format_${option.extension}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = ".${option.extension.uppercase()}",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    maxLines = 1,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Archive name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("archive_name_input")
                )
                Text(
                    text = when (format) {
                        com.example.data.ArchiveCompressionFormat.SEVEN_ZIP ->
                            "7-Zip uses LZMA2 high-ratio compression."
                        com.example.data.ArchiveCompressionFormat.RAR ->
                            "RAR packs files & folders into a standard .rar archive readable by Ex.plorer, WinRAR & 7-Zip."
                        com.example.data.ArchiveCompressionFormat.ZIP ->
                            "ZIP offers fast universal compatibility."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name.trim(), format) },
                enabled = name.trim().isNotEmpty(),
                modifier = Modifier.testTag("archive_compress_confirm")
            ) {
                Text("Compress")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun DeleteConfirmDialog(
    count: Int,
    recycleBinMode: com.example.model.RecycleBinMode,
    onConfirm: (useRecycleBin: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var moveToBin by remember(recycleBinMode) {
        mutableStateOf(recycleBinMode != com.example.model.RecycleBinMode.DISABLED)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    recycleBinMode == com.example.model.RecycleBinMode.ASK -> "Delete $count item(s)?"
                    moveToBin -> "Move to Recycle Bin?"
                    else -> "Delete Permanently?"
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    when {
                        moveToBin -> "Move $count selected item(s) to the Recycle Bin?"
                        else -> "Permanently delete $count selected item(s)? This cannot be undone."
                    }
                )
                if (recycleBinMode == com.example.model.RecycleBinMode.ASK) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { moveToBin = !moveToBin }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = moveToBin,
                            onCheckedChange = { moveToBin = it }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Move to Recycle bin", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(moveToBin) }) {
                Text(
                    if (moveToBin) "Move to Bin" else "Delete",
                    color = MaterialTheme.colorScheme.error
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun OperationProgressDialog(progress: FileOperationProgress) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(progress.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = progress.currentItem,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val fraction = if (progress.totalCount > 0) {
                    (progress.completedCount.toFloat() / progress.totalCount.toFloat()).coerceIn(0f, 1f)
                } else 0f
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                Text(
                    text = "${progress.completedCount} / ${progress.totalCount}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {}
    )
}

@Composable
fun PropertiesDialog(
    loadProperties: suspend () -> FilePropertiesInfo,
    onCopiedHash: () -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var info by remember { mutableStateOf<FilePropertiesInfo?>(null) }

    LaunchedEffect(Unit) {
        info = loadProperties()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(info?.name ?: "Properties", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            val data = info
            if (data == null) {
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Calculating size & checksums...", style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PropLine("Path", data.pathDisplay)
                    PropLine("Type", if (data.isDirectory) "Directory" else data.mimeType)
                    PropLine("Size", "${Formatters.formatBytes(data.sizeBytes)} (${data.sizeBytes} B)")
                    if (data.isDirectory) {
                        PropLine("Contains", "${data.fileCount} files, ${data.folderCount} folders")
                    }
                    PropLine("Permissions", data.permissions)
                    PropLine("Modified", Formatters.formatFullDate(data.lastModified))

                    if (data.md5 != null || data.sha1 != null || data.sha256 != null) {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Text("Checksums (tap to copy)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        data.md5?.let { HashRow("MD5", it) { clipboard.setText(AnnotatedString(it)); onCopiedHash() } }
                        data.sha1?.let { HashRow("SHA-1", it) { clipboard.setText(AnnotatedString(it)); onCopiedHash() } }
                        data.sha256?.let { HashRow("SHA-256", it) { clipboard.setText(AnnotatedString(it)); onCopiedHash() } }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun PropLine(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun HashRow(label: String, value: String, onCopy: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onCopy).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Default.ContentCopy, contentDescription = "Copy $label", modifier = Modifier.size(16.dp))
    }
}

@Composable
fun BatchRenameDialog(
    nodes: List<TreeNodeItem>,
    onApply: (prefix: String, suffix: String, find: String, replace: String, useNum: Boolean, startNum: Int) -> Unit,
    onDismiss: () -> Unit
) {
    var prefix by remember { mutableStateOf("") }
    var suffix by remember { mutableStateOf("") }
    var findText by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var useNumbering by remember { mutableStateOf(false) }

    val previewSample = remember(nodes, prefix, suffix, findText, replaceText, useNumbering) {
        nodes.take(3).mapIndexed { idx, item ->
            val ext = if (!item.isDirectory && item.name.contains('.')) "." + item.name.substringAfterLast('.') else ""
            val base = if (ext.isNotEmpty()) item.name.removeSuffix(ext) else item.name
            val replaced = if (findText.isNotEmpty()) base.replace(findText, replaceText) else base
            val num = if (useNumbering) String.format(Locale.US, "_%02d", idx + 1) else ""
            "${item.name}  →  $prefix$replaced$suffix$num$ext"
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Batch Rename (${nodes.size} items)") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = prefix, onValueChange = { prefix = it }, label = { Text("Prefix") }, singleLine = true)
                OutlinedTextField(value = suffix, onValueChange = { suffix = it }, label = { Text("Suffix") }, singleLine = true)
                OutlinedTextField(value = findText, onValueChange = { findText = it }, label = { Text("Find text") }, singleLine = true)
                OutlinedTextField(value = replaceText, onValueChange = { replaceText = it }, label = { Text("Replace with") }, singleLine = true)
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { useNumbering = !useNumbering },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = useNumbering, onCheckedChange = { useNumbering = it })
                    Text("Append sequential numbers (_01, _02...)")
                }
                HorizontalDivider()
                Text("Preview:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                previewSample.forEach { line ->
                    Text(line, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(prefix, suffix, findText, replaceText, useNumbering, 1) }) {
                Text("Rename All")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}



@Composable
fun PrivacyPolicyDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.PrivacyTip, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Privacy Policy") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Effective Date: November 19, 2026  •  Ex.plorer v${com.example.BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Ex.plorer operates locally on your device. We do not collect, track, sell, or upload your personal data, files, or analytics to external servers.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text("Permissions & Purpose", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                Text(
                    text = "• Storage & All Files Access: Used only to browse, organize, copy, move, search, compress/extract (ZIP/RAR/7z), and view/edit your files (including PDFs, Office docs & media).\n" +
                        "• Local Wi-Fi & Nearby Devices: Used only for user-initiated local network (LAN) transfers and the local HTTP file server. Location/GPS is never accessed.\n" +
                        "• Notifications: Optional alerts for local Wi-Fi transfers.\n" +
                        "• Launchable Apps Query: Used only by the built-in App Manager to view installed apps and export APKs locally.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text("Local Data Control", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                Text(
                    text = "Settings, bookmarks, transfer history, Vault files (with SHA-256 hashed PIN), and Recycle Bin items stay strictly on your device and can be cleared anytime or removed by uninstalling the app.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text("Contact", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                Text(
                    text = "Developer contact: naturalveggies@gmail.com",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("privacy_policy_close")) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun ThemeSwatchCard(
    mode: ThemeMode,
    selected: Boolean,
    onClick: () -> Unit
) {
    val swatch = themePreviewSwatch(mode)
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("theme_card_${mode.name}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 4-color live palette swatch badge
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(swatch.background)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(swatch.surface))
                Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(swatch.folderAccent))
                Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(swatch.primaryAccent))
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = mode.label,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = mode.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Active theme",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
fun ThemePickerDialog(
    currentTheme: ThemeMode,
    onSelectTheme: (ThemeMode) -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Ex.plorer Themes") },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(ThemeMode.entries) { mode ->
                    ThemeSwatchCard(
                        mode = mode,
                        selected = currentTheme == mode,
                        onClick = { onSelectTheme(mode) }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

private data class ResolutionPreset(
    val scale: Float,
    val label: String,
    val subtitle: String
)

private val resolutionPresets = listOf(
    ResolutionPreset(0.80f, "Compact HD (80%)", "High-density view — fit more folders & details"),
    ResolutionPreset(0.90f, "Dense (90%)", "Slightly smaller UI for dual-pane clarity"),
    ResolutionPreset(1.00f, "Native (100%)", "Device default resolution & DPI"),
    ResolutionPreset(1.15f, "Comfort (115%)", "Larger rows, icons & readable labels"),
    ResolutionPreset(1.30f, "Large (130%)", "Maximum legibility & touch targets")
)

@Composable
fun ResolutionSelectorContent(
    currentScale: Float,
    onSelectScale: (Float) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val metrics = context.resources.displayMetrics
    val pct = (currentScale * 100f).roundToInt()
    val effectiveDpi = (metrics.densityDpi * currentScale).roundToInt()
    val logicalW = (metrics.widthPixels / density.density).roundToInt()
    val logicalH = (metrics.heightPixels / density.density).roundToInt()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Scale: $pct% (${effectiveDpi} dpi)",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Screen: ${metrics.widthPixels}×${metrics.heightPixels} px  •  Effective: ${logicalW}×${logicalH} dp",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Slider(
            value = currentScale.coerceIn(0.70f, 1.40f),
            onValueChange = { raw ->
                val snapped = ((raw * 20f).roundToInt() / 20f).coerceIn(0.70f, 1.40f)
                onSelectScale(snapped)
            },
            valueRange = 0.70f..1.40f,
            modifier = Modifier.fillMaxWidth().testTag("resolution_slider")
        )

        resolutionPresets.forEach { preset ->
            val selected = kotlin.math.abs(currentScale - preset.scale) < 0.025f
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectScale(preset.scale) }
                    .testTag("resolution_preset_${(preset.scale * 100).roundToInt()}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = preset.label,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Text(
                            text = preset.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (selected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Selected scale",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ResolutionPickerDialog(
    currentScale: Float,
    onSelectScale: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.AspectRatio, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Display Resolution & Scale") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                ResolutionSelectorContent(
                    currentScale = currentScale,
                    onSelectScale = onSelectScale
                )
            }
        },
        dismissButton = {
            TextButton(onClick = { onSelectScale(1.0f) }) { Text("Reset 100%") }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}


