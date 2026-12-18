package com.privagpt.mobile.features.voicememo

import androidx.annotation.Keep
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Keep
@Serializable
data class VoiceMemoEntry(
    val id: String,
    val title: String,
    val createdAtMs: Long,
    val durationSec: Int,
    val transcript: String,
    val summary: String,
    val wavFileName: String = "",
    val sourceFileName: String = "",
    val unrecognizedSegments: Int = 0
)

/**
 * Pure Kotlin lecture/voice-memo summary extractor, duration formatter, Markdown exporter, and JSON serializer.
 */
object VoiceMemoEngine {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val ACTION_HINTS = listOf(
        "لازم", "يجب", "مطلوب", "مهم", "موعد", "تسليم", "امتحان", "مشروع", "بكرة", "الاسبوع",
        "todo", "action", "must", "need to", "deadline", "submit", "exam", "meeting", "tomorrow"
    )

    fun formatDuration(seconds: Int): String {
        val safe = seconds.coerceAtLeast(0)
        val m = safe / 60
        val s = safe % 60
        return "%02d:%02d".format(m, s)
    }

    internal fun cleanSourceName(value: String?): String = value.orEmpty()
        .substringAfterLast('/').substringAfterLast('\\')
        .filterNot(Char::isISOControl).trim().take(120).ifBlank { "ملف صوتي" }

    internal fun importedTitle(draft: String, fileName: String): String = draft.trim().take(120).ifBlank {
        fileName.substringBeforeLast('.', fileName).trim().ifBlank { "مذكرة صوتية" }
    }

    fun extractSummaryOffline(transcript: String): String {
        val clean = transcript.trim()
        if (clean.isBlank()) return "• لا يوجد نص لتلخيصه."

        val sentences = clean
            .split(Regex("[.!?؟\\n]+"))
            .map { it.trim() }
            .filter { it.length >= 8 }

        val wordCount = clean.split(Regex("\\s+")).size
        // A large recording must not be summarized from its opening alone.
        val keyPoints = if (sentences.size <= 4 || clean.length <= 1800) sentences.take(4) else
            (0..3).map { sentences[it * (sentences.size - 1) / 3] }.distinct()
        val actionItems = sentences.filter { s ->
            val low = s.lowercase()
            ACTION_HINTS.any { hint -> low.contains(hint) }
        }.distinct().take(4)

        return buildString {
            appendLine("📌 ملخص سريع ($wordCount كلمة):")
            if (keyPoints.isEmpty()) {
                appendLine("• $clean")
            } else {
                keyPoints.forEach { appendLine("• $it") }
            }
            if (actionItems.isNotEmpty()) {
                appendLine()
                appendLine("✅ مهام ومواعيد مهمّة:")
                actionItems.forEach { appendLine("- $it") }
            }
        }.trim()
    }

    fun toMarkdown(entry: VoiceMemoEntry): String = buildString {
        appendLine("# ${entry.title}")
        appendLine("Duration: ${formatDuration(entry.durationSec)}")
        if (entry.sourceFileName.isNotBlank()) appendLine("Source: ${entry.sourceFileName}")
        if (entry.unrecognizedSegments > 0) appendLine("مقاطع لم تُفرَّغ بوضوح: ${entry.unrecognizedSegments}")
        appendLine()
        appendLine("## Summary")
        appendLine(entry.summary)
        appendLine()
        appendLine("## Full Transcript")
        appendLine(entry.transcript)
    }.trim()

    fun encodeList(items: List<VoiceMemoEntry>): String = json.encodeToString(items)

    fun decodeList(raw: String?): List<VoiceMemoEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<VoiceMemoEntry>>(raw) }.getOrDefault(emptyList())
    }
}
