package com.privagpt.mobile.core.hardware

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HardwareProfilerTest {

    @Test
    fun `3GB Infinix Helio G81 classifies as ENTRY tier with safe limits`() {
        val profile = HardwareProfiler.classifyHardware(
            deviceModel = "Infinix Smart 9",
            androidVersion = "14",
            sdkInt = 34,
            totalRamBytes = 3L * 1024 * 1024 * 1024,
            availRamBytes = 900L * 1024 * 1024,
            lowMemoryFlag = false,
            cpuCores = 8,
            primaryAbi = "arm64-v8a",
            supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
            socModel = "MT6769",
            cpuFeatures = "fp asimd evtstrm aes pmull sha1 sha2 crc32"
        )

        assertEquals(DeviceTier.ENTRY, profile.tier)
        assertEquals(PreferredAiMode.CLOUD_OPENAI, profile.recommendedAiMode)
        assertEquals(500, profile.maxLocalModelSizeMb)
        assertEquals(1024, profile.recommendedContextSize)
        assertEquals(90, profile.idleUnloadTimeoutSec)
        assertEquals(2, profile.maxActiveTools)
        assertFalse(profile.supportsMultiStepLocalAgents)
    }

    @Test
    fun `8GB mid tier device unlocks 2048 context and multi-step`() {
        val profile = HardwareProfiler.classifyHardware(
            deviceModel = "MidPhone 8G",
            androidVersion = "15",
            sdkInt = 35,
            totalRamBytes = 8L * 1024 * 1024 * 1024,
            availRamBytes = 3500L * 1024 * 1024,
            lowMemoryFlag = false,
            cpuCores = 8,
            primaryAbi = "arm64-v8a",
            supportedAbis = listOf("arm64-v8a"),
            socModel = "SM7550",
            cpuFeatures = "asimd asimddp"
        )

        assertEquals(DeviceTier.MID, profile.tier)
        assertEquals(PreferredAiMode.LOCAL_GGUF, profile.recommendedAiMode)
        assertEquals(2048, profile.recommendedContextSize)
        assertEquals(5, profile.maxActiveTools)
        assertTrue(profile.hasDotProd)
        assertTrue(profile.supportsMultiStepLocalAgents)
    }

    @Test
    fun `16GB Honor Win RT Snapdragon 8 Elite classifies as FLAGSHIP with dotprod and i8mm`() {
        val profile = HardwareProfiler.classifyHardware(
            deviceModel = "Honor Win RT",
            androidVersion = "16",
            sdkInt = 36,
            totalRamBytes = 16L * 1024 * 1024 * 1024,
            availRamBytes = 9200L * 1024 * 1024,
            lowMemoryFlag = false,
            cpuCores = 8,
            primaryAbi = "arm64-v8a",
            supportedAbis = listOf("arm64-v8a"),
            socModel = "SM8750",
            cpuFeatures = "fp asimd aes crc32 asimddp i8mm"
        )

        assertEquals(DeviceTier.FLAGSHIP, profile.tier)
        assertEquals(4096, profile.recommendedContextSize)
        assertEquals(16, profile.recommendedGpuLayers)
        assertEquals(10500, profile.maxLocalModelSizeMb)
        assertTrue(profile.hasDotProd)
        assertTrue(profile.hasI8mm)
        assertTrue(profile.supportsMultiStepLocalAgents)
    }

    @Test
    fun `12GB Honor device unlocks 7B-8B Q4 models up to 6800MB`() {
        val profile = HardwareProfiler.classifyHardware(
            deviceModel = "HONOR AAK-AN00",
            androidVersion = "17",
            sdkInt = 37,
            totalRamBytes = 11238L * 1024 * 1024,
            availRamBytes = 4352L * 1024 * 1024,
            lowMemoryFlag = false,
            cpuCores = 8,
            primaryAbi = "arm64-v8a",
            supportedAbis = listOf("arm64-v8a"),
            socModel = "SM8750",
            cpuFeatures = "fp asimd asimddp i8mm"
        )

        assertEquals(DeviceTier.FLAGSHIP, profile.tier)
        assertEquals(6800, profile.maxLocalModelSizeMb)
        assertEquals(4096, profile.recommendedContextSize)
        assertEquals(6, profile.recommendedThreads)
        assertTrue(profile.supportsMultiStepLocalAgents)
    }
}
