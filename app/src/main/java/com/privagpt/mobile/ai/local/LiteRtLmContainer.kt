package com.privagpt.mobile.ai.local

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Bounded preflight for version-1 text generation containers. The official runtime
 * still validates model binaries, operator support and weights at initialization.
 * Format: google-ai-edge/LiteRT-LM schema/core/litertlm_header.h and .fbs.
 */
internal object LiteRtLmContainer {
    private val MAGIC = "LITERTLM".toByteArray(Charsets.US_ASCII)
    private const val PREFIX = 32
    private const val MAX_HEADER = 2 * 1024 * 1024
    private const val TFLITE_MODEL = 3
    private const val SP_TOKENIZER = 4
    private const val LLM_METADATA = 5
    private const val HF_TOKENIZER = 6
    private const val STRING_VALUE = 9
    private const val ALIGNMENT = 16_384L

    data class Header(val version: String, val textGeneration: Boolean, val minimumFileSize: Long)

    fun hasMagic(prefix: ByteArray): Boolean = prefix.size >= MAGIC.size &&
        MAGIC.indices.all { prefix[it] == MAGIC[it] }

    fun read(input: InputStream, totalBytes: Long?): Header? = runCatching {
        val prefix = ByteArray(PREFIX)
        readFully(input, prefix)
        require(hasMagic(prefix))
        val p = ByteBuffer.wrap(prefix).order(ByteOrder.LITTLE_ENDIAN)
        val major = p.getInt(8)
        val minor = p.getInt(12)
        val patch = p.getInt(16)
        val end = p.getLong(24)
        require(major == 1 && minor >= 0 && patch >= 0)
        require(end in (PREFIX + 8L)..MAX_HEADER.toLong() && (totalBytes == null || end < totalBytes))
        val metadata = ByteArray((end - PREFIX).toInt())
        readFully(input, metadata)
        val flat = Flat(metadata)
        val root = flat.target(0)
        val sectionMetadata = flat.target(flat.requireField(root, 1, 4))
        val sections = flat.vector(flat.target(flat.requireField(sectionMetadata, 0, 4)), 256)
        require(sections.isNotEmpty())
        var previousEnd = end
        var llmMetadata = false
        var tokenizer = false
        var textGraph = false
        var explicitCpuGraph = false
        var hasNpuAux = false
        sections.map { section ->
            val begin = flat.long(flat.requireField(section, 1, 8))
            val finish = flat.long(flat.requireField(section, 2, 8))
            val type = flat.field(section, 3, 1)?.let(flat::byte) ?: 0
            require(begin >= end && begin % ALIGNMENT == 0L && finish > begin &&
                (totalBytes == null || finish <= totalBytes))
            if (type == LLM_METADATA) llmMetadata = true
            if (type == SP_TOKENIZER || type == HF_TOKENIZER) tokenizer = true
            if (type == TFLITE_MODEL) {
                val items = flat.field(section, 0, 4)?.let { flat.vector(flat.target(it), 256) }.orEmpty()
                var modelType: String? = null
                var backend: String? = null
                for (item in items) {
                    val key = flat.string(flat.target(flat.requireField(item, 0, 4)))
                    if (key != "model_type" && key != "backend_constraint") continue
                    require(flat.byte(flat.requireField(item, 1, 1)) == STRING_VALUE)
                    val valueTable = flat.target(flat.requireField(item, 2, 4))
                    val value = flat.string(flat.target(flat.requireField(valueTable, 0, 4)))
                    if (key == "model_type") {
                        require(modelType == null)
                        modelType = value
                    } else {
                        require(backend == null)
                        backend = value
                    }
                }
                val supportsCpu = backend == null || backend.split(',').any { it.trim().equals("cpu", ignoreCase = true) }
                if (modelType == "tf_lite_aux") hasNpuAux = true
                if (modelType == "tf_lite_prefill_decode" && supportsCpu) {
                    textGraph = true
                    explicitCpuGraph = explicitCpuGraph || backend != null
                }
            }
            begin to finish
        }.sortedBy { it.first }.forEach { (begin, finish) ->
            require(begin >= previousEnd)
            previousEnd = finish
        }
        // Older vendor-specific NPU artifacts can mark their AOT auxiliary graph
        // instead of declaring a backend on the primary prefill/decode graph.
        Header("$major.$minor.$patch", llmMetadata && tokenizer && textGraph &&
            (!hasNpuAux || explicitCpuGraph), previousEnd)
    }.getOrNull()

    private fun readFully(input: InputStream, bytes: ByteArray) {
        var offset = 0
        while (offset < bytes.size) {
            val count = input.read(bytes, offset, bytes.size - offset)
            require(count > 0)
            offset += count
        }
    }

    private class Flat(private val bytes: ByteArray) {
        private val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        private fun range(start: Long, width: Int): Int {
            require(width >= 0 && start >= 0 && start + width <= bytes.size)
            return start.toInt()
        }

        fun byte(at: Int): Int = buffer.get(range(at.toLong(), 1)).toInt() and 0xff
        fun long(at: Int): Long = buffer.getLong(range(at.toLong(), 8))
        private fun int(at: Int): Int = buffer.getInt(range(at.toLong(), 4))
        private fun short(at: Int): Int = buffer.getShort(range(at.toLong(), 2)).toInt() and 0xffff
        fun target(at: Int): Int {
            val offset = int(at).toLong() and 0xffff_ffff
            require(offset >= 4)
            return range(at.toLong() + offset, 4)
        }
        fun requireField(table: Int, index: Int, width: Int): Int = requireNotNull(field(table, index, width))
        fun field(table: Int, index: Int, width: Int): Int? {
            // Deduplicated FlatBuffer vtables may come after the object (signed offset).
            val distance = int(table)
            require(distance != 0)
            val vtable = range(table.toLong() - distance, 4)
            val vsize = short(vtable)
            require(vsize >= 4 && vsize % 2 == 0)
            range(vtable.toLong(), vsize)
            if (4 + index * 2 + 2 > vsize) return null
            val relative = short(vtable + 4 + index * 2)
            if (relative == 0) return null
            val tableWidth = short(vtable + 2)
            require(relative >= 4 && relative + width <= tableWidth)
            return range(table.toLong() + relative, width)
        }

        fun vector(at: Int, max: Int): List<Int> {
            val count = int(at)
            require(count in 0..max)
            range(at.toLong() + 4, count * 4)
            return List(count) { index -> target(at + 4 + index * 4) }
        }

        fun string(at: Int): String {
            val count = int(at)
            require(count in 0..262_144)
            val start = range(at.toLong() + 4, count + 1)
            require(bytes[start + count] == 0.toByte())
            return bytes.decodeToString(start, start + count, throwOnInvalidSequence = true)
        }
    }
}
