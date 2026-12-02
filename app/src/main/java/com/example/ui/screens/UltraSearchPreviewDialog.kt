package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.NodeRef
import com.example.model.SearchHit
import com.example.model.UltraQuickPreview
import com.example.ui.theme.LocalXPlorerPalette
import com.example.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun UltraSearchPreviewDialog(
    hit: SearchHit,
    loadPreview: suspend (SearchHit) -> UltraQuickPreview,
    onOpen: () -> Unit,
    onLocateInFolder: () -> Unit,
    onCopyPath: () -> Unit,
    onShare: () -> Unit,
    onSendLocalSend: () -> Unit,
    onProperties: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalXPlorerPalette.current
    var preview by remember(hit.nodeRef.stableId) { mutableStateOf<UltraQuickPreview?>(null) }
    var isLoading by remember(hit.nodeRef.stableId) { mutableStateOf(true) }

    LaunchedEffect(hit.nodeRef.stableId) {
        isLoading = true
        preview = withContext(Dispatchers.IO) { loadPreview(hit) }
        isLoading = false
    }

    val canLocate = hit.nodeRef is NodeRef.LocalFile
    val canShare = !hit.isDirectory && (hit.nodeRef is NodeRef.LocalFile || hit.nodeRef is NodeRef.SafDoc || hit.nodeRef is NodeRef.MediaItem)
    val canDelete = hit.nodeRef is NodeRef.LocalFile || hit.nodeRef is NodeRef.SafDoc

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = hit.name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = hit.pathDisplay,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Metadata strip
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val sizeStr = if (hit.isDirectory) "Folder" else Formatters.formatBytes(hit.sizeBytes)
                        val dateStr = if (hit.lastModified > 0L) Formatters.formatFullDate(hit.lastModified) else "Unknown date"
                        Text(
                            text = "$sizeStr • Modified $dateStr",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        preview?.summary?.takeIf { it.isNotBlank() }?.let { summary ->
                            Text(
                                text = summary,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Inline Preview Pane
                if (isLoading) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(72.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                    }
                } else {
                    val bmp = preview?.imageBitmap
                    val snippet = preview?.textSnippet ?: hit.matchedLinePreview
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Preview of ${hit.name}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 180.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                        )
                    } else if (!snippet.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = snippet,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 8,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                // Quick Action Rows
                PreviewActionRow(
                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                    tint = MaterialTheme.colorScheme.primary,
                    label = if (hit.isDirectory) "Open folder" else "Open file",
                    tag = "ultrasearch_action_open",
                    onClick = { onDismiss(); onOpen() }
                )
                if (canLocate) {
                    PreviewActionRow(
                        icon = Icons.Default.FolderOpen,
                        tint = palette.folderAmber,
                        label = "Locate in parent folder",
                        tag = "ultrasearch_action_locate",
                        onClick = { onDismiss(); onLocateInFolder() }
                    )
                }
                PreviewActionRow(
                    icon = Icons.Default.ContentCopy,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    label = "Copy full path",
                    tag = "ultrasearch_action_copy_path",
                    onClick = { onDismiss(); onCopyPath() }
                )
                if (canShare) {
                    PreviewActionRow(
                        icon = Icons.Default.Share,
                        tint = palette.mediaTeal,
                        label = "Share",
                        tag = "ultrasearch_action_share",
                        onClick = { onDismiss(); onShare() }
                    )
                    PreviewActionRow(
                        icon = Icons.Default.WifiTethering,
                        tint = palette.archiveViolet,
                        label = "Send via LocalSend",
                        tag = "ultrasearch_action_localsend",
                        onClick = { onDismiss(); onSendLocalSend() }
                    )
                }
                PreviewActionRow(
                    icon = Icons.Default.Info,
                    tint = palette.codeIndigo,
                    label = "Properties & hashes",
                    tag = "ultrasearch_action_props",
                    onClick = { onDismiss(); onProperties() }
                )
                if (canDelete) {
                    PreviewActionRow(
                        icon = Icons.Default.Delete,
                        tint = MaterialTheme.colorScheme.error,
                        label = "Delete",
                        tag = "ultrasearch_action_delete",
                        onClick = { onDismiss(); onDelete() }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun PreviewActionRow(
    icon: ImageVector,
    tint: Color,
    label: String,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 44.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
