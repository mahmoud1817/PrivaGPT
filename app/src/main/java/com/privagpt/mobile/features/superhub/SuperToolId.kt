package com.privagpt.mobile.features.superhub

/** Clear, self-explanatory bilingual categories covering all built-in + 39 standalone tools. */
enum class SuperToolCategory(val labelAr: String, val labelEn: String) {
    ALL("الكل", "All"),
    ASSISTANT_AUTOMATION("المساعد والأتمتة", "Assistant & Automation"),
    SCREEN_CALLS("الشاشة والمكالمات", "Screen & Calls"),
    FILES_DOCS("الملفات والكتابة", "Files & Writing"),
    MEDIA_AUDIO("الصوت والصور", "Media & Audio"),
    STUDY_TASKS("الدراسة والمهام", "Study & Tasks"),
    FINANCE_TIME("المال والوقت", "Finance & Time"),
    SECURITY_DEV("الأمان والمطورين", "Security & Dev");

    val label: String
        get() = labelAr

    fun label(isArabic: Boolean): String = if (isArabic) labelAr else labelEn
}

/**
 * Canonical identifiers for all 39 standalone Super Tools (#2..#20 and #21..#40)
 * shared across [UnifiedToolCatalog], [SuperToolsHubScreen], [SuperToolActivity], Home Widgets, and Quick Tiles.
 */
