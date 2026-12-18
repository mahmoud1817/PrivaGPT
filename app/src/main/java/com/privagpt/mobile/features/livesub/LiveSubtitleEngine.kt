package com.privagpt.mobile.features.livesub

import com.privagpt.mobile.core.LanguageCatalog
import java.util.Locale

data class SubtitleSegment(
    val timestampMs: Long,
    val original: String,
    val translated: String
)

enum class CaptionFontScale(val label: String, val originalSp: Int, val translatedSp: Int) {
    SMALL("S", 12, 14),
    MEDIUM("M", 14, 17),
    LARGE("L", 17, 21);

    fun next(): CaptionFontScale = when (this) {
        SMALL -> MEDIUM
        MEDIUM -> LARGE
        LARGE -> SMALL
    }
}

/**
 * Pure Kotlin helper engine for Live Subtitles:
 * hallucination/duplicate filtering, <1ms offline phrase translation fallback,
 * .srt & Markdown formatting, and multi-language demo transcript generation.
 */
object LiveSubtitleEngine {

    private val WHISPER_HALLUCINATIONS = listOf(
        "thank you for watching",
        "thanks for watching",
        "subtitles by",
        "[blank_audio]",
        "[music]",
        "(music)",
        "اشترك في القناة"
    )

    private val EN_AR_PHRASES: List<Pair<String, String>> = listOf(
        "welcome everyone" to "أهلاً بالجميع",
        "welcome to the meeting" to "مرحباً بكم في الاجتماع",
        "welcome" to "أهلاً وسهلاً",
        "hello" to "مرحباً",
        "hi" to "أهلاً",
        "good morning" to "صباح الخير",
        "good evening" to "مساء الخير",
        "today we will discuss" to "اليوم سنناقش",
        "the deadline is tomorrow" to "الموعد النهائي غداً",
        "please send the report" to "يرجى إرسال التقرير",
        "thank you very much" to "شكراً جزيلاً",
        "thank you" to "شكراً لك",
        "thanks" to "شكراً",
        "any questions" to "هل يوجد أي أسئلة؟",
        "one moment please" to "لحظة واحدة من فضلك",
        "please speak slower" to "من فضلك تحدث ببطء",
        "yes i understand" to "نعم، أفهم ذلك",
        "i understand" to "أفهم ذلك",
        "please repeat that" to "يرجى إعادة ذلك",
        "please hold on" to "يرجى الانتظار",
        "goodbye" to "مع السلامة"
    )

    private val EN_TO_AR_MAP: Map<String, String> = EN_AR_PHRASES.toMap()
    private val AR_TO_EN_MAP: Map<String, String> = buildMap {
        EN_AR_PHRASES.forEach { (en, ar) -> put(normalizeLookupKey(ar), en.replaceFirstChar { it.titlecase(Locale.US) }) }
        put(normalizeLookupKey("السلام عليكم"), "Peace be upon you")
        put(normalizeLookupKey("شكراً"), "Thank you")
        put(normalizeLookupKey("شكرا"), "Thank you")
        put(normalizeLookupKey("شكرا لك"), "Thank you")
        put(normalizeLookupKey("مرحبا"), "Hello")
        put(normalizeLookupKey("اهلا بالجميع"), "Welcome everyone")
    }

    fun shouldAcceptSegment(rawText: String, previousOriginal: String?): Boolean {
        val cleaned = rawText.trim()
        if (cleaned.isEmpty()) return false
        if (!cleaned.any { it.isLetterOrDigit() }) return false
        val lower = cleaned.lowercase(Locale.ROOT)
        if (WHISPER_HALLUCINATIONS.any { lower.contains(it) }) return false
        if (previousOriginal != null && cleaned.equals(previousOriginal.trim(), ignoreCase = true)) {
            return false
        }
        return true
    }

