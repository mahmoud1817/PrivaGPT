package com.privagpt.mobile.ui.screens

import com.privagpt.mobile.features.superhub.AssistantCapabilityCatalog
import com.privagpt.mobile.features.superhub.SuperToolId
import com.privagpt.mobile.features.superhub.UnifiedToolCatalog
import com.privagpt.mobile.features.superhub.UnifiedToolEntry

internal enum class AssistantToolSection(val ar: String, val en: String, val emoji: String) {
    AI_MEDIA("الكتابة والشاشة والوسائط", "Keyboard, Screen & Media", "✨"),
    AUTOMATION("الأتمتة والوكيل", "Automation & Agent", "🦾"),
    PRIVACY("الخصوصية والأمان", "Privacy & Security", "🔐")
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

    val tools: List<UnifiedToolEntry> = core.ALL_TOOLS

    private val byKey = tools.associateBy(UnifiedToolEntry::key)

    fun find(key: String?): UnifiedToolEntry? = byKey[key]

    fun section(entry: UnifiedToolEntry): AssistantToolSection = when (entry.key) {
        AssistantCapabilityCatalog.TRANSLATION_KEYBOARD,
        SuperToolId.CIRCLE_TO_SEARCH.id,
        core.KEY_WHISPER_SRT_STUDIO,
        AssistantCapabilityCatalog.IN_APP_CALL -> AssistantToolSection.AI_MEDIA
        core.KEY_OS_AGENT_CONSOLE,
        SuperToolId.WIDGETS_GALLERY.id -> AssistantToolSection.AUTOMATION
        core.KEY_PHOTO_STUDIO,
        SuperToolId.APP_INSPECTOR.id -> AssistantToolSection.PRIVACY
        else -> AssistantToolSection.AUTOMATION
    }

    fun settingsFor(key: String): AssistantSetupSection? = when (key) {
        core.KEY_WHISPER_SRT_STUDIO -> AssistantSetupSection.ENGINE
        SuperToolId.CIRCLE_TO_SEARCH.id -> AssistantSetupSection.PERMISSIONS
        core.KEY_OS_AGENT_CONSOLE -> AssistantSetupSection.SHORTCUTS
        AssistantCapabilityCatalog.TRANSLATION_KEYBOARD -> AssistantSetupSection.KEYBOARD
        else -> null
    }
}
