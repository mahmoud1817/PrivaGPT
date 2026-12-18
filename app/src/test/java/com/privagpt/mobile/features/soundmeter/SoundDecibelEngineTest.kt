package com.privagpt.mobile.features.soundmeter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SoundDecibelEngineTest {

    @Test
    fun `converts RMS to bounded dB SPL and synthesizes audible test tones`() {
        val quiet = SoundDecibelEngine.rmsToDbSpl(0.002)
        val loud = SoundDecibelEngine.rmsToDbSpl(0.4)
        assertTrue(loud > quiet + 35.0)
        assertEquals(20.0, SoundDecibelEngine.rmsToDbSpl(0.0), 0.1)

        val eject = SoundDecibelEngine.synthesizeToneBuffer(165.0, ToneWaveform.WATER_EJECT, 22050, 0.6f, 200)
        assertEquals(4410, eject.size)
        assertTrue(eject.maxOf { abs(it.toInt()) } > 2000)
    }
}
