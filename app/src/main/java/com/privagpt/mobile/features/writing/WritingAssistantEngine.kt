package com.privagpt.mobile.features.writing

import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.features.chat.ChatErrorFormatter
import java.util.Locale

enum class InstantWritingTool(val label: String) {
    CLEAN_SPACES("⚡ Clean Spaces"),
    BULLET_LIST("⚡ Bullet List"),
    EXTRACT_CONTACTS("⚡ Extract Links/Phones"),
    WORD_STATS("⚡ Stats")
}

/**
 * Pure Kotlin instant (<2ms) offline writing helper + unified AI error formatter
 * for [ProcessTextActivity].
 */
object WritingAssistantEngine {

    private val URL_REGEX = Regex("""https?://[^\s<>"')]+""", RegexOption.IGNORE_CASE)
    private val EMAIL_REGEX = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val PHONE_REGEX = Regex("""(?:\+?\d[\d\s\-()]{7,16}\d)""")

    fun applyInstantTool(tool: InstantWritingTool, rawInput: String): String {
        val text = rawInput.replace("\r\n", "\n").replace("\r", "\n").trim()
        if (text.isEmpty()) return ""

        return when (tool) {
            InstantWritingTool.CLEAN_SPACES -> cleanSpaces(text)
            InstantWritingTool.BULLET_LIST -> toBulletList(text)
            InstantWritingTool.EXTRACT_CONTACTS -> extractContacts(text)
            InstantWritingTool.WORD_STATS -> computeStats(text)
        }
    }

    private fun cleanSpaces(text: String): String {
        return text
            .lines()
            .map { line ->
                line
                    .replace(Regex("[ \\t]+"), " ")
                    .replace(Regex(" +([,.!?:;،؛؟])"), "$1")
                    .trim()
            }
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    private fun toBulletList(text: String): String {
        val lineParts = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val items = if (lineParts.size > 1) {
            lineParts
        } else {
            val sentences = text.split(Regex("(?<=[.!?؟])\\s+|\\s*[،؛]\\s*"))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (sentences.size > 1) sentences else listOf(text)
        }
        return items.joinToString("\n") { item ->
            val stripped = item.replaceFirst(Regex("^[•\\-*\\d+.)]+\\s*"), "").trim()
            "• $stripped"
        }
    }

    private fun extractContacts(text: String): String {
        val urls = URL_REGEX.findAll(text).map { it.value }.distinct().toList()
        val emails = EMAIL_REGEX.findAll(text).map { it.value }.distinct().toList()
        val phones = PHONE_REGEX.findAll(text)
            .map { it.value.trim() }
            .filter { candidate -> candidate.count { it.isDigit() } in 8..15 }
            .distinct()
            .toList()

        if (urls.isEmpty() && emails.isEmpty() && phones.isEmpty()) {
            return "لا توجد روابط أو أرقام هواتف أو عناوين بريد إلكتروني في النص."
        }
        return buildString {
            if (urls.isNotEmpty()) appendLine("Links: ${urls.joinToString()}")
            if (emails.isNotEmpty()) appendLine("Emails: ${emails.joinToString()}")
            if (phones.isNotEmpty()) appendLine("Phones: ${phones.joinToString()}")
        }.trim()
    }

    private fun computeStats(text: String): String {
        val chars = text.length
        val charsNoSpaces = text.count { !it.isWhitespace() }
        val words = text.split(Regex("\\s+")).count { it.isNotEmpty() }
        val lines = text.lines().size
        val readSec = ((words / 200.0) * 60.0).toInt().coerceAtLeast(1)
        return String.format(
            Locale.US,
            "Words: %d | Characters: %d (%d no spaces) | Lines: %d | ~%ds read\nعدد الكلمات: %d • الأحرف: %d",
            words, chars, charsNoSpaces, lines, readSec, words, chars
        )
    }

    fun formatAiError(
        rawError: String,
        mode: PreferredAiMode,
        baseUrl: String,
        model: String
    ): String = ChatErrorFormatter.formatProviderError(rawError, mode, baseUrl, model)
}
