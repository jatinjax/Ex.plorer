package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import com.example.ui.theme.bottomBarSafeInsets
import com.example.ui.theme.topBarSafeInsets
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.NetworkClients
import com.example.model.NetworkProtocol
import com.example.model.RemoteFileItem
import com.example.model.SavedNetworkServer
import com.example.ui.theme.LocalXPlorerPalette
import com.example.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun RemoteServerBrowserScreen(
    server: SavedNetworkServer,
    localDestinationDir: File,
    uploadCandidates: List<File>,
    onEditServer: () -> Unit,
    onOpenDownloadedFile: (File) -> Unit,
    onDownloadedToLocal: (File) -> Unit,
    onShowMessage: (String) -> Unit,
    onClose: () -> Unit
) {
    val palette = LocalXPlorerPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val rootPath = if (server.protocol == NetworkProtocol.DLNA) "0" else NetworkClients.normalizePath(server.basePath)
    var pathStack by remember(server.id) { mutableStateOf(listOf(rootPath)) }
    val currentPath = pathStack.last()

    var items by remember { mutableStateOf<List<RemoteFileItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var showMkdirDialog by remember { mutableStateOf(false) }
    var showUploadDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }

    val supportsWrite = server.protocol == NetworkProtocol.FTP ||
        server.protocol == NetworkProtocol.WEBDAV ||
        server.protocol == NetworkProtocol.WIFI_DEVICE

    fun refresh() {
        scope.launch {
            loading = true
            statusMessage = null
            val res = withContext(Dispatchers.IO) {
                NetworkClients.listDirectory(server, currentPath)
            }
            if (res.success) {
                items = res.data.orEmpty()
                if (res.message.isNotBlank()) statusMessage = res.message
            } else {
                items = emptyList()
                statusMessage = res.message.ifBlank { "Connection error" }
            }
            loading = false
        }
    }

    LaunchedEffect(server, currentPath) { refresh() }

    BackHandler {
        if (pathStack.size > 1) {
            pathStack = pathStack.dropLast(1)
        } else {
            onClose()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
                Column(modifier = Modifier.topBarSafeInsets()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = server.label.ifBlank { server.host },
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${server.protocol.shortLabel} • $currentPath",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (supportsWrite) {
                            IconButton(onClick = { showMkdirDialog = true }, modifier = Modifier.size(44.dp)) {
                                Icon(Icons.Default.CreateNewFolder, contentDescription = "New remote folder")
                            }
                            if (uploadCandidates.isNotEmpty()) {
                                IconButton(onClick = { showUploadDialog = true }, modifier = Modifier.size(44.dp)) {
                                    Icon(Icons.Default.UploadFile, contentDescription = "Upload file")
                                }
                            }
                        }
                        IconButton(onClick = onEditServer, modifier = Modifier.size(44.dp)) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit server")
                        }
                        IconButton(onClick = { refresh() }, modifier = Modifier.size(44.dp)) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                        }
                    }
                    if (loading) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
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
            statusMessage?.let { msg ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (pathStack.size > 1) {
                    item(key = "remote_parent_up") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { pathStack = pathStack.dropLast(1) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = "Up", tint = palette.folderAmber)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("..", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = palette.folderAmber)
                        }
                        HorizontalDivider()
                    }
                }

                if (!loading && items.isEmpty()) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            Text("No items in this directory", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    itemsIndexed(items, key = { idx, item -> "${idx}_${item.path}_${item.name}" }) { _, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (item.isDirectory) {
                                        pathStack = pathStack + item.path
                                    } else {
                                        scope.launch {
                                            loading = true
                                            val safeName = sanitizeRemoteFileName(item.name)
                                            val cacheFile = File(context.cacheDir, "remote_$safeName")
                                            val res = withContext(Dispatchers.IO) {
                                                NetworkClients.downloadFile(server, item, cacheFile)
                                            }
                                            loading = false
                                            if (res.success && res.data != null) {
                                                onOpenDownloadedFile(res.data)
                                            } else {
                                                onShowMessage(res.message.ifBlank { "Download failed" })
                                            }
                                        }
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (item.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
                                contentDescription = null,
                                tint = if (item.isDirectory) palette.folderAmber else MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    if (item.isDirectory) "Folder" else Formatters.formatBytes(item.sizeBytes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (!item.isDirectory) {
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            loading = true
                                            val safeName = sanitizeRemoteFileName(item.name)
                                            val dest = File(localDestinationDir, safeName)
                                            val res = withContext(Dispatchers.IO) {
                                                NetworkClients.downloadFile(server, item, dest)
                                            }
                                            loading = false
                                            if (res.success && res.data != null) {
                                                onDownloadedToLocal(res.data)
                                            } else {
                                                onShowMessage(res.message.ifBlank { "Download failed" })
                                            }
                                        }
                                    },
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Icon(Icons.Default.Download, contentDescription = "Download to folder", tint = palette.successEmerald)
                                }
                            }
                            if (supportsWrite) {
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            loading = true
                                            val res = withContext(Dispatchers.IO) {
                                                NetworkClients.deleteItem(server, item)
                                            }
                                            loading = false
                                            onShowMessage(if (res.success) "Deleted ${item.name}" else res.message)
                                            if (res.success) refresh()
                                        }
                                    },
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete remote item", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    if (showMkdirDialog) {
        AlertDialog(
            onDismissRequest = { showMkdirDialog = false },
            title = { Text("New Remote Folder") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val name = newFolderName.trim()
                        showMkdirDialog = false
                        newFolderName = ""
                        if (name.isNotEmpty()) {
                            scope.launch {
                                loading = true
                                val res = withContext(Dispatchers.IO) {
                                    NetworkClients.createDirectory(server, currentPath, name)
                                }
                                loading = false
                                onShowMessage(if (res.success) "Created \"$name\"" else res.message)
                                if (res.success) refresh()
                            }
                        }
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showMkdirDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showUploadDialog) {
        AlertDialog(
            onDismissRequest = { showUploadDialog = false },
            title = { Text("Upload to $currentPath") },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(uploadCandidates.take(30), key = { it.absolutePath }) { f ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showUploadDialog = false
                                    scope.launch {
                                        loading = true
                                        val res = withContext(Dispatchers.IO) {
                                            NetworkClients.uploadFile(server, currentPath, f)
                                        }
                                        loading = false
                                        onShowMessage(if (res.success) "Uploaded ${f.name}" else res.message)
                                        if (res.success) refresh()
                                    }
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.AutoMirrored.Filled.InsertDriveFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(Formatters.formatBytes(f.length()), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showUploadDialog = false }) { Text("Close") }
            }
        )
    }
}

private fun sanitizeRemoteFileName(raw: String): String {
    val cleaned = raw
        .substringAfterLast('/')
        .substringAfterLast('\\')
        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        .trimStart('.')
        .trim()
    return cleaned.ifBlank { "remote_download" }
}
