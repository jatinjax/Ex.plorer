package com.example.data

import android.graphics.Bitmap
import android.graphics.Color
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Inflater
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A clickable text region extracted from a PDF page content stream so users can tap
 * existing text directly in Edit Text mode (Adobe Acrobat style) and modify it in place.
 */
data class PdfDetectedTextBlock(
    val id: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val text: String,
    val fontSizeRatio: Float
)

object PdfTextExtractor {
    private const val MAX_SCAN_BYTES = 16 * 1024 * 1024
    private const val MAX_DECOMPRESSED_STREAM = 2 * 1024 * 1024

    fun extractAllPagesTextBlocks(pdfFile: File): Map<Int, List<PdfDetectedTextBlock>> {
        if (!pdfFile.exists() || !pdfFile.canRead() || pdfFile.length() <= 0L || pdfFile.length() > MAX_SCAN_BYTES) {
            return emptyMap()
        }
        return runCatching {
            val rawBytes = pdfFile.readBytes()
            extractAllPagesFromBytes(rawBytes)
        }.getOrDefault(emptyMap())
    }

    fun extractAllPagesFromBytes(rawBytes: ByteArray): Map<Int, List<PdfDetectedTextBlock>> {
        if (rawBytes.isEmpty() || rawBytes.size > MAX_SCAN_BYTES) return emptyMap()
        val latin = String(rawBytes, Charsets.ISO_8859_1)

        // Index indirect PDF objects: objNum -> Pair(startIdx, endIdx) inside rawBytes
        val objPattern = Regex("""(\d+)\s+\d+\s+obj\b""")
        val objects = HashMap<Int, Pair<Int, Int>>()
        val orderedPageObjNums = mutableListOf<Int>()

        for (match in objPattern.findAll(latin)) {
            val objNum = match.groupValues[1].toIntOrNull() ?: continue
            val bodyStart = match.range.last + 1
            val endIdx = latin.indexOf("endobj", bodyStart)
            if (endIdx > bodyStart) {
                objects[objNum] = bodyStart to endIdx
            }
        }
        if (objects.isEmpty()) return emptyMap()

        // Try traversing /Catalog -> /Pages -> /Kids for exact page order
        val catalogObjNum = objects.entries.firstOrNull { (_, range) ->
            val snippet = latin.substring(range.first, min(range.second, range.first + 512))
            Regex("""/Type\s*/Catalog\b""").containsMatchIn(snippet)
        }?.key

        val defaultMediaBox = floatArrayOf(0f, 0f, 595f, 842f)
        val inheritedBoxes = HashMap<Int, FloatArray>()

        fun collectPagesFromNode(objNum: Int, inheritedBox: FloatArray, depth: Int) {
            if (depth > 16) return
            val range = objects[objNum] ?: return
            val body = latin.substring(range.first, min(range.second, range.first + 4096))
            val ownBox = parseMediaBox(body) ?: inheritedBox
            val kidsMatch = Regex("""/Kids\s*\[([^\]]*)]""").find(body)
            if (kidsMatch != null) {
                val kidRefs = Regex("""(\d+)\s+\d+\s+R""").findAll(kidsMatch.groupValues[1])
                    .mapNotNull { it.groupValues[1].toIntOrNull() }
                    .toList()
                for (kid in kidRefs) {
                    collectPagesFromNode(kid, ownBox, depth + 1)
                }
            } else if (Regex("""/Type\s*/Page(?![sA-Za-z])""").containsMatchIn(body)) {
                orderedPageObjNums.add(objNum)
                inheritedBoxes[objNum] = ownBox
            }
        }

        if (catalogObjNum != null) {
            val catRange = objects[catalogObjNum]
            if (catRange != null) {
                val catBody = latin.substring(catRange.first, min(catRange.second, catRange.first + 1024))
                val pagesRef = Regex("""/Pages\s+(\d+)\s+\d+\s+R""").find(catBody)?.groupValues?.get(1)?.toIntOrNull()
                if (pagesRef != null) {
                    collectPagesFromNode(pagesRef, defaultMediaBox, 0)
                }
            }
        }

        // Fallback: scan objects in document order for /Type /Page
        if (orderedPageObjNums.isEmpty()) {
            objects.entries.sortedBy { it.value.first }.forEach { (objNum, range) ->
                val head = latin.substring(range.first, min(range.second, range.first + 1024))
                if (Regex("""/Type\s*/Page(?![sA-Za-z])""").containsMatchIn(head)) {
                    orderedPageObjNums.add(objNum)
                    inheritedBoxes[objNum] = parseMediaBox(head) ?: defaultMediaBox
                }
            }
        }

        val result = LinkedHashMap<Int, List<PdfDetectedTextBlock>>()
        orderedPageObjNums.forEachIndexed { pageIdx, pageObjNum ->
            val range = objects[pageObjNum] ?: return@forEachIndexed
            val pageDict = latin.substring(range.first, min(range.second, range.first + 4096))
            val mediaBox = parseMediaBox(pageDict) ?: inheritedBoxes[pageObjNum] ?: defaultMediaBox
            val pageW = (mediaBox[2] - mediaBox[0]).takeIf { it > 10f } ?: 595f
            val pageH = (mediaBox[3] - mediaBox[1]).takeIf { it > 10f } ?: 842f

            val contentRefs = extractContentObjRefs(pageDict)
            if (contentRefs.isEmpty()) return@forEachIndexed

            val combinedStream = StringBuilder()
            for (cRef in contentRefs) {
                val streamText = readObjectStreamText(rawBytes, latin, objects[cRef] ?: continue)
                if (streamText.isNotEmpty()) {
                    combinedStream.append(streamText).append('\n')
                }
            }
            if (combinedStream.isNotEmpty()) {
                val blocks = parseContentStreamToBlocks(
                    stream = combinedStream.toString(),
                    pageIdx = pageIdx,
                    boxLeft = mediaBox[0],
                    boxBottom = mediaBox[1],
                    pageW = pageW,
                    pageH = pageH
                )
                if (blocks.isNotEmpty()) {
                    result[pageIdx] = blocks
                }
            }
        }
        return result
    }

