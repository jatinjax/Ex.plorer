package com.example.data

import com.example.model.ExcelCell
import com.example.model.OfficeMetadata
import com.example.model.ParsedOfficeDocument
import com.example.model.SheetData
import com.example.model.SlideContent
import com.example.model.StyledTextRun
import com.example.model.WordBlock
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.floor
import kotlin.math.min

/**
 * Lightweight, zero-dependency OLE2 Compound File Binary Format (CFBF) reader
 * for legacy Microsoft Office files (.doc, .ppt, .xls) and encryption detection.
 */
object Ole2LegacyParser {
    private val OLE2_MAGIC = byteArrayOf(
        0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(),
        0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte()
    )

    private const val END_OF_CHAIN = -2 // 0xFFFFFFFE
    private const val FREE_SECT = -1    // 0xFFFFFFFF

    fun isOle2Bytes(bytes: ByteArray): Boolean {
        if (bytes.size < 512) return false
        for (i in OLE2_MAGIC.indices) {
            if (bytes[i] != OLE2_MAGIC[i]) return false
        }
        return true
    }

    private data class DirEntry(
        val name: String,
        val objType: Int,
        val startSector: Int,
        val streamSize: Long
    )

    private class CompoundFile(private val data: ByteArray) {
        private val sectorSize: Int
        private val miniSectorSize: Int
        private val miniCutoff: Int
        private val fat: IntArray
        private val miniFat: IntArray
        private val entries: List<DirEntry>
        private val miniStreamBytes: ByteArray

        init {
            val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
            val sectorShift = buf.getShort(30).toInt() and 0xFFFF
            val miniShift = buf.getShort(32).toInt() and 0xFFFF
            sectorSize = if (sectorShift in 9..16) 1 shl sectorShift else 512
            miniSectorSize = if (miniShift in 3..9) 1 shl miniShift else 64

            val firstDirSector = buf.getInt(48)
            miniCutoff = buf.getInt(56).takeIf { it > 0 } ?: 4096
            val firstMiniFatSector = buf.getInt(60)
            val numMiniFatSectors = buf.getInt(64).coerceIn(0, 1024)
            var firstDifatSector = buf.getInt(68)
            val numDifatSectors = buf.getInt(72).coerceIn(0, 1024)

            val fatSectors = mutableListOf<Int>()
            for (i in 0 until 109) {
                val sec = buf.getInt(76 + i * 4)
                if (sec >= 0) fatSectors.add(sec)
            }
            var difatVisited = 0
            while (firstDifatSector >= 0 && difatVisited < numDifatSectors) {
                difatVisited++
                val off = sectorOffset(firstDifatSector)
                if (off + sectorSize > data.size) break
                val entriesInSector = sectorSize / 4 - 1
                for (i in 0 until entriesInSector) {
                    val sec = buf.getInt(off + i * 4)
                    if (sec >= 0) fatSectors.add(sec)
                }
                firstDifatSector = buf.getInt(off + entriesInSector * 4)
            }

            val intsPerSector = sectorSize / 4
            val fatList = IntArray(fatSectors.size * intsPerSector) { FREE_SECT }
            fatSectors.forEachIndexed { idx, sec ->
                val off = sectorOffset(sec)
                if (off >= 0 && off + sectorSize <= data.size) {
                    for (i in 0 until intsPerSector) {
                        fatList[idx * intsPerSector + i] = buf.getInt(off + i * 4)
                    }
                }
            }
            fat = fatList

            // Read directory stream
            val dirBytes = readRegularChain(firstDirSector, -1L)
            val parsedEntries = mutableListOf<DirEntry>()
            val dirBuf = ByteBuffer.wrap(dirBytes).order(ByteOrder.LITTLE_ENDIAN)
            val entryCount = dirBytes.size / 128
            for (i in 0 until entryCount) {
                val base = i * 128
                val nameByteLen = (dirBuf.getShort(base + 64).toInt() and 0xFFFF).coerceIn(0, 64)
                val objType = dirBytes[base + 66].toInt() and 0xFF
                if (objType == 0) continue
                val startSec = dirBuf.getInt(base + 116)
                val sizeLow = dirBuf.getInt(base + 120).toLong() and 0xFFFFFFFFL
                val name = if (nameByteLen >= 2) {
                    String(dirBytes, base, nameByteLen - 2, Charsets.UTF_16LE)
                } else ""
                parsedEntries.add(DirEntry(name, objType, startSec, sizeLow))
            }
            entries = parsedEntries

            // Read MiniFAT and Root mini-stream
            val miniFatBytes = if (firstMiniFatSector >= 0 && numMiniFatSectors > 0) {
                readRegularChain(firstMiniFatSector, (numMiniFatSectors.toLong() * sectorSize))
            } else ByteArray(0)
            miniFat = IntArray(miniFatBytes.size / 4)
            if (miniFat.isNotEmpty()) {
                val mfBuf = ByteBuffer.wrap(miniFatBytes).order(ByteOrder.LITTLE_ENDIAN)
                for (i in miniFat.indices) miniFat[i] = mfBuf.getInt(i * 4)
            }

            val rootEntry = entries.firstOrNull { it.objType == 5 }
            miniStreamBytes = if (rootEntry != null && rootEntry.startSector >= 0 && rootEntry.streamSize > 0L) {
                readRegularChain(rootEntry.startSector, rootEntry.streamSize.coerceAtMost(32L * 1024L * 1024L))
            } else ByteArray(0)
        }

