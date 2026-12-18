package com.privagpt.mobile.features.clipsanitizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardSanitizerEngineTest {

    @Test
    fun `strips tracking query params while preserving meaningful params and redacts PII`() {
        val (cleanUrl, stripped) = ClipboardSanitizerEngine.stripTrackingParamsFromUrl(
            "https://www.youtube.com/watch?v=abc123&si=track00&utm_source=ig&fbclid=xyz"
        )
        assertEquals(3, stripped)
        assertEquals("https://www.youtube.com/watch?v=abc123", cleanUrl)

        val report = ClipboardSanitizerEngine.sanitize(
            "Contact me at dev@privagpt.app or 01012345678, key sk-testsecretkey123456, link https://a.com/?utm_medium=cpc&id=5"
        )
        assertEquals(1, report.strippedTrackingParams)
        assertTrue(report.redactedPiiCount >= 3)
        assertFalse(report.cleanedText.contains("dev@privagpt.app"))
        assertFalse(report.cleanedText.contains("sk-testsecretkey"))
        assertTrue(report.cleanedText.contains("https://a.com/?id=5"))
    }
}
