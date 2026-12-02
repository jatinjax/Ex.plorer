package com.example.ui

import android.accounts.AccountManager
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.GridModeOption
import com.example.model.LocalSendTab
import com.example.model.NodeIconType
import com.example.model.NodeRef
import com.example.model.PaneLayoutMode
import com.example.model.PaneSide
import com.example.model.PaneState
import com.example.model.ToolOverlay
import com.example.model.TransferStatus
import com.example.model.TreeNodeItem
import com.example.model.CloudProvider
import com.example.ui.components.AddCloudServerDialog
import com.example.ui.components.CenterDualPaneRail
import com.example.ui.components.ChooseGoogleAccountDialog
import com.example.ui.components.CloudProviderConnectDialog
import com.example.ui.components.ConfigureButtonsDialog
import com.example.ui.components.ConnectedCloudServersDialog
import com.example.ui.components.ExplorerPane
import com.example.ui.components.MiniAudioPlayerBar
import com.example.ui.components.PeekingClassicSidebar
import com.example.ui.components.ShowOptionsDialog
import com.example.ui.components.XPlorerTopBar
import com.example.ui.theme.LocalAdaptiveUi
import com.example.ui.theme.bottomAndImeSafeInsets
import com.example.ui.theme.bottomBarSafeInsets
import com.example.ui.theme.computeAdaptiveUiMetrics
import com.example.ui.screens.AccessStatusBanner
import com.example.ui.screens.AddEditServerDialog
import com.example.ui.screens.AppManagerScreen
import com.example.ui.screens.ArchiveCreateDialog
import com.example.ui.screens.BatchRenameDialog
import com.example.ui.screens.BookmarksPickerDialog
import com.example.ui.screens.CopyMoveConfirmDialog
import com.example.ui.screens.DeleteConfirmDialog
import com.example.ui.screens.DiskMapScreen
import com.example.ui.screens.FtpServerScreen
import com.example.ui.screens.HexViewerScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.ImageViewerScreen
import com.example.ui.screens.IncomingTransferDialog
import com.example.ui.screens.KeyShortcutsDialog
import com.example.ui.screens.LanScannerScreen
import com.example.ui.screens.LocalSendScreen
import com.example.ui.screens.OfficeViewerScreen
import com.example.ui.screens.OperationProgressDialog
import com.example.ui.screens.PdfViewerScreen
import com.example.ui.screens.PermissionsAccessDialog
import com.example.ui.screens.ProgramLockOverlay
import com.example.ui.screens.PropertiesDialog
import com.example.ui.screens.RemoteServerBrowserScreen
import com.example.ui.screens.ResolutionPickerDialog
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TextEditorScreen
import com.example.ui.screens.TextInputDialog
import com.example.ui.screens.ThemePickerDialog
import com.example.ui.screens.TransferProgressDialog
import com.example.ui.screens.TrashScreen
import com.example.ui.screens.UltraSearchScreen
import com.example.ui.screens.VaultScreen
import com.example.ui.screens.VideoPlayerScreen
import com.example.ui.screens.WifiShareScreen
import com.example.ui.theme.XPlorerTheme
import com.example.util.PermissionHelper
import com.example.viewmodel.XPlorerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private sealed interface ActivePrompt {
    data class NewFolder(val side: PaneSide, val targetParentRef: NodeRef? = null) : ActivePrompt
    data class NewFile(val side: PaneSide, val targetParentRef: NodeRef? = null) : ActivePrompt
    data class RenameSingle(val side: PaneSide, val item: TreeNodeItem) : ActivePrompt
    data class CompressZip(
        val side: PaneSide,
        val items: List<TreeNodeItem>,
        val deleteSourceAfter: Boolean = false
    ) : ActivePrompt
    data class DeleteItems(val side: PaneSide, val items: List<TreeNodeItem>) : ActivePrompt
    data class CopyMoveOpposite(
        val fromSide: PaneSide,
        val items: List<TreeNodeItem>,
        val destinationPath: String,
        val initialMoveMode: Boolean
    ) : ActivePrompt
    data object KeyShortcuts : ActivePrompt
    data object BookmarksPicker : ActivePrompt
}

