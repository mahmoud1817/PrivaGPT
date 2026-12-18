package com.privagpt.mobile.ai.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

class GgufHeaderParserTest {

    @Test
    fun `parses valid GGUF v3 header with architecture and name`() {
        val bytes = buildMinimalGgufHeader(
            version = 3,
            tensorCount = 148L,
            architecture = "qwen2",
            modelName = "Qwen2.5-0.5B-Instruct"
        )
        val meta = GgufHeaderParser.parseBytes(bytes)
        assertTrue(meta.valid)
        assertEquals(3, meta.version)
        assertEquals(148L, meta.tensorCount)
        assertEquals("qwen2", meta.architecture)
        assertEquals("Qwen2.5-0.5B-Instruct", meta.modelName)
    }

    @Test
    fun `rejects non-GGUF binary header cleanly`() {
        val meta = GgufHeaderParser.parseBytes("NOT_A_GGUF_FILE_PAYLOAD_1234567890".toByteArray())
        assertFalse(meta.valid)
    }

    private fun buildMinimalGgufHeader(
        version: Int,
        tensorCount: Long,
        architecture: String,
        modelName: String
    ): ByteArray {
        val out = ByteArrayOutputStream()
        fun writeInt(v: Int) = out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())
        fun writeLong(v: Long) = out.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(v).array())
        fun writeStr(s: String) {
            val b = s.toByteArray(StandardCharsets.UTF_8)
            writeLong(b.size.toLong())
            out.write(b)
        }

        // Magic "GGUF"
        out.write(byteArrayOf('G'.code.toByte(), 'G'.code.toByte(), 'U'.code.toByte(), 'F'.code.toByte()))
        writeInt(version)
        writeLong(tensorCount)
        writeLong(2L) // 2 KV entries

        // KV 1: general.architecture
        writeStr("general.architecture")
        writeInt(8) // GGUF_TYPE_STRING
        writeStr(architecture)

        // KV 2: general.name
        writeStr("general.name")
        writeInt(8) // GGUF_TYPE_STRING
        writeStr(modelName)

        return out.toByteArray()
    }
}
