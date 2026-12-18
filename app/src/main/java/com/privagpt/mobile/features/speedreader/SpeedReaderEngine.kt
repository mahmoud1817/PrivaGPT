package com.privagpt.mobile.features.speedreader

import kotlin.math.roundToLong

data class RsvpToken(
    val word: String,
    val pivotIndex: Int,
    val delayMultiplier: Double
) {
    val prefix: String get() = if (pivotIndex > 0) word.substring(0, pivotIndex) else ""
    val pivotChar: String get() = word.getOrNull(pivotIndex)?.toString().orEmpty()
    val suffix: String get() = if (pivotIndex + 1 < word.length) word.substring(pivotIndex + 1) else ""
}

/**
 * Pure Kotlin RSVP (Rapid Serial Visual Presentation) Optimal Recognition Point (ORP) engine
 * supporting Arabic and English speed reading up to 800+ WPM.
 */
object SpeedReaderEngine {

    val WPM_PRESETS = listOf(220, 320, 450, 600, 750)

    fun tokenize(text: String): List<RsvpToken> {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return words.map { word ->
            val coreLen = word.count { it.isLetterOrDigit() }.coerceAtLeast(1)
            val idealOrp = when {
                coreLen <= 1 -> 0
                coreLen <= 5 -> 1
                coreLen <= 9 -> 2
                coreLen <= 13 -> 3
                else -> 4
            }
            val safePivot = idealOrp.coerceIn(0, (word.length - 1).coerceAtLeast(0))
            val last = word.last()
            val mult = when (last) {
                '.', '!', '?', '؟' -> 2.3
                ',', '،', ';', '؛', ':' -> 1.65
                else -> 1.0
            }
            RsvpToken(word = word, pivotIndex = safePivot, delayMultiplier = mult)
        }
    }

    fun computeDelayMs(wpm: Int, token: RsvpToken): Long {
        val baseMs = 60_000.0 / wpm.coerceIn(100, 1000)
        return (baseMs * token.delayMultiplier).roundToLong().coerceAtLeast(45L)
    }
}
