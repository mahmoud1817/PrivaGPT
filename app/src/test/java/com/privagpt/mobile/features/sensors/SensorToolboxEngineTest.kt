package com.privagpt.mobile.features.sensors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorToolboxEngineTest {

    @Test
    fun `computes flat spirit level tilt compass sector and magnetic field accurately`() {
        val (pFlat, rFlat) = SensorToolboxEngine.computeTiltDeg(0.05f, 0.02f, 9.81f)
        assertTrue(SensorToolboxEngine.isLevelFlat(pFlat, rFlat))

        val (pTilt, rTilt) = SensorToolboxEngine.computeTiltDeg(4.9f, 0.0f, 8.5f)
        assertFalse(SensorToolboxEngine.isLevelFlat(pTilt, rTilt))

        assertEquals(50.0, SensorToolboxEngine.computeMagneticFieldMicroTesla(30f, 40f, 0f), 0.1)
        assertTrue(SensorToolboxEngine.sectorNameAr(90.0).contains("شرق"))
    }
}
