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
    APP_INSPECTOR("app_inspector", "🔍", "فاحص صلاحيات التطبيقات", "App Privacy Inspector", SuperToolCategory.SECURITY_DEV),
    NETWORK_DIAG("network_diag", "🌐", "فحص السرعة والـ Ping والـ DNS", "Network & AI Ping Diag", SuperToolCategory.SECURITY_DEV),
    DIRECT_CHAT("direct_chat", "💬", "مراسلة واتساب/تيليجرام بدون حفظ", "Direct WhatsApp & TG", SuperToolCategory.SCREEN_CALLS),
    AUDIO_READER("audio_reader", "📖", "قارئ المقالات والكتب الصوتي", "Bilingual Audio Reader", SuperToolCategory.MEDIA_AUDIO),
    DEV_SWISS_KNIFE("dev_swiss_knife", "💻", "أدوات المطورين (JSON/JWT/Hash)", "Developer Swiss-Knife", SuperToolCategory.SECURITY_DEV),
    ENCRYPTED_VAULT("encrypted_vault", "🔐", "الخزنة السرية المشفرة بالعتاد", "Hardware Encrypted Vault", SuperToolCategory.SECURITY_DEV),

    // Additional Utility Tools
    TASKS_PLANNER("tasks_planner", "📋", "مدير المهام ومصفوفة الأولويات", "Smart Tasks & Eisenhower Matrix", SuperToolCategory.STUDY_TASKS),
    IMAGE_COMPRESSOR("image_compressor", "🗜️", "ضاغط ومصغّر حجم الصور بالـ KB", "Target-KB Image Compressor", SuperToolCategory.MEDIA_AUDIO),
    DOC_DIFF_CLEANER("doc_diff_cleaner", "🔀", "مقارن النصوص ومنظف المستندات", "Text Diff & Smart Formatter", SuperToolCategory.FILES_DOCS),
    MARKDOWN_STUDIO("markdown_studio", "✍️", "استوديو Markdown وتصدير HTML/PDF", "Markdown Preview & Exporter", SuperToolCategory.FILES_DOCS),
    ZIP_ARCHIVER("zip_archiver", "📦", "ضغط وفحص ملفات ZIP بأمان", "Native ZIP Archiver & Viewer", SuperToolCategory.FILES_DOCS),
    API_HTTP_TESTER("api_http_tester", "🚀", "مختبر طلبات الـ API ومحوّل cURL", "REST HTTP Client & cURL Lab", SuperToolCategory.SECURITY_DEV),
    PASSWORD_AUDITOR("password_auditor", "🔑", "فاحص قوة كلمات السر والعبارات", "Entropy Password & Passphrase Lab", SuperToolCategory.SECURITY_DEV),
    CLIPBOARD_SANITIZER("clipboard_sanitizer", "🧹", "منظف روابط التتبع وإخفاء البيانات", "URL Tracker & PII Sanitizer", SuperToolCategory.SECURITY_DEV),
    TEXT_CYPHER_CODEC("text_cypher_codec", "🕵️", "تشفير الرسائل السري AES-256 ومورس", "AES-GCM Text Lock & Codec", SuperToolCategory.SECURITY_DEV);

    companion object {
        fun fromId(raw: String?): SuperToolId? =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) }
    }
}
