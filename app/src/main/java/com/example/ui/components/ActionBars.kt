package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SyncAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.DEFAULT_RAIL_BUTTONS
import com.example.model.PaneSide
import com.example.model.PortraitToolbarButton
import com.example.ui.theme.DeviceWidthClass
import com.example.ui.theme.LocalAdaptiveUi
import com.example.ui.theme.LocalXPlorerPalette
import com.example.ui.theme.bottomBarSafeInsets
import com.example.ui.theme.topBarSafeInsets
import com.example.viewmodel.AudioPlayerState

val RailArrowUpIcon: ImageVector = Icons.Default.KeyboardArrowUp
val RailArrowDownIcon: ImageVector = Icons.Default.KeyboardArrowDown

@Composable
fun XPlorerTopBar(
    activePane: PaneSide,
    canNavigateUp: Boolean,
    isSplitView: Boolean,
    resolutionScale: Float,
    portraitToolbarButtons: Set<PortraitToolbarButton> = setOf(PortraitToolbarButton.SWITCH_PANE),
    onBackClick: () -> Unit,
    onSwitchPane: () -> Unit,
    onToggleSplitView: () -> Unit,
    onSwapPanes: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenDiskMap: () -> Unit,
    onOpenAppManager: () -> Unit,
    onOpenWifiShare: () -> Unit,
    onOpenFtpServer: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onOpenLocalSend: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenTrash: () -> Unit,
    onLinkSafFolder: () -> Unit,
    onOpenResolution: () -> Unit,
    onOpenThemes: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val palette = LocalXPlorerPalette.current
    val adaptiveUi = LocalAdaptiveUi.current
    val compactBtnSize = if (adaptiveUi.widthClass == DeviceWidthClass.ULTRA_COMPACT) 40.dp else 44.dp
    var showToolsMenu by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .topBarSafeInsets()
                .defaultMinSize(minHeight = 48.dp)
                .padding(horizontal = adaptiveUi.topBarHorizontalPadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBackClick,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("top_back_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = if (canNavigateUp) "Parent folder" else "Switch pane",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(2.dp))

            Text(
                text = "Ex.plorer",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Normal,
                    fontSize = if (adaptiveUi.widthClass == DeviceWidthClass.ULTRA_COMPACT) 18.sp else 20.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            if (PortraitToolbarButton.FIND in portraitToolbarButtons) {
                IconButton(
                    onClick = onOpenSearch,
                    modifier = Modifier
                        .size(compactBtnSize)
                        .testTag("top_find_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Find files",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (PortraitToolbarButton.DISK_MAP in portraitToolbarButtons) {
                IconButton(
                    onClick = onOpenDiskMap,
                    modifier = Modifier
                        .size(compactBtnSize)
                        .testTag("top_diskmap_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.PieChart,
                        contentDescription = "Disk map",
                        tint = palette.folderAmber,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (PortraitToolbarButton.SWAP_PANES in portraitToolbarButtons) {
                IconButton(
                    onClick = onSwapPanes,
                    modifier = Modifier
                        .size(compactBtnSize)
                        .testTag("top_swap_panes_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.SwapHoriz,
                        contentDescription = "Swap panes",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (PortraitToolbarButton.SPLIT_VIEW in portraitToolbarButtons) {
                IconButton(
                    onClick = onToggleSplitView,
                    modifier = Modifier
                        .size(compactBtnSize)
                        .testTag("top_split_view_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.ViewColumn,
                        contentDescription = "Toggle split view",
                        tint = if (isSplitView) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (isSplitView || PortraitToolbarButton.SWITCH_PANE in portraitToolbarButtons) {
                IconButton(
                    onClick = onSwitchPane,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("top_switch_pane_btn")
                ) {
                    DualPhoneSwitchIcon(
                        activeSide = activePane,
                        primaryColor = palette.successEmerald,
                        secondaryColor = palette.expandTriangle,
                        arrowColor = palette.folderAmber
                    )
                }
            }

            IconButton(
                onClick = onOpenThemes,
                modifier = Modifier
                    .size(44.dp)
                    .testTag("top_themes_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.Palette,
                    contentDescription = "Themes",
                    tint = palette.folderAmber,
                    modifier = Modifier.size(21.dp)
                )
            }

            Box {
                IconButton(
                    onClick = { showToolsMenu = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("top_tools_menu_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Tools and settings",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp)
                    )
                }
                DropdownMenu(expanded = showToolsMenu, onDismissRequest = { showToolsMenu = false }) {
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        text = { Text("Search Files") },
                        onClick = { showToolsMenu = false; onOpenSearch() }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.CreateNewFolder, contentDescription = null) },
                        text = { Text("Link Device Folder") },
                        onClick = { showToolsMenu = false; onLinkSafFolder() }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.PieChart, contentDescription = null) },
                        text = { Text("Disk Map") },
                        onClick = { showToolsMenu = false; onOpenDiskMap() }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.Apps, contentDescription = null) },
                        text = { Text("App Manager") },
                        onClick = { showToolsMenu = false; onOpenAppManager() }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.Wifi, contentDescription = null) },
                        text = { Text("Wi-Fi File Server") },
                        onClick = { showToolsMenu = false; onOpenWifiShare() }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.Dns, contentDescription = null) },
                        text = { Text("FTP Server") },
                        onClick = { showToolsMenu = false; onOpenFtpServer() }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.History, contentDescription = null) },
                        text = { Text("History") },
                        onClick = { showToolsMenu = false; onOpenHistory() }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.WifiTethering, contentDescription = null) },
                        text = { Text("LocalSend (Share / Receive)") },
                        onClick = { showToolsMenu = false; onOpenLocalSend() }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                        text = { Text("Vault") },
                        onClick = { showToolsMenu = false; onOpenVault() }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.DeleteSweep, contentDescription = null) },
                        text = { Text("Recycle Bin") },
                        onClick = { showToolsMenu = false; onOpenTrash() }
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.SwapHoriz, contentDescription = null) },
                        text = { Text("Swap Left ↔ Right Panes") },
                        onClick = { showToolsMenu = false; onSwapPanes() }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.ViewColumn, contentDescription = null) },
                        text = { Text(if (isSplitView) "Classic Peeking Dual-Pane" else "Side-by-Side Split View") },
                        onClick = { showToolsMenu = false; onToggleSplitView() }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.AspectRatio, contentDescription = null) },
                        text = { Text("Resolution / Scale (${(resolutionScale * 100).toInt()}%)") },
                        onClick = { showToolsMenu = false; onOpenResolution() }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.Palette, contentDescription = null) },
                        text = { Text("Themes") },
                        onClick = { showToolsMenu = false; onOpenThemes() }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.AdminPanelSettings, contentDescription = null) },
                        text = { Text("Permissions & Access") },
                        onClick = { showToolsMenu = false; onOpenPermissions() }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null) },
                        text = { Text("Configuration") },
                        onClick = { showToolsMenu = false; onOpenSettings() }
                    )
                }
            }
        }
    }
}