enum class SuperToolId(
    val id: String,
    val emoji: String,
    val titleAr: String,
    val titleEn: String,
    val category: SuperToolCategory
) {
    // Existing Core Standalone Expansion (#2..#20)
    ASSISTANT_SHORTCUTS("assistant_shortcuts", "🎛️", "بديل المساعد واختصارات الأزرار", "Assistant & Key Shortcuts", SuperToolCategory.ASSISTANT_AUTOMATION),
    CIRCLE_TO_SEARCH("circle_to_search", "⭕", "دائرة البحث الذكي", "Circle to Search", SuperToolCategory.SCREEN_CALLS),
    WIDGETS_GALLERY("widgets_gallery", "🧩", "الأدوات المصغّرة للشاشة الرئيسية", "Home Widgets Gallery", SuperToolCategory.ASSISTANT_AUTOMATION),
    MACRO_ROUTINES("macro_routines", "⚙️", "أتمتة المهام والروتين اليومي", "1-Tap Automation Macros", SuperToolCategory.ASSISTANT_AUTOMATION),
    QR_STUDIO("qr_studio", "📱", "استوديو رموز QR والواي فاي", "QR & Wi-Fi Studio", SuperToolCategory.FILES_DOCS),
    CLIPBOARD_VAULT("clipboard_vault", "📋", "حافظة النصوص والمثبتات", "Smart Clipboard Vault", SuperToolCategory.FILES_DOCS),
    VOICE_MEMO("voice_memo", "🎙️", "مسجل المحاضرات والملخص الصوتي", "Voice Memo & Summary", SuperToolCategory.MEDIA_AUDIO),
    PDF_TOOLKIT("pdf_toolkit", "📑", "محول وقارئ ملفات PDF", "Native PDF Toolkit", SuperToolCategory.FILES_DOCS),
    SCAM_SHIELD("scam_shield", "🛡️", "كاشف الاحتيال والروابط الخبيثة", "Scam & Link Shield", SuperToolCategory.SECURITY_DEV),
    EXPENSE_TRACKER("expense_tracker", "💳", "متتبع المصاريف وتقسيم الفواتير", "Expense & Split Bill", SuperToolCategory.FINANCE_TIME),
    SMART_CONVERTER("smart_converter", "💱", "المحول الذكي والعملات والضرائب", "Instant Smart Converter", SuperToolCategory.FINANCE_TIME),
    STUDY_FLASHCARDS("study_flashcards", "🎓", "البطاقات والاختبارات من ملفاتي", "AI Flashcards & Quiz", SuperToolCategory.STUDY_TASKS),
    APP_INSPECTOR("app_inspector", "🔍", "فاحص صلاحيات التطبيقات", "App Privacy Inspector", SuperToolCategory.SECURITY_DEV),
    NETWORK_DIAG("network_diag", "🌐", "فحص السرعة والـ Ping والـ DNS", "Network & AI Ping Diag", SuperToolCategory.SECURITY_DEV),
    FOCUS_POMODORO("focus_pomodoro", "🎧", "مؤقت التركيز وأصوات المذاكرة", "Focus Timer & Sounds", SuperToolCategory.STUDY_TASKS),
    DIRECT_CHAT("direct_chat", "💬", "مراسلة واتساب/تيليجرام بدون حفظ", "Direct WhatsApp & TG", SuperToolCategory.SCREEN_CALLS),
    AUDIO_READER("audio_reader", "📖", "قارئ المقالات والكتب الصوتي", "Bilingual Audio Reader", SuperToolCategory.MEDIA_AUDIO),
    DEV_SWISS_KNIFE("dev_swiss_knife", "💻", "أدوات المطورين (JSON/JWT/Hash)", "Developer Swiss-Knife", SuperToolCategory.SECURITY_DEV),
    ENCRYPTED_VAULT("encrypted_vault", "🔐", "الخزنة السرية المشفرة بالعتاد", "Hardware Encrypted Vault", SuperToolCategory.SECURITY_DEV),

    // New 20 Essential Practical Features (#21..#40)
    TASKS_PLANNER("tasks_planner", "📋", "مدير المهام ومصفوفة الأولويات", "Smart Tasks & Eisenhower Matrix", SuperToolCategory.STUDY_TASKS),
    HABIT_TRACKER("habit_tracker", "🔥", "متتبع العادات والسلسلة اليومية", "Habit & Daily Streak Tracker", SuperToolCategory.STUDY_TASKS),
    SCIENTIFIC_SOLVER("scientific_solver", "🧮", "الآلة العلمية وحلّال المعادلات", "Scientific & Equation Solver", SuperToolCategory.STUDY_TASKS),
    GPA_CALCULATOR("gpa_calculator", "🎯", "حاسبة المعدل التراكمي والدرجات", "GPA & Target Grade Calc", SuperToolCategory.STUDY_TASKS),
    LOAN_ZAKAT_CALC("loan_zakat_calc", "🏦", "حاسبة الأقساط والادخار والزكاة", "Loan, Savings & Zakat Calc", SuperToolCategory.FINANCE_TIME),
    PRAYER_HIJRI("prayer_hijri", "🕌", "مواقيت الصلاة والقبلة والهجري", "Offline Prayer, Qibla & Hijri", SuperToolCategory.FINANCE_TIME),
    WORLD_CLOCK("world_clock", "🕰️", "الساعة العالمية ومخطط الاجتماعات", "World Clock & Meeting Planner", SuperToolCategory.FINANCE_TIME),
    IMAGE_COMPRESSOR("image_compressor", "🗜️", "ضاغط ومصغّر حجم الصور بالـ KB", "Target-KB Image Compressor", SuperToolCategory.MEDIA_AUDIO),
    COLOR_STUDIO("color_studio", "🎨", "مستخرج الألوان وفاحص التباين WCAG", "Color Palette & Contrast Lab", SuperToolCategory.MEDIA_AUDIO),
    DOC_DIFF_CLEANER("doc_diff_cleaner", "🔀", "مقارن النصوص ومنظف المستندات", "Text Diff & Smart Formatter", SuperToolCategory.FILES_DOCS),
    MARKDOWN_STUDIO("markdown_studio", "✍️", "استوديو Markdown وتصدير HTML/PDF", "Markdown Preview & Exporter", SuperToolCategory.FILES_DOCS),
    ZIP_ARCHIVER("zip_archiver", "📦", "ضغط وفحص ملفات ZIP بأمان", "Native ZIP Archiver & Viewer", SuperToolCategory.FILES_DOCS),
    BATTERY_LAB("battery_lab", "🔋", "مختبر البطارية وقدرة الشحن بالواط", "Live Battery Wattage & Health", SuperToolCategory.SECURITY_DEV),
    SENSOR_TOOLBOX("sensor_toolbox", "🧭", "البوصلة وميزان الماء والحساسات", "Compass, Level & Sensor Lab", SuperToolCategory.SECURITY_DEV),
    SOUND_DECIBEL_METER("sound_decibel_meter", "📊", "مقياس الضوضاء dB ومولّد الترددات", "Decibel Meter & Tone/Water Eject", SuperToolCategory.MEDIA_AUDIO),
    API_HTTP_TESTER("api_http_tester", "🚀", "مختبر طلبات الـ API ومحوّل cURL", "REST HTTP Client & cURL Lab", SuperToolCategory.SECURITY_DEV),
    PASSWORD_AUDITOR("password_auditor", "🔑", "فاحص قوة كلمات السر والعبارات", "Entropy Password & Passphrase Lab", SuperToolCategory.SECURITY_DEV),
    CLIPBOARD_SANITIZER("clipboard_sanitizer", "🧹", "منظف روابط التتبع وإخفاء البيانات", "URL Tracker & PII Sanitizer", SuperToolCategory.SECURITY_DEV),
    TEXT_CYPHER_CODEC("text_cypher_codec", "🕵️", "تشفير الرسائل السري AES-256 ومورس", "AES-GCM Text Lock & Codec", SuperToolCategory.SECURITY_DEV),
    SPEED_READER_RSVP("speed_reader_rsvp", "⚡", "القارئ البصري السريع (RSVP)", "RSVP Speed Reader (800 WPM)", SuperToolCategory.STUDY_TASKS);

    companion object {
        fun fromId(raw: String?): SuperToolId? =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) }
    }
}
