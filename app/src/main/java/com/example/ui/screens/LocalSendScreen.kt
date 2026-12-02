package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import com.example.ui.theme.topBarSafeInsets
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.InstalledAppInfo
import com.example.model.LocalSendDeviceType
import com.example.model.LocalSendPeer
import com.example.model.LocalSendSettings
import com.example.model.LocalSendTab
import com.example.model.NodeRef
import com.example.model.QueuedSendItem
import com.example.model.QuickSaveMode
import com.example.model.SendSourceType
import com.example.ui.theme.LocalXPlorerPalette
import com.example.util.Formatters
import com.example.viewmodel.XPlorerViewModel
import kotlinx.coroutines.launch

private enum class SendRecipientMode(val label: String) {
    SINGLE("Single"),
    MULTIPLE("Multiple")
}

@Composable
fun LocalSendScreen(
    initialTab: LocalSendTab,
    viewModel: XPlorerViewModel,
    onOpenReceiveFolderInPane: (NodeRef, String) -> Unit,
    onShowMessage: (String) -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    val settings by viewModel.localSendRepo.settings.collectAsStateWithLifecycle()
    val peers by viewModel.localSendEngine.peers.collectAsStateWithLifecycle()
    val isScanning by viewModel.localSendEngine.isScanning.collectAsStateWithLifecycle()
    val isServerRunning by viewModel.localSendEngine.isServerRunning.collectAsStateWithLifecycle()
    val actualPort by viewModel.localSendEngine.actualPort.collectAsStateWithLifecycle()
    val localIps by viewModel.localSendEngine.localIpAddresses.collectAsStateWithLifecycle()
    val webShare by viewModel.localSendEngine.webShareState.collectAsStateWithLifecycle()
    val history by viewModel.localSendRepo.history.collectAsStateWithLifecycle()
    val queue by viewModel.localSendQueue.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(initialTab) }
    var showHistory by remember { mutableStateOf(false) }
    var showTextDialog by remember { mutableStateOf(false) }
    var showAppPicker by remember { mutableStateOf(false) }
    var showManualIp by remember { mutableStateOf(false) }
    var showPinEditor by remember { mutableStateOf(false) }
    var pinForPeerSend by remember { mutableStateOf<List<LocalSendPeer>?>(null) }

    val scope = rememberCoroutineScope()

    val pickFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) viewModel.queueLocalSendUris(uris)
    }

    val pickMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 50)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) viewModel.queueLocalSendUris(uris)
    }

    val pickFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) viewModel.queueLocalSendTreeFolder(uri)
    }

    val pickDestFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) viewModel.setLocalSendDestinationTree(uri)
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
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Ex.plorer")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("LocalSend", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                        Text(
                            text = if (isServerRunning) "Ready • ${if (settings.useHttps) "HTTPS" else "HTTP"} • Port $actualPort" else "Receiver paused",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isServerRunning) LocalXPlorerPalette.current.successEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { showHistory = true },
                        modifier = Modifier.size(48.dp).testTag("localsend_history_btn")
                    ) {
                        Icon(Icons.Default.History, contentDescription = "Transfer history")
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar(
                windowInsets = WindowInsets.navigationBars
                    .union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
            ) {
                NavigationBarItem(
                    selected = currentTab == LocalSendTab.RECEIVE,
                    onClick = { currentTab = LocalSendTab.RECEIVE },
                    icon = { Icon(Icons.Default.WifiTethering, contentDescription = null) },
                    label = { Text("Receive") },
                    modifier = Modifier.testTag("localsend_tab_receive")
                )
                NavigationBarItem(
                    selected = currentTab == LocalSendTab.SEND,
                    onClick = {
                        currentTab = LocalSendTab.SEND
                        viewModel.localSendEngine.scanNearbyDevices(includeSubnetScan = false)
                    },
                    icon = { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null) },
                    label = { Text(if (queue.isNotEmpty()) "Send (${queue.size})" else "Send") },
                    modifier = Modifier.testTag("localsend_tab_send")
                )
                NavigationBarItem(
                    selected = currentTab == LocalSendTab.SETTINGS,
                    onClick = { currentTab = LocalSendTab.SETTINGS },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("Settings") },
                    modifier = Modifier.testTag("localsend_tab_settings")
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (currentTab) {
                LocalSendTab.RECEIVE -> ReceiveTabContent(
                    settings = settings,
                    isServerRunning = isServerRunning,
                    actualPort = actualPort,
                    localIps = localIps,
                    onToggleServer = {
                        if (isServerRunning) viewModel.localSendEngine.stopServer()
                        else viewModel.localSendEngine.startServer()
                    },
                    onQuickSaveChange = { mode ->
                        viewModel.localSendRepo.updateSettings { it.copy(quickSave = mode) }
                    },
                    onOpenReceiveFolder = {
                        if (settings.destinationTreeUri.isBlank()) {
                            onOpenReceiveFolderInPane(
                                NodeRef.LocalFile(viewModel.localSendEngine.defaultReceiveDir.absolutePath),
                                "LocalSend"
                            )
                        } else {
                            val rootDocId = viewModel.engine.safHelper.getRootDocumentId(Uri.parse(settings.destinationTreeUri))
                            onOpenReceiveFolderInPane(
                                NodeRef.SafDoc(settings.destinationTreeUri, rootDocId, settings.destinationLabel, true),
                                settings.destinationLabel
                            )
                        }
                    }
                )
                LocalSendTab.SEND -> SendTabContent(
                    queue = queue,
                    peers = peers,
                    isScanning = isScanning,
                    onAddFiles = { pickFilesLauncher.launch(arrayOf("*/*")) },
                    onAddMedia = {
                        pickMediaLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                    },
                    onAddFolder = { pickFolderLauncher.launch(null) },
                    onAddText = { showTextDialog = true },
                    onAddApp = { showAppPicker = true },
                    onRemoveQueueItem = { viewModel.removeLocalSendQueueItem(it) },
                    onClearQueue = { viewModel.clearLocalSendQueue() },
                    onScan = { viewModel.localSendEngine.scanNearbyDevices(includeSubnetScan = true) },
                    onManualIp = { showManualIp = true },
                    onToggleFavorite = { peer ->
                        viewModel.localSendRepo.toggleFavorite(peer.fingerprint, peer.alias, peer.ip)
                        viewModel.localSendEngine.refreshFavoritesOnPeers()
                    },
                    onSendToPeers = { targets ->
                        if (queue.isEmpty()) {
                            onShowMessage("Select files, media, text, or an app first")
                        } else {
                            viewModel.localSendEngine.sendToPeers(targets, queue)
                        }
                    },
                    onSendWithPin = { targets -> pinForPeerSend = targets },
                    onShareViaLink = {
                        if (queue.isEmpty()) {
                            onShowMessage("Add files to queue before sharing via link")
                        } else {
                            viewModel.localSendEngine.startWebShare(queue, settings.pin)
                        }
                    }
                )
                LocalSendTab.SETTINGS -> LocalSendSettingsContent(
                    settings = settings,
                    onAliasChange = { alias -> viewModel.localSendRepo.updateSettings { it.copy(alias = alias) } },
                    onRandomizeAlias = {
                        val next = viewModel.localSendRepo.generateRandomAlias()
                        viewModel.localSendRepo.updateSettings { it.copy(alias = next) }
                        viewModel.localSendEngine.scanNearbyDevices(includeSubnetScan = false)
                    },
                    onPortChange = { port ->
                        viewModel.localSendRepo.updateSettings { it.copy(port = port) }
                        viewModel.localSendEngine.restartServices()
                    },
                    onMulticastChange = { addr ->
                        viewModel.localSendRepo.updateSettings { it.copy(multicastAddress = addr) }
                        viewModel.localSendEngine.restartServices()
                    },
                    onAutoStartChange = { auto ->
                        viewModel.localSendRepo.updateSettings { it.copy(autoStartServer = auto) }
                    },
                    onQuickSaveChange = { mode ->
                        viewModel.localSendRepo.updateSettings { it.copy(quickSave = mode) }
                    },
                    onEditPin = { showPinEditor = true },
                    onPickDestFolder = { pickDestFolderLauncher.launch(null) },
                    onResetDestFolder = {
                        viewModel.localSendRepo.updateSettings {
                            it.copy(destinationTreeUri = "", destinationLabel = "App Storage/LocalSend")
                        }
                    },
                    onSaveHistoryChange = { save ->
                        viewModel.localSendRepo.updateSettings { it.copy(saveHistory = save) }
                    },
                    onUseHttpsChange = { enabled ->
                        viewModel.localSendRepo.updateSettings { it.copy(useHttps = enabled) }
                        viewModel.localSendEngine.restartServices()
                    },
                    onRemoveFavorite = { fp ->
                        viewModel.localSendRepo.removeFavorite(fp)
                        viewModel.localSendEngine.refreshFavoritesOnPeers()
                    }
                )
            }
        }
    }

    if (showTextDialog) {
        SendTextDialog(
            onQueueText = { viewModel.queueLocalSendText(it) },
            onDismiss = { showTextDialog = false }
        )
    }
    if (showAppPicker) {
        PickAppForSendDialog(
            loadApps = { viewModel.loadInstalledApps() },
            onPickApp = { app: InstalledAppInfo -> viewModel.queueLocalSendApp(app) },
            onDismiss = { showAppPicker = false }
        )
    }
    if (showManualIp) {
        ManualIpConnectDialog(
            defaultPort = settings.port,
            onConnect = { host, port ->
                scope.launch {
                    val found = viewModel.localSendEngine.probePeerByIp(host, port)
                    if (found != null) {
                        onShowMessage("Connected to ${found.alias} (${found.ip})")
                    } else {
                        onShowMessage("No LocalSend device responded at $host:$port")
                    }
                }
            },
            onDismiss = { showManualIp = false }
        )
    }
    if (showPinEditor) {
        PinDialog(
            title = "Receiver PIN Protection",
            initialPin = settings.pin,
            onConfirm = { newPin -> viewModel.localSendRepo.updateSettings { it.copy(pin = newPin) } },
            onDismiss = { showPinEditor = false }
        )
    }
    pinForPeerSend?.let { targets ->
        PinDialog(
            title = "Enter Receiver PIN",
            initialPin = "",
            onConfirm = { pin ->
                viewModel.localSendEngine.sendToPeers(targets, queue, pin = pin)
                pinForPeerSend = null
            },
            onDismiss = { pinForPeerSend = null }
        )
    }
    if (webShare.isActive) {
        ShareViaLinkDialog(
            session = webShare,
            onCopiedUrl = { onShowMessage("Share link copied") },
            onStopSharing = { viewModel.localSendEngine.stopWebShare() }
        )
    }
    if (showHistory) {
        TransferHistoryDialog(
            entries = history,
            onClearHistory = { viewModel.localSendRepo.clearHistory() },
            onDismiss = { showHistory = false }
        )
    }
}

