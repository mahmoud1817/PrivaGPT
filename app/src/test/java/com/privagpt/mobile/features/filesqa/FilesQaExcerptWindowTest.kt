package com.privagpt.mobile.features.filesqa

import org.junit.Assert.*
import org.junit.Test

class FilesQaExcerptWindowTest {
    @Test fun lateArabicEvidenceSurvivesWithoutIncreasingTheLocalBudget() {
        val quote = "مدة الضمان سبعة أشهر."
        val source = ("تفاصيل الشحن والتوصيل. ".repeat(17)).take(332) + " " + quote
        assertFalse(source.take(320).contains(quote))
        val result = FilesQaExcerptWindow.select(source, 320, setOf("مدة", "الضمان")) { it }
        assertTrue(result.contains(quote))
        assertTrue(result.length <= 320)
        assertTrue(source.contains(result))
        assertEquals(quote, FilesQaEvidence.verify("[S1] $quote", listOf(result))?.text)
    }

    @Test fun exactSourceAndIndexRemainUnchanged() {
        val line = "الرَّقْمُ المرجعي ٠٠٧."
        val first = "Terms apply."
        val second = "التوصيل قريب. ".repeat(25) + line
        val original = listOf(first, second)
        val offered = original.map {
            FilesQaExcerptWindow.select(it, 80, setOf("المرجعي")) { word -> word.lowercase() }
        }
        assertEquals(first, offered[0])
        assertEquals(1, FilesQaEvidence.verify("[S2] $line", offered)?.sourceIndex)
        assertNull(FilesQaEvidence.verify("[S1] $line", offered))
    }

    @Test fun unmatchedQuestionStillGetsABoundedSourceExcerpt() {
        val source = "Details about shipping. ".repeat(30)
        val result = FilesQaExcerptWindow.select(source, 50, setOf("warranty")) { it.lowercase() }
        assertTrue(result.isNotBlank() && result.length <= 50)
        assertTrue(source.startsWith(result))
    }

    @Test fun shortAndEmptySourcesAndBudgetAreHandled() {
        assertEquals("abc", FilesQaExcerptWindow.select(" abc ", 3, emptySet()) { it })
        assertEquals("", FilesQaExcerptWindow.select("", 10, emptySet()) { it })
        assertEquals("", FilesQaExcerptWindow.select("abc", 0, emptySet()) { it })
    }
}
