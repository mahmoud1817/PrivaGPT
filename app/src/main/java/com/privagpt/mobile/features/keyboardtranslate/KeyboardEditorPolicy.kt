package com.privagpt.mobile.features.keyboardtranslate

import android.text.InputType
import android.view.inputmethod.EditorInfo

/** An editor can allow typing without allowing private drafts or predictive features. */
internal data class KeyboardEditorPolicy(
    val layout: EditorLayout,
    val translate: Boolean,
    val action: Int,
    val autoCapitalize: Boolean,
    val decimals: Boolean = false,
    val signed: Boolean = false,
    val specialLiteral: String? = null,
) {
    companion object {
        fun of(type: Int, options: Int, customAction: Int = 0, labeled: Boolean = false): KeyboardEditorPolicy {
            val klass = type and InputType.TYPE_MASK_CLASS
            val variation = type and InputType.TYPE_MASK_VARIATION
            val text = klass == InputType.TYPE_CLASS_TEXT
            val secret = text && variation in setOf(
                InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            )
            val address = text && variation in setOf(
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
            )
            val uri = text && variation == InputType.TYPE_TEXT_VARIATION_URI
            val layout = when (klass) {
                InputType.TYPE_CLASS_NUMBER -> EditorLayout.NUMERIC
                InputType.TYPE_CLASS_PHONE -> EditorLayout.PHONE
                InputType.TYPE_CLASS_DATETIME -> EditorLayout.DATETIME
                InputType.TYPE_CLASS_TEXT -> EditorLayout.TEXT
                else -> EditorLayout.RAW
            }
            val declared = options and EditorInfo.IME_MASK_ACTION
            val action = when {
                options and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0 -> EditorInfo.IME_ACTION_NONE
                labeled && customAction != 0 -> customAction
                declared in setOf(EditorInfo.IME_ACTION_NONE, EditorInfo.IME_ACTION_UNSPECIFIED) ->
                    EditorInfo.IME_ACTION_NONE
                else -> declared
            }
            return KeyboardEditorPolicy(
                layout = layout,
                translate = text && !secret && !address && !uri &&
                    options and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING == 0,
                action = action,
                autoCapitalize = text && !secret && !address && !uri &&
                    type and (InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_CAP_WORDS or
                        InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS) != 0,
                decimals = klass == InputType.TYPE_CLASS_NUMBER && type and InputType.TYPE_NUMBER_FLAG_DECIMAL != 0,
                signed = klass == InputType.TYPE_CLASS_NUMBER && type and InputType.TYPE_NUMBER_FLAG_SIGNED != 0,
                specialLiteral = if (address) "@" else if (uri) "/" else null
            )
        }
    }
}

internal enum class EditorLayout { TEXT, NUMERIC, PHONE, DATETIME, RAW }
internal enum class KeyboardLanguage(
    val tag: String, val label: String, val cased: Boolean = true
) {
    AR("ar", "العربية", false),
    EN("en", "English"),
    FR("fr", "Français"),
    DE("de", "Deutsch"),
    ES("es", "Español"),
    TR("tr", "Türkçe"),
    RU("ru", "Русский");

    companion object {
        fun restore(tag: String?, legacyArabic: Boolean): KeyboardLanguage =
            entries.firstOrNull { it.tag == tag } ?: if (legacyArabic) AR else EN
    }
}
internal enum class KeyboardPage { LETTERS, SYMBOLS, MORE, EMOJI }
internal enum class Shift { OFF, ONCE, LOCKED }

internal object KeyboardLayouts {
    private fun chars(value: String) = value.map(Char::toString)

