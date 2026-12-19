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
        "افتح", "شغل", "ابحث", "دور", "ابعت", "ارسل", "راسل", "كلم", "اتصل", "رن على", "مكالمة", "اضغط", "دوس", "اكتب", "اقفل",
        "انزل", "اطلع", "اسحب", "ارجع", "رجوع", "الرئيسية", "اقرا الشاشة", "اقرأ الشاشة",
        "مهمة", "مهام", "جدول", "تذكير", "فولدر", "مجلد", "pdf", "بي دي اف", "رابط", "لينك", "ادخل على", "خش على",
        "تطبيق", "واتس", "واتساب", "يوتيوب", "متصفح", "جوجل", "قوقل", "كروم", "اعدادات", "الإعدادات",
        "واي فاي", "وايفاي", "بلوتوث", "بطارية", "البطارية", "الصوت", "الشاشة",
        "open ", "launch ", "start ", "search ", "google ", "browse ", "send ", "message ",
        "call ", "dial ", "task", "todo", "schedule ", "folder", "visit ", "convert ",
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

    private val URL_REGEX = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
    private val BARE_DOMAIN_URL_REGEX = Regex(
        """(?<![@\w/])(?:www\.)?[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z0-9-]{1,63})*\.(?:com|org|net|edu|gov|io|ai|eg|co|dev|app|me|info|news|wiki|tv|uk|de|fr)(?:/[^\s"'<>]*)?""",
        RegexOption.IGNORE_CASE
    )
    private val URL_ACTION_CUE_REGEX = Regex(
        """(?:افتح|ادخل|الدخول|خش|زور|حول|حوّل|تحويل|احفظ|حفظ|صدر|جدول|رابط|لينك|موقع|صفحة|pdf|بي\s*دي\s*اف|open|visit|go\s+to|load|convert|export|save|schedule)""",
        RegexOption.IGNORE_CASE
    )
    private val PDF_INTENT_REGEX = Regex(
        """(?:(?:تحويل|حوّل|حول|احفظ|حفظ|صدر|تصدير|convert|export|save|print)(?:ها|\s+الصفحة|\s+الموقع|\s+الشاشة|\s+النتيجة|\s+الرابط|\s+the\s+page|\s+page|\s+it|\s+webpage)?\s*(?:لـ?|إلى|الى|كـ?|على\s+شكل|to|as)?\s*(?:pdf|بي\s*دي\s*اف)|\b(?:to|as)\s+pdf\b|(?:لـ?|كـ?)\s*pdf\b)""",
        RegexOption.IGNORE_CASE
    )
    private val SCREENSHOT_INTENT_REGEX = Regex(
        """(?:سكرين\s*شوت|لقطة\s+شاشة|screenshot)""",
        RegexOption.IGNORE_CASE
    )
    private val FOLDER_AR_REGEX = Regex(
        """(?:في|داخل|إلى|الى|لـ|بـ|على)\s+(?:فولدر|مجلد)\s+(?:باسم\s+|اسمه\s+|مسار\s+)?["“']?([^\n,،"”']+?)["”']?(?=\s+(?:و(?:احفظ|حول|تحويل|خد|خذ|صدر)|ثم\s+)|$)""",
        RegexOption.IGNORE_CASE
    )
    private val FOLDER_EN_REGEX = Regex(
        """(?:in|into|to|inside)\s+(?:the\s+)?(?:folder|directory|dir)\s+(?:named\s+|called\s+)?["“']?([^\n,"”']+?)["”']?(?=\s+(?:and|then)\b|$)""",
        RegexOption.IGNORE_CASE
    )
    private val YOUTUBE_AR_REGEX = Regex("""^(?:ابحث|دور|شغل)\s+(?:في|على)?\s*(?:ال)?يوتيوب\s+(?:عن|على)?\s*(.+)$""")
    private val YOUTUBE_AR_SUFFIX_REGEX = Regex("""^(?:ابحث|دور|شغل)\s+(?:(?:عن|على)\s+)?(.+?)\s+(?:في|على)\s+(?:ال)?يوتيوب$""")
    private val YOUTUBE_EN_REGEX = Regex("""^(?:search\s+youtube\s+for|youtube\s+search|play\s+on\s+youtube)\s+(.+)$""", RegexOption.IGNORE_CASE)

    private val BROWSER_AR_REGEX = Regex("""^(?:ابحث|دور)\s+(?:في|على)\s+(?:ال)?(?:متصفح|جوجل|قوقل|كروم|النت|الويب)\s+(?:عن|على)?\s*(.+)$""")
    private val BROWSER_AR_SUFFIX_REGEX = Regex("""^(?:ابحث|دور)\s+(?:(?:عن|على)\s+)?(.+?)\s+(?:في|على)\s+(?:ال)?(?:متصفح|جوجل|قوقل|كروم)$""")
    private val BROWSER_GENERIC_AR_REGEX = Regex("""^(?:ابحث|دور)\s+(?:عن|على)\s+(.+)$""")
    private val BROWSER_EN_REGEX = Regex("""^(?:search\s+(?:the\s+)?(?:web|browser|google|chrome)\s+for|search\s+for|google)\s+(.+)$""", RegexOption.IGNORE_CASE)

    private val TG_EN_REGEX = Regex(
        """^(?:open\s+(?:the\s+)?telegram(?:\s+app)?\s*[,،]?\s*(?:and\s+)?)?(?:send\s+(?:a\s+)?(?:telegram\s+)?(?:message\s+)?to|message\s+on\s+telegram)\s+([^:،\n]+?)(?:\s*:\s*|\s+(?:saying|with\s+text|message)\s+|\s+["“])(.+?)["”]?$""",
        RegexOption.IGNORE_CASE
    )
    private val TG_AR_REGEX = Regex(
        """^(?:افتح\s+(?:ال)?ت(?:ي)?ل(?:ي)?ج?ر?ام\s*[,،]?\s*(?:و)?\s*)?(?:ابعت|ارسل|أرسل|ابعث)\s+(?:رسالة\s+)?(?:(?:على|في)\s+(?:ال)?ت(?:ي)?ل(?:ي)?ج?ر?ام\s+)?(?:لـ?\s*|الى\s+|إلى\s+)?(saved\s*messages?|الرسائل\s+المحفوظة|المحفوظات|المحفوظة|نفسي|[^:،\n]+?)(?:\s*:\s*|\s+["“]|\s+(?:تقولها|تقولهم|تقوله|قولها|قولهم|قوله|نصها|فيها|مضمونها)\s+|\s+(?=[^:\s]))\s*(.+?)["”]?$""",
        RegexOption.IGNORE_CASE
    )
    private val TAKE_SCREENSHOT_REGEX = Regex(
        """^(?:خذ|خد|اعمل|التقط|take)\s+(?:لي\s+)?(?:a\s+)?(?:سكرين\s*شوت|لقطة\s+شاشة|screenshot)(?:\s+now|\s+الآن)?$""",
        RegexOption.IGNORE_CASE
    )
    private val SAVE_PDF_REGEX = Regex(
        """^(?:احفظ|صدر|حوّل|حول|save)\s+(?:الشاشة|الصفحة|النتيجة|الموقع|this\s+page|screen|it)?\s*(?:كـ?|إلى|الى|as|to)?\s*pdf$""",
        RegexOption.IGNORE_CASE
    )
    private val AFTER_SCREENSHOT_CLAUSE = Regex(
        """\s*(?:[,،]?\s*(?:و|ثم|and(?:\s+then)?|then)\s*)(?:(?:ياخد|ياخذ|تاخد|تاخذ|خد|خذ|اعمل|التقط|take)\s+(?:لي\s+)?(?:a\s+)?(?:سكرين\s*شوت|لقطة\s+شاشة|screenshot)(?:\s+لها|\s+منها|\s+of\s+it)?)\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val AFTER_PDF_CLAUSE = Regex(
        """\s*(?:[,،]?\s*(?:و|ثم|and(?:\s+then)?|then)\s*)(?:(?:احفظ|حفظ|صدر|تصدير|حوّل|حول|تحويل|save|convert|export)(?:ها|\s+الشاشة|\s+الصفحة|\s+النتيجة|\s+الموقع|\s+it|\s+the\s+page|\s+page)?\s*(?:كـ?|لـ?|على\s+شكل|إلى|الى|as|to)?\s*(?:pdf|بي\s*دي\s*اف))\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val WA_EN_REGEX = Regex(
        """^(?:open\s+whatsapp\s+(?:and\s+)?send\s+(?:a\s+)?message\s+to|send\s+(?:a\s+)?whatsapp\s+(?:message\s+)?to)\s+(.+?)(?:\s*:\s*|\s+(?:saying|with\s+text|message)\s+)(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val WA_EN_SEARCH_SEND_REGEX = Regex(
        """^(?:open\s+whatsapp\s*[,،]?\s*(?:and\s+)?(?:search|find|look\s+up)\s+(?:for\s+)?)(.+?)\s*(?:[,،]?\s*and\s+send\s+(?:them|her|him)?\s*(?:a\s+message\s*)?(?::|،|\s+saying\s+|\s+with\s+text\s+)?)\s*(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val WA_AR_SEARCH_SEND_REGEX = Regex(
        """^(?:افتح\s+(?:ال)?واتس(?:\s*اب)?\s*[,،]?\s*(?:و)?\s*(?:ابحث|دور)\s+(?:عن|على)\s+)([^:،\n]+?)\s*(?:[,،]?\s*و?\s*(?:ابعت|ارسل|أرسل|ابعث)\s*(?:لها|لهم|له)?\s*(?:رسالة|رساله)?\s*(?::|،|\s+(?:تقولها|تقولهم|تقوله|قولها|قولهم|قوله|مضمونها|نصها|فيها|بـ)\s+)?)\s*(.+)$"""
    )
    private val WA_AR_REGEX = Regex(
        """^(?:افتح\s+(?:ال)?واتس(?:\s*اب)?\s*(?:و)?\s*)?(?:ابعت|ارسل|أرسل|ابعث)\s*(?:لها|لهم|له)?\s*(?:رسالة\s+|رساله\s+)?(?:(?:على|في)\s+(?:ال)?واتس(?:\s*اب)?\s+)?(?:لـ?\s*|الى\s+|إلى\s+)([^:،\n]+?)\s*(?::|،|\s+(?:تقوله|تقولها|تقولهم|قوله|قولها|قولهم|نصها|فيها|مضمونها)\s+)\s*(.+)$"""
    )
    private val WA_TARGET_SUFFIX_CLEANUP = Regex("""\s+(?:على|في|عبر|بـ?)\s+(?:ال)?واتس(?:\s*اب|اب)?$""")
    private val WHATSAPP_MENTION = Regex("""\bwhatsapp\b|واتس(?:\s*اب)?""", RegexOption.IGNORE_CASE)

    /** True when prompt explicitly asks to send/schedule a WhatsApp message (distinct from simple delayed app-open). */
    fun isWhatsAppMessagingRequest(prompt: String): Boolean {
        val clean = normalizeForFastRoute(prompt)
        return WHATSAPP_MENTION.containsMatchIn(clean) && MESSAGE_ACTION.containsMatchIn(clean)
    }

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

    private val CALL_AR_REGEX = Regex(
        """^(?:اتصل\s+(?:بـ?\s*|على\s+)|رن\s+على\s+|اعمل\s+مكالمة\s+(?:لـ?\s*|مع\s+)|كلم\s+)(.+)$"""
    )
    private val CALL_EN_REGEX = Regex(
        """^(?:call|dial|phone|ring)\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val TASK_ADD_AR_REGEX = Regex(
        """^(?:أضف|اضف|ضيف|سجل|سجّل|اعمل|انشئ|أنشئ)\s+(?:لي\s+)?مهم[ةه]\s*(?:(عاجل[ةه]?|مهم[ةه]?|سريع[ةه]?|لاحق[ةه]?)\s*)?(?::|،|\s+)(.+)$"""
    )
    private val TASK_ADD_EN_REGEX = Regex(
        """^(?:add|create|new)\s+(?:an?\s+)?(?:(urgent|important|quick|later)\s+)?(?:task|to-?do)\s*(?::|\s+)(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val TASK_LIST_REGEX = Regex(
        """^(?:اعرض\s+مهامي|عرض\s+المهام|ايه\s+المهام(?:\s+اللي\s+عليا)?|مهامي|قائمة\s+المهام|list\s+(?:my\s+)?tasks|show\s+(?:my\s+)?tasks|my\s+tasks)$""",
        RegexOption.IGNORE_CASE
    )
    private val TASK_COMPLETE_REGEX = Regex(
        """^(?:أكمل|اكمل|خلّص|خلص|علّم|علم|تمّ?)\s+مهم[ةه]\s+(.+?)(?:\s+كمكتمل[ةه])?$|^(?:complete|finish|check)\s+task\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val TASK_DELETE_REGEX = Regex(
        """^(?:احذف|امسح|شيل)\s+مهم[ةه]\s+(.+)$|^(?:delete|remove)\s+task\s+(.+)$""",
        RegexOption.IGNORE_CASE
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
        if (rawTrimmed.isEmpty()) return null
        val lowerRaw = rawTrimmed.lowercase(Locale.ROOT)
        if (QUESTION_BLOCKERS.any { lowerRaw.contains(it) }) {
            return null
        }
        val trimmed = normalizeForFastRoute(rawTrimmed)
        if (trimmed.isEmpty()) return null

        val (globalDelayMin, withoutDelay) = DirectChatEngine.extractDelayMinutes(trimmed)
        fun withOptionalDelay(tool: String, baseArgs: Map<String, String>, delayMin: Int? = globalDelayMin): ToolCallRequest {
            val out = LinkedHashMap(baseArgs)
            if (delayMin != null && delayMin > 0) out["delayMinutes"] = delayMin.toString()
            return ToolCallRequest(tool, out)
        }

        // Single-shot Telegram message routing (Saved Messages or named chat, immediate OR scheduled)
        if (TELEGRAM.containsMatchIn(trimmed) && MESSAGE_ACTION.containsMatchIn(trimmed)) {
            TG_EN_REGEX.find(withoutDelay)?.let { m ->
                val target = m.groupValues[1].trim()
                val msg = m.groupValues[2].trim().trim('"', '\'', '“', '”')
                if (target.isNotBlank() && msg.isNotBlank()) {
                    return withOptionalDelay("telegram_message", mapOf("target" to target, "message" to msg))
                }
            }
            TG_AR_REGEX.find(withoutDelay)?.let { m ->
                val target = m.groupValues[1].trim()
                val msg = m.groupValues[2].trim().trim('"', '\'', '“', '”')
                if (target.isNotBlank() && msg.isNotBlank()) {
                    return withOptionalDelay("telegram_message", mapOf("target" to target, "message" to msg))
                }
            }
            // Don't fall through to launch_app if it looks like a Telegram send command we couldn't parse cleanly.
            return null
        }

        // Personal Task Planner fast commands (add / list / complete / delete)
        if (TASK_LIST_REGEX.matches(trimmed)) {
            return ToolCallRequest("manage_task", mapOf("action" to "list"))
        }
        TASK_ADD_AR_REGEX.find(trimmed)?.let { m ->
            val prio = m.groupValues[1].trim()
            val title = m.groupValues[2].trim()
            if (title.isNotBlank()) {
                val args = linkedMapOf("action" to "add", "title" to title)
                if (prio.isNotBlank()) args["priority"] = prio
                return ToolCallRequest("manage_task", args)
            }
        }
        TASK_ADD_EN_REGEX.find(trimmed)?.let { m ->
            val prio = m.groupValues[1].trim()
            val title = m.groupValues[2].trim()
            if (title.isNotBlank()) {
                val args = linkedMapOf("action" to "add", "title" to title)
                if (prio.isNotBlank()) args["priority"] = prio
                return ToolCallRequest("manage_task", args)
            }
        }
        TASK_COMPLETE_REGEX.find(trimmed)?.let { m ->
            val title = m.groupValues[1].ifBlank { m.groupValues[2] }.trim()
            if (title.isNotBlank()) return ToolCallRequest("manage_task", mapOf("action" to "complete", "title" to title))
        }
        TASK_DELETE_REGEX.find(trimmed)?.let { m ->
            val title = m.groupValues[1].ifBlank { m.groupValues[2] }.trim()
            if (title.isNotBlank()) return ToolCallRequest("manage_task", mapOf("action" to "delete", "title" to title))
        }

        // Scheduled phone call routing (immediate calls still flow cleanly or via make_call)
        if (globalDelayMin != null && globalDelayMin > 0) {
            CALL_AR_REGEX.find(withoutDelay)?.let { m ->
                val target = m.groupValues[1].trim()
                if (target.isNotBlank() && !target.contains("واتس") && !target.contains("تيلي")) {
                    return withOptionalDelay("make_call", mapOf("target" to target))
                }
            }
            CALL_EN_REGEX.find(withoutDelay)?.let { m ->
                val target = m.groupValues[1].trim()
                if (target.isNotBlank() && !target.contains("whatsapp", true) && !target.contains("telegram", true)) {
                    return withOptionalDelay("make_call", mapOf("target" to target))
                }
            }
        }

        fun extractFolderAndStrip(text: String): Pair<String, String> {
            FOLDER_AR_REGEX.find(text)?.let { m ->
                val folder = m.groupValues[1].trim().trim('"', '\'', '“', '”', '.', '،')
                val stripped = FOLDER_AR_REGEX.replaceFirst(text, " ").replace(Regex("""\s+"""), " ").trim()
                if (folder.isNotBlank()) return folder to stripped
            }
            FOLDER_EN_REGEX.find(text)?.let { m ->
                val folder = m.groupValues[1].trim().trim('"', '\'', '“', '”', '.', ',')
                val stripped = FOLDER_EN_REGEX.replaceFirst(text, " ").replace(Regex("""\s+"""), " ").trim()
                if (folder.isNotBlank()) return folder to stripped
            }
            return "" to text
        }

        fun extractUrlCandidate(text: String): String? {
            URL_REGEX.find(text)?.let { m ->
                return m.value.trimEnd('.', ',', '،', '؛', '!', '?', ')', ']', '"', '\'', '”')
            }
            if (URL_ACTION_CUE_REGEX.containsMatchIn(text)) {
                BARE_DOMAIN_URL_REGEX.find(text)?.let { m ->
                    val dom = m.value.trimEnd('.', ',', '،', '؛', '!', '?', ')', ']', '"', '\'', '”')
                    if (dom.isNotBlank()) return "https://$dom"
                }
            }
            return null
        }

        val extractedUrl = extractUrlCandidate(withoutDelay)
        val isDelayedNonWhatsAppOpen = com.privagpt.mobile.features.taskplanner.DelayedOpenRequest.looksLikeDelayedOpen(rawTrimmed) &&
            !isWhatsAppMessagingRequest(rawTrimmed) &&
            extractedUrl == null &&
            !BROWSER_AR_REGEX.containsMatchIn(withoutDelay) &&
            !BROWSER_EN_REGEX.containsMatchIn(withoutDelay) &&
            !YOUTUBE_AR_REGEX.containsMatchIn(withoutDelay) &&
            !YOUTUBE_EN_REGEX.containsMatchIn(withoutDelay)
        if (isDelayedNonWhatsAppOpen) return null

        val (extractedFolder, withoutDelayOrFolder) = extractFolderAndStrip(withoutDelay)

        if (TAKE_SCREENSHOT_REGEX.matches(trimmed)) {
            return ToolCallRequest("take_screenshot", emptyMap())
        }
        if (SAVE_PDF_REGEX.matches(withoutDelayOrFolder)) {
            val pdfArgs = linkedMapOf<String, String>()
            if (extractedFolder.isNotBlank()) pdfArgs["folder"] = extractedFolder
            return ToolCallRequest("save_screen_pdf", pdfArgs)
        }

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

        if (extractedUrl != null && !isWhatsAppMessagingRequest(rawTrimmed)) {
            val wantsPdf = PDF_INTENT_REGEX.containsMatchIn(withoutDelayOrFolder) || extractedFolder.isNotBlank()
            val wantsShot = !wantsPdf && SCREENSHOT_INTENT_REGEX.containsMatchIn(withoutDelayOrFolder)
            val isSimpleOpen = withoutDelayOrFolder.length <= extractedUrl.length + 32 ||
                URL_ACTION_CUE_REGEX.containsMatchIn(withoutDelayOrFolder)
            if (wantsPdf || wantsShot || isSimpleOpen) {
                val urlArgs = linkedMapOf("url" to extractedUrl)
                if (wantsPdf) urlArgs["afterAction"] = "pdf"
                else if (wantsShot) urlArgs["afterAction"] = "screenshot"
                if (extractedFolder.isNotBlank()) urlArgs["folder"] = extractedFolder
                return withOptionalDelay("open_url", urlArgs)
            }
        }

        val (waDelayMin, waCleaned) = DirectChatEngine.extractDelayMinutes(trimmed)
        fun buildWhatsAppCall(target: String, msg: String, delayMinutes: Int? = waDelayMin): ToolCallRequest {
            val args = linkedMapOf("target" to target, "message" to msg)
            if (delayMinutes != null && delayMinutes > 0) {
                args["delayMinutes"] = delayMinutes.toString()
            }
            return ToolCallRequest(tool = "whatsapp_message", args = args)
        }

        WA_EN_SEARCH_SEND_REGEX.find(waCleaned)?.let { m ->
            val target = m.groupValues[1].trim()
            val msg = m.groupValues[2].trim().trim('"', '\'', '“', '”')
            if (target.isNotBlank() && msg.isNotBlank()) {
                return buildWhatsAppCall(target, msg)
            }
        }

        WA_EN_REGEX.find(waCleaned)?.let { m ->
            val target = m.groupValues[1].trim()
            val msg = m.groupValues[2].trim().trim('"', '\'', '“', '”')
            if (target.isNotBlank() && msg.isNotBlank()) {
                return buildWhatsAppCall(target, msg)
            }
        }

        WA_AR_SEARCH_SEND_REGEX.find(waCleaned)?.let { m ->
            val target = WA_TARGET_SUFFIX_CLEANUP.replaceFirst(m.groupValues[1].trim(), "").trim()
            val msg = m.groupValues[2].trim().trim('"', '\'', '“', '”')
            if (target.isNotBlank() && msg.isNotBlank()) {
                return buildWhatsAppCall(target, msg)
            }
        }

        WA_AR_REGEX.find(waCleaned)?.let { m ->
            val target = WA_TARGET_SUFFIX_CLEANUP.replaceFirst(m.groupValues[1].trim(), "").trim()
            val msg = m.groupValues[2].trim().trim('"', '\'', '“', '”')
            if (target.isNotBlank() && msg.isNotBlank()) {
                return buildWhatsAppCall(target, msg)
            }
        }

        DirectChatEngine.parseNaturalCommand(trimmed)?.let { parsed ->
            if (parsed.recipientQuery.isNotBlank() && parsed.messageBody.isNotBlank()) {
                return buildWhatsAppCall(parsed.recipientQuery, parsed.messageBody, parsed.delayMinutes)
            }
        }

        YOUTUBE_AR_REGEX.find(withoutDelay)?.let { m ->
            return withOptionalDelay("youtube_search", mapOf("query" to m.groupValues[1].trim()))
        }
        YOUTUBE_AR_SUFFIX_REGEX.find(withoutDelay)?.let { m ->
            return withOptionalDelay("youtube_search", mapOf("query" to m.groupValues[1].trim()))
        }
        YOUTUBE_EN_REGEX.find(withoutDelay)?.let { m ->
            return withOptionalDelay("youtube_search", mapOf("query" to m.groupValues[1].trim()))
        }

        fun buildBrowserSearchCall(rawQuery: String): ToolCallRequest {
            val cleaned = rawQuery.trim()
            val afterPdf = AFTER_PDF_CLAUSE.containsMatchIn(cleaned)
            val afterShot = !afterPdf && AFTER_SCREENSHOT_CLAUSE.containsMatchIn(cleaned)
            val query = when {
                afterPdf -> AFTER_PDF_CLAUSE.replaceFirst(cleaned, "").trim()
                afterShot -> AFTER_SCREENSHOT_CLAUSE.replaceFirst(cleaned, "").trim()
                else -> cleaned
            }
            val args = mutableMapOf("query" to query)
            if (afterPdf) args["afterAction"] = "pdf"
            else if (afterShot) args["afterAction"] = "screenshot"
            if (extractedFolder.isNotBlank() && afterPdf) args["folder"] = extractedFolder
            if (globalDelayMin != null && globalDelayMin > 0) args["delayMinutes"] = globalDelayMin.toString()
            return ToolCallRequest(tool = "browser_search", args = args)
        }

        val browserSearchBody = when {
            AFTER_PDF_CLAUSE.containsMatchIn(withoutDelayOrFolder) -> AFTER_PDF_CLAUSE.replaceFirst(withoutDelayOrFolder, "").trim()
            AFTER_SCREENSHOT_CLAUSE.containsMatchIn(withoutDelayOrFolder) -> AFTER_SCREENSHOT_CLAUSE.replaceFirst(withoutDelayOrFolder, "").trim()
            else -> withoutDelayOrFolder
        }
        val detectedAfterAction = when {
            AFTER_PDF_CLAUSE.containsMatchIn(withoutDelayOrFolder) -> "pdf"
            AFTER_SCREENSHOT_CLAUSE.containsMatchIn(withoutDelayOrFolder) -> "screenshot"
            else -> ""
        }
        fun withAfter(q: String): ToolCallRequest {
            val base = buildBrowserSearchCall(q)
            val extra = mutableMapOf<String, String>()
            if (detectedAfterAction.isNotEmpty() && !base.args.containsKey("afterAction")) {
                extra["afterAction"] = detectedAfterAction
            }
            if (extractedFolder.isNotBlank() && (detectedAfterAction == "pdf" || base.args["afterAction"] == "pdf")) {
                extra["folder"] = extractedFolder
            }
            return if (extra.isNotEmpty()) base.copy(args = base.args + extra) else base
        }

        BROWSER_AR_REGEX.find(browserSearchBody)?.let { m ->
            return withAfter(m.groupValues[1])
        }
        BROWSER_AR_SUFFIX_REGEX.find(browserSearchBody)?.let { m ->
            return withAfter(m.groupValues[1])
        }
        BROWSER_EN_REGEX.find(browserSearchBody)?.let { m ->
            return withAfter(m.groupValues[1])
        }
        BROWSER_GENERIC_AR_REGEX.find(browserSearchBody)?.let { m ->
            val q = m.groupValues[1].trim()
            if (!q.contains("RAG", ignoreCase = true) && !q.contains("ملاحظ")) {
                return withAfter(q)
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
