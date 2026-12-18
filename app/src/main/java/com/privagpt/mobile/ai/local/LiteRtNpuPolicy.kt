package com.privagpt.mobile.ai.local

import kotlinx.coroutines.ensureActive

internal enum class LiteRtBackendOutcome { CPU, CPU_FALLBACK, NPU_EXPERIMENTAL }

/** Experimental, known model pair. All other local models retain their existing CPU path. */
internal object LiteRtNpuPolicy {
    const val CPU_MODEL = "gemma3-1b-it-int4.litertlm"
    const val CPU_BYTES = 584_417_280L
    const val NPU_MODEL = "Gemma3-1B-IT_q4_ekv1280_sm8750.litertlm"
    const val NPU_BYTES = 689_291_264L
    const val MIN_FREE_MB = 2304L
    const val MAX_WINDOW = 1280
    val libraries = listOf(
        "libLiteRtDispatch_Qualcomm.so",
        "libQnnHtp.so", "libQnnHtpPrepare.so", "libQnnSystem.so",
        "libQnnHtpV79Stub.so", "libQnnHtpV79Skel.so"
    )

    fun accepts(
        enabled: Boolean, sdk: Int, soc: String, arm64: Boolean,
        cpuName: String, cpuBytes: Long, npuBytes: Long,
        lowMemory: Boolean, availableMb: Long, hasRuntime: Boolean,
    ): Boolean = enabled && sdk >= 31 && soc.equals("SM8750", ignoreCase = true) &&
        arm64 && cpuName.equals(CPU_MODEL, ignoreCase = true) && cpuBytes == CPU_BYTES &&
        npuBytes == NPU_BYTES && !lowMemory && availableMb >= MIN_FREE_MB && hasRuntime
}

/** Only a complete nonblank accelerator response ever replaces a local CPU request. */
internal suspend fun <T> trialWithLocalCpuFallback(
    attemptNpu: suspend () -> String?,
    onAccelerated: suspend (String) -> T,
    onCpu: suspend () -> T,
): T {
    val complete = try {
        attemptNpu()?.takeIf(String::isNotBlank)
    } catch (cancel: kotlinx.coroutines.CancellationException) {
        throw cancel
    } catch (_: Exception) {
        null
    }
    kotlinx.coroutines.currentCoroutineContext().ensureActive()
    return if (complete != null) onAccelerated(complete) else onCpu()
}
