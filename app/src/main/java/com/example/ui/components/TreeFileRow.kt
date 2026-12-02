package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.model.NodeIconType
import com.example.model.NodeRef
import com.example.model.PaneSide
import com.example.model.TreeNodeItem
import com.example.ui.theme.LocalXPlorerPalette
import com.example.util.Formatters
import java.io.File

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ParentUpRow(
    parentName: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalXPlorerPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .combinedClickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.Reply,
            contentDescription = "Up to $parentName",
            tint = palette.folderAmber,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "..",
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp),
            color = palette.folderAmber
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = parentName,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TreeFileRow(
    item: TreeNodeItem,
    activeSide: PaneSide,
    selectedCount: Int,
    canWriteInPane: Boolean,
    showTreeLines: Boolean,
    itemHeightPercent: Int = 100,
    isFocused: Boolean = false,
    isPaneActive: Boolean = true,
    onTap: () -> Unit,
    onToggleExpand: () -> Unit,
    onToggleSelect: () -> Unit,
    onShowDetails: () -> Unit,
    onDiskMap: () -> Unit,
    onShowOnOpposite: () -> Unit,
    onOpenText: () -> Unit,
    onOpenHex: () -> Unit,
    onOpenWith: () -> Unit,
    onPrint: () -> Unit = {},
    onShare: () -> Unit,
    onSendLocalSend: () -> Unit = {},
    onCopyOther: () -> Unit,
    onCopyToClipboard: () -> Unit,
    onMoveOther: () -> Unit,
    onRename: () -> Unit,
    onExtractHere: () -> Unit,
    onExtractToOpposite: () -> Unit = {},
    onInstallApk: () -> Unit = {},
    onBrowseApkAsZip: () -> Unit = {},
    onCompress: () -> Unit,
    onNewFolder: () -> Unit,
    onNewTextFile: () -> Unit,
    onPlay: () -> Unit,
    onFind: () -> Unit,
    onDuplicate: () -> Unit,
    onMoveToVault: () -> Unit,
    onBookmark: () -> Unit,
    onAddHomeShortcut: () -> Unit = {},
    onSlideshow: () -> Unit = {},
    onHideToggle: () -> Unit = {},
    onShareOverWifi: () -> Unit = {},
    onToggleRowAction: () -> Unit = {},
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalXPlorerPalette.current
    var showMenu by remember { mutableStateOf(false) }

    val showFocusHighlight = (isFocused && isPaneActive) || showMenu
    val rowBg = when {
        item.isSelected -> palette.selectedRowBg
        showFocusHighlight -> palette.focusedRowBg
        else -> Color.Transparent
    }
    val rowShape = RoundedCornerShape(3.dp)
    val guideColor = palette.treeGuide
    val indentWidthDp = 12.dp
    val isStorageRow = item.storageTotalBytes > 0L
    val heightFactor = itemHeightPercent.coerceIn(70, 160) / 100f
    val computedMinHeight = ((if (isStorageRow) 56f else 46f) * heightFactor).dp

    Box(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = computedMinHeight)
                .then(
                    if (showFocusHighlight) {
                        Modifier
                            .padding(horizontal = 1.dp, vertical = 1.dp)
                            .clip(rowShape)
                            .background(rowBg, rowShape)
                            .border(BorderStroke(1.5.dp, palette.focusedRowBorder), rowShape)
                    } else {
                        Modifier.background(rowBg)
                    }
                )
                .combinedClickable(
                    onClick = onTap,
                    onLongClick = { showMenu = true }
                )
                .drawBehind {
                    if (showTreeLines && item.depth > 0) {
                        val stepPx = indentWidthDp.toPx()
                        val stroke = 1.dp.toPx()
                        val baseOffset = 6.dp.toPx()
                        for (d in 0 until item.depth - 1) {
                            if (item.hasVerticalGuides.getOrElse(d) { false }) {
                                val x = baseOffset + stepPx * d + stepPx * 0.5f
                                drawLine(
                                    color = guideColor,
                                    start = Offset(x, 0f),
                                    end = Offset(x, size.height),
                                    strokeWidth = stroke
                                )
                            }
                        }
                        val lastX = baseOffset + stepPx * (item.depth - 1) + stepPx * 0.5f
                        val midY = size.height / 2f
                        val endY = if (item.isLastChild) midY else size.height
                        drawLine(
                            color = guideColor,
                            start = Offset(lastX, 0f),
                            end = Offset(lastX, endY),
                            strokeWidth = stroke
                        )
                        drawLine(
                            color = guideColor,
                            start = Offset(lastX, midY),
                            end = Offset(lastX + stepPx * 0.7f, midY),
                            strokeWidth = stroke
                        )
                    }
                }
                .padding(start = 4.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                .alpha(if (item.isHidden) 0.65f else 1f)
                .testTag("tree_row_${item.name}"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (item.depth > 0) {
                Spacer(modifier = Modifier.width(indentWidthDp * item.depth.coerceAtMost(5)))
            }

            if (item.isExpandable) {
                Box(
                    modifier = Modifier
                        .width(24.dp)
                        .height(36.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .combinedClickable(onClick = onToggleExpand)
                        .testTag("expand_${item.name}"),
                    contentAlignment = Alignment.Center
                ) {
                    ExpandTriangle(
                        expanded = item.isExpanded,
                        color = palette.expandTriangle
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(12.dp))
            }

            NodeThumbnailOrIcon(item = item)

            Spacer(modifier = Modifier.width(8.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (item.isDirectory || isStorageRow || item.nodeRef is NodeRef.VirtualTool) FontWeight.Bold else FontWeight.Normal,
                        fontSize = if (item.depth == 0 && item.isDirectory) 14.sp else 13.sp,
                        lineHeight = 17.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (isStorageRow && (item.folderCount >= 0 || item.fileCount >= 0)) {
                    Spacer(modifier = Modifier.height(1.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (item.folderCount >= 0) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(11.dp)
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Text(
                                    text = "${item.folderCount}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (item.fileCount >= 0) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.Description,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(11.dp)
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Text(
                                    text = "${item.fileCount}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                if (item.subtitle.isNotEmpty() || item.subtitleBadge.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (item.subtitle.isNotEmpty()) {
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                        if (item.subtitleBadge.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = palette.successEmerald.copy(alpha = 0.16f),
                                border = BorderStroke(0.75.dp, palette.successEmerald.copy(alpha = 0.45f)),
                                modifier = Modifier.testTag("wifi_server_pin_badge")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = "Server PIN",
                                        tint = palette.successEmerald,
                                        modifier = Modifier.size(10.dp)
                                    )
                                    Text(
                                        text = item.subtitleBadge,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (isStorageRow) {
                val total = item.storageTotalBytes.coerceAtLeast(1L)
                val free = item.storageFreeBytes.coerceIn(0L, total)
                val usedFraction = ((total - free).toFloat() / total.toFloat()).coerceIn(0.03f, 1f)
                Column(
                    modifier = Modifier
                        .width(102.dp)
                        .padding(start = 6.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = "Free",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${formatCompactStorage(free)}/${formatCompactStorage(total)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.22f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(usedFraction)
                                .fillMaxHeight()
                                .background(palette.storageBarFill)
                        )
                    }
                }
            } else if (item.toggleActive != null) {
                val isOn = item.toggleActive
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(end = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                if (isOn) palette.successEmerald
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
                            )
                    )
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .combinedClickable(onClick = onToggleRowAction)
                            .testTag("toggle_row_${item.name}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .border(
                                    BorderStroke(
                                        2.dp,
                                        if (isOn) palette.successEmerald else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                                    ),
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isOn) palette.successEmerald else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                                    )
                            )
                        }
                    }
                }
            } else if (
                item.nodeRef !is NodeRef.VirtualTool &&
                item.nodeRef !is NodeRef.RecentFiles &&
                item.nodeRef !is NodeRef.ShowSection &&
                item.nodeRef !is NodeRef.NetworkSection &&
                item.nodeRef !is NodeRef.WifiSharingSection &&
                item.nodeRef !is NodeRef.AddNetworkServerAction &&
                item.nodeRef !is NodeRef.AddCloudStorageAction
            ) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 44.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .combinedClickable(
                            onClick = onToggleSelect,
                            onLongClick = { showMenu = true }
                        )
                        .testTag("select_${item.name}"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(
                                if (item.isSelected) palette.folderAmber.copy(alpha = 0.22f)
                                else Color.Transparent
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = if (item.isSelected) "Deselect ${item.name}" else "Select ${item.name}",
                            tint = if (item.isSelected) palette.folderAmber else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }

        if (showMenu) {
            NodeContextMenuDialog(
                item = item,
                activeSide = activeSide,
                selectedCount = selectedCount,
                canWriteInPane = canWriteInPane,
                onDismiss = { showMenu = false },
                onShowDetails = onShowDetails,
                onDiskMap = onDiskMap,
                onShowOnOpposite = onShowOnOpposite,
                onRename = onRename,
                onCopyOther = onCopyOther,
                onCopyToClipboard = onCopyToClipboard,
                onMoveOther = onMoveOther,
                onCreateZip = onCompress,
                onExtractHere = onExtractHere,
                onExtractToOpposite = onExtractToOpposite,
                onInstallApk = onInstallApk,
                onBrowseApkAsZip = onBrowseApkAsZip,
                onDelete = onDelete,
                onNewFolder = onNewFolder,
                onPlay = onPlay,
                onNewTextFile = onNewTextFile,
                onFind = onFind,
                onDuplicate = onDuplicate,
                onSendLocalSend = onSendLocalSend,
                onMarkToggle = onToggleSelect,
                onAddShortcut = onAddHomeShortcut,
                onSlideshow = onSlideshow,
                onAddToFavorites = onBookmark,
                onHideToggle = onHideToggle,
                onShareOverWifi = onShareOverWifi,
                onOpenText = onOpenText,
                onOpenHex = onOpenHex,
                onOpenWith = onOpenWith,
                onPrint = onPrint,
                onShare = onShare,
                onMoveToVault = onMoveToVault
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TreeGridTile(
    item: TreeNodeItem,
    activeSide: PaneSide,
    selectedCount: Int,
    canWriteInPane: Boolean,
    isFocused: Boolean,
    isPaneActive: Boolean,
    onTap: () -> Unit,
    onToggleSelect: () -> Unit,
    onShowDetails: () -> Unit,
    onDiskMap: () -> Unit,
    onShowOnOpposite: () -> Unit,
    onOpenText: () -> Unit,
    onOpenHex: () -> Unit,
    onOpenWith: () -> Unit,
    onPrint: () -> Unit = {},
    onShare: () -> Unit,
    onSendLocalSend: () -> Unit,
    onCopyOther: () -> Unit,
    onCopyToClipboard: () -> Unit,
    onMoveOther: () -> Unit,
    onRename: () -> Unit,
    onExtractHere: () -> Unit,
    onExtractToOpposite: () -> Unit,
    onInstallApk: () -> Unit = {},
    onBrowseApkAsZip: () -> Unit,
    onCompress: () -> Unit,
    onNewFolder: () -> Unit,
    onNewTextFile: () -> Unit,
    onPlay: () -> Unit,
    onFind: () -> Unit,
    onDuplicate: () -> Unit,
    onMoveToVault: () -> Unit,
    onBookmark: () -> Unit,
    onAddHomeShortcut: () -> Unit,
    onSlideshow: () -> Unit,
    onHideToggle: () -> Unit,
    onShareOverWifi: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalXPlorerPalette.current
    var showMenu by remember { mutableStateOf(false) }
    val showFocusHighlight = (isFocused && isPaneActive) || showMenu
    val bgColor = when {
        item.isSelected -> palette.selectedRowBg
        showFocusHighlight -> palette.focusedRowBg
        else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
    }

    Box(modifier = modifier.fillMaxWidth()) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = bgColor,
            border = BorderStroke(
                width = if (showFocusHighlight || item.isSelected) 1.2.dp else 0.5.dp,
                color = if (showFocusHighlight) palette.focusedRowBorder else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onTap,
                    onLongClick = { showMenu = true }
                )
                .alpha(if (item.isHidden) 0.65f else 1f)
                .testTag("grid_tile_${item.name}")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Box(modifier = Modifier.align(Alignment.Center).padding(top = 4.dp)) {
                        NodeThumbnailOrIcon(item = item)
                    }
                    if (item.nodeRef !is NodeRef.VirtualTool) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .align(Alignment.TopEnd)
                                .clip(CircleShape)
                                .background(
                                    if (item.isSelected) palette.folderAmber.copy(alpha = 0.22f)
                                    else Color.Transparent
                                )
                                .combinedClickable(onClick = onToggleSelect)
                                .testTag("select_grid_${item.name}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = if (item.isSelected) "Deselect ${item.name}" else "Select ${item.name}",
                                tint = if (item.isSelected) palette.folderAmber else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = if (item.isDirectory) FontWeight.SemiBold else FontWeight.Normal,
                        lineHeight = 14.sp
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                if (item.subtitle.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (item.subtitleBadge.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = item.subtitleBadge,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                        ),
                        color = palette.successEmerald,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (showMenu) {
            NodeContextMenuDialog(
                item = item,
                activeSide = activeSide,
                selectedCount = selectedCount,
                canWriteInPane = canWriteInPane,
                onDismiss = { showMenu = false },
                onShowDetails = onShowDetails,
                onDiskMap = onDiskMap,
                onShowOnOpposite = onShowOnOpposite,
                onRename = onRename,
                onCopyOther = onCopyOther,
                onCopyToClipboard = onCopyToClipboard,
                onMoveOther = onMoveOther,
                onCreateZip = onCompress,
                onExtractHere = onExtractHere,
                onExtractToOpposite = onExtractToOpposite,
                onInstallApk = onInstallApk,
                onBrowseApkAsZip = onBrowseApkAsZip,
                onDelete = onDelete,
                onNewFolder = onNewFolder,
                onPlay = onPlay,
                onNewTextFile = onNewTextFile,
                onFind = onFind,
                onDuplicate = onDuplicate,
                onSendLocalSend = onSendLocalSend,
                onMarkToggle = onToggleSelect,
                onAddShortcut = onAddHomeShortcut,
                onSlideshow = onSlideshow,
                onAddToFavorites = onBookmark,
                onHideToggle = onHideToggle,
                onShareOverWifi = onShareOverWifi,
                onOpenText = onOpenText,
                onOpenHex = onOpenHex,
                onOpenWith = onOpenWith,
                onPrint = onPrint,
                onShare = onShare,
                onMoveToVault = onMoveToVault
            )
        }
    }
}

@Composable
private fun ExpandTriangle(
    expanded: Boolean,
    color: Color
) {
    Canvas(modifier = Modifier.size(10.dp)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            if (expanded) {
                moveTo(w * 0.1f, h * 0.25f)
                lineTo(w * 0.9f, h * 0.25f)
                lineTo(w * 0.5f, h * 0.85f)
                close()
            } else {
                moveTo(w * 0.25f, h * 0.1f)
                lineTo(w * 0.85f, h * 0.5f)
                lineTo(w * 0.25f, h * 0.9f)
                close()
            }
        }
        drawPath(path = path, color = color)
    }
}

private fun formatCompactStorage(bytes: Long): String {
    val gb = 1024L * 1024L * 1024L
    if (bytes >= gb) {
        return "${bytes / gb}GB"
    }
    return Formatters.formatBytes(bytes).replace(" ", "")
}

@Composable
private fun NodeThumbnailOrIcon(item: TreeNodeItem) {
    val palette = LocalXPlorerPalette.current
    val ref = item.nodeRef
    if (!item.isDirectory && item.iconType == NodeIconType.IMAGE &&
        (ref is NodeRef.LocalFile || ref is NodeRef.MediaItem)
    ) {
        val context = LocalContext.current
        val rawData: Any = when (ref) {
            is NodeRef.LocalFile -> File(ref.path)
            is NodeRef.MediaItem -> ref.contentUri
            else -> ""
        }
        val cacheKey = "${item.id}_${item.lastModified}_96"
        val request = remember(cacheKey) {
            ImageRequest.Builder(context)
                .data(rawData)
                .size(96, 96)
                .precision(Precision.INEXACT)
                .allowRgb565(true)
                .crossfade(false)
                .memoryCacheKey(cacheKey)
                .diskCacheKey(cacheKey)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
        return
    }

    when (item.iconType) {
        NodeIconType.ROOT_STORAGE, NodeIconType.ROOT_INTERNAL_APP -> {
            Icon(
                imageVector = Icons.Default.PhoneAndroid,
                contentDescription = null,
                tint = palette.breadcrumbPillBg,
                modifier = Modifier.size(26.dp)
            )
            return
        }
        NodeIconType.ROOT_SD_CARD -> {
            Icon(
                imageVector = Icons.Default.SdStorage,
                contentDescription = null,
                tint = palette.successEmerald,
                modifier = Modifier.size(26.dp)
            )
            return
        }
        NodeIconType.ROOT_RECENT -> {
            Surface(
                shape = CircleShape,
                color = Color.White,
                border = BorderStroke(2.dp, palette.folderAmber),
                modifier = Modifier.size(26.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.AccessTime,
                        contentDescription = null,
                        tint = palette.folderAmber,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            return
        }
        NodeIconType.ROOT_SHOW -> {
            Box(modifier = Modifier.size(26.dp)) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = null,
                    tint = palette.breadcrumbPillBg,
                    modifier = Modifier.size(18.dp).align(Alignment.TopStart)
                )
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = null,
                    tint = palette.breadcrumbPillBg.copy(alpha = 0.8f),
                    modifier = Modifier.size(13.dp).align(Alignment.BottomEnd).offset(x = (-1).dp, y = (-1).dp)
                )
            }
            return
        }
        NodeIconType.ROOT_APPS -> {
            Icon(
                imageVector = Icons.Default.Android,
                contentDescription = null,
                tint = Color(0xFF4CAF50),
                modifier = Modifier.size(26.dp)
            )
            return
        }
        NodeIconType.CLOUD_GOOGLE_DRIVE,
        NodeIconType.CLOUD_ONEDRIVE,
        NodeIconType.CLOUD_DROPBOX,
        NodeIconType.CLOUD_MEGA,
        NodeIconType.CLOUD_FILEN,
        NodeIconType.CLOUD_BOX,
        NodeIconType.CLOUD_WEBDAV,
        NodeIconType.CLOUD_MEDIAFIRE,
        NodeIconType.CLOUD_PCLOUD,
        NodeIconType.CLOUD_DEGOO,
        NodeIconType.CLOUD_OWNCLOUD_NEXTCLOUD,
        NodeIconType.CLOUD_JIOCLOUD,
        NodeIconType.CLOUD_YANDEX -> {
            CloudProviderBadgeIcon(iconType = item.iconType)
            return
        }
        NodeIconType.ROOT_WEB_STORAGE -> {
            Icon(
                imageVector = Icons.Default.Cloud,
                contentDescription = null,
                tint = Color(0xFF4FC3F7),
                modifier = Modifier.size(26.dp)
            )
            return
        }
        NodeIconType.ROOT_ADD_DEVICE -> {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = null,
                tint = Color(0xFF689F38),
                modifier = Modifier.size(26.dp)
            )
            return
        }
        else -> Unit
    }

    val (icon, tint) = when (item.iconType) {
        NodeIconType.ROOT_LAN -> Icons.Default.Lan to palette.folderAmber
        NodeIconType.ROOT_FTP -> Icons.Default.Computer to palette.expandTriangle
        NodeIconType.ROOT_WEB_STORAGE -> Icons.Default.Cloud to Color(0xFF4FC3F7)
        NodeIconType.ROOT_SSH -> Icons.Default.Terminal to MaterialTheme.colorScheme.onSurface
        NodeIconType.ROOT_WIFI_SHARING -> Icons.Default.Wifi to palette.expandTriangle
        NodeIconType.ROOT_WIFI_SERVER_ROW -> Icons.Default.Router to palette.expandTriangle
        NodeIconType.ROOT_ADD_DEVICE -> Icons.Default.Add to Color(0xFF689F38)
        NodeIconType.ROOT_DLNA -> Icons.Default.Cast to palette.successEmerald
        NodeIconType.ROOT_FTP_SERVER -> Icons.Default.Dns to palette.archiveViolet
        NodeIconType.ROOT_HISTORY -> Icons.Default.History to palette.expandTriangle
        NodeIconType.REMOTE_SERVER -> Icons.Default.Storage to palette.mediaTeal
        NodeIconType.ROOT_LINKED -> Icons.Default.FolderSpecial to MaterialTheme.colorScheme.primary
        NodeIconType.ROOT_LINK_ACTION -> Icons.Default.CreateNewFolder to palette.successEmerald
        NodeIconType.ROOT_MEDIA -> Icons.Default.PermMedia to palette.mediaTeal
        NodeIconType.ROOT_DISK_MAP -> Icons.Default.PieChart to palette.folderAmber
        NodeIconType.ROOT_WIFI -> Icons.Default.Wifi to MaterialTheme.colorScheme.primary
        NodeIconType.ROOT_LOCALSEND -> Icons.Default.WifiTethering to palette.mediaTeal
        NodeIconType.ROOT_VAULT -> Icons.Default.Lock to palette.archiveViolet
        NodeIconType.ROOT_TRASH -> Icons.Default.DeleteOutline to MaterialTheme.colorScheme.error
        NodeIconType.ROOT_BOOKMARKS, NodeIconType.BOOKMARK_ITEM -> Icons.Default.Bookmark to palette.folderAmber
        NodeIconType.ROOT_SEARCH -> Icons.Default.Bolt to MaterialTheme.colorScheme.primary
        NodeIconType.FOLDER -> (if (item.isExpanded) Icons.Default.FolderOpen else Icons.Default.Folder) to palette.folderAmber
        NodeIconType.ARCHIVE -> Icons.Default.FolderZip to palette.archiveViolet
        NodeIconType.IMAGE -> Icons.Default.Image to palette.mediaTeal
        NodeIconType.AUDIO -> Icons.Default.AudioFile to palette.mediaTeal
        NodeIconType.VIDEO -> Icons.Default.VideoFile to palette.mediaTeal
        NodeIconType.TEXT_CODE -> Icons.Default.Code to palette.codeIndigo
        NodeIconType.PDF_DOC -> Icons.Default.Description to MaterialTheme.colorScheme.error
        NodeIconType.WORD_DOC -> Icons.AutoMirrored.Filled.Article to palette.expandTriangle
        NodeIconType.PPT_DOC -> Icons.Default.Slideshow to palette.apkOrange
        NodeIconType.EXCEL_DOC -> Icons.Default.TableChart to palette.successEmerald
        NodeIconType.APK -> Icons.Default.Android to palette.apkOrange
        NodeIconType.BINARY -> Icons.AutoMirrored.Filled.InsertDriveFile to MaterialTheme.colorScheme.onSurfaceVariant
        else -> Icons.Default.Folder to palette.folderAmber
    }

    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(22.dp)
    )
}

@Composable
fun NodeSmallIcon(
    iconType: NodeIconType,
    size: androidx.compose.ui.unit.Dp = 16.dp
) {
    val palette = LocalXPlorerPalette.current
    val (icon, tint) = when (iconType) {
        NodeIconType.ROOT_STORAGE, NodeIconType.ROOT_INTERNAL_APP -> Icons.Default.PhoneAndroid to Color(0xFF1976D2)
        NodeIconType.ROOT_SD_CARD -> Icons.Default.SdStorage to palette.successEmerald
        NodeIconType.ROOT_RECENT -> Icons.Default.AccessTime to palette.folderAmber
        NodeIconType.ROOT_APPS -> Icons.Default.Android to Color(0xFF4CAF50)
        NodeIconType.ROOT_LAN -> Icons.Default.Lan to palette.folderAmber
        NodeIconType.ROOT_FTP -> Icons.Default.Computer to palette.expandTriangle
        NodeIconType.ROOT_WEB_STORAGE -> Icons.Default.Cloud to Color(0xFF4FC3F7)
        NodeIconType.ROOT_SSH -> Icons.Default.Terminal to MaterialTheme.colorScheme.onSurface
        NodeIconType.ROOT_WIFI_SHARING, NodeIconType.ROOT_WIFI -> Icons.Default.Wifi to palette.expandTriangle
        NodeIconType.ROOT_WIFI_SERVER_ROW -> Icons.Default.Router to palette.expandTriangle
        NodeIconType.ROOT_ADD_DEVICE -> Icons.Default.Add to Color(0xFF4CAF50)
        NodeIconType.ROOT_DLNA -> Icons.Default.Cast to Color(0xFF2E7D32)
        NodeIconType.ROOT_VAULT -> Icons.Default.Lock to Color(0xFF607D8B)
        NodeIconType.ROOT_SHOW -> Icons.Default.Settings to palette.expandTriangle
        NodeIconType.ROOT_BOOKMARKS, NodeIconType.BOOKMARK_ITEM -> Icons.Default.Bookmark to palette.folderAmber
        NodeIconType.ROOT_MEDIA -> Icons.Default.PermMedia to palette.mediaTeal
        NodeIconType.ROOT_LOCALSEND -> Icons.Default.WifiTethering to palette.mediaTeal
        NodeIconType.ROOT_TRASH -> Icons.Default.DeleteOutline to MaterialTheme.colorScheme.error
        NodeIconType.ROOT_LINK_ACTION, NodeIconType.ROOT_LINKED -> Icons.Default.FolderSpecial to MaterialTheme.colorScheme.primary
        NodeIconType.ROOT_DISK_MAP -> Icons.Default.PieChart to palette.folderAmber
        NodeIconType.ROOT_FTP_SERVER -> Icons.Default.Dns to palette.archiveViolet
        NodeIconType.ROOT_HISTORY -> Icons.Default.History to palette.expandTriangle
        NodeIconType.REMOTE_SERVER -> Icons.Default.Storage to palette.mediaTeal
        NodeIconType.ARCHIVE -> Icons.Default.FolderZip to palette.archiveViolet
        NodeIconType.CLOUD_GOOGLE_DRIVE -> Icons.Default.Cloud to Color(0xFF1A73E8)
        NodeIconType.CLOUD_ONEDRIVE -> Icons.Default.Cloud to Color(0xFF0078D4)
        NodeIconType.CLOUD_DROPBOX -> Icons.Default.Cloud to Color(0xFF0061FF)
        NodeIconType.CLOUD_MEGA -> Icons.Default.Cloud to Color(0xFFD9272E)
        NodeIconType.CLOUD_FILEN -> Icons.Default.Cloud to Color(0xFF1F2328)
        NodeIconType.CLOUD_BOX -> Icons.Default.Cloud to Color(0xFF0061D5)
        NodeIconType.CLOUD_WEBDAV -> Icons.Default.Cloud to Color(0xFF8E24AA)
        NodeIconType.CLOUD_MEDIAFIRE -> Icons.Default.Cloud to Color(0xFF0070F0)
        NodeIconType.CLOUD_PCLOUD -> Icons.Default.Cloud to Color(0xFF17BEBB)
        NodeIconType.CLOUD_DEGOO -> Icons.Default.Cloud to Color(0xFF212121)
        NodeIconType.CLOUD_OWNCLOUD_NEXTCLOUD -> Icons.Default.Cloud to Color(0xFF1B3A5C)
        NodeIconType.CLOUD_JIOCLOUD -> Icons.Default.Cloud to Color(0xFF0F3CC9)
        NodeIconType.CLOUD_YANDEX -> Icons.Default.Cloud to Color(0xFFFC3F1D)
        else -> Icons.Default.Folder to palette.folderAmber
    }
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(size)
    )
}

@Composable
private fun CloudProviderBadgeIcon(iconType: NodeIconType) {
    val provider = when (iconType) {
        NodeIconType.CLOUD_GOOGLE_DRIVE -> com.example.model.CloudProvider.GOOGLE_DRIVE
        NodeIconType.CLOUD_ONEDRIVE -> com.example.model.CloudProvider.ONEDRIVE
        NodeIconType.CLOUD_DROPBOX -> com.example.model.CloudProvider.DROPBOX
        NodeIconType.CLOUD_MEGA -> com.example.model.CloudProvider.MEGA
        NodeIconType.CLOUD_FILEN -> com.example.model.CloudProvider.FILEN
        NodeIconType.CLOUD_BOX -> com.example.model.CloudProvider.BOX
        NodeIconType.CLOUD_WEBDAV -> com.example.model.CloudProvider.WEBDAV
        NodeIconType.CLOUD_MEDIAFIRE -> com.example.model.CloudProvider.MEDIAFIRE
        NodeIconType.CLOUD_PCLOUD -> com.example.model.CloudProvider.PCLOUD
        NodeIconType.CLOUD_DEGOO -> com.example.model.CloudProvider.DEGOO
        NodeIconType.CLOUD_OWNCLOUD_NEXTCLOUD -> com.example.model.CloudProvider.NEXTCLOUD_WEBDAV
        NodeIconType.CLOUD_JIOCLOUD -> com.example.model.CloudProvider.JIOCLOUD
        NodeIconType.CLOUD_YANDEX -> com.example.model.CloudProvider.YANDEX_DISK
        else -> com.example.model.CloudProvider.WEBDAV
    }
    CloudProviderLogo(provider = provider, size = 24.dp)
}