        private fun sectorOffset(sector: Int): Int {
            val offsetLong = (sector.toLong() + 1L) * sectorSize.toLong()
            return if (offsetLong < 0L || offsetLong > Int.MAX_VALUE.toLong()) -1 else offsetLong.toInt()
        }

        private fun readRegularChain(startSector: Int, maxSize: Long): ByteArray {
            if (startSector < 0) return ByteArray(0)
            val out = ByteArrayOutputStream()
            var sec = startSector
            val visited = HashSet<Int>()
            val limit = if (maxSize > 0) maxSize else (32L * 1024L * 1024L)
            while (sec >= 0 && sec != END_OF_CHAIN && visited.add(sec) && out.size() < limit) {
                val off = sectorOffset(sec)
                if (off < 0 || off >= data.size) break
                val avail = min(sectorSize, data.size - off)
                val toWrite = min(avail.toLong(), limit - out.size()).toInt()
                if (toWrite > 0) out.write(data, off, toWrite)
                sec = if (sec < fat.size) fat[sec] else END_OF_CHAIN
            }
            return out.toByteArray()
        }

        private fun readMiniChain(startSector: Int, size: Long): ByteArray {
            if (startSector < 0 || miniStreamBytes.isEmpty()) return ByteArray(0)
            val out = ByteArrayOutputStream()
            var sec = startSector
            val visited = HashSet<Int>()
            while (sec >= 0 && sec != END_OF_CHAIN && visited.add(sec) && out.size() < size) {
                val off = sec * miniSectorSize
                if (off < 0 || off >= miniStreamBytes.size) break
                val avail = min(miniSectorSize, miniStreamBytes.size - off)
                val toWrite = min(avail.toLong(), size - out.size()).toInt()
                if (toWrite > 0) out.write(miniStreamBytes, off, toWrite)
                sec = if (sec < miniFat.size) miniFat[sec] else END_OF_CHAIN
            }
            return out.toByteArray()
        }

        fun hasStream(vararg names: String): Boolean {
            return entries.any { e -> names.any { e.name.equals(it, ignoreCase = true) } }
        }

        fun readStream(vararg names: String): ByteArray? {
            val entry = entries.firstOrNull { e ->
                e.objType == 2 && names.any { e.name.equals(it, ignoreCase = true) }
            } ?: return null
            if (entry.streamSize <= 0L) return ByteArray(0)
            val capped = entry.streamSize.coerceAtMost(32L * 1024L * 1024L)
            return if (capped < miniCutoff && miniStreamBytes.isNotEmpty()) {
                readMiniChain(entry.startSector, capped)
            } else {
                readRegularChain(entry.startSector, capped)
            }
        }
    }

    fun isEncryptedOfficeContainer(bytes: ByteArray): Boolean {
        if (!isOle2Bytes(bytes)) return false
        return runCatching {
            val cf = CompoundFile(bytes)
            cf.hasStream("EncryptedPackage", "EncryptionInfo")
        }.getOrDefault(false)
    }

