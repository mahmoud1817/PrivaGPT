package com.privagpt.mobile.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class ToolsGridLayoutPolicyTest {
    @Test fun narrowWidthUsesOneColumnButOrdinaryPhoneUsesTwo() {
        assertEquals(1, toolsGridColumnCount(288f, 1f)) // 320dp minus screen margins
        assertEquals(2, toolsGridColumnCount(328f, 1f)) // 360dp minus screen margins
        assertEquals(1, toolsGridColumnCount(295.9f, 1f))
        assertEquals(2, toolsGridColumnCount(296f, 1f))
    }

    @Test fun largerTextCanAdaptToOneColumnWithoutPenalizingWideLayouts() {
        assertEquals(1, toolsGridColumnCount(360f, 1.3f))
        assertEquals(1, toolsGridColumnCount(368f, 2f))
        assertEquals(2, toolsGridColumnCount(640f, 2f))
    }

    @Test fun invalidMeasurementsDoNotCreateACrampedGrid() {
        assertEquals(1, toolsGridColumnCount(Float.POSITIVE_INFINITY, 1f))
        assertEquals(1, toolsGridColumnCount(328f, Float.NaN))
        assertEquals(1, toolsGridColumnCount(288f, 0.8f))
        assertEquals(1, toolsGridColumnCount(0f, 1f))
    }
}
