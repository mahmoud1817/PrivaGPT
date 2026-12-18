package com.privagpt.mobile.features.taskplanner

import java.util.Locale

data class DelayedOpenRequest(val appName: String, val delayMs: Long) {
    companion object {
        private const val OPEN_VERB = "(?:open|launch|start|افتح|شغ[ّلل]+)"
        private const val DELAY_WORD = "(?:after|in|بعد)"
        private val open = Regex("""^(?:please\s+)?$OPEN_VERB\s+(.+?)\s+$DELAY_WORD\s+(.+?)\s*[.!؟]?$""", RegexOption.IGNORE_CASE)
        private val prefixOpen = Regex("""^$DELAY_WORD\s+(.+?)\s*(?:[,،]\s*|\s+)(?:please\s+)?$OPEN_VERB\s+(.+?)\s*[.!؟]?$""", RegexOption.IGNORE_CASE)
        private val startsOpen = Regex("""^\s*(?:please\s+)?$OPEN_VERB(?=\s)""", RegexOption.IGNORE_CASE)
        private val startsDelay = Regex("""^\s*$DELAY_WORD(?=\s)""", RegexOption.IGNORE_CASE)
        private val hasOpen = Regex("""(?:^|[\s،,])$OPEN_VERB(?=\s)""", RegexOption.IGNORE_CASE)
        private val appSafety = Regex("""[\p{L}\p{M}\p{N}][\p{L}\p{M}\p{N} ._+'-]{0,75}""")
        private val timed = Regex("""(?:\bafter\b|بعد|\bin\s+(?:\d|[٠-٩۰-۹]|an?\b|one\b|two\b|three\b|four\b|five\b|a few\b|couple\b|half\b))""", RegexOption.IGNORE_CASE)
        private val compound = Regex("""\b(?:and|then|send|message|schedule|ask)\b|(?:^|\s)و?(?:ابعت|أرسل|ارسل|ابعث|اسأل|وبعدين|ثم|رسالة)(?:\s|$)""", RegexOption.IGNORE_CASE)
        private val duration = Regex("""^([0-9]{1,6})\s+(s|sec(?:ond)?s?|m|min(?:ute)?s?|h|hr(?:s)?|hours?|ثاني(?:ة|ه|ات)|دقيق(?:ة|ه|ات)|دقائق|دقايق|ساع(?:ة|ه|ات))$""")
        private val implied = mapOf(
            "دقيقة" to "1 دقيقة", "دقيقتين" to "2 دقيقة",
            "ساعة" to "1 ساعة", "ساعتين" to "2 ساعة",
            "a minute" to "1 minute", "an hour" to "1 hour",
            "one minute" to "1 minute", "two minutes" to "2 minutes"
        )
        private val writtenNumbers = mapOf(
            "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5,
            "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10,
            "واحد" to 1, "واحدة" to 1, "اتنين" to 2, "اثنين" to 2,
            "ثلاث" to 3, "ثلاثة" to 3, "تلات" to 3, "تلاتة" to 3,
            "أربع" to 4, "اربع" to 4, "أربعة" to 4, "اربعة" to 4,
            "خمس" to 5, "خمسة" to 5, "ست" to 6, "ستة" to 6,
            "سبع" to 7, "سبعة" to 7, "ثمان" to 8, "ثمانية" to 8, "تمان" to 8,
            "تسع" to 9, "تسعة" to 9, "عشر" to 10, "عشرة" to 10
        )
        const val MAX_DELAY_MS = 7L * 24L * 60L * 60L * 1000L

        /** Prevent an unsupported timed open command from accidentally launching now. */
        fun looksLikeDelayedOpen(prompt: String): Boolean =
            (startsOpen.containsMatchIn(prompt) && timed.containsMatchIn(prompt)) ||
                (startsDelay.containsMatchIn(prompt) && hasOpen.containsMatchIn(prompt))

        fun parse(prompt: String): DelayedOpenRequest? {
            val normalized = prompt.trim().replace(Regex("""\s+"""), " ")
            val match = open.matchEntire(normalized)
            val prefix = if (match == null) prefixOpen.matchEntire(normalized) else null
            val appRaw = match?.groupValues?.get(1) ?: prefix?.groupValues?.get(2) ?: return null
            val delayRaw = match?.groupValues?.get(2) ?: prefix?.groupValues?.get(1) ?: return null
            val app = appRaw.replace(Regex("""^(?:the\s+)?(?:app|تطبيق)\s+|\s+app$""", RegexOption.IGNORE_CASE), "").trim()
            if (!appSafety.matches(app) || compound.containsMatchIn(app)) return null
            val rawAmount = delayRaw.lowercase(Locale.ROOT).map {
                if (it.code in 0x0660..0x0669) '0' + (it.code - 0x0660)
                else if (it.code in 0x06f0..0x06f9) '0' + (it.code - 0x06f0) else it
            }.joinToString("")
            val writtenFirst = writtenNumbers[rawAmount.substringBefore(' ')]
            val numericAmount = implied[rawAmount] ?: if (writtenFirst != null)
                "$writtenFirst ${rawAmount.substringAfter(' ', missingDelimiterValue = "")}" else rawAmount
            val amount = duration.matchEntire(numericAmount) ?: return null
            val unit = amount.groupValues[2]
            val multiplier = when {
                unit.startsWith('h') || unit.startsWith("ساع") -> 3_600_000L
                unit.startsWith('m') || unit.startsWith("دق") -> 60_000L
                else -> 1_000L
            }
            val delay = amount.groupValues[1].toLong() * multiplier
            return delay.takeIf { it in 1..MAX_DELAY_MS }?.let { DelayedOpenRequest(app, it) }
        }
    }
}
