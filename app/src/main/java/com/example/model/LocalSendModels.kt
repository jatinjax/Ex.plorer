package com.example.model

enum class LocalSendDeviceType(val wireName: String, val label: String) {
    MOBILE("mobile", "Phone / Tablet"),
    DESKTOP("desktop", "Desktop"),
    WEB("web", "Web Browser"),
    HEADLESS("headless", "Headless"),
    SERVER("server", "Server");

    companion object {
        fun fromWire(value: String?): LocalSendDeviceType =
            entries.firstOrNull { it.wireName.equals(value, ignoreCase = true) } ?: MOBILE
    }
}

enum class QuickSaveMode(val label: String, val subtitle: String) {
    OFF("Off", "Always ask before saving incoming files"),
    FAVORITES("Favorites", "Auto-accept from starred devices"),
    ON("On", "Auto-accept all incoming transfers")
}

enum class LocalSendTab(val label: String) {
    RECEIVE("Receive"),
    SEND("Send"),
    SETTINGS("Settings")
}

enum class TransferStatus(val label: String) {
    WAITING_ACCEPT("Waiting for approval..."),
    TRANSFERRING("Transferring"),
    COMPLETED("Completed"),
    DECLINED("Declined"),
    FAILED("Failed"),
    CANCELLED("Cancelled")
}

data class FavoritePeer(
    val fingerprint: String,
    val alias: String,
    val lastIp: String = ""
)

data class LocalSendSettings(
    val alias: String = "Ex.plorer Device",
    val fingerprint: String = "",
    val port: Int = 53317,
    val multicastAddress: String = "224.0.0.167",
    val useHttps: Boolean = true,
    val quickSave: QuickSaveMode = QuickSaveMode.OFF,
    val pin: String = "",
    val autoStartServer: Boolean = true,
    val saveHistory: Boolean = true,
    val destinationTreeUri: String = "",
    val destinationLabel: String = "App Storage/LocalSend",
    val favorites: List<FavoritePeer> = emptyList()
)

data class LocalSendPeer(
    val fingerprint: String,
    val alias: String,
    val version: String = "2.1",
    val deviceModel: String = "Android",
    val deviceType: LocalSendDeviceType = LocalSendDeviceType.MOBILE,
    val ip: String,
    val port: Int = 53317,
    val protocol: String = "http",
    val hasDownload: Boolean = true,
    val lastSeenMs: Long = System.currentTimeMillis(),
    val isFavorite: Boolean = false
) {
    val shortIpTag: String
        get() = "#${ip.substringAfterLast('.')}"
}

enum class SendSourceType {
    LOCAL_FILE,
    SAF_URI,
    TEXT,
    APK
}

data class QueuedSendItem(
    val id: String,
    val fileName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val sourceType: SendSourceType,
    val localPath: String? = null,
    val uriString: String? = null,
    val textContent: String? = null,
    val relativePath: String = fileName
)

data class IncomingFileInfo(
    val id: String,
    val fileName: String,
    val sizeBytes: Long,
    val fileType: String,
    val sha256: String? = null,
    val previewText: String? = null
)

data class IncomingSessionRequest(
    val sessionId: String,
    val senderAlias: String,
    val senderModel: String,
    val senderIp: String,
    val senderFingerprint: String,
    val files: List<IncomingFileInfo>,
    val isTextOnly: Boolean = false,
    val textPreview: String? = null
) {
    val totalBytes: Long get() = files.sumOf { it.sizeBytes }
    val shortIpTag: String get() = "#${senderIp.substringAfterLast('.')}"
}

data class FileTransferItemProgress(
    val fileId: String,
    val fileName: String,
    val totalBytes: Long,
    val transferredBytes: Long,
    val done: Boolean = false,
    val error: String? = null
)

data class TransferProgressState(
    val sessionId: String,
    val isSending: Boolean,
    val peerAlias: String,
    val peerIp: String,
    val files: List<FileTransferItemProgress>,
    val currentFileName: String,
    val bytesTransferred: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
    val status: TransferStatus,
    val savedDestinationPath: String? = null,
    val savedSafTreeUri: String? = null,
    val errorMessage: String? = null
) {
    val progressFraction: Float
        get() = if (totalBytes <= 0L) 0f else (bytesTransferred.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
}

data class WebShareSessionState(
    val isActive: Boolean = false,
    val sessionId: String = "",
    val url: String = "",
    val pin: String = "",
    val files: List<QueuedSendItem> = emptyList(),
    val downloadCount: Int = 0
)

data class TransferHistoryEntry(
    val id: String,
    val timestamp: Long,
    val isSent: Boolean,
    val peerAlias: String,
    val fileSummary: String,
    val fileCount: Int,
    val totalBytes: Long,
    val status: TransferStatus,
    val savedFolderPath: String = ""
)
