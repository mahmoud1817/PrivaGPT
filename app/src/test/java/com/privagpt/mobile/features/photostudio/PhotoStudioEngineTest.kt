package com.privagpt.mobile.features.photostudio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoStudioEngineTest {

    @Test
    fun `colorMatrixFor returns null for original and pixelate and 20-element arrays for filtered presets`() {
        assertNull(PhotoStudioEngine.colorMatrixFor(PhotoFilterPreset.ORIGINAL))
        assertNull(PhotoStudioEngine.colorMatrixFor(PhotoFilterPreset.PRIVACY_PIXELATE))

        listOf(
            PhotoFilterPreset.MAGIC_DOC_SCAN,
            PhotoFilterPreset.VIVID_HDR,
            PhotoFilterPreset.CLASSIC_BW,
            PhotoFilterPreset.WARM_CINEMA
        ).forEach { preset ->
            val matrix = PhotoStudioEngine.colorMatrixFor(preset)
            assertNotNull("Expected matrix for $preset", matrix)
            assertEquals(20, matrix!!.size)
            assertEquals(1f, matrix[18], 0.001f) // preserve alpha channel
        }
    }

    @Test
    fun `CLASSIC_BW color matrix rows sum luminance weights to 1_0`() {
        val bw = PhotoStudioEngine.colorMatrixFor(PhotoFilterPreset.CLASSIC_BW)!!
        val rSum = bw[0] + bw[1] + bw[2]
        val gSum = bw[5] + bw[6] + bw[7]
        val bSum = bw[10] + bw[11] + bw[12]
        assertEquals(1.0f, rSum, 0.001f)
        assertEquals(1.0f, gSum, 0.001f)
        assertEquals(1.0f, bSum, 0.001f)
    }

    @Test
    fun `calculateTargetDimensions preserves aspect ratio without upscaling small bitmaps`() {
        assertEquals(800 to 600, PhotoStudioEngine.calculateTargetDimensions(800, 600, 1280))
        assertEquals(1280 to 720, PhotoStudioEngine.calculateTargetDimensions(3840, 2160, 1280))
        assertEquals(960 to 1280, PhotoStudioEngine.calculateTargetDimensions(3000, 4000, 1280))
    }

    @Test
    fun `calculateTargetDimensions handles zero or negative bounds safely`() {
        assertEquals(0 to 0, PhotoStudioEngine.calculateTargetDimensions(0, 500, 1280))
        assertEquals(0 to 0, PhotoStudioEngine.calculateTargetDimensions(500, -1, 1280))
        assertEquals(0 to 0, PhotoStudioEngine.calculateTargetDimensions(500, 500, 0))
    }

    @Test
    fun `formatSizeComparison calculates percentage reduction cleanly`() {
        val text = PhotoStudioEngine.formatSizeComparison(1_240L * 1024L, 210L * 1024L)
        assertTrue(text.contains("1,240 KB"))
        assertTrue(text.contains("210 KB"))
        assertTrue(text.contains("-83%"))
    }

    @Test
    fun `MAGIC_DOC_SCAN applies positive contrast multiplier and negative offset`() {
        val scan = PhotoStudioEngine.colorMatrixFor(PhotoFilterPreset.MAGIC_DOC_SCAN)!!
        assertTrue(scan[0] + scan[1] + scan[2] > 1.5f)
        assertTrue(scan[4] < 0f)
    }

    @Test
    fun `NormalizedRect normalizes inverted coordinates clamps edges and enforces minimum span`() {
        val rect = NormalizedRect(0.8f, 0.9f, 0.2f, 0.3f).normalized()
        assertEquals(0.2f, rect.left, 0.001f)
        assertEquals(0.3f, rect.top, 0.001f)
        assertEquals(0.8f, rect.right, 0.001f)
        assertEquals(0.9f, rect.bottom, 0.001f)

        val tiny = NormalizedRect(0.5f, 0.5f, 0.505f, 0.505f).normalized()
        assertTrue(tiny.right - tiny.left >= 0.0299f)
        assertTrue(tiny.bottom - tiny.top >= 0.0299f)
    }

    @Test
    fun `computeCenterCropBounds calculates centered 1_1 4_5 and 16_9 crop boxes`() {
        assertArrayEquals(intArrayOf(0, 0, 1200, 800), PhotoStudioEngine.computeCenterCropBounds(1200, 800, CropAspectPreset.FREE))
        assertArrayEquals(intArrayOf(200, 0, 800, 800), PhotoStudioEngine.computeCenterCropBounds(1200, 800, CropAspectPreset.SQUARE_1_1))
        assertArrayEquals(intArrayOf(280, 0, 640, 800), PhotoStudioEngine.computeCenterCropBounds(1200, 800, CropAspectPreset.PORTRAIT_4_5))
        assertArrayEquals(intArrayOf(0, 62, 1200, 675), PhotoStudioEngine.computeCenterCropBounds(1200, 800, CropAspectPreset.WIDE_16_9))
    }
}
