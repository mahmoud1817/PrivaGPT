package com.privagpt.mobile.ui.screens

import com.privagpt.mobile.features.superhub.AssistantCapabilityCatalog
import com.privagpt.mobile.features.superhub.SuperToolId
import com.privagpt.mobile.features.superhub.UnifiedToolCatalog
import org.junit.Assert.*
import org.junit.Test

class AssistantToolOrganizationTest {
    private val hub = AssistantToolOrganization

    @Test fun includesExactlyEightCoreModulesAcrossThreeCleanSections() {
        val expected = UnifiedToolCatalog.ALL_TOOLS.map { it.key }.toSet()
        assertEquals(8, expected.size)
        assertEquals(expected, hub.tools.map { it.key }.toSet())
        assertEquals(expected.size, hub.tools.size)
        assertEquals(3, AssistantToolSection.entries.size)
        assertEquals(AssistantToolSection.entries.toSet(), hub.tools.map(hub::section).toSet())
    }

    @Test fun taskerLivesUnderAutomationAndModulesMapToExpectedSections() {
        fun section(key: String) = hub.section(requireNotNull(hub.find(key)))
        assertEquals(AssistantToolSection.AI_MEDIA, section(AssistantCapabilityCatalog.TRANSLATION_KEYBOARD))
        assertEquals(AssistantToolSection.AI_MEDIA, section(SuperToolId.CIRCLE_TO_SEARCH.id))
        assertEquals(AssistantToolSection.AI_MEDIA, section(UnifiedToolCatalog.KEY_WHISPER_SRT_STUDIO))
        assertEquals(AssistantToolSection.AI_MEDIA, section(AssistantCapabilityCatalog.IN_APP_CALL))
        assertEquals(AssistantToolSection.AUTOMATION, section(UnifiedToolCatalog.KEY_OS_AGENT_CONSOLE))
        assertEquals(AssistantToolSection.AUTOMATION, section(SuperToolId.WIDGETS_GALLERY.id))
        assertEquals(AssistantToolSection.PRIVACY, section(UnifiedToolCatalog.KEY_PHOTO_STUDIO))
        assertEquals(AssistantToolSection.PRIVACY, section(SuperToolId.APP_INSPECTOR.id))
    }

    @Test fun onlyToolsWithExistingSetupExposeAGear() {
        assertEquals(AssistantSetupSection.ENGINE, hub.settingsFor(UnifiedToolCatalog.KEY_WHISPER_SRT_STUDIO))
        assertEquals(AssistantSetupSection.KEYBOARD, hub.settingsFor(AssistantCapabilityCatalog.TRANSLATION_KEYBOARD))
        assertEquals(AssistantSetupSection.PERMISSIONS, hub.settingsFor(SuperToolId.CIRCLE_TO_SEARCH.id))
        assertEquals(AssistantSetupSection.SHORTCUTS, hub.settingsFor(UnifiedToolCatalog.KEY_OS_AGENT_CONSOLE))
        assertNull(hub.settingsFor(SuperToolId.APP_INSPECTOR.id))
        assertNull(hub.settingsFor("unknown_tool"))
    }
}
