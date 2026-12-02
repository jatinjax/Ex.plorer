package com.example.model

enum class CloudProvider(
    val displayName: String,
    val shortName: String,
    val subtitle: String,
    val supportsOAuth2: Boolean,
    val supportsSafLink: Boolean,
    val supportsWebDav: Boolean,
    val secretKeyName: String,
    val brandColorHex: Long
) {
    GOOGLE_DRIVE(
        displayName = "Google Drive",
        shortName = "Drive",
        subtitle = "Google Drive API v3 (OAuth 2.0) or Drive app link",
        supportsOAuth2 = true,
        supportsSafLink = true,
        supportsWebDav = false,
        secretKeyName = "GOOGLE_DRIVE_CLIENT_ID",
        brandColorHex = 0xFF1A73E8
    ),
    DROPBOX(
        displayName = "Dropbox",
        shortName = "Dropbox",
        subtitle = "Dropbox API v2 (OAuth 2.0) or Dropbox app link",
        supportsOAuth2 = true,
        supportsSafLink = true,
        supportsWebDav = false,
        secretKeyName = "DROPBOX_APP_KEY",
        brandColorHex = 0xFF0061FF
    ),
    ONEDRIVE(
        displayName = "OneDrive",
        shortName = "OneDrive",
        subtitle = "Microsoft Graph API (OAuth 2.0) or OneDrive app link",
        supportsOAuth2 = true,
        supportsSafLink = true,
        supportsWebDav = false,
        secretKeyName = "ONEDRIVE_CLIENT_ID",
        brandColorHex = 0xFF0078D4
    ),
    MEGA(
        displayName = "Mega.nz",
        shortName = "MEGA",
        subtitle = "Connect via installed MEGA app or MEGAcmd WebDAV server",
        supportsOAuth2 = false,
        supportsSafLink = true,
        supportsWebDav = true,
        secretKeyName = "",
        brandColorHex = 0xFFD9272E
    ),
    FILEN(
        displayName = "Filen.io",
        shortName = "Filen",
        subtitle = "Connect via installed Filen app or Filen WebDAV gateway",
        supportsOAuth2 = false,
        supportsSafLink = true,
        supportsWebDav = true,
        secretKeyName = "",
        brandColorHex = 0xFF1F2328
    ),
    BOX(
        displayName = "Box",
        shortName = "Box",
        subtitle = "Box API v2.0 (OAuth 2.0) or Box app link",
        supportsOAuth2 = true,
        supportsSafLink = true,
        supportsWebDav = false,
        secretKeyName = "BOX_CLIENT_ID",
        brandColorHex = 0xFF0061D5
    ),
    WEBDAV(
        displayName = "WebDav",
        shortName = "WebDav",
        subtitle = "Any HTTPS or LAN WebDAV server (Koofr, NAS, Synology, Apache)",
        supportsOAuth2 = false,
        supportsSafLink = false,
        supportsWebDav = true,
        secretKeyName = "",
        brandColorHex = 0xFF8E24AA
    ),
    MEDIAFIRE(
        displayName = "MediaFire",
        shortName = "MediaFire",
        subtitle = "Connect via installed MediaFire app or WebDAV bridge",
        supportsOAuth2 = false,
        supportsSafLink = true,
        supportsWebDav = true,
        secretKeyName = "",
        brandColorHex = 0xFF0070F0
    ),
    PCLOUD(
        displayName = "pCloud",
        shortName = "pCloud",
        subtitle = "pCloud REST API (US & EU servers, OAuth 2.0) or WebDAV",
        supportsOAuth2 = true,
        supportsSafLink = true,
        supportsWebDav = true,
        secretKeyName = "PCLOUD_CLIENT_ID",
        brandColorHex = 0xFF17BEBB
    ),
    DEGOO(
        displayName = "Degoo",
        shortName = "Degoo",
        subtitle = "Connect via installed Degoo app or WebDAV gateway",
        supportsOAuth2 = false,
        supportsSafLink = true,
        supportsWebDav = true,
        secretKeyName = "",
        brandColorHex = 0xFF212121
    ),
    NEXTCLOUD_WEBDAV(
        displayName = "ownCloud/Nextcloud",
        shortName = "Nextcloud",
        subtitle = "ownCloud, Nextcloud & compatible HTTPS WebDAV servers",
        supportsOAuth2 = false,
        supportsSafLink = false,
        supportsWebDav = true,
        secretKeyName = "",
        brandColorHex = 0xFF1B3A5C
    ),
    JIOCLOUD(
        displayName = "JioCloud",
        shortName = "JioCloud",
        subtitle = "Connect via JioCloud Android provider or WebDAV gateway",
        supportsOAuth2 = false,
        supportsSafLink = true,
        supportsWebDav = true,
        secretKeyName = "",
        brandColorHex = 0xFF0F3CC9
    ),
    YANDEX_DISK(
        displayName = "Yandex Disk",
        shortName = "Yandex",
        subtitle = "Yandex Disk REST API (OAuth 2.0) or WebDAV",
        supportsOAuth2 = true,
        supportsSafLink = false,
        supportsWebDav = true,
        secretKeyName = "YANDEX_DISK_CLIENT_ID",
        brandColorHex = 0xFFFC3F1D
    );

    fun iconType(): NodeIconType = when (this) {
        GOOGLE_DRIVE -> NodeIconType.CLOUD_GOOGLE_DRIVE
        DROPBOX -> NodeIconType.CLOUD_DROPBOX
        ONEDRIVE -> NodeIconType.CLOUD_ONEDRIVE
        MEGA -> NodeIconType.CLOUD_MEGA
        FILEN -> NodeIconType.CLOUD_FILEN
        BOX -> NodeIconType.CLOUD_BOX
        WEBDAV -> NodeIconType.CLOUD_WEBDAV
        MEDIAFIRE -> NodeIconType.CLOUD_MEDIAFIRE
        PCLOUD -> NodeIconType.CLOUD_PCLOUD
        DEGOO -> NodeIconType.CLOUD_DEGOO
        NEXTCLOUD_WEBDAV -> NodeIconType.CLOUD_OWNCLOUD_NEXTCLOUD
        JIOCLOUD -> NodeIconType.CLOUD_JIOCLOUD
        YANDEX_DISK -> NodeIconType.CLOUD_YANDEX
    }
}

