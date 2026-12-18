package com.privagpt.mobile.features.circlesearch

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

data class LassoPoint(val x: Float, val y: Float)

data class BoundingBoxPx(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
}

/** Maps a selection on the display (including its system insets) to the same source pixels used to draw the backdrop. */
internal data class CircleFrameGeometry(
    val displayWidth: Int,
    val displayHeight: Int,
    val bufferWidth: Int,
    val bufferHeight: Int,
    val rotation: Int
) {
    fun mapDisplayBounds(bounds: BoundingBoxPx): BoundingBoxPx? {
        if (minOf(displayWidth, displayHeight, bufferWidth, bufferHeight) < 2) return null
        val sx = bufferWidth.toDouble() / displayWidth
        val sy = bufferHeight.toDouble() / displayHeight
        // Reject changed rotation, a letterboxed app frame, or a partial-display capture.
        if (abs(sx / sy - 1.0) > 0.02) return null
        val left = (bounds.left * sx).roundToInt().coerceIn(0, bufferWidth)
        val top = (bounds.top * sy).roundToInt().coerceIn(0, bufferHeight)
        val right = (bounds.right * sx).roundToInt().coerceIn(0, bufferWidth)
        val bottom = (bounds.bottom * sy).roundToInt().coerceIn(0, bufferHeight)
        return if (right - left >= 2 && bottom - top >= 2) BoundingBoxPx(left, top, right, bottom) else null
    }

    internal data class ViewportProjection(val visibleDisplay: BoundingBoxPx, val source: BoundingBoxPx)

    /** Visible display intersection, never stretch a clipped viewport across system insets. */
    fun projectViewport(bounds: BoundingBoxPx): ViewportProjection? {
        val visible = BoundingBoxPx(
            maxOf(0, bounds.left), maxOf(0, bounds.top),
            minOf(displayWidth, bounds.right), minOf(displayHeight, bounds.bottom)
        )
        val pixels = mapDisplayBounds(visible) ?: return null
        return ViewportProjection(visible, pixels)
    }

    // Retained for rectangular preview callers; the live lasso maps through PixelMask.
    fun mapOverlayBounds(bounds: BoundingBoxPx, originX: Int, originY: Int): BoundingBoxPx? =
        mapDisplayBounds(bounds.translated(originX, originY))
}

internal fun BoundingBoxPx.translated(x: Int, y: Int) =
    BoundingBoxPx(left + x, top + y, right + x, bottom + y)

