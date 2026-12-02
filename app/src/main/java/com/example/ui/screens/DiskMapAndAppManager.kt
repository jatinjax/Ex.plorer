package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.Launch
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.AppManagerRepository
import com.example.model.DiskMapNode
import com.example.model.InstalledAppInfo
import com.example.model.NodeRef
import com.example.ui.theme.LocalXPlorerPalette
import com.example.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DiskMapScreen(
    rootTitle: String,
    storageUsedTotal: Pair<Long, Long>,
    loadDiskMap: suspend () -> DiskMapNode,
    onOpenInPane: (NodeRef, String) -> Unit,
    onClose: () -> Unit
) {
    val stack = remember { mutableStateListOf<DiskMapNode>() }
    var isLoading by remember { mutableStateOf(true) }

    BackHandler {
        if (stack.size > 1) {
            stack.removeAt(stack.lastIndex)
        } else {
            onClose()
        }
    }

    LaunchedEffect(rootTitle) {
        isLoading = true
        val root = loadDiskMap()
        stack.clear()
        stack.add(root)
        isLoading = false
    }

    val currentNode = stack.lastOrNull()
    val palette = LocalXPlorerPalette.current
    val segmentColors = listOf(
        palette.folderAmber,
        MaterialTheme.colorScheme.primary,
        palette.mediaTeal,
        palette.archiveViolet,
        palette.apkOrange,
        palette.codeIndigo,
        palette.successEmerald
    )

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
                    IconButton(
                        onClick = {
                            if (stack.size > 1) stack.removeAt(stack.lastIndex) else onClose()
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Disk Map — ${currentNode?.name ?: rootTitle}",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (currentNode != null) {
                                "${Formatters.formatBytes(currentNode.sizeBytes)} • ${currentNode.itemCount} items"
                            } else "Scanning storage...",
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
                .padding(12.dp)
        ) {
            // Device volume gauge
            val (used, total) = storageUsedTotal
            val ratio = if (total > 0) (used.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Device Volume", style = MaterialTheme.typography.labelMedium)
                        Text(
                            "${Formatters.formatBytes(used)} / ${Formatters.formatBytes(total)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else if (currentNode != null) {
                val totalSize = currentNode.sizeBytes.coerceAtLeast(1L)
                // Proportional stacked bar
                if (currentNode.children.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        currentNode.children.take(7).forEachIndexed { idx, child ->
                            val frac = (child.sizeBytes.toFloat() / totalSize.toFloat()).coerceAtLeast(0.02f)
                            Box(
                                modifier = Modifier
                                    .weight(frac)
                                    .fillMaxHeight()
                                    .background(segmentColors[idx % segmentColors.size])
                                    .clickable {
                                        if (child.isDirectory && child.children.isNotEmpty()) {
                                            stack.add(child)
                                        }
                                    }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(currentNode.children) { child ->
                        val idx = currentNode.children.indexOf(child)
                        val barColor = segmentColors[idx % segmentColors.size]
                        val pct = (child.sizeBytes.toFloat() / totalSize.toFloat()).coerceIn(0f, 1f)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 1.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (child.isDirectory && child.children.isNotEmpty()) {
                                        stack.add(child)
                                    } else {
                                        onOpenInPane(child.nodeRef, child.name)
                                    }
                                }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = if (child.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
                                        contentDescription = null,
                                        tint = if (child.isDirectory) palette.folderAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = child.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${Formatters.formatBytes(child.sizeBytes)} (${(pct * 100).toInt()}%)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = barColor
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(pct.coerceAtLeast(0.01f))
                                            .fillMaxHeight()
                                            .background(barColor)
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

@Composable
fun AppManagerScreen(
    repo: AppManagerRepository,
    loadApps: suspend () -> List<InstalledAppInfo>,
    onExportApks: (List<InstalledAppInfo>) -> Unit,
    onSendAppsLocalSend: (List<InstalledAppInfo>) -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var apps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var showSystem by remember { mutableStateOf(false) }
    var sortBySize by remember { mutableStateOf(false) }
    var activeAppMenu by remember { mutableStateOf<InstalledAppInfo?>(null) }
    var selectedPackages by remember { mutableStateOf<Set<String>>(emptySet()) }
    var isPreparingShare by remember { mutableStateOf(false) }

    BackHandler {
        if (selectedPackages.isNotEmpty()) {
            selectedPackages = emptySet()
        } else {
            onClose()
        }
    }

    LaunchedEffect(Unit) {
        isLoading = true
        apps = loadApps()
        isLoading = false
    }

    val filtered = remember(apps, query, showSystem, sortBySize) {
        apps
            .filter { showSystem || !it.isSystemApp }
            .filter {
                query.isBlank() ||
                    it.label.contains(query, ignoreCase = true) ||
                    it.packageName.contains(query, ignoreCase = true)
            }
            .let { list ->
                if (sortBySize) list.sortedByDescending { it.apkSizeBytes }
                else list.sortedBy { it.label.lowercase() }
            }
    }

    val selectedApps = remember(apps, selectedPackages) {
        apps.filter { it.packageName in selectedPackages }
    }

    val totalSelectedBytes = remember(selectedApps) {
        selectedApps.sumOf { it.apkSizeBytes }
    }

    fun toggleSelect(pkgName: String) {
        selectedPackages = if (pkgName in selectedPackages) {
            selectedPackages - pkgName
        } else {
            selectedPackages + pkgName
        }
    }

    fun shareBatch(batch: List<InstalledAppInfo>, clearSelectionAfter: Boolean) {
        if (batch.isEmpty() || isPreparingShare) return
        scope.launch {
            isPreparingShare = true
            val uris = withContext(Dispatchers.IO) {
                repo.prepareApkShareUris(batch)
            }
            isPreparingShare = false
            if (uris.isEmpty()) {
                onShowMessage(
                    if (batch.size == 1) "Unable to share ${batch.first().label} APK"
                    else "Unable to prepare selected APKs for sharing"
                )
            } else {
                val launched = repo.launchShareIntent(uris, batch)
                if (!launched) {
                    onShowMessage("No app available to share APK(s)")
                } else {
                    if (uris.size < batch.size) {
                        onShowMessage("Sharing ${uris.size} of ${batch.size} APKs")
                    }
                    if (clearSelectionAfter) {
                        selectedPackages = emptySet()
                    }
                }
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
                Column(modifier = Modifier.topBarSafeInsets()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                if (selectedPackages.isNotEmpty()) selectedPackages = emptySet() else onClose()
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = if (selectedPackages.isNotEmpty()) Icons.Default.Close else Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = if (selectedPackages.isNotEmpty()) "Clear selection" else "Close App Manager"
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (selectedPackages.isNotEmpty()) "${selectedPackages.size} selected" else "App Manager",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "${filtered.size} app(s)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (filtered.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    val filteredPkgs = filtered.map { it.packageName }.toSet()
                                    selectedPackages = if (filteredPkgs.all { it in selectedPackages }) {
                                        selectedPackages - filteredPkgs
                                    } else {
                                        selectedPackages + filteredPkgs
                                    }
                                },
                                modifier = Modifier.size(48.dp).testTag("app_manager_select_all")
                            ) {
                                Icon(Icons.Default.SelectAll, contentDescription = "Select all apps")
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text("Search apps or packages...") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (query.isNotEmpty()) {
                                    IconButton(onClick = { query = "" }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear")
                                    }
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = !showSystem,
                            onClick = { showSystem = false },
                            label = { Text("User Apps") }
                        )
                        FilterChip(
                            selected = showSystem,
                            onClick = { showSystem = true },
                            label = { Text("Include System") }
                        )
                        FilterChip(
                            selected = sortBySize,
                            onClick = { sortBySize = !sortBySize },
                            label = { Text("Sort: Size") }
                        )
                    }
                }
            }
        },
        bottomBar = {
            AnimatedVisibility(visible = selectedApps.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 6.dp,
                    shadowElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .bottomBarSafeInsets()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isPreparingShare) {
                                    "Preparing ${selectedApps.size} APK(s) to share..."
                                } else {
                                    "${selectedApps.size} app(s) selected • ${Formatters.formatBytes(totalSelectedBytes)}"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = {
                                    shareBatch(selectedApps.toList(), clearSelectionAfter = true)
                                },
                                enabled = !isPreparingShare,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("app_batch_share")
                            ) {
                                if (isPreparingShare) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Share", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = {
                                    val batch = selectedApps.toList()
                                    selectedPackages = emptySet()
                                    scope.launch { onExportApks(batch) }
                                },
                                enabled = !isPreparingShare,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("app_batch_copy_apk")
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("Copy APK", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = {
                                    val batch = selectedApps.toList()
                                    selectedPackages = emptySet()
                                    onSendAppsLocalSend(batch)
                                },
                                enabled = !isPreparingShare,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("app_batch_localsend")
                            ) {
                                Icon(Icons.Default.WifiTethering, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("LocalSend", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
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
                .then(
                    if (selectedApps.isEmpty()) Modifier.bottomAndImeSafeInsets()
                    else Modifier
                )
        ) {
            if (isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(filtered, key = { it.packageName }) { app ->
                        val isSelected = app.packageName in selectedPackages
                        AppRowItem(
                            app = app,
                            repo = repo,
                            isSelected = isSelected,
                            onClick = {
                                if (selectedPackages.isNotEmpty()) {
                                    toggleSelect(app.packageName)
                                } else {
                                    activeAppMenu = app
                                }
                            },
                            onLongClick = { toggleSelect(app.packageName) },
                            onToggleSelect = { toggleSelect(app.packageName) }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                    }
                }
            }
        }
    }

    activeAppMenu?.let { app ->
        val isSelected = app.packageName in selectedPackages
        AppActionMenuDialog(
            app = app,
            repo = repo,
            isSelected = isSelected,
            onDismiss = { activeAppMenu = null },
            onCopyPackageName = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("Package name", app.packageName))
                onShowMessage("Copied ${app.packageName}")
            },
            onLaunch = {
                activeAppMenu = null
                if (!repo.launchApp(app.packageName)) {
                    onShowMessage("Unable to launch ${app.label}")
                }
            },
            onAppInfo = {
                activeAppMenu = null
                repo.openAppSettings(app.packageName)
            },
            onCopyApk = {
                activeAppMenu = null
                scope.launch { onExportApks(listOf(app)) }
            },
            onSendLocalSend = {
                activeAppMenu = null
                onSendAppsLocalSend(listOf(app))
            },
            onShareApk = {
                activeAppMenu = null
                shareBatch(listOf(app), clearSelectionAfter = false)
            },
            onToggleSelect = {
                activeAppMenu = null
                toggleSelect(app.packageName)
            }
        )
    }
}

@Composable
private fun AppActionMenuDialog(
    app: InstalledAppInfo,
    repo: AppManagerRepository,
    isSelected: Boolean,
    onDismiss: () -> Unit,
    onCopyPackageName: () -> Unit,
    onLaunch: () -> Unit,
    onAppInfo: () -> Unit,
    onCopyApk: () -> Unit,
    onSendLocalSend: () -> Unit,
    onShareApk: () -> Unit,
    onToggleSelect: () -> Unit
) {
    val palette = LocalXPlorerPalette.current
    var iconBitmap by remember(app.packageName) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(app.packageName) {
        iconBitmap = withContext(Dispatchers.IO) { repo.loadAppIconBitmap(app.packageName) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
            modifier = Modifier
                .widthIn(min = 280.dp, max = 360.dp)
                .fillMaxWidth(0.86f)
                .heightIn(max = 620.dp)
                .testTag("app_action_menu_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header with app icon, title & selectable metadata
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val bmp = iconBitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = app.label,
                                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(10.dp))
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Android,
                                contentDescription = null,
                                tint = palette.apkOrange,
                                modifier = Modifier.size(42.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = app.label,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (app.isSystemApp) "System App" else "User App",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onCopyPackageName,
                            modifier = Modifier.size(40.dp).testTag("app_menu_copy_pkg")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Copy package name",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Selectable app metadata block
                    SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = app.packageName,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Version: ${app.versionName} (${app.versionCode}) • ${Formatters.formatBytes(app.apkSizeBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Updated: ${Formatters.formatFullDate(app.lastUpdateTime)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                // Rearranged vertical selectable action rows
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 4.dp)
                ) {
                    AppMenuActionRow(
                        icon = Icons.AutoMirrored.Filled.Launch,
                        iconTint = palette.successEmerald,
                        title = "Launch",
                        subtitle = "Open this application",
                        tag = "app_action_launch",
                        onClick = onLaunch
                    )
                    AppMenuActionRow(
                        icon = Icons.Default.Info,
                        iconTint = palette.expandTriangle,
                        title = "App info",
                        subtitle = "System settings, permissions & storage",
                        tag = "app_action_info",
                        onClick = onAppInfo
                    )
                    AppMenuActionRow(
                        icon = Icons.Default.ContentCopy,
                        iconTint = palette.mediaTeal,
                        title = "Copy APK",
                        subtitle = "Export APK file to active pane",
                        tag = "app_action_copy_apk",
                        onClick = onCopyApk
                    )
                    AppMenuActionRow(
                        icon = Icons.Default.WifiTethering,
                        iconTint = palette.archiveViolet,
                        title = "Send via LocalSend",
                        subtitle = "Transfer APK over local Wi-Fi",
                        tag = "app_action_localsend",
                        onClick = onSendLocalSend
                    )
                    AppMenuActionRow(
                        icon = Icons.Default.Share,
                        iconTint = palette.apkOrange,
                        title = "Share APK",
                        subtitle = "Send via Android share sheet",
                        tag = "app_action_share",
                        onClick = onShareApk
                    )
                    AppMenuActionRow(
                        icon = Icons.Default.Check,
                        iconTint = palette.folderAmber,
                        title = if (isSelected) "Deselect app" else "Select app",
                        subtitle = if (isSelected) "Remove from multi-selection" else "Mark for batch Share, Copy APK or LocalSend",
                        tag = "app_action_select",
                        onClick = onToggleSelect
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                // Dedicated non-overlapping footer
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("app_action_close")
                    ) {
                        Text("Close")
                    }
                }
            }
        }
    }
}

@Composable
private fun AppMenuActionRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppRowItem(
    app: InstalledAppInfo,
    repo: AppManagerRepository,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleSelect: () -> Unit
) {
    val palette = LocalXPlorerPalette.current
    var iconBitmap by remember(app.packageName) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(app.packageName) {
        iconBitmap = withContext(Dispatchers.IO) { repo.loadAppIconBitmap(app.packageName) }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isSelected) palette.selectedRowBg else Color.Transparent)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
            .testTag("app_row_${app.packageName}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val bmp = iconBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = app.label,
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp))
            )
        } else {
            Icon(
                imageVector = Icons.Default.Android,
                contentDescription = null,
                tint = palette.apkOrange,
                modifier = Modifier.size(40.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = app.label,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${app.packageName} • v${app.versionName}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = Formatters.formatBytes(app.apkSizeBytes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary
        )
        Box(
            modifier = Modifier
                .size(48.dp)
                .clickable(onClick = onToggleSelect)
                .testTag("app_select_${app.packageName}"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = if (isSelected) "Deselect ${app.label}" else "Select ${app.label}",
                tint = if (isSelected) palette.folderAmber else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
