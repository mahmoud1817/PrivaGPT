package com.privagpt.mobile.features.soundmeter

import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin

enum class ToneWaveform(val labelAr: String) {
    SINE("موجة نقية (Sine)"),
    SQUARE("موجة مربعة (Square)"),
    WATER_EJECT("💦 طرد الماء (165Hz نبضي)")
}

/**
 * Pure Kotlin SPL decibel calibration math and mono 16-bit PCM tone / speaker water-eject synthesizer.
 */
object SoundDecibelEngine {

    fun rmsToDbSpl(rmsNormalized: Double, refOffsetDb: Double = 92.0): Double {
        val safeRms = rmsNormalized.coerceAtLeast(1e-5)
        val db = 20.0 * log10(safeRms) + refOffsetDb
        return round(db.coerceIn(20.0, 115.0) * 10.0) / 10.0
    }

    fun environmentLabelAr(db: Double): String = when {
        db < 38.0 -> "🤫 هدوء تام / مكتبة"
        db < 55.0 -> "🏡 صوت غرف هادئ"
        db < 72.0 -> "💬 محادثة أو مكتب نشط"
        db < 85.0 -> "🚗 شارع مزدحم"
        else -> "⚠️ ضجيج مرتفع جداً!"
    }

    fun synthesizeToneBuffer(
        freqHz: Double,
        waveform: ToneWaveform,
        sampleRate: Int = 22050,
        amplitude: Float = 0.55f,
        durationMs: Int = 500
    ): ShortArray {
        val count = ((sampleRate * durationMs.coerceIn(50, 2000)) / 1000).coerceAtLeast(256)
        val out = ShortArray(count)
        val effectiveFreq = if (waveform == ToneWaveform.WATER_EJECT) 165.0 else freqHz.coerceIn(40.0, 18_000.0)
        val scale = amplitude.coerceIn(0.05f, 0.95f) * 28_000.0

        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate.toDouble()
            val s = sin(2.0 * PI * effectiveFreq * t)
            val raw = when (waveform) {
                ToneWaveform.SINE -> s
                ToneWaveform.SQUARE -> if (s >= 0.0) 0.7 else -0.7
                ToneWaveform.WATER_EJECT -> {
                    val pulse = 0.55 + 0.45 * sin(2.0 * PI * 7.0 * t)
                    s * pulse
                }
            }
            out[i] = (raw * scale).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }
}
