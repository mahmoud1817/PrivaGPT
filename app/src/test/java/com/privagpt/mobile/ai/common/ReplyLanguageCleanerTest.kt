package com.privagpt.mobile.ai.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyLanguageCleanerTest {

    @Test
    fun `detects prompt language accurately including mixed Arabic with tech names`() {
        assertEquals("ar", ReplyLanguageCleaner.detectPromptLanguage("لخص الفكرة في ٣ نقاط"))
        assertEquals("en", ReplyLanguageCleaner.detectPromptLanguage("what are you"))
        assertEquals("ar", ReplyLanguageCleaner.detectPromptLanguage("اشرح Kotlin Coroutines ببساطة"))
    }

    @Test
    fun `strips unrequested parenthetical and trailing translation notes`() {
        val sampleReply =
            "بالضبط، أنا PrivaGPT، وأنا هنا للمساعدة. ماذا يمكنني أن أقدمه لك اليوم؟ " +
                "(بالانجليزية: بالضبط، أنا PrivaGPT، وأنا هنا للمساعدة. ماذا يمكنني أن أقدمه لك اليوم؟)"
        val cleaned = ReplyLanguageCleaner.stripUnrequestedTranslationNotes(sampleReply, "عرف نفسك")
        assertFalse(cleaned.contains("بالانجليزية"))
        assertEquals(
            "بالضبط، أنا PrivaGPT، وأنا هنا للمساعدة. ماذا يمكنني أن أقدمه لك اليوم؟",
            cleaned
        )

        val enParen = ReplyLanguageCleaner.stripUnrequestedTranslationNotes(
            "مرحباً بك في التطبيق! (In English: Welcome to the app!)",
            "اهلا"
        )
        assertEquals("مرحباً بك في التطبيق!", enParen)

        val sectionReply = "هذا ملخص قصير للملف.\nTranslation: This is a short summary."
        assertEquals(
            "هذا ملخص قصير للملف.",
            ReplyLanguageCleaner.stripUnrequestedTranslationNotes(sectionReply, "لخص الملف")
        )
    }

    @Test
    fun `preserves translation notes when user explicitly asks for translation`() {
        val translatedReply = "هذا ملخص قصير.\nTranslation: This is a short summary."
        assertEquals(
            translatedReply,
            ReplyLanguageCleaner.stripUnrequestedTranslationNotes(translatedReply, "ترجم الجملة للإنجليزية")
        )
        assertTrue(
            ReplyLanguageCleaner.stripUnrequestedTranslationNotes(
                "مرحباً (In English: Hello)",
                "translate this to English"
            ).contains("In English")
        )
    }
}
