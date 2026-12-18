package com.privagpt.mobile.features.superhub

import com.privagpt.mobile.ai.rag.RagMath

/**
 * Unified Pure-JVM catalog combining all 51 features in PrivaGPT:
 * - 18 core Assistant & Agent capabilities ([ASSISTANT_TOOLS])
 * - 33 standalone everyday utilities ([UTILITY_TOOLS])
 * Supports instant bilingual search, Favorites management, and Recent tools tracking.
 */
data class UnifiedToolEntry(
    val key: String,
    val emoji: String,
    val titleAr: String,
    val subtitleAr: String,
    val titleEn: String,
    val subtitleEn: String,
    val keywords: String,
    val category: SuperToolCategory,
    val superToolId: SuperToolId? = null,
    val isAssistantCapability: Boolean = false
) {
    internal val searchText by lazy {
        RagMath.normalizeMultilingual(
            "$titleAr $titleEn $subtitleAr $subtitleEn $keywords ${key.replace('_', ' ')} $key"
        )
    }

    fun title(isArabic: Boolean): String = if (isArabic) titleAr else titleEn
    fun subtitle(isArabic: Boolean): String = if (isArabic) subtitleAr else subtitleEn
}

enum class ToolCatalogSection(val titleAr: String, val titleEn: String) {
    PRIVACY_AI("قدرات PrivaGPT الأساسية", "Core Privacy AI"),
    UTILITIES("أدوات إضافية", "Utilities Pack")
}

object UnifiedToolCatalog {

    const val KEY_FLOATING_ASSISTANT = "floating_assistant_popup"
    const val KEY_LIVE_SUBTITLES = "flagship_live_subtitles"
    const val KEY_CALL_INTERPRETER = "flagship_call_interpreter"
    const val KEY_SCREEN_TRANSLATE = "flagship_screen_translate"
    const val KEY_MAGIC_PORTAL = "flagship_magic_portal"
    const val KEY_AUTO_REPLY = "flagship_auto_reply"
    const val KEY_SMART_NOTIFS = "flagship_smart_notifications"
    const val KEY_PHOTO_STUDIO = "flagship_photo_studio"
    const val KEY_WEB_SEARCH = "flagship_web_search"
    const val KEY_SMART_NOTES = "flagship_smart_notes"
    const val KEY_WRITING_ASSISTANT = "flagship_writing_assistant"
    const val KEY_OS_AGENT_CONSOLE = "flagship_os_agent_console"

    val DEFAULT_FAVORITE_KEYS = listOf(
        SuperToolId.QR_STUDIO.id,
        SuperToolId.DIRECT_CHAT.id,
        SuperToolId.PDF_TOOLKIT.id,
        SuperToolId.SCAM_SHIELD.id,
        SuperToolId.PRAYER_HIJRI.id,
        SuperToolId.IMAGE_COMPRESSOR.id
    )

    val DEFAULT_ASSISTANT_FAVORITE_KEYS = listOf(
        KEY_FLOATING_ASSISTANT,
        SuperToolId.CIRCLE_TO_SEARCH.id,
        KEY_SCREEN_TRANSLATE,
        KEY_LIVE_SUBTITLES,
        KEY_OS_AGENT_CONSOLE,
        KEY_SMART_NOTES
    )

    private val ASSISTANT_SUPER_TOOL_IDS = setOf(
        SuperToolId.ASSISTANT_SHORTCUTS,
        SuperToolId.CIRCLE_TO_SEARCH,
        SuperToolId.WIDGETS_GALLERY,
        SuperToolId.MACRO_ROUTINES,
        SuperToolId.VOICE_MEMO,
        SuperToolId.STUDY_FLASHCARDS,
        SuperToolId.AUDIO_READER
    )