    fun parseLegacyWord(title: String, bytes: ByteArray): Result<ParsedOfficeDocument.WordDocument> = runCatching {
        val cf = CompoundFile(bytes)
        if (cf.hasStream("EncryptedPackage", "EncryptionInfo")) {
            throw SecurityException("This Word document is password-protected and cannot be previewed inline.")
        }
        val wordStream = cf.readStream("WordDocument")
            ?: throw IllegalArgumentException("Not a valid legacy Word (.doc) file.")

        // FIB flags at offset 0x000A bit 8 = fEncrypted
        if (wordStream.size >= 12) {
            val flags = (wordStream[10].toInt() and 0xFF) or ((wordStream[11].toInt() and 0xFF) shl 8)
            if ((flags and 0x0100) != 0) {
                throw SecurityException("This Word document is password-protected and cannot be previewed inline.")
            }
        }

        val extracted = extractReadableParagraphs(wordStream)
        val blocks = if (extracted.isNotEmpty()) {
            extracted.map { line -> WordBlock.Paragraph(runs = listOf(StyledTextRun(line))) }
        } else {
            listOf(WordBlock.Paragraph(runs = listOf(StyledTextRun("No readable text content found in this legacy .doc file."))))
        }
        val words = extracted.sumOf { p -> p.split(Regex("\\s+")).count { it.isNotBlank() } }
        ParsedOfficeDocument.WordDocument(
            title = title,
            metadata = OfficeMetadata(),
            blocks = blocks,
            wordCount = words,
            isLegacyBinary = true
        )
    }

    fun parseLegacyPowerPoint(title: String, bytes: ByteArray): Result<ParsedOfficeDocument.PresentationDocument> = runCatching {
        val cf = CompoundFile(bytes)
        if (cf.hasStream("EncryptedPackage", "EncryptionInfo")) {
            throw SecurityException("This PowerPoint presentation is password-protected.")
        }
        val pptStream = cf.readStream("PowerPoint Document")
            ?: throw IllegalArgumentException("Not a valid legacy PowerPoint (.ppt) file.")

        val slideTextBuckets = mutableListOf<MutableList<String>>()
        var currentBucket = mutableListOf<String>()
        var slideContainerCount = 0

        // Walk PPT binary record stream: [verInst:2][recType:2][recLen:4]
        val buf = ByteBuffer.wrap(pptStream).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 0
        while (pos + 8 <= pptStream.size) {
            val verInst = buf.getShort(pos).toInt() and 0xFFFF
            val recType = buf.getShort(pos + 2).toInt() and 0xFFFF
            val recLen = buf.getInt(pos + 4)
            val isContainer = (verInst and 0x0F) == 0x0F

            if (recType == 0x03EE /* Slide container */) {
                slideContainerCount++
                if (currentBucket.isNotEmpty()) {
                    slideTextBuckets.add(currentBucket)
                    currentBucket = mutableListOf()
                }
            }

            if (isContainer) {
                pos += 8
            } else {
                val payloadStart = pos + 8
                val payloadEndLong = payloadStart.toLong() + recLen.toLong()
                if (recLen < 0 || payloadEndLong > pptStream.size.toLong()) {
                    pos += 8
                    continue
                }
                when (recType) {
                    0x0FA0 -> { // TextCharsAtom (UTF-16LE)
                        val text = String(pptStream, payloadStart, recLen, Charsets.UTF_16LE)
                            .replace('\r', '\n')
                            .trim()
                        if (text.isNotBlank()) currentBucket.add(text)
                    }
                    0x0FA8 -> { // TextBytesAtom (ISO-8859-1)
                        val text = String(pptStream, payloadStart, recLen, Charsets.ISO_8859_1)
                            .replace('\r', '\n')
                            .trim()
                        if (text.isNotBlank()) currentBucket.add(text)
                    }
                }
                pos = payloadEndLong.toInt()
            }
        }
        if (currentBucket.isNotEmpty()) slideTextBuckets.add(currentBucket)

        val slides = if (slideTextBuckets.isNotEmpty()) {
            slideTextBuckets.mapIndexed { idx, texts ->
                val lines = texts.flatMap { it.split('\n') }.map { it.trim() }.filter { it.isNotEmpty() }
                val slideTitle = lines.firstOrNull().orEmpty()
                val body = lines.drop(1).map { line ->
                    WordBlock.Paragraph(runs = listOf(StyledTextRun(line)), listLevel = 0)
                }
                SlideContent(
                    number = idx + 1,
                    title = slideTitle,
                    subtitle = "",
                    bodyParagraphs = body,
                    tables = emptyList(),
                    images = emptyList(),
                    speakerNotes = ""
                )
            }
        } else if (slideContainerCount > 0) {
            List(slideContainerCount.coerceAtMost(100)) { idx ->
                SlideContent(
                    number = idx + 1,
                    title = "",
                    subtitle = "",
                    bodyParagraphs = emptyList(),
                    tables = emptyList(),
                    images = emptyList(),
                    speakerNotes = ""
                )
            }
        } else {
            emptyList()
        }
        require(slides.isNotEmpty()) { "No readable slides found in this legacy .ppt file." }
        ParsedOfficeDocument.PresentationDocument(
            title = title,
            metadata = OfficeMetadata(),
            slides = slides,
            isLegacyBinary = true
        )
    }

