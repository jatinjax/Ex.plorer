package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Https
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.WifiClientInfo
import com.example.data.WifiFileServer
import com.example.data.WifiServerState
import com.example.ui.theme.LocalXPlorerPalette

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WifiActiveSecurityBanner(
    wifiState: WifiServerState,
    onCopyPin: () -> Unit,
    onRotatePin: () -> Unit,
    onExtendAutoStop: () -> Unit
) {
    val palette = LocalXPlorerPalette.current
    val clipboard = LocalClipboardManager.current
    var showPin by remember(wifiState.activePasscode) { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Active security status badges
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SecurityBadgeChip(
                text = if (wifiState.security.requireAuth) "PIN Protected" else "Open Access",
                isProtected = wifiState.security.requireAuth
            )
            SecurityBadgeChip(
                text = if (wifiState.security.readOnly) "Read-Only" else "Read & Write",
                isProtected = wifiState.security.readOnly
            )
            if (wifiState.security.requireApproval) {
                SecurityBadgeChip(text = "Approval Gate", isProtected = true)
            }
            if (wifiState.security.requireHttps) {
                SecurityBadgeChip(text = "HTTPS / TLS", isProtected = true)
            }
            if (wifiState.autoStopRemainingSec > 0) {
                val mins = wifiState.autoStopRemainingSec / 60
                val secs = wifiState.autoStopRemainingSec % 60
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Timer,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = "Auto-stop %02d:%02d".format(mins, secs),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }

        // Active Access PIN banner (when authentication is active)
        if (wifiState.security.requireAuth && wifiState.activePasscode.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, palette.successEmerald.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = palette.successEmerald,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Access PIN / Password",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (showPin) wifiState.activePasscode else "•".repeat(wifiState.activePasscode.length.coerceAtLeast(6)),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("wifi_active_pin_text")
                        )
                    }
                    IconButton(
                        onClick = { showPin = !showPin },
                        modifier = Modifier.size(48.dp).testTag("wifi_toggle_pin_visibility")
                    ) {
                        Icon(
                            imageVector = if (showPin) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (showPin) "Hide access PIN" else "Show access PIN"
                        )
                    }
                    IconButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(wifiState.activePasscode))
                            onCopyPin()
                        },
                        modifier = Modifier.size(48.dp).testTag("wifi_copy_pin_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy access PIN"
                        )
                    }
                    IconButton(
                        onClick = onRotatePin,
                        modifier = Modifier.size(48.dp).testTag("wifi_rotate_pin_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Generate new PIN and sign out active browsers"
                        )
                    }
                }
            }
        }

        // Optional TLS certificate fingerprint + Auto-Stop quick extend
        if (wifiState.security.requireHttps && wifiState.tlsFingerprintShort.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Https,
                        contentDescription = null,
                        tint = palette.mediaTeal,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "TLS SHA-256: ${wifiState.tlsFingerprintShort}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (wifiState.autoStopRemainingSec in 1..600) {
            OutlinedButton(
                onClick = onExtendAutoStop,
                modifier = Modifier.fillMaxWidth().testTag("wifi_extend_timer_btn")
            ) {
                Icon(Icons.Default.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Extend Auto-Stop (+15 min)")
            }
        }
    }
}

