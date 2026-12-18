package com.privagpt.mobile.features.audioreader

import kotlin.math.round

/**
 * Pure Kotlin bilingual (Arabic / English) sentence segmenter, language detector,
 * and reading-duration estimator for TTS Audio Reader.
 */
object AudioReaderEngine {

    val SPEED_PRESETS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

    fun splitSentences(rawText: String, maxChunkChars: Int = 220): List<String> {
        val clean = rawText.replace("\r\n", "\n").replace("\r", "\n").trim()
        if (clean.isEmpty()) return emptyList()

        val rawParts = clean
            .split(Regex("(?<=[.!?؟؛])\\s+|\\n+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val result = mutableListOf<String>()
        rawParts.forEach { part ->
            if (part.length <= maxChunkChars) {
                result += part
            } else {
                var current = StringBuilder()
                part.split(Regex("\\s+")).forEach { word ->
                    if (current.isEmpty()) {
                        current.append(word)
                    } else if (current.length + 1 + word.length <= maxChunkChars) {
                        current.append(' ').append(word)
                    } else {
                        result += current.toString()
                        current = StringBuilder(word)
                    }
                }
                if (current.isNotEmpty()) result += current.toString()
            }
        }
        return result
    }

    fun isMostlyArabic(text: String): Boolean {
        var arCount = 0
        var enCount = 0
        for (ch in text) {
            when {
                ch in '\u0600'..'\u06FF' -> arCount++
                ch in 'A'..'Z' || ch in 'a'..'z' -> enCount++
            }
        }
        return arCount > 0 && arCount >= enCount
    }

    fun estimateMinutes(text: String, speed: Float = 1.0f): Double {
        val words = text.trim().split(Regex("\\s+")).count { it.isNotBlank() }
        if (words == 0) return 0.0
        val wpm = 155.0 * speed.coerceIn(0.5f, 2.5f)
        return round((words / wpm) * 10.0) / 10.0
    }
}
