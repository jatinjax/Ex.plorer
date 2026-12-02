package com.example.data.index

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.model.IndexedFileEntry
import com.example.model.NodeIconType
import com.example.model.NodeRef
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "indexed_storage_entries",
    indices = [
        Index(value = ["nameLower"]),
        Index(value = ["extension"]),
        Index(value = ["parentPath"]),
        Index(value = ["fullPathLower"]),
        Index(value = ["isDirectory"])
    ]
)
data class IndexedFileEntity(
    @PrimaryKey val stableId: String,
    val name: String,
    val nameLower: String,
    val extension: String,
    val parentPath: String,
    val fullPathDisplay: String,
    val fullPathLower: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
    val isHidden: Boolean,
    val mimeType: String,
    val iconTypeName: String,
    val refType: String, // LOCAL, SAF, MEDIA
    val refPrimary: String, // local path, treeUri, or contentUri
    val refSecondary: String = "", // documentId for SAF
    val indexedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "indexed_folder_cache",
    indices = [
        Index(value = ["indexedAt"]),
        Index(value = ["complete"]),
        Index(value = ["indexedWithAllFiles"])
    ]
)
data class IndexedFolderEntity(
    @PrimaryKey val folderKey: String, // absolute local folder path, "saf:<treeUri>:<docId>", or "MediaStore"
    val lastModified: Long,            // directory's File.lastModified() when indexed
    val directChildCount: Int,         // number of direct children persisted for this folder
    val indexedAt: Long,
    val complete: Boolean = true,
    val indexedWithAllFiles: Boolean = true
)

@Entity(tableName = "index_sync_state")
data class IndexSyncStateEntity(
    @PrimaryKey val id: Int = 1,
    val fullScanCompleted: Boolean = false,
    val lastCompletedAt: Long = 0L,
    val indexedWithAllFiles: Boolean = false,
    val linkedSafSignature: String = ""
)

data class StorageIndexCountSummary(
    val totalCount: Int = 0,
    val folderCount: Int = 0,
    val fileCount: Int = 0,
    val lastIndexedAt: Long = 0L
)

data class FolderCacheBatch(
    val parentPath: String,
    val children: List<IndexedFileEntity>,
    val folderMeta: IndexedFolderEntity
)

@Dao
interface StorageIndexDao {
    @Query("SELECT COUNT(*) FROM indexed_storage_entries")
    fun observeTotalCount(): Flow<Int>

    @Query(
        """
        SELECT 
            COUNT(*) AS totalCount,
            COALESCE(SUM(CASE WHEN isDirectory = 1 THEN 1 ELSE 0 END), 0) AS folderCount,
            COALESCE(SUM(CASE WHEN isDirectory = 0 THEN 1 ELSE 0 END), 0) AS fileCount,
            COALESCE(MAX(indexedAt), 0) AS lastIndexedAt
        FROM indexed_storage_entries
        """
    )
    fun observeSummary(): Flow<StorageIndexCountSummary>

    @Query("SELECT * FROM indexed_storage_entries")
    suspend fun getAllEntries(): List<IndexedFileEntity>

    @Query(
        """
        SELECT * FROM indexed_storage_entries
        WHERE stableId > :lastStableId
        ORDER BY stableId ASC
        LIMIT :limit
        """
    )
    suspend fun getEntriesAfter(lastStableId: String, limit: Int): List<IndexedFileEntity>

    @Query("SELECT * FROM indexed_storage_entries WHERE parentPath = :parentPath")
    suspend fun getEntriesByParent(parentPath: String): List<IndexedFileEntity>

    @Query("SELECT fullPathDisplay FROM indexed_storage_entries WHERE parentPath = :parentPath AND isDirectory = 1")
    suspend fun getChildDirectoryPaths(parentPath: String): List<String>

    @Query(
        """
        SELECT * FROM indexed_storage_entries
        WHERE parentPath = :exactPath OR parentPath LIKE :prefixLike ESCAPE '\'
        LIMIT :limit
        """
    )
    suspend fun getEntriesUnderPath(exactPath: String, prefixLike: String, limit: Int = 25000): List<IndexedFileEntity>

