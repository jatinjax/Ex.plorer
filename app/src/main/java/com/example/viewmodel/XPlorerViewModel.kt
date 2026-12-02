package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import com.example.R
import com.example.data.AppManagerRepository
import com.example.data.CloudAccountsRepository
import com.example.data.CloudOAuthHelper
import com.example.data.CloudOAuthLoopbackServer
import com.example.data.CloudStorageClient
import com.example.data.CustomOAuthCredentials
import com.example.data.DiskMapAnalyzer
import com.example.data.FileOperationsHelper
import com.example.data.FileSystemEngine
import com.example.data.FtpFileServer
import com.example.data.FtpServerState
import com.example.data.LargeStorageCache
import com.example.data.LocalSendEngine
import com.example.data.LocalSendRepository
import com.example.data.NetworkServersRepository
import com.example.data.OfficeDocumentWriter
import com.example.data.OfficePdfExporter
import com.example.data.PreferencesRepository
import com.example.data.SafHelper
import com.example.data.WifiFileServer
import com.example.data.WifiSecurityConfig
import com.example.data.WifiServerState
import com.example.model.AppPreferences
import com.example.model.BookmarkEntry
import com.example.model.CloudAccount
import com.example.model.CloudAuthType
import com.example.model.CloudProvider
import com.example.model.DiskMapNode
import com.example.model.FileOperationProgress
import com.example.model.FilePropertiesInfo
import com.example.model.HistoryEntry
import com.example.model.HistoryRefType
import com.example.model.InstalledAppInfo
import com.example.model.LinkedSafFolder
import com.example.model.LocalSendTab
import com.example.model.NetworkProtocol
import com.example.model.NodeRef
import com.example.model.PaneLayoutMode
import com.example.model.PaneRootVisibility
import com.example.model.PaneSide
import com.example.model.PaneState
import com.example.model.QueuedSendItem
import com.example.model.RemovableStorageVolume
import com.example.model.SavedNetworkServer
import com.example.model.SearchHit
import com.example.model.SendSourceType
import com.example.model.SortBy
import com.example.model.ThemeMode
import com.example.model.ToolOverlay
import com.example.model.TrashEntry
import com.example.model.TreeNodeItem
import com.example.model.UltraIndexStats
import com.example.model.UltraSearchQuery
import com.example.model.UltraSearchScope
import com.example.model.VirtualToolType
import com.example.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

data class AudioPlayerState(
    val title: String,
    val isPlaying: Boolean,
    val positionMs: Int,
    val durationMs: Int
)

data class PendingApkInstall(
    val nodeRef: NodeRef,
    val fileName: String
)

class XPlorerViewModel(application: Application) : AndroidViewModel(application) {
    private val context: android.content.Context
        get() = getApplication<Application>().applicationContext
    val prefsRepo = PreferencesRepository(application.applicationContext)
    val networkServersRepo = NetworkServersRepository(application.applicationContext)
    val cloudAccountsRepo = CloudAccountsRepository(application.applicationContext)
    val cloudStorageClient = CloudStorageClient(
        context = application.applicationContext,
        repo = cloudAccountsRepo,
        safHelper = SafHelper(application.applicationContext)
    )
    @Volatile
    private var oauthLoopbackServer: CloudOAuthLoopbackServer? = null
    val wifiServer = WifiFileServer(viewModelScope, application.applicationContext)
    val ftpServer = FtpFileServer(
        scope = viewModelScope,
        context = application.applicationContext,
        onFileSystemChanged = { changedDir -> onFtpFileSystemChanged(changedDir) }
    )
    val engine = FileSystemEngine(
        context = application.applicationContext,
        savedServersProvider = { networkServersRepo.servers.value },
        wifiServerStateProvider = { wifiServer.state.value },
        cloudAccountsProvider = { cloudAccountsRepo.accounts.value },
        cloudClient = cloudStorageClient
    )
    val ops = FileOperationsHelper(application.applicationContext, engine, cloudStorageClient)
    val diskMapAnalyzer = DiskMapAnalyzer(engine)
    val appManagerRepo = AppManagerRepository(application.applicationContext, ops)
    val localSendRepo = LocalSendRepository(application.applicationContext)
    val localSendEngine = LocalSendEngine(application.applicationContext, localSendRepo, engine.safHelper, viewModelScope)
    val ultraSearchEngine = com.example.data.UltraSearchEngine(application.applicationContext, engine)
    val storageIndexStats: StateFlow<UltraIndexStats> = ultraSearchEngine.indexStats

    private val _recentSearchQueries = MutableStateFlow<List<String>>(emptyList())
    val recentSearchQueries: StateFlow<List<String>> = _recentSearchQueries.asStateFlow()

