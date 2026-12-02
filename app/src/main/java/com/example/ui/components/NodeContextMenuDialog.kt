package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.NodeRef
import com.example.model.PaneSide
import com.example.model.TreeNodeItem
import com.example.ui.theme.DeviceWidthClass
import com.example.ui.theme.LocalAdaptiveUi
import com.example.ui.theme.LocalXPlorerPalette
import com.example.util.Formatters

@Composable
fun NodeContextMenuDialog(
    item: TreeNodeItem,
    activeSide: PaneSide,
    selectedCount: Int,
    canWriteInPane: Boolean,
    onDismiss: () -> Unit,
    onShowDetails: () -> Unit,
    onDiskMap: () -> Unit,
    onShowOnOpposite: () -> Unit,
    onRename: () -> Unit,
    onCopyOther: () -> Unit,
    onCopyToClipboard: () -> Unit,
    onMoveOther: () -> Unit,
    onCreateZip: () -> Unit,
    onExtractHere: () -> Unit,
    onExtractToOpposite: () -> Unit = {},
    onInstallApk: () -> Unit = {},
    onBrowseApkAsZip: () -> Unit = {},
    onDelete: () -> Unit,
    onNewFolder: () -> Unit,
    onPlay: () -> Unit,
    onNewTextFile: () -> Unit,
    onFind: () -> Unit,
    onDuplicate: () -> Unit,
    onSendLocalSend: () -> Unit,
    onMarkToggle: () -> Unit,
    onAddShortcut: () -> Unit,
    onSlideshow: () -> Unit = {},
    onAddToFavorites: () -> Unit = {},
    onHideToggle: () -> Unit = {},
    onShareOverWifi: () -> Unit = {},
    onOpenText: () -> Unit,
    onOpenHex: () -> Unit,
    onOpenWith: () -> Unit,
    onPrint: () -> Unit = {},
    onShare: () -> Unit,
    onMoveToVault: () -> Unit
) {
    val palette = LocalXPlorerPalette.current
    val adaptiveUi = LocalAdaptiveUi.current
    val ref = item.nodeRef
    val isLocalOrSaf = ref is NodeRef.LocalFile || ref is NodeRef.SafDoc
    val isCopyable = isLocalOrSaf || ref is NodeRef.ZipArchive || ref is NodeRef.MediaItem
    val isRarFile = !item.isDirectory && Formatters.isRarName(item.name)
    val isArchiveTarget = item.isArchive || isRarFile
    val canOpenInOpposite = item.isDirectory || isArchiveTarget
    val canCreateChildHere = (item.isDirectory && item.canWriteInside) || (!item.isDirectory && canWriteInPane)
    val oppositeLabel = if (activeSide == PaneSide.LEFT) "Show on right" else "Show on left"
    val batchSuffix = if (selectedCount > 1) " ($selectedCount selected)" else ""
    val headerText = when {
        selectedCount > 1 && item.isSelected -> "${item.name} (+${selectedCount - 1} more)"
        selectedCount > 0 && !item.isSelected -> "${item.name} • $selectedCount selected"
        else -> item.name
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier
                .widthIn(min = 248.dp, max = adaptiveUi.dialogMaxWidth.coerceAtMost(380.dp))
                .fillMaxWidth(if (adaptiveUi.widthClass == DeviceWidthClass.ULTRA_COMPACT) 0.90f else 0.78f)
                .heightIn(max = adaptiveUi.dialogMaxHeight)
                .testTag("node_context_dialog")
        ) {
            Column {
                // Header strip matching X-plore screenshot
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = headerText,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                HorizontalDivider(thickness = 0.8.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.28f))

                // Scrollable list of colorful icon + action rows
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 4.dp)
                ) {
                    ContextMenuActionRow(
                        icon = Icons.Default.Info,
                        iconTint = palette.mediaTeal,
                        label = "Show details",
                        tag = "ctx_show_details",
                        onClick = { onDismiss(); onShowDetails() }
                    )

                    if (item.isDirectory && isLocalOrSaf) {
                        ContextMenuActionRow(
                            icon = Icons.Default.PieChart,
                            iconTint = palette.folderAmber,
                            label = "Disk map",
                            tag = "ctx_disk_map",
                            onClick = { onDismiss(); onDiskMap() }
                        )
                    }

                    if (canOpenInOpposite) {
                        ContextMenuActionRow(
                            icon = Icons.Default.PhoneAndroid,
                            iconTint = palette.successEmerald,
                            label = oppositeLabel,
                            tag = "ctx_show_opposite",
                            onClick = { onDismiss(); onShowOnOpposite() }
                        )
                    }

                    if (item.canDelete) {
                        ContextMenuActionRow(
                            icon = Icons.Default.Edit,
                            iconTint = palette.expandTriangle,
                            label = "Rename",
                            tag = "ctx_rename",
                            onClick = { onDismiss(); onRename() }
                        )
                    }

                    if (isCopyable || selectedCount > 0) {
                        ContextMenuActionRow(
                            icon = Icons.Default.ContentCopy,
                            iconTint = palette.mediaTeal,
                            label = "Copy$batchSuffix",
                            tag = "ctx_copy",
                            onClick = { onDismiss(); onCopyOther() }
                        )

                        ContextMenuActionRow(
                            icon = Icons.AutoMirrored.Filled.Assignment,
                            iconTint = palette.folderAmber,
                            label = "Copy to clipboard$batchSuffix",
                            tag = "ctx_copy_clipboard",
                            onClick = { onDismiss(); onCopyToClipboard() }
                        )
                    }

                    if (item.canDelete || selectedCount > 0) {
                        ContextMenuActionRow(
                            icon = Icons.AutoMirrored.Filled.DriveFileMove,
                            iconTint = palette.successEmerald,
                            label = "Move$batchSuffix",
                            tag = "ctx_move",
                            onClick = { onDismiss(); onMoveOther() }
                        )
                    }

                    if (isLocalOrSaf || selectedCount > 0) {
                        ContextMenuActionRow(
                            icon = Icons.Default.FolderZip,
                            iconTint = palette.archiveViolet,
                            label = "Compress (ZIP / 7z)$batchSuffix",
                            tag = "ctx_create_zip",
                            onClick = { onDismiss(); onCreateZip() }
                        )
                    }

                    val isApkFile = !item.isDirectory && item.name.endsWith(".apk", ignoreCase = true)
                    if (isApkFile) {
                        ContextMenuActionRow(
                            icon = Icons.Default.Android,
                            iconTint = palette.successEmerald,
                            label = stringResource(R.string.action_install_apk),
                            tag = "ctx_install_apk",
                            onClick = { onDismiss(); onInstallApk() }
                        )
                    }

                    if (isArchiveTarget) {
                        val extractLabel = when {
                            isRarFile -> "Extract RAR here"
                            Formatters.is7zName(item.name) -> "Extract 7z here"
                            item.name.endsWith(".zip", ignoreCase = true) -> "Extract ZIP here"
                            else -> "Extract archive here"
                        }
                        ContextMenuActionRow(
                            icon = Icons.Default.FolderOpen,
                            iconTint = palette.archiveViolet,
                            label = extractLabel,
                            tag = "ctx_extract_zip",
                            onClick = { onDismiss(); onExtractHere() }
                        )
                        ContextMenuActionRow(
                            icon = Icons.Default.FolderOpen,
                            iconTint = palette.mediaTeal,
                            label = "Extract to opposite pane",
                            tag = "ctx_extract_opposite",
                            onClick = { onDismiss(); onExtractToOpposite() }
                        )
                    } else if (isApkFile) {
                        ContextMenuActionRow(
                            icon = Icons.Default.FolderZip,
                            iconTint = palette.apkOrange,
                            label = "Open APK as ZIP",
                            tag = "ctx_open_apk_zip",
                            onClick = { onDismiss(); onBrowseApkAsZip() }
                        )
                    }

                    if (item.canDelete || selectedCount > 0) {
                        ContextMenuActionRow(
                            icon = Icons.Default.Delete,
                            iconTint = MaterialTheme.colorScheme.error,
                            label = "Delete$batchSuffix",
                            tag = "ctx_delete",
                            onClick = { onDismiss(); onDelete() }
                        )
                    }

                    if (canCreateChildHere) {
                        ContextMenuActionRow(
                            icon = Icons.Default.CreateNewFolder,
                            iconTint = palette.folderAmber,
                            label = "New folder",
                            tag = "ctx_new_folder",
                            onClick = { onDismiss(); onNewFolder() }
                        )
                    }

                    val isPdf = !item.isDirectory && Formatters.isPdfName(item.name, item.mimeType)
                    val isWord = !item.isDirectory && Formatters.isWordName(item.name, item.mimeType)
                    val isPpt = !item.isDirectory && Formatters.isPowerPointName(item.name, item.mimeType)
                    val isExcel = !item.isDirectory && Formatters.isExcelName(item.name, item.mimeType)
                    val openActionIcon = when {
                        isPdf -> Icons.Default.PictureAsPdf
                        isWord -> Icons.AutoMirrored.Filled.Article
                        isPpt -> Icons.Default.Slideshow
                        isExcel -> Icons.Default.TableChart
                        else -> Icons.Default.PlayCircle
                    }
                    val openActionTint = when {
                        isPdf -> MaterialTheme.colorScheme.error
                        isWord -> palette.expandTriangle
                        isPpt -> palette.apkOrange
                        isExcel -> palette.successEmerald
                        else -> palette.expandTriangle
                    }
                    val openActionLabel = when {
                        isPdf -> "Open PDF"
                        isWord -> "Open Word"
                        isPpt -> "Open PowerPoint"
                        isExcel -> "Open Excel"
                        else -> "Play"
                    }
                    val openActionTag = when {
                        isPdf -> "ctx_open_pdf"
                        isWord -> "ctx_open_word"
                        isPpt -> "ctx_open_ppt"
                        isExcel -> "ctx_open_excel"
                        else -> "ctx_play"
                    }
                    ContextMenuActionRow(
                        icon = openActionIcon,
                        iconTint = openActionTint,
                        label = openActionLabel,
                        tag = openActionTag,
                        onClick = { onDismiss(); onPlay() }
                    )

                    if (!item.isDirectory && Formatters.isPrintableDocumentName(item.name, item.mimeType)) {
                        ContextMenuActionRow(
                            icon = Icons.Default.Print,
                            iconTint = palette.mediaTeal,
                            label = "Print",
                            tag = "ctx_print_document",
                            onClick = { onDismiss(); onPrint() }
                        )
                    }

                    if (canCreateChildHere) {
                        ContextMenuActionRow(
                            icon = Icons.AutoMirrored.Filled.NoteAdd,
                            iconTint = MaterialTheme.colorScheme.error,
                            label = "New text file",
                            tag = "ctx_new_text_file",
                            onClick = { onDismiss(); onNewTextFile() }
                        )
                    }

                    if (isLocalOrSaf) {
                        ContextMenuActionRow(
                            icon = Icons.Default.Search,
                            iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                            label = "Find",
                            tag = "ctx_find",
                            onClick = { onDismiss(); onFind() }
                        )
                    }

                    if (isLocalOrSaf && item.canDelete) {
                        ContextMenuActionRow(
                            icon = Icons.Default.FileCopy,
                            iconTint = palette.successEmerald,
                            label = "Duplicate",
                            tag = "ctx_duplicate",
                            onClick = { onDismiss(); onDuplicate() }
                        )
                    }

                    if (ref is NodeRef.LocalFile || ref is NodeRef.SafDoc || ref is NodeRef.MediaItem) {
                        ContextMenuActionRow(
                            icon = Icons.Default.WifiTethering,
                            iconTint = palette.archiveViolet,
                            label = "LocalSend",
                            tag = "ctx_localsend",
                            onClick = { onDismiss(); onSendLocalSend() }
                        )
                    }

                    if (!item.isDirectory) {
                        ContextMenuActionRow(
                            icon = Icons.Default.Code,
                            iconTint = palette.codeIndigo,
                            label = "Open as text",
                            tag = "ctx_open_text",
                            onClick = { onDismiss(); onOpenText() }
                        )
                        ContextMenuActionRow(
                            icon = Icons.Default.DataObject,
                            iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                            label = "Hex viewer",
                            tag = "ctx_open_hex",
                            onClick = { onDismiss(); onOpenHex() }
                        )
                        if (ref is NodeRef.LocalFile || ref is NodeRef.SafDoc || ref is NodeRef.MediaItem) {
                            ContextMenuActionRow(
                                icon = Icons.AutoMirrored.Filled.OpenInNew,
                                iconTint = palette.expandTriangle,
                                label = "Open with...",
                                tag = "ctx_open_with",
                                onClick = { onDismiss(); onOpenWith() }
                            )
                            ContextMenuActionRow(
                                icon = Icons.Default.Share,
                                iconTint = palette.mediaTeal,
                                label = "Share",
                                tag = "ctx_share",
                                onClick = { onDismiss(); onShare() }
                            )
                        }
                    }

                    if (item.canDelete) {
                        ContextMenuActionRow(
                            icon = Icons.Default.Lock,
                            iconTint = palette.archiveViolet,
                            label = "Lock to Vault",
                            tag = "ctx_vault",
                            onClick = { onDismiss(); onMoveToVault() }
                        )
                    }

                    if (ref !is NodeRef.VirtualTool && ref !is NodeRef.RecentFiles && ref !is NodeRef.ShowSection) {
                        ContextMenuActionRow(
                            icon = Icons.Default.Check,
                            iconTint = palette.folderAmber,
                            label = if (item.isSelected) "Unmark" else "Mark",
                            tag = "ctx_mark",
                            onClick = { onDismiss(); onMarkToggle() }
                        )
                    }

                    if (isLocalOrSaf) {
                        ContextMenuActionRow(
                            icon = Icons.Default.BookmarkAdd,
                            iconTint = palette.successEmerald,
                            label = "Add shortcut",
                            tag = "ctx_add_shortcut",
                            onClick = { onDismiss(); onAddShortcut() }
                        )
                        if (item.isDirectory || Formatters.isImageName(item.name, item.mimeType)) {
                            ContextMenuActionRow(
                                icon = Icons.Default.PermMedia,
                                iconTint = palette.apkOrange,
                                label = "Slideshow",
                                tag = "ctx_slideshow",
                                onClick = { onDismiss(); onSlideshow() }
                            )
                        }
                        ContextMenuActionRow(
                            icon = Icons.Default.Favorite,
                            iconTint = MaterialTheme.colorScheme.error,
                            label = "Add to favorites",
                            tag = "ctx_add_favorites",
                            onClick = { onDismiss(); onAddToFavorites() }
                        )
                        if (item.canDelete) {
                            ContextMenuActionRow(
                                icon = if (item.isHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                iconTint = palette.folderAmber,
                                label = if (item.isHidden) "Unhide" else "Hide",
                                tag = "ctx_hide_toggle",
                                onClick = { onDismiss(); onHideToggle() }
                            )
                        }
                    }

                    if (ref is NodeRef.LocalFile) {
                        ContextMenuActionRow(
                            icon = Icons.Default.Wifi,
                            iconTint = palette.expandTriangle,
                            label = "Share over WiFi",
                            tag = "ctx_share_over_wifi",
                            onClick = { onDismiss(); onShareOverWifi() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContextMenuActionRow(
    icon: ImageVector,
    iconTint: Color,
    label: String,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(18.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 15.sp,
                fontWeight = FontWeight.Normal
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
