package com.privagpt.mobile.ui.screens

import com.privagpt.mobile.features.superhub.AssistantCapabilityCatalog
import com.privagpt.mobile.features.superhub.SuperToolId
import com.privagpt.mobile.features.superhub.UnifiedToolCatalog
import org.junit.Assert.*
import org.junit.Test

class AssistantToolOrganizationTest {
    private val hub = AssistantToolOrganization

    @Test fun includesEveryToolAndSpecialAssistantRouteOnce() {
        val expected = (UnifiedToolCatalog.ALL_TOOLS.map { it.key } +
            AssistantCapabilityCatalog.entries.map { it.key }).toSet()
        assertEquals(expected, hub.tools.map { it.key }.toSet())
        assertEquals(expected.size, hub.tools.size)
        assertEquals(AssistantToolSection.entries.toSet(), hub.tools.map(hub::section).toSet())
    }

    @Test fun toolCategoriesAreTaskBasedNotLegacyCoreSplits() {
        fun section(key: String) = hub.section(requireNotNull(hub.find(key)))
        assertEquals(AssistantToolSection.TRANSLATION, section(UnifiedToolCatalog.KEY_CALL_INTERPRETER))
        assertEquals(AssistantToolSection.CALLS, section(AssistantCapabilityCatalog.IN_APP_CALL))
        assertEquals(AssistantToolSection.WRITING, section(SuperToolId.PDF_TOOLKIT.id))
        assertEquals(AssistantToolSection.STUDY, section(SuperToolId.FOCUS_POMODORO.id))
    }

    @Test fun onlyToolsWithExistingSetupExposeAGear() {
        assertEquals(AssistantSetupSection.ENGINE, hub.settingsFor(SuperToolId.VOICE_MEMO.id))
        assertEquals(AssistantSetupSection.KEYBOARD, hub.settingsFor(AssistantCapabilityCatalog.TRANSLATION_KEYBOARD))
        assertEquals(AssistantSetupSection.NOTIFICATIONS, hub.settingsFor(UnifiedToolCatalog.KEY_SMART_NOTIFS))
        assertNull(hub.settingsFor(SuperToolId.GPA_CALCULATOR.id))
        assertNull(hub.settingsFor("unknown_tool"))
    }
}
