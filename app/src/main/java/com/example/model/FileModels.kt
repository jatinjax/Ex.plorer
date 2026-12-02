package com.example.model

enum class PaneSide {
    LEFT,
    RIGHT;

    fun opposite(): PaneSide = if (this == LEFT) RIGHT else LEFT
}

enum class SortBy(val label: String) {
    NAME("Name"),
    SIZE("Size"),
    DATE("Date"),
    TYPE("Type")
}

enum class PaneLayoutMode(val label: String, val subtitle: String) {
    AUTO("Classic Peeking (Auto)", "Peeking dual pane on phones, split on tablets"),
    PEEKING_CLASSIC("Classic Peeking", "Main pane with peeking opposite tab"),
    SIDE_BY_SIDE("Side-by-Side Split", "Both panes open simultaneously")
}

enum class ThemeMode(val label: String, val subtitle: String) {
    XPLORE_SAGE("Classic Sage", "Sage teal & cream"),
    DARK_CLASSIC("Classic Dark", "Obsidian charcoal with amber folders"),
    AMOLED_BLACK("AMOLED Black", "True pitch-black OLED contrast"),
    MIDNIGHT_NAVY("Midnight Navy", "Deep slate blue with gold accents"),
    FOREST_EMERALD("Forest Emerald", "Pine slate with emerald highlights"),
    CRIMSON_GRAPHITE("Crimson Graphite", "Warm dark graphite & coral"),
    LIGHT_CLASSIC("Classic Light", "Crisp daylight white & ocean blue"),
    WARM_SEPIA("Warm Sepia", "Soft parchment & terracotta ink"),
    SYSTEM_DYNAMIC("System Dynamic", "Adapts to Android wallpaper & mode")
}

enum class NodeIconType {
    ROOT_STORAGE,
    ROOT_SD_CARD,
    ROOT_INTERNAL_APP,
    ROOT_LAN,
    ROOT_FTP,
    ROOT_WEB_STORAGE,
    ROOT_SSH,
    ROOT_WIFI_SHARING,
    ROOT_WIFI_SERVER_ROW,
    ROOT_ADD_DEVICE,
    ROOT_DLNA,
    ROOT_FTP_SERVER,
    ROOT_HISTORY,
    REMOTE_SERVER,
    ROOT_RECENT,
    ROOT_SHOW,
    ROOT_LINKED,
    ROOT_LINK_ACTION,
    ROOT_MEDIA,
    ROOT_DISK_MAP,
    ROOT_APPS,
    ROOT_WIFI,
    ROOT_LOCALSEND,
    ROOT_VAULT,
    ROOT_TRASH,
    ROOT_BOOKMARKS,
    ROOT_SEARCH,
    FOLDER,
    ARCHIVE,
    IMAGE,
    AUDIO,
    VIDEO,
    TEXT_CODE,
    PDF_DOC,
    WORD_DOC,
    PPT_DOC,
    EXCEL_DOC,
    APK,
    BINARY,
    BOOKMARK_ITEM,
    CLOUD_GOOGLE_DRIVE,
    CLOUD_ONEDRIVE,
    CLOUD_DROPBOX,
    CLOUD_MEGA,
    CLOUD_FILEN,
    CLOUD_BOX,
    CLOUD_WEBDAV,
    CLOUD_MEDIAFIRE,
    CLOUD_PCLOUD,
    CLOUD_DEGOO,
    CLOUD_OWNCLOUD_NEXTCLOUD,
    CLOUD_JIOCLOUD,
    CLOUD_YANDEX
}

enum class VirtualToolType {
    LINK_DEVICE_FOLDER,
    DISK_MAP,
    APP_MANAGER,
    WIFI_SHARE,
    FTP_SERVER,
    LOCALSEND,
    VAULT,
    TRASH,
    INSTANT_SEARCH,
    HISTORY,
    WIFI_SERVER_ROW,
    ADD_WIFI_DEVICE,
    SCAN_LAN,
    SCAN_DLNA
}

