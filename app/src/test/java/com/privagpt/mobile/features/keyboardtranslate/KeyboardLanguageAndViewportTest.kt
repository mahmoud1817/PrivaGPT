package com.privagpt.mobile.features.keyboardtranslate

import org.junit.Assert.*
import org.junit.Test

class KeyboardLanguageAndViewportTest {
    @Test fun viewportOnlyReservesSystemAreaNotAlreadyExcluded() {
        assertEquals(24, KeyboardViewport.uncoveredInset(24, 0))
        assertEquals(12, KeyboardViewport.uncoveredInset(24, 12))
        assertEquals(0, KeyboardViewport.uncoveredInset(24, 24))
        assertEquals(0, KeyboardViewport.uncoveredInset(24, 45))
        assertEquals(0, KeyboardViewport.uncoveredInset(-1, 0))
        assertEquals(34, KeyboardViewport.uncoveredInset(34, -12))
    }

    @Test fun persistsTypingLayoutWithoutChangingTargetAndMigratesLegacyChoices() {
        assertEquals(KeyboardLanguage.AR, KeyboardLanguage.restore(null, true))
        assertEquals(KeyboardLanguage.EN, KeyboardLanguage.restore("unknown", false))
        assertEquals(KeyboardLanguage.FR, KeyboardLanguage.restore("fr", true))
        assertEquals("ar", KeyboardTranslationLanguages.target(null, 2, false).code)
        assertEquals("es", KeyboardTranslationLanguages.target("es", 2, false).code)
        assertEquals("en", KeyboardTranslationLanguages.target(null, -1, false).code)
        assertEquals("ar", KeyboardTranslationLanguages.target(null, 55, true).code)
    }

    @Test fun newTypingLayoutsKeepNativeKeysAndTurkishDottedCapitalI() {
        fun keys(lang: KeyboardLanguage, shift: Shift = Shift.OFF) =
            KeyboardLayouts.rows(lang, KeyboardPage.LETTERS, shift).flatten()
        assertEquals("a", keys(KeyboardLanguage.FR).first())
        assertTrue(keys(KeyboardLanguage.DE).containsAll(listOf("ö", "ü", "ä", "ß")))
        assertTrue(keys(KeyboardLanguage.ES).contains("ñ"))
        assertTrue(keys(KeyboardLanguage.TR, Shift.LOCKED).containsAll(listOf("İ", "I", "Ş", "Ğ")))
        assertTrue(keys(KeyboardLanguage.RU).containsAll(listOf("ж", "ё", "я")))
        assertTrue(KeyboardLayouts.alternatives(KeyboardLanguage.FR, "e", Shift.OFF).contains("é"))
        assertTrue(KeyboardLayouts.alternatives(KeyboardLanguage.AR, "ا", Shift.OFF).contains("أ"))
    }

    @Test fun translationUsesIndependentLanguagePairAndRejectsExplicitNoOp() {
        val ar = requireNotNull(KeyboardTranslationLanguages.option("ar"))
        val en = requireNotNull(KeyboardTranslationLanguages.option("en"))
        assertTrue(KeyboardTranslationLanguages.options.size >= 20)
        assertTrue(KeyboardTranslationLanguages.acceptsPair(null, ar))
        assertTrue(KeyboardTranslationLanguages.acceptsPair(ar, en))
        assertFalse(KeyboardTranslationLanguages.acceptsPair(ar, ar))
    }
}