@Composable
fun XPlorerApp(viewModel: XPlorerViewModel) {
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val leftPane by viewModel.leftPane.collectAsStateWithLifecycle()
    val rightPane by viewModel.rightPane.collectAsStateWithLifecycle()
    val activePane by viewModel.activePane.collectAsStateWithLifecycle()
    val activeTool by viewModel.activeTool.collectAsStateWithLifecycle()
    val progress by viewModel.operationProgress.collectAsStateWithLifecycle()
    val audioState by viewModel.audioState.collectAsStateWithLifecycle()
    val wifiState by viewModel.wifiState.collectAsStateWithLifecycle()
    val wifiSecurityConfig by viewModel.wifiSecurityConfig.collectAsStateWithLifecycle()
    val ftpState by viewModel.ftpState.collectAsStateWithLifecycle()
    val savedServers by viewModel.savedServers.collectAsStateWithLifecycle()
    val cloudAccounts by viewModel.cloudAccounts.collectAsStateWithLifecycle()
    val customCloudOAuth by viewModel.customCloudOAuth.collectAsStateWithLifecycle()
    val cloudConnecting by viewModel.cloudConnecting.collectAsStateWithLifecycle()
    val cloudError by viewModel.cloudError.collectAsStateWithLifecycle()
    val browsingHistory by viewModel.browsingHistory.collectAsStateWithLifecycle()
    val clipboardItems by viewModel.clipboardItems.collectAsStateWithLifecycle()
    val incomingLocalSend by viewModel.localSendEngine.incomingRequest.collectAsStateWithLifecycle()
    val activeLocalSendTransfer by viewModel.localSendEngine.activeTransfer.collectAsStateWithLifecycle()
    val showOptionsForPane by viewModel.showOptionsForPane.collectAsStateWithLifecycle()
    val showConfigureButtons by viewModel.showConfigureButtons.collectAsStateWithLifecycle()
    val detectedRemovableVolumes by viewModel.detectedRemovableVolumes.collectAsStateWithLifecycle()
    val storageIndexStats by viewModel.storageIndexStats.collectAsStateWithLifecycle()
    val pendingApkInstall by viewModel.pendingApkInstallPermission.collectAsStateWithLifecycle()
    val autoLinkedSdCount = remember(detectedRemovableVolumes) {
        detectedRemovableVolumes.count { it.isAutoLinked }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var activePrompt by remember { mutableStateOf<ActivePrompt?>(null) }
    var pendingImportSide by remember { mutableStateOf(PaneSide.LEFT) }
    var pendingCloudSafProvider by remember { mutableStateOf<com.example.model.CloudProvider?>(null) }
    var filterTriggerToken by remember { mutableIntStateOf(0) }
    var lastBackPressTime by remember { mutableLongStateOf(0L) }
    var isAppUnlocked by rememberSaveable(prefs.programPasswordHash) {
        mutableStateOf(prefs.programPasswordHash == null)
    }

    var accessStatus by remember {
        mutableStateOf(
            PermissionHelper.checkAccessStatus(context, prefs.linkedFolders.size, autoLinkedSdCount)
        )
    }
    var hasPromptedOnLaunch by rememberSaveable { mutableStateOf(false) }
    var showStartupPermissionsDialog by rememberSaveable { mutableStateOf(false) }
    var pendingAllFilesAfterRuntime by remember { mutableStateOf(false) }
    var awaitingAllFilesReturn by remember { mutableStateOf(false) }
    var awaitingUnknownSourcesReturn by remember { mutableStateOf(false) }

    fun syncAccessStatus(notifyIfAllGranted: Boolean = false) {
        val prev = accessStatus
        val updated = PermissionHelper.checkAccessStatus(context, prefs.linkedFolders.size, autoLinkedSdCount)
        accessStatus = updated
        if ((updated.allFilesAccess && !prev.allFilesAccess) ||
            (updated.allRequiredGranted && !prev.allRequiredGranted)
        ) {
            viewModel.onAccessGrantedRefresh(notify = notifyIfAllGranted && updated.allRequiredGranted)
        }
        if (updated.allRequiredGranted) {
            showStartupPermissionsDialog = false
            if (activeTool == ToolOverlay.PermissionsAccess) {
                viewModel.closeTool()
            }
        }
    }

    fun openAllFilesAccessSettings() {
        awaitingAllFilesReturn = true
        val launched = PermissionHelper.launchAllFilesAccessSettings(context)
        if (!launched) {
            awaitingAllFilesReturn = false
            scope.launch {
                snackbarHostState.showSnackbar("Unable to open Android All Files Access settings")
            }
        }
    }

    var selectedCloudConnectProvider by remember { mutableStateOf<CloudProvider?>(null) }
    var showGoogleAccountFallback by remember { mutableStateOf(false) }
    var showConnectedCloudDialog by remember { mutableStateOf(false) }

    LaunchedEffect(activeTool) {
        if (activeTool !is ToolOverlay.CloudStorageManager) {
            selectedCloudConnectProvider = null
            showGoogleAccountFallback = false
            showConnectedCloudDialog = false
        }
    }

    fun launchCloudOAuthFlow(provider: CloudProvider, useEu: Boolean = false, loginHint: String? = null) {
        val authUrl = viewModel.startCloudOAuth(provider, useEu, loginHint)
        if (!authUrl.isNullOrBlank()) {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(authUrl)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }.onFailure {
                scope.launch { snackbarHostState.showSnackbar("No browser app found to open sign-in page") }
            }
        } else {
            selectedCloudConnectProvider = provider
        }
    }

    val googleAccountPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val chosenEmail = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)?.trim()
            viewModel.closeTool()
            launchCloudOAuthFlow(CloudProvider.GOOGLE_DRIVE, useEu = false, loginHint = chosenEmail)
        }
    }

    val runtimePermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val shouldOpenAllFiles = pendingAllFilesAfterRuntime
        pendingAllFilesAfterRuntime = false
        syncAccessStatus(notifyIfAllGranted = !shouldOpenAllFiles)
        if (shouldOpenAllFiles && !PermissionHelper.hasAllFilesAccess(context) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            openAllFilesAccessSettings()
        }
    }

    fun requestAllAccessFlow() {
        val missingRuntime = PermissionHelper.getMissingRuntimePermissions(context)
        if (missingRuntime.isNotEmpty()) {
            pendingAllFilesAfterRuntime = true
            runtimePermissionsLauncher.launch(missingRuntime)
        } else if (!PermissionHelper.hasAllFilesAccess(context)) {
            openAllFilesAccessSettings()
        } else {
            syncAccessStatus(notifyIfAllGranted = true)
            if (activeTool == ToolOverlay.PermissionsAccess) {
                viewModel.closeTool()
            }
        }
    }

    val latestSyncAccessStatus by rememberUpdatedState(::syncAccessStatus)
    val latestAwaitingAllFilesReturn by rememberUpdatedState(awaitingAllFilesReturn)
    val latestAwaitingUnknownSourcesReturn by rememberUpdatedState(awaitingUnknownSourcesReturn)

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                latestSyncAccessStatus(true)
                viewModel.syncRemovableStorageAndRefresh(notifyOnChange = false)
                viewModel.syncNewlyAddedIfReady()
                if (latestAwaitingAllFilesReturn) {
                    awaitingAllFilesReturn = false
                    if (!PermissionHelper.hasAllFilesAccess(context)) {
                        scope.launch {
                            delay(350L)
                            latestSyncAccessStatus(true)
                        }
                    }
                }
                if (latestAwaitingUnknownSourcesReturn) {
                    awaitingUnknownSourcesReturn = false
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                        context.packageManager.canRequestPackageInstalls()
                    ) {
                        viewModel.resumePendingApkInstall()
                    } else {
                        scope.launch {
                            delay(300L)
                            viewModel.resumePendingApkInstall()
                        }
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Real-time SD card & USB OTG mount/unmount auto-link receiver
    DisposableEffect(context) {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_MEDIA_MOUNTED)
            addAction(Intent.ACTION_MEDIA_UNMOUNTED)
            addAction(Intent.ACTION_MEDIA_REMOVED)
            addAction(Intent.ACTION_MEDIA_EJECT)
            addAction(Intent.ACTION_MEDIA_BAD_REMOVAL)
            addDataScheme("file")
        }
        val mediaReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                viewModel.syncRemovableStorageAndRefresh(notifyOnChange = true)
            }
        }
        runCatching {
            ContextCompat.registerReceiver(
                context,
                mediaReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
        }
        onDispose {
            runCatching { context.unregisterReceiver(mediaReceiver) }
        }
    }

    LaunchedEffect(prefs.linkedFolders.size, autoLinkedSdCount) {
        accessStatus = PermissionHelper.checkAccessStatus(context, prefs.linkedFolders.size, autoLinkedSdCount)
    }

    LaunchedEffect(Unit) {
        val initial = PermissionHelper.checkAccessStatus(context, prefs.linkedFolders.size, autoLinkedSdCount)
        accessStatus = initial
        if (!initial.allRequiredGranted && !hasPromptedOnLaunch) {
            hasPromptedOnLaunch = true
            showStartupPermissionsDialog = true
            val missingRuntime = PermissionHelper.getMissingRuntimePermissions(context)
            if (missingRuntime.isNotEmpty()) {
                runtimePermissionsLauncher.launch(missingRuntime)
            }
        }
    }

    val openDocTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.linkSafFolder(uri)
        }
    }

    val openCloudSafTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        val provider = pendingCloudSafProvider
        pendingCloudSafProvider = null
        if (uri != null && provider != null) {
            viewModel.linkCloudSafProvider(provider, uri)
        }
    }

    val openVolumeTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = if (result.resultCode == Activity.RESULT_OK) result.data?.data else null
        if (uri != null) {
            viewModel.linkSafFolder(uri)
        }
    }

    val importFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.importPickedUris(pendingImportSide, uris)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbar.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.linkFolderRequests.collect {
            openDocTreeLauncher.launch(null)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.linkVolumeRequests.collect { volumeUuid ->
            val intent = viewModel.engine.safHelper.buildRemovableVolumeTreeIntent(volumeUuid)
            runCatching {
                openVolumeTreeLauncher.launch(intent)
            }.onFailure {
                runCatching { openDocTreeLauncher.launch(null) }
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.importFileRequests.collect { side ->
            pendingImportSide = side
            importFilesLauncher.launch(arrayOf("*/*"))
        }
    }

    val activePaneSnapshot = if (activePane == PaneSide.LEFT) leftPane else rightPane
    BackHandler(enabled = activeTool != null) {
        viewModel.closeTool()
    }
    BackHandler(
        enabled = activeTool == null &&
            (activePrompt != null || showOptionsForPane != null || showConfigureButtons)
    ) {
        when {
            activePrompt != null -> activePrompt = null
            showOptionsForPane != null -> viewModel.dismissShowOptions()
            showConfigureButtons -> viewModel.dismissConfigureButtons()
        }
    }
    val canNavigateBackInPane = activeTool == null &&
        activePrompt == null &&
        showOptionsForPane == null &&
        !showConfigureButtons &&
        (activePaneSnapshot.selectedIds.isNotEmpty() || viewModel.canNavigateUp(activePane))
    BackHandler(enabled = canNavigateBackInPane) {
        when {
            activePaneSnapshot.filterQuery.isNotEmpty() -> viewModel.setFilterQuery(activePane, "")
            activePaneSnapshot.selectedIds.isNotEmpty() -> viewModel.clearSelection(activePane)
            else -> viewModel.navigateUp(activePane)
        }
    }
    BackHandler(
        enabled = activeTool == null &&
            !canNavigateBackInPane &&
            activePrompt == null &&
            showOptionsForPane == null &&
            !showConfigureButtons &&
            prefs.askToExit
    ) {
        val now = System.currentTimeMillis()
        if (now - lastBackPressTime < 2000L) {
            (context as? Activity)?.finish()
        } else {
            lastBackPressTime = now
            scope.launch { snackbarHostState.showSnackbar("Press Back again to exit") }
        }
    }

    fun requestCopyOrMove(
        side: PaneSide,
        initialMove: Boolean,
        explicitTargets: List<TreeNodeItem>? = null
    ) {
        val targets = explicitTargets?.takeIf { it.isNotEmpty() } ?: viewModel.getActionTargets(side)
        if (targets.isEmpty()) {
            scope.launch { snackbarHostState.showSnackbar("Select files or folders first") }
            return
        }
        val dest = viewModel.resolveOppositeCopyDestination(side)
        if (dest != null) {
            activePrompt = ActivePrompt.CopyMoveOpposite(
                fromSide = side,
                items = targets,
                destinationPath = dest.second,
                initialMoveMode = initialMove
            )
        } else {
            viewModel.copyOrMoveToOpposite(side, isMove = initialMove, targetsOverride = targets)
        }
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                if (prefs.fullscreenMode) {
                    controller.hide(WindowInsetsCompat.Type.statusBars())
                    controller.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                } else {
                    controller.show(WindowInsetsCompat.Type.statusBars())
                }
            }
        }
    }

    val baseDensity = LocalDensity.current
    val scaledDensity = remember(baseDensity, prefs.resolutionScale, prefs.fontScalePercent) {
        val rawFontScale = baseDensity.fontScale * prefs.resolutionScale * (prefs.fontScalePercent / 100f)
        Density(
            density = baseDensity.density * prefs.resolutionScale,
            fontScale = rawFontScale.coerceIn(0.75f, 1.65f)
        )
    }

    CompositionLocalProvider(LocalDensity provides scaledDensity) {
        XPlorerTheme(themeMode = prefs.themeMode, darkThemeOption = prefs.darkThemeOption) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val physicalWidth = maxWidth * prefs.resolutionScale
                val physicalHeight = maxHeight * prefs.resolutionScale
                val adaptiveUi = remember(physicalWidth, physicalHeight) {
                    computeAdaptiveUiMetrics(physicalWidth, physicalHeight)
                }
                CompositionLocalProvider(LocalAdaptiveUi provides adaptiveUi) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        val isSplitView = when (prefs.paneLayoutMode) {
                            PaneLayoutMode.AUTO -> physicalWidth >= 600.dp
                            PaneLayoutMode.PEEKING_CLASSIC -> false
                            PaneLayoutMode.SIDE_BY_SIDE -> true
                        }
                    val activePaneState = if (activePane == PaneSide.LEFT) leftPane else rightPane
                    val oppositePaneState = if (activePane == PaneSide.LEFT) rightPane else leftPane
                    val canWriteActive = activePaneState.currentRootRef is NodeRef.LocalFile ||
                        activePaneState.currentRootRef is NodeRef.SafDoc ||
                        activePaneState.currentRootRef is NodeRef.CloudAccountRoot ||
                        (activePaneState.currentRootRef is NodeRef.CloudItem && activePaneState.currentRootRef.isDirectory)
                    val canNavigateUpActive = activePaneState.breadcrumbs.size > 1 ||
                        activePaneState.expandedIds.isNotEmpty() ||
                        activePaneState.filterQuery.isNotEmpty() ||
                        viewModel.canNavigateUp(activePane)
                    val actionTargets = remember(activePaneState) {
                        viewModel.getActionTargets(activePane)
                    }

                    fun executeRailAction(actionId: String) {
                        val liveTargets = viewModel.getActionTargets(activePane)
                        when (actionId) {
                            "show_details" -> liveTargets.firstOrNull()?.let { viewModel.openProperties(it) }
                            "filter" -> {
                                if (activePaneState.currentRootRef is NodeRef.VirtualRoot) {
                                    viewModel.openSearch(activePane)
                                } else {
                                    filterTriggerToken++
                                }
                            }
                            "home" -> viewModel.navigateHome(activePane)
                            "bookmarks" -> activePrompt = ActivePrompt.BookmarksPicker
                            "up_dir" -> viewModel.navigateUp(activePane)
                            "switch_pane" -> viewModel.setActivePane(activePane.opposite())
                            "disk_map" -> viewModel.openDiskMap(activePane)
                            "show_other_pane" -> {
                                val target = liveTargets.firstOrNull()
                                if (target != null) {
                                    viewModel.showOnOppositePane(activePane, target)
                                } else {
                                    viewModel.syncOppositePane(activePane)
                                }
                            }
                            "rename" -> {
                                if (liveTargets.size == 1) {
                                    activePrompt = ActivePrompt.RenameSingle(activePane, liveTargets.first())
                                } else if (liveTargets.size > 1) {
                                    viewModel.openBatchRename(activePane)
                                }
                            }
                            "copy" -> requestCopyOrMove(activePane, initialMove = false)
                            "paste" -> viewModel.pasteFromClipboard(activePane)
                            "clipboard" -> {
                                val explicitSelected = viewModel.getSelectedItems(activePane)
                                if (clipboardItems.isNotEmpty() && explicitSelected.isEmpty()) {
                                    viewModel.pasteFromClipboard(activePane)
                                } else if (liveTargets.isNotEmpty()) {
                                    viewModel.copyToClipboard(activePane, liveTargets)
                                } else if (clipboardItems.isNotEmpty()) {
                                    viewModel.pasteFromClipboard(activePane)
                                } else {
                                    scope.launch { snackbarHostState.showSnackbar("Select files to copy to clipboard") }
                                }
                            }
                            "move" -> requestCopyOrMove(activePane, initialMove = true)
                            "clear_clipboard" -> {
                                viewModel.clearClipboard()
                                scope.launch { snackbarHostState.showSnackbar("Clipboard cleared") }
                            }
                            "zip" -> {
                                if (liveTargets.isNotEmpty()) {
                                    activePrompt = ActivePrompt.CompressZip(activePane, liveTargets, deleteSourceAfter = false)
                                }
                            }
                            "move_to_zip" -> {
                                if (liveTargets.isNotEmpty()) {
                                    activePrompt = ActivePrompt.CompressZip(activePane, liveTargets, deleteSourceAfter = true)
                                }
                            }
                            "delete" -> {
                                if (liveTargets.isNotEmpty()) {
                                    activePrompt = ActivePrompt.DeleteItems(activePane, liveTargets)
                                }
                            }
                            "new_folder" -> activePrompt = ActivePrompt.NewFolder(activePane)
                            "play" -> liveTargets.firstOrNull()?.let { viewModel.playNode(activePane, it) }
                            "wifi_server" -> viewModel.openTool(ToolOverlay.WifiShare())
                            "ftp_server" -> viewModel.openTool(ToolOverlay.FtpServer)
                            "share" -> if (liveTargets.isNotEmpty()) viewModel.shareNodes(liveTargets)
                            "new_text_file" -> activePrompt = ActivePrompt.NewFile(activePane)
                            "show_hidden" -> viewModel.setShowHidden(!prefs.showHiddenFiles)
                            "sort_by" -> viewModel.cyclePaneSort(activePane)
                            "find" -> viewModel.openSearch(activePane)
                            "config" -> viewModel.openTool(ToolOverlay.Settings)
                            "key_shortcuts" -> activePrompt = ActivePrompt.KeyShortcuts
                            "configure_buttons" -> viewModel.openConfigureButtons()
                            "step_back" -> viewModel.stepBack(activePane)
                            "step_forward" -> viewModel.stepForward(activePane)
                            "history" -> viewModel.openTool(ToolOverlay.History)
                            "exit" -> (context as? Activity)?.finish()
                            "refresh" -> viewModel.refreshPane(activePane, forceCloudRefresh = true)
                            "localsend" -> {
                                if (liveTargets.isNotEmpty()) {
                                    viewModel.sendNodesViaLocalSend(liveTargets)
                                } else {
                                    viewModel.openLocalSend(LocalSendTab.RECEIVE)
                                }
                            }
                            "resolution" -> viewModel.openTool(ToolOverlay.ResolutionPicker)
                            "themes" -> viewModel.openTool(ToolOverlay.ThemePicker)
                        }
                    }

                    Scaffold(
                        containerColor = MaterialTheme.colorScheme.background,
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        snackbarHost = {
                            SnackbarHost(
                                hostState = snackbarHostState,
                                modifier = Modifier.bottomAndImeSafeInsets()
                            )
                        },
                        topBar = {
                            XPlorerTopBar(
                                activePane = activePane,
                                canNavigateUp = canNavigateUpActive,
                                isSplitView = isSplitView,
                                resolutionScale = prefs.resolutionScale,
                                portraitToolbarButtons = prefs.portraitToolbarButtons,
                                onBackClick = {
                                    if (canNavigateUpActive) {
                                        viewModel.navigateUp(activePane)
                                    } else {
                                        viewModel.setActivePane(activePane.opposite())
                                    }
                                },
                                onSwitchPane = { viewModel.setActivePane(activePane.opposite()) },
                                onToggleSplitView = {
                                    val next = if (isSplitView) PaneLayoutMode.PEEKING_CLASSIC else PaneLayoutMode.SIDE_BY_SIDE
                                    viewModel.setPaneLayoutMode(next)
                                },
                                onSwapPanes = { viewModel.swapPanes() },
                                onOpenSearch = { viewModel.openSearch(activePane) },
                                onOpenDiskMap = { viewModel.openDiskMap(activePane) },
                                onOpenAppManager = { viewModel.openTool(ToolOverlay.AppManager) },
                                onOpenWifiShare = { viewModel.openTool(ToolOverlay.WifiShare()) },
                                onOpenFtpServer = { viewModel.openTool(ToolOverlay.FtpServer) },
                                onOpenHistory = { viewModel.openTool(ToolOverlay.History) },
                                onOpenLocalSend = {
                                    if (actionTargets.isNotEmpty()) {
                                        viewModel.sendNodesViaLocalSend(actionTargets)
                                    } else {
                                        viewModel.openLocalSend(LocalSendTab.RECEIVE)
                                    }
                                },
                                onOpenVault = { viewModel.openTool(ToolOverlay.Vault) },
                                onOpenTrash = { viewModel.openTool(ToolOverlay.Trash) },
                                onLinkSafFolder = { openDocTreeLauncher.launch(null) },
                                onOpenResolution = { viewModel.openTool(ToolOverlay.ResolutionPicker) },
                                onOpenThemes = { viewModel.openTool(ToolOverlay.ThemePicker) },
                                onOpenPermissions = { viewModel.openTool(ToolOverlay.PermissionsAccess) },
                                onOpenSettings = { viewModel.openTool(ToolOverlay.Settings) }
                            )
                        },
                        bottomBar = {
                            audioState?.let { audio ->
                                MiniAudioPlayerBar(
                                    state = audio,
                                    onTogglePlayPause = { viewModel.toggleAudioPlayPause() },
                                    onSeek = { viewModel.seekAudio(it) },
                                    onClose = { viewModel.stopAudio() }
                                )
                            }
                        }
                    ) { innerPadding ->
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            if (!accessStatus.allRequiredGranted &&
                                !showStartupPermissionsDialog &&
                                activeTool != ToolOverlay.PermissionsAccess
                            ) {
                                AccessStatusBanner(
                                    missingCount = accessStatus.missingCount,
                                    onGrantClick = { viewModel.openTool(ToolOverlay.PermissionsAccess) }
                                )
                            }
                            if (storageIndexStats.isIndexing && activeTool == null) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { viewModel.openSearch(activePane) }
                                        .testTag("auto_indexing_banner")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        val bannerText = if (storageIndexStats.isIncrementalSync) {
                                            "Syncing storage cache… ${storageIndexStats.fileCount} files, ${storageIndexStats.folderCount} folders"
                                        } else {
                                            "Indexing all storage… ${storageIndexStats.fileCount} files, ${storageIndexStats.folderCount} folders"
                                        }
                                        Text(
                                            text = bannerText,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "Search",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                            }
                            if (prefs.clipboardToolbar && (actionTargets.isNotEmpty() || clipboardItems.isNotEmpty())) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    tonalElevation = 2.dp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("clipboard_toolbar")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = if (clipboardItems.isNotEmpty()) {
                                                "Clipboard: ${clipboardItems.size}"
                                            } else {
                                                "${actionTargets.size} selected"
                                            },
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            TextButton(
                                                onClick = { viewModel.copyToClipboard(activePane) },
                                                enabled = actionTargets.isNotEmpty()
                                            ) {
                                                Text("Copy")
                                            }
                                            TextButton(
                                                onClick = { viewModel.pasteFromClipboard(activePane) },
                                                enabled = clipboardItems.isNotEmpty() && canWriteActive
                                            ) {
                                                Text("Paste")
                                            }
                                            if (clipboardItems.isNotEmpty()) {
                                                TextButton(onClick = { viewModel.clearClipboard() }) {
                                                    Text("Clear")
                                                }
                                            }
                                        }
                                    }
                                }
                                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                            }
                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                if (isSplitView) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .bottomBarSafeInsets()
                                            .padding(horizontal = 4.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                    PaneContainer(
                                        state = leftPane,
                                        isActive = activePane == PaneSide.LEFT,
                                        showTreeLines = prefs.showTreeLines,
                                        showPaneBorder = true,
                                        gridMode = prefs.gridMode,
                                        itemHeightPercent = prefs.itemHeightPercent,
                                        filterTriggerToken = filterTriggerToken,
                                        viewModel = viewModel,
                                        onRequestCopyOrMove = { side, move, item ->
                                            requestCopyOrMove(side, move, item)
                                        },
                                        onPrompt = { activePrompt = it }
                                    )
                                }
                                CenterDualPaneRail(
                                    activePane = activePane,
                                    hasSelection = actionTargets.isNotEmpty(),
                                    canWriteHere = canWriteActive,
                                    clipboardCount = clipboardItems.size,
                                    onCopy = { requestCopyOrMove(activePane, initialMove = false) },
                                    onPaste = { viewModel.pasteFromClipboard(activePane) },
                                    onMove = { requestCopyOrMove(activePane, initialMove = true) },
                                    onDelete = {
                                        val live = viewModel.getActionTargets(activePane)
                                        if (live.isNotEmpty()) {
                                            activePrompt = ActivePrompt.DeleteItems(activePane, live)
                                        }
                                    },
                                    onRename = {
                                        val live = viewModel.getActionTargets(activePane)
                                        if (live.size == 1) {
                                            activePrompt = ActivePrompt.RenameSingle(activePane, live.first())
                                        } else if (live.size > 1) {
                                            viewModel.openBatchRename(activePane)
                                        }
                                    },
                                    onNewFolder = { activePrompt = ActivePrompt.NewFolder(activePane) },
                                    onNewFile = { activePrompt = ActivePrompt.NewFile(activePane) },
                                    onImportFiles = { viewModel.requestImportFiles(activePane) },
                                    onZip = {
                                        val live = viewModel.getActionTargets(activePane)
                                        if (live.isNotEmpty()) {
                                            activePrompt = ActivePrompt.CompressZip(activePane, live)
                                        }
                                    },
                                    onSync = { viewModel.syncOppositePane(activePane) },
                                    onSwap = { viewModel.swapPanes() },
                                    onSelectAll = { viewModel.selectAll(activePane) },
                                    onClearSelection = { viewModel.clearSelection(activePane) },
                                    onPropertiesSelected = {
                                        viewModel.getActionTargets(activePane).firstOrNull()?.let { viewModel.openProperties(it) }
                                    },
                                    onOpenDiskMap = { viewModel.openDiskMap(activePane) },
                                    onOpenLocalSend = {
                                        val live = viewModel.getActionTargets(activePane)
                                        if (live.isNotEmpty()) {
                                            viewModel.sendNodesViaLocalSend(live)
                                        } else {
                                            viewModel.openLocalSend(LocalSendTab.RECEIVE)
                                        }
                                    }
                                )
                                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                    PaneContainer(
                                        state = rightPane,
                                        isActive = activePane == PaneSide.RIGHT,
                                        showTreeLines = prefs.showTreeLines,
                                        showPaneBorder = true,
                                        gridMode = prefs.gridMode,
                                        itemHeightPercent = prefs.itemHeightPercent,
                                        filterTriggerToken = filterTriggerToken,
                                        viewModel = viewModel,
                                        onRequestCopyOrMove = { side, move, item ->
                                            requestCopyOrMove(side, move, item)
                                        },
                                        onPrompt = { activePrompt = it }
                                    )
                                }
                            }
                        } else {
                            // Classic Peeking Dual-Pane Layout (matches Screenshots 1 & 2)
                            val oppositeFocusedRootItem = if (oppositePaneState.currentRootRef is NodeRef.VirtualRoot) {
                                oppositePaneState.items.firstOrNull { it.id == oppositePaneState.focusedId }
                                    ?: oppositePaneState.items.firstOrNull()
                            } else null
                            val oppositePeekLabel = oppositeFocusedRootItem?.name ?: oppositePaneState.currentPathLabel
                            val oppositePeekIcon = oppositeFocusedRootItem?.iconType ?: NodeIconType.FOLDER

                            val sidebar: @Composable () -> Unit = {
                                PeekingClassicSidebar(
                                    activePane = activePane,
                                    oppositePaneLabel = oppositePeekLabel,
                                    oppositePaneIcon = oppositePeekIcon,
                                    buttonOrder = prefs.railButtonOrder,
                                    hiddenRailButtons = prefs.hiddenRailButtons,
                                    longPressActions = prefs.railLongPressActions,
                                    canNavigateUp = canNavigateUpActive,
                                    hasTarget = actionTargets.isNotEmpty(),
                                    selectedCount = activePaneState.selectedIds.size,
                                    canWriteHere = canWriteActive,
                                    clipboardCount = clipboardItems.size,
                                    showHidden = prefs.showHiddenFiles,
                                    resolutionScale = prefs.resolutionScale,
                                    onSwitchPane = { viewModel.setActivePane(activePane.opposite()) },
                                    onExecuteRailAction = ::executeRailAction
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxSize()
                            ) {
                                if (activePane == PaneSide.RIGHT) {
                                    sidebar()
                                }
                                val activeOuterEdge = if (activePane == PaneSide.LEFT) {
                                    WindowInsetsSides.Start
                                } else {
                                    WindowInsetsSides.End
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .windowInsetsPadding(
                                            WindowInsets.navigationBars
                                                .union(WindowInsets.displayCutout)
                                                .only(WindowInsetsSides.Bottom + activeOuterEdge)
                                        )
                                ) {
                                    PaneContainer(
                                        state = activePaneState,
                                        isActive = true,
                                        showTreeLines = prefs.showTreeLines,
                                        showPaneBorder = false,
                                        gridMode = prefs.gridMode,
                                        itemHeightPercent = prefs.itemHeightPercent,
                                        filterTriggerToken = filterTriggerToken,
                                        viewModel = viewModel,
                                        onRequestCopyOrMove = { side, move, item ->
                                            requestCopyOrMove(side, move, item)
                                        },
                                        onPrompt = { activePrompt = it }
                                    )
                                }
                                if (activePane == PaneSide.LEFT) {
                                    sidebar()
                                }
                            }
                                }
                            }
                        }
                    }

                // Tool & Viewer Overlays
                when (val tool = activeTool) {
                    is ToolOverlay.TextEditor -> TextEditorScreen(
                        title = tool.title,
                        nodeRef = tool.nodeRef,
                        readOnly = tool.readOnly,
                        ops = viewModel.ops,
                        textEncoding = prefs.textEncoding,
                        onSaved = { msg ->
                            viewModel.refreshPane(activePane)
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        },
                        onClose = { viewModel.closeTool() }
                    )
                    is ToolOverlay.HexViewer -> HexViewerScreen(
                        title = tool.title,
                        nodeRef = tool.nodeRef,
                        ops = viewModel.ops,
                        onClose = { viewModel.closeTool() }
                    )
                    is ToolOverlay.ImageViewer -> ImageViewerScreen(
                        initialTitle = tool.title,
                        initialRef = tool.currentRef,
                        siblingRefs = tool.siblingImages,
                        engine = viewModel.engine,
                        autoSlideshow = tool.autoSlideshow,
                        onShare = { ref -> viewModel.shareNode(ref, "image/*") },
                        onClose = { viewModel.closeTool() }
                    )
                    is ToolOverlay.VideoPlayer -> VideoPlayerScreen(
                        title = tool.title,
                        nodeRef = tool.nodeRef,
                        engine = viewModel.engine,
                        onClose = { viewModel.closeTool() }
                    )
                    is ToolOverlay.PdfViewer -> PdfViewerScreen(
                        title = tool.title,
                        nodeRef = tool.nodeRef,
                        engine = viewModel.engine,
                        openInEditMode = tool.openInEditMode,
                        onOpenWithExternal = { viewModel.openWithExternalApp(tool.nodeRef, "application/pdf") },
                        onShare = { viewModel.shareNode(tool.nodeRef, "application/pdf") },
                        onSaved = { saved ->
                            val msg = if (saved.createdNewCopy) "Saved PDF copy: ${saved.title}" else "Saved ${saved.title}"
                            viewModel.onDocumentEdited(
                                message = msg,
                                updatedPdf = saved.title to saved.nodeRef
                            )
                        },
                        onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                        onClose = { viewModel.closeTool() }
                    )
                    is ToolOverlay.OfficeViewer -> {
                        val resolvedMime = tool.mimeType.ifBlank { com.example.util.Formatters.guessMimeType(tool.title) }
                        OfficeViewerScreen(
                            title = tool.title,
                            nodeRef = tool.nodeRef,
                            mimeType = resolvedMime,
                            engine = viewModel.engine,
                            openInEditMode = tool.openInEditMode,
                            onOpenWithExternal = { viewModel.openWithExternalApp(tool.nodeRef, resolvedMime) },
                            onShare = { viewModel.shareNode(tool.nodeRef, resolvedMime) },
                            onCopiedCell = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                            onSaved = { saved ->
                                val msg = if (saved.createdNewCopy) "Saved ${saved.title}" else "Saved changes to ${saved.title}"
                                viewModel.onDocumentEdited(
                                    message = msg,
                                    updatedOffice = Triple(saved.title, saved.nodeRef, saved.mimeType)
                                )
                            },
                            onExportedPdf = { saved ->
                                viewModel.onDocumentEdited(message = "Exported PDF: ${saved.title}")
                            },
                            onClose = { viewModel.closeTool() }
                        )
                    }
                    is ToolOverlay.PropertiesDialog -> PropertiesDialog(
                        loadProperties = { viewModel.loadProperties(tool.nodeRef) },
                        onCopiedHash = { scope.launch { snackbarHostState.showSnackbar("Hash copied") } },
                        onDismiss = { viewModel.closeTool() }
                    )
                    is ToolOverlay.BatchRenameDialog -> BatchRenameDialog(
                        nodes = tool.nodes,
                        onApply = { p, s, f, r, num, start ->
                            viewModel.batchRename(tool.side, tool.nodes, p, s, f, r, num, start)
                        },
                        onDismiss = { viewModel.closeTool() }
                    )
                    is ToolOverlay.DiskMap -> DiskMapScreen(
                        rootTitle = tool.rootTitle,
                        storageUsedTotal = viewModel.engine.getPrimaryStorageStats(),
                        loadDiskMap = { viewModel.loadDiskMap(tool.rootRef) },
                        onOpenInPane = { ref, name ->
                            viewModel.closeTool()
                            if (ref is NodeRef.LocalFile && File(ref.path).isDirectory) {
                                viewModel.navigateInto(activePane, name, ref)
                            } else if (ref is NodeRef.SafDoc && ref.isDirectory) {
                                viewModel.navigateInto(activePane, name, ref)
                            } else {
                                viewModel.openTool(ToolOverlay.PropertiesDialog(ref))
                            }
                        },
                        onClose = { viewModel.closeTool() }
                    )
                    ToolOverlay.AppManager -> AppManagerScreen(
                        repo = viewModel.appManagerRepo,
                        loadApps = { viewModel.loadInstalledApps() },
                        onExportApks = { batch ->
                            scope.launch {
                                val dest = viewModel.getPaneState(activePane).currentRootRef
                                if (dest is NodeRef.LocalFile || dest is NodeRef.SafDoc) {
                                    var exported = 0
                                    withContext(Dispatchers.IO) {
                                        batch.forEach { app ->
                                            if (viewModel.appManagerRepo.exportApkToFolder(app, dest)) {
                                                exported++
                                            }
                                        }
                                    }
                                    viewModel.refreshPane(activePane)
                                    val msg = if (batch.size == 1) {
                                        if (exported == 1) "Exported ${batch.first().label} APK" else "Export failed"
                                    } else {
                                        "Exported $exported of ${batch.size} APK(s)"
                                    }
                                    snackbarHostState.showSnackbar(msg)
                                } else {
                                    snackbarHostState.showSnackbar("Open a folder in the active pane to copy APK")
                                }
                            }
                        },
                        onSendAppsLocalSend = { batch ->
                            batch.forEach { viewModel.queueLocalSendApp(it) }
                            viewModel.openLocalSend(LocalSendTab.SEND)
                        },
                        onShowMessage = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        },
                        onClose = { viewModel.closeTool() }
                    )
                    is ToolOverlay.WifiShare -> WifiShareScreen(
                        wifiState = wifiState,
                        defaultRoot = viewModel.engine.getPrimarySharedStorageDir(),
                        externalRoot = viewModel.engine.appFilesDir,
                        initialTarget = tool.initialTargetPath?.let { File(it) },
                        initialSecurity = wifiSecurityConfig,
                        onStartServer = { dir, port, security -> viewModel.startWifiServer(dir, port, security) },
                        onStopServer = { viewModel.wifiServer.stop() },
                        onCopiedUrl = { scope.launch { snackbarHostState.showSnackbar("Server URL copied") } },
                        onCopiedPin = { scope.launch { snackbarHostState.showSnackbar("Access PIN copied") } },
                        onRotatePin = { viewModel.rotateWifiPasscode() },
                        onToggleReadOnly = { enabled -> viewModel.setWifiReadOnly(enabled) },
                        onToggleRequireApproval = { enabled -> viewModel.setWifiRequireApproval(enabled) },
                        onApproveClient = { ip -> viewModel.approveWifiClient(ip) },
                        onBlockClient = { ip -> viewModel.blockWifiClient(ip) },
                        onUnblockClient = { ip -> viewModel.unblockWifiClient(ip) },
                        onRevokeAllSessions = { viewModel.revokeWifiSessions() },
                        onExtendAutoStop = { viewModel.extendWifiAutoStop(15) },
                        onClose = { viewModel.closeTool() }
                    )
                    ToolOverlay.FtpServer -> {
                        val activeLocalDir = (viewModel.getPaneState(activePane).currentRootRef as? NodeRef.LocalFile)
                            ?.let { File(it.path) }
                            ?.takeIf { it.isDirectory && it.canRead() }
                        val removableDirRoots = detectedRemovableVolumes.mapNotNull { vol ->
                            vol.directoryPath?.let(::File)
                                ?.takeIf { it.isDirectory && it.canRead() }
                                ?.let { vol.label to it }
                        }
                        FtpServerScreen(
                            ftpState = ftpState,
                            sharedStorageRoot = viewModel.engine.getPrimarySharedStorageDir(),
                            appStorageRoot = viewModel.engine.appFilesDir,
                            currentFolderRoot = activeLocalDir,
                            removableRoots = removableDirRoots,
                            hasAllFilesAccess = accessStatus.allFilesAccess,
                            onRequestAllFilesAccess = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    openAllFilesAccessSettings()
                                } else {
                                    requestAllAccessFlow()
                                }
                            },
                            onRefreshNetwork = { viewModel.ftpServer.refreshNetworkAddresses() },
                            onStartFtp = { dir, port, anon, user, pass, ro ->
                                viewModel.ftpServer.start(dir, port, anon, user, pass, ro)
                            },
                            onStopFtp = { viewModel.ftpServer.stop() },
                            onCopiedUrl = { scope.launch { snackbarHostState.showSnackbar("FTP URL copied") } },
                            onClose = { viewModel.closeTool() }
                        )
                    }
                    is ToolOverlay.RemoteBrowser -> {
                        val srv = savedServers.firstOrNull { it.id == tool.serverId }
                        if (srv == null) {
                            viewModel.closeTool()
                        } else {
                            val activeRoot = viewModel.getPaneState(activePane).currentRootRef
                            val localDestDir = (activeRoot as? NodeRef.LocalFile)?.let { File(it.path) }
                                ?.takeIf { it.isDirectory && it.canWrite() }
                                ?: viewModel.engine.getPrimarySharedStorageDir()
                            val uploadCandidates = viewModel.getPaneState(activePane).items
                                .mapNotNull { it.nodeRef as? NodeRef.LocalFile }
                                .map { File(it.path) }
                                .filter { it.isFile && it.canRead() }
                            RemoteServerBrowserScreen(
                                server = srv,
                                localDestinationDir = localDestDir,
                                uploadCandidates = uploadCandidates,
                                onEditServer = {
                                    viewModel.openTool(ToolOverlay.AddEditServer(srv.protocol, srv.id))
                                },
                                onOpenDownloadedFile = { downloaded ->
                                    viewModel.openLocalFileDirectly(downloaded)
                                },
                                onDownloadedToLocal = { saved ->
                                    viewModel.refreshPane(activePane)
                                    scope.launch { snackbarHostState.showSnackbar("Downloaded ${saved.name}") }
                                },
                                onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                                onClose = { viewModel.closeTool() }
                            )
                        }
                    }
                    is ToolOverlay.AddEditServer -> {
                        val existing = tool.existingServerId?.let { id -> savedServers.firstOrNull { it.id == id } }
                        AddEditServerDialog(
                            protocol = tool.protocol,
                            existing = existing,
                            onSave = { srv ->
                                viewModel.saveNetworkServer(srv)
                                viewModel.closeTool()
                            },
                            onDelete = existing?.let { ex ->
                                {
                                    viewModel.deleteNetworkServer(ex.id)
                                    viewModel.closeTool()
                                }
                            },
                            onDismiss = { viewModel.closeTool() }
                        )
                    }
                    ToolOverlay.LanScanner -> LanScannerScreen(
                        context = context,
                        onAddDiscovered = { srv ->
                            viewModel.saveNetworkServer(srv)
                            viewModel.openTool(ToolOverlay.RemoteBrowser(srv.id))
                        },
                        onClose = { viewModel.closeTool() }
                    )
                    ToolOverlay.History -> HistoryScreen(
                        entries = browsingHistory,
                        onOpenEntry = { entry -> viewModel.openHistoryEntry(activePane, entry) },
                        onClearHistory = { viewModel.clearHistory() },
                        onClose = { viewModel.closeTool() }
                    )
                    is ToolOverlay.LocalSend -> LocalSendScreen(
                        initialTab = tool.initialTab,
                        viewModel = viewModel,
                        onOpenReceiveFolderInPane = { ref, label ->
                            viewModel.closeTool()
                            viewModel.navigateInto(activePane, label, ref)
                        },
                        onShowMessage = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        },
                        onClose = { viewModel.closeTool() }
                    )
                    ToolOverlay.Vault -> VaultScreen(
                        vaultDir = viewModel.engine.vaultDir,
                        existingPinHash = prefs.vaultPinHash,
                        onSavePinHash = { hash -> scope.launch { viewModel.prefsRepo.setVaultPinHash(hash) } },
                        onOpenVaultFile = { file ->
                            val ref = NodeRef.LocalFile(file.absolutePath)
                            if (com.example.util.Formatters.isPdfName(file.name)) {
                                viewModel.openTool(ToolOverlay.PdfViewer(file.name, ref))
                            } else if (com.example.util.Formatters.isOfficeDocumentName(file.name)) {
                                viewModel.openTool(ToolOverlay.OfficeViewer(file.name, ref, com.example.util.Formatters.guessMimeType(file.name)))
                            } else if (com.example.util.Formatters.isTextName(file.name)) {
                                viewModel.openTool(ToolOverlay.TextEditor(file.name, ref, false))
                            } else if (com.example.util.Formatters.isImageName(file.name)) {
                                viewModel.openTool(ToolOverlay.ImageViewer(file.name, ref, listOf(ref)))
                            } else {
                                viewModel.openTool(ToolOverlay.HexViewer(file.name, ref))
                            }
                        },
                        onRestoreToActivePane = { file ->
                            val dest = viewModel.getPaneState(activePane).currentRootRef
                            if (dest is NodeRef.LocalFile || dest is NodeRef.SafDoc) {
                                scope.launch {
                                    val ok = withContext(Dispatchers.IO) {
                                        val copied = viewModel.ops.copyNodeTo(NodeRef.LocalFile(file.absolutePath), dest, file.name)
                                        if (copied) file.deleteRecursively()
                                        copied
                                    }
                                    if (ok) {
                                        viewModel.refreshPane(activePane)
                                        snackbarHostState.showSnackbar("Restored ${file.name}")
                                    }
                                }
                            } else {
                                scope.launch { snackbarHostState.showSnackbar("Open a destination folder in active pane first") }
                            }
                        },
                        onClose = { viewModel.closeTool() }
                    )
                    ToolOverlay.Trash -> TrashScreen(
                        loadEntries = { viewModel.loadTrash() },
                        onRestore = { entry ->
                            val ok = viewModel.ops.restoreFromTrash(entry)
                            viewModel.refreshPane(PaneSide.LEFT)
                            viewModel.refreshPane(PaneSide.RIGHT)
                            ok
                        },
                        onDeletePermanent = { entry -> viewModel.ops.deleteTrashEntryPermanently(entry) },
                        onEmptyTrash = { viewModel.ops.emptyTrash() },
                        onClose = { viewModel.closeTool() }
                    )
                    is ToolOverlay.Search -> {
                        val recentQueries by viewModel.recentSearchQueries.collectAsStateWithLifecycle()
                        UltraSearchScreen(
                            rootRef = tool.searchRoot,
                            rootTitle = tool.rootTitle,
                            initialQuery = tool.initialQuery,
                            prefs = prefs,
                            ultraEngine = viewModel.ultraSearchEngine,
                            recentQueries = recentQueries,
                            onRecordQuery = { viewModel.recordSearchQuery(it) },
                            onClearRecentQueries = { viewModel.clearRecentSearchQueries() },
                            onHitClick = { hit -> viewModel.openSearchHit(tool.side, hit) },
                            onLocateHit = { hit -> viewModel.locateSearchHitInPane(tool.side, hit) },
                            onShareHit = { hit ->
                                val mime = hit.mimeType.ifBlank { com.example.util.Formatters.guessMimeType(hit.name) }
                                viewModel.shareNode(hit.nodeRef, mime)
                            },
                            onSendHitLocalSend = { hit -> viewModel.sendSearchHitViaLocalSend(hit) },
                            onPropertiesHit = { hit -> viewModel.openTool(ToolOverlay.PropertiesDialog(hit.nodeRef)) },
                            onDeleteHit = { hit -> viewModel.deleteSearchHit(hit) },
                            onDeleteHits = { hits -> viewModel.deleteSearchHits(hits) },
                            onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                            onClose = { viewModel.closeTool() }
                        )
                    }
                    ToolOverlay.Settings -> SettingsScreen(
                        prefs = prefs,
                        onShowHiddenChange = { viewModel.setShowHidden(it) },
                        onRootAccessChange = { viewModel.setRootAccessMode(it) },
                        onShowMediaDetailsChange = { viewModel.setShowMediaDetails(it) },
                        onGridModeChange = { viewModel.setGridMode(it) },
                        onOpenApkAsZipChange = { viewModel.setOpenApkAsZip(it) },
                        onSortByChange = { viewModel.setGlobalSortBy(it) },
                        onSortMediaByChange = { viewModel.setSortMediaBy(it) },
                        onSortReversedChange = { viewModel.setSortReversed(it) },
                        onSortAudioByMetadataChange = { viewModel.setSortAudioByMetadata(it) },
                        onSortFoldersByChange = { viewModel.setSortFoldersBy(it) },
                        onTextEncodingChange = { viewModel.setTextEncoding(it) },
                        onVibrateChange = { viewModel.setVibrateOnOps(it) },
                        onItemHeightChange = { viewModel.setItemHeightPercent(it) },
                        onFontScaleChange = { viewModel.setFontScalePercent(it) },
                        onFullscreenChange = { viewModel.setFullscreenMode(it) },
                        onProgramPasswordChange = { viewModel.setProgramPassword(it) },
                        onUseFingerprintChange = { viewModel.setUseFingerprintLock(it) },
                        onDarkThemeChange = { viewModel.setDarkThemeOption(it) },
                        onRememberLastPathChange = { viewModel.setRememberLastPath(it) },
                        onAskToExitChange = { viewModel.setAskToExit(it) },
                        onRecycleBinModeChange = { viewModel.setRecycleBinMode(it) },
                        onLanguageChange = { viewModel.setAppLanguage(it) },
                        onClipboardToolbarChange = { viewModel.setClipboardToolbar(it) },
                        onShowFolderDetailsChange = { viewModel.setShowFolderDetails(it) },
                        onTogglePortraitToolbarButton = { viewModel.togglePortraitToolbarButton(it) },
                        onThemeChange = { viewModel.setThemeMode(it) },
                        onShowTreeLinesChange = { viewModel.setShowTreeLines(it) },
                        onPaneLayoutModeChange = { viewModel.setPaneLayoutMode(it) },
                        onResolutionScaleChange = { viewModel.setResolutionScale(it) },
                        onOpenPermissions = { viewModel.openTool(ToolOverlay.PermissionsAccess) },
                        onUnlinkSafFolder = { viewModel.unlinkSafFolder(it) },
                        onRemoveBookmark = { id -> scope.launch { viewModel.prefsRepo.removeBookmark(id) } },
                        onClose = { viewModel.closeTool() }
                    )
                    ToolOverlay.ThemePicker -> ThemePickerDialog(
                        currentTheme = prefs.themeMode,
                        onSelectTheme = { viewModel.setThemeMode(it) },
                        onDismiss = { viewModel.closeTool() }
                    )
                    ToolOverlay.ResolutionPicker -> ResolutionPickerDialog(
                        currentScale = prefs.resolutionScale,
                        onSelectScale = { viewModel.setResolutionScale(it) },
                        onDismiss = { viewModel.closeTool() }
                    )
                    ToolOverlay.PermissionsAccess -> Unit
                    is ToolOverlay.CloudStorageManager -> {
                        val activeProvider = selectedCloudConnectProvider ?: tool.initialProvider
                        when {
                            showConnectedCloudDialog -> {
                                ConnectedCloudServersDialog(
                                    accounts = cloudAccounts,
                                    onBrowseAccount = { accountId ->
                                        showConnectedCloudDialog = false
                                        viewModel.browseCloudAccountInTree(accountId)
                                    },
                                    onRefreshAccount = { accountId -> viewModel.refreshCloudAccount(accountId) },
                                    onDisconnectAccount = { accountId -> viewModel.disconnectCloudAccount(accountId) },
                                    onAddAnother = { showConnectedCloudDialog = false },
                                    onDismiss = {
                                        showConnectedCloudDialog = false
                                        viewModel.closeTool()
                                    }
                                )
                            }
                            showGoogleAccountFallback -> {
                                val knownEmails = cloudAccounts
                                    .filter { it.provider == CloudProvider.GOOGLE_DRIVE && it.accountEmail.isNotBlank() }
                                    .map { it.accountEmail }
                                ChooseGoogleAccountDialog(
                                    knownEmails = knownEmails,
                                    onConfirmAccount = { chosenEmail ->
                                        showGoogleAccountFallback = false
                                        viewModel.closeTool()
                                        launchCloudOAuthFlow(CloudProvider.GOOGLE_DRIVE, useEu = false, loginHint = chosenEmail)
                                    },
                                    onUseDriveAppLink = {
                                        showGoogleAccountFallback = false
                                        pendingCloudSafProvider = CloudProvider.GOOGLE_DRIVE
                                        runCatching {
                                            openCloudSafTreeLauncher.launch(null)
                                        }.onFailure {
                                            pendingCloudSafProvider = null
                                            scope.launch { snackbarHostState.showSnackbar("Unable to open Android folder picker") }
                                        }
                                    },
                                    onDismiss = { showGoogleAccountFallback = false }
                                )
                            }
                            activeProvider != null -> {
                                CloudProviderConnectDialog(
                                    provider = activeProvider,
                                    customOAuth = customCloudOAuth[activeProvider],
                                    isConnecting = cloudConnecting,
                                    statusError = cloudError,
                                    onSaveOAuthCredentials = { clientId, clientSecret ->
                                        viewModel.saveCloudOAuthCredentials(activeProvider, clientId, clientSecret)
                                    },
                                    onClearOAuthCredentials = {
                                        viewModel.clearCloudOAuthCredentials(activeProvider)
                                    },
                                    onStartOAuth = { useEu ->
                                        launchCloudOAuthFlow(activeProvider, useEu = useEu)
                                    },
                                    onLinkViaSafProvider = {
                                        pendingCloudSafProvider = activeProvider
                                        runCatching {
                                            openCloudSafTreeLauncher.launch(null)
                                        }.onFailure {
                                            pendingCloudSafProvider = null
                                            scope.launch { snackbarHostState.showSnackbar("Unable to open Android folder picker") }
                                        }
                                    },
                                    onConnectWebDav = { label, url, user, pass, allowLan ->
                                        viewModel.connectWebDavCloud(activeProvider, label, url, user, pass, allowLan)
                                    },
                                    onBackToList = {
                                        selectedCloudConnectProvider = null
                                        viewModel.clearCloudError()
                                        if (tool.initialProvider != null) {
                                            viewModel.openTool(ToolOverlay.CloudStorageManager(initialProvider = null))
                                        }
                                    },
                                    onDismiss = {
                                        selectedCloudConnectProvider = null
                                        showGoogleAccountFallback = false
                                        showConnectedCloudDialog = false
                                        viewModel.closeTool()
                                    }
                                )
                            }
                            else -> {
                                AddCloudServerDialog(
                                    connectedAccounts = cloudAccounts,
                                    onSelectProvider = { provider ->
                                        viewModel.clearCloudError()
                                        if (provider == CloudProvider.GOOGLE_DRIVE) {
                                            val launchedNativePicker = runCatching {
                                                val pickerIntent = AccountManager.newChooseAccountIntent(
                                                    null,
                                                    null,
                                                    arrayOf("com.google"),
                                                    null,
                                                    null,
                                                    null,
                                                    null
                                                )
                                                googleAccountPickerLauncher.launch(pickerIntent)
                                                true
                                            }.getOrDefault(false)
                                            if (!launchedNativePicker) {
                                                showGoogleAccountFallback = true
                                            }
                                        } else {
                                            selectedCloudConnectProvider = provider
                                        }
                                    },
                                    onManageConnected = { showConnectedCloudDialog = true },
                                    onDismiss = {
                                        selectedCloudConnectProvider = null
                                        showGoogleAccountFallback = false
                                        showConnectedCloudDialog = false
                                        viewModel.closeTool()
                                    }
                                )
                            }
                        }
                    }
                    null -> Unit
                }

                if (showStartupPermissionsDialog || activeTool == ToolOverlay.PermissionsAccess) {
                    PermissionsAccessDialog(
                        status = accessStatus,
                        onGrantAllClick = { requestAllAccessFlow() },
                        onRequestAllFilesClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                openAllFilesAccessSettings()
                            } else {
                                val missing = PermissionHelper.getMissingRuntimePermissions(context)
                                if (missing.isNotEmpty()) {
                                    runtimePermissionsLauncher.launch(missing)
                                } else {
                                    awaitingAllFilesReturn = true
                                    PermissionHelper.launchAppSettings(context)
                                }
                            }
                        },
                        onRequestRuntimeClick = {
                            val missing = PermissionHelper.getMissingRuntimePermissions(context)
                            if (missing.isNotEmpty()) {
                                runtimePermissionsLauncher.launch(missing)
                            } else {
                                awaitingAllFilesReturn = true
                                PermissionHelper.launchAppSettings(context)
                            }
                        },
                        onLinkSafFolderClick = { openDocTreeLauncher.launch(null) },
                        onOpenAppSettingsClick = {
                            awaitingAllFilesReturn = true
                            PermissionHelper.launchAppSettings(context)
                        },
                        onDismiss = {
                            showStartupPermissionsDialog = false
                            if (activeTool == ToolOverlay.PermissionsAccess) {
                                viewModel.closeTool()
                            }
                        }
                    )
                }

                // Prompts & Progress
                when (val p = activePrompt) {
                    is ActivePrompt.NewFolder -> TextInputDialog(
                        title = "New Folder",
                        label = "Folder name",
                        initialValue = "",
                        confirmText = "Create",
                        onConfirm = { name ->
                            activePrompt = null
                            viewModel.createFolder(p.side, name, p.targetParentRef)
                        },
                        onDismiss = { activePrompt = null }
                    )
                    is ActivePrompt.NewFile -> NewDocumentDialog(
                        onConfirm = { name ->
                            activePrompt = null
                            viewModel.createNewFile(p.side, name, p.targetParentRef)
                        },
                        onDismiss = { activePrompt = null }
                    )
                    is ActivePrompt.RenameSingle -> TextInputDialog(
                        title = "Rename",
                        label = "New name",
                        initialValue = p.item.name,
                        confirmText = "Rename",
                        onConfirm = { name -> activePrompt = null; viewModel.renameNode(p.side, p.item, name) },
                        onDismiss = { activePrompt = null }
                    )
                    is ActivePrompt.CompressZip -> ArchiveCreateDialog(
                        defaultBaseName = if (p.items.size == 1) p.items.first().name else "archive",
                        itemCount = p.items.size,
                        onConfirm = { name, format ->
                            activePrompt = null
                            viewModel.compressItems(p.side, p.items, name, format, deleteSourceAfter = p.deleteSourceAfter)
                        },
                        onDismiss = { activePrompt = null }
                    )
                    is ActivePrompt.DeleteItems -> DeleteConfirmDialog(
                        count = p.items.size,
                        recycleBinMode = prefs.recycleBinMode,
                        onConfirm = { useRecycleBin ->
                            activePrompt = null
                            viewModel.deleteItems(p.side, p.items, useRecycleBinOverride = useRecycleBin)
                        },
                        onDismiss = { activePrompt = null }
                    )
                    is ActivePrompt.CopyMoveOpposite -> CopyMoveConfirmDialog(
                        items = p.items,
                        destinationPath = p.destinationPath,
                        initialMoveMode = p.initialMoveMode,
                        onConfirm = { isMove, customSingleName ->
                            activePrompt = null
                            viewModel.copyOrMoveToOpposite(
                                fromSide = p.fromSide,
                                isMove = isMove,
                                targetsOverride = p.items,
                                customSingleName = customSingleName
                            )
                        },
                        onDismiss = { activePrompt = null }
                    )
                    ActivePrompt.KeyShortcuts -> KeyShortcutsDialog(
                        onDismiss = { activePrompt = null }
                    )
                    ActivePrompt.BookmarksPicker -> BookmarksPickerDialog(
                        bookmarks = prefs.bookmarks,
                        onSelectBookmark = { bm ->
                            val targetRef = if (bm.isSaf) {
                                NodeRef.SafDoc(bm.treeUri, bm.documentId, bm.name, true)
                            } else {
                                NodeRef.LocalFile(bm.pathOrUri)
                            }
                            viewModel.navigateInto(activePane, bm.name, targetRef)
                        },
                        onRemoveBookmark = { id -> scope.launch { viewModel.prefsRepo.removeBookmark(id) } },
                        onDismiss = { activePrompt = null }
                    )
                    null -> Unit
                }

                progress?.let { OperationProgressDialog(it) }

                showOptionsForPane?.let { targetSide ->
                    val currentVis = if (targetSide == PaneSide.LEFT) {
                        prefs.leftRootVisibility
                    } else {
                        prefs.rightRootVisibility
                    }
                    ShowOptionsDialog(
                        side = targetSide,
                        showHiddenFiles = prefs.showHiddenFiles,
                        visibility = currentVis,
                        onToggleShowHidden = { viewModel.setShowHidden(it) },
                        onUpdateVisibility = { transform ->
                            viewModel.updatePaneRootVisibility(targetSide, transform)
                        },
                        onDismiss = { viewModel.dismissShowOptions() }
                    )
                }

                if (showConfigureButtons) {
                    ConfigureButtonsDialog(
                        buttonOrder = prefs.railButtonOrder,
                        hiddenButtons = prefs.hiddenRailButtons,
                        longPressActions = prefs.railLongPressActions,
                        onToggleButton = { id, visible -> viewModel.toggleRailButton(id, visible) },
                        onMoveUp = { id -> viewModel.moveRailButtonUp(id) },
                        onMoveDown = { id -> viewModel.moveRailButtonDown(id) },
                        onSetLongPressAction = { id, act -> viewModel.setRailButtonLongPress(id, act) },
                        onResetDefaults = { viewModel.resetRailButtons() },
                        onDismiss = { viewModel.dismissConfigureButtons() }
                    )
                }

                incomingLocalSend?.let { req ->
                    IncomingTransferDialog(
                        request = req,
                        onAccept = { viewModel.localSendEngine.respondToIncoming(true) },
                        onDecline = { viewModel.localSendEngine.respondToIncoming(false) },
                        onCopyText = { text ->
                            clipboardManager.setText(AnnotatedString(text))
                            scope.launch { snackbarHostState.showSnackbar("Message copied to clipboard") }
                        }
                    )
                }

                activeLocalSendTransfer?.let { transfer ->
                    LaunchedEffect(transfer.status) {
                        if (!transfer.isSending && transfer.status == TransferStatus.COMPLETED) {
                            viewModel.refreshPane(PaneSide.LEFT)
                            viewModel.refreshPane(PaneSide.RIGHT)
                        }
                    }
                    TransferProgressDialog(
                        state = transfer,
                        onCancel = { viewModel.localSendEngine.cancelActiveTransfer() },
                        onOpenSavedFolder = { path ->
                            viewModel.localSendEngine.dismissTransferOverlay()
                            viewModel.closeTool()
                            val safUri = transfer.savedSafTreeUri
                            if (!safUri.isNullOrBlank()) {
                                val rootDocId = viewModel.engine.safHelper.getRootDocumentId(Uri.parse(safUri))
                                val title = path.ifBlank { "LocalSend" }
                                viewModel.navigateInto(
                                    activePane,
                                    title,
                                    NodeRef.SafDoc(safUri, rootDocId, title, true)
                                )
                            } else if (File(path).isDirectory) {
                                viewModel.navigateInto(
                                    activePane,
                                    File(path).name.ifBlank { "LocalSend" },
                                    NodeRef.LocalFile(path)
                                )
                            }
                        },
                        onDismiss = { viewModel.localSendEngine.dismissTransferOverlay() }
                    )
                }

                pendingApkInstall?.let { pending ->
                    AlertDialog(
                        onDismissRequest = { viewModel.dismissPendingApkInstall() },
                        icon = {
                            Icon(
                                imageVector = Icons.Default.Android,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        title = {
                            Text(text = stringResource(R.string.apk_install_permission_title))
                        },
                        text = {
                            Text(
                                text = stringResource(
                                    R.string.apk_install_permission_message,
                                    pending.fileName
                                )
                            )
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    awaitingUnknownSourcesReturn = true
                                    val launched = PermissionHelper.launchUnknownAppSourcesSettings(context)
                                    if (!launched) {
                                        awaitingUnknownSourcesReturn = false
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Unable to open Install Unknown Apps settings")
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("apk_install_allow_settings")
                            ) {
                                Text(text = stringResource(R.string.apk_install_allow_settings))
                            }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = { viewModel.dismissPendingApkInstall() },
                                modifier = Modifier.testTag("apk_install_cancel")
                            ) {
                                Text(text = stringResource(R.string.action_cancel))
                            }
                        }
                    )
                }

                val expectedPwdHash = prefs.programPasswordHash
                if (expectedPwdHash != null && !isAppUnlocked) {
                    BackHandler(enabled = true) {}
                    ProgramLockOverlay(
                        expectedHash = expectedPwdHash,
                        allowFingerprint = prefs.useFingerprintLock,
                        onUnlocked = { isAppUnlocked = true }
                    )
                }
                    }
                }
            }
        }
    }
}

