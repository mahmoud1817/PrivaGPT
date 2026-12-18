package com.privagpt.mobile.features.qrstudio

/**
 * Pure Kotlin ISO/IEC 18004 Byte-Mode (UTF-8) QR Code Encoder (Versions 1..8, ECC Level L)
 * plus Wi-Fi / vCard / URI payload builders and semantic inspector.
 */
data class QrMatrix(
    val version: Int,
    val size: Int,
    val modules: BooleanArray
) {
    fun get(x: Int, y: Int): Boolean = modules[y * size + x]
}

enum class QrPayloadKind(val labelAr: String) {
    WIFI("📶 شبكة Wi-Fi"),
    VCARD("👤 بطاقة اتصال (vCard)"),
    URL("🔗 رابط ويب"),
    PHONE("📞 رقم هاتف"),
    EMAIL("✉️ بريد إلكتروني"),
    SMS("💬 رسالة SMS"),
    TEXT("📝 نص عادي")
}

data class ParsedQrInfo(
    val kind: QrPayloadKind,
    val title: String,
    val details: Map<String, String>
)

object QrStudioEngine {

    private data class VersionSpec(
        val version: Int,
        val totalCodewords: Int,
        val ecPerBlock: Int,
        val numBlocks: Int,
        val alignCenters: IntArray,
        val remainderBits: Int
    ) {
        val dataCodewords: Int get() = totalCodewords - ecPerBlock * numBlocks
        val maxByteCapacity: Int get() = (dataCodewords * 8 - 12) / 8
    }

    // Verified ISO/IEC 18004 Table 7 & Table 9 (ECC Level L)
    private val VERSION_SPECS = listOf(
        VersionSpec(1, 26, 7, 1, intArrayOf(), 0),
        VersionSpec(2, 44, 10, 1, intArrayOf(6, 18), 7),
        VersionSpec(3, 70, 15, 1, intArrayOf(6, 22), 7),
        VersionSpec(4, 100, 20, 1, intArrayOf(6, 26), 7),
        VersionSpec(5, 134, 26, 1, intArrayOf(6, 30), 7),
        VersionSpec(6, 172, 18, 2, intArrayOf(6, 34), 7),
        VersionSpec(7, 196, 20, 2, intArrayOf(6, 22, 38), 0),
        VersionSpec(8, 242, 24, 2, intArrayOf(6, 24, 42), 0)
    )

    // GF(256) with primitive polynomial x^8 + x^4 + x^3 + x^2 + 1 (0x11D)
    private val GF_EXP = IntArray(512)
    private val GF_LOG = IntArray(256)

    init {
        var v = 1
        for (i in 0 until 255) {
            GF_EXP[i] = v
            GF_EXP[i + 255] = v
            GF_LOG[v] = i
            v = v shl 1
            if (v and 0x100 != 0) v = v xor 0x11D
        }
        GF_EXP[510] = GF_EXP[0]
        GF_EXP[511] = GF_EXP[1]
    }

    internal fun gfMul(a: Int, b: Int): Int {
        if (a == 0 || b == 0) return 0
        return GF_EXP[GF_LOG[a] + GF_LOG[b]]
    }

    internal fun gfPow(exp: Int): Int = GF_EXP[((exp % 255) + 255) % 255]

    internal fun computeReedSolomonEc(data: IntArray, ecCount: Int): IntArray {
        val gen = rsGeneratorPoly(ecCount)
        val buffer = IntArray(data.size + ecCount)
        System.arraycopy(data, 0, buffer, 0, data.size)
        for (i in data.indices) {
            val factor = buffer[i]
            if (factor != 0) {
                for (j in gen.indices) {
                    buffer[i + j] = buffer[i + j] xor gfMul(gen[j], factor)
                }
            }
        }
        return buffer.copyOfRange(data.size, buffer.size)
    }

    private fun rsGeneratorPoly(degree: Int): IntArray {
        var poly = intArrayOf(1)
        for (i in 0 until degree) {
            val factor = intArrayOf(1, GF_EXP[i])
            val next = IntArray(poly.size + 1)
            for (pIdx in poly.indices) {
                for (fIdx in factor.indices) {
                    next[pIdx + fIdx] = next[pIdx + fIdx] xor gfMul(poly[pIdx], factor[fIdx])
                }
            }
            poly = next
        }
        return poly
    }

