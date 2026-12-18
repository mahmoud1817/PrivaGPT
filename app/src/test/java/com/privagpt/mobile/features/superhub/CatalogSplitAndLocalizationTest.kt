package com.privagpt.mobile.features.superhub

import com.privagpt.mobile.features.directchat.DirectChatEngine
import com.privagpt.mobile.features.prayerhijri.PrayerHijriEngine
import com.privagpt.mobile.features.worldclock.WorldClockEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogSplitAndLocalizationTest {

    @Test
    fun `catalog search combines English and Arabic terms across fields in any order`() {
        val pool = listOf(UnifiedToolEntry("image_size", "", "أداة الصور", "ضغط سريع",
            "Image studio", "Resize photos", "", SuperToolCategory.ALL))
        for (query in listOf("photos image", "صُوَر   ادَاة", "studio ضغط")) {
            assertEquals(pool, UnifiedToolCatalog.searchAndFilter(query, SuperToolCategory.ALL, pool = pool))
        }
        assertTrue(UnifiedToolCatalog.searchAndFilter("image timer", SuperToolCategory.ALL, pool = pool).isEmpty())
    }

    private fun containsFlagEmoji(text: String): Boolean =
        text.codePoints().anyMatch { cp -> cp in 0x1F1E6..0x1F1FF }

    @Test
    fun `catalog cleanly partitions 51 tools into 18 assistant and 33 utility tools with full EN AR labels`() {
        assertEquals(51, UnifiedToolCatalog.ALL_TOOLS.size)
        assertEquals(18, UnifiedToolCatalog.ASSISTANT_TOOLS.size)
        assertEquals(33, UnifiedToolCatalog.UTILITY_TOOLS.size)

        val assistantKeys = UnifiedToolCatalog.ASSISTANT_TOOLS.map { it.key }.toSet()
        val utilityKeys = UnifiedToolCatalog.UTILITY_TOOLS.map { it.key }.toSet()
        assertTrue((assistantKeys intersect utilityKeys).isEmpty())

        UnifiedToolCatalog.ALL_TOOLS.forEach { entry ->
            assertTrue("${entry.key} blank titleAr", entry.titleAr.isNotBlank())
            assertTrue("${entry.key} blank subtitleAr", entry.subtitleAr.isNotBlank())
            assertTrue("${entry.key} blank titleEn", entry.titleEn.isNotBlank())
            assertTrue("${entry.key} blank subtitleEn", entry.subtitleEn.isNotBlank())
            assertFalse("${entry.key} has dice/joker", entry.emoji.contains("\uD83C\uDFB2") || entry.emoji.contains("\uD83C\uDCCF"))
            assertFalse("${entry.key} titleAr has dice/joker", entry.titleAr.contains("\uD83C\uDFB2") || entry.titleAr.contains("\uD83C\uDCCF"))
            assertFalse("${entry.key} titleEn has dice/joker", entry.titleEn.contains("\uD83C\uDFB2") || entry.titleEn.contains("\uD83C\uDCCF"))
        }
    }

    @Test
    fun `prayer times, world clock, and direct chat contain zero country flag emojis`() {
        PrayerHijriEngine.CITIES.forEach { city ->
            assertFalse("Prayer city ${city.id} has flag", containsFlagEmoji(city.nameAr) || containsFlagEmoji(city.nameEn))
        }
        WorldClockEngine.CITIES.forEach { city ->
            assertFalse("WorldClock city ${city.id} has flag", containsFlagEmoji(city.labelAr) || containsFlagEmoji(city.labelEn))
        }
        DirectChatEngine.COUNTRY_CODES.forEach { (code, label) ->
            assertFalse("Country code $code has flag", containsFlagEmoji(label))
        }
    }
}
