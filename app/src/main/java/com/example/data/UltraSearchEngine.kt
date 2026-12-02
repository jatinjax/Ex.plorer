package com.example.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.data.index.IndexSyncStateEntity
import com.example.data.index.IndexedFolderEntity
import com.example.data.index.StorageIndexDatabase
import com.example.data.index.StorageIndexRepository
import com.example.model.AppPreferences
import com.example.model.IndexedFileEntry
import com.example.model.NodeRef
import com.example.model.SearchHit
import com.example.model.UltraIndexStats
import com.example.model.UltraQuickPreview
import com.example.model.UltraSearchQuery
import com.example.model.UltraSearchResult
import com.example.model.UltraSearchScope
import com.example.util.Formatters
import com.example.util.PermissionHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * High-speed UltraSearch-inspired incremental folder-cached file indexing & query engine.
 *
 * Key architecture:
 * - **Per-folder persistent Room cache** ([IndexedFolderEntity]): Every folder and subfolder is cached
 *   individually with its directory `lastModified` timestamp, `indexedWithAllFiles` permission state,
 *   and flushed incrementally in atomic batches (100% resumable across app restarts).
 * - **Scan completion state** ([IndexSyncStateEntity]): Interrupted initial scans always resume seamlessly,
 *   skipping already-cached folders in O(1) while scanning all remaining folders and automatically
 *   upgrading Scoped Storage folders once All Files Access is granted.
 * - **Exhaustive post-install crawl**: Indexes every accessible folder, nested subfolder (up to depth 128
 *   with symlink cycle protection), and the very last file across internal storage, auto-linked SD cards,
 *   SAF linked folders, and MediaStore.
 * - **Zero-wait Quick Search + Live Fallback**: Exposes live streaming [liveEntries] without blocking UI,
 *   slices [UltraSearchScope.CURRENT_FOLDER] instantaneously from the shared folder cache, and merges
 *   fast MediaStore + local live fallback hits if a user searches before initial indexing finishes.
 */
