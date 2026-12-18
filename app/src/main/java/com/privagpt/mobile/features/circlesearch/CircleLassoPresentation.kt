package com.privagpt.mobile.features.circlesearch

import android.graphics.Bitmap
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

private val CircleInk = listOf(Color(0xFF81F1DC), Color(0xFF76C6FF), Color(0xFFD5B4FF))
private val CircleBackdrop = Color(0xFF081221)

internal data class CircleLassoFrame(val bitmap: Bitmap, val geometry: CircleFrameGeometry)

/** DrawScope-only rendering; no access to selection actions, capture permissions or lifecycle. */
internal fun DrawScope.drawCircleLasso(
    frame: CircleLassoFrame?,
    viewportBounds: BoundingBoxPx?,
    isDrawing: Boolean,
    edgeAlpha: Float,
    strokePoints: List<LassoPoint>,
    hasSelection: Boolean,
    selectionReveal: Float,
) {
    if (frame != null && viewportBounds != null) {
        frame.geometry.projectViewport(viewportBounds)?.let { projection ->
            val pixels = projection.source
            val display = projection.visibleDisplay
            drawImage(
                image = frame.bitmap.asImageBitmap(),
                srcOffset = IntOffset(pixels.left, pixels.top),
                srcSize = IntSize(pixels.right - pixels.left, pixels.bottom - pixels.top),
                dstOffset = IntOffset(display.left - viewportBounds.left, display.top - viewportBounds.top),
                dstSize = IntSize(display.right - display.left, display.bottom - display.top)
            )
        }
    }
    if (isDrawing) drawRect(CircleBackdrop.copy(alpha = .11f))
    if (isDrawing && strokePoints.size <= 1) {
        val inset = 2.dp.toPx()
        if (size.width > inset * 2 && size.height > inset * 2) {
            val edge = Brush.linearGradient(CircleInk)
            drawRoundRect(
                brush = edge, alpha = edgeAlpha,
                topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2, size.height - inset * 2),
                cornerRadius = CornerRadius(23.dp.toPx()), style = Stroke(2.5.dp.toPx())
            )
        }
    }
    val lastPoint = strokePoints.lastOrNull() ?: return
    val tip = Offset(lastPoint.x, lastPoint.y)
    if (strokePoints.size == 1) {
        if (isDrawing) drawCircleTip(tip)
        return
    }

    val path = Path().apply {
        val first = strokePoints.first()
        moveTo(first.x, first.y)
        if (hasSelection) {
            fillType = PathFillType.EvenOdd
            // Result cutout stays on the actual polygon. Smoothing is only for the live ink.
            for (i in 1 until strokePoints.size) lineTo(strokePoints[i].x, strokePoints[i].y)
            close()
        } else {
            for (i in 1 until strokePoints.size) {
                val start = strokePoints[i - 1]
                val end = strokePoints[i]
                quadraticTo(start.x, start.y, (start.x + end.x) / 2f, (start.y + end.y) / 2f)
            }
            lineTo(lastPoint.x, lastPoint.y)
        }
    }
    val progress = selectionReveal.coerceIn(0f, 1f)
    if (hasSelection) {
        clipPath(path, clipOp = ClipOp.Difference) {
            drawRect(CircleBackdrop.copy(alpha = .11f + .43f * progress))
        }
    }

    // Anchor the blend to the gesture, so a small circle retains the full palette.
    val bounds = path.getBounds()
    val ink = Brush.linearGradient(
        CircleInk,
        start = bounds.topLeft,
        end = bounds.topLeft + Offset(bounds.width.coerceAtLeast(1f), bounds.height.coerceAtLeast(1f))
    )
    fun stroke(width: Float) = Stroke(width.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawPath(path, CircleBackdrop.copy(alpha = .54f), style = stroke(6.4f))
    drawPath(path, ink, alpha = .14f, style = stroke(9.5f))
    drawPath(path, ink, alpha = .3f, style = stroke(5.4f))
    drawPath(path, ink, style = stroke(2.6f))

    if (isDrawing && !hasSelection) drawCircleTip(tip)

    // A short, one-pass sheen follows the contour. No repeating pulse or geometry animation.
    if (hasSelection && progress > 0f && progress < 1f) {
        val measure = PathMeasure().apply { setPath(path, forceClosed = true) }
        if (measure.length > 0f) {
            val segment = Path()
            val head = measure.length * progress
            val tail = (head - measure.length * .21f).coerceAtLeast(0f)
            if (measure.getSegment(tail, head, segment, startWithMoveTo = true)) {
                val fade = sin(PI * progress).toFloat()
                drawPath(segment, Color(0xFFB6DAFF), alpha = .24f * fade, style = stroke(7f))
                drawPath(segment, Color(0xFFEAF9FF), alpha = .9f * fade, style = stroke(2.8f))
            }
        }
    }
}

private fun DrawScope.drawCircleTip(tip: Offset) {
    val haloRadius = 12.dp.toPx()
    drawCircle(
        brush = Brush.radialGradient(
            listOf(Color(0x665ADCFB), Color.Transparent),
            center = tip,
            radius = haloRadius
        ),
        radius = haloRadius,
        center = tip
    )
    drawCircle(Color(0xFFEAF9FF), radius = 2.4.dp.toPx(), center = tip)
}