    fun rows(language: KeyboardLanguage, page: KeyboardPage, shift: Shift): List<List<String>> = when (page) {
        KeyboardPage.SYMBOLS -> listOf("1234567890", "@#%&*-+()/", "!؟?,.:\"'").map(::chars)
        KeyboardPage.MORE -> listOf("[]{}<>^~|\\", "_=€£¥$÷×", "©®™؛…،َُِّْ").map(::chars)
        KeyboardPage.EMOJI -> listOf(
            listOf("😀", "😂", "🙂", "🙃", "😉", "😍", "😅", "😎", "🥲", "🤔"),
            listOf("👍", "👏", "🙌", "🤝", "🤲", "💚", "💙", "✨", "✅", "❌"),
            listOf("🔥", "🎉", "🌟", "🌙", "☀️", "💡", "❤️", "💯")
        )
        KeyboardPage.LETTERS -> when (language) {
            KeyboardLanguage.AR -> if (shift == Shift.OFF) {
                // Standard Android Gboard / Arabic 101 layout (L -> R; root layoutDirection is LTR)
                listOf(
                    listOf("ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج", "د"),
                    listOf("ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك", "ط"),
                    listOf("ذ", "ئ", "ء", "ؤ", "ر", "لا", "ى", "ة", "و", "ز", "ظ")
                )
            } else {
                listOf(
                    listOf("أ", "إ", "آ", "ٱ", "ؤ", "ئ", "ى", "ة", "لأ", "لإ", "لآ"),
                    chars("ًٌٍَُِّْـ"),
                    chars("ذدزژگپچڤ")
                )
            }
            else -> when (language) {
                KeyboardLanguage.FR -> listOf("azertyuiop", "qsdfghjklm", "wxcvbn")
                KeyboardLanguage.DE -> listOf("qwertzuiopü", "asdfghjklöä", "yxcvbnmß")
                KeyboardLanguage.ES -> listOf("qwertyuiop", "asdfghjklñ", "zxcvbnm")
                KeyboardLanguage.TR -> listOf("qwertyuıopğü", "asdfghjklşi", "zxcvbnmöç")
                KeyboardLanguage.RU -> listOf("йцукенгшщзх", "фывапролджэ", "ячсмитьбюъё")
                else -> listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
            }.map { row -> chars(row).map { casing(it, language, shift) } }
        }
    }

    private fun casing(key: String, language: KeyboardLanguage, shift: Shift): String =
        if (shift == Shift.OFF) key else if (key == "ß") "ẞ"
        else key.uppercase(java.util.Locale.forLanguageTag(language.tag))

    fun alternatives(language: KeyboardLanguage, key: String, shift: Shift): List<String> {
        val base = key.lowercase(java.util.Locale.forLanguageTag(language.tag))
        val common = when (base) {
            "a" -> "àáâäæãå"
            "c" -> "ç"
            "e" -> "éèêë"
            "i" -> "íìîï"
            "n" -> "ñ"
            "o" -> "óòôöœõ"
            "s" -> "ß"
            "u" -> "úùûü"
            "y" -> "ýÿ"
            "." -> "…:;"
            "?" -> "¿؟"
            "!" -> "¡"
            else -> ""
        }
        if (language == KeyboardLanguage.AR) {
            val arabicAlts = when (base) {
                "ا" -> listOf("أ", "إ", "آ", "ٱ")
                "لا" -> listOf("لأ", "لإ", "لآ")
                "ي" -> listOf("ى", "ئ")
                "ه" -> listOf("ة")
                "و" -> listOf("ؤ")
                else -> emptyList()
            }
            return arabicAlts.filterNot { it == key }.distinct()
        }
        return chars(if (language == KeyboardLanguage.RU) {
            if (base == "е") "ё" else ""
        } else common).map { casing(it, language, shift) }.filterNot { it == key }.distinct()
    }

    fun keypad(policy: KeyboardEditorPolicy): List<List<String>> = when (policy.layout) {
        EditorLayout.PHONE -> listOf("123", "456", "789", "*0#", "+(),;").map(::chars)
        EditorLayout.DATETIME -> listOf("123", "456", "789", "/0:", "-.").map(::chars)
        else -> listOf("123", "456", "789").map(::chars) +
            listOf(buildList { if (policy.signed) add("-"); add("0"); if (policy.decimals) add(".") })
    }
}
