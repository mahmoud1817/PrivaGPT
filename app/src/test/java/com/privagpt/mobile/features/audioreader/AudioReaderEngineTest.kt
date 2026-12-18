package com.privagpt.mobile.features.audioreader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioReaderEngineTest {

    @Test
    fun `segments bilingual sentences and classifies script accurately`() {
        val mixed = "مرحباً بكم في الاختبار الصوتي. English paragraph follows clearly right after!"
        val parts = AudioReaderEngine.splitSentences(mixed)
        assertEquals(2, parts.size)
        assertTrue(AudioReaderEngine.isMostlyArabic(parts[0]))
        assertFalse(AudioReaderEngine.isMostlyArabic(parts[1]))

        val est = AudioReaderEngine.estimateMinutes("word ".repeat(310), speed = 2.0f)
        assertEquals(1.0, est, 0.1)
    }
}
