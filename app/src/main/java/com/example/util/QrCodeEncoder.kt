package com.example.util

/**
 * Pure-Kotlin ISO/IEC 18004 QR Code encoder (Byte mode, Error Correction Level M, Versions 1..6).
 * Generates genuinely scannable QR matrices for local HTTP/HTTPS URLs without external dependencies.
 */
object QrCodeEncoder {

    data class QrMatrix(val size: Int, val modules: BooleanArray) {
        fun get(row: Int, col: Int): Boolean = modules[row * size + col]
    }

    private data class VersionSpec(
        val version: Int,
        val size: Int,
        val dataCodewords: Int,
        val ecPerBlock: Int,
        val numBlocks: Int,
        val alignments: IntArray
    )

    // Standard ISO/IEC 18004 Table 9 specs for Error Correction Level M (uniform blocks for V1..V6)
    private val SPECS_M = listOf(
        VersionSpec(1, 21, 16, 10, 1, intArrayOf()),
        VersionSpec(2, 25, 28, 16, 1, intArrayOf(6, 18)),
        VersionSpec(3, 29, 44, 26, 1, intArrayOf(6, 22)),
        VersionSpec(4, 33, 64, 18, 2, intArrayOf(6, 26)),
        VersionSpec(5, 37, 86, 24, 2, intArrayOf(6, 30)),
        VersionSpec(6, 41, 108, 16, 4, intArrayOf(6, 34))
    )

    // Precomputed BCH(15,5) format strings for EC Level M (bits 00) masked with 0x5412
    private val FORMAT_BITS_M = intArrayOf(
        0x5412, 0x5125, 0x5E7C, 0x5B4B, 0x45F9, 0x40CE, 0x4F97, 0x4AA0
    )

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

