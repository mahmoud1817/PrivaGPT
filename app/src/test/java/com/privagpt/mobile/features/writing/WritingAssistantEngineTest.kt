package com.privagpt.mobile.features.writing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WritingAssistantEngineTest {

    @Test
    fun `cleanSpaces normalizes duplicate whitespace and space before punctuation while preserving URLs`() {
        val messy = "Hello   world ,  call me ! \n\n\nVisit https://privagpt.dev/docs  ."
        val cleaned = WritingAssistantEngine.applyInstantTool(InstantWritingTool.CLEAN_SPACES, messy)
        assertEquals("Hello world, call me!\n\nVisit https://privagpt.dev/docs.", cleaned)
    }

    @Test
    fun `bulletList converts multi-sentence text into clean bullets`() {
        val text = "Finish Phase 1. Test on emulator! Ship APK."
        val bullets = WritingAssistantEngine.applyInstantTool(InstantWritingTool.BULLET_LIST, text)
        assertEquals("• Finish Phase 1.\n• Test on emulator!\n• Ship APK.", bullets)
    }

    @Test
    fun `extractContacts extracts URLs, emails, and phones accurately offline`() {
        val sample = "Contact team@privagpt.dev or +201001234567 via https://privagpt.dev"
        val extracted = WritingAssistantEngine.applyInstantTool(InstantWritingTool.EXTRACT_CONTACTS, sample)
        assertTrue(extracted.contains("https://privagpt.dev"))
        assertTrue(extracted.contains("team@privagpt.dev"))
        assertTrue(extracted.contains("+201001234567"))
    }

    @Test
    fun `wordStats returns word, char, and line counts`() {
        val stats = WritingAssistantEngine.applyInstantTool(InstantWritingTool.WORD_STATS, "PrivaGPT local test\nLine two")
        assertTrue(stats.contains("Words: 5"))
        assertTrue(stats.contains("Lines: 2"))
        assertTrue(stats.contains("عدد الكلمات: 5"))
    }
}
