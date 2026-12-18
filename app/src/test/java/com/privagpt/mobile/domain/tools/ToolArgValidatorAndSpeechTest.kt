package com.privagpt.mobile.domain.tools

import com.privagpt.mobile.ai.common.StreamingReplyExtractor
import com.privagpt.mobile.ai.common.ToolCallParser
import com.privagpt.mobile.ai.speech.TranscriptCleaner
import com.privagpt.mobile.features.livesub.EnergyVad
import com.privagpt.mobile.features.livesub.PcmAccumulator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolArgValidatorAndSpeechTest {

    @Test
    fun `normalizes float integer coords and rejects missing required args`() {
        val specs = listOf(
            ToolParamSpec("x", "integer", required = true),
            ToolParamSpec("y", "integer", required = true),
            ToolParamSpec("durationMs", "integer", required = false)
        )
        val ok = ToolArgValidator.normalize(specs, mapOf("x" to "540.4", "y" to "1279.6"))
        assertTrue(ok.isSuccess)
        assertEquals("540", ok.getOrNull()?.get("x"))
        assertEquals("1280", ok.getOrNull()?.get("y"))

        val missing = ToolArgValidator.normalize(specs, mapOf("x" to "500"))
        assertTrue(missing.isFailure)

        val badInt = ToolArgValidator.normalize(specs, mapOf("x" to "center", "y" to "200"))
        assertTrue(badInt.isFailure)
    }

    @Test
    fun `extracts streaming reply and cleans whisper hallucinations`() {
        val partial = """{"reply":"Hello, I am opening"""
        assertEquals("Hello, I am opening", StreamingReplyExtractor.extract(partial))

        val full = """{"reply":"Done!","tool":"launch_app","args":{"packageName":"com.whatsapp"}}"""
        assertEquals("Done!", ToolCallParser.extractReplyText(full))
        val calls = ToolCallParser.extractToolCalls(full)
        assertEquals(1, calls.size)
        assertEquals("launch_app", calls[0].tool)

        assertEquals("", TranscriptCleaner.clean("[00:00.000 --> 00:02.000] [BLANK_AUDIO]"))
        assertEquals("", TranscriptCleaner.clean("Thank you."))
        assertEquals("Hello world", TranscriptCleaner.clean("[00:01 --> 00:03] Hello world (music)"))
    }

    @Test
    fun `pcm accumulator grows cleanly and adaptive vad tracks noise floor`() {
        val acc = PcmAccumulator(1024)
        val frame = ShortArray(800) { 123 }
        acc.append(frame, frame.size)
        acc.append(frame, frame.size)
        assertEquals(1600, acc.size)
        val drained = acc.drain()
        assertEquals(1600, drained.size)
        assertEquals(0, acc.size)
        assertEquals(123.toShort(), drained[1599])

        val vad = EnergyVad(minThreshold = 0.01, ratio = 3.0)
        assertFalse(vad.isSpeech(0.002))
        assertTrue(vad.isSpeech(0.08))
    }
}
