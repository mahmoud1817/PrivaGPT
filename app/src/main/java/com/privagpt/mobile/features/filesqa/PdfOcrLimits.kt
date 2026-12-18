package com.privagpt.mobile.features.filesqa

import kotlin.math.sqrt

internal const val OCR_PDF_MAX_PAGES = 30
internal const val OCR_MAX_RASTER_PAGES = 12
internal const val OCR_SOFT_DEADLINE_MS = 45_000L
internal const val OCR_MAX_LONG_EDGE = 2_000
internal const val OCR_MAX_PIXELS = 2_600_000L

internal fun ocrRasterSize(width: Int, height: Int): Pair<Int, Int> {
    require(width > 0 && height > 0)
    val scale = minOf(
        OCR_MAX_LONG_EDGE.toDouble() / maxOf(width, height),
        sqrt(OCR_MAX_PIXELS.toDouble() / width / height)
    )
    val outWidth = (width * scale).toInt().coerceAtLeast(1)
    val outHeight = (height * scale).toInt().coerceAtLeast(1)
    return outWidth to outHeight
}