@Composable
private fun PaneContainer(
    state: PaneState,
    isActive: Boolean,
    showTreeLines: Boolean,
    showPaneBorder: Boolean,
    gridMode: GridModeOption,
    itemHeightPercent: Int,
    filterTriggerToken: Int,
    viewModel: XPlorerViewModel,
    onRequestCopyOrMove: (side: PaneSide, isMove: Boolean, explicitTargets: List<TreeNodeItem>?) -> Unit,
    onPrompt: (ActivePrompt) -> Unit
) {
    val activityContext = LocalContext.current
    ExplorerPane(
        state = state,
        isActive = isActive,
        showTreeLines = showTreeLines,
        showPaneBorder = showPaneBorder,
        gridMode = gridMode,
        itemHeightPercent = itemHeightPercent,
        filterTriggerToken = filterTriggerToken,
        onActivate = { viewModel.setActivePane(state.side) },
        onNavigateUp = { viewModel.navigateUp(state.side) },
        onBreadcrumbClick = { idx -> viewModel.navigateToBreadcrumb(state.side, idx) },
        onFilterChange = { q -> viewModel.setFilterQuery(state.side, q) },
        onSortChange = { by, asc -> viewModel.setPaneSort(state.side, by, asc) },
        onRefresh = { viewModel.refreshPane(state.side, forceCloudRefresh = true) },
        onSelectAll = { viewModel.selectAll(state.side) },
        onClearSelection = { viewModel.clearSelection(state.side) },
        onOpenDeepSearch = { initialQ -> viewModel.openSearch(state.side, initialQuery = initialQ) },
        onImportFiles = { viewModel.requestImportFiles(state.side) },
        onNewFolderClick = { onPrompt(ActivePrompt.NewFolder(state.side)) },
        onItemTap = { item -> viewModel.openNode(state.side, item) },
        onItemExpand = { item -> viewModel.toggleExpand(state.side, item) },
        onItemSelect = { item -> viewModel.toggleSelect(state.side, item) },
        onOpenText = { item -> viewModel.openTextEditor(item) },
        onOpenHex = { item -> viewModel.openHexViewer(item) },
        onOpenWith = { item -> viewModel.openWithExternalApp(item.nodeRef, item.mimeType) },
        onShare = { item -> viewModel.shareNode(item.nodeRef, item.mimeType) },
        onSendLocalSend = { item ->
            val targets = viewModel.resolveContextActionTargets(state.side, item)
            viewModel.sendNodesViaLocalSend(targets)
        },
        onCopyOther = { item ->
            val targets = viewModel.resolveContextActionTargets(state.side, item)
            onRequestCopyOrMove(state.side, false, targets)
        },
        onCopyToClipboard = { item ->
            val targets = viewModel.resolveContextActionTargets(state.side, item)
            viewModel.copyToClipboard(state.side, targets)
        },
        onMoveOther = { item ->
            val targets = viewModel.resolveContextActionTargets(state.side, item)
            onRequestCopyOrMove(state.side, true, targets)
        },
        onRename = { item ->
            val targets = viewModel.resolveContextActionTargets(state.side, item)
            if (targets.size > 1) {
                viewModel.openBatchRename(state.side)
            } else {
                onPrompt(ActivePrompt.RenameSingle(state.side, targets.first()))
            }
        },
        onExtractHere = { item -> viewModel.extractArchive(state.side, item) },
        onExtractToOpposite = { item ->
            val dest = viewModel.resolveOppositeCopyDestination(state.side)
            viewModel.extractArchive(state.side, item, destDirOverride = dest?.first)
        },
        onExtractCurrentArchive = {
            val zip = state.currentRootRef as? NodeRef.ZipArchive
            if (zip != null) {
                viewModel.extractArchiveRef(
                    side = state.side,
                    archiveRef = zip.archiveRef,
                    archiveName = viewModel.engine.resolveDisplayName(zip.archiveRef)
                )
            }
        },
        onInstallApk = { item ->
            viewModel.installApk(item.nodeRef, item.name)
        },
        onBrowseApkAsZip = { item ->
            viewModel.navigateInto(state.side, item.name, NodeRef.ZipArchive(item.nodeRef, "", true))
        },
        onCompress = { item ->
            val targets = viewModel.resolveContextActionTargets(state.side, item)
            onPrompt(ActivePrompt.CompressZip(state.side, targets))
        },
        onNewFolderAt = { item ->
            val parent = if (item.isDirectory && item.canWriteInside) item.nodeRef else null
            onPrompt(ActivePrompt.NewFolder(state.side, parent))
        },
        onNewTextFileAt = { item ->
            val parent = if (item.isDirectory && item.canWriteInside) item.nodeRef else null
            onPrompt(ActivePrompt.NewFile(state.side, parent))
        },
        onDiskMapAt = { item ->
            viewModel.openDiskMap(state.side, item.nodeRef, item.name)
        },
        onShowOnOpposite = { item ->
            viewModel.showOnOppositePane(state.side, item)
        },
        onPlayNode = { item ->
            viewModel.playNode(state.side, item)
        },
        onFindAt = { item ->
            if (item.isDirectory) {
                viewModel.openSearch(state.side, item.nodeRef, item.name)
            } else {
                viewModel.openSearch(state.side)
            }
        },
        onDuplicate = { item ->
            viewModel.duplicateNode(state.side, item)
        },
        onMoveToVault = { item ->
            val targets = viewModel.resolveContextActionTargets(state.side, item)
            viewModel.moveToVault(state.side, targets)
        },
        onBookmark = { item -> viewModel.addBookmark(item) },
        onAddHomeShortcut = { item -> viewModel.addHomeShortcut(item) },
        onSlideshow = { item -> viewModel.startSlideshow(state.side, item) },
        onHideToggle = { item -> viewModel.toggleHideNode(state.side, item) },
        onShareOverWifi = { item -> viewModel.shareNodeOverWifi(item) },
        onPrint = { item -> viewModel.printDocumentNode(activityContext, item) },
        onToggleRowAction = { item ->
            if (item.nodeRef is NodeRef.VirtualTool && item.nodeRef.tool == com.example.model.VirtualToolType.WIFI_SERVER_ROW) {
                viewModel.toggleWifiServerQuick()
            }
        },
        onProperties = { item -> viewModel.openProperties(item) },
        onDelete = { item ->
            val targets = viewModel.resolveContextActionTargets(state.side, item)
            onPrompt(ActivePrompt.DeleteItems(state.side, targets))
        }
    )
}

