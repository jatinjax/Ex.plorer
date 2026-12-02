package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.CloudOAuthHelper
import com.example.data.CustomOAuthCredentials
import com.example.model.CloudAccount
import com.example.model.CloudAuthType
import com.example.model.CloudProvider

/**
 * Floating "Add server" provider list dialog matching X-plore's Web storage UX.
 */
@Composable
fun AddCloudServerDialog(
    connectedAccounts: List<CloudAccount>,
    onSelectProvider: (CloudProvider) -> Unit,
    onManageConnected: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            shadowElevation = 14.dp,
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .heightIn(max = 620.dp)
                .testTag("web_storage_add_server_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header bar matching reference UI
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Add server",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Medium,
                            fontSize = 18.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (connectedAccounts.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onManageConnected)
                                .testTag("web_storage_manage_connected_btn")
                        ) {
                            Text(
                                text = "${connectedAccounts.size} connected",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("web_storage_provider_list")
                ) {
                    items(CloudProvider.entries, key = { it.name }) { provider ->
                        val connectedCount = connectedAccounts.count { it.provider == provider }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .clickable { onSelectProvider(provider) }
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .testTag("add_server_provider_${provider.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            CloudProviderLogo(provider = provider, size = 30.dp)
                            Text(
                                text = provider.displayName,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Normal
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (connectedCount > 0) {
                                Text(
                                    text = "$connectedCount",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Material 3 "Choose an account" dialog matching the Google Drive account picker flow.
 * Used as fallback or direct account selector when adding Google Drive.
 */
@Composable
fun ChooseGoogleAccountDialog(
    knownEmails: List<String>,
    onConfirmAccount: (emailOrNullForNew: String?) -> Unit,
    onUseDriveAppLink: () -> Unit,
    onDismiss: () -> Unit
) {
    val options = remember(knownEmails) {
        knownEmails.distinct()
    }
    // null represents "Add account"
    var selectedEmail by remember(options) {
        mutableStateOf<String?>(options.firstOrNull())
    }
    var hasChosen by remember(options) {
        mutableStateOf(true)
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 12.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("choose_google_account_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 22.dp)
            ) {
                Text(
                    text = "Choose an account",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(14.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    options.forEach { email ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable {
                                    selectedEmail = email
                                    hasChosen = true
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = email,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            RadioButton(
                                selected = hasChosen && selectedEmail == email,
                                onClick = {
                                    selectedEmail = email
                                    hasChosen = true
                                }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable {
                                selectedEmail = null
                                hasChosen = true
                            }
                            .padding(vertical = 4.dp)
                            .testTag("choose_account_add_new"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Add account",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        RadioButton(
                            selected = hasChosen && selectedEmail == null,
                            onClick = {
                                selectedEmail = null
                                hasChosen = true
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                TextButton(
                    onClick = onUseDriveAppLink,
                    modifier = Modifier.testTag("choose_account_drive_app_btn")
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Or link via Drive app")
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("choose_account_cancel_btn")
                    ) {
                        Text("Cancel")
                    }
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = { onConfirmAccount(selectedEmail) },
                        enabled = hasChosen,
                        modifier = Modifier.testTag("choose_account_ok_btn")
                    ) {
                        Text("OK", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

/**
 * Focused connection dialog for configuring any selected Web storage provider right over the tree view.
 */
@Composable
fun CloudProviderConnectDialog(
    provider: CloudProvider,
    customOAuth: CustomOAuthCredentials?,
    isConnecting: Boolean,
    statusError: String?,
    onSaveOAuthCredentials: (clientId: String, clientSecret: String) -> Unit,
    onClearOAuthCredentials: () -> Unit,
    onStartOAuth: (useEuRegion: Boolean) -> Unit,
    onLinkViaSafProvider: () -> Unit,
    onConnectWebDav: (displayName: String, url: String, user: String, pass: String, allowLanHttp: Boolean) -> Unit,
    onBackToList: () -> Unit,
    onDismiss: () -> Unit
) {
    val oauthConfigured = remember(provider, customOAuth) {
        CloudOAuthHelper.isOAuthConfigured(provider, customOAuth)
    }
    var useEuPCloud by remember(provider) { mutableStateOf(false) }
    var webDavLabel by remember(provider) { mutableStateOf(provider.shortName) }
    var webDavUrl by remember(provider) {
        mutableStateOf(
            when (provider) {
                CloudProvider.YANDEX_DISK -> "https://webdav.yandex.com"
                CloudProvider.PCLOUD -> "https://webdav.pcloud.com"
                CloudProvider.NEXTCLOUD_WEBDAV -> "https://cloud.example.com/remote.php/dav/files/"
                CloudProvider.WEBDAV -> "https://"
                else -> ""
            }
        )
    }
    var webDavUser by remember(provider) { mutableStateOf("") }
    var webDavPass by remember(provider) { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var allowLocalHttp by remember { mutableStateOf(false) }

    var showOAuthSetup by remember(provider) { mutableStateOf(false) }
    var clientIdInput by remember(provider, customOAuth) { mutableStateOf(customOAuth?.clientId.orEmpty()) }
    var clientSecretInput by remember(provider, customOAuth) { mutableStateOf(customOAuth?.clientSecret.orEmpty()) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            shadowElevation = 14.dp,
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .heightIn(max = 640.dp)
                .testTag("cloud_provider_connect_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CloudProviderLogo(provider = provider, size = 34.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = provider.displayName,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = provider.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (!statusError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = statusError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp)
                        )
                    }
                }

                if (provider.supportsOAuth2) {
                    if (provider == CloudProvider.PCLOUD) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("European (EU) server", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = useEuPCloud, onCheckedChange = { useEuPCloud = it })
                        }
                    }

                    if (oauthConfigured) {
                        Button(
                            onClick = { onStartOAuth(useEuPCloud) },
                            enabled = !isConnecting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("connect_dialog_oauth_btn")
                        ) {
                            if (isConnecting) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                            } else {
                                Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            Text("Sign in with ${provider.displayName}")
                        }
                    }
                }

                if (provider.supportsSafLink) {
                    if (oauthConfigured) {
                        OutlinedButton(
                            onClick = onLinkViaSafProvider,
                            enabled = !isConnecting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("connect_dialog_saf_btn")
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Connect via ${provider.shortName} App")
                        }
                    } else {
                        Button(
                            onClick = onLinkViaSafProvider,
                            enabled = !isConnecting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("connect_dialog_saf_btn")
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Connect via ${provider.shortName} App (Instant)")
                        }
                    }
                }

                if (provider.supportsOAuth2 && !oauthConfigured) {
                    OutlinedButton(
                        onClick = { showOAuthSetup = !showOAuthSetup },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("connect_dialog_oauth_setup_toggle")
                    ) {
                        Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (showOAuthSetup) "Hide OAuth Client ID" else "Sign in with OAuth Client ID")
                    }
                    if (showOAuthSetup) {
                        OutlinedTextField(
                            value = clientIdInput,
                            onValueChange = { clientIdInput = it },
                            label = { Text(provider.secretKeyName) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (provider == CloudProvider.GOOGLE_DRIVE) {
                            OutlinedTextField(
                                value = clientSecretInput,
                                onValueChange = { clientSecretInput = it },
                                label = { Text("Client Secret (optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onSaveOAuthCredentials(clientIdInput, clientSecretInput) },
                                enabled = clientIdInput.isNotBlank(),
                                modifier = Modifier.weight(1f)
                            ) { Text("Save Key") }
                            if (customOAuth != null) {
                                OutlinedButton(onClick = {
                                    clientIdInput = ""
                                    clientSecretInput = ""
                                    onClearOAuthCredentials()
                                }) { Text("Clear") }
                            }
                        }
                    }
                }

                if (provider.supportsWebDav) {
                    if (provider.supportsOAuth2 || provider.supportsSafLink) {
                        HorizontalDivider()
                    }
                    if (provider == CloudProvider.NEXTCLOUD_WEBDAV || provider == CloudProvider.WEBDAV) {
                        val presets = remember {
                            listOf(
                                "Nextcloud" to "https://cloud.example.com/remote.php/dav/files/USER/",
                                "ownCloud" to "https://owncloud.example.com/remote.php/webdav/",
                                "Koofr" to "https://app.koofr.net/dav/Koofr",
                                "WebDAV" to "https://"
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            presets.forEach { (label, url) ->
                                FilterChip(
                                    selected = webDavLabel.equals(label, ignoreCase = true),
                                    onClick = {
                                        webDavLabel = label
                                        webDavUrl = url
                                    },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = webDavLabel,
                        onValueChange = { webDavLabel = it },
                        label = { Text("Server label") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("connect_dialog_label_input")
                    )
                    OutlinedTextField(
                        value = webDavUrl,
                        onValueChange = { webDavUrl = it },
                        label = { Text("WebDAV URL (https://...)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("connect_dialog_url_input")
                    )
                    OutlinedTextField(
                        value = webDavUser,
                        onValueChange = { webDavUser = it },
                        label = { Text("Username / Email") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("connect_dialog_user_input")
                    )
                    OutlinedTextField(
                        value = webDavPass,
                        onValueChange = { webDavPass = it },
                        label = { Text("Password / App password") },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (showPassword) "Hide password" else "Show password"
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("connect_dialog_pass_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Allow HTTP on private LAN",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Switch(checked = allowLocalHttp, onCheckedChange = { allowLocalHttp = it })
                    }
                    Button(
                        onClick = { onConnectWebDav(webDavLabel, webDavUrl, webDavUser, webDavPass, allowLocalHttp) },
                        enabled = !isConnecting && webDavUrl.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("connect_dialog_webdav_submit_btn")
                    ) {
                        if (isConnecting) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                            Spacer(Modifier.width(8.dp))
                            Text("Connecting…")
                        } else {
                            Icon(Icons.Default.Cloud, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Save & Connect")
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = onBackToList) {
                        Text("All servers")
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Close")
                    }
                }
            }
        }
    }
}

/**
 * Floating dialog to browse, refresh, or disconnect already linked Web storage accounts.
 */
@Composable
fun ConnectedCloudServersDialog(
    accounts: List<CloudAccount>,
    onBrowseAccount: (String) -> Unit,
    onRefreshAccount: (String) -> Unit,
    onDisconnectAccount: (String) -> Unit,
    onAddAnother: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Connected Web storage",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                if (accounts.isEmpty()) {
                    Text(
                        text = "No cloud servers connected yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    accounts.forEach { acc ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CloudProviderLogo(provider = acc.provider, size = 28.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = acc.labelInTree,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = when (acc.authType) {
                                            CloudAuthType.OAUTH2 -> acc.accountEmail.ifBlank { acc.provider.displayName }
                                            CloudAuthType.SAF_PROVIDER -> "App Provider"
                                            CloudAuthType.WEBDAV -> acc.endpointUrl
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { onBrowseAccount(acc.id) }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Default.AccountTree, contentDescription = "Open in tree", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onRefreshAccount(acc.id) }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onDisconnectAccount(acc.id) }, modifier = Modifier.size(36.dp)) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Logout,
                                        contentDescription = "Disconnect",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = onAddAnother) { Text("Add server") }
                    TextButton(onClick = onDismiss) { Text("Done") }
                }
            }
        }
    }
}

/**
 * Distinct recognizable brand icon for each Web storage cloud provider.
 */
@Composable
fun CloudProviderLogo(
    provider: CloudProvider,
    size: Dp = 28.dp
) {
    when (provider) {
        CloudProvider.GOOGLE_DRIVE -> {
            Canvas(modifier = Modifier.size(size)) {
                val w = this.size.width
                val h = this.size.height
                // Green left leg
                drawPath(
                    path = Path().apply {
                        moveTo(w * 0.34f, h * 0.14f)
                        lineTo(w * 0.50f, h * 0.42f)
                        lineTo(w * 0.24f, h * 0.86f)
                        lineTo(w * 0.08f, h * 0.58f)
                        close()
                    },
                    color = Color(0xFF0F9D58)
                )
                // Yellow right leg
                drawPath(
                    path = Path().apply {
                        moveTo(w * 0.34f, h * 0.14f)
                        lineTo(w * 0.66f, h * 0.14f)
                        lineTo(w * 0.92f, h * 0.58f)
                        lineTo(w * 0.60f, h * 0.58f)
                        close()
                    },
                    color = Color(0xFFF4B400)
                )
                // Blue bottom ribbon
                drawPath(
                    path = Path().apply {
                        moveTo(w * 0.24f, h * 0.86f)
                        lineTo(w * 0.76f, h * 0.86f)
                        lineTo(w * 0.92f, h * 0.58f)
                        lineTo(w * 0.40f, h * 0.58f)
                        close()
                    },
                    color = Color(0xFF4285F4)
                )
            }
        }
        CloudProvider.DROPBOX -> {
            Canvas(modifier = Modifier.size(size)) {
                val w = this.size.width
                val h = this.size.height
                val blue = Color(0xFF0061FF)
                fun diamond(cx: Float, cy: Float, rx: Float, ry: Float) {
                    drawPath(
                        Path().apply {
                            moveTo(cx, cy - ry)
                            lineTo(cx + rx, cy)
                            lineTo(cx, cy + ry)
                            lineTo(cx - rx, cy)
                            close()
                        },
                        color = blue
                    )
                }
                diamond(w * 0.28f, h * 0.30f, w * 0.22f, h * 0.15f)
                diamond(w * 0.72f, h * 0.30f, w * 0.22f, h * 0.15f)
                diamond(w * 0.28f, h * 0.58f, w * 0.22f, h * 0.15f)
                diamond(w * 0.72f, h * 0.58f, w * 0.22f, h * 0.15f)
                diamond(w * 0.50f, h * 0.76f, w * 0.22f, h * 0.14f)
            }
        }
        CloudProvider.ONEDRIVE -> {
            Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Cloud,
                    contentDescription = null,
                    tint = Color(0xFF0078D4),
                    modifier = Modifier.size(size)
                )
            }
        }
        CloudProvider.MEGA -> {
            Surface(
                shape = CircleShape,
                color = Color(0xFFD9272E),
                modifier = Modifier.size(size)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "M",
                        color = Color.White,
                        fontWeight = FontWeight.Black,
                        fontSize = (size.value * 0.52f).sp
                    )
                }
            }
        }
        CloudProvider.FILEN -> {
            Canvas(modifier = Modifier.size(size)) {
                val r = this.size.minDimension / 2f
                val c = Offset(this.size.width / 2f, this.size.height / 2f)
                drawCircle(
                    color = Color(0xFF1F2328),
                    radius = r * 0.86f,
                    center = c,
                    style = Stroke(width = r * 0.18f)
                )
                drawCircle(
                    color = Color(0xFF1F2328),
                    radius = r * 0.42f,
                    center = c,
                    style = Stroke(width = r * 0.15f)
                )
                drawLine(
                    color = Color(0xFF1F2328),
                    start = Offset(c.x, c.y - r * 0.86f),
                    end = Offset(c.x, c.y + r * 0.86f),
                    strokeWidth = r * 0.14f,
                    cap = StrokeCap.Round
                )
            }
        }
        CloudProvider.BOX -> {
            Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
                Text(
                    text = "box",
                    color = Color(0xFF0061D5),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = (size.value * 0.44f).sp,
                    maxLines = 1
                )
            }
        }
        CloudProvider.WEBDAV -> {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color(0xFF8E24AA),
                modifier = Modifier.size(size)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Storage,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(size * 0.68f)
                    )
                }
            }
        }
        CloudProvider.MEDIAFIRE -> {
            Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.LocalFireDepartment,
                    contentDescription = null,
                    tint = Color(0xFF0088FF),
                    modifier = Modifier.size(size)
                )
            }
        }
        CloudProvider.PCLOUD -> {
            Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Cloud,
                    contentDescription = null,
                    tint = Color(0xFF17BEBB),
                    modifier = Modifier.size(size)
                )
                Text(
                    text = "P",
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = (size.value * 0.38f).sp
                )
            }
        }
        CloudProvider.DEGOO -> {
            Surface(
                shape = CircleShape,
                color = Color(0xFF212121),
                modifier = Modifier.size(size)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "∞",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = (size.value * 0.65f).sp
                    )
                }
            }
        }
        CloudProvider.NEXTCLOUD_WEBDAV -> {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color(0xFF1B3A5C),
                modifier = Modifier.size(size)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Cloud,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(size * 0.72f)
                    )
                }
            }
        }
        CloudProvider.JIOCLOUD -> {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color(0xFF0F3CC9),
                modifier = Modifier.size(size)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "JC",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = (size.value * 0.42f).sp
                    )
                }
            }
        }
        CloudProvider.YANDEX_DISK -> {
            Surface(
                shape = CircleShape,
                color = Color(0xFFFC3F1D),
                modifier = Modifier.size(size)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "Y",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = (size.value * 0.50f).sp
                    )
                }
            }
        }
    }
}
