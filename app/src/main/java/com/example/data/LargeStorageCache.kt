package com.example.data

import android.content.Context
import com.example.model.DiskMapNode
import com.example.model.NodeIconType
import com.example.model.NodeRef
import com.example.model.TreeNodeItem
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong

/**
 * High-capacity, memory-aware multi-tier cache engineered for storages with very large file counts
 * (tens to hundreds of thousands of files).
 *
 * Tiers:
 * 1. Large heap-scaled RAM LRU cache for directory listings (validated in O(1) via dir mtime / TTL).
 * 2. Persistent disk snapshot cache in durable app-private storage (noBackupFilesDir) for browsed
 *    and massive folders (>= 40 items) so directory listings survive app closes & restarts.
 * 3. Archive Table-of-Contents (TOC) RAM cache for .zip / .apk / .rar / .7z archives.
 * 4. DiskMap analysis RAM cache.
 * 5. Audio metadata sort-key RAM cache & directory child-count RAM cache.
 */
object LargeStorageCache {

    /**
     * Thread-safe, weighted LRU cache implemented in pure Kotlin/JVM so it has zero Android stub
     * overhead and can be stress-tested directly in JVM unit tests as well as on Android devices.
     */
    private class WeightedLruCache<K : Any, V : Any>(
        private val maxSize: Int,
        private val weightOf: (K, V) -> Int = { _, _ -> 1 }
    ) {
        private val map = LinkedHashMap<K, V>(64, 0.75f, true)
        private var currentSize = 0

        @Synchronized
        fun get(key: K): V? = map[key]

        @Synchronized
        fun put(key: K, value: V): V? {
            val weight = weightOf(key, value).coerceAtLeast(1)
            val prev = map.put(key, value)
            if (prev != null) {
                currentSize -= weightOf(key, prev).coerceAtLeast(1)
            }
            currentSize += weight
            trimToSizeLocked(maxSize)
            return prev
        }

        @Synchronized
        fun remove(key: K): V? {
            val prev = map.remove(key)
            if (prev != null) {
                currentSize -= weightOf(key, prev).coerceAtLeast(1)
                if (currentSize < 0) currentSize = 0
            }
            return prev
        }

        @Synchronized
        fun trimToSize(targetSize: Int) {
            trimToSizeLocked(targetSize.coerceAtLeast(0))
        }

        private fun trimToSizeLocked(targetSize: Int) {
            val iter = map.entries.iterator()
            while (currentSize > targetSize && iter.hasNext()) {
                val eldest = iter.next()
                iter.remove()
                currentSize -= weightOf(eldest.key, eldest.value).coerceAtLeast(1)
            }
            if (map.isEmpty() || currentSize < 0) currentSize = 0
        }

        @Synchronized
        fun evictAll() {
            map.clear()
            currentSize = 0
        }

        @Synchronized
        fun size(): Int = currentSize

        @Synchronized
        fun entryCount(): Int = map.size

        @Synchronized
        fun snapshot(): Map<K, V> = LinkedHashMap(map)
    }

    data class CachedDirListing(
        val cacheKey: String,
        val dirPath: String,
        val dirLastModified: Long,
        val cachedAtMs: Long,
        val items: List<TreeNodeItem>
    )

    data class CachedDiskMap(
        val rootPath: String,
        val dirLastModified: Long,
        val cachedAtMs: Long,
        val rootNode: DiskMapNode
    )

    data class CachedChildCount(
        val dirLastModified: Long,
        val count: Int,
        val isApproximatePlus: Boolean
    )

    data class CacheStats(
        val cachedFolders: Int,
        val cachedDirEntries: Int,
        val maxDirEntriesBudget: Int,
        val cachedArchiveEntries: Int,
        val diskSnapshotsCount: Int,
        val hits: Long,
        val misses: Long
    )