    private val CORE_FLAGSHIP_ENTRIES = listOf(
        UnifiedToolEntry(
            key = KEY_FLOATING_ASSISTANT,
            emoji = "🤖",
            titleAr = "المساعد العائم الذكي",
            subtitleAr = "إظهار الزر العائم فوق التطبيقات أو إيقافه",
            titleEn = "Floating AI Assistant",
            subtitleEn = "Show or stop the floating assistant over other apps",
            keywords = "assistant overlay floating bubble مساعد عائم فقاعة",
            category = SuperToolCategory.ASSISTANT_AUTOMATION,
            isAssistantCapability = true
        ),
        UnifiedToolEntry(
            key = KEY_OS_AGENT_CONSOLE,
            emoji = "🦾",
            titleAr = "وحدة تحكم الوكيل (OS Agent)",
            subtitleAr = "نفّذ أوامر النظام والتطبيقات واستخدم Tool Studio",
            titleEn = "OS Agent Console",
            subtitleEn = "Run multi-step device automation and manage Tool Studio",
            keywords = "agent console automation tool studio shizuku وكيل تحكم",
            category = SuperToolCategory.ASSISTANT_AUTOMATION,
            isAssistantCapability = true
        ),
        UnifiedToolEntry(
            key = KEY_LIVE_SUBTITLES,
            emoji = "🎬",
            titleAr = "الترجمة الفورية للميديا والصوت",
            subtitleAr = "شريط ترجمة عائم للأفلام والفيديوهات والميكروفون",
            titleEn = "Live Media & Mic Subtitles",
            subtitleEn = "Floating real-time captions for video, audio, and mic",
            keywords = "live subtitles caption whisper ترجمة صوت فيديو",
            category = SuperToolCategory.MEDIA_AUDIO,
            isAssistantCapability = true
        ),
        UnifiedToolEntry(
            key = KEY_CALL_INTERPRETER,
            emoji = "🌐",
            titleAr = "مترجم المحادثة بالنوبتين",
            subtitleAr = "تسجيل كل طرف باختياره وترجمة كلامه، بدون التقاط المكالمات",
            titleEn = "Turn-by-turn Speech Interpreter",
            subtitleEn = "Translate deliberate microphone turns without capturing phone calls",
            keywords = "call interpreter voice translate مكالمات مترجم",
            category = SuperToolCategory.SCREEN_CALLS,
            isAssistantCapability = true
        ),
        UnifiedToolEntry(
            key = KEY_SCREEN_TRANSLATE,
            emoji = "🌍",
            titleAr = "ترجمة الشاشة الفورية فوق التطبيقات",
            subtitleAr = "ترجم أي شاشة أو تطبيق بضغطة زر",
            titleEn = "Instant Screen Translation",
            subtitleEn = "Translate text on any app screen with one tap",
            keywords = "screen translate overlay ocr شاشة ترجمة",
            category = SuperToolCategory.SCREEN_CALLS,
            isAssistantCapability = true
        ),
        UnifiedToolEntry(
            key = KEY_MAGIC_PORTAL,
            emoji = "⚡",
            titleAr = "البوابة الذكية (Smart Portal)",
            subtitleAr = "إجراءات سريعة للنص المحدد أو المشترك فوق التطبيق الحالي",
            titleEn = "Smart Portal",
            subtitleEn = "Quick actions for selected or shared text over the current app",
            keywords = "smart portal magic portal selected text share البوابة الذكية",
            category = SuperToolCategory.SCREEN_CALLS,
            isAssistantCapability = true
        ),
        UnifiedToolEntry(
            key = KEY_AUTO_REPLY,
            emoji = "📞",
            titleAr = "الردود الآلية وملخص المكالمات",
            subtitleAr = "قواعد الرد السريع وفرز الرسائل والمكالمات",
            titleEn = "Auto-Reply & Call Digest",
            subtitleEn = "Smart quick-reply rules and incoming message triage",
            keywords = "auto reply call response ردود الية",
            category = SuperToolCategory.SCREEN_CALLS,
            isAssistantCapability = true
        ),
        UnifiedToolEntry(
            key = KEY_SMART_NOTIFS,
            emoji = "🔔",
            titleAr = "ملخص الإشعارات الذكي ودرع الأولوية",
            subtitleAr = "التقاط الإشعارات المهمة وتصفيتها وتلخيصها",
            titleEn = "Smart Notifications Digest",
            subtitleEn = "Capture, prioritize, and summarize important alerts",
            keywords = "notifications digest priority تنبيهات اشعارات",
            category = SuperToolCategory.SCREEN_CALLS,
            isAssistantCapability = true
        ),
        UnifiedToolEntry(
            key = KEY_PHOTO_STUDIO,
            emoji = "🖼️",
            titleAr = "استوديو تعديل الصور وطمس الخصوصية",
            subtitleAr = "فلاتر، مسح المستندات، وطمس البيانات الحساسة",
            titleEn = "Privacy Photo Studio",
            subtitleEn = "Filters, document scan polish, and sensitive touch redaction",
            keywords = "photo studio redact blur scan صور تعديل طمس",
            category = SuperToolCategory.MEDIA_AUDIO,
            isAssistantCapability = false
        ),
        UnifiedToolEntry(
            key = KEY_WEB_SEARCH,
            emoji = "🔎",
            titleAr = "البحث الحي على الإنترنت مع التلخيص",
            subtitleAr = "ابحث عن أحدث المعلومات ولخّص النتائج فوراً",
            titleEn = "Live Web Search & Summary",
            subtitleEn = "Fetch fresh web results and synthesize concise answers",
            keywords = "web search browser internet بحث انترنت",
            category = SuperToolCategory.ASSISTANT_AUTOMATION,
            isAssistantCapability = true
        ),
        UnifiedToolEntry(
            key = KEY_SMART_NOTES,
            emoji = "📝",
            titleAr = "الملاحظات الذكية والكتابة الإبداعية",
            subtitleAr = "تلخيص وتحسين وتنظيم الملاحظات وإرسالها للملفات",
            titleEn = "AI Smart Notes",
            subtitleEn = "Summarize, polish, and organize notes into Files",
            keywords = "smart notes organize summary ملاحظات ذكية",
            category = SuperToolCategory.FILES_DOCS,
            isAssistantCapability = true
        ),
        UnifiedToolEntry(
            key = KEY_WRITING_ASSISTANT,
            emoji = "✏️",
            titleAr = "مساعد الكتابة والصياغة داخل أي تطبيق",
            subtitleAr = "تدقيق، ترجمة، وتغيير نبرة أي نص محدد",
            titleEn = "System Writing Assistant",
            subtitleEn = "Proofread, translate, and adjust tone for selected text",
            keywords = "writing assistant rewrite grammar صياغة تصحيح كتابة",
            category = SuperToolCategory.FILES_DOCS,
            isAssistantCapability = true
        )
    )

