package com.privagpt.mobile.features.circlesearch

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.TextView
import com.privagpt.mobile.R
import kotlin.math.roundToInt

internal class CircleBubbleOverlay(
    private val context: Context,
    private val windows: WindowManager,
    private val onExpand: () -> Unit,
) {
    private var anchor = CircleBubbleAnchor()
    private var button: TextView? = null
    private val diameter get() = dp(52)
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()

    @Suppress("DEPRECATION")
    private fun limits(): CircleBubbleLimits {
        // FLAG_LAYOUT_IN_SCREEN uses the physical display axis from TOP | LEFT, not RTL START.
        val gap = dp(6)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windows.currentWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            CircleBubbleLimits(
                insets.left + gap,
                insets.top + gap,
                metrics.bounds.width() - insets.right - diameter - gap,
                metrics.bounds.height() - insets.bottom - diameter - gap,
            )
        } else {
            val size = Point().also { windows.defaultDisplay.getRealSize(it) }
            CircleBubbleLimits(gap, dp(30), size.x - diameter - gap, size.y - diameter - dp(48))
        }
    }

    fun show(): Boolean {
        if (button != null) return true
        val size = diameter
        val bounds = limits()
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) setFitInsetsTypes(0)
            val point = bounds.position(anchor)
            x = point.x
            y = point.y
            title = "PrivaGPT Circle Bubble"
        }
        val view = TextView(context).apply {
            text = "◯"
            textSize = 27f
            gravity = Gravity.CENTER
            contentDescription = context.getString(R.string.circle_bubble_start)
            minimumWidth = size
            minimumHeight = size
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xFF13405A.toInt())
                setStroke(dp(2), 0xFF63DBEB.toInt())
            }
            setOnClickListener { onExpand() }
        }
        val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        var pointer = -1
        var downX = 0f
        var downY = 0f
        var start = CircleBubblePoint(params.x, params.y)
        var dragged = false
        fun move(point: CircleBubblePoint) {
            params.x = point.x
            params.y = point.y
            runCatching { windows.updateViewLayout(view, params) }
        }
        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pointer = event.getPointerId(0)
                    downX = event.rawX
                    downY = event.rawY
                    start = CircleBubblePoint(params.x, params.y)
                    dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val index = event.findPointerIndex(pointer)
                    if (index >= 0) {
                        val dx = event.getRawX(index) - downX
                        val dy = event.getRawY(index) - downY
                        if (dx * dx + dy * dy >= slop * slop) dragged = true
                        if (dragged) move(bounds.clamp(CircleBubblePoint(start.x + dx.roundToInt(), start.y + dy.roundToInt())))
                    }
                    true
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    // A second finger is never a capture trigger.
                    dragged = true
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragged) {
                        anchor = bounds.snap(CircleBubblePoint(params.x, params.y))
                        move(bounds.position(anchor))
                    } else if (event.actionMasked == MotionEvent.ACTION_UP && event.getPointerId(0) == pointer) {
                        view.performClick()
                    }
                    pointer = -1
                    true
                }
                else -> true
            }
        }
        return runCatching { windows.addView(view, params) }.isSuccess.also { if (it) button = view }
    }

    fun hide(): Boolean {
        val view = button ?: return true
        val removed = runCatching { windows.removeViewImmediate(view) }.isSuccess || !view.isAttachedToWindow
        if (removed) button = null
        return removed
    }

    fun restoreAfterConfigurationChange(): Boolean = hide() && show()
}
