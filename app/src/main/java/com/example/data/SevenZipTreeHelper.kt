package com.example.data

import org.apache.commons.compress.PasswordRequiredException
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.sevenz.SevenZMethod
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.channels.SeekableByteChannel

enum class ArchiveCompressionFormat(val extension: String, val label: String, val mimeType: String) {
    ZIP("zip", "ZIP (.zip)", "application/zip"),
    SEVEN_ZIP("7z", "7-Zip (.7z)", "application/x-7z-compressed"),
    RAR("rar", "RAR (.rar)", "application/vnd.rar")
}

enum class SevenZipInspectStatus {
    OK,
    ENCRYPTED,
    EMPTY,
    INVALID
}

/**
 * Pure-Kotlin/Java helper for .7z archive browsing, single-entry preview, full extraction,
 * and LZMA2 compression via Apache Commons Compress + Tukaani XZ.
 * Uses FileChannel / SeekableInMemoryByteChannel to remain 100% compatible with Android API 24+.
 */
object SevenZipTreeHelper {
    private val SEVEN_Z_MAGIC = byteArrayOf(
        0x37.toByte(), 0x7A.toByte(), 0xBC.toByte(),
        0xAF.toByte(), 0x27.toByte(), 0x1C.toByte()
    )

    fun is7zStream(openArchiveStream: () -> InputStream?): Boolean {
        return runCatching {
            openArchiveStream()?.use { raw ->
                val header = ByteArray(6)
                var total = 0
                while (total < header.size) {
                    val r = raw.read(header, total, header.size - total)
                    if (r == -1) break
                    total += r
                }
                total >= SEVEN_Z_MAGIC.size && SEVEN_Z_MAGIC.indices.all { header[it] == SEVEN_Z_MAGIC[it] }
            } ?: false
        }.getOrDefault(false)
    }

    fun inspectStatus(
        openArchiveStream: () -> InputStream?,
        localFileHint: File? = null
    ): SevenZipInspectStatus {
        return try {
            openSevenZ(openArchiveStream, localFileHint)?.use { sevenZ ->
                val hasEntries = sevenZ.entries.iterator().hasNext()
                if (hasEntries) SevenZipInspectStatus.OK else SevenZipInspectStatus.EMPTY
            } ?: SevenZipInspectStatus.INVALID
        } catch (ex: PasswordRequiredException) {
            SevenZipInspectStatus.ENCRYPTED
        } catch (t: Throwable) {
            if (t.cause is PasswordRequiredException ||
                t.message?.contains("password", ignoreCase = true) == true
            ) {
                SevenZipInspectStatus.ENCRYPTED
            } else {
                SevenZipInspectStatus.INVALID
            }
        }
    }

    fun listEntriesAt(
        openArchiveStream: () -> InputStream?,
        parentDirPath: String,
        localFileHint: File? = null
    ): List<ZipNodeEntry> {
        val normalizedParent = normalizeParentDir(parentDirPath)
        val cacheKey = localFileHint
            ?.takeIf { it.exists() && it.canRead() }
            ?.let { LargeStorageCache.archiveKey("7z", it) }

        val allEntries = cacheKey?.let { LargeStorageCache.getArchiveToc(it) } ?: run {
            val parsed = ArrayList<ZipNodeEntry>()
            runCatching {
                openSevenZ(openArchiveStream, localFileHint)?.use { sevenZ ->
                    for (entry in sevenZ.entries) {
                        val rawName = entry.name?.replace('\\', '/')?.trimStart('/') ?: continue
                        if (rawName.isEmpty()) continue
                        val fullPath = if (entry.isDirectory && !rawName.endsWith("/")) "$rawName/" else rawName
                        val modTime = if (entry.hasLastModifiedDate) {
                            runCatching { entry.lastModifiedDate.time }.getOrDefault(0L)
                        } else 0L
                        parsed.add(
                            ZipNodeEntry(
                                name = fullPath.trimEnd('/').substringAfterLast('/'),
                                fullPath = fullPath,
                                isDirectory = entry.isDirectory,
                                sizeBytes = if (entry.isDirectory) 0L else entry.size.coerceAtLeast(0L),
                                lastModified = modTime.coerceAtLeast(0L)
                            )
                        )
                    }
                }
            }
            if (cacheKey != null && parsed.isNotEmpty()) {
                LargeStorageCache.putArchiveToc(cacheKey, parsed)
            }
            parsed
        }

        return ZipTreeHelper.filterDirectChildren(allEntries, normalizedParent)
    }