    private fun subtitleForSuperToolAr(tool: SuperToolId): String = when (tool) {
        SuperToolId.ASSISTANT_SHORTCUTS -> "ضبط زر الـ AI وضغطتين الصوت ومساعد النظام"
        SuperToolId.CIRCLE_TO_SEARCH -> "ارسم دائرة على أي جزء بالشاشة للبحث أو الترجمة"
        SuperToolId.WIDGETS_GALLERY -> "تثبيت أدوات مصغّرة واختصارات للمهام اليومية على الشاشة الرئيسية"
        SuperToolId.MACRO_ROUTINES -> "تشغيل سلسلة إجراءات يومية بلمسة واحدة"
        SuperToolId.QR_STUDIO -> "إنشاء QR للواي فاي والروابط وبطاقات vCard"
        SuperToolId.CLIPBOARD_VAULT -> "حفظ وتصنيف وتثبيت كل ما تنسخه تلقائياً"
        SuperToolId.VOICE_MEMO -> "تسجيل صوتي وتفريغ نصي وتلخيص بالـ AI"
        SuperToolId.PDF_TOOLKIT -> "تحويل نص أو صور لـ PDF وقراءة الصفحات"
        SuperToolId.SCAM_SHIELD -> "فحص الروابط والرسائل المشبوهة واكتشاف التصيّد"
        SuperToolId.EXPENSE_TRACKER -> "تسجيل المصاريف بالعربي وتقسيم فواتير المطاعم"
        SuperToolId.SMART_CONVERTER -> "عملات، وحدات، مساحة، حرارة، وخصم + ضريبة"
        SuperToolId.STUDY_FLASHCARDS -> "توليد بطاقات مذاكرة واختبارات MCQ من ملفاتك"
        SuperToolId.APP_INSPECTOR -> "معرفة التطبيقات التي تطلب إذن الميكروفون أو الكاميرا أو الموقع"
        SuperToolId.NETWORK_DIAG -> "قياس سرعة الاستجابة Ping والـ DNS لخوادم الذكاء"
        SuperToolId.FOCUS_POMODORO -> "مؤقت بومودورو مع أصوات مطر وبحر ونغمات بتردد 40 هرتز دون اتصال"
        SuperToolId.DIRECT_CHAT -> "افتح واتساب أو تيليجرام لأي رقم فوراً بدون حفظه"
        SuperToolId.AUDIO_READER -> "استمع لأي مقال أو كتاب بتبديل نطق عربي/إنجليزي"
        SuperToolId.DEV_SWISS_KNIFE -> "تنسيق JSON وفك JWT وHash وBase64 وRegex"
        SuperToolId.ENCRYPTED_VAULT -> "احفظ مفاتيحك السرية بتشفير AES-256 بالعتاد"
        SuperToolId.TASKS_PLANNER -> "نظم مهامك حسب مصفوفة أيزنهاور للأولوية"
        SuperToolId.HABIT_TRACKER -> "تابع التزامك اليومي والسلسلة الأسبوعية لعاداتك"
        SuperToolId.SCIENTIFIC_SOLVER -> "آلة علمية وحل معادلات الدرجة الثانية وأنظمة 2×2"
        SuperToolId.GPA_CALCULATOR -> "احسب معدلك 4.0/5.0 والدرجة المطلوبة بالفاينل"
        SuperToolId.LOAN_ZAKAT_CALC -> "حساب الأقساط الشهرية والادخار وزكاة المال والذهب"
        SuperToolId.PRAYER_HIJRI -> "حساب فلكي دون اتصال للمواقيت واتجاه القبلة والهجري"
        SuperToolId.WORLD_CLOCK -> "مقارنة التوقيت بين المدن لاختيار أفضل موعد اجتماع"
        SuperToolId.IMAGE_COMPRESSOR -> "اضغط الصورة لحجم KB محدد مع إزالة بيانات EXIF"
        SuperToolId.COLOR_STUDIO -> "استخرج ألوان الصور وافحص التباين WCAG AA/AAA"
        SuperToolId.DOC_DIFF_CLEANER -> "قارن بين نصين سطراً بسطر ونظف التشكيل والتكرار"
        SuperToolId.MARKDOWN_STUDIO -> "معاينة Markdown حية وتصدير كـ HTML أو PDF"
        SuperToolId.ZIP_ARCHIVER -> "ضغط مستندات متعددة أو فحص محتوى ملفات ZIP بأمان"
        SuperToolId.BATTERY_LAB -> "قياس تيار الشحن بالواط لحظياً وحالة البطارية"
        SuperToolId.SENSOR_TOOLBOX -> "بوصلة رقمية وميزان استواء وحساس الإضاءة والقرب"
        SuperToolId.SOUND_DECIBEL_METER -> "قياس ضوضاء المكان بالـ dB وطرد الماء 165Hz"
        SuperToolId.API_HTTP_TESTER -> "إرسال طلبات GET/POST واستيراد أوامر cURL وتنسيقها"
        SuperToolId.PASSWORD_AUDITOR -> "قياس قوة كلمة السر بالبت وتوليد عبارات قوية"
        SuperToolId.CLIPBOARD_SANITIZER -> "إزالة روابط التتبع utm/fbclid وإخفاء الأرقام والإيميل"
        SuperToolId.TEXT_CYPHER_CODEC -> "قفل الرسائل بكلمة سر AES-GCM أو مورس وHex"
        SuperToolId.SPEED_READER_RSVP -> "قراءة سريعة بكلمة واحدة ونقطة ارتكاز حتى 800 كلمة/د"
    }

