package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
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
import com.example.ui.theme.topBarSafeInsets
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.UltraSearchEngine
import com.example.model.AppPreferences
import com.example.model.IndexedFileEntry
import com.example.model.NodeIconType
import com.example.model.NodeRef
import com.example.model.SearchHit
import com.example.model.UltraDatePreset
import com.example.model.UltraFileCategory
import com.example.model.UltraSearchQuery
import com.example.model.UltraSearchResult
import com.example.model.UltraSearchScope
import com.example.model.UltraSizePreset
import com.example.model.UltraSortField
import com.example.model.UltraTargetType
import com.example.ui.theme.LocalXPlorerPalette
import com.example.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UltraSearchScreen(
    rootRef: NodeRef,
    rootTitle: String,
    initialQuery: String = "",
    prefs: AppPreferences,
    ultraEngine: UltraSearchEngine,
    recentQueries: List<String>,
    onRecordQuery: (String) -> Unit,
    onClearRecentQueries: () -> Unit,
    onHitClick: (SearchHit) -> Unit,
    onLocateHit: (SearchHit) -> Unit,
    onShareHit: (SearchHit) -> Unit,
    onSendHitLocalSend: (SearchHit) -> Unit,
    onPropertiesHit: (SearchHit) -> Unit,
    onDeleteHit: suspend (SearchHit) -> Boolean,
    onDeleteHits: (suspend (List<SearchHit>) -> Set<String>)? = null,
    onShowMessage: (String) -> Unit,
    onClose: () -> Unit
) {
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var isBatchDeleting by remember { mutableStateOf(false) }

    BackHandler {
        if (selectedIds.isNotEmpty() && !isBatchDeleting) {
            selectedIds = emptySet()
        } else if (!isBatchDeleting) {
            onClose()
        }
    }

    val scope = rememberCoroutineScope()
    val palette = LocalXPlorerPalette.current
    val clipboard = LocalClipboardManager.current
    val indexStats by ultraEngine.indexStats.collectAsStateWithLifecycle()
    val liveAllEntries by ultraEngine.liveEntries.collectAsStateWithLifecycle()

    val hasSpecificFolder = rootRef is NodeRef.LocalFile || rootRef is NodeRef.SafDoc
    var query by remember(rootRef, initialQuery) {
        mutableStateOf(
            UltraSearchQuery(
                nameQuery = initialQuery,
                includeHidden = prefs.showHiddenFiles,
                scope = if (hasSpecificFolder) UltraSearchScope.CURRENT_FOLDER else UltraSearchScope.ALL_STORAGE
            )
        )
    }

    var showAdvancedFilters by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showExportMenu by remember { mutableStateOf(false) }
    var showIndexMenu by remember { mutableStateOf(false) }
    var previewHit by remember { mutableStateOf<SearchHit?>(null) }

    var folderEntries by remember(rootRef, query.scope) {
        mutableStateOf(ultraEngine.getCachedSnapshotForScope(rootRef, query.scope))
    }
    var indexReloadTick by remember { mutableIntStateOf(0) }
    var fullRebuildTick by remember { mutableIntStateOf(0) }
    var isQuerying by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf(UltraSearchResult()) }

    LaunchedEffect(result.hits) {
        if (selectedIds.isNotEmpty()) {
            val validIds = result.hits.mapTo(HashSet(result.hits.size)) { it.nodeRef.stableId }
            val pruned = selectedIds.filterTo(LinkedHashSet()) { it in validIds }
            if (pruned.size != selectedIds.size) {
                selectedIds = pruned
            }
        }
    }

    val selectedHits = remember(result.hits, selectedIds) {
        if (selectedIds.isEmpty()) emptyList()
        else result.hits.filter { it.nodeRef.stableId in selectedIds }
    }
    val allVisibleSelected = result.hits.isNotEmpty() && selectedIds.size == result.hits.size

    fun toggleHitSelection(hit: SearchHit) {
        val id = hit.nodeRef.stableId
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    fun deleteSelectedHitsNow() {
        val targets = selectedHits
        if (targets.isEmpty() || isBatchDeleting) return
        scope.launch {
            isBatchDeleting = true
            val deletedIds = try {
                if (onDeleteHits != null) {
                    onDeleteHits(targets)
                } else {
                    val removed = LinkedHashSet<String>()
                    for (hit in targets.sortedByDescending { it.pathDisplay.length }) {
                        if (onDeleteHit(hit)) {
                            withContext(Dispatchers.IO) {
                                ultraEngine.removeSubtreeEverywhere(hit.nodeRef)
                            }
                            removed.add(hit.nodeRef.stableId)
                        }
                    }
                    removed
                }
            } finally {
                isBatchDeleting = false
            }

            if (deletedIds.isNotEmpty()) {
                val deletedDirPrefixes = targets
                    .filter { it.isDirectory && it.nodeRef.stableId in deletedIds }
                    .mapNotNull { (it.nodeRef as? NodeRef.LocalFile)?.path?.trimEnd('/')?.plus('/') }
                fun isRemoved(ref: NodeRef): Boolean {
                    if (ref.stableId in deletedIds) return true
                    val localPath = (ref as? NodeRef.LocalFile)?.path ?: return false
                    return deletedDirPrefixes.any { localPath.startsWith(it) }
                }
                folderEntries = folderEntries.filterNot { isRemoved(it.nodeRef) }
                val remainingHits = result.hits.filterNot { isRemoved(it.nodeRef) }
                val removedHitCount = (result.hits.size - remainingHits.size).coerceAtLeast(deletedIds.size)
                result = result.copy(
                    hits = remainingHits,
                    totalMatchedCount = (result.totalMatchedCount - removedHitCount).coerceAtLeast(remainingHits.size),
                    totalSizeBytes = remainingHits.sumOf { if (it.isDirectory) 0L else it.sizeBytes }
                )
                selectedIds = selectedIds.filterTo(LinkedHashSet()) { id ->
                    remainingHits.any { it.nodeRef.stableId == id }
                }
            }

            val deletedCount = deletedIds.size
            val failedCount = targets.size - deletedCount
            val verb = if (prefs.useRecycleBin) "Moved to Trash" else "Deleted"
            val msg = when {
                deletedCount > 0 && failedCount == 0 ->
                    "$verb $deletedCount item${if (deletedCount == 1) "" else "s"}"
                deletedCount > 0 && failedCount > 0 ->
                    "$verb $deletedCount item${if (deletedCount == 1) "" else "s"}, $failedCount failed"
                else ->
                    "Could not delete selected item${if (targets.size == 1) "" else "s"}"
            }
            onShowMessage(msg)
        }
    }

    val effectiveEntries = remember(query.scope, liveAllEntries, folderEntries, rootRef) {
        if (query.scope == UltraSearchScope.ALL_STORAGE) {
            liveAllEntries
        } else {
            val liveSlice = ultraEngine.getCachedSnapshotForScope(rootRef, UltraSearchScope.CURRENT_FOLDER)
            when {
                liveSlice.isNotEmpty() && folderEntries.isEmpty() -> liveSlice
                liveSlice.size > folderEntries.size -> liveSlice
                folderEntries.isNotEmpty() -> folderEntries
                else -> liveSlice
            }
        }
    }

    // 1. Hydrate from persistent Room cache instantaneously, then delta-sync newly added files only
    LaunchedEffect(rootRef, query.scope, indexReloadTick, prefs.linkedFolders) {
        if (query.scope == UltraSearchScope.ALL_STORAGE) {
            val deltaResult = withContext(Dispatchers.IO) {
                ultraEngine.warmLoadPersistedIndex()
                when {
                    indexReloadTick > 0 -> {
                        ultraEngine.syncNewlyAddedFiles(prefs = prefs, forceCheck = true)
                    }
                    ultraEngine.liveEntries.value.isEmpty() && !ultraEngine.indexStats.value.isIndexing -> {
                        ultraEngine.ensureIndexed(
                            root = rootRef,
                            scope = UltraSearchScope.ALL_STORAGE,
                            prefs = prefs,
                            forceRefresh = false
                        )
                        -2
                    }
                    else -> {
                        ultraEngine.syncNewlyAddedFiles(prefs = prefs, forceCheck = false)
                    }
                }
            }
            if (indexReloadTick > 0) {
                val msg = when {
                    deltaResult > 0 -> "Synced $deltaResult updated folder${if (deltaResult == 1) "" else "s"}"
                    deltaResult == 0 -> "Saved cache is already up to date"
                    else -> "Storage cache updated"
                }
                onShowMessage(msg)
            }
        } else {
            val cachedInstant = withContext(Dispatchers.IO) {
                ultraEngine.warmLoadPersistedIndex()
                ultraEngine.getCachedSnapshotForScope(rootRef, UltraSearchScope.CURRENT_FOLDER)
            }
            if (cachedInstant.isNotEmpty()) {
                folderEntries = cachedInstant
            }
            val alreadyCached = withContext(Dispatchers.IO) { ultraEngine.isFolderCached(rootRef) }
            if (indexReloadTick == 0 && alreadyCached && cachedInstant.isNotEmpty()) {
                // Fast delta sync for newly added files without re-walking untouched subfolders
                folderEntries = withContext(Dispatchers.IO) {
                    ultraEngine.syncNewlyAddedFiles(prefs = prefs, forceCheck = false)
                    ultraEngine.getCachedSnapshotForScope(rootRef, UltraSearchScope.CURRENT_FOLDER)
                }
            } else {
                // Incremental check: O(1) skip for unchanged cached folders, picks up any new/modified subfolder cleanly
                folderEntries = withContext(Dispatchers.IO) {
                    ultraEngine.ensureIndexed(
                        root = rootRef,
                        scope = UltraSearchScope.CURRENT_FOLDER,
                        prefs = prefs,
                        forceRefresh = false,
                        onPartialUpdate = { snapshot ->
                            withContext(Dispatchers.Main) {
                                folderEntries = snapshot
                            }
                        }
                    )
                }
                if (indexReloadTick > 0) {
                    onShowMessage("Synced newly added files in $rootTitle")
                }
            }
        }
    }

    // Optional explicit full ground-up cache rebuild triggered from menu
    LaunchedEffect(fullRebuildTick) {
        if (fullRebuildTick > 0) {
            withContext(Dispatchers.IO) {
                ultraEngine.rebuildFullIndex(prefs = prefs)
                if (query.scope == UltraSearchScope.CURRENT_FOLDER) {
                    val sliced = ultraEngine.getCachedSnapshotForScope(rootRef, UltraSearchScope.CURRENT_FOLDER)
                    withContext(Dispatchers.Main) { folderEntries = sliced }
                }
            }
        }
    }

    // 2. Instant search-as-you-type execution (uses cached entries + fast live fallback when index is incomplete)
    LaunchedEffect(effectiveEntries, query, indexStats.isIndexing) {
        if (!query.isSearchReady()) {
            result = UltraSearchResult()
            isQuerying = false
            return@LaunchedEffect
        }
        isQuerying = true
        val debounceMs = if (query.contentQuery.isNotBlank()) 220L else 60L
        delay(debounceMs)
        val res = withContext(Dispatchers.IO) {
            ultraEngine.executeQueryWithLiveFallback(
                entries = effectiveEntries,
                query = query,
                root = rootRef,
                prefs = prefs
            )
        }
        result = res
        isQuerying = false
        val trimmed = query.nameQuery.trim()
        if (trimmed.length >= 2 && res.regexError == null) {
            onRecordQuery(trimmed)
        }
    }

    val activeFilterCount = remember(query) {
        var c = 0
        if (query.excludePattern.isNotBlank()) c++
        if (query.contentQuery.isNotBlank()) c++
        if (query.sizePreset != UltraSizePreset.ANY) c++
        if (query.datePreset != UltraDatePreset.ANY) c++
        if (query.targetType != UltraTargetType.ALL) c++
        if (query.matchFullPath) c++
        if (query.includeHidden) c++
        c
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                shadowElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .topBarSafeInsets()
                ) {
                    // Header row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.size(48.dp).testTag("ultrasearch_back")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close search")
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.size(30.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Bolt,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Instant Search",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val (scopeFiles, scopeFolders) = remember(effectiveEntries) {
                                val files = effectiveEntries.count { !it.isDirectory }
                                files to (effectiveEntries.size - files)
                            }
                            val indexLabel = if (indexStats.isIndexing) {
                                if (indexStats.isIncrementalSync) {
                                    "Syncing newly added files…"
                                } else {
                                    "Indexing ${indexStats.fileCount} files, ${indexStats.folderCount} folders…"
                                }
                            } else {
                                val counts = "$scopeFiles files • $scopeFolders folders"
                                val scopeText = if (query.scope == UltraSearchScope.ALL_STORAGE) {
                                    if (indexStats.cachedFolderCount > 0) {
                                        "Saved cache (${indexStats.cachedFolderCount} dirs)"
                                    } else {
                                        "All Storage"
                                    }
                                } else {
                                    "$rootTitle (Saved cache)"
                                }
                                "$counts • $scopeText"
                            }
                            Text(
                                text = indexLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("ultrasearch_index_status")
                            )
                        }

                        if (hasSpecificFolder) {
                            Surface(
                                color = if (query.scope == UltraSearchScope.ALL_STORAGE) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        val next = if (query.scope == UltraSearchScope.CURRENT_FOLDER) {
                                            UltraSearchScope.ALL_STORAGE
                                        } else {
                                            UltraSearchScope.CURRENT_FOLDER
                                        }
                                        query = query.copy(scope = next)
                                    }
                                    .testTag("ultrasearch_scope_toggle")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (query.scope == UltraSearchScope.ALL_STORAGE) Icons.Default.Storage else Icons.Default.Folder,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = if (query.scope == UltraSearchScope.ALL_STORAGE) "All" else "Folder",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        Box {
                            IconButton(
                                onClick = { showIndexMenu = true },
                                modifier = Modifier.size(48.dp).testTag("ultrasearch_refresh")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = "Sync or rebuild search cache")
                            }
                            DropdownMenu(
                                expanded = showIndexMenu,
                                onDismissRequest = { showIndexMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Sync newly added files") },
                                    onClick = {
                                        showIndexMenu = false
                                        indexReloadTick++
                                        onShowMessage("Syncing newly added files…")
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Rebuild full storage cache") },
                                    onClick = {
                                        showIndexMenu = false
                                        fullRebuildTick++
                                        onShowMessage("Rebuilding complete storage cache…")
                                    }
                                )
                            }
                        }

                        Box {
                            IconButton(
                                onClick = { showExportMenu = true },
                                enabled = result.hits.isNotEmpty(),
                                modifier = Modifier.size(44.dp).testTag("ultrasearch_export")
                            ) {
                                Icon(Icons.Default.FileDownload, contentDescription = "Export results")
                            }
                            DropdownMenu(
                                expanded = showExportMenu,
                                onDismissRequest = { showExportMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Export as CSV (${result.hits.size} rows)") },
                                    onClick = {
                                        showExportMenu = false
                                        scope.launch {
                                            val saved = withContext(Dispatchers.IO) {
                                                ultraEngine.exportResultsToFile(result.hits, asCsv = true)
                                            }
                                            saved.onSuccess { f -> onShowMessage("Exported CSV: ${f.name}") }
                                                .onFailure { onShowMessage("CSV export failed") }
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Export paths as TXT") },
                                    onClick = {
                                        showExportMenu = false
                                        scope.launch {
                                            val saved = withContext(Dispatchers.IO) {
                                                ultraEngine.exportResultsToFile(result.hits, asCsv = false)
                                            }
                                            saved.onSuccess { f -> onShowMessage("Exported TXT: ${f.name}") }
                                                .onFailure { onShowMessage("TXT export failed") }
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Copy all result paths") },
                                    onClick = {
                                        showExportMenu = false
                                        val txt = ultraEngine.buildTxtExport(result.hits)
                                        clipboard.setText(AnnotatedString(txt))
                                        onShowMessage("Copied ${result.hits.size} paths")
                                    }
                                )
                            }
                        }
                    }

                    // Instant Search Box + Inline Syntax Toggles
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = query.nameQuery,
                            onValueChange = { query = query.copy(nameQuery = it) },
                            placeholder = { Text("Search *.pdf, report OR budget, -temp…", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            singleLine = true,
                            isError = result.regexError != null,
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (query.nameQuery.isNotEmpty()) {
                                    IconButton(onClick = { query = query.copy(nameQuery = "") }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear query")
                                    }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ultrasearch_query_input")
                        )

                        CompactModeToggle(
                            label = ".*",
                            selected = query.useRegex,
                            contentDesc = "Regular expression mode",
                            tag = "ultrasearch_regex_toggle",
                            onClick = { query = query.copy(useRegex = !query.useRegex) }
                        )
                        CompactModeToggle(
                            label = "Aa",
                            selected = query.matchCase,
                            contentDesc = "Match case",
                            tag = "ultrasearch_case_toggle",
                            onClick = { query = query.copy(matchCase = !query.matchCase) }
                        )
                        Surface(
                            color = if (showAdvancedFilters || activeFilterCount > 0) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = if (activeFilterCount > 0) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showAdvancedFilters = !showAdvancedFilters }
                                .testTag("ultrasearch_filters_toggle")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = "Toggle advanced filters",
                                    tint = if (showAdvancedFilters || activeFilterCount > 0) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                                if (activeFilterCount > 0) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primary,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(4.dp)
                                    ) {
                                        Text(
                                            text = "$activeFilterCount",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.padding(horizontal = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    result.regexError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
                        )
                    }

                    // File Category Quick Chips
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth().testTag("ultrasearch_category_row")
                    ) {
                        items(UltraFileCategory.entries) { cat ->
                            FilterChip(
                                selected = query.category == cat,
                                onClick = { query = query.copy(category = cat) },
                                label = { Text(cat.label, style = MaterialTheme.typography.labelMedium) }
                            )
                        }
                    }

                    // Collapsible UltraSearch Advanced Filter Ribbon
                    AnimatedVisibility(visible = showAdvancedFilters) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = query.excludePattern,
                                    onValueChange = { query = query.copy(excludePattern = it) },
                                    label = { Text("Exclude (e.g. *.tmp;cache)") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f).testTag("ultrasearch_exclude_input")
                                )
                                OutlinedTextField(
                                    value = query.contentQuery,
                                    onValueChange = { query = query.copy(contentQuery = it) },
                                    label = { Text("Containing text (Text/Office)") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f).testTag("ultrasearch_content_input")
                                )
                            }

                            // Size presets
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(UltraSizePreset.entries) { preset ->
                                    FilterChip(
                                        selected = query.sizePreset == preset,
                                        onClick = { query = query.copy(sizePreset = preset) },
                                        label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }

                            // Date presets
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(UltraDatePreset.entries) { preset ->
                                    FilterChip(
                                        selected = query.datePreset == preset,
                                        onClick = { query = query.copy(datePreset = preset) },
                                        label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }

                            // Target + Path + Hidden + Reset
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                items(UltraTargetType.entries) { t ->
                                    FilterChip(
                                        selected = query.targetType == t,
                                        onClick = { query = query.copy(targetType = t) },
                                        label = { Text(t.label, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = query.matchFullPath,
                                        onClick = { query = query.copy(matchFullPath = !query.matchFullPath) },
                                        label = { Text("Full path", style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = query.includeHidden,
                                        onClick = { query = query.copy(includeHidden = !query.includeHidden) },
                                        label = { Text("Hidden", style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                                item {
                                    TextButton(
                                        onClick = {
                                            query = UltraSearchQuery(
                                                nameQuery = query.nameQuery,
                                                scope = query.scope,
                                                sortField = query.sortField,
                                                sortAscending = query.sortAscending
                                            )
                                        }
                                    ) {
                                        Text("Reset filters")
                                    }
                                }
                            }
                        }
                    }

                    // Sort, Select-All & Live Summary Strip
                    if (query.isSearchReady()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (isQuerying) {
                                        "Searching…"
                                    } else if (selectedIds.isNotEmpty()) {
                                        "${selectedIds.size} of ${result.hits.size} selected"
                                    } else {
                                        "${result.totalMatchedCount} match${if (result.totalMatchedCount == 1) "" else "es"}"
                                    },
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (selectedIds.isNotEmpty()) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                                if (result.hits.isNotEmpty()) {
                                    Surface(
                                        color = if (allVisibleSelected) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable(enabled = !isBatchDeleting) {
                                                selectedIds = if (allVisibleSelected) {
                                                    emptySet()
                                                } else {
                                                    result.hits.mapTo(LinkedHashSet(result.hits.size)) { it.nodeRef.stableId }
                                                }
                                            }
                                            .testTag("ultrasearch_select_all")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.DoneAll,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp),
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = if (allVisibleSelected) "Clear" else "Select all",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box {
                                    TextButton(onClick = { showSortMenu = true }) {
                                        Text("Sort: ${query.sortField.label}", style = MaterialTheme.typography.labelMedium)
                                    }
                                    DropdownMenu(
                                        expanded = showSortMenu,
                                        onDismissRequest = { showSortMenu = false }
                                    ) {
                                        UltraSortField.entries.forEach { field ->
                                            DropdownMenuItem(
                                                text = { Text(field.label) },
                                                onClick = {
                                                    showSortMenu = false
                                                    val defaultAsc = field != UltraSortField.SIZE && field != UltraSortField.MODIFIED
                                                    query = query.copy(sortField = field, sortAscending = defaultAsc)
                                                }
                                            )
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = { query = query.copy(sortAscending = !query.sortAscending) },
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(
                                        imageVector = if (query.sortAscending) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                                        contentDescription = "Toggle sort order",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (indexStats.isIndexing || isQuerying || isBatchDeleting) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    } else {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                    }
                }
            }
        },
        bottomBar = {
            if (selectedIds.isNotEmpty()) {
                val selectedBytes = remember(selectedHits) {
                    selectedHits.sumOf { if (it.isDirectory) 0L else it.sizeBytes }
                }
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    tonalElevation = 6.dp,
                    shadowElevation = 8.dp,
                    modifier = Modifier.testTag("ultrasearch_selection_bar")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .bottomAndImeSafeInsets()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = { selectedIds = emptySet() },
                            enabled = !isBatchDeleting,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("ultrasearch_clear_selection_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear selection",
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${selectedHits.size} selected",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append(Formatters.formatBytes(selectedBytes))
                                    append(if (prefs.useRecycleBin) " • Moves to Trash" else " • Permanent delete")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Button(
                            onClick = { deleteSelectedHitsNow() },
                            enabled = !isBatchDeleting && selectedHits.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("ultrasearch_batch_delete_btn")
                        ) {
                            if (isBatchDeleting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onError
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Deleting…")
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Delete (${selectedHits.size})", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else if (query.isSearchReady() && !isQuerying) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 4.dp,
                    shadowElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .bottomAndImeSafeInsets()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val shownSuffix = if (result.totalMatchedCount > result.hits.size) {
                            " (showing ${result.hits.size})"
                        } else ""
                        Text(
                            text = "${result.totalMatchedCount} objects$shownSuffix • ${Formatters.formatBytes(result.totalSizeBytes)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("ultrasearch_status_bar")
                        )
                        Text(
                            text = "${result.searchDurationMs} ms",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.primary
                        )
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
                    if (!query.isSearchReady()) Modifier.bottomAndImeSafeInsets()
                    else Modifier
                )
        ) {
            when {
                !query.isSearchReady() -> {
                    UltraSearchStarterPane(
                        recentQueries = recentQueries,
                        onSelectQuery = { q -> query = query.copy(nameQuery = q) },
                        onSelectLargeFiles = {
                            query = query.copy(
                                sizePreset = UltraSizePreset.MB25_TO_100MB,
                                sortField = UltraSortField.SIZE,
                                sortAscending = false
                            )
                        },
                        onSelectToday = {
                            query = query.copy(
                                datePreset = UltraDatePreset.TODAY,
                                sortField = UltraSortField.MODIFIED,
                                sortAscending = false
                            )
                        },
                        onClearRecent = onClearRecentQueries
                    )
                }

                indexStats.isIndexing && result.hits.isEmpty() -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "Scanning storage…",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${indexStats.totalIndexed} items indexed so far. Matches will appear automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                !isQuerying && result.hits.isEmpty() -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "No matching files or folders",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Try wildcards like *.pdf, OR operators, or check storage permissions.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                else -> {
                    val highlightBg = MaterialTheme.colorScheme.secondary.copy(alpha = 0.32f)
                    val highlightTerms = remember(query.nameQuery) {
                        extractHighlightTerms(query.nameQuery)
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().testTag("ultrasearch_results_list")
                    ) {
                        items(result.hits, key = { it.nodeRef.stableId }) { hit ->
                            val (icon, tint) = iconAndTintForHit(hit, palette)
                            val isSelected = hit.nodeRef.stableId in selectedIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                        else Color.Transparent
                                    )
                                    .combinedClickable(
                                        onClick = {
                                            if (selectedIds.isNotEmpty()) {
                                                toggleHitSelection(hit)
                                            } else {
                                                onHitClick(hit)
                                            }
                                        },
                                        onLongClick = { toggleHitSelection(hit) }
                                    )
                                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = tint.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                            tint = tint,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = highlightMatchName(hit.name, highlightTerms, highlightBg),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = hit.pathDisplay,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val sizeLabel = if (hit.isDirectory) "Folder" else Formatters.formatBytes(hit.sizeBytes)
                                        val dateLabel = Formatters.formatDate(hit.lastModified)
                                        Text(
                                            text = if (dateLabel.isNotBlank()) "$sizeLabel • $dateLabel" else sizeLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (!hit.matchedLinePreview.isNullOrBlank()) {
                                        Text(
                                            text = "“${hit.matchedLinePreview}”",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = palette.folderAmber,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = { if (!isBatchDeleting) toggleHitSelection(hit) },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("ultrasearch_item_checkbox_${hit.nodeRef.stableId}")
                                )
                                IconButton(
                                    onClick = { previewHit = hit },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.MoreVert,
                                        contentDescription = "Preview and actions for ${hit.name}"
                                    )
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                        }
                    }
                }
            }
        }
    }

    previewHit?.let { activeHit ->
        UltraSearchPreviewDialog(
            hit = activeHit,
            loadPreview = { h -> ultraEngine.loadQuickPreview(h) },
            onOpen = { onHitClick(activeHit) },
            onLocateInFolder = { onLocateHit(activeHit) },
            onCopyPath = {
                clipboard.setText(AnnotatedString(activeHit.pathDisplay))
                onShowMessage("Copied path")
            },
            onShare = { onShareHit(activeHit) },
            onSendLocalSend = { onSendHitLocalSend(activeHit) },
            onProperties = { onPropertiesHit(activeHit) },
            onDelete = {
                scope.launch {
                    val ok = onDeleteHit(activeHit)
                    if (ok) {
                        withContext(Dispatchers.IO) {
                            ultraEngine.removeSubtreeEverywhere(activeHit.nodeRef)
                        }
                        val deletedPrefix = if (activeHit.isDirectory) {
                            (activeHit.nodeRef as? NodeRef.LocalFile)?.path?.trimEnd('/')?.plus('/')
                        } else null
                        fun isRemoved(ref: NodeRef): Boolean {
                            if (ref.stableId == activeHit.nodeRef.stableId) return true
                            val localPath = (ref as? NodeRef.LocalFile)?.path ?: return false
                            return deletedPrefix != null && localPath.startsWith(deletedPrefix)
                        }
                        folderEntries = folderEntries.filterNot { isRemoved(it.nodeRef) }
                        val remainingHits = result.hits.filterNot { isRemoved(it.nodeRef) }
                        result = result.copy(
                            hits = remainingHits,
                            totalMatchedCount = (result.totalMatchedCount - 1).coerceAtLeast(remainingHits.size),
                            totalSizeBytes = remainingHits.sumOf { if (it.isDirectory) 0L else it.sizeBytes }
                        )
                        selectedIds = selectedIds - activeHit.nodeRef.stableId
                        onShowMessage("Deleted ${activeHit.name}")
                    } else {
                        onShowMessage("Could not delete ${activeHit.name}")
                    }
                }
            },
            onDismiss = { previewHit = null }
        )
    }
}

@Composable
private fun CompactModeToggle(
    label: String,
    selected: Boolean,
    contentDesc: String,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                ),
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun UltraSearchStarterPane(
    recentQueries: List<String>,
    onSelectQuery: (String) -> Unit,
    onSelectLargeFiles: () -> Unit,
    onSelectToday: () -> Unit,
    onClearRecent: () -> Unit
) {
    val examples = listOf(
        "*.pdf" to "All PDFs",
        "*.docx OR *.xlsx OR *.pptx" to "Office Docs",
        "*.jpg OR *.png" to "Images",
        "ext:apk" to "APK Packages",
        "report -draft" to "Exclude word"
    )
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (recentQueries.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                        Text("Recent searches", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                    }
                    TextButton(onClick = onClearRecent) { Text("Clear") }
                }
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(recentQueries) { recent ->
                        FilterChip(
                            selected = false,
                            onClick = { onSelectQuery(recent) },
                            label = { Text(recent) }
                        )
                    }
                }
            }
        }

        item {
            Text(
                text = "Quick presets",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = false,
                    onClick = onSelectToday,
                    label = { Text("Modified today") },
                    colors = FilterChipDefaults.filterChipColors()
                )
                FilterChip(
                    selected = false,
                    onClick = onSelectLargeFiles,
                    label = { Text("Large files (25–100 MB)") }
                )
            }
        }

        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Power query syntax",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "Supports wildcards (* and ?), boolean AND / OR / NOT, -exclude terms, \"exact phrases\", ext:type, regex (.*), and content search inside text & Office files.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(examples) { (pattern, label) ->
                            FilterChip(
                                selected = false,
                                onClick = { onSelectQuery(pattern) },
                                label = { Text("$label ($pattern)", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun iconAndTintForHit(
    hit: SearchHit,
    palette: com.example.ui.theme.XPlorerPalette
): Pair<ImageVector, Color> {
    if (hit.isDirectory) return Icons.Default.Folder to palette.folderAmber
    return when (Formatters.classifyFileIcon(hit.name, false, hit.mimeType)) {
        NodeIconType.PDF_DOC -> Icons.Default.Description to MaterialTheme.colorScheme.error
        NodeIconType.WORD_DOC -> Icons.AutoMirrored.Filled.Article to palette.expandTriangle
        NodeIconType.PPT_DOC -> Icons.Default.Slideshow to palette.apkOrange
        NodeIconType.EXCEL_DOC -> Icons.Default.TableChart to palette.successEmerald
        NodeIconType.IMAGE -> Icons.Default.Image to palette.mediaTeal
        NodeIconType.AUDIO -> Icons.Default.AudioFile to palette.mediaTeal
        NodeIconType.VIDEO -> Icons.Default.VideoFile to palette.mediaTeal
        NodeIconType.ARCHIVE -> Icons.Default.FolderZip to palette.archiveViolet
        NodeIconType.APK -> Icons.Default.Android to palette.apkOrange
        NodeIconType.TEXT_CODE -> Icons.Default.Code to palette.codeIndigo
        else -> Icons.AutoMirrored.Filled.InsertDriveFile to MaterialTheme.colorScheme.onSurfaceVariant
    }
}

private fun extractHighlightTerms(rawQuery: String): List<String> {
    if (rawQuery.isBlank()) return emptyList()
    return rawQuery.split(Regex("\\s+"))
        .map { it.trim('"') }
        .filter { tok ->
            tok.length >= 2 &&
                !tok.equals("AND", true) &&
                !tok.equals("OR", true) &&
                !tok.equals("NOT", true) &&
                !tok.startsWith("-") &&
                !tok.startsWith("!") &&
                !tok.startsWith("ext:", true)
        }
        .map { it.replace("*", "").replace("?", "") }
        .filter { it.length >= 2 }
}

private fun highlightMatchName(name: String, terms: List<String>, highlightBg: Color): AnnotatedString {
    if (terms.isEmpty()) return AnnotatedString(name)
    return buildAnnotatedString {
        append(name)
        val low = name.lowercase(Locale.US)
        for (term in terms) {
            val needle = term.lowercase(Locale.US)
            var idx = low.indexOf(needle)
            while (idx >= 0) {
                addStyle(SpanStyle(background = highlightBg, fontWeight = FontWeight.Bold), idx, idx + needle.length)
                idx = low.indexOf(needle, idx + needle.length)
            }
        }
    }
}
