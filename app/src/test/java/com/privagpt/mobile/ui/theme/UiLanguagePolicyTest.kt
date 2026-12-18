package com.privagpt.mobile.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UiLanguagePolicyTest {
    @Test fun systemSettingResolvesLanguageEveryTime() {
        assertEquals(UiLanguagePolicy.State("system", "ar"), UiLanguagePolicy.resolve(null, "ar-EG,en"))
        assertEquals(UiLanguagePolicy.State("system", "en"), UiLanguagePolicy.resolve(null, "en-GB,ar-EG"))
    }

    @Test fun explicitLanguageOverridesSystemAndClearingReverts() {
        assertEquals(UiLanguagePolicy.State("en", "en"), UiLanguagePolicy.resolve("en", "ar-EG"))
        assertEquals(UiLanguagePolicy.State("system", "ar"), UiLanguagePolicy.resolve(null, "ar-EG"))
    }

    @Test fun supportedFallbackRespectsPlatformLocaleOrder() {
        assertEquals("ar", UiLanguagePolicy.resolve(null, "es-ES,ar_EG,en").effective)
        assertEquals("en", UiLanguagePolicy.resolve(null, "es-ES,fr").effective)
    }

    @Test fun languageTagMatchingIsNotPrefixMatching() {
        assertEquals("ar", UiLanguagePolicy.firstSupported("AR-eg"))
        assertNull(UiLanguagePolicy.firstSupported("arg,art,system"))
    }
}