    @Query(
        """
        SELECT * FROM indexed_storage_entries
        WHERE nameLower LIKE :likePattern ESCAPE '\' OR fullPathLower LIKE :likePattern ESCAPE '\'
        ORDER BY isDirectory DESC, nameLower ASC
        LIMIT :limit
        """
    )
    suspend fun searchQuick(likePattern: String, limit: Int = 500): List<IndexedFileEntity>

    @Query(
        """
        SELECT * FROM indexed_storage_entries
        WHERE (parentPath = :exactPath OR parentPath LIKE :prefixLike ESCAPE '\')
          AND (nameLower LIKE :likePattern ESCAPE '\' OR fullPathLower LIKE :likePattern ESCAPE '\')
        ORDER BY isDirectory DESC, nameLower ASC
        LIMIT :limit
        """
    )
    suspend fun searchQuickUnderPath(
        likePattern: String,
        exactPath: String,
        prefixLike: String,
        limit: Int = 500
    ): List<IndexedFileEntity>

    @Query("SELECT COUNT(*) FROM indexed_storage_entries")
    suspend fun getCount(): Int

    @Query("SELECT COALESCE(MAX(indexedAt), 0) FROM indexed_storage_entries")
    suspend fun getLastIndexedAt(): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBatch(items: List<IndexedFileEntity>)

    @Query("DELETE FROM indexed_storage_entries")
    suspend fun clearAll()

    @Query("DELETE FROM indexed_storage_entries WHERE stableId = :stableId")
    suspend fun deleteByStableId(stableId: String)

    @Query("DELETE FROM indexed_storage_entries WHERE parentPath = :parentPath")
    suspend fun deleteEntriesByParent(parentPath: String)

    @Query(
        """
        DELETE FROM indexed_storage_entries
        WHERE stableId = :exactStableId
           OR parentPath = :exactPath
           OR parentPath LIKE :prefixLike ESCAPE '\'
           OR fullPathDisplay = :exactPath
           OR fullPathDisplay LIKE :prefixLike ESCAPE '\'
        """
    )
    suspend fun deleteEntriesSubtree(exactStableId: String, exactPath: String, prefixLike: String)

    // ==================== PER-FOLDER CACHE TABLE ====================

    @Query("SELECT * FROM indexed_folder_cache")
    suspend fun getAllFolderCache(): List<IndexedFolderEntity>

    @Query(
        """
        SELECT * FROM indexed_folder_cache
        WHERE folderKey > :lastKey
        ORDER BY folderKey ASC
        LIMIT :limit
        """
    )
    suspend fun getFolderCacheAfter(lastKey: String, limit: Int): List<IndexedFolderEntity>

    @Query("SELECT * FROM indexed_folder_cache WHERE folderKey = :folderKey LIMIT 1")
    suspend fun getFolderCache(folderKey: String): IndexedFolderEntity?

    @Query("SELECT COUNT(*) FROM indexed_folder_cache WHERE complete = 1")
    suspend fun getCachedFolderCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFolderCache(folder: IndexedFolderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFolderCacheBatch(folders: List<IndexedFolderEntity>)

    @Query("DELETE FROM indexed_folder_cache WHERE folderKey = :folderKey")
    suspend fun deleteFolderCache(folderKey: String)

    @Query("DELETE FROM indexed_folder_cache WHERE folderKey = :exactPath OR folderKey LIKE :prefixLike ESCAPE '\\'")
    suspend fun deleteFolderCacheSubtree(exactPath: String, prefixLike: String)

    @Query("DELETE FROM indexed_folder_cache")
    suspend fun clearAllFolderCache()

    // ==================== SCAN SYNC STATE ====================

    @Query("SELECT * FROM index_sync_state WHERE id = 1 LIMIT 1")
    suspend fun getSyncState(): IndexSyncStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncState(state: IndexSyncStateEntity)

    @Query("DELETE FROM index_sync_state")
    suspend fun clearSyncState()

    // ==================== ATOMIC TRANSACTIONS ====================

    @Transaction
    suspend fun replaceAllEntries(items: List<IndexedFileEntity>) {
        clearAll()
        items.chunked(1000).forEach { chunk ->
            insertBatch(chunk)
        }
    }

    @Transaction
    suspend fun applyFolderCacheBatches(
        batches: List<FolderCacheBatch>,
        deletedParentPaths: List<String> = emptyList()
    ) {
        for (deleted in deletedParentPaths) {
            deleteEntriesByParent(deleted)
            deleteFolderCache(deleted)
        }
        for (batch in batches) {
            deleteEntriesByParent(batch.parentPath)
            if (batch.children.isNotEmpty()) {
                batch.children.chunked(1000).forEach { chunk ->
                    insertBatch(chunk)
                }
            }
            upsertFolderCache(batch.folderMeta)
        }
    }

    @Transaction
    suspend fun removeSubtreeAtomic(exactStableId: String, exactPath: String, prefixLike: String) {
        deleteEntriesSubtree(exactStableId, exactPath, prefixLike)
        deleteFolderCacheSubtree(exactPath, prefixLike)
    }

    @Transaction
    suspend fun clearEverything() {
        clearAll()
        clearAllFolderCache()
        clearSyncState()
    }
}

@Database(
    entities = [IndexedFileEntity::class, IndexedFolderEntity::class, IndexSyncStateEntity::class],
    version = 3,
    exportSchema = false
)
abstract class StorageIndexDatabase : RoomDatabase() {
    abstract fun storageIndexDao(): StorageIndexDao

