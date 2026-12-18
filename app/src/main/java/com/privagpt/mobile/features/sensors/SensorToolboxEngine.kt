package com.privagpt.mobile.features.sensors

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.round
import kotlin.math.sqrt

/**
 * Pure Kotlin accelerometer spirit-level geometry, compass sector classifier,
 * and magnetometer flux analyzer.
 */
object SensorToolboxEngine {

    fun computeTiltDeg(ax: Float, ay: Float, az: Float): Pair<Double, Double> {
        val pitchRad = atan2(ax.toDouble(), sqrt((ay * ay + az * az).toDouble()).coerceAtLeast(1e-6))
        val rollRad = atan2(ay.toDouble(), sqrt((ax * ax + az * az).toDouble()).coerceAtLeast(1e-6))
        val pitch = round((pitchRad * 180.0 / PI) * 10.0) / 10.0
        val roll = round((rollRad * 180.0 / PI) * 10.0) / 10.0
        return pitch to roll
    }

    fun isLevelFlat(pitchDeg: Double, rollDeg: Double, toleranceDeg: Double = 1.8): Boolean =
        abs(pitchDeg) <= toleranceDeg && abs(rollDeg) <= toleranceDeg

    fun computeMagneticFieldMicroTesla(mx: Float, my: Float, mz: Float): Double {
        val mag = sqrt((mx * mx + my * my + mz * mz).toDouble())
        return round(mag * 10.0) / 10.0
    }

    fun classifyMagneticFieldAr(uT: Double): String = when {
        uT < 15.0 -> "ضعيف جداً"
        uT <= 68.0 -> "مجال طبيعي للأرض (~25–65 µT)"
        uT <= 120.0 -> "تشويش مغناطيسي خفيف"
        else -> "🧲 قرب معدن أو مغناطيس قوي!"
    }

    fun classifyMagneticFieldEn(uT: Double): String = when {
        uT < 15.0 -> "Very weak"
        uT <= 68.0 -> "Normal Earth field (~25–65 µT)"
        uT <= 120.0 -> "Mild magnetic interference"
        else -> "🧲 Strong magnet or metal nearby!"
    }

    fun normalizeAzimuthDeg(rad: Float): Double {
        val deg = (rad * 180.0 / PI)
        val norm = ((deg % 360.0) + 360.0) % 360.0
        return round(norm * 10.0) / 10.0
    }

    fun sectorNameAr(azimuthDeg: Double): String {
        val norm = ((azimuthDeg % 360.0) + 360.0) % 360.0
        return when {
            norm < 22.5 || norm >= 337.5 -> "شمال (N)"
            norm < 67.5 -> "شمال شرق (NE)"
            norm < 112.5 -> "شرق (E)"
            norm < 157.5 -> "جنوب شرق (SE)"
            norm < 202.5 -> "جنوب (S)"
            norm < 247.5 -> "جنوب غرب (SW)"
            norm < 292.5 -> "غرب (W)"
            else -> "شمال غرب (NW)"
        }
    }

    fun sectorNameEn(azimuthDeg: Double): String {
        val norm = ((azimuthDeg % 360.0) + 360.0) % 360.0
        return when {
            norm < 22.5 || norm >= 337.5 -> "North (N)"
            norm < 67.5 -> "Northeast (NE)"
            norm < 112.5 -> "East (E)"
            norm < 157.5 -> "Southeast (SE)"
            norm < 202.5 -> "South (S)"
            norm < 247.5 -> "Southwest (SW)"
            norm < 292.5 -> "West (W)"
            else -> "Northwest (NW)"
        }
    }
}