@Composable
private fun NewDocumentDialog(
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val formats = remember {
        listOf(
            Triple("Text", "txt", "notes"),
            Triple("Word", "docx", "document"),
            Triple("Excel", "xlsx", "spreadsheet"),
            Triple("PowerPoint", "pptx", "presentation"),
            Triple("PDF", "pdf", "document")
        )
    }
    var selectedExt by remember { mutableStateOf("txt") }
    var fileName by remember { mutableStateOf("notes.txt") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New File / Document") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Choose a format to create & open in the built-in editor:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    formats.forEach { (label, ext, defaultStem) ->
                        FilterChip(
                            selected = selectedExt == ext,
                            onClick = {
                                selectedExt = ext
                                val currentStem = fileName.trim()
                                    .substringBeforeLast('.', missingDelimiterValue = fileName.trim())
                                    .ifBlank { defaultStem }
                                val stemToUse = if (formats.any { it.third == currentStem }) defaultStem else currentStem
                                fileName = "$stemToUse.$ext"
                            },
                            label = { Text("$label .$ext") },
                            modifier = Modifier.testTag("new_doc_chip_$ext")
                        )
                    }
                }
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { next ->
                        fileName = next
                        val ext = next.substringAfterLast('.', "").lowercase()
                        if (formats.any { it.second == ext }) {
                            selectedExt = ext
                        }
                    },
                    label = { Text("File name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_doc_filename_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = fileName.trim()
                    if (trimmed.isNotEmpty()) {
                        val finalName = if (trimmed.contains('.')) trimmed else "$trimmed.$selectedExt"
                        onConfirm(finalName)
                    }
                },
                enabled = fileName.trim().isNotEmpty(),
                modifier = Modifier.testTag("new_doc_confirm_btn")
            ) {
                Text("Create & Edit")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

