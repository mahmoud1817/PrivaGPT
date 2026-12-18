package com.privagpt.mobile.features.calltranslate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InterpreterEngineTest {

    @Test
    fun `phrasesForCategory returns 4 curated phrases per category across all categories`() {
        PhraseCategory.entries.forEach { cat ->
            val items = InterpreterEngine.phrasesForCategory(cat)
            assertEquals("Category $cat should have 4 phrases", 4, items.size)
            items.forEach { item ->
                assertTrue(item.translations.containsKey("Arabic"))
                assertTrue(item.translations.containsKey("English"))
            }
        }
    }

    @Test
    fun `translateInstantOffline translates bidirectionally across Arabic English French and German`() {
        assertEquals(
            "أين أقرب محطة مترو؟",
            InterpreterEngine.translateInstantOffline("Where is the nearest metro station?", "English", "Arabic")
        )
        assertEquals(
            "Où est la station de métro la plus proche ?",
            InterpreterEngine.translateInstantOffline("أين أقرب محطة مترو؟", "Arabic", "French")
        )
        assertEquals(
            "Einen Moment bitte",
            InterpreterEngine.translateInstantOffline("One moment please!", "English", "German")
        )
        assertEquals(
            "Thank you, goodbye",
            InterpreterEngine.translateInstantOffline("شكراً لك، مع السلامة", "Arabic", "English")
        )
    }

    @Test
    fun `translateInstantOffline normalizes Arabic hamza tashkeel teh marbuta and punctuation`() {
        assertEquals(
            "Thank you",
            InterpreterEngine.translateInstantOffline("شكرا!!", "Arabic", "English")
        )
        assertEquals(
            "Peace be upon you",
            InterpreterEngine.translateInstantOffline("  السلام عليكم؟ ", "Arabic", "English")
        )
        assertEquals(
            "I agree with this plan",
            InterpreterEngine.translateInstantOffline("اوافق على هذه الخطه", "Arabic", "English")
        )
    }

    @Test
    fun `translateInstantOffline returns trimmed original when source and target match`() {
        assertEquals(
            "Custom sentence stays unchanged",
            InterpreterEngine.translateInstantOffline("  Custom sentence stays unchanged  ", "English", "English")
        )
    }

    @Test
    fun `translateInstantOffline returns null for unknown freeform speech and blank input`() {
        assertNull(InterpreterEngine.translateInstantOffline("   ", "English", "Arabic"))
        assertNull(InterpreterEngine.translateInstantOffline("Please refactor the coroutine dispatcher before release", "English", "Arabic"))
    }

    @Test
    fun `formatTranscriptMarkdown formats conversation turns cleanly for Files indexing`() {
        assertTrue(
            InterpreterEngine.formatTranscriptMarkdown(emptyList(), "Arabic", "English", "2026-11-25 02:10")
                .contains("No turns recorded.")
        )

        val md = InterpreterEngine.formatTranscriptMarkdown(
            turns = listOf(
                InterpreterTurn(1L, "You", "Arabic", "English", "مرحباً", "Hello"),
                InterpreterTurn(2L, "Partner", "English", "Arabic", "How much does this cost?", "كم سعر هذا؟")
            ),
            myLang = "Arabic",
            partnerLang = "English",
            sessionStamp = "2026-11-25 02:10"
        )
        assertTrue(md.contains("# Live Interpreter Session — 2026-11-25 02:10"))
        assertTrue(md.contains("- Languages: Arabic <-> English"))
        assertTrue(md.contains("- Turns: 2"))
        assertTrue(md.contains("1. **You** (Arabic -> English): مرحباً -> **Hello**"))
        assertTrue(md.contains("2. **Partner** (English -> Arabic): How much does this cost? -> **كم سعر هذا؟**"))
    }
}

