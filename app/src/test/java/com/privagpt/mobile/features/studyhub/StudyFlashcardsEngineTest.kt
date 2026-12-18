package com.privagpt.mobile.features.studyhub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyFlashcardsEngineTest {

    @Test
    fun `generates flashcards and 4-option MCQ quiz cleanly from study text`() {
        val notes = """
            HTTP: بروتوكول لنقل صفحات الويب بين العميل والخادم.
            DNS: نظام يحول أسماء النطاقات إلى عناوين IP رقمية.
            TLS: طبقة أمان تشفّر الاتصال الشبكي وتمنع التنصت.
            SQLite: قاعدة بيانات مدمجة خفيفة داخل الأجهزة المحمولة.
        """.trimIndent()
        val cards = StudyFlashcardsEngine.generateCardsOffline(notes)
        assertEquals(4, cards.size)
        assertTrue(cards.first().front.contains("HTTP"))

        val quiz = StudyFlashcardsEngine.generateQuizOffline(cards)
        assertEquals(4, quiz.size)
        quiz.forEachIndexed { idx, q ->
            assertEquals(4, q.options.size)
            assertEquals(cards[idx].back, q.options[q.correctIndex])
        }
    }

    @Test
    fun `parses AI pipe and Q A formatted flashcards`() {
        val aiRaw = """
            What is Kotlin Coroutine? | Lightweight cooperative concurrency primitive
            What is Room? | Type-safe SQLite ORM abstraction for Android
        """.trimIndent()
        val parsed = StudyFlashcardsEngine.parseAiCards(aiRaw)
        assertEquals(2, parsed.size)
        assertEquals("What is Kotlin Coroutine?", parsed[0].front)

        val roundtrip = StudyFlashcardsEngine.decodeDeck(StudyFlashcardsEngine.encodeDeck(parsed))
        assertEquals(2, roundtrip.size)
    }
}
