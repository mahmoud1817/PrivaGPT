package com.privagpt.mobile.features.focus

import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

enum class AmbientSoundKind(val labelAr: String, val emoji: String) {
    NONE("بدون صوت", "🔇"),
    BROWN_NOISE("ضوضاء دافئة (Brown)", "🤎"),
    GENTLE_RAIN("صوت مطر هادئ", "🌧️"),
    OCEAN_WAVES("أمواج البحر", "🌊"),
    GAMMA_40HZ("موجة تركيز 40Hz", "🧠")
}

data class PomodoroPreset(val labelAr: String, val workMinutes: Int, val breakMinutes: Int)

/**
 * Pure Kotlin Pomodoro timer helper & offline 16-bit PCM ambient soundscape synthesizer.
 */
object FocusSoundEngine {

    val PRESETS = listOf(
        PomodoroPreset("25/5 كلاسيك", 25, 5),
        PomodoroPreset("50/10 تركيز عميق", 50, 10),
        PomodoroPreset("15/3 مراجعة سريعة", 15, 3)
    )

    fun formatCountdown(secondsLeft: Int): String {
        val s = secondsLeft.coerceAtLeast(0)
        return "%02d:%02d".format(s / 60, s % 60)
    }

    /**
     * Generates a seamless mono 16-bit PCM loop buffer with smooth fade edges at [sampleRate].
     */
    fun synthesizeLoopBuffer(
        kind: AmbientSoundKind,
        sampleRate: Int = 16000,
        durationSec: Int = 2,
        amplitudeScale: Float = 0.65f
    ): ShortArray {
        val count = (sampleRate * durationSec.coerceIn(1, 5)).coerceAtLeast(1600)
        val out = ShortArray(count)
        if (kind == AmbientSoundKind.NONE) return out

        val scale = amplitudeScale.coerceIn(0.05f, 1.0f)
        var rng = 0x13579BDF
        fun nextFloat(): Float {
            rng = rng xor (rng shl 13)
            rng = rng xor (rng ushr 17)
            rng = rng xor (rng shl 5)
            return ((rng and 0xFFFF) / 32767.5f) - 1.0f
        }

        var brownState = 0.0
        var lpRain = 0.0
        val fadeSamples = minOf(400, count / 10)

        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate.toDouble()
            val sample = when (kind) {
                AmbientSoundKind.NONE -> 0.0
                AmbientSoundKind.BROWN_NOISE -> {
                    val white = nextFloat().toDouble()
                    brownState = (brownState * 0.985 + white * 0.095).coerceIn(-0.95, 0.95)
                    brownState * 1.4
                }
                AmbientSoundKind.GENTLE_RAIN -> {
                    val white = nextFloat().toDouble()
                    lpRain = lpRain * 0.72 + white * 0.28
                    val dropTrigger = if ((rng and 0x1FF) == 0) 0.25 else 0.0
                    val patter = lpRain * 0.55 + dropTrigger * nextFloat() * 0.35
                    patter.coerceIn(-0.95, 0.95)
                }
                AmbientSoundKind.OCEAN_WAVES -> {
                    val white = nextFloat().toDouble()
                    brownState = (brownState * 0.97 + white * 0.11).coerceIn(-0.95, 0.95)
                    val swell = 0.38 + 0.52 * (0.5 + 0.5 * sin(2.0 * PI * 0.5 * t))
                    (brownState * 1.45 * swell).coerceIn(-0.95, 0.95)
                }
                AmbientSoundKind.GAMMA_40HZ -> {
                    val carrier = sin(2.0 * PI * 200.0 * t)
                    val harmonic = 0.3 * sin(2.0 * PI * 240.0 * t)
                    val mod = 0.72 + 0.28 * sin(2.0 * PI * 40.0 * t)
                    ((carrier + harmonic) * 0.35 * mod).coerceIn(-0.95, 0.95)
                }
            }

            // Cosine edge cross-ramp so repeating loops never click
            val env = when {
                i < fadeSamples -> i.toDouble() / fadeSamples
                i >= count - fadeSamples -> (count - 1 - i).toDouble() / fadeSamples
                else -> 1.0
            }
            val pcm = (sample * env * scale * 22000.0).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            out[i] = pcm.toShort()
        }
        return out
    }
}
