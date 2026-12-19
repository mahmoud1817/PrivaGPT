package com.privagpt.mobile.ui.theme

import android.animation.ValueAnimator
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

internal const val SYSTEM_AUTO = "system"
internal const val AURORA = "aurora"
internal const val EMERALD = "emerald"
internal const val DAYLIGHT = "daylight"
internal const val CYBER = "cyber"
internal const val OCEAN = "ocean"

@Composable
internal fun ThemeBackdrop(modifier: Modifier = Modifier) {
    val spec = LocalThemeSpec.current
    val stars = remember {
        val random = Random(91)
        List(44) { Triple(random.nextFloat(), random.nextFloat() * 0.72f, random.nextFloat()) }
    }
    val paths = remember { List(3) { Path() } }

    Spacer(modifier.fillMaxSize().background(spec.colorScheme.background).drawWithCache {
        if (size.minDimension <= 0f) return@drawWithCache onDrawBehind {}
        if (spec.isLight) {
            val topWash = when (spec.id) {
                AURORA -> listOf(Color(0xFFCCFBF1).copy(alpha = 0.55f), Color(0xFFEDE9FE).copy(alpha = 0.30f), Color.Transparent)
                OCEAN -> listOf(Color(0xFFBAE6FD).copy(alpha = 0.50f), Color(0xFFCCFBF1).copy(alpha = 0.25f), Color.Transparent)
                CYBER -> listOf(Color(0xFFEDE9FE).copy(alpha = 0.60f), Color(0xFFCFFAFE).copy(alpha = 0.28f), Color.Transparent)
                else -> listOf(Color(0xFFD1FAE5).copy(alpha = 0.55f), Color.Transparent)
            }
            val lightWash = Brush.verticalGradient(
                colors = topWash,
                startY = 0f,
                endY = size.height * 0.38f
            )
            return@drawWithCache onDrawBehind {
                drawRect(brush = lightWash)
            }
        }
        when (spec.id) {
            AURORA -> {
                val auroraColors = listOf(Color(0xFF78F4D2), Color(0xFF91A5FF), Color(0xFFE7A8F3))
                val greenGlow = Brush.radialGradient(
                    colors = listOf(Color(0xFF174B45).copy(alpha = 0.34f), Color.Transparent),
                    center = Offset(size.width * 0.28f, size.height * 0.14f),
                    radius = size.width * 0.9f
                )
                val violetGlow = Brush.radialGradient(
                    colors = listOf(Color(0xFF422F72).copy(alpha = 0.30f), Color.Transparent),
                    center = Offset(size.width * 0.82f, size.height * 0.26f),
                    radius = size.width * 0.85f
                )
                val ribbonBrushes = auroraColors.map { color ->
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, color.copy(alpha = 0.14f)),
                        startY = 0f,
                        endY = size.height * 0.34f
                    )
                }
                onDrawBehind {
                    val t = 0.6f
                    // Soft upper radial nebula
                    drawCircle(
                        brush = greenGlow,
                        center = Offset(size.width * 0.28f, size.height * 0.14f),
                        radius = size.width * 0.9f
                    )
                    drawCircle(
                        brush = violetGlow,
                        center = Offset(size.width * 0.82f, size.height * 0.26f),
                        radius = size.width * 0.85f
                    )
                    // Twinkling stars
                    stars.forEachIndexed { idx, (sx, sy, sizeSeed) ->
                        val alpha = (0.18f + 0.28f * (0.5f + 0.5f * cos(t + idx * 0.7f))).coerceIn(0.08f, 0.52f)
                        val radius = (0.7f + sizeSeed * 1.1f).dp.toPx()
                        drawCircle(
                            color = Color.White.copy(alpha = alpha),
                            radius = radius,
                            center = Offset(sx * size.width, sy * size.height)
                        )
                    }
                    // Subtle drifting northern lights ribbons across upper sky
                    for ((i, p) in paths.withIndex()) {
                        p.reset()
                        fun yAt(x: Float): Float = size.height * (0.12f + i * 0.055f +
                            0.035f * sin(5f * x + t + i * 0.6f) + 0.018f * cos(8f * x - t))
                        for (step in 0..48) {
                            val x = step / 48f
                            if (step == 0) p.moveTo(0f, yAt(x)) else p.lineTo(x * size.width, yAt(x))
                        }
                        for (step in 48 downTo 0) {
                            val x = step / 48f
                            val spread = size.height * (0.025f + 0.06f * sin(PI.toFloat() * x))
                            p.lineTo(x * size.width, yAt(x) - spread)
                        }
                        p.close()
                        drawPath(
                            path = p,
                            brush = ribbonBrushes[i]
                        )
                    }
                }
            }
            CYBER -> {
                val topGlow = Brush.radialGradient(
                    colors = listOf(Color(0xFFC084FC).copy(alpha = 0.16f), Color.Transparent),
                    center = Offset(size.width * 0.85f, size.height * 0.08f),
                    radius = size.width * 0.75f
                )
                val bottomGlow = Brush.radialGradient(
                    colors = listOf(Color(0xFF22D3EE).copy(alpha = 0.12f), Color.Transparent),
                    center = Offset(size.width * 0.12f, size.height * 0.88f),
                    radius = size.width * 0.7f
                )
                onDrawBehind {
                    val t = 0.6f
                    // True AMOLED with subtle neon grid + magenta/cyan corner glow
                    drawCircle(
                        brush = topGlow,
                        center = Offset(size.width * 0.85f, size.height * 0.08f),
                        radius = size.width * 0.75f
                    )
                    drawCircle(
                        brush = bottomGlow,
                        center = Offset(size.width * 0.12f, size.height * 0.88f),
                        radius = size.width * 0.7f
                    )
                    val gridStep = 44.dp.toPx()
                    val gridAlpha = 0.04f + 0.02f * sin(t)
                    var gx = 0f
                    while (gx < size.width) {
                        drawLine(Color(0xFF22D3EE).copy(alpha = gridAlpha), Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
                        gx += gridStep
                    }
                    var gy = 0f
                    while (gy < size.height) {
                        drawLine(Color(0xFFC084FC).copy(alpha = gridAlpha), Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
                        gy += gridStep
                    }
                }
            }
            OCEAN -> {
                val surfaceGlow = Brush.verticalGradient(
                    colors = listOf(Color(0xFF0C2D48).copy(alpha = 0.45f), Color.Transparent),
                    startY = 0f,
                    endY = size.height * 0.42f
                )
                val waveBrush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF38BDF8).copy(alpha = 0.11f), Color.Transparent),
                    endY = size.height * 0.25f
                )
                onDrawBehind {
                    val t = 0.6f
                    // Abyssal caustic wave sheen
                    drawRect(
                        brush = surfaceGlow
                    )
                    val wave = paths[0]
                    wave.reset()
                    fun wy(x: Float): Float = size.height * (0.20f + 0.025f * sin(4.5f * x + t))
                    wave.moveTo(0f, 0f)
                    for (step in 0..40) {
                        val x = step / 40f
                        wave.lineTo(x * size.width, wy(x))
                    }
                    wave.lineTo(size.width, 0f)
                    wave.close()
                    drawPath(
                        wave,
                        waveBrush
                    )
                }
            }
            DAYLIGHT -> {
                val daylightWash = Brush.verticalGradient(
                    colors = listOf(Color(0xFFE6F4EF).copy(alpha = 0.75f), Color.Transparent),
                    startY = 0f,
                    endY = size.height * 0.36f
                )
                onDrawBehind {
                    drawRect(
                        brush = daylightWash
                    )
                }
            }
            else -> {
                val emeraldGlow = Brush.radialGradient(
                    colors = listOf(Color(0xFF10B981).copy(alpha = 0.10f), Color.Transparent),
                    center = Offset(size.width * 0.5f, 0f),
                    radius = size.width * 0.9f
                )
                onDrawBehind {
                    drawCircle(
                        brush = emeraldGlow,
                        center = Offset(size.width * 0.5f, 0f),
                        radius = size.width * 0.9f
                    )
                }
            }
        }
    })
}

