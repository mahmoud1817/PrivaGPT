package com.privagpt.mobile.features.focus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class FocusSoundEngineTest {

    @Test
    fun `synthesizes seamless non-zero 16-bit PCM loops for every ambient sound`() {
        assertEquals("25:00", FocusSoundEngine.formatCountdown(1500))
        assertEquals(16000, FocusSoundEngine.synthesizeLoopBuffer(AmbientSoundKind.NONE, durationSec = 1).size)

        listOf(
            AmbientSoundKind.BROWN_NOISE,
            AmbientSoundKind.GENTLE_RAIN,
            AmbientSoundKind.OCEAN_WAVES,
            AmbientSoundKind.GAMMA_40HZ
        ).forEach { kind ->
            val pcm = FocusSoundEngine.synthesizeLoopBuffer(kind, sampleRate = 16000, durationSec = 1)
            assertEquals(16000, pcm.size)
            val maxPeak = pcm.maxOf { abs(it.toInt()) }
            assertTrue("Expected audible waveform for $kind", maxPeak > 200)
            assertEquals("Loop fade start must be near zero", 0, pcm.first().toInt())
        }
    }
}
