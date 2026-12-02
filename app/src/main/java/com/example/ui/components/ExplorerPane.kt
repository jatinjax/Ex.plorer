package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.GridModeOption
import com.example.model.NodeRef
import com.example.model.PaneState
import com.example.model.SortBy
import com.example.model.TreeNodeItem
import com.example.ui.theme.LocalAdaptiveUi
import com.example.ui.theme.LocalXPlorerPalette

@Composable
fun ExplorerPane(
    state: PaneState,
    isActive: Boolean,
    showTreeLines: Boolean,
    showPaneBorder: Boolean = false,
    gridMode: GridModeOption = GridModeOption.DISABLED,
    itemHeightPercent: Int = 100,
    filterTriggerToken: Int = 0,
    onActivate: () -> Unit,
    onNavigateUp: () -> Unit,
    onBreadcrumbClick: (Int) -> Unit,
    onFilterChange: (String) -> Unit,
    onSortChange: (SortBy, Boolean) -> Unit,
    onRefresh: () -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onOpenDeepSearch: (String) -> Unit,
    onImportFiles: () -> Unit,
    onNewFolderClick: () -> Unit,
    onItemTap: (TreeNodeItem) -> Unit,
    onItemExpand: (TreeNodeItem) -> Unit,
    onItemSelect: (TreeNodeItem) -> Unit,
    onOpenText: (TreeNodeItem) -> Unit,
    onOpenHex: (TreeNodeItem) -> Unit,
    onOpenWith: (TreeNodeItem) -> Unit,
    onShare: (TreeNodeItem) -> Unit,
    onSendLocalSend: (TreeNodeItem) -> Unit = {},
    onCopyOther: (TreeNodeItem) -> Unit,
    onCopyToClipboard: (TreeNodeItem) -> Unit,
    onMoveOther: (TreeNodeItem) -> Unit,
    onRename: (TreeNodeItem) -> Unit,
    onExtractHere: (TreeNodeItem) -> Unit,
    onExtractToOpposite: (TreeNodeItem) -> Unit = {},
    onExtractCurrentArchive: () -> Unit = {},
    onInstallApk: (TreeNodeItem) -> Unit = {},
    onBrowseApkAsZip: (TreeNodeItem) -> Unit = {},
    onCompress: (TreeNodeItem) -> Unit,
    onNewFolderAt: (TreeNodeItem) -> Unit,
    onNewTextFileAt: (TreeNodeItem) -> Unit,
    onDiskMapAt: (TreeNodeItem) -> Unit,
    onShowOnOpposite: (TreeNodeItem) -> Unit,
    onPlayNode: (TreeNodeItem) -> Unit,
    onFindAt: (TreeNodeItem) -> Unit,
    onDuplicate: (TreeNodeItem) -> Unit,
    onMoveToVault: (TreeNodeItem) -> Unit,
    onBookmark: (TreeNodeItem) -> Unit,
    onAddHomeShortcut: (TreeNodeItem) -> Unit = {},
    onSlideshow: (TreeNodeItem) -> Unit = {},
    onHideToggle: (TreeNodeItem) -> Unit = {},
    onShareOverWifi: (TreeNodeItem) -> Unit = {},
    onPrint: (TreeNodeItem) -> Unit = {},
    onToggleRowAction: (TreeNodeItem) -> Unit = {},
    onProperties: (TreeNodeItem) -> Unit,
    onDelete: (TreeNodeItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalXPlorerPalette.current
    val adaptiveUi = LocalAdaptiveUi.current
    val breadcrumbInk = if (palette.breadcrumbPillBg.luminance() > 0.42f && palette.breadcrumbPillBg.alpha >= 0.7f) {
        Color.Black.copy(alpha = 0.90f)
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    var showFilterBar by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    val isVirtualMainScreen = state.currentRootRef is NodeRef.VirtualRoot ||
        state.currentRootRef is NodeRef.NetworkSection ||
        state.currentRootRef is NodeRef.WifiSharingSection

    LaunchedEffect(state.currentRootRef) {
        if (isVirtualMainScreen) {
            showFilterBar = false
        }
    }

    LaunchedEffect(filterTriggerToken) {
        if (filterTriggerToken > 0 && !isVirtualMainScreen) {
            showFilterBar = !showFilterBar
        }
    }

    BackHandler(enabled = isActive && (showFilterBar || state.filterQuery.isNotEmpty())) {
        showFilterBar = false
        if (state.filterQuery.isNotEmpty()) {
            onFilterChange("")
        }
    }

    val borderStroke = if (showPaneBorder) {
        if (isActive) BorderStroke(1.5.dp, palette.activePaneBorder)
        else BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    } else null

    Surface(
        modifier = modifier
            .fillMaxSize()
            .clickable(onClick = onActivate)
            .testTag("pane_${state.side.name.lowercase()}"),
        shape = RoundedCornerShape(if (showPaneBorder) 6.dp else 0.dp),
        color = palette.paneBackground,
        border = borderStroke
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Signature X-plore rounded breadcrumb pill header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 2.dp, top = 4.dp, bottom = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val pillShape = RoundedCornerShape(6.dp)
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Row(
                        modifier = Modifier
                            .clip(pillShape)
                            .background(palette.breadcrumbPillBg)
                            .border(
                                BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)),
                                pillShape
                            )
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val focusedRootItem = if (state.breadcrumbs.size == 1 && state.currentRootRef is NodeRef.VirtualRoot) {
                            state.items.firstOrNull { it.id == state.focusedId } ?: state.items.firstOrNull()
                        } else null

                        if (state.breadcrumbs.size > 1 || state.expandedIds.isNotEmpty()) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Parent folder",
                                tint = breadcrumbInk,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable { onActivate(); onNavigateUp() }
                                    .testTag("up_${state.side.name.lowercase()}")
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        } else if (focusedRootItem != null) {
                            NodeSmallIcon(iconType = focusedRootItem.iconType, size = 16.dp)
                            Spacer(modifier = Modifier.width(5.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Default.PhoneAndroid,
                                contentDescription = null,
                                tint = breadcrumbInk.copy(alpha = 0.85f),
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }

                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (focusedRootItem != null) {
                                val isWebStorageChild = focusedRootItem.nodeRef is NodeRef.AddCloudStorageAction ||
                                    focusedRootItem.nodeRef is NodeRef.CloudAccountRoot ||
                                    focusedRootItem.nodeRef is NodeRef.CloudItem
                                if (isWebStorageChild) {
                                    Text(
                                        text = "Web storage",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.Normal,
                                            fontSize = 12.5.sp
                                        ),
                                        color = breadcrumbInk.copy(alpha = 0.85f),
                                        maxLines = 1
                                    )
                                    Text(
                                        text = " › ",
                                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.5.sp),
                                        color = breadcrumbInk.copy(alpha = 0.65f)
                                    )
                                }
                                Text(
                                    text = focusedRootItem.name,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 13.sp
                                    ),
                                    color = breadcrumbInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clickable { onActivate(); onBreadcrumbClick(0) }
                                )
                            } else {
                                state.breadcrumbs.forEachIndexed { idx, (label, _) ->
                                    if (idx > 0) {
                                        Text(
                                            text = " / ",
                                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                                            color = breadcrumbInk.copy(alpha = 0.7f)
                                        )
                                    }
                                    val isLast = idx == state.breadcrumbs.lastIndex
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                                            fontSize = 12.5.sp
                                        ),
                                        color = breadcrumbInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .clickable { onActivate(); onBreadcrumbClick(idx) }
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(4.dp))

                IconButton(
                    onClick = {
                        onActivate()
                        if (isVirtualMainScreen) {
                            onOpenDeepSearch("")
                        } else {
                            showFilterBar = !showFilterBar
                        }
                    },
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("filter_toggle_${state.side.name.lowercase()}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = if (isVirtualMainScreen) "Search all files and folders" else "Filter or search",
                        tint = if (showFilterBar || state.filterQuery.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Box {
                    IconButton(
                        onClick = { onActivate(); showSortMenu = true },
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("sort_${state.side.name.lowercase()}")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Sort,
                            contentDescription = "Sort options",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                        SortBy.entries.forEach { sortOption ->
                            val isCurrent = state.sortBy == sortOption
                            val arrow = if (isCurrent) (if (state.sortAscending) " ↑" else " ↓") else ""
                            DropdownMenuItem(
                                text = { Text("${sortOption.label}$arrow") },
                                onClick = {
                                    showSortMenu = false
                                    val nextAsc = if (isCurrent) !state.sortAscending else true
                                    onSortChange(sortOption, nextAsc)
                                }
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Deep Search...") },
                            onClick = { showSortMenu = false; onOpenDeepSearch(state.filterQuery) }
                        )
                        DropdownMenuItem(
                            text = { Text("Select All") },
                            onClick = { showSortMenu = false; onSelectAll() }
                        )
                        if (state.selectedIds.isNotEmpty()) {
                            DropdownMenuItem(
                                text = { Text("Clear Selection") },
                                onClick = { showSortMenu = false; onClearSelection() }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Refresh") },
                            onClick = { showSortMenu = false; onRefresh() }
                        )
                    }
                }
            }

            if (showFilterBar && !isVirtualMainScreen) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    OutlinedTextField(
                        value = state.filterQuery,
                        onValueChange = onFilterChange,
                        placeholder = { Text("Search files & subfolders…", style = MaterialTheme.typography.bodySmall) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { onOpenDeepSearch(state.filterQuery) }
                        ),
                        trailingIcon = {
                            if (state.filterQuery.isNotEmpty()) {
                                IconButton(onClick = { onFilterChange("") }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear search", modifier = Modifier.size(16.dp))
                                }
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("filter_input_${state.side.name.lowercase()}")
                    )
                    IconButton(
                        onClick = {
                            val typed = state.filterQuery
                            showFilterBar = false
                            onOpenDeepSearch(typed)
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("filter_deep_search_${state.side.name.lowercase()}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Open full Instant Search",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (state.selectedIds.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.selectedRowBg)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${state.selectedIds.size} selected",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = palette.folderAmber
                    )
                    Row {
                        IconButton(onClick = onSelectAll, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.SelectAll, contentDescription = "Select all", modifier = Modifier.size(15.dp))
                        }
                        IconButton(onClick = onClearSelection, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Clear selection", modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }

            if (state.isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
            } else {
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            }

            if (state.currentRootRef is NodeRef.ZipArchive && state.currentRootRef.entryPath.isEmpty()) {
                Surface(
                    color = palette.archiveViolet.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderZip,
                                contentDescription = null,
                                tint = palette.archiveViolet,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Archive contents preview",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(
                            onClick = { onActivate(); onExtractCurrentArchive() },
                            modifier = Modifier.testTag("archive_extract_all_btn")
                        ) {
                            Text("Extract all", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            }

            if (state.items.isEmpty() && !state.isLoading) {
                Column(modifier = Modifier.weight(1f)) {
                    if (state.breadcrumbs.size > 1) {
                        val parentLabel = state.breadcrumbs[state.breadcrumbs.lastIndex - 1].first
                        ParentUpRow(
                            parentName = parentLabel,
                            onClick = { onActivate(); onNavigateUp() }
                        )
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    }
                    EmptyPanePlaceholder(
                        canWrite = state.currentRootRef is NodeRef.LocalFile || state.currentRootRef is NodeRef.SafDoc,
                        activeSearchQuery = state.filterQuery,
                        onClearSearch = { onFilterChange("") },
                        onSearchAllStorage = { onOpenDeepSearch(state.filterQuery) },
                        onNewFolder = onNewFolderClick,
                        onImport = onImportFiles,
                        onRefresh = onRefresh
                    )
                }
            } else {
                val canWriteInPane = state.currentRootRef is NodeRef.LocalFile || state.currentRootRef is NodeRef.SafDoc
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .then(if (showFilterBar) Modifier.imePadding() else Modifier)
                ) {
                    val useGrid = !isVirtualMainScreen && (
                        gridMode == GridModeOption.ENABLED ||
                            (gridMode == GridModeOption.AUTO && maxWidth >= 420.dp)
                        )
                    val listState = rememberLazyListState()
                    val gridState = rememberLazyGridState()

                    LaunchedEffect(state.currentRootRef, state.focusedId, state.items.size, useGrid) {
                        val fid = state.focusedId ?: return@LaunchedEffect
                        val idx = state.items.indexOfFirst { it.id == fid }
                        if (idx >= 0) {
                            val offset = if (state.breadcrumbs.size > 1) 1 else 0
                            val targetPos = idx + offset
                            if (useGrid) {
                                val visible = gridState.layoutInfo.visibleItemsInfo.any { it.index == targetPos }
                                if (!visible) {
                                    gridState.scrollToItem(targetPos)
                                }
                            } else {
                                val visible = listState.layoutInfo.visibleItemsInfo.any { it.index == targetPos }
                                if (!visible) {
                                    listState.scrollToItem(targetPos)
                                }
                            }
                        }
                    }

                    if (useGrid) {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Adaptive(adaptiveUi.gridMinTileWidth),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (state.breadcrumbs.size > 1) {
                                item(key = "parent_up_row", span = { GridItemSpan(maxLineSpan) }) {
                                    val parentLabel = state.breadcrumbs[state.breadcrumbs.lastIndex - 1].first
                                    ParentUpRow(
                                        parentName = parentLabel,
                                        onClick = { onActivate(); onNavigateUp() }
                                    )
                                }
                            }
                            gridItems(items = state.items, key = { it.id }) { item ->
                                TreeGridTile(
                                    item = item,
                                    activeSide = state.side,
                                    selectedCount = state.selectedIds.size,
                                    canWriteInPane = canWriteInPane,
                                    isFocused = item.id == state.focusedId,
                                    isPaneActive = isActive,
                                    onTap = { onActivate(); onItemTap(item) },
                                    onToggleSelect = { onActivate(); onItemSelect(item) },
                                    onShowDetails = { onProperties(item) },
                                    onDiskMap = { onDiskMapAt(item) },
                                    onShowOnOpposite = { onShowOnOpposite(item) },
                                    onOpenText = { onOpenText(item) },
                                    onOpenHex = { onOpenHex(item) },
                                    onOpenWith = { onOpenWith(item) },
                                    onShare = { onShare(item) },
                                    onSendLocalSend = { onSendLocalSend(item) },
                                    onCopyOther = { onCopyOther(item) },
                                    onCopyToClipboard = { onCopyToClipboard(item) },
                                    onMoveOther = { onMoveOther(item) },
                                    onRename = { onRename(item) },
                                    onExtractHere = { onExtractHere(item) },
                                    onExtractToOpposite = { onExtractToOpposite(item) },
                                    onInstallApk = { onInstallApk(item) },
                                    onBrowseApkAsZip = { onBrowseApkAsZip(item) },
                                    onCompress = { onCompress(item) },
                                    onNewFolder = { onNewFolderAt(item) },
                                    onNewTextFile = { onNewTextFileAt(item) },
                                    onPlay = { onPlayNode(item) },
                                    onFind = { onFindAt(item) },
                                    onDuplicate = { onDuplicate(item) },
                                    onMoveToVault = { onMoveToVault(item) },
                                    onBookmark = { onBookmark(item) },
                                    onAddHomeShortcut = { onAddHomeShortcut(item) },
                                    onSlideshow = { onSlideshow(item) },
                                    onHideToggle = { onHideToggle(item) },
                                    onShareOverWifi = { onShareOverWifi(item) },
                                    onPrint = { onPrint(item) },
                                    onDelete = { onDelete(item) }
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            if (state.breadcrumbs.size > 1) {
                                item(key = "parent_up_row") {
                                    val parentLabel = state.breadcrumbs[state.breadcrumbs.lastIndex - 1].first
                                    ParentUpRow(
                                        parentName = parentLabel,
                                        onClick = { onActivate(); onNavigateUp() }
                                    )
                                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                                }
                            }
                            items(items = state.items, key = { it.id }) { item ->
                                TreeFileRow(
                                    item = item,
                                    activeSide = state.side,
                                    selectedCount = state.selectedIds.size,
                                    canWriteInPane = canWriteInPane,
                                    showTreeLines = showTreeLines,
                                    itemHeightPercent = itemHeightPercent,
                                    isFocused = item.id == state.focusedId,
                                    isPaneActive = isActive,
                                    onTap = { onActivate(); onItemTap(item) },
                                    onToggleExpand = { onActivate(); onItemExpand(item) },
                                    onToggleSelect = { onActivate(); onItemSelect(item) },
                                    onShowDetails = { onProperties(item) },
                                    onDiskMap = { onDiskMapAt(item) },
                                    onShowOnOpposite = { onShowOnOpposite(item) },
                                    onOpenText = { onOpenText(item) },
                                    onOpenHex = { onOpenHex(item) },
                                    onOpenWith = { onOpenWith(item) },
                                    onShare = { onShare(item) },
                                    onSendLocalSend = { onSendLocalSend(item) },
                                    onCopyOther = { onCopyOther(item) },
                                    onCopyToClipboard = { onCopyToClipboard(item) },
                                    onMoveOther = { onMoveOther(item) },
                                    onRename = { onRename(item) },
                                    onExtractHere = { onExtractHere(item) },
                                    onExtractToOpposite = { onExtractToOpposite(item) },
                                    onInstallApk = { onInstallApk(item) },
                                    onBrowseApkAsZip = { onBrowseApkAsZip(item) },
                                    onCompress = { onCompress(item) },
                                    onNewFolder = { onNewFolderAt(item) },
                                    onNewTextFile = { onNewTextFileAt(item) },
                                    onPlay = { onPlayNode(item) },
                                    onFind = { onFindAt(item) },
                                    onDuplicate = { onDuplicate(item) },
                                    onMoveToVault = { onMoveToVault(item) },
                                    onBookmark = { onBookmark(item) },
                                    onAddHomeShortcut = { onAddHomeShortcut(item) },
                                    onSlideshow = { onSlideshow(item) },
                                    onHideToggle = { onHideToggle(item) },
                                    onShareOverWifi = { onShareOverWifi(item) },
                                    onPrint = { onPrint(item) },
                                    onToggleRowAction = { onToggleRowAction(item) },
                                    onDelete = { onDelete(item) }
                                )
                                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyPanePlaceholder(
    canWrite: Boolean,
    activeSearchQuery: String = "",
    onClearSearch: () -> Unit = {},
    onSearchAllStorage: () -> Unit = {},
    onNewFolder: () -> Unit,
    onImport: () -> Unit,
    onRefresh: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (activeSearchQuery.isNotBlank()) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(34.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "No matches for \"${activeSearchQuery.trim()}\"",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(onClick = onSearchAllStorage) {
                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Instant Search", style = MaterialTheme.typography.labelMedium)
                }
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(onClick = onClearSearch) {
                    Text("Clear filter", style = MaterialTheme.typography.labelMedium)
                }
            } else {
                Icon(
                    imageVector = Icons.Default.FolderOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.size(34.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Empty",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (canWrite) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(onClick = onNewFolder) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("New", style = MaterialTheme.typography.labelMedium)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = onImport,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Import", style = MaterialTheme.typography.labelMedium)
                    }
                } else {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(onClick = onRefresh) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Refresh", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
