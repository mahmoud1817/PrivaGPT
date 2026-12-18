package com.privagpt.mobile.features.photostudio

import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class PhotoFilterPreset(val label: String, val subtitle: String) {
    ORIGINAL("🖼️ Original", "Unmodified image"),
    MAGIC_DOC_SCAN("📄 Doc Scan", "High-contrast crisp document & whiteboard"),
    VIVID_HDR("✨ Vivid Pop", "Enhanced saturation & clarity"),
    CLASSIC_BW("🖤 Mono B&W", "Balanced luminance grayscale"),
    WARM_CINEMA("🌅 Warm Cinema", "Golden warm color matrix"),
    PRIVACY_PIXELATE("🕵️ Privacy Redact", "Pixelates sensitive areas or custom finger boxes")
}

data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    fun normalized(): NormalizedRect {
        val l = min(left, right).coerceIn(0f, 0.97f)
        val t = min(top, bottom).coerceIn(0f, 0.97f)
        val r = max(max(left, right), l + 0.03f).coerceIn(l + 0.03f, 1f)
        val b = max(max(top, bottom), t + 0.03f).coerceIn(t + 0.03f, 1f)
        return NormalizedRect(l, t, r, b)
    }
}

enum class CropAspectPreset(val label: String, val ratioWH: Float?) {
    FREE("Free", null),
    SQUARE_1_1("1:1", 1f),
    PORTRAIT_4_5("4:5", 0.8f),
    WIDE_16_9("16:9", 16f / 9f)
}

/**
 * Pure Kotlin image studio math engine:
 * deterministic 4x5 color matrices, safe max-dimension scaling to keep 60fps without OOM,
 * and compression savings formatter.
 */
object PhotoStudioEngine {

    private const val LUM_R = 0.299f
    private const val LUM_G = 0.587f
    private const val LUM_B = 0.114f

    fun colorMatrixFor(preset: PhotoFilterPreset): FloatArray? = when (preset) {
        PhotoFilterPreset.ORIGINAL,
        PhotoFilterPreset.PRIVACY_PIXELATE -> null

        PhotoFilterPreset.CLASSIC_BW -> floatArrayOf(
            LUM_R, LUM_G, LUM_B, 0f, 0f,
            LUM_R, LUM_G, LUM_B, 0f, 0f,
            LUM_R, LUM_G, LUM_B, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )

        PhotoFilterPreset.MAGIC_DOC_SCAN -> {
            val contrast = 1.75f
            val translate = (-0.48f * contrast + 0.50f) * 255f
            floatArrayOf(
                LUM_R * contrast, LUM_G * contrast, LUM_B * contrast, 0f, translate,
                LUM_R * contrast, LUM_G * contrast, LUM_B * contrast, 0f, translate,
                LUM_R * contrast, LUM_G * contrast, LUM_B * contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        }

        PhotoFilterPreset.VIVID_HDR -> {
            val sat = 1.42f
            val invSat = 1f - sat
            val rW = LUM_R * invSat
            val gW = LUM_G * invSat
            val bW = LUM_B * invSat
            val c = 1.08f
            val t = -6f
            floatArrayOf(
                (rW + sat) * c, gW * c, bW * c, 0f, t,
                rW * c, (gW + sat) * c, bW * c, 0f, t,
                rW * c, gW * c, (bW + sat) * c, 0f, t,
                0f, 0f, 0f, 1f, 0f
            )
        }

        PhotoFilterPreset.WARM_CINEMA -> floatArrayOf(
            1.10f, 0f, 0f, 0f, 10f,
            0f, 1.03f, 0f, 0f, 4f,
            0f, 0f, 0.88f, 0f, -8f,
            0f, 0f, 0f, 1f, 0f
        )
    }

    fun calculateTargetDimensions(srcWidth: Int, srcHeight: Int, maxDimension: Int): Pair<Int, Int> {
        if (srcWidth <= 0 || srcHeight <= 0 || maxDimension <= 0) return 0 to 0
        val longest = max(srcWidth, srcHeight)
        if (longest <= maxDimension) return srcWidth to srcHeight
        val scale = maxDimension.toDouble() / longest.toDouble()
        val w = max(1, (srcWidth * scale).roundToInt())
        val h = max(1, (srcHeight * scale).roundToInt())
        return w to h
    }

    fun formatSizeComparison(originalBytes: Long, compressedBytes: Long): String {
        val safeOrigKb = max(1L, (originalBytes / 1024L))
        val safeCompKb = max(1L, (compressedBytes / 1024L))
        val pctDelta = if (originalBytes > 0L) {
            min(99, (((originalBytes - compressedBytes) * 100.0) / originalBytes.toDouble()).roundToInt())
        } else {
            0
        }
        val origLabel = String.format(Locale.US, "%,d KB", safeOrigKb)
        val compLabel = String.format(Locale.US, "%,d KB", safeCompKb)
        return if (pctDelta > 0) {
            "$origLabel → $compLabel (-$pctDelta%)"
        } else {
            "$origLabel → $compLabel"
        }
    }

    /** Returns `[left, top, cropWidth, cropHeight]` for centered cropping to [preset]. */
    fun computeCenterCropBounds(width: Int, height: Int, preset: CropAspectPreset): IntArray {
        val targetRatio = preset.ratioWH
        if (targetRatio == null || width <= 0 || height <= 0) {
            return intArrayOf(0, 0, max(0, width), max(0, height))
        }
        val srcRatio = width.toFloat() / height.toFloat()
        return if (srcRatio > targetRatio) {
            val cropH = height
            val cropW = (height * targetRatio).roundToInt().coerceIn(1, width)
            intArrayOf((width - cropW) / 2, 0, cropW, cropH)
        } else {
            val cropW = width
            val cropH = (width / targetRatio).roundToInt().coerceIn(1, height)
            intArrayOf(0, (height - cropH) / 2, cropW, cropH)
        }
    }
}
