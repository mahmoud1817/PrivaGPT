package com.privagpt.mobile.features.circlesearch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.max
import kotlin.math.min

/**
 * Clean padded bounding-region crop for Circle to Search:
 * expands slightly around the drawn lasso bounds so text/objects crossed by the finger stroke
 * are never clipped or jaggedly distorted by self-intersecting polygon paths.
 */
internal fun createCircleMaskedCrop(frame: Bitmap, mask: CircleSelectionGeometry.PixelMask): Bitmap {
    val box = mask.bounds
    val rawW = (box.right - box.left).coerceAtLeast(1)
    val rawH = (box.bottom - box.top).coerceAtLeast(1)
    val pad = (min(rawW, rawH) * 0.08f).toInt().coerceIn(8, 28)

    val left = (box.left - pad).coerceIn(0, max(0, frame.width - 1))
    val top = (box.top - pad).coerceIn(0, max(0, frame.height - 1))
    val right = (box.right + pad).coerceIn(left + 1, frame.width)
    val bottom = (box.bottom + pad).coerceIn(top + 1, frame.height)
    val width = right - left
    val height = bottom - top

    val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(output)
        canvas.drawColor(Color.rgb(18, 22, 29))
        val cornerRadius = (min(width, height) * 0.06f).coerceIn(6f, 20f)
        val roundPath = Path().apply {
            addRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), cornerRadius, cornerRadius, Path.Direction.CW)
        }
        canvas.clipPath(roundPath)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        canvas.drawBitmap(frame, Rect(left, top, right, bottom), Rect(0, 0, width, height), paint)
        return output
    } catch (failure: Throwable) {
        output.recycle()
        throw failure
    }
}