    companion object {
        @Volatile
        private var INSTANCE: StorageIndexDatabase? = null

        fun getInstance(context: Context): StorageIndexDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    StorageIndexDatabase::class.java,
                    "xplorer_storage_index.db"
                )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .addCallback(object : Callback() {
                        override fun onOpen(db: SupportSQLiteDatabase) {
                            super.onOpen(db)
                            // Expand SQLite page cache to 16 MB and use RAM temp store for large storages
                            runCatching {
                                db.execSQL("PRAGMA cache_size = -16384")
                                db.execSQL("PRAGMA temp_store = MEMORY")
                                db.execSQL("PRAGMA synchronous = NORMAL")
                            }
                        }
                    })
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

class StorageIndexRepository(private val dao: StorageIndexDao) {
    val totalCountFlow: Flow<Int> = dao.observeTotalCount()
    val summaryFlow: Flow<StorageIndexCountSummary> = dao.observeSummary()

    suspend fun getCount(): Int = runCatching { dao.getCount() }.getOrDefault(0)

    suspend fun getCachedFolderCount(): Int = runCatching { dao.getCachedFolderCount() }.getOrDefault(0)

    suspend fun getLastIndexedAt(): Long = runCatching { dao.getLastIndexedAt() }.getOrDefault(0L)

    suspend fun getSyncState(): IndexSyncStateEntity? = runCatching { dao.getSyncState() }.getOrNull()

    suspend fun updateSyncState(state: IndexSyncStateEntity) {
        runCatching { dao.upsertSyncState(state) }
    }

    /**
     * Loads indexed entries safely via keyset pagination to avoid Android SQLite CursorWindow
     * allocation crashes and OutOfMemoryError on storages with 100,000+ files.
     */
    suspend fun loadAllEntries(maxEntries: Int = Int.MAX_VALUE, pageSize: Int = 4000): List<IndexedFileEntry> =
        try {
            val out = ArrayList<IndexedFileEntry>()
            var lastId = ""
            while (out.size < maxEntries) {
                val toFetch = minOf(pageSize, maxEntries - out.size)
                val page = dao.getEntriesAfter(lastId, toFetch)
                if (page.isEmpty()) break
                for (entity in page) {
                    entity.toDomainOrNull()?.let { out.add(it) }
                }
                lastId = page.last().stableId
                if (page.size < toFetch) break
            }
            out
        } catch (_: OutOfMemoryError) {
            emptyList()
        } catch (_: Throwable) {
            emptyList()
        }

    /**
     * Streams indexed entries page-by-page without ever holding a duplicate list in RAM.
     * Returns total entries streamed.
     */
    suspend fun streamEntriesChunked(
        maxEntries: Int,
        pageSize: Int = 4000,
        onPage: (List<IndexedFileEntry>) -> Unit
    ): Int {
        var total = 0
        var lastId = ""
        return try {
            while (total < maxEntries) {
                val toFetch = minOf(pageSize, maxEntries - total)
                val page = dao.getEntriesAfter(lastId, toFetch)
                if (page.isEmpty()) break
                val domain = ArrayList<IndexedFileEntry>(page.size)
                for (entity in page) {
                    entity.toDomainOrNull()?.let { domain.add(it) }
                }
                if (domain.isNotEmpty()) {
                    onPage(domain)
                    total += domain.size
                }
                lastId = page.last().stableId
                if (page.size < toFetch) break
            }
            total
        } catch (_: OutOfMemoryError) {
            total
        } catch (_: Throwable) {
            total
        }
    }