@Composable
private fun DualPhoneSwitchIcon(
    activeSide: PaneSide,
    primaryColor: Color,
    secondaryColor: Color,
    arrowColor: Color
) {
    Box(modifier = Modifier.size(28.dp), contentAlignment = Alignment.Center) {
        Icon(
            imageVector = Icons.Default.PhoneAndroid,
            contentDescription = null,
            tint = secondaryColor,
            modifier = Modifier
                .size(18.dp)
                .offset(x = (-3).dp, y = (-2).dp)
        )
        Icon(
            imageVector = Icons.Default.PhoneAndroid,
            contentDescription = null,
            tint = primaryColor,
            modifier = Modifier
                .size(18.dp)
                .offset(x = 3.dp, y = 2.dp)
        )
        Icon(
            imageVector = if (activeSide == PaneSide.LEFT) Icons.AutoMirrored.Filled.ArrowForward else Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "Switch pane",
            tint = arrowColor,
            modifier = Modifier
                .size(14.dp)
                .offset(y = 3.dp)
        )
    }
}

@Composable
fun RailButtonSmallIcon(id: String, size: Dp = 20.dp) {
    val palette = LocalXPlorerPalette.current
    val (icon, tint) = when (id) {
        "show_details" -> Icons.Default.Info to palette.expandTriangle
        "filter" -> Icons.Default.FilterAlt to palette.successEmerald
        "home" -> Icons.Default.Home to Color(0xFFD32F2F)
        "bookmarks" -> Icons.Default.Bookmark to palette.folderAmber
        "up_dir" -> Icons.AutoMirrored.Filled.Reply to palette.successEmerald
        "switch_pane" -> Icons.Default.PhoneAndroid to palette.successEmerald
        "disk_map" -> Icons.Default.PieChart to palette.folderAmber
        "show_other_pane" -> Icons.Default.SwapHoriz to palette.mediaTeal
        "rename" -> Icons.Default.Edit to palette.expandTriangle
        "copy" -> Icons.Default.ContentCopy to palette.mediaTeal
        "paste" -> Icons.Default.ContentPaste to palette.successEmerald
        "clipboard" -> Icons.AutoMirrored.Filled.Assignment to palette.folderAmber
        "move" -> Icons.AutoMirrored.Filled.DriveFileMove to palette.successEmerald
        "zip" -> Icons.Default.FolderZip to palette.archiveViolet
        "delete" -> Icons.Default.Delete to MaterialTheme.colorScheme.error
        "new_folder" -> Icons.Default.CreateNewFolder to palette.folderAmber
        "play" -> Icons.Default.PlayCircle to palette.expandTriangle
        "wifi_server" -> Icons.Default.Wifi to palette.expandTriangle
        "ftp_server" -> Icons.Default.Dns to palette.archiveViolet
        "share" -> Icons.Default.Share to palette.folderAmber
        "new_text_file" -> Icons.AutoMirrored.Filled.NoteAdd to Color(0xFFE53935)
        "show_hidden" -> Icons.Default.Visibility to palette.expandTriangle
        "sort_by" -> Icons.AutoMirrored.Filled.Sort to MaterialTheme.colorScheme.error
        "find" -> Icons.Default.Search to MaterialTheme.colorScheme.onSurfaceVariant
        "config" -> Icons.Default.Settings to palette.expandTriangle
        "key_shortcuts" -> Icons.Default.Keyboard to MaterialTheme.colorScheme.onSurfaceVariant
        "configure_buttons" -> Icons.Default.Tune to palette.folderAmber
        "step_back" -> Icons.AutoMirrored.Filled.Undo to palette.folderAmber
        "step_forward" -> Icons.AutoMirrored.Filled.Redo to palette.expandTriangle
        "history" -> Icons.Default.History to palette.expandTriangle
        "exit" -> Icons.AutoMirrored.Filled.ExitToApp to Color(0xFFD32F2F)
        "refresh" -> Icons.Default.Refresh to palette.successEmerald
        "localsend" -> Icons.Default.WifiTethering to palette.mediaTeal
        "resolution" -> Icons.Default.AspectRatio to palette.mediaTeal
        "themes" -> Icons.Default.Palette to palette.archiveViolet
        else -> Icons.Default.Settings to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(size)
    )
}

