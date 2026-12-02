package com.example.data

import com.github.junrar.Archive
import com.github.junrar.exception.UnsupportedRarV5Exception
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

enum class RarInspectStatus {
    OK,
    ENCRYPTED,
    RAR5_COMPRESSED,
    INVALID
}

object RarTreeHelper {
    private val RAR4_MAGIC = byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x00)
    private val RAR5_MAGIC = byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x01, 0x00)

    private enum class RarFormat { RAR4, RAR5, UNKNOWN }

    private data class Rar5RawEntry(
        val path: String,
        val isDirectory: Boolean,
        val unpackedSize: Long,
        val lastModifiedMs: Long,
        val dataSize: Long,
        val compressionMethod: Int,
        val isEncrypted: Boolean,
        val dataOffset: Long
    )

    fun isRarStream(openArchiveStream: () -> InputStream?): Boolean {
        return detectFormat(openArchiveStream) != RarFormat.UNKNOWN
    }

    fun inspectStatus(
        openArchiveStream: () -> InputStream?,
        localFileHint: File? = null
    ): RarInspectStatus {
        val format = detectFormat(openArchiveStream)
        return when (format) {
            RarFormat.RAR4 -> {
                runCatching {
                    openRar4Archive(openArchiveStream, localFileHint)?.use { archive ->
                        if (archive.isEncrypted || archive.fileHeaders.any { it.isEncrypted }) {
                            RarInspectStatus.ENCRYPTED
                        } else {
                            RarInspectStatus.OK
                        }
                    } ?: RarInspectStatus.INVALID
                }.getOrElse { ex ->
                    if (ex is UnsupportedRarV5Exception) RarInspectStatus.RAR5_COMPRESSED
                    else RarInspectStatus.INVALID
                }
            }
            RarFormat.RAR5 -> {
                val parsed = parseRar5Entries(openArchiveStream) ?: return RarInspectStatus.INVALID
                when {
                    parsed.any { it.isEncrypted } -> RarInspectStatus.ENCRYPTED
                    parsed.any { !it.isDirectory && it.compressionMethod != 0 } -> RarInspectStatus.RAR5_COMPRESSED
                    else -> RarInspectStatus.OK
                }
            }
            RarFormat.UNKNOWN -> RarInspectStatus.INVALID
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
            ?.let { LargeStorageCache.archiveKey("rar", it) }

        val allEntries = cacheKey?.let { LargeStorageCache.getArchiveToc(it) } ?: run {
            val parsed = when (detectFormat(openArchiveStream)) {
                RarFormat.RAR4 -> listAllRar4Entries(openArchiveStream, localFileHint)
                RarFormat.RAR5 -> parseRar5Entries(openArchiveStream).orEmpty().map {
                    ZipNodeEntry(
                        name = it.path.trimEnd('/').substringAfterLast('/'),
                        fullPath = it.path,
                        isDirectory = it.isDirectory,
                        sizeBytes = it.unpackedSize,
                        lastModified = it.lastModifiedMs
                    )
                }
                RarFormat.UNKNOWN -> emptyList()
            }
            if (cacheKey != null && parsed.isNotEmpty()) {
                LargeStorageCache.putArchiveToc(cacheKey, parsed)
            }
            parsed
        }

        val directChildren = linkedMapOf<String, ZipNodeEntry>()
        for (entry in allEntries) {
            val clean = entry.fullPath.replace('\\', '/').trimStart('/')
            val entryPath = if (entry.isDirectory && !clean.endsWith("/")) "$clean/" else clean
            if (entryPath.startsWith(normalizedParent) && entryPath != normalizedParent) {
                val remainder = entryPath.removePrefix(normalizedParent)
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
        maxBytes: Int = 8 * 1024 * 1024,
        localFileHint: File? = null
    ): ByteArray? {
        val targetNorm = normalizeEntryPath(targetEntryPath)
        return when (detectFormat(openArchiveStream)) {
            RarFormat.RAR4 -> runCatching {
                openRar4Archive(openArchiveStream, localFileHint)?.use { archive ->
                    val fh = archive.fileHeaders.firstOrNull {
                        !it.isDirectory && normalizeEntryPath(it.fileName) == targetNorm
                    } ?: return null
                    if (fh.isEncrypted) return null
                    val bounded = BoundedByteArrayOutputStream(maxBytes)
                    runCatching { archive.extractFile(fh, bounded) }
                    bounded.toByteArray()
                }
            }.getOrNull()

            RarFormat.RAR5 -> {
                val entries = parseRar5Entries(openArchiveStream) ?: return null
                val match = entries.firstOrNull {
                    !it.isDirectory && normalizeEntryPath(it.path) == targetNorm
                } ?: return null
                if (match.isEncrypted || match.compressionMethod != 0) return null
                readRar5StoredBytes(openArchiveStream, match.dataOffset, match.dataSize.coerceAtMost(maxBytes.toLong()).toInt())
            }

            RarFormat.UNKNOWN -> null
        }
    }

    fun extractEntryToFile(
        openArchiveStream: () -> InputStream?,
        targetEntryPath: String,
        destFile: File,
        localFileHint: File? = null
    ): Boolean {
        val targetNorm = normalizeEntryPath(targetEntryPath)
        return when (detectFormat(openArchiveStream)) {
            RarFormat.RAR4 -> runCatching {
                openRar4Archive(openArchiveStream, localFileHint)?.use { archive ->
                    val fh = archive.fileHeaders.firstOrNull {
                        !it.isDirectory && normalizeEntryPath(it.fileName) == targetNorm
                    } ?: return false
                    if (fh.isEncrypted) return false
                    destFile.parentFile?.mkdirs()
                    FileOutputStream(destFile).use { fos ->
                        archive.extractFile(fh, fos)
                    }
                    true
                } ?: false
            }.getOrDefault(false)

            RarFormat.RAR5 -> {
                val entries = parseRar5Entries(openArchiveStream) ?: return false
                val match = entries.firstOrNull {
                    !it.isDirectory && normalizeEntryPath(it.path) == targetNorm
                } ?: return false
                if (match.isEncrypted || match.compressionMethod != 0) return false
                extractRar5StoredToFile(openArchiveStream, match.dataOffset, match.dataSize, destFile)
            }

            RarFormat.UNKNOWN -> false
        }
    }

    fun extractAllToLocalDir(
        openArchiveStream: () -> InputStream?,
        destDir: File,
        localFileHint: File? = null,
        onEntryExtracted: (String) -> Unit = {}
    ): Int {
        var count = 0
        val canonicalDest = runCatching { destDir.canonicalPath }.getOrNull() ?: return 0
        when (detectFormat(openArchiveStream)) {
            RarFormat.RAR4 -> {
                runCatching {
                    openRar4Archive(openArchiveStream, localFileHint)?.use { archive ->
                        for (fh in archive.fileHeaders) {
                            if (fh.isEncrypted) continue
                            val cleanPath = normalizeEntryPath(fh.fileName)
                            if (cleanPath.isEmpty()) continue
                            val outFile = File(destDir, cleanPath)
                            if (!isWithinCanonicalDir(outFile, canonicalDest)) continue
                            if (fh.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { fos ->
                                    archive.extractFile(fh, fos)
                                }
                                count++
                                onEntryExtracted(cleanPath)
                            }
                        }
                    }
                }
            }
            RarFormat.RAR5 -> {
                val entries = parseRar5Entries(openArchiveStream).orEmpty()
                for (entry in entries) {
                    if (entry.isEncrypted) continue
                    val cleanPath = normalizeEntryPath(entry.path)
                    if (cleanPath.isEmpty()) continue
                    val outFile = File(destDir, cleanPath)
                    if (!isWithinCanonicalDir(outFile, canonicalDest)) continue
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else if (entry.compressionMethod == 0) {
                        if (extractRar5StoredToFile(openArchiveStream, entry.dataOffset, entry.dataSize, outFile)) {
                            count++
                            onEntryExtracted(cleanPath)
                        }
                    }
                }
            }
            RarFormat.UNKNOWN -> Unit
        }
        return count
    }

    /**
     * Compresses local files and directories recursively into a standards-compliant RAR4 (.rar) archive.
     * Compatible with Ex.plorer (junrar), WinRAR, 7-Zip, and Unarchiver.
     */
    fun compressLocalFilesToRar(
        sources: List<File>,
        destRarFile: File,
        onEntryPacked: (String) -> Unit = {}
    ): Int {
        if (sources.isEmpty()) return 0
        var packedCount = 0
        destRarFile.parentFile?.mkdirs()
        val destCanon = runCatching { destRarFile.canonicalPath }.getOrNull()
        val visitedDirs = HashSet<String>()

        val entriesToPack = mutableListOf<Pair<File, String>>()
        fun collect(file: File, basePrefix: String) {
            if (!file.exists()) return
            val fileCanon = runCatching { file.canonicalPath }.getOrNull()
            if (destCanon != null && fileCanon == destCanon) return
            val rel = if (basePrefix.isEmpty()) file.name else "$basePrefix\\${file.name}"
            if (file.isDirectory) {
                if (fileCanon != null && !visitedDirs.add(fileCanon)) return
                entriesToPack.add(file to rel)
                val children = file.listFiles()?.sortedBy { it.name.lowercase() }.orEmpty()
                children.forEach { child -> collect(child, rel) }
            } else {
                entriesToPack.add(file to rel)
            }
        }
        sources.forEach { src -> collect(src, "") }
        if (entriesToPack.isEmpty()) return 0

        FileOutputStream(destRarFile).use { rawOut ->
            val out = java.io.BufferedOutputStream(rawOut, 32 * 1024)
            // 1. RAR4 Marker Block (7 bytes)
            out.write(RAR4_MAGIC)

            // 2. Main Archive Header (13 bytes, type 0x73)
            val mainHeader = ByteArray(13)
            mainHeader[2] = 0x73.toByte()
            writeUInt16LE(mainHeader, 3, 0x0000) // flags
            writeUInt16LE(mainHeader, 5, 13)     // header size
            // bytes 7..12 reserved = 0
            writeUInt16LE(mainHeader, 0, computeRarHeaderCrc16(mainHeader))
            out.write(mainHeader)

            // 3. File and Directory Headers + Stored Payloads
            val copyBuf = ByteArray(32 * 1024)
            for ((file, relWinPath) in entriesToPack) {
                val isDir = file.isDirectory
                val nameBytes = relWinPath.toByteArray(Charsets.UTF_8)
                val fileSize = if (isDir) 0L else file.length().coerceAtLeast(0L)
                // RAR4 32-bit standard header handles files up to ~4 GiB
                if (fileSize > 0xFFFFFFFFL) continue
                val dataCrc32 = if (isDir) 0L else computeFileCrc32(file, copyBuf)
                val dosTime = toDosDateTime(file.lastModified())

                val headerSize = 32 + nameBytes.size
                val header = ByteArray(headerSize)
                header[2] = 0x74.toByte() // FILE_HEADER
                val flags = if (isDir) 0x80E0 else 0x8000 // LONG_BLOCK | (LHD_DIRECTORY if dir)
                writeUInt16LE(header, 3, flags)
                writeUInt16LE(header, 5, headerSize)
                writeUInt32LE(header, 7, fileSize)   // PACK_SIZE
                writeUInt32LE(header, 11, fileSize)  // UNP_SIZE
                header[15] = 2.toByte()              // HOST_OS = Win32
                writeUInt32LE(header, 16, dataCrc32) // FILE_CRC
                writeUInt32LE(header, 20, dosTime)   // FTIME
                header[24] = 20.toByte()             // UNP_VER = RAR 2.0
                header[25] = 0x30.toByte()           // METHOD = Store
                writeUInt16LE(header, 26, nameBytes.size)
                writeUInt32LE(header, 28, if (isDir) 0x10L else 0x20L) // ATTR
                System.arraycopy(nameBytes, 0, header, 32, nameBytes.size)
                writeUInt16LE(header, 0, computeRarHeaderCrc16(header))
                out.write(header)

                if (!isDir && fileSize > 0L) {
                    FileInputStream(file).use { fis ->
                        var remaining = fileSize
                        while (remaining > 0L) {
                            val toRead = minOf(copyBuf.size.toLong(), remaining).toInt()
                            val r = fis.read(copyBuf, 0, toRead)
                            if (r <= 0) break
                            out.write(copyBuf, 0, r)
                            remaining -= r
                        }
                    }
                }
                packedCount++
                onEntryPacked(relWinPath.replace('\\', '/'))
            }

            // 4. End of Archive Header (7 bytes, type 0x7B)
            val endHeader = ByteArray(7)
            endHeader[2] = 0x7B.toByte()
            writeUInt16LE(endHeader, 3, 0x4000)
            writeUInt16LE(endHeader, 5, 7)
            writeUInt16LE(endHeader, 0, computeRarHeaderCrc16(endHeader))
            out.write(endHeader)
            out.flush()
        }

        return packedCount
    }

    private fun computeRarHeaderCrc16(header: ByteArray): Int {
        val crc = java.util.zip.CRC32()
        crc.update(header, 2, header.size - 2)
        return (crc.value and 0xFFFFL).toInt()
    }

    private fun computeFileCrc32(file: File, buffer: ByteArray): Long {
        val crc = java.util.zip.CRC32()
        FileInputStream(file).use { fis ->
            var r: Int
            while (fis.read(buffer).also { r = it } != -1) {
                if (r > 0) crc.update(buffer, 0, r)
            }
        }
        return crc.value and 0xFFFFFFFFL
    }

    private fun toDosDateTime(millis: Long): Long {
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = if (millis > 0L) millis else System.currentTimeMillis()
        val year = (cal.get(java.util.Calendar.YEAR) - 1980).coerceIn(0, 127)
        val month = (cal.get(java.util.Calendar.MONTH) + 1).coerceIn(1, 12)
        val day = cal.get(java.util.Calendar.DAY_OF_MONTH).coerceIn(1, 31)
        val hour = cal.get(java.util.Calendar.HOUR_OF_DAY).coerceIn(0, 23)
        val minute = cal.get(java.util.Calendar.MINUTE).coerceIn(0, 59)
        val sec2 = (cal.get(java.util.Calendar.SECOND) / 2).coerceIn(0, 29)
        return ((year.toLong() shl 25)
            or (month.toLong() shl 21)
            or (day.toLong() shl 16)
            or (hour.toLong() shl 11)
            or (minute.toLong() shl 5)
            or sec2.toLong()) and 0xFFFFFFFFL
    }

    private fun writeUInt16LE(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = (value and 0xFF).toByte()
        buf[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    }

    private fun writeUInt32LE(buf: ByteArray, offset: Int, value: Long) {
        buf[offset] = (value and 0xFFL).toByte()
        buf[offset + 1] = ((value ushr 8) and 0xFFL).toByte()
        buf[offset + 2] = ((value ushr 16) and 0xFFL).toByte()
        buf[offset + 3] = ((value ushr 24) and 0xFFL).toByte()
    }

    private fun isWithinCanonicalDir(outFile: File, canonicalDest: String): Boolean {
        val canon = runCatching { outFile.canonicalPath }.getOrNull() ?: return false
        return canon.startsWith(canonicalDest + File.separator) || canon == canonicalDest
    }

    private fun normalizeParentDir(parentDirPath: String): String {
        val clean = parentDirPath.replace('\\', '/').trimStart('/')
        if (clean.isEmpty()) return ""
        return if (clean.endsWith("/")) clean else "$clean/"
    }

    private fun normalizeEntryPath(rawPath: String): String {
        return rawPath.replace('\\', '/').trimStart('/').trimEnd('/')
    }

    private fun detectFormat(openArchiveStream: () -> InputStream?): RarFormat {
        return runCatching {
            openArchiveStream()?.use { raw ->
                val header = ByteArray(8)
                val read = readFullyUpTo(raw, header)
                when {
                    read >= RAR5_MAGIC.size && RAR5_MAGIC.indices.all { header[it] == RAR5_MAGIC[it] } -> RarFormat.RAR5
                    read >= RAR4_MAGIC.size && RAR4_MAGIC.indices.all { header[it] == RAR4_MAGIC[it] } -> RarFormat.RAR4
                    else -> RarFormat.UNKNOWN
                }
            } ?: RarFormat.UNKNOWN
        }.getOrDefault(RarFormat.UNKNOWN)
    }

    private fun openRar4Archive(openArchiveStream: () -> InputStream?, localFileHint: File?): Archive? {
        if (localFileHint != null && localFileHint.exists() && localFileHint.canRead()) {
            return Archive(localFileHint)
        }
        val stream = openArchiveStream() ?: return null
        return Archive(stream)
    }

    private fun listAllRar4Entries(
        openArchiveStream: () -> InputStream?,
        localFileHint: File?
    ): List<ZipNodeEntry> {
        return runCatching {
            openRar4Archive(openArchiveStream, localFileHint)?.use { archive ->
                archive.fileHeaders.mapNotNull { fh ->
                    val raw = fh.fileName?.replace('\\', '/')?.trimStart('/').orEmpty()
                    if (raw.isEmpty()) return@mapNotNull null
                    val fullPath = if (fh.isDirectory && !raw.endsWith("/")) "$raw/" else raw
                    ZipNodeEntry(
                        name = raw.trimEnd('/').substringAfterLast('/'),
                        fullPath = fullPath,
                        isDirectory = fh.isDirectory,
                        sizeBytes = if (fh.isDirectory) 0L else fh.fullUnpackSize.coerceAtLeast(0L),
                        lastModified = fh.mTime?.time?.coerceAtLeast(0L) ?: 0L
                    )
                }
            }.orEmpty()
        }.getOrDefault(emptyList())
    }

    private fun parseRar5Entries(openArchiveStream: () -> InputStream?): List<Rar5RawEntry>? {
        return runCatching {
            openArchiveStream()?.use { raw ->
                val bin = CountingInputStream(BufferedInputStream(raw))
                val sig = ByteArray(8)
                if (readFullyUpTo(bin, sig) < 8) return null
                if (!RAR5_MAGIC.indices.all { sig[it] == RAR5_MAGIC[it] }) return null

                val entries = mutableListOf<Rar5RawEntry>()
                while (true) {
                    val crc = ByteArray(4)
                    val crcRead = readFullyUpTo(bin, crc)
                    if (crcRead < 4) break

                    val headerSize = readVint(bin) ?: break
                    if (headerSize <= 0L || headerSize > 16L * 1024 * 1024) break

                    val headerBytes = ByteArray(headerSize.toInt())
                    if (readFullyUpTo(bin, headerBytes) < headerBytes.size) break

                    val reader = ByteArrayReader(headerBytes)
                    val headerType = reader.readVint() ?: break
                    val headerFlags = reader.readVint() ?: break

                    val extraAreaSize = if ((headerFlags and 0x0001L) != 0L) reader.readVint() ?: 0L else 0L
                    val dataSize = if ((headerFlags and 0x0002L) != 0L) reader.readVint() ?: 0L else 0L
                    val dataStartOffset = bin.bytesRead

                    if (headerType == 5L) {
                        // End of archive header
                        break
                    }
                    if (headerType == 4L) {
                        // Archive header encryption — entire header table is encrypted
                        return listOf(
                            Rar5RawEntry(
                                path = "",
                                isDirectory = false,
                                unpackedSize = 0L,
                                lastModifiedMs = 0L,
                                dataSize = 0L,
                                compressionMethod = 0,
                                isEncrypted = true,
                                dataOffset = dataStartOffset
                            )
                        )
                    }
                    if (headerType == 2L) {
                        val fileFlags = reader.readVint() ?: 0L
                        val unpackedSize = reader.readVint() ?: 0L
                        reader.readVint() // attributes
                        val mtimeMs = if ((fileFlags and 0x0002L) != 0L) {
                            (reader.readUInt32LE() ?: 0L) * 1000L
                        } else 0L
                        if ((fileFlags and 0x0004L) != 0L) {
                            reader.readUInt32LE() // data CRC32
                        }
                        val compInfo = reader.readVint() ?: 0L
                        val compressionMethod = ((compInfo ushr 7) and 0x07L).toInt()
                        reader.readVint() // host OS
                        val nameLen = (reader.readVint() ?: 0L).toInt().coerceIn(0, reader.remaining())
                        val nameBytes = reader.readBytes(nameLen)
                        val nameStr = String(nameBytes, Charsets.UTF_8).replace('\\', '/').trimStart('/')

                        var isEncrypted = false
                        if (extraAreaSize > 0L && reader.remaining() > 0) {
                            val extraEnd = (reader.pos.toLong() + extraAreaSize).coerceAtMost(headerBytes.size.toLong()).toInt()
                            while (reader.pos < extraEnd) {
                                val recSizeLong = reader.readVint() ?: break
                                if (recSizeLong <= 0L) break
                                val recEnd = (reader.pos.toLong() + recSizeLong).coerceAtMost(extraEnd.toLong()).toInt()
                                if (recEnd <= reader.pos) break
                                val recType = reader.readVint() ?: break
                                if (recType == 0x01L) {
                                    isEncrypted = true
                                }
                                reader.pos = recEnd
                            }
                        }

                        val isDir = (fileFlags and 0x0001L) != 0L
                        if (nameStr.isNotEmpty()) {
                            entries.add(
                                Rar5RawEntry(
                                    path = if (isDir && !nameStr.endsWith("/")) "$nameStr/" else nameStr,
                                    isDirectory = isDir,
                                    unpackedSize = if (isDir) 0L else unpackedSize,
                                    lastModifiedMs = mtimeMs,
                                    dataSize = dataSize,
                                    compressionMethod = compressionMethod,
                                    isEncrypted = isEncrypted,
                                    dataOffset = dataStartOffset
                                )
                            )
                        }
                    }

                    if (dataSize > 0L) {
                        if (!skipExact(bin, dataSize)) break
                    }
                }
                entries
            }
        }.getOrNull()
    }

    private fun readRar5StoredBytes(
        openArchiveStream: () -> InputStream?,
        offset: Long,
        length: Int
    ): ByteArray? {
        if (length < 0) return null
        return runCatching {
            openArchiveStream()?.use { raw ->
                val bin = BufferedInputStream(raw)
                if (!skipExact(bin, offset)) return null
                val out = ByteArray(length)
                val read = readFullyUpTo(bin, out)
                if (read == length) out else out.copyOf(read)
            }
        }.getOrNull()
    }

    private fun extractRar5StoredToFile(
        openArchiveStream: () -> InputStream?,
        offset: Long,
        length: Long,
        destFile: File
    ): Boolean {
        return runCatching {
            openArchiveStream()?.use { raw ->
                val bin = BufferedInputStream(raw)
                if (!skipExact(bin, offset)) return false
                destFile.parentFile?.mkdirs()
                FileOutputStream(destFile).use { fos ->
                    val buf = ByteArray(16384)
                    var remaining = length
                    while (remaining > 0L) {
                        val toRead = minOf(buf.size.toLong(), remaining).toInt()
                        val read = bin.read(buf, 0, toRead)
                        if (read == -1) break
                        fos.write(buf, 0, read)
                        remaining -= read
                    }
                }
                true
            } ?: false
        }.getOrDefault(false)
    }

    private fun readFullyUpTo(inp: InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val read = inp.read(buffer, total, buffer.size - total)
            if (read == -1) break
            total += read
        }
        return total
    }

    private fun skipExact(inp: InputStream, count: Long): Boolean {
        var remaining = count
        val scratch = ByteArray(8192)
        while (remaining > 0L) {
            val skipped = inp.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val read = inp.read(scratch, 0, minOf(scratch.size.toLong(), remaining).toInt())
                if (read == -1) return false
                remaining -= read
            }
        }
        return true
    }

    private fun readVint(inp: InputStream): Long? {
        var result = 0L
        var shift = 0
        for (i in 0 until 10) {
            val b = inp.read()
            if (b == -1) return null
            result = result or ((b and 0x7F).toLong() shl shift)
            if ((b and 0x80) == 0) return result
            shift += 7
        }
        return result
    }

    private class CountingInputStream(private val delegate: InputStream) : InputStream() {
        var bytesRead: Long = 0L
            private set

        override fun read(): Int {
            val v = delegate.read()
            if (v != -1) bytesRead++
            return v
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val r = delegate.read(b, off, len)
            if (r > 0) bytesRead += r
            return r
        }

        override fun skip(n: Long): Long {
            val s = delegate.skip(n)
            if (s > 0) bytesRead += s
            return s
        }

        override fun close() = delegate.close()
    }

    private class ByteArrayReader(private val data: ByteArray) {
        var pos: Int = 0

        fun remaining(): Int = (data.size - pos).coerceAtLeast(0)

        fun readVint(): Long? {
            var result = 0L
            var shift = 0
            for (i in 0 until 10) {
                if (pos >= data.size) return null
                val b = data[pos++].toInt() and 0xFF
                result = result or ((b and 0x7F).toLong() shl shift)
                if ((b and 0x80) == 0) return result
                shift += 7
            }
            return result
        }

        fun readUInt32LE(): Long? {
            if (pos + 4 > data.size) return null
            val b0 = data[pos++].toLong() and 0xFF
            val b1 = data[pos++].toLong() and 0xFF
            val b2 = data[pos++].toLong() and 0xFF
            val b3 = data[pos++].toLong() and 0xFF
            return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
        }

        fun readBytes(len: Int): ByteArray {
            val safeLen = len.coerceIn(0, remaining())
            val out = data.copyOfRange(pos, pos + safeLen)
            pos += safeLen
            return out
        }
    }

    private class BoundedByteArrayOutputStream(private val maxBytes: Int) : OutputStream() {
        private val out = ByteArrayOutputStream()

        override fun write(b: Int) {
            if (out.size() >= maxBytes) throw EOFException("Max preview bytes reached")
            out.write(b)
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            val allowed = (maxBytes - out.size()).coerceAtMost(len)
            if (allowed > 0) out.write(b, off, allowed)
            if (allowed < len) throw EOFException("Max preview bytes reached")
        }

        fun toByteArray(): ByteArray = out.toByteArray()
    }
}