    private const val DISK_SNAPSHOT_MAGIC = 0x58504C44 // "XPLD"
    private const val DISK_SNAPSHOT_VERSION = 1
    private const val DISK_SPILL_MIN_ITEMS = 40
    private const val MAX_DISK_CACHE_BYTES = 96L * 1024L * 1024L // 96 MB persistent disk cache
    private const val SAF_TTL_MS = 20_000L
    private const val DISK_MAP_TTL_MS = 90_000L

    // ComponentCallbacks2 trim level constants kept inline for JVM testability
    private const val TRIM_LEVEL_RUNNING_LOW = 10
    private const val TRIM_LEVEL_RUNNING_CRITICAL = 15
    private const val TRIM_LEVEL_MODERATE = 60
    private const val TRIM_LEVEL_COMPLETE = 80

    private val heapMaxMb: Long = (Runtime.getRuntime().maxMemory() / (1024L * 1024L)).coerceAtLeast(64L)

    /**
     * Scales directory entry capacity dynamically with available JVM heap.
     * On a 512 MB largeHeap device: ~220,000 cached TreeNodeItem entries across folders.
     * On a 256 MB device: ~110,000 cached entries.
     * On a 128 MB device: ~55,000 cached entries.
     */
    val maxDirEntriesCapacity: Int = ((heapMaxMb * 430L).coerceIn(40_000L, 350_000L)).toInt()

    /**
     * Scales archive TOC cache capacity dynamically with available heap (up to 200,000 entries).
     */
    val maxArchiveEntriesCapacity: Int = ((heapMaxMb * 260L).coerceIn(25_000L, 200_000L)).toInt()

    /**
     * Maximum in-memory entries recommended for the global search flat snapshot before
     * spilling additional search matches to direct Room SQLite queries.
     */
    val maxSearchSnapshotEntries: Int = ((heapMaxMb * 500L).coerceIn(60_000L, 350_000L)).toInt()

    private val dirListingCache = WeightedLruCache<String, CachedDirListing>(maxDirEntriesCapacity) { _, value ->
        value.items.size.coerceAtLeast(1)
    }

    private val archiveTocCache = WeightedLruCache<String, List<ZipNodeEntry>>(maxArchiveEntriesCapacity) { _, value ->
        value.size.coerceAtLeast(1)
    }

    private val diskMapCache = WeightedLruCache<String, CachedDiskMap>(24)
    private val audioSortKeyCache = WeightedLruCache<String, String>(16_000)
    private val childCountCache = WeightedLruCache<String, CachedChildCount>(32_000)

    private val hitCount = AtomicLong(0L)
    private val missCount = AtomicLong(0L)

    @Volatile
    private var diskCacheDir: File? = null

    private val diskLock = Any()

    fun init(cacheRootDir: File) {
        val dir = File(cacheRootDir, "large_dir_cache")
        if (!dir.exists()) {
            runCatching { dir.mkdirs() }
        }
        diskCacheDir = dir
    }

