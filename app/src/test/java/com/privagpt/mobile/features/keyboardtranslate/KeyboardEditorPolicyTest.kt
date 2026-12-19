package com.privagpt.mobile.features.keyboardtranslate

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.*
import org.junit.Test

class KeyboardEditorPolicyTest {
    @Test fun ordinaryEditorsAllowDirectInputAndOptionalTranslation() {
        val text = KeyboardEditorPolicy.of(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_SEND)
        assertEquals(EditorLayout.TEXT, text.layout)
        assertTrue(text.translate)
        assertEquals(EditorInfo.IME_ACTION_SEND, text.action)
        assertFalse(text.autoCapitalize)
        assertTrue(KeyboardEditorPolicy.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, 0).autoCapitalize)
    }

    @Test fun passwordsAllowTypingButNotTranslation() {
        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) {
            val policy = KeyboardEditorPolicy.of(InputType.TYPE_CLASS_TEXT or variation, EditorInfo.IME_ACTION_DONE)
            assertEquals(EditorLayout.TEXT, policy.layout)
            assertFalse(policy.translate)
            assertEquals(EditorInfo.IME_ACTION_DONE, policy.action)
        }
    }

    @Test fun addressAndUriGetDirectShortcutsAndNoTranslation() {
        val email = KeyboardEditorPolicy.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS, 0)
        val uri = KeyboardEditorPolicy.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, 0)
        assertEquals("@", email.specialLiteral)
        assertEquals("/", uri.specialLiteral)
        assertFalse(email.translate)
        assertFalse(uri.translate)
    }

    @Test fun respectsPrivateEditorFlag() {
        val policy = KeyboardEditorPolicy.of(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        assertEquals(EditorLayout.TEXT, policy.layout)
        assertFalse(policy.translate)
    }

    @Test fun customEditorActionAndNoEnterActionFlagAreRespected() {
        assertEquals(321, KeyboardEditorPolicy.of(InputType.TYPE_CLASS_TEXT, 0, 321, true).action)
        assertEquals(EditorInfo.IME_ACTION_NONE, KeyboardEditorPolicy.of(InputType.TYPE_CLASS_TEXT,
            EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION, 321, true).action)
        assertEquals(EditorInfo.IME_ACTION_NONE, KeyboardEditorPolicy.of(InputType.TYPE_CLASS_TEXT, 0).action)
    }

    @Test fun pinKeypadIsNumericWithoutTranslationOrDecimal() {
        val pin = KeyboardEditorPolicy.of(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD, 0)
        assertEquals(EditorLayout.NUMERIC, pin.layout)
        assertFalse(pin.translate)
        assertEquals("1234567890".toSet(), KeyboardLayouts.keypad(pin).flatten().joinToString("").toSet())
    }

    @Test fun allowedDecimalAndSignedKeysAndPhoneSymbols() {
        val number = KeyboardEditorPolicy.of(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED or
            InputType.TYPE_NUMBER_FLAG_DECIMAL, 0)
        assertEquals(listOf("-", "0", "."), KeyboardLayouts.keypad(number).last())
        val phone = KeyboardEditorPolicy.of(InputType.TYPE_CLASS_PHONE, 0)
        assertEquals(EditorLayout.PHONE, phone.layout)
        assertTrue(KeyboardLayouts.keypad(phone).flatten().containsAll(listOf("+", "#", "*")))
        assertFalse(phone.translate)
    }

    @Test fun baseArabicAndEnglishAlphabetsAreComplete() {
        val arabicRows = KeyboardLayouts.rows(KeyboardLanguage.AR, KeyboardPage.LETTERS, Shift.OFF)
        assertEquals(
            listOf("ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج", "د"),
            arabicRows[0]
        )
        assertEquals(
            listOf("ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك", "ط"),
            arabicRows[1]
        )
        assertEquals(
            listOf("ذ", "ئ", "ء", "ؤ", "ر", "لا", "ى", "ة", "و", "ز", "ظ"),
            arabicRows[2]
        )
        val arabic = arabicRows.flatten().joinToString("")
        assertTrue("ابتثجحخدذرزسشصضطظعغفقكلمنهوي".all { it in arabic })
        val arabicShift = KeyboardLayouts.rows(KeyboardLanguage.AR, KeyboardPage.LETTERS, Shift.ONCE).flatten()
        assertTrue(arabicShift.containsAll(listOf("أ", "إ", "آ")))
        assertTrue(KeyboardLayouts.alternatives(KeyboardLanguage.AR, "ا", Shift.OFF).containsAll(listOf("أ", "إ", "آ")))
        assertTrue(KeyboardLayouts.alternatives(KeyboardLanguage.AR, "لا", Shift.OFF).containsAll(listOf("لأ", "لإ", "لآ")))
        val english = KeyboardLayouts.rows(KeyboardLanguage.EN, KeyboardPage.LETTERS, Shift.LOCKED).flatten().joinToString("")
        assertEquals(('A'..'Z').toSet(), english.toSet())
    }

    @Test fun symbolPagesHaveRequiredAsciiAndArabicPunctuation() {
        val symbols = listOf(KeyboardPage.SYMBOLS, KeyboardPage.MORE).flatMap { p ->
            KeyboardLayouts.rows(KeyboardLanguage.AR, p, Shift.OFF).flatten()
        }
        assertTrue(symbols.containsAll(listOf("@", "/", ":", "؟", "،", "؛", "َ", "\\")))
    }
}
