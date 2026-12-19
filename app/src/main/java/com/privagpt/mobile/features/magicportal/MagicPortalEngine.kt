package com.privagpt.mobile.features.magicportal

import java.net.URLEncoder
import java.util.Locale

enum class MagicActionKind {
    WHATSAPP_DIRECT,
    DIAL_PHONE,
    SEND_EMAIL,
    OPEN_URL,
    OPEN_MAPS,
    WEB_SEARCH,
    SAVE_TO_FILES,
    OPEN_ENCRYPTED_VAULT,
    AI_WRITING,
    SMART_NOTES
}

data class MagicAction(
    val kind: MagicActionKind,
    val title: String,
    val subtitle: String,
    val payload: String
)

data class MagicPortalResult(
    val isSensitive: Boolean,
    val summaryBadge: String,
    val actions: List<MagicAction>
)

/**
 * Pure Kotlin Smart Portal entity router:
 * Offline detection of WhatsApp/Phone numbers, URLs, Emails, Addresses/Coordinates,
 * sensitive secret guards (OTP/API Keys/Cards), and workspace/AI routing.
 */
object MagicPortalEngine {

    private val API_TOKEN_REGEX = Regex(
        """\b(sk-[A-Za-z0-9_-]{16,}|AIza[0-9A-Za-z_-]{20,}|ghp_[A-Za-z0-9]{20,}|Bearer\s+[A-Za-z0-9._-]{16,})\b"""
    )
    private val CARD_NUMBER_REGEX = Regex("""\b(?:\d[ -]*?){13,19}\b""")
    private val OTP_CONTEXT_REGEX = Regex(
        """(?i)(?:^|[\s\p{P}])(otp|code|verification|pin|passcode|رمز|تحقق|تأكيد)(?=$|[\s\p{P}])[^\d\n]{0,20}(\d{4,8})\b"""
    )

