package com.privagpt.mobile.features.livesub

import com.privagpt.mobile.ai.cloud.OpenAiCompatibleClient
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveSubtitleEngineTest {

    @Test
    fun `shouldAcceptSegment rejects blank punctuation hallucinations and case-insensitive duplicates`() {
        assertFalse(LiveSubtitleEngine.shouldAcceptSegment("   ", null))
        assertFalse(LiveSubtitleEngine.shouldAcceptSegment("...?!—", null))
        assertFalse(LiveSubtitleEngine.shouldAcceptSegment("Thank you for watching.", null))
        assertFalse(LiveSubtitleEngine.shouldAcceptSegment("[BLANK_AUDIO]", null))
        assertFalse(LiveSubtitleEngine.shouldAcceptSegment("اشترك في القناة", null))
        assertFalse(LiveSubtitleEngine.shouldAcceptSegment("Hello everyone", "hello everyone"))
        assertTrue(LiveSubtitleEngine.shouldAcceptSegment("Thank you", null))
        assertTrue(LiveSubtitleEngine.shouldAcceptSegment("Welcome to the meeting", "Hello everyone"))
    }

    @Test
    fun `offlineQuickTranslate translates common English and Arabic phrases and falls back cleanly`() {
        assertEquals("أهلاً بالجميع", LiveSubtitleEngine.offlineQuickTranslate("Welcome everyone!", "Arabic"))
        assertEquals("الموعد النهائي غداً", LiveSubtitleEngine.offlineQuickTranslate("the deadline is tomorrow", "Arabic"))
        assertEquals("Peace be upon you", LiveSubtitleEngine.offlineQuickTranslate("السلام عليكم", "English"))
        assertEquals("[fr] Custom technical sentence", LiveSubtitleEngine.offlineQuickTranslate("Custom technical sentence", "French"))
    }

    @Test
    fun `formatSrt produces valid SRT blocks and handles empty transcript`() {
        assertEquals("No captured subtitle segments yet.", LiveSubtitleEngine.formatSrt(emptyList()))

        val base = 1_700_000_000_000L
        val srt = LiveSubtitleEngine.formatSrt(
            listOf(
                SubtitleSegment(base, "First line", "السطر الأول"),
                SubtitleSegment(base + 3_500L, "Second line", "السطر الثاني")
            )
        )
        assertTrue(srt.contains("1\n00:00:00,000 --> 00:00:02,600\nFirst line\nالسطر الأول"))
        assertTrue(srt.contains("2\n00:00:03,500 --> 00:00:06,100\nSecond line\nالسطر الثاني"))
    }

    @Test
    fun `formatMarkdownNote outputs structured timestamped lines for Files indexing`() {
        val base = 1_000_000L
        val md = LiveSubtitleEngine.formatMarkdownNote(
            segments = listOf(
                SubtitleSegment(base, "Intro", "مقدمة"),
                SubtitleSegment(base + 65_000L, "Deadline is Thursday", "الموعد الخميس")
            ),
            targetLanguage = "Arabic",
            sessionLabel = "2026-11-25 02:00"
        )
        assertTrue(md.contains("# Live Subtitles — 2026-11-25 02:00"))
        assertTrue(md.contains("- Target Language: Arabic"))
        assertTrue(md.contains("1. [00:00] Intro -> مقدمة"))
        assertTrue(md.contains("2. [01:05] Deadline is Thursday -> الموعد الخميس"))
    }

    @Test
    fun `captionFontScale cycles SMALL to MEDIUM to LARGE to SMALL`() {
        assertEquals(CaptionFontScale.MEDIUM, CaptionFontScale.SMALL.next())
        assertEquals(CaptionFontScale.LARGE, CaptionFontScale.MEDIUM.next())
        assertEquals(CaptionFontScale.SMALL, CaptionFontScale.LARGE.next())
    }

    @Test
    fun `demoStreamSamples produces 3 bilingual segments tailored to target language`() {
        val arSamples = LiveSubtitleEngine.demoStreamSamples("Arabic")
        assertEquals(3, arSamples.size)
        assertTrue(arSamples.last().first.contains("Thursday"))
        assertTrue(arSamples.last().second.contains("الخميس"))

        val frSamples = LiveSubtitleEngine.demoStreamSamples("French")
        assertEquals(3, frSamples.size)
        assertTrue(frSamples.first().second.contains("Bienvenue"))
    }

    @Test
    fun `downsample16kTo8k halves sample count by averaging pairs`() {
        val input = shortArrayOf(100, 200, -100, -300, 1000, 2000)
        val expected = shortArrayOf(150, -200, 1500)
        assertArrayEquals(expected, WavAudioUtil.downsample16kTo8k(input))
    }

    @Test
    fun `pcmAccumulator drainWithOverlap retains exact trailing tail samples`() {
        val acc = PcmAccumulator(16)
        acc.append(shortArrayOf(1, 2, 3, 4, 5, 6), 6)
        val firstChunk = acc.drainWithOverlap(overlapSamples = 2)
        assertArrayEquals(shortArrayOf(1, 2, 3, 4, 5, 6), firstChunk)
        assertEquals(2, acc.size)

        acc.append(shortArrayOf(7, 8), 2)
        val secondChunk = acc.drain()
        assertArrayEquals(shortArrayOf(5, 6, 7, 8), secondChunk)
        assertEquals(0, acc.size)
    }

    @Test
    fun `cloud client preserves configured origin without silent key-prefix rerouting and normalizes realtime audio model`() {
        val (openRouterBase, geminiKey) = OpenAiCompatibleClient.resolveEffectiveEndpoint(
            baseUrl = "https://openrouter.ai/api/v1/",
            apiKey = "Bearer AIzaSyTestKey123"
        )
        assertEquals("https://openrouter.ai/api/v1", openRouterBase)
        assertEquals("AIzaSyTestKey123", geminiKey)
        assertEquals(
            "google/gemini-2.5-flash",
            OpenAiCompatibleClient.resolveFastRealtimeAudioModel(openRouterBase, "google/gemini-2.5-flash")
        )
        assertEquals(
            OpenAiCompatibleClient.GEMINI_FALLBACK_MODEL,
            OpenAiCompatibleClient.resolveFastRealtimeAudioModel("https://generativelanguage.googleapis.com/v1beta/openai", "")
        )

        val (openRouterGroqBase, groqKey) = OpenAiCompatibleClient.resolveEffectiveEndpoint(
            baseUrl = "https://openrouter.ai/api/v1",
            apiKey = "gsk_testGroq999"
        )
        assertEquals("https://openrouter.ai/api/v1", openRouterGroqBase)
        assertEquals("gsk_testGroq999", groqKey)
        assertEquals(
            "whisper-large-v3-turbo",
            OpenAiCompatibleClient.resolveFastRealtimeAudioModel("https://api.groq.com/openai/v1", "whisper-large-v3-turbo")
        )
    }
}

