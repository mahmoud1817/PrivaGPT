package com.privagpt.mobile.ai.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class LiteRtLmContainerTest {
    // Explicit offsets make the v1 FlatBuffer fixture independent of the parser.
    private fun fixture(modelType: String = "tf_lite_prefill_decode", backend: String? = null): ByteArray {
        val end = 544
        val file = ByteArray(49_160)
        val prefix = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN)
        prefix.put("LITERTLM".toByteArray()).putInt(1).putInt(8).putInt(0)
        prefix.putLong(24, end.toLong())
        val meta = ByteBuffer.wrap(file, 32, end - 32).slice().order(ByteOrder.LITTLE_ENDIAN)
        fun i(pos: Int, value: Int) { meta.putInt(pos, value) }
        fun o(pos: Int, to: Int) = i(pos, to - pos)
        fun h(pos: Int, value: Int) { meta.putShort(pos, value.toShort()) }
        fun table(pos: Int, vt: Int, width: Int, vararg fields: Int) {
            i(pos, pos - vt)
            h(vt, 4 + 2 * fields.size)
            h(vt + 2, width)
            fields.forEachIndexed { index, offset -> h(vt + 4 + 2 * index, offset) }
        }
        fun str(pos: Int, value: String) {
            val bytes = value.toByteArray()
            i(pos, bytes.size)
            bytes.forEachIndexed { index, b -> meta.put(pos + 4 + index, b) }
        }
        o(0, 16)
        table(16, 8, 8, 0, 4); o(20, 36)
        table(36, 28, 8, 4); o(40, 48)
        i(48, 3); o(52, 96); o(56, 128); o(60, 160)
        fun section(pos: Int, begin: Long, type: Int, items: Int = 0) {
            table(pos, if (items == 0) 72 else 188, 28, if (items == 0) 0 else 4, 8, 16, 24)
            if (items != 0) o(pos + 4, items)
            meta.putLong(pos + 8, begin)
            meta.putLong(pos + 16, begin + 8)
            meta.put(pos + 24, type.toByte())
        }
        section(96, 16_384, 5)
        section(128, 32_768, 4)
        section(160, 49_152, 3, 204)
        i(204, if (backend == null) 1 else 2); o(208, 232)
        fun item(pos: Int, vt: Int, key: Int, value: Int, s: String, k: String) {
            table(pos, vt, 16, 4, 8, 12)
            o(pos + 4, key); meta.put(pos + 8, 9); o(pos + 12, value)
            table(value, value - 8, 8, 4); o(value + 4, value + 12); str(value + 12, s)
            str(key, k)
        }
        item(232, 220, 256, 288, modelType, "model_type")
        if (backend != null) {
            o(212, 360)
            item(360, 344, 384, 424, backend, "backend_constraint")
        }
        return file
    }

    @Test fun acceptsVerifiedTextHeaderAndKnownSectionRanges() {
        val file = fixture()
        val header = LiteRtLmContainer.read(file.inputStream(), file.size.toLong())!!
        assertEquals("1.8.0", header.version)
        assertEquals(file.size.toLong(), header.minimumFileSize)
        assertTrue(header.textGeneration)
        assertTrue(LiteRtLmContainer.read(fixture(backend = "cpu, gpu").inputStream(), file.size.toLong())!!.textGeneration)
    }

    @Test fun embedderOrAcceleratorOnlyIsNotTextCpuGeneration() {
        val embedder = fixture("tf_lite_embedder")
        assertFalse(LiteRtLmContainer.read(embedder.inputStream(), embedder.size.toLong())!!.textGeneration)
        val npu = fixture(backend = "npu")
        assertFalse(LiteRtLmContainer.read(npu.inputStream(), npu.size.toLong())!!.textGeneration)
    }

    @Test fun rejectsWrongMagicMalformedTablesAndTruncation() {
        val file = fixture()
        assertNull(LiteRtLmContainer.read(file.inputStream(), file.size.toLong() - 1))
        assertNull(LiteRtLmContainer.read(file.copyOf(43).inputStream(), null))
        file[32] = -1
        assertNull(LiteRtLmContainer.read(file.inputStream(), file.size.toLong()))
        file[0] = 0
        assertFalse(LiteRtLmContainer.hasMagic(file))
    }
}