    val prefs: StateFlow<AppPreferences> = prefsRepo.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppPreferences())

    private val _leftPane = MutableStateFlow(PaneState(side = PaneSide.LEFT))
    val leftPane: StateFlow<PaneState> = _leftPane.asStateFlow()

    private val _rightPane = MutableStateFlow(PaneState(side = PaneSide.RIGHT))
    val rightPane: StateFlow<PaneState> = _rightPane.asStateFlow()

    private val _activePane = MutableStateFlow(PaneSide.LEFT)
    val activePane: StateFlow<PaneSide> = _activePane.asStateFlow()

    private val _activeTool = MutableStateFlow<ToolOverlay?>(null)
    val activeTool: StateFlow<ToolOverlay?> = _activeTool.asStateFlow()

    private val _showOptionsForPane = MutableStateFlow<PaneSide?>(null)
    val showOptionsForPane: StateFlow<PaneSide?> = _showOptionsForPane.asStateFlow()

    private val _showConfigureButtons = MutableStateFlow(false)
    val showConfigureButtons: StateFlow<Boolean> = _showConfigureButtons.asStateFlow()

    private val _operationProgress = MutableStateFlow<FileOperationProgress?>(null)
    val operationProgress: StateFlow<FileOperationProgress?> = _operationProgress.asStateFlow()

    private val _audioState = MutableStateFlow<AudioPlayerState?>(null)
    val audioState: StateFlow<AudioPlayerState?> = _audioState.asStateFlow()

    private val _snackbar = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val snackbar: SharedFlow<String> = _snackbar.asSharedFlow()

    private val _linkFolderRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val linkFolderRequests: SharedFlow<Unit> = _linkFolderRequests.asSharedFlow()

    private val _linkVolumeRequests = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val linkVolumeRequests: SharedFlow<String> = _linkVolumeRequests.asSharedFlow()

    private val _detectedRemovableVolumes = MutableStateFlow<List<RemovableStorageVolume>>(emptyList())
    val detectedRemovableVolumes: StateFlow<List<RemovableStorageVolume>> = _detectedRemovableVolumes.asStateFlow()

    private val _importFileRequests = MutableSharedFlow<PaneSide>(extraBufferCapacity = 4)
    val importFileRequests: SharedFlow<PaneSide> = _importFileRequests.asSharedFlow()

    private val _clipboardItems = MutableStateFlow<List<Pair<NodeRef, String>>>(emptyList())
    val clipboardItems: StateFlow<List<Pair<NodeRef, String>>> = _clipboardItems.asStateFlow()

    private val _localSendQueue = MutableStateFlow<List<QueuedSendItem>>(emptyList())
    val localSendQueue: StateFlow<List<QueuedSendItem>> = _localSendQueue.asStateFlow()

    val wifiState: StateFlow<WifiServerState> = wifiServer.state
    private val _wifiSecurityConfig = MutableStateFlow(WifiSecurityConfig.secureDefault())
    val wifiSecurityConfig: StateFlow<WifiSecurityConfig> = _wifiSecurityConfig.asStateFlow()
    val ftpState: StateFlow<FtpServerState> = ftpServer.state
    val savedServers: StateFlow<List<SavedNetworkServer>> = networkServersRepo.servers
    val cloudAccounts: StateFlow<List<CloudAccount>> = cloudAccountsRepo.accounts
    val customCloudOAuth: StateFlow<Map<CloudProvider, CustomOAuthCredentials>> =
        cloudAccountsRepo.customOAuthCredentials
    val browsingHistory: StateFlow<List<HistoryEntry>> = networkServersRepo.history

    private val _cloudConnecting = MutableStateFlow(false)
    val cloudConnecting: StateFlow<Boolean> = _cloudConnecting.asStateFlow()

    private val _cloudError = MutableStateFlow<String?>(null)
    val cloudError: StateFlow<String?> = _cloudError.asStateFlow()

    private val _pendingApkInstallPermission = MutableStateFlow<PendingApkInstall?>(null)
    val pendingApkInstallPermission: StateFlow<PendingApkInstall?> = _pendingApkInstallPermission.asStateFlow()

    private var mediaPlayer: MediaPlayer? = null
    private var audioProgressJob: Job? = null
    private var leftRefreshJob: Job? = null
    private var rightRefreshJob: Job? = null
    private var autoIndexJob: Job? = null
    private var debouncedReindexJob: Job? = null
    private var ftpRefreshJob: Job? = null

    private data class PaneHistorySnapshot(
        val rootRef: NodeRef,
        val pathLabel: String,
        val breadcrumbs: List<Pair<String, NodeRef>>,
        val expandedIds: Set<String> = emptySet(),
        val focusedId: String? = null
    )

    private val leftBackStack = ArrayDeque<PaneHistorySnapshot>()
    private val leftForwardStack = ArrayDeque<PaneHistorySnapshot>()
    private val rightBackStack = ArrayDeque<PaneHistorySnapshot>()
    private val rightForwardStack = ArrayDeque<PaneHistorySnapshot>()
    private val toolBackStack = ArrayDeque<ToolOverlay>()

    @Volatile
    private var initialRestoreCompleted = false

    @Volatile
    private var userChangedActivePane = false

    init {
        viewModelScope.launch {
            val initialPrefs = prefsRepo.preferences.first()
            _leftPane.update {
                it.copy(
                    sortBy = initialPrefs.sortBy,
                    sortAscending = initialPrefs.sortAscending
                )
            }
            _rightPane.update {
                it.copy(
                    sortBy = initialPrefs.sortBy,
                    sortAscending = initialPrefs.sortAscending
                )
            }
            if (initialPrefs.rememberLastPath) {
                if (!userChangedActivePane) {
                    _activePane.value = initialPrefs.savedActivePane
                }
                restoreSavedPathIfValid(
                    side = PaneSide.LEFT,
                    path = initialPrefs.savedLeftPath,
                    savedExpandedIds = initialPrefs.savedLeftExpandedIds,
                    savedFocusedId = initialPrefs.savedLeftFocusedId
                )
                restoreSavedPathIfValid(
                    side = PaneSide.RIGHT,
                    path = initialPrefs.savedRightPath,
                    savedExpandedIds = initialPrefs.savedRightExpandedIds,
                    savedFocusedId = initialPrefs.savedRightFocusedId
                )
            }
            initialRestoreCompleted = true
            syncRemovableStorageAndRefresh(notifyOnChange = false)
            localSendEngine.startAllIfNeeded()
            // Warm-load persisted Room per-folder cache instantly, then incrementally index any new/modified folders
            withContext(Dispatchers.IO) {
                ultraSearchEngine.warmLoadPersistedIndex()
            }
            triggerAutoStorageIndex(forceRefresh = false, notifyOnComplete = false)
        }
        viewModelScope.launch {
            prefsRepo.preferences
                .map {
                    listOf(
                        it.showHiddenFiles,
                        it.linkedFolders,
                        it.bookmarks,
                        it.leftRootVisibility,
                        it.rightRootVisibility,
                        it.openApkAsZip,
                        it.showMediaDetails,
                        it.showFolderDetails,
                        it.sortMediaBy,
                        it.sortReversed,
                        it.sortAudioByMetadata,
                        it.sortFoldersBy
                    )
                }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    refreshPane(PaneSide.LEFT)
                    refreshPane(PaneSide.RIGHT)
                }
        }
        viewModelScope.launch {
            wifiServer.state
                .map { Triple(it.isRunning, it.url, if (it.security.requireAuth) it.activePasscode else "") }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    if (_leftPane.value.currentRootRef is NodeRef.VirtualRoot || _leftPane.value.currentRootRef is NodeRef.WifiSharingSection) {
                        refreshPane(PaneSide.LEFT)
                    }
                    if (_rightPane.value.currentRootRef is NodeRef.VirtualRoot || _rightPane.value.currentRootRef is NodeRef.WifiSharingSection) {
                        refreshPane(PaneSide.RIGHT)
                    }
                }
        }
        viewModelScope.launch {
            networkServersRepo.servers
                .drop(1)
                .collect {
                    refreshPane(PaneSide.LEFT)
                    refreshPane(PaneSide.RIGHT)
                }
        }
        viewModelScope.launch {
            cloudAccountsRepo.accounts
                .drop(1)
                .collect {
                    refreshPane(PaneSide.LEFT)
                    refreshPane(PaneSide.RIGHT)
                }
        }
    }

    fun setActivePane(side: PaneSide) {
        userChangedActivePane = true
        _activePane.value = side
        if (initialRestoreCompleted && prefs.value.rememberLastPath) {
            viewModelScope.launch {
                prefsRepo.setSavedActivePane(side)
            }
        }
    }

    fun triggerAutoStorageIndex(forceRefresh: Boolean = false, notifyOnComplete: Boolean = false) {
        autoIndexJob?.cancel()
        val currentPrefs = prefs.value
        autoIndexJob = viewModelScope.launch(Dispatchers.IO) {
            val entries = ultraSearchEngine.autoIndexAllStorage(
                prefs = currentPrefs,
                forceRefresh = forceRefresh
            )
            if (notifyOnComplete && entries.isNotEmpty()) {
                val folders = entries.count { it.isDirectory }
                val files = entries.size - folders
                _snackbar.tryEmit("Synced cache: $files files & $folders folders")
            }
        }
    }

    /**
     * Lightweight delta sync invoked when returning to the app (ON_RESUME).
     * Never cancels an active scan or triggers a full re-walk when the saved cache is ready;
     * picks up only newly added/modified files (e.g., screenshots, downloads, photos).
     */
    fun syncNewlyAddedIfReady() {
        if (!initialRestoreCompleted) return
        if (autoIndexJob?.isActive == true) return
        val currentPrefs = prefs.value
        autoIndexJob = viewModelScope.launch(Dispatchers.IO) {
            ultraSearchEngine.syncNewlyAddedFiles(prefs = currentPrefs, forceCheck = false)
        }
    }

    fun rebuildFullSearchIndex(notifyOnComplete: Boolean = true) {
        autoIndexJob?.cancel()
        LargeStorageCache.clearAll()
        val currentPrefs = prefs.value
        autoIndexJob = viewModelScope.launch(Dispatchers.IO) {
            val entries = ultraSearchEngine.rebuildFullIndex(prefs = currentPrefs)
            if (notifyOnComplete && entries.isNotEmpty()) {
                val folders = entries.count { it.isDirectory }
                val files = entries.size - folders
                _snackbar.tryEmit("Rebuilt cache: $files files & $folders folders")
            }
        }
    }

    fun scheduleBackgroundReindex(delayMs: Long = 2500L) {
        debouncedReindexJob?.cancel()
        debouncedReindexJob = viewModelScope.launch {
            delay(delayMs)
            triggerAutoStorageIndex(forceRefresh = false, notifyOnComplete = false)
        }
    }

    private fun refreshSearchCacheForFolders(vararg refs: NodeRef, recursive: Boolean = false) {
        val targets = refs.distinctBy { it.stableId }.filter { it is NodeRef.LocalFile || it is NodeRef.SafDoc }
        if (targets.isEmpty()) return
        targets.forEach { LargeStorageCache.invalidateRef(it) }
        viewModelScope.launch(Dispatchers.IO) {
            targets.forEach { ref ->
                ultraSearchEngine.refreshFolderIncremental(ref, recursive = recursive)
            }
        }
    }

    private fun removeSearchCacheEntries(refs: List<NodeRef>) {
        if (refs.isEmpty()) return
        refs.forEach { LargeStorageCache.invalidateRef(it) }
        viewModelScope.launch(Dispatchers.IO) {
            refs.forEach { ref ->
                ultraSearchEngine.removeSubtreeEverywhere(ref)
            }
        }
    }

    private fun onFtpFileSystemChanged(changedDir: File) {
        val dirRef = NodeRef.LocalFile(changedDir.absolutePath)
        LargeStorageCache.invalidateDirectory(changedDir.absolutePath)
        refreshSearchCacheForFolders(dirRef, recursive = false)
        ftpRefreshJob?.cancel()
        ftpRefreshJob = viewModelScope.launch {
            delay(350L)
            refreshPane(PaneSide.LEFT)
            refreshPane(PaneSide.RIGHT)
        }
    }

    fun getPaneState(side: PaneSide): PaneState =
        if (side == PaneSide.LEFT) _leftPane.value else _rightPane.value

    private fun updatePane(side: PaneSide, transform: (PaneState) -> PaneState) {
        if (side == PaneSide.LEFT) {
            _leftPane.update(transform)
        } else {
            _rightPane.update(transform)
        }
    }

    fun refreshPane(side: PaneSide, forceCloudRefresh: Boolean = false) {
        val previousJob = if (side == PaneSide.LEFT) leftRefreshJob else rightRefreshJob
        previousJob?.cancel()
        val state = getPaneState(side)
        if (forceCloudRefresh) {
            LargeStorageCache.invalidateRef(state.currentRootRef)
            when (val root = state.currentRootRef) {
                is NodeRef.CloudAccountRoot -> cloudStorageClient.invalidateAccount(root.accountId)
                is NodeRef.CloudItem -> cloudStorageClient.invalidateAccount(root.accountId)
                else -> cloudStorageClient.invalidateAll()
            }
        }
        val currentPrefs = prefs.value
        val activeFilter = state.filterQuery.trim()
        val job = viewModelScope.launch {
            updatePane(side) { it.copy(isLoading = true, errorMessage = null) }
            if (activeFilter.isNotEmpty()) {
                delay(120L)
            }
            var loadError: String? = null
            val items = withContext(Dispatchers.IO) {
                try {
                    val raw = if (activeFilter.isNotEmpty() &&
                        (state.currentRootRef is NodeRef.LocalFile || state.currentRootRef is NodeRef.SafDoc)
                    ) {
                        searchCurrentFolderRecursively(
                            rootRef = state.currentRootRef,
                            queryText = activeFilter,
                            prefs = currentPrefs,
                            selectedIds = state.selectedIds,
                            sortBy = state.sortBy,
                            sortAscending = state.sortAscending,
                            paneSide = side
                        )
                    } else {
                        engine.buildFlattenedTree(
                            rootRef = state.currentRootRef,
                            expandedIds = state.expandedIds,
                            selectedIds = state.selectedIds,
                            prefs = currentPrefs,
                            sortBy = state.sortBy,
                            sortAscending = state.sortAscending,
                            filterQuery = state.filterQuery,
                            paneSide = side
                        )
                    }
                    // Deduplicate by stableId to guarantee Compose LazyColumn/LazyVerticalGrid never crashes on duplicate keys
                    if (raw.size <= 1) raw else raw.distinctBy { it.id }
                } catch (_: OutOfMemoryError) {
                    LargeStorageCache.clearAllMemory()
                    loadError = "Low memory while loading large directory. Cache trimmed — tap refresh to retry."
                    emptyList()
                } catch (ex: kotlinx.coroutines.CancellationException) {
                    throw ex
                } catch (ex: Throwable) {
                    loadError = ex.message ?: "Unable to read folder contents."
                    emptyList()
                }
            }
            updatePane(side) { st ->
                val syncedItems = items.map { node ->
                    val sel = node.id in st.selectedIds
                    if (node.isSelected == sel) node else node.copy(isSelected = sel)
                }
                val updatedSelectedMap = LinkedHashMap<String, TreeNodeItem>(st.selectedItems.size)
                val visibleById = syncedItems.associateBy { it.id }
                st.selectedIds.forEach { id ->
                    val refreshed = visibleById[id] ?: st.selectedItems[id]
                    if (refreshed != null) {
                        updatedSelectedMap[id] = refreshed.copy(isSelected = true)
                    }
                }
                val keptFocus = st.focusedId?.takeIf { fid -> syncedItems.any { it.id == fid } }
                    ?: syncedItems.firstOrNull()?.id
                st.copy(
                    items = syncedItems,
                    selectedItems = updatedSelectedMap,
                    isLoading = false,
                    errorMessage = loadError,
                    focusedId = keptFocus
                )
            }
        }
        if (side == PaneSide.LEFT) leftRefreshJob = job else rightRefreshJob = job
    }

    private suspend fun searchCurrentFolderRecursively(
        rootRef: NodeRef,
        queryText: String,
        prefs: AppPreferences,
        selectedIds: Set<String>,
        sortBy: SortBy,
        sortAscending: Boolean,
        paneSide: PaneSide
    ): List<TreeNodeItem> {
        val mergedById = LinkedHashMap<String, TreeNodeItem>()

        // 1. Direct children in current folder first (instantaneous for brand-new files)
        val directMatches = engine.listChildrenForRef(
            ref = rootRef,
            prefs = prefs,
            sortBy = sortBy,
            sortAscending = sortAscending,
            filterQuery = queryText,
            paneSide = paneSide
        )
        directMatches.forEach { node ->
            mergedById[node.id] = node.copy(
                depth = 0,
                hasVerticalGuides = emptyList(),
                isSelected = node.id in selectedIds,
                isExpanded = false
            )
        }

        // 2. Indexed + live fallback recursive search across all subfolders
        ultraSearchEngine.warmLoadPersistedIndex()
        val cachedEntries = ultraSearchEngine.getCachedSnapshotForScope(rootRef, UltraSearchScope.CURRENT_FOLDER)
        val searchQuery = UltraSearchQuery(
            nameQuery = queryText,
            includeHidden = prefs.showHiddenFiles,
            scope = UltraSearchScope.CURRENT_FOLDER
        )
        val searchResult = ultraSearchEngine.executeQueryWithLiveFallback(
            entries = cachedEntries,
            query = searchQuery,
            root = rootRef,
            prefs = prefs
        )

        val rootPathPrefix = (rootRef as? NodeRef.LocalFile)?.path?.trimEnd('/')?.plus('/')
        fun relativeFolderFor(hit: SearchHit): String {
            val localPath = (hit.nodeRef as? NodeRef.LocalFile)?.path
            if (localPath != null && rootPathPrefix != null && localPath.startsWith(rootPathPrefix)) {
                val rel = localPath.removePrefix(rootPathPrefix)
                val parentRel = rel.substringBeforeLast('/', "")
                return parentRel
            }
            return hit.pathDisplay.substringBeforeLast('/', "").takeLast(42)
        }

        for (hit in searchResult.hits) {
            val id = hit.nodeRef.stableId
            if (id in mergedById) continue
            val isArchive = !hit.isDirectory && Formatters.isArchiveName(hit.name)
            val relParent = relativeFolderFor(hit)
            val sizeText = if (hit.isDirectory) "Folder" else Formatters.formatBytes(hit.sizeBytes)
            val subtitle = if (relParent.isNotBlank()) "$relParent • $sizeText" else sizeText
            mergedById[id] = TreeNodeItem(
                id = id,
                name = hit.name,
                subtitle = subtitle,
                depth = 0,
                hasVerticalGuides = emptyList(),
                isLastChild = false,
                isDirectory = hit.isDirectory,
                isArchive = isArchive,
                isExpandable = false,
                isExpanded = false,
                isSelected = id in selectedIds,
                isHidden = hit.name.startsWith("."),
                sizeBytes = hit.sizeBytes,
                lastModified = hit.lastModified,
                mimeType = hit.mimeType,
                iconType = Formatters.classifyFileIcon(hit.name, hit.isDirectory, hit.mimeType),
                nodeRef = hit.nodeRef,
                canDelete = true,
                canWriteInside = hit.isDirectory
            )
        }

        // 3. Direct bounded local walk safety net so unindexed subfolders are ALWAYS found
        if (rootRef is NodeRef.LocalFile && mergedById.size < 250) {
            val rootDir = File(rootRef.path)
            if (rootDir.exists() && rootDir.isDirectory && rootDir.canRead()) {
                val needle = queryText.lowercase(Locale.US)
                val queue = ArrayDeque<Pair<File, Int>>()
                queue.add(rootDir to 0)
                val deadlineMs = System.currentTimeMillis() + 600L
                var scanned = 0
                while (queue.isNotEmpty() && mergedById.size < 300 && scanned < 6_000 && System.currentTimeMillis() < deadlineMs) {
                    val (dir, depth) = queue.removeFirst()
                    val list = dir.listFiles() ?: continue
                    for (child in list) {
                        scanned++
                        val name = child.name
                        if (name == ".xplorer_trash" || name == ".xplorer_vault") continue
                        if (!prefs.showHiddenFiles && name.startsWith(".")) continue
                        if (name.lowercase(Locale.US).contains(needle)) {
                            val ref = NodeRef.LocalFile(child.absolutePath)
                            val id = ref.stableId
                            if (id !in mergedById) {
                                val isDir = child.isDirectory
                                val isArc = !isDir && Formatters.isArchiveName(name)
                                val mime = if (isDir) "" else Formatters.guessMimeType(name)
                                val size = if (isDir) 0L else child.length()
                                val relParent = if (rootPathPrefix != null && child.absolutePath.startsWith(rootPathPrefix)) {
                                    child.absolutePath.removePrefix(rootPathPrefix).substringBeforeLast('/', "")
                                } else ""
                                val sizeText = if (isDir) "Folder" else Formatters.formatBytes(size)
                                val subtitle = if (relParent.isNotBlank()) "$relParent • $sizeText" else sizeText
                                mergedById[id] = TreeNodeItem(
                                    id = id,
                                    name = name,
                                    subtitle = subtitle,
                                    depth = 0,
                                    hasVerticalGuides = emptyList(),
                                    isLastChild = false,
                                    isDirectory = isDir,
                                    isArchive = isArc,
                                    isExpandable = false,
                                    isExpanded = false,
                                    isSelected = id in selectedIds,
                                    isHidden = name.startsWith("."),
                                    sizeBytes = size,
                                    lastModified = child.lastModified(),
                                    mimeType = mime,
                                    iconType = Formatters.classifyFileIcon(name, isDir, mime),
                                    nodeRef = ref,
                                    canDelete = true,
                                    canWriteInside = isDir
                                )
                            }
                        }
                        if (child.isDirectory && depth < 10) {
                            queue.add(child to (depth + 1))
                        }
                    }
                }
            }
        }

        val list = mergedById.values.toList()
        return list.mapIndexed { idx, item -> item.copy(isLastChild = idx == list.lastIndex) }
    }

    fun focusNode(side: PaneSide, item: TreeNodeItem) {
        setActivePane(side)
        updatePane(side) { it.copy(focusedId = item.id) }
        persistPaneStateIfNeeded(side)
    }

    private fun computeExpandedDescendantIds(st: PaneState, targetId: String): Set<String> {
        val toRemove = LinkedHashSet<String>()
        toRemove.add(targetId)
        if (targetId.startsWith("local://")) {
            val prefix = targetId.trimEnd('/') + "/"
            st.expandedIds.forEach { id ->
                if (id.startsWith(prefix)) {
                    toRemove.add(id)
                }
            }
        }
        val idx = st.items.indexOfFirst { it.id == targetId }
        if (idx >= 0) {
            val baseDepth = st.items[idx].depth
            for (j in (idx + 1) until st.items.size) {
                val child = st.items[j]
                if (child.depth <= baseDepth) break
                if (child.id in st.expandedIds) {
                    toRemove.add(child.id)
                }
            }
        }
        return toRemove
    }

    fun toggleExpand(side: PaneSide, item: TreeNodeItem) {
        if (!item.isExpandable) return
        setActivePane(side)
        val ref = item.nodeRef
        if (ref is NodeRef.VirtualTool) {
            updatePane(side) { it.copy(focusedId = item.id) }
            handleVirtualTool(side, ref.tool)
            return
        }
        if (ref is NodeRef.RemovableStoragePending) {
            updatePane(side) { it.copy(focusedId = item.id) }
            _linkVolumeRequests.tryEmit(ref.uuid)
            return
        }
        updatePane(side) { st ->
            val next = if (item.id in st.expandedIds) {
                st.expandedIds - computeExpandedDescendantIds(st, item.id)
            } else {
                st.expandedIds + item.id
            }
            st.copy(expandedIds = next, focusedId = item.id)
        }
        persistPaneStateIfNeeded(side)
        refreshPane(side)
    }

    fun openNode(side: PaneSide, item: TreeNodeItem) {
        userChangedActivePane = true
        _activePane.value = side
        val currentPane = getPaneState(side)
        // When multi-select mode is already active, tapping a file row toggles its selection
        // instead of launching a file viewer, making multi-file selection reliable on touchscreens.
        if (currentPane.selectedIds.isNotEmpty() && !item.isDirectory && isSelectableNode(item)) {
            toggleSelect(side, item)
            return
        }
        updatePane(side) { it.copy(focusedId = item.id) }
        when (val ref = item.nodeRef) {
            is NodeRef.VirtualTool -> handleVirtualTool(side, ref.tool)
            is NodeRef.ShowSection -> _showOptionsForPane.value = side
            is NodeRef.NetworkSection,
            is NodeRef.WifiSharingSection -> {
                if (getPaneState(side).currentRootRef is NodeRef.VirtualRoot) {
                    toggleExpand(side, item)
                } else {
                    navigateInto(side, item.name, ref)
                }
            }
            is NodeRef.AddNetworkServerAction -> {
                _activeTool.value = ToolOverlay.AddEditServer(protocol = ref.protocol)
            }
            is NodeRef.AddCloudStorageAction -> {
                _cloudError.value = null
                _activeTool.value = ToolOverlay.CloudStorageManager()
            }
            is NodeRef.RemoteServerRef -> {
                _activeTool.value = ToolOverlay.RemoteBrowser(serverId = ref.serverId)
            }
            is NodeRef.CloudAccountRoot -> {
                if (getPaneState(side).currentRootRef is NodeRef.VirtualRoot) {
                    toggleExpand(side, item)
                } else {
                    navigateInto(side, item.name, ref)
                }
            }
            is NodeRef.CloudItem -> {
                if (item.isDirectory) {
                    if (getPaneState(side).currentRootRef is NodeRef.VirtualRoot) {
                        toggleExpand(side, item)
                    } else {
                        navigateInto(side, item.name, ref)
                    }
                } else {
                    openFileViewer(item)
                }
            }
            is NodeRef.VirtualRoot,
            is NodeRef.RecentFiles,
            is NodeRef.BookmarksFolder,
            is NodeRef.MediaHub,
            is NodeRef.MediaCategory -> navigateInto(side, item.name, ref)
            is NodeRef.LocalFile -> {
                if (item.isDirectory) {
                    navigateInto(side, item.name, ref)
                } else if (item.isArchive) {
                    navigateInto(side, item.name, NodeRef.ZipArchive(ref, "", true))
                } else {
                    openFileViewer(item)
                }
            }
            is NodeRef.SafDoc -> {
                if (item.isDirectory) {
                    navigateInto(side, item.name, ref)
                } else if (item.isArchive) {
                    navigateInto(side, item.name, NodeRef.ZipArchive(ref, "", true))
                } else {
                    openFileViewer(item)
                }
            }
            is NodeRef.RemovableStoragePending -> {
                _linkVolumeRequests.tryEmit(ref.uuid)
            }
            is NodeRef.ZipArchive -> {
                if (ref.isDirectory) {
                    navigateInto(side, item.name, ref)
                } else {
                    openFileViewer(item)
                }
            }
            is NodeRef.MediaItem -> openFileViewer(item)
        }
    }

    private fun handleVirtualTool(side: PaneSide, tool: VirtualToolType) {
        when (tool) {
            VirtualToolType.LINK_DEVICE_FOLDER -> _linkFolderRequests.tryEmit(Unit)
            VirtualToolType.DISK_MAP -> {
                val targetPane = getPaneState(side.opposite())
                val root = if (targetPane.currentRootRef is NodeRef.LocalFile || targetPane.currentRootRef is NodeRef.SafDoc) {
                    targetPane.currentRootRef
                } else {
                    NodeRef.LocalFile(engine.getPrimarySharedStorageDir().absolutePath)
                }
                _activeTool.value = ToolOverlay.DiskMap(root, engine.resolveDisplayName(root))
            }
            VirtualToolType.APP_MANAGER -> _activeTool.value = ToolOverlay.AppManager
            VirtualToolType.WIFI_SHARE,
            VirtualToolType.WIFI_SERVER_ROW -> _activeTool.value = ToolOverlay.WifiShare()
            VirtualToolType.FTP_SERVER -> _activeTool.value = ToolOverlay.FtpServer
            VirtualToolType.LOCALSEND -> openLocalSend(LocalSendTab.RECEIVE)
            VirtualToolType.VAULT -> _activeTool.value = ToolOverlay.Vault
            VirtualToolType.TRASH -> _activeTool.value = ToolOverlay.Trash
            VirtualToolType.INSTANT_SEARCH -> openSearch(side)
            VirtualToolType.HISTORY -> _activeTool.value = ToolOverlay.History
            VirtualToolType.ADD_WIFI_DEVICE -> _activeTool.value = ToolOverlay.AddEditServer(NetworkProtocol.WIFI_DEVICE)
            VirtualToolType.SCAN_LAN,
            VirtualToolType.SCAN_DLNA -> _activeTool.value = ToolOverlay.LanScanner
        }
    }

    private fun backStackFor(side: PaneSide) =
        if (side == PaneSide.LEFT) leftBackStack else rightBackStack

    private fun forwardStackFor(side: PaneSide) =
        if (side == PaneSide.LEFT) leftForwardStack else rightForwardStack

    private fun recordSnapshotBeforeNav(side: PaneSide) {
        val cur = getPaneState(side)
        val stack = backStackFor(side)
        val snapshot = PaneHistorySnapshot(
            rootRef = cur.currentRootRef,
            pathLabel = cur.currentPathLabel,
            breadcrumbs = cur.breadcrumbs,
            expandedIds = cur.expandedIds,
            focusedId = cur.focusedId
        )
        if (stack.lastOrNull() != snapshot) {
            stack.addLast(snapshot)
            if (stack.size > 40) stack.removeFirst()
        }
        forwardStackFor(side).clear()
    }

    private fun persistPaneStateIfNeeded(side: PaneSide) {
        if (!prefs.value.rememberLastPath) return
        val st = getPaneState(side)
        val path = when (val ref = st.currentRootRef) {
            is NodeRef.LocalFile -> ref.path
            is NodeRef.ZipArchive -> {
                val localArchive = ref.archiveRef as? NodeRef.LocalFile
                if (localArchive != null) "zip://${localArchive.path}::${ref.entryPath}" else return
            }
            is NodeRef.VirtualRoot -> ""
            else -> return
        }
        val expanded = st.expandedIds
        val focused = st.focusedId.orEmpty()
        viewModelScope.launch {
            prefsRepo.setSavedPaneState(
                side = side,
                path = path,
                expandedIds = expanded,
                focusedId = focused
            )
            prefsRepo.setSavedActivePane(_activePane.value)
        }
    }

    private fun isSameOrAncestorFile(ancestor: File, target: File): Boolean {
        val aPath = ancestor.absolutePath.trimEnd('/')
        val tPath = target.absolutePath.trimEnd('/')
        if (aPath.isEmpty()) return true
        return tPath == aPath || tPath.startsWith("$aPath/")
    }

    private fun buildLocalBreadcrumbs(
        currentCrumbs: List<Pair<String, NodeRef>>,
        title: String,
        targetFile: File
    ): List<Pair<String, NodeRef>> {
        val cleanTarget = File(targetFile.absolutePath)

        // Check if currentCrumbs already has a custom local root ancestor that is NOT underneath a standard storage root
        val storageCandidates = buildList<Pair<String, File>> {
            val primary = engine.getPrimarySharedStorageDir()
            add("Internal shared storage" to primary)
            _detectedRemovableVolumes.value.forEach { vol ->
                val dirPath = vol.directoryPath
                if (!dirPath.isNullOrBlank()) {
                    add(vol.label.ifBlank { "SD card" } to File(dirPath))
                }
            }
            engine.appExternalDir?.let { ext ->
                if (ext.absolutePath != primary.absolutePath) {
                    add("App external storage" to ext)
                }
            }
            if (engine.appFilesDir.absolutePath != primary.absolutePath) {
                add("App storage" to engine.appFilesDir)
            }
            add("Cache storage" to context.cacheDir)
            add("Root" to File("/"))
        }

        val matchedStorageRoot = storageCandidates
            .filter { (_, rootDir) -> isSameOrAncestorFile(rootDir, cleanTarget) }
            .maxByOrNull { (_, rootDir) -> rootDir.absolutePath.trimEnd('/').length }

        // If currentCrumbs already starts with VirtualRoot and contains a LocalFile ancestor that is deeper than or equal to matchedStorageRoot
        val existingAncestorIndex = currentCrumbs.indexOfLast { (_, ref) ->
            ref is NodeRef.LocalFile && isSameOrAncestorFile(File(ref.path), cleanTarget)
        }

        val rootDir: File
        val rootLabel: String
        val prefixCrumbs: List<Pair<String, NodeRef>>

        if (existingAncestorIndex >= 0 &&
            (matchedStorageRoot == null ||
                (currentCrumbs[existingAncestorIndex].second as NodeRef.LocalFile).path.trimEnd('/').length >=
                matchedStorageRoot.second.absolutePath.trimEnd('/').length)
        ) {
            val ancestorCrumb = currentCrumbs[existingAncestorIndex]
            val ancestorFile = File((ancestorCrumb.second as NodeRef.LocalFile).path)
            rootDir = ancestorFile
            rootLabel = ancestorCrumb.first.ifBlank { ancestorFile.name.ifBlank { ancestorFile.absolutePath } }
            val leading = currentCrumbs.take(existingAncestorIndex)
            prefixCrumbs = if (leading.firstOrNull()?.second is NodeRef.VirtualRoot) {
                leading
            } else {
                listOf("Root" to NodeRef.VirtualRoot) + leading
            }
        } else if (matchedStorageRoot != null) {
            rootLabel = matchedStorageRoot.first
            rootDir = matchedStorageRoot.second
            prefixCrumbs = listOf("Root" to NodeRef.VirtualRoot)
        } else {
            rootLabel = cleanTarget.name.ifBlank { cleanTarget.absolutePath }
            rootDir = cleanTarget
            prefixCrumbs = listOf("Root" to NodeRef.VirtualRoot)
        }

        val chain = ArrayList<File>()
        var cur: File? = cleanTarget
        val rootClean = rootDir.absolutePath.trimEnd('/')
        while (cur != null) {
            chain.add(cur)
            val curClean = cur.absolutePath.trimEnd('/')
            if (curClean == rootClean || curClean.isEmpty()) break
            cur = cur.parentFile
        }
        chain.reverse()

        val result = ArrayList<Pair<String, NodeRef>>(prefixCrumbs.size + chain.size)
        result.addAll(prefixCrumbs)
        chain.forEachIndexed { idx, dir ->
            val ref = NodeRef.LocalFile(dir.absolutePath)
            val isRootEntry = idx == 0 && dir.absolutePath.trimEnd('/') == rootClean
            val isLeafEntry = idx == chain.lastIndex
            val label = when {
                isRootEntry && isLeafEntry && title.isNotBlank() && prefixCrumbs.size > 1 -> title
                isRootEntry -> rootLabel
                isLeafEntry && title.isNotBlank() -> title
                else -> dir.name.ifBlank { dir.absolutePath }
            }
            if (result.lastOrNull()?.second?.stableId != ref.stableId) {
                result.add(label to ref)
            }
        }
        return result
    }

    private fun buildBreadcrumbsForTarget(
        currentCrumbs: List<Pair<String, NodeRef>>,
        title: String,
        targetRef: NodeRef
    ): List<Pair<String, NodeRef>> {
        val baseCrumbs = if (currentCrumbs.isEmpty() || currentCrumbs.first().second !is NodeRef.VirtualRoot) {
            listOf("Root" to NodeRef.VirtualRoot) + currentCrumbs.filterNot { it.second is NodeRef.VirtualRoot }
        } else {
            currentCrumbs
        }

        return when (targetRef) {
            is NodeRef.VirtualRoot -> listOf("Root" to NodeRef.VirtualRoot)
            is NodeRef.LocalFile -> buildLocalBreadcrumbs(baseCrumbs, title, File(targetRef.path))
            is NodeRef.ZipArchive -> {
                val archiveName = engine.resolveDisplayName(targetRef.archiveRef).ifBlank { "Archive" }
                val archiveRootRef = NodeRef.ZipArchive(targetRef.archiveRef, "", true)
                val prefix = when (val arc = targetRef.archiveRef) {
                    is NodeRef.LocalFile -> {
                        val arcFile = File(arc.path)
                        val parentDir = arcFile.parentFile
                        val parentCrumbs = if (parentDir != null) {
                            buildLocalBreadcrumbs(baseCrumbs, parentDir.name.ifBlank { parentDir.absolutePath }, parentDir)
                        } else {
                            listOf("Root" to NodeRef.VirtualRoot)
                        }
                        parentCrumbs + (arcFile.name.ifBlank { archiveName } to archiveRootRef)
                    }
                    else -> {
                        val idx = baseCrumbs.indexOfFirst { it.second.stableId == archiveRootRef.stableId }
                        if (idx >= 0) baseCrumbs.take(idx + 1) else baseCrumbs + (archiveName to archiveRootRef)
                    }
                }
                val cleanEntry = targetRef.entryPath.trim('/')
                if (cleanEntry.isEmpty()) {
                    prefix
                } else {
                    val out = ArrayList<Pair<String, NodeRef>>(prefix)
                    var acc = ""
                    val segments = cleanEntry.split('/').filter { it.isNotEmpty() }
                    segments.forEachIndexed { i, seg ->
                        acc = if (acc.isEmpty()) seg else "$acc/$seg"
                        val segLabel = if (i == segments.lastIndex && title.isNotBlank()) title else seg
                        out.add(segLabel to NodeRef.ZipArchive(targetRef.archiveRef, acc, true))
                    }
                    out
                }
            }
            is NodeRef.CloudAccountRoot -> {
                listOf("Root" to NodeRef.VirtualRoot, title.ifBlank { targetRef.provider.displayName } to targetRef)
            }
            is NodeRef.CloudItem -> {
                val existingIdx = baseCrumbs.indexOfFirst { it.second.stableId == targetRef.stableId }
                if (existingIdx >= 0) {
                    baseCrumbs.take(existingIdx + 1)
                } else {
                    val accountRootRef = NodeRef.CloudAccountRoot(targetRef.accountId, targetRef.provider)
                    val hasAccountRoot = baseCrumbs.any { it.second.stableId == accountRootRef.stableId }
                    if (hasAccountRoot) {
                        baseCrumbs + (title.ifBlank { targetRef.displayName } to targetRef)
                    } else {
                        val accLabel = cloudAccountsRepo.getAccountById(targetRef.accountId)?.labelInTree
                            ?: targetRef.provider.displayName
                        listOf(
                            "Root" to NodeRef.VirtualRoot,
                            accLabel to accountRootRef,
                            title.ifBlank { targetRef.displayName } to targetRef
                        )
                    }
                }
            }
            else -> {
                val existingIdx = baseCrumbs.indexOfFirst { it.second.stableId == targetRef.stableId }
                if (existingIdx >= 0) {
                    baseCrumbs.take(existingIdx + 1)
                } else {
                    baseCrumbs + (title to targetRef)
                }
            }
        }
    }

    private fun restoreSavedPathIfValid(
        side: PaneSide,
        path: String,
        savedExpandedIds: Set<String> = emptySet(),
        savedFocusedId: String = ""
    ) {
        val currentState = getPaneState(side)
        // Do not overwrite if a shortcut intent or explicit navigation already moved this pane
        if (currentState.currentRootRef !is NodeRef.VirtualRoot ||
            currentState.breadcrumbs.size > 1 ||
            currentState.expandedIds.isNotEmpty()
        ) {
            return
        }

        val validExpandedIds = savedExpandedIds.filterTo(LinkedHashSet()) { id ->
            if (id.startsWith("local://")) {
                val f = File(id.removePrefix("local://"))
                f.exists() && f.isDirectory
            } else {
                true
            }
        }
        val cleanFocusedId = savedFocusedId.takeIf { id ->
            id.isNotBlank() && (!id.startsWith("local://") || File(id.removePrefix("local://")).exists())
        }

        if (path.startsWith("zip://")) {
            val payload = path.removePrefix("zip://")
            val archivePath = payload.substringBefore("::", "")
            val entryPath = payload.substringAfter("::", "")
            val archiveFile = File(archivePath)
            if (archiveFile.exists() && archiveFile.isFile && archiveFile.canRead()) {
                val targetRef = NodeRef.ZipArchive(NodeRef.LocalFile(archiveFile.absolutePath), entryPath, true)
                val title = if (entryPath.trim('/').isEmpty()) archiveFile.name else entryPath.trim('/').substringAfterLast('/')
                val crumbs = buildBreadcrumbsForTarget(listOf("Root" to NodeRef.VirtualRoot), title, targetRef)
                updatePane(side) {
                    it.copy(
                        currentRootRef = targetRef,
                        currentPathLabel = crumbs.lastOrNull()?.first ?: title,
                        breadcrumbs = crumbs,
                        selectedIds = emptySet(),
                        selectedItems = emptyMap(),
                        expandedIds = validExpandedIds,
                        focusedId = cleanFocusedId,
                        filterQuery = ""
                    )
                }
                return
            } else {
                val parentPath = archiveFile.parentFile?.absolutePath
                if (parentPath != null) {
                    restoreSavedPathIfValid(side, parentPath, validExpandedIds, cleanFocusedId.orEmpty())
                    return
                }
            }
        }

        if (path.isNotBlank()) {
            var dir: File? = File(path)
            if (dir != null && dir.exists() && dir.isFile) {
                dir = dir.parentFile
            }
            while (dir != null && (!dir.exists() || !dir.isDirectory || !dir.canRead())) {
                dir = dir.parentFile
            }
            if (dir != null && dir.exists() && dir.isDirectory && dir.canRead()) {
                val targetRef = NodeRef.LocalFile(dir.absolutePath)
                val label = dir.name.ifBlank { dir.absolutePath }
                val crumbs = buildBreadcrumbsForTarget(listOf("Root" to NodeRef.VirtualRoot), label, targetRef)
                updatePane(side) {
                    it.copy(
                        currentRootRef = targetRef,
                        currentPathLabel = crumbs.lastOrNull()?.first ?: label,
                        breadcrumbs = crumbs,
                        selectedIds = emptySet(),
                        selectedItems = emptyMap(),
                        expandedIds = validExpandedIds,
                        focusedId = cleanFocusedId,
                        filterQuery = ""
                    )
                }
                return
            }
        }

        if (validExpandedIds.isNotEmpty() || cleanFocusedId != null) {
            updatePane(side) {
                it.copy(
                    expandedIds = validExpandedIds,
                    focusedId = cleanFocusedId
                )
            }
        }
    }

    fun navigateInto(side: PaneSide, title: String, targetRef: NodeRef) {
        recordSnapshotBeforeNav(side)
        recordHistoryForRef(title, targetRef, isDirectory = true)
        updatePane(side) { st ->
            val nextCrumbs = buildBreadcrumbsForTarget(st.breadcrumbs, title, targetRef)
            val resolvedLabel = nextCrumbs.lastOrNull()?.first?.ifBlank { title } ?: title
            st.copy(
                currentRootRef = targetRef,
                currentPathLabel = resolvedLabel,
                breadcrumbs = nextCrumbs,
                selectedIds = emptySet(),
                selectedItems = emptyMap(),
                expandedIds = emptySet(),
                filterQuery = ""
            )
        }
        persistPaneStateIfNeeded(side)
        refreshPane(side)
    }

    fun navigateHome(side: PaneSide) {
        val st = getPaneState(side)
        if (st.currentRootRef is NodeRef.VirtualRoot && st.expandedIds.isEmpty() && st.filterQuery.isEmpty()) return
        recordSnapshotBeforeNav(side)
        updatePane(side) {
            it.copy(
                currentRootRef = NodeRef.VirtualRoot,
                currentPathLabel = "Root",
                breadcrumbs = listOf("Root" to NodeRef.VirtualRoot),
                selectedIds = emptySet(),
                selectedItems = emptyMap(),
                expandedIds = emptySet(),
                filterQuery = ""
            )
        }
        persistPaneStateIfNeeded(side)
        refreshPane(side)
    }

    fun stepBack(side: PaneSide): Boolean {
        val back = backStackFor(side)
        val cur = getPaneState(side)
        while (back.isNotEmpty() &&
            back.last().rootRef.stableId == cur.currentRootRef.stableId &&
            back.last().expandedIds == cur.expandedIds
        ) {
            back.removeLast()
        }
        if (back.isEmpty()) return navigateUp(side)
        forwardStackFor(side).addLast(
            PaneHistorySnapshot(
                rootRef = cur.currentRootRef,
                pathLabel = cur.currentPathLabel,
                breadcrumbs = cur.breadcrumbs,
                expandedIds = cur.expandedIds,
                focusedId = cur.focusedId
            )
        )
        val prev = back.removeLast()
        val prevCrumbs = buildBreadcrumbsForTarget(prev.breadcrumbs, prev.pathLabel, prev.rootRef)
        val focusAfterBack = prev.focusedId ?: cur.currentRootRef.stableId
        updatePane(side) {
            it.copy(
                currentRootRef = prev.rootRef,
                currentPathLabel = prevCrumbs.lastOrNull()?.first ?: prev.pathLabel,
                breadcrumbs = prevCrumbs,
                selectedIds = emptySet(),
                selectedItems = emptyMap(),
                expandedIds = prev.expandedIds,
                focusedId = focusAfterBack,
                filterQuery = ""
            )
        }
        persistPaneStateIfNeeded(side)
        refreshPane(side)
        return true
    }

    fun stepForward(side: PaneSide): Boolean {
        val fwd = forwardStackFor(side)
        if (fwd.isEmpty()) {
            _snackbar.tryEmit("No forward history")
            return false
        }
        val cur = getPaneState(side)
        backStackFor(side).addLast(
            PaneHistorySnapshot(
                rootRef = cur.currentRootRef,
                pathLabel = cur.currentPathLabel,
                breadcrumbs = cur.breadcrumbs,
                expandedIds = cur.expandedIds,
                focusedId = cur.focusedId
            )
        )
        val next = fwd.removeLast()
        val nextCrumbs = buildBreadcrumbsForTarget(next.breadcrumbs, next.pathLabel, next.rootRef)
        updatePane(side) {
            it.copy(
                currentRootRef = next.rootRef,
                currentPathLabel = nextCrumbs.lastOrNull()?.first ?: next.pathLabel,
                breadcrumbs = nextCrumbs,
                selectedIds = emptySet(),
                selectedItems = emptyMap(),
                expandedIds = next.expandedIds,
                focusedId = next.focusedId,
                filterQuery = ""
            )
        }
        persistPaneStateIfNeeded(side)
        refreshPane(side)
        return true
    }

    fun navigateToBreadcrumb(side: PaneSide, index: Int) {
        val st = getPaneState(side)
        val normalizedCrumbs = if (st.currentRootRef is NodeRef.LocalFile || st.currentRootRef is NodeRef.ZipArchive) {
            val rebuilt = buildBreadcrumbsForTarget(st.breadcrumbs, st.currentPathLabel, st.currentRootRef)
            if (rebuilt.size > st.breadcrumbs.size) rebuilt else st.breadcrumbs
        } else {
            st.breadcrumbs
        }
        if (index !in normalizedCrumbs.indices) return
        if (index == normalizedCrumbs.lastIndex && st.currentRootRef is NodeRef.VirtualRoot && st.expandedIds.isNotEmpty()) {
            collapseOneExpandedLevel(side)
            return
        }
        if (index == normalizedCrumbs.lastIndex) return
        val leavingChildId = normalizedCrumbs.getOrNull(index + 1)?.second?.stableId ?: st.currentRootRef.stableId
        recordSnapshotBeforeNav(side)
        val crumbs = normalizedCrumbs.take(index + 1)
        val target = crumbs.last()
        updatePane(side) {
            it.copy(
                currentRootRef = target.second,
                currentPathLabel = target.first,
                breadcrumbs = crumbs,
                selectedIds = emptySet(),
                selectedItems = emptyMap(),
                expandedIds = emptySet(),
                focusedId = leavingChildId,
                filterQuery = ""
            )
        }
        persistPaneStateIfNeeded(side)
        refreshPane(side)
    }

    private fun collapseOneExpandedLevel(side: PaneSide): Boolean {
        val st = getPaneState(side)
        if (st.expandedIds.isEmpty()) return false

        var targetToCollapse: String? = null
        val focusedIdx = st.items.indexOfFirst { it.id == st.focusedId }
        if (focusedIdx >= 0) {
            val focusedItem = st.items[focusedIdx]
            if (focusedItem.id in st.expandedIds) {
                targetToCollapse = focusedItem.id
            } else if (focusedItem.depth > 0) {
                for (i in (focusedIdx - 1) downTo 0) {
                    val candidate = st.items[i]
                    if (candidate.depth < focusedItem.depth && candidate.id in st.expandedIds) {
                        targetToCollapse = candidate.id
                        break
                    }
                }
            }
        }

        if (targetToCollapse == null && st.items.isNotEmpty()) {
            targetToCollapse = st.items
                .filter { it.id in st.expandedIds }
                .maxWithOrNull(compareBy<TreeNodeItem> { it.depth }.thenBy { st.items.indexOf(it) })
                ?.id
        }

        if (targetToCollapse == null) {
            val focused = st.focusedId
            if (focused != null && focused !in st.expandedIds && focused.startsWith("local://")) {
                targetToCollapse = st.expandedIds
                    .filter { it.startsWith("local://") && focused.startsWith(it.trimEnd('/') + "/") }
                    .maxByOrNull { it.length }
            }
        }

        if (targetToCollapse == null) {
            targetToCollapse = st.expandedIds
                .maxWithOrNull(compareBy<String> { if (it.startsWith("local://")) it.count { c -> c == '/' } else 0 })
                ?: st.expandedIds.lastOrNull()
        }

        val collapseId = targetToCollapse ?: return false
        val idsToRemove = computeExpandedDescendantIds(st, collapseId)
        updatePane(side) { cur ->
            cur.copy(
                expandedIds = cur.expandedIds - idsToRemove,
                focusedId = collapseId
            )
        }
        persistPaneStateIfNeeded(side)
        refreshPane(side)
        return true
    }

    fun navigateUp(side: PaneSide): Boolean {
        val st = getPaneState(side)
        if (st.filterQuery.isNotEmpty()) {
            updatePane(side) { it.copy(filterQuery = "") }
            refreshPane(side)
            return true
        }
        if (st.expandedIds.isNotEmpty()) {
            if (collapseOneExpandedLevel(side)) {
                return true
            }
        }
        val normalizedCrumbs = if (st.currentRootRef is NodeRef.LocalFile || st.currentRootRef is NodeRef.ZipArchive) {
            val rebuilt = buildBreadcrumbsForTarget(st.breadcrumbs, st.currentPathLabel, st.currentRootRef)
            if (rebuilt.size > st.breadcrumbs.size) rebuilt else st.breadcrumbs
        } else {
            st.breadcrumbs
        }
        if (normalizedCrumbs.size > 1) {
            val leavingChildId = st.currentRootRef.stableId
            val targetIndex = normalizedCrumbs.lastIndex - 1
            val nextCrumbs = normalizedCrumbs.take(targetIndex + 1)
            val target = nextCrumbs.last()
            forwardStackFor(side).addLast(
                PaneHistorySnapshot(
                    rootRef = st.currentRootRef,
                    pathLabel = st.currentPathLabel,
                    breadcrumbs = normalizedCrumbs,
                    expandedIds = st.expandedIds,
                    focusedId = st.focusedId
                )
            )
            val back = backStackFor(side)
            while (back.isNotEmpty() &&
                (back.last().rootRef.stableId == st.currentRootRef.stableId ||
                    back.last().rootRef.stableId == target.second.stableId)
            ) {
                val top = back.removeLast()
                if (top.rootRef.stableId == target.second.stableId) break
            }
            updatePane(side) {
                it.copy(
                    currentRootRef = target.second,
                    currentPathLabel = target.first,
                    breadcrumbs = nextCrumbs,
                    selectedIds = emptySet(),
                    selectedItems = emptyMap(),
                    expandedIds = emptySet(),
                    focusedId = leavingChildId,
                    filterQuery = ""
                )
            }
            persistPaneStateIfNeeded(side)
            refreshPane(side)
            return true
        }
        val back = backStackFor(side)
        while (back.isNotEmpty() &&
            back.last().rootRef.stableId == st.currentRootRef.stableId &&
            back.last().expandedIds == st.expandedIds
        ) {
            back.removeLast()
        }
        if (back.isNotEmpty()) {
            return stepBack(side)
        }
        return false
    }

    fun canNavigateUp(side: PaneSide): Boolean {
        val st = getPaneState(side)
        return st.filterQuery.isNotEmpty() ||
            st.expandedIds.isNotEmpty() ||
            st.breadcrumbs.size > 1 ||
            backStackFor(side).any { it.rootRef.stableId != st.currentRootRef.stableId || it.expandedIds != st.expandedIds }
    }

    private fun isSelectableNode(item: TreeNodeItem): Boolean = when (item.nodeRef) {
        is NodeRef.LocalFile,
        is NodeRef.SafDoc,
        is NodeRef.ZipArchive,
        is NodeRef.MediaItem,
        is NodeRef.CloudItem -> true
        else -> false
    }

    fun toggleSelect(side: PaneSide, item: TreeNodeItem) {
        if (!isSelectableNode(item)) return
        userChangedActivePane = true
        _activePane.value = side
        updatePane(side) { st ->
            val nextIds = LinkedHashSet(st.selectedIds)
            val nextMap = LinkedHashMap(st.selectedItems)
            if (item.id in nextIds) {
                nextIds.remove(item.id)
                nextMap.remove(item.id)
            } else {
                nextIds.add(item.id)
                nextMap[item.id] = item.copy(isSelected = true)
            }
            val nextItems = st.items.map { node ->
                val sel = node.id in nextIds
                if (node.isSelected == sel) node else node.copy(isSelected = sel)
            }
            st.copy(
                selectedIds = nextIds,
                selectedItems = nextMap,
                items = nextItems,
                focusedId = item.id
            )
        }
    }

    fun selectAll(side: PaneSide) {
        updatePane(side) { st ->
            val selectableItems = st.items.filter { isSelectableNode(it) }
            val nextIds = LinkedHashSet<String>(selectableItems.size)
            val nextMap = LinkedHashMap<String, TreeNodeItem>(selectableItems.size)
            selectableItems.forEach { node ->
                nextIds.add(node.id)
                nextMap[node.id] = node.copy(isSelected = true)
            }
            val nextItems = st.items.map { node ->
                val sel = node.id in nextIds
                if (node.isSelected == sel) node else node.copy(isSelected = sel)
            }
            st.copy(
                selectedIds = nextIds,
                selectedItems = nextMap,
                items = nextItems
            )
        }
    }

    fun clearSelection(side: PaneSide) {
        updatePane(side) { st ->
            if (st.selectedIds.isEmpty() && st.selectedItems.isEmpty()) return@updatePane st
            val nextItems = st.items.map { node ->
                if (!node.isSelected) node else node.copy(isSelected = false)
            }
            st.copy(
                selectedIds = emptySet(),
                selectedItems = emptyMap(),
                items = nextItems
            )
        }
    }

    fun invertSelection(side: PaneSide) {
        updatePane(side) { st ->
            val selectableItems = st.items.filter { isSelectableNode(it) }
            val nextIds = LinkedHashSet<String>()
            val nextMap = LinkedHashMap<String, TreeNodeItem>()
            selectableItems.forEach { node ->
                if (node.id !in st.selectedIds) {
                    nextIds.add(node.id)
                    nextMap[node.id] = node.copy(isSelected = true)
                }
            }
            val nextItems = st.items.map { node ->
                val sel = node.id in nextIds
                if (node.isSelected == sel) node else node.copy(isSelected = sel)
            }
            st.copy(
                selectedIds = nextIds,
                selectedItems = nextMap,
                items = nextItems
            )
        }
    }

    fun setFilterQuery(side: PaneSide, query: String) {
        updatePane(side) { it.copy(filterQuery = query) }
        refreshPane(side)
    }

    fun setPaneSort(side: PaneSide, sortBy: SortBy, ascending: Boolean) {
        updatePane(side) { it.copy(sortBy = sortBy, sortAscending = ascending) }
        refreshPane(side)
    }

    fun cyclePaneSort(side: PaneSide) {
        val st = getPaneState(side)
        val entries = SortBy.entries
        val next = entries[(entries.indexOf(st.sortBy) + 1) % entries.size]
        setPaneSort(side, next, true)
        _snackbar.tryEmit("Sorted by ${next.label}")
    }

    fun swapPanes() {
        val left = _leftPane.value
        val right = _rightPane.value
        _leftPane.value = right.copy(side = PaneSide.LEFT)
        _rightPane.value = left.copy(side = PaneSide.RIGHT)
        setActivePane(_activePane.value.opposite())
    }

    fun syncOppositePane(fromSide: PaneSide) {
        val source = getPaneState(fromSide)
        val opp = fromSide.opposite()
        updatePane(opp) {
            it.copy(
                currentRootRef = source.currentRootRef,
                currentPathLabel = source.currentPathLabel,
                breadcrumbs = source.breadcrumbs,
                selectedIds = emptySet(),
                selectedItems = emptyMap(),
                expandedIds = emptySet()
            )
        }
        refreshPane(opp)
        _snackbar.tryEmit("Synced ${opp.name.lowercase()} pane to ${source.currentPathLabel}")
    }

    fun getSelectedItems(side: PaneSide): List<TreeNodeItem> {
        val st = getPaneState(side)
        if (st.selectedIds.isEmpty()) return emptyList()
        val result = LinkedHashMap<String, TreeNodeItem>(st.selectedIds.size)
        // Prefer fresh visible items from current pane list
        st.items.forEach { item ->
            if (item.id in st.selectedIds) {
                result[item.id] = item
            }
        }
        // Also retain items selected inside collapsed tree subfolders or hidden by an active filter
        st.selectedIds.forEach { id ->
            if (id !in result) {
                val cached = st.selectedItems[id]
                if (cached != null) {
                    val stillExists = when (val ref = cached.nodeRef) {
                        is NodeRef.LocalFile -> File(ref.path).exists()
                        else -> true
                    }
                    if (stillExists) {
                        result[id] = cached
                    }
                }
            }
        }
        return result.values.toList()
    }

    /**
     * Resolves the live target list when a batch action (Copy, Copy to clipboard, Move, Compress,
     * Delete, Vault, LocalSend, Rename) is triggered from a row's context menu.
     * If one or more items are currently selected in the pane, all selected items are included
     * instead of silently dropping earlier selections.
     */
    fun resolveContextActionTargets(side: PaneSide, clickedItem: TreeNodeItem): List<TreeNodeItem> {
        val selected = getSelectedItems(side)
        if (selected.isEmpty()) return listOf(clickedItem)
        return selected
    }

    fun getActionTargets(side: PaneSide): List<TreeNodeItem> {
        val selected = getSelectedItems(side)
        if (selected.isNotEmpty()) return selected
        val st = getPaneState(side)
        val focused = st.items.firstOrNull { it.id == st.focusedId } ?: return emptyList()
        if (st.currentRootRef is NodeRef.VirtualRoot && focused.depth == 0) return emptyList()
        return when (focused.nodeRef) {
            is NodeRef.LocalFile, is NodeRef.SafDoc, is NodeRef.ZipArchive, is NodeRef.MediaItem, is NodeRef.CloudItem -> listOf(focused)
            else -> emptyList()
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrateSuccess() {
        if (!prefs.value.vibrateOnOps) return
        runCatching {
            val vibrator: android.os.Vibrator? = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                val vm = context.getSystemService(android.os.VibratorManager::class.java)
                vm?.defaultVibrator
            } else {
                context.getSystemService(android.content.Context.VIBRATOR_SERVICE) as? android.os.Vibrator
            }
            if (vibrator?.hasVibrator() == true) {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    vibrator.vibrate(android.os.VibrationEffect.createOneShot(35L, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    vibrator.vibrate(35L)
                }
            }
        }
    }

    fun copyToClipboard(side: PaneSide, explicitTargets: List<TreeNodeItem>? = null) {
        val targets = explicitTargets?.takeIf { it.isNotEmpty() } ?: getActionTargets(side)
        if (targets.isEmpty()) {
            _snackbar.tryEmit("Select files or folders first")
            return
        }
        _clipboardItems.value = targets.map { it.nodeRef to it.name }
        _snackbar.tryEmit("Copied ${targets.size} item(s) to clipboard")
    }

    fun pasteFromClipboard(targetSide: PaneSide) {
        val items = _clipboardItems.value
        if (items.isEmpty()) {
            _snackbar.tryEmit("Clipboard is empty")
            return
        }
        val destDir = getPaneState(targetSide).currentRootRef
        val canPasteDest = destDir is NodeRef.LocalFile || destDir is NodeRef.SafDoc ||
            destDir is NodeRef.CloudAccountRoot || (destDir is NodeRef.CloudItem && destDir.isDirectory)
        if (!canPasteDest) {
            _snackbar.tryEmit("Open a writable folder to paste into")
            return
        }
        viewModelScope.launch {
            var success = 0
            items.forEachIndexed { idx, (ref, name) ->
                _operationProgress.value = FileOperationProgress(
                    title = "Pasting from clipboard",
                    currentItem = name,
                    completedCount = idx,
                    totalCount = items.size
                )
                val ok = withContext(Dispatchers.IO) {
                    ops.copyNodeTo(ref, destDir, name)
                }
                if (ok) success++
            }
            _operationProgress.value = null
            if (success > 0) {
                _clipboardItems.value = emptyList()
                vibrateSuccess()
                refreshSearchCacheForFolders(destDir, recursive = true)
            }
            refreshPane(targetSide)
            _snackbar.tryEmit("Pasted $success of ${items.size} item(s)")
        }
    }

    fun clearClipboard() {
        _clipboardItems.value = emptyList()
    }

    fun resolveOppositeCopyDestination(fromSide: PaneSide): Pair<NodeRef, String>? {
        val destPane = getPaneState(fromSide.opposite())
        val destDir = destPane.currentRootRef
        val isWritableDest = destDir is NodeRef.LocalFile || destDir is NodeRef.SafDoc ||
            destDir is NodeRef.CloudAccountRoot || (destDir is NodeRef.CloudItem && destDir.isDirectory)
        if (!isWritableDest) {
            return null
        }
        val displayPath = when (destDir) {
            is NodeRef.LocalFile -> destDir.path
            is NodeRef.SafDoc -> destPane.currentPathLabel.ifBlank { destDir.displayName }
            is NodeRef.CloudAccountRoot -> engine.resolveDisplayName(destDir)
            is NodeRef.CloudItem -> "${destDir.provider.displayName}: ${destDir.displayName}"
            else -> destPane.currentPathLabel
        }
        return destDir to displayPath
    }

    fun copyOrMoveToOpposite(
        fromSide: PaneSide,
        isMove: Boolean,
        targetsOverride: List<TreeNodeItem>? = null,
        customSingleName: String? = null
    ) {
        val targets = targetsOverride?.takeIf { it.isNotEmpty() } ?: getActionTargets(fromSide)
        if (targets.isEmpty()) {
            _snackbar.tryEmit("Select files or folders first")
            return
        }
        val destPane = getPaneState(fromSide.opposite())
        val destDir = destPane.currentRootRef
        val isWritableDest = destDir is NodeRef.LocalFile || destDir is NodeRef.SafDoc ||
            destDir is NodeRef.CloudAccountRoot || (destDir is NodeRef.CloudItem && destDir.isDirectory)
        if (!isWritableDest) {
            _snackbar.tryEmit("Open a writable folder in the ${fromSide.opposite().name.lowercase()} pane first")
            return
        }
        viewModelScope.launch {
            var success = 0
            targets.forEachIndexed { idx, item ->
                val targetName = if (targets.size == 1 && !customSingleName.isNullOrBlank()) {
                    customSingleName.trim()
                } else {
                    item.name
                }
                _operationProgress.value = FileOperationProgress(
                    title = if (isMove) "Moving items" else "Copying items",
                    currentItem = targetName,
                    completedCount = idx,
                    totalCount = targets.size
                )
                val ok = withContext(Dispatchers.IO) {
                    val copied = ops.copyNodeTo(item.nodeRef, destDir, targetName)
                    if (copied && isMove && item.canDelete) {
                        ops.deleteNode(item.nodeRef, useRecycleBin = false)
                    }
                    copied
                }
                if (ok) success++
            }
            _operationProgress.value = null
            if (success > 0) {
                vibrateSuccess()
                if (isMove) {
                    removeSearchCacheEntries(targets.map { it.nodeRef })
                }
                refreshSearchCacheForFolders(destDir, getPaneState(fromSide).currentRootRef, recursive = true)
            }
            clearSelection(fromSide)
            refreshPane(fromSide)
            refreshPane(fromSide.opposite())
            _snackbar.tryEmit("${if (isMove) "Moved" else "Copied"} $success of ${targets.size} item(s)")
        }
    }

    fun createFolder(side: PaneSide, name: String, targetParentRef: NodeRef? = null) {
        val root = targetParentRef ?: getPaneState(side).currentRootRef
        viewModelScope.launch(Dispatchers.IO) {
            val ok = ops.createDirectory(root, name)
            withContext(Dispatchers.Main) {
                if (ok) {
                    refreshSearchCacheForFolders(root, recursive = false)
                    refreshPane(side)
                    _snackbar.tryEmit("Created folder \"$name\"")
                } else {
                    _snackbar.tryEmit("Cannot create folder here")
                }
            }
        }
    }

    fun createNewFile(side: PaneSide, name: String, targetParentRef: NodeRef? = null) {
        val root = targetParentRef ?: getPaneState(side).currentRootRef
        val clean = name.trim()
        if (clean.isEmpty()) return
        val lower = clean.lowercase(Locale.US)
        viewModelScope.launch(Dispatchers.IO) {
            val created: NodeRef? = when {
                lower.endsWith(".docx") -> {
                    val starter = OfficePdfExporter.createStarterWordDoc(clean)
                    ops.createBinaryFile(root, clean) { out ->
                        OfficeDocumentWriter.writeDocument(starter, out)
                    }
                }
                lower.endsWith(".xlsx") -> {
                    val starter = OfficePdfExporter.createStarterExcelDoc(clean)
                    ops.createBinaryFile(root, clean) { out ->
                        OfficeDocumentWriter.writeDocument(starter, out)
                    }
                }
                lower.endsWith(".pptx") -> {
                    val starter = OfficePdfExporter.createStarterPowerPointDoc(clean)
                    ops.createBinaryFile(root, clean) { out ->
                        OfficeDocumentWriter.writeDocument(starter, out)
                    }
                }
                lower.endsWith(".pdf") -> {
                    ops.createBinaryFile(root, clean) { out ->
                        val tmp = File(context.cacheDir, "starter_${System.nanoTime()}.pdf")
                        try {
                            OfficePdfExporter.writeBlankPdf(tmp, title = clean)
                            tmp.inputStream().use { inp -> inp.copyTo(out) }
                        } finally {
                            tmp.delete()
                        }
                    }
                }
                else -> ops.createTextFile(root, clean, "")
            }
            withContext(Dispatchers.Main) {
                if (created != null) {
                    refreshSearchCacheForFolders(root, recursive = false)
                    refreshPane(side)
                    val mime = Formatters.guessMimeType(clean)
                    _activeTool.value = when {
                        lower.endsWith(".pdf") -> ToolOverlay.PdfViewer(clean, created, openInEditMode = true)
                        lower.endsWith(".docx") || lower.endsWith(".xlsx") || lower.endsWith(".pptx") ->
                            ToolOverlay.OfficeViewer(clean, created, mime, openInEditMode = true)
                        else -> ToolOverlay.TextEditor(clean, created, readOnly = false)
                    }
                } else {
                    _snackbar.tryEmit("Cannot create file here (check name or folder permissions)")
                }
            }
        }
    }

    fun showOnOppositePane(fromSide: PaneSide, item: TreeNodeItem) {
        val opp = fromSide.opposite()
        val targetRef = when (val ref = item.nodeRef) {
            is NodeRef.LocalFile -> if (item.isArchive) NodeRef.ZipArchive(ref, "", true) else ref
            is NodeRef.SafDoc -> if (item.isArchive) NodeRef.ZipArchive(ref, "", true) else ref
            is NodeRef.ZipArchive,
            is NodeRef.RecentFiles,
            is NodeRef.ShowSection,
            is NodeRef.BookmarksFolder,
            is NodeRef.MediaHub,
            is NodeRef.MediaCategory,
            is NodeRef.CloudAccountRoot -> ref
            is NodeRef.CloudItem -> if (ref.isDirectory) ref else return
            else -> return
        }
        navigateInto(opp, item.name, targetRef)
        _snackbar.tryEmit("Opened \"${item.name}\" on ${opp.name.lowercase()} pane")
    }

    fun duplicateNode(side: PaneSide, item: TreeNodeItem) {
        val paneRoot = getPaneState(side).currentRootRef
        viewModelScope.launch {
            _operationProgress.value = FileOperationProgress("Duplicating", item.name, 0, 1)
            val ok = withContext(Dispatchers.IO) {
                ops.duplicateNode(item.nodeRef, paneRoot)
            }
            _operationProgress.value = null
            if (ok) {
                refreshSearchCacheForFolders(paneRoot, recursive = item.isDirectory)
                refreshPane(side)
                _snackbar.tryEmit("Duplicated \"${item.name}\"")
            } else {
                _snackbar.tryEmit("Cannot duplicate \"${item.name}\"")
            }
        }
    }

    fun playNode(side: PaneSide, item: TreeNodeItem) {
        if (!item.isDirectory) {
            openFileViewer(item)
            return
        }
        val currentPrefs = prefs.value
        viewModelScope.launch {
            val mediaMatch = withContext(Dispatchers.IO) {
                val children = engine.listChildrenForRef(
                    ref = item.nodeRef,
                    prefs = currentPrefs,
                    sortBy = SortBy.NAME,
                    sortAscending = true,
                    filterQuery = ""
                )
                val direct = children.firstOrNull { child ->
                    !child.isDirectory && (
                        Formatters.isAudioName(child.name, child.mimeType) ||
                            Formatters.isVideoName(child.name, child.mimeType) ||
                            Formatters.isImageName(child.name, child.mimeType)
                        )
                }
                if (direct != null) {
                    direct to children
                } else {
                    val nested = children.filter { it.isDirectory }.firstNotNullOfOrNull { subDir ->
                        val subChildren = engine.listChildrenForRef(
                            ref = subDir.nodeRef,
                            prefs = currentPrefs,
                            sortBy = SortBy.NAME,
                            sortAscending = true,
                            filterQuery = ""
                        )
                        val found = subChildren.firstOrNull { child ->
                            !child.isDirectory && (
                                Formatters.isAudioName(child.name, child.mimeType) ||
                                    Formatters.isVideoName(child.name, child.mimeType) ||
                                    Formatters.isImageName(child.name, child.mimeType)
                                )
                        }
                        found?.let { it to subChildren }
                    }
                    nested
                }
            }
            if (mediaMatch == null) {
                _snackbar.tryEmit("No playable media found in \"${item.name}\"")
                return@launch
            }
            val (firstMedia, siblings) = mediaMatch
            when {
                Formatters.isAudioName(firstMedia.name, firstMedia.mimeType) -> {
                    playAudio(firstMedia.name, firstMedia.nodeRef)
                }
                Formatters.isVideoName(firstMedia.name, firstMedia.mimeType) -> {
                    _activeTool.value = ToolOverlay.VideoPlayer(firstMedia.name, firstMedia.nodeRef)
                }
                Formatters.isImageName(firstMedia.name, firstMedia.mimeType) -> {
                    val imageRefs = siblings
                        .filter { !it.isDirectory && Formatters.isImageName(it.name, it.mimeType) }
                        .map { it.nodeRef }
                        .ifEmpty { listOf(firstMedia.nodeRef) }
                    _activeTool.value = ToolOverlay.ImageViewer(firstMedia.name, firstMedia.nodeRef, imageRefs)
                }
                else -> openFileViewer(firstMedia)
            }
        }
    }

    fun renameNode(side: PaneSide, item: TreeNodeItem, newName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = ops.renameNode(item.nodeRef, newName)
            withContext(Dispatchers.Main) {
                if (ok) {
                    removeSearchCacheEntries(listOf(item.nodeRef))
                    refreshSearchCacheForFolders(getPaneState(side).currentRootRef, recursive = item.isDirectory)
                    refreshPane(side)
                    _snackbar.tryEmit("Renamed to \"$newName\"")
                } else {
                    _snackbar.tryEmit("Rename failed")
                }
            }
        }
    }

    fun batchRename(
        side: PaneSide,
        items: List<TreeNodeItem>,
        prefix: String,
        suffix: String,
        findText: String,
        replaceText: String,
        useNumbering: Boolean,
        startNumber: Int
    ) {
        viewModelScope.launch {
            var count = 0
            withContext(Dispatchers.IO) {
                items.forEachIndexed { idx, item ->
                    val ext = if (!item.isDirectory && item.name.contains('.')) {
                        "." + item.name.substringAfterLast('.')
                    } else ""
                    val base = if (ext.isNotEmpty()) item.name.removeSuffix(ext) else item.name
                    val replaced = if (findText.isNotEmpty()) base.replace(findText, replaceText) else base
                    val numStr = if (useNumbering) String.format(Locale.US, "_%02d", startNumber + idx) else ""
                    val finalName = "$prefix$replaced$suffix$numStr$ext"
                    if (finalName != item.name && ops.renameNode(item.nodeRef, finalName)) {
                        count++
                    }
                }
            }
            if (count > 0) {
                removeSearchCacheEntries(items.map { it.nodeRef })
                refreshSearchCacheForFolders(getPaneState(side).currentRootRef, recursive = items.any { it.isDirectory })
            }
            clearSelection(side)
            refreshPane(side)
            _activeTool.value = null
            _snackbar.tryEmit("Renamed $count item(s)")
        }
    }

    fun deleteItems(
        side: PaneSide,
        items: List<TreeNodeItem>,
        useRecycleBinOverride: Boolean? = null
    ) {
        if (items.isEmpty()) return
        val useTrash = useRecycleBinOverride ?: prefs.value.useRecycleBin
        viewModelScope.launch {
            var count = 0
            items.forEachIndexed { idx, item ->
                val ref = item.nodeRef
                if (ref is NodeRef.RemoteServerRef) {
                    networkServersRepo.deleteServer(ref.serverId)
                    count++
                    return@forEachIndexed
                }
                if (ref is NodeRef.CloudAccountRoot) {
                    cloudStorageClient.invalidateAccount(ref.accountId)
                    cloudAccountsRepo.removeAccount(ref.accountId)
                    count++
                    return@forEachIndexed
                }
                _operationProgress.value = FileOperationProgress(
                    title = if (useTrash) "Moving to Recycle Bin" else "Deleting permanently",
                    currentItem = item.name,
                    completedCount = idx,
                    totalCount = items.size
                )
                val ok = withContext(Dispatchers.IO) {
                    ops.deleteNode(ref, useTrash)
                }
                if (ok) count++
            }
            _operationProgress.value = null
            if (count > 0) {
                vibrateSuccess()
                removeSearchCacheEntries(items.map { it.nodeRef })
                refreshSearchCacheForFolders(getPaneState(side).currentRootRef, recursive = false)
            }
            clearSelection(side)
            refreshPane(side)
            _snackbar.tryEmit("Removed $count item(s)")
        }
    }

    fun toggleHideNode(side: PaneSide, item: TreeNodeItem) {
        viewModelScope.launch {
            val wasHidden = item.isHidden || item.name.startsWith(".")
            val (ok, newName) = withContext(Dispatchers.IO) {
                if (wasHidden) ops.unhideNode(item.nodeRef) else ops.hideNode(item.nodeRef)
            }
            if (ok && newName != null) {
                removeSearchCacheEntries(listOf(item.nodeRef))
                refreshSearchCacheForFolders(getPaneState(side).currentRootRef, recursive = item.isDirectory)
                refreshPane(PaneSide.LEFT)
                refreshPane(PaneSide.RIGHT)
                val msg = if (wasHidden) {
                    "Unhid \"$newName\""
                } else if (!prefs.value.showHiddenFiles) {
                    "Hidden \"${item.name}\" (toggle 'Show hidden' to view)"
                } else {
                    "Hidden as \"$newName\""
                }
                _snackbar.tryEmit(msg)
            } else {
                _snackbar.tryEmit(if (wasHidden) "Unable to unhide \"${item.name}\"" else "Unable to hide \"${item.name}\"")
            }
        }
    }

    fun startWifiServer(rootOrFile: File, port: Int, security: WifiSecurityConfig) {
        _wifiSecurityConfig.value = security
        wifiServer.start(rootOrFile, port, security)
    }

    fun toggleWifiServerQuick() {
        if (wifiServer.state.value.isRunning) {
            wifiServer.stop()
            _snackbar.tryEmit("Wi-Fi server stopped")
        } else {
            val root = engine.getPrimarySharedStorageDir()
            wifiServer.start(root, wifiServer.state.value.port, _wifiSecurityConfig.value)
            _snackbar.tryEmit("Starting protected Wi-Fi server...")
        }
    }

    fun shareNodeOverWifi(item: TreeNodeItem) {
        val local = item.nodeRef as? NodeRef.LocalFile ?: run {
            _snackbar.tryEmit("Copy item to local storage to share over Wi-Fi")
            return
        }
        val target = File(local.path)
        if (!target.exists()) {
            _snackbar.tryEmit("Target not accessible")
            return
        }
        wifiServer.start(target, wifiServer.state.value.port, _wifiSecurityConfig.value)
        _activeTool.value = ToolOverlay.WifiShare(initialTargetPath = target.absolutePath)
    }

    fun rotateWifiPasscode() {
        val nextPin = wifiServer.rotatePasscode()
        _wifiSecurityConfig.update { it.copy(requireAuth = true, passcode = nextPin) }
        _snackbar.tryEmit("New Wi-Fi PIN generated; previous sessions signed out")
    }

    fun setWifiReadOnly(enabled: Boolean) {
        _wifiSecurityConfig.update { it.copy(readOnly = enabled) }
        wifiServer.setReadOnly(enabled)
    }

    fun setWifiRequireApproval(enabled: Boolean) {
        _wifiSecurityConfig.update { it.copy(requireApproval = enabled) }
        wifiServer.setRequireApproval(enabled)
    }

    fun approveWifiClient(ip: String) {
        wifiServer.approveClient(ip)
        _snackbar.tryEmit("Approved $ip")
    }

    fun blockWifiClient(ip: String) {
        wifiServer.blockClient(ip)
        _snackbar.tryEmit("Blocked $ip")
    }

    fun unblockWifiClient(ip: String) {
        wifiServer.unblockClient(ip)
        _snackbar.tryEmit("Unblocked $ip")
    }

    fun revokeWifiSessions() {
        wifiServer.revokeAllSessions()
        _snackbar.tryEmit("Disconnected all active Wi-Fi sessions")
    }

    fun extendWifiAutoStop(extraMinutes: Int = 15) {
        wifiServer.extendAutoStop(extraMinutes)
        _snackbar.tryEmit("Extended Wi-Fi server timer by ${extraMinutes}m")
    }

    fun startSlideshow(side: PaneSide, item: TreeNodeItem) {
        val currentPrefs = prefs.value
        viewModelScope.launch {
            val images = withContext(Dispatchers.IO) {
                if (item.isDirectory) {
                    engine.listChildrenForRef(item.nodeRef, currentPrefs, SortBy.NAME, true, "")
                        .filter { !it.isDirectory && Formatters.isImageName(it.name, it.mimeType) }
                        .map { it.nodeRef }
                } else {
                    getPaneState(side).items
                        .filter { !it.isDirectory && Formatters.isImageName(it.name, it.mimeType) }
                        .map { it.nodeRef }
                        .ifEmpty { listOf(item.nodeRef) }
                }
            }
            if (images.isEmpty()) {
                _snackbar.tryEmit("No images found for slideshow in \"${item.name}\"")
                return@launch
            }
            val initial = if (item.isDirectory) images.first() else item.nodeRef
            _activeTool.value = ToolOverlay.ImageViewer(
                title = engine.resolveDisplayName(initial),
                currentRef = initial,
                siblingImages = images,
                autoSlideshow = true
            )
        }
    }

    fun addHomeShortcut(item: TreeNodeItem) {
        // Also pin to Favorites for quick in-app access
        addBookmark(item)
        if (ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                putExtra("shortcut_target_id", item.nodeRef.stableId)
                putExtra("shortcut_title", item.name)
                putExtra("shortcut_is_dir", item.isDirectory)
                putExtra("shortcut_mime_type", item.mimeType)
                when (val ref = item.nodeRef) {
                    is NodeRef.LocalFile -> {
                        putExtra("shortcut_target_type", "local")
                        putExtra("shortcut_target_path", ref.path)
                    }
                    is NodeRef.SafDoc -> {
                        putExtra("shortcut_target_type", "saf")
                        putExtra("shortcut_tree_uri", ref.treeUri)
                        putExtra("shortcut_doc_id", ref.documentId)
                    }
                    is NodeRef.MediaItem -> {
                        putExtra("shortcut_target_type", "media")
                        putExtra("shortcut_target_path", ref.contentUri)
                    }
                    else -> Unit
                }
            }
            val shortcut = ShortcutInfoCompat.Builder(context, "xplorer_${item.nodeRef.stableId.hashCode()}")
                .setShortLabel(item.name.take(24))
                .setLongLabel(item.name)
                .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
                .setIntent(launchIntent)
                .build()
            runCatching {
                ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
                _snackbar.tryEmit("Shortcut requested for \"${item.name}\"")
            }
        }
    }

    fun handleShortcutIntent(intent: Intent?) {
        if (intent == null) return
        val dataUri = intent.data
        if (dataUri != null &&
            dataUri.scheme == CloudOAuthHelper.CALLBACK_SCHEME &&
            dataUri.host == CloudOAuthHelper.CALLBACK_HOST
        ) {
            handleOAuthCallbackUri(dataUri)
            return
        }
        val type = intent.getStringExtra("shortcut_target_type")
        if (type == null) {
            // Handle "Open with Ex.plorer" intents from other apps (ACTION_VIEW / ACTION_EDIT)
            val action = intent.action
            val launchedFromHistory = (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
            val alreadyHandled = intent.getBooleanExtra("xplorer_external_handled", false)
            if (!launchedFromHistory &&
                !alreadyHandled &&
                dataUri != null &&
                (action == Intent.ACTION_VIEW || action == Intent.ACTION_EDIT) &&
                (dataUri.scheme.equals("content", ignoreCase = true) || dataUri.scheme.equals("file", ignoreCase = true))
            ) {
                intent.putExtra("xplorer_external_handled", true)
                openExternalFileUri(dataUri, intent.type)
            }
            return
        }
        val title = intent.getStringExtra("shortcut_title").orEmpty()
        val isDir = intent.getBooleanExtra("shortcut_is_dir", false)
        val mime = intent.getStringExtra("shortcut_mime_type").orEmpty()
        val side = _activePane.value
        when (type) {
            "local" -> {
                val path = intent.getStringExtra("shortcut_target_path") ?: return
                val f = File(path)
                if (!f.exists()) {
                    _snackbar.tryEmit("Shortcut target no longer exists")
                    return
                }
                if (f.isDirectory) {
                    navigateInto(side, title.ifBlank { f.name }, NodeRef.LocalFile(f.absolutePath))
                } else {
                    openLocalFileDirectly(f)
                }
            }
            "saf" -> {
                val treeUri = intent.getStringExtra("shortcut_tree_uri") ?: return
                val docId = intent.getStringExtra("shortcut_doc_id") ?: return
                val ref = NodeRef.SafDoc(treeUri, docId, title, isDir, mime)
                if (isDir) {
                    navigateInto(side, title.ifBlank { "Linked folder" }, ref)
                } else {
                    openHistoryEntry(
                        side,
                        HistoryEntry(
                            id = "shortcut_$docId",
                            title = title,
                            subtitle = "Shortcut",
                            timestamp = System.currentTimeMillis(),
                            isDirectory = false,
                            refType = HistoryRefType.SAF,
                            pathOrUri = treeUri,
                            treeUri = treeUri,
                            documentId = docId,
                            mimeType = mime
                        )
                    )
                }
            }
            "media" -> {
                val uri = intent.getStringExtra("shortcut_target_path") ?: return
                openHistoryEntry(
                    side,
                    HistoryEntry(
                        id = "shortcut_$uri",
                        title = title,
                        subtitle = "Shortcut",
                        timestamp = System.currentTimeMillis(),
                        isDirectory = false,
                        refType = HistoryRefType.MEDIA,
                        pathOrUri = uri,
                        mimeType = mime
                    )
                )
            }
        }
    }

    /**
     * Opens a file or folder sent to Ex.plorer from another app via "Open with Ex.plorer".
     * Supports both `file://` paths and `content://` URIs (Gmail, WhatsApp, Files, Chrome, Drive, etc.).
     */
    private fun openExternalFileUri(uri: Uri, intentMimeType: String?) {
        val side = _activePane.value
        if (uri.scheme.equals("file", ignoreCase = true)) {
            val path = uri.path
            if (path.isNullOrBlank()) {
                _snackbar.tryEmit("Unable to open external file")
                return
            }
            val file = File(path)
            if (!file.exists() || !file.canRead()) {
                _snackbar.tryEmit("Cannot access file: ${file.name}")
                return
            }
            if (file.isDirectory) {
                navigateInto(side, file.name.ifBlank { file.absolutePath }, NodeRef.LocalFile(file.absolutePath))
            } else if (Formatters.isArchiveName(file.name, openApkAsZip = prefs.value.openApkAsZip)) {
                navigateInto(side, file.name, NodeRef.ZipArchive(NodeRef.LocalFile(file.absolutePath), "", true))
            } else {
                openLocalFileDirectly(file, side = side)
            }
            return
        }

        // content:// URI — resolve metadata and stage to cache (for <= 250 MB) so all viewers,
        // archive browsers, APK installer, editors, and Print work reliably after URI grant ends.
        viewModelScope.launch {
            val resolved = withContext(Dispatchers.IO) {
                runCatching {
                    var displayName = ""
                    var sizeBytes = -1L
                    runCatching {
                        context.contentResolver.query(
                            uri,
                            arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE),
                            null,
                            null,
                            null
                        )?.use { cursor ->
                            if (cursor.moveToFirst()) {
                                val nameIdx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                                val sizeIdx = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                                if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                                    displayName = cursor.getString(nameIdx).orEmpty().trim()
                                }
                                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                                    sizeBytes = cursor.getLong(sizeIdx)
                                }
                            }
                        }
                    }

                    if (displayName.isBlank()) {
                        displayName = uri.lastPathSegment
                            ?.substringAfterLast('/')
                            ?.substringAfterLast(':')
                            ?.trim()
                            .orEmpty()
                            .ifBlank { "shared_file" }
                    }

                    val rawMime = intentMimeType
                        ?.takeIf { it.isNotBlank() && it != "*/*" && it != "application/octet-stream" }
                        ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()
                            ?.takeIf { it.isNotBlank() && it != "*/*" }
                        ?: Formatters.guessMimeType(displayName)

                    // Append inferred extension if displayName has none so viewers detect format cleanly
                    if (!displayName.contains('.')) {
                        val inferredExt = inferExtensionFromMime(rawMime)
                        if (inferredExt.isNotBlank()) {
                            displayName = "$displayName.$inferredExt"
                        }
                    }

                    val finalMime = if (rawMime == "application/octet-stream" || rawMime == "*/*") {
                        Formatters.guessMimeType(displayName)
                    } else {
                        rawMime
                    }

                    val maxStageBytes = 250L * 1024L * 1024L
                    val canStageToCache = sizeBytes in 0L..maxStageBytes || sizeBytes < 0L
                    if (canStageToCache) {
                        val stageDir = File(context.cacheDir, "external_open").apply { mkdirs() }
                        // Clean up staged external files older than 24 hours
                        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
                        stageDir.listFiles()?.forEach { old ->
                            if (old.isFile && old.lastModified() < cutoff) runCatching { old.delete() }
                        }
                        val safeName = displayName.replace(Regex("[/\\\\:*?\"<>|]"), "_").take(120)
                            .ifBlank { "external_file" }
                        val stagedFile = File(stageDir, "${System.currentTimeMillis()}_$safeName")
                        val copiedBytes = context.contentResolver.openInputStream(uri)?.use { input ->
                            stagedFile.outputStream().use { out ->
                                val buf = ByteArray(32 * 1024)
                                var total = 0L
                                while (true) {
                                    val n = input.read(buf)
                                    if (n <= 0) break
                                    total += n
                                    if (total > maxStageBytes) {
                                        return@use -1L
                                    }
                                    out.write(buf, 0, n)
                                }
                                total
                            }
                        } ?: -2L

                        if (copiedBytes >= 0L && stagedFile.exists()) {
                            return@runCatching Triple(
                                displayName,
                                finalMime,
                                NodeRef.LocalFile(stagedFile.absolutePath) as NodeRef
                            )
                        } else {
                            runCatching { stagedFile.delete() }
                        }
                    }

                    Triple(
                        displayName,
                        finalMime,
                        NodeRef.MediaItem(
                            contentUri = uri.toString(),
                            displayName = displayName,
                            sizeBytes = sizeBytes.coerceAtLeast(0L),
                            lastModified = System.currentTimeMillis(),
                            mimeType = finalMime
                        ) as NodeRef
                    )
                }
            }

            resolved.onSuccess { (displayName, finalMime, nodeRef) ->
                if (Formatters.isArchiveName(displayName, openApkAsZip = prefs.value.openApkAsZip) &&
                    nodeRef is NodeRef.LocalFile
                ) {
                    navigateInto(side, displayName, NodeRef.ZipArchive(nodeRef, "", true))
                } else {
                    val item = TreeNodeItem(
                        id = nodeRef.stableId,
                        name = displayName,
                        subtitle = "Opened from external app",
                        depth = 0,
                        hasVerticalGuides = emptyList(),
                        isLastChild = false,
                        isDirectory = false,
                        isArchive = Formatters.isArchiveName(displayName, openApkAsZip = prefs.value.openApkAsZip),
                        isExpandable = false,
                        isExpanded = false,
                        isSelected = false,
                        isHidden = false,
                        sizeBytes = (nodeRef as? NodeRef.LocalFile)?.let { File(it.path).length() }
                            ?: (nodeRef as? NodeRef.MediaItem)?.sizeBytes ?: 0L,
                        lastModified = System.currentTimeMillis(),
                        mimeType = finalMime,
                        iconType = Formatters.classifyFileIcon(displayName, false, finalMime),
                        nodeRef = nodeRef
                    )
                    openFileViewer(item, side = side, syncPane = false)
                }
            }.onFailure { err ->
                _snackbar.tryEmit(err.message ?: "Unable to open external file")
            }
        }
    }

    private fun inferExtensionFromMime(mime: String): String {
        val lower = mime.lowercase(Locale.ROOT)
        return when (lower) {
            "application/pdf" -> "pdf"
            "application/msword" -> "doc"
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
            "application/vnd.ms-excel" -> "xls"
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
            "application/vnd.ms-powerpoint" -> "ppt"
            "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> "pptx"
            "application/rtf", "text/rtf" -> "rtf"
            "text/plain" -> "txt"
            "text/markdown" -> "md"
            "text/html" -> "html"
            "text/csv" -> "csv"
            "application/json" -> "json"
            "application/xml", "text/xml" -> "xml"
            "application/zip" -> "zip"
            "application/vnd.rar", "application/x-rar-compressed" -> "rar"
            "application/x-7z-compressed" -> "7z"
            "application/vnd.android.package-archive" -> "apk"
            else -> runCatching {
                android.webkit.MimeTypeMap.getSingleton()?.getExtensionFromMimeType(lower)
            }.getOrNull().orEmpty()
        }
    }

    fun printDocumentNode(activityContext: android.content.Context, item: TreeNodeItem) {
        viewModelScope.launch {
            val res = com.example.data.DocumentPrintHelper.printDocumentNode(
                context = activityContext,
                engine = engine,
                ops = ops,
                title = item.name,
                nodeRef = item.nodeRef,
                mimeType = item.mimeType
            )
            res.onFailure { err ->
                _snackbar.tryEmit(err.message ?: "Unable to print ${item.name}")
            }
        }
    }

    fun saveNetworkServer(server: SavedNetworkServer) {
        networkServersRepo.upsertServer(server)
        _snackbar.tryEmit("Saved ${server.label.ifBlank { server.host }}")
    }

    fun deleteNetworkServer(id: String) {
        networkServersRepo.deleteServer(id)
        _snackbar.tryEmit("Removed server")
    }

    // ==================== CLOUD STORAGE ACCOUNTS ====================

    fun saveCloudOAuthCredentials(provider: CloudProvider, clientId: String, clientSecret: String = "") {
        val cleanId = clientId.trim()
        val validationError = CloudOAuthHelper.validateClientId(provider, cleanId)
        if (validationError != null) {
            _cloudError.value = validationError
            _snackbar.tryEmit(validationError)
            return
        }
        cloudAccountsRepo.saveCustomOAuthCredentials(provider, cleanId, clientSecret.trim())
        _cloudError.value = null
        _snackbar.tryEmit("Saved OAuth Client ID for ${provider.displayName}")
    }

    fun clearCloudError() {
        _cloudError.value = null
    }

    fun clearCloudOAuthCredentials(provider: CloudProvider) {
        cloudAccountsRepo.clearCustomOAuthCredentials(provider)
        _cloudError.value = null
        _snackbar.tryEmit("Cleared custom OAuth credentials for ${provider.displayName}")
    }

    fun startCloudOAuth(
        provider: CloudProvider,
        useEuRegion: Boolean = false,
        loginHint: String? = null
    ): String? {
        _cloudError.value = null
        val customCreds = cloudAccountsRepo.getCustomOAuthCredentials(provider)
        val validationError = CloudOAuthHelper.getClientIdValidationMessage(provider, customCreds)
        if (validationError != null) {
            val msg = if (provider == CloudProvider.GOOGLE_DRIVE) {
                "$validationError Enter a valid Google Cloud Desktop OAuth Client ID below or tap 'Connect via Installed Drive App' for instant access."
            } else {
                "$validationError Enter a valid Client ID below or link via the installed app."
            }
            _cloudError.value = msg
            _snackbar.tryEmit(msg)
            return null
        }

        val resolvedClientId = CloudOAuthHelper.getClientId(provider, customCreds)
        val resolvedClientSecret = CloudOAuthHelper.getClientSecret(provider, customCreds)

        oauthLoopbackServer?.stop()
        oauthLoopbackServer = null

        val redirectUri = if (provider == CloudProvider.GOOGLE_DRIVE) {
            val server = runCatching {
                CloudOAuthLoopbackServer { callbackUri ->
                    viewModelScope.launch {
                        handleOAuthCallbackUri(callbackUri)
                    }
                }.also { it.start() }
            }.getOrElse { err ->
                val msg = "Unable to start local OAuth callback listener: ${err.message ?: "port unavailable"}"
                _cloudError.value = msg
                _snackbar.tryEmit(msg)
                return null
            }
            oauthLoopbackServer = server
            server.redirectUri
        } else {
            CloudOAuthHelper.REDIRECT_URI
        }

        val useImplicitToken = provider == CloudProvider.GOOGLE_DRIVE && resolvedClientSecret.isBlank()
        val session = cloudAccountsRepo.createPendingOAuthSession(
            provider = provider,
            useEuRegion = useEuRegion,
            redirectUri = redirectUri,
            clientId = resolvedClientId,
            clientSecret = resolvedClientSecret
        )
        return runCatching {
            CloudOAuthHelper.buildAuthorizationUrl(
                provider = provider,
                state = session.state,
                codeVerifier = session.codeVerifier,
                useEuRegion = useEuRegion,
                clientIdOverride = resolvedClientId,
                redirectUri = redirectUri,
                useImplicitToken = useImplicitToken,
                loginHint = loginHint
            )
        }.onFailure { err ->
            oauthLoopbackServer?.stop()
            oauthLoopbackServer = null
            _cloudError.value = err.message ?: "Unable to start OAuth sign-in"
        }.getOrNull()
    }

    fun handleOAuthCallbackUri(uri: Uri) {
        // Loopback HTML page navigates to com.ex.plorer://oauth2callback?loopback=1 solely to return
        // focus to Ex.plorer after the local loopback server already handed off code/token & state.
        if (uri.getQueryParameter("done") == "1" || uri.getQueryParameter("loopback") == "1") {
            return
        }
        oauthLoopbackServer?.stop()
        oauthLoopbackServer = null

        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            cloudAccountsRepo.clearPendingOAuthSession()
            val desc = uri.getQueryParameter("error_description").orEmpty().ifBlank { error }
            _cloudError.value = "Sign-in cancelled or denied: $desc"
            _snackbar.tryEmit("Cloud sign-in cancelled")
            return
        }
        val code = uri.getQueryParameter("code").orEmpty()
        val directAccessToken = uri.getQueryParameter("access_token").orEmpty()
        val expiresInSec = uri.getQueryParameter("expires_in")?.toLongOrNull() ?: 3600L
        val state = uri.getQueryParameter("state").orEmpty()
        val session = cloudAccountsRepo.consumePendingOAuthSession(state)
        if (session == null || (code.isBlank() && directAccessToken.isBlank())) {
            _cloudError.value = "OAuth session expired or invalid state — please try signing in again."
            _snackbar.tryEmit("OAuth verification failed")
            return
        }
        viewModelScope.launch {
            _cloudConnecting.value = true
            _cloudError.value = null
            val res = withContext(Dispatchers.IO) {
                if (directAccessToken.isNotBlank()) {
                    CloudOAuthHelper.completeDirectTokenLogin(
                        provider = session.provider,
                        accessToken = directAccessToken,
                        expiresInSec = expiresInSec,
                        useEuRegion = session.useEuRegion
                    )
                } else {
                    CloudOAuthHelper.exchangeAuthorizationCode(
                        provider = session.provider,
                        code = code,
                        codeVerifier = session.codeVerifier,
                        useEuRegion = session.useEuRegion,
                        redirectUri = session.redirectUri,
                        clientIdOverride = session.clientId.takeIf { it.isNotBlank() },
                        clientSecret = session.clientSecret
                    )
                }
            }
            _cloudConnecting.value = false
            res.onSuccess { account ->
                cloudAccountsRepo.upsertAccount(account)
                _snackbar.tryEmit("Connected ${account.labelInTree}")
                browseCloudAccountInTree(account.id)
            }.onFailure { err ->
                val msg = err.message ?: "Unable to complete ${session.provider.displayName} login"
                _cloudError.value = msg
                _snackbar.tryEmit(msg)
            }
        }
    }

    fun connectWebDavCloud(
        provider: CloudProvider,
        displayName: String,
        rawUrl: String,
        username: String,
        password: String,
        allowLocalHttp: Boolean
    ) {
        viewModelScope.launch {
            _cloudConnecting.value = true
            _cloudError.value = null
            val validated = CloudOAuthHelper.validateWebDavUrl(rawUrl, allowLocalHttp)
            val cleanUrl = validated.getOrElse { err ->
                _cloudConnecting.value = false
                _cloudError.value = err.message ?: "Invalid WebDAV URL"
                return@launch
            }
            val testRes = withContext(Dispatchers.IO) {
                cloudStorageClient.testWebDavConnection(cleanUrl, username, password, allowLocalHttp)
            }
            _cloudConnecting.value = false
            testRes.onSuccess { itemCount ->
                val account = CloudAccount(
                    id = "webdav_${UUID.randomUUID().toString().take(12)}",
                    provider = provider,
                    authType = CloudAuthType.WEBDAV,
                    displayName = displayName.trim().ifBlank { provider.displayName },
                    accountEmail = username.trim(),
                    endpointUrl = cleanUrl,
                    username = username.trim(),
                    password = password,
                    connectedAtMs = System.currentTimeMillis()
                )
                cloudAccountsRepo.upsertAccount(account)
                _snackbar.tryEmit("Connected ${account.labelInTree} ($itemCount items)")
                browseCloudAccountInTree(account.id)
            }.onFailure { err ->
                val msg = err.message ?: "WebDAV login failed — check URL and credentials"
                _cloudError.value = msg
                _snackbar.tryEmit(msg)
            }
        }
    }

    fun linkCloudSafProvider(provider: CloudProvider, treeUri: Uri) {
        viewModelScope.launch {
            _cloudError.value = null
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val (folderName, rootDocId) = withContext(Dispatchers.IO) {
                engine.safHelper.getTreeDisplayName(treeUri) to engine.safHelper.getRootDocumentId(treeUri)
            }
            val label = if (folderName.contains(provider.shortName, ignoreCase = true)) {
                folderName
            } else {
                "${provider.displayName} ($folderName)"
            }
            val account = CloudAccount(
                id = "saf_${provider.name.lowercase(Locale.US)}_${UUID.randomUUID().toString().take(10)}",
                provider = provider,
                authType = CloudAuthType.SAF_PROVIDER,
                displayName = label,
                safTreeUri = treeUri.toString(),
                safRootDocId = rootDocId,
                connectedAtMs = System.currentTimeMillis()
            )
            cloudAccountsRepo.upsertAccount(account)
            _snackbar.tryEmit("Connected $label")
            browseCloudAccountInTree(account.id)
        }
    }

    fun refreshCloudAccount(accountId: String) {
        cloudStorageClient.invalidateAccount(accountId)
        refreshPane(PaneSide.LEFT)
        refreshPane(PaneSide.RIGHT)
        _snackbar.tryEmit("Refreshed cloud folder cache")
    }

    fun disconnectCloudAccount(accountId: String) {
        val acc = cloudAccountsRepo.getAccountById(accountId)
        cloudStorageClient.invalidateAccount(accountId)
        cloudAccountsRepo.removeAccount(accountId)
        listOf(PaneSide.LEFT, PaneSide.RIGHT).forEach { side ->
            val root = getPaneState(side).currentRootRef
            val matches = (root is NodeRef.CloudAccountRoot && root.accountId == accountId) ||
                (root is NodeRef.CloudItem && root.accountId == accountId)
            if (matches) navigateHome(side)
        }
        _snackbar.tryEmit("Signed out of ${acc?.labelInTree ?: "cloud storage"}")
    }

    fun browseCloudAccountInTree(accountId: String) {
        val acc = cloudAccountsRepo.getAccountById(accountId) ?: return
        val side = _activePane.value
        closeTool()
        val currentVis = if (side == PaneSide.LEFT) prefs.value.leftRootVisibility else prefs.value.rightRootVisibility
        if (!currentVis.showWebStorage) {
            updatePaneRootVisibility(side) { it.copy(showWebStorage = true) }
        }
        val webSectionId = NodeRef.NetworkSection(NetworkProtocol.WEBDAV).stableId
        val accountIdRef = NodeRef.CloudAccountRoot(acc.id, acc.provider).stableId
        updatePane(side) { st ->
            st.copy(
                currentRootRef = NodeRef.VirtualRoot,
                currentPathLabel = "Root",
                breadcrumbs = listOf("Root" to NodeRef.VirtualRoot),
                expandedIds = st.expandedIds + webSectionId + accountIdRef,
                focusedId = accountIdRef,
                selectedIds = emptySet(),
                selectedItems = emptyMap(),
                filterQuery = ""
            )
        }
        refreshPane(side)
    }

    fun clearHistory() {
        networkServersRepo.clearHistory()
        _snackbar.tryEmit("History cleared")
    }

    fun openHistoryEntry(side: PaneSide, entry: HistoryEntry) {
        closeAllTools()
        setActivePane(side)
        when (entry.refType) {
            HistoryRefType.LOCAL -> {
                val f = File(entry.pathOrUri)
                if (!f.exists()) {
                    _snackbar.tryEmit("File or folder no longer exists")
                    return
                }
                val ref = NodeRef.LocalFile(f.absolutePath)
                if (f.isDirectory) {
                    navigateInto(side, f.name.ifBlank { f.absolutePath }, ref)
                } else {
                    openLocalFileDirectly(f, side)
                }
            }
            HistoryRefType.SAF -> {
                val ref = NodeRef.SafDoc(entry.treeUri, entry.documentId, entry.title, entry.isDirectory, entry.mimeType)
                if (entry.isDirectory) {
                    navigateInto(side, entry.title, ref)
                } else {
                    openFileViewer(
                        TreeNodeItem(
                            id = ref.stableId,
                            name = entry.title,
                            subtitle = entry.subtitle,
                            depth = 0,
                            hasVerticalGuides = emptyList(),
                            isLastChild = false,
                            isDirectory = false,
                            isArchive = false,
                            isExpandable = false,
                            isExpanded = false,
                            isSelected = false,
                            isHidden = false,
                            sizeBytes = 0L,
                            lastModified = entry.timestamp,
                            mimeType = entry.mimeType,
                            iconType = Formatters.classifyFileIcon(entry.title, false, entry.mimeType),
                            nodeRef = ref
                        ),
                        side = side
                    )
                }
            }
            HistoryRefType.MEDIA -> {
                val ref = NodeRef.MediaItem(entry.pathOrUri, entry.title, 0L, entry.timestamp, entry.mimeType)
                openFileViewer(
                    TreeNodeItem(
                        id = ref.stableId,
                        name = entry.title,
                        subtitle = entry.subtitle,
                        depth = 0,
                        hasVerticalGuides = emptyList(),
                        isLastChild = false,
                        isDirectory = false,
                        isArchive = false,
                        isExpandable = false,
                        isExpanded = false,
                        isSelected = false,
                        isHidden = false,
                        sizeBytes = 0L,
                        lastModified = entry.timestamp,
                        mimeType = entry.mimeType,
                        iconType = Formatters.classifyFileIcon(entry.title, false, entry.mimeType),
                        nodeRef = ref
                    ),
                    side = side
                )
            }
        }
    }

    fun openLocalFileDirectly(file: File, side: PaneSide = _activePane.value) {
        val mime = Formatters.guessMimeType(file.name)
        val ref = NodeRef.LocalFile(file.absolutePath)
        val item = TreeNodeItem(
            id = ref.stableId,
            name = file.name,
            subtitle = file.absolutePath,
            depth = 0,
            hasVerticalGuides = emptyList(),
            isLastChild = false,
            isDirectory = false,
            isArchive = Formatters.isArchiveName(file.name),
            isExpandable = false,
            isExpanded = false,
            isSelected = false,
            isHidden = file.name.startsWith("."),
            sizeBytes = file.length(),
            lastModified = file.lastModified(),
            mimeType = mime,
            iconType = Formatters.classifyFileIcon(file.name, false, mime),
            nodeRef = ref
        )
        openFileViewer(item, side = side)
    }

    private fun recordHistoryForRef(title: String, ref: NodeRef, isDirectory: Boolean, mimeType: String = "") {
        val entry = when (ref) {
            is NodeRef.LocalFile -> HistoryEntry(
                id = UUID.randomUUID().toString(),
                title = title,
                subtitle = ref.path,
                timestamp = System.currentTimeMillis(),
                isDirectory = isDirectory,
                refType = HistoryRefType.LOCAL,
                pathOrUri = ref.path,
                mimeType = mimeType
            )
            is NodeRef.SafDoc -> HistoryEntry(
                id = UUID.randomUUID().toString(),
                title = title,
                subtitle = "Linked folder",
                timestamp = System.currentTimeMillis(),
                isDirectory = isDirectory,
                refType = HistoryRefType.SAF,
                pathOrUri = ref.treeUri,
                treeUri = ref.treeUri,
                documentId = ref.documentId,
                mimeType = mimeType
            )
            is NodeRef.MediaItem -> HistoryEntry(
                id = UUID.randomUUID().toString(),
                title = title,
                subtitle = "Media library",
                timestamp = System.currentTimeMillis(),
                isDirectory = false,
                refType = HistoryRefType.MEDIA,
                pathOrUri = ref.contentUri,
                mimeType = ref.mimeType
            )
            else -> null
        }
        if (entry != null) {
            networkServersRepo.recordHistory(entry)
        }
    }

    fun compressItems(
        side: PaneSide,
        items: List<TreeNodeItem>,
        archiveName: String,
        format: com.example.data.ArchiveCompressionFormat = com.example.data.ArchiveCompressionFormat.ZIP,
        deleteSourceAfter: Boolean = false
    ) {
        val destDir = getPaneState(side).currentRootRef
        viewModelScope.launch {
            _operationProgress.value = FileOperationProgress(
                if (deleteSourceAfter) "Moving to ${format.label}" else "Creating ${format.label}",
                archiveName,
                0,
                items.size
            )
            val ok = withContext(Dispatchers.IO) {
                val created = ops.compressToArchive(items.map { it.nodeRef }, destDir, archiveName, format)
                if (created && deleteSourceAfter) {
                    items.forEach { if (it.canDelete) ops.deleteNode(it.nodeRef, useRecycleBin = false) }
                }
                created
            }
            _operationProgress.value = null
            if (ok) {
                vibrateSuccess()
                if (deleteSourceAfter) {
                    removeSearchCacheEntries(items.map { it.nodeRef })
                }
                refreshSearchCacheForFolders(destDir, recursive = false)
            }
            clearSelection(side)
            refreshPane(side)
            _snackbar.tryEmit(
                if (ok) {
                    if (deleteSourceAfter) "Moved ${items.size} item(s) to $archiveName" else "Created $archiveName"
                } else "Compression failed"
            )
        }
    }

    fun onDocumentEdited(
        message: String,
        updatedPdf: Pair<String, NodeRef>? = null,
        updatedOffice: Triple<String, NodeRef, String>? = null
    ) {
        val editedRef = updatedPdf?.second ?: updatedOffice?.second
        if (editedRef != null) {
            refreshSearchCacheForFolders(editedRef, recursive = false)
        } else {
            refreshSearchCacheForFolders(
                getPaneState(PaneSide.LEFT).currentRootRef,
                getPaneState(PaneSide.RIGHT).currentRootRef,
                recursive = false
            )
        }
        refreshPane(PaneSide.LEFT)
        refreshPane(PaneSide.RIGHT)
        if (updatedPdf != null && _activeTool.value is ToolOverlay.PdfViewer) {
            _activeTool.value = ToolOverlay.PdfViewer(updatedPdf.first, updatedPdf.second)
        } else if (updatedOffice != null && _activeTool.value is ToolOverlay.OfficeViewer) {
            _activeTool.value = ToolOverlay.OfficeViewer(updatedOffice.first, updatedOffice.second, updatedOffice.third)
        }
        _snackbar.tryEmit(message)
    }

    fun extractArchive(side: PaneSide, item: TreeNodeItem, destDirOverride: NodeRef? = null) {
        extractArchiveRef(side, item.nodeRef, item.name, destDirOverride)
    }

    fun extractArchiveRef(
        side: PaneSide,
        archiveRef: NodeRef,
        archiveName: String,
        destDirOverride: NodeRef? = null
    ) {
        val currentRoot = getPaneState(side).currentRootRef
        val destDir = destDirOverride ?: when (currentRoot) {
            is NodeRef.LocalFile, is NodeRef.SafDoc -> currentRoot
            is NodeRef.ZipArchive -> {
                val fileHint = engine.localFileHint(archiveRef)
                val parent = fileHint?.parentFile
                if (parent != null && parent.isDirectory && parent.canWrite()) {
                    NodeRef.LocalFile(parent.absolutePath)
                } else {
                    NodeRef.LocalFile(engine.getPrimarySharedStorageDir().absolutePath)
                }
            }
            else -> NodeRef.LocalFile(engine.getPrimarySharedStorageDir().absolutePath)
        }
        viewModelScope.launch {
            _operationProgress.value = FileOperationProgress("Extracting archive", archiveName, 0, 1)
            val (count, message) = withContext(Dispatchers.IO) {
                ops.extractArchiveWithMessage(archiveRef, destDir)
            }
            _operationProgress.value = null
            if (count > 0) {
                vibrateSuccess()
                refreshSearchCacheForFolders(destDir, recursive = true)
            }
            refreshPane(side)
            refreshPane(side.opposite())
            _snackbar.tryEmit(message)
        }
    }

    fun moveToVault(side: PaneSide, items: List<TreeNodeItem>) {
        if (items.isEmpty()) return
        val vaultRef = NodeRef.LocalFile(engine.vaultDir.absolutePath)
        viewModelScope.launch {
            var moved = 0
            withContext(Dispatchers.IO) {
                items.forEach { item ->
                    if (ops.copyNodeTo(item.nodeRef, vaultRef, item.name)) {
                        if (item.canDelete) ops.deleteNode(item.nodeRef, useRecycleBin = false)
                        moved++
                    }
                }
            }
            if (moved > 0) {
                removeSearchCacheEntries(items.map { it.nodeRef })
                refreshSearchCacheForFolders(getPaneState(side).currentRootRef, recursive = false)
            }
            clearSelection(side)
            refreshPane(side)
            _snackbar.tryEmit("Locked $moved item(s) into Vault")
        }
    }

    fun linkSafFolder(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val name = withContext(Dispatchers.IO) { engine.safHelper.getTreeDisplayName(uri) }
            prefsRepo.addLinkedFolder(LinkedSafFolder(uri.toString(), name))
            syncRemovableStorageAndRefresh(notifyOnChange = false)
            scheduleBackgroundReindex(delayMs = 500L)
            _snackbar.tryEmit("Linked \"$name\"")
        }
    }

    fun unlinkSafFolder(treeUri: String) {
        viewModelScope.launch {
            prefsRepo.removeLinkedFolder(treeUri)
            syncRemovableStorageAndRefresh(notifyOnChange = false)
            scheduleBackgroundReindex(delayMs = 500L)
            _snackbar.tryEmit("Unlinked folder")
        }
    }

    /**
     * Automatically discovers mounted SD cards / USB OTG volumes, reconciles any persisted Android
     * SAF tree permissions back into linked folders, resets panes whose ejected SD card vanished,
     * and refreshes both panes + search cache.
     */
    fun syncRemovableStorageAndRefresh(notifyOnChange: Boolean = false) {
        viewModelScope.launch {
            val previousAutoLinkedKeys = _detectedRemovableVolumes.value
                .filter { it.isAutoLinked }
                .map { it.uuid.lowercase().ifBlank { it.directoryPath.orEmpty() } }
                .toSet()

            val currentPrefs = prefs.value
            val newlySyncedSaf = withContext(Dispatchers.IO) {
                val existingUris = currentPrefs.linkedFolders.map { it.treeUri }.toHashSet()
                val persisted = engine.safHelper.getPersistedTreeUris()
                val toAdd = mutableListOf<LinkedSafFolder>()
                persisted.forEach { uri ->
                    val uriStr = uri.toString()
                    if (uriStr !in existingUris) {
                        val name = engine.safHelper.getTreeDisplayName(uri)
                        toAdd.add(LinkedSafFolder(uriStr, name))
                    }
                }
                toAdd
            }
            newlySyncedSaf.forEach { folder ->
                prefsRepo.addLinkedFolder(folder)
            }

            val refreshedPrefs = if (newlySyncedSaf.isNotEmpty()) {
                currentPrefs.copy(linkedFolders = currentPrefs.linkedFolders + newlySyncedSaf)
            } else {
                currentPrefs
            }

            val discovered = withContext(Dispatchers.IO) {
                engine.discoverRemovableStorageVolumes(refreshedPrefs)
            }
            _detectedRemovableVolumes.value = discovered

            // If either pane is currently browsing a removed/ejected local folder, walk up to nearest existing parent folder
            listOf(PaneSide.LEFT, PaneSide.RIGHT).forEach { side ->
                val curRef = getPaneState(side).currentRootRef
                if (curRef is NodeRef.LocalFile) {
                    val nearestExisting = withContext(Dispatchers.IO) {
                        var dir: File? = File(curRef.path)
                        while (dir != null && (!dir.exists() || !dir.isDirectory || !dir.canRead())) {
                            dir = dir.parentFile
                        }
                        dir
                    }
                    if (nearestExisting == null) {
                        updatePane(side) {
                            it.copy(
                                currentRootRef = NodeRef.VirtualRoot,
                                currentPathLabel = "Root",
                                breadcrumbs = listOf("Root" to NodeRef.VirtualRoot),
                                selectedIds = emptySet(),
                                selectedItems = emptyMap(),
                                expandedIds = emptySet(),
                                filterQuery = ""
                            )
                        }
                    } else if (nearestExisting.absolutePath != curRef.path) {
                        val parentRef = NodeRef.LocalFile(nearestExisting.absolutePath)
                        val label = nearestExisting.name.ifBlank { nearestExisting.absolutePath }
                        val crumbs = buildBreadcrumbsForTarget(getPaneState(side).breadcrumbs, label, parentRef)
                        updatePane(side) {
                            it.copy(
                                currentRootRef = parentRef,
                                currentPathLabel = crumbs.last().first,
                                breadcrumbs = crumbs,
                                selectedIds = emptySet(),
                                selectedItems = emptyMap(),
                                expandedIds = emptySet(),
                                filterQuery = ""
                            )
                        }
                        persistPaneStateIfNeeded(side)
                    }
                }
            }

            refreshPane(PaneSide.LEFT)
            refreshPane(PaneSide.RIGHT)

            if (notifyOnChange) {
                val nowAutoLinked = discovered.filter { it.isAutoLinked }
                val nowKeys = nowAutoLinked.map { it.uuid.lowercase().ifBlank { it.directoryPath.orEmpty() } }.toSet()
                val added = nowAutoLinked.filter {
                    val k = it.uuid.lowercase().ifBlank { it.directoryPath.orEmpty() }
                    k !in previousAutoLinkedKeys
                }
                when {
                    added.isNotEmpty() -> {
                        val label = added.joinToString(", ") { it.label }
                        scheduleBackgroundReindex(delayMs = 800L)
                        _snackbar.tryEmit("SD card auto-linked: $label")
                    }
                    previousAutoLinkedKeys.any { it !in nowKeys } -> {
                        scheduleBackgroundReindex(delayMs = 800L)
                        _snackbar.tryEmit("Removable storage disconnected")
                    }
                }
            }
        }
    }

    fun requestImportFiles(side: PaneSide) {
        _importFileRequests.tryEmit(side)
    }

    fun importPickedUris(side: PaneSide, uris: List<Uri>) {
        if (uris.isEmpty()) return
        val dest = getPaneState(side).currentRootRef
        if (dest !is NodeRef.LocalFile && dest !is NodeRef.SafDoc) {
            _snackbar.tryEmit("Open a destination folder first")
            return
        }
        viewModelScope.launch {
            var count = 0
            withContext(Dispatchers.IO) {
                uris.forEach { uri ->
                    if (ops.importUriToFolder(uri, dest)) count++
                }
            }
            if (count > 0) {
                refreshSearchCacheForFolders(dest, recursive = false)
            }
            refreshPane(side)
            _snackbar.tryEmit("Imported $count file(s)")
        }
    }

    fun addBookmark(item: TreeNodeItem) {
        viewModelScope.launch {
            when (val ref = item.nodeRef) {
                is NodeRef.LocalFile -> prefsRepo.addBookmark(
                    BookmarkEntry(UUID.randomUUID().toString(), item.name, ref.path, isSaf = false)
                )
                is NodeRef.SafDoc -> prefsRepo.addBookmark(
                    BookmarkEntry(UUID.randomUUID().toString(), item.name, ref.treeUri, isSaf = true, ref.treeUri, ref.documentId)
                )
                else -> return@launch
            }
            _snackbar.tryEmit("Bookmarked \"${item.name}\"")
        }
    }

    private fun syncPaneToOpenedFile(side: PaneSide, fileRef: NodeRef) {
        setActivePane(side)
        when (fileRef) {
            is NodeRef.LocalFile -> {
                val file = File(fileRef.path)
                val parentDir = file.parentFile
                if (parentDir != null && parentDir.exists() && parentDir.isDirectory && parentDir.canRead()) {
                    val parentRef = NodeRef.LocalFile(parentDir.absolutePath)
                    val st = getPaneState(side)
                    when {
                        st.currentRootRef == parentRef && st.filterQuery.isEmpty() -> {
                            val nextCrumbs = buildBreadcrumbsForTarget(
                                st.breadcrumbs,
                                parentDir.name.ifBlank { parentDir.absolutePath },
                                parentRef
                            )
                            updatePane(side) {
                                it.copy(
                                    breadcrumbs = nextCrumbs,
                                    focusedId = fileRef.stableId
                                )
                            }
                            persistPaneStateIfNeeded(side)
                        }
                        st.currentRootRef is NodeRef.VirtualRoot &&
                            parentRef.stableId in st.expandedIds &&
                            st.filterQuery.isEmpty() -> {
                            updatePane(side) {
                                it.copy(focusedId = fileRef.stableId)
                            }
                            persistPaneStateIfNeeded(side)
                        }
                        else -> {
                            recordSnapshotBeforeNav(side)
                            val label = parentDir.name.ifBlank { parentDir.absolutePath }
                            val nextCrumbs = buildBreadcrumbsForTarget(st.breadcrumbs, label, parentRef)
                            updatePane(side) {
                                it.copy(
                                    currentRootRef = parentRef,
                                    currentPathLabel = nextCrumbs.last().first,
                                    breadcrumbs = nextCrumbs,
                                    selectedIds = emptySet(),
                                    selectedItems = emptyMap(),
                                    expandedIds = emptySet(),
                                    focusedId = fileRef.stableId,
                                    filterQuery = ""
                                )
                            }
                            persistPaneStateIfNeeded(side)
                            refreshPane(side)
                        }
                    }
                } else {
                    updatePane(side) { it.copy(focusedId = fileRef.stableId) }
                    persistPaneStateIfNeeded(side)
                }
            }
            is NodeRef.ZipArchive -> {
                if (!fileRef.isDirectory) {
                    val parentEntry = fileRef.entryPath.trim('/').substringBeforeLast('/', "")
                    val parentZipRef = NodeRef.ZipArchive(fileRef.archiveRef, parentEntry, true)
                    val parentTitle = if (parentEntry.isEmpty()) {
                        engine.resolveDisplayName(fileRef.archiveRef).ifBlank { "Archive" }
                    } else {
                        parentEntry.substringAfterLast('/')
                    }
                    val st = getPaneState(side)
                    if (st.currentRootRef != parentZipRef &&
                        !(st.currentRootRef is NodeRef.VirtualRoot && parentZipRef.stableId in st.expandedIds)
                    ) {
                        recordSnapshotBeforeNav(side)
                        val nextCrumbs = buildBreadcrumbsForTarget(st.breadcrumbs, parentTitle, parentZipRef)
                        updatePane(side) {
                            it.copy(
                                currentRootRef = parentZipRef,
                                currentPathLabel = nextCrumbs.last().first,
                                breadcrumbs = nextCrumbs,
                                selectedIds = emptySet(),
                                selectedItems = emptyMap(),
                                expandedIds = emptySet(),
                                focusedId = fileRef.stableId,
                                filterQuery = ""
                            )
                        }
                        persistPaneStateIfNeeded(side)
                        refreshPane(side)
                    } else {
                        updatePane(side) { it.copy(focusedId = fileRef.stableId) }
                        persistPaneStateIfNeeded(side)
                    }
                }
            }
            else -> {
                updatePane(side) { it.copy(focusedId = fileRef.stableId) }
                persistPaneStateIfNeeded(side)
            }
        }
    }

    fun openFileViewer(item: TreeNodeItem, side: PaneSide = _activePane.value, syncPane: Boolean = true) {
        val name = item.name
        val mime = item.mimeType
        if (syncPane) {
            syncPaneToOpenedFile(side, item.nodeRef)
        }
        recordHistoryForRef(name, item.nodeRef, isDirectory = false, mimeType = mime)
        if (name.endsWith(".apk", ignoreCase = true) && !prefs.value.openApkAsZip) {
            installApk(item.nodeRef, name)
            return
        }
        toolBackStack.clear()
        when {
            Formatters.isPdfName(name, mime) -> _activeTool.value = ToolOverlay.PdfViewer(name, item.nodeRef)
            Formatters.isOfficeDocumentName(name, mime) -> _activeTool.value = ToolOverlay.OfficeViewer(name, item.nodeRef, mime)
            Formatters.isImageName(name, mime) -> {
                val siblings = getPaneState(side).items
                    .filter { !it.isDirectory && Formatters.isImageName(it.name, it.mimeType) }
                    .map { it.nodeRef }
                    .ifEmpty { listOf(item.nodeRef) }
                _activeTool.value = ToolOverlay.ImageViewer(name, item.nodeRef, siblings)
            }
            Formatters.isAudioName(name, mime) -> playAudio(item.name, item.nodeRef)
            Formatters.isVideoName(name, mime) -> _activeTool.value = ToolOverlay.VideoPlayer(name, item.nodeRef)
            Formatters.isTextName(name, mime) -> {
                val readOnly = item.nodeRef is NodeRef.ZipArchive || item.nodeRef is NodeRef.MediaItem || item.nodeRef is NodeRef.CloudItem
                _activeTool.value = ToolOverlay.TextEditor(name, item.nodeRef, readOnly)
            }
            else -> _activeTool.value = ToolOverlay.HexViewer(name, item.nodeRef)
        }
    }

    fun openTextEditor(item: TreeNodeItem, side: PaneSide = _activePane.value) {
        syncPaneToOpenedFile(side, item.nodeRef)
        val readOnly = item.nodeRef is NodeRef.ZipArchive || item.nodeRef is NodeRef.MediaItem || item.nodeRef is NodeRef.CloudItem
        toolBackStack.clear()
        _activeTool.value = ToolOverlay.TextEditor(item.name, item.nodeRef, readOnly)
    }

    fun openHexViewer(item: TreeNodeItem, side: PaneSide = _activePane.value) {
        syncPaneToOpenedFile(side, item.nodeRef)
        toolBackStack.clear()
        _activeTool.value = ToolOverlay.HexViewer(item.name, item.nodeRef)
    }

    fun openProperties(item: TreeNodeItem) {
        openTool(ToolOverlay.PropertiesDialog(item.nodeRef))
    }

    fun openBatchRename(side: PaneSide) {
        val items = getSelectedItems(side)
        if (items.isEmpty()) {
            _snackbar.tryEmit("Select items to rename")
            return
        }
        openTool(ToolOverlay.BatchRenameDialog(side, items))
    }

    fun openSearch(
        side: PaneSide,
        customRoot: NodeRef? = null,
        customTitle: String? = null,
        initialQuery: String = ""
    ) {
        val st = getPaneState(side)
        val effectiveRoot = customRoot ?: st.currentRootRef
        val effectiveTitle = customTitle ?: if (effectiveRoot is NodeRef.VirtualRoot) {
            "All Storage"
        } else {
            st.currentPathLabel
        }
        toolBackStack.clear()
        _activeTool.value = ToolOverlay.Search(
            side = side,
            searchRoot = effectiveRoot,
            rootTitle = effectiveTitle,
            initialQuery = initialQuery
        )
    }

    fun openDiskMap(side: PaneSide, customRoot: NodeRef? = null, customTitle: String? = null) {
        val st = getPaneState(side)
        val root = customRoot ?: if (st.currentRootRef is NodeRef.LocalFile || st.currentRootRef is NodeRef.SafDoc) {
            st.currentRootRef
        } else {
            NodeRef.LocalFile(engine.appFilesDir.absolutePath)
        }
        val title = customTitle ?: engine.resolveDisplayName(root)
        toolBackStack.clear()
        _activeTool.value = ToolOverlay.DiskMap(root, title)
    }

    fun openTool(tool: ToolOverlay) {
        val current = _activeTool.value
        if (current != null && current != tool) {
            val isSubOverlay = tool is ToolOverlay.PropertiesDialog ||
                tool is ToolOverlay.AddEditServer ||
                tool is ToolOverlay.PermissionsAccess ||
                (current is ToolOverlay.Vault && (
                    tool is ToolOverlay.PdfViewer ||
                        tool is ToolOverlay.OfficeViewer ||
                        tool is ToolOverlay.TextEditor ||
                        tool is ToolOverlay.ImageViewer ||
                        tool is ToolOverlay.HexViewer
                    ))
            if (isSubOverlay) {
                toolBackStack.addLast(current)
            } else {
                toolBackStack.clear()
            }
        }
        _activeTool.value = tool
    }

    fun closeTool() {
        _activeTool.value = if (toolBackStack.isNotEmpty()) {
            toolBackStack.removeLast()
        } else {
            null
        }
    }

    fun closeAllTools() {
        toolBackStack.clear()
        _activeTool.value = null
    }

    fun playAudio(title: String, ref: NodeRef) {
        stopAudio()
        viewModelScope.launch {
            val fileToPlay = withContext(Dispatchers.IO) {
                when (ref) {
                    is NodeRef.LocalFile -> File(ref.path)
                    else -> {
                        val ext = title.substringAfterLast('.', "mp3")
                        val tmp = File(context.cacheDir, "audio_preview.$ext")
                        engine.openInputStream(ref)?.use { inp -> tmp.outputStream().use { out -> inp.copyTo(out) } }
                        tmp
                    }
                }
            }
            if (!fileToPlay.exists()) {
                _snackbar.tryEmit("Unable to play audio")
                return@launch
            }
            runCatching {
                val player = MediaPlayer().apply {
                    setDataSource(fileToPlay.absolutePath)
                    prepare()
                    start()
                }
                mediaPlayer = player
                _audioState.value = AudioPlayerState(title, true, 0, player.duration.coerceAtLeast(1))
                audioProgressJob = viewModelScope.launch {
                    while (isActive && mediaPlayer != null) {
                        val mp = mediaPlayer ?: break
                        if (mp.isPlaying) {
                            _audioState.value = _audioState.value?.copy(
                                isPlaying = true,
                                positionMs = mp.currentPosition,
                                durationMs = mp.duration.coerceAtLeast(1)
                            )
                        }
                        delay(300)
                    }
                }
                player.setOnCompletionListener {
                    _audioState.value = _audioState.value?.copy(isPlaying = false, positionMs = 0)
                }
            }.onFailure {
                _snackbar.tryEmit("Audio playback error: ${it.message}")
            }
        }
    }

    fun toggleAudioPlayPause() {
        val mp = mediaPlayer ?: return
        if (mp.isPlaying) {
            mp.pause()
            _audioState.value = _audioState.value?.copy(isPlaying = false)
        } else {
            mp.start()
            _audioState.value = _audioState.value?.copy(isPlaying = true)
        }
    }

    fun seekAudio(positionMs: Int) {
        mediaPlayer?.seekTo(positionMs)
        _audioState.value = _audioState.value?.copy(positionMs = positionMs)
    }

    fun stopAudio() {
        audioProgressJob?.cancel()
        audioProgressJob = null
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        _audioState.value = null
    }

    fun openWithExternalApp(ref: NodeRef, mimeType: String) {
        val uri = engine.getShareableUri(ref) ?: run {
            _snackbar.tryEmit("Extract or copy file to local storage first")
            return
        }
        val clip = android.content.ClipData.newRawUri("Open file", uri)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType.ifBlank { "*/*" })
            clipData = clip
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Open with").apply {
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }.onFailure {
            _snackbar.tryEmit("No app found to open this file type")
        }
    }

    fun installApk(ref: NodeRef, fileName: String) {
        val displayName = fileName.ifBlank { engine.resolveDisplayName(ref) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            _pendingApkInstallPermission.value = PendingApkInstall(ref, displayName)
            return
        }

        viewModelScope.launch {
            if (ref !is NodeRef.LocalFile) {
                _snackbar.tryEmit("Preparing $displayName for installation...")
            }

            val installUri: Uri? = withContext(Dispatchers.IO) {
                resolveApkInstallUri(ref, displayName)
            }

            if (installUri == null) {
                _snackbar.tryEmit("Unable to prepare APK file: $displayName")
                return@launch
            }

            val clip = android.content.ClipData.newRawUri(displayName, installUri)
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(installUri, "application/vnd.android.package-archive")
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            val launched = runCatching {
                context.startActivity(viewIntent)
                true
            }.getOrDefault(false)

            if (!launched) {
                @Suppress("DEPRECATION")
                val fallbackIntent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                    data = installUri
                    clipData = clip
                    putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching {
                    context.startActivity(fallbackIntent)
                }.onFailure {
                    _snackbar.tryEmit("Unable to launch Android Package Installer for $displayName")
                }
            }
        }
    }

    private fun resolveApkInstallUri(ref: NodeRef, displayName: String): Uri? {
        val authority = "${context.packageName}.fileprovider"
        if (ref is NodeRef.LocalFile) {
            val localFile = File(ref.path)
            if (localFile.exists() && localFile.isFile && localFile.canRead()) {
                val directUri = runCatching {
                    FileProvider.getUriForFile(context, authority, localFile)
                }.getOrNull()
                if (directUri != null) return directUri
            }
        }

        // Stage non-local sources (SAF/SD card, ZIP/RAR/7z archive entry, Cloud, Media) or
        // unreadable mount paths into app cache so Android Package Installer always has read access.
        return runCatching {
            val stageDir = File(context.cacheDir, "install_apks").apply { mkdirs() }
            stageDir.listFiles()?.forEach { existing ->
                runCatching { existing.delete() }
            }
            val cleaned = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "app" }
            val safeName = if (cleaned.endsWith(".apk", ignoreCase = true)) cleaned else "$cleaned.apk"
            val targetFile = File(stageDir, safeName)

            val input = engine.openInputStream(ref) ?: return@runCatching null
            input.use { src ->
                targetFile.outputStream().use { dst ->
                    src.copyTo(dst)
                }
            }
            if (!targetFile.exists() || targetFile.length() <= 0L) {
                runCatching { targetFile.delete() }
                return@runCatching null
            }
            FileProvider.getUriForFile(context, authority, targetFile)
        }.getOrNull()
    }

    fun resumePendingApkInstall() {
        val pending = _pendingApkInstallPermission.value ?: return
        _pendingApkInstallPermission.value = null
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()
        if (granted) {
            installApk(pending.nodeRef, pending.fileName)
        } else {
            _snackbar.tryEmit("Enable \"Install unknown apps\" for Ex.plorer to install APKs")
        }
    }

    fun dismissPendingApkInstall() {
        _pendingApkInstallPermission.value = null
    }

    fun shareNode(ref: NodeRef, mimeType: String) {
        val uri = engine.getShareableUri(ref) ?: run {
            _snackbar.tryEmit("Copy file out of archive before sharing")
            return
        }
        val clip = android.content.ClipData.newRawUri("Share file", uri)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = clip
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Share file").apply {
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }.onFailure {
            _snackbar.tryEmit("No app available to share this file")
        }
    }

    fun shareNodes(items: List<TreeNodeItem>) {
        val fileItems = items.filter { !it.isDirectory }
        if (fileItems.isEmpty()) {
            _snackbar.tryEmit("Select one or more files to share (use ZIP or LocalSend for folders)")
            return
        }
        if (fileItems.size == 1) {
            val single = fileItems.first()
            shareNode(single.nodeRef, single.mimeType)
            return
        }
        val uris = ArrayList<Uri>()
        val mimeTypes = hashSetOf<String>()
        for (item in fileItems) {
            val uri = engine.getShareableUri(item.nodeRef) ?: continue
            uris.add(uri)
            mimeTypes.add(item.mimeType.ifBlank { "*/*" })
        }
        if (uris.isEmpty()) {
            _snackbar.tryEmit("Copy files to local storage before sharing")
            return
        }
        val resolvedMime = when {
            mimeTypes.size == 1 -> mimeTypes.first()
            mimeTypes.all { it.startsWith("image/") } -> "image/*"
            mimeTypes.all { it.startsWith("video/") } -> "video/*"
            mimeTypes.all { it.startsWith("audio/") } -> "audio/*"
            else -> "*/*"
        }
        val title = "Share ${uris.size} files"
        val clip = android.content.ClipData.newRawUri(title, uris.first()).apply {
            for (i in 1 until uris.size) {
                addItem(android.content.ClipData.Item(uris[i]))
            }
        }
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = resolvedMime
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            clipData = clip
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, title).apply {
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }.onFailure {
            _snackbar.tryEmit("No app available to share selected files")
        }
    }

    suspend fun loadDiskMap(root: NodeRef): DiskMapNode = withContext(Dispatchers.IO) {
        diskMapAnalyzer.analyze(root)
    }

    suspend fun loadInstalledApps(): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        appManagerRepo.loadInstalledApps()
    }

    suspend fun loadTrash(): List<TrashEntry> = withContext(Dispatchers.IO) {
        ops.loadTrashEntries()
    }

    suspend fun loadProperties(ref: NodeRef): FilePropertiesInfo = withContext(Dispatchers.IO) {
        ops.computeProperties(ref)
    }

    suspend fun searchFiles(root: NodeRef, nameQuery: String, contentQuery: String): List<SearchHit> =
        withContext(Dispatchers.IO) {
            ops.searchRecursive(root, nameQuery, contentQuery)
        }

    fun recordSearchQuery(raw: String) {
        val q = raw.trim()
        if (q.length < 2) return
        val next = (listOf(q) + _recentSearchQueries.value.filterNot { it.equals(q, ignoreCase = true) }).take(10)
        _recentSearchQueries.value = next
    }

    fun clearRecentSearchQueries() {
        _recentSearchQueries.value = emptyList()
    }

    fun openSearchHit(side: PaneSide, hit: SearchHit) {
        closeAllTools()
        setActivePane(side)
        if (hit.isDirectory) {
            navigateInto(side, hit.name, hit.nodeRef)
            return
        }
        val name = hit.name
        val mime = hit.mimeType.ifBlank { Formatters.guessMimeType(name) }
        val item = TreeNodeItem(
            id = hit.nodeRef.stableId,
            name = name,
            subtitle = hit.pathDisplay,
            depth = 0,
            hasVerticalGuides = emptyList(),
            isLastChild = false,
            isDirectory = false,
            isArchive = Formatters.isArchiveName(name),
            isExpandable = false,
            isExpanded = false,
            isSelected = false,
            isHidden = name.startsWith("."),
            sizeBytes = hit.sizeBytes,
            lastModified = hit.lastModified,
            mimeType = mime,
            iconType = Formatters.classifyFileIcon(name, false, mime),
            nodeRef = hit.nodeRef
        )
        openFileViewer(item, side = side)
    }

    fun locateSearchHitInPane(side: PaneSide, hit: SearchHit) {
        val localRef = hit.nodeRef as? NodeRef.LocalFile ?: return
        val file = File(localRef.path)
        val parent = file.parentFile ?: return
        closeAllTools()
        setActivePane(side)
        val parentRef = NodeRef.LocalFile(parent.absolutePath)
        navigateInto(side, parent.name.ifBlank { parent.absolutePath }, parentRef)
        updatePane(side) { st -> st.copy(focusedId = hit.nodeRef.stableId) }
        persistPaneStateIfNeeded(side)
    }

    fun sendSearchHitViaLocalSend(hit: SearchHit) {
        val item = TreeNodeItem(
            id = hit.nodeRef.stableId,
            name = hit.name,
            subtitle = hit.pathDisplay,
            depth = 0,
            hasVerticalGuides = emptyList(),
            isLastChild = false,
            isDirectory = hit.isDirectory,
            isArchive = Formatters.isArchiveName(hit.name),
            isExpandable = false,
            isExpanded = false,
            isSelected = false,
            isHidden = false,
            sizeBytes = hit.sizeBytes,
            lastModified = hit.lastModified,
            mimeType = hit.mimeType,
            iconType = Formatters.classifyFileIcon(hit.name, hit.isDirectory, hit.mimeType),
            nodeRef = hit.nodeRef
        )
        sendNodesViaLocalSend(listOf(item))
    }

    suspend fun deleteSearchHit(hit: SearchHit): Boolean {
        val ok = withContext(Dispatchers.IO) {
            ops.deleteNode(hit.nodeRef, useRecycleBin = prefs.value.useRecycleBin)
        }
        if (ok) {
            withContext(Dispatchers.IO) {
                ultraSearchEngine.removeSubtreeEverywhere(hit.nodeRef)
            }
            refreshPane(PaneSide.LEFT)
            refreshPane(PaneSide.RIGHT)
        }
        return ok
    }

    suspend fun deleteSearchHits(hits: List<SearchHit>): Set<String> {
        if (hits.isEmpty()) return emptySet()
        val useRecycleBin = prefs.value.useRecycleBin
        // Delete deepest paths first so child items inside a selected folder are cleanly handled before their parent.
        val ordered = hits.sortedByDescending { it.pathDisplay.length }
        val deletedIds = withContext(Dispatchers.IO) {
            val removed = LinkedHashSet<String>(ordered.size)
            for (hit in ordered) {
                val ok = ops.deleteNode(hit.nodeRef, useRecycleBin = useRecycleBin)
                if (ok) {
                    ultraSearchEngine.removeSubtreeEverywhere(hit.nodeRef)
                    removed.add(hit.nodeRef.stableId)
                }
            }
            removed
        }
        if (deletedIds.isNotEmpty()) {
            refreshPane(PaneSide.LEFT)
            refreshPane(PaneSide.RIGHT)
        }
        return deletedIds
    }

    fun openLocalSend(initialTab: LocalSendTab = LocalSendTab.RECEIVE) {
        localSendEngine.startAllIfNeeded()
        localSendEngine.scanNearbyDevices(includeSubnetScan = false)
        _activeTool.value = ToolOverlay.LocalSend(initialTab)
    }

    fun sendNodesViaLocalSend(nodes: List<TreeNodeItem>) {
        if (nodes.isEmpty()) {
            openLocalSend(LocalSendTab.SEND)
            return
        }
        viewModelScope.launch {
            val newItems = withContext(Dispatchers.IO) {
                buildQueuedItemsFromNodes(nodes)
            }
            if (newItems.isEmpty()) {
                _snackbar.tryEmit("No readable files selected for LocalSend")
                return@launch
            }
            _localSendQueue.value = (_localSendQueue.value + newItems).distinctBy { it.localPath ?: it.uriString ?: it.id }
            openLocalSend(LocalSendTab.SEND)
        }
    }

    fun queueLocalSendUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val added = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri -> queryUriAsQueuedItem(uri) }
            }
            if (added.isNotEmpty()) {
                _localSendQueue.value = _localSendQueue.value + added
                _snackbar.tryEmit("Added ${added.size} item(s) to send queue")
            }
        }
    }

    fun queueLocalSendTreeFolder(treeUri: Uri) {
        viewModelScope.launch {
            val added = withContext(Dispatchers.IO) {
                val rootDocId = engine.safHelper.getRootDocumentId(treeUri)
                val folderName = engine.safHelper.getTreeDisplayName(treeUri)
                collectSafTreeItems(treeUri.toString(), rootDocId, folderName)
            }
            if (added.isNotEmpty()) {
                _localSendQueue.value = _localSendQueue.value + added
                _snackbar.tryEmit("Queued ${added.size} file(s) from folder")
            } else {
                _snackbar.tryEmit("Selected folder is empty")
            }
        }
    }

    fun queueLocalSendText(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val bytes = trimmed.toByteArray(Charsets.UTF_8)
        val previewName = trimmed.lineSequence().firstOrNull()?.take(24)?.replace(Regex("[^A-Za-z0-9._ -]"), "_")?.ifBlank { "message" } ?: "message"
        val item = QueuedSendItem(
            id = UUID.randomUUID().toString().take(12),
            fileName = "$previewName.txt",
            sizeBytes = bytes.size.toLong(),
            mimeType = "text/plain",
            sourceType = SendSourceType.TEXT,
            textContent = trimmed,
            relativePath = "$previewName.txt"
        )
        _localSendQueue.value = _localSendQueue.value + item
        _snackbar.tryEmit("Added text message to queue")
    }

    fun queueLocalSendApp(app: InstalledAppInfo) {
        val file = File(app.apkPath)
        if (!file.exists()) {
            _snackbar.tryEmit("APK file not accessible")
            return
        }
        val safeName = "${app.label.replace(Regex("[^A-Za-z0-9._-]"), "_")}_${app.versionName}.apk"
        val item = QueuedSendItem(
            id = UUID.randomUUID().toString().take(12),
            fileName = safeName,
            sizeBytes = file.length(),
            mimeType = "application/vnd.android.package-archive",
            sourceType = SendSourceType.APK,
            localPath = file.absolutePath,
            relativePath = safeName
        )
        _localSendQueue.value = _localSendQueue.value + item
        _snackbar.tryEmit("Added ${app.label} APK to queue")
    }

    fun removeLocalSendQueueItem(id: String) {
        _localSendQueue.value = _localSendQueue.value.filterNot { it.id == id }
    }

    fun clearLocalSendQueue() {
        _localSendQueue.value = emptyList()
    }

    fun setLocalSendDestinationTree(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val label = withContext(Dispatchers.IO) { engine.safHelper.getTreeDisplayName(uri) }
            localSendRepo.updateSettings {
                it.copy(destinationTreeUri = uri.toString(), destinationLabel = label)
            }
            _snackbar.tryEmit("Save folder set to \"$label\"")
        }
    }

    private fun buildQueuedItemsFromNodes(nodes: List<TreeNodeItem>): List<QueuedSendItem> {
        val out = mutableListOf<QueuedSendItem>()
        for (node in nodes) {
            when (val ref = node.nodeRef) {
                is NodeRef.LocalFile -> {
                    val f = File(ref.path)
                    if (f.isFile) {
                        out.add(
                            QueuedSendItem(
                                id = UUID.randomUUID().toString().take(12),
                                fileName = f.name,
                                sizeBytes = f.length(),
                                mimeType = Formatters.guessMimeType(f.name),
                                sourceType = SendSourceType.LOCAL_FILE,
                                localPath = f.absolutePath,
                                relativePath = f.name
                            )
                        )
                    } else if (f.isDirectory) {
                        f.walkTopDown().filter { it.isFile }.take(300).forEach { child ->
                            val rel = f.name + "/" + child.relativeTo(f).path.replace(File.separatorChar, '/')
                            out.add(
                                QueuedSendItem(
                                    id = UUID.randomUUID().toString().take(12),
                                    fileName = child.name,
                                    sizeBytes = child.length(),
                                    mimeType = Formatters.guessMimeType(child.name),
                                    sourceType = SendSourceType.LOCAL_FILE,
                                    localPath = child.absolutePath,
                                    relativePath = rel
                                )
                            )
                        }
                    }
                }
                is NodeRef.SafDoc -> {
                    if (!ref.isDirectory) {
                        out.add(
                            QueuedSendItem(
                                id = UUID.randomUUID().toString().take(12),
                                fileName = node.name,
                                sizeBytes = node.sizeBytes,
                                mimeType = node.mimeType.ifBlank { Formatters.guessMimeType(node.name) },
                                sourceType = SendSourceType.SAF_URI,
                                uriString = engine.safHelper.buildDocumentUri(ref.treeUri, ref.documentId).toString(),
                                relativePath = node.name
                            )
                        )
                    } else {
                        out.addAll(collectSafTreeItems(ref.treeUri, ref.documentId, node.name))
                    }
                }
                is NodeRef.MediaItem -> {
                    out.add(
                        QueuedSendItem(
                            id = UUID.randomUUID().toString().take(12),
                            fileName = ref.displayName,
                            sizeBytes = ref.sizeBytes,
                            mimeType = ref.mimeType,
                            sourceType = SendSourceType.SAF_URI,
                            uriString = ref.contentUri,
                            relativePath = ref.displayName
                        )
                    )
                }
                else -> Unit
            }
        }
        return out
    }

    private fun collectSafTreeItems(treeUri: String, parentDocId: String, prefix: String): List<QueuedSendItem> {
        val result = mutableListOf<QueuedSendItem>()
        val children = engine.safHelper.listChildren(treeUri, parentDocId)
        for (entry in children) {
            val rel = "$prefix/${entry.name}"
            if (entry.isDirectory) {
                result.addAll(collectSafTreeItems(treeUri, entry.documentId, rel))
            } else {
                result.add(
                    QueuedSendItem(
                        id = UUID.randomUUID().toString().take(12),
                        fileName = entry.name,
                        sizeBytes = entry.sizeBytes,
                        mimeType = entry.mimeType.ifBlank { Formatters.guessMimeType(entry.name) },
                        sourceType = SendSourceType.SAF_URI,
                        uriString = engine.safHelper.buildDocumentUri(treeUri, entry.documentId).toString(),
                        relativePath = rel
                    )
                )
            }
        }
        return result
    }

    private fun queryUriAsQueuedItem(uri: Uri): QueuedSendItem? {
        var name = "shared_file"
        var size = 0L
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                    if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        }
        if (size <= 0L) {
            size = runCatching {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
            }.getOrDefault(0L).coerceAtLeast(0L)
        }
        val mime = context.contentResolver.getType(uri) ?: Formatters.guessMimeType(name)
        return QueuedSendItem(
            id = UUID.randomUUID().toString().take(12),
            fileName = name,
            sizeBytes = size,
            mimeType = mime,
            sourceType = SendSourceType.SAF_URI,
            uriString = uri.toString(),
            relativePath = name
        )
    }

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    fun setShowHidden(show: Boolean) = viewModelScope.launch { prefsRepo.setShowHiddenFiles(show) }
    fun setShowTreeLines(show: Boolean) = viewModelScope.launch { prefsRepo.setShowTreeLines(show) }
    fun setUseRecycleBin(use: Boolean) = viewModelScope.launch { prefsRepo.setUseRecycleBin(use) }
    fun setRecycleBinMode(mode: com.example.model.RecycleBinMode) = viewModelScope.launch { prefsRepo.setRecycleBinMode(mode) }
    fun setPaneLayoutMode(mode: PaneLayoutMode) = viewModelScope.launch { prefsRepo.setPaneLayoutMode(mode) }
    fun setResolutionScale(scale: Float) = viewModelScope.launch { prefsRepo.setResolutionScale(scale) }
    fun setRootAccessMode(mode: com.example.model.RootAccessMode) = viewModelScope.launch { prefsRepo.setRootAccessMode(mode) }
    fun setShowMediaDetails(show: Boolean) = viewModelScope.launch { prefsRepo.setShowMediaDetails(show) }
    fun setGridMode(mode: com.example.model.GridModeOption) = viewModelScope.launch { prefsRepo.setGridMode(mode) }
    fun setOpenApkAsZip(open: Boolean) = viewModelScope.launch { prefsRepo.setOpenApkAsZip(open) }
    fun setGlobalSortBy(sortBy: SortBy) = viewModelScope.launch {
        prefsRepo.setSort(sortBy, prefs.value.sortAscending)
        setPaneSort(PaneSide.LEFT, sortBy, _leftPane.value.sortAscending)
        setPaneSort(PaneSide.RIGHT, sortBy, _rightPane.value.sortAscending)
    }
    fun setSortMediaBy(sort: com.example.model.SortMediaBy) = viewModelScope.launch { prefsRepo.setSortMediaBy(sort) }
    fun setSortReversed(reversed: Boolean) = viewModelScope.launch { prefsRepo.setSortReversed(reversed) }
    fun setSortAudioByMetadata(enabled: Boolean) = viewModelScope.launch { prefsRepo.setSortAudioByMetadata(enabled) }
    fun setSortFoldersBy(sort: com.example.model.SortFoldersBy) = viewModelScope.launch { prefsRepo.setSortFoldersBy(sort) }
    fun setTextEncoding(encoding: String) = viewModelScope.launch { prefsRepo.setTextEncoding(encoding) }
    fun setVibrateOnOps(vibrate: Boolean) = viewModelScope.launch { prefsRepo.setVibrateOnOps(vibrate) }
    fun setItemHeightPercent(percent: Int) = viewModelScope.launch { prefsRepo.setItemHeightPercent(percent) }
    fun setFontScalePercent(percent: Int) = viewModelScope.launch { prefsRepo.setFontScalePercent(percent) }
    fun setFullscreenMode(fullscreen: Boolean) = viewModelScope.launch { prefsRepo.setFullscreenMode(fullscreen) }
    fun setProgramPassword(password: String?) = viewModelScope.launch {
        val hash = password?.takeIf { it.isNotEmpty() }?.let { Formatters.sha256String(it) }
        prefsRepo.setProgramPasswordHash(hash)
    }
    fun setUseFingerprintLock(enabled: Boolean) = viewModelScope.launch { prefsRepo.setUseFingerprintLock(enabled) }
    fun setDarkThemeOption(option: com.example.model.DarkThemeOption) = viewModelScope.launch { prefsRepo.setDarkThemeOption(option) }
    fun setRememberLastPath(remember: Boolean) = viewModelScope.launch { prefsRepo.setRememberLastPath(remember) }
    fun setAskToExit(ask: Boolean) = viewModelScope.launch { prefsRepo.setAskToExit(ask) }
    fun setAppLanguage(language: com.example.model.AppLanguageOption) = viewModelScope.launch {
        prefsRepo.setAppLanguage(language)
        val localeTag = language.tag
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                val lm = context.getSystemService(android.app.LocaleManager::class.java)
                lm?.applicationLocales = if (localeTag.isEmpty()) {
                    android.os.LocaleList.getEmptyLocaleList()
                } else {
                    android.os.LocaleList.forLanguageTags(localeTag)
                }
            } else {
                val targetLocale = if (localeTag.isEmpty()) Locale.getDefault() else Locale.forLanguageTag(localeTag)
                Locale.setDefault(targetLocale)
            }
        }
    }
    fun setClipboardToolbar(enabled: Boolean) = viewModelScope.launch { prefsRepo.setClipboardToolbar(enabled) }
    fun setShowFolderDetails(show: Boolean) = viewModelScope.launch { prefsRepo.setShowFolderDetails(show) }
    fun togglePortraitToolbarButton(button: com.example.model.PortraitToolbarButton) = viewModelScope.launch {
        val current = prefs.value.portraitToolbarButtons
        val next = if (button in current) current - button else current + button
        prefsRepo.setPortraitToolbarButtons(next)
    }

    fun openShowOptions(side: PaneSide) {
        _showOptionsForPane.value = side
    }

    fun dismissShowOptions() {
        _showOptionsForPane.value = null
    }

    fun updatePaneRootVisibility(side: PaneSide, transform: (PaneRootVisibility) -> PaneRootVisibility) {
        viewModelScope.launch {
            prefsRepo.updatePaneRootVisibility(side, transform)
        }
    }

    fun openConfigureButtons() {
        _showConfigureButtons.value = true
    }

    fun dismissConfigureButtons() {
        _showConfigureButtons.value = false
    }

    fun toggleRailButton(buttonId: String, visible: Boolean) {
        viewModelScope.launch {
            val current = prefs.value.hiddenRailButtons
            val next = if (visible) current - buttonId else current + buttonId
            prefsRepo.setHiddenRailButtons(next)
        }
    }

    fun moveRailButtonUp(buttonId: String) {
        viewModelScope.launch {
            val list = prefs.value.railButtonOrder.toMutableList()
            val idx = list.indexOf(buttonId)
            if (idx > 0) {
                val tmp = list[idx - 1]
                list[idx - 1] = list[idx]
                list[idx] = tmp
                prefsRepo.setRailButtonOrder(list)
            }
        }
    }

    fun moveRailButtonDown(buttonId: String) {
        viewModelScope.launch {
            val list = prefs.value.railButtonOrder.toMutableList()
            val idx = list.indexOf(buttonId)
            if (idx in 0 until list.lastIndex) {
                val tmp = list[idx + 1]
                list[idx + 1] = list[idx]
                list[idx] = tmp
                prefsRepo.setRailButtonOrder(list)
            }
        }
    }

    fun setRailButtonLongPress(buttonId: String, actionId: String) {
        viewModelScope.launch {
            val updated = prefs.value.railLongPressActions.toMutableMap()
            if (actionId.isBlank()) updated.remove(buttonId) else updated[buttonId] = actionId
            prefsRepo.setRailLongPressActions(updated)
        }
    }

    fun resetRailButtons() {
        viewModelScope.launch {
            prefsRepo.resetRailButtonConfig()
        }
    }

    fun onAccessGrantedRefresh(notify: Boolean = false) {
        LargeStorageCache.clearAll()
        syncRemovableStorageAndRefresh(notifyOnChange = false)
        triggerAutoStorageIndex(forceRefresh = true, notifyOnComplete = notify)
        localSendEngine.startAllIfNeeded()
        localSendEngine.scanNearbyDevices(includeSubnetScan = false)
        if (notify) {
            _snackbar.tryEmit("Storage access granted — indexing all files & folders")
        }
    }

    override fun onCleared() {
        super.onCleared()
        oauthLoopbackServer?.stop()
        oauthLoopbackServer = null
        stopAudio()
        wifiServer.stop()
        ftpServer.stop()
        localSendEngine.stopServer()
        localSendEngine.stopDiscoveryListener()
    }
}
