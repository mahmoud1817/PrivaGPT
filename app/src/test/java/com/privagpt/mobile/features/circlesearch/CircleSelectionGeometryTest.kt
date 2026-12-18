package com.privagpt.mobile.features.circlesearch

import com.privagpt.mobile.core.perception.ScreenNode
import com.privagpt.mobile.core.perception.ScreenSnapshot
import com.privagpt.mobile.core.perception.ScreenSource
import org.junit.Assert.*
import org.junit.Test

class CircleSelectionGeometryTest {
    private fun points(vararg xy: Pair<Int, Int>) = xy.map { LassoPoint(it.first.toFloat(), it.second.toFloat()) }
    private fun gesture(points: List<LassoPoint>, viewport: BoundingBoxPx = BoundingBoxPx(0, 0, 930, 2048)) =
        CircleSelectionGeometry.fromGesture(points, viewport, 8f)!!
    private fun node(label: String, l: Int, t: Int, r: Int, b: Int) =
        ScreenNode(text = label, center = listOf((l + r) / 2, (t + b) / 2), bounds = listOf(l, t, r, b))
    private fun snapshot(vararg nodes: ScreenNode) =
        ScreenSnapshot("launcher", "Home", 1L, 1L, ScreenSource.ASSIST_STRUCTURE, nodes.toList())

    @Test fun excludesWidgetAndNeighborWhenDrawingAroundOnlyMeet() {
        val lasso = gesture(points(761 to 931, 882 to 936, 920 to 1010, 882 to 1110, 770 to 1110, 721 to 1010))
        val selected = CircleSearchEngine.extractNodesInSelection(snapshot(
            node("PrivaGPT Live RAM, Battery & Engine Pulse", 66, 470, 749, 976),
            node("AxisPay", 610, 964, 754, 1054),
            node("Meet", 786, 971, 870, 1060),
            node("Audio Converter", 602, 1120, 803, 1160),
            node("srt_editor", 700, 855, 900, 938)
        ), lasso, 930, 2048)
        val summary = CircleSearchEngine.summarizeCircledContent(selected)
        assertEquals("Meet", summary.combinedText)
        assertEquals(listOf("Meet"), summary.candidateChips)
    }

    @Test fun noCornerFalseMatchWithinPolygonEnvelope() {
        val lasso = gesture(points(100 to 0, 200 to 100, 100 to 200, 0 to 100))
        assertFalse(lasso.containsRect(BoundingBoxPx(5, 5, 35, 35)))
        assertTrue(lasso.containsRect(BoundingBoxPx(85, 85, 115, 115)))
    }

    @Test fun confinesTextAcrossConcaveHoleEvenWhenFourCornersAreInside() {
        val lasso = gesture(points(
            0 to 0, 100 to 0, 100 to 100, 63 to 100, 63 to 41, 54 to 41, 54 to 100, 0 to 100
        ))
        assertFalse(lasso.containsRect(BoundingBoxPx(10, 20, 90, 80)))
        assertTrue(lasso.containsRect(BoundingBoxPx(10, 20, 45, 80)))
    }

    @Test fun acceptsExactBorderAndRejectsInvalidOrUnboundedText() {
        val lasso = gesture(points(20 to 20, 100 to 20, 100 to 100, 20 to 100))
        val exact = node("Exact", 20, 20, 100, 100)
        val matches = CircleSearchEngine.extractNodesInSelection(snapshot(
            exact, exact.copy(text = "Missing rectangle", bounds = null),
            exact.copy(text = "Password", isPassword = true), node("Cut-off", 19, 20, 100, 100)
        ), lasso, 930, 2048)
        assertEquals(listOf(exact), matches)
    }

    @Test fun alignsInsetAndScaledCaptureWithRenderedViewport() {
        val viewport = BoundingBoxPx(13, 71, 1067, 2329)
        val map = CircleFrameGeometry(1080, 2400, 540, 1200, 0)
        val mask = gesture(points(0 to 0, 1054 to 0, 1054 to 2258, 0 to 2258), viewport).mapToPixels(map)!!
        assertEquals(map.mapDisplayBounds(viewport), mask.bounds)
        assertEquals(LassoPoint(0f, 0f), mask.localPoints.first())
        assertEquals(LassoPoint((mask.bounds.right - mask.bounds.left).toFloat(), 0f), mask.localPoints[1])
    }

    @Test fun clippedViewportDoesNotStretchToCoverSystemOffset() {
        val viewport = BoundingBoxPx(-10, -6, 110, 200)
        val frame = CircleFrameGeometry(100, 200, 50, 100, 0)
        val projection = frame.projectViewport(viewport)!!
        assertEquals(BoundingBoxPx(0, 0, 100, 200), projection.visibleDisplay)
        val mask = gesture(points(10 to 6, 50 to 6, 50 to 46, 10 to 46), viewport).mapToPixels(frame)!!
        assertEquals(BoundingBoxPx(0, 0, 20, 20), mask.bounds)
    }

    @Test fun stablePackageAndTitleStillDropMovedOrChangedLabels() {
        val original = node("Meet", 745, 940, 870, 1070)
        val before = snapshot(original, node("Old label", 10, 20, 40, 70), node("Moved", 100, 400, 150, 450))
        val after = snapshot(original, node("New label", 10, 20, 40, 70), node("Moved", 101, 400, 151, 450))
        assertEquals(listOf(original), CircleSearchEngine.stableCircleLabels(before, after)?.nodes)
        assertNull(CircleSearchEngine.stableCircleLabels(before, after.copy(title = "Another window")))
    }

    @Test fun doesNotTurnDiagonalSwipeIntoRectangularSearch() {
        val view = BoundingBoxPx(0, 0, 100, 100)
        assertNull(CircleSelectionGeometry.fromGesture(points(0 to 0, 30 to 30, 60 to 60), view, 8f))
        assertNull(CircleSelectionGeometry.fromGesture(points(10 to 10, 25 to 25), view, 8f))
    }
}
