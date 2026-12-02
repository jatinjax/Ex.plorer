package com.example.ui.screens

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.util.AppAccessStatus

@Composable
fun PermissionsAccessDialog(
    status: AppAccessStatus,
    onGrantAllClick: () -> Unit,
    onRequestAllFilesClick: () -> Unit,
    onRequestRuntimeClick: () -> Unit,
    onLinkSafFolderClick: () -> Unit,
    onOpenAppSettingsClick: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.AdminPanelSettings,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = if (status.allRequiredGranted) "All Access Granted" else "Allow Access to Run Ex.plorer",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (status.allRequiredGranted) {
                        "Ex.plorer has full access to device storage, nearby Wi-Fi sharing, and transfer alerts."
                    } else {
                        "Grant device permissions so Ex.plorer can browse internal storage, open archives, and run LocalSend."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                AccessItemRow(
                    icon = Icons.Default.FolderOpen,
                    title = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "All Files Access" else "Device Storage Access",
                    subtitle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        "Browse, copy, edit & manage files in shared storage"
                    } else {
                        "Read & write files on internal shared storage"
                    },
                    granted = status.allFilesAccess,
                    tag = "access_row_storage",
                    onClick = onRequestAllFilesClick
                )

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !status.allFilesAccess) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "If Android disables the toggle (Restricted setting), tap Open Android App Settings → ⋮ menu → Allow restricted settings, then tap All Files Access again.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    AccessItemRow(
                        icon = Icons.Default.WifiTethering,
                        title = "Nearby Wi-Fi Devices",
                        subtitle = "Discover & transfer files over LAN with LocalSend",
                        granted = status.nearbyWifiGranted,
                        tag = "access_row_nearby",
                        onClick = onRequestRuntimeClick
                    )

                    AccessItemRow(
                        icon = Icons.Default.Notifications,
                        title = "Notifications",
                        subtitle = "Show transfer status & incoming share alerts",
                        granted = status.notificationsGranted,
                        tag = "access_row_notifications",
                        onClick = onRequestRuntimeClick
                    )
                }

                val totalExternalLinks = status.autoLinkedSdCount + status.linkedSafCount
                AccessItemRow(
                    icon = Icons.Default.CreateNewFolder,
                    title = "SD Card & Custom Folders (SAF)",
                    subtitle = when {
                        status.autoLinkedSdCount > 0 && status.linkedSafCount > 0 ->
                            "${status.autoLinkedSdCount} SD card(s) auto-linked • ${status.linkedSafCount} custom folder(s) linked"
                        status.autoLinkedSdCount > 0 ->
                            "${status.autoLinkedSdCount} SD card(s) auto-linked • Tap to link extra folder"
                        status.linkedSafCount > 0 ->
                            "${status.linkedSafCount} folder(s) linked via system picker"
                        else ->
                            "SD cards auto-link when inserted • Optional: pick custom or Android/data folder"
                    },
                    granted = totalExternalLinks > 0,
                    tag = "access_row_saf",
                    isOptional = true,
                    onClick = onLinkSafFolderClick
                )

                if (!status.allRequiredGranted) {
                    OutlinedButton(
                        onClick = onOpenAppSettingsClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("open_app_settings_access_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open Android App Settings")
                    }
                }
            }
        },
        confirmButton = {
            if (!status.allRequiredGranted) {
                Button(
                    onClick = onGrantAllClick,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("grant_all_access_btn")
                ) {
                    Text("Grant All Access")
                }
            } else {
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("access_done_btn")
                ) {
                    Text("Start Exploring")
                }
            }
        },
        dismissButton = {
            if (!status.allRequiredGranted) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("access_later_btn")
                ) {
                    Text("Later")
                }
            }
        }
    )
}

@Composable
private fun AccessItemRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    tag: String,
    isOptional: Boolean = false,
    onClick: () -> Unit
) {
    val borderColor = if (granted) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    } else if (isOptional) {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.65f)
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (granted) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        },
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.WarningAmber,
                contentDescription = if (granted) "Granted" else "Permission needed",
                tint = if (granted) {
                    MaterialTheme.colorScheme.primary
                } else if (isOptional) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                },
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun AccessStatusBanner(
    missingCount: Int,
    onGrantClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onGrantClick)
            .testTag("access_needed_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.AdminPanelSettings,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Storage or device access needed ($missingCount pending)",
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            TextButton(
                onClick = onGrantClick,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("banner_grant_access_btn")
            ) {
                Text(
                    text = "Grant Access",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}
