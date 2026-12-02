package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.model.NodeIconType
import com.example.model.PaneRootVisibility
import com.example.model.PaneSide
import com.example.ui.theme.LocalXPlorerPalette

/**
 * Floating "Show" checkbox modal matching Screenshot 2.
 * Controls global Show Hidden plus independent per-pane root items (Main / Left vs Other / Right).
 */
@Composable
fun ShowOptionsDialog(
    side: PaneSide,
    showHiddenFiles: Boolean,
    visibility: PaneRootVisibility,
    onToggleShowHidden: (Boolean) -> Unit,
    onUpdateVisibility: ((PaneRootVisibility) -> PaneRootVisibility) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalXPlorerPalette.current
    val checkColor = Color(0xFF00796B)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 12.dp,
            modifier = Modifier
                .widthIn(min = 260.dp, max = 330.dp)
                .heightIn(max = 560.dp)
                .testTag("show_options_dialog_${side.name.lowercase()}")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp)
            ) {
                ShowCheckRow(
                    label = "Show hidden",
                    checked = showHiddenFiles,
                    checkColor = checkColor,
                    tag = "show_opt_hidden",
                    iconContent = {
                        Icon(
                            imageVector = Icons.Default.Visibility,
                            contentDescription = null,
                            tint = palette.expandTriangle,
                            modifier = Modifier.size(24.dp)
                        )
                    },
                    onCheckedChange = onToggleShowHidden
                )

                ShowCheckRow(
                    label = "Recent files",
                    checked = visibility.showRecentFiles,
                    checkColor = checkColor,
                    tag = "show_opt_recent",
                    iconContent = { NodeSmallIcon(NodeIconType.ROOT_RECENT, size = 24.dp) },
                    onCheckedChange = { checked -> onUpdateVisibility { it.copy(showRecentFiles = checked) } }
                )

                ShowCheckRow(
                    label = "LAN",
                    checked = visibility.showLan,
                    checkColor = checkColor,
                    tag = "show_opt_lan",
                    iconContent = { NodeSmallIcon(NodeIconType.ROOT_LAN, size = 24.dp) },
                    onCheckedChange = { checked -> onUpdateVisibility { it.copy(showLan = checked) } }
                )

                ShowCheckRow(
                    label = "FTP",
                    checked = visibility.showFtp,
                    checkColor = checkColor,
                    tag = "show_opt_ftp",
                    iconContent = { NodeSmallIcon(NodeIconType.ROOT_FTP, size = 24.dp) },
                    onCheckedChange = { checked -> onUpdateVisibility { it.copy(showFtp = checked) } }
                )

                ShowCheckRow(
                    label = "Web storage",
                    checked = visibility.showWebStorage,
                    checkColor = checkColor,
                    tag = "show_opt_web",
                    iconContent = { NodeSmallIcon(NodeIconType.ROOT_WEB_STORAGE, size = 24.dp) },
                    onCheckedChange = { checked -> onUpdateVisibility { it.copy(showWebStorage = checked) } }
                )

                ShowCheckRow(
                    label = "App manager",
                    checked = visibility.showAppManager,
                    checkColor = checkColor,
                    tag = "show_opt_apps",
                    iconContent = { NodeSmallIcon(NodeIconType.ROOT_APPS, size = 24.dp) },
                    onCheckedChange = { checked -> onUpdateVisibility { it.copy(showAppManager = checked) } }
                )

                ShowCheckRow(
                    label = "SSH File Transfer",
                    checked = visibility.showSsh,
                    checkColor = checkColor,
                    tag = "show_opt_ssh",
                    iconContent = { NodeSmallIcon(NodeIconType.ROOT_SSH, size = 24.dp) },
                    onCheckedChange = { checked -> onUpdateVisibility { it.copy(showSsh = checked) } }
                )

                ShowCheckRow(
                    label = "WiFi file sharing",
                    checked = visibility.showWifiFileSharing,
                    checkColor = checkColor,
                    tag = "show_opt_wifi",
                    iconContent = { NodeSmallIcon(NodeIconType.ROOT_WIFI_SHARING, size = 24.dp) },
                    onCheckedChange = { checked -> onUpdateVisibility { it.copy(showWifiFileSharing = checked) } }
                )

                ShowCheckRow(
                    label = "DLNA",
                    checked = visibility.showDlna,
                    checkColor = checkColor,
                    tag = "show_opt_dlna",
                    iconContent = { NodeSmallIcon(NodeIconType.ROOT_DLNA, size = 24.dp) },
                    onCheckedChange = { checked -> onUpdateVisibility { it.copy(showDlna = checked) } }
                )

                ShowCheckRow(
                    label = "Vault",
                    checked = visibility.showVault,
                    checkColor = checkColor,
                    tag = "show_opt_vault",
                    iconContent = { NodeSmallIcon(NodeIconType.ROOT_VAULT, size = 24.dp) },
                    onCheckedChange = { checked -> onUpdateVisibility { it.copy(showVault = checked) } }
                )

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                ShowCheckRow(
                    label = "Favorites",
                    checked = visibility.showFavorites,
                    checkColor = checkColor,
                    tag = "show_opt_favorites",
                    iconContent = { NodeSmallIcon(NodeIconType.ROOT_BOOKMARKS, size = 24.dp) },
                    onCheckedChange = { checked -> onUpdateVisibility { it.copy(showFavorites = checked) } }
                )

                ShowCheckRow(
                    label = "Media library",
                    checked = visibility.showMedia,
                    checkColor = checkColor,
                    tag = "show_opt_media",
                    iconContent = { NodeSmallIcon(NodeIconType.ROOT_MEDIA, size = 24.dp) },
                    onCheckedChange = { checked -> onUpdateVisibility { it.copy(showMedia = checked) } }
                )

                ShowCheckRow(
                    label = "LocalSend",
                    checked = visibility.showLocalSend,
                    checkColor = checkColor,
                    tag = "show_opt_localsend",
                    iconContent = { NodeSmallIcon(NodeIconType.ROOT_LOCALSEND, size = 24.dp) },
                    onCheckedChange = { checked -> onUpdateVisibility { it.copy(showLocalSend = checked) } }
                )

                ShowCheckRow(
                    label = "Recycle bin",
                    checked = visibility.showTrash,
                    checkColor = checkColor,
                    tag = "show_opt_trash",
                    iconContent = { NodeSmallIcon(NodeIconType.ROOT_TRASH, size = 24.dp) },
                    onCheckedChange = { checked -> onUpdateVisibility { it.copy(showTrash = checked) } }
                )

                ShowCheckRow(
                    label = "Link Device Folder",
                    checked = visibility.showLinkFolder,
                    checkColor = checkColor,
                    tag = "show_opt_link_folder",
                    iconContent = { NodeSmallIcon(NodeIconType.ROOT_LINK_ACTION, size = 24.dp) },
                    onCheckedChange = { checked -> onUpdateVisibility { it.copy(showLinkFolder = checked) } }
                )
            }
        }
    }
}

