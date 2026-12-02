package com.example.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.model.AppPreferences
import com.example.model.CloudAccount
import com.example.model.CloudAuthType
import com.example.model.MediaCategoryType
import com.example.model.NetworkProtocol
import com.example.model.NodeIconType
import com.example.model.NodeRef
import com.example.model.PaneSide
import com.example.model.RemovableStorageVolume
import com.example.model.SavedNetworkServer
import com.example.model.SortBy
import com.example.model.TreeNodeItem
import com.example.model.VirtualToolType
import com.example.util.Formatters
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream

class FileSystemEngine(
    private val context: Context,
    private val savedServersProvider: () -> List<SavedNetworkServer> = { emptyList() },
    private val wifiServerStateProvider: () -> WifiServerState = { WifiServerState() },
    private val extraRemovableRootsProvider: () -> List<File> = { emptyList() },
    private val cloudAccountsProvider: () -> List<CloudAccount> = { emptyList() },
    private val cloudClient: CloudStorageClient? = null
) {
    val safHelper = SafHelper(context)

    init {
        LargeStorageCache.initPersistent(context)
    }

    val appFilesDir: File get() = context.filesDir
    val appExternalDir: File? get() = context.getExternalFilesDir(null)
    val trashDir: File get() = File(context.filesDir, ".xplorer_trash").apply { mkdirs() }
    val vaultDir: File get() = File(context.filesDir, ".xplorer_vault").apply { mkdirs() }

    companion object {
        private const val MAX_FLATTENED_TREE_NODES = 30_000
        private const val MAX_EAGER_SUBDIR_COUNTS = 120
        private const val BOUNDED_CHILD_COUNT_LIMIT = 1_000
        private const val MAX_UNCACHED_AUDIO_META_PER_SORT = 250

        /**
         * High-performance local directory lister backed by [LargeStorageCache] (RAM + disk spillover).
         * Hoists parent write checks, reads stat metadata once per entry, and bounds child counting
         * to prevent N+1 allocation storms on directories with tens of thousands of files.
         */
        fun listLocalDirFast(
            dir: File,
            prefs: AppPreferences,
            useCache: Boolean = true
        ): List<TreeNodeItem> {
            val dirPath = dir.absolutePath
            val dirMtime = dir.lastModified()
            val hasAllFilesAccess = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
            val cacheKey = LargeStorageCache.localDirCacheKey(
                dirPath = dirPath,
                showHidden = prefs.showHiddenFiles,
                openApkAsZip = prefs.openApkAsZip,
                showFolderDetails = prefs.showFolderDetails,
                showMediaDetails = prefs.showMediaDetails,
                hasAllFilesAccess = hasAllFilesAccess
            )
            if (useCache && dirMtime > 0L) {
                LargeStorageCache.getLocalDirListing(cacheKey, dirMtime)?.let { return it }
            }

            val files = dir.listFiles() ?: return emptyList()
            val dirCanWrite = dir.canWrite()
            val showHidden = prefs.showHiddenFiles
            val openApkAsZip = prefs.openApkAsZip
            val showFolderDetails = prefs.showFolderDetails
            val showMediaDetails = prefs.showMediaDetails

            // If this directory contains a huge number of entries, avoid eager per-child f.list() storms
            val allowEagerSubdirCount = showFolderDetails && files.size <= 400
            var countedSubdirs = 0

            val result = ArrayList<TreeNodeItem>(files.size)
            for (f in files) {
                val name = f.name
                val hidden = name.startsWith(".")
                if (!showHidden && hidden) continue
                if (name == ".xplorer_trash" || name == ".xplorer_vault") continue

                val isDir = f.isDirectory
                val mod = f.lastModified()
                val len = if (isDir) 0L else f.length().coerceAtLeast(0L)
                val isArchive = !isDir && Formatters.isArchiveName(name, openApkAsZip = openApkAsZip)
                val mime = if (isDir) "" else Formatters.guessMimeType(name)
                val isMedia = !isDir && (
                    Formatters.isImageName(name, mime) ||
                        Formatters.isVideoName(name, mime) ||
                        Formatters.isAudioName(name, mime)
                    )

                val childCountLabel = if (isDir) {
                    if (showFolderDetails) {
                        val cachedCount = LargeStorageCache.getChildCount(f.absolutePath, mod)
                        if (cachedCount != null) {
                            if (cachedCount.isApproximatePlus) "${cachedCount.count}+ items"
                            else "${cachedCount.count} items"
                        } else if (allowEagerSubdirCount && countedSubdirs < MAX_EAGER_SUBDIR_COUNTS) {
                            countedSubdirs++
                            val bounded = countDirectoryChildrenBounded(f)
                            if (bounded != null) {
                                LargeStorageCache.putChildCount(f.absolutePath, mod, bounded.first, bounded.second)
                                if (bounded.second) "${bounded.first}+ items" else "${bounded.first} items"
                            } else {
                                "Protected"
                            }
                        } else {
                            "Folder"
                        }
                    } else ""
                } else {
                    if (!isMedia || showMediaDetails) Formatters.formatBytes(len) else ""
                }

                val dateStr = if (isMedia && !showMediaDetails) "" else Formatters.formatDate(mod)
                val subtitle = when {
                    childCountLabel.isNotEmpty() && dateStr.isNotEmpty() -> "$childCountLabel • $dateStr"
                    childCountLabel.isNotEmpty() -> childCountLabel
                    else -> dateStr
                }
                val ref = NodeRef.LocalFile(f.absolutePath)
                result.add(
                    TreeNodeItem(
                        id = ref.stableId,
                        name = name,
                        subtitle = subtitle,
                        depth = 0,
                        hasVerticalGuides = emptyList(),
                        isLastChild = false,
                        isDirectory = isDir,
                        isArchive = isArchive,
                        isExpandable = isDir || isArchive,
                        isExpanded = false,
                        isSelected = false,
                        isHidden = hidden,
                        sizeBytes = len,
                        lastModified = mod,
                        mimeType = mime,
                        iconType = Formatters.classifyFileIcon(name, isDir, mime),
                        nodeRef = ref,
                        canDelete = dirCanWrite,
                        canWriteInside = isDir && (dirCanWrite || f.canWrite())
                    )
                )
            }

            if (useCache && dirMtime > 0L) {
                LargeStorageCache.putLocalDirListing(cacheKey, dirPath, dirMtime, result)
            }
            return result
        }

        /**
         * Counts direct children in [dir] without allocating unbounded String arrays on API 26+.
         * Returns (count, isPlus) or null if unreadable.
         */
        private fun countDirectoryChildrenBounded(dir: File): Pair<Int, Boolean>? {
            if (!dir.canRead()) return null
            val useNio = runCatching { Build.VERSION.SDK_INT >= Build.VERSION_CODES.O }.getOrDefault(false)
            if (useNio) {
                return runCatching {
                    java.nio.file.Files.list(dir.toPath()).use { stream ->
                        val counted = stream.limit((BOUNDED_CHILD_COUNT_LIMIT + 1).toLong()).count().toInt()
                        if (counted > BOUNDED_CHILD_COUNT_LIMIT) {
                            BOUNDED_CHILD_COUNT_LIMIT to true
                        } else {
                            counted to false
                        }
                    }
                }.getOrNull()
            }
            val names = dir.list() ?: return null
            return if (names.size > BOUNDED_CHILD_COUNT_LIMIT) {
                BOUNDED_CHILD_COUNT_LIMIT to true
            } else {
                names.size to false
            }
        }
    }

    fun getPrimarySharedStorageDir(): File {
        val publicExt = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        val hasAllFiles = com.example.util.PermissionHelper.hasAllFilesAccess(context)
        val hasPublicExt = publicExt != null && publicExt.exists() && publicExt.canRead() &&
            (hasAllFiles || !publicExt.listFiles().isNullOrEmpty())
        return if (hasPublicExt) publicExt!! else (appExternalDir ?: appFilesDir)
    }

    fun computeStorageStats(dir: File): Pair<Long, Long> {
        return runCatching {
            val stat = StatFs(dir.absolutePath)
            val total = stat.totalBytes.coerceAtLeast(0L)
            val free = stat.availableBytes.coerceIn(0L, total)
            (total - free) to total
        }.getOrDefault(0L to 0L)
    }

    fun getPrimaryStorageStats(): Pair<Long, Long> {
        return computeStorageStats(getPrimarySharedStorageDir())
    }

    /**
     * Automatically discovers mounted removable SD cards & USB OTG storage volumes across
     * StorageManager, getExternalFilesDirs, /storage, and persisted SAF URI permissions.
     */
    fun discoverRemovableStorageVolumes(prefs: AppPreferences): List<RemovableStorageVolume> {
        val primaryCanonical = runCatching {
            Environment.getExternalStorageDirectory()?.canonicalPath
        }.getOrNull()
        val primaryAppExtCanonical = runCatching { appExternalDir?.canonicalPath }.getOrNull()
        val appFilesCanonical = runCatching { appFilesDir.canonicalPath }.getOrNull()

        // Collect all known SAF tree URIs (both persisted permissions and saved prefs) keyed by removable UUID
        val safByUuid = LinkedHashMap<String, Pair<String, String>>() // uuidLower -> (treeUri, rootDocId)
        val candidateUris = LinkedHashSet<String>()
        safHelper.getPersistedTreeUris().forEach { candidateUris.add(it.toString()) }
        prefs.linkedFolders.forEach { candidateUris.add(it.treeUri) }

        candidateUris.forEach { uriStr ->
            if (safHelper.isRemovableVolumeRootUri(uriStr)) {
                val uuid = safHelper.extractRemovableVolumeUuid(uriStr)
                val rootDocId = runCatching { safHelper.getRootDocumentId(Uri.parse(uriStr)) }.getOrNull()
                if (!uuid.isNullOrBlank() && rootDocId != null) {
                    safByUuid.putIfAbsent(uuid.lowercase(), uriStr to rootDocId)
                }
            }
        }

        data class RawVolume(
            val uuid: String,
            val label: String,
            val dir: File?
        )

        val discovered = LinkedHashMap<String, RawVolume>()

        fun registerCandidate(uuidHint: String, labelHint: String, dir: File?) {
            val canonical = dir?.let { runCatching { it.canonicalPath }.getOrDefault(it.absolutePath) }
            if (canonical != null && (
                    canonical == primaryCanonical ||
                        canonical == primaryAppExtCanonical ||
                        canonical == appFilesCanonical
                    )
            ) {
                return
            }
            val cleanUuid = uuidHint.trim().ifBlank { dir?.name.orEmpty() }
            val key = cleanUuid.lowercase().ifBlank { canonical?.lowercase().orEmpty() }
            if (key.isBlank()) return
            val existing = discovered[key]
            val mergedDir = existing?.dir?.takeIf { it.exists() } ?: dir
            val mergedLabel = when {
                existing != null && existing.label.isNotBlank() && !existing.label.equals(existing.uuid, ignoreCase = true) -> existing.label
                labelHint.isNotBlank() -> labelHint
                cleanUuid.isNotBlank() -> "SD card ($cleanUuid)"
                else -> "SD card"
            }
            discovered[key] = RawVolume(
                uuid = existing?.uuid?.ifBlank { cleanUuid } ?: cleanUuid,
                label = mergedLabel,
                dir = mergedDir
            )
        }

        // 1. Android StorageManager (official removable volume API)
        runCatching {
            val sm = context.getSystemService(StorageManager::class.java)
            sm?.storageVolumes?.forEach { vol ->
                if (!vol.isPrimary && vol.isRemovable && vol.state == Environment.MEDIA_MOUNTED) {
                    val uuid = vol.uuid.orEmpty()
                    val desc = runCatching { vol.getDescription(context) }.getOrNull().orEmpty()
                        .ifBlank { if (uuid.isNotBlank()) "SD card ($uuid)" else "SD card" }
                    val volDir: File? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        runCatching { vol.directory }.getOrNull()
                    } else {
                        runCatching {
                            vol.javaClass.getMethod("getPathFile").invoke(vol) as? File
                        }.getOrNull() ?: uuid.takeIf { it.isNotBlank() }?.let { File("/storage/$it") }
                    }
                    registerCandidate(uuid, desc, volDir)
                }
            }
        }

        // 2. Context.getExternalFilesDirs(null) — index 1+ are mounted removable SD/USB volumes
        runCatching {
            val extDirs = context.getExternalFilesDirs(null)
            extDirs?.drop(1)?.filterNotNull()?.forEach { extAppDir ->
                val absPath = extAppDir.absolutePath
                val androidIdx = absPath.indexOf("/Android/data/")
                val volRoot = if (androidIdx > 0) File(absPath.substring(0, androidIdx)) else extAppDir
                val uuid = volRoot.name.takeIf { it.isNotBlank() && it != "files" }.orEmpty()
                val preferredDir = if (volRoot.exists() && volRoot.canRead()) volRoot else extAppDir
                val label = if (uuid.isNotBlank()) "SD card ($uuid)" else "SD card"
                registerCandidate(uuid, label, preferredDir)
            }
        }

        // 3. Direct /storage scan fallback for devices exposing mounted SD/USB roots
        runCatching {
            val ignoredNames = setOf("emulated", "self", "enc_emulated", "knox-emulated", "container")
            File("/storage").listFiles()?.forEach { vol ->
                val name = vol.name
                if (vol.isDirectory && !name.startsWith(".") && name.lowercase() !in ignoredNames) {
                    val mounted = runCatching {
                        Environment.getExternalStorageState(vol) == Environment.MEDIA_MOUNTED
                    }.getOrDefault(vol.canRead())
                    if (mounted || vol.canRead()) {
                        registerCandidate(name, "SD card ($name)", vol)
                    }
                }
            }
        }

        // 4. Optional injected test/custom removable roots
        extraRemovableRootsProvider().forEach { extraDir ->
            if (extraDir.exists() && extraDir.isDirectory) {
                registerCandidate(extraDir.name, "SD card (${extraDir.name})", extraDir)
            }
        }

        // 5. Persisted SAF removable volume roots that weren't detected via StorageManager
        safByUuid.forEach { (uuidLower, pair) ->
            if (uuidLower !in discovered) {
                val (uriStr, _) = pair
                if (safHelper.hasPersistedReadPermission(uriStr)) {
                    val label = safHelper.getTreeDisplayName(Uri.parse(uriStr))
                    val guessedDir = File("/storage/${safHelper.extractRemovableVolumeUuid(uriStr).orEmpty()}")
                        .takeIf { it.exists() && it.isDirectory }
                    registerCandidate(
                        uuidHint = safHelper.extractRemovableVolumeUuid(uriStr).orEmpty(),
                        labelHint = label,
                        dir = guessedDir
                    )
                }
            }
        }

        return discovered.values.map { raw ->
            val dir = raw.dir
            val locallyReadable = dir != null && dir.exists() && dir.isDirectory && dir.canRead() &&
                runCatching { dir.listFiles() != null }.getOrDefault(false)
            val locallyWritable = locallyReadable && dir.canWrite()
            val safMatch = safByUuid[raw.uuid.lowercase()]
            val (used, total) = if (dir != null && dir.exists()) computeStorageStats(dir) else (0L to 0L)
            val free = if (total > 0L) (total - used).coerceAtLeast(0L) else -1L
            RemovableStorageVolume(
                uuid = raw.uuid,
                label = raw.label,
                directoryPath = dir?.absolutePath,
                matchedSafTreeUri = safMatch?.first,
                matchedSafRootDocId = safMatch?.second,
                isLocallyReadable = locallyReadable,
                isLocallyWritable = locallyWritable,
                freeBytes = free,
                totalBytes = if (total > 0L) total else -1L
            )
        }
    }

    fun buildFlattenedTree(
        rootRef: NodeRef,
        expandedIds: Set<String>,
        selectedIds: Set<String>,
        prefs: AppPreferences,
        sortBy: SortBy,
        sortAscending: Boolean,
        filterQuery: String,
        paneSide: PaneSide = PaneSide.LEFT
    ): List<TreeNodeItem> {
        val out = mutableListOf<TreeNodeItem>()
        val children = listChildrenForRef(rootRef, prefs, sortBy, sortAscending, filterQuery, paneSide)
        children.forEachIndexed { idx, child ->
            val isLast = idx == children.lastIndex
            appendNodeRecursively(
                node = child.copy(
                    depth = 0,
                    hasVerticalGuides = emptyList(),
                    isLastChild = isLast,
                    isSelected = child.id in selectedIds,
                    isExpanded = child.id in expandedIds
                ),
                expandedIds = expandedIds,
                selectedIds = selectedIds,
                prefs = prefs,
                sortBy = sortBy,
                sortAscending = sortAscending,
                out = out,
                parentGuides = emptyList(),
                paneSide = paneSide
            )
        }
        return out
    }

    private fun appendNodeRecursively(
        node: TreeNodeItem,
        expandedIds: Set<String>,
        selectedIds: Set<String>,
        prefs: AppPreferences,
        sortBy: SortBy,
        sortAscending: Boolean,
        out: MutableList<TreeNodeItem>,
        parentGuides: List<Boolean>,
        paneSide: PaneSide
    ) {
        if (out.size >= MAX_FLATTENED_TREE_NODES) return
        out.add(node)
        if (node.isExpandable && node.isExpanded && node.depth < 10 && out.size < MAX_FLATTENED_TREE_NODES) {
            val targetRef = if (node.isArchive && node.nodeRef !is NodeRef.ZipArchive) {
                NodeRef.ZipArchive(node.nodeRef, "", true)
            } else {
                node.nodeRef
            }
            val subChildren = listChildrenForRef(targetRef, prefs, sortBy, sortAscending, "", paneSide)
            val nextGuides = parentGuides + !node.isLastChild
            subChildren.forEachIndexed { idx, child ->
                if (out.size >= MAX_FLATTENED_TREE_NODES) return
                val isLast = idx == subChildren.lastIndex
                appendNodeRecursively(
                    node = child.copy(
                        depth = node.depth + 1,
                        hasVerticalGuides = nextGuides,
                        isLastChild = isLast,
                        isSelected = child.id in selectedIds,
                        isExpanded = child.id in expandedIds
                    ),
                    expandedIds = expandedIds,
                    selectedIds = selectedIds,
                    prefs = prefs,
                    sortBy = sortBy,
                    sortAscending = sortAscending,
                    out = out,
                    parentGuides = nextGuides,
                    paneSide = paneSide
                )
            }
        }
    }

    fun listChildrenForRef(
        ref: NodeRef,
        prefs: AppPreferences,
        sortBy: SortBy,
        sortAscending: Boolean,
        filterQuery: String,
        paneSide: PaneSide = PaneSide.LEFT
    ): List<TreeNodeItem> {
        val raw = when (ref) {
            is NodeRef.VirtualRoot -> buildVirtualRootItems(prefs, paneSide)
            is NodeRef.NetworkSection -> buildNetworkSectionItems(ref.protocol)
            is NodeRef.WifiSharingSection -> buildWifiSharingItems()
            is NodeRef.RecentFiles -> buildRecentFiles(prefs)
            is NodeRef.ShowSection -> buildShowSectionItems(prefs)
            is NodeRef.BookmarksFolder -> buildBookmarkItems(prefs)
            is NodeRef.MediaHub -> buildMediaCategoryItems()
            is NodeRef.MediaCategory -> queryMediaCategory(ref.category)
            is NodeRef.LocalFile -> listLocalDir(File(ref.path), prefs)
            is NodeRef.SafDoc -> listSafDir(ref, prefs)
            is NodeRef.ZipArchive -> listZipDir(ref)
            is NodeRef.CloudAccountRoot -> listCloudDir(ref.accountId, "", prefs)
            is NodeRef.CloudItem -> if (ref.isDirectory) listCloudDir(ref.accountId, ref.remoteId.ifBlank { ref.remotePath }, prefs) else emptyList()
            is NodeRef.MediaItem,
            is NodeRef.VirtualTool,
            is NodeRef.RemovableStoragePending,
            is NodeRef.AddNetworkServerAction,
            is NodeRef.AddCloudStorageAction,
            is NodeRef.RemoteServerRef -> emptyList()
        }

        val filtered = if (filterQuery.isBlank()) raw else {
            val q = filterQuery.trim()
            raw.filter { it.name.contains(q, ignoreCase = true) }
        }

        if (ref is NodeRef.VirtualRoot ||
            ref is NodeRef.NetworkSection ||
            ref is NodeRef.WifiSharingSection ||
            ref is NodeRef.MediaHub ||
            ref is NodeRef.ShowSection ||
            ref is NodeRef.RecentFiles
        ) {
            return filtered
        }

        return sortNodes(filtered, sortBy, sortAscending, prefs)
    }

    private fun countDirectDirsAndFiles(dir: File, showHidden: Boolean): Pair<Int, Int> {
        val list = dir.listFiles() ?: return 0 to 0
        var dirs = 0
        var files = 0
        for (f in list) {
            if (f.name == ".xplorer_trash" || f.name == ".xplorer_vault") continue
            if (!showHidden && f.name.startsWith(".")) continue
            if (f.isDirectory) dirs++ else files++
        }
        return dirs to files
    }

    private fun buildVirtualRootItems(prefs: AppPreferences, paneSide: PaneSide): List<TreeNodeItem> {
        val items = mutableListOf<TreeNodeItem>()
        val vis = if (paneSide == PaneSide.LEFT) prefs.leftRootVisibility else prefs.rightRootVisibility
        val (used, total) = getPrimaryStorageStats()
        val freeBytes = (total - used).coerceAtLeast(0L)

        val publicExt = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        val hasAllFiles = com.example.util.PermissionHelper.hasAllFilesAccess(context)
        val hasPublicExt = publicExt != null && publicExt.exists() && publicExt.canRead() &&
            (hasAllFiles || !publicExt.listFiles().isNullOrEmpty())
        val primaryDir = if (hasPublicExt) publicExt!! else (appExternalDir ?: appFilesDir)
        val (primDirs, primFiles) = if (prefs.showFolderDetails) countDirectDirsAndFiles(primaryDir, prefs.showHiddenFiles) else (-1 to -1)

        // 1. Internal shared storage (matches screenshot top entry)
        items.add(
            TreeNodeItem(
                id = NodeRef.LocalFile(primaryDir.absolutePath).stableId,
                name = "Internal shared storage",
                subtitle = primaryDir.absolutePath,
                depth = 0,
                hasVerticalGuides = emptyList(),
                isLastChild = false,
                isDirectory = true,
                isArchive = false,
                isExpandable = true,
                isExpanded = false,
                isSelected = false,
                isHidden = false,
                sizeBytes = 0L,
                lastModified = primaryDir.lastModified(),
                mimeType = "",
                iconType = NodeIconType.ROOT_STORAGE,
                nodeRef = NodeRef.LocalFile(primaryDir.absolutePath),
                canDelete = false,
                canWriteInside = primaryDir.canWrite(),
                folderCount = primDirs,
                fileCount = primFiles,
                storageFreeBytes = freeBytes,
                storageTotalBytes = total
            )
        )

        // 1b. Auto-linked Removable SD Cards / USB OTG storage volumes
        val removableVolumes = discoverRemovableStorageVolumes(prefs)
        val consumedSafTreeUris = HashSet<String>()
        removableVolumes.forEach { vol ->
            val useDirectLocal = vol.isLocallyReadable && (vol.isLocallyWritable || vol.matchedSafTreeUri == null) && !vol.directoryPath.isNullOrBlank()
            val useMatchedSaf = !useDirectLocal && !vol.matchedSafTreeUri.isNullOrBlank() && !vol.matchedSafRootDocId.isNullOrBlank()
            val (sdDirs, sdFiles) = if (prefs.showFolderDetails && vol.isLocallyReadable && !vol.directoryPath.isNullOrBlank()) {
                countDirectDirsAndFiles(File(vol.directoryPath), prefs.showHiddenFiles)
            } else {
                -1 to -1
            }

            when {
                useDirectLocal -> {
                    val sdDir = File(vol.directoryPath!!)
                    val ref = NodeRef.LocalFile(sdDir.absolutePath)
                    vol.matchedSafTreeUri?.let { consumedSafTreeUris.add(it) }
                    items.add(
                        TreeNodeItem(
                            id = ref.stableId,
                            name = vol.label,
                            subtitle = sdDir.absolutePath,
                            depth = 0,
                            hasVerticalGuides = emptyList(),
                            isLastChild = false,
                            isDirectory = true,
                            isArchive = false,
                            isExpandable = true,
                            isExpanded = false,
                            isSelected = false,
                            isHidden = false,
                            sizeBytes = 0L,
                            lastModified = sdDir.lastModified(),
                            mimeType = "",
                            iconType = NodeIconType.ROOT_SD_CARD,
                            nodeRef = ref,
                            canDelete = false,
                            canWriteInside = vol.isLocallyWritable,
                            folderCount = sdDirs,
                            fileCount = sdFiles,
                            storageFreeBytes = vol.freeBytes,
                            storageTotalBytes = vol.totalBytes
                        )
                    )
                }
                useMatchedSaf -> {
                    val safUri = vol.matchedSafTreeUri!!
                    val rootDocId = vol.matchedSafRootDocId!!
                    consumedSafTreeUris.add(safUri)
                    val ref = NodeRef.SafDoc(safUri, rootDocId, vol.label, true)
                    items.add(
                        TreeNodeItem(
                            id = ref.stableId,
                            name = vol.label,
                            subtitle = vol.directoryPath ?: "SD card (Auto-linked)",
                            depth = 0,
                            hasVerticalGuides = emptyList(),
                            isLastChild = false,
                            isDirectory = true,
                            isArchive = false,
                            isExpandable = true,
                            isExpanded = false,
                            isSelected = false,
                            isHidden = false,
                            sizeBytes = 0L,
                            lastModified = 0L,
                            mimeType = "",
                            iconType = NodeIconType.ROOT_SD_CARD,
                            nodeRef = ref,
                            canDelete = false,
                            canWriteInside = true,
                            folderCount = sdDirs,
                            fileCount = sdFiles,
                            storageFreeBytes = vol.freeBytes,
                            storageTotalBytes = vol.totalBytes
                        )
                    )
                }
                else -> {
                    val pendingRef = NodeRef.RemovableStoragePending(
                        uuid = vol.uuid,
                        displayName = vol.label,
                        pathHint = vol.directoryPath.orEmpty()
                    )
                    items.add(
                        TreeNodeItem(
                            id = pendingRef.stableId,
                            name = vol.label,
                            subtitle = "SD card detected • Tap to grant access",
                            depth = 0,
                            hasVerticalGuides = emptyList(),
                            isLastChild = false,
                            isDirectory = true,
                            isArchive = false,
                            isExpandable = false,
                            isExpanded = false,
                            isSelected = false,
                            isHidden = false,
                            sizeBytes = 0L,
                            lastModified = 0L,
                            mimeType = "",
                            iconType = NodeIconType.ROOT_SD_CARD,
                            nodeRef = pendingRef,
                            canDelete = false,
                            canWriteInside = false,
                            storageFreeBytes = vol.freeBytes,
                            storageTotalBytes = vol.totalBytes
                        )
                    )
                }
            }
        }

        // 2. Root / App Storage
        val rootDir = if (primaryDir.absolutePath != appFilesDir.absolutePath) appFilesDir else File("/")
        val (rootDirs, rootFiles) = if (prefs.showFolderDetails) countDirectDirsAndFiles(rootDir, prefs.showHiddenFiles) else (-1 to -1)
        items.add(
            TreeNodeItem(
                id = NodeRef.LocalFile(rootDir.absolutePath).stableId,
                name = if (rootDir.absolutePath == "/") "Root" else "App storage",
                subtitle = rootDir.absolutePath,
                depth = 0,
                hasVerticalGuides = emptyList(),
                isLastChild = false,
                isDirectory = true,
                isArchive = false,
                isExpandable = true,
                isExpanded = false,
                isSelected = false,
                isHidden = false,
                sizeBytes = 0L,
                lastModified = rootDir.lastModified(),
                mimeType = "",
                iconType = NodeIconType.ROOT_INTERNAL_APP,
                nodeRef = NodeRef.LocalFile(rootDir.absolutePath),
                canDelete = false,
                canWriteInside = rootDir.canWrite(),
                folderCount = rootDirs,
                fileCount = rootFiles,
                storageFreeBytes = freeBytes,
                storageTotalBytes = total
            )
        )

        // Linked SAF Folders (skipping any SD card volume already shown above)
        prefs.linkedFolders.forEach { linked ->
            if (linked.treeUri in consumedSafTreeUris) return@forEach
            val rootDocId = runCatching { safHelper.getRootDocumentId(Uri.parse(linked.treeUri)) }.getOrNull()
            if (rootDocId != null) {
                val ref = NodeRef.SafDoc(linked.treeUri, rootDocId, linked.displayName, true)
                val isSdCard = safHelper.extractRemovableVolumeUuid(linked.treeUri) != null
                items.add(
                    TreeNodeItem(
                        id = ref.stableId,
                        name = linked.displayName,
                        subtitle = if (isSdCard) "Linked SD Card Folder" else "Linked Device Folder",
                        depth = 0,
                        hasVerticalGuides = emptyList(),
                        isLastChild = false,
                        isDirectory = true,
                        isArchive = false,
                        isExpandable = true,
                        isExpanded = false,
                        isSelected = false,
                        isHidden = false,
                        sizeBytes = 0L,
                        lastModified = 0L,
                        mimeType = "",
                        iconType = if (isSdCard) NodeIconType.ROOT_SD_CARD else NodeIconType.ROOT_LINKED,
                        nodeRef = ref,
                        canDelete = false,
                        canWriteInside = true
                    )
                )
            }
        }

        // Configurable root sections matching Screenshot 1 (Main / Left) & Screenshot 2 (Other / Right)
        if (vis.showRecentFiles) {
            items.add(
                TreeNodeItem(
                    id = NodeRef.RecentFiles.stableId,
                    name = "Recent files",
                    subtitle = "",
                    depth = 0,
                    hasVerticalGuides = emptyList(),
                    isLastChild = false,
                    isDirectory = true,
                    isArchive = false,
                    isExpandable = true,
                    isExpanded = false,
                    isSelected = false,
                    isHidden = false,
                    sizeBytes = 0L,
                    lastModified = 0L,
                    mimeType = "",
                    iconType = NodeIconType.ROOT_RECENT,
                    nodeRef = NodeRef.RecentFiles,
                    canDelete = false
                )
            )
        }

        if (vis.showLan) {
            items.add(networkSectionNode("LAN", NetworkProtocol.LAN_SMB, NodeIconType.ROOT_LAN))
        }

        if (vis.showFtp) {
            items.add(networkSectionNode("FTP", NetworkProtocol.FTP, NodeIconType.ROOT_FTP))
        }

        if (vis.showWebStorage) {
            items.add(networkSectionNode("Web storage", NetworkProtocol.WEBDAV, NodeIconType.ROOT_WEB_STORAGE))
        }

        if (vis.showAppManager) {
            items.add(
                virtualActionNode(
                    name = "App manager",
                    subtitle = "",
                    icon = NodeIconType.ROOT_APPS,
                    tool = VirtualToolType.APP_MANAGER
                ).copy(isExpandable = true)
            )
        }

        if (vis.showSsh) {
            items.add(networkSectionNode("SSH File Transfer", NetworkProtocol.SSH_SFTP, NodeIconType.ROOT_SSH))
        }

        if (vis.showWifiFileSharing) {
            items.add(
                TreeNodeItem(
                    id = NodeRef.WifiSharingSection.stableId,
                    name = "WiFi file sharing",
                    subtitle = "",
                    depth = 0,
                    hasVerticalGuides = emptyList(),
                    isLastChild = false,
                    isDirectory = true,
                    isArchive = false,
                    isExpandable = true,
                    isExpanded = false,
                    isSelected = false,
                    isHidden = false,
                    sizeBytes = 0L,
                    lastModified = 0L,
                    mimeType = "",
                    iconType = NodeIconType.ROOT_WIFI_SHARING,
                    nodeRef = NodeRef.WifiSharingSection,
                    canDelete = false
                )
            )
        }

        if (vis.showDlna) {
            items.add(networkSectionNode("DLNA", NetworkProtocol.DLNA, NodeIconType.ROOT_DLNA))
        }

        if (vis.showVault) {
            items.add(
                virtualActionNode(
                    name = "Vault",
                    subtitle = "",
                    icon = NodeIconType.ROOT_VAULT,
                    tool = VirtualToolType.VAULT
                ).copy(isExpandable = true)
            )
        }

        if (vis.showFavorites) {
            items.add(
                TreeNodeItem(
                    id = NodeRef.BookmarksFolder.stableId,
                    name = "Favorites",
                    subtitle = "${prefs.bookmarks.size} pinned",
                    depth = 0,
                    hasVerticalGuides = emptyList(),
                    isLastChild = false,
                    isDirectory = true,
                    isArchive = false,
                    isExpandable = true,
                    isExpanded = false,
                    isSelected = false,
                    isHidden = false,
                    sizeBytes = 0L,
                    lastModified = 0L,
                    mimeType = "",
                    iconType = NodeIconType.ROOT_BOOKMARKS,
                    nodeRef = NodeRef.BookmarksFolder,
                    canDelete = false
                )
            )
        }

        if (vis.showMedia) {
            items.add(
                TreeNodeItem(
                    id = NodeRef.MediaHub.stableId,
                    name = "Media library",
                    subtitle = "",
                    depth = 0,
                    hasVerticalGuides = emptyList(),
                    isLastChild = false,
                    isDirectory = true,
                    isArchive = false,
                    isExpandable = true,
                    isExpanded = false,
                    isSelected = false,
                    isHidden = false,
                    sizeBytes = 0L,
                    lastModified = 0L,
                    mimeType = "",
                    iconType = NodeIconType.ROOT_MEDIA,
                    nodeRef = NodeRef.MediaHub,
                    canDelete = false
                )
            )
        }

        if (vis.showLocalSend) {
            items.add(
                virtualActionNode(
                    name = "LocalSend",
                    subtitle = "",
                    icon = NodeIconType.ROOT_LOCALSEND,
                    tool = VirtualToolType.LOCALSEND
                )
            )
        }

        if (vis.showTrash) {
            items.add(
                virtualActionNode(
                    name = "Recycle bin",
                    subtitle = "",
                    icon = NodeIconType.ROOT_TRASH,
                    tool = VirtualToolType.TRASH
                )
            )
        }

        if (vis.showLinkFolder) {
            items.add(
                virtualActionNode(
                    name = "Link Device Folder",
                    subtitle = "",
                    icon = NodeIconType.ROOT_LINK_ACTION,
                    tool = VirtualToolType.LINK_DEVICE_FOLDER
                )
            )
        }

        // Show (tapping opens floating Show checkbox dialog matching Screenshot 2)
        items.add(
            TreeNodeItem(
                id = NodeRef.ShowSection.stableId,
                name = "Show",
                subtitle = "",
                depth = 0,
                hasVerticalGuides = emptyList(),
                isLastChild = true,
                isDirectory = false,
                isArchive = false,
                isExpandable = false,
                isExpanded = false,
                isSelected = false,
                isHidden = false,
                sizeBytes = 0L,
                lastModified = 0L,
                mimeType = "",
                iconType = NodeIconType.ROOT_SHOW,
                nodeRef = NodeRef.ShowSection,
                canDelete = false
            )
        )

        return items
    }

    private fun networkSectionNode(
        title: String,
        protocol: NetworkProtocol,
        icon: NodeIconType
    ): TreeNodeItem {
        val ref = NodeRef.NetworkSection(protocol)
        val serverCount = savedServersProvider().count { it.protocol == protocol }
        val cloudCount = if (protocol == NetworkProtocol.WEBDAV) cloudAccountsProvider().size else 0
        val totalCount = serverCount + cloudCount
        val subtitle = when {
            protocol == NetworkProtocol.WEBDAV && totalCount > 0 -> "$totalCount connected"
            totalCount > 0 -> "$totalCount saved"
            else -> ""
        }
        return TreeNodeItem(
            id = ref.stableId,
            name = title,
            subtitle = subtitle,
            depth = 0,
            hasVerticalGuides = emptyList(),
            isLastChild = false,
            isDirectory = true,
            isArchive = false,
            isExpandable = true,
            isExpanded = false,
            isSelected = false,
            isHidden = false,
            sizeBytes = 0L,
            lastModified = 0L,
            mimeType = "",
            iconType = icon,
            nodeRef = ref,
            canDelete = false
        )
    }

    private fun buildNetworkSectionItems(protocol: NetworkProtocol): List<TreeNodeItem> {
        val out = mutableListOf<TreeNodeItem>()
        if (protocol == NetworkProtocol.WEBDAV) {
            val cloudAccounts = cloudAccountsProvider()
            cloudAccounts.forEach { acc ->
                val ref = NodeRef.CloudAccountRoot(acc.id, acc.provider)
                val authLabel = when (acc.authType) {
                    CloudAuthType.OAUTH2 -> acc.accountEmail.ifBlank { acc.provider.displayName }
                    CloudAuthType.SAF_PROVIDER -> "Linked via ${acc.provider.displayName} app"
                    CloudAuthType.WEBDAV -> acc.endpointUrl.removePrefix("https://").removePrefix("http://")
                }
                val hasQuota = acc.quotaTotalBytes > 0L && acc.quotaUsedBytes >= 0L
                val freeBytes = if (hasQuota) (acc.quotaTotalBytes - acc.quotaUsedBytes).coerceAtLeast(0L) else -1L
                out.add(
                    TreeNodeItem(
                        id = ref.stableId,
                        name = acc.labelInTree,
                        subtitle = authLabel,
                        depth = 1,
                        hasVerticalGuides = emptyList(),
                        isLastChild = false,
                        isDirectory = true,
                        isArchive = false,
                        isExpandable = true,
                        isExpanded = false,
                        isSelected = false,
                        isHidden = false,
                        sizeBytes = 0L,
                        lastModified = acc.connectedAtMs,
                        mimeType = "",
                        iconType = acc.provider.iconType(),
                        nodeRef = ref,
                        canDelete = true,
                        canWriteInside = true,
                        storageFreeBytes = freeBytes,
                        storageTotalBytes = if (hasQuota) acc.quotaTotalBytes else -1L
                    )
                )
            }
            val addCloudRef = NodeRef.AddCloudStorageAction
            out.add(
                TreeNodeItem(
                    id = addCloudRef.stableId,
                    name = "Add server",
                    subtitle = "",
                    depth = 1,
                    hasVerticalGuides = emptyList(),
                    isLastChild = savedServersProvider().none { it.protocol == NetworkProtocol.WEBDAV },
                    isDirectory = false,
                    isArchive = false,
                    isExpandable = false,
                    isExpanded = false,
                    isSelected = false,
                    isHidden = false,
                    sizeBytes = 0L,
                    lastModified = 0L,
                    mimeType = "",
                    iconType = NodeIconType.ROOT_ADD_DEVICE,
                    nodeRef = addCloudRef,
                    canDelete = false
                )
            )
            val legacyWebDav = savedServersProvider().filter { it.protocol == NetworkProtocol.WEBDAV }
            legacyWebDav.forEachIndexed { idx, srv ->
                val ref = NodeRef.RemoteServerRef(srv.id, srv.protocol)
                out.add(
                    TreeNodeItem(
                        id = ref.stableId,
                        name = srv.label.ifBlank { srv.host },
                        subtitle = "${srv.host}:${srv.port}",
                        depth = 1,
                        hasVerticalGuides = emptyList(),
                        isLastChild = idx == legacyWebDav.lastIndex,
                        isDirectory = true,
                        isArchive = false,
                        isExpandable = false,
                        isExpanded = false,
                        isSelected = false,
                        isHidden = false,
                        sizeBytes = 0L,
                        lastModified = 0L,
                        mimeType = "",
                        iconType = NodeIconType.REMOTE_SERVER,
                        nodeRef = ref,
                        canDelete = true
                    )
                )
            }
            return out
        }
        if (protocol == NetworkProtocol.LAN_SMB) {
            out.add(
                virtualActionNode(
                    name = "Scan LAN",
                    subtitle = "Find shared PCs, NAS & servers",
                    icon = NodeIconType.ROOT_LAN,
                    tool = VirtualToolType.SCAN_LAN
                )
            )
        } else if (protocol == NetworkProtocol.DLNA) {
            out.add(
                virtualActionNode(
                    name = "Scan DLNA",
                    subtitle = "Discover UPnP / DLNA media servers",
                    icon = NodeIconType.ROOT_DLNA,
                    tool = VirtualToolType.SCAN_DLNA
                )
            )
        }
        val saved = savedServersProvider().filter { it.protocol == protocol }
        saved.forEach { srv ->
            val ref = NodeRef.RemoteServerRef(srv.id, srv.protocol)
            out.add(
                TreeNodeItem(
                    id = ref.stableId,
                    name = srv.label.ifBlank { srv.host },
                    subtitle = "${srv.host}:${srv.port}",
                    depth = 1,
                    hasVerticalGuides = emptyList(),
                    isLastChild = false,
                    isDirectory = true,
                    isArchive = false,
                    isExpandable = false,
                    isExpanded = false,
                    isSelected = false,
                    isHidden = false,
                    sizeBytes = 0L,
                    lastModified = 0L,
                    mimeType = "",
                    iconType = NodeIconType.REMOTE_SERVER,
                    nodeRef = ref,
                    canDelete = true
                )
            )
        }
        val addRef = NodeRef.AddNetworkServerAction(protocol)
        out.add(
            TreeNodeItem(
                id = addRef.stableId,
                name = "Add server",
                subtitle = "Configure ${protocol.shortLabel} connection",
                depth = 1,
                hasVerticalGuides = emptyList(),
                isLastChild = true,
                isDirectory = false,
                isArchive = false,
                isExpandable = false,
                isExpanded = false,
                isSelected = false,
                isHidden = false,
                sizeBytes = 0L,
                lastModified = 0L,
                mimeType = "",
                iconType = NodeIconType.ROOT_ADD_DEVICE,
                nodeRef = addRef,
                canDelete = false
            )
        )
        return out
    }

    private fun buildWifiSharingItems(): List<TreeNodeItem> {
        val wifi = wifiServerStateProvider()
        val out = mutableListOf<TreeNodeItem>()
        val serverRef = NodeRef.VirtualTool(VirtualToolType.WIFI_SERVER_ROW)
        val activePin = if (wifi.isRunning && wifi.security.requireAuth) {
            wifi.activePasscode.ifBlank { wifi.security.passcode }
        } else ""
        out.add(
            TreeNodeItem(
                id = serverRef.stableId,
                name = "Server",
                subtitle = if (wifi.isRunning && wifi.url.isNotEmpty()) wifi.url else "Disabled",
                depth = 1,
                hasVerticalGuides = emptyList(),
                isLastChild = false,
                isDirectory = false,
                isArchive = false,
                isExpandable = false,
                isExpanded = false,
                isSelected = false,
                isHidden = false,
                sizeBytes = 0L,
                lastModified = 0L,
                mimeType = "",
                iconType = NodeIconType.ROOT_WIFI_SERVER_ROW,
                nodeRef = serverRef,
                canDelete = false,
                toggleActive = wifi.isRunning,
                subtitleBadge = if (activePin.isNotEmpty()) "PIN: $activePin" else ""
            )
        )
        val savedPeers = savedServersProvider().filter { it.protocol == NetworkProtocol.WIFI_DEVICE }
        savedPeers.forEach { peer ->
            val ref = NodeRef.RemoteServerRef(peer.id, peer.protocol)
            out.add(
                TreeNodeItem(
                    id = ref.stableId,
                    name = peer.label.ifBlank { peer.host },
                    subtitle = "http://${peer.host}:${peer.port}",
                    depth = 1,
                    hasVerticalGuides = emptyList(),
                    isLastChild = false,
                    isDirectory = true,
                    isArchive = false,
                    isExpandable = false,
                    isExpanded = false,
                    isSelected = false,
                    isHidden = false,
                    sizeBytes = 0L,
                    lastModified = 0L,
                    mimeType = "",
                    iconType = NodeIconType.REMOTE_SERVER,
                    nodeRef = ref,
                    canDelete = true
                )
            )
        }
        val addDevRef = NodeRef.VirtualTool(VirtualToolType.ADD_WIFI_DEVICE)
        out.add(
            TreeNodeItem(
                id = addDevRef.stableId,
                name = "Add device",
                subtitle = "",
                depth = 1,
                hasVerticalGuides = emptyList(),
                isLastChild = true,
                isDirectory = false,
                isArchive = false,
                isExpandable = false,
                isExpanded = false,
                isSelected = false,
                isHidden = false,
                sizeBytes = 0L,
                lastModified = 0L,
                mimeType = "",
                iconType = NodeIconType.ROOT_ADD_DEVICE,
                nodeRef = addDevRef,
                canDelete = false
            )
        )
        return out
    }

    private fun buildShowSectionItems(prefs: AppPreferences): List<TreeNodeItem> {
        return listOf(
            virtualActionNode("Link Device Folder", "Grant access via folder picker", NodeIconType.ROOT_LINK_ACTION, VirtualToolType.LINK_DEVICE_FOLDER),
            TreeNodeItem(
                id = NodeRef.BookmarksFolder.stableId,
                name = "Favorites",
                subtitle = "${prefs.bookmarks.size} pinned",
                depth = 1,
                hasVerticalGuides = emptyList(),
                isLastChild = false,
                isDirectory = true,
                isArchive = false,
                isExpandable = true,
                isExpanded = false,
                isSelected = false,
                isHidden = false,
                sizeBytes = 0L,
                lastModified = 0L,
                mimeType = "",
                iconType = NodeIconType.ROOT_BOOKMARKS,
                nodeRef = NodeRef.BookmarksFolder,
                canDelete = false
            ),
            TreeNodeItem(
                id = NodeRef.RecentFiles.stableId,
                name = "Recent files",
                subtitle = "Recently modified local files",
                depth = 1,
                hasVerticalGuides = emptyList(),
                isLastChild = false,
                isDirectory = true,
                isArchive = false,
                isExpandable = true,
                isExpanded = false,
                isSelected = false,
                isHidden = false,
                sizeBytes = 0L,
                lastModified = 0L,
                mimeType = "",
                iconType = NodeIconType.ROOT_RECENT,
                nodeRef = NodeRef.RecentFiles,
                canDelete = false
            ),
            TreeNodeItem(
                id = NodeRef.MediaHub.stableId,
                name = "Media library",
                subtitle = "Images, Audio, Video, Docs",
                depth = 1,
                hasVerticalGuides = emptyList(),
                isLastChild = false,
                isDirectory = true,
                isArchive = false,
                isExpandable = true,
                isExpanded = false,
                isSelected = false,
                isHidden = false,
                sizeBytes = 0L,
                lastModified = 0L,
                mimeType = "",
                iconType = NodeIconType.ROOT_MEDIA,
                nodeRef = NodeRef.MediaHub,
                canDelete = false
            ),
            virtualActionNode("App manager", "Installed apps & APK export", NodeIconType.ROOT_APPS, VirtualToolType.APP_MANAGER),
            virtualActionNode("Instant search", "Wildcards, regex & content search", NodeIconType.ROOT_SEARCH, VirtualToolType.INSTANT_SEARCH),
            virtualActionNode("Disk map", "Visual storage analyzer", NodeIconType.ROOT_DISK_MAP, VirtualToolType.DISK_MAP),
            virtualActionNode("FTP server", "Built-in FTP server on LAN", NodeIconType.ROOT_FTP_SERVER, VirtualToolType.FTP_SERVER),
            virtualActionNode("LocalSend", "Nearby LAN share & receive", NodeIconType.ROOT_LOCALSEND, VirtualToolType.LOCALSEND),
            virtualActionNode("History", "Recently visited folders & files", NodeIconType.ROOT_HISTORY, VirtualToolType.HISTORY),
            virtualActionNode("Recycle bin", "Restore or purge deleted", NodeIconType.ROOT_TRASH, VirtualToolType.TRASH)
        )
    }

    private fun buildRecentFiles(prefs: AppPreferences): List<TreeNodeItem> {
        val candidates = mutableListOf<File>()
        val sdRoots = discoverRemovableStorageVolumes(prefs)
            .filter { it.isLocallyReadable && !it.directoryPath.isNullOrBlank() }
            .map { File(it.directoryPath!!) }
        val roots = (listOfNotNull(appFilesDir, appExternalDir) + sdRoots)
            .distinctBy { it.absolutePath }
        roots.forEach { root ->
            runCatching {
                root.walkTopDown()
                    .maxDepth(5)
                    .onEnter { it.name != ".xplorer_trash" && it.name != ".xplorer_vault" && (prefs.showHiddenFiles || !it.name.startsWith(".")) }
                    .filter { it.isFile }
                    .take(100)
                    .forEach { candidates.add(it) }
            }
        }
        return candidates
            .sortedByDescending { it.lastModified() }
            .take(50)
            .map { f ->
                val mime = Formatters.guessMimeType(f.name)
                val ref = NodeRef.LocalFile(f.absolutePath)
                TreeNodeItem(
                    id = "recent://${f.absolutePath}",
                    name = f.name,
                    subtitle = "${Formatters.formatBytes(f.length())} • ${Formatters.formatDate(f.lastModified())}",
                    depth = 0,
                    hasVerticalGuides = emptyList(),
                    isLastChild = false,
                    isDirectory = false,
                    isArchive = Formatters.isArchiveName(f.name),
                    isExpandable = Formatters.isArchiveName(f.name),
                    isExpanded = false,
                    isSelected = false,
                    isHidden = f.name.startsWith("."),
                    sizeBytes = f.length(),
                    lastModified = f.lastModified(),
                    mimeType = mime,
                    iconType = Formatters.classifyFileIcon(f.name, false, mime),
                    nodeRef = ref,
                    canDelete = f.parentFile?.canWrite() == true
                )
            }
    }

    private fun virtualActionNode(
        name: String,
        subtitle: String,
        icon: NodeIconType,
        tool: VirtualToolType
    ): TreeNodeItem {
        val ref = NodeRef.VirtualTool(tool)
        return TreeNodeItem(
            id = ref.stableId,
            name = name,
            subtitle = subtitle,
            depth = 0,
            hasVerticalGuides = emptyList(),
            isLastChild = false,
            isDirectory = false,
            isArchive = false,
            isExpandable = false,
            isExpanded = false,
            isSelected = false,
            isHidden = false,
            sizeBytes = 0L,
            lastModified = 0L,
            mimeType = "",
            iconType = icon,
            nodeRef = ref,
            canDelete = false
        )
    }

    private fun buildBookmarkItems(prefs: AppPreferences): List<TreeNodeItem> {
        return prefs.bookmarks.map { bm ->
            val targetRef: NodeRef = if (bm.isSaf) {
                NodeRef.SafDoc(bm.treeUri, bm.documentId, bm.name, true)
            } else {
                NodeRef.LocalFile(bm.pathOrUri)
            }
            TreeNodeItem(
                id = "bm://${bm.id}",
                name = bm.name,
                subtitle = if (bm.isSaf) "Linked Folder" else bm.pathOrUri,
                depth = 0,
                hasVerticalGuides = emptyList(),
                isLastChild = false,
                isDirectory = true,
                isArchive = false,
                isExpandable = false,
                isExpanded = false,
                isSelected = false,
                isHidden = false,
                sizeBytes = 0L,
                lastModified = 0L,
                mimeType = "",
                iconType = NodeIconType.BOOKMARK_ITEM,
                nodeRef = targetRef,
                canDelete = false
            )
        }
    }

    private fun buildMediaCategoryItems(): List<TreeNodeItem> {
        return MediaCategoryType.entries.map { cat ->
            val ref = NodeRef.MediaCategory(cat)
            TreeNodeItem(
                id = ref.stableId,
                name = cat.label,
                subtitle = "MediaStore",
                depth = 0,
                hasVerticalGuides = emptyList(),
                isLastChild = false,
                isDirectory = true,
                isArchive = false,
                isExpandable = true,
                isExpanded = false,
                isSelected = false,
                isHidden = false,
                sizeBytes = 0L,
                lastModified = 0L,
                mimeType = "",
                iconType = when (cat) {
                    MediaCategoryType.IMAGES -> NodeIconType.IMAGE
                    MediaCategoryType.VIDEOS -> NodeIconType.VIDEO
                    MediaCategoryType.AUDIO -> NodeIconType.AUDIO
                    MediaCategoryType.DOCUMENTS -> NodeIconType.PDF_DOC
                },
                nodeRef = ref,
                canDelete = false
            )
        }
    }

    private fun queryMediaCategory(category: MediaCategoryType): List<TreeNodeItem> {
        val collection = when (category) {
            MediaCategoryType.IMAGES -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            MediaCategoryType.VIDEOS -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            MediaCategoryType.AUDIO -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            MediaCategoryType.DOCUMENTS -> MediaStore.Files.getContentUri("external")
        }
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.MIME_TYPE
        )
        val selection = if (category == MediaCategoryType.DOCUMENTS) {
            "${MediaStore.MediaColumns.MIME_TYPE} LIKE 'text/%' OR " +
                "${MediaStore.MediaColumns.MIME_TYPE} = 'application/pdf' OR " +
                "${MediaStore.MediaColumns.MIME_TYPE} = 'application/msword' OR " +
                "${MediaStore.MediaColumns.MIME_TYPE} = 'application/rtf' OR " +
                "${MediaStore.MediaColumns.MIME_TYPE} = 'application/vnd.ms-excel' OR " +
                "${MediaStore.MediaColumns.MIME_TYPE} = 'application/vnd.ms-powerpoint' OR " +
                "${MediaStore.MediaColumns.MIME_TYPE} LIKE 'application/vnd.openxmlformats-officedocument.%'"
        } else null

        val list = mutableListOf<TreeNodeItem>()
        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                null,
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val modCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                var count = 0
                while (cursor.moveToNext() && count < 250) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: continue
                    val size = cursor.getLong(sizeCol)
                    val mod = cursor.getLong(modCol) * 1000L
                    val mime = cursor.getString(mimeCol) ?: Formatters.guessMimeType(name)
                    val contentUri = ContentUris.withAppendedId(collection, id).toString()
                    val ref = NodeRef.MediaItem(contentUri, name, size, mod, mime)
                    list.add(
                        TreeNodeItem(
                            id = ref.stableId,
                            name = name,
                            subtitle = "${Formatters.formatBytes(size)} • ${Formatters.formatDate(mod)}",
                            depth = 0,
                            hasVerticalGuides = emptyList(),
                            isLastChild = false,
                            isDirectory = false,
                            isArchive = false,
                            isExpandable = false,
                            isExpanded = false,
                            isSelected = false,
                            isHidden = false,
                            sizeBytes = size,
                            lastModified = mod,
                            mimeType = mime,
                            iconType = Formatters.classifyFileIcon(name, false, mime),
                            nodeRef = ref,
                            canDelete = false
                        )
                    )
                    count++
                }
            }
        }
        return list
    }

    private fun listLocalDir(dir: File, prefs: AppPreferences): List<TreeNodeItem> {
        return listLocalDirFast(dir = dir, prefs = prefs, useCache = true)
    }

    private fun listSafDir(dirRef: NodeRef.SafDoc, prefs: AppPreferences): List<TreeNodeItem> {
        val cacheKey = LargeStorageCache.safDirCacheKey(
            treeUri = dirRef.treeUri,
            documentId = dirRef.documentId,
            showHidden = prefs.showHiddenFiles,
            openApkAsZip = prefs.openApkAsZip,
            showFolderDetails = prefs.showFolderDetails
        )
        LargeStorageCache.getSafDirListing(cacheKey)?.let { return it }

        val entries = safHelper.listChildren(dirRef.treeUri, dirRef.documentId)
        val result = entries.mapNotNull { entry ->
            val hidden = entry.name.startsWith(".")
            if (!prefs.showHiddenFiles && hidden) return@mapNotNull null
            val isArchive = !entry.isDirectory && Formatters.isArchiveName(entry.name, openApkAsZip = prefs.openApkAsZip)
            val mime = if (entry.isDirectory) "" else entry.mimeType.ifBlank { Formatters.guessMimeType(entry.name) }
            val sizeLabel = if (entry.isDirectory) {
                if (prefs.showFolderDetails) "Folder" else ""
            } else {
                Formatters.formatBytes(entry.sizeBytes)
            }
            val dateStr = Formatters.formatDate(entry.lastModified)
            val subtitle = listOf(sizeLabel, dateStr).filter { it.isNotEmpty() }.joinToString(" • ")
            val ref = NodeRef.SafDoc(entry.treeUri, entry.documentId, entry.name, entry.isDirectory, mime)
            TreeNodeItem(
                id = ref.stableId,
                name = entry.name,
                subtitle = subtitle,
                depth = 0,
                hasVerticalGuides = emptyList(),
                isLastChild = false,
                isDirectory = entry.isDirectory,
                isArchive = isArchive,
                isExpandable = entry.isDirectory || isArchive,
                isExpanded = false,
                isSelected = false,
                isHidden = hidden,
                sizeBytes = entry.sizeBytes,
                lastModified = entry.lastModified,
                mimeType = mime,
                iconType = Formatters.classifyFileIcon(entry.name, entry.isDirectory, mime),
                nodeRef = ref,
                canDelete = true,
                canWriteInside = entry.isDirectory
            )
        }
        LargeStorageCache.putSafDirListing(cacheKey, "${dirRef.treeUri}:${dirRef.documentId}", result)
        return result
    }

    private fun listCloudDir(accountId: String, folderIdOrPath: String, prefs: AppPreferences): List<TreeNodeItem> {
        val client = cloudClient ?: return emptyList()
        val entries = client.listFolder(accountId, folderIdOrPath).getOrElse { return emptyList() }
        return entries.mapNotNull { entry ->
            val hidden = entry.name.startsWith(".")
            if (!prefs.showHiddenFiles && hidden) return@mapNotNull null
            val mime = if (entry.isDirectory) "" else entry.mimeType.ifBlank { Formatters.guessMimeType(entry.name) }
            val sizeLabel = if (entry.isDirectory) {
                if (prefs.showFolderDetails) "Cloud folder" else ""
            } else {
                Formatters.formatBytes(entry.sizeBytes)
            }
            val dateStr = if (entry.lastModified > 0L) Formatters.formatDate(entry.lastModified) else ""
            val subtitle = listOf(sizeLabel, dateStr).filter { it.isNotEmpty() }.joinToString(" • ")
            val ref = NodeRef.CloudItem(
                accountId = entry.accountId,
                provider = entry.provider,
                remoteId = entry.remoteId,
                remotePath = entry.remotePath,
                displayName = entry.name,
                isDirectory = entry.isDirectory,
                sizeBytes = entry.sizeBytes,
                lastModified = entry.lastModified,
                mimeType = mime,
                downloadUrl = entry.downloadUrl,
                safTreeUri = entry.safTreeUri,
                safDocId = entry.safDocId
            )
            TreeNodeItem(
                id = ref.stableId,
                name = entry.name,
                subtitle = subtitle,
                depth = 0,
                hasVerticalGuides = emptyList(),
                isLastChild = false,
                isDirectory = entry.isDirectory,
                isArchive = false,
                isExpandable = entry.isDirectory,
                isExpanded = false,
                isSelected = false,
                isHidden = hidden,
                sizeBytes = entry.sizeBytes,
                lastModified = entry.lastModified,
                mimeType = mime,
                iconType = Formatters.classifyFileIcon(entry.name, entry.isDirectory, mime),
                nodeRef = ref,
                canDelete = true,
                canWriteInside = entry.isDirectory
            )
        }
    }

    fun isRarArchiveRef(archiveRef: NodeRef): Boolean {
        val name = resolveDisplayName(archiveRef)
        if (Formatters.isRarName(name)) return true
        return RarTreeHelper.isRarStream { openInputStream(archiveRef) }
    }

    fun is7zArchiveRef(archiveRef: NodeRef): Boolean {
        val name = resolveDisplayName(archiveRef)
        if (Formatters.is7zName(name)) return true
        return SevenZipTreeHelper.is7zStream { openInputStream(archiveRef) }
    }

    fun localFileHint(ref: NodeRef): File? = (ref as? NodeRef.LocalFile)?.let { File(it.path) }

    private fun listZipDir(zipRef: NodeRef.ZipArchive): List<TreeNodeItem> {
        val isRar = isRarArchiveRef(zipRef.archiveRef)
        val is7z = !isRar && is7zArchiveRef(zipRef.archiveRef)
        val entries = when {
            isRar -> RarTreeHelper.listEntriesAt(
                openArchiveStream = { openInputStream(zipRef.archiveRef) },
                parentDirPath = zipRef.entryPath,
                localFileHint = localFileHint(zipRef.archiveRef)
            )
            is7z -> SevenZipTreeHelper.listEntriesAt(
                openArchiveStream = { openInputStream(zipRef.archiveRef) },
                parentDirPath = zipRef.entryPath,
                localFileHint = localFileHint(zipRef.archiveRef)
            )
            else -> ZipTreeHelper.listEntriesAt(
                openArchiveStream = { openInputStream(zipRef.archiveRef) },
                parentDirPath = zipRef.entryPath,
                localFileHint = localFileHint(zipRef.archiveRef)
            )
        }
        return entries.map { entry ->
            val isSubArchive = !entry.isDirectory && Formatters.isArchiveName(entry.name)
            val mime = if (entry.isDirectory) "" else Formatters.guessMimeType(entry.name)
            val sizeLabel = if (entry.isDirectory) {
                when {
                    isRar -> "RAR Folder"
                    is7z -> "7z Folder"
                    else -> "Archive Folder"
                }
            } else {
                Formatters.formatBytes(entry.sizeBytes)
            }
            val dateStr = Formatters.formatDate(entry.lastModified)
            val subtitle = if (dateStr.isNotEmpty()) "$sizeLabel • $dateStr" else sizeLabel
            val ref = NodeRef.ZipArchive(zipRef.archiveRef, entry.fullPath, entry.isDirectory)
            TreeNodeItem(
                id = ref.stableId,
                name = entry.name,
                subtitle = subtitle,
                depth = 0,
                hasVerticalGuides = emptyList(),
                isLastChild = false,
                isDirectory = entry.isDirectory,
                isArchive = isSubArchive,
                isExpandable = entry.isDirectory,
                isExpanded = false,
                isSelected = false,
                isHidden = false,
                sizeBytes = entry.sizeBytes,
                lastModified = entry.lastModified,
                mimeType = mime,
                iconType = Formatters.classifyFileIcon(entry.name, entry.isDirectory, mime),
                nodeRef = ref,
                canDelete = false,
                canWriteInside = false
            )
        }
    }

    private fun sortNodes(
        list: List<TreeNodeItem>,
        sortBy: SortBy,
        ascending: Boolean,
        prefs: AppPreferences = AppPreferences()
    ): List<TreeNodeItem> {
        if (list.size <= 1) return list
        val effectiveAsc = ascending xor prefs.sortReversed
        val dirs = ArrayList<TreeNodeItem>()
        val files = ArrayList<TreeNodeItem>()
        for (item in list) {
            if (item.isDirectory) dirs.add(item) else files.add(item)
        }

        // Precompute lowercase keys once in O(N) instead of O(N log N) string allocations during sort
        val lowerNames = HashMap<String, String>(list.size)
        for (item in list) {
            lowerNames[item.id] = item.name.lowercase()
        }
        fun lowerName(item: TreeNodeItem): String = lowerNames[item.id] ?: item.name.lowercase()

        val folderComp = when (prefs.sortFoldersBy) {
            com.example.model.SortFoldersBy.NAME -> compareBy<TreeNodeItem> { lowerName(it) }
            com.example.model.SortFoldersBy.SIZE -> compareBy<TreeNodeItem> { it.sizeBytes }.thenBy { lowerName(it) }
            com.example.model.SortFoldersBy.DATE -> compareBy<TreeNodeItem> { it.lastModified }.thenBy { lowerName(it) }
        }.let { if (effectiveAsc) it else it.reversed() }

        val fileComp = when (sortBy) {
            SortBy.NAME -> compareBy<TreeNodeItem> { lowerName(it) }
            SortBy.SIZE -> compareBy<TreeNodeItem> { it.sizeBytes }.thenBy { lowerName(it) }
            SortBy.DATE -> compareBy<TreeNodeItem> { it.lastModified }.thenBy { lowerName(it) }
            SortBy.TYPE -> compareBy<TreeNodeItem> { lowerName(it).substringAfterLast('.', "") }
                .thenBy { lowerName(it) }
        }.let { if (effectiveAsc) it else it.reversed() }

        val sortedFiles = if (prefs.sortMediaBy != com.example.model.SortMediaBy.DEFAULT) {
            val mediaItems = ArrayList<TreeNodeItem>()
            val otherFiles = ArrayList<TreeNodeItem>()
            for (item in files) {
                if (Formatters.isImageName(item.name, item.mimeType) ||
                    Formatters.isVideoName(item.name, item.mimeType)
                ) {
                    mediaItems.add(item)
                } else {
                    otherFiles.add(item)
                }
            }
            val mediaComp = when (prefs.sortMediaBy) {
                com.example.model.SortMediaBy.DEFAULT,
                com.example.model.SortMediaBy.NAME -> compareBy<TreeNodeItem> { lowerName(it) }
                com.example.model.SortMediaBy.DATE -> compareBy<TreeNodeItem> { it.lastModified }.thenBy { lowerName(it) }
                com.example.model.SortMediaBy.SIZE -> compareBy<TreeNodeItem> { it.sizeBytes }.thenBy { lowerName(it) }
            }.let { if (effectiveAsc) it else it.reversed() }
            mediaItems.sortWith(mediaComp)
            val sortedOthers = applyAudioMetadataSort(otherFiles, fileComp, prefs.sortAudioByMetadata, effectiveAsc)
            ArrayList<TreeNodeItem>(mediaItems.size + sortedOthers.size).apply {
                addAll(mediaItems)
                addAll(sortedOthers)
            }
        } else {
            applyAudioMetadataSort(files, fileComp, prefs.sortAudioByMetadata, effectiveAsc)
        }

        dirs.sortWith(folderComp)
        return ArrayList<TreeNodeItem>(dirs.size + sortedFiles.size).apply {
            addAll(dirs)
            addAll(sortedFiles)
        }
    }

    private fun applyAudioMetadataSort(
        files: List<TreeNodeItem>,
        defaultComp: Comparator<TreeNodeItem>,
        sortAudioByMeta: Boolean,
        ascending: Boolean
    ): List<TreeNodeItem> {
        if (!sortAudioByMeta) return files.sortedWith(defaultComp)
        val audioFiles = ArrayList<TreeNodeItem>()
        val nonAudio = ArrayList<TreeNodeItem>()
        for (item in files) {
            if (Formatters.isAudioName(item.name, item.mimeType)) audioFiles.add(item) else nonAudio.add(item)
        }
        if (audioFiles.isEmpty()) return files.sortedWith(defaultComp)
        var uncachedExtractions = 0
        val metaCache = HashMap<String, String>(audioFiles.size)
        for (item in audioFiles) {
            val localPath = (item.nodeRef as? NodeRef.LocalFile)?.path
            val cached = if (localPath != null) {
                LargeStorageCache.getAudioSortKey(localPath, item.lastModified, item.sizeBytes)
            } else null
            if (cached != null) {
                metaCache[item.id] = cached
            } else if (uncachedExtractions < MAX_UNCACHED_AUDIO_META_PER_SORT) {
                uncachedExtractions++
                metaCache[item.id] = readAudioSortKey(item)
            } else {
                metaCache[item.id] = item.name.lowercase()
            }
        }
        val audioComp = compareBy<TreeNodeItem> { metaCache[it.id] ?: it.name.lowercase() }
            .let { if (ascending) it else it.reversed() }
        return nonAudio.sortedWith(defaultComp) + audioFiles.sortedWith(audioComp)
    }

    private fun readAudioSortKey(item: TreeNodeItem): String {
        val localPath = (item.nodeRef as? NodeRef.LocalFile)?.path ?: return item.name.lowercase()
        LargeStorageCache.getAudioSortKey(localPath, item.lastModified, item.sizeBytes)?.let { return it }
        val meta = runCatching {
            val retriever = android.media.MediaMetadataRetriever()
            try {
                retriever.setDataSource(localPath)
                val artist = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty()
                val album = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty()
                val trackRaw = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER).orEmpty()
                val trackNum = trackRaw.substringBefore('/').toIntOrNull() ?: 9999
                val title = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty()
                if (artist.isBlank() && album.isBlank() && title.isBlank()) {
                    null
                } else {
                    String.format(
                        java.util.Locale.US,
                        "%s|%s|%04d|%s",
                        artist.lowercase(),
                        album.lowercase(),
                        trackNum,
                        title.ifBlank { item.name }.lowercase()
                    )
                }
            } finally {
                runCatching { retriever.release() }
            }
        }.getOrNull() ?: item.name.lowercase()
        LargeStorageCache.putAudioSortKey(localPath, item.lastModified, item.sizeBytes, meta)
        return meta
    }

    fun openInputStream(ref: NodeRef): InputStream? {
        return when (ref) {
            is NodeRef.LocalFile -> runCatching { FileInputStream(File(ref.path)) }.getOrNull()
            is NodeRef.SafDoc -> safHelper.openInputStream(ref.treeUri, ref.documentId)
            is NodeRef.MediaItem -> runCatching { context.contentResolver.openInputStream(Uri.parse(ref.contentUri)) }.getOrNull()
            is NodeRef.ZipArchive -> {
                if (ref.isDirectory) null
                else if (isRarArchiveRef(ref.archiveRef)) {
                    RarTreeHelper.readEntryBytes(
                        openArchiveStream = { openInputStream(ref.archiveRef) },
                        targetEntryPath = ref.entryPath,
                        localFileHint = localFileHint(ref.archiveRef)
                    )?.inputStream()
                } else if (is7zArchiveRef(ref.archiveRef)) {
                    SevenZipTreeHelper.readEntryBytes(
                        openArchiveStream = { openInputStream(ref.archiveRef) },
                        targetEntryPath = ref.entryPath,
                        localFileHint = localFileHint(ref.archiveRef)
                    )?.inputStream()
                } else {
                    ZipTreeHelper.readEntryBytes(
                        openArchiveStream = { openInputStream(ref.archiveRef) },
                        targetEntryPath = ref.entryPath
                    )?.inputStream()
                }
            }
            is NodeRef.CloudItem -> cloudClient?.openDownloadStream(ref)
            else -> null
        }
    }

    fun openOutputStream(ref: NodeRef): OutputStream? {
        return when (ref) {
            is NodeRef.LocalFile -> runCatching { File(ref.path).outputStream() }.getOrNull()
            is NodeRef.SafDoc -> safHelper.openOutputStream(ref.treeUri, ref.documentId)
            else -> null
        }
    }

    fun getShareableUri(ref: NodeRef): Uri? {
        return when (ref) {
            is NodeRef.LocalFile -> runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(ref.path))
            }.getOrNull()
            is NodeRef.SafDoc -> safHelper.buildDocumentUri(ref.treeUri, ref.documentId)
            is NodeRef.MediaItem -> Uri.parse(ref.contentUri)
            else -> null
        }
    }

    fun resolveDisplayName(ref: NodeRef): String {
        return when (ref) {
            is NodeRef.VirtualRoot -> "Root"
            is NodeRef.NetworkSection -> ref.protocol.displayName
            is NodeRef.WifiSharingSection -> "WiFi file sharing"
            is NodeRef.AddNetworkServerAction -> "Add ${ref.protocol.shortLabel}"
            is NodeRef.AddCloudStorageAction -> "Add server"
            is NodeRef.RemoteServerRef -> savedServersProvider().firstOrNull { it.id == ref.serverId }?.label ?: ref.protocol.displayName
            is NodeRef.CloudAccountRoot -> cloudAccountsProvider().firstOrNull { it.id == ref.accountId }?.labelInTree ?: ref.provider.displayName
            is NodeRef.CloudItem -> ref.displayName
            is NodeRef.RecentFiles -> "Recent files"
            is NodeRef.ShowSection -> "Show"
            is NodeRef.BookmarksFolder -> "Favorites"
            is NodeRef.MediaHub -> "Media Library"
            is NodeRef.MediaCategory -> ref.category.label
            is NodeRef.MediaItem -> ref.displayName
            is NodeRef.VirtualTool -> ref.tool.name
            is NodeRef.LocalFile -> File(ref.path).name.ifBlank { ref.path }
            is NodeRef.SafDoc -> ref.displayName
            is NodeRef.RemovableStoragePending -> ref.displayName
            is NodeRef.ZipArchive -> {
                if (ref.entryPath.isEmpty()) resolveDisplayName(ref.archiveRef)
                else ref.entryPath.trimEnd('/').substringAfterLast('/')
            }
        }
    }
}
