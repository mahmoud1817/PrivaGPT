package com.privagpt.mobile.features.circlesearch

internal enum class CircleOverlayPhase(val showsSheet: Boolean) {
    CAPTURING(false), DRAWING(false), UNAVAILABLE(false), RESULTS(true), MANUAL(true)
}

internal fun circlePhaseAfterCapture(captured: Boolean): CircleOverlayPhase =
    if (captured) CircleOverlayPhase.DRAWING else CircleOverlayPhase.UNAVAILABLE

/** A tap, a straight horizontal/vertical swipe, or invalid points cannot open results. */
internal fun hasCircleSelectionSpan(points: List<LassoPoint>, minimumSpan: Float): Boolean {
    if (points.size < 2 || points.any { !it.x.isFinite() || !it.y.isFinite() }) return false
    return points.maxOf { it.x } - points.minOf { it.x } >= minimumSpan &&
        points.maxOf { it.y } - points.minOf { it.y } >= minimumSpan
}

internal enum class CircleSearchProvider(val appPackage: String, val queryPrefix: String) {
    GOOGLE("com.google.android.googlequicksearchbox", "https://www.google.com/search?q="),
    BING("com.microsoft.bing", "https://www.bing.com/search?q=")
}