@Composable
fun PeekingClassicSidebar(
    activePane: PaneSide,
    oppositePaneLabel: String,
    oppositePaneIcon: com.example.model.NodeIconType = com.example.model.NodeIconType.ROOT_STORAGE,
    buttonOrder: List<String> = DEFAULT_RAIL_BUTTONS.map { it.id },
    hiddenRailButtons: Set<String> = emptySet(),
    longPressActions: Map<String, String> = emptyMap(),
    canNavigateUp: Boolean,
    hasTarget: Boolean,
    selectedCount: Int = 0,
    canWriteHere: Boolean,
    clipboardCount: Int,
    showHidden: Boolean,
    resolutionScale: Float,
    onSwitchPane: () -> Unit,
    onExecuteRailAction: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalXPlorerPalette.current
    val adaptiveUi = LocalAdaptiveUi.current
    val isSidebarOnRight = activePane == PaneSide.LEFT
    val outerEdgeSide = if (isSidebarOnRight) WindowInsetsSides.End else WindowInsetsSides.Start

    val orderedVisibleIds = remember(buttonOrder, hiddenRailButtons) {
        val allKnown = DEFAULT_RAIL_BUTTONS.map { it.id }
        val merged = buttonOrder.filter { it in allKnown } + allKnown.filter { it !in buttonOrder }
        merged.filter { it !in hiddenRailButtons }
    }

    Column(
        modifier = modifier
            .background(palette.railBackground)
            .windowInsetsPadding(
                WindowInsets.navigationBars
                    .union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Bottom + outerEdgeSide)
            )
            .width(adaptiveUi.peekingSidebarWidth)
            .fillMaxHeight()
    ) {
        // Top Peeking Opposite Pane Tab + Slate Gutter Arrow
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (adaptiveUi.isShortHeight) 96.dp else 132.dp)
                .clickable(onClick = onSwitchPane)
                .testTag("peek_switch_pane_tab")
        ) {
            val gutterStrip: @Composable () -> Unit = {
                Box(
                    modifier = Modifier
                        .width(18.dp)
                        .fillMaxHeight()
                        .background(palette.gutterBackground),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isSidebarOnRight) Icons.AutoMirrored.Filled.ArrowForward else Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Switch to opposite pane",
                        tint = palette.expandTriangle,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            val peekingPaneSliver: @Composable () -> Unit = {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(top = 6.dp, bottom = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (isSidebarOnRight) {
                        NodeSmallIcon(iconType = oppositePaneIcon, size = 20.dp)
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Text(
                                text = oppositePaneLabel,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Normal
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.rotate90Layout()
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Text(
                                text = oppositePaneLabel,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Normal
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.rotateNeg90Layout()
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        NodeSmallIcon(iconType = oppositePaneIcon, size = 20.dp)
                    }
                }
            }

            if (isSidebarOnRight) {
                gutterStrip()
                peekingPaneSliver()
            } else {
                peekingPaneSliver()
                gutterStrip()
            }
        }

        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))

        // Scrollable Vertical Action Rail driven by Configure buttons order, visibility & long-press bindings
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            orderedVisibleIds.forEach { buttonId ->
                val spec = railVisualSpec(
                    id = buttonId,
                    palette = palette,
                    canNavigateUp = canNavigateUp,
                    hasTarget = hasTarget,
                    selectedCount = selectedCount,
                    canWriteHere = canWriteHere,
                    clipboardCount = clipboardCount,
                    showHidden = showHidden,
                    resolutionScale = resolutionScale
                )
                val lpAction = longPressActions[buttonId]?.takeIf { it.isNotBlank() }
                ClassicRailItem(
                    icon = spec.icon,
                    label = spec.label,
                    enabled = spec.enabled,
                    tint = spec.tint,
                    onClick = { onExecuteRailAction(buttonId) },
                    onLongClick = lpAction?.let { act -> { onExecuteRailAction(act) } },
                    tag = "classic_${buttonId}_btn"
                )
            }
        }
    }
}

