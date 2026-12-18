package com.privagpt.mobile.ai.orchestrator

import com.privagpt.mobile.ai.common.ToolCallRequest
import com.privagpt.mobile.domain.tools.CommandTriggerRegistry
import com.privagpt.mobile.domain.tools.CommandTriggerRule
import com.privagpt.mobile.domain.tools.TriggerTargetType
import com.privagpt.mobile.features.directchat.DirectChatEngine
import java.util.Locale

/**
 * Classifies whether a prompt requests a phone/OS action and deterministically
 * fast-routes unambiguous single-intent commands (WhatsApp, Browser, YouTube, App Launch)
 * without incurring extra LLM roundtrips.
 */
object ActionIntentClassifier {

    private val ACTION_KEYWORDS = listOf(
        "افتح", "شغل", "ابحث", "دور", "ابعت", "ارسل", "راسل", "كلم", "اضغط", "دوس", "اكتب", "اقفل",
        "انزل", "اطلع", "اسحب", "ارجع", "رجوع", "الرئيسية", "اقرا الشاشة", "اقرأ الشاشة",
        "تطبيق", "واتس", "واتساب", "يوتيوب", "متصفح", "جوجل", "قوقل", "كروم", "اعدادات", "الإعدادات",
        "واي فاي", "وايفاي", "بلوتوث", "بطارية", "البطارية", "الصوت", "الشاشة",
        "open ", "launch ", "start ", "search ", "google ", "browse ", "send ", "message ",
        "whatsapp", "youtube", "chrome", "settings", "wifi", "bluetooth", "battery", "tap ", "click ", "type ", "swipe ",
        "scroll", "go back", "go home", "home screen", "read screen",
        "http://", "https://", "wa.me/"
    )

    private val SCROLL_DOWN_REGEX = Regex("""^(?:scroll\s+down|swipe\s+down|انزل\s+(?:لتحت|تحت)|اسحب\s+(?:لتحت|تحت|لاسفل|لأسفل))$""", RegexOption.IGNORE_CASE)
    private val SCROLL_UP_REGEX = Regex("""^(?:scroll\s+up|swipe\s+up|اطلع\s+(?:لفوق|فوق)|اسحب\s+(?:لفوق|فوق|لاعلى|لأعلى))$""", RegexOption.IGNORE_CASE)
    private val BACK_REGEX = Regex("""^(?:go\s+back|press\s+back|back|ارجع|رجوع|ارجع\s+ورا|الخطوة\s+اللي\s+فاتت)$""", RegexOption.IGNORE_CASE)
    private val HOME_REGEX = Regex("""^(?:go\s+home|home\s+screen|press\s+home|الشاشة\s+الرئيسية|روح\s+للرئيسية|ارجع\s+للرئيسية)$""", RegexOption.IGNORE_CASE)
    private val WIFI_SETTINGS_REGEX = Regex("""^(?:(?:افتح|شغل|خش\s+على|open(?:\s+the)?|turn\s+on|enable|show)\s+)?(?:اعدادات\s+|إعدادات\s+)?(?:ال)?(?:واي\s*فاي|wi-?fi)(?:\s+settings)?$""", RegexOption.IGNORE_CASE)
    private val BLUETOOTH_SETTINGS_REGEX = Regex("""^(?:(?:افتح|شغل|خش\s+على|open(?:\s+the)?|turn\s+on|enable|show)\s+)?(?:اعدادات\s+|إعدادات\s+)?(?:ال)?(?:بلوتوث|bluetooth)(?:\s+settings)?$""", RegexOption.IGNORE_CASE)
    private val BATTERY_SETTINGS_REGEX = Regex("""^(?:(?:افتح|خش\s+على|open(?:\s+the)?|show)\s+)?(?:اعدادات\s+|إعدادات\s+)?(?:ال)?(?:بطارية|battery)(?:\s+settings)?$""", RegexOption.IGNORE_CASE)
    private val SOUND_SETTINGS_REGEX = Regex("""^(?:(?:افتح|خش\s+على|open(?:\s+the)?|show)\s+)?(?:اعدادات\s+|إعدادات\s+)?(?:ال)?(?:صوت|sound)(?:\s+settings)?$""", RegexOption.IGNORE_CASE)
    private val DISPLAY_SETTINGS_REGEX = Regex("""^(?:(?:افتح|خش\s+على|open(?:\s+the)?|show)\s+)?(?:اعدادات\s+|إعدادات\s+)?(?:ال)?(?:شاشة|display)(?:\s+settings)?$""", RegexOption.IGNORE_CASE)