/** One closed polygon in display coordinates, independent of visual smoothing and animation. */
internal class CircleSelectionGeometry private constructor(
    val displayPoints: List<LassoPoint>,
    val overlayBounds: BoundingBoxPx,
    private val viewport: BoundingBoxPx
) {
    data class PixelMask(val bounds: BoundingBoxPx, val localPoints: List<LassoPoint>)

    /** Uses the same quantized source viewport as the frozen backdrop's drawImage. */
    fun mapToPixels(frame: CircleFrameGeometry): PixelMask? {
        val projection = frame.projectViewport(viewport) ?: return null
        val display = projection.visibleDisplay
        val source = projection.source
        val scaleX = (source.right - source.left).toDouble() / (display.right - display.left)
        val scaleY = (source.bottom - source.top).toDouble() / (display.bottom - display.top)
        val mapped = displayPoints.map {
            val x = source.left + (it.x - display.left) * scaleX
            val y = source.top + (it.y - display.top) * scaleY
            LassoPoint(x.toFloat(), y.toFloat())
        }
        // Preserve edges extending beyond the on-screen viewport instead of rounding them
        // into a different polygon. The crop rectangle itself is clipped to source pixels.

        val raw = mapped.envelope()
        val box = BoundingBoxPx(
            maxOf(source.left, raw.left), maxOf(source.top, raw.top),
            minOf(source.right, raw.right), minOf(source.bottom, raw.bottom)
        )
        if (box.right - box.left < 2 || box.bottom - box.top < 2) return null
        return PixelMask(box, mapped.map { LassoPoint(it.x - box.left, it.y - box.top) })
    }

    /** Entire bounds must be in the selected polygon, including around concave inlets. */
    fun containsRect(rect: BoundingBoxPx): Boolean {
        if (rect.left >= rect.right || rect.top >= rect.bottom) return false
        val left = rect.left.toFloat()
        val top = rect.top.toFloat()
        val right = rect.right.toFloat()
        val bottom = rect.bottom.toFloat()
        if (!contains(left, top) || !contains(right, top) || !contains(left, bottom) || !contains(right, bottom)) return false
        return edges { a, b -> !reachesInterior(a, b, left, top, right, bottom) }
    }

    private fun contains(x: Float, y: Float): Boolean {
        var inside = false
        var touchesEdge = false
        edges { a, b ->
            val dx = b.x - a.x
            val dy = b.y - a.y
            if (x >= minOf(a.x,b.x) - EPS && x <= maxOf(a.x,b.x) + EPS &&
                y >= minOf(a.y,b.y) - EPS && y <= maxOf(a.y,b.y) + EPS &&
                abs((x - a.x) * dy - (y - a.y) * dx) <= EPS * (abs(dx) + abs(dy))
            ) touchesEdge = true
            if ((a.y > y) != (b.y > y) && x < a.x + dx * (y - a.y) / dy) inside = !inside
            true
        }
        return touchesEdge || inside
    }

    /** Segment/rectangle clip against a slightly inset box; a coincident border is allowed. */
    private fun reachesInterior(a: LassoPoint, b: LassoPoint, left: Float, top: Float, right: Float, bottom: Float): Boolean {
        var low = 0f
        var high = 1f
        fun clip(start: Float, end: Float, min: Float, max: Float): Boolean {
            val d = end - start
            if (d == 0f) return start in min..max
            val t0 = (min - start) / d
            val t1 = (max - start) / d
            low = maxOf(low, minOf(t0, t1))
            high = minOf(high, maxOf(t0, t1))
            return low <= high
        }
        return clip(a.x, b.x, left + EPS, right - EPS) && clip(a.y, b.y, top + EPS, bottom - EPS)
    }

    private inline fun edges(block: (LassoPoint, LassoPoint) -> Boolean): Boolean {
        var previous = displayPoints.last()
        for (next in displayPoints) {
            if (!block(previous, next)) return false
            previous = next
        }
        return true
    }

    companion object {
        private const val EPS = 0.01f

        fun fromGesture(points: List<LassoPoint>, viewport: BoundingBoxPx, minimumSpan: Float): CircleSelectionGeometry? {
            val w = viewport.right - viewport.left
            val h = viewport.bottom - viewport.top
            if (w < 2 || h < 2 || points.size < 3 || points.any { !it.x.isFinite() || !it.y.isFinite() }) return null
            val local = points.map { LassoPoint(it.x.coerceIn(0f, w.toFloat()), it.y.coerceIn(0f, h.toFloat())) }
            val exactWidth = local.maxOf { it.x } - local.minOf { it.x }
            val exactHeight = local.maxOf { it.y } - local.minOf { it.y }
            if (exactWidth < minimumSpan || exactHeight < minimumSpan) return null
            // Reject diagonal swipes and collapsed shapes: a selection needs enclosed area.
            var areaTwice = 0.0
            var previous = local.last()
            for (next in local) {
                areaTwice += previous.x.toDouble() * next.y - next.x.toDouble() * previous.y
                previous = next
            }
            if (abs(areaTwice) < minimumSpan * minimumSpan * 0.5f) return null
            val display = local.map { LassoPoint(it.x + viewport.left, it.y + viewport.top) }
            return CircleSelectionGeometry(display, local.envelope(), viewport)
        }

        private fun List<LassoPoint>.envelope() = BoundingBoxPx(
            floor(minOf { it.x }).toInt(), floor(minOf { it.y }).toInt(),
            ceil(maxOf { it.x }).toInt(), ceil(maxOf { it.y }).toInt()
        )
    }
}