enum class MediaCategoryType(val label: String) {
    IMAGES("Images"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    DOCUMENTS("Documents")
}

sealed interface NodeRef {
    val stableId: String

    data object VirtualRoot : NodeRef {
        override val stableId: String = "vroot://"
    }

    data object RecentFiles : NodeRef {
        override val stableId: String = "vrecent://"
    }

    data object ShowSection : NodeRef {
        override val stableId: String = "vshow://"
    }

    data object BookmarksFolder : NodeRef {
        override val stableId: String = "vbookmarks://"
    }

    data object MediaHub : NodeRef {
        override val stableId: String = "vmedia://"
    }

    data class MediaCategory(val category: MediaCategoryType) : NodeRef {
        override val stableId: String = "vmedia://${category.name}"
    }

    data class MediaItem(
        val contentUri: String,
        val displayName: String,
        val sizeBytes: Long,
        val lastModified: Long,
        val mimeType: String
    ) : NodeRef {
        override val stableId: String = "media://$contentUri"
    }

    data class VirtualTool(val tool: VirtualToolType) : NodeRef {
        override val stableId: String = "vtool://${tool.name}"
    }

    data class NetworkSection(val protocol: NetworkProtocol) : NodeRef {
        override val stableId: String = "vnet://${protocol.name}"
    }

    data object WifiSharingSection : NodeRef {
        override val stableId: String = "vwifi_sharing://"
    }

    data class AddNetworkServerAction(val protocol: NetworkProtocol) : NodeRef {
        override val stableId: String = "vnet_add://${protocol.name}"
    }

    data class RemoteServerRef(val serverId: String, val protocol: NetworkProtocol) : NodeRef {
        override val stableId: String = "remote://${protocol.name}/$serverId"
    }

    data class LocalFile(val path: String) : NodeRef {
        override val stableId: String = "local://$path"
    }

    data class SafDoc(
        val treeUri: String,
        val documentId: String,
        val displayName: String,
        val isDirectory: Boolean,
        val mimeType: String = ""
    ) : NodeRef {
        override val stableId: String = "saf://$treeUri::$documentId"
    }

    data class RemovableStoragePending(
        val uuid: String,
        val displayName: String,
        val pathHint: String = ""
    ) : NodeRef {
        override val stableId: String = "sd_pending://${uuid.ifBlank { pathHint }}"
    }

    data class ZipArchive(
        val archiveRef: NodeRef,
        val entryPath: String,
        val isDirectory: Boolean
    ) : NodeRef {
        override val stableId: String = "zip://${archiveRef.stableId}::$entryPath"
    }

    data object AddCloudStorageAction : NodeRef {
        override val stableId: String = "vcloud_add://"
    }

    data class CloudAccountRoot(
        val accountId: String,
        val provider: CloudProvider
    ) : NodeRef {
        override val stableId: String = "cloud_acc://$accountId"
    }