    private val URL_REGEX = Regex("""https?://[^\s]+""", RegexOption.IGNORE_CASE)
    private val YOUTUBE_AR_REGEX = Regex("""^(?:ابحث|دور|شغل)\s+(?:في|على)?\s*(?:ال)?يوتيوب\s+(?:عن|على)?\s*(.+)$""")
    private val YOUTUBE_AR_SUFFIX_REGEX = Regex("""^(?:ابحث|دور|شغل)\s+(?:(?:عن|على)\s+)?(.+?)\s+(?:في|على)\s+(?:ال)?يوتيوب$""")
    private val YOUTUBE_EN_REGEX = Regex("""^(?:search\s+youtube\s+for|youtube\s+search|play\s+on\s+youtube)\s+(.+)$""", RegexOption.IGNORE_CASE)

    private val BROWSER_AR_REGEX = Regex("""^(?:ابحث|دور)\s+(?:في|على)\s+(?:ال)?(?:متصفح|جوجل|قوقل|كروم|النت|الويب)\s+(?:عن|على)?\s*(.+)$""")
    private val BROWSER_AR_SUFFIX_REGEX = Regex("""^(?:ابحث|دور)\s+(?:(?:عن|على)\s+)?(.+?)\s+(?:في|على)\s+(?:ال)?(?:متصفح|جوجل|قوقل|كروم)$""")
    private val BROWSER_GENERIC_AR_REGEX = Regex("""^(?:ابحث|دور)\s+(?:عن|على)\s+(.+)$""")
    private val BROWSER_EN_REGEX = Regex("""^(?:search\s+(?:the\s+)?(?:web|browser|google|chrome)\s+for|search\s+for|google)\s+(.+)$""", RegexOption.IGNORE_CASE)

