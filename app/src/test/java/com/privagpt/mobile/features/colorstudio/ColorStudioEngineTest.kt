package com.privagpt.mobile.features.colorstudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorStudioEngineTest {

    @Test
    fun `computes exact black white WCAG 21 contrast and palette extraction`() {
        val white = ColorStudioEngine.parseHex("#FFFFFF")!!
        val black = ColorStudioEngine.parseHex("#000000")!!
        assertEquals("#FFFFFF", ColorStudioEngine.toHex(white))
        assertEquals(21.0, ColorStudioEngine.contrastRatio(white, black), 0.05)
        assertEquals(WcagGrade.AAA, ColorStudioEngine.wcagGrade(21.0))

        val sameRatio = ColorStudioEngine.contrastRatio(white, white)
        assertEquals(1.0, sameRatio, 0.01)
        assertEquals(WcagGrade.FAIL, ColorStudioEngine.wcagGrade(sameRatio))

        val red = ColorStudioEngine.rgbToInt(220, 40, 40)
        val blue = ColorStudioEngine.rgbToInt(30, 80, 230)
        val palette = ColorStudioEngine.extractPalette(intArrayOf(red, red, red, blue, blue), maxColors = 2)
        assertEquals(2, palette.size)
        assertTrue(ColorStudioEngine.buildHarmonies(red).complementaryHex.startsWith("#"))
    }
}
