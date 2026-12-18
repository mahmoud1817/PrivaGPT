package com.privagpt.mobile.features.keyboardtranslate

/** The OS may already place the IME outside its navigation area, so add only the overlap. */
internal object KeyboardViewport {
    fun uncoveredInset(systemInset: Int, alreadyOutside: Int): Int =
        (systemInset.coerceAtLeast(0) - alreadyOutside.coerceAtLeast(0)).coerceAtLeast(0)
}
