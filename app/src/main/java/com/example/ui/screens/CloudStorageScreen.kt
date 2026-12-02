package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.filled.Key
import com.example.data.CloudOAuthHelper
import com.example.data.CustomOAuthCredentials
import com.example.model.CloudAccount
import com.example.model.CloudAuthType
import com.example.model.CloudProvider
import com.example.util.Formatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudStorageScreen(
    accounts: List<CloudAccount>,
    customOAuthCredentials: Map<CloudProvider, CustomOAuthCredentials> = emptyMap(),
    initialProvider: CloudProvider? = null,
    isConnecting: Boolean = false,
    statusError: String? = null,
    onSaveOAuthCredentials: (provider: CloudProvider, clientId: String, clientSecret: String) -> Unit = { _, _, _ -> },
    onClearOAuthCredentials: (provider: CloudProvider) -> Unit = {},
    onClearError: () -> Unit = {},
    onStartOAuth: (provider: CloudProvider, useEuRegion: Boolean) -> Unit,
    onLinkViaSafProvider: (provider: CloudProvider) -> Unit,
    onConnectWebDav: (
        provider: CloudProvider,
        displayName: String,
        url: String,
        username: String,
        password: String,
        allowLocalHttp: Boolean
    ) -> Unit,
    onBrowseAccountInTree: (accountId: String) -> Unit,
    onRefreshAccount: (accountId: String) -> Unit,
    onDisconnectAccount: (accountId: String) -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    var selectedProvider by remember(initialProvider) {
        mutableStateOf(initialProvider ?: CloudProvider.GOOGLE_DRIVE)
    }
    var useEuPCloud by remember { mutableStateOf(false) }
    var webDavLabel by remember(selectedProvider) {
        mutableStateOf(
            when (selectedProvider) {
                CloudProvider.JIOCLOUD -> "JioCloud"
                CloudProvider.YANDEX_DISK -> "Yandex Disk"
                CloudProvider.PCLOUD -> "pCloud"
                else -> "Nextcloud"
            }
        )
    }
    var webDavUrl by remember(selectedProvider) {
        mutableStateOf(
            when (selectedProvider) {
                CloudProvider.YANDEX_DISK -> "https://webdav.yandex.com"
                CloudProvider.PCLOUD -> "https://webdav.pcloud.com"
                CloudProvider.NEXTCLOUD_WEBDAV -> "https://"
                else -> ""
            }
        )
    }
    var webDavUser by remember(selectedProvider) { mutableStateOf("") }
    var webDavPass by remember(selectedProvider) { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var allowLocalHttp by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Cloud Storage", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            text = "${accounts.size} connected • Browse directly in tree view",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("cloud_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close cloud storage")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("cloud_storage_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (accounts.isNotEmpty()) {
                item {
                    Text(
                        text = "Connected Accounts",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                items(accounts, key = { it.id }) { account ->
                    ConnectedCloudAccountCard(
                        account = account,
                        onBrowse = { onBrowseAccountInTree(account.id) },
                        onRefresh = { onRefreshAccount(account.id) },
                        onDisconnect = { onDisconnectAccount(account.id) }
                    )
                }
                item { HorizontalDivider() }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Add Cloud Storage",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Select a cloud provider to connect. Once logged in, your folders and files appear as an expandable tree under Web storage.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                CloudProviderPickerGrid(
                    selected = selectedProvider,
                    connectedProviders = accounts.map { it.provider }.toSet(),
                    customOAuthCredentials = customOAuthCredentials,
                    onSelect = {
                        if (selectedProvider != it) {
                            selectedProvider = it
                            onClearError()
                        }
                    }
                )
            }

            item {
                ProviderConnectionPanel(
                    provider = selectedProvider,
                    customOAuth = customOAuthCredentials[selectedProvider],
                    useEuPCloud = useEuPCloud,
                    onUseEuPCloudChange = { useEuPCloud = it },
                    webDavLabel = webDavLabel,
                    onWebDavLabelChange = { webDavLabel = it },
                    webDavUrl = webDavUrl,
                    onWebDavUrlChange = { webDavUrl = it },
                    webDavUser = webDavUser,
                    onWebDavUserChange = { webDavUser = it },
                    webDavPass = webDavPass,
                    onWebDavPassChange = { webDavPass = it },
                    showPassword = showPassword,
                    onToggleShowPassword = { showPassword = !showPassword },
                    allowLocalHttp = allowLocalHttp,
                    onAllowLocalHttpChange = { allowLocalHttp = it },
                    isConnecting = isConnecting,
                    statusError = statusError,
                    onSaveOAuthCredentials = { cid, csec ->
                        onSaveOAuthCredentials(selectedProvider, cid, csec)
                    },
                    onClearOAuthCredentials = { onClearOAuthCredentials(selectedProvider) },
                    onStartOAuth = { onStartOAuth(selectedProvider, useEuPCloud) },
                    onLinkViaSafProvider = { onLinkViaSafProvider(selectedProvider) },
                    onConnectWebDav = {
                        onConnectWebDav(
                            selectedProvider,
                            webDavLabel,
                            webDavUrl,
                            webDavUser,
                            webDavPass,
                            allowLocalHttp
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun ConnectedCloudAccountCard(
    account: CloudAccount,
    onBrowse: () -> Unit,
    onRefresh: () -> Unit,
    onDisconnect: () -> Unit
) {
    val brandColor = Color(account.provider.brandColorHex)
    val subtitle = when (account.authType) {
        CloudAuthType.OAUTH2 -> account.accountEmail.ifBlank { "${account.provider.displayName} (OAuth 2.0)" }
        CloudAuthType.SAF_PROVIDER -> "Android Storage Provider • ${account.provider.displayName}"
        CloudAuthType.WEBDAV -> account.endpointUrl
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cloud_account_card_${account.id}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        border = BorderStroke(1.dp, brandColor.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ProviderEmblem(provider = account.provider)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = account.labelInTree,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Connected",
                    tint = Color(0xFF2E7D32),
                    modifier = Modifier.size(20.dp)
                )
            }

            if (account.quotaTotalBytes > 0L && account.quotaUsedBytes >= 0L) {
                val fraction = (account.quotaUsedBytes.toFloat() / account.quotaTotalBytes.toFloat()).coerceIn(0f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Used ${Formatters.formatBytes(account.quotaUsedBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Total ${Formatters.formatBytes(account.quotaTotalBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = brandColor
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onBrowse,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("cloud_browse_tree_${account.id}"),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.AccountTree, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Browse in Tree", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("cloud_refresh_${account.id}"),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh cache", modifier = Modifier.size(18.dp))
                }
                OutlinedButton(
                    onClick = onDisconnect,
                    modifier = Modifier.testTag("cloud_disconnect_${account.id}"),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Logout,
                        contentDescription = "Sign out",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CloudProviderPickerGrid(
    selected: CloudProvider,
    connectedProviders: Set<CloudProvider>,
    customOAuthCredentials: Map<CloudProvider, CustomOAuthCredentials>,
    onSelect: (CloudProvider) -> Unit
) {
    val rows = remember { CloudProvider.entries.chunked(2) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pair.forEach { provider ->
                    val isSelected = provider == selected
                    val isConnected = provider in connectedProviders
                    val isOAuthReady = remember(provider, customOAuthCredentials[provider]) {
                        CloudOAuthHelper.isOAuthConfigured(provider, customOAuthCredentials[provider])
                    }
                    val brandColor = Color(provider.brandColorHex)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) brandColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) brandColor else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelect(provider) }
                            .testTag("cloud_provider_${provider.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ProviderEmblem(provider = provider, sizeDp = 30)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = provider.displayName,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = when {
                                        isConnected -> "Connected"
                                        isOAuthReady -> "OAuth Ready"
                                        provider.supportsOAuth2 -> "App / OAuth"
                                        provider == CloudProvider.JIOCLOUD -> "App / WebDAV"
                                        else -> "HTTPS WebDAV"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = when {
                                        isConnected -> Color(0xFF2E7D32)
                                        isOAuthReady -> brandColor
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ProviderConnectionPanel(
    provider: CloudProvider,
    customOAuth: CustomOAuthCredentials?,
    useEuPCloud: Boolean,
    onUseEuPCloudChange: (Boolean) -> Unit,
    webDavLabel: String,
    onWebDavLabelChange: (String) -> Unit,
    webDavUrl: String,
    onWebDavUrlChange: (String) -> Unit,
    webDavUser: String,
    onWebDavUserChange: (String) -> Unit,
    webDavPass: String,
    onWebDavPassChange: (String) -> Unit,
    showPassword: Boolean,
    onToggleShowPassword: () -> Unit,
    allowLocalHttp: Boolean,
    onAllowLocalHttpChange: (Boolean) -> Unit,
    isConnecting: Boolean,
    statusError: String?,
    onSaveOAuthCredentials: (clientId: String, clientSecret: String) -> Unit,
    onClearOAuthCredentials: () -> Unit,
    onStartOAuth: () -> Unit,
    onLinkViaSafProvider: () -> Unit,
    onConnectWebDav: () -> Unit
) {
    val oauthConfigured = remember(provider, customOAuth) {
        CloudOAuthHelper.isOAuthConfigured(provider, customOAuth)
    }
    val validationMessage = remember(provider, customOAuth) {
        CloudOAuthHelper.getClientIdValidationMessage(provider, customOAuth)
    }
    val brandColor = Color(provider.brandColorHex)

    var showOAuthConfigForm by remember(provider) { mutableStateOf(false) }
    var clientIdInput by remember(provider, customOAuth) {
        mutableStateOf(customOAuth?.clientId.orEmpty())
    }
    var clientSecretInput by remember(provider, customOAuth) {
        mutableStateOf(customOAuth?.clientSecret.orEmpty())
    }
    var showClientSecret by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ProviderEmblem(provider = provider, sizeDp = 40)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = provider.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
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

            if (provider.supportsSafLink && !oauthConfigured) {
                Button(
                    onClick = onLinkViaSafProvider,
                    enabled = !isConnecting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cloud_saf_link_btn")
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (provider == CloudProvider.JIOCLOUD) {
                            "Connect JioCloud (Android App Provider)"
                        } else {
                            "Connect via Installed ${provider.shortName} App (Instant)"
                        }
                    )
                }
                Text(
                    text = if (provider == CloudProvider.JIOCLOUD) {
                        "Pick JioCloud from the Android document provider drawer to mount your JioCloud folders directly into Ex.plorer's tree view."
                    } else {
                        "Select ${provider.displayName} in the Android folder picker for instant tree-view access without configuring OAuth keys."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (provider.supportsOAuth2) {
                if (provider.supportsSafLink && !oauthConfigured) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                }
                if (provider == CloudProvider.PCLOUD) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Use European (EU) Data Region", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Connect to eapi.pcloud.com instead of US servers",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = useEuPCloud, onCheckedChange = onUseEuPCloudChange)
                    }
                }

                if (oauthConfigured) {
                    Button(
                        onClick = onStartOAuth,
                        enabled = !isConnecting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cloud_oauth_signin_btn")
                    ) {
                        if (isConnecting) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                        } else {
                            Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text("Sign in with ${provider.displayName}")
                    }
                } else {
                    OutlinedButton(
                        onClick = onStartOAuth,
                        enabled = !isConnecting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cloud_oauth_signin_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Sign in with ${provider.displayName} (OAuth 2.0)")
                    }
                }

                if (!oauthConfigured) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (provider == CloudProvider.GOOGLE_DRIVE) {
                                    buildString {
                                        if (statusError.isNullOrBlank() && !validationMessage.isNullOrBlank()) {
                                            append(validationMessage)
                                            append("\n\n")
                                        }
                                        append("How to enable direct Google Drive OAuth 2.0:\n")
                                        append("1. In Google Cloud Console, enable Google Drive API and create a \"Desktop app\" OAuth 2.0 Client ID.\n")
                                        append("2. Paste the Client ID (*.apps.googleusercontent.com) and Client Secret below, or add them in AI Studio's Secrets panel.\n")
                                        append("3. Ex.plorer automatically uses Google's RFC 8252 loopback callback (http://127.0.0.1:8765/oauth2callback).")
                                    }
                                } else {
                                    buildString {
                                        if (statusError.isNullOrBlank() && !validationMessage.isNullOrBlank()) {
                                            append(validationMessage)
                                            append(" ")
                                        }
                                        append("Enter ${provider.secretKeyName} below or in AI Studio's Secrets panel (redirect URI: ${CloudOAuthHelper.REDIRECT_URI}).")
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = { showOAuthConfigForm = !showOAuthConfigForm },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cloud_oauth_config_toggle_btn")
                ) {
                    Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when {
                            showOAuthConfigForm -> "Hide OAuth Client ID Setup"
                            customOAuth != null -> "Edit Saved OAuth Client ID"
                            else -> "Configure ${provider.shortName} OAuth Client ID"
                        }
                    )
                }

                if (showOAuthConfigForm) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = clientIdInput,
                                onValueChange = { clientIdInput = it },
                                label = { Text(provider.secretKeyName) },
                                placeholder = {
                                    Text(
                                        when (provider) {
                                            CloudProvider.GOOGLE_DRIVE -> "1234567890-abc.apps.googleusercontent.com"
                                            CloudProvider.ONEDRIVE -> "xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx"
                                            else -> "Paste valid OAuth Client ID"
                                        }
                                    )
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("cloud_oauth_client_id_input")
                            )
                            if (provider == CloudProvider.GOOGLE_DRIVE) {
                                OutlinedTextField(
                                    value = clientSecretInput,
                                    onValueChange = { clientSecretInput = it },
                                    label = { Text("Client Secret (for Google Desktop/Web clients)") },
                                    singleLine = true,
                                    visualTransformation = if (showClientSecret) VisualTransformation.None else PasswordVisualTransformation(),
                                    trailingIcon = {
                                        IconButton(onClick = { showClientSecret = !showClientSecret }) {
                                            Icon(
                                                imageVector = if (showClientSecret) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                contentDescription = if (showClientSecret) "Hide secret" else "Show secret"
                                            )
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("cloud_oauth_client_secret_input")
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        onSaveOAuthCredentials(clientIdInput, clientSecretInput)
                                    },
                                    enabled = clientIdInput.isNotBlank(),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("cloud_oauth_save_creds_btn")
                                ) {
                                    Text("Save OAuth Key")
                                }
                                if (customOAuth != null) {
                                    OutlinedButton(
                                        onClick = {
                                            clientIdInput = ""
                                            clientSecretInput = ""
                                            onClearOAuthCredentials()
                                        },
                                        modifier = Modifier.testTag("cloud_oauth_clear_creds_btn")
                                    ) {
                                        Text("Clear")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (provider.supportsSafLink && oauthConfigured) {
                OutlinedButton(
                    onClick = onLinkViaSafProvider,
                    enabled = !isConnecting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cloud_saf_link_btn")
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Link via Installed ${provider.shortName} App")
                }
                Text(
                    text = "Select ${provider.displayName} in the Android folder picker for instant access without configuring OAuth keys.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (provider.supportsWebDav) {
                if (provider.supportsOAuth2 || provider.supportsSafLink) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = brandColor, modifier = Modifier.size(16.dp))
                    Text(
                        text = if (provider == CloudProvider.JIOCLOUD) {
                            "Or connect via JioCloud WebDAV Gateway"
                        } else {
                            "HTTPS WebDAV Login"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (provider == CloudProvider.NEXTCLOUD_WEBDAV) {
                    val presets = remember {
                        listOf(
                            "Nextcloud" to "https://cloud.example.com/remote.php/dav/files/USERNAME/",
                            "ownCloud" to "https://owncloud.example.com/remote.php/webdav/",
                            "Koofr" to "https://app.koofr.net/dav/Koofr",
                            "Yandex" to "https://webdav.yandex.com",
                            "pCloud" to "https://webdav.pcloud.com"
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        presets.forEach { (presetName, presetUrl) ->
                            FilterChip(
                                selected = webDavLabel.equals(presetName, ignoreCase = true),
                                onClick = {
                                    onWebDavLabelChange(presetName)
                                    onWebDavUrlChange(presetUrl)
                                },
                                label = { Text(presetName) },
                                modifier = Modifier.testTag("cloud_preset_${presetName.lowercase()}")
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = webDavLabel,
                    onValueChange = onWebDavLabelChange,
                    label = { Text("Account name in tree") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cloud_webdav_label_input")
                )
                OutlinedTextField(
                    value = webDavUrl,
                    onValueChange = onWebDavUrlChange,
                    label = { Text("WebDAV Server URL (https://...)") },
                    placeholder = { Text("https://cloud.example.com/remote.php/dav/files/user/") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cloud_webdav_url_input")
                )
                OutlinedTextField(
                    value = webDavUser,
                    onValueChange = onWebDavUserChange,
                    label = { Text("Username / Email") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cloud_webdav_user_input")
                )
                OutlinedTextField(
                    value = webDavPass,
                    onValueChange = onWebDavPassChange,
                    label = { Text("Password / App password") },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = onToggleShowPassword) {
                            Icon(
                                imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showPassword) "Hide password" else "Show password"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cloud_webdav_pass_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Allow HTTP on private LAN (192.168.x.x / localhost)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = allowLocalHttp,
                        onCheckedChange = onAllowLocalHttpChange,
                        modifier = Modifier.testTag("cloud_allow_lan_http_switch")
                    )
                }

                Button(
                    onClick = onConnectWebDav,
                    enabled = !isConnecting && webDavUrl.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cloud_webdav_connect_btn")
                ) {
                    if (isConnecting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                        Spacer(Modifier.width(8.dp))
                        Text("Testing connection...")
                    } else {
                        Icon(Icons.Default.Cloud, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Test & Connect")
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderEmblem(provider: CloudProvider, sizeDp: Int = 34) {
    com.example.ui.components.CloudProviderLogo(provider = provider, size = sizeDp.dp)
}
