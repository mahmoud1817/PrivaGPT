package com.privagpt.mobile.ai.local

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Test

class LiteRtNpuPolicyTest {
    private fun accepts(
        enabled: Boolean = true, sdk: Int = 35, soc: String = "SM8750", arm64: Boolean = true,
        model: String = LiteRtNpuPolicy.CPU_MODEL, cpu: Long = LiteRtNpuPolicy.CPU_BYTES,
        npu: Long = LiteRtNpuPolicy.NPU_BYTES, low: Boolean = false,
        available: Long = 3000, runtime: Boolean = true,
    ) = LiteRtNpuPolicy.accepts(enabled, sdk, soc, arm64, model, cpu, npu, low, available, runtime)

    @Test fun honorWithCompleteExperimentalPackageIsEligible() = assertTrue(accepts())
    @Test fun stableBuildAndOtherHardwareUseCpu() {
        assertFalse(accepts(enabled = false))
        assertFalse(accepts(soc = "SM8150"))
        assertFalse(accepts(soc = "MT6769"))
        assertFalse(accepts(soc = "unknown"))
        assertFalse(accepts(arm64 = false))
        assertFalse(accepts(sdk = 30))
    }
    @Test fun missingCompanionOrLibrariesUseCpu() {
        assertFalse(accepts(model = "Qwen3-0.6B.litertlm"))
        assertFalse(accepts(cpu = 100))
        assertFalse(accepts(npu = 0))
        assertFalse(accepts(runtime = false))
    }
    @Test fun completedOutputNeverStartsCpu() = runBlocking {
        assertEquals("NPU response", trialWithLocalCpuFallback(
            { "NPU response" }, { it }, { error("Duplicate inference") }
        ))
    }
    @Test fun crashTimeoutAndEmptyOutputUseLocalCpuExactlyOnce() = runBlocking {
        val failures: List<suspend () -> String?> = listOf({ error("worker died") }, { null }, { "  " })
        for (failure in failures) {
            var cpuRuns = 0
            assertEquals("CPU response", trialWithLocalCpuFallback(
                failure, { error("Unusable NPU output") }, { cpuRuns++; "CPU response" }
            ))
            assertEquals(1, cpuRuns)
        }
    }
    @Test fun explicitCancellationIsNotReplayed() = runBlocking {
        val failure = runCatching {
            trialWithLocalCpuFallback(
                { throw CancellationException("Stopped") }, { it }, { error("Replayed cancelled request") }
            )
        }.exceptionOrNull()
        assertTrue(failure is CancellationException)
    }
    @Test fun memoryPressurePreventsNpuStartup() {
        assertFalse(accepts(low = true))
        assertFalse(accepts(available = LiteRtNpuPolicy.MIN_FREE_MB - 1))
        assertTrue(accepts(available = LiteRtNpuPolicy.MIN_FREE_MB))
    }
}