    private val URL_REGEX = Regex("""https?://[^\s<>"]+""")
    private val EMAIL_REGEX = Regex("""[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val PHONE_REGEX = Regex("""(?<!\d)(?:\+?\d[\d\s\-()]{7,16}\d)(?!\d)""")
    private val ISO_DATE_LIKE_REGEX = Regex("""^\d{4}[-/]\d{1,2}[-/]\d{1,2}$""")
    private val GEO_COORDS_REGEX = Regex("""-?\d{1,2}\.\d{3,},\s*-?\d{1,3}\.\d{3,}""")

    private val ADDRESS_CUES = listOf(
        "street", "st.", "road", "rd.", "avenue", "building", "square", "airport",
        "mall", "hospital", "university", "cairo", "giza", "alexandria", "riyadh", "dubai",
        "شارع", "ميدان", "طريق", "عمارة", "برج", "مول", "مستشفى", "جامعة",
        "القاهرة", "الجيزة", "الإسكندرية", "الاسكندرية", "مدينة نصر", "التجمع", "المعادي", "الزمالك", "الرياض", "دبي"
    )

    fun normalizeWhatsAppDigits(rawPhone: String, defaultCountryCode: String = "20"): String {
        val trimmed = rawPhone.trim()
        val digits = trimmed.filter { it.isDigit() }
        if (digits.isEmpty()) return ""
        if (digits.startsWith("00") && digits.length > 6) {
            return digits.drop(2)
        }
        if (trimmed.startsWith("+")) {
            return digits
        }
        if (digits.length == 11 && digits.startsWith("01") && digits[2] in charArrayOf('0', '1', '2', '5')) {
            return defaultCountryCode + digits.drop(1)
        }
        return digits
    }

    fun analyze(rawText: String, isClipboardFlaggedSensitive: Boolean = false): MagicPortalResult {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) {
            return MagicPortalResult(
                isSensitive = isClipboardFlaggedSensitive,
                summaryBadge = if (isClipboardFlaggedSensitive) {
                    "🔒 Sensitive Content Protected"
                } else {
                    "Paste or capture text to detect smart actions"
                },
                actions = emptyList()
            )
        }

        val containsSecret = isClipboardFlaggedSensitive ||
            API_TOKEN_REGEX.containsMatchIn(trimmed) ||
            CARD_NUMBER_REGEX.containsMatchIn(trimmed) ||
            OTP_CONTEXT_REGEX.containsMatchIn(trimmed)

        if (containsSecret) {
            return MagicPortalResult(
                isSensitive = true,
                summaryBadge = "🔒 Sensitive Content Protected",
                actions = listOf(
                    MagicAction(
                        kind = MagicActionKind.OPEN_ENCRYPTED_VAULT,
                        title = "Open Encrypted Hardware Vault (AES-256)",
                        subtitle = "Secrets are never indexed in plaintext — external & cloud actions disabled",
                        payload = trimmed
                    )
                )
            )
        }

        val actions = mutableListOf<MagicAction>()
        var detectedEntityCount = 0

        // 1. Phone / WhatsApp
        val seenPhones = LinkedHashSet<String>()
        PHONE_REGEX.findAll(trimmed).forEach { match ->
            val raw = match.value.trim()
            if (ISO_DATE_LIKE_REGEX.matches(raw)) return@forEach
            val digits = raw.filter { it.isDigit() }
            if (digits.length !in 8..15) return@forEach
            if (!raw.startsWith("+") && digits.length < 10) return@forEach
            val waDigits = normalizeWhatsAppDigits(raw)
            if (waDigits.length < 10 || !seenPhones.add(waDigits)) return@forEach

            detectedEntityCount++
            val dialPayload = if (raw.startsWith("+")) "+$digits" else digits
            actions.add(
                MagicAction(
                    kind = MagicActionKind.WHATSAPP_DIRECT,
                    title = "WhatsApp Chat (+$waDigits)",
                    subtitle = "Message directly without saving contact",
                    payload = "https://wa.me/$waDigits"
                )
            )
            actions.add(
                MagicAction(
                    kind = MagicActionKind.DIAL_PHONE,
                    title = "Dial $raw",
                    subtitle = "Open phone dialer",
                    payload = "tel:$dialPayload"
                )
            )
        }

        // 2. URLs
        val urls = URL_REGEX.findAll(trimmed)
            .map { it.value.trimEnd('.', ',', ';', ')', '!', '؟') }
            .distinct()
            .take(3)
            .toList()
        urls.forEach { url ->
            detectedEntityCount++
            actions.add(
                MagicAction(
                    kind = MagicActionKind.OPEN_URL,
                    title = "Open Link",
                    subtitle = url,
                    payload = url
                )
            )
        }

        // 3. Emails
        EMAIL_REGEX.findAll(trimmed)
            .map { it.value }
            .distinct()
            .take(2)
            .forEach { email ->
                detectedEntityCount++
                actions.add(
                    MagicAction(
                        kind = MagicActionKind.SEND_EMAIL,
                        title = "Email $email",
                        subtitle = "Compose message",
                        payload = "mailto:$email"
                    )
                )
            }

        // 4. Coordinates or Street Addresses -> Maps
        val coordMatch = GEO_COORDS_REGEX.find(trimmed)?.value
        val lower = trimmed.lowercase(Locale.ROOT)
        val hasAddressCue = coordMatch != null || ADDRESS_CUES.any { cue ->
            if (cue.first().code < 128) {
                Regex("(?i)(?:^|\\b)${Regex.escape(cue)}(?:\\b|$)").containsMatchIn(lower)
            } else {
                trimmed.contains(cue)
            }
        }
        if (hasAddressCue) {
            detectedEntityCount++
            val mapQuery = coordMatch ?: trimmed.lineSequence()
                .firstOrNull { line ->
                    val l = line.lowercase(Locale.ROOT)
                    ADDRESS_CUES.any { l.contains(it) }
                }?.trim() ?: trimmed.take(120)
            val encodedMap = urlEncode(mapQuery)
            actions.add(
                MagicAction(
                    kind = MagicActionKind.OPEN_MAPS,
                    title = "Open in Maps",
                    subtitle = mapQuery.take(72),
                    payload = "geo:0,0?q=$encodedMap"
                )
            )
        }

        // 5. Workspace & AI Actions
        actions.add(
            MagicAction(
                kind = MagicActionKind.SAVE_TO_FILES,
                title = "Save Clip to ملفاتي",
                subtitle = "Index for offline search & Q&A",
                payload = trimmed
            )
        )
        actions.add(
            MagicAction(
                kind = MagicActionKind.AI_WRITING,
                title = "AI Writing Sheet",
                subtitle = "Polish tone, translate, format bullets, or reply",
                payload = trimmed
            )
        )
        if (trimmed.length >= 80) {
            actions.add(
                MagicAction(
                    kind = MagicActionKind.SMART_NOTES,
                    title = "Organize in AI Smart Notes",
                    subtitle = "Extract action items, dates & summary",
                    payload = trimmed
                )
            )
        } else if (trimmed.length in 2..100 && urls.isEmpty()) {
            val encodedSearch = urlEncode(trimmed)
            actions.add(
                MagicAction(
                    kind = MagicActionKind.WEB_SEARCH,
                    title = "Web Search",
                    subtitle = trimmed.take(56),
                    payload = "https://www.google.com/search?q=$encodedSearch"
                )
            )
        }

        val summaryBadge = if (detectedEntityCount > 0) {
            "⚡ $detectedEntityCount Smart Entities Detected"
        } else {
            "⚡ Instant Actions Ready"
        }
        return MagicPortalResult(
            isSensitive = false,
            summaryBadge = summaryBadge,
            actions = actions
        )
    }

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}

