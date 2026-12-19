package com.privagpt.mobile.features.superhub

import com.privagpt.mobile.ai.rag.RagMath

internal enum class AssistantCapabilityGroup(val ar: String, val en: String, val icon: String) {
    AI_MEDIA("الكتابة والشاشة والوسائط", "Keyboard, Screen & Media", "✨"),
    AUTOMATION("الأتمتة والوكيل", "Automation & Agent", "🦾"),
    PRIVACY("الخصوصية والأمان", "Privacy & Security", "🔐");

    fun title(arabic: Boolean) = if (arabic) ar else en
}

internal enum class AssistantRequirement(val ar: String, val en: String) {
    LOCAL("على الجهاز", "On device"),
    MODEL("قد يحتاج نموذجًا", "May need a model"),
    PERMISSIONS("صلاحيات حسب الاستخدام", "Permissions as needed"),
    INTERNET("يحتاج إنترنت", "Needs internet"),
    MANUAL("بإجراء منك", "Manual"),
    EXPERIMENTAL("Preview / Experimental", "Preview / Experimental")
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
    const val IN_APP_CALL = UnifiedToolCatalog.KEY_PRIVATE_CALL
    const val TRANSLATION_KEYBOARD = UnifiedToolCatalog.KEY_PRIVA_KEYBOARD

    private val all = UnifiedToolCatalog

    private fun entry(
        key: String,
        group: AssistantCapabilityGroup,
        requirement: AssistantRequirement,
        aliases: Set<String> = emptySet()
    ): AssistantCapability {
        val item = requireNotNull(all.findByKey(key))
        return AssistantCapability(
            key = key,
            group = group,
            requirement = requirement,
            icon = item.emoji,
            titleAr = item.titleAr,
            titleEn = item.titleEn,
            detailAr = item.subtitleAr,
            detailEn = item.subtitleEn,
            keywords = "${item.titleAr} ${item.titleEn} ${item.keywords}",
            legacyAliases = aliases
        )
    }

    val entries = listOf(
        entry(
            key = TRANSLATION_KEYBOARD,
            group = AssistantCapabilityGroup.AI_MEDIA,
            requirement = AssistantRequirement.MODEL,
            aliases = setOf(all.KEY_WRITING_ASSISTANT, all.KEY_SMART_NOTES)
        ),
        entry(
            key = SuperToolId.CIRCLE_TO_SEARCH.id,
            group = AssistantCapabilityGroup.AI_MEDIA,
            requirement = AssistantRequirement.PERMISSIONS,
            aliases = setOf(all.KEY_MAGIC_PORTAL, all.KEY_SCREEN_TRANSLATE)
        ),
        entry(
            key = all.KEY_WHISPER_SRT_STUDIO,
            group = AssistantCapabilityGroup.AI_MEDIA,
            requirement = AssistantRequirement.MODEL
        ),
        entry(
            key = IN_APP_CALL,
            group = AssistantCapabilityGroup.AI_MEDIA,
            requirement = AssistantRequirement.EXPERIMENTAL
        ),
        entry(
            key = all.KEY_OS_AGENT_CONSOLE,
            group = AssistantCapabilityGroup.AUTOMATION,
            requirement = AssistantRequirement.PERMISSIONS,
            aliases = setOf(SuperToolId.MACRO_ROUTINES.id, SuperToolId.TASKS_PLANNER.id)
        ),
        entry(
            key = SuperToolId.WIDGETS_GALLERY.id,
            group = AssistantCapabilityGroup.AUTOMATION,
            requirement = AssistantRequirement.LOCAL
        ),
        entry(
            key = all.KEY_PHOTO_STUDIO,
            group = AssistantCapabilityGroup.PRIVACY,
            requirement = AssistantRequirement.LOCAL,
            aliases = setOf(SuperToolId.IMAGE_COMPRESSOR.id)
        ),
        entry(
            key = SuperToolId.APP_INSPECTOR.id,
            group = AssistantCapabilityGroup.PRIVACY,
            requirement = AssistantRequirement.LOCAL
        )
    )

    fun canonicalKey(key: String): String =
        entries.firstOrNull { key in it.legacyAliases }?.key ?: key

    fun search(query: String): List<AssistantCapability> {
        val terms = RagMath.normalizeMultilingual(query).split(' ').filter(String::isNotBlank)
        return if (terms.isEmpty()) emptyList() else entries.filter { item -> terms.all(item.searchText::contains) }
    }
}
