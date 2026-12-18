package com.privagpt.mobile.features.circlesearch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.Rect

/** Do not encode a hidden rectangular image: replace all pixels outside the lasso before encoding. */
internal fun createCircleMaskedCrop(frame: Bitmap, mask: CircleSelectionGeometry.PixelMask): Bitmap {
    val box = mask.bounds
    val width = box.right - box.left
    val height = box.bottom - box.top
    val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(output)
        canvas.drawColor(Color.rgb(18, 22, 29))
        val path = Path().apply {
            fillType = Path.FillType.EVEN_ODD
            val first = mask.localPoints.first()
            moveTo(first.x, first.y)
            for (idx in 1 until mask.localPoints.size) {
                val point = mask.localPoints[idx]
                lineTo(point.x, point.y)
            }
            close()
        }
        canvas.clipPath(path)
        canvas.drawBitmap(frame, Rect(box.left, box.top, box.right, box.bottom), Rect(0, 0, width, height), null)
        return output
    } catch (failure: Throwable) {
        output.recycle()
        throw failure
    }
}
