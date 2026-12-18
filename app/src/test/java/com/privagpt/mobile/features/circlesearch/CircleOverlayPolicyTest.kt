package com.privagpt.mobile.features.circlesearch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CircleOverlayPolicyTest {
    @Test
    fun captureAloneNeverOpensTheSheet() {
        assertEquals(CircleOverlayPhase.DRAWING, circlePhaseAfterCapture(true))
        assertEquals(CircleOverlayPhase.UNAVAILABLE, circlePhaseAfterCapture(false))
        assertFalse(circlePhaseAfterCapture(true).showsSheet)
        assertFalse(circlePhaseAfterCapture(false).showsSheet)
        assertTrue(CircleOverlayPhase.RESULTS.showsSheet)
        assertTrue(CircleOverlayPhase.MANUAL.showsSheet)
    }

    @Test
    fun completedStrokeNeedsFiniteHorizontalAndVerticalSpan() {
        assertFalse(hasCircleSelectionSpan(listOf(LassoPoint(2f, 4f)), 8f))
        assertFalse(hasCircleSelectionSpan(listOf(LassoPoint(2f, 4f), LassoPoint(100f, 4f)), 8f))
        assertFalse(hasCircleSelectionSpan(listOf(LassoPoint(2f, 4f), LassoPoint(Float.NaN, 30f)), 8f))
        assertTrue(hasCircleSelectionSpan(listOf(LassoPoint(2f, 4f), LassoPoint(21f, 23f)), 8f))
    }

    @Test
    fun providersHaveIndependentAppsAndHttpsQueries() {
        assertEquals("com.google.android.googlequicksearchbox", CircleSearchProvider.GOOGLE.appPackage)
        assertEquals("com.microsoft.bing", CircleSearchProvider.BING.appPackage)
        assertEquals("https://www.google.com/search?q=", CircleSearchProvider.GOOGLE.queryPrefix)
        assertEquals("https://www.bing.com/search?q=", CircleSearchProvider.BING.queryPrefix)
    }
}