/** Fade the old screen out before replacing it. Only one screen owns effects at a time. */
@Composable
internal fun PrivaDestinationTransition(
    destination: Int,
    modifier: Modifier = Modifier,
    content: @Composable (Int) -> Unit
) {
    val motion = !LocalReducedMotion.current && ValueAnimator.areAnimatorsEnabled()
    val shown = remember { mutableIntStateOf(destination) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(destination, motion) {
        if (!motion) {
            shown.intValue = destination
            progress.snapTo(1f)
        } else {
            if (shown.intValue != destination) {
                if (progress.value > 0.04f) {
                    progress.animateTo(0.04f, tween(78, easing = LinearEasing))
                }
                shown.intValue = destination
            }
            if (progress.value < 1f) progress.animateTo(1f, tween(142, easing = FastOutSlowInEasing))
        }
    }
    Box(modifier.graphicsLayer {
        alpha = if (motion) progress.value else 1f
    }) {
        content(if (motion) shown.intValue else destination)
    }
}

@Composable
internal fun Modifier.privaAdaptiveResize(): Modifier =
    if (LocalReducedMotion.current || !ValueAnimator.areAnimatorsEnabled()) this
    else animateContentSize(animationSpec = tween(180, easing = FastOutSlowInEasing))

/** Rich northern sky header used in Empty Chat & Aurora previews. */
@Composable
internal fun AuroraSky() {
    val spec = LocalThemeSpec.current
    val isLight = spec.isLight
    val animate = !LocalReducedMotion.current && ValueAnimator.areAnimatorsEnabled()
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(animate) {
        if (animate) reveal.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
    }
    val stars = remember {
        val random = Random(42)
        List(38) { Offset(random.nextFloat(), random.nextFloat() * 0.85f) }
    }
    val colors = remember(isLight) {
        if (isLight) listOf(Color(0xFF0D9488), Color(0xFF6366F1), Color(0xFFA855F7))
        else listOf(Color(0xFF78F4D2), Color(0xFF91A5FF), Color(0xFFE7A8F3))
    }
    val curtains = remember { List(3) { Path() } }
    Spacer(Modifier.fillMaxWidth().height(124.dp).drawWithCache {
        val ribbonAlpha = if (isLight) 0.24f else 0.48f
        val brushes = colors.map { color ->
            Brush.verticalGradient(listOf(Color.Transparent, color.copy(alpha = ribbonAlpha)), endY = size.height * 0.78f)
        }
        onDrawBehind {
            val t = if (animate) reveal.value * 0.45f else 0.45f
            if (!isLight) {
                stars.forEachIndexed { i, star ->
                    val glow = 0.45f + 0.30f * cos(t + i)
                    drawCircle(
                        Color.White.copy(alpha = glow),
                        if (i % 6 == 0) 1.25.dp.toPx() else 0.7.dp.toPx(),
                        Offset(star.x * size.width, star.y * size.height)
                    )
                }
            }
            for ((i, curtain) in curtains.withIndex()) {
                curtain.reset()
                fun heightAt(x: Float): Float = size.height * (0.5f + i * 0.055f +
                    0.18f * sin(6f * x + t + i * 0.48f) + 0.08f * cos(10f * x - t))
                for (step in 0..64) {
                    val x = step / 64f
                    if (step == 0) curtain.moveTo(0f, heightAt(x)) else curtain.lineTo(size.width * x, heightAt(x))
                }
                for (step in 64 downTo 0) {
                    val x = step / 64f
                    val spread = size.height * (0.04f + 0.30f * sin(PI.toFloat() * x))
                    curtain.lineTo(size.width * x, heightAt(x) - spread)
                }
                curtain.close()
                drawPath(
                    curtain,
                    brushes[i]
                )
            }
        }
    })
}

@Composable
internal fun Modifier.auroraTabIcon(selected: Boolean): Modifier {
    if (LocalReducedMotion.current || !ValueAnimator.areAnimatorsEnabled()) return this
    val target = if (selected) 1.055f else 1f
    val scale = animateFloatAsState(
        targetValue = target,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "Navigation selection"
    )
    return graphicsLayer { scaleX = scale.value; scaleY = scale.value }
}

@Composable
internal fun AuroraPulse(
    color: Color = MaterialTheme.colorScheme.primary,
    amplitudeScale: Float = 1f
) {
    val beat = if (!LocalReducedMotion.current && ValueAnimator.areAnimatorsEnabled()) {
        rememberInfiniteTransition(label = "Reply pending").animateFloat(
            initialValue = 0f,
            targetValue = (2 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(1350, easing = LinearEasing)),
            label = "Pulse"
        )
    } else null
    Canvas(Modifier.size(width = 36.dp, height = 18.dp)) {
        for (i in 0..4) {
            val amplitude = (0.48f + 0.38f * sin((beat?.value ?: 0f) - i * 0.85f)) * amplitudeScale.coerceIn(0.4f, 1.3f)
            val x = size.width * (i + 0.5f) / 5
            val dy = (size.height * amplitude / 2).coerceAtLeast(2.dp.toPx())
            drawLine(
                color = color,
                start = Offset(x, center.y - dy),
                end = Offset(x, center.y + dy),
                strokeWidth = 2.2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
internal fun Modifier.themeCardBorder(shape: Shape = MaterialTheme.shapes.medium): Modifier {
    val spec = LocalThemeSpec.current
    if (spec.cardBorderColors.size < 2) return this
    return border(
        width = 1.dp,
        brush = Brush.linearGradient(spec.cardBorderColors),
        shape = shape
    )
}