    fun readEntryBytes(
        openArchiveStream: () -> InputStream?,
        targetEntryPath: String,
        maxBytes: Int = 8 * 1024 * 1024,
        localFileHint: File? = null
    ): ByteArray? {
        val targetNorm = normalizeEntryPath(targetEntryPath)
        return runCatching {
            openSevenZ(openArchiveStream, localFileHint)?.use { sevenZ ->
                var entry: SevenZArchiveEntry? = sevenZ.nextEntry
                while (entry != null) {
                    val clean = normalizeEntryPath(entry.name.orEmpty())
                    if (!entry.isDirectory && clean == targetNorm) {
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        var total = 0
                        while (total < maxBytes) {
                            val toRead = minOf(buf.size, maxBytes - total)
                            val read = sevenZ.read(buf, 0, toRead)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                            total += read
                        }
                        return@use out.toByteArray()
                    }
                    entry = sevenZ.nextEntry
                }
                null
            }
        }.getOrNull()
    }

    fun extractEntryToFile(
        openArchiveStream: () -> InputStream?,
        targetEntryPath: String,
        destFile: File,
        localFileHint: File? = null
    ): Boolean {
        val targetNorm = normalizeEntryPath(targetEntryPath)
        return runCatching {
            openSevenZ(openArchiveStream, localFileHint)?.use { sevenZ ->
                var entry: SevenZArchiveEntry? = sevenZ.nextEntry
                while (entry != null) {
                    val clean = normalizeEntryPath(entry.name.orEmpty())
                    if (!entry.isDirectory && clean == targetNorm) {
                        destFile.parentFile?.mkdirs()
                        FileOutputStream(destFile).use { fos ->
                            val buf = ByteArray(16384)
                            while (true) {
                                val read = sevenZ.read(buf)
                                if (read <= 0) break
                                fos.write(buf, 0, read)
                            }
                        }
                        return@use true
                    }
                    entry = sevenZ.nextEntry
                }
                false
            } ?: false
        }.getOrDefault(false)
    }

    fun extractAllToLocalDir(
        openArchiveStream: () -> InputStream?,
        destDir: File,
        localFileHint: File? = null,
        onEntryExtracted: (String) -> Unit = {}
    ): Int {
        var count = 0
        val canonicalDest = runCatching { destDir.canonicalPath }.getOrNull() ?: return 0
        runCatching {
            openSevenZ(openArchiveStream, localFileHint)?.use { sevenZ ->
                val buf = ByteArray(16384)
                var entry: SevenZArchiveEntry? = sevenZ.nextEntry
                while (entry != null) {
                    val cleanPath = normalizeEntryPath(entry.name.orEmpty())
                    if (cleanPath.isNotEmpty()) {
                        val outFile = File(destDir, cleanPath)
                        val outCanon = runCatching { outFile.canonicalPath }.getOrNull()
                        if (outCanon != null &&
                            (outCanon.startsWith(canonicalDest + File.separator) || outCanon == canonicalDest)
                        ) {
                            if (entry.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { fos ->
                                    while (true) {
                                        val read = sevenZ.read(buf)
                                        if (read <= 0) break
                                        fos.write(buf, 0, read)
                                    }
                                }
                                count++
                                onEntryExtracted(cleanPath)
                            }
                        }
                    }
                    entry = sevenZ.nextEntry
                }
            }
        }
        return count
    }

    fun compressLocalFilesTo7z(
        sources: List<File>,
        dest7zFile: File,
        method: SevenZMethod = SevenZMethod.LZMA2,
        onItemCompressed: (String) -> Unit = {}
    ): Int {
        if (sources.isEmpty()) return 0
        dest7zFile.parentFile?.mkdirs()
        if (dest7zFile.exists()) dest7zFile.delete()
        val destCanon = runCatching { dest7zFile.canonicalPath }.getOrNull()
        val visitedDirs = HashSet<String>()
        var count = 0
        val raf = RandomAccessFile(dest7zFile, "rw")
        try {
            SevenZOutputFile(raf.channel).use { out7z ->
                out7z.setContentCompression(method)
                sources.forEach { src ->
                    count += addFileTo7z(out7z, src, src.name, destCanon, visitedDirs, onItemCompressed)
                }
                out7z.finish()
            }
        } finally {
            runCatching { raf.close() }
        }
        return count
    }

