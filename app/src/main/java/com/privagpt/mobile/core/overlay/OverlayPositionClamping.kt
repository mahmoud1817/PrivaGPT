package com.privagpt.mobile.core.overlay

/** Clamps a WindowManager gravity offset against the actual visible travel range. */
internal object OverlayPositionClamping {
    fun axis(offset: Int, window: Int, content: Int, alignment: Alignment): Int {
        val travel = (window.coerceAtLeast(0) - content.coerceAtLeast(0)).coerceAtLeast(0)
        return when (alignment) {
            Alignment.EDGE -> offset.coerceIn(0, travel)
            Alignment.CENTER -> {
                val leading = travel / 2
                offset.coerceIn(-leading, travel - leading)
            }
        }
    }

    enum class Alignment { EDGE, CENTER }
}
