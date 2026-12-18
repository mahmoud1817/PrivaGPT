package com.privagpt.mobile.features.superhub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantCapabilityCatalogTest {
    @Test fun allOldAssistantUrlsRemainRepresentedExactlyOnce() {
        val items = AssistantCapabilityCatalog.entries
        val ids = items.flatMap { listOf(it.key) + it.legacyAliases }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.containsAll(UnifiedToolCatalog.ASSISTANT_TOOLS.map { it.key }))
        assertEquals(UnifiedToolCatalog.KEY_SMART_NOTES,
            AssistantCapabilityCatalog.canonicalKey(UnifiedToolCatalog.KEY_WRITING_ASSISTANT))
    }

    @Test fun coreAssistantGroupsAndCallLimitAreVisible() {
        val items = AssistantCapabilityCatalog.entries
        assertEquals(6, items.map { it.group }.distinct().size)
        assertEquals(4, items.count { it.group == AssistantCapabilityGroup.TRANSLATION })
        assertEquals(AssistantRequirement.EXPERIMENTAL, items.single { it.key == AssistantCapabilityCatalog.IN_APP_CALL }.requirement)
        assertTrue(items.single { it.key == UnifiedToolCatalog.KEY_CALL_INTERPRETER }.detailEn.contains("Does not capture"))
    }

    @Test fun searchFindsBothLanguagesAndKeepsUtilitiesSeparate() {
        assertTrue(AssistantCapabilityCatalog.search("ترجمة الشاشة").any { it.key == UnifiedToolCatalog.KEY_SCREEN_TRANSLATE })
        assertTrue(AssistantCapabilityCatalog.search("writing assistant").any { it.key == UnifiedToolCatalog.KEY_SMART_NOTES })
        assertTrue(AssistantCapabilityCatalog.search("webrtc").any { it.key == AssistantCapabilityCatalog.IN_APP_CALL })
        assertFalse(AssistantCapabilityCatalog.search("qr studio").isNotEmpty())
    }
}
