package com.privagpt.mobile.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mathematical WCAG 2.1 contrast verification across EVERY PrivaGPT theme
 * in BOTH Dark and Light modes, ensuring legible text, icons, buttons, and accents everywhere.
 */
class ThemeContrastTest {

    private fun contrastRatio(fg: Color, bg: Color): Double {
        val l1 = fg.luminance().toDouble()
        val l2 = bg.luminance().toDouble()
        val lighter = maxOf(l1, l2)
        val darker = minOf(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private val failures = mutableListOf<String>()

    private fun assertContrast(label: String, fg: Color, bg: Color, minRatio: Double) {
        val ratio = contrastRatio(fg, bg)
        if (ratio < minRatio) {
            failures += "$label contrast too low: %.2f (min %.2f)".format(ratio, minRatio)
        }
    }

    @Test
    fun `all themes pass WCAG AA contrast in both Dark and Light modes`() {
        failures.clear()
        val themes = listOf(EMERALD, AURORA, OCEAN, CYBER, DAYLIGHT)
        for (themeId in themes) {
            val modes = if (themeId == DAYLIGHT) listOf(true) else listOf(false, true)
            for (isLight in modes) {
                val spec = resolveThemeSpec(themeId, isLightOverride = isLight)
                val cs = spec.colorScheme
                val tag = "$themeId(${if (isLight) "LIGHT" else "DARK"})"

                // Core typography on background & all surface containers
                assertContrast("$tag onBackground/background", cs.onBackground, cs.background, 7.0)
                assertContrast("$tag onSurface/surface", cs.onSurface, cs.surface, 7.0)
                assertContrast("$tag onSurface/surfaceContainer", cs.onSurface, cs.surfaceContainer, 7.0)
                assertContrast("$tag onSurface/surfaceContainerHigh", cs.onSurface, cs.surfaceContainerHigh, 7.0)
                assertContrast("$tag onSurfaceVariant/surface", cs.onSurfaceVariant, cs.surface, 4.5)
                assertContrast("$tag onSurfaceVariant/surfaceContainer", cs.onSurfaceVariant, cs.surfaceContainer, 4.5)

                // Primary, Secondary, Tertiary, Error roles
                assertContrast("$tag onPrimary/primary", cs.onPrimary, cs.primary, 4.5)
                assertContrast("$tag onPrimaryContainer/primaryContainer", cs.onPrimaryContainer, cs.primaryContainer, 6.0)
                assertContrast("$tag onSecondary/secondary", cs.onSecondary, cs.secondary, 4.5)
                assertContrast("$tag onSecondaryContainer/secondaryContainer", cs.onSecondaryContainer, cs.secondaryContainer, 6.0)
                assertContrast("$tag onTertiary/tertiary", cs.onTertiary, cs.tertiary, 4.5)
                assertContrast("$tag onTertiaryContainer/tertiaryContainer", cs.onTertiaryContainer, cs.tertiaryContainer, 6.0)
                assertContrast("$tag onError/error", cs.onError, cs.error, 4.5)
                assertContrast("$tag onErrorContainer/errorContainer", cs.onErrorContainer, cs.errorContainer, 6.0)

                // Interactive accents readable as text/icons on surface & surfaceContainer
                assertContrast("$tag primary/surface", cs.primary, cs.surface, 4.5)
                assertContrast("$tag secondary/surface", cs.secondary, cs.surface, 4.5)
                assertContrast("$tag accentEmerald/surface", spec.accentEmerald, cs.surface, 4.5)
                assertContrast("$tag accentCyan/surface", spec.accentCyan, cs.surface, 4.5)
                assertContrast("$tag accentIndigo/surface", spec.accentIndigo, cs.surface, 4.5)
                assertContrast("$tag accentAmber/surface", spec.accentAmber, cs.surface, 4.5)
                assertContrast("$tag accentCrimson/surface", spec.accentCrimson, cs.surface, 4.5)
                assertContrast("$tag accentEmerald/surfaceContainer", spec.accentEmerald, cs.surfaceContainer, 4.5)
                assertContrast("$tag accentCyan/surfaceContainer", spec.accentCyan, cs.surfaceContainer, 4.5)
                assertContrast("$tag accentAmber/surfaceContainer", spec.accentAmber, cs.surfaceContainer, 4.5)
                assertContrast("$tag accentCrimson/surfaceContainer", spec.accentCrimson, cs.surfaceContainer, 4.5)

                // Dynamic onAccentColor helper for solid accent buttons
                for ((name, accent) in listOf(
                    "emerald" to spec.accentEmerald,
                    "cyan" to spec.accentCyan,
                    "indigo" to spec.accentIndigo,
                    "amber" to spec.accentAmber,
                    "crimson" to spec.accentCrimson
                )) {
                    assertContrast("$tag onAccent($name)", onAccentColor(accent), accent, 4.5)
                }
            }
        }
        assertTrue("WCAG contrast failures:\n${failures.joinToString("\n")}", failures.isEmpty())
    }
}
