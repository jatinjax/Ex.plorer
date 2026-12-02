package com.example.model

enum class UltraFileCategory(val label: String) {
    ALL("All"),
    DOCUMENTS("Docs"),
    IMAGES("Images"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    ARCHIVES("Archives"),
    FOLDERS("Folders"),
    APPS("APKs"),
    CODE("Code")
}

enum class UltraSizePreset(val label: String, val minBytes: Long, val maxBytes: Long) {
    ANY("Any size", 0L, Long.MAX_VALUE),
    EMPTY("Empty (0 B)", 0L, 0L),
    UNDER_100KB("< 100 KB", 1L, 100L * 1024L),
    KB100_TO_1MB("100 KB – 1 MB", 100L * 1024L, 1024L * 1024L),
    MB1_TO_25MB("1 – 25 MB", 1024L * 1024L, 25L * 1024L * 1024L),
    MB25_TO_100MB("25 – 100 MB", 25L * 1024L * 1024L, 100L * 1024L * 1024L),
    OVER_100MB("> 100 MB", 100L * 1024L * 1024L, Long.MAX_VALUE)
}

enum class UltraDatePreset(val label: String) {
    ANY("Any date"),
    TODAY("Today"),
    LAST_7_DAYS("Past 7 days"),
    LAST_30_DAYS("Past 30 days"),
    LAST_YEAR("Past year"),
    OLDER_1_YEAR("> 1 year old")
}

enum class UltraTargetType(val label: String) {
    ALL("Files & Folders"),
    FILES_ONLY("Files only"),
    FOLDERS_ONLY("Folders only")
}

enum class UltraSortField(val label: String) {
    NAME("Name"),
    SIZE("Size"),
    MODIFIED("Date"),
    TYPE("Type"),
    PATH("Path")
}

enum class UltraSearchScope(val label: String) {
    CURRENT_FOLDER("Current Folder"),
    ALL_STORAGE("All Storage")
}

data class UltraSearchQuery(
    val nameQuery: String = "",
    val excludePattern: String = "",
    val contentQuery: String = "",
    val useRegex: Boolean = false,
    val matchCase: Boolean = false,
    val matchFullPath: Boolean = false,
    val includeHidden: Boolean = false,
    val category: UltraFileCategory = UltraFileCategory.ALL,
    val sizePreset: UltraSizePreset = UltraSizePreset.ANY,
    val datePreset: UltraDatePreset = UltraDatePreset.ANY,
    val targetType: UltraTargetType = UltraTargetType.ALL,
    val sortField: UltraSortField = UltraSortField.NAME,
    val sortAscending: Boolean = true,
    val scope: UltraSearchScope = UltraSearchScope.CURRENT_FOLDER
) {
    fun hasActiveFilters(): Boolean {
        return excludePattern.isNotBlank() ||
            contentQuery.isNotBlank() ||
            useRegex ||
            matchCase ||
            matchFullPath ||
            includeHidden ||
            category != UltraFileCategory.ALL ||
            sizePreset != UltraSizePreset.ANY ||
            datePreset != UltraDatePreset.ANY ||
            targetType != UltraTargetType.ALL
    }

    fun isSearchReady(): Boolean {
        return nameQuery.isNotBlank() ||
            contentQuery.isNotBlank() ||
            category != UltraFileCategory.ALL ||
            sizePreset != UltraSizePreset.ANY ||
            datePreset != UltraDatePreset.ANY ||
            targetType != UltraTargetType.ALL
    }
}

data class IndexedFileEntry(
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
    val iconType: NodeIconType,
    val nodeRef: NodeRef
)

data class UltraIndexStats(
    val totalIndexed: Int = 0,
    val folderCount: Int = 0,
    val fileCount: Int = 0,
    val isIndexing: Boolean = false,
    val elapsedMs: Long = 0L,
    val scopeLabel: String = "",
    val lastIndexedAtMs: Long = 0L,
    val isPersistedCache: Boolean = false,
    val cachedFolderCount: Int = 0,
    val skippedCachedFolders: Int = 0,
    val isIncrementalSync: Boolean = false,
    val lastDeltaSyncedCount: Int = 0
)

data class UltraSearchResult(
    val hits: List<SearchHit> = emptyList(),
    val totalMatchedCount: Int = 0,
    val totalSizeBytes: Long = 0L,
    val searchDurationMs: Long = 0L,
    val regexError: String? = null
)

data class UltraQuickPreview(
    val summary: String = "",
    val textSnippet: String? = null,
    val imageBitmap: android.graphics.Bitmap? = null
)
