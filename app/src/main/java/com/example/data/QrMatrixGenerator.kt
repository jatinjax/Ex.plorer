package com.example.data

/**
 * Pure-Kotlin ISO/IEC 18004 QR Code matrix generator (Byte mode, ECC Level L, Versions 1..6).
 * Generates scannable QR matrices for LocalSend Share-via-Link URLs with zero external dependencies.
 */
object QrMatrixGenerator {

    private val GF_EXP = IntArray(512)
    private val GF_LOG = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            GF_EXP[i] = x
            GF_LOG[x] = i
            x = x shl 1
            if (x and 0x100 != 0) x = x xor 0x11D
        }
        for (i in 255 until 512) {
            GF_EXP[i] = GF_EXP[i - 255]
        }
    }

    private data class VersionSpec(
        val version: Int,
        val size: Int,
        val blocks: Int,
        val dataPerBlock: Int,
        val eccPerBlock: Int,
        val alignmentCenters: IntArray,
        val remainderBits: Int
    ) {
        val totalDataCodewords: Int get() = blocks * dataPerBlock
    }

    // ECC Level L specs for QR Versions 1..6
    private val SPECS = listOf(
        VersionSpec(1, 21, 1, 19, 7, intArrayOf(), 0),
        VersionSpec(2, 25, 1, 34, 10, intArrayOf(6, 18), 7),
        VersionSpec(3, 29, 1, 55, 15, intArrayOf(6, 22), 7),
        VersionSpec(4, 33, 1, 80, 20, intArrayOf(6, 26), 7),
        VersionSpec(5, 37, 1, 108, 26, intArrayOf(6, 30), 7),
        VersionSpec(6, 41, 2, 68, 18, intArrayOf(6, 34), 7)
    )

    fun encode(text: String): Array<BooleanArray> {
        val rawBytes = text.toByteArray(Charsets.UTF_8)
        val spec = SPECS.firstOrNull { rawBytes.size + 2 <= it.totalDataCodewords }
            ?: SPECS.last()
        val payloadBytes = rawBytes.take((spec.totalDataCodewords - 2).coerceAtLeast(1)).toByteArray()

        val dataCodewords = buildDataCodewords(payloadBytes, spec)
        val finalCodewords = interleaveWithEcc(dataCodewords, spec)
        val totalBits = finalCodewords.size * 8 + spec.remainderBits

        val size = spec.size
        val isFunction = Array(size) { BooleanArray(size) }
        val baseModules = Array(size) { BooleanArray(size) }

        placeFunctionPatterns(spec, baseModules, isFunction)
        placeDataBits(finalCodewords, totalBits, baseModules, isFunction, size)

        var bestMask = 0
        var bestPenalty = Int.MAX_VALUE
        var bestMatrix = baseModules

        for (mask in 0..7) {
            val candidate = Array(size) { r -> baseModules[r].copyOf() }
            applyMask(candidate, isFunction, size, mask)
            placeFormatInfo(candidate, size, eccBits = 0b01, mask = mask)
            val penalty = computePenalty(candidate, size)
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestMask = mask
                bestMatrix = candidate
            }
        }
        return bestMatrix
    }

    private fun buildDataCodewords(payload: ByteArray, spec: VersionSpec): IntArray {
        val bits = ArrayList<Int>(spec.totalDataCodewords * 8)
        fun pushBits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) {
                bits.add((value ushr i) and 1)
            }
        }
        // Byte mode indicator (0100) + 8-bit char count (valid for Versions 1..9)
        pushBits(0b0100, 4)
        pushBits(payload.size, 8)
        for (b in payload) {
            pushBits(b.toInt() and 0xFF, 8)
        }
        val maxBits = spec.totalDataCodewords * 8
        val terminator = (maxBits - bits.size).coerceAtMost(4)
        pushBits(0, terminator)
        while (bits.size % 8 != 0) bits.add(0)

        val out = IntArray(spec.totalDataCodewords)
        var idx = 0
        var i = 0
        while (i + 7 < bits.size && idx < out.size) {
            var v = 0
            for (k in 0..7) v = (v shl 1) or bits[i + k]
            out[idx++] = v
            i += 8
        }
        var padToggle = true
        while (idx < out.size) {
            out[idx++] = if (padToggle) 0xEC else 0x11
            padToggle = !padToggle
        }
        return out
    }

    private fun interleaveWithEcc(data: IntArray, spec: VersionSpec): IntArray {
        val gen = rsGeneratorPoly(spec.eccPerBlock)
        val dataBlocks = Array(spec.blocks) { b ->
            data.copyOfRange(b * spec.dataPerBlock, (b + 1) * spec.dataPerBlock)
        }
        val eccBlocks = Array(spec.blocks) { b ->
            rsRemainder(dataBlocks[b], gen, spec.eccPerBlock)
        }
        val out = IntArray(spec.blocks * (spec.dataPerBlock + spec.eccPerBlock))
        var k = 0
        for (i in 0 until spec.dataPerBlock) {
            for (b in 0 until spec.blocks) out[k++] = dataBlocks[b][i]
        }
        for (i in 0 until spec.eccPerBlock) {
            for (b in 0 until spec.blocks) out[k++] = eccBlocks[b][i]
        }
        return out
    }

    private fun gfMul(a: Int, b: Int): Int {
        if (a == 0 || b == 0) return 0
        return GF_EXP[GF_LOG[a] + GF_LOG[b]]
    }

    private fun rsGeneratorPoly(degree: Int): IntArray {
        var poly = IntArray(degree)
        poly[degree - 1] = 1
        var root = 1
        for (i in 0 until degree) {
            for (j in 0 until degree) {
                poly[j] = gfMul(poly[j], root)
                if (j + 1 < degree) poly[j] = poly[j] xor poly[j + 1]
            }
            root = gfMul(root, 0x02)
        }
        return poly
    }

    private fun rsRemainder(data: IntArray, gen: IntArray, eccLen: Int): IntArray {
        val rem = IntArray(eccLen)
        for (b in data) {
            val factor = b xor rem[0]
            System.arraycopy(rem, 1, rem, 0, eccLen - 1)
            rem[eccLen - 1] = 0
            for (i in 0 until eccLen) {
                rem[i] = rem[i] xor gfMul(gen[i], factor)
            }
        }
        return rem
    }

    private fun placeFunctionPatterns(
        spec: VersionSpec,
        modules: Array<BooleanArray>,
        isFunction: Array<BooleanArray>
    ) {
        val size = spec.size
        fun setFunc(r: Int, c: Int, dark: Boolean) {
            if (r in 0 until size && c in 0 until size) {
                modules[r][c] = dark
                isFunction[r][c] = true
            }
        }

        // Timing patterns
        for (i in 0 until size) {
            setFunc(6, i, i % 2 == 0)
            setFunc(i, 6, i % 2 == 0)
        }

        // Finder patterns + separators
        fun drawFinder(topR: Int, leftC: Int) {
            for (dr in -1..7) {
                for (dc in -1..7) {
                    val r = topR + dr
                    val c = leftC + dc
                    if (r !in 0 until size || c !in 0 until size) continue
                    val dist = maxOf(kotlin.math.abs(dr - 3), kotlin.math.abs(dc - 3))
                    val dark = dist != 2 && dist != 4
                    setFunc(r, c, dark)
                }
            }
        }
        drawFinder(0, 0)
        drawFinder(0, size - 7)
        drawFinder(size - 7, 0)

        // Alignment patterns
        val centers = spec.alignmentCenters
        for (cr in centers) {
            for (cc in centers) {
                if ((cr <= 8 && cc <= 8) || (cr <= 8 && cc >= size - 9) || (cr >= size - 9 && cc <= 8)) continue
                for (dr in -2..2) {
                    for (dc in -2..2) {
                        val dist = maxOf(kotlin.math.abs(dr), kotlin.math.abs(dc))
                        setFunc(cr + dr, cc + dc, dist != 1)
                    }
                }
            }
        }

        // Reserve format info strips & dark module
        for (i in 0..8) {
            if (i != 6) {
                isFunction[8][i] = true
                isFunction[i][8] = true
            }
        }
        for (i in 0..7) {
            isFunction[8][size - 1 - i] = true
            isFunction[size - 1 - i][8] = true
        }
        setFunc(size - 8, 8, true)
    }

    private fun placeDataBits(
        codewords: IntArray,
        totalBits: Int,
        modules: Array<BooleanArray>,
        isFunction: Array<BooleanArray>,
        size: Int
    ) {
        var bitIdx = 0
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right--
            for (vert in 0 until size) {
                val upward = ((right + 1) and 2) == 0
                val r = if (upward) size - 1 - vert else vert
                for (dx in 0..1) {
                    val c = right - dx
                    if (!isFunction[r][c]) {
                        val dark = if (bitIdx < codewords.size * 8) {
                            ((codewords[bitIdx ushr 3] ushr (7 - (bitIdx and 7))) and 1) != 0
                        } else false
                        modules[r][c] = dark
                        bitIdx++
                    }
                }
            }
            right -= 2
        }
    }

    private fun applyMask(
        modules: Array<BooleanArray>,
        isFunction: Array<BooleanArray>,
        size: Int,
        mask: Int
    ) {
        for (r in 0 until size) {
            for (c in 0 until size) {
                if (isFunction[r][c]) continue
                val invert = when (mask) {
                    0 -> (r + c) % 2 == 0
                    1 -> r % 2 == 0
                    2 -> c % 3 == 0
                    3 -> (r + c) % 3 == 0
                    4 -> (r / 2 + c / 3) % 2 == 0
                    5 -> (r * c) % 2 + (r * c) % 3 == 0
                    6 -> ((r * c) % 2 + (r * c) % 3) % 2 == 0
                    7 -> ((r + c) % 2 + (r * c) % 3) % 2 == 0
                    else -> false
                }
                if (invert) modules[r][c] = !modules[r][c]
            }
        }
    }

    private fun placeFormatInfo(modules: Array<BooleanArray>, size: Int, eccBits: Int, mask: Int) {
        val data = (eccBits shl 3) or mask
        var rem = data
        repeat(10) {
            rem = (rem shl 1) xor (((rem ushr 9) and 1) * 0x537)
        }
        val bits = ((data shl 10) or rem) xor 0x5412

        for (i in 0..5) modules[8][i] = ((bits ushr i) and 1) != 0
        modules[8][7] = ((bits ushr 6) and 1) != 0
        modules[8][8] = ((bits ushr 7) and 1) != 0
        modules[7][8] = ((bits ushr 8) and 1) != 0
        for (i in 9..14) modules[14 - i][8] = ((bits ushr i) and 1) != 0

        for (i in 0..7) modules[size - 1 - i][8] = ((bits ushr i) and 1) != 0
        for (i in 8..14) modules[8][size - 15 + i] = ((bits ushr i) and 1) != 0
        modules[size - 8][8] = true
    }

    private fun computePenalty(modules: Array<BooleanArray>, size: Int): Int {
        var score = 0
        for (r in 0 until size) {
            var runColor = modules[r][0]
            var runLen = 1
            for (c in 1 until size) {
                if (modules[r][c] == runColor) {
                    runLen++
                } else {
                    if (runLen >= 5) score += 3 + (runLen - 5)
                    runColor = modules[r][c]
                    runLen = 1
                }
            }
            if (runLen >= 5) score += 3 + (runLen - 5)
        }
        for (c in 0 until size) {
            var runColor = modules[0][c]
            var runLen = 1
            for (r in 1 until size) {
                if (modules[r][c] == runColor) {
                    runLen++
                } else {
                    if (runLen >= 5) score += 3 + (runLen - 5)
                    runColor = modules[r][c]
                    runLen = 1
                }
            }
            if (runLen >= 5) score += 3 + (runLen - 5)
        }
        for (r in 0 until size - 1) {
            for (c in 0 until size - 1) {
                val color = modules[r][c]
                if (modules[r][c + 1] == color && modules[r + 1][c] == color && modules[r + 1][c + 1] == color) {
                    score += 3
                }
            }
        }
        return score
    }
}
