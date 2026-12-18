package com.privagpt.mobile.features.studyhub

import androidx.annotation.Keep
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Keep
@Serializable
data class StudyFlashcard(
    val id: String,
    val front: String,
    val back: String,
    val mastery: Int = 0 // 0=New, 1=Learning, 2=Mastered
)

data class QuizQuestion(
    val prompt: String,
    val options: List<String>,
    val correctIndex: Int
)

/**
 * Pure Kotlin study flashcard & 4-choice MCQ generator working both offline from text/RAG notes
 * and on AI-generated `Q: / A:` or `|` outputs.
 */
object StudyFlashcardsEngine {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun generateCardsOffline(sourceText: String, maxCards: Int = 12): List<StudyFlashcard> {
        val clean = sourceText.replace("\r\n", "\n").replace("\r", "\n").trim()
        if (clean.isEmpty()) return emptyList()

        val statements = clean
            .split(Regex("[\\n.!؟]+"))
            .map { it.trim().trimStart('-', '*', '•').trim() }
            .filter { it.length >= 12 }
            .distinct()

        val cards = mutableListOf<StudyFlashcard>()
        statements.forEachIndexed { idx, line ->
            if (cards.size >= maxCards) return@forEachIndexed
            val colonIdx = line.indexOfFirst { it == ':' || it == '—' || it == '–' }
            if (colonIdx in 3..(line.length - 6)) {
                val term = line.substring(0, colonIdx).trim()
                val def = line.substring(colonIdx + 1).trim()
                cards += StudyFlashcard(
                    id = "card_${idx}_${term.hashCode()}",
                    front = "ما المقصود بـ: $term؟",
                    back = def
                )
            } else {
                val words = line.split(Regex("\\s+")).filter { it.length >= 4 }
                val keyword = words.maxByOrNull { it.length } ?: words.firstOrNull().orEmpty()
                val frontQuestion = if (keyword.length >= 5) {
                    "أكمل أو اشرح الفكرة التالية (${keyword.take(24)}):\n${line.replaceFirst(keyword, "______")}"
                } else {
                    "النقطة الدراسية رقم ${idx + 1}:"
                }
                cards += StudyFlashcard(
                    id = "card_${idx}_${line.hashCode()}",
                    front = frontQuestion,
                    back = line
                )
            }
        }
        return cards
    }

    fun parseAiCards(rawOutput: String): List<StudyFlashcard> {
        val out = mutableListOf<StudyFlashcard>()
        val lines = rawOutput.lines().map { it.trim() }.filter { it.isNotEmpty() }

        // Pattern 1: "Front | Back" per line
        lines.forEachIndexed { idx, line ->
            if (line.contains("|") && !line.startsWith("---")) {
                val parts = line.split("|", limit = 2).map { it.trim() }
                if (parts.size == 2 && parts[0].length >= 3 && parts[1].length >= 3) {
                    out += StudyFlashcard("ai_pipe_$idx", parts[0], parts[1])
                }
            }
        }
        if (out.isNotEmpty()) return out

        // Pattern 2: Q: ... followed by A: ...
        var currentQ: String? = null
        lines.forEachIndexed { idx, line ->
            when {
                line.startsWith("Q:", ignoreCase = true) || line.startsWith("س:") -> {
                    currentQ = line.substringAfter(':').trim()
                }
                (line.startsWith("A:", ignoreCase = true) || line.startsWith("ج:")) && currentQ != null -> {
                    val q = currentQ.orEmpty()
                    out += StudyFlashcard("ai_qa_$idx", q, line.substringAfter(':').trim())
                    currentQ = null
                }
            }
        }
        return out
    }

    fun generateQuizOffline(cards: List<StudyFlashcard>): List<QuizQuestion> {
        if (cards.isEmpty()) return emptyList()
        val distinctBacks = cards.map { it.back }.distinct()
        return cards.mapIndexed { idx, card ->
            val distractors = distinctBacks.filter { it != card.back }.take(3).toMutableList()
            val fillers = listOf("مفهوم غير مذكور في النص", "لا ينطبق على هذه القاعدة", "بيانات إضافية غير مرتبطة")
            for (f in fillers) {
                if (distractors.size >= 3) break
                if (f != card.back) distractors += f
            }
            val correctSlot = idx % (distractors.size + 1)
            val options = distractors.toMutableList()
            options.add(correctSlot, card.back)
            QuizQuestion(
                prompt = card.front,
                options = options,
                correctIndex = correctSlot
            )
        }
    }

    fun encodeDeck(cards: List<StudyFlashcard>): String = json.encodeToString(cards)

    fun decodeDeck(raw: String?): List<StudyFlashcard> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<StudyFlashcard>>(raw) }.getOrDefault(emptyList())
    }
}
