package com.example.data

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ZipNodeEntry(
    val name: String,
    val fullPath: String, // e.g., "assets/logo.png" or "assets/"
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long
)

object ZipTreeHelper {

    private fun normalizeZipEntryName(raw: String): String = raw.replace('\\', '/').trimStart('/')

    /**
     * Lists direct children at [parentDirPath] inside a ZIP/APK archive.
     * When [localFileHint] is provided, reads only the random-access Central Directory via [ZipFile]
     * and caches the full TOC in [LargeStorageCache], making repeated folder navigation inside
     * multi-gigabyte / 50,000-entry archives near-instantaneous.
     */
    fun listEntriesAt(
        openArchiveStream: () -> InputStream?,
        parentDirPath: String, // "" for root, or "folder/sub/"
        localFileHint: File? = null
    ): List<ZipNodeEntry> {
        val cleanParent = parentDirPath.replace('\\', '/').trimStart('/')
        val normalizedParent = if (cleanParent.isEmpty()) "" else {
            if (cleanParent.endsWith("/")) cleanParent else "$cleanParent/"
        }

        val allEntries: List<ZipNodeEntry> = loadAllEntriesFast(openArchiveStream, localFileHint)
        return filterDirectChildren(allEntries, normalizedParent)
    }

    private fun loadAllEntriesFast(
        openArchiveStream: () -> InputStream?,
        localFileHint: File?
    ): List<ZipNodeEntry> {
        if (localFileHint != null && localFileHint.exists() && localFileHint.canRead()) {
            val cacheKey = LargeStorageCache.archiveKey("zip", localFileHint)
            LargeStorageCache.getArchiveToc(cacheKey)?.let { return it }

            val parsed = runCatching {
                ZipFile(localFileHint).use { zf ->
                    val list = ArrayList<ZipNodeEntry>(zf.size().coerceIn(16, 200_000))
                    val enumEntries = zf.entries()
                    while (enumEntries.hasMoreElements()) {
                        val entry = enumEntries.nextElement()
                        val entryName = normalizeZipEntryName(entry.name)
                        if (entryName.isEmpty()) continue
                        val isDir = entry.isDirectory || entryName.endsWith("/")
                        val fullPath = if (isDir && !entryName.endsWith("/")) "$entryName/" else entryName
                        list.add(
                            ZipNodeEntry(
                                name = fullPath.trimEnd('/').substringAfterLast('/'),
                                fullPath = fullPath,
                                isDirectory = isDir,
                                sizeBytes = if (isDir) 0L else entry.size.coerceAtLeast(0L),
                                lastModified = entry.time.coerceAtLeast(0L)
                            )
                        )
                    }
                    list
                }
            }.getOrNull()

            if (parsed != null) {
                LargeStorageCache.putArchiveToc(cacheKey, parsed)
                return parsed
            }
        }

        // Fallback streaming reader for SAF / Cloud / nested archives
        val streamed = ArrayList<ZipNodeEntry>()
        runCatching {
            openArchiveStream()?.use { rawStream ->
                ZipInputStream(BufferedInputStream(rawStream, 32 * 1024)).use { zis ->
                    var entry: ZipEntry? = zis.nextEntry
                    while (entry != null) {
                        val entryName = normalizeZipEntryName(entry.name)
                        if (entryName.isNotEmpty()) {
                            val isDir = entry.isDirectory || entryName.endsWith("/")
                            val fullPath = if (isDir && !entryName.endsWith("/")) "$entryName/" else entryName
                            streamed.add(
                                ZipNodeEntry(
                                    name = fullPath.trimEnd('/').substringAfterLast('/'),
                                    fullPath = fullPath,
                                    isDirectory = isDir,
                                    sizeBytes = if (isDir) 0L else entry.size.coerceAtLeast(0L),
                                    lastModified = entry.time.coerceAtLeast(0L)
                                )
                            )
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }
        }
        return streamed
    }

    internal fun filterDirectChildren(
        allEntries: List<ZipNodeEntry>,
        normalizedParent: String
    ): List<ZipNodeEntry> {
        val directChildren = LinkedHashMap<String, ZipNodeEntry>()
        for (entry in allEntries) {
            val entryName = entry.fullPath
            if (entryName.startsWith(normalizedParent) && entryName != normalizedParent) {
                val remainder = entryName.removePrefix(normalizedParent)
                val slashIdx = remainder.indexOf('/')
                if (slashIdx >= 0) {
                    val dirName = remainder.substring(0, slashIdx)
                    if (dirName.isNotEmpty()) {
                        val dirFullPath = "$normalizedParent$dirName/"
                        directChildren.putIfAbsent(
                            dirFullPath,
                            ZipNodeEntry(
                                name = dirName,
                                fullPath = dirFullPath,
                                isDirectory = true,
                                sizeBytes = 0L,
                                lastModified = entry.lastModified
                            )
                        )
                    }
                } else if (remainder.isNotEmpty() && !entry.isDirectory) {
                    val fileFullPath = "$normalizedParent$remainder"
                    directChildren[fileFullPath] = ZipNodeEntry(
                        name = remainder,
                        fullPath = fileFullPath,
                        isDirectory = false,
                        sizeBytes = entry.sizeBytes,
                        lastModified = entry.lastModified
                    )
                }
            }
        }
        return directChildren.values.toList()
    }

    fun readEntryBytes(
        openArchiveStream: () -> InputStream?,
        targetEntryPath: String,
        maxBytes: Int = 4 * 1024 * 1024
    ): ByteArray? {
        val normalized = normalizeZipEntryName(targetEntryPath)
        return runCatching {
            openArchiveStream()?.use { rawStream ->
                ZipInputStream(BufferedInputStream(rawStream)).use { zis ->
                    var entry: ZipEntry? = zis.nextEntry
                    while (entry != null) {
                        if (normalizeZipEntryName(entry.name) == normalized && !entry.isDirectory) {
                            val buffer = ByteArray(8192)
                            val out = java.io.ByteArrayOutputStream()
                            var total = 0
                            var read: Int
                            while (zis.read(buffer).also { read = it } != -1) {
                                val allowed = (maxBytes - total).coerceAtMost(read)
                                if (allowed > 0) {
                                    out.write(buffer, 0, allowed)
                                    total += allowed
                                }
                                if (total >= maxBytes) break
                            }
                            return@use out.toByteArray()
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                    null
                }
            }
        }.getOrNull()
    }

    fun extractEntryToFile(
        openArchiveStream: () -> InputStream?,
        targetEntryPath: String,
        destFile: File
    ): Boolean {
        val normalized = normalizeZipEntryName(targetEntryPath)
        return runCatching {
            openArchiveStream()?.use { rawStream ->
                ZipInputStream(BufferedInputStream(rawStream)).use { zis ->
                    var entry: ZipEntry? = zis.nextEntry
                    while (entry != null) {
                        if (normalizeZipEntryName(entry.name) == normalized && !entry.isDirectory) {
                            destFile.parentFile?.mkdirs()
                            FileOutputStream(destFile).use { fos ->
                                zis.copyTo(fos)
                            }
                            return@use true
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                    false
                }
            } ?: false
        }.getOrDefault(false)
    }

    fun extractAllToLocalDir(
        openArchiveStream: () -> InputStream?,
        destDir: File,
        onEntryExtracted: (String) -> Unit = {}
    ): Int {
        var count = 0
        val canonicalDest = runCatching { destDir.canonicalPath }.getOrNull() ?: return 0
        runCatching {
            openArchiveStream()?.use { rawStream ->
                ZipInputStream(BufferedInputStream(rawStream)).use { zis ->
                    var entry: ZipEntry? = zis.nextEntry
                    while (entry != null) {
                        val cleanEntryName = normalizeZipEntryName(entry.name)
                        if (cleanEntryName.isNotEmpty()) {
                            val outFile = File(destDir, cleanEntryName)
                            val outCanon = runCatching { outFile.canonicalPath }.getOrNull()
                            // Zip slip protection
                            if (outCanon != null &&
                                (outCanon.startsWith(canonicalDest + File.separator) || outCanon == canonicalDest)
                            ) {
                                if (entry.isDirectory || cleanEntryName.endsWith("/")) {
                                    outFile.mkdirs()
                                } else {
                                    outFile.parentFile?.mkdirs()
                                    FileOutputStream(outFile).use { fos ->
                                        zis.copyTo(fos)
                                    }
                                    count++
                                    onEntryExtracted(cleanEntryName)
                                }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }
        }
        return count
    }

    fun compressLocalFilesToZip(
        sources: List<File>,
        destZipFile: File,
        onItemCompressed: (String) -> Unit = {}
    ): Int {
        var count = 0
        destZipFile.parentFile?.mkdirs()
        val destCanon = runCatching { destZipFile.canonicalPath }.getOrNull()
        val visitedDirs = HashSet<String>()
        ZipOutputStream(BufferedOutputStream(FileOutputStream(destZipFile))).use { zos ->
            sources.forEach { src ->
                count += addFileToZip(zos, src, src.name, destCanon, visitedDirs, onItemCompressed)
            }
        }
        return count
    }

    private fun addFileToZip(
        zos: ZipOutputStream,
        file: File,
        entryName: String,
        destCanon: String?,
        visitedDirs: MutableSet<String>,
        onItemCompressed: (String) -> Unit
    ): Int {
        val fileCanon = runCatching { file.canonicalPath }.getOrNull()
        if (destCanon != null && fileCanon == destCanon) return 0
        var count = 0
        if (file.isDirectory) {
            if (fileCanon != null && !visitedDirs.add(fileCanon)) return 0
            val dirEntry = if (entryName.endsWith("/")) entryName else "$entryName/"
            zos.putNextEntry(ZipEntry(dirEntry).apply { time = file.lastModified() })
            zos.closeEntry()
            file.listFiles()?.forEach { child ->
                count += addFileToZip(zos, child, "$dirEntry${child.name}", destCanon, visitedDirs, onItemCompressed)
            }
        } else if (file.isFile) {
            zos.putNextEntry(ZipEntry(entryName).apply { time = file.lastModified() })
            FileInputStream(file).use { fis ->
                fis.copyTo(zos)
            }
            zos.closeEntry()
            count++
            onItemCompressed(entryName)
        }
        return count
    }
}
