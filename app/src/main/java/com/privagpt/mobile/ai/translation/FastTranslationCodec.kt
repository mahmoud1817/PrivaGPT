package com.privagpt.mobile.ai.translation

import com.privagpt.mobile.core.LanguageCatalog
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale

/**
 * Pure-JVM translation protocol codec & language-direction resolver:
 * - Auto-flips target language when source text is already in the requested target
 *   (e.g., English web page with English target automatically flips to Arabic)
 * - Zero-dependency parsers for Google GTX translate_a/single & MyMemory API JSON
 * - Safe batch separator encoder/decoder for <200ms single-shot screen block translation
 */
object FastTranslationCodec {

    private val json = Json { ignoreUnknownKeys = true }
    private val BATCH_SEPARATOR = "\n⟦#PRIVA#⟧\n"
    private val SEPARATOR_SPLIT_REGEX = Regex("""\s*⟦\s*#?PRIVA#?\s*⟧\s*|\s*⟦#⟧\s*""")
    private val NUMBERED_LINE_REGEX = Regex("""^\[?(\d+)]?[.):\-\s]+(.+)$""")

    fun detectDominantLangCode(text: String): String {
        if (text.isBlank()) return "auto"
        var arabicCount = 0
        var latinCount = 0
        for (ch in text) {
            when {
                ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' -> arabicCount++
                ch in 'A'..'Z' || ch in 'a'..'z' -> latinCount++
            }
        }
        return when {
            arabicCount == 0 && latinCount == 0 -> "auto"
            arabicCount > latinCount -> "ar"
            latinCount > 0 -> "en"
            else -> "auto"
        }
    }

    fun resolveEffectiveTargetLanguage(
        sampleText: String,
        requestedTarget: String,
        autoFlipSameLang: Boolean = true
    ): String {
        val trimmedReq = requestedTarget.trim()
        var arabicCount = 0
        var latinCount = 0
        for (ch in sampleText) {
            when {
                ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' -> arabicCount++
                ch in 'A'..'Z' || ch in 'a'..'z' -> latinCount++
            }
        }
        val totalLetters = arabicCount + latinCount

        if (trimmedReq.equals("Auto", ignoreCase = true) || trimmedReq.isBlank()) {
            return if (arabicCount > latinCount) "English" else "Arabic"
        }

        val canonical = LanguageCatalog.byName(trimmedReq).name
        if (!autoFlipSameLang || totalLetters == 0) return canonical

        val latinRatio = latinCount.toDouble() / totalLetters
        val arabicRatio = arabicCount.toDouble() / totalLetters

        return when {
            canonical == "English" && latinRatio > 0.55 && arabicRatio < 0.15 -> "Arabic"
            canonical == "Arabic" && arabicRatio > 0.55 && latinRatio < 0.15 -> "English"
            else -> canonical
        }
    }

    fun parseGtxJson(rawJson: String): String? {
        if (rawJson.isBlank()) return null
        return runCatching {
            val root = json.parseToJsonElement(rawJson) as? JsonArray ?: return null
            val sentences = root.firstOrNull() as? JsonArray ?: return null
            val out = StringBuilder()
            for (item in sentences) {
                val seg = item as? JsonArray ?: continue
                val piece = seg.firstOrNull()?.jsonPrimitive?.contentOrNull ?: continue
                out.append(piece)
            }
            out.toString().trim().takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    fun parseMyMemoryJson(rawJson: String): String? {
        if (rawJson.isBlank()) return null
        return runCatching {
            val obj = json.parseToJsonElement(rawJson) as? JsonObject ?: return null
            val data = obj["responseData"]?.jsonObject ?: return null
            val text = data["translatedText"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (text.isEmpty() || text.contains("MYMEMORY WARNING", ignoreCase = true)) {
                null
            } else {
                text
            }
        }.getOrNull()
    }

    fun encodeBatchSeparator(lines: List<String>): String =
        lines.joinToString(BATCH_SEPARATOR) { it.replace('\n', ' ').trim() }

    fun decodeBatchSeparator(translatedBlob: String, expectedCount: Int): List<String>? {
        if (translatedBlob.isBlank() || expectedCount <= 0) return null
        val sepParts = SEPARATOR_SPLIT_REGEX.split(translatedBlob.trim())
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (sepParts.size == expectedCount) {
            return sepParts
        }
        val rawLines = translatedBlob.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("⟦") }
            .toList()
        if (rawLines.size == expectedCount) {
            return rawLines.map { line ->
                NUMBERED_LINE_REGEX.matchEntire(line)?.groupValues?.getOrNull(2)?.trim() ?: line
            }
        }
        return null
    }
}