    fun encode(text: String): QrMatrix? {
        val rawBytes = text.toByteArray(Charsets.UTF_8)
        // Byte mode header = 4 bits (0100) + 8-bit length (for V1..V9) = 12 bits + 4 terminator bits
        val spec = SPECS_M.firstOrNull { rawBytes.size + 2 <= it.dataCodewords } ?: return null

        val dataBits = ArrayList<Int>(spec.dataCodewords * 8)
        fun appendBits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) {
                dataBits.add((value ushr i) and 1)
            }
        }

        // Mode indicator: Byte (0100)
        appendBits(0b0100, 4)
        // Character count indicator (8 bits for versions 1..9)
        appendBits(rawBytes.size, 8)
        for (b in rawBytes) {
            appendBits(b.toInt() and 0xFF, 8)
        }

        val capacityBits = spec.dataCodewords * 8
        val terminator = minOf(4, capacityBits - dataBits.size)
        appendBits(0, terminator)
        while (dataBits.size % 8 != 0) dataBits.add(0)

        val dataCodewords = IntArray(spec.dataCodewords)
        var cwIdx = 0
        for (i in dataBits.indices step 8) {
            var v = 0
            for (j in 0 until 8) v = (v shl 1) or dataBits[i + j]
            dataCodewords[cwIdx++] = v
        }
        var padToggle = true
        while (cwIdx < spec.dataCodewords) {
            dataCodewords[cwIdx++] = if (padToggle) 0xEC else 0x11
            padToggle = !padToggle
        }

        // Split into uniform blocks & compute Reed-Solomon EC codewords
        val blockDataLen = spec.dataCodewords / spec.numBlocks
        val dataBlocks = Array(spec.numBlocks) { b ->
            dataCodewords.copyOfRange(b * blockDataLen, (b + 1) * blockDataLen)
        }
        val genPoly = rsGeneratorPoly(spec.ecPerBlock)
        val ecBlocks = Array(spec.numBlocks) { b ->
            rsComputeEc(dataBlocks[b], genPoly, spec.ecPerBlock)
        }

        // Interleave data codewords, then EC codewords
        val finalStream = ArrayList<Int>(spec.dataCodewords + spec.numBlocks * spec.ecPerBlock)
        for (i in 0 until blockDataLen) {
            for (b in 0 until spec.numBlocks) finalStream.add(dataBlocks[b][i])
        }
        for (i in 0 until spec.ecPerBlock) {
            for (b in 0 until spec.numBlocks) finalStream.add(ecBlocks[b][i])
        }

        // Build base function-module grid
        val n = spec.size
        val isFunction = BooleanArray(n * n)
        val baseModules = BooleanArray(n * n)

        fun setFunc(r: Int, c: Int, dark: Boolean) {
            if (r in 0 until n && c in 0 until n) {
                baseModules[r * n + c] = dark
                isFunction[r * n + c] = true
            }
        }

        // Finder patterns + separators
        fun placeFinder(top: Int, left: Int) {
            for (dr in -1..7) {
                for (dc in -1..7) {
                    val r = top + dr
                    val c = left + dc
                    if (r !in 0 until n || c !in 0 until n) continue
                    val dark = dr in 0..6 && dc in 0..6 && (
                        dr == 0 || dr == 6 || dc == 0 || dc == 6 ||
                            (dr in 2..4 && dc in 2..4)
                        )
                    setFunc(r, c, dark)
                }
            }
        }
        placeFinder(0, 0)
        placeFinder(0, n - 7)
        placeFinder(n - 7, 0)

        // Timing patterns
        for (i in 8 until n - 8) {
            val dark = i % 2 == 0
            setFunc(6, i, dark)
            setFunc(i, 6, dark)
        }

        // Alignment patterns
        for (ar in spec.alignments) {
            for (ac in spec.alignments) {
                if (isFunction[ar * n + ac]) continue
                for (dr in -2..2) {
                    for (dc in -2..2) {
                        val dark = dr == -2 || dr == 2 || dc == -2 || dc == 2 || (dr == 0 && dc == 0)
                        setFunc(ar + dr, ac + dc, dark)
                    }
                }
            }
        }

        // Reserve format info strips & dark module
        for (i in 0..8) {
            if (i != 6) {
                isFunction[8 * n + i] = true
                isFunction[i * n + 8] = true
            }
        }
        for (i in n - 8 until n) {
            isFunction[8 * n + i] = true
            isFunction[i * n + 8] = true
        }
        setFunc(4 * spec.version + 9, 8, true) // Dark module

        // Place data bits in upward/downward zigzag
        var bitIndex = 0
        val totalBits = finalStream.size * 8
        var col = n - 1
        var upward = true
        while (col > 0) {
            if (col == 6) col-- // Skip vertical timing column
            for (step in 0 until n) {
                val r = if (upward) n - 1 - step else step
                for (dx in 0..1) {
                    val c = col - dx
                    if (!isFunction[r * n + c]) {
                        val dark = if (bitIndex < totalBits) {
                            val cw = finalStream[bitIndex ushr 3]
                            ((cw ushr (7 - (bitIndex and 7))) and 1) == 1
                        } else {
                            false
                        }
                        baseModules[r * n + c] = dark
                        bitIndex++
                    }
                }
            }
            upward = !upward
            col -= 2
        }

        // Evaluate all 8 mask patterns and pick lowest penalty
        var bestMask = 0
        var bestPenalty = Int.MAX_VALUE
        var bestGrid = baseModules

        for (mask in 0 until 8) {
            val candidate = baseModules.copyOf()
            for (r in 0 until n) {
                for (c in 0 until n) {
                    if (!isFunction[r * n + c] && shouldInvert(mask, r, c)) {
                        candidate[r * n + c] = !candidate[r * n + c]
                    }
                }
            }
            applyFormatBits(candidate, n, FORMAT_BITS_M[mask])
            val penalty = computePenalty(candidate, n)
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestMask = mask
                bestGrid = candidate
            }
        }

        @Suppress("UNUSED_VARIABLE")
        val chosen = bestMask
        return QrMatrix(n, bestGrid)
    }

    private fun shouldInvert(mask: Int, r: Int, c: Int): Boolean = when (mask) {
        0 -> (r + c) % 2 == 0
        1 -> r % 2 == 0
        2 -> c % 3 == 0
        3 -> (r + c) % 3 == 0
        4 -> ((r / 2) + (c / 3)) % 2 == 0
        5 -> ((r * c) % 2) + ((r * c) % 3) == 0
        6 -> (((r * c) % 2) + ((r * c) % 3)) % 2 == 0
        7 -> (((r + c) % 2) + ((r * c) % 3)) % 2 == 0
        else -> false
    }

    private fun applyFormatBits(grid: BooleanArray, n: Int, bits: Int) {
        fun bit(idx: Int): Boolean = ((bits ushr idx) and 1) == 1
        // Horizontal copy (bits 14..0 -> left to right skipping col 6, second half right edge)
        val row8Cols = intArrayOf(0, 1, 2, 3, 4, 5, 7, 8, n - 7, n - 6, n - 5, n - 4, n - 3, n - 2, n - 1)
        for (i in 0 until 15) {
            val dark = bit(14 - i)
            grid[8 * n + row8Cols[i]] = dark
        }
        // Vertical copy
        val col8Rows = intArrayOf(n - 1, n - 2, n - 3, n - 4, n - 5, n - 6, n - 7, 8, 7, 5, 4, 3, 2, 1, 0)
        for (i in 0 until 15) {
            val dark = bit(14 - i)
            grid[col8Rows[i] * n + 8] = dark
        }
    }

    private fun computePenalty(grid: BooleanArray, n: Int): Int {
        var score = 0
        // Rule 1: adjacent runs >= 5
        for (r in 0 until n) {
            var runColor = grid[r * n]
            var runLen = 1
            for (c in 1 until n) {
                val cur = grid[r * n + c]
                if (cur == runColor) runLen++ else {
                    if (runLen >= 5) score += runLen - 2
                    runColor = cur
                    runLen = 1
                }
            }
            if (runLen >= 5) score += runLen - 2
        }
        for (c in 0 until n) {
            var runColor = grid[c]
            var runLen = 1
            for (r in 1 until n) {
                val cur = grid[r * n + c]
                if (cur == runColor) runLen++ else {
                    if (runLen >= 5) score += runLen - 2
                    runColor = cur
                    runLen = 1
                }
            }
            if (runLen >= 5) score += runLen - 2
        }
        // Rule 2: 2x2 blocks
        for (r in 0 until n - 1) {
            for (c in 0 until n - 1) {
                val v = grid[r * n + c]
                if (v == grid[r * n + c + 1] && v == grid[(r + 1) * n + c] && v == grid[(r + 1) * n + c + 1]) {
                    score += 3
                }
            }
        }
        // Rule 4: dark ratio balance
        val darkCount = grid.count { it }
        val pct = (darkCount * 100) / (n * n)
        score += (kotlin.math.abs(pct - 50) / 5) * 10
        return score
    }

    private fun gfMul(a: Int, b: Int): Int =
        if (a == 0 || b == 0) 0 else GF_EXP[GF_LOG[a] + GF_LOG[b]]

    private fun rsGeneratorPoly(degree: Int): IntArray {
        var poly = intArrayOf(1)
        for (i in 0 until degree) {
            val next = IntArray(poly.size + 1)
            val root = GF_EXP[i]
            for (j in poly.indices) {
                next[j] = next[j] xor poly[j]
                next[j + 1] = next[j + 1] xor gfMul(poly[j], root)
            }
            poly = next
        }
        return poly
    }

    private fun rsComputeEc(data: IntArray, genPoly: IntArray, ecLen: Int): IntArray {
        val rem = IntArray(ecLen)
        for (b in data) {
            val factor = b xor rem[0]
            System.arraycopy(rem, 1, rem, 0, ecLen - 1)
            rem[ecLen - 1] = 0
            if (factor != 0) {
                for (j in 0 until ecLen) {
                    rem[j] = rem[j] xor gfMul(genPoly[j + 1], factor)
                }
            }
        }
        return rem
    }
}
