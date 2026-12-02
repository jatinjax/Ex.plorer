package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import com.example.ui.theme.bottomAndImeSafeInsets
import com.example.ui.theme.bottomBarSafeInsets
import com.example.ui.theme.topBarSafeInsets
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.FtpServerState
import com.example.data.LanDlnaScanner
import com.example.data.NetworkClients
import com.example.data.QrMatrixGenerator
import com.example.model.DiscoveredLanHost
import com.example.model.HistoryEntry
import com.example.model.NetworkProtocol
import com.example.model.SavedNetworkServer
import com.example.ui.theme.LocalXPlorerPalette
import com.example.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@Composable
fun QrCodeCard(
    text: String,
    modifier: Modifier = Modifier
) {
    val matrix = remember(text) { QrMatrixGenerator.encode(text) }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color.White,
        tonalElevation = 2.dp,
        modifier = modifier
    ) {
        Canvas(
            modifier = Modifier
                .size(144.dp)
                .padding(10.dp)
        ) {
            val count = matrix.size
            if (count <= 0) return@Canvas
            val cell = size.width / count.toFloat()
            for (r in 0 until count) {
                for (c in 0 until count) {
                    if (matrix[r][c]) {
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FtpServerScreen(
    ftpState: FtpServerState,
    sharedStorageRoot: File,
    appStorageRoot: File,
    currentFolderRoot: File? = null,
    removableRoots: List<Pair<String, File>> = emptyList(),
    hasAllFilesAccess: Boolean = true,
    onRequestAllFilesAccess: (() -> Unit)? = null,
    onRefreshNetwork: () -> Unit = {},
    onStartFtp: (File, Int, Boolean, String, String, Boolean) -> Unit,
    onStopFtp: () -> Unit,
    onCopiedUrl: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val palette = LocalXPlorerPalette.current
    val clipboard = LocalClipboardManager.current
    var selectedRoot by remember(sharedStorageRoot, appStorageRoot, hasAllFilesAccess) {
        val runningDir = ftpState.sharedDirPath.takeIf { ftpState.isRunning && it.isNotBlank() }?.let(::File)
        val defaultRoot = when {
            runningDir != null -> runningDir
            !hasAllFilesAccess && (!sharedStorageRoot.canRead() || sharedStorageRoot.listFiles() == null) -> {
                if (!appStorageRoot.exists()) runCatching { appStorageRoot.mkdirs() }
                if (appStorageRoot.canRead()) appStorageRoot else sharedStorageRoot
            }
            else -> sharedStorageRoot
        }
        mutableStateOf(defaultRoot)
    }
    var portText by remember { mutableStateOf(ftpState.port.toString()) }
    var allowAnonymous by remember { mutableStateOf(ftpState.allowAnonymous) }
    var username by remember { mutableStateOf(ftpState.username.ifBlank { "explorer" }) }
    var password by remember { mutableStateOf("explorer") }
    var readOnly by remember { mutableStateOf(ftpState.readOnly) }

    LaunchedEffect(ftpState.isRunning, ftpState.port, ftpState.sharedDirPath) {
        if (ftpState.isRunning) {
            if (ftpState.port > 0) portText = ftpState.port.toString()
            if (ftpState.sharedDirPath.isNotBlank()) {
                selectedRoot = File(ftpState.sharedDirPath)
            }
            allowAnonymous = ftpState.allowAnonymous
            if (ftpState.username.isNotBlank()) username = ftpState.username
            readOnly = ftpState.readOnly
        }
    }

    val isSharingPublicRoot = selectedRoot.absolutePath == sharedStorageRoot.absolutePath &&
        sharedStorageRoot.absolutePath != appStorageRoot.absolutePath

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().topBarSafeInsets().padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.size(48.dp).testTag("ftp_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Text("FTP Server", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (ftpState.isRunning) {
                        IconButton(
                            onClick = onRefreshNetwork,
                            modifier = Modifier.size(48.dp).testTag("ftp_refresh_ip_btn")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh network IP")
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .bottomAndImeSafeInsets()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Dns,
                            contentDescription = null,
                            tint = if (ftpState.isRunning) palette.successEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (ftpState.isRunning) {
                                    if (ftpState.activeClients > 0) {
                                        "FTP Server Running (${ftpState.activeClients} connected)"
                                    } else {
                                        "FTP Server Running"
                                    }
                                } else {
                                    "FTP Server Stopped"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = if (ftpState.isRunning) palette.successEmerald else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Supports Passive (PASV/EPSV) & Active (PORT) modes for FileZilla, Windows Explorer, macOS Finder, and Android FTP clients.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (ftpState.isRunning && ftpState.url.isNotEmpty()) {
                        val qrPayload = if (ftpState.allowAnonymous) {
                            ftpState.url
                        } else {
                            "ftp://${ftpState.username}@${ftpState.primaryHost.ifBlank { "127.0.0.1" }}:${ftpState.port}"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            QrCodeCard(text = qrPayload)
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                ftpState.allUrls.ifEmpty { listOf(ftpState.url) }.forEach { url ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.background,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = url,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = {
                                                    clipboard.setText(AnnotatedString(url))
                                                    onCopiedUrl()
                                                },
                                                modifier = Modifier.size(48.dp).testTag("ftp_copy_url_btn")
                                            ) {
                                                Icon(Icons.Default.ContentCopy, contentDescription = "Copy FTP URL", modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                                Text(
                                    text = buildString {
                                        append("Host: ${ftpState.primaryHost.ifBlank { "127.0.0.1" }} • Port: ${ftpState.port}\n")
                                        append(if (ftpState.allowAnonymous) "Login: Anonymous" else "Login: ${ftpState.username} (password required)")
                                        append(if (ftpState.readOnly) " • Read-only" else " • Read & Write")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (ftpState.isLocalOnlyNetwork) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "No Wi-Fi or Hotspot IP detected (listening on 127.0.0.1 only). Connect to Wi-Fi or turn on Hotspot, then tap Refresh.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = onRefreshNetwork) {
                                        Text("Refresh")
                                    }
                                }
                            }
                        }
                    }

                    if (!hasAllFilesAccess && isSharingPublicRoot && onRequestAllFilesAccess != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "All Files Access is not enabled. Shared Storage may appear empty over FTP until permission is granted.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = onRequestAllFilesAccess) {
                                    Text("Grant")
                                }
                            }
                        }
                    }

                    if (ftpState.error != null) {
                        Text(ftpState.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }

                    Text(
                        text = "Shared Folder: ${selectedRoot.absolutePath}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = selectedRoot.absolutePath == sharedStorageRoot.absolutePath,
                            onClick = { if (!ftpState.isRunning) selectedRoot = sharedStorageRoot },
                            label = { Text("Shared Storage") },
                            modifier = Modifier.testTag("ftp_root_shared")
                        )
                        if (currentFolderRoot != null &&
                            currentFolderRoot.isDirectory &&
                            currentFolderRoot.absolutePath != sharedStorageRoot.absolutePath &&
                            currentFolderRoot.absolutePath != appStorageRoot.absolutePath
                        ) {
                            FilterChip(
                                selected = selectedRoot.absolutePath == currentFolderRoot.absolutePath,
                                onClick = { if (!ftpState.isRunning) selectedRoot = currentFolderRoot },
                                label = { Text("Current: ${currentFolderRoot.name.ifBlank { "Folder" }}") },
                                modifier = Modifier.testTag("ftp_root_current")
                            )
                        }
                        if (appStorageRoot.absolutePath != sharedStorageRoot.absolutePath) {
                            FilterChip(
                                selected = selectedRoot.absolutePath == appStorageRoot.absolutePath,
                                onClick = { if (!ftpState.isRunning) selectedRoot = appStorageRoot },
                                label = { Text("App Storage") },
                                modifier = Modifier.testTag("ftp_root_app")
                            )
                        }
                        removableRoots.forEach { (label, dir) ->
                            if (dir.absolutePath != sharedStorageRoot.absolutePath && dir.absolutePath != appStorageRoot.absolutePath) {
                                FilterChip(
                                    selected = selectedRoot.absolutePath == dir.absolutePath,
                                    onClick = { if (!ftpState.isRunning) selectedRoot = dir },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                        label = { Text("Port (1024-65535)") },
                        singleLine = true,
                        enabled = !ftpState.isRunning,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth().testTag("ftp_port_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Allow Anonymous Login", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = allowAnonymous,
                            onCheckedChange = { allowAnonymous = it },
                            enabled = !ftpState.isRunning,
                            modifier = Modifier.testTag("ftp_anon_switch")
                        )
                    }

                    if (!allowAnonymous) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = username,
                                onValueChange = { username = it },
                                label = { Text("Username") },
                                singleLine = true,
                                enabled = !ftpState.isRunning,
                                modifier = Modifier.weight(1f).testTag("ftp_username_input")
                            )
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text("Password") },
                                singleLine = true,
                                enabled = !ftpState.isRunning,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.weight(1f).testTag("ftp_password_input")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Read-only mode", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = readOnly,
                            onCheckedChange = { readOnly = it },
                            enabled = !ftpState.isRunning,
                            modifier = Modifier.testTag("ftp_readonly_switch")
                        )
                    }

                    Button(
                        onClick = {
                            if (ftpState.isRunning) {
                                onStopFtp()
                            } else {
                                val p = portText.toIntOrNull()?.coerceIn(1024, 65535) ?: 2121
                                portText = p.toString()
                                onStartFtp(selectedRoot, p, allowAnonymous, username.trim(), password, readOnly)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (ftpState.isRunning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("ftp_server_toggle_btn")
                    ) {
                        Text(if (ftpState.isRunning) "Stop FTP Server" else "Start FTP Server")
                    }
                }
            }

            Text("FTP Activity Log", style = MaterialTheme.typography.titleSmall)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().height(180.dp)
            ) {
                if (ftpState.logs.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No FTP activity yet", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(ftpState.logs.asReversed()) { line ->
                            Text(line, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AddEditServerDialog(
    protocol: NetworkProtocol,
    existing: SavedNetworkServer?,
    onSave: (SavedNetworkServer) -> Unit,
    onDelete: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var label by remember { mutableStateOf(existing?.label ?: "") }
    var host by remember { mutableStateOf(existing?.host ?: "") }
    var portText by remember { mutableStateOf((existing?.port ?: protocol.defaultPort).toString()) }
    var username by remember { mutableStateOf(existing?.username ?: "") }
    var password by remember { mutableStateOf(existing?.password ?: "") }
    var basePath by remember { mutableStateOf(existing?.basePath ?: "/") }
    var useTls by remember { mutableStateOf(existing?.useTls ?: (protocol == NetworkProtocol.WEBDAV)) }
    var testStatus by remember { mutableStateOf<String?>(null) }
    var isTesting by remember { mutableStateOf(false) }

    fun buildCandidate(): SavedNetworkServer = SavedNetworkServer(
        id = existing?.id ?: UUID.randomUUID().toString(),
        protocol = protocol,
        label = label.trim().ifBlank { host.trim() },
        host = host.trim(),
        port = portText.toIntOrNull()?.coerceIn(1, 65535) ?: protocol.defaultPort,
        username = username.trim(),
        password = password,
        basePath = basePath.trim().ifBlank { "/" },
        useTls = useTls
    )

    val hostPlaceholder = when (protocol) {
        NetworkProtocol.WEBDAV -> "https://cloud.example.com/remote.php/dav/files/user"
        NetworkProtocol.WIFI_DEVICE -> "192.168.1.42"
        NetworkProtocol.DLNA -> "http://192.168.1.10:8200"
        else -> "192.168.1.10"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (existing == null) "Add ${protocol.shortLabel}" else "Edit ${protocol.shortLabel}",
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("server_label_input")
                )
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text(if (protocol == NetworkProtocol.WEBDAV) "Server Host or WebDAV URL" else "Host / IP Address") },
                    placeholder = { Text(hostPlaceholder) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("server_host_input")
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                    label = { Text("Port") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("server_port_input")
                )
                if (protocol == NetworkProtocol.WIFI_DEVICE) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Wi-Fi Access PIN / Password (optional)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().testTag("server_wifi_passcode_input")
                    )
                } else if (protocol != NetworkProtocol.DLNA) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Username (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password (optional)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = basePath,
                    onValueChange = { basePath = it },
                    label = { Text(if (protocol == NetworkProtocol.DLNA) "Control URL / Path" else "Remote Path") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (protocol == NetworkProtocol.WEBDAV || protocol == NetworkProtocol.WIFI_DEVICE) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Use HTTPS / TLS", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = useTls, onCheckedChange = { useTls = it })
                    }
                }

                OutlinedButton(
                    onClick = {
                        if (host.isBlank()) {
                            testStatus = "Enter a host or IP address first"
                            return@OutlinedButton
                        }
                        scope.launch {
                            isTesting = true
                            testStatus = "Testing connection..."
                            val res = withContext(Dispatchers.IO) {
                                NetworkClients.testConnection(buildCandidate())
                            }
                            testStatus = if (res.success) "✓ ${res.message}" else "✗ ${res.message}"
                            isTesting = false
                        }
                    },
                    enabled = !isTesting,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isTesting) "Testing..." else "Test Connection")
                }

                testStatus?.let { status ->
                    Text(
                        text = status,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (status.startsWith("✓")) LocalXPlorerPalette.current.successEmerald else MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (host.isNotBlank()) onSave(buildCandidate())
                },
                enabled = host.isNotBlank(),
                modifier = Modifier.testTag("server_save_btn")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (existing != null && onDelete != null) {
                    TextButton(onClick = { onDelete(existing.id) }) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}

@Composable
fun LanScannerScreen(
    context: android.content.Context,
    onAddDiscovered: (SavedNetworkServer) -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val scope = rememberCoroutineScope()
    val palette = LocalXPlorerPalette.current
    var scanning by remember { mutableStateOf(false) }
    var hosts by remember { mutableStateOf<List<DiscoveredLanHost>>(emptyList()) }
    var dlnaServers by remember { mutableStateOf<List<SavedNetworkServer>>(emptyList()) }

    fun startScan() {
        scope.launch {
            scanning = true
            hosts = LanDlnaScanner.scanLanHosts(context)
            dlnaServers = LanDlnaScanner.scanDlnaDevices()
            scanning = false
        }
    }

    LaunchedEffect(Unit) { startScan() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().topBarSafeInsets().padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Text("LAN & DLNA Scanner", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = { if (!scanning) startScan() }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Refresh, contentDescription = "Rescan network")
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
            if (scanning) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = "Scanning local subnet for SMB (445), FTP (21/2121), Wi-Fi Share (8088), SSH (22), and DLNA...",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp)
                )
            }
            if (!scanning && hosts.isEmpty() && dlnaServers.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Lan, contentDescription = null, tint = palette.expandTriangle, modifier = Modifier.size(44.dp))
                        Text("No LAN or DLNA servers discovered", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Ensure devices are on the same Wi-Fi subnet, or add a server manually with its IP address.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = { startScan() }) { Text("Scan Again") }
                    }
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    if (hosts.isNotEmpty()) {
                        item {
                            Text(
                                "Discovered LAN Hosts (${hosts.size})",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                        items(hosts, key = { it.ip }) { host ->
                            val defaultPort = when (host.suggestedProtocol) {
                                NetworkProtocol.WIFI_DEVICE -> 8088
                                NetworkProtocol.FTP -> if (2121 in host.openPorts) 2121 else 21
                                NetworkProtocol.SSH_SFTP -> 22
                                else -> host.openPorts.firstOrNull() ?: 445
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onAddDiscovered(
                                            SavedNetworkServer(
                                                id = "lan_${host.ip}_$defaultPort",
                                                protocol = host.suggestedProtocol,
                                                label = host.hostName.ifBlank { host.ip },
                                                host = host.ip,
                                                port = defaultPort
                                            )
                                        )
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = when (host.suggestedProtocol) {
                                        NetworkProtocol.WIFI_DEVICE -> Icons.Default.Wifi
                                        NetworkProtocol.FTP -> Icons.Default.Computer
                                        NetworkProtocol.SSH_SFTP -> Icons.Default.Terminal
                                        else -> Icons.Default.Lan
                                    },
                                    contentDescription = null,
                                    tint = palette.expandTriangle
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(host.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "Open ports: ${host.openPorts.joinToString()} • Tap to save as ${host.suggestedProtocol.shortLabel}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(Icons.Default.Add, contentDescription = "Add host", tint = palette.successEmerald)
                            }
                            HorizontalDivider()
                        }
                    }
                    if (dlnaServers.isNotEmpty()) {
                        item {
                            Text(
                                "DLNA / UPnP Media Servers (${dlnaServers.size})",
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.successEmerald,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                        items(dlnaServers, key = { it.id }) { srv ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onAddDiscovered(srv) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Cloud, contentDescription = null, tint = palette.successEmerald)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(srv.label, style = MaterialTheme.typography.titleSmall)
                                    Text(srv.host, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Icon(Icons.Default.Add, contentDescription = "Save DLNA server", tint = palette.successEmerald)
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HistoryScreen(
    entries: List<HistoryEntry>,
    onOpenEntry: (HistoryEntry) -> Unit,
    onClearHistory: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val palette = LocalXPlorerPalette.current

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().topBarSafeInsets().padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Text("History (${entries.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (entries.isNotEmpty()) {
                        TextButton(onClick = onClearHistory) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Clear", color = MaterialTheme.colorScheme.error)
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
                .bottomBarSafeInsets()
        ) {
            if (entries.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(48.dp))
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("No history yet", style = MaterialTheme.typography.titleMedium)
                    Text("Folders you open and files you view will appear here.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(entries, key = { it.id }) { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenEntry(entry) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (entry.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
                                contentDescription = null,
                                tint = if (entry.isDirectory) palette.folderAmber else MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${entry.subtitle} • ${Formatters.formatDate(entry.timestamp)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}