@Composable
private fun ReceiveTabContent(
    settings: LocalSendSettings,
    isServerRunning: Boolean,
    actualPort: Int,
    localIps: List<String>,
    onToggleServer: () -> Unit,
    onQuickSaveChange: (QuickSaveMode) -> Unit,
    onOpenReceiveFolder: () -> Unit
) {
    val palette = LocalXPlorerPalette.current
    val pulseTransition = rememberInfiniteTransition(label = "localsend_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(tween(1500), RepeatMode.Reverse),
        label = "pulse_scale"
    )
    val primaryIp = localIps.firstOrNull() ?: "127.0.0.1"
    val shortId = "#${primaryIp.substringAfterLast('.')}"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(modifier = Modifier.height(8.dp))
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(136.dp)) {
            if (isServerRunning) {
                Box(
                    modifier = Modifier
                        .size(124.dp)
                        .scale(pulseScale)
                        .clip(CircleShape)
                        .background(palette.mediaTeal.copy(alpha = 0.16f))
                )
            }
            Surface(
                shape = CircleShape,
                color = if (isServerRunning) palette.mediaTeal else MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(92.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.WifiTethering,
                        contentDescription = null,
                        tint = if (isServerRunning) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(44.dp)
                    )
                }
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = settings.alias,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.mediaTeal.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = shortId,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = palette.mediaTeal,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (localIps.isEmpty()) "No active Wi-Fi IP • Port $actualPort"
                else "${localIps.joinToString(" • ")} : $actualPort",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Quick Save", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickSaveMode.entries.forEach { mode ->
                        val selected = settings.quickSave == mode
                        FilterChip(
                            selected = selected,
                            onClick = { onQuickSaveChange(mode) },
                            label = { Text(mode.label, maxLines = 1) },
                            leadingIcon = if (selected) {
                                { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Text(
                    text = settings.quickSave.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Receive Destination", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                        Text(settings.destinationLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = onOpenReceiveFolder) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Open")
                    }
                }
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (settings.useHttps) "HTTPS / HTTP Receiver (Encrypted)" else "HTTP / Multicast Receiver",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            if (isServerRunning) "Visible to nearby LocalSend apps (supports HTTPS & HTTP)" else "Paused — not discoverable",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = isServerRunning, onCheckedChange = { onToggleServer() })
                }
            }
        }
    }
}

