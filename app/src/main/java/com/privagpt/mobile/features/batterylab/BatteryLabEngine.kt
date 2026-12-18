package com.privagpt.mobile.features.batterylab

import kotlin.math.abs
import kotlin.math.round

data class BatteryAnalysis(
    val currentMa: Int,
    val signedCurrentMa: Int,
    val voltageVolts: Double,
    val watts: Double,
    val speedTierAr: String,
    val remainingEstimateAr: String
)

/**
 * Pure Kotlin OEM-normalizing battery power analyzer (handles both microamp and milliamp kernels).
 */
object BatteryLabEngine {

    fun normalizeCurrentMa(rawCurrentNow: Int): Int {
        // Standard Android HAL reports microamps (e.g. 2,500,000 uA = 2500 mA),
        // while a few OEMs report milliamps directly (e.g. 850 mA).
        return if (abs(rawCurrentNow) > 12_000) rawCurrentNow / 1000 else rawCurrentNow
    }

    fun analyze(
        percent: Int,
        isCharging: Boolean,
        rawCurrentNow: Int,
        voltageMv: Int,
        designCapacityMah: Int = 5000
    ): BatteryAnalysis {
        val maSigned = normalizeCurrentMa(rawCurrentNow)
        val maAbs = abs(maSigned)
        val volts = if (voltageMv > 100) voltageMv / 1000.0 else 3.85
        val watts = round(((maAbs * volts) / 1000.0) * 10.0) / 10.0

        val tier = if (isCharging) {
            when {
                watts >= 30.0 -> "⚡ شحن فائق السرعة (SuperCharge)"
                watts >= 15.0 -> "⚡ شحن سريع"
                watts >= 5.0 -> "🔌 شحن عادي"
                else -> "🔌 شحن بطيء / اكتمال"
            }
        } else {
            when {
                watts >= 6.5 -> "🔥 استهلاك مرتفع الآن"
                watts >= 2.5 -> "📱 استهلاك طبيعي"
                else -> "🟢 استهلاك خفيف ممتاز"
            }
        }

        val safePct = percent.coerceIn(0, 100)
        val estText = if (maAbs < 80) {
            "تيار منخفض — جاري المراقبة..."
        } else {
            val hours = if (isCharging) {
                ((100 - safePct) / 100.0 * designCapacityMah) / maAbs.toDouble()
            } else {
                (safePct / 100.0 * designCapacityMah) / maAbs.toDouble()
            }
            val totalMin = (hours * 60.0).toInt().coerceIn(1, 2400)
            val hh = totalMin / 60
            val mm = totalMin % 60
            if (isCharging) "متبقي حتى الامتلاء: ~${hh}س ${mm}د" else "صمود متوقع بهذا المعدل: ~${hh}س ${mm}د"
        }

        return BatteryAnalysis(
            currentMa = maAbs,
            signedCurrentMa = maSigned,
            voltageVolts = round(volts * 100.0) / 100.0,
            watts = watts,
            speedTierAr = tier,
            remainingEstimateAr = estText
        )
    }
}
