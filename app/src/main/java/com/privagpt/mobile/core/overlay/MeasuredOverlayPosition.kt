package com.privagpt.mobile.core.overlay

import android.view.View
import android.view.WindowManager

/** Offset restoration keeps the desired drag position even when a larger layout must clamp it. */
internal class MeasuredOverlayPosition(
    private val view: View,
    private val wm: WindowManager,
    private val params: WindowManager.LayoutParams,
    private val alignment: OverlayPositionClamping.Alignment,
    private val onUnavailable: () -> Unit,
) {
    var desiredX = params.x
        private set
    var desiredY = params.y
        private set

    fun drag(dx: Int, dy: Int) {
        desiredX = params.x + dx
        desiredY = params.y + dy
        update(resetDesired = true)
    }

    fun restore() = update(resetDesired = false)

    private fun update(resetDesired: Boolean) {
        if (!view.isAttachedToWindow || view.width == 0 || view.height == 0) return
        // Use the overlay's own frame; resources.displayMetrics may be a stale app-window size.
        val frame = android.graphics.Rect()
        view.getWindowVisibleDisplayFrame(frame)
        if (frame.isEmpty) return
        val x = OverlayPositionClamping.axis(desiredX, frame.width(), view.width, alignment)
        val y = OverlayPositionClamping.axis(desiredY, frame.height(), view.height, OverlayPositionClamping.Alignment.EDGE)
        if (resetDesired) {
            desiredX = x
            desiredY = y
        }
        if (params.x == x && params.y == y) return
        params.x = x
        params.y = y
        try {
            wm.updateViewLayout(view, params)
        } catch (_: SecurityException) {
            onUnavailable()
        } catch (_: IllegalArgumentException) {
            onUnavailable()
        }
    }
}