private data class RailVisualSpec(
    val icon: ImageVector,
    val label: String,
    val enabled: Boolean,
    val tint: Color
)

@Composable
private fun railVisualSpec(
    id: String,
    palette: com.example.ui.theme.XPlorerPalette,
    canNavigateUp: Boolean,
    hasTarget: Boolean,
    selectedCount: Int,
    canWriteHere: Boolean,
    clipboardCount: Int,
    showHidden: Boolean,
    resolutionScale: Float
): RailVisualSpec = when (id) {
    "show_details" -> RailVisualSpec(Icons.Default.Info, "Details", hasTarget, palette.expandTriangle)
    "filter" -> RailVisualSpec(Icons.Default.FilterAlt, "Filter", true, palette.successEmerald)
    "home" -> RailVisualSpec(Icons.Default.Home, "Home", true, Color(0xFFD32F2F))
    "bookmarks" -> RailVisualSpec(Icons.Default.Bookmark, "Bookmarks", true, palette.folderAmber)
    "up_dir" -> RailVisualSpec(Icons.AutoMirrored.Filled.Undo, "Up dir", canNavigateUp, palette.successEmerald)
    "switch_pane" -> RailVisualSpec(Icons.Default.PhoneAndroid, "Switch\npane", true, palette.successEmerald)
    "disk_map" -> RailVisualSpec(Icons.Default.PieChart, "Disk map", true, palette.folderAmber)
    "show_other_pane" -> RailVisualSpec(Icons.Default.SwapHoriz, "Show in\nother", hasTarget, palette.mediaTeal)
    "rename" -> RailVisualSpec(Icons.Default.Edit, "Rename", hasTarget, palette.expandTriangle)
    "copy" -> RailVisualSpec(
        Icons.Default.ContentCopy,
        if (selectedCount > 1) "Copy ($selectedCount)" else "Copy",
        hasTarget,
        palette.mediaTeal
    )
    "paste" -> RailVisualSpec(
        Icons.Default.ContentPaste,
        if (clipboardCount > 0) "Paste ($clipboardCount)" else "Paste",
        true,
        if (clipboardCount > 0 && canWriteHere) palette.successEmerald else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    )
    "clipboard" -> {
        val showPasteMode = clipboardCount > 0 && selectedCount == 0
        RailVisualSpec(
            if (showPasteMode) Icons.Default.ContentPaste else Icons.AutoMirrored.Filled.Assignment,
            if (showPasteMode) "Paste ($clipboardCount)" else if (selectedCount > 1) "Clip ($selectedCount)" else "Clipboard",
            clipboardCount > 0 || hasTarget,
            if (showPasteMode) palette.successEmerald else palette.folderAmber
        )
    }
    "move" -> RailVisualSpec(Icons.AutoMirrored.Filled.DriveFileMove, "Move", hasTarget, palette.successEmerald)
    "zip" -> RailVisualSpec(Icons.Default.FolderZip, "Create ZIP", hasTarget, palette.archiveViolet)
    "delete" -> RailVisualSpec(Icons.Default.Delete, "Delete", hasTarget, MaterialTheme.colorScheme.error)
    "new_folder" -> RailVisualSpec(Icons.Default.CreateNewFolder, "New folder", canWriteHere, palette.folderAmber)
    "play" -> RailVisualSpec(Icons.Default.PlayCircle, "Play", hasTarget, palette.expandTriangle)
    "wifi_server" -> RailVisualSpec(Icons.Default.Wifi, "WiFi server", true, palette.expandTriangle)
    "ftp_server" -> RailVisualSpec(Icons.Default.Dns, "FTP server", true, palette.archiveViolet)
    "share" -> RailVisualSpec(Icons.Default.Share, "Share", hasTarget, palette.folderAmber)
    "new_text_file" -> RailVisualSpec(Icons.AutoMirrored.Filled.NoteAdd, "New text\nfile", canWriteHere, palette.codeIndigo)
    "show_hidden" -> RailVisualSpec(
        if (showHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
        "Show\nhidden",
        true,
        if (showHidden) palette.expandTriangle else MaterialTheme.colorScheme.onSurfaceVariant
    )
    "sort_by" -> RailVisualSpec(Icons.AutoMirrored.Filled.Sort, "Sort by", true, MaterialTheme.colorScheme.error)
    "find" -> RailVisualSpec(Icons.Default.Search, "Find", true, MaterialTheme.colorScheme.onSurfaceVariant)
    "config" -> RailVisualSpec(Icons.Default.Settings, "Config", true, palette.expandTriangle)
    "key_shortcuts" -> RailVisualSpec(Icons.Default.Keyboard, "Key\nshortcuts", true, MaterialTheme.colorScheme.onSurfaceVariant)
    "configure_buttons" -> RailVisualSpec(Icons.Default.Tune, "Configure\nbuttons", true, palette.folderAmber)
    "step_back" -> RailVisualSpec(Icons.AutoMirrored.Filled.Undo, "Step back", true, palette.folderAmber)
    "history" -> RailVisualSpec(Icons.Default.History, "History", true, palette.expandTriangle)
    "exit" -> RailVisualSpec(Icons.AutoMirrored.Filled.ExitToApp, "Exit", true, MaterialTheme.colorScheme.error)
    "refresh" -> RailVisualSpec(Icons.Default.Refresh, "Refresh", true, palette.successEmerald)
    "localsend" -> RailVisualSpec(Icons.Default.WifiTethering, "LocalSend", true, palette.mediaTeal)
    "resolution" -> RailVisualSpec(Icons.Default.AspectRatio, "Scale\n${(resolutionScale * 100).toInt()}%", true, palette.mediaTeal)
    "themes" -> RailVisualSpec(Icons.Default.Palette, "Themes", true, palette.archiveViolet)
    else -> RailVisualSpec(Icons.Default.Settings, id, true, MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClassicRailItem(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    tint: Color,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    tag: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .combinedClickable(
                enabled = enabled || onLongClick != null,
                onClick = { if (enabled) onClick() },
                onLongClick = onLongClick
            )
            .padding(horizontal = 3.dp, vertical = 5.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label.replace('\n', ' '),
            tint = if (enabled) tint else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
            modifier = Modifier.size(21.dp)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.5.sp,
                lineHeight = 11.sp
            ),
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))
}

private fun Modifier.rotate90Layout(): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(
        constraints.copy(
            minWidth = constraints.minHeight,
            maxWidth = constraints.maxHeight,
            minHeight = constraints.minWidth,
            maxHeight = constraints.maxWidth
        )
    )
    layout(placeable.height, placeable.width) {
        placeable.placeWithLayer(
            x = (placeable.height - placeable.width) / 2,
            y = (placeable.width - placeable.height) / 2
        ) {
            rotationZ = 90f
        }
    }
}

