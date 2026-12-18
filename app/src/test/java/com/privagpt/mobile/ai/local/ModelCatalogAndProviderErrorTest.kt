package com.privagpt.mobile.ai.local

import com.privagpt.mobile.ai.provider.ProviderErrorClassifier
import com.privagpt.mobile.ai.provider.ProviderErrorKind
import com.privagpt.mobile.core.hardware.HardwareProfiler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class ModelCatalogAndProviderErrorTest {

    @Test
    fun `evaluates model fit accurately across 3GB, 6GB, and 12GB tiers`() {
        val entry3Gb = HardwareProfiler.classifyHardware(
            deviceModel = "Entry3G", androidVersion = "14", sdkInt = 34,
            totalRamBytes = 3L * 1024 * 1024 * 1024, availRamBytes = 900L * 1024 * 1024,
            lowMemoryFlag = false, cpuCores = 8, primaryAbi = "arm64-v8a",
            supportedAbis = listOf("arm64-v8a"), socModel = "MT6769", cpuFeatures = ""
        )
        assertEquals(ModelFit.TIGHT, CuratedModelCatalog.evaluateFit(400, entry3Gb))
        assertEquals(ModelFit.WONT_FIT, CuratedModelCatalog.evaluateFit(2050, entry3Gb))
        assertEquals(ModelFit.WONT_FIT, CuratedModelCatalog.evaluateFit(4680, entry3Gb))

        val flagship12Gb = HardwareProfiler.classifyHardware(
            deviceModel = "HONOR AAK-AN00", androidVersion = "17", sdkInt = 37,
            totalRamBytes = 12L * 1024 * 1024 * 1024, availRamBytes = 5500L * 1024 * 1024,
            lowMemoryFlag = false, cpuCores = 8, primaryAbi = "arm64-v8a",
            supportedAbis = listOf("arm64-v8a"), socModel = "SM8750", cpuFeatures = "asimddp i8mm"
        )
        assertEquals(ModelFit.FITS, CuratedModelCatalog.evaluateFit(2490, flagship12Gb))
        assertEquals(ModelFit.TIGHT, CuratedModelCatalog.evaluateFit(4680, flagship12Gb))
        assertEquals(ModelFit.WONT_FIT, CuratedModelCatalog.evaluateFit(9000, flagship12Gb))
    }

    @Test
    fun `resolves Hugging Face shorthand and direct URLs cleanly`() {
        val hf = CuratedModelCatalog.resolveDownloadUrl("Qwen/Qwen2.5-0.5B-Instruct-GGUF/qwen2.5-0.5b-instruct-q4_k_m.gguf").getOrThrow()
        assertEquals(
            "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf",
            hf.first
        )
        assertEquals("qwen2.5-0.5b-instruct-q4_k_m.gguf", hf.second)

        val blob = CuratedModelCatalog.resolveDownloadUrl("https://huggingface.co/org/repo/blob/main/model.gguf").getOrThrow()
        assertEquals("https://huggingface.co/org/repo/resolve/main/model.gguf", blob.first)
        assertTrue(CuratedModelCatalog.resolveDownloadUrl("not a valid url").isFailure)
    }

    @Test
    fun `classifies local LAN endpoints and cloud provider errors accurately`() {
        assertTrue(ProviderErrorClassifier.isLocalOrLanUrl("http://127.0.0.1:11434/v1"))
        assertTrue(ProviderErrorClassifier.isLocalOrLanUrl("http://192.168.1.40:11434/v1"))
        assertTrue(ProviderErrorClassifier.isLocalOrLanUrl("http://my-pc.local:8080/v1"))
        assertFalse(ProviderErrorClassifier.isLocalOrLanUrl("https://generativelanguage.googleapis.com/v1beta/openai"))
        assertFalse(ProviderErrorClassifier.isLocalOrLanUrl("https://api.openai.com/v1"))

        assertEquals(ProviderErrorKind.BAD_KEY, ProviderErrorClassifier.classifyHttpError(401, "Unauthorized").first)
        assertEquals(ProviderErrorKind.MODEL_NOT_FOUND, ProviderErrorClassifier.classifyHttpError(404, "Not found").first)
        assertEquals(ProviderErrorKind.QUOTA_EXCEEDED, ProviderErrorClassifier.classifyHttpError(429, "Rate limit").first)
        assertEquals(ProviderErrorKind.SERVER_ERROR, ProviderErrorClassifier.classifyHttpError(503, "Overloaded").first)
        assertEquals(ProviderErrorKind.OFFLINE, ProviderErrorClassifier.classifyThrowable(UnknownHostException("dns")).first)
        assertEquals(ProviderErrorKind.TIMEOUT, ProviderErrorClassifier.classifyThrowable(SocketTimeoutException("read")).first)
        assertEquals(ProviderErrorKind.LOCAL_OOM, ProviderErrorClassifier.classifyThrowable(OutOfMemoryError("oom")).first)
    }
}
