package com.privagpt.mobile.features.pdfkit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfToolkitEngineTest {

    @Test
    fun `paginateText wraps long lines cleanly into bounded A4 pages`() {
        val sample = (1..45).joinToString("\n") { "Paragraph item #$it with enough words to test wrapping across boundaries smoothly" }
        val pages = PdfToolkitEngine.paginateText(sample, maxCharsPerLine = 40, maxLinesPerPage = 20)
        assertTrue(pages.size >= 3)
        pages.forEach { pageLines ->
            assertTrue(pageLines.size <= 20)
            pageLines.forEach { line -> assertTrue(line.length <= 40) }
        }
    }

    @Test
    fun `parsePageRange and sanitizePdfFileName handle mixed input safely`() {
        assertEquals(listOf(0, 2, 3, 4), PdfToolkitEngine.parsePageRange("1, 3-5, 99", 6))
        assertEquals(listOf(0, 1, 2), PdfToolkitEngine.parsePageRange("", 3))
        assertEquals("my_report_1.pdf", PdfToolkitEngine.sanitizePdfFileName("my / report: 1"))
        assertEquals("notes.pdf", PdfToolkitEngine.sanitizePdfFileName("notes.pdf"))
    }
}