    fun offlineQuickTranslate(text: String, targetLanguage: String): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ""
        val key = normalizeLookupKey(trimmed)
        val langOption = LanguageCatalog.byName(targetLanguage)
        when (langOption.code) {
            "ar" -> EN_TO_AR_MAP[key]?.let { return it }
            "en" -> AR_TO_EN_MAP[key]?.let { return it }
        }
        return "[${langOption.code}] $trimmed"
    }

    fun formatSrt(segments: List<SubtitleSegment>): String {
        if (segments.isEmpty()) return "No captured subtitle segments yet."
        val startBase = segments.first().timestampMs
        return segments.mapIndexed { idx, seg ->
            val offsetStart = (seg.timestampMs - startBase).coerceAtLeast(0L)
            val offsetEnd = offsetStart + 2600L
            "${idx + 1}\n${formatSrtTime(offsetStart)} --> ${formatSrtTime(offsetEnd)}\n${seg.original}\n${seg.translated}"
        }.joinToString("\n\n")
    }

    fun formatMarkdownNote(
        segments: List<SubtitleSegment>,
        targetLanguage: String,
        sessionLabel: String
    ): String {
        if (segments.isEmpty()) {
            return "# Live Subtitles — $sessionLabel\n\n- Target Language: $targetLanguage\n\nNo subtitle segments captured."
        }
        val startBase = segments.first().timestampMs
        val lines = segments.mapIndexed { idx, seg ->
            val relSec = ((seg.timestampMs - startBase).coerceAtLeast(0L)) / 1000L
            val stamp = String.format(Locale.US, "%02d:%02d", relSec / 60L, relSec % 60L)
            "${idx + 1}. [$stamp] ${seg.original} -> ${seg.translated}"
        }
        return buildString {
            appendLine("# Live Subtitles — $sessionLabel")
            appendLine()
            appendLine("- Target Language: $targetLanguage")
            appendLine("- Segments: ${segments.size}")
            appendLine()
            append(lines.joinToString("\n"))
        }.trim()
    }

    fun demoStreamSamples(targetLanguage: String): List<Pair<String, String>> {
        val code = LanguageCatalog.byName(targetLanguage).code
        return when (code) {
            "ar" -> listOf(
                "Welcome to the Q4 mobile architecture review." to "مرحباً بكم في مراجعة معمارية تطبيقات الموبايل للربع الرابع.",
                "Our main priority is sub-ten millisecond offline response speed." to "أولويتنا الأساسية هي سرعة استجابة أوفلاين في أقل من عشر مللي ثانية.",
                "Please upload the final benchmark report by Thursday." to "يرجى رفع تقرير قياس الأداء النهائي قبل يوم الخميس."
            )
            "en" -> listOf(
                "مرحباً بكم في مراجعة معمارية تطبيقات الموبايل للربع الرابع." to "Welcome to the Q4 mobile architecture review.",
                "أولويتنا الأساسية هي سرعة استجابة أوفلاين في أقل من عشر مللي ثانية." to "Our main priority is sub-ten millisecond offline response speed.",
                "يرجى رفع تقرير قياس الأداء النهائي قبل يوم الخميس." to "Please upload the final benchmark report by Thursday."
            )
            "fr" -> listOf(
                "Welcome to the Q4 mobile architecture review." to "Bienvenue à la revue d'architecture mobile du T4.",
                "Our main priority is sub-ten millisecond offline response speed." to "Notre priorité est une réponse hors ligne sous dix millisecondes.",
                "Please upload the final benchmark report by Thursday." to "Veuillez téléverser le rapport final avant jeudi."
            )
            "de" -> listOf(
                "Welcome to the Q4 mobile architecture review." to "Willkommen zur Mobile-Architekturprüfung für Q4.",
                "Our main priority is sub-ten millisecond offline response speed." to "Unsere Priorität ist Offline-Antwortzeit unter zehn Millisekunden.",
                "Please upload the final benchmark report by Thursday." to "Bitte laden Sie den Benchmark-Bericht bis Donnerstag hoch."
            )
            "es" -> listOf(
                "Welcome to the Q4 mobile architecture review." to "Bienvenidos a la revisión de arquitectura móvil del T4.",
                "Our main priority is sub-ten millisecond offline response speed." to "Nuestra prioridad es la respuesta sin conexión en menos de diez milisegundos.",
                "Please upload the final benchmark report by Thursday." to "Por favor suba el informe final antes del jueves."
            )
            "tr" -> listOf(
                "Welcome to the Q4 mobile architecture review." to "4. çeyrek mobil mimari incelemesine hoş geldiniz.",
                "Our main priority is sub-ten millisecond offline response speed." to "Önceliğimiz on milisaniyenin altında çevrimdışı yanıt hızıdır.",
                "Please upload the final benchmark report by Thursday." to "Lütfen final performans raporunu Perşembe gününe kadar yükleyin."
            )
            else -> listOf(
                "Welcome to the Q4 mobile architecture review." to "[$code] Welcome to the Q4 mobile architecture review.",
                "Our main priority is sub-ten millisecond offline response speed." to "[$code] Our main priority is sub-ten millisecond offline response speed.",
                "Please upload the final benchmark report by Thursday." to "[$code] Please upload the final benchmark report by Thursday."
            )
        }
    }

    private fun normalizeLookupKey(raw: String): String =
        raw.trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("[\\p{P}\\p{S}]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun formatSrtTime(ms: Long): String {
        val hrs = ms / 3_600_000
        val mins = (ms % 3_600_000) / 60_000
        val secs = (ms % 60_000) / 1_000
        val millis = ms % 1_000
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hrs, mins, secs, millis)
    }
}

