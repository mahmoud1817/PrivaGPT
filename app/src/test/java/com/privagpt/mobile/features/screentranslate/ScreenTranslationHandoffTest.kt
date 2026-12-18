package com.privagpt.mobile.features.screentranslate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenTranslationHandoffTest {
    @Test fun dropsBrowserChromeAndRedactionMarkers() {
        assertEquals(listOf("كيف تعمل الترجمة؟", "Privacy policy"), screenTextForTranslation(
            listOf("google.com", "11", "https://site.org/x", "[REDACTED]", "كيف تعمل الترجمة؟",
                "كيف تعمل الترجمة؟", "  Privacy policy ")
        ))
    }

    @Test fun keepsContentBoundedWithoutBreakingUnicode() {
        val accepted = screenTextForTranslation(listOf("A" + "👍".repeat(600), "extra"))
        assertTrue(accepted.joinToString("\n").length <= SCREEN_TRANSLATION_MAX_CHARS)
        assertFalse(accepted.first().last().isHighSurrogate())
        assertTrue(screenTextForTranslation((1..100).map { "Section $it" }).size <= 16)
    }

    @Test fun selectsOnlySupportedLanguageCodes() {
        assertEquals("auto", googleTranslateLanguage("", source = true))
        assertEquals("zh-CN", googleTranslateLanguage("zh", source = false))
        assertEquals("ar", googleTranslateLanguage("ar", source = false))
        assertEquals("en", googleTranslateLanguage("http://site", source = false))
    }
}
