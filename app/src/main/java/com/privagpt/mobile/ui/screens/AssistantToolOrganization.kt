package com.privagpt.mobile.ui.screens

import com.privagpt.mobile.features.superhub.AssistantCapabilityCatalog
import com.privagpt.mobile.features.superhub.SuperToolCategory
import com.privagpt.mobile.features.superhub.SuperToolId
import com.privagpt.mobile.features.superhub.UnifiedToolCatalog
import com.privagpt.mobile.features.superhub.UnifiedToolEntry

internal enum class AssistantToolSection(val ar: String, val en: String, val emoji: String) {
    TRANSLATION("الترجمات", "Translation", "🌍"),
    CALLS("المكالمات والردود", "Calls & replies", "📞"),
    SPEECH("الصوت والقراءة", "Voice & reading", "🎙️"),
    SCREEN("الشاشة والبحث", "Screen & search", "🔎"),
    WRITING("الكتابة والمستندات", "Writing & documents", "📝"),
    STUDY("الدراسة والتنظيم", "Study & planning", "🎓"),
    MEDIA("الصور والوسائط", "Images & media", "🖼️"),
    AUTOMATION("التحكم والاختصارات", "Actions & shortcuts", "🎛️"),
    FINANCE_TIME("المال والوقت", "Finance & time", "🕒"),
    DEVICE("الجهاز والشبكة", "Device & network", "📱"),
    SECURITY_DEV("الخصوصية وأدوات المطور", "Privacy & developer tools", "🔐")
}

internal enum class AssistantSetupSection(val ar: String, val en: String) {
    ENGINE("النماذج ومحرك الذكاء", "Models & AI engine"),
    PERMISSIONS("الصلاحيات", "Permissions"),
    SHORTCUTS("اختصارات المساعد", "Assistant shortcuts"),
    KEYBOARD("لوحة المفاتيح", "Keyboard"),
    NOTIFICATIONS("الوصول إلى الإشعارات", "Notification access")
}

internal object AssistantToolOrganization {
    private val core = UnifiedToolCatalog

    val tools: List<UnifiedToolEntry> = core.ALL_TOOLS + AssistantCapabilityCatalog.entries
        .filter { core.findByKey(it.key) == null }
        .map {
            UnifiedToolEntry(
                key = it.key,
                emoji = it.icon,
                titleAr = it.titleAr,
                subtitleAr = it.detailAr,
                titleEn = it.titleEn,
                subtitleEn = it.detailEn,
                keywords = it.keywords,
                category = SuperToolCategory.ASSISTANT_AUTOMATION,
                isAssistantCapability = true
            )
        }

    private val byKey = tools.associateBy(UnifiedToolEntry::key)

    fun find(key: String?): UnifiedToolEntry? = byKey[key]

    fun section(entry: UnifiedToolEntry): AssistantToolSection = when (entry.key) {
        core.KEY_LIVE_SUBTITLES, core.KEY_SCREEN_TRANSLATE, core.KEY_CALL_INTERPRETER,
        AssistantCapabilityCatalog.TRANSLATION_KEYBOARD -> AssistantToolSection.TRANSLATION
        core.KEY_AUTO_REPLY, AssistantCapabilityCatalog.IN_APP_CALL, SuperToolId.DIRECT_CHAT.id ->
            AssistantToolSection.CALLS
        AssistantCapabilityCatalog.VOICE, SuperToolId.VOICE_MEMO.id, SuperToolId.AUDIO_READER.id ->
            AssistantToolSection.SPEECH
        core.KEY_MAGIC_PORTAL, core.KEY_WEB_SEARCH, SuperToolId.CIRCLE_TO_SEARCH.id ->
            AssistantToolSection.SCREEN
        core.KEY_SMART_NOTES, core.KEY_WRITING_ASSISTANT -> AssistantToolSection.WRITING
        SuperToolId.NETWORK_DIAG.id, SuperToolId.BATTERY_LAB.id, SuperToolId.SENSOR_TOOLBOX.id ->
            AssistantToolSection.DEVICE
        else -> when (entry.category) {
            SuperToolCategory.FILES_DOCS -> AssistantToolSection.WRITING
            SuperToolCategory.MEDIA_AUDIO -> AssistantToolSection.MEDIA
            SuperToolCategory.STUDY_TASKS -> AssistantToolSection.STUDY
            SuperToolCategory.FINANCE_TIME -> AssistantToolSection.FINANCE_TIME
            SuperToolCategory.SECURITY_DEV -> AssistantToolSection.SECURITY_DEV
            else -> AssistantToolSection.AUTOMATION
        }
    }

    fun settingsFor(key: String): AssistantSetupSection? = when (key) {
        core.KEY_LIVE_SUBTITLES, core.KEY_CALL_INTERPRETER, core.KEY_SCREEN_TRANSLATE,
        core.KEY_SMART_NOTES, core.KEY_WRITING_ASSISTANT, core.KEY_WEB_SEARCH,
        SuperToolId.VOICE_MEMO.id, SuperToolId.STUDY_FLASHCARDS.id -> AssistantSetupSection.ENGINE
        core.KEY_FLOATING_ASSISTANT, AssistantCapabilityCatalog.VOICE, SuperToolId.CIRCLE_TO_SEARCH.id ->
            AssistantSetupSection.PERMISSIONS
        core.KEY_OS_AGENT_CONSOLE, SuperToolId.ASSISTANT_SHORTCUTS.id -> AssistantSetupSection.SHORTCUTS
        AssistantCapabilityCatalog.TRANSLATION_KEYBOARD -> AssistantSetupSection.KEYBOARD
        core.KEY_SMART_NOTIFS -> AssistantSetupSection.NOTIFICATIONS
        else -> null
    }
}
