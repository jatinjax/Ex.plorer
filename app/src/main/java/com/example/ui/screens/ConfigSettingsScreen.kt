package com.example.ui.screens

import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import com.example.ui.theme.bottomBarSafeInsets
import com.example.ui.theme.readableWidthCap
import com.example.ui.theme.topBarSafeInsets
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Recycling
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.model.AppLanguageOption
import com.example.model.AppPreferences
import com.example.model.BookmarkEntry
import com.example.model.DarkThemeOption
import com.example.model.GridModeOption
import com.example.model.PaneLayoutMode
import com.example.model.PortraitToolbarButton
import com.example.model.RecycleBinMode
import com.example.model.RootAccessMode
import com.example.model.SortBy
import com.example.model.SortFoldersBy
import com.example.model.SortMediaBy
import com.example.model.ThemeMode
import com.example.model.TreeNodeItem
import com.example.ui.theme.LocalXPlorerPalette
import com.example.util.Formatters

/**
 * Confirmation dialog shown automatically when Copy or Move to opposite pane is triggered (Photo 1).
 */
@Composable
fun CopyMoveConfirmDialog(
    items: List<TreeNodeItem>,
    destinationPath: String,
    initialMoveMode: Boolean,
    onConfirm: (isMove: Boolean, customSingleName: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalXPlorerPalette.current
    val checkColor = Color(0xFF00796B)
    val isSingle = items.size == 1
    var moveMode by remember(initialMoveMode) { mutableStateOf(initialMoveMode) }
    var isEditingName by remember { mutableStateOf(false) }
    var customName by remember(items) { mutableStateOf(if (isSingle) items.first().name else "") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 12.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("copy_move_confirm_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                // Header: Icon + "Copy"
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = null,
                        tint = palette.mediaTeal,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = if (moveMode) "Move" else "Copy",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Normal
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Item name row + optional inline rename via pencil icon
                if (isSingle && isEditingName) {
                    OutlinedTextField(
                        value = customName,
                        onValueChange = { customName = it },
                        label = { Text("Destination name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("copy_rename_input")
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isSingle) customName else "${items.size} items selected",
                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!isSingle) {
                                Text(
                                    text = items.take(3).joinToString(", ") { it.name } +
                                        if (items.size > 3) " +${items.size - 3} more" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (isSingle) {
                            IconButton(
                                onClick = { isEditingName = true },
                                modifier = Modifier
                                    .size(44.dp)
                                    .testTag("copy_edit_name_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Edit copied name",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Checkbox: Move mode (delete source files)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { moveMode = !moveMode }
                        .padding(vertical = 4.dp)
                        .testTag("copy_move_mode_checkbox"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = moveMode,
                        onCheckedChange = { moveMode = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = checkColor,
                            checkmarkColor = Color.White
                        )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Move mode (delete source files)",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.5.sp),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = if (moveMode) "Move to" else "Copy to",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.PhoneAndroid,
                        contentDescription = null,
                        tint = palette.expandTriangle,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = destinationPath,
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.5.sp),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("copy_destination_path")
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("copy_dialog_cancel")
                    ) {
                        Text("CANCEL", color = checkColor, fontWeight = FontWeight.Medium)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(
                        onClick = {
                            val edited = if (isSingle && customName.trim().isNotEmpty()) customName.trim() else null
                            onConfirm(moveMode, edited)
                        },
                        enabled = !isSingle || customName.trim().isNotEmpty(),
                        modifier = Modifier.testTag("copy_dialog_ok")
                    ) {
                        Text("OK", color = checkColor, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun ProgramPasswordDialog(
    hasExistingPassword: Boolean,
    onSetPassword: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    var pwd by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val mismatch = confirm.isNotEmpty() && pwd != confirm

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text(if (hasExistingPassword) "Change Program Password" else "Set Program Password") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Require this password before opening Ex.plorer.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = pwd,
                    onValueChange = { pwd = it },
                    label = { Text("New password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    label = { Text("Confirm password") },
                    visualTransformation = PasswordVisualTransformation(),
                    isError = mismatch,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (mismatch) {
                    Text("Passwords do not match", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSetPassword(pwd); onDismiss() },
                enabled = pwd.isNotEmpty() && pwd == confirm
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row {
                if (hasExistingPassword) {
                    TextButton(onClick = { onSetPassword(null); onDismiss() }) {
                        Text("Clear", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
fun ProgramLockOverlay(
    expectedHash: String,
    allowFingerprint: Boolean,
    onUnlocked: () -> Unit
) {
    val context = LocalContext.current
    var entered by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun launchBiometric() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                val cancellation = CancellationSignal()
                val prompt = android.hardware.biometrics.BiometricPrompt.Builder(context)
                    .setTitle("Unlock Ex.plorer")
                    .setSubtitle("Verify identity to access files")
                    .setNegativeButton("Use Password", context.mainExecutor) { _, _ -> }
                    .build()
                prompt.authenticate(
                    cancellation,
                    context.mainExecutor,
                    object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: android.hardware.biometrics.BiometricPrompt.AuthenticationResult?) {
                            onUnlocked()
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                            errorMsg = errString?.toString()
                        }
                    }
                )
            }.onFailure {
                errorMsg = "Biometric prompt unavailable on this device"
            }
        } else {
            errorMsg = "Fingerprint requires Android 9+"
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("program_lock_overlay"),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text("Ex.plorer Locked", style = MaterialTheme.typography.headlineSmall)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Enter your program password to continue",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(18.dp))
            OutlinedTextField(
                value = entered,
                onValueChange = {
                    entered = it
                    errorMsg = null
                    if (Formatters.sha256String(it) == expectedHash) {
                        onUnlocked()
                    }
                },
                label = { Text("Password") },
                visualTransformation = PasswordVisualTransformation(),
                isError = errorMsg != null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            errorMsg?.let { msg ->
                Spacer(modifier = Modifier.height(6.dp))
                Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(modifier = Modifier.height(14.dp))
            Button(
                onClick = {
                    if (Formatters.sha256String(entered) == expectedHash) {
                        onUnlocked()
                    } else {
                        errorMsg = "Incorrect password"
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Unlock")
            }
            if (allowFingerprint && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { launchBiometric() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Use Fingerprint")
                }
            }
        }
    }
}

@Composable
fun KeyShortcutsDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Keyboard, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Key & Rail Shortcuts") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val shortcuts = listOf(
                    "Long-press file/folder" to "Open context menu",
                    "Long-press Up dir" to "Jump to Home root",
                    "Long-press Copy / Clipboard" to "Move to opposite pane",
                    "Long-press Create ZIP" to "Move items to ZIP/7z",
                    "Long-press History" to "Step back in pane history",
                    "Tap opposite pane tab" to "Switch active pane",
                    "Tap Search (Main / Folder)" to "Ultra Search or folder filter"
                )
                shortcuts.forEach { (key, desc) ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(key, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun BookmarksPickerDialog(
    bookmarks: List<BookmarkEntry>,
    onSelectBookmark: (BookmarkEntry) -> Unit,
    onRemoveBookmark: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Bookmark, contentDescription = null, tint = LocalXPlorerPalette.current.folderAmber) },
        title = { Text("Bookmarks") },
        text = {
            if (bookmarks.isEmpty()) {
                Text(
                    "No bookmarks yet. Long-press any folder and choose 'Add to favorites' or 'Add shortcut'.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    bookmarks.forEach { bm ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onSelectBookmark(bm); onDismiss() }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Bookmark, contentDescription = null, tint = LocalXPlorerPalette.current.folderAmber, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(bm.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(bm.pathOrUri, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { onRemoveBookmark(bm.id) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Remove bookmark", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun SettingsScreen(
    prefs: AppPreferences,
    onShowHiddenChange: (Boolean) -> Unit,
    onRootAccessChange: (RootAccessMode) -> Unit,
    onShowMediaDetailsChange: (Boolean) -> Unit,
    onGridModeChange: (GridModeOption) -> Unit,
    onOpenApkAsZipChange: (Boolean) -> Unit,
    onSortByChange: (SortBy) -> Unit,
    onSortMediaByChange: (SortMediaBy) -> Unit,
    onSortReversedChange: (Boolean) -> Unit,
    onSortAudioByMetadataChange: (Boolean) -> Unit,
    onSortFoldersByChange: (SortFoldersBy) -> Unit,
    onTextEncodingChange: (String) -> Unit,
    onVibrateChange: (Boolean) -> Unit,
    onItemHeightChange: (Int) -> Unit,
    onFontScaleChange: (Int) -> Unit,
    onFullscreenChange: (Boolean) -> Unit,
    onProgramPasswordChange: (String?) -> Unit,
    onUseFingerprintChange: (Boolean) -> Unit,
    onDarkThemeChange: (DarkThemeOption) -> Unit,
    onRememberLastPathChange: (Boolean) -> Unit,
    onAskToExitChange: (Boolean) -> Unit,
    onRecycleBinModeChange: (RecycleBinMode) -> Unit,
    onLanguageChange: (AppLanguageOption) -> Unit,
    onClipboardToolbarChange: (Boolean) -> Unit,
    onShowFolderDetailsChange: (Boolean) -> Unit,
    onTogglePortraitToolbarButton: (PortraitToolbarButton) -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onShowTreeLinesChange: (Boolean) -> Unit,
    onPaneLayoutModeChange: (PaneLayoutMode) -> Unit,
    onResolutionScaleChange: (Float) -> Unit,
    onOpenPermissions: () -> Unit,
    onUnlinkSafFolder: (String) -> Unit,
    onRemoveBookmark: (String) -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    var showPrivacyPolicy by remember { mutableStateOf(false) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var showToolbarButtonsDialog by remember { mutableStateOf(false) }
    val palette = LocalXPlorerPalette.current

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .topBarSafeInsets()
                        .padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close configuration")
                    }
                    Text("Configuration", style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp))
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .bottomBarSafeInsets(),
            contentAlignment = Alignment.TopCenter
        ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .readableWidthCap()
                .testTag("configuration_list")
        ) {
            // 1. Show Hidden files
            item {
                ConfigSwitchRow(
                    icon = Icons.Default.Visibility,
                    iconTint = palette.expandTriangle,
                    title = "Show Hidden files",
                    subtitle = "Include hidden files in list (those starting with dot).",
                    checked = prefs.showHiddenFiles,
                    tag = "cfg_show_hidden",
                    onCheckedChange = onShowHiddenChange
                )
            }
            // 2. Root access
            item {
                ConfigDropdownRow(
                    icon = null,
                    iconTint = Color.Unspecified,
                    title = "Root access",
                    valueLabel = "${prefs.rootAccessMode.label}\n${prefs.rootAccessMode.description}",
                    subtitle = "Method of accessing root folder \"/\" on device.\nFor using advanced settings, device need to be \"rooted\".",
                    options = RootAccessMode.entries.map { it to it.label },
                    tag = "cfg_root_access",
                    onSelect = onRootAccessChange
                )
            }
            // 3. Show Media files
            item {
                ConfigSwitchRow(
                    icon = null,
                    iconTint = Color.Unspecified,
                    title = "Show Media files",
                    subtitle = "Show details about media (images, video, audio).",
                    checked = prefs.showMediaDetails,
                    tag = "cfg_show_media",
                    onCheckedChange = onShowMediaDetailsChange
                )
            }
            // 4. Grid mode
            item {
                ConfigDropdownRow(
                    icon = null,
                    iconTint = Color.Unspecified,
                    title = "Grid mode",
                    valueLabel = prefs.gridMode.label,
                    subtitle = null,
                    options = GridModeOption.entries.map { it to it.label },
                    tag = "cfg_grid_mode",
                    onSelect = onGridModeChange
                )
            }
            // 5. Open as ZIP
            item {
                ConfigSwitchRow(
                    icon = Icons.Default.Android,
                    iconTint = Color(0xFF7CB342),
                    title = "Open as ZIP",
                    subtitle = "Open APK files as ZIP by default.",
                    checked = prefs.openApkAsZip,
                    tag = "cfg_open_apk_zip",
                    onCheckedChange = onOpenApkAsZipChange
                )
            }
            // 6. Sort by
            item {
                val sortLabel = if (prefs.sortBy == SortBy.TYPE) "Extension" else prefs.sortBy.label
                ConfigDropdownRow(
                    icon = Icons.AutoMirrored.Filled.Sort,
                    iconTint = MaterialTheme.colorScheme.error,
                    title = "Sort by",
                    valueLabel = sortLabel,
                    subtitle = "Sorting order of files.",
                    options = SortBy.entries.map { it to (if (it == SortBy.TYPE) "Extension" else it.label) },
                    tag = "cfg_sort_by",
                    onSelect = onSortByChange
                )
            }
            // 7. Sort media by
            item {
                ConfigDropdownRow(
                    icon = Icons.AutoMirrored.Filled.Sort,
                    iconTint = MaterialTheme.colorScheme.error,
                    title = "Sort media by",
                    valueLabel = prefs.sortMediaBy.label,
                    subtitle = "Sort order of images and video. If set to other than default, then media are grouped together before other files in folder.",
                    options = SortMediaBy.entries.map { it to it.label },
                    tag = "cfg_sort_media_by",
                    onSelect = onSortMediaByChange
                )
            }
            // 8. Reversed
            item {
                ConfigSwitchRow(
                    icon = Icons.AutoMirrored.Filled.Sort,
                    iconTint = MaterialTheme.colorScheme.error,
                    title = "Reversed",
                    subtitle = "Reverse sorting order",
                    checked = prefs.sortReversed,
                    tag = "cfg_sort_reversed",
                    onCheckedChange = onSortReversedChange
                )
            }
            // 9. Sort audio by metadata
            item {
                ConfigSwitchRow(
                    icon = Icons.AutoMirrored.Filled.Sort,
                    iconTint = MaterialTheme.colorScheme.error,
                    title = "Sort audio by metadata",
                    subtitle = "Sort audio files by artist, album, track number, song name.",
                    checked = prefs.sortAudioByMetadata,
                    tag = "cfg_sort_audio_meta",
                    onCheckedChange = onSortAudioByMetadataChange
                )
            }
            // 10. Sort folders by
            item {
                ConfigDropdownRow(
                    icon = Icons.AutoMirrored.Filled.Sort,
                    iconTint = MaterialTheme.colorScheme.error,
                    title = "Sort folders by",
                    valueLabel = prefs.sortFoldersBy.label,
                    subtitle = null,
                    options = SortFoldersBy.entries.map { it to it.label },
                    tag = "cfg_sort_folders_by",
                    onSelect = onSortFoldersByChange
                )
            }
            // 11. Text coding
            item {
                val encodings = listOf("utf-8", "utf-16", "iso-8859-1", "us-ascii", "windows-1251", "windows-1252")
                ConfigDropdownRow(
                    icon = null,
                    iconTint = Color.Unspecified,
                    title = "Text coding",
                    valueLabel = prefs.textEncoding,
                    subtitle = "Text coding used when opening non-unicode text files.",
                    options = encodings.map { it to it },
                    tag = "cfg_text_coding",
                    onSelect = onTextEncodingChange
                )
            }
            // 12. Vibrate
            item {
                ConfigSwitchRow(
                    icon = null,
                    iconTint = Color.Unspecified,
                    title = "Vibrate",
                    subtitle = "Vibrate after successful copy/move/delete operation.",
                    checked = prefs.vibrateOnOps,
                    tag = "cfg_vibrate",
                    onCheckedChange = onVibrateChange
                )
            }
            // 13. Item height
            item {
                val heights = listOf(80, 90, 100, 115, 130, 150)
                ConfigDropdownRow(
                    icon = null,
                    iconTint = Color.Unspecified,
                    title = "Item height",
                    valueLabel = "${prefs.itemHeightPercent}%",
                    subtitle = "Height of single item in file list.",
                    options = heights.map { it to "$it%" },
                    tag = "cfg_item_height",
                    onSelect = onItemHeightChange
                )
            }
            // 14. Font scale
            item {
                val scales = listOf(80, 90, 100, 115, 130, 150)
                ConfigDropdownRow(
                    icon = null,
                    iconTint = Color.Unspecified,
                    title = "Font scale",
                    valueLabel = "${prefs.fontScalePercent}%",
                    subtitle = "Font scale used in application.",
                    options = scales.map { it to "$it%" },
                    tag = "cfg_font_scale",
                    onSelect = onFontScaleChange
                )
            }
            // 15. Fullscreen
            item {
                ConfigSwitchRow(
                    icon = null,
                    iconTint = Color.Unspecified,
                    title = "Fullscreen",
                    subtitle = "Show in fullscreen.",
                    checked = prefs.fullscreenMode,
                    tag = "cfg_fullscreen",
                    onCheckedChange = onFullscreenChange
                )
            }
            // 16. Program password
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showPasswordDialog = true }
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .testTag("cfg_program_password")
                ) {
                    Text(
                        text = "Program password",
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (prefs.programPasswordHash != null) "Set (tap to change or clear)" else "Not set",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Password used to enter the application.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            }
            // 17. Use fingerprint sensor
            item {
                ConfigSwitchRow(
                    icon = Icons.Default.Fingerprint,
                    iconTint = Color.White,
                    iconBadgeBg = Color(0xFF546E7A),
                    title = "Use fingerprint sensor",
                    subtitle = "Use Fingerprint scanner when opening app.",
                    checked = prefs.useFingerprintLock,
                    tag = "cfg_fingerprint",
                    onCheckedChange = onUseFingerprintChange
                )
            }
            // 18. Dark theme
            item {
                ConfigDropdownRow(
                    icon = Icons.Default.DarkMode,
                    iconTint = Color(0xFFF5F5F5),
                    title = "Dark theme",
                    valueLabel = prefs.darkThemeOption.label,
                    subtitle = "Use dark theme.",
                    options = DarkThemeOption.entries.map { it to it.label },
                    tag = "cfg_dark_theme",
                    onSelect = onDarkThemeChange
                )
            }
            // 19. Remember last path
            item {
                ConfigSwitchRow(
                    icon = null,
                    iconTint = Color.Unspecified,
                    title = "Remember last path",
                    subtitle = "When starting app, return to same location where you were last time.",
                    checked = prefs.rememberLastPath,
                    tag = "cfg_remember_last_path",
                    onCheckedChange = onRememberLastPathChange
                )
            }
            // 20. Ask to exit
            item {
                ConfigSwitchRow(
                    icon = null,
                    iconTint = Color.Unspecified,
                    title = "Ask to exit",
                    subtitle = "When enabled, back button must be pressed twice to exit app.",
                    checked = prefs.askToExit,
                    tag = "cfg_ask_to_exit",
                    onCheckedChange = onAskToExitChange
                )
            }
            // 21. Use Recycle bin
            item {
                ConfigDropdownRow(
                    icon = Icons.Default.Recycling,
                    iconTint = palette.successEmerald,
                    title = "Use Recycle bin",
                    valueLabel = prefs.recycleBinMode.label,
                    subtitle = "Enable or disable use of Recycle bin for internal storage.",
                    options = RecycleBinMode.entries.map { it to it.label },
                    tag = "cfg_recycle_bin_mode",
                    onSelect = onRecycleBinModeChange
                )
            }
            // 22. Language
            item {
                ConfigDropdownRow(
                    icon = Icons.Default.Language,
                    iconTint = MaterialTheme.colorScheme.onSurface,
                    title = "Language",
                    valueLabel = prefs.appLanguage.label,
                    subtitle = "Application language.",
                    options = AppLanguageOption.entries.map { it to it.label },
                    tag = "cfg_language",
                    onSelect = onLanguageChange
                )
            }
            // 23. Clipboard toolbar
            item {
                ConfigSwitchRow(
                    icon = Icons.AutoMirrored.Filled.Assignment,
                    iconTint = palette.folderAmber,
                    title = "Clipboard toolbar",
                    subtitle = "Automatically show Clipboard when files are marked.",
                    checked = prefs.clipboardToolbar,
                    tag = "cfg_clipboard_toolbar",
                    onCheckedChange = onClipboardToolbarChange
                )
            }
            // 24. Show folder details
            item {
                ConfigSwitchRow(
                    icon = null,
                    iconTint = Color.Unspecified,
                    title = "Show folder details",
                    subtitle = "Show number of child files on a folder.",
                    checked = prefs.showFolderDetails,
                    tag = "cfg_show_folder_details",
                    onCheckedChange = onShowFolderDetailsChange
                )
            }
            // 25. Toolbar buttons
            item {
                val activeLabels = prefs.portraitToolbarButtons
                    .takeIf { it.isNotEmpty() }
                    ?.joinToString(", ") { it.label }
                    ?: "None"
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showToolbarButtonsDialog = true }
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .testTag("cfg_toolbar_buttons")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Toolbar buttons",
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = activeLabels,
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.5.sp),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Buttons shown in toolbar in portrait mode",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            }

            // Visual Theme Palettes & Layout Customization
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        "Appearance & Dual-Pane Layout",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    ThemeMode.entries.forEach { mode ->
                        ThemeSwatchCard(
                            mode = mode,
                            selected = prefs.themeMode == mode,
                            onClick = { onThemeChange(mode) }
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    ResolutionSelectorContent(
                        currentScale = prefs.resolutionScale,
                        onSelectScale = onResolutionScaleChange
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    PaneLayoutMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onPaneLayoutModeChange(mode) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = prefs.paneLayoutMode == mode,
                                onClick = { onPaneLayoutModeChange(mode) }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                                Text(mode.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            }

            item {
                ConfigSwitchRow(
                    icon = null,
                    iconTint = Color.Unspecified,
                    title = "Show tree connector lines",
                    subtitle = "Draw vertical hierarchy guides in tree view",
                    checked = prefs.showTreeLines,
                    tag = "cfg_tree_lines",
                    onCheckedChange = onShowTreeLinesChange
                )
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenPermissions)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Permissions & Device Access", style = MaterialTheme.typography.bodyLarge)
                        Text("Manage All Files Access, Wi-Fi & Notification permissions", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showPrivacyPolicy = true }
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("settings_privacy_policy_row"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.PrivacyTip, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Privacy Policy", style = MaterialTheme.typography.bodyLarge)
                        Text("How Ex.plorer handles files, permissions & local data", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            if (prefs.linkedFolders.isNotEmpty()) {
                item {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text(
                        "Linked Device Folders",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
                items(prefs.linkedFolders, key = { it.treeUri }) { folder ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(folder.displayName, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        IconButton(onClick = { onUnlinkSafFolder(folder.treeUri) }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Unlink ${folder.displayName}", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            if (prefs.bookmarks.isNotEmpty()) {
                item {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text(
                        "Bookmarks",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
                items(prefs.bookmarks, key = { it.id }) { bm ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(bm.name, style = MaterialTheme.typography.bodyLarge)
                            Text(bm.pathOrUri, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { onRemoveBookmark(bm.id) }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Remove bookmark ${bm.name}", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
        }
    }

    if (showPrivacyPolicy) {
        PrivacyPolicyDialog(onDismiss = { showPrivacyPolicy = false })
    }

    if (showPasswordDialog) {
        ProgramPasswordDialog(
            hasExistingPassword = prefs.programPasswordHash != null,
            onSetPassword = onProgramPasswordChange,
            onDismiss = { showPasswordDialog = false }
        )
    }

    if (showToolbarButtonsDialog) {
        AlertDialog(
            onDismissRequest = { showToolbarButtonsDialog = false },
            title = { Text("Toolbar buttons (Portrait)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PortraitToolbarButton.entries.forEach { btn ->
                        val checked = btn in prefs.portraitToolbarButtons
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onTogglePortraitToolbarButton(btn) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { onTogglePortraitToolbarButton(btn) },
                                colors = CheckboxDefaults.colors(checkedColor = Color(0xFF00796B))
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(btn.label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showToolbarButtonsDialog = false }) { Text("Done") }
            }
        )
    }
}

@Composable
private fun ConfigSwitchRow(
    icon: ImageVector?,
    iconTint: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    tag: String,
    iconBadgeBg: Color? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    val teal = Color(0xFF00796B)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                if (iconBadgeBg != null) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(iconBadgeBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
                    }
                } else {
                    Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(24.dp))
                }
                Spacer(modifier = Modifier.width(12.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.5.sp),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = teal
                )
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
}

@Composable
private fun <T> ConfigDropdownRow(
    icon: ImageVector?,
    iconTint: Color,
    title: String,
    valueLabel: String,
    subtitle: String?,
    options: List<Pair<T, String>>,
    tag: String,
    onSelect: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = true }
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .testTag(tag)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (icon != null) {
                    Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.5.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
            }
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = valueLabel,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.5.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { (optionValue, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        expanded = false
                        onSelect(optionValue)
                    }
                )
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
}
