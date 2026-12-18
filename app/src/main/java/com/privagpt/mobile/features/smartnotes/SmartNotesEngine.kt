package com.privagpt.mobile.features.smartnotes

import java.util.Locale

enum class WritingStudioTab(val labelAr: String) {
    SUMMARIZE("✂️ اختصار وتلخيص"),
    PARAPHRASE("✨ إعادة صياغة"),
    MEETING_NOTES("📋 نقاط ومهام")
}

enum class ParaphraseStyle(val labelAr: String, val instruction: String) {
    PROFESSIONAL(
        "احترافي رسمي",
        "أعد صياغة النص التالي بأسلوب رسمي احترافي مهذّب وواضح مع الحفاظ التام على المعنى واللغة الأصلية. اكتب النص المعاد صياغته فقط بدون أي مقدمات أو علامات تنصيص أو قوائم:"
    ),
    SIMPLE(
        "مبسّط وواضح",
        "أعد صياغة النص التالي بأسلوب سلس وبسيط وسهل الفهم مع الحفاظ على المعنى الكامل ولغة النص. اكتب النتيجة فقط بدون مقدمات:"
    ),
    EGYPTIAN(
        "لهجة مصرية",
        "أعد صياغة النص التالي باللهجة المصرية المحترمة والطبيعية الواضحة بدون مبالغة أو حشو. اكتب الصياغة النهائية فقط بدون مقدمات أو علامات تنصيص:"
    ),
    GRAMMAR_FIX(
        "تصحيح إملائي",
        "صحّح جميع الأخطاء الإملائية والنحوية وعلامات الترقيم في النص التالي مع الحفاظ على أسلوبه ولغته كما هي. أرجع النص المصحح فقط:"
    ),
    SHORTEN(
        "اختصار شديد",
        "اختصر النص التالي إلى أقل عدد كلمات ممكن مع الإبقاء على الفكرة الأساسية كاملة وبنفس اللغة. أرجع النص المختصر فقط:"
    ),
    EXPAND(
        "توسيع الفكرة",
        "وسّع النص التالي بصياغة متماسكة وواضحة ومقنعة بنفس لغة النص الأصلي دون مقدمات:"
    )
}

data class StructuredSmartNote(
    val suggestedTitle: String,
    val keyPoints: List<String>,
    val actionItems: List<String>,
    val datesAndFigures: List<String>,
    val wordCount: Int,
    val estimatedReadSec: Int,
    val formattedMarkdown: String
)

/**
 * Pure Kotlin Smart Notes & Meeting Summarizer engine:
 * <5ms deterministic bilingual (Arabic + English) extraction of Key Points,
 * Action Items, and Dates/Times/Currencies/Percentages with Markdown export.
 */
object SmartNotesEngine {

    private val CLAUSE_SPLIT_REGEX = Regex("(?:\\r?\\n)+|(?<!\\d)\\.(?!\\d)|[؟?!؛]")
    private val BULLET_PREFIX_REGEX = Regex("^(?:[-*•]+|\\d+[.)])\\s*")

    private val ACTION_MARKERS = listOf(
        "todo", "to-do", "action", "must", "need to", "should", "please",
        "will ", "deadline", "deliver", "send", "review", "upload", "prepare",
        "schedule", "follow up", "approve", "complete",
        "يجب", "لازم", "مطلوب", "مهمة", "يرجى", "سيتم", "تسليم", "إرسال",
        "ارسال", "مراجعة", "متابعة", "رفع", "تحضير", "تحديد", "اعتماد"
    )

    private val ISO_SLASH_DATE_REGEX = Regex("""\b\d{4}-\d{2}-\d{2}\b|\b\d{1,2}/\d{1,2}(?:/\d{2,4})?\b""")
    private val TIME_REGEX = Regex("""(?i)\b\d{1,2}:\d{2}(?:\s?(?:AM|PM))?(?=\s|$|[.,،؛?!])|\d{1,2}:\d{2}\s?(?:ص|م)(?=\s|$|[.,،؛?!])""")
    private val FIGURE_REGEX = Regex(
        """(?i)(?:USD|EGP|SAR|EUR)\s?\d+(?:[.,]\d+)*(?:%)?|\d+(?:[.,]\d+)*(?:\s?(?:EGP|USD|SAR|EUR|جنيه|ج\.م|ريال|دولار|%))|\$\s?\d+(?:[.,]\d+)*"""
    )
    private val RELATIVE_DATE_TOKENS = listOf(
        "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday",
        "tomorrow", "next week", "today",
        "الأسبوع القادم", "الاسبوع القادم",
        "الأحد", "الاحد", "الإثنين", "الاثنين", "الثلاثاء", "الأربعاء", "الاربعاء",
        "الخميس", "الجمعة", "الجمعه", "السبت", "غداً", "غدا", "اليوم"
    )

