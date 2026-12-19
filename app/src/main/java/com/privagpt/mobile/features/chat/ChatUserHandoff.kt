package com.privagpt.mobile.features.chat

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.privagpt.mobile.features.directchat.WhatsAppAutomationManager

/** Parse only concrete, immediate handoffs. Never press Send in another app. */
internal object ChatUserHandoff {
    private val telegram = Regex(
        """^(?:open (?:the )?telegram(?: app)? and )?send\s+["“]([\s\S]+?)["”]\s+(?:in|to)\s+(?:telegram(?:'s)?\s+)?saved messages(?:\s+(?:in|on)\s+telegram)?[.!]?$""",
        RegexOption.IGNORE_CASE
    )
    private val whatsapp = Regex(
        """^(?:open (?:the )?whatsapp(?: app)? and send|send(?: on)? whatsapp)\s+["“]([\s\S]+?)["”]\s+to\s+([^\n:]{1,100})$""",
        RegexOption.IGNORE_CASE
    )
    private val timing = Regex("""\b(?:after|later|in\s+\d+|tomorrow|tonight|schedule)\b|بعد|كمان|خلال|بكرة|غدًا|جدول""", RegexOption.IGNORE_CASE)

    private val dial = Regex("""^(?:please\s+)?(?:call\s+|dial\s+|اتصل\s+(?:بـ?\s*|على\s+)|كلم\s+)\s*(.{1,100})$""", RegexOption.IGNORE_CASE)
    private val compound = Regex("""\band\b|\bthen\b|[؟?!،,;]|\s(?:و)?(?:ابعت|هات|ارسل|افتح|شغل)\b""", RegexOption.IGNORE_CASE)

    fun dialTarget(prompt: String): String? = dial.matchEntire(prompt.trim())?.groupValues?.get(1)?.trim()
        ?.takeIf { it.isNotBlank() && !timing.containsMatchIn(it) && !compound.containsMatchIn(it) }

    fun uniqueRecipientDigits(context: Context, target: String): String? {
        if (target.all { it in '0'..'9' || it in "+-() " }) {
            val raw = target.filter { it in '0'..'9' || it == '+' }
            return raw.takeIf { it.matches(Regex("""\+?[0-9]{3,15}""")) }
        }
        return WhatsAppAutomationManager.searchContacts(context, target, limit = 20)
            .filter { it.displayName.trim().equals(target.trim(), ignoreCase = true) }
            .distinctBy { it.normalizedDigits }.singleOrNull()?.normalizedDigits?.let { "+$it" }
    }

    fun openDialer(context: Context, target: String): Boolean {
        val number = uniqueRecipientDigits(context, target) ?: return false
        return runCatching {
            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }

    fun telegramSavedDraft(prompt: String): String? = telegram.matchEntire(prompt.trim())
        ?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() && it.length <= 4_000 }

    fun whatsappDraft(prompt: String): Pair<String, String>? = whatsapp.matchEntire(prompt.trim())?.let {
        val target = it.groupValues[2].trim().trimEnd('!', '.')
        val message = it.groupValues[1].trim()
        if (target.isBlank() || timing.containsMatchIn(target) || message.isBlank() || message.length > 4_000) null
        else target to message
    }

}
