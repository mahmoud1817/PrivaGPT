package com.privagpt.mobile.ai.local

import com.privagpt.mobile.core.hardware.DeviceTier
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiteRtRamPolicyTest {
    @Test fun respectsAvailableMemoryAcrossTiers() {
        val weights = 500L shl 20
        assertTrue(liteRtRamHeadroom(weights, 1640, DeviceTier.ENTRY, false))
        assertFalse(liteRtRamHeadroom(weights, 1639, DeviceTier.ENTRY, false))
        assertTrue(liteRtRamHeadroom(weights, 2000, DeviceTier.MID, false))
        assertFalse(liteRtRamHeadroom(weights, 2000, DeviceTier.FLAGSHIP, false))
        assertTrue(liteRtRamHeadroom(weights, 2500, DeviceTier.FLAGSHIP, false))
    }

    @Test fun rejectsUnknownOrPressureEvenWithNominalHeadroom() {
        assertFalse(liteRtRamHeadroom(0, 10000, DeviceTier.FLAGSHIP, false))
        assertFalse(liteRtRamHeadroom(512L shl 20, 10000, DeviceTier.FLAGSHIP, true))
    }
}
