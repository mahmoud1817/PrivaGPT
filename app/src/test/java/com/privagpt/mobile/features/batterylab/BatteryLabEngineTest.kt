package com.privagpt.mobile.features.batterylab

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryLabEngineTest {

    @Test
    fun `normalizes microamp vs milliamp currents and computes watts correctly`() {
        assertEquals(2500, BatteryLabEngine.normalizeCurrentMa(2_500_000))
        assertEquals(-950, BatteryLabEngine.normalizeCurrentMa(-950))

        val fast = BatteryLabEngine.analyze(
            percent = 40,
            isCharging = true,
            rawCurrentNow = 8_000_000,
            voltageMv = 4200,
            designCapacityMah = 5000
        )
        assertEquals(33.6, fast.watts, 0.2)
        assertTrue(fast.speedTierAr.contains("فائق"))
        assertTrue(fast.remainingEstimateAr.contains("الامتلاء"))
    }
}