    private fun addFileTo7z(
        out7z: SevenZOutputFile,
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
            val dirEntryName = if (entryName.endsWith("/")) entryName else "$entryName/"
            val entry = SevenZArchiveEntry().apply {
                name = dirEntryName
                isDirectory = true
                setLastModifiedDate(java.util.Date(file.lastModified().coerceAtLeast(0L)))
            }
            @Suppress("DEPRECATION")
            out7z.putArchiveEntry(entry as org.apache.commons.compress.archivers.ArchiveEntry)
            out7z.closeArchiveEntry()
            file.listFiles()?.forEach { child ->
                count += addFileTo7z(out7z, child, "$dirEntryName${child.name}", destCanon, visitedDirs, onItemCompressed)
            }
        } else if (file.isFile) {
            val entry = SevenZArchiveEntry().apply {
                name = entryName
                isDirectory = false
                size = file.length()
                setLastModifiedDate(java.util.Date(file.lastModified().coerceAtLeast(0L)))
            }
            @Suppress("DEPRECATION")
            out7z.putArchiveEntry(entry as org.apache.commons.compress.archivers.ArchiveEntry)
            FileInputStream(file).use { fis ->
                val buf = ByteArray(16384)
                while (true) {
                    val read = fis.read(buf)
                    if (read <= 0) break
                    out7z.write(buf, 0, read)
                }
            }
            out7z.closeArchiveEntry()
            count++
            onItemCompressed(entryName)
        }
        return count
    }

    private fun openSevenZ(openArchiveStream: () -> InputStream?, localFileHint: File?): SevenZFile? {
        val channel: SeekableByteChannel = if (localFileHint != null && localFileHint.exists() && localFileHint.canRead()) {
            FileInputStream(localFileHint).channel
        } else {
            // Spool non-local streams (SAF/Cloud) to a temp file instead of loading 100s of MB into RAM
            val tempFile = runCatching { File.createTempFile("xplorer_7z_", ".tmp") }.getOrNull()
            if (tempFile != null) {
                val copied = runCatching {
                    openArchiveStream()?.use { inp ->
                        FileOutputStream(tempFile).use { fos ->
                            val buf = ByteArray(32 * 1024)
                            var r: Int
                            while (inp.read(buf).also { r = it } != -1) {
                                fos.write(buf, 0, r)
                            }
                        }
                        true
                    } ?: false
                }.getOrDefault(false)
                if (!copied) {
                    runCatching { tempFile.delete() }
                    return null
                }
                DeletingFileSeekableChannel(FileInputStream(tempFile).channel, tempFile)
            } else {
                // Bounded in-memory fallback (max 24 MB) if temp dir unavailable
                val maxMemBytes = 24 * 1024 * 1024
                val bytes = openArchiveStream()?.use { inp ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    var total = 0
                    var r: Int
                    while (inp.read(buf).also { r = it } != -1) {
                        total += r
                        if (total > maxMemBytes) return null
                        out.write(buf, 0, r)
                    }
                    out.toByteArray()
                } ?: return null
                SeekableInMemoryByteChannel(bytes)
            }
        }
        return try {
            SevenZFile.builder()
                .setSeekableByteChannel(channel)
                .get()
        } catch (_: LinkageError) {
            @Suppress("DEPRECATION")
            SevenZFile(channel)
        } catch (t: Throwable) {
            runCatching { channel.close() }
            throw t
        }
    }

    private class DeletingFileSeekableChannel(
        private val delegate: SeekableByteChannel,
        private val tempFile: File
    ) : SeekableByteChannel by delegate {
        override fun close() {
            try {
                delegate.close()
            } finally {
                runCatching { tempFile.delete() }
            }
        }
    }

    private fun normalizeParentDir(parentDirPath: String): String {
        val clean = parentDirPath.replace('\\', '/').trimStart('/')
        if (clean.isEmpty()) return ""
        return if (clean.endsWith("/")) clean else "$clean/"
    }

    private fun normalizeEntryPath(rawPath: String): String {
        return rawPath.replace('\\', '/').trimStart('/').trimEnd('/')
    }
}
