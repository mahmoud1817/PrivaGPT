package com.privagpt.mobile.features.keyboardtranslate

internal object KeyboardTranslationLanguages {
    data class Option(val code: String, val label: String, val promptName: String)

    // Preserve the first 12 positions for migration from the previous preference.
    val options = listOf(
        Option("zh", "简体中文", "Simplified Chinese"), Option("ja", "日本語", "Japanese"),
        Option("ar", "العربية", "Arabic"), Option("en", "English", "English"),
        Option("fr", "Français", "French"), Option("de", "Deutsch", "German"),
        Option("es", "Español", "Spanish"), Option("tr", "Türkçe", "Turkish"),
        Option("hi", "हिन्दी", "Hindi"), Option("ur", "اردو", "Urdu"),
        Option("ko", "한국어", "Korean"), Option("ru", "Русский", "Russian"),
        Option("pt", "Português", "Portuguese"), Option("it", "Italiano", "Italian"),
        Option("fa", "فارسی", "Persian"), Option("id", "Indonesia", "Indonesian"),
        Option("bn", "বাংলা", "Bengali"), Option("vi", "Tiếng Việt", "Vietnamese"),
        Option("uk", "Українська", "Ukrainian"), Option("nl", "Nederlands", "Dutch"),
        Option("el", "Ελληνικά", "Greek"), Option("he", "עברית", "Hebrew"),
        Option("th", "ไทย", "Thai"), Option("pl", "Polski", "Polish")
    )

    fun option(code: String?): Option? = options.firstOrNull { it.code == code }

    fun target(savedCode: String?, oldIndex: Int, preferArabic: Boolean): Option =
        option(savedCode) ?: options.getOrNull(oldIndex.takeIf { it in 0..11 } ?: -1)
            ?: requireNotNull(option(if (preferArabic) "ar" else "en"))

    /** Auto is a null source. An explicit same-language no-op is not called a translation. */
    fun acceptsPair(source: Option?, target: Option): Boolean = source?.code != target.code
}