    private val WA_EN_REGEX = Regex(
        """^(?:open\s+whatsapp\s+(?:and\s+)?send\s+(?:a\s+)?message\s+to|send\s+(?:a\s+)?whatsapp\s+(?:message\s+)?to)\s+(.+?)(?:\s*:\s*|\s+(?:saying|with\s+text|message)\s+)(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val WA_AR_REGEX = Regex(
        """^(?:افتح\s+(?:ال)?واتس(?:اب)?\s*(?:و)?\s*)?(?:ابعت|ارسل|أرسل)\s+(?:رسالة\s+)?(?:على\s+(?:ال)?واتس(?:اب)?\s+)?(?:لـ?|الى|إلى)\s*([^:،\n]+?)\s*(?::|،|\s+(?:تقوله|تقولها|تقولهم|قوله|قولها|قولهم|نصها|فيها|مضمونها)\s+)\s*(.+)$"""
    )
    private val WA_TARGET_SUFFIX_CLEANUP = Regex("""\s+(?:على|في|عبر|بـ?)\s+(?:ال)?واتس(?:\s*اب|اب)?$""")

    private val QUESTION_BLOCKERS = listOf(
        "ازاي", "إزاي", "كيف", "ما هو", "ما هي", "ايه هو", "ايه هي", "ليه ", "لماذا",
        "طريقة", "اشرح", "تقولي", "قولي", "تشرح", "خطوات",
        "how to", "how do i", "what is", "why ", "explain", "tutorial", "guide"
    )

    private val AR_CONVERSATIONAL_PREFIX = Regex(
        """^(?:ممكن|لو\s+سمحت|لو\s+تكرمت|من\s+فضلك|يا\s*ريت|ياريت|عايز|عاوز|ابغي|أبغى|ابي|محتاج|يلا|تقدر|تقدري|هل\s+يمكنك|أرجوك|ارجوك|بعد\s+اذنك|بعد\s+إذنك|طيب|حاول|انك|إنك)\s*[,،:]?\s*"""
    )
    private val EN_CONVERSATIONAL_PREFIX = Regex(
        """^(?:please|can\s+you|could\s+you|would\s+you|will\s+you|just|hey|hi|kindly|i\s+want\s+to|i\s+need\s+to|help\s+me)\s*[,:]?\s*""",
        RegexOption.IGNORE_CASE
    )
    private val AR_TRAILING_POLITE = Regex("""\s*(?:لو\s+سمحت|من\s+فضلك|يا\s+(?:[أا]سط[ىي]|باشا|معلم)|يا\s*ريت|ياريت|please|[؟?!.]+)\s*$""", RegexOption.IGNORE_CASE)
    private val AR_COMPOUND_CLAUSE_REGEX = Regex(
        """(?:\sو\s|\sو(?:ابعت|ارسل|اكتب|دور|ابحث|افتح|شغل|اضغط|دوس|امسح|اقفل|كلم|شوف|اقرا|اعمل))"""
    )

    private val OPEN_AR_REGEX = Regex("""^(?:افتح|شغل|خش\s+على|ادخل\s+على|روح\s+(?:على|لـ?))(?:\s+(?:تطبيق|برنامج|ابلكيشن))?\s+(?:ال)?([^\s].+)$""")
    private val OPEN_EN_REGEX = Regex("""^(?:open|launch|start)\s+(?:the\s+)?(?:app\s+)?([A-Za-z0-9_ .-]+?)(?:\s+app|\s+application)?$""", RegexOption.IGNORE_CASE)

    private val TELEGRAM = Regex("""\btelegram\b|تليجرام|تيليجرام|تلغرام|تيليغرام""", RegexOption.IGNORE_CASE)
    private val MESSAGE_ACTION = Regex("""\b(?:send|schedule)\b|ابعت|ابعث|[أا]رسل|راسل|جدول""", RegexOption.IGNORE_CASE)
    private val MESSAGE_REQUEST_START = Regex("""^(?:open|launch|start|send|schedule|افتح|شغل|ابعت|ابعث|[أا]رسل|راسل|جدول)(?=\s|$)""", RegexOption.IGNORE_CASE)

    fun isUnsupportedTelegramMessageRequest(prompt: String): Boolean {
        val clean = normalizeForFastRoute(prompt)
        val app = TELEGRAM.find(clean) ?: return false
        val action = MESSAGE_ACTION.find(clean) ?: return false
        if (!MESSAGE_REQUEST_START.containsMatchIn(clean)) return false
        // Don't confuse a message body mentioning Telegram with its destination.
        val messageBody = clean.indexOfAny(charArrayOf(':', '"', '“'))
        return messageBody == -1 || (app.range.last < messageBody && action.range.last < messageBody)
    }

    fun looksLikeActionRequest(prompt: String): Boolean {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) return false
        if (CommandTriggerRegistry.matchCommand(trimmed, CommandTriggerRegistry.currentRules()) != null) {
            return true
        }
        val lower = trimmed.lowercase(Locale.ROOT)
        return ACTION_KEYWORDS.any { lower.contains(it) }
    }

    private fun normalizeForFastRoute(raw: String): String {
        var s = raw.trim().replace(Regex("\\s+"), " ")
        if (s.isEmpty()) return ""
        repeat(4) {
            val prev = s
            s = AR_CONVERSATIONAL_PREFIX.replaceFirst(s, "").trim()
            s = EN_CONVERSATIONAL_PREFIX.replaceFirst(s, "").trim()
            s = AR_TRAILING_POLITE.replaceFirst(s, "").trim()
            if (s == prev) return@repeat
        }
        // Use (?=\s|$) instead of \b because JVM Regex word-boundary excludes non-ASCII Arabic letters
        s = s
            .replace(Regex("""^(?:افتحلي|افتح\s+لي|تفتحلي|تفتح\s+لي|تفتح|نفتح)(?=\s|$)"""), "افتح")
            .replace(Regex("""^(?:شغلي|شغل\s+لي|تشغلي|تشغل\s+لي|تشغل|نشغل)(?=\s|$)"""), "شغل")
            .replace(Regex("""^(?:ابحثلي|ابحث\s+لي|تبحثلي|تبحث\s+لي|تبحث|نبحث)(?=\s|$)"""), "ابحث")
            .replace(Regex("""^(?:دورلي|دور\s+لي|تدورلي|تدور\s+لي|تدور|ندور)(?=\s|$)"""), "دور")
            .replace(Regex("""^(?:تبعت|تبعتلي|تبعت\s+لي)(?=\s|$)"""), "ابعت")
            .replace(Regex("""^(?:ترسل|ترسلي|ترسل\s+لي)(?=\s|$)"""), "ارسل")
            .trim()
        return s
    }

    fun tryFastDeterministicRoute(
        prompt: String,
        customRules: List<CommandTriggerRule> = CommandTriggerRegistry.currentRules()
    ): ToolCallRequest? {
        val rawTrimmed = prompt.trim()
        if (rawTrimmed.isEmpty() || isUnsupportedTelegramMessageRequest(rawTrimmed) ||
            com.privagpt.mobile.features.taskplanner.DelayedOpenRequest.looksLikeDelayedOpen(rawTrimmed)) return null
        val lowerRaw = rawTrimmed.lowercase(Locale.ROOT)
        if (QUESTION_BLOCKERS.any { lowerRaw.contains(it) }) {
            return null
        }
        val trimmed = normalizeForFastRoute(rawTrimmed)
        if (trimmed.isEmpty()) return null

        if (SCROLL_DOWN_REGEX.matches(trimmed)) {
            return ToolCallRequest(tool = "scroll", args = mapOf("direction" to "down"))
        }
        if (SCROLL_UP_REGEX.matches(trimmed)) {
            return ToolCallRequest(tool = "scroll", args = mapOf("direction" to "up"))
        }
        if (BACK_REGEX.matches(trimmed)) {
            return ToolCallRequest(tool = "back", args = emptyMap())
        }
        if (HOME_REGEX.matches(trimmed)) {
            return ToolCallRequest(tool = "home", args = emptyMap())
        }
        if (WIFI_SETTINGS_REGEX.matches(trimmed)) {
            return ToolCallRequest(tool = "launch_app", args = mapOf("packageName" to "settings:wifi"))
        }
        if (BLUETOOTH_SETTINGS_REGEX.matches(trimmed)) {
            return ToolCallRequest(tool = "launch_app", args = mapOf("packageName" to "settings:bluetooth"))
        }
        if (BATTERY_SETTINGS_REGEX.matches(trimmed)) {
            return ToolCallRequest(tool = "launch_app", args = mapOf("packageName" to "settings:battery"))
        }
        if (SOUND_SETTINGS_REGEX.matches(trimmed)) {
            return ToolCallRequest(tool = "launch_app", args = mapOf("packageName" to "settings:sound"))
        }
        if (DISPLAY_SETTINGS_REGEX.matches(trimmed)) {
            return ToolCallRequest(tool = "launch_app", args = mapOf("packageName" to "settings:display"))
        }

        URL_REGEX.find(trimmed)?.let { match ->
            if (trimmed.length <= match.value.length + 24) {
                return ToolCallRequest(tool = "open_url", args = mapOf("url" to match.value))
            }
        }

        WA_EN_REGEX.find(trimmed)?.let { m ->
            val target = m.groupValues[1].trim()
            val msg = m.groupValues[2].trim().trim('"', '\'')
            if (target.isNotBlank() && msg.isNotBlank()) {
                return ToolCallRequest(tool = "whatsapp_message", args = mapOf("target" to target, "message" to msg))
            }
        }

        WA_AR_REGEX.find(trimmed)?.let { m ->
            val target = WA_TARGET_SUFFIX_CLEANUP.replaceFirst(m.groupValues[1].trim(), "").trim()
            val msg = m.groupValues[2].trim().trim('"', '\'')
            if (target.isNotBlank() && msg.isNotBlank()) {
                return ToolCallRequest(tool = "whatsapp_message", args = mapOf("target" to target, "message" to msg))
            }
        }

        DirectChatEngine.parseNaturalCommand(trimmed)?.let { parsed ->
            if (parsed.delayMinutes == null && parsed.recipientQuery.isNotBlank() && parsed.messageBody.isNotBlank()) {
                return ToolCallRequest(
                    tool = "whatsapp_message",
                    args = mapOf("target" to parsed.recipientQuery, "message" to parsed.messageBody)
                )
            }
        }

        YOUTUBE_AR_REGEX.find(trimmed)?.let { m ->
            return ToolCallRequest(tool = "youtube_search", args = mapOf("query" to m.groupValues[1].trim()))
        }
        YOUTUBE_AR_SUFFIX_REGEX.find(trimmed)?.let { m ->
            return ToolCallRequest(tool = "youtube_search", args = mapOf("query" to m.groupValues[1].trim()))
        }
        YOUTUBE_EN_REGEX.find(trimmed)?.let { m ->
            return ToolCallRequest(tool = "youtube_search", args = mapOf("query" to m.groupValues[1].trim()))
        }

        BROWSER_AR_REGEX.find(trimmed)?.let { m ->
            return ToolCallRequest(tool = "browser_search", args = mapOf("query" to m.groupValues[1].trim()))
        }
        BROWSER_AR_SUFFIX_REGEX.find(trimmed)?.let { m ->
            return ToolCallRequest(tool = "browser_search", args = mapOf("query" to m.groupValues[1].trim()))
        }
        BROWSER_EN_REGEX.find(trimmed)?.let { m ->
            return ToolCallRequest(tool = "browser_search", args = mapOf("query" to m.groupValues[1].trim()))
        }
        BROWSER_GENERIC_AR_REGEX.find(trimmed)?.let { m ->
            val q = m.groupValues[1].trim()
            if (!q.contains("RAG", ignoreCase = true) && !q.contains("ملاحظ")) {
                return ToolCallRequest(tool = "browser_search", args = mapOf("query" to q))
            }
        }

        val matchedRule = CommandTriggerRegistry.matchCommand(rawTrimmed, customRules)
        // Avoid misclassifying words starting with Arabic waw (like "واتس") as compound "and" clauses.
        val lower = trimmed.lowercase(Locale.ROOT)
        val noCompound = !AR_COMPOUND_CLAUSE_REGEX.containsMatchIn(lower) &&
            !lower.contains(" and ") &&
            !lower.contains(" then ") &&
            !lower.contains(" ثم ") &&
            !lower.contains("،") &&
            !lower.contains(",")
        val isSingleAppCommand = noCompound && !lower.contains("ابعت") &&
            !lower.contains("ارسل") &&
            !lower.contains("ابحث") &&
            !lower.contains("search") &&
            !lower.contains("send") &&
            !lower.contains("message")

        if (noCompound && matchedRule != null && (!matchedRule.isDefault || matchedRule.targetType == TriggerTargetType.TASK)) {
            return ToolCallRequest(tool = "launch_app", args = mapOf("packageName" to matchedRule.targetValue))
        }

        if (isSingleAppCommand) {
            OPEN_AR_REGEX.find(trimmed)?.let { m ->
                return ToolCallRequest(tool = "launch_app", args = mapOf("packageName" to m.groupValues[1].trim()))
            }
            OPEN_EN_REGEX.find(trimmed)?.let { m ->
                return ToolCallRequest(tool = "launch_app", args = mapOf("packageName" to m.groupValues[1].trim()))
            }
        }

        if (isSingleAppCommand && matchedRule != null && matchedRule.targetType == TriggerTargetType.APP) {
            return ToolCallRequest(tool = "launch_app", args = mapOf("packageName" to matchedRule.targetValue))
        }
        return null
    }
}