    private fun subtitleForSuperToolEn(tool: SuperToolId): String = when (tool) {
        SuperToolId.ASSISTANT_SHORTCUTS -> "Configure system assistant role, hardware keys & quick tiles"
        SuperToolId.CIRCLE_TO_SEARCH -> "Lasso any region on screen to search, copy, or translate"
        SuperToolId.WIDGETS_GALLERY -> "Pin widgets and direct shortcuts for everyday tasks"
        SuperToolId.MACRO_ROUTINES -> "Trigger daily multi-step workflows with one tap"
        SuperToolId.QR_STUDIO -> "Create Wi-Fi, URL, and vCard QR codes offline"
        SuperToolId.CLIPBOARD_VAULT -> "Auto-save, categorize, and pin copied text snippets"
        SuperToolId.VOICE_MEMO -> "Record lectures, transcribe speech, and summarize with AI"
        SuperToolId.PDF_TOOLKIT -> "Convert text or images to PDF and inspect pages"
        SuperToolId.SCAM_SHIELD -> "Inspect suspicious URLs and messages for phishing"
        SuperToolId.EXPENSE_TRACKER -> "Track expenses and split bills locally"
        SuperToolId.SMART_CONVERTER -> "Currencies, units, area, temperature, discounts & tax"
        SuperToolId.STUDY_FLASHCARDS -> "Generate study decks and MCQ quizzes from your files"
        SuperToolId.APP_INSPECTOR -> "Audit apps requesting mic, camera, and location access"
        SuperToolId.NETWORK_DIAG -> "Check Ping, DNS, and latency to AI endpoints"
        SuperToolId.FOCUS_POMODORO -> "Pomodoro timer with offline rain, ocean & 40Hz audio"
        SuperToolId.DIRECT_CHAT -> "Message any number on WhatsApp or Telegram without saving"
        SuperToolId.AUDIO_READER -> "Listen to articles or books with bilingual AR/EN TTS"
        SuperToolId.DEV_SWISS_KNIFE -> "Format JSON, decode JWT, Hash, Base64 & test Regex"
        SuperToolId.ENCRYPTED_VAULT -> "Store secrets with hardware-backed AES-256 encryption"
        SuperToolId.TASKS_PLANNER -> "Organize tasks with the Eisenhower priority matrix"
        SuperToolId.HABIT_TRACKER -> "Track daily habits and weekly consistency streaks"
        SuperToolId.SCIENTIFIC_SOLVER -> "Scientific calculator, quadratic & 2x2 equation solver"
        SuperToolId.GPA_CALCULATOR -> "Compute 4.0/5.0 GPA and target final exam grades"
        SuperToolId.LOAN_ZAKAT_CALC -> "Calculate installments, savings, and Zakat on wealth/gold"
        SuperToolId.PRAYER_HIJRI -> "Offline astronomical prayer times, Qibla & Hijri calendar"
        SuperToolId.WORLD_CLOCK -> "Compare city time zones and find ideal meeting hours"
        SuperToolId.IMAGE_COMPRESSOR -> "Compress photos to target KB size and strip EXIF data"
        SuperToolId.COLOR_STUDIO -> "Extract image palettes and verify WCAG contrast ratios"
        SuperToolId.DOC_DIFF_CLEANER -> "Compare two texts line by line and clean formatting"
        SuperToolId.MARKDOWN_STUDIO -> "Live Markdown preview with HTML and PDF export"
        SuperToolId.ZIP_ARCHIVER -> "Create ZIP archives or inspect contents safely"
        SuperToolId.BATTERY_LAB -> "Live charging wattage, voltage, temperature & health"
        SuperToolId.SENSOR_TOOLBOX -> "Live digital compass, spirit level, light & proximity"
        SuperToolId.SOUND_DECIBEL_METER -> "Ambient dB sound meter, tone generator & water eject"
        SuperToolId.API_HTTP_TESTER -> "Send GET/POST HTTP requests and import cURL commands"
        SuperToolId.PASSWORD_AUDITOR -> "Measure password bit entropy and generate passphrases"
        SuperToolId.CLIPBOARD_SANITIZER -> "Strip utm/fbclid trackers and mask phone/email PII"
        SuperToolId.TEXT_CYPHER_CODEC -> "Encrypt messages with AES-GCM, Morse, or Hex codecs"
        SuperToolId.SPEED_READER_RSVP -> "Single-word RSVP speed reading up to 800 WPM"
    }

