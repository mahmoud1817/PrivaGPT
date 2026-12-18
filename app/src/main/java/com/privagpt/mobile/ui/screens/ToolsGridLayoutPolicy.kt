package com.privagpt.mobile.ui.screens

/** Allow two columns only when each can take a full title and its independent favorite target. */
internal fun toolsGridColumnCount(contentWidthDp: Float, fontScale: Float): Int {
    if (!contentWidthDp.isFinite() || contentWidthDp <= 0f) return 1
    val scale = if (fontScale.isFinite()) fontScale.coerceAtLeast(1f) else return 1
    val minCardWidth = 144f * scale
    val gapWidth = 8f
    return if (contentWidthDp >= 2 * minCardWidth + gapWidth) 2 else 1
}
