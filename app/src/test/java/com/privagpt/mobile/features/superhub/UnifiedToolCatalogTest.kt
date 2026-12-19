package com.privagpt.mobile.features.superhub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedToolCatalogTest {

    @Test
    fun `catalog contains exactly 8 core Developer Preview modules without duplicate keys`() {
        val all = UnifiedToolCatalog.ALL_TOOLS
        assertEquals(8, all.size)
        assertEquals(all.size, all.map { it.key }.distinct().size)
        val expectedKeys = listOf(
            UnifiedToolCatalog.KEY_PRIVA_KEYBOARD,
            SuperToolId.CIRCLE_TO_SEARCH.id,
            UnifiedToolCatalog.KEY_WHISPER_SRT_STUDIO,
            UnifiedToolCatalog.KEY_PRIVATE_CALL,
            UnifiedToolCatalog.KEY_OS_AGENT_CONSOLE,
            UnifiedToolCatalog.KEY_PHOTO_STUDIO,
            SuperToolId.APP_INSPECTOR.id,
            SuperToolId.WIDGETS_GALLERY.id
        )
        assertEquals(expectedKeys, all.map { it.key })
        expectedKeys.forEach { key ->
            assertNotNull("Missing core module $key in catalog", UnifiedToolCatalog.findByKey(key))
        }
        assertEquals("Preview / Experimental", UnifiedToolCatalog.findByKey(UnifiedToolCatalog.KEY_PRIVATE_CALL)?.previewBadge)
    }

    @Test
    fun `catalog presents core first and partitions cleanly across 8 modules`() {
        val sections = UnifiedToolCatalog.displaySections(UnifiedToolCatalog.ALL_TOOLS)
        assertEquals(listOf(ToolCatalogSection.PRIVACY_AI, ToolCatalogSection.UTILITIES), sections.keys.toList())
        assertEquals(UnifiedToolCatalog.ASSISTANT_TOOLS.map { it.key }, sections.getValue(ToolCatalogSection.PRIVACY_AI).map { it.key })
        assertEquals(UnifiedToolCatalog.UTILITY_TOOLS.map { it.key }, sections.getValue(ToolCatalogSection.UTILITIES).map { it.key })
        assertEquals(8, sections.values.flatten().map { it.key }.toSet().size)
    }

    @Test
    fun `section rendering omits unmatched sections and excludes pruned utilities`() {
        val whisperSearch = UnifiedToolCatalog.searchAndFilter("whisper srt", SuperToolCategory.ALL)
        val sections = UnifiedToolCatalog.displaySections(whisperSearch)
        assertEquals(listOf(ToolCatalogSection.PRIVACY_AI), sections.keys.toList())
        assertEquals(listOf(UnifiedToolCatalog.KEY_WHISPER_SRT_STUDIO), whisperSearch.map { it.key })

        val favorites = UnifiedToolCatalog.searchAndFilter(
            "", SuperToolCategory.ALL, setOf(SuperToolId.APP_INSPECTOR.id), favoritesOnly = true
        )
        assertEquals(listOf(ToolCatalogSection.UTILITIES), UnifiedToolCatalog.displaySections(favorites).keys.toList())
        assertTrue(UnifiedToolCatalog.displaySections(emptyList()).isEmpty())

        // Pruned secondary utilities must not appear in catalog search
        assertFalse(UnifiedToolCatalog.searchAndFilter("صلاة", SuperToolCategory.ALL).isNotEmpty())
        assertFalse(UnifiedToolCatalog.searchAndFilter("زكاة", SuperToolCategory.ALL).isNotEmpty())
        assertFalse(UnifiedToolCatalog.searchAndFilter("بوصلة", SuperToolCategory.ALL).isNotEmpty())
        assertFalse(UnifiedToolCatalog.searchAndFilter("بومودورو", SuperToolCategory.ALL).isNotEmpty())
    }

    @Test
    fun `search favorites toggle and recent history behave deterministically`() {
        val permMatches = UnifiedToolCatalog.searchAndFilter("صلاحيات", SuperToolCategory.ALL)
        assertTrue(permMatches.any { it.key == SuperToolId.APP_INSPECTOR.id })

        val favs = UnifiedToolCatalog.toggleFavorite(listOf("a", "b"), "c")
        assertEquals(listOf("c", "a", "b"), favs)
        assertEquals(listOf("a", "b"), UnifiedToolCatalog.toggleFavorite(favs, "c"))

        val recents = UnifiedToolCatalog.recordRecent(listOf("x", "y", "z"), "y", maxSize = 3)
        assertEquals(listOf("y", "x", "z"), recents)

        val decoded = UnifiedToolCatalog.decodeKeys(UnifiedToolCatalog.encodeKeys(recents))
        assertEquals(recents, decoded)
    }
}
