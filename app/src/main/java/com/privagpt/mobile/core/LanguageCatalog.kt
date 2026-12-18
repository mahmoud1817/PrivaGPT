package com.privagpt.mobile.core

import java.util.Locale

data class LanguageOption(val name: String, val code: String, val locale: Locale)

object LanguageCatalog {
    val options: List<LanguageOption> = listOf(
        LanguageOption("Arabic", "ar", Locale.forLanguageTag("ar")),
        LanguageOption("English", "en", Locale.US),
        LanguageOption("French", "fr", Locale.FRANCE),
        LanguageOption("German", "de", Locale.GERMANY),
        LanguageOption("Spanish", "es", Locale.forLanguageTag("es-ES")),
        LanguageOption("Turkish", "tr", Locale.forLanguageTag("tr-TR")),
        LanguageOption("Chinese", "zh", Locale.SIMPLIFIED_CHINESE),
        LanguageOption("Hindi", "hi", Locale.forLanguageTag("hi-IN")),
        LanguageOption("Urdu", "ur", Locale.forLanguageTag("ur-PK"))
    )

    fun byName(name: String): LanguageOption =
        options.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: options[1]

    fun next(name: String): LanguageOption {
        val idx = options.indexOfFirst { it.name.equals(name, ignoreCase = true) }
        return options[(idx + 1).mod(options.size)]
    }
}