    suspend fun loadAllFolderCache(pageSize: Int = 4000): Map<String, IndexedFolderEntity> = try {
        val out = HashMap<String, IndexedFolderEntity>()
        var lastKey = ""
        while (true) {
            val page = dao.getFolderCacheAfter(lastKey, pageSize)
            if (page.isEmpty()) break
            for (folder in page) {
                out[folder.folderKey] = folder
            }
            lastKey = page.last().folderKey
            if (page.size < pageSize) break
        }
        out
    } catch (_: OutOfMemoryError) {
        emptyMap()
    } catch (_: Throwable) {
        emptyMap()
    }

    suspend fun loadEntriesUnderPath(folderPath: String, limit: Int = 25000): List<IndexedFileEntry> = runCatching {
        val clean = normalizePath(folderPath)
        dao.getEntriesUnderPath(clean, buildChildPrefixLike(clean), limit).mapNotNull { it.toDomainOrNull() }
    }.getOrDefault(emptyList())

    suspend fun getChildDirectoryPaths(parentPath: String): List<String> = runCatching {
        dao.getChildDirectoryPaths(normalizePath(parentPath))
    }.getOrDefault(emptyList())

    suspend fun quickSearchRoom(queryLower: String, limit: Int = 600): List<IndexedFileEntry> = runCatching {
        val q = queryLower.trim()
        if (q.isEmpty()) return@runCatching emptyList()
        val escaped = escapeLike(q)
        dao.searchQuick("%$escaped%", limit).mapNotNull { it.toDomainOrNull() }
    }.getOrDefault(emptyList())

    suspend fun quickSearchRoomUnderPath(
        queryLower: String,
        folderPath: String,
        limit: Int = 600
    ): List<IndexedFileEntry> = runCatching {
        val q = queryLower.trim()
        if (q.isEmpty()) return@runCatching emptyList()
        val clean = normalizePath(folderPath)
        val escaped = escapeLike(q)
        dao.searchQuickUnderPath("%$escaped%", clean, buildChildPrefixLike(clean), limit)
            .mapNotNull { it.toDomainOrNull() }
    }.getOrDefault(emptyList())

    suspend fun saveFullIndex(entries: List<IndexedFileEntry>, timestampMs: Long = System.currentTimeMillis()) {
        runCatching {
            val entities = entries.mapNotNull { it.toEntityOrNull(timestampMs) }
            dao.replaceAllEntries(entities)
        }
    }

    suspend fun commitFolderBatches(
        updates: List<Pair<IndexedFolderEntity, List<IndexedFileEntry>>>,
        deletedParentPaths: List<String> = emptyList(),
        timestampMs: Long = System.currentTimeMillis()
    ) {
        if (updates.isEmpty() && deletedParentPaths.isEmpty()) return
        runCatching {
            val batches = updates.map { (meta, children) ->
                FolderCacheBatch(
                    parentPath = meta.folderKey,
                    children = children.mapNotNull { it.toEntityOrNull(timestampMs) },
                    folderMeta = meta
                )
            }
            // Apply in manageable transactions to keep SQLite WAL latency bounded
            deletedParentPaths.chunked(200).forEach { delChunk ->
                dao.applyFolderCacheBatches(emptyList(), delChunk)
            }
            batches.chunked(100).forEach { batchChunk ->
                dao.applyFolderCacheBatches(batchChunk, emptyList())
            }
        }
    }

    suspend fun replaceSingleFolder(
        folderMeta: IndexedFolderEntity,
        children: List<IndexedFileEntry>,
        timestampMs: Long = System.currentTimeMillis()
    ) {
        commitFolderBatches(listOf(folderMeta to children), emptyList(), timestampMs)
    }