    val ALL_TOOLS: List<UnifiedToolEntry> = CORE_FLAGSHIP_ENTRIES + SuperToolId.entries.map { tool ->
        UnifiedToolEntry(
            key = tool.id,
            emoji = tool.emoji,
            titleAr = tool.titleAr,
            subtitleAr = subtitleForSuperToolAr(tool),
            titleEn = tool.titleEn,
            subtitleEn = subtitleForSuperToolEn(tool),
            keywords = "${tool.titleEn} ${tool.titleAr} ${tool.id.replace('_', ' ')}",
            category = tool.category,
            superToolId = tool,
            isAssistantCapability = tool in ASSISTANT_SUPER_TOOL_IDS
        )
    }

    val ASSISTANT_TOOLS: List<UnifiedToolEntry> by lazy {
        ALL_TOOLS.filter { it.isAssistantCapability }
    }

    val UTILITY_TOOLS: List<UnifiedToolEntry> by lazy {
        ALL_TOOLS.filterNot { it.isAssistantCapability }
    }

    // Presentation is separate from legacy Assistant/Utility membership and key order.
    // Filter first; group only the visible results so counts and saved favorites stay consistent.
    fun displaySections(visibleEntries: List<UnifiedToolEntry>): Map<ToolCatalogSection, List<UnifiedToolEntry>> {
        val (core, utilities) = visibleEntries.partition { it.isAssistantCapability }
        return buildMap {
            if (core.isNotEmpty()) put(ToolCatalogSection.PRIVACY_AI, core)
            if (utilities.isNotEmpty()) put(ToolCatalogSection.UTILITIES, utilities)
        }
    }

