package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import com.example.ui.theme.bottomAndImeSafeInsets
import com.example.ui.theme.bottomBarSafeInsets
import com.example.ui.theme.topBarSafeInsets
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.WifiSecurityConfig
import com.example.data.WifiServerState
import com.example.model.NodeRef
import com.example.model.SearchHit
import com.example.model.TrashEntry
import com.example.ui.theme.LocalXPlorerPalette
import com.example.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun WifiShareScreen(
    wifiState: WifiServerState,
    defaultRoot: File,
    externalRoot: File?,
    initialTarget: File? = null,
    initialSecurity: WifiSecurityConfig = WifiSecurityConfig.secureDefault(),
    onStartServer: (File, Int, WifiSecurityConfig) -> Unit,
    onStopServer: () -> Unit,
    onCopiedUrl: () -> Unit,
    onCopiedPin: () -> Unit = {},
    onRotatePin: () -> Unit = {},
    onToggleReadOnly: (Boolean) -> Unit = {},
    onToggleRequireApproval: (Boolean) -> Unit = {},
    onApproveClient: (String) -> Unit = {},
    onBlockClient: (String) -> Unit = {},
    onUnblockClient: (String) -> Unit = {},
    onRevokeAllSessions: () -> Unit = {},
    onExtendAutoStop: () -> Unit = {},
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val palette = LocalXPlorerPalette.current
    val clipboard = LocalClipboardManager.current
    var selectedRoot by remember(initialTarget, defaultRoot) { mutableStateOf(initialTarget ?: defaultRoot) }
    var portText by remember { mutableStateOf(wifiState.port.toString()) }
    var requireAuth by remember { mutableStateOf(if (wifiState.isRunning) wifiState.security.requireAuth else initialSecurity.requireAuth) }
    var passcodeText by remember { mutableStateOf(initialSecurity.passcode) }
    var readOnly by remember { mutableStateOf(if (wifiState.isRunning) wifiState.security.readOnly else initialSecurity.readOnly) }
    var requireApproval by remember { mutableStateOf(if (wifiState.isRunning) wifiState.security.requireApproval else initialSecurity.requireApproval) }
    var requireHttps by remember { mutableStateOf(if (wifiState.isRunning) wifiState.security.requireHttps else initialSecurity.requireHttps) }
    var autoStopMinutes by remember { mutableIntStateOf(if (wifiState.isRunning) wifiState.security.autoStopMinutes else initialSecurity.autoStopMinutes) }

    LaunchedEffect(wifiState.isRunning, wifiState.security) {
        if (wifiState.isRunning) {
            requireAuth = wifiState.security.requireAuth
            readOnly = wifiState.security.readOnly
            requireApproval = wifiState.security.requireApproval
            requireHttps = wifiState.security.requireHttps
            autoStopMinutes = wifiState.security.autoStopMinutes
        }
    }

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
                    Text("Wi-Fi File Server", style = MaterialTheme.typography.titleMedium)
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
                            Icons.Default.Wifi,
                            contentDescription = null,
                            tint = if (wifiState.isRunning) palette.successEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = if (wifiState.isRunning) "Wi-Fi Server Active" else "Server Stopped",
                                style = MaterialTheme.typography.titleMedium,
                                color = if (wifiState.isRunning) palette.successEmerald else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (wifiState.sharedSingleFileName != null) {
                                    "Sharing file: ${wifiState.sharedSingleFileName}"
                                } else {
                                    "Open any URL below in a browser on the same Wi-Fi or Hotspot."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (wifiState.isRunning && wifiState.url.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            QrCodeCard(text = wifiState.url)
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                val urls = wifiState.allUrls.ifEmpty { listOf(wifiState.url) }
                                urls.forEach { url ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.background,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = url,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = {
                                                    clipboard.setText(AnnotatedString(url))
                                                    onCopiedUrl()
                                                },
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Icon(Icons.Default.ContentCopy, contentDescription = "Copy server URL", modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                                val activePin = if (wifiState.security.requireAuth) {
                                    wifiState.activePasscode.ifBlank { wifiState.security.passcode }
                                } else ""
                                if (activePin.isNotEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("wifi_overlay_pin_row")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Lock,
                                                contentDescription = "Wi-Fi Server PIN",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = "PIN: $activePin",
                                                style = MaterialTheme.typography.labelLarge.copy(
                                                    fontWeight = FontWeight.Bold,
                                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                                                ),
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = {
                                                    clipboard.setText(AnnotatedString(activePin))
                                                    onCopiedUrl()
                                                },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.ContentCopy,
                                                    contentDescription = "Copy server PIN",
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                Text(
                                    text = if (wifiState.security.requireHttps) {
                                        "Encrypted HTTPS mode active (accept the local certificate prompt in browser)."
                                    } else {
                                        "Tip: Open in any browser on the same Wi-Fi or Hotspot."
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        WifiActiveSecurityBanner(
                            wifiState = wifiState,
                            onCopyPin = onCopiedPin,
                            onRotatePin = onRotatePin,
                            onExtendAutoStop = onExtendAutoStop
                        )
                    }

                    if (wifiState.error != null) {
                        Text(wifiState.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }

                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (initialTarget != null) {
                            OutlinedButton(
                                onClick = { selectedRoot = initialTarget },
                                enabled = !wifiState.isRunning
                            ) {
                                Text(if (selectedRoot.absolutePath == initialTarget.absolutePath) "✓ ${initialTarget.name}" else initialTarget.name)
                            }
                        }
                        OutlinedButton(
                            onClick = { selectedRoot = defaultRoot },
                            enabled = !wifiState.isRunning
                        ) {
                            Text(if (selectedRoot.absolutePath == defaultRoot.absolutePath) "✓ Shared Storage" else "Shared Storage")
                        }
                        if (externalRoot != null && externalRoot.absolutePath != defaultRoot.absolutePath) {
                            OutlinedButton(
                                onClick = { selectedRoot = externalRoot },
                                enabled = !wifiState.isRunning
                            ) {
                                Text(if (selectedRoot.absolutePath == externalRoot.absolutePath) "✓ App Storage" else "App Storage")
                            }
                        }
                    }

                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                        label = { Text("Port (default 8088)") },
                        singleLine = true,
                        enabled = !wifiState.isRunning,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = {
                            if (wifiState.isRunning) {
                                onStopServer()
                            } else {
                                val p = portText.toIntOrNull()?.coerceIn(1024, 65535) ?: 8088
                                portText = p.toString()
                                val config = WifiSecurityConfig(
                                    requireAuth = requireAuth,
                                    passcode = passcodeText.trim(),
                                    readOnly = readOnly,
                                    requireApproval = requireApproval,
                                    requireHttps = requireHttps,
                                    autoStopMinutes = autoStopMinutes
                                )
                                onStartServer(selectedRoot, p, config)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (wifiState.isRunning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text(if (wifiState.isRunning) "Stop Server" else "Start Wi-Fi Server")
                    }
                }
            }

            WifiPendingApprovalsCard(
                pendingClients = wifiState.pendingApprovals,
                onApprove = onApproveClient,
                onBlock = onBlockClient
            )

            WifiSecurityControlsCard(
                isRunning = wifiState.isRunning,
                requireAuth = requireAuth,
                passcodeText = passcodeText,
                readOnly = readOnly,
                requireApproval = requireApproval,
                requireHttps = requireHttps,
                autoStopMinutes = autoStopMinutes,
                onRequireAuthChange = { requireAuth = it },
                onPasscodeChange = { passcodeText = it },
                onReadOnlyChange = { enabled ->
                    readOnly = enabled
                    onToggleReadOnly(enabled)
                },
                onRequireApprovalChange = { enabled ->
                    requireApproval = enabled
                    onToggleRequireApproval(enabled)
                },
                onRequireHttpsChange = { requireHttps = it },
                onAutoStopMinutesChange = { autoStopMinutes = it }
            )

            WifiConnectedDevicesCard(
                wifiState = wifiState,
                onBlockClient = onBlockClient,
                onUnblockClient = onUnblockClient,
                onRevokeAll = onRevokeAllSessions
            )

            Text("Transfer & Security Log", style = MaterialTheme.typography.titleSmall)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().height(180.dp)
            ) {
                if (wifiState.logs.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No connections yet", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(wifiState.logs) { line ->
                            Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VaultScreen(
    vaultDir: File,
    existingPinHash: String?,
    onSavePinHash: (String?) -> Unit,
    onOpenVaultFile: (File) -> Unit,
    onRestoreToActivePane: (File) -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val scope = rememberCoroutineScope()
    val palette = LocalXPlorerPalette.current
    var unlocked by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var firstSetupPin by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var vaultFiles by remember { mutableStateOf<List<File>>(emptyList()) }
    var refreshTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(unlocked, refreshTick) {
        if (unlocked) {
            vaultFiles = withContext(Dispatchers.IO) {
                vaultDir.listFiles()?.toList()?.sortedBy { it.name.lowercase() } ?: emptyList()
            }
        }
    }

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
                    Text(
                        text = if (unlocked) "Vault (Unlocked)" else "Vault",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    if (unlocked) {
                        TextButton(onClick = {
                            unlocked = false
                            pinInput = ""
                        }) {
                            Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Lock")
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
            if (!unlocked) {
                val promptTitle = when {
                    existingPinHash == null && firstSetupPin == null -> "Create a 4-digit Vault PIN"
                    existingPinHash == null && firstSetupPin != null -> "Confirm your 4-digit PIN"
                    else -> "Enter Vault PIN"
                }

                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = palette.archiveViolet, modifier = Modifier.size(48.dp))
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(promptTitle, style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(16.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        repeat(4) { idx ->
                            val filled = idx < pinInput.length
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (filled) palette.archiveViolet
                                        else MaterialTheme.colorScheme.outline
                                    )
                            )
                        }
                    }

                    errorMsg?.let { msg ->
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(msg, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    val keys = listOf(
                        listOf("1", "2", "3"),
                        listOf("4", "5", "6"),
                        listOf("7", "8", "9"),
                        listOf("C", "0", "⌫")
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        keys.forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                row.forEach { k ->
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier
                                            .size(64.dp)
                                            .clickable {
                                                errorMsg = null
                                                when (k) {
                                                    "C" -> pinInput = ""
                                                    "⌫" -> if (pinInput.isNotEmpty()) pinInput = pinInput.dropLast(1)
                                                    else -> {
                                                        if (pinInput.length < 4) {
                                                            pinInput += k
                                                            if (pinInput.length == 4) {
                                                                if (existingPinHash == null) {
                                                                    if (firstSetupPin == null) {
                                                                        firstSetupPin = pinInput
                                                                        pinInput = ""
                                                                    } else if (firstSetupPin == pinInput) {
                                                                        onSavePinHash(Formatters.sha256String(pinInput))
                                                                        unlocked = true
                                                                        pinInput = ""
                                                                        firstSetupPin = null
                                                                    } else {
                                                                        errorMsg = "PINs did not match. Try again."
                                                                        firstSetupPin = null
                                                                        pinInput = ""
                                                                    }
                                                                } else {
                                                                    if (Formatters.sha256String(pinInput) == existingPinHash) {
                                                                        unlocked = true
                                                                        pinInput = ""
                                                                    } else {
                                                                        errorMsg = "Incorrect PIN"
                                                                        pinInput = ""
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            if (k == "⌫") {
                                                Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Backspace")
                                            } else {
                                                Text(k, style = MaterialTheme.typography.titleMedium)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (vaultFiles.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.LockOpen, contentDescription = null, tint = palette.archiveViolet, modifier = Modifier.size(48.dp))
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("Vault is empty", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "Use 'Lock to Vault' in any file's menu to move sensitive files here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(vaultFiles, key = { it.absolutePath }) { f ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenVaultFile(f) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (f.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
                                contentDescription = null,
                                tint = palette.archiveViolet
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(f.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    if (f.isDirectory) "Folder" else Formatters.formatBytes(f.length()),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = {
                                onRestoreToActivePane(f)
                                refreshTick++
                            }) {
                                Text("Unlock")
                            }
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) { f.deleteRecursively() }
                                        refreshTick++
                                    }
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete permanently", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
fun TrashScreen(
    loadEntries: suspend () -> List<TrashEntry>,
    onRestore: suspend (TrashEntry) -> Boolean,
    onDeletePermanent: suspend (TrashEntry) -> Boolean,
    onEmptyTrash: suspend () -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<TrashEntry>>(emptyList()) }

    LaunchedEffect(Unit) {
        entries = loadEntries()
    }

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
                    Text("Recycle Bin (${entries.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (entries.isNotEmpty()) {
                        TextButton(onClick = {
                            scope.launch {
                                onEmptyTrash()
                                entries = emptyList()
                            }
                        }) {
                            Text("Empty", color = MaterialTheme.colorScheme.error)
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
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Recycle Bin is empty", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(entries, key = { it.id }) { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.originalName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${Formatters.formatBytes(item.sizeBytes)} • Deleted ${Formatters.formatDate(item.deletedAt)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        onRestore(item)
                                        entries = loadEntries()
                                    }
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.RestoreFromTrash, contentDescription = "Restore", tint = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        onDeletePermanent(item)
                                        entries = loadEntries()
                                    }
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.DeleteForever, contentDescription = "Delete permanently", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
fun SearchScreen(
    rootTitle: String,
    runSearch: suspend (String, String) -> List<SearchHit>,
    onHitClick: (SearchHit) -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val scope = rememberCoroutineScope()
    val palette = LocalXPlorerPalette.current
    var nameQuery by remember { mutableStateOf("") }
    var contentQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var hits by remember { mutableStateOf<List<SearchHit>>(emptyList()) }
    var searchedOnce by remember { mutableStateOf(false) }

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
                        Text("Find in $rootTitle", style = MaterialTheme.typography.titleMedium)
                    }
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = nameQuery,
                            onValueChange = { nameQuery = it },
                            label = { Text("File or folder name contains") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = contentQuery,
                            onValueChange = { contentQuery = it },
                            label = { Text("Containing text (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                scope.launch {
                                    isSearching = true
                                    searchedOnce = true
                                    hits = runSearch(nameQuery, contentQuery)
                                    isSearching = false
                                }
                            },
                            enabled = nameQuery.isNotBlank() || contentQuery.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Default.Search, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Search")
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
        ) {
            if (isSearching) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else if (searchedOnce && hits.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No matches found", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(hits) { hit ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onHitClick(hit) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (hit.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
                                contentDescription = null,
                                tint = if (hit.isDirectory) palette.folderAmber else MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(hit.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(hit.pathDisplay, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (hit.matchedLinePreview != null) {
                                    Text(
                                        text = "“${hit.matchedLinePreview}”",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.folderAmber,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (!hit.isDirectory) {
                                Text(Formatters.formatBytes(hit.sizeBytes), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}
