package com.privagpt.mobile.features.smartnotes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartNotesEngineTest {

    @Test
    fun `analyzeInstant extracts English and Arabic action items`() {
        val note = SmartNotesEngine.analyzeInstant(
            "Quarterly planning sync.\n" +
                "Omar must upload the final report before Thursday.\n" +
                "يرجى مراجعة العقد الجديد اليوم.\n" +
                "لازم متابعة اختبار البطارية."
        )
        assertEquals(3, note.actionItems.size)
        assertTrue(note.actionItems.any { it.contains("upload the final report") })
        assertTrue(note.actionItems.any { it.contains("مراجعة العقد") })
        assertTrue(note.actionItems.any { it.contains("متابعة اختبار البطارية") })
    }

    @Test
    fun `analyzeInstant extracts dates times currencies and percentages`() {
        val note = SmartNotesEngine.analyzeInstant(
            "Launch meeting on 2026-11-26 at 3:00 PM regarding Thursday milestone. " +
                "Budget is 12,500 جنيه plus $450 with 25% latency reduction."
        )
        assertTrue(note.datesAndFigures.contains("2026-11-26"))
        assertTrue(note.datesAndFigures.any { it.equals("3:00 PM", ignoreCase = true) })
        assertTrue(note.datesAndFigures.any { it.contains("12,500") })
        assertTrue(note.datesAndFigures.any { it.contains("$450") })
        assertTrue(note.datesAndFigures.any { it.contains("25%") })
        assertTrue(note.datesAndFigures.any { it.equals("Thursday", ignoreCase = true) })
    }

    @Test
    fun `analyzeInstant populates sampleMeetingMemo with key points dates and markdown`() {
        val sample = SmartNotesEngine.sampleMeetingMemo()
        val result = SmartNotesEngine.analyzeInstant(sample)
        assertTrue(result.suggestedTitle.contains("Q4 Launch"))
        assertTrue(result.keyPoints.isNotEmpty())
        assertTrue(result.keyPoints.size <= 4)
        assertTrue(result.actionItems.size >= 3)
        assertTrue(result.wordCount > 25)
        assertTrue(result.estimatedReadSec >= 5)
        assertTrue(result.formattedMarkdown.contains("## 📌 Key Points"))
        assertTrue(result.formattedMarkdown.contains("## ✅ Action Items"))
        assertTrue(result.formattedMarkdown.contains("- [ ] "))
        assertTrue(result.formattedMarkdown.contains("## 📅 Dates & Figures"))
    }

    @Test
    fun `analyzeInstant handles blank input gracefully`() {
        val empty = SmartNotesEngine.analyzeInstant("   \n  ")
        assertEquals("Smart Note", empty.suggestedTitle)
        assertEquals(0, empty.wordCount)
        assertEquals(0, empty.estimatedReadSec)
        assertTrue(empty.keyPoints.isEmpty())
        assertTrue(empty.actionItems.isEmpty())
        assertTrue(empty.datesAndFigures.isEmpty())
    }

    @Test
    fun `analyzeInstant truncates very long titles and preserves decimals when splitting sentences`() {
        val longFirstLine =
            "This extremely detailed architecture planning note covers modularization, latency, and stability across Android devices. Latency fell by 12.5% today."
        val res = SmartNotesEngine.analyzeInstant(longFirstLine)
        assertTrue(res.suggestedTitle.length <= 56)
        assertTrue(res.suggestedTitle.endsWith("..."))
        assertTrue(res.datesAndFigures.contains("12.5%"))
    }

    @Test
    fun `buildAiPolishPrompt includes structured instructions and note content`() {
        val prompt = SmartNotesEngine.buildAiPolishPrompt("Deliver build on Friday")
        assertTrue(prompt.contains("Executive Summary"))
        assertTrue(prompt.contains("Action Items"))
        assertTrue(prompt.contains("Deliver build on Friday"))
    }

    @Test
    fun `summarizeInstantExtractive and paraphrase prompts avoid meeting-minutes clutter`() {
        val text = "الذكاء الاصطناعي المحلي يعمل مباشرة على هاتفك بدون إنترنت. هذا يحمي خصوصيتك ويسرّع الاستجابة."
        val para = SmartNotesEngine.summarizeInstantExtractive(text, bulleted = false, maxSentences = 2)
        assertTrue(para.contains("الذكاء الاصطناعي المحلي"))
        assertTrue(!para.contains("Action Items"))

        val bullets = SmartNotesEngine.summarizeInstantExtractive(text, bulleted = true, maxSentences = 2)
        assertTrue(bullets.lines().all { it.startsWith("• ") })

        val pSummary = SmartNotesEngine.buildDirectSummaryPrompt("أنا محمود أعمل في البرمجة", bulleted = false)
        assertTrue(pSummary.contains("لخّص النص التالي مباشرة"))

        val pParaphrase = SmartNotesEngine.buildParaphrasePrompt("السلام عليكم", ParaphraseStyle.EGYPTIAN)
        assertTrue(pParaphrase.contains("المصرية"))
    }
}

