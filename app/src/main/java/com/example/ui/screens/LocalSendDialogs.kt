package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.QrMatrixGenerator
import com.example.model.IncomingSessionRequest
import com.example.model.InstalledAppInfo
import com.example.model.TransferHistoryEntry
import com.example.model.TransferProgressState
import com.example.model.TransferStatus
import com.example.model.WebShareSessionState
import com.example.ui.theme.LocalXPlorerPalette
import com.example.util.Formatters

@Composable
fun IncomingTransferDialog(
    request: IncomingSessionRequest,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onCopyText: (String) -> Unit
) {
    val palette = LocalXPlorerPalette.current
    AlertDialog(
        onDismissRequest = onDecline,
        title = {
            Column {
                Text("${request.senderAlias} ${request.shortIpTag}")
                Text(
                    text = "${request.senderModel} wants to send ${request.files.size} item(s)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (request.isTextOnly && !request.textPreview.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = request.textPreview,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 8,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            TextButton(onClick = { onCopyText(request.textPreview) }) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Copy Message")
                            }
                        }
                    }
                } else {
                    Text(
                        text = "Total size: ${Formatters.formatBytes(request.totalBytes)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.mediaTeal
                    )
                    LazyColumn(modifier = Modifier.heightIn(max = 220.dp)) {
                        items(request.files, key = { it.id }) { f ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.InsertDriveFile,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = f.fileName,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = Formatters.formatBytes(f.sizeBytes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDecline, modifier = Modifier.testTag("localsend_decline_btn")) {
                Text("Decline", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            Button(onClick = onAccept, modifier = Modifier.testTag("localsend_accept_btn")) {
                Text("Accept")
            }
        }
    )
}

@Composable
fun TransferProgressDialog(
    state: TransferProgressState,
    onCancel: () -> Unit,
    onOpenSavedFolder: ((String) -> Unit)?,
    onDismiss: () -> Unit
) {
    val palette = LocalXPlorerPalette.current
    val isFinished = state.status == TransferStatus.COMPLETED ||
        state.status == TransferStatus.FAILED ||
        state.status == TransferStatus.DECLINED ||
        state.status == TransferStatus.CANCELLED

    AlertDialog(
        onDismissRequest = { if (isFinished) onDismiss() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = when (state.status) {
                        TransferStatus.COMPLETED -> Icons.Default.CheckCircle
                        TransferStatus.FAILED, TransferStatus.DECLINED -> Icons.Default.ErrorOutline
                        else -> if (state.isSending) Icons.Default.Upload else Icons.Default.Download
                    },
                    contentDescription = null,
                    tint = when (state.status) {
                        TransferStatus.COMPLETED -> palette.successEmerald
                        TransferStatus.FAILED, TransferStatus.DECLINED -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.primary
                    }
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = if (state.isSending) "Sending to ${state.peerAlias}" else "Receiving from ${state.peerAlias}",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = state.status.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LinearProgressIndicator(
                    progress = { state.progressFraction },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${Formatters.formatBytes(state.bytesTransferred)} / ${Formatters.formatBytes(state.totalBytes)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (state.speedBytesPerSec > 0) {
                        Text(
                            text = "${Formatters.formatBytes(state.speedBytesPerSec)}/s",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.mediaTeal
                        )
                    }
                }
                if (!state.errorMessage.isNullOrBlank()) {
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                LazyColumn(modifier = Modifier.heightIn(max = 180.dp)) {
                    items(state.files, key = { it.fileId }) { f ->
                        val frac = if (f.totalBytes > 0) (f.transferredBytes.toFloat() / f.totalBytes).coerceIn(0f, 1f) else if (f.done) 1f else 0f
                        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = f.fileName,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = if (f.done) "Done" else "${(frac * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (f.done) palette.successEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            LinearProgressIndicator(
                                progress = { frac },
                                modifier = Modifier.fillMaxWidth().height(2.dp)
                            )
                        }
                    }
                }
            }
        },
        dismissButton = {
            if (!isFinished) {
                TextButton(onClick = onCancel) {
                    Text("Cancel", color = MaterialTheme.colorScheme.error)
                }
            } else if (!state.isSending && state.status == TransferStatus.COMPLETED && !state.savedDestinationPath.isNullOrBlank() && onOpenSavedFolder != null) {
                TextButton(onClick = { onOpenSavedFolder(state.savedDestinationPath) }) {
                    Text("Open Folder")
                }
            }
        },
        confirmButton = {
            if (isFinished) {
                Button(onClick = onDismiss) { Text("Done") }
            }
        }
    )
}

@Composable
fun ShareViaLinkDialog(
    session: WebShareSessionState,
    onCopiedUrl: () -> Unit,
    onStopSharing: () -> Unit
) {
    BackHandler(onBack = onStopSharing)
    val clipboard = LocalClipboardManager.current
    val qrMatrix = remember(session.url) { QrMatrixGenerator.encode(session.url) }

    AlertDialog(
        onDismissRequest = onStopSharing,
        icon = { Icon(Icons.Default.QrCode2, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Share via Link") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Scan the QR code or open this link in any browser on the same Wi-Fi network.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    color = Color.White,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.padding(4.dp)
                ) {
                    Canvas(modifier = Modifier.size(196.dp).padding(12.dp)) {
                        val n = qrMatrix.size
                        val cell = size.width / n.toFloat()
                        for (r in 0 until n) {
                            for (c in 0 until n) {
                                if (qrMatrix[r][c]) {
                                    drawRect(
                                        color = Color.Black,
                                        topLeft = Offset(c * cell, r * cell),
                                        size = Size(cell + 0.5f, cell + 0.5f)
                                    )
                                }
                            }
                        }
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = session.url,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        IconButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(session.url))
                                onCopiedUrl()
                            },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy share link", modifier = Modifier.size(18.dp))
                        }
                    }
                }

                Text(
                    text = "${session.files.size} file(s) shared • Downloads served: ${session.downloadCount}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onStopSharing,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Text("Stop Sharing")
            }
        }
    )
}

