package com.privagpt.mobile.core.overlay

import org.junit.Assert.assertEquals
import org.junit.Test
import com.privagpt.mobile.core.overlay.OverlayPositionClamping.Alignment.*

class OverlayPositionClampingTest {
    @Test fun edgeOffsetsStayInsideMeasuredTravel() {
        assertEquals(0, OverlayPositionClamping.axis(-50, 400, 250, EDGE))
        assertEquals(130, OverlayPositionClamping.axis(130, 400, 250, EDGE))
        assertEquals(150, OverlayPositionClamping.axis(170, 400, 250, EDGE))
    }

    @Test fun centeredOffsetsHandleBothEdgesAndOddPixel() {
        assertEquals(-75, OverlayPositionClamping.axis(-200, 401, 250, CENTER))
        assertEquals(76, OverlayPositionClamping.axis(500, 401, 250, CENTER))
    }

    @Test fun resizeRecomputesTravelWithoutLosingRequestedOffset() {
        val requested = 800
        assertEquals(300, OverlayPositionClamping.axis(requested, 500, 200, EDGE))
        assertEquals(800, OverlayPositionClamping.axis(requested, 1000, 200, EDGE))
    }

    @Test fun oversizedContentCannotForceInvalidBounds() {
        assertEquals(0, OverlayPositionClamping.axis(-20, 120, 155, CENTER))
        assertEquals(0, OverlayPositionClamping.axis(20, 120, 155, EDGE))
    }
}
