package com.privagpt.mobile.core.perception

import android.content.ClipData
import android.content.ClipDescription
import android.os.Build
import android.text.InputType
import java.util.Locale

/**
 * Redacts passwords, PINs, OTP verification codes, payment PANs, API keys,
 * and sensitive authenticator/banking packages before screen data reaches cloud LLMs or third-party apps.
 */
object PrivacyRedactor {

    const val REDACTED_TOKEN = "[REDACTED_SENSITIVE]"

    private val SENSITIVE_PACKAGE_KEYWORDS = listOf(
        "authenticator",
        "keepass",
        "bitwarden",
        "1password",
        "lastpass",
        "wallet",
        "banking",
        "paypal",
        "revolut",
        "instapay",
        "vodafonecash"
    )

    private val SENSITIVE_ID_KEYWORDS = listOf(
        "password",
        "passwd",
        "passcode",
        "pin_input",
        "pin_code",
        "cvv",
        "cvc",
        "otp",
        "secret",
        "private_key",
        "api_key"
    )

    private val CARD_NUMBER_REGEX = Regex("""\b(?:\d[ -]*?){13,19}\b""")
    private val OTP_CONTEXT_REGEX = Regex(
        """(?iu)\b(otp|code|verification|pin|passcode|رمز|تحقق|تأكيد|كود)\b[^\d\n]{0,24}(\d{4,8})\b"""
    )
    private val OTP_BEFORE_KEYWORD_REGEX = Regex(
        """(?iu)\b(\d{4,8})\b[^\d\n]{0,24}\b(otp|code|verification|pin|passcode|رمز|تحقق|تأكيد|كود)\b"""
    )
    private val OTP_STANDALONE_REGEX = Regex("""^\s*(?:[A-Za-z]-)?(\d{4,8})\s*$""")
    private val API_TOKEN_REGEX = Regex(
        """\b(sk-[A-Za-z0-9_-]{16,}|gsk_[A-Za-z0-9_-]{16,}|AIza[0-9A-Za-z_-]{20,}|AQ\.[0-9A-Za-z_-]{20,}|ghp_[A-Za-z0-9]{20,}|Bearer\s+[A-Za-z0-9._-]{16,})\b"""
    )

    fun isPasswordInputType(inputType: Int): Boolean {
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        val cls = inputType and InputType.TYPE_MASK_CLASS
        return (cls == InputType.TYPE_CLASS_TEXT && (
            variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            )) || (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
    }

    fun isSensitivePackage(packageName: String, customBlockedPackages: Set<String> = emptySet()): Boolean {
        val lower = packageName.lowercase(Locale.ROOT)
        if (customBlockedPackages.any { it.equals(packageName, ignoreCase = true) }) return true
        return SENSITIVE_PACKAGE_KEYWORDS.any { lower.contains(it) }
    }

    fun isClipboardMarkedSensitive(clip: ClipData?): Boolean {
        if (clip == null) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val extras = clip.description?.extras
            if (extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true) {
                return true
            }
        }
        return false
    }

    fun redactSnapshot(
        snapshot: ScreenSnapshot,
        enabled: Boolean = true,
        customBlockedPackages: Set<String> = emptySet()
    ): ScreenSnapshot {
        if (snapshot.blockedApp || isSensitivePackage(snapshot.pkg, customBlockedPackages)) {
            return snapshot.copy(
                title = REDACTED_TOKEN,
                nodes = emptyList(),
                redactedCount = snapshot.nodes.size.coerceAtLeast(1),
                blockedApp = true,
                screenshotPath = null
            )
        }

        if (!enabled) return snapshot

        val title = redactText(snapshot.title).first.orEmpty()
        var count = 0
        val sanitizedNodes = snapshot.nodes.map { node ->
            val idLower = node.id.orEmpty().lowercase(Locale.ROOT)
            val sensitiveById = SENSITIVE_ID_KEYWORDS.any { idLower.contains(it) }
            if (node.isPassword || sensitiveById) {
                count++
                node.copy(
                    text = if (node.text.isNullOrBlank()) null else REDACTED_TOKEN,
                    desc = if (node.desc.isNullOrBlank()) null else REDACTED_TOKEN,
                    isPassword = true
                )
            } else {
                val (newText, tHit) = redactText(node.text)
                val (newDesc, dHit) = redactText(node.desc)
                if (tHit || dHit) count++
                node.copy(text = newText, desc = newDesc)
            }
        }

        return snapshot.copy(
            title = title,
            nodes = sanitizedNodes,
            redactedCount = count,
            blockedApp = false
        )
    }

    fun redactText(input: String?): Pair<String?, Boolean> {
        if (input.isNullOrBlank()) return input to false
        var out = input
        var hit = false

        if (API_TOKEN_REGEX.containsMatchIn(out)) {
            out = API_TOKEN_REGEX.replace(out, REDACTED_TOKEN)
            hit = true
        }
        if (OTP_CONTEXT_REGEX.containsMatchIn(out)) {
            out = OTP_CONTEXT_REGEX.replace(out) { m -> "${m.groupValues[1]} $REDACTED_TOKEN" }
            hit = true
        }
        if (OTP_BEFORE_KEYWORD_REGEX.containsMatchIn(out)) {
            out = OTP_BEFORE_KEYWORD_REGEX.replace(out) { m ->
                m.value.replace(m.groupValues[1], REDACTED_TOKEN)
            }
            hit = true
        }
        if (OTP_STANDALONE_REGEX.matches(out)) {
            out = REDACTED_TOKEN
            hit = true
        }
        if (CARD_NUMBER_REGEX.containsMatchIn(out)) {
            out = CARD_NUMBER_REGEX.replace(out) { m ->
                val digitsOnly = m.value.count { it.isDigit() }
                if (digitsOnly in 13..19) REDACTED_TOKEN else m.value
            }
            if (out.contains(REDACTED_TOKEN)) hit = true
        }
        return out to hit
    }
}