    /**
     * Samples pixels around the perimeter of a region on a rendered page bitmap to match
     * the underlying paper/background color seamlessly when replacing text.
     */
    fun sampleBitmapBackgroundColor(
        bitmap: Bitmap?,
        xNorm: Float,
        yNorm: Float,
        widthNorm: Float,
        heightNorm: Float
    ): Int {
        if (bitmap == null || bitmap.isRecycled || bitmap.width < 4 || bitmap.height < 4) {
            return Color.WHITE
        }
        return runCatching {
            val w = bitmap.width
            val h = bitmap.height
            val left = (xNorm * w).roundToInt().coerceIn(1, w - 2)
            val top = (yNorm * h).roundToInt().coerceIn(1, h - 2)
            val right = ((xNorm + widthNorm) * w).roundToInt().coerceIn(left + 1, w - 1)
            val bottom = ((yNorm + heightNorm) * h).roundToInt().coerceIn(top + 1, h - 1)

            val samples = mutableListOf<Int>()
            val probePoints = listOf(
                (left - 2).coerceAtLeast(0) to top,
                (left - 2).coerceAtLeast(0) to ((top + bottom) / 2),
                (right + 2).coerceAtMost(w - 1) to top,
                (right + 2).coerceAtMost(w - 1) to ((top + bottom) / 2),
                ((left + right) / 2) to (top - 2).coerceAtLeast(0),
                ((left + right) / 2) to (bottom + 2).coerceAtMost(h - 1),
                left to (top - 1).coerceAtLeast(0),
                right to (bottom + 1).coerceAtMost(h - 1)
            )
            probePoints.forEach { (px, py) ->
                samples.add(bitmap.getPixel(px.coerceIn(0, w - 1), py.coerceIn(0, h - 1)))
            }
            if (samples.isEmpty()) return Color.WHITE
            // Pick the brightest/median background pixel (avoids dark text strokes)
            val sortedByLuma = samples.sortedBy { c ->
                0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)
            }
            sortedByLuma[(sortedByLuma.size * 3 / 4).coerceIn(0, sortedByLuma.lastIndex)]
        }.getOrDefault(Color.WHITE)
    }

    private fun parseMediaBox(dict: String): FloatArray? {
        val m = Regex("""/MediaBox\s*\[\s*(-?\d+(?:\.\d+)?)\s+(-?\d+(?:\.\d+)?)\s+(-?\d+(?:\.\d+)?)\s+(-?\d+(?:\.\d+)?)\s*]""")
            .find(dict) ?: return null
        val x0 = m.groupValues[1].toFloatOrNull() ?: return null
        val y0 = m.groupValues[2].toFloatOrNull() ?: return null
        val x1 = m.groupValues[3].toFloatOrNull() ?: return null
        val y1 = m.groupValues[4].toFloatOrNull() ?: return null
        return floatArrayOf(x0, y0, x1, y1)
    }

    private fun extractContentObjRefs(pageDict: String): List<Int> {
        val arrayMatch = Regex("""/Contents\s*\[([^\]]*)]""").find(pageDict)
        if (arrayMatch != null) {
            return Regex("""(\d+)\s+\d+\s+R""").findAll(arrayMatch.groupValues[1])
                .mapNotNull { it.groupValues[1].toIntOrNull() }
                .toList()
        }
        val singleMatch = Regex("""/Contents\s+(\d+)\s+\d+\s+R""").find(pageDict)
        val single = singleMatch?.groupValues?.get(1)?.toIntOrNull()
        return if (single != null) listOf(single) else emptyList()
    }

    private fun readObjectStreamText(
        rawBytes: ByteArray,
        latin: String,
        range: Pair<Int, Int>
    ): String {
        val objStart = range.first
        val objEnd = range.second
        var searchFrom = objStart
        var streamKeywordIdx = -1
        while (searchFrom < objEnd) {
            val cand = latin.indexOf("stream", searchFrom)
            if (cand < 0 || cand >= objEnd) break
            val prevOk = cand == objStart || latin[cand - 1].isWhitespace() || latin[cand - 1] == '>'
            val afterIdx = cand + 6
            val nextOk = afterIdx < objEnd && (latin[afterIdx] == '\r' || latin[afterIdx] == '\n')
            if (prevOk && nextOk) {
                streamKeywordIdx = cand
                break
            }
            searchFrom = cand + 6
        }
        if (streamKeywordIdx < 0 || streamKeywordIdx >= objEnd) return ""
        val dictHeader = latin.substring(objStart, streamKeywordIdx)
        val endStreamIdx = latin.indexOf("endstream", streamKeywordIdx + 6)
        if (endStreamIdx < 0 || endStreamIdx > objEnd) return ""

        var dataStart = streamKeywordIdx + 6
        if (dataStart < endStreamIdx && rawBytes[dataStart] == '\r'.code.toByte()) dataStart++
        if (dataStart < endStreamIdx && rawBytes[dataStart] == '\n'.code.toByte()) dataStart++
        var dataEnd = endStreamIdx
        while (dataEnd > dataStart && (rawBytes[dataEnd - 1] == '\n'.code.toByte() || rawBytes[dataEnd - 1] == '\r'.code.toByte())) {
            dataEnd--
        }
        if (dataEnd <= dataStart) return ""

        val streamBytes = rawBytes.copyOfRange(dataStart, dataEnd)
        val decoded = if (dictHeader.contains("/FlateDecode")) {
            inflateBytes(streamBytes) ?: return ""
        } else if (dictHeader.contains("/Filter")) {
            // Other filters (DCTDecode, CCITT, etc.) aren't text streams
            return ""
        } else {
            streamBytes
        }
        return String(decoded, Charsets.ISO_8859_1)
    }

    private fun inflateBytes(compressed: ByteArray): ByteArray? {
        return runCatching {
            val inflater = Inflater()
            try {
                inflater.setInput(compressed)
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (!inflater.finished() && total < MAX_DECOMPRESSED_STREAM) {
                    val count = inflater.inflate(buf)
                    if (count > 0) {
                        out.write(buf, 0, count)
                        total += count
                    } else if (inflater.needsInput() || inflater.needsDictionary()) {
                        break
                    }
                }
                out.toByteArray()
            } finally {
                inflater.end()
            }
        }.getOrNull()
    }

    private data class RawSpan(
        val xPt: Float,
        val yPt: Float,
        val fontSizePt: Float,
        val widthPt: Float,
        val text: String
    )

    private fun parseContentStreamToBlocks(
        stream: String,
        pageIdx: Int,
        boxLeft: Float,
        boxBottom: Float,
        pageW: Float,
        pageH: Float
    ): List<PdfDetectedTextBlock> {
        val spans = mutableListOf<RawSpan>()
        val tokens = tokenizePdfStream(stream)

        var inText = false
        var fontSize = 12f
        var textLeading = 14f
        var tmX = 0f
        var tmY = 0f
        var tmScaleY = 1f
        var ctmScaleX = 1f
        var ctmScaleY = 1f
        var ctmTx = 0f
        var ctmTy = 0f
        val ctmStack = ArrayDeque<FloatArray>()
        val operands = mutableListOf<PdfToken>()

        fun emitText(raw: String) {
            val cleaned = cleanReadableText(raw)
            if (cleaned.isBlank()) return
            val effectiveFont = (abs(fontSize * tmScaleY * ctmScaleY)).coerceIn(6f, 72f)
            val px = tmX * ctmScaleX + ctmTx
            val py = tmY * ctmScaleY + ctmTy
            val estWidth = (cleaned.length * effectiveFont * 0.54f).coerceAtLeast(effectiveFont * 1.4f)
            spans.add(RawSpan(px, py, effectiveFont, estWidth, cleaned))
            tmX += estWidth / abs(ctmScaleX).coerceAtLeast(0.1f)
        }

        for (tok in tokens) {
            if (tok !is PdfToken.Operator) {
                operands.add(tok)
                continue
            }
            when (tok.name) {
                "q" -> ctmStack.addLast(floatArrayOf(ctmScaleX, ctmScaleY, ctmTx, ctmTy))
                "Q" -> if (ctmStack.isNotEmpty()) {
                    val prev = ctmStack.removeLast()
                    ctmScaleX = prev[0]; ctmScaleY = prev[1]; ctmTx = prev[2]; ctmTy = prev[3]
                }
                "cm" -> if (operands.size >= 6) {
                    val a = operands[operands.size - 6].asFloat() ?: 1f
                    val d = operands[operands.size - 3].asFloat() ?: 1f
                    val e = operands[operands.size - 2].asFloat() ?: 0f
                    val f = operands[operands.size - 1].asFloat() ?: 0f
                    ctmTx += e * ctmScaleX
                    ctmTy += f * ctmScaleY
                    if (abs(a) > 0.01f) ctmScaleX *= a
                    if (abs(d) > 0.01f) ctmScaleY *= d
                }
                "BT" -> {
                    inText = true
                    tmX = 0f; tmY = 0f; tmScaleY = 1f
                }
                "ET" -> {
                    inText = false
                }
                "Tf" -> if (operands.size >= 2) {
                    val sz = operands.last().asFloat()
                    if (sz != null && abs(sz) > 0.5f) fontSize = abs(sz)
                }
                "TL" -> if (operands.isNotEmpty()) {
                    operands.last().asFloat()?.let { textLeading = it }
                }
                "Tm" -> if (operands.size >= 6) {
                    val d = operands[operands.size - 3].asFloat() ?: 1f
                    val e = operands[operands.size - 2].asFloat() ?: 0f
                    val f = operands[operands.size - 1].asFloat() ?: 0f
                    tmScaleY = if (abs(d) > 0.01f) abs(d) else 1f
                    tmX = e
                    tmY = f
                }
                "Td" -> if (operands.size >= 2) {
                    val dx = operands[operands.size - 2].asFloat() ?: 0f
                    val dy = operands[operands.size - 1].asFloat() ?: 0f
                    tmX += dx
                    tmY += dy
                }
                "TD" -> if (operands.size >= 2) {
                    val dx = operands[operands.size - 2].asFloat() ?: 0f
                    val dy = operands[operands.size - 1].asFloat() ?: 0f
                    textLeading = -dy
                    tmX += dx
                    tmY += dy
                }
                "T*" -> {
                    tmY -= textLeading
                }
                "Tj" -> if (inText && operands.isNotEmpty()) {
                    val str = (operands.last() as? PdfToken.Str)?.value
                    if (str != null) emitText(str)
                }
                "'" -> if (inText && operands.isNotEmpty()) {
                    tmY -= textLeading
                    val str = (operands.last() as? PdfToken.Str)?.value
                    if (str != null) emitText(str)
                }
                "\"" -> if (inText && operands.isNotEmpty()) {
                    tmY -= textLeading
                    val str = (operands.last() as? PdfToken.Str)?.value
                    if (str != null) emitText(str)
                }
                "TJ" -> if (inText && operands.isNotEmpty()) {
                    val arr = operands.last() as? PdfToken.Arr
                    if (arr != null) {
                        val sb = StringBuilder()
                        for (item in arr.items) {
                            when (item) {
                                is PdfToken.Str -> sb.append(item.value)
                                is PdfToken.Num -> if (item.value < -140f && sb.isNotEmpty() && !sb.endsWith(" ")) {
                                    sb.append(' ')
                                }
                                else -> Unit
                            }
                        }
                        emitText(sb.toString())
                    }
                }
            }
            operands.clear()
        }

        if (spans.isEmpty()) return emptyList()

        // Convert to normalized top-left page coords and merge spans on the same baseline
        data class NormSpan(
            var x: Float,
            var y: Float,
            var right: Float,
            var bottom: Float,
            var fontRatio: Float,
            val text: StringBuilder
        )

        val normSpans = spans.mapNotNull { sp ->
            val nx = ((sp.xPt - boxLeft) / pageW)
            // PDF y is bottom-up; baseline sits near bottom of glyph, top is y + fontSize
            val topY = (pageH - (sp.yPt - boxBottom) - sp.fontSizePt * 0.92f) / pageH
            val hNorm = (sp.fontSizePt * 1.32f / pageH).coerceIn(0.018f, 0.16f)
            val wNorm = (sp.widthPt / pageW).coerceIn(0.03f, 0.94f)
            if (nx < -0.05f || nx > 1.02f || topY < -0.05f || topY > 1.02f) return@mapNotNull null
            val cx = nx.coerceIn(0.01f, 0.95f)
            val cy = topY.coerceIn(0.01f, 0.96f)
            NormSpan(
                x = cx,
                y = cy,
                right = (cx + wNorm).coerceAtMost(0.98f),
                bottom = (cy + hNorm).coerceAtMost(0.99f),
                fontRatio = (sp.fontSizePt / pageW).coerceIn(0.014f, 0.065f),
                text = StringBuilder(sp.text)
            )
        }.sortedWith(compareBy<NormSpan> { (it.y * 50f).roundToInt() }.thenBy { it.x })

        val merged = mutableListOf<NormSpan>()
        for (sp in normSpans) {
            val prev = merged.lastOrNull()
            if (prev != null &&
                abs(prev.y - sp.y) < max(prev.bottom - prev.y, sp.bottom - sp.y) * 0.65f &&
                sp.x - prev.right < 0.08f &&
                sp.x >= prev.x - 0.02f
            ) {
                if (sp.x - prev.right > 0.008f && !prev.text.endsWith(" ") && !sp.text.startsWith(" ")) {
                    prev.text.append(' ')
                }
                prev.text.append(sp.text)
                prev.right = max(prev.right, sp.right)
                prev.y = min(prev.y, sp.y)
                prev.bottom = max(prev.bottom, sp.bottom)
                prev.fontRatio = max(prev.fontRatio, sp.fontRatio)
            } else {
                merged.add(sp)
            }
        }

        return merged.mapIndexedNotNull { idx, m ->
            val txt = m.text.toString().trim()
            if (txt.isEmpty()) return@mapIndexedNotNull null
            PdfDetectedTextBlock(
                id = "det_p${pageIdx}_$idx",
                x = (m.x - 0.005f).coerceAtLeast(0.005f),
                y = (m.y - 0.003f).coerceAtLeast(0.005f),
                width = ((m.right - m.x) + 0.016f).coerceIn(0.06f, 0.96f),
                height = ((m.bottom - m.y) + 0.006f).coerceIn(0.024f, 0.22f),
                text = txt,
                fontSizeRatio = m.fontRatio
            )
        }.take(120)
    }

    private sealed interface PdfToken {
        data class Num(val value: Float) : PdfToken
        data class Str(val value: String) : PdfToken
        data class Arr(val items: List<PdfToken>) : PdfToken
        data class Operator(val name: String) : PdfToken
        fun asFloat(): Float? = (this as? Num)?.value
    }

    private fun tokenizePdfStream(s: String): List<PdfToken> {
        val out = mutableListOf<PdfToken>()
        val n = s.length
        var i = 0

        fun readLiteralString(): String {
            i++ // skip '('
            val sb = StringBuilder()
            var depth = 1
            while (i < n && depth > 0) {
                val c = s[i++]
                when {
                    c == '\\' && i < n -> {
                        val esc = s[i++]
                        when (esc) {
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            '(', ')', '\\' -> sb.append(esc)
                            '\r' -> if (i < n && s[i] == '\n') i++
                            '\n' -> Unit
                            in '0'..'7' -> {
                                var oct = esc - '0'
                                var digits = 1
                                while (digits < 3 && i < n && s[i] in '0'..'7') {
                                    oct = oct * 8 + (s[i++] - '0')
                                    digits++
                                }
                                sb.append(oct.toChar())
                            }
                            else -> sb.append(esc)
                        }
                    }
                    c == '(' -> {
                        depth++
                        sb.append(c)
                    }
                    c == ')' -> {
                        depth--
                        if (depth > 0) sb.append(c)
                    }
                    else -> sb.append(c)
                }
            }
            return sb.toString()
        }

        fun readHexString(): String {
            i++ // skip '<'
            val hex = StringBuilder()
            while (i < n && s[i] != '>') {
                val c = s[i++]
                if (c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F') hex.append(c)
            }
            if (i < n && s[i] == '>') i++
            if (hex.length % 2 == 1) hex.append('0')
            val bytes = ByteArray(hex.length / 2) { idx ->
                hex.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
            }
            return if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            } else if (bytes.size >= 2 && bytes.size % 2 == 0 && bytes[0] == 0.toByte()) {
                String(bytes, Charsets.UTF_16BE)
            } else {
                String(bytes, Charsets.ISO_8859_1)
            }
        }

        fun readNextToken(): PdfToken? {
            while (i < n) {
                val c = s[i]
                when {
                    c.isWhitespace() -> i++
                    c == '%' -> {
                        while (i < n && s[i] != '\n' && s[i] != '\r') i++
                    }
                    c == '(' -> return PdfToken.Str(readLiteralString())
                    c == '<' -> {
                        if (i + 1 < n && s[i + 1] == '<') {
                            // skip dictionary << ... >>
                            i += 2
                            var d = 1
                            while (i + 1 < n && d > 0) {
                                if (s[i] == '<' && s[i + 1] == '<') { d++; i += 2 }
                                else if (s[i] == '>' && s[i + 1] == '>') { d--; i += 2 }
                                else i++
                            }
                            if (d > 0) i = n
                        } else {
                            return PdfToken.Str(readHexString())
                        }
                    }
                    c == '[' -> {
                        i++
                        val items = mutableListOf<PdfToken>()
                        while (i < n) {
                            while (i < n && s[i].isWhitespace()) i++
                            if (i < n && s[i] == ']') { i++; break }
                            val sub = readNextToken() ?: break
                            items.add(sub)
                        }
                        return PdfToken.Arr(items)
                    }
                    c == ']' || c == '>' -> { i++ }
                    c == '/' -> {
                        val start = i++
                        while (i < n && !s[i].isWhitespace() && s[i] !in "()<>[]{}/%") i++
                        return PdfToken.Str(s.substring(start, i))
                    }
                    else -> {
                        val start = i
                        while (i < n && !s[i].isWhitespace() && s[i] !in "()<>[]{}/%") i++
                        val word = s.substring(start, i)
                        val num = word.toFloatOrNull()
                        return if (num != null) PdfToken.Num(num) else PdfToken.Operator(word)
                    }
                }
            }
            return null
        }

        while (i < n) {
            val tok = readNextToken() ?: break
            out.add(tok)
        }
        return out
    }

    private fun cleanReadableText(raw: String): String {
        val sb = StringBuilder(raw.length)
        var printable = 0
        var total = 0
        for (ch in raw) {
            if (ch == '\r' || ch == '\n' || ch == '\t') {
                sb.append(' ')
                continue
            }
            total++
            if (ch.code in 0x20..0x7E || (ch.code >= 0xA0 && ch.isLetterOrDigit())) {
                sb.append(ch)
                printable++
            }
        }
        val res = sb.toString().replace(Regex("\\s+"), " ").trim()
        if (res.isEmpty()) return ""
        if (total > 0 && printable.toFloat() / total.toFloat() < 0.7f) return ""
        return res
    }
}
