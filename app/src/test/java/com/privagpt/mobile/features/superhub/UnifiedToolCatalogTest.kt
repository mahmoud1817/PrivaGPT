package com.privagpt.mobile.features.superhub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedToolCatalogTest {

    @Test
    fun `catalog contains all 39 standalone tools plus 12 flagship capabilities without duplicate keys`() {
        val all = UnifiedToolCatalog.ALL_TOOLS
        assertEquals(51, all.size)
        assertEquals(all.size, all.map { it.key }.distinct().size)
        SuperToolId.entries.forEach { st ->
            assertNotNull("Missing SuperToolId ${st.id} in catalog", UnifiedToolCatalog.findByKey(st.id))
        }
    }

    @Test
    fun `catalog presents core first without losing utility routes`() {
        val sections = UnifiedToolCatalog.displaySections(UnifiedToolCatalog.ALL_TOOLS)
        assertEquals(listOf(ToolCatalogSection.PRIVACY_AI, ToolCatalogSection.UTILITIES), sections.keys.toList())
        assertEquals(UnifiedToolCatalog.ASSISTANT_TOOLS.map { it.key }, sections.getValue(ToolCatalogSection.PRIVACY_AI).map { it.key })
        assertEquals(UnifiedToolCatalog.UTILITY_TOOLS.map { it.key }, sections.getValue(ToolCatalogSection.UTILITIES).map { it.key })
        assertEquals(51, sections.values.flatten().map { it.key }.toSet().size)
    }

    @Test
    fun `section rendering omits unmatched sections after search and favorites`() {
        val callSearch = UnifiedToolCatalog.searchAndFilter("call interpreter", SuperToolCategory.ALL)
        val sections = UnifiedToolCatalog.displaySections(callSearch)
        assertEquals(listOf(ToolCatalogSection.PRIVACY_AI), sections.keys.toList())
        assertEquals(listOf(UnifiedToolCatalog.KEY_CALL_INTERPRETER), callSearch.map { it.key })
        val favorites = UnifiedToolCatalog.searchAndFilter(
            "", SuperToolCategory.ALL, setOf(SuperToolId.QR_STUDIO.id), favoritesOnly = true
        )
        assertEquals(listOf(ToolCatalogSection.UTILITIES), UnifiedToolCatalog.displaySections(favorites).keys.toList())
        assertTrue(UnifiedToolCatalog.displaySections(emptyList()).isEmpty())
    }

    @Test
    fun `search favorites toggle and recent history behave deterministically`() {
        val prayerMatches = UnifiedToolCatalog.searchAndFilter("صلاة", SuperToolCategory.ALL)
        assertTrue(prayerMatches.any { it.key == SuperToolId.PRAYER_HIJRI.id })

        val favs = UnifiedToolCatalog.toggleFavorite(listOf("a", "b"), "c")
        assertEquals(listOf("c", "a", "b"), favs)
        assertEquals(listOf("a", "b"), UnifiedToolCatalog.toggleFavorite(favs, "c"))

        val recents = UnifiedToolCatalog.recordRecent(listOf("x", "y", "z"), "y", maxSize = 3)
        assertEquals(listOf("y", "x", "z"), recents)

        val decoded = UnifiedToolCatalog.decodeKeys(UnifiedToolCatalog.encodeKeys(recents))
        assertEquals(recents, decoded)
    }
}
