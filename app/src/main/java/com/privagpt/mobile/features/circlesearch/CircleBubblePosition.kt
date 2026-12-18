package com.privagpt.mobile.features.circlesearch

import kotlin.math.roundToInt

internal data class CircleBubblePoint(val x: Int, val y: Int)

internal data class CircleBubbleAnchor(val left: Boolean = false, val verticalFraction: Float = .55f)

internal data class CircleBubbleLimits(val minX: Int, val minY: Int, val maxX: Int, val maxY: Int) {
    private val right = maxX.coerceAtLeast(minX)
    private val bottom = maxY.coerceAtLeast(minY)

    fun clamp(point: CircleBubblePoint) =
        CircleBubblePoint(point.x.coerceIn(minX, right), point.y.coerceIn(minY, bottom))

    fun snap(point: CircleBubblePoint): CircleBubbleAnchor {
        val (x, y) = clamp(point)
        return CircleBubbleAnchor(
            left = x - minX < right - x,
            verticalFraction = if (bottom == minY) .55f else (y - minY).toFloat() / (bottom - minY),
        )
    }

    fun position(anchor: CircleBubbleAnchor): CircleBubblePoint =
        CircleBubblePoint(if (anchor.left) minX else right, minY + ((bottom - minY) * anchor.verticalFraction.coerceIn(0f, 1f)).roundToInt())
}

internal enum class CircleOverlayMode(val returnsToBubble: Boolean) {
    BUBBLE(false),
    LASSO_ACTIVE(true),
    DIRECT_LASSO(false),
}
