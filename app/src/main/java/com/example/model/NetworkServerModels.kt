package com.example.model

enum class NetworkProtocol(
    val displayName: String,
    val shortLabel: String,
    val defaultPort: Int
) {
    LAN_SMB("LAN", "LAN / SMB", 445),
    FTP("FTP", "FTP", 21),
    WEBDAV("Web storage", "WebDAV", 443),
    SSH_SFTP("SSH File Transfer", "SFTP / SSH", 22),
    WIFI_DEVICE("WiFi device", "WiFi Share", 8088),
    DLNA("DLNA", "DLNA / UPnP", 8200)
}

data class SavedNetworkServer(
    val id: String,
    val protocol: NetworkProtocol,
    val label: String,
    val host: String,
    val port: Int = protocol.defaultPort,
    val username: String = "",
    val password: String = "",
    val basePath: String = "/",
    val useTls: Boolean = protocol == NetworkProtocol.WEBDAV && port == 443,
    val notes: String = ""
)

data class RemoteFileItem(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = 0L,
    val lastModified: Long = 0L,
    val mimeType: String = "",
    val downloadUrl: String = ""
)

data class DiscoveredLanHost(
    val ip: String,
    val hostName: String,
    val openPorts: List<Int>,
    val suggestedProtocol: NetworkProtocol,
    val label: String
)

enum class HistoryRefType {
    LOCAL,
    SAF,
    MEDIA
}

data class HistoryEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val timestamp: Long,
    val isDirectory: Boolean,
    val refType: HistoryRefType,
    val pathOrUri: String,
    val treeUri: String = "",
    val documentId: String = "",
    val mimeType: String = ""
)