    /**
     * Initializes persistent disk snapshot storage in durable app-private storage
     * (`noBackupFilesDir`, falling back to `filesDir`) so cached directory snapshots survive
     * app restarts and are never auto-purged by Android's volatile `cacheDir` cleaner.
     */
    fun initPersistent(context: Context) {
        val appCtx = context.applicationContext
        val durableParent = runCatching { appCtx.noBackupFilesDir }.getOrNull() ?: appCtx.filesDir
        val persistentRoot = File(durableParent, "xplorer_persistent_cache")
        init(persistentRoot)
        // Clean up any legacy volatile cacheDir spillover files once migrated
        runCatching {
            val legacyDir = File(appCtx.cacheDir, "large_dir_cache")
            if (legacyDir.exists() && legacyDir.absolutePath != diskCacheDir?.absolutePath) {
                legacyDir.deleteRecursively()
            }
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Directory Listing Cache (Local + SAF)
    // ──────────────────────────────────────────────────────────────────────────

    fun localDirCacheKey(
        dirPath: String,
        showHidden: Boolean,
        openApkAsZip: Boolean,
        showFolderDetails: Boolean,
        showMediaDetails: Boolean,
        hasAllFilesAccess: Boolean = false
    ): String = "loc|$dirPath|h=${if (showHidden) 1 else 0}|a=${if (openApkAsZip) 1 else 0}|fd=${if (showFolderDetails) 1 else 0}|md=${if (showMediaDetails) 1 else 0}|af=${if (hasAllFilesAccess) 1 else 0}"

    fun safDirCacheKey(
        treeUri: String,
        documentId: String,
        showHidden: Boolean,
        openApkAsZip: Boolean,
        showFolderDetails: Boolean
    ): String = "saf|$treeUri|$documentId|h=${if (showHidden) 1 else 0}|a=${if (openApkAsZip) 1 else 0}|fd=${if (showFolderDetails) 1 else 0}"

    fun getLocalDirListing(
        cacheKey: String,
        currentDirMtime: Long
    ): List<TreeNodeItem>? {
        val ram = dirListingCache.get(cacheKey)
        if (ram != null) {
            if (ram.dirLastModified == currentDirMtime && currentDirMtime > 0L) {
                hitCount.incrementAndGet()
                return ram.items
            } else {
                dirListingCache.remove(cacheKey)
            }
        }
        // Tier 2: Check persistent disk snapshot for very large folders
        val diskItems = readLocalDiskSnapshot(cacheKey, currentDirMtime)
        if (diskItems != null) {
            hitCount.incrementAndGet()
            // Promote back to Tier 1 RAM cache
            if (diskItems.size <= maxDirEntriesCapacity) {
                dirListingCache.put(
                    cacheKey,
                    CachedDirListing(
                        cacheKey = cacheKey,
                        dirPath = extractDirPathFromLocalKey(cacheKey),
                        dirLastModified = currentDirMtime,
                        cachedAtMs = System.currentTimeMillis(),
                        items = diskItems
                    )
                )
            }
            return diskItems
        }
        missCount.incrementAndGet()
        return null
    }

    fun putLocalDirListing(
        cacheKey: String,
        dirPath: String,
        dirLastModified: Long,
        items: List<TreeNodeItem>
    ) {
        if (dirLastModified <= 0L) return
        if (items.size <= maxDirEntriesCapacity) {
            dirListingCache.put(
                cacheKey,
                CachedDirListing(
                    cacheKey = cacheKey,
                    dirPath = dirPath,
                    dirLastModified = dirLastModified,
                    cachedAtMs = System.currentTimeMillis(),
                    items = items
                )
            )
        }
        if (items.size >= DISK_SPILL_MIN_ITEMS) {
            writeLocalDiskSnapshot(cacheKey, dirLastModified, items)
        }
    }

    fun getSafDirListing(cacheKey: String): List<TreeNodeItem>? {
        val ram = dirListingCache.get(cacheKey)
        if (ram != null) {
            val age = System.currentTimeMillis() - ram.cachedAtMs
            if (age in 0L..SAF_TTL_MS) {
                hitCount.incrementAndGet()
                return ram.items
            }
            dirListingCache.remove(cacheKey)
        }
        missCount.incrementAndGet()
        return null
    }

    fun putSafDirListing(cacheKey: String, dirKeyPath: String, items: List<TreeNodeItem>) {
        if (items.size <= maxDirEntriesCapacity) {
            dirListingCache.put(
                cacheKey,
                CachedDirListing(
                    cacheKey = cacheKey,
                    dirPath = dirKeyPath,
                    dirLastModified = 0L,
                    cachedAtMs = System.currentTimeMillis(),
                    items = items
                )
            )
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Archive TOC Cache (.zip / .apk / .rar / .7z)
    // ──────────────────────────────────────────────────────────────────────────

    fun archiveKey(format: String, file: File): String =
        "$format|${file.absolutePath}|${file.lastModified()}|${file.length()}"

    fun getArchiveToc(key: String): List<ZipNodeEntry>? {
        val hit = archiveTocCache.get(key)
        if (hit != null) {
            hitCount.incrementAndGet()
            return hit
        }
        missCount.incrementAndGet()
        return null
    }

    fun putArchiveToc(key: String, entries: List<ZipNodeEntry>) {
        if (entries.isNotEmpty() && entries.size <= maxArchiveEntriesCapacity) {
            archiveTocCache.put(key, entries)
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // DiskMap Cache
    // ──────────────────────────────────────────────────────────────────────────

    fun getDiskMap(rootPath: String, dirMtime: Long): DiskMapNode? {
        val cached = diskMapCache.get(rootPath) ?: return null
        val age = System.currentTimeMillis() - cached.cachedAtMs
        if (cached.dirLastModified == dirMtime && age in 0L..DISK_MAP_TTL_MS) {
            hitCount.incrementAndGet()
            return cached.rootNode
        }
        diskMapCache.remove(rootPath)
        return null
    }

    fun putDiskMap(rootPath: String, dirMtime: Long, node: DiskMapNode) {
        diskMapCache.put(
            rootPath,
            CachedDiskMap(
                rootPath = rootPath,
                dirLastModified = dirMtime,
                cachedAtMs = System.currentTimeMillis(),
                rootNode = node
            )
        )
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Audio Metadata & Child Count Caches
    // ──────────────────────────────────────────────────────────────────────────

    fun getAudioSortKey(path: String, mtime: Long, size: Long): String? =
        audioSortKeyCache.get("$path|$mtime|$size")

    fun putAudioSortKey(path: String, mtime: Long, size: Long, sortKey: String) {
        audioSortKeyCache.put("$path|$mtime|$size", sortKey)
    }

    fun getChildCount(dirPath: String, dirMtime: Long): CachedChildCount? {
        if (dirMtime <= 0L) return null
        val cached = childCountCache.get(dirPath) ?: return null
        return if (cached.dirLastModified == dirMtime) cached else {
            childCountCache.remove(dirPath)
            null
        }
    }

    fun putChildCount(dirPath: String, dirMtime: Long, count: Int, isApproximatePlus: Boolean) {
        if (dirMtime <= 0L) return
        childCountCache.put(dirPath, CachedChildCount(dirMtime, count, isApproximatePlus))
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Surgical & Global Invalidation
    // ──────────────────────────────────────────────────────────────────────────

    fun invalidateDirectory(dirPath: String) {
        val norm = dirPath.trimEnd('/')
        val parent = norm.substringBeforeLast('/', "")
        val snap = dirListingCache.snapshot()
        for ((k, v) in snap) {
            val vNorm = v.dirPath.trimEnd('/')
            if (vNorm == norm || (parent.isNotEmpty() && vNorm == parent)) {
                dirListingCache.remove(k)
                deleteDiskSnapshot(k)
            }
        }
        childCountCache.remove(norm)
        if (parent.isNotEmpty()) childCountCache.remove(parent)
        invalidateDiskMapForPath(norm)
    }

    fun invalidateSubtree(pathPrefix: String) {
        val norm = pathPrefix.trimEnd('/')
        if (norm.isEmpty()) {
            clearAllMemory()
            return
        }
        val parent = norm.substringBeforeLast('/', "")
        val snap = dirListingCache.snapshot()
        for ((k, v) in snap) {
            val vNorm = v.dirPath.trimEnd('/')
            if (vNorm == norm || vNorm.startsWith("$norm/") || (parent.isNotEmpty() && vNorm == parent)) {
                dirListingCache.remove(k)
                deleteDiskSnapshot(k)
            }
        }
        val archiveSnap = archiveTocCache.snapshot()
        for (k in archiveSnap.keys) {
            if (k.contains("|$norm")) {
                archiveTocCache.remove(k)
            }
        }
        childCountCache.remove(norm)
        if (parent.isNotEmpty()) childCountCache.remove(parent)
        invalidateDiskMapForPath(norm)
    }

    fun invalidateSafTree(treeUri: String) {
        val snap = dirListingCache.snapshot()
        for ((k, _) in snap) {
            if (k.startsWith("saf|$treeUri|")) {
                dirListingCache.remove(k)
            }
        }
    }

    fun invalidateRef(ref: NodeRef?) {
        when (ref) {
            is NodeRef.LocalFile -> invalidateSubtree(ref.path)
            is NodeRef.SafDoc -> invalidateSafTree(ref.treeUri)
            is NodeRef.ZipArchive -> invalidateRef(ref.archiveRef)
            else -> Unit
        }
    }

    private fun invalidateDiskMapForPath(normPath: String) {
        val snap = diskMapCache.snapshot()
        for (k in snap.keys) {
            val kNorm = k.trimEnd('/')
            if (kNorm == normPath || normPath.startsWith("$kNorm/") || kNorm.startsWith("$normPath/")) {
                diskMapCache.remove(k)
            }
        }
    }

    fun clearAllMemory() {
        dirListingCache.evictAll()
        archiveTocCache.evictAll()
        diskMapCache.evictAll()
        audioSortKeyCache.evictAll()
        childCountCache.evictAll()
    }

    fun clearAll() {
        clearAllMemory()
        val dir = diskCacheDir ?: return
        synchronized(diskLock) {
            dir.listFiles()?.forEach { runCatching { it.delete() } }
        }
    }

    fun onTrimMemory(level: Int) {
        when {
            level >= TRIM_LEVEL_COMPLETE || level == TRIM_LEVEL_RUNNING_CRITICAL -> {
                clearAllMemory()
            }
            level >= TRIM_LEVEL_MODERATE || level >= TRIM_LEVEL_RUNNING_LOW -> {
                dirListingCache.trimToSize(dirListingCache.size() / 2)
                archiveTocCache.trimToSize(archiveTocCache.size() / 2)
                diskMapCache.evictAll()
                audioSortKeyCache.trimToSize(audioSortKeyCache.size() / 2)
                childCountCache.trimToSize(childCountCache.size() / 2)
            }
        }
    }

    fun getStats(): CacheStats {
        val diskCount = diskCacheDir?.listFiles()?.size ?: 0
        return CacheStats(
            cachedFolders = dirListingCache.entryCount(),
            cachedDirEntries = dirListingCache.size(),
            maxDirEntriesBudget = maxDirEntriesCapacity,
            cachedArchiveEntries = archiveTocCache.size(),
            diskSnapshotsCount = diskCount,
            hits = hitCount.get(),
            misses = missCount.get()
        )
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Tier 2 Persistent Binary Disk Snapshot for Massive Folders
    // ──────────────────────────────────────────────────────────────────────────

    private fun extractDirPathFromLocalKey(key: String): String {
        val parts = key.split('|')
        return parts.getOrNull(1).orEmpty()
    }

    private fun snapshotFileFor(cacheKey: String): File? {
        val dir = diskCacheDir ?: return null
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(cacheKey.toByteArray(Charsets.UTF_8))
        val hex = buildString(24) {
            for (i in 0 until 12) {
                append("%02x".format(digest[i]))
            }
        }
        return File(dir, "dir_$hex.bin")
    }

    private fun deleteDiskSnapshot(cacheKey: String) {
        val f = snapshotFileFor(cacheKey) ?: return
        synchronized(diskLock) {
            if (f.exists()) runCatching { f.delete() }
        }
    }

    private fun writeLocalDiskSnapshot(
        cacheKey: String,
        dirLastModified: Long,
        items: List<TreeNodeItem>
    ) {
        val target = snapshotFileFor(cacheKey) ?: return
        val tmp = File(target.parentFile, "${target.name}.tmp")
        synchronized(diskLock) {
            runCatching {
                DataOutputStream(BufferedOutputStream(FileOutputStream(tmp), 65_536)).use { out ->
                    out.writeInt(DISK_SNAPSHOT_MAGIC)
                    out.writeInt(DISK_SNAPSHOT_VERSION)
                    out.writeLong(dirLastModified)
                    out.writeInt(items.size)
                    for (item in items) {
                        val path = (item.nodeRef as? NodeRef.LocalFile)?.path ?: continue
                        out.writeUTF(path)
                        out.writeUTF(item.name)
                        out.writeUTF(item.subtitle)
                        out.writeBoolean(item.isDirectory)
                        out.writeBoolean(item.isArchive)
                        out.writeBoolean(item.isExpandable)
                        out.writeBoolean(item.isHidden)
                        out.writeLong(item.sizeBytes)
                        out.writeLong(item.lastModified)
                        out.writeUTF(item.mimeType)
                        out.writeInt(item.iconType.ordinal)
                        out.writeBoolean(item.canDelete)
                        out.writeBoolean(item.canWriteInside)
                    }
                    out.flush()
                }
                if (target.exists()) target.delete()
                tmp.renameTo(target)
                pruneDiskCacheLocked()
            }.onFailure {
                runCatching { tmp.delete() }
            }
        }
    }

    private fun readLocalDiskSnapshot(
        cacheKey: String,
        expectedDirMtime: Long
    ): List<TreeNodeItem>? {
        if (expectedDirMtime <= 0L) return null
        val file = snapshotFileFor(cacheKey) ?: return null
        if (!file.exists() || !file.canRead()) return null
        synchronized(diskLock) {
            return runCatching {
                DataInputStream(BufferedInputStream(FileInputStream(file), 65_536)).use { inp ->
                    if (inp.readInt() != DISK_SNAPSHOT_MAGIC) return@use null
                    if (inp.readInt() != DISK_SNAPSHOT_VERSION) return@use null
                    val storedMtime = inp.readLong()
                    if (storedMtime != expectedDirMtime) {
                        runCatching { file.delete() }
                        return@use null
                    }
                    val count = inp.readInt()
                    if (count < 0 || count > 500_000) return@use null
                    val iconValues = NodeIconType.entries
                    val result = ArrayList<TreeNodeItem>(count)
                    for (i in 0 until count) {
                        val path = inp.readUTF()
                        val name = inp.readUTF()
                        val subtitle = inp.readUTF()
                        val isDir = inp.readBoolean()
                        val isArchive = inp.readBoolean()
                        val isExpandable = inp.readBoolean()
                        val isHidden = inp.readBoolean()
                        val sizeBytes = inp.readLong()
                        val lastMod = inp.readLong()
                        val mime = inp.readUTF()
                        val iconOrdinal = inp.readInt()
                        val canDelete = inp.readBoolean()
                        val canWriteInside = inp.readBoolean()
                        val ref = NodeRef.LocalFile(path)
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
                                isExpandable = isExpandable,
                                isExpanded = false,
                                isSelected = false,
                                isHidden = isHidden,
                                sizeBytes = sizeBytes,
                                lastModified = lastMod,
                                mimeType = mime,
                                iconType = iconValues.getOrElse(iconOrdinal) { NodeIconType.BINARY },
                                nodeRef = ref,
                                canDelete = canDelete,
                                canWriteInside = canWriteInside
                            )
                        )
                    }
                    // Touch mtime for LRU ordering
                    runCatching { file.setLastModified(System.currentTimeMillis()) }
                    result
                }
            }.getOrNull()
        }
    }

    private fun pruneDiskCacheLocked() {
        val dir = diskCacheDir ?: return
        val files = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".bin") } ?: return
        var totalBytes = files.sumOf { it.length() }
        if (totalBytes <= MAX_DISK_CACHE_BYTES) return
        val sortedOldestFirst = files.sortedBy { it.lastModified() }
        for (f in sortedOldestFirst) {
            if (totalBytes <= (MAX_DISK_CACHE_BYTES * 3L) / 4L) break
            val len = f.length()
            if (runCatching { f.delete() }.getOrDefault(false)) {
                totalBytes -= len
            }
        }
    }
}
