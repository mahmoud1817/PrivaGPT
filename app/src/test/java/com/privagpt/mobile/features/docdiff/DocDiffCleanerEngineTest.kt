package com.privagpt.mobile.features.docdiff

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocDiffCleanerEngineTest {

    @Test
    fun `computes line diff and cleans arabic tashkeel digits and duplicates`() {
        val diff = DocDiffCleanerEngine.computeLineDiff("A\nB\nC", "A\nB2\nC\nD")
        assertEquals(2, diff.equalCount)
        assertEquals(1, diff.removedCount)
        assertEquals(2, diff.addedCount)

        val raw = "مَرْحَباً ١٢٣\n\n\nlineA\nlineA\nuser@test.com"
        val cleaned = DocDiffCleanerEngine.cleanText(
            raw = raw,
            stripTashkeel = true,
            arabicDigitsToAscii = true,
            collapseBlankLines = true,
            deduplicateLines = true
        )
        assertTrue(cleaned.contains("مرحبا 123"))
        assertFalse(cleaned.contains("١"))
        val entities = DocDiffCleanerEngine.analyzeEntities(raw)
        assertEquals(listOf("user@test.com"), entities.emails)
    }
}