private fun Modifier.rotateNeg90Layout(): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(
        constraints.copy(
            minWidth = constraints.minHeight,
            maxWidth = constraints.maxHeight,
            minHeight = constraints.minWidth,
            maxHeight = constraints.maxWidth
        )
    )
    layout(placeable.height, placeable.width) {
        placeable.placeWithLayer(
            x = (placeable.height - placeable.width) / 2,
            y = (placeable.width - placeable.height) / 2
        ) {
            rotationZ = -90f
        }
    }
}

@Composable
fun CenterDualPaneRail(
    activePane: PaneSide,
    hasSelection: Boolean,
    canWriteHere: Boolean,
    clipboardCount: Int = 0,
    onCopy: () -> Unit,
    onPaste: () -> Unit = {},
    onMove: () -> Unit,
    onDelete: () -> Unit,
    onRename: () -> Unit,
    onNewFolder: () -> Unit,
    onNewFile: () -> Unit,
    onImportFiles: () -> Unit,
    onZip: () -> Unit,
    onSync: () -> Unit,
    onSwap: () -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onPropertiesSelected: () -> Unit,
    onOpenDiskMap: () -> Unit,
    onOpenLocalSend: () -> Unit
) {
    val palette = LocalXPlorerPalette.current
    val adaptiveUi = LocalAdaptiveUi.current
    val dirArrow = if (activePane == PaneSide.LEFT) Icons.AutoMirrored.Filled.ArrowForward else Icons.AutoMirrored.Filled.ArrowBack
    var showNewMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }

    Surface(
        color = palette.railBackground,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier
            .width(adaptiveUi.centerRailWidth)
            .fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            RailButton(
                icon = Icons.Default.ContentCopy,
                badgeIcon = dirArrow,
                label = "Copy",
                enabled = hasSelection,
                tint = MaterialTheme.colorScheme.primary,
                onClick = onCopy,
                tag = "rail_copy_btn"
            )
            RailButton(
                icon = Icons.Default.ContentPaste,
                label = if (clipboardCount > 0) "Paste ($clipboardCount)" else "Paste",
                enabled = clipboardCount > 0 && canWriteHere,
                tint = palette.successEmerald,
                onClick = onPaste,
                tag = "rail_paste_btn"
            )
            RailButton(
                icon = Icons.AutoMirrored.Filled.DriveFileMove,
                badgeIcon = dirArrow,
                label = "Move",
                enabled = hasSelection,
                tint = palette.folderAmber,
                onClick = onMove,
                tag = "rail_move_btn"
            )
            RailButton(
                icon = Icons.Default.Delete,
                label = "Delete",
                enabled = hasSelection,
                tint = MaterialTheme.colorScheme.error,
                onClick = onDelete,
                tag = "rail_delete_btn"
            )
            RailButton(
                icon = Icons.Default.DriveFileRenameOutline,
                label = "Ren",
                enabled = hasSelection,
                tint = MaterialTheme.colorScheme.onSurface,
                onClick = onRename,
                tag = "rail_rename_btn"
            )

            Box {
                RailButton(
                    icon = Icons.Default.Add,
                    label = "New",
                    enabled = canWriteHere,
                    tint = palette.successEmerald,
                    onClick = { showNewMenu = true },
                    tag = "rail_new_btn"
                )
                DropdownMenu(expanded = showNewMenu, onDismissRequest = { showNewMenu = false }) {
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.CreateNewFolder, contentDescription = null) },
                        text = { Text("New Folder") },
                        onClick = { showNewMenu = false; onNewFolder() }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.NoteAdd, contentDescription = null) },
                        text = { Text("New Text File") },
                        onClick = { showNewMenu = false; onNewFile() }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.UploadFile, contentDescription = null) },
                        text = { Text("Import from Device") },
                        onClick = { showNewMenu = false; onImportFiles() }
                    )
                }
            }

            RailButton(
                icon = Icons.Default.FolderZip,
                label = "ZIP/7z",
                enabled = hasSelection,
                tint = palette.archiveViolet,
                onClick = onZip,
                tag = "rail_zip_btn"
            )
            RailButton(
                icon = Icons.Default.SyncAlt,
                label = "Sync",
                enabled = true,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = onSync,
                tag = "rail_sync_btn"
            )
            RailButton(
                icon = Icons.Default.SwapHoriz,
                label = "Swap",
                enabled = true,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = onSwap,
                tag = "rail_swap_btn"
            )
            RailButton(
                icon = Icons.Default.PieChart,
                label = "Map",
                enabled = true,
                tint = palette.folderAmber,
                onClick = onOpenDiskMap,
                tag = "rail_diskmap_btn"
            )
            RailButton(
                icon = Icons.Default.WifiTethering,
                label = "Send",
                enabled = true,
                tint = palette.mediaTeal,
                onClick = onOpenLocalSend,
                tag = "rail_localsend_btn"
            )

            Box {
                RailButton(
                    icon = Icons.Default.MoreVert,
                    label = "More",
                    enabled = true,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    onClick = { showMoreMenu = true },
                    tag = "rail_more_btn"
                )
                DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.SelectAll, contentDescription = null) },
                        text = { Text("Select All") },
                        onClick = { showMoreMenu = false; onSelectAll() }
                    )
                    if (hasSelection) {
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
                            text = { Text("Clear Selection") },
                            onClick = { showMoreMenu = false; onClearSelection() }
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Default.Info, contentDescription = null) },
                            text = { Text("Properties & Hashes") },
                            onClick = { showMoreMenu = false; onPropertiesSelected() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RailButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    tint: Color,
    onClick: () -> Unit,
    tag: String,
    badgeIcon: ImageVector? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 2.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (enabled) tint else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier.size(17.dp)
            )
            if (badgeIcon != null) {
                Icon(
                    imageVector = badgeIcon,
                    contentDescription = null,
                    tint = if (enabled) tint else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.size(11.dp)
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun MiniAudioPlayerBar(
    state: AudioPlayerState,
    onTogglePlayPause: () -> Unit,
    onSeek: (Int) -> Unit,
    onClose: () -> Unit
) {
    val palette = LocalXPlorerPalette.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        tonalElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .bottomBarSafeInsets()
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.MusicNote,
                    contentDescription = null,
                    tint = palette.mediaTeal,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = state.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (state.isPlaying) "Pause" else "Play"
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close audio player")
                }
            }
            Slider(
                value = state.positionMs.toFloat(),
                onValueChange = { onSeek(it.toInt()) },
                valueRange = 0f..state.durationMs.coerceAtLeast(1).toFloat(),
                modifier = Modifier.fillMaxWidth().height(24.dp)
            )
        }
    }
}