    fun encode(text: String): QrMatrix {
        val rawBytes = text.toByteArray(Charsets.UTF_8)
        val maxCap = VERSION_SPECS.last().maxByteCapacity
        val payload = if (rawBytes.size > maxCap) rawBytes.copyOf(maxCap) else rawBytes
        val spec = VERSION_SPECS.firstOrNull { payload.size <= it.maxByteCapacity } ?: VERSION_SPECS.last()

        val allCodewords = buildInterleavedCodewords(payload, spec)
        val size = 17 + 4 * spec.version
        val isFunction = BooleanArray(size * size)
        val baseModules = BooleanArray(size * size)

        placeFunctionPatterns(spec, size, baseModules, isFunction)

        var bestMask = 0
        var bestScore = Int.MAX_VALUE
        var bestGrid = baseModules

        for (mask in 0..7) {
            val candidate = baseModules.copyOf()
            placeDataAndApplyMask(candidate, isFunction, size, allCodewords, spec.remainderBits, mask)
            drawFormatInfo(candidate, size, mask)
            val score = evaluatePenalty(candidate, size)
            if (score < bestScore) {
                bestScore = score
                bestMask = mask
                bestGrid = candidate
            }
        }

        // Ensure deterministic format bits for selected mask
        drawFormatInfo(bestGrid, size, bestMask)
        return QrMatrix(version = spec.version, size = size, modules = bestGrid)
    }

    private fun buildInterleavedCodewords(payload: ByteArray, spec: VersionSpec): ByteArray {
        val bits = ArrayList<Int>(spec.dataCodewords * 8)
        fun appendBits(value: Int, count: Int) {
            for (b in count - 1 downTo 0) {
                bits.add((value ushr b) and 1)
            }
        }
        // Byte mode = 0100, char count = 8 bits for versions 1..9
        appendBits(0b0100, 4)
        appendBits(payload.size, 8)
        for (byte in payload) {
            appendBits(byte.toInt() and 0xFF, 8)
        }
        val maxDataBits = spec.dataCodewords * 8
        val terminatorLen = minOf(4, maxDataBits - bits.size)
        repeat(terminatorLen) { bits.add(0) }
        while (bits.size % 8 != 0) bits.add(0)

        var padToggle = 0
        while (bits.size < maxDataBits) {
            appendBits(if (padToggle == 0) 0xEC else 0x11, 8)
            padToggle = padToggle xor 1
        }

        val dataBytes = IntArray(spec.dataCodewords) { idx ->
            var v = 0
            for (b in 0 until 8) {
                v = (v shl 1) or bits[idx * 8 + b]
            }
            v
        }

        val blockDataSize = spec.dataCodewords / spec.numBlocks
        val dataBlocks = Array(spec.numBlocks) { blk ->
            dataBytes.copyOfRange(blk * blockDataSize, (blk + 1) * blockDataSize)
        }
        val ecBlocks = Array(spec.numBlocks) { blk ->
            computeReedSolomonEc(dataBlocks[blk], spec.ecPerBlock)
        }

        val result = ByteArray(spec.totalCodewords)
        var pos = 0
        for (i in 0 until blockDataSize) {
            for (blk in 0 until spec.numBlocks) {
                result[pos++] = dataBlocks[blk][i].toByte()
            }
        }
        for (i in 0 until spec.ecPerBlock) {
            for (blk in 0 until spec.numBlocks) {
                result[pos++] = ecBlocks[blk][i].toByte()
            }
        }
        return result
    }

