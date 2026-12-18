package com.privagpt.mobile.features.screentranslate

internal const val SCREEN_TRANSLATION_MAX_CHARS = 900
internal val SCREEN_TRANSLATION_LANGUAGE_CODES = setOf("ar", "en", "fr", "de", "es", "tr", "zh", "hi", "ur")
private val addressBarToken = Regex("""^(?:https?://)?[a-zA-Z0-9-]+(?:\.[a-zA-Z0-9-]+)+(?::[0-9]+)?(?:/\S*)?$""")

/** Bounded, human-readable text only; caller must apply screen privacy rules and require explicit review. */
internal fun screenTextForTranslation(lines: List<String>): List<String> {
    var budget = SCREEN_TRANSLATION_MAX_CHARS
    return lines.asSequence().map { it.trim() }
        .filter { it.length >= 2 && it.any(Char::isLetter) }
        .filterNot { addressBarToken.matches(it) || it.contains("[REDACTED", ignoreCase = true) }
        .distinct().take(16).mapNotNull { line ->
            if (budget <= 1) null else {
                // Avoid splitting a Unicode surrogate pair when truncating unusually long labels.
                val limit = minOf(line.length, budget - 1)
                val end = if (limit in 1 until line.length && line[limit - 1].isHighSurrogate()) limit - 1 else limit
                line.take(end).trimEnd().takeIf { it.any(Char::isLetter) }?.also { budget -= it.length + 1 }
            }
        }.toList()
}

internal fun googleTranslateLanguage(code: String, source: Boolean): String = when {
    code == "zh" -> "zh-CN"
    code in SCREEN_TRANSLATION_LANGUAGE_CODES -> code
    source -> "auto"
    else -> "en"
}