    suspend fun upsertEntries(
        entries: List<IndexedFileEntry>,
        timestampMs: Long = System.currentTimeMillis()
    ) {
        if (entries.isEmpty()) return
        runCatching {
            val entities = entries.mapNotNull { it.toEntityOrNull(timestampMs) }
            entities.chunked(500).forEach { chunk ->
                dao.insertBatch(chunk)
            }
        }
    }

    suspend fun removeEntry(nodeRef: NodeRef) {
        runCatching { dao.deleteByStableId(nodeRef.stableId) }
    }

    suspend fun removeSubtree(nodeRef: NodeRef) {
        runCatching {
            when (nodeRef) {
                is NodeRef.LocalFile -> {
                    val clean = normalizePath(nodeRef.path)
                    dao.removeSubtreeAtomic(nodeRef.stableId, clean, buildChildPrefixLike(clean))
                }
                is NodeRef.SafDoc -> {
                    val key = "saf:${nodeRef.treeUri}:${nodeRef.documentId}"
                    dao.removeSubtreeAtomic(nodeRef.stableId, key, buildChildPrefixLike(key))
                }
                else -> dao.deleteByStableId(nodeRef.stableId)
            }
        }
    }

    suspend fun clearAll() {
        runCatching { dao.clearEverything() }
    }

    companion object {
        private const val REF_LOCAL = "LOCAL"
        private const val REF_SAF = "SAF"
        private const val REF_MEDIA = "MEDIA"

        private fun normalizePath(path: String): String {
            val trimmed = path.trimEnd('/')
            return trimmed.ifEmpty { "/" }
        }

        internal fun escapeLike(raw: String): String {
            return raw
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_")
        }

        private fun buildChildPrefixLike(cleanPath: String): String {
            val prefix = if (cleanPath == "/") "/" else "$cleanPath/"
            return "${escapeLike(prefix)}%"
        }

        fun IndexedFileEntry.toEntityOrNull(indexedAt: Long): IndexedFileEntity? {
            val (refType, primary, secondary) = when (val ref = nodeRef) {
                is NodeRef.LocalFile -> Triple(REF_LOCAL, ref.path, "")
                is NodeRef.SafDoc -> Triple(REF_SAF, ref.treeUri, ref.documentId)
                is NodeRef.MediaItem -> Triple(REF_MEDIA, ref.contentUri, "")
                else -> return null
            }
            return IndexedFileEntity(
                stableId = nodeRef.stableId,
                name = name,
                nameLower = nameLower,
                extension = extension,
                parentPath = parentPath,
                fullPathDisplay = fullPathDisplay,
                fullPathLower = fullPathLower,
                isDirectory = isDirectory,
                sizeBytes = sizeBytes,
                lastModified = lastModified,
                isHidden = isHidden,
                mimeType = mimeType,
                iconTypeName = iconType.name,
                refType = refType,
                refPrimary = primary,
                refSecondary = secondary,
                indexedAt = indexedAt
            )
        }

        fun IndexedFileEntity.toDomainOrNull(): IndexedFileEntry? {
            val ref = when (refType) {
                REF_LOCAL -> NodeRef.LocalFile(refPrimary)
                REF_SAF -> NodeRef.SafDoc(
                    treeUri = refPrimary,
                    documentId = refSecondary,
                    displayName = name,
                    isDirectory = isDirectory,
                    mimeType = mimeType
                )
                REF_MEDIA -> NodeRef.MediaItem(
                    contentUri = refPrimary,
                    displayName = name,
                    sizeBytes = sizeBytes,
                    lastModified = lastModified,
                    mimeType = mimeType
                )
                else -> return null
            }
            val icon = runCatching { NodeIconType.valueOf(iconTypeName) }.getOrDefault(
                if (isDirectory) NodeIconType.FOLDER else NodeIconType.BINARY
            )
            return IndexedFileEntry(
                name = name,
                nameLower = nameLower,
                extension = extension,
                parentPath = parentPath,
                fullPathDisplay = fullPathDisplay,
                fullPathLower = fullPathLower,
                isDirectory = isDirectory,
                sizeBytes = sizeBytes,
                lastModified = lastModified,
                isHidden = isHidden,
                mimeType = mimeType,
                iconType = icon,
                nodeRef = ref
            )
        }
    }
}
