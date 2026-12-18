package com.privagpt.mobile.features.superhub

import com.privagpt.mobile.ai.rag.RagMath

internal enum class AssistantCapabilityGroup(val ar: String, val en: String, val icon: String) {
    TRANSLATION("الترجمات", "Translations", "🌍"),
    CALLS("المكالمات والردود", "Calls & replies", "📞"),
    VOICE("الصوت والقراءة", "Voice & reading", "🎙️"),
    SCREEN("الشاشة والبحث", "Screen & search", "🔎"),
    AUTOMATION("التحكم والاختصارات", "Actions & shortcuts", "🎛️"),
    STUDY("الكتابة والمذاكرة", "Writing & study", "📝");

    fun title(arabic: Boolean) = if (arabic) ar else en
}

internal enum class AssistantRequirement(val ar: String, val en: String) {
    LOCAL("على الجهاز", "On device"),
    MODEL("قد يحتاج نموذجًا", "May need a model"),
    PERMISSIONS("صلاحيات حسب الاستخدام", "Permissions as needed"),
    INTERNET("يحتاج إنترنت", "Needs internet"),
    MANUAL("بإجراء منك", "Manual"),
    EXPERIMENTAL("تجريبي", "Experimental")
}

internal data class AssistantCapability(
    val key: String,
    val group: AssistantCapabilityGroup,
    val requirement: AssistantRequirement,
    val icon: String,
    val titleAr: String,
    val titleEn: String,
    val detailAr: String,
    val detailEn: String,
    val keywords: String,
    val legacyAliases: Set<String> = emptySet()
) {
    fun title(arabic: Boolean) = if (arabic) titleAr else titleEn
    fun detail(arabic: Boolean) = if (arabic) detailAr else detailEn
    val searchText by lazy {
        RagMath.normalizeMultilingual("$titleAr $titleEn $detailAr $detailEn $keywords ${group.ar} ${group.en} $key ${legacyAliases.joinToString(" ")}")
    }
}

internal object AssistantCapabilityCatalog {
    const val VOICE = "visible_voice_assistant"
    const val IN_APP_CALL = "in_app_voice_call"
    const val TRANSLATION_KEYBOARD = "translation_keyboard_settings"

    private val all = UnifiedToolCatalog
    private val translation = AssistantCapabilityGroup.TRANSLATION
    private val calls = AssistantCapabilityGroup.CALLS
    private val voice = AssistantCapabilityGroup.VOICE
    private val screen = AssistantCapabilityGroup.SCREEN
    private val automation = AssistantCapabilityGroup.AUTOMATION
    private val study = AssistantCapabilityGroup.STUDY

    private fun entry(key: String, group: AssistantCapabilityGroup, requirement: AssistantRequirement,
                      ar: String, en: String, detailAr: String, detailEn: String, aliases: Set<String> = emptySet()): AssistantCapability {
        val item = requireNotNull(all.findByKey(key))
        return AssistantCapability(key, group, requirement, item.emoji, ar, en, detailAr, detailEn,
            "${item.titleAr} ${item.titleEn} ${item.keywords}", aliases)
    }

