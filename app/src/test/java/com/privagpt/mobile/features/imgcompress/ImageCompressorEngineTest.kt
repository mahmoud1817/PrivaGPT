package com.privagpt.mobile.features.imgcompress

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageCompressorEngineTest {

    @Test
    fun `preserves aspect ratio on downscale and binary searches quality under target KB`() {
        val (w, h) = ImageCompressorEngine.computeTargetDimensions(4000, 2000, 1200)
        assertEquals(1200, w)
        assertEquals(600, h)

        assertEquals(75, ImageCompressorEngine.computeSavedPercent(400_000, 100_000))

        val (q, size) = ImageCompressorEngine.findBestQualityWithinLimit(targetBytes = 100_000) { quality ->
            quality * 1500 // 66*1500 = 99,000 <= 100,000
        }
        assertEquals(66, q)
        assertTrue(size <= 100_000)
    }
}