class UltraSearchEngine(
    private val context: Context,
    private val engine: FileSystemEngine,
    private val storageIndexRepo: StorageIndexRepository = StorageIndexRepository(
        StorageIndexDatabase.getInstance(context).storageIndexDao()
    )
) {
    companion object {
        private const val MEDIASTORE_FOLDER_KEY = "MediaStore"
        private const val MAX_RECURSION_DEPTH = 128
        private const val DB_BATCH_FOLDER_THRESHOLD = 120
        private const val DB_BATCH_ENTRY_THRESHOLD = 2_000
        private const val PARALLEL_TOP_LEVEL_WORKERS = 4
        private const val SAF_CACHE_TTL_MS = 10L * 60L * 1000L
        private const val DELTA_SYNC_COOLDOWN_MS = 15L * 1000L
        private const val DELTA_WATERMARK_OVERLAP_MS = 5L * 1000L
        private const val MAX_MEDIASTORE_DELTA_ROWS = 5_000
        private const val HOT_DIR_REVERIFY_WINDOW_MS = 2_000L
        private const val LIVE_SNAPSHOT_REFRESH_INTERVAL_MS = 1_800L

        private val PRIORITY_USER_FOLDERS = setOf(
            "download", "downloads", "documents", "document", "dcim",
            "pictures", "music", "movies", "desktop", "whatsapp", "telegram"
        )

        private val COMMON_HOT_RELATIVE_DIRS = listOf(
            "Download",
            "Downloads",
            "Documents",
            "DCIM",
            "DCIM/Camera",
            "DCIM/Screenshots",
            "Pictures",
            "Pictures/Screenshots",
            "Movies",
            "Music",
            "Recordings",
            "WhatsApp",
            "WhatsApp/Media",
            "Android/media/com.whatsapp/WhatsApp/Media",
            "Telegram",
            "Bluetooth"
        )
    }

    private val queryMatcher = UltraSearchQueryMatcher(context, engine)

    /**
     * Per-folder direct children map.
     * Key = normalized local folder absolutePath, "saf:<treeUri>:<docId>", or "MediaStore".
     */
    private val folderEntriesMap = ConcurrentHashMap<String, List<IndexedFileEntry>>()

    /**
     * Per-folder cache metadata (directory mtime, child count, indexed timestamp, permission state).
     */
    private val folderMetaMap = ConcurrentHashMap<String, IndexedFolderEntity>()

    private val allStorageIndexMutex = Mutex()
    private val warmLoadMutex = Mutex()
    private val surgicalMutationMutex = Mutex()

    @Volatile
    private var hasWarmLoadedFromRoom = false

    @Volatile
    private var isRamSnapshotCapped = false

    @Volatile
    private var totalPersistedEntriesCount = 0

    private val inMemoryEntryCount = AtomicInteger(0)

    private val _liveEntries = MutableStateFlow<List<IndexedFileEntry>>(emptyList())
    val liveEntries: StateFlow<List<IndexedFileEntry>> = _liveEntries.asStateFlow()

    private val _indexStats = MutableStateFlow(UltraIndexStats())
    val indexStats: StateFlow<UltraIndexStats> = _indexStats.asStateFlow()

    /**
     * Clears only in-memory maps (persisted Room folder cache remains intact for instant warm-reload).
     * Prefer [refreshFolderIncremental] or [removeSubtreeEverywhere] for routine file operations.
     */
    fun invalidateCache() {
        folderEntriesMap.clear()
        folderMetaMap.clear()
        inMemoryEntryCount.set(0)
        isRamSnapshotCapped = false
        hasWarmLoadedFromRoom = false
        _liveEntries.value = emptyList()
    }

    suspend fun clearPersistedIndex() {
        allStorageIndexMutex.withLock {
            surgicalMutationMutex.withLock {
                folderEntriesMap.clear()
                folderMetaMap.clear()
                inMemoryEntryCount.set(0)
                totalPersistedEntriesCount = 0
                isRamSnapshotCapped = false
                hasWarmLoadedFromRoom = false
                _liveEntries.value = emptyList()
                storageIndexRepo.clearAll()
                _indexStats.value = UltraIndexStats()
            }
        }
    }

    /**
     * Instantly hydrates the in-memory per-folder cache & live entries from the persisted Room database
     * using keyset-paginated chunked streaming so 100,000+ file storages never trigger CursorWindow or OOM crashes.
     */
    suspend fun warmLoadPersistedIndex(): List<IndexedFileEntry> {
        if (hasWarmLoadedFromRoom && (folderEntriesMap.isNotEmpty() || folderMetaMap.isNotEmpty())) {
            return _liveEntries.value
        }
        return warmLoadMutex.withLock {
            if (hasWarmLoadedFromRoom && (folderEntriesMap.isNotEmpty() || folderMetaMap.isNotEmpty())) {
                return@withLock _liveEntries.value
            }
            val maxRamEntries = LargeStorageCache.maxSearchSnapshotEntries
            val totalInDb = storageIndexRepo.getCount()
            totalPersistedEntriesCount = totalInDb
            val persistedFolders = storageIndexRepo.loadAllFolderCache()
            val syncState = storageIndexRepo.getSyncState()

            val groupedTemp = HashMap<String, MutableList<IndexedFileEntry>>()
            val loadedCount = storageIndexRepo.streamEntriesChunked(
                maxEntries = maxRamEntries,
                pageSize = 4_000
            ) { chunk ->
                for (entry in chunk) {
                    val key = normalizeFolderKeyForEntry(entry)
                    groupedTemp.getOrPut(key) { ArrayList() }.add(entry)
                }
            }
            isRamSnapshotCapped = totalInDb > maxRamEntries

            groupedTemp.forEach { (key, list) ->
                if (folderEntriesMap.putIfAbsent(key, list) == null) {
                    inMemoryEntryCount.addAndGet(list.size)
                }
            }
            groupedTemp.clear()

            persistedFolders.forEach { (key, meta) ->
                folderMetaMap.putIfAbsent(key, meta)
                if (!isRamSnapshotCapped) {
                    folderEntriesMap.putIfAbsent(key, emptyList())
                }
            }
            hasWarmLoadedFromRoom = true

            val snapshot = buildFlatSnapshot()
            _liveEntries.value = snapshot
            val reportedTotal = maxOf(snapshot.size, totalInDb, loadedCount)
            if (reportedTotal > 0 || persistedFolders.isNotEmpty()) {
                val folders = maxOf(snapshot.count { it.isDirectory }, persistedFolders.size)
                val lastTs = (syncState?.lastCompletedAt ?: 0L)
                    .coerceAtLeast(storageIndexRepo.getLastIndexedAt())
                    .coerceAtLeast(persistedFolders.values.maxOfOrNull { it.indexedAt } ?: 0L)
                _indexStats.value = _indexStats.value.copy(
                    totalIndexed = reportedTotal,
                    folderCount = folders,
                    fileCount = (reportedTotal - folders).coerceAtLeast(0),
                    elapsedMs = 0L,
                    scopeLabel = _indexStats.value.scopeLabel.ifBlank { "All Storage" },
                    lastIndexedAtMs = lastTs,
                    isPersistedCache = true,
                    cachedFolderCount = folderMetaMap.size,
                    skippedCachedFolders = folderMetaMap.size
                )
            }
            snapshot
        }
    }

    /**
     * Returns an instant in-memory slice of cached entries for the requested [scope] & [root]
     * without touching the filesystem or blocking on any ongoing background indexing job.
     */
    fun getCachedSnapshotForScope(root: NodeRef, scope: UltraSearchScope): List<IndexedFileEntry> {
        if (scope == UltraSearchScope.ALL_STORAGE) {
            return _liveEntries.value
        }
        return sliceEntriesForScope(root)
    }

    /**
     * Checks whether the requested folder already has a completed cache record in memory
     * compatible with the current All Files Access permission state.
     */
    fun isFolderCached(root: NodeRef): Boolean {
        val key = folderKeyForNodeRef(root) ?: return false
        val meta = folderMetaMap[key] ?: return false
        if (!meta.complete) return false
        val hasAllFiles = PermissionHelper.hasAllFilesAccess(context)
        return !hasAllFiles || meta.indexedWithAllFiles
    }

    /**
     * Automatically ensures the persistent storage index is ready and up to date:
     *
     * - **Already cached on disk**: Loads the saved Room database instantaneously and runs ONLY a
     *   lightweight delta sync ([syncNewlyAddedAndModifiedInternal]) to pick up newly added,
     *   modified, or deleted files — never re-scanning the entire device on app reopen!
     * - **First launch / interrupted initial scan / permission upgrade / new SAF folder**: Runs
     *   incremental [indexAllStorageInternal] (resuming cleanly from any already-saved folders).
     */
    suspend fun autoIndexAllStorage(
        prefs: AppPreferences,
        forceRefresh: Boolean = false
    ): List<IndexedFileEntry> {
        return allStorageIndexMutex.withLock {
            val hydrated = warmLoadPersistedIndex()
            val syncState = storageIndexRepo.getSyncState()
            val hasAllFiles = PermissionHelper.hasAllFilesAccess(context)

            if (hasValidPersistedFullCache(prefs, syncState, hasAllFiles)) {
                val validState = syncState!!
                val ageMs = System.currentTimeMillis() - validState.lastCompletedAt
                if (!forceRefresh && ageMs in 0L until DELTA_SYNC_COOLDOWN_MS) {
                    return@withLock hydrated
                }
                syncNewlyAddedAndModifiedInternal(prefs = prefs, syncState = validState)
                return@withLock _liveEntries.value
            }

            indexAllStorageInternal(
                prefs = prefs,
                hardRebuild = false,
                onPartialUpdate = null
            )
        }
    }

    /**
     * Lightweight "Sync newly added" delta pass that checks ONLY newly added/modified files
     * via MediaStore (`DATE_ADDED` / `DATE_MODIFIED` since last sync watermark) plus O(1)
     * `lastModified` checks on storage roots and common user folders (Downloads, DCIM, Documents, etc.).
     *
     * Returns:
     * - `>= 0`: number of changed/new folders synced in delta mode
     * - `-1`: no completed persisted cache existed yet, so an initial full scan was performed
     */
    suspend fun syncNewlyAddedFiles(
        prefs: AppPreferences,
        forceCheck: Boolean = false
    ): Int {
        return allStorageIndexMutex.withLock {
            warmLoadPersistedIndex()
            val syncState = storageIndexRepo.getSyncState()
            val hasAllFiles = PermissionHelper.hasAllFilesAccess(context)

            if (hasValidPersistedFullCache(prefs, syncState, hasAllFiles)) {
                val validState = syncState!!
                val ageMs = System.currentTimeMillis() - validState.lastCompletedAt
                if (!forceCheck && ageMs in 0L until DELTA_SYNC_COOLDOWN_MS) {
                    return@withLock 0
                }
                return@withLock syncNewlyAddedAndModifiedInternal(prefs = prefs, syncState = validState)
            }

            indexAllStorageInternal(
                prefs = prefs,
                hardRebuild = false,
                onPartialUpdate = null
            )
            -1
        }
    }

    /**
     * Forces a full ground-up re-scan of every folder & subfolder (ignoring cached mtime skips).
     */
    suspend fun rebuildFullIndex(
        prefs: AppPreferences,
        onPartialUpdate: (suspend (List<IndexedFileEntry>) -> Unit)? = null
    ): List<IndexedFileEntry> {
        return allStorageIndexMutex.withLock {
            warmLoadPersistedIndex()
            indexAllStorageInternal(
                prefs = prefs,
                hardRebuild = true,
                onPartialUpdate = onPartialUpdate
            )
        }
    }

    private fun hasValidPersistedFullCache(
        prefs: AppPreferences,
        syncState: IndexSyncStateEntity?,
        hasAllFiles: Boolean
    ): Boolean {
        if (syncState == null || !syncState.fullScanCompleted || syncState.lastCompletedAt <= 0L) {
            return false
        }
        if (hasAllFiles && !syncState.indexedWithAllFiles) {
            return false
        }
        if (syncState.linkedSafSignature != buildSafSignature(prefs)) {
            return false
        }
        if (folderMetaMap.isEmpty()) {
            return false
        }
        val extDir = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        val extKey = extDir?.takeIf { it.exists() && it.canRead() }?.let { normalizeLocalPath(it.absolutePath) }
        val extMeta = extKey?.let { folderMetaMap[it] }
        val externalRootValid = extKey == null ||
            (extMeta != null && extMeta.complete && (!hasAllFiles || extMeta.indexedWithAllFiles))
        if (!externalRootValid) return false

        val allLinkedSafCached = prefs.linkedFolders.all { linked ->
            val prefix = "saf:${linked.treeUri}:"
            folderMetaMap.keys.any { it.startsWith(prefix) }
        }
        return allLinkedSafCached
    }

    /**
     * Ultra-fast delta sync that discovers ONLY newly added, modified, or deleted files since
     * [syncState.lastCompletedAt] without walking unchanged directories across the device.
     */
    private suspend fun syncNewlyAddedAndModifiedInternal(
        prefs: AppPreferences,
        syncState: IndexSyncStateEntity
    ): Int {
        val startMs = System.currentTimeMillis()
        val hasAllFiles = PermissionHelper.hasAllFilesAccess(context)
        val sinceMs = (syncState.lastCompletedAt - DELTA_WATERMARK_OVERLAP_MS).coerceAtLeast(0L)
        val sinceSec = sinceMs / 1000L

        _indexStats.value = _indexStats.value.copy(
            isIndexing = true,
            isIncrementalSync = true,
            scopeLabel = "All Storage"
        )

        val pendingBatches = ArrayList<Pair<IndexedFolderEntity, List<IndexedFileEntry>>>()
        val deletedKeys = LinkedHashSet<String>()
        val visitedDirtyKeys = HashSet<String>()
        val visitedCanonicals = HashSet<String>()
        val maxRamBudget = LargeStorageCache.maxSearchSnapshotEntries
        var updatedFolderCount = 0

        try {
            // 1. Collect local storage roots & common hot user folders (O(1) stat checks)
            val localRoots = collectReadableLocalRoots(prefs)
            val rootKeys = localRoots.mapTo(HashSet()) { normalizeLocalPath(it.absolutePath) }
            val candidateDirs = LinkedHashSet<File>()
            for (root in localRoots) {
                candidateDirs.add(root)
                for (rel in COMMON_HOT_RELATIVE_DIRS) {
                    val hot = File(root, rel)
                    if (hot.exists() && hot.isDirectory && hot.canRead()) {
                        candidateDirs.add(hot)
                    }
                }
            }

            // 2. Single fast MediaStore delta query for files added/modified since lastCompletedAt
            val newMediaStoreEntries = ArrayList<IndexedFileEntry>()
            val extStorageRoot = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
            discoverMediaStoreDeltaFolders(
                sinceSec = sinceSec,
                extStorageRoot = extStorageRoot,
                hasAllFiles = hasAllFiles,
                rootKeys = rootKeys,
                outCandidateDirs = candidateDirs,
                outNewMediaEntries = newMediaStoreEntries
            )

            // 3. Filter candidates to ONLY folders whose mtime changed or that are brand new
            val dirtyDirs = ArrayList<File>()
            for (dir in candidateDirs) {
                currentCoroutineContext().ensureActive()
                val key = normalizeLocalPath(dir.absolutePath)
                if (!dir.exists() || !dir.isDirectory || !dir.canRead()) {
                    if (!dir.exists() && folderMetaMap.containsKey(key)) {
                        deletedKeys.add(key)
                    }
                    continue
                }
                val dirMod = dir.lastModified()
                val cachedMeta = folderMetaMap[key]
                val isDirty = cachedMeta == null ||
                    !cachedMeta.complete ||
                    (hasAllFiles && !cachedMeta.indexedWithAllFiles) ||
                    dirMod <= 0L ||
                    cachedMeta.lastModified != dirMod ||
                    (startMs - dirMod) < HOT_DIR_REVERIFY_WINDOW_MS
                if (isDirty) {
                    dirtyDirs.add(dir)
                }
            }

            // 4. Surgically scan ONLY dirty folders and any brand-new / modified child subfolders
            fun scanDirtyDirRecursive(dir: File, depth: Int) {
                if (depth > MAX_RECURSION_DEPTH) return
                val dirKey = normalizeLocalPath(dir.absolutePath)
                if (!visitedDirtyKeys.add(dirKey)) return
                if (shouldCheckCanonicalPath(dir, depth)) {
                    val canonical = runCatching { dir.canonicalPath }.getOrDefault(dirKey)
                    if (!visitedCanonicals.add(canonical)) return
                }
                if (!dir.exists() || !dir.isDirectory || !dir.canRead()) {
                    if (!dir.exists() && folderMetaMap.containsKey(dirKey)) {
                        deletedKeys.add(dirKey)
                    }
                    return
                }

                val dirMod = dir.lastModified()
                val fresh = buildLocalDirectChildren(dir, dirKey)
                val now = System.currentTimeMillis()
                val meta = IndexedFolderEntity(
                    folderKey = dirKey,
                    lastModified = dirMod,
                    directChildCount = fresh.size,
                    indexedAt = now,
                    complete = true,
                    indexedWithAllFiles = hasAllFiles
                )

                val prevMem = folderEntriesMap[dirKey]?.size ?: 0
                val projectedMem = inMemoryEntryCount.get() - prevMem + fresh.size
                if (projectedMem <= maxRamBudget) {
                    folderEntriesMap[dirKey] = fresh
                    inMemoryEntryCount.addAndGet(fresh.size - prevMem)
                } else {
                    isRamSnapshotCapped = true
                }
                folderMetaMap[dirKey] = meta
                pendingBatches.add(meta to fresh)
                updatedFolderCount++

                // Invalidate only this changed folder in LargeStorageCache so file browser panes refresh cleanly
                LargeStorageCache.invalidateDirectory(dirKey)

                // Check direct subdirectories: recurse ONLY into brand-new or modified ones
                val existingSubDirKeys = HashSet<String>()
                for (child in fresh) {
                    if (child.isDirectory) {
                        val sub = File(child.fullPathDisplay)
                        val subKey = normalizeLocalPath(sub.absolutePath)
                        existingSubDirKeys.add(subKey)
                        if (!sub.exists() || !sub.canRead()) continue
                        val subMeta = folderMetaMap[subKey]
                        val subMod = sub.lastModified()
                        val subDirty = subMeta == null ||
                            !subMeta.complete ||
                            (hasAllFiles && !subMeta.indexedWithAllFiles) ||
                            subMod <= 0L ||
                            subMeta.lastModified != subMod ||
                            (startMs - subMod) < HOT_DIR_REVERIFY_WINDOW_MS
                        if (subDirty) {
                            scanDirtyDirRecursive(sub, depth + 1)
                        }
                    }
                }

                // Prune any cached nested folders under this modified folder that were deleted on disk
                val prefix = childPrefixOf(dirKey)
                val vanishedKeys = folderMetaMap.keys.filter { k ->
                    k.startsWith(prefix) && k !in visitedDirtyKeys && k !in existingSubDirKeys && !File(k).exists()
                }
                for (vk in vanishedKeys) {
                    val removed = folderEntriesMap.remove(vk)
                    if (removed != null) inMemoryEntryCount.addAndGet(-removed.size)
                    folderMetaMap.remove(vk)
                    deletedKeys.add(vk)
                }
            }

            if (dirtyDirs.isNotEmpty() || deletedKeys.isNotEmpty() || (!hasAllFiles && newMediaStoreEntries.isNotEmpty())) {
                surgicalMutationMutex.withLock {
                    for (dir in dirtyDirs) {
                        currentCoroutineContext().ensureActive()
                        scanDirtyDirRecursive(dir, 0)
                    }

                    // Remove any explicitly deleted candidate folders and their subtrees
                    val deletedRoots = deletedKeys.toList()
                    for (dk in deletedRoots) {
                        val prefix = childPrefixOf(dk)
                        folderMetaMap.keys.filter { it == dk || it.startsWith(prefix) }.forEach { k ->
                            val removed = folderEntriesMap.remove(k)
                            if (removed != null) inMemoryEntryCount.addAndGet(-removed.size)
                            folderMetaMap.remove(k)
                            deletedKeys.add(k)
                        }
                    }

                    // In Scoped Storage mode, also merge newly added MediaStore entries incrementally
                    if (!hasAllFiles && newMediaStoreEntries.isNotEmpty()) {
                        val existingMedia = folderEntriesMap[MEDIASTORE_FOLDER_KEY].orEmpty()
                        val mergedById = LinkedHashMap<String, IndexedFileEntry>(existingMedia.size + newMediaStoreEntries.size)
                        for (e in existingMedia) mergedById[e.nodeRef.stableId] = e
                        var addedMedia = 0
                        for (e in newMediaStoreEntries) {
                            if (mergedById.put(e.nodeRef.stableId, e) == null) addedMedia++
                        }
                        if (addedMedia > 0) {
                            val mergedList = ArrayList(mergedById.values)
                            val now = System.currentTimeMillis()
                            val mediaMeta = IndexedFolderEntity(
                                folderKey = MEDIASTORE_FOLDER_KEY,
                                lastModified = now,
                                directChildCount = mergedList.size,
                                indexedAt = now,
                                complete = true,
                                indexedWithAllFiles = false
                            )
                            val prevMem = existingMedia.size
                            folderEntriesMap[MEDIASTORE_FOLDER_KEY] = mergedList
                            inMemoryEntryCount.addAndGet(mergedList.size - prevMem)
                            folderMetaMap[MEDIASTORE_FOLDER_KEY] = mediaMeta
                            pendingBatches.add(mediaMeta to mergedList)
                            updatedFolderCount++
                        }
                    }
                }
            }
        } finally {
            withContext(NonCancellable) {
                val finishedAt = System.currentTimeMillis()
                val hadChanges = pendingBatches.isNotEmpty() || deletedKeys.isNotEmpty()
                if (hadChanges) {
                    storageIndexRepo.commitFolderBatches(pendingBatches, deletedKeys.toList(), finishedAt)
                }
                storageIndexRepo.updateSyncState(
                    syncState.copy(
                        fullScanCompleted = true,
                        lastCompletedAt = finishedAt,
                        indexedWithAllFiles = hasAllFiles,
                        linkedSafSignature = buildSafSignature(prefs)
                    )
                )
                if (hadChanges) {
                    val finalSnapshot = buildFlatSnapshot()
                    _liveEntries.value = finalSnapshot
                    val persistedTotal = storageIndexRepo.getCount().coerceAtLeast(finalSnapshot.size)
                    totalPersistedEntriesCount = persistedTotal
                    isRamSnapshotCapped = persistedTotal > finalSnapshot.size
                    val finalFolders = maxOf(finalSnapshot.count { it.isDirectory }, folderMetaMap.size)
                    _indexStats.value = UltraIndexStats(
                        totalIndexed = persistedTotal,
                        folderCount = finalFolders,
                        fileCount = (persistedTotal - finalFolders).coerceAtLeast(0),
                        isIndexing = false,
                        elapsedMs = finishedAt - startMs,
                        scopeLabel = "All Storage",
                        lastIndexedAtMs = finishedAt,
                        isPersistedCache = true,
                        cachedFolderCount = folderMetaMap.size,
                        skippedCachedFolders = (folderMetaMap.size - updatedFolderCount).coerceAtLeast(0),
                        isIncrementalSync = false,
                        lastDeltaSyncedCount = updatedFolderCount
                    )
                } else {
                    _indexStats.value = _indexStats.value.copy(
                        isIndexing = false,
                        elapsedMs = finishedAt - startMs,
                        scopeLabel = "All Storage",
                        lastIndexedAtMs = finishedAt,
                        isPersistedCache = true,
                        cachedFolderCount = folderMetaMap.size,
                        skippedCachedFolders = folderMetaMap.size,
                        isIncrementalSync = false,
                        lastDeltaSyncedCount = 0
                    )
                }
            }
        }

        return updatedFolderCount
    }

    private fun collectReadableLocalRoots(prefs: AppPreferences): LinkedHashSet<File> {
        val localRoots = LinkedHashSet<File>()
        val ext = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        if (ext != null && ext.exists() && ext.canRead()) localRoots.add(ext)
        val primaryShared = engine.getPrimarySharedStorageDir()
        if (primaryShared.exists() && primaryShared.canRead()) localRoots.add(primaryShared)

        val autoVolumes = engine.discoverRemovableStorageVolumes(prefs)
        autoVolumes.forEach { vol ->
            if (vol.isLocallyReadable && !vol.directoryPath.isNullOrBlank()) {
                val f = File(vol.directoryPath)
                if (f.exists() && f.canRead()) localRoots.add(f)
            }
        }
        runCatching {
            File("/storage").listFiles()?.forEach { vol ->
                val n = vol.name
                if (vol.isDirectory && vol.canRead() && n != "emulated" && n != "self" && !n.startsWith(".")) {
                    localRoots.add(vol)
                }
            }
        }

        engine.appExternalDir?.takeIf { it.exists() && it.canRead() }?.let { localRoots.add(it) }
        if (engine.appFilesDir.exists() && engine.appFilesDir.canRead()) localRoots.add(engine.appFilesDir)
        return localRoots
    }

    @Suppress("DEPRECATION")
    private fun discoverMediaStoreDeltaFolders(
        sinceSec: Long,
        extStorageRoot: File?,
        hasAllFiles: Boolean,
        rootKeys: Set<String>,
        outCandidateDirs: LinkedHashSet<File>,
        outNewMediaEntries: MutableList<IndexedFileEntry>
    ) {
        val uri = MediaStore.Files.getContentUri("external")
        val projectionList = mutableListOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.DATA
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projectionList.add(MediaStore.MediaColumns.RELATIVE_PATH)
        }
        val selection = "${MediaStore.MediaColumns.DATE_ADDED} >= ? OR ${MediaStore.MediaColumns.DATE_MODIFIED} >= ?"
        val sinceArg = sinceSec.toString()
        val selectionArgs = arrayOf(sinceArg, sinceArg)

        runCatching {
            context.contentResolver.query(
                uri,
                projectionList.toTypedArray(),
                selection,
                selectionArgs,
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val modCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val mimeCol = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val dataCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                val relCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                } else -1

                var rows = 0
                while (cursor.moveToNext() && rows < MAX_MEDIASTORE_DELTA_ROWS) {
                    rows++
                    val dataPath = if (dataCol >= 0) cursor.getString(dataCol) else null
                    val parentDir: File? = when {
                        !dataPath.isNullOrBlank() -> File(dataPath).parentFile
                        relCol >= 0 && extStorageRoot != null -> {
                            val rel = cursor.getString(relCol)?.trim('/')
                            if (!rel.isNullOrBlank()) File(extStorageRoot, rel) else extStorageRoot
                        }
                        else -> null
                    }

                    if (parentDir != null && parentDir.exists() && parentDir.isDirectory && parentDir.canRead()) {
                        outCandidateDirs.add(parentDir)
                        // Also include any uncached ancestor folders up to a known cached folder or root
                        var ancestor = parentDir.parentFile
                        var hops = 0
                        while (ancestor != null && hops < 12) {
                            val ancKey = normalizeLocalPath(ancestor.absolutePath)
                            if (ancKey in rootKeys) {
                                outCandidateDirs.add(ancestor)
                                break
                            }
                            if (folderMetaMap.containsKey(ancKey)) {
                                // Check parent folder's mtime in case a new subfolder was added inside it
                                outCandidateDirs.add(ancestor)
                                break
                            }
                            if (ancestor.exists() && ancestor.isDirectory && ancestor.canRead()) {
                                outCandidateDirs.add(ancestor)
                            }
                            ancestor = ancestor.parentFile
                            hops++
                        }
                    }

                    if (!hasAllFiles && idCol >= 0 && nameCol >= 0) {
                        val name = cursor.getString(nameCol) ?: continue
                        val id = cursor.getLong(idCol)
                        val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                        val mod = if (modCol >= 0) cursor.getLong(modCol) * 1000L else 0L
                        val mime = (if (mimeCol >= 0) cursor.getString(mimeCol) else null)
                            ?: Formatters.guessMimeType(name)
                        val contentUri = ContentUris.withAppendedId(uri, id).toString()
                        val nameLower = name.lowercase(Locale.ROOT)
                        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                        outNewMediaEntries.add(
                            IndexedFileEntry(
                                name = name,
                                nameLower = nameLower,
                                extension = ext,
                                parentPath = MEDIASTORE_FOLDER_KEY,
                                fullPathDisplay = "MediaStore/$name",
                                fullPathLower = "mediastore/$nameLower",
                                isDirectory = false,
                                sizeBytes = size,
                                lastModified = mod,
                                isHidden = name.startsWith("."),
                                mimeType = mime,
                                iconType = Formatters.classifyFileIcon(name, false, mime),
                                nodeRef = NodeRef.MediaItem(contentUri, name, size, mod, mime)
                            )
                        )
                    }
                }
            }
        }
    }

    /**
     * Surgically re-indexes a single modified local or SAF folder (and optionally its descendants)
     * in milliseconds without wiping or invalidating the rest of the cached device index.
     */
    suspend fun refreshFolderIncremental(
        folderRef: NodeRef,
        recursive: Boolean = false
    ) {
        warmLoadPersistedIndex()
        surgicalMutationMutex.withLock {
            val now = System.currentTimeMillis()
            val hasAllFiles = PermissionHelper.hasAllFilesAccess(context)
            when (folderRef) {
                is NodeRef.LocalFile -> {
                    val f = File(folderRef.path)
                    val targetDir = if (f.exists() && f.isDirectory) f else f.parentFile ?: return
                    if (!targetDir.exists() || !targetDir.canRead()) {
                        removeSubtreeInternal(folderRef, refreshParent = false)
                        return
                    }
                    val batchUpdates = mutableListOf<Pair<IndexedFolderEntity, List<IndexedFileEntry>>>()
                    val deletedKeys = mutableListOf<String>()
                    val visited = HashSet<String>()
                    val activeChildFolderKeys = HashSet<String>()

                    fun scanDir(dir: File, depth: Int) {
                        if (depth > MAX_RECURSION_DEPTH) return
                        val key = normalizeLocalPath(dir.absolutePath)
                        if (!visited.add(key)) return
                        val children = buildLocalDirectChildren(dir, key)
                        val meta = IndexedFolderEntity(
                            folderKey = key,
                            lastModified = dir.lastModified(),
                            directChildCount = children.size,
                            indexedAt = now,
                            complete = true,
                            indexedWithAllFiles = hasAllFiles
                        )
                        folderEntriesMap[key] = children
                        folderMetaMap[key] = meta
                        batchUpdates.add(meta to children)
                        for (child in children) {
                            if (child.isDirectory) {
                                val sub = File(child.fullPathDisplay)
                                val subKey = normalizeLocalPath(sub.absolutePath)
                                activeChildFolderKeys.add(subKey)
                                if (recursive) {
                                    val cachedSub = folderMetaMap[subKey]
                                    val subMod = sub.lastModified()
                                    val subClean = cachedSub != null &&
                                        cachedSub.complete &&
                                        (!hasAllFiles || cachedSub.indexedWithAllFiles) &&
                                        folderEntriesMap.containsKey(subKey) &&
                                        subMod > 0L &&
                                        cachedSub.lastModified == subMod &&
                                        (now - subMod) >= HOT_DIR_REVERIFY_WINDOW_MS
                                    if (!subClean) {
                                        scanDir(sub, depth + 1)
                                    }
                                }
                            }
                        }
                    }

                    scanDir(targetDir, 0)

                    // Prune any cached direct/nested subfolders that no longer exist on disk
                    val rootKey = normalizeLocalPath(targetDir.absolutePath)
                    val rootPrefix = childPrefixOf(rootKey)
                    folderMetaMap.keys.filter { it.startsWith(rootPrefix) }.forEach { existingKey ->
                        if (existingKey !in visited && !File(existingKey).exists()) {
                            folderEntriesMap.remove(existingKey)
                            folderMetaMap.remove(existingKey)
                            deletedKeys.add(existingKey)
                        }
                    }

                    storageIndexRepo.commitFolderBatches(batchUpdates, deletedKeys, now)
                    publishCurrentSnapshot(
                        scopeLabel = _indexStats.value.scopeLabel.ifBlank { "All Storage" },
                        isPersisted = true
                    )
                }
                is NodeRef.SafDoc -> {
                    val key = safFolderKey(folderRef.treeUri, folderRef.documentId)
                    val children = buildSafDirectChildren(folderRef.treeUri, folderRef.documentId, folderRef.displayName)
                    val meta = IndexedFolderEntity(
                        folderKey = key,
                        lastModified = now,
                        directChildCount = children.size,
                        indexedAt = now,
                        complete = true,
                        indexedWithAllFiles = true
                    )
                    folderEntriesMap[key] = children
                    folderMetaMap[key] = meta
                    storageIndexRepo.replaceSingleFolder(meta, children, now)
                    publishCurrentSnapshot(
                        scopeLabel = _indexStats.value.scopeLabel.ifBlank { "All Storage" },
                        isPersisted = true
                    )
                }
                else -> Unit
            }
        }
    }

    fun removeEntryFromCache(nodeRef: NodeRef) {
        removeEntryFromCacheInternal(nodeRef)
        publishCurrentSnapshot(scopeLabel = _indexStats.value.scopeLabel.ifBlank { "All Storage" }, isPersisted = true)
    }

    private fun removeEntryFromCacheInternal(nodeRef: NodeRef) {
        val targetId = nodeRef.stableId
        when (nodeRef) {
            is NodeRef.LocalFile -> {
                val cleanPath = normalizeLocalPath(nodeRef.path)
                val prefix = childPrefixOf(cleanPath)
                folderEntriesMap.keys.toList().forEach { key ->
                    if (key == cleanPath || key.startsWith(prefix)) {
                        folderEntriesMap.remove(key)
                        folderMetaMap.remove(key)
                    } else {
                        val list = folderEntriesMap[key]
                        if (list != null && list.any { it.nodeRef.stableId == targetId }) {
                            val updated = list.filterNot { it.nodeRef.stableId == targetId }
                            folderEntriesMap[key] = updated
                            folderMetaMap[key]?.let { meta ->
                                folderMetaMap[key] = meta.copy(directChildCount = updated.size)
                            }
                        }
                    }
                }
            }
            is NodeRef.SafDoc -> {
                val safKey = safFolderKey(nodeRef.treeUri, nodeRef.documentId)
                folderEntriesMap.remove(safKey)
                folderMetaMap.remove(safKey)
                folderEntriesMap.keys.toList().forEach { key ->
                    val list = folderEntriesMap[key]
                    if (list != null && list.any { it.nodeRef.stableId == targetId }) {
                        val updated = list.filterNot { it.nodeRef.stableId == targetId }
                        folderEntriesMap[key] = updated
                        folderMetaMap[key]?.let { meta ->
                            folderMetaMap[key] = meta.copy(directChildCount = updated.size)
                        }
                    }
                }
            }
            else -> {
                folderEntriesMap.keys.toList().forEach { key ->
                    val list = folderEntriesMap[key]
                    if (list != null && list.any { it.nodeRef.stableId == targetId }) {
                        val updated = list.filterNot { it.nodeRef.stableId == targetId }
                        folderEntriesMap[key] = updated
                        folderMetaMap[key]?.let { meta ->
                            folderMetaMap[key] = meta.copy(directChildCount = updated.size)
                        }
                    }
                }
            }
        }
    }

    suspend fun removeEntryEverywhere(nodeRef: NodeRef) {
        surgicalMutationMutex.withLock {
            removeEntryFromCacheInternal(nodeRef)
            storageIndexRepo.removeSubtree(nodeRef)
            publishCurrentSnapshot(scopeLabel = _indexStats.value.scopeLabel.ifBlank { "All Storage" }, isPersisted = true)
        }
    }

    suspend fun removeSubtreeEverywhere(nodeRef: NodeRef) {
        surgicalMutationMutex.withLock {
            removeSubtreeInternal(nodeRef, refreshParent = true)
        }
    }

    private suspend fun removeSubtreeInternal(nodeRef: NodeRef, refreshParent: Boolean) {
        removeEntryFromCacheInternal(nodeRef)
        storageIndexRepo.removeSubtree(nodeRef)
        if (refreshParent && nodeRef is NodeRef.LocalFile) {
            val parent = File(nodeRef.path).parentFile
            if (parent != null && parent.exists() && parent.isDirectory) {
                val now = System.currentTimeMillis()
                val parentKey = normalizeLocalPath(parent.absolutePath)
                val children = buildLocalDirectChildren(parent, parentKey)
                val meta = IndexedFolderEntity(
                    folderKey = parentKey,
                    lastModified = parent.lastModified(),
                    directChildCount = children.size,
                    indexedAt = now,
                    complete = true,
                    indexedWithAllFiles = PermissionHelper.hasAllFilesAccess(context)
                )
                folderEntriesMap[parentKey] = children
                folderMetaMap[parentKey] = meta
                storageIndexRepo.replaceSingleFolder(meta, children, now)
            }
        }
        publishCurrentSnapshot(scopeLabel = _indexStats.value.scopeLabel.ifBlank { "All Storage" }, isPersisted = true)
    }

    /**
     * Ensures the requested [scope] & [root] is indexed, reusing the shared per-folder Room cache
     * whenever possible.
     *
     * - For [UltraSearchScope.CURRENT_FOLDER]: Verifies cached folder/subfolder mtimes & permissions
     *   in memory (O(1) skip for unchanged folders) and refreshes only modified/uncached subfolders.
     * - For [UltraSearchScope.ALL_STORAGE]: Hydrates persisted Room cache immediately, and incrementally
     *   syncs only new/modified folders.
     */
    suspend fun ensureIndexed(
        root: NodeRef,
        scope: UltraSearchScope,
        prefs: AppPreferences,
        forceRefresh: Boolean = false,
        onPartialUpdate: (suspend (List<IndexedFileEntry>) -> Unit)? = null
    ): List<IndexedFileEntry> {
        warmLoadPersistedIndex()

        if (scope == UltraSearchScope.CURRENT_FOLDER) {
            return ensureCurrentFolderIndexed(
                root = root,
                forceRefresh = forceRefresh,
                onPartialUpdate = onPartialUpdate
            )
        }

        // ALL_STORAGE scope
        val syncState = storageIndexRepo.getSyncState()
        val hasAllFiles = PermissionHelper.hasAllFilesAccess(context)
        if (hasValidPersistedFullCache(prefs, syncState, hasAllFiles)) {
            if (!forceRefresh) {
                val existing = _liveEntries.value
                val folders = maxOf(existing.count { it.isDirectory }, folderMetaMap.size)
                val total = maxOf(existing.size, totalPersistedEntriesCount)
                _indexStats.value = _indexStats.value.copy(
                    totalIndexed = total,
                    folderCount = folders,
                    fileCount = (total - folders).coerceAtLeast(0),
                    scopeLabel = "All Storage",
                    isPersistedCache = true,
                    cachedFolderCount = folderMetaMap.size
                )
                return existing
            }
            // Fast delta sync for newly added / modified files instead of full filesystem walk
            return allStorageIndexMutex.withLock {
                val latestState = storageIndexRepo.getSyncState()
                if (hasValidPersistedFullCache(prefs, latestState, hasAllFiles)) {
                    syncNewlyAddedAndModifiedInternal(prefs = prefs, syncState = latestState!!)
                    _liveEntries.value
                } else {
                    indexAllStorageInternal(
                        prefs = prefs,
                        hardRebuild = false,
                        onPartialUpdate = onPartialUpdate
                    )
                }
            }
        }

        return allStorageIndexMutex.withLock {
            indexAllStorageInternal(
                prefs = prefs,
                hardRebuild = false,
                onPartialUpdate = onPartialUpdate
            )
        }
    }

    private suspend fun ensureCurrentFolderIndexed(
        root: NodeRef,
        forceRefresh: Boolean,
        onPartialUpdate: (suspend (List<IndexedFileEntry>) -> Unit)?
    ): List<IndexedFileEntry> {
        val scopeLabel = when (root) {
            is NodeRef.LocalFile -> File(root.path).name.ifBlank { root.path }
            is NodeRef.SafDoc -> root.displayName
            else -> "Storage"
        }

        val startMs = System.currentTimeMillis()
        val hasAllFiles = PermissionHelper.hasAllFilesAccess(context)
        val skippedCounter = AtomicInteger(0)
        val flushMutex = Mutex()
        val pendingBatches = ArrayList<Pair<IndexedFolderEntity, List<IndexedFileEntry>>>(DB_BATCH_FOLDER_THRESHOLD)
        val pendingEntryCount = AtomicInteger(0)
        val lastEmitMs = AtomicLong(startMs)
        val lastPartialMs = AtomicLong(startMs)
        val visitedKeys = ConcurrentHashMap.newKeySet<String>()
        val visitedCanonicals = ConcurrentHashMap.newKeySet<String>()
        val deletedKeys = ConcurrentHashMap.newKeySet<String>()

        _indexStats.value = _indexStats.value.copy(
            isIndexing = true,
            scopeLabel = scopeLabel,
            isIncrementalSync = folderMetaMap.isNotEmpty()
        )

        suspend fun flushPending(force: Boolean) {
            val toCommit: List<Pair<IndexedFolderEntity, List<IndexedFileEntry>>>
            val toDelete: List<String>
            flushMutex.withLock {
                if (!force && pendingBatches.size < DB_BATCH_FOLDER_THRESHOLD && pendingEntryCount.get() < DB_BATCH_ENTRY_THRESHOLD) {
                    return
                }
                if (pendingBatches.isEmpty() && (!force || deletedKeys.isEmpty())) return
                toCommit = ArrayList(pendingBatches)
                pendingBatches.clear()
                pendingEntryCount.set(0)
                toDelete = if (force) {
                    val d = deletedKeys.toList()
                    deletedKeys.clear()
                    d
                } else emptyList()
            }
            storageIndexRepo.commitFolderBatches(toCommit, toDelete, System.currentTimeMillis())
        }

        suspend fun maybeEmit(forcePartial: Boolean = false) {
            val now = System.currentTimeMillis()
            val prevEmit = lastEmitMs.get()
            if (forcePartial || now - prevEmit >= 140L) {
                if (lastEmitMs.compareAndSet(prevEmit, now) || forcePartial) {
                    val sliced = sliceEntriesForScope(root)
                    val folders = sliced.count { it.isDirectory }
                    _indexStats.value = _indexStats.value.copy(
                        totalIndexed = sliced.size,
                        folderCount = folders,
                        fileCount = sliced.size - folders,
                        isIndexing = true,
                        elapsedMs = now - startMs,
                        scopeLabel = scopeLabel,
                        cachedFolderCount = folderMetaMap.size,
                        skippedCachedFolders = skippedCounter.get()
                    )
                    if (onPartialUpdate != null && (forcePartial || now - lastPartialMs.get() >= 250L) && sliced.isNotEmpty()) {
                        lastPartialMs.set(now)
                        onPartialUpdate(sliced)
                    }
                }
            }
        }

        suspend fun walkLocalFolder(dir: File, depth: Int) {
            if (depth > MAX_RECURSION_DEPTH) return
            currentCoroutineContext().ensureActive()
            val key = normalizeLocalPath(dir.absolutePath)
            if (!visitedKeys.add(key)) return
            if (shouldCheckCanonicalPath(dir, depth)) {
                val canonical = runCatching { dir.canonicalPath }.getOrDefault(key)
                if (!visitedCanonicals.add(canonical)) return
            }

            if (!dir.exists() || !dir.isDirectory || !dir.canRead()) {
                if (!dir.exists() && folderMetaMap.containsKey(key)) {
                    folderEntriesMap.remove(key)
                    folderMetaMap.remove(key)
                    deletedKeys.add(key)
                }
                return
            }

            val dirMod = dir.lastModified()
            val cachedMeta = folderMetaMap[key]
            val cachedChildren = folderEntriesMap[key]
            val canReuse = !forceRefresh &&
                cachedMeta != null &&
                cachedMeta.complete &&
                (!hasAllFiles || cachedMeta.indexedWithAllFiles) &&
                cachedChildren != null &&
                dirMod > 0L &&
                cachedMeta.lastModified == dirMod &&
                (startMs - dirMod) >= HOT_DIR_REVERIFY_WINDOW_MS

            val children: List<IndexedFileEntry> = if (canReuse) {
                skippedCounter.incrementAndGet()
                cachedChildren!!
            } else {
                val fresh = buildLocalDirectChildren(dir, key)
                val now = System.currentTimeMillis()
                val meta = IndexedFolderEntity(
                    folderKey = key,
                    lastModified = dirMod,
                    directChildCount = fresh.size,
                    indexedAt = now,
                    complete = true,
                    indexedWithAllFiles = hasAllFiles
                )
                folderEntriesMap[key] = fresh
                folderMetaMap[key] = meta
                flushMutex.withLock {
                    pendingBatches.add(meta to fresh)
                    pendingEntryCount.addAndGet(fresh.size)
                }
                flushPending(force = false)
                fresh
            }

            maybeEmit(forcePartial = depth == 0 && pendingBatches.isNotEmpty())

            for (child in children) {
                if (child.isDirectory) {
                    val sub = File(child.fullPathDisplay)
                    if (sub.exists() && sub.canRead()) {
                        walkLocalFolder(sub, depth + 1)
                    } else {
                        val missingKey = normalizeLocalPath(sub.absolutePath)
                        if (folderMetaMap.remove(missingKey) != null || folderEntriesMap.remove(missingKey) != null) {
                            deletedKeys.add(missingKey)
                        }
                    }
                }
            }
        }

        suspend fun walkSafFolder(treeUri: String, docId: String, pathPrefix: String, depth: Int) {
            if (depth > MAX_RECURSION_DEPTH) return
            currentCoroutineContext().ensureActive()
            val key = safFolderKey(treeUri, docId)
            if (!visitedKeys.add(key)) return

            val cachedMeta = folderMetaMap[key]
            val cachedChildren = folderEntriesMap[key]
            val canReuse = !forceRefresh &&
                cachedMeta != null &&
                cachedMeta.complete &&
                cachedChildren != null &&
                (startMs - cachedMeta.indexedAt) < SAF_CACHE_TTL_MS

            val children = if (canReuse) {
                skippedCounter.incrementAndGet()
                cachedChildren!!
            } else {
                val fresh = buildSafDirectChildren(treeUri, docId, pathPrefix)
                val now = System.currentTimeMillis()
                val meta = IndexedFolderEntity(
                    folderKey = key,
                    lastModified = now,
                    directChildCount = fresh.size,
                    indexedAt = now,
                    complete = true,
                    indexedWithAllFiles = true
                )
                folderEntriesMap[key] = fresh
                folderMetaMap[key] = meta
                flushMutex.withLock {
                    pendingBatches.add(meta to fresh)
                    pendingEntryCount.addAndGet(fresh.size)
                }
                flushPending(force = false)
                fresh
            }

            maybeEmit(forcePartial = depth == 0 && pendingBatches.isNotEmpty())

            for (child in children) {
                val safRef = child.nodeRef as? NodeRef.SafDoc ?: continue
                if (safRef.isDirectory) {
                    walkSafFolder(treeUri, safRef.documentId, child.fullPathDisplay, depth + 1)
                }
            }
        }

        var completedCleanly = false
        try {
            when (root) {
                is NodeRef.LocalFile -> {
                    val f = File(root.path)
                    val targetDir = if (f.isDirectory) f else (f.parentFile ?: engine.appFilesDir)
                    if (targetDir.exists() && targetDir.canRead()) {
                        walkLocalFolder(targetDir, 0)
                        // Prune any orphaned cached subfolders under targetDir that no longer exist
                        val rootKey = normalizeLocalPath(targetDir.absolutePath)
                        val prefix = childPrefixOf(rootKey)
                        folderMetaMap.keys.forEach { k ->
                            if ((k == rootKey || k.startsWith(prefix)) && k !in visitedKeys && !File(k).exists()) {
                                folderEntriesMap.remove(k)
                                folderMetaMap.remove(k)
                                deletedKeys.add(k)
                            }
                        }
                    }
                }
                is NodeRef.SafDoc -> {
                    walkSafFolder(root.treeUri, root.documentId, root.displayName, 0)
                }
                else -> Unit
            }
            completedCleanly = true
        } finally {
            withContext(NonCancellable) {
                flushPending(force = true)
                _liveEntries.value = buildFlatSnapshot()
                val sliced = sliceEntriesForScope(root)
                val folders = sliced.count { it.isDirectory }
                _indexStats.value = _indexStats.value.copy(
                    totalIndexed = sliced.size,
                    folderCount = folders,
                    fileCount = sliced.size - folders,
                    isIndexing = false,
                    elapsedMs = System.currentTimeMillis() - startMs,
                    scopeLabel = scopeLabel,
                    isPersistedCache = true,
                    cachedFolderCount = folderMetaMap.size,
                    skippedCachedFolders = skippedCounter.get(),
                    isIncrementalSync = false
                )
                if (completedCleanly && onPartialUpdate != null && sliced.isNotEmpty()) {
                    onPartialUpdate(sliced)
                }
            }
        }

        return sliceEntriesForScope(root)
    }

    private suspend fun indexAllStorageInternal(
        prefs: AppPreferences,
        hardRebuild: Boolean,
        onPartialUpdate: (suspend (List<IndexedFileEntry>) -> Unit)?
    ): List<IndexedFileEntry> {
        val startMs = System.currentTimeMillis()
        val hasAllFiles = PermissionHelper.hasAllFilesAccess(context)
        val safSignature = buildSafSignature(prefs)
        val isIncremental = !hardRebuild && folderMetaMap.isNotEmpty()
        val skippedCounter = AtomicInteger(0)
        val visitedFolderKeys = ConcurrentHashMap.newKeySet<String>()
        val visitedCanonicals = ConcurrentHashMap.newKeySet<String>()
        val walkedSafTreeUris = ConcurrentHashMap.newKeySet<String>()
        val deletedKeys = ConcurrentHashMap.newKeySet<String>()

        val flushMutex = Mutex()
        val pendingBatches = ArrayList<Pair<IndexedFolderEntity, List<IndexedFileEntry>>>(DB_BATCH_FOLDER_THRESHOLD)
        val pendingEntryCount = AtomicInteger(0)
        val lastEmitMs = AtomicLong(startMs)
        val lastPartialMs = AtomicLong(startMs)
        val anyPartialSent = AtomicInteger(0)

        val existingCount = _liveEntries.value.size
        val existingFolders = _liveEntries.value.count { it.isDirectory }
        _indexStats.value = UltraIndexStats(
            totalIndexed = existingCount,
            folderCount = existingFolders,
            fileCount = existingCount - existingFolders,
            isIndexing = true,
            elapsedMs = 0L,
            scopeLabel = "All Storage",
            lastIndexedAtMs = _indexStats.value.lastIndexedAtMs,
            isPersistedCache = isIncremental,
            cachedFolderCount = folderMetaMap.size,
            skippedCachedFolders = 0,
            isIncrementalSync = isIncremental
        )

        // Mark scan incomplete until ALL roots and subfolders finish cleanly
        if (hardRebuild) {
            storageIndexRepo.updateSyncState(
                IndexSyncStateEntity(
                    fullScanCompleted = false,
                    lastCompletedAt = _indexStats.value.lastIndexedAtMs,
                    indexedWithAllFiles = hasAllFiles,
                    linkedSafSignature = safSignature
                )
            )
        }

        suspend fun flushPendingToRoom(force: Boolean) {
            val toCommit: List<Pair<IndexedFolderEntity, List<IndexedFileEntry>>>
            val toDelete: List<String>
            flushMutex.withLock {
                if (!force && pendingBatches.size < DB_BATCH_FOLDER_THRESHOLD && pendingEntryCount.get() < DB_BATCH_ENTRY_THRESHOLD) {
                    return
                }
                if (pendingBatches.isEmpty() && (!force || deletedKeys.isEmpty())) return
                toCommit = ArrayList(pendingBatches)
                pendingBatches.clear()
                pendingEntryCount.set(0)
                toDelete = if (force) {
                    val d = deletedKeys.toList()
                    deletedKeys.clear()
                    d
                } else emptyList()
            }
            storageIndexRepo.commitFolderBatches(toCommit, toDelete, System.currentTimeMillis())
        }

        val lastSnapshotMs = AtomicLong(0L)
        val totalDiscoveredEntries = AtomicInteger(
            folderMetaMap.values.sumOf { it.directChildCount }.coerceAtLeast(inMemoryEntryCount.get())
        )
        val maxRamBudget = LargeStorageCache.maxSearchSnapshotEntries

        suspend fun emitLiveProgress(force: Boolean = false) {
            val now = System.currentTimeMillis()
            val prev = lastEmitMs.get()
            if (force || now - prev >= 250L) {
                if (lastEmitMs.compareAndSet(prev, now) || force) {
                    val folderTotal = folderMetaMap.size
                    val approxTotal = maxOf(totalDiscoveredEntries.get(), inMemoryEntryCount.get())
                    _indexStats.value = UltraIndexStats(
                        totalIndexed = approxTotal,
                        folderCount = folderTotal,
                        fileCount = (approxTotal - folderTotal).coerceAtLeast(0),
                        isIndexing = true,
                        elapsedMs = now - startMs,
                        scopeLabel = "All Storage",
                        lastIndexedAtMs = _indexStats.value.lastIndexedAtMs,
                        isPersistedCache = true,
                        cachedFolderCount = folderTotal,
                        skippedCachedFolders = skippedCounter.get(),
                        isIncrementalSync = isIncremental
                    )
                    // Rebuild full flat snapshot only infrequently (every 1.8s) to avoid O(N) GC thrashing
                    val prevSnap = lastSnapshotMs.get()
                    val shouldRefreshSnap = force || (now - prevSnap >= LIVE_SNAPSHOT_REFRESH_INTERVAL_MS)
                    if (shouldRefreshSnap && (force || lastSnapshotMs.compareAndSet(prevSnap, now))) {
                        val snapshot = buildFlatSnapshot()
                        _liveEntries.value = snapshot
                        if (onPartialUpdate != null && snapshot.isNotEmpty() && (force || now - lastPartialMs.get() >= 1_000L)) {
                            lastPartialMs.set(now)
                            anyPartialSent.incrementAndGet()
                            onPartialUpdate(snapshot)
                        }
                    }
                }
            }
        }

        suspend fun walkLocalRecursive(dir: File, depth: Int) {
            if (depth > MAX_RECURSION_DEPTH) return
            currentCoroutineContext().ensureActive()

            val dirKey = normalizeLocalPath(dir.absolutePath)
            if (!visitedFolderKeys.add(dirKey)) return
            if (shouldCheckCanonicalPath(dir, depth)) {
                val canonical = runCatching { dir.canonicalPath }.getOrDefault(dirKey)
                if (!visitedCanonicals.add(canonical)) return
            }

            if (!dir.exists() || !dir.isDirectory || !dir.canRead()) {
                if (!dir.exists() && folderMetaMap.containsKey(dirKey)) {
                    val removed = folderEntriesMap.remove(dirKey)
                    if (removed != null) inMemoryEntryCount.addAndGet(-removed.size)
                    folderMetaMap.remove(dirKey)
                    deletedKeys.add(dirKey)
                }
                return
            }

            val dirMod = dir.lastModified()
            val cachedMeta = folderMetaMap[dirKey]
            val cachedChildren = folderEntriesMap[dirKey]
            val canSkipList = !hardRebuild &&
                cachedMeta != null &&
                cachedMeta.complete &&
                (!hasAllFiles || cachedMeta.indexedWithAllFiles) &&
                (cachedChildren != null || isRamSnapshotCapped) &&
                dirMod > 0L &&
                cachedMeta.lastModified == dirMod &&
                (startMs - dirMod) >= HOT_DIR_REVERIFY_WINDOW_MS

            val subDirs = ArrayList<File>()
            if (canSkipList) {
                skippedCounter.incrementAndGet()
                if (cachedChildren != null) {
                    for (child in cachedChildren) {
                        if (child.isDirectory) {
                            subDirs.add(File(child.fullPathDisplay))
                        }
                    }
                } else {
                    // Folder was persisted to Room but evicted from RAM cap: read only its child dir paths
                    val persistedSubPaths = storageIndexRepo.getChildDirectoryPaths(dirKey)
                    for (subPath in persistedSubPaths) {
                        subDirs.add(File(subPath))
                    }
                }
            } else {
                val fresh = buildLocalDirectChildren(dir, dirKey)
                val now = System.currentTimeMillis()
                // Preserve newer concurrent surgical mutation if one happened mid-scan
                val latestMeta = folderMetaMap[dirKey]
                val effectiveChildren = if (latestMeta != null && latestMeta.indexedAt > startMs && latestMeta.lastModified == dirMod) {
                    folderEntriesMap[dirKey] ?: fresh
                } else {
                    val meta = IndexedFolderEntity(
                        folderKey = dirKey,
                        lastModified = dirMod,
                        directChildCount = fresh.size,
                        indexedAt = now,
                        complete = true,
                        indexedWithAllFiles = hasAllFiles
                    )
                    val prevDelta = fresh.size - (cachedMeta?.directChildCount ?: 0)
                    if (prevDelta != 0) totalDiscoveredEntries.addAndGet(prevDelta)
                    // Keep RAM bounded on ultra-large storages while persisting EVERY entry to Room SQLite
                    val prevMem = folderEntriesMap[dirKey]?.size ?: 0
                    val projectedMem = inMemoryEntryCount.get() - prevMem + fresh.size
                    if (projectedMem <= maxRamBudget) {
                        folderEntriesMap[dirKey] = fresh
                        inMemoryEntryCount.addAndGet(fresh.size - prevMem)
                    } else {
                        isRamSnapshotCapped = true
                    }
                    folderMetaMap[dirKey] = meta
                    flushMutex.withLock {
                        pendingBatches.add(meta to fresh)
                        pendingEntryCount.addAndGet(fresh.size)
                    }
                    flushPendingToRoom(force = false)
                    fresh
                }
                for (child in effectiveChildren) {
                    if (child.isDirectory) {
                        subDirs.add(File(child.fullPathDisplay))
                    }
                }
            }

            if (depth == 0) {
                // Prioritize user-visible folders first (Downloads, Documents, DCIM, Pictures...),
                // hidden folders next, and massive Android/ app data last — while still indexing EVERY last file!
                subDirs.sortWith(
                    compareBy<File> { folderWalkPriority(it.name) }
                        .thenBy { it.name.lowercase(Locale.ROOT) }
                )
                emitLiveProgress(force = true)

                // Walk top-level subfolders with bounded parallelism for fast multi-core flash scanning
                val semaphore = Semaphore(PARALLEL_TOP_LEVEL_WORKERS)
                coroutineScope {
                    subDirs.map { sub ->
                        async(Dispatchers.IO) {
                            semaphore.withPermit {
                                walkLocalRecursive(sub, depth + 1)
                            }
                        }
                    }.awaitAll()
                }
            } else {
                emitLiveProgress(force = false)
                for (sub in subDirs) {
                    walkLocalRecursive(sub, depth + 1)
                }
            }
        }

        suspend fun walkSafRecursive(treeUri: String, docId: String, pathPrefix: String, depth: Int) {
            if (depth > MAX_RECURSION_DEPTH) return
            currentCoroutineContext().ensureActive()
            val key = safFolderKey(treeUri, docId)
            if (!visitedFolderKeys.add(key)) return

            val cachedMeta = folderMetaMap[key]
            val cachedChildren = folderEntriesMap[key]
            val canSkip = !hardRebuild &&
                cachedMeta != null &&
                cachedMeta.complete &&
                cachedChildren != null &&
                (startMs - cachedMeta.indexedAt) < SAF_CACHE_TTL_MS

            val children = if (canSkip) {
                skippedCounter.incrementAndGet()
                cachedChildren!!
            } else {
                val fresh = buildSafDirectChildren(treeUri, docId, pathPrefix)
                val now = System.currentTimeMillis()
                val meta = IndexedFolderEntity(
                    folderKey = key,
                    lastModified = now,
                    directChildCount = fresh.size,
                    indexedAt = now,
                    complete = true,
                    indexedWithAllFiles = true
                )
                folderEntriesMap[key] = fresh
                folderMetaMap[key] = meta
                flushMutex.withLock {
                    pendingBatches.add(meta to fresh)
                    pendingEntryCount.addAndGet(fresh.size)
                }
                flushPendingToRoom(force = false)
                fresh
            }

            emitLiveProgress(force = depth == 0)

            for (child in children) {
                val safRef = child.nodeRef as? NodeRef.SafDoc ?: continue
                if (safRef.isDirectory) {
                    walkSafRecursive(treeUri, safRef.documentId, child.fullPathDisplay, depth + 1)
                }
            }
        }

        var finishedCleanly = false
        try {
            // 1. Collect all readable local roots (Internal storage, primary shared, SD cards, USB OTG, app dirs)
            val localRoots = LinkedHashSet<File>()
            val ext = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
            if (ext != null && ext.exists() && ext.canRead()) localRoots.add(ext)
            val primaryShared = engine.getPrimarySharedStorageDir()
            if (primaryShared.exists() && primaryShared.canRead()) localRoots.add(primaryShared)

            val autoVolumes = engine.discoverRemovableStorageVolumes(prefs)
            autoVolumes.forEach { vol ->
                if (vol.isLocallyReadable && !vol.directoryPath.isNullOrBlank()) {
                    val f = File(vol.directoryPath)
                    if (f.exists() && f.canRead()) localRoots.add(f)
                }
            }
            runCatching {
                File("/storage").listFiles()?.forEach { vol ->
                    val n = vol.name
                    if (vol.isDirectory && vol.canRead() && n != "emulated" && n != "self" && !n.startsWith(".")) {
                        localRoots.add(vol)
                    }
                }
            }

            engine.appExternalDir?.takeIf { it.exists() && it.canRead() }?.let { localRoots.add(it) }
            if (engine.appFilesDir.exists() && engine.appFilesDir.canRead()) localRoots.add(engine.appFilesDir)

            for (r in localRoots) {
                walkLocalRecursive(r, 0)
            }

            // 2. Walk any SAF-only removable volumes and linked SAF folders
            autoVolumes.forEach { vol ->
                if (!vol.isLocallyReadable && !vol.matchedSafTreeUri.isNullOrBlank() && !vol.matchedSafRootDocId.isNullOrBlank()) {
                    if (walkedSafTreeUris.add(vol.matchedSafTreeUri)) {
                        walkSafRecursive(vol.matchedSafTreeUri, vol.matchedSafRootDocId, vol.label, 0)
                    }
                }
            }
            for (linked in prefs.linkedFolders) {
                if (!walkedSafTreeUris.add(linked.treeUri)) continue
                val rootDocId = runCatching { engine.safHelper.getRootDocumentId(Uri.parse(linked.treeUri)) }.getOrNull()
                if (rootDocId != null) {
                    walkSafRecursive(linked.treeUri, rootDocId, linked.displayName, 0)
                }
            }

            // 3. Supplementary MediaStore scan (NO 1500 cap — captures every visible media/download file
            //    even when All Files Access has not been granted yet!)
            val currentLocalEntriesCount = folderEntriesMap.entries
                .filter { it.key != MEDIASTORE_FOLDER_KEY }
                .sumOf { it.value.size }
            if (!hasAllFiles || currentLocalEntriesCount < 50) {
                val mediaEntries = loadAllMediaStoreSupplementaryEntries()
                if (mediaEntries.isNotEmpty()) {
                    val now = System.currentTimeMillis()
                    val mediaMeta = IndexedFolderEntity(
                        folderKey = MEDIASTORE_FOLDER_KEY,
                        lastModified = now,
                        directChildCount = mediaEntries.size,
                        indexedAt = now,
                        complete = true,
                        indexedWithAllFiles = hasAllFiles
                    )
                    folderEntriesMap[MEDIASTORE_FOLDER_KEY] = mediaEntries
                    folderMetaMap[MEDIASTORE_FOLDER_KEY] = mediaMeta
                    flushMutex.withLock {
                        pendingBatches.add(mediaMeta to mediaEntries)
                        pendingEntryCount.addAndGet(mediaEntries.size)
                    }
                }
            } else if (folderEntriesMap.containsKey(MEDIASTORE_FOLDER_KEY)) {
                // Once full filesystem access is active and local storage is indexed, drop duplicate MediaStore fallback rows
                folderEntriesMap.remove(MEDIASTORE_FOLDER_KEY)
                folderMetaMap.remove(MEDIASTORE_FOLDER_KEY)
                deletedKeys.add(MEDIASTORE_FOLDER_KEY)
            }

            // 4. Prune cached local folders that physically no longer exist & unvisited SAF subfolders in walked trees
            val staleKeys = folderMetaMap.keys.filter { key ->
                when {
                    key in visitedFolderKeys || key == MEDIASTORE_FOLDER_KEY -> false
                    key.startsWith("saf:") -> {
                        val treePart = walkedSafTreeUris.firstOrNull { uri -> key.startsWith("saf:$uri:") }
                        treePart != null
                    }
                    else -> !File(key).exists()
                }
            }
            staleKeys.forEach { stale ->
                folderEntriesMap.remove(stale)
                folderMetaMap.remove(stale)
                deletedKeys.add(stale)
            }

            finishedCleanly = true
        } finally {
            // Even if cancelled or interrupted mid-scan, flush already-scanned folders to Room and reset isIndexing!
            withContext(NonCancellable) {
                val finishedAt = System.currentTimeMillis()
                flushPendingToRoom(force = true)

                if (finishedCleanly) {
                    storageIndexRepo.updateSyncState(
                        IndexSyncStateEntity(
                            fullScanCompleted = true,
                            lastCompletedAt = finishedAt,
                            indexedWithAllFiles = hasAllFiles,
                            linkedSafSignature = safSignature
                        )
                    )
                }

                val finalSnapshot = buildFlatSnapshot()
                _liveEntries.value = finalSnapshot
                val persistedTotal = storageIndexRepo.getCount().coerceAtLeast(finalSnapshot.size)
                totalPersistedEntriesCount = persistedTotal
                isRamSnapshotCapped = persistedTotal > finalSnapshot.size
                val finalFolders = maxOf(finalSnapshot.count { it.isDirectory }, folderMetaMap.size)
                val elapsed = finishedAt - startMs

                _indexStats.value = UltraIndexStats(
                    totalIndexed = persistedTotal,
                    folderCount = finalFolders,
                    fileCount = (persistedTotal - finalFolders).coerceAtLeast(0),
                    isIndexing = false,
                    elapsedMs = elapsed,
                    scopeLabel = "All Storage",
                    lastIndexedAtMs = if (finishedCleanly && persistedTotal > 0) finishedAt else _indexStats.value.lastIndexedAtMs,
                    isPersistedCache = persistedTotal > 0,
                    cachedFolderCount = folderMetaMap.size,
                    skippedCachedFolders = skippedCounter.get(),
                    isIncrementalSync = false
                )

                if (finishedCleanly && onPartialUpdate != null && finalSnapshot.isNotEmpty() && anyPartialSent.get() == 0) {
                    onPartialUpdate(finalSnapshot)
                }
            }
        }
        return _liveEntries.value
    }

    /**
     * Executes a query against [entries] (purely in-memory, sub-15ms for metadata queries).
     */
    suspend fun executeQuery(
        entries: List<IndexedFileEntry>,
        query: UltraSearchQuery,
        nowMs: Long = System.currentTimeMillis()
    ): UltraSearchResult {
        return queryMatcher.executeQuery(entries, query, nowMs)
    }

    /**
     * Executes a query immediately against cached [entries], and if the index is still empty or
     * currently being built (e.g. right after app installation before full indexing finishes),
     * automatically merges fast live fallback results (SQL MediaStore query + quick local scan)
     * so users ALWAYS find their files immediately without waiting for indexing!
     */
    suspend fun executeQueryWithLiveFallback(
        entries: List<IndexedFileEntry>,
        query: UltraSearchQuery,
        root: NodeRef,
        prefs: AppPreferences,
        nowMs: Long = System.currentTimeMillis()
    ): UltraSearchResult {
        val baseResult = queryMatcher.executeQuery(entries, query, nowMs)
        if (baseResult.regexError != null) return baseResult

        // If storage exceeds RAM snapshot cap, supplement with direct Room SQLite query so zero files are missed!
        val roomOverflowEntries: List<IndexedFileEntry> =
            if (isRamSnapshotCapped && query.nameQuery.isNotBlank() && !query.useRegex) {
                val qLower = query.nameQuery.trim().lowercase(Locale.ROOT)
                if (query.scope == UltraSearchScope.CURRENT_FOLDER && root is NodeRef.LocalFile) {
                    storageIndexRepo.quickSearchRoomUnderPath(qLower, root.path, limit = 800)
                } else {
                    storageIndexRepo.quickSearchRoom(qLower, limit = 800)
                }
            } else {
                emptyList()
            }

        val stats = _indexStats.value
        val needsFallback = entries.isEmpty() ||
            (stats.isIndexing && baseResult.hits.size < 30) ||
            (baseResult.hits.isEmpty() && stats.lastIndexedAtMs == 0L)

        val fallbackEntries = if (needsFallback) collectFastLiveFallbackEntries(query, root) else emptyList()
        if (fallbackEntries.isEmpty() && roomOverflowEntries.isEmpty()) return baseResult

        val seenIds = HashSet<String>(entries.size + fallbackEntries.size + roomOverflowEntries.size)
        val merged = ArrayList<IndexedFileEntry>(entries.size + fallbackEntries.size + roomOverflowEntries.size)
        for (e in entries) {
            if (seenIds.add(e.nodeRef.stableId)) merged.add(e)
        }
        for (e in roomOverflowEntries) {
            if (seenIds.add(e.nodeRef.stableId)) merged.add(e)
        }
        for (e in fallbackEntries) {
            if (seenIds.add(e.nodeRef.stableId)) merged.add(e)
        }
        return queryMatcher.executeQuery(merged, query, nowMs)
    }

    fun exportResultsToFile(hits: List<SearchHit>, asCsv: Boolean): Result<File> =
        queryMatcher.exportResultsToFile(hits, asCsv)

    fun buildCsvExport(hits: List<SearchHit>): String =
        queryMatcher.buildCsvExport(hits)

    fun buildTxtExport(hits: List<SearchHit>): String =
        queryMatcher.buildTxtExport(hits)

    fun loadQuickPreview(hit: SearchHit): UltraQuickPreview =
        queryMatcher.loadQuickPreview(hit)

    // ==================== INTERNAL HELPERS ====================

    private fun shouldCheckCanonicalPath(dir: File, depth: Int): Boolean {
        if (depth <= 1 || depth >= 10) return true
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { Files.isSymbolicLink(dir.toPath()) }.getOrDefault(false)
        } else {
            runCatching { dir.canonicalPath != dir.absolutePath }.getOrDefault(false)
        }
    }

    private fun buildSafSignature(prefs: AppPreferences): String {
        return prefs.linkedFolders.map { it.treeUri }.sorted().joinToString("|")
    }

    private fun buildLocalDirectChildren(dir: File, parentKey: String): List<IndexedFileEntry> {
        val raw = dir.listFiles() ?: return emptyList()
        val result = ArrayList<IndexedFileEntry>(raw.size)
        val seen = HashSet<String>(raw.size)
        for (child in raw) {
            val name = child.name
            if (name == ".xplorer_trash" || name == ".xplorer_vault") continue
            val path = child.absolutePath
            if (!seen.add(path)) continue
            val isDir = child.isDirectory
            val mime = if (isDir) "" else Formatters.guessMimeType(name)
            val ext = if (isDir) "" else name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            result.add(
                IndexedFileEntry(
                    name = name,
                    nameLower = name.lowercase(Locale.ROOT),
                    extension = ext,
                    parentPath = parentKey,
                    fullPathDisplay = path,
                    fullPathLower = path.lowercase(Locale.ROOT),
                    isDirectory = isDir,
                    sizeBytes = if (isDir) 0L else child.length(),
                    lastModified = child.lastModified(),
                    isHidden = name.startsWith("."),
                    mimeType = mime,
                    iconType = Formatters.classifyFileIcon(name, isDir, mime),
                    nodeRef = NodeRef.LocalFile(path)
                )
            )
        }
        return result
    }

    private fun buildSafDirectChildren(
        treeUri: String,
        docId: String,
        pathPrefix: String
    ): List<IndexedFileEntry> {
        val children = runCatching { engine.safHelper.listChildren(treeUri, docId) }
            .getOrDefault(emptyList())
        if (children.isEmpty()) return emptyList()
        val parentKey = safFolderKey(treeUri, docId)
        val result = ArrayList<IndexedFileEntry>(children.size)
        for (child in children) {
            val childName = child.name
            val fullPath = "$pathPrefix/$childName"
            val mime = if (child.isDirectory) "" else child.mimeType.ifBlank { Formatters.guessMimeType(childName) }
            val ext = if (child.isDirectory) "" else childName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            result.add(
                IndexedFileEntry(
                    name = childName,
                    nameLower = childName.lowercase(Locale.ROOT),
                    extension = ext,
                    parentPath = parentKey,
                    fullPathDisplay = fullPath,
                    fullPathLower = fullPath.lowercase(Locale.ROOT),
                    isDirectory = child.isDirectory,
                    sizeBytes = child.sizeBytes,
                    lastModified = child.lastModified,
                    isHidden = childName.startsWith("."),
                    mimeType = mime,
                    iconType = Formatters.classifyFileIcon(childName, child.isDirectory, mime),
                    nodeRef = NodeRef.SafDoc(treeUri, child.documentId, childName, child.isDirectory, mime)
                )
            )
        }
        return result
    }

    private fun loadAllMediaStoreSupplementaryEntries(): List<IndexedFileEntry> {
        val existingSignatures = HashSet<String>()
        folderEntriesMap.forEach { (key, list) ->
            if (key != MEDIASTORE_FOLDER_KEY) {
                for (e in list) {
                    existingSignatures.add("${e.nameLower}:${e.sizeBytes}")
                }
            }
        }
        val uri = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.MIME_TYPE
        )
        val result = ArrayList<IndexedFileEntry>(512)
        runCatching {
            context.contentResolver.query(
                uri,
                projection,
                null,
                null,
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val modCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameCol) ?: continue
                    val size = cursor.getLong(sizeCol)
                    val nameLower = name.lowercase(Locale.ROOT)
                    if (!existingSignatures.add("$nameLower:$size")) continue
                    val id = cursor.getLong(idCol)
                    val mod = cursor.getLong(modCol) * 1000L
                    val mime = cursor.getString(mimeCol) ?: Formatters.guessMimeType(name)
                    val contentUri = ContentUris.withAppendedId(uri, id).toString()
                    val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    result.add(
                        IndexedFileEntry(
                            name = name,
                            nameLower = nameLower,
                            extension = ext,
                            parentPath = MEDIASTORE_FOLDER_KEY,
                            fullPathDisplay = "MediaStore/$name",
                            fullPathLower = "mediastore/$nameLower",
                            isDirectory = false,
                            sizeBytes = size,
                            lastModified = mod,
                            isHidden = name.startsWith("."),
                            mimeType = mime,
                            iconType = Formatters.classifyFileIcon(name, false, mime),
                            nodeRef = NodeRef.MediaItem(contentUri, name, size, mod, mime)
                        )
                    )
                }
            }
        }
        return result
    }

    private fun collectFastLiveFallbackEntries(
        query: UltraSearchQuery,
        root: NodeRef
    ): List<IndexedFileEntry> {
        val collected = ArrayList<IndexedFileEntry>(256)
        val seenIds = HashSet<String>()

        fun addUnique(entry: IndexedFileEntry) {
            if (seenIds.add(entry.nodeRef.stableId)) collected.add(entry)
        }

        // 1. Targeted local quick scan (bounded to keep UI sub-100ms while still finding immediate files)
        val dirsToScan = ArrayDeque<Pair<File, Int>>()
        if (query.scope == UltraSearchScope.CURRENT_FOLDER && root is NodeRef.LocalFile) {
            val f = File(root.path)
            val target = if (f.isDirectory) f else f.parentFile
            if (target != null && target.exists() && target.canRead()) {
                dirsToScan.add(target to 0)
            }
        } else {
            val ext = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
            if (ext != null && ext.exists() && ext.canRead()) {
                dirsToScan.add(ext to 0)
            }
            if (engine.appFilesDir.exists() && engine.appFilesDir.canRead()) {
                dirsToScan.add(engine.appFilesDir to 0)
            }
        }

        var scannedFiles = 0
        val visited = HashSet<String>()
        while (dirsToScan.isNotEmpty() && scannedFiles < 3_000) {
            val (dir, depth) = dirsToScan.removeFirst()
            val key = normalizeLocalPath(dir.absolutePath)
            if (!visited.add(key)) continue
            val children = folderEntriesMap[key] ?: buildLocalDirectChildren(dir, key)
            for (c in children) {
                addUnique(c)
                scannedFiles++
                if (c.isDirectory && depth < 5 && !c.name.equals("Android", ignoreCase = true)) {
                    dirsToScan.add(File(c.fullPathDisplay) to (depth + 1))
                }
            }
        }

        // 2. Instant Android MediaStore SQL LIKE query (works even before indexing or All Files Access)
        if (query.scope == UltraSearchScope.ALL_STORAGE) {
            val likeToken = queryMatcher.extractPrimaryLikeToken(query)
            val uri = MediaStore.Files.getContentUri("external")
            val projection = arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_MODIFIED,
                MediaStore.MediaColumns.MIME_TYPE
            )
            val selection = if (likeToken != null) "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?" else null
            val selectionArgs = if (likeToken != null) arrayOf("%$likeToken%") else null
            runCatching {
                context.contentResolver.query(
                    uri,
                    projection,
                    selection,
                    selectionArgs,
                    "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                    val modCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                    val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                    var count = 0
                    while (cursor.moveToNext() && count < 400) {
                        val name = cursor.getString(nameCol) ?: continue
                        val size = cursor.getLong(sizeCol)
                        val id = cursor.getLong(idCol)
                        val mod = cursor.getLong(modCol) * 1000L
                        val mime = cursor.getString(mimeCol) ?: Formatters.guessMimeType(name)
                        val contentUri = ContentUris.withAppendedId(uri, id).toString()
                        val nameLower = name.lowercase(Locale.ROOT)
                        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                        addUnique(
                            IndexedFileEntry(
                                name = name,
                                nameLower = nameLower,
                                extension = ext,
                                parentPath = MEDIASTORE_FOLDER_KEY,
                                fullPathDisplay = "MediaStore/$name",
                                fullPathLower = "mediastore/$nameLower",
                                isDirectory = false,
                                sizeBytes = size,
                                lastModified = mod,
                                isHidden = name.startsWith("."),
                                mimeType = mime,
                                iconType = Formatters.classifyFileIcon(name, false, mime),
                                nodeRef = NodeRef.MediaItem(contentUri, name, size, mod, mime)
                            )
                        )
                        count++
                    }
                }
            }
        }

        return collected
    }

    private fun sliceEntriesForScope(root: NodeRef): List<IndexedFileEntry> {
        return when (root) {
            is NodeRef.LocalFile -> {
                val f = File(root.path)
                val targetPath = if (f.exists() && !f.isDirectory) f.parent.orEmpty() else root.path
                val key = normalizeLocalPath(targetPath)
                val prefix = childPrefixOf(key)
                val result = ArrayList<IndexedFileEntry>(256)
                val seenIds = HashSet<String>()
                folderEntriesMap.forEach { (parentKey, list) ->
                    if (parentKey == key || parentKey.startsWith(prefix)) {
                        for (item in list) {
                            if (seenIds.add(item.nodeRef.stableId)) result.add(item)
                        }
                    }
                }
                result
            }
            is NodeRef.SafDoc -> {
                val rootKey = safFolderKey(root.treeUri, root.documentId)
                val result = ArrayList<IndexedFileEntry>(256)
                val seenIds = HashSet<String>()
                val queue = ArrayDeque<String>()
                queue.add(rootKey)
                val visited = HashSet<String>()
                while (queue.isNotEmpty()) {
                    val cur = queue.removeFirst()
                    if (!visited.add(cur)) continue
                    val list = folderEntriesMap[cur] ?: continue
                    for (item in list) {
                        if (seenIds.add(item.nodeRef.stableId)) result.add(item)
                        val childSaf = item.nodeRef as? NodeRef.SafDoc
                        if (childSaf != null && childSaf.isDirectory) {
                            queue.add(safFolderKey(childSaf.treeUri, childSaf.documentId))
                        }
                    }
                }
                result
            }
            else -> _liveEntries.value
        }
    }

    private fun buildFlatSnapshot(): List<IndexedFileEntry> {
        val maxCap = LargeStorageCache.maxSearchSnapshotEntries
        return try {
            var estimated = 0
            folderEntriesMap.values.forEach { estimated += it.size }
            val targetCapacity = estimated.coerceAtMost(maxCap)
            val flat = ArrayList<IndexedFileEntry>(targetCapacity)
            val seenIds = HashSet<String>(targetCapacity)
            for (list in folderEntriesMap.values) {
                for (entry in list) {
                    if (flat.size >= maxCap) {
                        isRamSnapshotCapped = true
                        return flat
                    }
                    if (seenIds.add(entry.nodeRef.stableId)) {
                        flat.add(entry)
                    }
                }
            }
            flat
        } catch (_: OutOfMemoryError) {
            isRamSnapshotCapped = true
            LargeStorageCache.clearAllMemory()
            emptyList()
        }
    }

    private fun publishCurrentSnapshot(scopeLabel: String, isPersisted: Boolean) {
        val snapshot = buildFlatSnapshot()
        _liveEntries.value = snapshot
        val folders = snapshot.count { it.isDirectory }
        _indexStats.value = _indexStats.value.copy(
            totalIndexed = snapshot.size,
            folderCount = folders,
            fileCount = snapshot.size - folders,
            scopeLabel = scopeLabel,
            isPersistedCache = isPersisted,
            cachedFolderCount = folderMetaMap.size
        )
    }

    private fun normalizeLocalPath(path: String): String {
        val trimmed = path.trimEnd('/')
        return trimmed.ifEmpty { "/" }
    }

    private fun childPrefixOf(cleanPath: String): String {
        return if (cleanPath == "/") "/" else "$cleanPath/"
    }

    private fun safFolderKey(treeUri: String, docId: String): String = "saf:$treeUri:$docId"

    private fun folderKeyForNodeRef(ref: NodeRef): String? = when (ref) {
        is NodeRef.LocalFile -> {
            val f = File(ref.path)
            val target = if (f.exists() && !f.isDirectory) f.parent.orEmpty() else ref.path
            normalizeLocalPath(target)
        }
        is NodeRef.SafDoc -> safFolderKey(ref.treeUri, ref.documentId)
        else -> null
    }

    private fun normalizeFolderKeyForEntry(entry: IndexedFileEntry): String {
        return when (entry.nodeRef) {
            is NodeRef.LocalFile -> normalizeLocalPath(entry.parentPath)
            is NodeRef.MediaItem -> MEDIASTORE_FOLDER_KEY
            else -> entry.parentPath
        }
    }

    private fun folderWalkPriority(folderName: String): Int {
        val lower = folderName.lowercase(Locale.ROOT)
        return when {
            lower in PRIORITY_USER_FOLDERS -> 0
            lower == "android" -> 3
            folderName.startsWith(".") -> 2
            else -> 1
        }
    }
}