    data class CloudItem(
        val accountId: String,
        val provider: CloudProvider,
        val remoteId: String,
        val remotePath: String,
        val displayName: String,
        val isDirectory: Boolean,
        val sizeBytes: Long = 0L,
        val lastModified: Long = 0L,
        val mimeType: String = "",
        val downloadUrl: String = "",
        val safTreeUri: String = "",
        val safDocId: String = ""
    ) : NodeRef {
        override val stableId: String = "cloud_item://$accountId::${remoteId.ifBlank { remotePath }}"
    }
}

data class TreeNodeItem(
    val id: String,
    val name: String,
    val subtitle: String,
    val depth: Int,
    val hasVerticalGuides: List<Boolean>,
    val isLastChild: Boolean,
    val isDirectory: Boolean,
    val isArchive: Boolean,
    val isExpandable: Boolean,
    val isExpanded: Boolean,
    val isSelected: Boolean,
    val isHidden: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
    val mimeType: String,
    val iconType: NodeIconType,
    val nodeRef: NodeRef,
    val canDelete: Boolean = true,
    val canWriteInside: Boolean = false,
    val folderCount: Int = -1,
    val fileCount: Int = -1,
    val storageFreeBytes: Long = -1L,
    val storageTotalBytes: Long = -1L,
    val toggleActive: Boolean? = null,
    val subtitleBadge: String = ""
)

data class PaneState(
    val side: PaneSide,
    val currentRootRef: NodeRef = NodeRef.VirtualRoot,
    val currentPathLabel: String = "Root",
    val breadcrumbs: List<Pair<String, NodeRef>> = listOf("Root" to NodeRef.VirtualRoot),
    val expandedIds: Set<String> = emptySet(),
    val items: List<TreeNodeItem> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val selectedItems: Map<String, TreeNodeItem> = emptyMap(),
    val focusedId: String? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val filterQuery: String = "",
    val sortBy: SortBy = SortBy.NAME,
    val sortAscending: Boolean = true,
    val scrollIndex: Int = 0
)

data class BookmarkEntry(
    val id: String,
    val name: String,
    val pathOrUri: String,
    val isSaf: Boolean,
    val treeUri: String = "",
    val documentId: String = ""
)

data class LinkedSafFolder(
    val treeUri: String,
    val displayName: String
)

data class RemovableStorageVolume(
    val uuid: String,
    val label: String,
    val directoryPath: String? = null,
    val matchedSafTreeUri: String? = null,
    val matchedSafRootDocId: String? = null,
    val isLocallyReadable: Boolean = false,
    val isLocallyWritable: Boolean = false,
    val freeBytes: Long = -1L,
    val totalBytes: Long = -1L
) {
    val isAutoLinked: Boolean
        get() = isLocallyReadable || !matchedSafTreeUri.isNullOrBlank()
}

data class PaneRootVisibility(
    val showRecentFiles: Boolean = false,
    val showLan: Boolean = false,
    val showFtp: Boolean = false,
    val showWebStorage: Boolean = false,
    val showAppManager: Boolean = false,
    val showSsh: Boolean = false,
    val showWifiFileSharing: Boolean = false,
    val showDlna: Boolean = false,
    val showVault: Boolean = false,
    val showFavorites: Boolean = false,
    val showMedia: Boolean = false,
    val showLocalSend: Boolean = false,
    val showTrash: Boolean = false,
    val showLinkFolder: Boolean = false
) {
    companion object {
        /** Left pane (Main screen) defaults: Storage, Root, Recent files, App manager, Show */
        fun defaultMainPane(): PaneRootVisibility = PaneRootVisibility(
            showRecentFiles = true,
            showAppManager = true
        )

        /** Right pane (Other screen) defaults: Storage, Root, LAN, FTP, Web storage, SSH, WiFi file sharing, DLNA, Vault, Show */
        fun defaultOtherPane(): PaneRootVisibility = PaneRootVisibility(
            showLan = true,
            showFtp = true,
            showWebStorage = true,
            showSsh = true,
            showWifiFileSharing = true,
            showDlna = true,
            showVault = true
        )
    }
}

enum class RootAccessMode(val label: String, val description: String) {
    NORMAL("Normal", "Showing root folder normal way, works on all devices"),
    SUPERUSER("Superuser", "Root access via su binary for advanced folders"),
    SUPERUSER_MOUNT("Superuser + mount writable", "Remount system partitions read-write when possible")
}

enum class GridModeOption(val label: String) {
    DISABLED("Disabled"),
    ENABLED("Enabled"),
    AUTO("Auto")
}

enum class SortMediaBy(val label: String) {
    DEFAULT("Default"),
    NAME("Name"),
    DATE("Date"),
    SIZE("Size")
}

enum class SortFoldersBy(val label: String) {
    NAME("Name"),
    SIZE("Size"),
    DATE("Date")
}

enum class DarkThemeOption(val label: String) {
    AUTO("Auto"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class RecycleBinMode(val label: String) {
    DISABLED("Disabled"),
    ENABLED("Enabled"),
    ASK("Ask")
}

enum class AppLanguageOption(val label: String, val tag: String) {
    DEFAULT("Default", ""),
    ENGLISH("English", "en"),
    SPANISH("Spanish", "es"),
    HINDI("Hindi", "hi"),
    GERMAN("German", "de"),
    FRENCH("French", "fr"),
    PORTUGUESE("Portuguese", "pt"),
    ARABIC("Arabic", "ar")
}

enum class PortraitToolbarButton(val label: String) {
    SWITCH_PANE("Switch pane"),
    FIND("Find"),
    SPLIT_VIEW("Split view"),
    SWAP_PANES("Swap panes"),
    DISK_MAP("Disk map")
}

data class RailButtonSpec(
    val id: String,
    val label: String,
    val defaultVisible: Boolean,
    val defaultLongPressActionId: String? = null
)

val LONG_PRESS_ACTION_CHOICES: List<Pair<String, String>> = listOf(
    "" to "None",
    "home" to "Home",
    "show_other_pane" to "Show folder in other pane",
    "move" to "Move",
    "move_to_zip" to "Move to Zip",
    "step_forward" to "Step forward",
    "step_back" to "Step back",
    "paste" to "Paste",
    "clear_clipboard" to "Clear clipboard"
)

fun longPressActionLabel(actionId: String?): String? {
    if (actionId.isNullOrBlank()) return null
    return LONG_PRESS_ACTION_CHOICES.firstOrNull { it.first == actionId }?.second
        ?: actionId.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

val DEFAULT_RAIL_BUTTONS: List<RailButtonSpec> = listOf(
    RailButtonSpec("show_details", "Show details", defaultVisible = false),
    RailButtonSpec("filter", "Filter", defaultVisible = false),
    RailButtonSpec("home", "Home", defaultVisible = false),
    RailButtonSpec("bookmarks", "Bookmarks", defaultVisible = false),
    RailButtonSpec("up_dir", "Up dir", defaultVisible = true, defaultLongPressActionId = "home"),
    RailButtonSpec("switch_pane", "Switch pane", defaultVisible = false, defaultLongPressActionId = "show_other_pane"),
    RailButtonSpec("disk_map", "Disk map", defaultVisible = true),
    RailButtonSpec("show_other_pane", "Show folder in other pane", defaultVisible = false),
    RailButtonSpec("rename", "Rename", defaultVisible = true),
    RailButtonSpec("copy", "Copy", defaultVisible = true, defaultLongPressActionId = "move"),
    RailButtonSpec("paste", "Paste", defaultVisible = true),
    RailButtonSpec("clipboard", "Clipboard", defaultVisible = true, defaultLongPressActionId = "move"),
    RailButtonSpec("move", "Move", defaultVisible = false),
    RailButtonSpec("zip", "Create ZIP", defaultVisible = true, defaultLongPressActionId = "move_to_zip"),
    RailButtonSpec("delete", "Delete", defaultVisible = true),
    RailButtonSpec("new_folder", "New folder", defaultVisible = true),
    RailButtonSpec("play", "Play", defaultVisible = false),
    RailButtonSpec("wifi_server", "WiFi server", defaultVisible = true),
    RailButtonSpec("ftp_server", "FTP server", defaultVisible = true),
    RailButtonSpec("share", "Share", defaultVisible = false),
    RailButtonSpec("new_text_file", "New text file", defaultVisible = true),
    RailButtonSpec("show_hidden", "Show hidden", defaultVisible = true),
    RailButtonSpec("sort_by", "Sort by", defaultVisible = true),
    RailButtonSpec("find", "Find", defaultVisible = true),
    RailButtonSpec("config", "Configuration", defaultVisible = true),
    RailButtonSpec("key_shortcuts", "Key shortcuts", defaultVisible = false),
    RailButtonSpec("configure_buttons", "Configure buttons", defaultVisible = true),
    RailButtonSpec("step_back", "Step back", defaultVisible = false, defaultLongPressActionId = "step_forward"),
    RailButtonSpec("history", "History", defaultVisible = true, defaultLongPressActionId = "step_back"),
    RailButtonSpec("exit", "Exit", defaultVisible = false),
    RailButtonSpec("refresh", "Refresh", defaultVisible = false),
    RailButtonSpec("localsend", "LocalSend", defaultVisible = true),
    RailButtonSpec("resolution", "Resolution", defaultVisible = false),
    RailButtonSpec("themes", "Themes", defaultVisible = false)
)

val DEFAULT_RAIL_BUTTON_ORDER: List<String> = DEFAULT_RAIL_BUTTONS.map { it.id }

val DEFAULT_HIDDEN_RAIL_BUTTONS: Set<String> = DEFAULT_RAIL_BUTTONS
    .filterNot { it.defaultVisible }
    .map { it.id }
    .toSet()

val DEFAULT_RAIL_LONG_PRESS: Map<String, String> = DEFAULT_RAIL_BUTTONS
    .mapNotNull { spec -> spec.defaultLongPressActionId?.let { spec.id to it } }
    .toMap()

data class AppPreferences(
    val themeMode: ThemeMode = ThemeMode.XPLORE_SAGE,
    val showHiddenFiles: Boolean = false,
    val showTreeLines: Boolean = true,
    val useRecycleBin: Boolean = true,
    val paneLayoutMode: PaneLayoutMode = PaneLayoutMode.AUTO,
    val resolutionScale: Float = 1.0f,
    val sortBy: SortBy = SortBy.NAME,
    val sortAscending: Boolean = true,
    val bookmarks: List<BookmarkEntry> = emptyList(),
    val linkedFolders: List<LinkedSafFolder> = emptyList(),
    val vaultPinHash: String? = null,
    val leftRootVisibility: PaneRootVisibility = PaneRootVisibility.defaultMainPane(),
    val rightRootVisibility: PaneRootVisibility = PaneRootVisibility.defaultOtherPane(),
    val hiddenRailButtons: Set<String> = DEFAULT_HIDDEN_RAIL_BUTTONS,
    val railButtonOrder: List<String> = DEFAULT_RAIL_BUTTON_ORDER,
    val railLongPressActions: Map<String, String> = DEFAULT_RAIL_LONG_PRESS,
    val rootAccessMode: RootAccessMode = RootAccessMode.NORMAL,
    val showMediaDetails: Boolean = true,
    val gridMode: GridModeOption = GridModeOption.DISABLED,
    val openApkAsZip: Boolean = false,
    val sortMediaBy: SortMediaBy = SortMediaBy.DEFAULT,
    val sortReversed: Boolean = false,
    val sortAudioByMetadata: Boolean = false,
    val sortFoldersBy: SortFoldersBy = SortFoldersBy.NAME,
    val textEncoding: String = "utf-8",
    val vibrateOnOps: Boolean = true,
    val itemHeightPercent: Int = 100,
    val fontScalePercent: Int = 100,
    val fullscreenMode: Boolean = false,
    val programPasswordHash: String? = null,
    val useFingerprintLock: Boolean = false,
    val darkThemeOption: DarkThemeOption = DarkThemeOption.AUTO,
    val rememberLastPath: Boolean = true,
    val savedLeftPath: String = "",
    val savedRightPath: String = "",
    val savedActivePane: PaneSide = PaneSide.LEFT,
    val savedLeftExpandedIds: Set<String> = emptySet(),
    val savedRightExpandedIds: Set<String> = emptySet(),
    val savedLeftFocusedId: String = "",
    val savedRightFocusedId: String = "",
    val askToExit: Boolean = true,
    val recycleBinMode: RecycleBinMode = RecycleBinMode.ENABLED,
    val appLanguage: AppLanguageOption = AppLanguageOption.DEFAULT,
    val clipboardToolbar: Boolean = false,
    val showFolderDetails: Boolean = true,
    val portraitToolbarButtons: Set<PortraitToolbarButton> = setOf(PortraitToolbarButton.SWITCH_PANE)
)

data class FileOperationProgress(
    val title: String,
    val currentItem: String,
    val completedCount: Int,
    val totalCount: Int
)

data class FilePropertiesInfo(
    val name: String,
    val pathDisplay: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val fileCount: Int,
    val folderCount: Int,
    val lastModified: Long,
    val mimeType: String,
    val permissions: String,
    val md5: String?,
    val sha1: String?,
    val sha256: String?,
    val nodeRef: NodeRef
)

data class InstalledAppInfo(
    val label: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val apkPath: String,
    val apkSizeBytes: Long,
    val lastUpdateTime: Long,
    val isSystemApp: Boolean
)

data class DiskMapNode(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val isDirectory: Boolean,
    val itemCount: Int,
    val children: List<DiskMapNode>,
    val nodeRef: NodeRef
)

data class TrashEntry(
    val id: String,
    val originalName: String,
    val originalParentPath: String,
    val trashedFilePath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val deletedAt: Long
)

data class SearchHit(
    val name: String,
    val pathDisplay: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val isDirectory: Boolean,
    val mimeType: String,
    val matchedLinePreview: String?,
    val nodeRef: NodeRef
)

sealed interface ToolOverlay {
    data class TextEditor(
        val title: String,
        val nodeRef: NodeRef,
        val readOnly: Boolean
    ) : ToolOverlay

    data class HexViewer(
        val title: String,
        val nodeRef: NodeRef
    ) : ToolOverlay

    data class ImageViewer(
        val title: String,
        val currentRef: NodeRef,
        val siblingImages: List<NodeRef>,
        val autoSlideshow: Boolean = false
    ) : ToolOverlay

    data class VideoPlayer(
        val title: String,
        val nodeRef: NodeRef
    ) : ToolOverlay

    data class PdfViewer(
        val title: String,
        val nodeRef: NodeRef,
        val openInEditMode: Boolean = false
    ) : ToolOverlay

    data class OfficeViewer(
        val title: String,
        val nodeRef: NodeRef,
        val mimeType: String = "",
        val openInEditMode: Boolean = false
    ) : ToolOverlay

    data class PropertiesDialog(
        val nodeRef: NodeRef
    ) : ToolOverlay

    data class BatchRenameDialog(
        val side: PaneSide,
        val nodes: List<TreeNodeItem>
    ) : ToolOverlay

    data class DiskMap(
        val rootRef: NodeRef,
        val rootTitle: String
    ) : ToolOverlay

    data object AppManager : ToolOverlay
    data class WifiShare(val initialTargetPath: String? = null) : ToolOverlay
    data object FtpServer : ToolOverlay
    data class RemoteBrowser(val serverId: String) : ToolOverlay
    data class AddEditServer(
        val protocol: NetworkProtocol,
        val existingServerId: String? = null
    ) : ToolOverlay
    data object LanScanner : ToolOverlay
    data object History : ToolOverlay
    data class LocalSend(val initialTab: LocalSendTab = LocalSendTab.RECEIVE) : ToolOverlay
    data object Vault : ToolOverlay
    data object Trash : ToolOverlay
    data class Search(
        val side: PaneSide,
        val searchRoot: NodeRef,
        val rootTitle: String,
        val initialQuery: String = ""
    ) : ToolOverlay
    data object Settings : ToolOverlay
    data object ThemePicker : ToolOverlay
    data object ResolutionPicker : ToolOverlay
    data object PermissionsAccess : ToolOverlay
    data class CloudStorageManager(val initialProvider: CloudProvider? = null) : ToolOverlay
}
