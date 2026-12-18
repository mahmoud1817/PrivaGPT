package com.privagpt.mobile.features.filesqa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfOcrPolicyTest {
    @Test fun modelIdentityRequiresExactPinnedSizeAndSha256() {
        val ara = "e3206d3dc87fd50c24a0fb9f01838615911d25168f4e64415244b67d2bb3e729"
        val eng = "7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2"
        assertEquals("ara", identifyOcrModel(1_432_056, ara))
        assertEquals("eng", identifyOcrModel(4_113_088, eng))
        assertNull(identifyOcrModel(1_432_056, eng))
        assertNull(identifyOcrModel(4_113_087, eng))
        assertNull(identifyOcrModel(4_113_088, "0".repeat(64)))
    }

    @Test fun rasterAllocationIsBoundedForPortraitLandscapeAndExtremePdfPoints() {
        val pages = listOf(612 to 792, 792 to 612, Int.MAX_VALUE to Int.MAX_VALUE, 1 to Int.MAX_VALUE)
        for ((w, h) in pages) {
            val (width, height) = ocrRasterSize(w, h)
            assertTrue(width in 1..OCR_MAX_LONG_EDGE)
            assertTrue(height in 1..OCR_MAX_LONG_EDGE)
            assertTrue(width.toLong() * height <= OCR_MAX_PIXELS)
        }
    }
}
