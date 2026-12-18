package com.privagpt.mobile.features.filesqa

import com.privagpt.mobile.ai.rag.HybridRagStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfTextIndexTest {
    @Test fun indexedBlocksKeepExactTextPhysicalPageAndPositionThroughScopedSearch() = runBlocking {
        val pdf = PdfTextIndex(3)
        pdf.addPage(1, sequenceOf("Arabic guide\n\nتعليمات الاستيراد كاملة."))
        pdf.addPage(2, emptySequence())
        pdf.addPage(3, sequenceOf("ضمان الجهاز سبعة أشهر.\nوفترة التجربة يومان."))
        val doc = pdf.finish()
        assertEquals(listOf(1, 1, 3), doc.sourcePages)
        assertEquals(1, doc.skippedPdfPages)
        val store = HybridRagStore(InMemoryRagDao())
        val id = store.indexDocument("guide.pdf", "test:pdf", doc.text, doc.sourceParagraphs, sourcePages = doc.sourcePages)
        val other = store.indexDocument("other.txt", "test:other", "ضمان الجهاز أربع سنوات.")
        val search = store.searchDocumentPage("ضمان الجهاز", setOf(id)).matches.single()
        assertEquals("ضمان الجهاز سبعة أشهر.\nوفترة التجربة يومان.", search.content)
        assertEquals(3, search.sourcePage)
        assertEquals(2, search.sourceParagraphIndex)
        val matches = store.query("ضمان الجهاز", allowedDocIds = setOf(id))
        assertFalse(matches.any { it.docId == other })
        assertTrue(matches.any { it.sourcePage == 3 && it.sourceParagraphIndex == 2 && it.content.contains("سبعة أشهر") })
    }

    @Test fun scannedOrEmptyPdfFailsWithoutSyntheticText() {
        val pdf = PdfTextIndex(1)
        pdf.addPage(1, sequenceOf(" ", "---"))
        assertEquals(PdfImportProblem.Kind.NO_TEXT, assertThrows(PdfImportProblem::class.java) { pdf.finish() }.kind)
    }

    @Test fun excessivePagesOrCharactersRejectRatherThanIndexingTruncatedEvidence() {
        assertEquals(PdfImportProblem.Kind.LIMIT,
            assertThrows(PdfImportProblem::class.java) { PdfTextIndex(151) }.kind)
        val dense = PdfTextIndex(1)
        assertEquals(PdfImportProblem.Kind.LIMIT,
            assertThrows(PdfImportProblem::class.java) { dense.addPage(1, sequenceOf("x".repeat(65_537))) }.kind)
        val long = PdfTextIndex(8)
        for (page in 1..7) long.addPage(page, sequenceOf("x".repeat(65_536)))
        assertEquals(PdfImportProblem.Kind.LIMIT,
            assertThrows(PdfImportProblem::class.java) { long.addPage(8, sequenceOf("x".repeat(65_536))) }.kind)
    }
}
