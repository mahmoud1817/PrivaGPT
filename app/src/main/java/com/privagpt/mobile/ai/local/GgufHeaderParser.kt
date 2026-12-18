package com.privagpt.mobile.ai.local

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

data class GgufMetadata(
    val valid: Boolean,
    val version: Int = 0,
    val tensorCount: Long = 0L,
    val kvCount: Long = 0L,
    val architecture: String = "unknown",
    val modelName: String = "",
    val error: String? = null
)

/**
 * Lightweight streaming binary GGUF header parser (reads only the opening metadata bytes,
 * zero large RAM allocation) so Entry-Tier 3GB RAM devices safely inspect models before loading.
 */
object GgufHeaderParser {

    private const val GGUF_MAGIC_LE = 0x46554747 // 'G','G','U','F' in little-endian
    private const val TYPE_UINT8 = 0
    private const val TYPE_INT8 = 1
    private const val TYPE_UINT16 = 2
    private const val TYPE_INT16 = 3
    private const val TYPE_UINT32 = 4
    private const val TYPE_INT32 = 5
    private const val TYPE_FLOAT32 = 6
    private const val TYPE_BOOL = 7
    private const val TYPE_STRING = 8
    private const val TYPE_ARRAY = 9
    private const val TYPE_UINT64 = 10
    private const val TYPE_INT64 = 11
    private const val TYPE_FLOAT64 = 12

    fun parse(input: InputStream, maxHeaderBytes: Int = 16 * 1024): GgufMetadata {
        return runCatching {
            val buf = ByteArray(maxHeaderBytes)
            var totalRead = 0
            while (totalRead < maxHeaderBytes) {
                val n = input.read(buf, totalRead, maxHeaderBytes - totalRead)
                if (n <= 0) break
                totalRead += n
            }
            parseBytes(buf.copyOf(totalRead))
        }.getOrElse { err ->
            GgufMetadata(valid = false, error = err.message)
        }
    }

    fun parseBytes(bytes: ByteArray): GgufMetadata {
        if (bytes.size < 24) {
            return GgufMetadata(valid = false, error = "File too small to be GGUF (${bytes.size} bytes)")
        }
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magic = bb.int
        if (magic != GGUF_MAGIC_LE) {
            return GgufMetadata(valid = false, error = "Invalid GGUF magic header")
        }
        val version = bb.int
        if (version !in 1..4) {
            return GgufMetadata(valid = false, error = "Unsupported GGUF version: $version")
        }
        val tensorCount = bb.long
        val kvCount = bb.long

        var arch = "unknown"
        var name = ""

        val inspectCount = kvCount.coerceAtMost(40L).toInt()
        for (i in 0 until inspectCount) {
            if (bb.remaining() < 12) break
            val key = readGgufString(bb) ?: break
            if (bb.remaining() < 4) break
            val vType = bb.int
            when {
                vType == TYPE_STRING -> {
                    val v = readGgufString(bb) ?: break
                    if (key == "general.architecture") arch = v
                    if (key == "general.name") name = v
                }
                else -> {
                    if (!skipGgufValue(bb, vType)) break
                }
            }
            if (arch != "unknown" && name.isNotEmpty()) break
        }

        return GgufMetadata(
            valid = true,
            version = version,
            tensorCount = tensorCount,
            kvCount = kvCount,
            architecture = arch,
            modelName = name
        )
    }

    private fun readGgufString(bb: ByteBuffer): String? {
        if (bb.remaining() < 8) return null
        val len = bb.long
        if (len < 0 || len > 4096 || bb.remaining() < len) return null
        val arr = ByteArray(len.toInt())
        bb.get(arr)
        return String(arr, StandardCharsets.UTF_8)
    }

    private fun skipGgufValue(bb: ByteBuffer, type: Int): Boolean {
        return when (type) {
            TYPE_UINT8, TYPE_INT8, TYPE_BOOL -> skipBytes(bb, 1)
            TYPE_UINT16, TYPE_INT16 -> skipBytes(bb, 2)
            TYPE_UINT32, TYPE_INT32, TYPE_FLOAT32 -> skipBytes(bb, 4)
            TYPE_UINT64, TYPE_INT64, TYPE_FLOAT64 -> skipBytes(bb, 8)
            TYPE_STRING -> readGgufString(bb) != null
            TYPE_ARRAY -> {
                if (bb.remaining() < 12) return false
                val elemType = bb.int
                val count = bb.long
                if (count < 0 || count > 100_000) return false
                for (i in 0 until count.toInt()) {
                    if (!skipGgufValue(bb, elemType)) return false
                }
                true
            }
            else -> false
        }
    }

    private fun skipBytes(bb: ByteBuffer, n: Int): Boolean {
        if (bb.remaining() < n) return false
        bb.position(bb.position() + n)
        return true
    }
}