    fun findByKey(key: String?): UnifiedToolEntry? =
        ALL_TOOLS.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) }

    fun countInCategory(
        category: SuperToolCategory,
        pool: List<UnifiedToolEntry> = ALL_TOOLS
    ): Int = if (category == SuperToolCategory.ALL) pool.size else pool.count { it.category == category }

    fun searchAndFilter(
        query: String,
        category: SuperToolCategory,
        favoriteKeys: Set<String> = emptySet(),
        favoritesOnly: Boolean = false,
        pool: List<UnifiedToolEntry> = ALL_TOOLS
    ): List<UnifiedToolEntry> {
        val terms = RagMath.normalizeMultilingual(query)
            .split(' ').filter(String::isNotEmpty)
        return pool.filter { item ->
            (!favoritesOnly || item.key in favoriteKeys) &&
                (category == SuperToolCategory.ALL || item.category == category) &&
                terms.all(item.searchText::contains)
        }
    }

    fun toggleFavorite(current: List<String>, key: String): List<String> =
        if (key in current) current.filterNot { it == key } else listOf(key) + current

    fun recordRecent(current: List<String>, key: String, maxSize: Int = 8): List<String> =
        (listOf(key) + current.filterNot { it == key }).take(maxSize.coerceIn(1, 20))

    fun encodeKeys(keys: List<String>): String = keys.distinct().joinToString(",")

    fun decodeKeys(raw: String?, fallback: List<String> = emptyList()): List<String> {
        if (raw == null) return fallback
        if (raw.isBlank()) return emptyList()
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }
}