enum class CloudAuthType {
    OAUTH2,
    WEBDAV,
    SAF_PROVIDER
}

data class CloudAccount(
    val id: String,
    val provider: CloudProvider,
    val authType: CloudAuthType,
    val displayName: String,
    val accountEmail: String = "",
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresAtMs: Long = 0L,
    val endpointUrl: String = "",
    val username: String = "",
    val password: String = "",
    val safTreeUri: String = "",
    val safRootDocId: String = "",
    val quotaUsedBytes: Long = -1L,
    val quotaTotalBytes: Long = -1L,
    val connectedAtMs: Long = System.currentTimeMillis()
) {
    val labelInTree: String
        get() = when {
            displayName.isNotBlank() -> displayName
            accountEmail.isNotBlank() -> "${provider.displayName} ($accountEmail)"
            else -> provider.displayName
        }

    val rootRemoteId: String
        get() = when (provider) {
            CloudProvider.GOOGLE_DRIVE -> "root"
            CloudProvider.ONEDRIVE -> "root"
            CloudProvider.DROPBOX -> ""
            CloudProvider.BOX -> "0"
            CloudProvider.PCLOUD -> "0"
            CloudProvider.YANDEX_DISK -> "disk:/"
            CloudProvider.MEGA,
            CloudProvider.FILEN,
            CloudProvider.WEBDAV,
            CloudProvider.MEDIAFIRE,
            CloudProvider.DEGOO,
            CloudProvider.JIOCLOUD,
            CloudProvider.NEXTCLOUD_WEBDAV -> "/"
        }
}

data class CloudEntry(
    val accountId: String,
    val provider: CloudProvider,
    val remoteId: String,
    val remotePath: String,
    val parentRemoteId: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = 0L,
    val lastModified: Long = 0L,
    val mimeType: String = "",
    val downloadUrl: String = "",
    val safTreeUri: String = "",
    val safDocId: String = ""
)