    private fun placeFunctionPatterns(spec: VersionSpec, size: Int, grid: BooleanArray, isFunc: BooleanArray) {
        fun setFunc(x: Int, y: Int, dark: Boolean) {
            if (x in 0 until size && y in 0 until size) {
                grid[y * size + x] = dark
                isFunc[y * size + x] = true
            }
        }

        // Finder patterns + 1-module white separator
        fun drawFinder(ox: Int, oy: Int) {
            for (dy in -1..7) {
                for (dx in -1..7) {
                    val x = ox + dx
                    val y = oy + dy
                    if (x !in 0 until size || y !in 0 until size) continue
                    val dark = if (dx in 0..6 && dy in 0..6) {
                        val dist = maxOf(kotlin.math.abs(dx - 3), kotlin.math.abs(dy - 3))
                        dist != 2
                    } else {
                        false
                    }
                    setFunc(x, y, dark)
                }
            }
        }
        drawFinder(0, 0)
        drawFinder(size - 7, 0)
        drawFinder(0, size - 7)

        // Timing patterns
        for (i in 8 until size - 8) {
            val dark = (i % 2 == 0)
            setFunc(i, 6, dark)
            setFunc(6, i, dark)
        }

        // Alignment patterns
        val centers = spec.alignCenters
        for (cy in centers) {
            for (cx in centers) {
                val overlapsFinder = (cx < 9 && cy < 9) || (cx > size - 10 && cy < 9) || (cx < 9 && cy > size - 10)
                if (overlapsFinder) continue
                for (dy in -2..2) {
                    for (dx in -2..2) {
                        val dark = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != 1
                        setFunc(cx + dx, cy + dy, dark)
                    }
                }
            }
        }

        // Dark module
        setFunc(8, 4 * spec.version + 9, true)

        // Reserve format info cells (values filled later)
        for (i in 0..8) {
            if (i != 6) {
                setFunc(8, i, false)
                setFunc(i, 8, false)
            }
        }
        for (i in size - 8 until size) {
            setFunc(i, 8, false)
            if (i > size - 8) setFunc(8, i, false)
        }

        // Version info blocks for version >= 7
        if (spec.version >= 7) {
            var rem = spec.version
            repeat(12) {
                rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25)
            }
            val bits = (spec.version shl 12) or rem
            for (i in 0 until 18) {
                val dark = ((bits ushr i) and 1) != 0
                val a = size - 11 + (i % 3)
                val b = i / 3
                setFunc(a, b, dark)
                setFunc(b, a, dark)
            }
        }
    }

    private fun placeDataAndApplyMask(
        grid: BooleanArray,
        isFunc: BooleanArray,
        size: Int,
        codewords: ByteArray,
        remainderBits: Int,
        mask: Int
    ) {
        val totalBits = codewords.size * 8 + remainderBits
        var bitIndex = 0
        var upward = true
        var rightCol = size - 1

        while (rightCol >= 1) {
            if (rightCol == 6) rightCol--
            for (step in 0 until size) {
                val y = if (upward) size - 1 - step else step
                for (colOffset in 0..1) {
                    val x = rightCol - colOffset
                    val idx = y * size + x
                    if (!isFunc[idx]) {
                        val rawBit = if (bitIndex < codewords.size * 8) {
                            ((codewords[bitIndex ushr 3].toInt() and 0xFF) ushr (7 - (bitIndex and 7))) and 1 != 0
                        } else {
                            false
                        }
                        if (bitIndex < totalBits) bitIndex++
                        val invert = when (mask) {
                            0 -> (x + y) % 2 == 0
                            1 -> y % 2 == 0
                            2 -> x % 3 == 0
                            3 -> (x + y) % 3 == 0
                            4 -> ((y / 2) + (x / 3)) % 2 == 0
                            5 -> ((x * y) % 2) + ((x * y) % 3) == 0
                            6 -> (((x * y) % 2) + ((x * y) % 3)) % 2 == 0
                            else -> (((x + y) % 2) + ((x * y) % 3)) % 2 == 0
                        }
                        grid[idx] = rawBit xor invert
                    }
                }
            }
            upward = !upward
            rightCol -= 2
        }
    }

    private fun drawFormatInfo(grid: BooleanArray, size: Int, mask: Int) {
        // ECC Level L indicator = 01
        val data = (0b01 shl 3) or (mask and 0x07)
        var rem = data
        repeat(10) {
            rem = (rem shl 1) xor ((rem ushr 9) * 0x537)
        }
        val formatBits = ((data shl 10) or rem) xor 0x5412

        // First copy around top-left finder
        for (i in 0..5) grid[i * size + 8] = ((formatBits ushr i) and 1) != 0
        grid[7 * size + 8] = ((formatBits ushr 6) and 1) != 0
        grid[8 * size + 8] = ((formatBits ushr 7) and 1) != 0
        grid[8 * size + 7] = ((formatBits ushr 8) and 1) != 0
        for (i in 9..14) grid[8 * size + (14 - i)] = ((formatBits ushr i) and 1) != 0

        // Second copy around bottom-left & top-right finders
        for (i in 0..7) grid[8 * size + (size - 1 - i)] = ((formatBits ushr i) and 1) != 0
        for (i in 8..14) grid[(size - 15 + i) * size + 8] = ((formatBits ushr i) and 1) != 0
    }

    private fun evaluatePenalty(grid: BooleanArray, size: Int): Int {
        var penalty = 0
        // N1: horizontal and vertical runs >= 5
        for (y in 0 until size) {
            var runLen = 1
            for (x in 1 until size) {
                if (grid[y * size + x] == grid[y * size + x - 1]) {
                    runLen++
                } else {
                    if (runLen >= 5) penalty += 3 + (runLen - 5)
                    runLen = 1
                }
            }
            if (runLen >= 5) penalty += 3 + (runLen - 5)
        }
        for (x in 0 until size) {
            var runLen = 1
            for (y in 1 until size) {
                if (grid[y * size + x] == grid[(y - 1) * size + x]) {
                    runLen++
                } else {
                    if (runLen >= 5) penalty += 3 + (runLen - 5)
                    runLen = 1
                }
            }
            if (runLen >= 5) penalty += 3 + (runLen - 5)
        }
        // N2: 2x2 solid blocks
        for (y in 0 until size - 1) {
            for (x in 0 until size - 1) {
                val c = grid[y * size + x]
                if (c == grid[y * size + x + 1] &&
                    c == grid[(y + 1) * size + x] &&
                    c == grid[(y + 1) * size + x + 1]
                ) {
                    penalty += 3
                }
            }
        }
        // N4: dark ratio deviation
        var darkCount = 0
        for (b in grid) if (b) darkCount++
        val pct = (darkCount * 100) / (size * size)
        val fivePctSteps = kotlin.math.abs(pct - 50) / 5
        penalty += fivePctSteps * 10
        return penalty
    }

    fun buildWifiPayload(
        ssid: String,
        password: String,
        security: String = "WPA",
        hidden: Boolean = false
    ): String {
        fun esc(v: String) = v
            .replace("\\", "\\\\")
            .replace(";", "\\;")
            .replace(",", "\\,")
            .replace(":", "\\:")
        val auth = if (password.isBlank() || security.equals("NOPASS", ignoreCase = true)) "nopass" else security.uppercase()
        val passPart = if (auth == "nopass") "" else "P:${esc(password)};"
        val hiddenPart = if (hidden) "H:true;" else ""
        return "WIFI:T:$auth;S:${esc(ssid.trim())};$passPart$hiddenPart;"
    }

    fun buildVCardPayload(name: String, phone: String, email: String = "", org: String = ""): String =
        buildString {
            append("BEGIN:VCARD\nVERSION:3.0\n")
            if (name.isNotBlank()) append("FN:${name.trim()}\n")
            if (org.isNotBlank()) append("ORG:${org.trim()}\n")
            if (phone.isNotBlank()) append("TEL:${phone.trim()}\n")
            if (email.isNotBlank()) append("EMAIL:${email.trim()}\n")
            append("END:VCARD")
        }

    fun parseQrPayload(raw: String): ParsedQrInfo {
        val text = raw.trim()
        return when {
            text.startsWith("WIFI:", ignoreCase = true) -> {
                val map = linkedMapOf<String, String>()
                text.removeRange(0, 5).split(";").forEach { token ->
                    val idx = token.indexOf(':')
                    if (idx > 0) {
                        val k = token.substring(0, idx).uppercase()
                        val v = token.substring(idx + 1)
                        when (k) {
                            "S" -> map["الشبكة (SSID)"] = v
                            "P" -> map["كلمة السر"] = v
                            "T" -> map["التشفير"] = v
                            "H" -> map["مخفية"] = v
                        }
                    }
                }
                ParsedQrInfo(QrPayloadKind.WIFI, map["الشبكة (SSID)"] ?: "Wi-Fi", map)
            }
            text.startsWith("BEGIN:VCARD", ignoreCase = true) -> {
                val map = linkedMapOf<String, String>()
                text.lines().forEach { line ->
                    when {
                        line.startsWith("FN:", ignoreCase = true) -> map["الاسم"] = line.substring(3).trim()
                        line.startsWith("TEL", ignoreCase = true) -> map["الهاتف"] = line.substringAfter(':').trim()
                        line.startsWith("EMAIL", ignoreCase = true) -> map["البريد"] = line.substringAfter(':').trim()
                        line.startsWith("ORG:", ignoreCase = true) -> map["الجهة"] = line.substring(4).trim()
                    }
                }
                ParsedQrInfo(QrPayloadKind.VCARD, map["الاسم"] ?: "vCard", map)
            }
            text.startsWith("http://", ignoreCase = true) || text.startsWith("https://", ignoreCase = true) ->
                ParsedQrInfo(QrPayloadKind.URL, text, mapOf("الرابط" to text))
            text.startsWith("tel:", ignoreCase = true) ->
                ParsedQrInfo(QrPayloadKind.PHONE, text.substring(4), mapOf("الهاتف" to text.substring(4)))
            text.startsWith("mailto:", ignoreCase = true) ->
                ParsedQrInfo(QrPayloadKind.EMAIL, text.substring(7), mapOf("البريد" to text.substring(7)))
            text.startsWith("SMSTO:", ignoreCase = true) ->
                ParsedQrInfo(QrPayloadKind.SMS, text.substring(6), mapOf("بيانات الرسالة" to text.substring(6)))
            else -> ParsedQrInfo(QrPayloadKind.TEXT, text.take(40), mapOf("المحتوى" to text))
        }
    }
}