@Composable
private fun SecurityBadgeChip(text: String, isProtected: Boolean) {
    val palette = LocalXPlorerPalette.current
    val bg = if (isProtected) palette.successEmerald.copy(alpha = 0.16f) else palette.folderAmber.copy(alpha = 0.18f)
    val fg = if (isProtected) palette.successEmerald else palette.folderAmber
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bg
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun WifiPendingApprovalsCard(
    pendingClients: List<WifiClientInfo>,
    onApprove: (String) -> Unit,
    onBlock: (String) -> Unit
) {
    if (pendingClients.isEmpty()) return
    val palette = LocalXPlorerPalette.current

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.5.dp, palette.folderAmber),
        modifier = Modifier.fillMaxWidth().testTag("wifi_pending_approvals_card")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = palette.folderAmber,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = "${stringResource(R.string.wifi_security_pending_title)} (${pendingClients.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = palette.folderAmber
                )
            }
            pendingClients.forEach { client ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = client.deviceLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = client.ip,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = { onApprove(client.ip) },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.successEmerald),
                            modifier = Modifier.testTag("wifi_approve_${client.ip}")
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Approve")
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        OutlinedButton(
                            onClick = { onBlock(client.ip) },
                            modifier = Modifier.testTag("wifi_deny_${client.ip}")
                        ) {
                            Text("Block", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WifiSecurityControlsCard(
    isRunning: Boolean,
    requireAuth: Boolean,
    passcodeText: String,
    readOnly: Boolean,
    requireApproval: Boolean,
    requireHttps: Boolean,
    autoStopMinutes: Int,
    onRequireAuthChange: (Boolean) -> Unit,
    onPasscodeChange: (String) -> Unit,
    onReadOnlyChange: (Boolean) -> Unit,
    onRequireApprovalChange: (Boolean) -> Unit,
    onRequireHttpsChange: (Boolean) -> Unit,
    onAutoStopMinutesChange: (Int) -> Unit
) {
    val palette = LocalXPlorerPalette.current
    var showPasscodeInput by remember { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth().testTag("wifi_security_controls_card")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = palette.successEmerald,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = stringResource(R.string.wifi_security_title),
                    style = MaterialTheme.typography.titleSmall
                )
            }

            // 1. PIN / Password protection
            SecurityToggleRow(
                title = stringResource(R.string.wifi_security_pin_title),
                subtitle = stringResource(R.string.wifi_security_pin_subtitle),
                checked = requireAuth,
                enabled = !isRunning,
                tag = "wifi_security_auth_switch",
                onCheckedChange = onRequireAuthChange
            )

            if (requireAuth && !isRunning) {
                OutlinedTextField(
                    value = passcodeText,
                    onValueChange = { onPasscodeChange(it.take(32)) },
                    label = { Text("Access PIN / Password") },
                    placeholder = { Text("Auto-generated 6-digit PIN if empty") },
                    singleLine = true,
                    visualTransformation = if (showPasscodeInput) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { showPasscodeInput = !showPasscodeInput },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = if (showPasscodeInput) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (showPasscodeInput) "Hide passcode" else "Show passcode"
                                )
                            }
                            IconButton(
                                onClick = { onPasscodeChange(WifiFileServer.generateRandomPin()) },
                                modifier = Modifier.size(48.dp).testTag("wifi_generate_pin_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Generate random 6-digit PIN"
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("wifi_passcode_input")
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

            // 2. Read-Only Mode (can be toggled live even while server is running!)
            SecurityToggleRow(
                title = stringResource(R.string.wifi_security_readonly_title),
                subtitle = stringResource(R.string.wifi_security_readonly_subtitle),
                checked = readOnly,
                enabled = true,
                tag = "wifi_security_readonly_switch",
                onCheckedChange = onReadOnlyChange
            )

            // 3. Require Device Approval (can be toggled live!)
            SecurityToggleRow(
                title = stringResource(R.string.wifi_security_approval_title),
                subtitle = stringResource(R.string.wifi_security_approval_subtitle),
                checked = requireApproval,
                enabled = true,
                tag = "wifi_security_approval_switch",
                onCheckedChange = onRequireApprovalChange
            )

            // 4. HTTPS-Only TLS Encryption
            SecurityToggleRow(
                title = stringResource(R.string.wifi_security_https_title),
                subtitle = stringResource(R.string.wifi_security_https_subtitle),
                checked = requireHttps,
                enabled = !isRunning,
                tag = "wifi_security_https_switch",
                onCheckedChange = onRequireHttpsChange
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

            // 5. Auto-Stop Timer chips
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.wifi_security_autostop_title),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(0 to "Off", 15 to "15 min", 30 to "30 min", 60 to "60 min").forEach { (mins, label) ->
                        FilterChip(
                            selected = autoStopMinutes == mins,
                            onClick = { onAutoStopMinutesChange(mins) },
                            enabled = !isRunning,
                            label = { Text(label) },
                            modifier = Modifier.testTag("wifi_autostop_$mins")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SecurityToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            modifier = Modifier.testTag(tag)
        )
    }
}

@Composable
fun WifiConnectedDevicesCard(
    wifiState: WifiServerState,
    onBlockClient: (String) -> Unit,
    onUnblockClient: (String) -> Unit,
    onRevokeAll: () -> Unit
) {
    if (!wifiState.isRunning || (wifiState.connectedClients.isEmpty() && wifiState.blockedIps.isEmpty())) return

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth().testTag("wifi_connected_devices_card")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Devices,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.wifi_security_devices_title),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                if (wifiState.connectedClients.isNotEmpty()) {
                    TextButton(
                        onClick = onRevokeAll,
                        modifier = Modifier.testTag("wifi_revoke_all_btn")
                    ) {
                        Text("Disconnect All", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            wifiState.connectedClients.forEach { client ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = client.deviceLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "${client.ip} • ${client.requestCount} requests",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { onBlockClient(client.ip) },
                        modifier = Modifier.size(48.dp).testTag("wifi_block_${client.ip}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Block,
                            contentDescription = "Block ${client.ip}",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            if (wifiState.blockedIps.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                Text(
                    text = "Blocked Devices",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error
                )
                wifiState.blockedIps.sorted().forEach { ip ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = ip,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { onUnblockClient(ip) },
                            modifier = Modifier.testTag("wifi_unblock_$ip")
                        ) {
                            Icon(Icons.Default.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Unblock")
                        }
                    }
                }
            }
        }
    }
}
