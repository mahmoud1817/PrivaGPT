package com.privagpt.mobile.features.keyboardtranslate

import android.content.Context

/** Existing IME preferences, shared by the keyboard and the app's Settings tab. */
internal class KeyboardDefaults(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("priva_ime_preferences", Context.MODE_PRIVATE)

    fun layout(arabicUi: Boolean): KeyboardLanguage = KeyboardLanguage.restore(
        prefs.getString("typing_layout", null), prefs.getBoolean("arabic_layout", arabicUi)
    )

    fun source(): KeyboardTranslationLanguages.Option? =
        KeyboardTranslationLanguages.option(prefs.getString("translation_source_code", null))

    fun target(arabicUi: Boolean): KeyboardTranslationLanguages.Option = KeyboardTranslationLanguages.target(
        prefs.getString("translation_target_code", null), prefs.getInt("translation_target", -1), preferArabic = !arabicUi
    )

    fun setLayout(layout: KeyboardLanguage) = prefs.edit().putString("typing_layout", layout.tag).apply()
    fun setSource(source: KeyboardTranslationLanguages.Option?) =
        prefs.edit().putString("translation_source_code", source?.code).apply()
    fun setTarget(target: KeyboardTranslationLanguages.Option) =
        prefs.edit().putString("translation_target_code", target.code).apply()
}
