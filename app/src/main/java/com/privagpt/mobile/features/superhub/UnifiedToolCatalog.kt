package com.privagpt.mobile.features.superhub

import com.privagpt.mobile.ai.rag.RagMath

/**
 * Focused Developer Preview catalog exposing the 8 core consolidated modules
 * of the Privacy-First AI Assistant Hub across 3 clean categories.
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
    val isAssistantCapability: Boolean = false,
    val previewBadge: String? = null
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
    UTILITIES("أدوات الخصوصية والنظام", "Privacy & System Tools")
}

object UnifiedToolCatalog {

    // Active consolidated keys (8 core Developer Preview modules)
    const val KEY_PRIVA_KEYBOARD = "translation_keyboard_settings"
    const val KEY_WHISPER_SRT_STUDIO = "flagship_live_subtitles"
    const val KEY_PRIVATE_CALL = "in_app_voice_call"
    const val KEY_OS_AGENT_CONSOLE = "flagship_os_agent_console"
    const val KEY_PHOTO_STUDIO = "flagship_photo_studio"

    // Legacy key constants kept for compile-time compatibility with internal routes/tests
    const val KEY_FLOATING_ASSISTANT = "floating_assistant_popup"
    const val KEY_LIVE_SUBTITLES = KEY_WHISPER_SRT_STUDIO
    const val KEY_CALL_INTERPRETER = "flagship_call_interpreter"
    const val KEY_SCREEN_TRANSLATE = "flagship_screen_translate"
    const val KEY_MAGIC_PORTAL = "flagship_magic_portal"
    const val KEY_AUTO_REPLY = "flagship_auto_reply"
    const val KEY_SMART_NOTIFS = "flagship_smart_notifications"
    const val KEY_WEB_SEARCH = "flagship_web_search"
    const val KEY_SMART_NOTES = "flagship_smart_notes"
    const val KEY_WRITING_ASSISTANT = "flagship_writing_assistant"

    val DEFAULT_FAVORITE_KEYS = listOf(
        KEY_PRIVA_KEYBOARD,
        SuperToolId.CIRCLE_TO_SEARCH.id,
        KEY_WHISPER_SRT_STUDIO,
        KEY_OS_AGENT_CONSOLE
    )

    val DEFAULT_ASSISTANT_FAVORITE_KEYS = listOf(
        KEY_PRIVA_KEYBOARD,
        SuperToolId.CIRCLE_TO_SEARCH.id,
        KEY_WHISPER_SRT_STUDIO,
        KEY_OS_AGENT_CONSOLE
    )

    val ALL_TOOLS: List<UnifiedToolEntry> = listOf(
        // 1) Priva Keyboard
        UnifiedToolEntry(
            key = KEY_PRIVA_KEYBOARD,
            emoji = "⌨️",
            titleAr = "لوحة المفاتيح الذكية (Priva Keyboard)",
            subtitleAr = "كتابة عربية وإنجليزية مع ترجمة، إعادة صياغة، وتلخيص مباشر في أي تطبيق",
            titleEn = "Priva Keyboard",
            subtitleEn = "Direct AR/EN typing with inline AI Translate, Rewrite & Summarize",
            keywords = "keyboard ime translate rewrite summarize لوحة مفاتيح ترجمة إعادة صياغة تلخيص كتابة",
            category = SuperToolCategory.SCREEN_CALLS,
            isAssistantCapability = true
        ),
        // 2) Circle Search & Smart Portal
        UnifiedToolEntry(
            key = SuperToolId.CIRCLE_TO_SEARCH.id,
            emoji = "⭕",
            titleAr = "دائرة البحث والبوابة الذكية",
            subtitleAr = "تحديد بصري فوق الشاشة + البوابة الذكية وشريط التحديد العائم (Floating Tooltip)",
            titleEn = "Circle Search & Smart Portal",
            subtitleEn = "On-screen lasso search combined with Smart Portal and instant Floating Tooltip",
            keywords = "circle search smart portal magic portal tooltip floating overlay دائرة البحث البوابة الذكية شريط عائم",
            category = SuperToolCategory.SCREEN_CALLS,
            superToolId = SuperToolId.CIRCLE_TO_SEARCH,
            isAssistantCapability = true
        ),
        // 3) Whisper SRT Studio
        UnifiedToolEntry(
            key = KEY_WHISPER_SRT_STUDIO,
            emoji = "🎬",
            titleAr = "استوديو ترجمة الملفات (Whisper SRT)",
            subtitleAr = "تفريغ الصوت والفيديو محلياً بـ Whisper وتوليد وترجمة ملفات SRT عبر المحلي أو API",
            titleEn = "Whisper SRT Studio",
            subtitleEn = "Offline Whisper audio/video transcription with clean SRT export and Local/API translation",
            keywords = "whisper srt studio subtitles transcribe video audio استوديو ترجمة ملفات تفريغ صوت فيديو",
            category = SuperToolCategory.MEDIA_AUDIO,
            isAssistantCapability = true
        ),
        // 4) Private Call — Preview
        UnifiedToolEntry(
            key = KEY_PRIVATE_CALL,
            emoji = "☎️",
            titleAr = "المكالمة الخاصة — معاينة (Private Call)",
            subtitleAr = "مكالمة صوتية فردية مباشرة بين نسختين عبر WSS بدون خوادم طرف ثالث",
            titleEn = "Private Call — Preview",
            subtitleEn = "Direct peer-to-peer call between two app installs over WSS",
            keywords = "private call webrtc wss voice preview experimental مكالمة خاصة اتصال معاينة تجريبي",
            category = SuperToolCategory.SCREEN_CALLS,
            isAssistantCapability = true,
            previewBadge = "Preview / Experimental"
        ),
        // 5) Tasker & AI Agent
        UnifiedToolEntry(
            key = KEY_OS_AGENT_CONSOLE,
            emoji = "🦾",
            titleAr = "الوكيل والتاسكر (Tasker & AI Agent)",
            subtitleAr = "سلاسل مهام متعددة الخطوات، روتين بضغطة واحدة، وجدولة الأتمتة",
            titleEn = "Tasker & AI Agent",
            subtitleEn = "Multi-step AI agent chains, one-tap routines, and automation scheduling",
            keywords = "tasker agent automation workflow routine schedule وكيل تاسكر أتمتة مهام جدولة",
            category = SuperToolCategory.ASSISTANT_AUTOMATION,
            isAssistantCapability = true
        ),
        // 6) Privacy Photo & Blur Studio
        UnifiedToolEntry(
            key = KEY_PHOTO_STUDIO,
            emoji = "🖼️",
            titleAr = "استوديو الخصوصية للصور",
            subtitleAr = "طمس البيانات الحساسة باللمس ومعالجة وضغط الصور وحذف EXIF محلياً بالكامل",
            titleEn = "Privacy Photo & Blur Studio",
            subtitleEn = "Local touch pixelation/blur, target-KB compression, and EXIF stripping on device",
            keywords = "privacy photo blur redact pixelate compress exif استوديو الخصوصية صور طمس ضغط",
            category = SuperToolCategory.MEDIA_AUDIO,
            isAssistantCapability = false
        ),
        // 7) Permission Inspector
        UnifiedToolEntry(
            key = SuperToolId.APP_INSPECTOR.id,
            emoji = "🔍",
            titleAr = "فاحص الصلاحيات (Permission Inspector)",
            subtitleAr = "مراجعة الصلاحيات الممنوحة فعلياً (GRANTED) وتقييم خطورة التطبيقات بدقة",
            titleEn = "Permission Inspector",
            subtitleEn = "Audit actually granted runtime permissions and calibrated privacy risk",
            keywords = "permission inspector privacy audit granted apps فاحص الصلاحيات خصوصية تطبيقات أذونات",
            category = SuperToolCategory.SECURITY_DEV,
            superToolId = SuperToolId.APP_INSPECTOR,
            isAssistantCapability = false
        ),
        // 8) Smart Widgets & Hardware/Home Shortcuts
        UnifiedToolEntry(
            key = SuperToolId.WIDGETS_GALLERY.id,
            emoji = "🧩",
            titleAr = "الويدجيتس والاختصارات (Smart Widgets)",
            subtitleAr = "اختصارات أزرار الهاردوير وتشغيل المساعد + تثبيت الويدجيتس واختصارات الشاشة الرئيسية",
            titleEn = "Smart Widgets & Shortcuts",
            subtitleEn = "Hardware button & Assistant triggers plus home-screen widgets and shortcuts",
            keywords = "widgets shortcuts launcher home pin hardware volume assistant trigger macros ويدجيتس اختصارات الشاشة الرئيسية أزرار الهاردوير الصوت المساعد",
            category = SuperToolCategory.ASSISTANT_AUTOMATION,
            superToolId = SuperToolId.WIDGETS_GALLERY,
            isAssistantCapability = false
        )
    )

    val ASSISTANT_TOOLS: List<UnifiedToolEntry> by lazy {
        ALL_TOOLS.filter { it.isAssistantCapability }
    }

    val UTILITY_TOOLS: List<UnifiedToolEntry> by lazy {
        ALL_TOOLS.filterNot { it.isAssistantCapability }
    }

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
