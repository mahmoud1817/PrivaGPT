package com.privagpt.mobile.ai.speech

import java.util.Locale

/**
 * Cleans raw whisper.cpp / cloud STT output: strips timestamps, bracketed tags such as
 * [BLANK_AUDIO] / (music), and drops the classic whisper hallucinations on silence.
 */
object TranscriptCleaner {
    private val TIMESTAMP = Regex(
        """\[\s*\d{1,2}:\d{2}(?::\d{2})?(?:[.,]\d+)?\s*-->\s*\d{1,2}:\d{2}(?::\d{2})?(?:[.,]\d+)?\s*]"""
    )
    private val SQUARE_TAG = Regex("""\[[^\]]{0,40}]""")
    private val SOUND_TAG = Regex(
        """[(*](?:music|applause|laughter|laughs|silence|noise|inaudible|موسيقى|تصفيق)[^)*]{0,20}[)*]""",
        RegexOption.IGNORE_CASE
    )
    private val WHITESPACE = Regex("\\s+")
    private val HALLUCINATIONS = setOf(
        "thank you.", "thank you", "thanks for watching!", "thanks for watching.", "thank you for watching.",
        "you", ".", "...", "subtitles by the amara.org community", "شكرا", "شكراً", "شكرا لكم", "شكراً لكم"
    )

    fun clean(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var text = TIMESTAMP.replace(raw, " ")
        text = SQUARE_TAG.replace(text, " ")
        text = SOUND_TAG.replace(text, " ")
        text = WHITESPACE.replace(text, " ").trim()
        if (text.lowercase(Locale.ROOT) in HALLUCINATIONS) return ""
        return text
    }
}
