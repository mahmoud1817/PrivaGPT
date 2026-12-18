package com.privagpt.mobile.features.clipsanitizer

data class SanitizationResult(
    val cleanedText: String,
    val strippedTrackingParams: Int,
    val redactedPiiCount: Int
)

/**
 * Pure Kotlin URL tracker remover (utm/fbclid/gclid/si) and offline PII / Secret redactor.
 */
object ClipboardSanitizerEngine {

    private val TRACKING_PARAM_PREFIXES = listOf("utm_", "hsa_", "mtm_", "pk_")
    private val TRACKING_PARAMS = setOf(
        "fbclid", "gclid", "dclid", "msclkid", "mc_cid", "mc_eid",
        "igshid", "igsh", "si", "spm", "yclid", "_hsenc", "_hsmi",
        "ref_src", "ref_url", "feature", "mibextid"
    )

    private val URL_REGEX = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val EMAIL_REGEX = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val KEY_REGEX = Regex("""\b(?:sk-[A-Za-z0-9_-]{12,}|AIza[A-Za-z0-9_-]{18,}|gsk_[A-Za-z0-9_-]{12,}|ghp_[A-Za-z0-9]{20,})\b""")
    private val CARD_REGEX = Regex("""\b(?:\d[ -]*?){13,19}\b""")
    private val PHONE_REGEX = Regex("""(?<!\w)(?:\+?\d{1,3}[\s.-]?)?\(?\d{3,4}\)?[\s.-]?\d{3,4}[\s.-]?\d{3,5}(?!\w)""")
    private val IPV4_REGEX = Regex("""\b\d{1,3}(?:\.\d{1,3}){3}\b""")

    fun stripTrackingParamsFromUrl(url: String): Pair<String, Int> {
        val qIdx = url.indexOf('?')
        if (qIdx < 0) return url to 0

        val fragIdx = url.indexOf('#', startIndex = qIdx)
        val base = url.substring(0, qIdx)
        val query = if (fragIdx >= 0) url.substring(qIdx + 1, fragIdx) else url.substring(qIdx + 1)
        val fragment = if (fragIdx >= 0) url.substring(fragIdx) else ""

        var removed = 0
        val kept = query.split('&').filter { it.isNotEmpty() }.filter { param ->
            val name = param.substringBefore('=').lowercase()
            val isTracker = name in TRACKING_PARAMS || TRACKING_PARAM_PREFIXES.any { name.startsWith(it) }
            if (isTracker) removed++
            !isTracker
        }

        val rebuilt = buildString {
            append(base)
            if (kept.isNotEmpty()) {
                append('?')
                append(kept.joinToString("&"))
            }
            append(fragment)
        }
        return rebuilt to removed
    }

    fun sanitize(
        rawText: String,
        stripTrackers: Boolean = true,
        redactPiiAndSecrets: Boolean = true
    ): SanitizationResult {
        var text = rawText
        var trackerCount = 0
        var piiCount = 0

        if (stripTrackers) {
            text = URL_REGEX.replace(text) { m ->
                val (cleanUrl, removed) = stripTrackingParamsFromUrl(m.value)
                trackerCount += removed
                cleanUrl
            }
        }

        if (redactPiiAndSecrets) {
            text = KEY_REGEX.replace(text) { piiCount++; "[REDACTED_KEY]" }
            text = EMAIL_REGEX.replace(text) { piiCount++; "[REDACTED_EMAIL]" }
            text = CARD_REGEX.replace(text) { m ->
                val digits = m.value.filter { it.isDigit() }
                if (digits.length in 13..19 && luhnValid(digits)) {
                    piiCount++
                    "[REDACTED_CARD]"
                } else {
                    m.value
                }
            }
            text = IPV4_REGEX.replace(text) { piiCount++; "[REDACTED_IP]" }
            text = PHONE_REGEX.replace(text) { m ->
                val digits = m.value.count { it.isDigit() }
                if (digits >= 8) {
                    piiCount++
                    "[REDACTED_PHONE]"
                } else {
                    m.value
                }
            }
        }

        return SanitizationResult(text, trackerCount, piiCount)
    }

    private fun luhnValid(digits: String): Boolean {
        var sum = 0
        var dbl = false
        for (i in digits.length - 1 downTo 0) {
            var d = digits[i] - '0'
            if (dbl) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
            dbl = !dbl
        }
        return sum % 10 == 0
    }
}
