package com.privagpt.mobile.core.speech

import java.util.Locale

internal data class AppVoiceOption(
    val id: String,
    val locale: Locale,
    val quality: Int,
    val needsNetwork: Boolean,
    val features: Set<String> = emptySet()
)

internal object AppVoicePolicy {
    // Engine-specific gender metadata must explicitly declare gender. A name or an
    // unrelated capability containing the word "male" is not a gender declaration.
    private val gender = Regex("""(?:^|[._:/-])gender\s*[:=]\s*(male|female|unknown)\s*$""")

    private fun declarations(voice: AppVoiceOption): Set<String> =
        voice.features.mapNotNull { gender.find(it.lowercase(Locale.ROOT))?.groupValues?.get(1) }.toSet()

    fun explicitlyMale(voice: AppVoiceOption): Boolean = declarations(voice) == setOf("male")

    private fun preferredLocale(locale: Locale): Locale =
        if (locale.language == "ar" && locale.country.isBlank()) Locale.forLanguageTag("ar-EG") else locale

    private fun isInstalledOffline(voice: AppVoiceOption): Boolean {
        val flags = voice.features.map { it.lowercase(Locale.ROOT) }.toSet()
        return !voice.needsNetwork && "notinstalled" !in flags &&
            ("networktts" !in flags || "embeddedtts" in flags)
    }

    fun options(voices: List<AppVoiceOption>, locale: Locale): List<AppVoiceOption> =
        voices.filter { isInstalledOffline(it) && locale.language.isNotEmpty() &&
            it.locale.language == locale.language && "female" !in declarations(it) }
            .sortedWith(compareByDescending<AppVoiceOption> { explicitlyMale(it) }
                .thenByDescending { it.locale == preferredLocale(locale) }
                .thenByDescending { it.quality }
                .thenBy { it.id })

    fun select(voices: List<AppVoiceOption>, locale: Locale, savedId: String?): AppVoiceOption? =
        options(voices, locale).let { eligible ->
            eligible.firstOrNull { it.id == savedId } ?: eligible.firstOrNull(::explicitlyMale)
        }

    // Preserve the device voice's pitch. The user-facing reader speed is relative
    // to this slightly relaxed but natural speaking pace.
    fun rate(multiplier: Float): Float = (if (multiplier.isFinite()) multiplier else 1f)
        .coerceIn(0.5f, 2.5f) * 0.95f
}