    fun parseLegacyExcel(title: String, bytes: ByteArray): Result<ParsedOfficeDocument.SpreadsheetDocument> = runCatching {
        val cf = CompoundFile(bytes)
        if (cf.hasStream("EncryptedPackage", "EncryptionInfo")) {
            throw SecurityException("This Excel workbook is password-protected.")
        }
        val wbStream = cf.readStream("Workbook", "Book")
            ?: throw IllegalArgumentException("Not a valid legacy Excel (.xls) file.")

        val buf = ByteBuffer.wrap(wbStream).order(ByteOrder.LITTLE_ENDIAN)
        val sheetNames = mutableListOf<String>()
        val sheetOffsets = mutableListOf<Int>()
        val sst = mutableListOf<String>()

        // Pass 1: Read workbook globals (BOUNDSHEET, FILEPASS, SST)
        var pos = 0
        while (pos + 4 <= wbStream.size) {
            val recId = buf.getShort(pos).toInt() and 0xFFFF
            val recLen = buf.getShort(pos + 2).toInt() and 0xFFFF
            val bodyStart = pos + 4
            if (bodyStart + recLen > wbStream.size) break

            when (recId) {
                0x002F -> throw SecurityException("This Excel workbook is password-protected.")
                0x0085 -> { // BOUNDSHEET
                    if (recLen >= 8) {
                        val offset = buf.getInt(bodyStart)
                        val nameLen = wbStream[bodyStart + 6].toInt() and 0xFF
                        val flags = wbStream[bodyStart + 7].toInt() and 0xFF
                        val isUtf16 = (flags and 0x01) != 0
                        val name = if (isUtf16) {
                            val byteCount = min(nameLen * 2, recLen - 8)
                            String(wbStream, bodyStart + 8, byteCount, Charsets.UTF_16LE)
                        } else {
                            val byteCount = min(nameLen, recLen - 8)
                            String(wbStream, bodyStart + 8, byteCount, Charsets.ISO_8859_1)
                        }
                        sheetNames.add(name.ifBlank { "Sheet${sheetNames.size + 1}" })
                        sheetOffsets.add(offset)
                    }
                }
                0x00FC -> { // SST (Shared String Table)
                    parseBiff8Sst(wbStream, bodyStart, recLen, sst)
                }
                0x000A -> { // EOF of workbook globals
                    break
                }
            }
            pos = bodyStart + recLen
        }

        val sheets = mutableListOf<SheetData>()
        for (i in sheetNames.indices) {
            val startOff = sheetOffsets[i]
            if (startOff < 0 || startOff >= wbStream.size) continue
            val cellMap = HashMap<Long, ExcelCell>()
            var maxRow = -1
            var maxCol = -1
            var p = startOff
            while (p + 4 <= wbStream.size) {
                val recId = buf.getShort(p).toInt() and 0xFFFF
                val recLen = buf.getShort(p + 2).toInt() and 0xFFFF
                val bStart = p + 4
                if (bStart + recLen > wbStream.size) break

                when (recId) {
                    0x000A -> break // EOF of worksheet
                    0x00FD -> { // LABELSST
                        if (recLen >= 10) {
                            val row = buf.getShort(bStart).toInt() and 0xFFFF
                            val col = buf.getShort(bStart + 2).toInt() and 0xFFFF
                            val sstIdx = buf.getInt(bStart + 6)
                            val txt = sst.getOrElse(sstIdx) { "" }
                            if (row < 1500 && col < 80) {
                                cellMap[(row.toLong() shl 16) or col.toLong()] = ExcelCell(txt, isNumeric = false)
                                if (row > maxRow) maxRow = row
                                if (col > maxCol) maxCol = col
                            }
                        }
                    }
                    0x0204 -> { // LABEL
                        if (recLen >= 9) {
                            val row = buf.getShort(bStart).toInt() and 0xFFFF
                            val col = buf.getShort(bStart + 2).toInt() and 0xFFFF
                            val strLen = buf.getShort(bStart + 6).toInt() and 0xFFFF
                            val flags = wbStream[bStart + 8].toInt() and 0xFF
                            val isUtf16 = (flags and 0x01) != 0
                            val txt = if (isUtf16) {
                                String(wbStream, bStart + 9, min(strLen * 2, recLen - 9), Charsets.UTF_16LE)
                            } else {
                                String(wbStream, bStart + 9, min(strLen, recLen - 9), Charsets.ISO_8859_1)
                            }
                            if (row < 1500 && col < 80) {
                                cellMap[(row.toLong() shl 16) or col.toLong()] = ExcelCell(txt, isNumeric = false)
                                if (row > maxRow) maxRow = row
                                if (col > maxCol) maxCol = col
                            }
                        }
                    }
                    0x0203 -> { // NUMBER
                        if (recLen >= 14) {
                            val row = buf.getShort(bStart).toInt() and 0xFFFF
                            val col = buf.getShort(bStart + 2).toInt() and 0xFFFF
                            val num = buf.getDouble(bStart + 6)
                            if (row < 1500 && col < 80) {
                                cellMap[(row.toLong() shl 16) or col.toLong()] = ExcelCell(formatNumber(num), isNumeric = true)
                                if (row > maxRow) maxRow = row
                                if (col > maxCol) maxCol = col
                            }
                        }
                    }
                    0x027E -> { // RK
                        if (recLen >= 10) {
                            val row = buf.getShort(bStart).toInt() and 0xFFFF
                            val col = buf.getShort(bStart + 2).toInt() and 0xFFFF
                            val rk = buf.getInt(bStart + 6)
                            if (row < 1500 && col < 80) {
                                cellMap[(row.toLong() shl 16) or col.toLong()] = ExcelCell(formatNumber(decodeRk(rk)), isNumeric = true)
                                if (row > maxRow) maxRow = row
                                if (col > maxCol) maxCol = col
                            }
                        }
                    }
                    0x00BD -> { // MULRK
                        if (recLen >= 10) {
                            val row = buf.getShort(bStart).toInt() and 0xFFFF
                            val firstCol = buf.getShort(bStart + 2).toInt() and 0xFFFF
                            val count = (recLen - 6) / 6
                            for (k in 0 until count) {
                                val col = firstCol + k
                                val rk = buf.getInt(bStart + 4 + k * 6 + 2)
                                if (row < 1500 && col < 80) {
                                    cellMap[(row.toLong() shl 16) or col.toLong()] = ExcelCell(formatNumber(decodeRk(rk)), isNumeric = true)
                                    if (row > maxRow) maxRow = row
                                    if (col > maxCol) maxCol = col
                                }
                            }
                        }
                    }
                    0x0205 -> { // BOOLERR
                        if (recLen >= 8) {
                            val row = buf.getShort(bStart).toInt() and 0xFFFF
                            val col = buf.getShort(bStart + 2).toInt() and 0xFFFF
                            val value = wbStream[bStart + 6].toInt() and 0xFF
                            val isErr = (wbStream[bStart + 7].toInt() and 0xFF) != 0
                            val txt = if (isErr) "#ERR" else if (value != 0) "TRUE" else "FALSE"
                            if (row < 1500 && col < 80) {
                                cellMap[(row.toLong() shl 16) or col.toLong()] = ExcelCell(txt, isNumeric = false)
                                if (row > maxRow) maxRow = row
                                if (col > maxCol) maxCol = col
                            }
                        }
                    }
                }
                p = bStart + recLen
            }

            val rowCount = (maxRow + 1).coerceAtLeast(0)
            val colCount = (maxCol + 1).coerceAtLeast(0)
            val rows = List(rowCount) { r ->
                List(colCount) { c ->
                    cellMap[(r.toLong() shl 16) or c.toLong()] ?: ExcelCell("")
                }
            }
            sheets.add(SheetData(name = sheetNames[i], rows = rows, columnCount = colCount))
        }

        require(sheets.isNotEmpty()) { "No readable worksheets found in this legacy .xls file." }
        ParsedOfficeDocument.SpreadsheetDocument(
            title = title,
            metadata = OfficeMetadata(),
            sheets = sheets,
            isLegacyBinary = true
        )
    }

