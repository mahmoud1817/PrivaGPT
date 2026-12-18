package com.privagpt.mobile.features.imgcompress

import kotlin.math.max
import kotlin.math.roundToInt

enum class CompressOutputFormat(val label: String, val ext: String, val mime: String) {
    JPEG("JPEG", "jpg", "image/jpeg"),
    WEBP("WebP", "webp", "image/webp"),
    PNG("PNG (Lossless)", "png", "image/png")
}

/**
 * Pure Kotlin geometric downscale & binary-search target-KB compression helper.
 */
object ImageCompressorEngine {

    fun computeTargetDimensions(origW: Int, origH: Int, maxEdgePx: Int): Pair<Int, Int> {
        if (origW <= 0 || origH <= 0) return 1 to 1
        val limit = maxEdgePx.coerceIn(128, 4096)
        val maxSide = max(origW, origH)
        if (maxSide <= limit) return origW to origH
        val scale = limit.toDouble() / maxSide.toDouble()
        return (origW * scale).roundToInt().coerceAtLeast(1) to (origH * scale).roundToInt().coerceAtLeast(1)
    }

    fun computeSavedPercent(beforeBytes: Long, afterBytes: Long): Int {
        if (beforeBytes <= 0L) return 0
        val saved = ((beforeBytes - afterBytes) * 100.0) / beforeBytes.toDouble()
        return saved.roundToInt().coerceIn(-100, 99)
    }

    fun findBestQualityWithinLimit(
        targetBytes: Int,
        minQuality: Int = 25,
        maxQuality: Int = 95,
        measureSizeForQuality: (Int) -> Int
    ): Pair<Int, Int> {
        var lo = minQuality.coerceIn(10, 95)
        var hi = maxQuality.coerceIn(lo, 100)
        var bestQ = lo
        var bestSize = measureSizeForQuality(lo)
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val sz = measureSizeForQuality(mid)
            if (sz <= targetBytes) {
                bestQ = mid
                bestSize = sz
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return bestQ to bestSize
    }
}
