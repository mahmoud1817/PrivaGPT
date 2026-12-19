package com.privagpt.mobile.features.superhub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantCapabilityCatalogTest {
    @Test fun allCoreModulesAndLegacyAliasesRemainRepresentedExactlyOnce() {
        val items = AssistantCapabilityCatalog.entries
        assertEquals(8, items.size)
        val ids = items.flatMap { listOf(it.key) + it.legacyAliases }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.containsAll(UnifiedToolCatalog.ALL_TOOLS.map { it.key }))
        assertEquals(
            SuperToolId.CIRCLE_TO_SEARCH.id,
            AssistantCapabilityCatalog.canonicalKey(UnifiedToolCatalog.KEY_MAGIC_PORTAL)
        )
        assertEquals(
            UnifiedToolCatalog.KEY_OS_AGENT_CONSOLE,
            AssistantCapabilityCatalog.canonicalKey(SuperToolId.MACRO_ROUTINES.id)
        )
    }

    @Test fun threeCoreGroupsAndPrivateCallPreviewBadgeAreVisible() {
        val items = AssistantCapabilityCatalog.entries
        assertEquals(3, items.map { it.group }.distinct().size)
        assertEquals(4, items.count { it.group == AssistantCapabilityGroup.AI_MEDIA })
        assertEquals(2, items.count { it.group == AssistantCapabilityGroup.AUTOMATION })
        assertEquals(2, items.count { it.group == AssistantCapabilityGroup.PRIVACY })
        assertEquals(
            AssistantRequirement.EXPERIMENTAL,
            items.single { it.key == AssistantCapabilityCatalog.IN_APP_CALL }.requirement
        )
    }

    @Test fun searchFindsBothLanguagesAndExcludesPrunedUtilities() {
        assertTrue(AssistantCapabilityCatalog.search("دائرة البحث").any { it.key == SuperToolId.CIRCLE_TO_SEARCH.id })
        assertTrue(AssistantCapabilityCatalog.search("smart portal").any { it.key == SuperToolId.CIRCLE_TO_SEARCH.id })
        assertTrue(AssistantCapabilityCatalog.search("webrtc").any { it.key == AssistantCapabilityCatalog.IN_APP_CALL })
        assertTrue(AssistantCapabilityCatalog.search("whisper").any { it.key == UnifiedToolCatalog.KEY_WHISPER_SRT_STUDIO })
        assertFalse(AssistantCapabilityCatalog.search("qr studio").isNotEmpty())
        assertFalse(AssistantCapabilityCatalog.search("pomodoro").isNotEmpty())
    }
}
