package com.privagpt.mobile.ai.local

import com.privagpt.mobile.ai.common.LocalModelFormat
import com.privagpt.mobile.core.hardware.DeviceTier
import com.privagpt.mobile.core.hardware.HardwareProfile
import com.privagpt.mobile.core.hardware.PreferredAiMode
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class ModelIntegrityVerifierTest {
    private val phone = HardwareProfile(
        deviceModel = "fixture", androidVersion = "test", sdkInt = 36, totalRamMb = 3000,
        availRamMb = 1800, lowMemoryFlag = false, cpuCores = 4, primaryAbi = "arm64-v8a",
        supportedAbis = listOf("arm64-v8a"), socModel = "fixture", cpuFeatures = "", hasDotProd = false,
        hasI8mm = false, tier = DeviceTier.ENTRY, recommendedAiMode = PreferredAiMode.LOCAL_GGUF,
        maxLocalModelSizeMb = 700, recommendedContextSize = 512, recommendedThreads = 2,
        recommendedGpuLayers = 0, idleUnloadTimeoutSec = 20, maxActiveTools = 4,
        supportsMultiStepLocalAgents = false, guidanceSummary = ""
    )

    @Test fun metadataInspectionKeepsSourceIdentityAndAppliesSizeBudget() {
        val header = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            .put("GGUF".toByteArray(Charsets.US_ASCII)).putInt(3).putLong(1).putLong(0).array()
        val model = ModelIntegrityVerifier.inspectModelStream(
            ByteArrayInputStream(header), "fixture.gguf", "content://fixture/1", 800L * 1024 * 1024, phone
        )
        assertTrue(model.isValidGguf)
        assertEquals(LocalModelFormat.GGUF, model.format)
        assertEquals("content://fixture/1", model.pathOrUri)
        assertFalse(model.entryTierSafe)
    }

    @Test fun extensionCannotMakeInvalidContainerGenerative() {
        val model = ModelIntegrityVerifier.inspectModelStream(
            ByteArrayInputStream(ByteArray(24)), "broken.litertlm", "content://fixture/2", 24, phone
        )
        assertEquals(LocalModelFormat.LITERT_LM, model.format)
        assertFalse(model.isValidGguf)
        assertFalse(model.isValidLiteRtLm)
    }
}
