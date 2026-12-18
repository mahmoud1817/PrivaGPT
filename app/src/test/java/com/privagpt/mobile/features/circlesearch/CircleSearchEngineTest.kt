package com.privagpt.mobile.features.circlesearch

import com.privagpt.mobile.core.perception.ScreenNode
import com.privagpt.mobile.core.perception.ScreenSnapshot
import com.privagpt.mobile.core.perception.ScreenSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CircleSearchEngineTest {
    @Test
    fun `overlay coordinate origin includes system inset before mapping captured pixels`() {
        val frame = CircleFrameGeometry(1080, 2400, 540, 1200, 0)
        val crop = frame.mapOverlayBounds(BoundingBoxPx(800, 300, 980, 570), originX = 12, originY = 72)
        assertEquals(BoundingBoxPx(406, 186, 496, 321), crop)
    }

    @Test
    fun `frame geometry rejects wrong orientation or partial frames`() {
        val selection = BoundingBoxPx(40, 40, 200, 300)
        assertNull(CircleFrameGeometry(1080, 2400, 2400, 1080, 0).mapDisplayBounds(selection))
        assertNull(CircleFrameGeometry(1080, 2400, 1080, 1800, 0).mapDisplayBounds(selection))
    }

    @Test
    fun `crop clamps edge of capture and rejects a region outside the display`() {
        val frame = CircleFrameGeometry(1080, 2400, 1080, 2400, 0)
        assertEquals(BoundingBoxPx(1040, 2280, 1080, 2400), frame.mapDisplayBounds(BoundingBoxPx(1040, 2280, 1200, 2500)))
        assertNull(frame.mapDisplayBounds(BoundingBoxPx(1130, 2280, 1200, 2500)))
    }


    @Test
    fun `computeLassoBounds clamps to screen dimensions with minimum padding`() {
        assertNull(CircleSearchEngine.computeLassoBounds(emptyList(), 1080, 2400))
        val box = CircleSearchEngine.computeLassoBounds(
            points = listOf(LassoPoint(100f, 200f), LassoPoint(300f, 450f)),
            screenW = 1080,
            screenH = 2400,
            minPaddingPx = 28
        )
        assertNotNull(box)
        assertEquals(72, box!!.left)
        assertEquals(172, box.top)
        assertEquals(328, box.right)
        assertEquals(478, box.bottom)
    }

    @Test
    fun `extractNodesInBounds filters outside items and sorts nearest center first`() {
        val snapshot = ScreenSnapshot(
            pkg = "com.example.shop",
            ts = 10L,
            extractionMs = 2L,
            source = ScreenSource.ASSIST_STRUCTURE,
            nodes = listOf(
                ScreenNode(text = "Header outside", center = listOf(540, 80)),
                ScreenNode(text = "Galaxy Buds 3 Pro", center = listOf(300, 500)),
                ScreenNode(text = "7,450 EGP", center = listOf(310, 540)),
                ScreenNode(text = "https://shop.example.com/item/1", center = listOf(295, 515)),
                ScreenNode(text = "+201012345678", center = listOf(290, 560)),
                ScreenNode(text = "Footer ignored", center = listOf(900, 2100))
            )
        )
        val box = BoundingBoxPx(250, 480, 350, 580)
        val matched = CircleSearchEngine.extractNodesInBounds(snapshot, box, edgeTolerancePx = 20)
        assertEquals(4, matched.size)
        val summary = CircleSearchEngine.summarizeCircledContent(matched, snapshot.pkg)
        assertTrue(summary.combinedText.contains("Galaxy Buds 3 Pro"))
        assertTrue(summary.urls.any { it.contains("shop.example.com") })
        assertTrue(summary.phones.isNotEmpty())
        assertTrue(summary.prices.any { it.contains("7,450") || it.contains("EGP") })
        assertEquals(4, summary.matchedNodeCount)
    }

    @Test
    fun `extractNodesInBounds ignores giant pager wrappers and picks exact circled icon`() {
        val snapshot = ScreenSnapshot(
            pkg = "com.honor.android.launcher",
            ts = 20L,
            extractionMs = 2L,
            source = ScreenSource.ASSIST_STRUCTURE,
            nodes = listOf(
                ScreenNode(
                    text = "Screen 1 of 2",
                    center = listOf(540, 1200),
                    scrollable = true,
                    bounds = listOf(0, 0, 1080, 2400)
                ),
                ScreenNode(
                    text = "Maps",
                    center = listOf(540, 1490),
                    clickable = true,
                    bounds = listOf(460, 1400, 620, 1580)
                ),
                ScreenNode(
                    text = "Gallery",
                    center = listOf(300, 1490),
                    clickable = true,
                    bounds = listOf(220, 1400, 380, 1580)
                )
            )
        )
        val circle = BoundingBoxPx(440, 1380, 640, 1600)
        val hits = CircleSearchEngine.extractNodesInBounds(snapshot, circle, edgeTolerancePx = 14, screenW = 1080, screenH = 2400)
        assertEquals(1, hits.size)
        assertEquals("Maps", hits.first().text)

        val summary = CircleSearchEngine.summarizeCircledContent(hits, snapshot.pkg)
        assertEquals("Maps", summary.topSearchQuery)
        assertEquals(listOf("Maps"), summary.candidateChips)
    }

    @Test
    fun `combined selection keeps full labels in reading order and drops duplicates`() {
        val longLabel = "الكلمة ".repeat(24).trim()
        val picked = listOf(
            ScreenNode(text = "الثاني", center = listOf(30, 20)),
            ScreenNode(text = longLabel, center = listOf(100, 20)),
            ScreenNode(text = "السطر التالي", center = listOf(100, 45)),
            ScreenNode(text = "الثاني", center = listOf(30, 20)),
            ScreenNode(text = "الثاني", center = listOf(30, 65)),
            ScreenNode(text = "Page 1 of 2", center = listOf(60, 10))
        )
        val summary = CircleSearchEngine.summarizeCircledContent(picked)
        assertEquals("$longLabel\nالثاني\nالسطر التالي\nالثاني", summary.combinedText)
        assertEquals(3, summary.matchedNodeCount)
    }
}