    private fun parseBiff8Sst(data: ByteArray, start: Int, len: Int, out: MutableList<String>) {
        if (len < 8) return
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val uniqueCount = buf.getInt(start + 4).coerceIn(0, 50_000)
        var pos = start + 8
        val end = start + len
        for (i in 0 until uniqueCount) {
            if (pos + 3 > end) break
            val charCount = buf.getShort(pos).toInt() and 0xFFFF
            val flags = data[pos + 2].toInt() and 0xFF
            pos += 3
            val isUtf16 = (flags and 0x01) != 0
            val hasExt = (flags and 0x04) != 0
            val hasRich = (flags and 0x08) != 0
            val richRuns = if (hasRich && pos + 2 <= end) {
                val r = buf.getShort(pos).toInt() and 0xFFFF
                pos += 2
                r
            } else 0
            val extLen = if (hasExt && pos + 4 <= end) {
                val e = buf.getInt(pos)
                pos += 4
                e
            } else 0
            val byteLen = if (isUtf16) charCount * 2 else charCount
            if (pos + byteLen > end) break
            val str = if (isUtf16) {
                String(data, pos, byteLen, Charsets.UTF_16LE)
            } else {
                String(data, pos, byteLen, Charsets.ISO_8859_1)
            }
            out.add(str)
            pos += byteLen + richRuns * 4 + extLen
        }
    }