@Composable
fun SendTextDialog(
    onQueueText: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Send Text / Link") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Enter message or URL") },
                minLines = 3,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth().testTag("localsend_text_input")
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            Button(
                onClick = { onQueueText(text); onDismiss() },
                enabled = text.isNotBlank(),
                modifier = Modifier.testTag("localsend_text_confirm")
            ) {
                Text("Add to Queue")
            }
        }
    )
}

@Composable
fun PickAppForSendDialog(
    loadApps: suspend () -> List<InstalledAppInfo>,
    onPickApp: (InstalledAppInfo) -> Unit,
    onDismiss: () -> Unit
) {
    var apps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        apps = loadApps()
        loading = false
    }

    val filtered = remember(apps, query) {
        if (query.isBlank()) apps
        else apps.filter { it.label.contains(query, true) || it.packageName.contains(query, true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pick App APK to Send") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search installed apps...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (loading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                        items(filtered, key = { it.packageName }) { app ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPickApp(app); onDismiss() }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Android, contentDescription = null, tint = LocalXPlorerPalette.current.apkOrange)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(app.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${app.versionName} • ${Formatters.formatBytes(app.apkSizeBytes)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            HorizontalDivider(thickness = 0.5.dp)
                        }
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
fun ManualIpConnectDialog(
    defaultPort: Int,
    onConnect: (host: String, port: Int) -> Unit,
    onDismiss: () -> Unit
) {
    var ipText by remember { mutableStateOf("") }
    var portText by remember { mutableStateOf(defaultPort.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Connect by IP or #ID") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Enter full IP (e.g. 192.168.1.42) or quick subnet suffix (e.g. #42).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = ipText,
                    onValueChange = { ipText = it },
                    label = { Text("IP Address or #ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("localsend_manual_ip_input")
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Port") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            Button(
                onClick = {
                    val p = portText.toIntOrNull()?.coerceIn(1024, 65535) ?: defaultPort
                    onConnect(ipText.trim(), p)
                    onDismiss()
                },
                enabled = ipText.isNotBlank()
            ) {
                Text("Connect")
            }
        }
    )
}

@Composable
fun PinDialog(
    title: String,
    initialPin: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var pin by remember { mutableStateOf(initialPin) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Lock, contentDescription = null) },
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = pin,
                onValueChange = { pin = it },
                label = { Text("PIN (leave blank to disable)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            Button(onClick = { onConfirm(pin.trim()); onDismiss() }) { Text("Save") }
        }
    )
}

@Composable
fun TransferHistoryDialog(
    entries: List<TransferHistoryEntry>,
    onClearHistory: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    val palette = LocalXPlorerPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.History, contentDescription = null) },
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Transfer History")
                if (entries.isNotEmpty()) {
                    IconButton(onClick = onClearHistory, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = "Clear history", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        text = {
            if (entries.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                    Text("No transfers recorded yet", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 340.dp)) {
                    items(entries, key = { it.id }) { e ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (e.isSent) Icons.Default.Upload else Icons.Default.Download,
                                contentDescription = null,
                                tint = if (e.status == TransferStatus.COMPLETED) palette.successEmerald else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = e.fileSummary,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${if (e.isSent) "To" else "From"} ${e.peerAlias} • ${Formatters.formatBytes(e.totalBytes)} • ${Formatters.formatDate(e.timestamp)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = e.status.name.lowercase().replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (e.status == TransferStatus.COMPLETED) palette.successEmerald else MaterialTheme.colorScheme.error
                            )
                        }
                        HorizontalDivider(thickness = 0.5.dp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
