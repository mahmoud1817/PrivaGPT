package com.privagpt.mobile.ai.rag

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RagOverviewAndStopWordsTest {

    @Test
    fun `filters conversational Arabic stop words from meaningful tokens`() {
        val tokens = RagMath.extractMeaningfulTokens("ايه موضوع المقرر هنا")
        assertFalse(tokens.contains("ايه"))
        assertFalse(tokens.contains("هنا"))
        assertTrue(tokens.contains("موضوع"))
        assertTrue(tokens.contains("المقرر"))
    }

    @Test
    fun `recognizes overview and summary queries in Arabic and English`() {
        assertTrue(RagMath.isOverviewQuery("ايه موضوع المقرر"))
        assertTrue(RagMath.isOverviewQuery("Summarize the main topic"))
        assertFalse(RagMath.isOverviewQuery("كم ميزانية المشروع"))
    }

    @Test
    fun `grants strong grounding to non-empty matches for overview queries`() {
        val matches = listOf(
            RagMatch(
                chunkId = 1L,
                docId = 1L,
                content = "مقدمة المقرر",
                score = 0.15,
                docTitle = "مقرر عقود الاستيثاق.docx"
            )
        )
        assertTrue(RagMath.hasStrongGrounding(matches, "ايه موضوع المقرر"))
        assertFalse(RagMath.hasStrongGrounding(emptyList(), "ايه موضوع المقرر"))
    }
}