    private fun decodeRk(rk: Int): Double {
        val div100 = (rk and 0x01) != 0
        val isInt = (rk and 0x02) != 0
        val raw = if (isInt) {
            (rk shr 2).toDouble()
        } else {
            val bits = (rk and 0xFFFFFFFC.toInt()).toLong() shl 32
            Double.fromBits(bits)
        }
        return if (div100) raw / 100.0 else raw
    }

    private fun formatNumber(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return ""
        return if (floor(value) == value && value in -1e15..1e15) {
            value.toLong().toString()
        } else {
            String.format(java.util.Locale.US, "%.6f", value).trimEnd('0').trimEnd('.')
        }
    }

    private fun extractReadableParagraphs(stream: ByteArray): List<String> {
        val result = mutableListOf<String>()
        // Try scanning printable UTF-16LE runs first (Word 97-2003 text storage)
        val sb = StringBuilder()
        var i = 0
        while (i + 1 < stream.size) {
            val ch = ((stream[i].toInt() and 0xFF) or ((stream[i + 1].toInt() and 0xFF) shl 8)).toChar()
            if (ch == '\r' || ch == '\n') {
                val candidate = sb.toString().trim()
                if (isPlausibleText(candidate)) result.add(candidate)
                sb.setLength(0)
            } else if (ch == '\t' || (ch.code in 0x20..0x7E) || (ch.code in 0x00A0..0x024F)) {
                sb.append(ch)
            } else {
                val candidate = sb.toString().trim()
                if (candidate.length >= 6 && isPlausibleText(candidate)) result.add(candidate)
                sb.setLength(0)
            }
            i += 2
        }
        val tail = sb.toString().trim()
        if (tail.length >= 4 && isPlausibleText(tail)) result.add(tail)

        if (result.size >= 2) return result.distinct().take(600)

        // Fallback: scan printable ASCII/Latin-1 runs
        val asciiOut = mutableListOf<String>()
        val asciiSb = StringBuilder()
        for (b in stream) {
            val c = (b.toInt() and 0xFF).toChar()
            if (c == '\r' || c == '\n') {
                val candidate = asciiSb.toString().trim()
                if (candidate.length >= 4 && isPlausibleText(candidate)) asciiOut.add(candidate)
                asciiSb.setLength(0)
            } else if (c == '\t' || c.code in 0x20..0x7E) {
                asciiSb.append(c)
            } else {
                val candidate = asciiSb.toString().trim()
                if (candidate.length >= 12 && isPlausibleText(candidate)) asciiOut.add(candidate)
                asciiSb.setLength(0)
            }
        }
        return (result + asciiOut).distinct().take(600)
    }

    private fun isPlausibleText(s: String): Boolean {
        if (s.length < 2) return false
        val letters = s.count { it.isLetterOrDigit() }
        if (letters < 2) return false
        if (s.startsWith("Root Entry") || s.startsWith("Microsoft Word") || s.startsWith("Normal")) return false
        return letters.toFloat() / s.length.toFloat() >= 0.45f
    }
}
