package com.privagpt.mobile.features.circlesearch

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CircleMaskedCropTest {
    @Test fun exportsOnlyPolygonPixelsAndNotRectangleCorners() {
        val frame = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        frame.eraseColor(Color.RED)
        frame.setPixel(50, 50, Color.GREEN)
        val geometry = CircleFrameGeometry(100, 100, 100, 100, 0)
        val diamond = listOf(LassoPoint(50f, 5f), LassoPoint(95f, 50f), LassoPoint(50f, 95f), LassoPoint(5f, 50f))
        val mask = CircleSelectionGeometry.fromGesture(diamond, BoundingBoxPx(0, 0, 100, 100), 8f)!!.mapToPixels(geometry)!!
        val crop = createCircleMaskedCrop(frame, mask)
        try {
            assertEquals(90, crop.width)
            assertEquals(90, crop.height)
            assertEquals(Color.GREEN, crop.getPixel(45, 45))
            assertEquals(Color.rgb(18, 22, 29), crop.getPixel(5, 5))
            assertEquals(Color.rgb(18, 22, 29), crop.getPixel(84, 84))
        } finally {
            frame.recycle()
            crop.recycle()
        }
    }
}
