package com.privagpt.mobile.features.circlesearch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CircleBubblePositionTest {
    @Test fun dragClampsAndReleaseSnapsToNearestPhysicalEdge() {
        val viewport = CircleBubbleLimits(20, 30, 940, 1730)
        assertEquals(CircleBubblePoint(20, 1730), viewport.clamp(CircleBubblePoint(-1, 3000)))
        assertEquals(CircleBubblePoint(20, 390), viewport.position(viewport.snap(CircleBubblePoint(37, 390))))
        assertEquals(CircleBubblePoint(940, 880), viewport.position(viewport.snap(CircleBubblePoint(610, 880))))
    }

    @Test fun rotationKeepsDockSideAndRelativeHeightWithinNewInsets() {
        val portrait = CircleBubbleLimits(20, 30, 940, 1730)
        val landscape = CircleBubbleLimits(52, 14, 1670, 814)
        val anchor = portrait.snap(CircleBubblePoint(800, 880))
        assertEquals(CircleBubblePoint(1670, 414), landscape.position(anchor))
    }

    @Test fun constrainedDisplayDoesNotInvertRange() {
        val blocked = CircleBubbleLimits(20, 30, 10, 11)
        val point = CircleBubblePoint(900, 900)
        assertEquals(CircleBubblePoint(20, 30), blocked.clamp(point))
        assertEquals(CircleBubblePoint(20, 30), blocked.position(blocked.snap(point)))
    }

    @Test fun onlyBubbleLaunchedLassoCanCollapseToBubble() {
        assertTrue(CircleOverlayMode.LASSO_ACTIVE.returnsToBubble)
        assertFalse(CircleOverlayMode.DIRECT_LASSO.returnsToBubble)
        assertFalse(CircleOverlayMode.BUBBLE.returnsToBubble)
    }
}