    val entries = listOf(
        entry(all.KEY_SCREEN_TRANSLATE, translation, AssistantRequirement.PERMISSIONS,
            "ترجمة الشاشة", "Screen translation", "نص الشاشة: محلي أو Cloud API أو Google Translate.", "Screen text via local model, Cloud API, or Google Translate."),
        entry(all.KEY_LIVE_SUBTITLES, translation, AssistantRequirement.MODEL,
            "ترجمة الفيديو والصوت", "Media & mic subtitles", "التقاط الصوت المتاح أو تصدير ترجمة لملف؛ بعض التطبيقات تمنع التقاط الصوت.", "Caption capturable audio or export subtitles from a file; some apps block audio capture."),
        entry(all.KEY_CALL_INTERPRETER, translation, AssistantRequirement.MODEL,
            "مترجم المحادثة بالتناوب", "Turn-by-turn interpreter", "طرف يتكلم في كل مرة، أو اكتب وانطق. لا يلتقط خط المكالمة.", "Take turns speaking, or type and speak. Does not capture call audio."),
        AssistantCapability(TRANSLATION_KEYBOARD, translation, AssistantRequirement.MODEL, "⌨️",
            "لوحة مفاتيح PrivaGPT", "PrivaGPT keyboard", "كتابة مباشرة بالعربية والإنجليزية، وترجمة محلية اختيارية.", "Direct Arabic and English typing with optional on-device translation.", "ime keyboard كتابة واتساب محلي"),
        AssistantCapability(IN_APP_CALL, calls, AssistantRequirement.EXPERIMENTAL, "☎️",
            "مكالمة داخل PrivaGPT", "PrivaGPT voice call", "مكالمة فردية بين نسختين من التطبيق. تحتاج خادم WSS. بلا ترجمة مباشرة.", "One-to-one calls between two app installs. Requires WSS signaling. No live translation.", "webrtc voice call اتصال"),
        entry(all.KEY_AUTO_REPLY, calls, AssistantRequirement.MANUAL,
            "ردود جاهزة ومساعد المكالمة", "Reply drafts & call companion", "اقتراحات للنسخ، وكتابة أو نطق من السماعة. لا يرسل أو يسجّل المكالمات تلقائيًا.", "Copyable drafts and a typed/speaker companion. Does not automatically send or record calls."),
        AssistantCapability(VOICE, voice, AssistantRequirement.PERMISSIONS, "🎙️",
            "المساعد الصوتي", "Voice assistant", "اسأل بصوتك بدل الكتابة: اطرح سؤالًا واحدًا أو تابع في نافذة عائمة فوق التطبيقات.", "Ask by voice instead of typing: ask one question or keep talking in a floating window over other apps.", "voice microphone live ask question صوت مايك سؤال"),
        entry(SuperToolId.VOICE_MEMO.id, voice, AssistantRequirement.MODEL,
            "مسجل المحاضرات", "Voice recorder", "يتطلب التسجيل إذن الميكروفون. للتفريغ والتلخيص إعداد منفصل.", "Recording needs mic access; transcription and summaries need separate setup."),
        entry(SuperToolId.AUDIO_READER.id, voice, AssistantRequirement.LOCAL,
            "قارئ النصوص بصوت", "Read text aloud", "يعتمد على الأصوات المثبتة في أندرويد.", "Uses Android’s installed text-to-speech voices."),
        entry(SuperToolId.CIRCLE_TO_SEARCH.id, screen, AssistantRequirement.PERMISSIONS,
            "دائرة البحث", "Circle to Search", "ارسم أولًا ثم اختَر بحثًا أو سؤالًا عن التحديد.", "Draw first, then search or ask about the selection."),
        entry(all.KEY_WEB_SEARCH, screen, AssistantRequirement.INTERNET,
            "بحث الويب والتلخيص", "Web search & summary", "البحث يحتاج إنترنت؛ التلخيص يحتاج نموذجًا معدًّا.", "Search needs internet; summarizing uses a configured model."),
        entry(all.KEY_MAGIC_PORTAL, screen, AssistantRequirement.MANUAL,
            "البوابة الذكية", "Smart Portal", "حدّد نصًا أو شاركه إلى Smart Portal لفتح نافذة إجراءات صغيرة.", "Select or share text to Smart Portal to open a small actions panel."),
        entry(all.KEY_FLOATING_ASSISTANT, automation, AssistantRequirement.PERMISSIONS,
            "زر المساعد العائم", "Floating assistant button", "أظهر أو أوقف اختصار المساعد فوق التطبيقات.", "Show or stop the assistant shortcut over other apps."),
        entry(all.KEY_OS_AGENT_CONSOLE, automation, AssistantRequirement.EXPERIMENTAL,
            "التحكم في الجهاز", "Device actions", "يعتمد على الأداة والنموذج والصلاحيات. الإجراءات الحساسة تحتاج تأكيدك.", "Availability depends on tool, model and permissions. Sensitive actions require confirmation."),
        entry(SuperToolId.ASSISTANT_SHORTCUTS.id, automation, AssistantRequirement.PERMISSIONS,
            "اختصارات المساعد", "Assistant shortcuts", "اضبط المساعد الافتراضي والاستدعاء حسب ما يدعمه جهازك.", "Configure the default assistant and device-supported triggers."),
        entry(SuperToolId.WIDGETS_GALLERY.id, automation, AssistantRequirement.LOCAL,
            "الأدوات المصغّرة للشاشة الرئيسية", "Home widgets", "تثبيت اختصارات على الشاشة إذا كان المشغّل يدعمها.", "Pin home-screen widgets when supported by your launcher."),
        entry(SuperToolId.MACRO_ROUTINES.id, automation, AssistantRequirement.EXPERIMENTAL,
            "الروتين والمهام", "Routines & tasks", "سلاسل إجراءات؛ دعم كل خطوة وتوقيتها حسب أندرويد.", "Sequences of actions; step availability and timing depend on Android."),
        entry(all.KEY_SMART_NOTIFS, automation, AssistantRequirement.PERMISSIONS,
            "ملخص الإشعارات", "Notification digest", "تفعيل الوصول للإشعارات اختياري؛ التلخيص يحتاج إعداد النموذج.", "Notification access is optional; model summaries require setup."),
        entry(all.KEY_SMART_NOTES, study, AssistantRequirement.MODEL,
            "الملاحظات ومساعد الكتابة", "Notes & writing assistant", "واجهة واحدة للملاحظات، التلخيص والصياغة.", "One workspace for notes, summarizing, and rewriting.",
            aliases = setOf(all.KEY_WRITING_ASSISTANT)),
        entry(SuperToolId.STUDY_FLASHCARDS.id, study, AssistantRequirement.MODEL,
            "البطاقات والاختبارات", "Flashcards & quizzes", "حوّل المادة التي تختارها إلى بطاقات وأسئلة.", "Turn your chosen source material into cards and quizzes.")
    )

    fun canonicalKey(key: String): String =
        entries.firstOrNull { key in it.legacyAliases }?.key ?: key

    fun search(query: String): List<AssistantCapability> {
        val terms = RagMath.normalizeMultilingual(query).split(' ').filter(String::isNotBlank)
        return if (terms.isEmpty()) emptyList() else entries.filter { item -> terms.all(item.searchText::contains) }
    }
}