    fun analyzeInstant(rawText: String): StructuredSmartNote {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) {
            return StructuredSmartNote(
                suggestedTitle = "Smart Note",
                keyPoints = emptyList(),
                actionItems = emptyList(),
                datesAndFigures = emptyList(),
                wordCount = 0,
                estimatedReadSec = 0,
                formattedMarkdown = "# Smart Note\n\nNo content provided."
            )
        }

        val words = trimmed.split(Regex("\\s+")).filter { it.isNotBlank() }
        val wordCount = words.size
        val estimatedReadSec = maxOf(5, ((wordCount * 60) + 179) / 180)

        val clauses = CLAUSE_SPLIT_REGEX.split(trimmed)
            .map { it.replace(BULLET_PREFIX_REGEX, "").replace(Regex("\\s+"), " ").trim() }
            .filter { it.length >= 4 }

        val firstClause = clauses.firstOrNull().orEmpty()
        val suggestedTitle = when {
            firstClause.isEmpty() -> "Smart Note"
            firstClause.length <= 56 -> firstClause
            else -> firstClause.take(53).trimEnd() + "..."
        }

        val actionItems = mutableListOf<String>()
        val seenActions = LinkedHashSet<String>()
        for (clause in clauses) {
            val lower = clause.lowercase(Locale.ROOT)
            if (ACTION_MARKERS.any { lower.contains(it) }) {
                if (seenActions.add(lower)) {
                    actionItems.add(clause)
                    if (actionItems.size >= 6) break
                }
            }
        }

        val datesAndFigures = extractDatesAndFigures(trimmed)

        val scored = clauses.mapIndexed { idx, clause ->
            var score = 0
            if (clause.length in 25..220) score += 3 else if (clause.length >= 12) score += 1
            if (clause.any { it.isDigit() }) score += 2
            val lower = clause.lowercase(Locale.ROOT)
            if (ACTION_MARKERS.any { lower.contains(it) }) score += 1
            if (idx == 0) score += 1
            Triple(idx, clause, score)
        }

        val selectedIndices = scored
            .sortedWith(compareByDescending<Triple<Int, String, Int>> { it.third }.thenBy { it.first })
            .distinctBy { it.second.lowercase(Locale.ROOT) }
            .take(4)
            .map { it.first }
            .toSet()

        val keyPoints = clauses.filterIndexed { idx, _ -> idx in selectedIndices }
            .ifEmpty { clauses.take(1) }

        val markdown = buildString {
            appendLine("# $suggestedTitle")
            appendLine()
            appendLine("- Words: $wordCount • Est. Read: ~${estimatedReadSec}s")
            appendLine()
            appendLine("## 📌 Key Points")
            if (keyPoints.isEmpty()) {
                appendLine("- (None extracted)")
            } else {
                keyPoints.forEach { appendLine("- $it") }
            }
            appendLine()
            appendLine("## ✅ Action Items")
            if (actionItems.isEmpty()) {
                appendLine("- (No explicit action items detected)")
            } else {
                actionItems.forEach { appendLine("- [ ] $it") }
            }
            appendLine()
            appendLine("## 📅 Dates & Figures")
            if (datesAndFigures.isEmpty()) {
                appendLine("- (None detected)")
            } else {
                appendLine("- ${datesAndFigures.joinToString(" | ")}")
            }
            appendLine()
            appendLine("## 📝 Full Note")
            append(trimmed)
        }.trim()

