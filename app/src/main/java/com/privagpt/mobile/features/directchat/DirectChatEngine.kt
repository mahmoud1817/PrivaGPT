package com.privagpt.mobile.features.directchat

import androidx.annotation.Keep
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.URLEncoder
import java.util.Locale

@Keep
@Serializable
data class DirectChatRecent(
    val normalizedDigits: String,
    val label: String,
    val lastUsedMs: Long
)

@Keep
@Serializable
data class ParsedWhatsAppCommand(
    val recipientQuery: String,
    val messageBody: String,
    val delayMinutes: Int? = null
)

@Keep
@Serializable
data class ScheduledWhatsAppMessage(
    val id: String,
    val recipientName: String,
    val normalizedDigits: String,
    val message: String,
    val triggerAtEpochMs: Long,
    val autoSend: Boolean = true,
    val status: String = "PENDING",
    val repeatDaily: Boolean = false
)

/**
 * Pure Kotlin international phone normalizer, natural Arabic/English WhatsApp command parser,
 * fuzzy Arabic contact matcher, and WhatsApp schedule JSON codec.
 */
object DirectChatEngine {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val POLITE_PREFIX_REGEX = Regex(
        """^(?:ممكن|لو\s+سمحت|لو\s+تكرمت|من\s+فضلك|يا\s*ريت|ياريت|عايز|عاوز|ابغي|أبغى|ابي|محتاج|please|can\s+you|could\s+you|hey|hi)\s*[,،:]?\s*""",
        RegexOption.IGNORE_CASE
    )
    private val DELAY_CLAUSE_AR_REGEX = Regex(
        """\s*(?:بعد|كمان|في\s+خلال|خلال)\s+(?:(\d+|واحد[ةه]?|اتنين|اثنين|تلات[ةه]?|ثلاث[ةه]?|أربع[ةه]?|اربع[ةه]?|خمس[ةه]?|ست[ةه]?|سبع[ةه]?|تمان[يةه]?|ثمان[يةه]?|تسع[ةه]?|عشر[ةه]?)\s+)?(دقيقتين|دقيقتان|دقائق|دقايق|دقيق[ةه](?:\s+واحد[ةه])?|د|ساعتين|ساعتان|ساعات|ساع[ةه](?:\s+واحد[ةه])?|ربع\s+ساع[ةه]|نص\s+ساع[ةه]|نصف\s+ساع[ةه])(?=\s|$|[،,.!?؟])"""
    )
    private val DELAY_CLAUSE_EN_REGEX = Regex(
        """\s*\b(?:after|in)\s+(?:(\d+|an?|one|two|three|four|five|six|seven|eight|nine|ten|half(?:\s+an?)?)\s+)?(minutes?|mins?|hours?|hrs?)(?=\s|$|[,.!?])""",
        RegexOption.IGNORE_CASE
    )
    private val WRITTEN_DELAY_NUMBERS = mapOf(
        "واحد" to 1, "واحدة" to 1, "واحده" to 1,
        "اتنين" to 2, "اثنين" to 2,
        "تلات" to 3, "تلاتة" to 3, "تلاته" to 3, "ثلاث" to 3, "ثلاثة" to 3, "ثلاثه" to 3,
        "اربع" to 4, "اربعة" to 4, "اربعه" to 4, "أربع" to 4, "أربعة" to 4, "أربعه" to 4,
        "خمس" to 5, "خمسة" to 5, "خمسه" to 5,
        "ست" to 6, "ستة" to 6, "سته" to 6,
        "سبع" to 7, "سبعة" to 7, "سبعه" to 7,
        "تمان" to 8, "تمانية" to 8, "ثمان" to 8, "ثمانية" to 8,
        "تسع" to 9, "تسعة" to 9, "تسعه" to 9,
        "عشر" to 10, "عشرة" to 10, "عشره" to 10,
        "a" to 1, "an" to 1, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5,
        "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10
    )
    private val WA_EN_CMD_REGEX = Regex(
        """^(?:open\s+whatsapp\s+(?:and\s+)?send\s+(?:a\s+)?message\s+to|send\s+(?:a\s+)?whatsapp\s+(?:message\s+)?to|whatsapp\s+to|message\s+to)\s+(.+?)(?:\s*:\s*|\s+(?:saying|with\s+text|message|tell(?:\s+him|\s+her|\s+them)?)\s+)(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val WA_AR_CMD_REGEX = Regex(
        """^(?:افتح\s+(?:ال)?واتس(?:\s*اب)?\s*(?:و)?\s*)?(?:ابعت|ابعتلي|تبعت|تبعتلي|نبعت|ارسل|أرسل|ترسل|ترسلي|نرسل|بعت|راسل|كلم|تكلم)\s+(?:رسالة\s+|رساله\s+)?(?:(?:على|في|عبر)\s+(?:ال)?واتس(?:\s*اب)?\s+)?(?:لـ?\s*|الى\s+|إلى\s+|على\s+)?([^:،\n]+?)\s*(?::|،|\s+(?:و?\s*(?:تقوله|تقولها|تقولهم|اقوله|قوله|قولها|قولهم|انه|إنه|اني|إني|ان|أن|نصها|فيها|مضمونها|محتواها))\s+)\s*(.+)$"""
    )
    private val WA_AR_SIMPLE_SPACE_REGEX = Regex(
        """^(?:ابعت|ابعتلي|تبعت|تبعتلي|نبعت|ارسل|أرسل|ترسل|ترسلي|نرسل|بعت|راسل)\s+(?:رسالة\s+|رساله\s+)?(?:لـ?\s*|الى\s+|إلى\s+)(\S+)\s+(?:(?:على|في|عبر)\s+(?:ال)?واتس(?:\s*اب)?\s+)?(.+)$"""
    )
    private val TARGET_WA_NOISE_REGEX = Regex("""\s*(?:على|في|عبر)\s+(?:ال)?واتس(?:\s*اب|اب)?\s*""")
    private val ARABIC_DIACRITICS_REGEX = Regex("""[\u064B-\u065F\u0670\u0640]""")
    private val NON_ALNUM_REGEX = Regex("""[^\p{L}\p{N}\s]+""")

    val COUNTRY_CODES = listOf(
        "20" to "+20 مصر (EG)",
        "966" to "+966 السعودية (SA)",
        "971" to "+971 الإمارات (AE)",
        "965" to "+965 الكويت (KW)",
        "974" to "+974 قطر (QA)",
        "962" to "+962 الأردن (JO)",
        "1" to "+1 US/CA"
    )

    private fun toAsciiDigits(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (c in raw) {
            when (c) {
                in '٠'..'٩' -> sb.append(('0'.code + (c.code - '٠'.code)).toChar())
                in '۰'..'۹' -> sb.append(('0'.code + (c.code - '۰'.code)).toChar())
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    fun normalizePhone(rawInput: String, defaultCountryDial: String = "20"): String {
        val ascii = toAsciiDigits(rawInput).trim()
        val hasPlus = ascii.startsWith("+")
        var digits = ascii.filter { it.isDigit() }
        if (digits.isEmpty()) return ""
        val dial = defaultCountryDial.filter { it.isDigit() }.ifBlank { "20" }

        if (hasPlus) return digits
        if (digits.startsWith("00") && digits.length > 4) {
            return digits.substring(2)
        }
        if (digits.startsWith("0") && !digits.startsWith(dial)) {
            return dial + digits.trimStart('0')
        }
        if (!digits.startsWith(dial) && digits.length <= 10) {
            digits = dial + digits
        }
        return digits
    }

    /**
     * Extracts an optional delay clause in Arabic ("بعد 5 دقائق", "كمان دقيقة", "خلال دقيقتين",
     * "بعد نص ساعة") or English ("in 1 minute", "after 2 minutes") and returns (delayMinutes, remainingText).
     */
    fun extractDelayMinutes(rawText: String): Pair<Int?, String> {
        var working = toAsciiDigits(rawText).trim().replace(Regex("\\s+"), " ")
        if (working.isEmpty()) return null to ""

        DELAY_CLAUSE_AR_REGEX.find(working)?.let { m ->
            val rawNum = m.groupValues[1].trim()
            val num = rawNum.toIntOrNull() ?: WRITTEN_DELAY_NUMBERS[rawNum]
            val unit = m.groupValues[2].trim()
            val delayMin = when {
                unit.contains("ربع") -> 15
                unit.contains("نص") -> 30
                unit.startsWith("ساعتين") || unit.startsWith("ساعتان") -> 120
                unit.startsWith("دقيقتين") || unit.startsWith("دقيقتان") -> 2
                unit.startsWith("ساع") -> (num ?: 1) * 60
                else -> num ?: 1
            }.coerceIn(1, 24 * 60)
            working = DELAY_CLAUSE_AR_REGEX.replaceFirst(working, " ").replace(Regex("\\s+"), " ").trim()
            return delayMin to working
        }

        DELAY_CLAUSE_EN_REGEX.find(working)?.let { m ->
            val rawNum = m.groupValues[1].trim().lowercase(Locale.ROOT)
            val unit = m.groupValues[2].trim().lowercase(Locale.ROOT)
            val delayMin = when {
                rawNum.startsWith("half") -> 30
                unit.startsWith("h") -> ((rawNum.toIntOrNull() ?: WRITTEN_DELAY_NUMBERS[rawNum] ?: 1) * 60)
                else -> (rawNum.toIntOrNull() ?: WRITTEN_DELAY_NUMBERS[rawNum] ?: 1)
            }.coerceIn(1, 24 * 60)
            working = DELAY_CLAUSE_EN_REGEX.replaceFirst(working, " ").replace(Regex("\\s+"), " ").trim()
            return delayMin to working
        }

        return null to working
    }

    fun parseNaturalCommand(rawText: String): ParsedWhatsAppCommand? {
        var working = toAsciiDigits(rawText).trim().replace(Regex("\\s+"), " ")
        if (working.isEmpty()) return null

        repeat(3) {
            val prev = working
            working = POLITE_PREFIX_REGEX.replaceFirst(working, "").trim()
            if (working == prev) return@repeat
        }

        val (delayMin, withoutDelay) = extractDelayMinutes(working)
        working = withoutDelay

        WA_EN_CMD_REGEX.find(working)?.let { m ->
            val target = m.groupValues[1].trim()
            val body = m.groupValues[2].trim().trim('"', '\'')
            if (target.isNotEmpty() && body.isNotEmpty()) {
                return ParsedWhatsAppCommand(target, body, delayMin)
            }
        }

        WA_AR_CMD_REGEX.find(working)?.let { m ->
            val rawTarget = TARGET_WA_NOISE_REGEX.replace(m.groupValues[1], " ").trim()
            val body = m.groupValues[2].trim().trim('"', '\'')
            if (rawTarget.isNotEmpty() && body.isNotEmpty()) {
                return ParsedWhatsAppCommand(rawTarget, body, delayMin)
            }
        }

        WA_AR_SIMPLE_SPACE_REGEX.find(working)?.let { m ->
            val rawTarget = TARGET_WA_NOISE_REGEX.replace(m.groupValues[1], " ").trim()
            val body = m.groupValues[2].trim().trim('"', '\'')
            if (rawTarget.isNotEmpty() && body.isNotEmpty()) {
                return ParsedWhatsAppCommand(rawTarget, body, delayMin)
            }
        }

        return null
    }

    fun normalizeArabicName(name: String): String {
        val noTashkeel = ARABIC_DIACRITICS_REGEX.replace(name, "")
        val unified = buildString(noTashkeel.length) {
            for (ch in noTashkeel) {
                append(
                    when (ch) {
                        'أ', 'إ', 'آ' -> 'ا'
                        'ة' -> 'ه'
                        'ى' -> 'ي'
                        else -> ch
                    }
                )
            }
        }
        return NON_ALNUM_REGEX.replace(unified, " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .lowercase(Locale.ROOT)
    }

    fun scoreContactMatch(query: String, candidateName: String): Int {
        val q = normalizeArabicName(query)
        val c = normalizeArabicName(candidateName)
        if (q.isEmpty() || c.isEmpty()) return 0
        if (q == c) return 100
        if (c.startsWith(q)) return 88
        val qTokens = q.split(' ').filter { it.length >= 2 }
        val cTokens = c.split(' ').filter { it.isNotEmpty() }
        if (qTokens.isNotEmpty() && qTokens.all { qt -> cTokens.any { ct -> ct.contains(qt) } }) {
            return 78
        }
        if (c.contains(q)) return 64
        if (qTokens.size == 1 && cTokens.any { it.startsWith(qTokens.first()) }) return 52
        return 0
    }

    fun buildWhatsAppUrl(normalizedDigits: String, message: String = ""): String {
        val cleanMsg = message.trim()
        val base = "https://wa.me/$normalizedDigits"
        if (cleanMsg.isEmpty()) return base
        val encoded = URLEncoder.encode(cleanMsg, "UTF-8").replace("+", "%20")
        return "$base?text=$encoded"
    }

    fun buildTelegramPhoneUrl(normalizedDigits: String): String =
        "https://t.me/+$normalizedDigits"

    fun buildTelegramUsernameUrl(username: String): String =
        "https://t.me/${username.trim().removePrefix("@")}"

    fun buildSmsUri(normalizedDigits: String): String =
        "smsto:+$normalizedDigits"

    fun addRecent(list: List<DirectChatRecent>, digits: String, label: String, nowMs: Long): List<DirectChatRecent> {
        if (digits.isBlank()) return list
        val entry = DirectChatRecent(digits, label.ifBlank { "+$digits" }, nowMs)
        return (listOf(entry) + list.filterNot { it.normalizedDigits == digits }).take(20)
    }

    fun encodeRecent(list: List<DirectChatRecent>): String = json.encodeToString(list)

    fun decodeRecent(raw: String?): List<DirectChatRecent> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<DirectChatRecent>>(raw) }.getOrDefault(emptyList())
    }

    fun encodeScheduled(list: List<ScheduledWhatsAppMessage>): String = json.encodeToString(list)

    fun decodeScheduled(raw: String?): List<ScheduledWhatsAppMessage> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<ScheduledWhatsAppMessage>>(raw) }.getOrDefault(emptyList())
    }

    fun upsertScheduled(list: List<ScheduledWhatsAppMessage>, item: ScheduledWhatsAppMessage): List<ScheduledWhatsAppMessage> =
        (listOf(item) + list.filterNot { it.id == item.id }).sortedBy { it.triggerAtEpochMs }

    fun updateScheduleStatus(list: List<ScheduledWhatsAppMessage>, id: String, status: String): List<ScheduledWhatsAppMessage> =
        list.map { if (it.id == id) it.copy(status = status) else it }

    fun removeScheduled(list: List<ScheduledWhatsAppMessage>, id: String): List<ScheduledWhatsAppMessage> =
        list.filterNot { it.id == id }
}