@Composable
private fun SendTabContent(
    queue: List<QueuedSendItem>,
    peers: List<LocalSendPeer>,
    isScanning: Boolean,
    onAddFiles: () -> Unit,
    onAddMedia: () -> Unit,
    onAddFolder: () -> Unit,
    onAddText: () -> Unit,
    onAddApp: () -> Unit,
    onRemoveQueueItem: (String) -> Unit,
    onClearQueue: () -> Unit,
    onScan: () -> Unit,
    onManualIp: () -> Unit,
    onToggleFavorite: (LocalSendPeer) -> Unit,
    onSendToPeers: (List<LocalSendPeer>) -> Unit,
    onSendWithPin: (List<LocalSendPeer>) -> Unit,
    onShareViaLink: () -> Unit
) {
    val palette = LocalXPlorerPalette.current
    var recipientMode by remember { mutableStateOf(SendRecipientMode.SINGLE) }
    var selectedPeerFps by remember { mutableStateOf<Set<String>>(emptySet()) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("Selection", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SourcePickChip(Icons.AutoMirrored.Filled.InsertDriveFile, "File", onAddFiles, "localsend_pick_file")
                SourcePickChip(Icons.Default.PermMedia, "Media", onAddMedia, "localsend_pick_media")
                SourcePickChip(Icons.Default.CreateNewFolder, "Folder", onAddFolder, "localsend_pick_folder")
                SourcePickChip(Icons.Default.TextFields, "Text", onAddText, "localsend_pick_text")
                SourcePickChip(Icons.Default.Apps, "App", onAddApp, "localsend_pick_app")
            }
        }

        if (queue.isNotEmpty()) {
            item {
                val totalSize = queue.sumOf { it.sizeBytes }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Queued: ${queue.size} item(s) • ${Formatters.formatBytes(totalSize)}",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                            )
                            TextButton(onClick = onClearQueue) { Text("Clear") }
                        }
                        queue.take(5).forEach { item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = item.relativePath,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = Formatters.formatBytes(item.sizeBytes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                IconButton(onClick = { onRemoveQueueItem(item.id) }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Default.Close, contentDescription = "Remove ${item.fileName}", modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                        if (queue.size > 5) {
                            Text(
                                text = "+ ${queue.size - 5} more file(s)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = onShareViaLink,
                                modifier = Modifier.weight(1f).testTag("localsend_share_link_btn")
                            ) {
                                Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Share via Link")
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Nearby Devices", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SendRecipientMode.entries.forEach { m ->
                        FilterChip(
                            selected = recipientMode == m,
                            onClick = { recipientMode = m },
                            label = { Text(m.label, fontSize = 11.sp) }
                        )
                    }
                    IconButton(onClick = onManualIp, modifier = Modifier.size(40.dp).testTag("localsend_manual_ip_btn")) {
                        Icon(Icons.Default.Dns, contentDescription = "Manual IP connect", modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onScan, modifier = Modifier.size(40.dp).testTag("localsend_scan_btn")) {
                        if (isScanning) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = "Scan nearby devices", modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }

        if (peers.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Radar, contentDescription = null, tint = palette.mediaTeal, modifier = Modifier.size(40.dp))
                        Text("Searching for LocalSend devices...", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Ensure both devices are on the same Wi-Fi network, or connect directly using IP / #ID.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onScan) { Text("Rescan") }
                            Button(onClick = onManualIp) { Text("Enter IP") }
                        }
                    }
                }
            }
        } else {
            items(peers, key = { it.fingerprint }) { peer ->
                val checked = peer.fingerprint in selectedPeerFps
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (checked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (recipientMode == SendRecipientMode.MULTIPLE) {
                                selectedPeerFps = if (checked) selectedPeerFps - peer.fingerprint else selectedPeerFps + peer.fingerprint
                            } else {
                                onSendToPeers(listOf(peer))
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (recipientMode == SendRecipientMode.MULTIPLE) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    selectedPeerFps = if (checked) selectedPeerFps - peer.fingerprint else selectedPeerFps + peer.fingerprint
                                }
                            )
                        }
                        Icon(
                            imageVector = when (peer.deviceType) {
                                LocalSendDeviceType.DESKTOP -> Icons.Default.Computer
                                LocalSendDeviceType.WEB -> Icons.Default.Public
                                LocalSendDeviceType.SERVER, LocalSendDeviceType.HEADLESS -> Icons.Default.Devices
                                else -> Icons.Default.PhoneAndroid
                            },
                            contentDescription = null,
                            tint = palette.mediaTeal,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = peer.alias,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = palette.mediaTeal.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = peer.shortIpTag,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.mediaTeal,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Text(
                                text = "${peer.deviceModel} • ${peer.ip}:${peer.port} (${peer.protocol.uppercase()})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { onToggleFavorite(peer) }, modifier = Modifier.size(40.dp)) {
                            Icon(
                                imageVector = if (peer.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                                contentDescription = "Toggle favorite",
                                tint = if (peer.isFavorite) palette.folderAmber else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { onSendWithPin(listOf(peer)) }) {
                            Text("PIN")
                        }
                    }
                }
            }

            if (recipientMode == SendRecipientMode.MULTIPLE) {
                item {
                    val chosen = peers.filter { it.fingerprint in selectedPeerFps }
                    Button(
                        onClick = { onSendToPeers(chosen) },
                        enabled = chosen.isNotEmpty() && queue.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text("Send to ${chosen.size} Selected Device(s)")
                    }
                }
            }
        }
    }
}

@Composable
private fun SourcePickChip(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    tag: String
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun LocalSendSettingsContent(
    settings: LocalSendSettings,
    onAliasChange: (String) -> Unit,
    onRandomizeAlias: () -> Unit,
    onPortChange: (Int) -> Unit,
    onMulticastChange: (String) -> Unit,
    onAutoStartChange: (Boolean) -> Unit,
    onQuickSaveChange: (QuickSaveMode) -> Unit,
    onEditPin: () -> Unit,
    onPickDestFolder: () -> Unit,
    onResetDestFolder: () -> Unit,
    onSaveHistoryChange: (Boolean) -> Unit,
    onUseHttpsChange: (Boolean) -> Unit,
    onRemoveFavorite: (String) -> Unit
) {
    var aliasDraft by remember { mutableStateOf(settings.alias) }
    var portDraft by remember(settings.port) { mutableStateOf(settings.port.toString()) }
    var multicastDraft by remember(settings.multicastAddress) { mutableStateOf(settings.multicastAddress) }

    LaunchedEffect(settings.alias) {
        if (settings.alias != aliasDraft.trim()) {
            aliasDraft = settings.alias
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Device Identity", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = aliasDraft,
                onValueChange = {
                    aliasDraft = it
                    if (it.isNotBlank()) onAliasChange(it.trim())
                },
                label = { Text("Device Alias") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onRandomizeAlias, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.Casino, contentDescription = "Generate random alias")
            }
        }

        HorizontalDivider()
        Text("Receive & Security", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)

        Row(
            modifier = Modifier.fillMaxWidth().clickable { onEditPin() }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Require PIN", style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (settings.pin.isBlank()) "Off (no PIN required)" else "Active PIN set (${settings.pin.length} chars)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onEditPin) { Text(if (settings.pin.isBlank()) "Set PIN" else "Edit PIN") }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Save Destination", style = MaterialTheme.typography.bodyLarge)
                Text(settings.destinationLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row {
                if (settings.destinationTreeUri.isNotBlank()) {
                    IconButton(onClick = onResetDestFolder) {
                        Icon(Icons.Default.Clear, contentDescription = "Reset to App Storage")
                    }
                }
                TextButton(onClick = onPickDestFolder) { Text("Choose") }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().clickable { onAutoStartChange(!settings.autoStartServer) }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Auto-start receiver", style = MaterialTheme.typography.bodyLarge)
                Text("Listen for LocalSend transfers while Ex.plorer is open", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = settings.autoStartServer, onCheckedChange = onAutoStartChange)
        }

        Row(
            modifier = Modifier.fillMaxWidth().clickable { onSaveHistoryChange(!settings.saveHistory) }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Save transfer history", style = MaterialTheme.typography.bodyLarge)
                Text("Record sent and received file transfers", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = settings.saveHistory, onCheckedChange = onSaveHistoryChange)
        }

        Text("Quick Save", style = MaterialTheme.typography.bodyLarge)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuickSaveMode.entries.forEach { mode ->
                FilterChip(
                    selected = settings.quickSave == mode,
                    onClick = { onQuickSaveChange(mode) },
                    label = { Text(mode.label) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        HorizontalDivider()
        Text("Network", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
        Row(
            modifier = Modifier.fillMaxWidth().clickable { onUseHttpsChange(!settings.useHttps) }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Encryption (HTTPS)", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Advertise TLS/HTTPS with self-signed certificate (recommended for official LocalSend apps)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = settings.useHttps, onCheckedChange = onUseHttpsChange)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = portDraft,
                onValueChange = { portDraft = it.filter { ch -> ch.isDigit() } },
                label = { Text("Port (53317)") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    val p = portDraft.toIntOrNull()?.coerceIn(1024, 65535) ?: 53317
                    onPortChange(p)
                }
            ) { Text("Apply") }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = multicastDraft,
                onValueChange = { multicastDraft = it },
                label = { Text("Multicast Group") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = { if (multicastDraft.isNotBlank()) onMulticastChange(multicastDraft.trim()) }
            ) { Text("Apply") }
        }

        if (settings.favorites.isNotEmpty()) {
            HorizontalDivider()
            Text("Favorite Devices", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
            settings.favorites.forEach { fav ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(fav.alias, style = MaterialTheme.typography.bodyLarge)
                        Text(fav.lastIp.ifBlank { fav.fingerprint.take(12) }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { onRemoveFavorite(fav.fingerprint) }) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Remove favorite", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}