        return StructuredSmartNote(
            suggestedTitle = suggestedTitle,
            keyPoints = keyPoints,
            actionItems = actionItems,
            datesAndFigures = datesAndFigures,
            wordCount = wordCount,
            estimatedReadSec = estimatedReadSec,
            formattedMarkdown = markdown
        )
    }

    private fun extractDatesAndFigures(text: String): List<String> {
        val found = LinkedHashSet<String>()
        ISO_SLASH_DATE_REGEX.findAll(text).forEach { found.add(it.value.trim()) }
        TIME_REGEX.findAll(text).forEach { found.add(it.value.trim()) }
        FIGURE_REGEX.findAll(text).forEach { found.add(it.value.trim()) }

        for (token in RELATIVE_DATE_TOKENS) {
            val escaped = Regex.escape(token)
            val pattern = if (token.first().code < 128) {
                Regex("(?i)\\b$escaped\\b")
            } else {
                Regex("(?<=^|[\\s\\p{P}])$escaped(?=$|[\\s\\p{P}])")
            }
            pattern.find(text)?.let { found.add(it.value.trim()) }
        }
        return found.toList()
    }

    fun sampleMeetingMemo(): String =
        "Q4 Launch & Architecture Sync.\n" +
            "يرجى مراجعة ميزانية البنية السحابية المحددة بمبلغ 12,500 جنيه وتقليص زمن الاستجابة بنسبة 25%.\n" +
            "Omar must send the final client proposal before Thursday 3:00 PM (2026-11-26).\n" +
            "لازم متابعة اختبار البطارية على الأجهزة الاقتصادية وتخصيص $450 للاختبارات الإضافية.\n" +
            "Team approved shipping PrivaGPT v2 on Monday."

    fun buildAiPolishPrompt(rawText: String): String =
        "Summarize and organize this meeting/lecture note cleanly into:\n" +
            "1) Executive Summary\n2) Key Decisions\n3) Action Items (with owners/deadlines)\n4) Key Dates & Numbers\n" +
            "Reply in the note's language(s) concisely:\n\n${rawText.trim()}"

    fun summarizeInstantExtractive(rawText: String, bulleted: Boolean = false, maxSentences: Int = 3): String {
        val clean = rawText.replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) return ""
        val sentences = CLAUSE_SPLIT_REGEX.split(rawText.trim())
            .map { it.replace(BULLET_PREFIX_REGEX, "").replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotEmpty() }
        if (sentences.size <= 1) {
            return if (bulleted) "• $clean" else clean
        }

        val freq = mutableMapOf<String, Int>()
        clean.lowercase(Locale.ROOT).split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 3 }
            .forEach { w -> freq[w] = (freq[w] ?: 0) + 1 }

        val ranked = sentences.mapIndexed { idx, s ->
            val tokens = s.lowercase(Locale.ROOT).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 3 }
            val tfScore = tokens.sumOf { freq[it] ?: 0 }
            val posBoost = if (idx == 0) 4 else 0
            val digitBoost = if (s.any { it.isDigit() }) 2 else 0
            Triple(idx, s, tfScore + posBoost + digitBoost)
        }
            .sortedByDescending { it.third }
            .take(maxSentences.coerceIn(1, 5))
            .sortedBy { it.first }
            .map { it.second }

        return if (bulleted) {
            ranked.joinToString("\n") { "• $it" }
        } else {
            ranked.joinToString(". ")
        }
    }

    fun buildDirectSummaryPrompt(rawText: String, bulleted: Boolean): String = if (bulleted) {
        "لخّص النص التالي في نقاط قصيرة واضحة ومباشرة (من 3 إلى 5 نقاط) بنفس لغة النص. " +
            "أرجع النقاط الملخصة فقط بدون مقدمات أو قوائم مهام فارغة:\n\n${rawText.trim()}"
    } else {
        "لخّص النص التالي مباشرة في فقرة موجزة وواضحة جداً بنفس لغة النص، مع إبراز المعنى الأساسي فقط. " +
            "أرجع التلخيص فقط بدون مقدمات أو عناوين أو علامات تنصيص:\n\n${rawText.trim()}"
    }

    fun buildParaphrasePrompt(rawText: String, style: ParaphraseStyle): String =
        "${style.instruction}\n\n${rawText.trim()}"
}