@Composable
private fun ShowCheckRow(
    label: String,
    checked: Boolean,
    checkColor: Color,
    tag: String,
    iconContent: @Composable () -> Unit,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            iconContent()
        }
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Normal
            ),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(
                checkedColor = checkColor,
                checkmarkColor = Color.White
            )
        )
    }
}

@Composable
fun ConfigureButtonsDialog(
    buttonOrder: List<String>,
    hiddenButtons: Set<String>,
    longPressActions: Map<String, String>,
    onToggleButton: (String, Boolean) -> Unit,
    onMoveUp: (String) -> Unit,
    onMoveDown: (String) -> Unit,
    onSetLongPressAction: (String, String) -> Unit,
    onResetDefaults: () -> Unit,
    onDismiss: () -> Unit
) {
    val checkColor = Color(0xFF00796B)
    val orderedSpecs = androidx.compose.runtime.remember(buttonOrder) {
        val byId = com.example.model.DEFAULT_RAIL_BUTTONS.associateBy { it.id }
        val base = buttonOrder.mapNotNull { byId[it] }
        val missing = com.example.model.DEFAULT_RAIL_BUTTONS.filter { spec -> base.none { it.id == spec.id } }
        base + missing
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 12.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(min = 300.dp, max = 420.dp)
                .heightIn(max = 620.dp)
                .testTag("configure_buttons_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header: 4-square configure grid icon + "Configure buttons"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RailButtonSmallIcon("configure_buttons", size = 24.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Configure buttons",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Normal
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                }

                // "Up" / "Down" column headers matching screenshot 5
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 62.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Up",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(42.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    Text(
                        text = "Down",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(42.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                ) {
                    items(orderedSpecs.size, key = { orderedSpecs[it].id }) { index ->
                        val spec = orderedSpecs[index]
                        val isVisible = spec.id !in hiddenButtons
                        val lpActionId = longPressActions[spec.id] ?: ""
                        val lpLabel = com.example.model.longPressActionLabel(lpActionId)
                        var showLpMenu by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 56.dp)
                                .clickable { onToggleButton(spec.id, !isVisible) }
                                .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)
                                .testTag("cfg_btn_row_${spec.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.size(30.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                RailButtonSmallIcon(spec.id, size = 24.dp)
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Box(modifier = Modifier.weight(1f)) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { showLpMenu = true }
                                ) {
                                    Text(
                                        text = spec.label,
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontSize = 15.5.sp,
                                            lineHeight = 19.sp
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (lpLabel != null) {
                                        Text(
                                            text = "Action for long press:",
                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = lpLabel,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                                androidx.compose.material3.DropdownMenu(
                                    expanded = showLpMenu,
                                    onDismissRequest = { showLpMenu = false }
                                ) {
                                    com.example.model.LONG_PRESS_ACTION_CHOICES.forEach { (choiceId, choiceLabel) ->
                                        androidx.compose.material3.DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = if (choiceId == lpActionId) "✓ $choiceLabel" else choiceLabel,
                                                    fontWeight = if (choiceId == lpActionId) FontWeight.Bold else FontWeight.Normal
                                                )
                                            },
                                            onClick = {
                                                showLpMenu = false
                                                onSetLongPressAction(spec.id, choiceId)
                                            }
                                        )
                                    }
                                }
                            }

                            // Up button with caption
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(42.dp)
                                    .clickable(enabled = index > 0) { onMoveUp(spec.id) }
                                    .padding(vertical = 4.dp)
                                    .testTag("cfg_up_${spec.id}")
                            ) {
                                Icon(
                                    imageVector = com.example.ui.components.RailArrowUpIcon,
                                    contentDescription = "Move ${spec.label} up",
                                    tint = if (index > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Up",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = if (index > 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                )
                            }

                            // Down button with caption
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(42.dp)
                                    .clickable(enabled = index < orderedSpecs.lastIndex) { onMoveDown(spec.id) }
                                    .padding(vertical = 4.dp)
                                    .testTag("cfg_down_${spec.id}")
                            ) {
                                Icon(
                                    imageVector = com.example.ui.components.RailArrowDownIcon,
                                    contentDescription = "Move ${spec.label} down",
                                    tint = if (index < orderedSpecs.lastIndex) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Down",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = if (index < orderedSpecs.lastIndex) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                )
                            }

                            Checkbox(
                                checked = isVisible,
                                onCheckedChange = { onToggleButton(spec.id, it) },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = checkColor,
                                    checkmarkColor = Color.White
                                ),
                                modifier = Modifier.testTag("cfg_check_${spec.id}")
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                }

                // Bottom footer: Reset + CLOSE
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onResetDefaults) {
                        Text("RESET", color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("configure_buttons_close")
                    ) {
                        Text("CLOSE", color = checkColor, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
