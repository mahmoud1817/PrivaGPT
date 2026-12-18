package com.privagpt.mobile.features.colorstudio

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.roundToInt

enum class WcagGrade(val labelAr: String) {
    AAA("ممتاز جداً (AAA ≥ 7.0)"),
    AA("قياسي مريح للقراءة (AA ≥ 4.5)"),
    AA_LARGE("مناسب للعناوين الكبيرة فقط (AA ≥ 3.0)"),
    FAIL("ضعيف التباين (< 3.0)")
}

data class HslColor(val h: Int, val s: Int, val l: Int)

data class ColorHarmonies(
    val complementaryHex: String,
    val triadicHex1: String,
    val triadicHex2: String,
    val analogousHex1: String,
    val analogousHex2: String
)

/**
 * Pure Kotlin ARGB <-> HEX <-> HSL color math, WCAG 2.1 contrast checker,
 * color harmony generator, and fast palette quantizer.
 */
object ColorStudioEngine {

    fun rgbToInt(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or ((r.coerceIn(0, 255)) shl 16) or ((g.coerceIn(0, 255)) shl 8) or b.coerceIn(0, 255)

    fun toHex(argb: Int): String {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return "#%02X%02X%02X".format(r, g, b)
    }

    fun parseHex(raw: String): Int? {
        val clean = raw.trim().removePrefix("#")
        if (clean.length != 6 && clean.length != 8) return null
        val parsed = clean.toLongOrNull(16) ?: return null
        val rgb = if (clean.length == 6) (0xFF000000L or parsed) else parsed
        return rgb.toInt()
    }

    fun rgbToHsl(argb: Int): HslColor {
        val r = ((argb ushr 16) and 0xFF) / 255.0
        val g = ((argb ushr 8) and 0xFF) / 255.0
        val b = (argb and 0xFF) / 255.0
        val cMax = max(r, max(g, b))
        val cMin = min(r, min(g, b))
        val delta = cMax - cMin
        val l = (cMax + cMin) / 2.0
        val s = if (delta == 0.0) 0.0 else delta / (1.0 - abs(2.0 * l - 1.0))
        val hRaw = when {
            delta == 0.0 -> 0.0
            cMax == r -> 60.0 * (((g - b) / delta) % 6.0)
            cMax == g -> 60.0 * (((b - r) / delta) + 2.0)
            else -> 60.0 * (((r - g) / delta) + 4.0)
        }
        val h = ((hRaw % 360.0) + 360.0) % 360.0
        return HslColor(h.roundToInt() % 360, (s * 100.0).roundToInt(), (l * 100.0).roundToInt())
    }

    fun hslToArgb(hDeg: Int, sPct: Int, lPct: Int): Int {
        val h = ((hDeg % 360) + 360) % 360 / 360.0
        val s = sPct.coerceIn(0, 100) / 100.0
        val l = lPct.coerceIn(0, 100) / 100.0
        if (s == 0.0) {
            val v = (l * 255.0).roundToInt()
            return rgbToInt(v, v, v)
        }
        val q = if (l < 0.5) l * (1.0 + s) else l + s - l * s
        val p = 2.0 * l - q
        fun hue2rgb(tRaw: Double): Double {
            var t = tRaw
            if (t < 0.0) t += 1.0
            if (t > 1.0) t -= 1.0
            return when {
                t < 1.0 / 6.0 -> p + (q - p) * 6.0 * t
                t < 1.0 / 2.0 -> q
                t < 2.0 / 3.0 -> p + (q - p) * (2.0 / 3.0 - t) * 6.0
                else -> p
            }
        }
        return rgbToInt(
            (hue2rgb(h + 1.0 / 3.0) * 255.0).roundToInt(),
            (hue2rgb(h) * 255.0).roundToInt(),
            (hue2rgb(h - 1.0 / 3.0) * 255.0).roundToInt()
        )
    }

    fun relativeLuminance(argb: Int): Double {
        fun lin(c: Int): Double {
            val v = c / 255.0
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        val r = lin((argb ushr 16) and 0xFF)
        val g = lin((argb ushr 8) and 0xFF)
        val b = lin(argb and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    fun contrastRatio(fgArgb: Int, bgArgb: Int): Double {
        val l1 = relativeLuminance(fgArgb)
        val l2 = relativeLuminance(bgArgb)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return round(((lighter + 0.05) / (darker + 0.05)) * 100.0) / 100.0
    }

    fun wcagGrade(ratio: Double): WcagGrade = when {
        ratio >= 7.0 -> WcagGrade.AAA
        ratio >= 4.5 -> WcagGrade.AA
        ratio >= 3.0 -> WcagGrade.AA_LARGE
        else -> WcagGrade.FAIL
    }

    fun buildHarmonies(argb: Int): ColorHarmonies {
        val hsl = rgbToHsl(argb)
        return ColorHarmonies(
            complementaryHex = toHex(hslToArgb(hsl.h + 180, hsl.s, hsl.l)),
            triadicHex1 = toHex(hslToArgb(hsl.h + 120, hsl.s, hsl.l)),
            triadicHex2 = toHex(hslToArgb(hsl.h + 240, hsl.s, hsl.l)),
            analogousHex1 = toHex(hslToArgb(hsl.h + 30, hsl.s, hsl.l)),
            analogousHex2 = toHex(hslToArgb(hsl.h - 30, hsl.s, hsl.l))
        )
    }

    fun extractPalette(pixels: IntArray, maxColors: Int = 6): List<Int> {
        if (pixels.isEmpty()) return emptyList()
        val buckets = HashMap<Int, LongArray>(64) // key -> [count, rSum, gSum, bSum]
        val step = max(1, pixels.size / 4000)
        var i = 0
        while (i < pixels.size) {
            val px = pixels[i]
            val a = (px ushr 24) and 0xFF
            if (a >= 128) {
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                val quantizedKey = ((r ushr 5) shl 6) or ((g ushr 5) shl 3) or (b ushr 5)
                val acc = buckets.getOrPut(quantizedKey) { LongArray(4) }
                acc[0]++
                acc[1] += r
                acc[2] += g
                acc[3] += b
            }
            i += step
        }
        return buckets.values
            .sortedByDescending { it[0] }
            .take(maxColors.coerceIn(1, 12))
            .map { acc ->
                val cnt = acc[0].coerceAtLeast(1L)
                rgbToInt((acc[1] / cnt).toInt(), (acc[2] / cnt).toInt(), (acc[3] / cnt).toInt())
            }
    }
}
