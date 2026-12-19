package com.privagpt.mobile.features.engine

import com.privagpt.mobile.core.hardware.PreferredAiMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class EngineCloudConsentPolicyTest {

    /** Minimal model of EngineController's persistence rules driven by the pure policy. */
    private class Harness(var persisted: PreferredAiMode = PreferredAiMode.LOCAL_GGUF) {
        val acknowledged = mutableSetOf<String>()
        var pending: CloudDisclosureRequest? = null

        fun setMode(mode: PreferredAiMode, base: String) {
            val req = cloudDisclosureRequestFor(mode, base) { it in acknowledged }
            if (req != null) { pending = req; return }
            persisted = mode
        }
        fun acknowledge() {
            val req = pending ?: return
            acknowledged += req.providerKey
            pending = null
            persisted = req.requestedMode
        }
        fun cancel() {
            pending = null
            persisted = PreferredAiMode.LOCAL_GGUF
        }
    }

    @Test
    fun switchingToCloudModeDoesNotPersistActiveModeBeforeDisclosureAcknowledged() {
        val h = Harness()
        h.setMode(PreferredAiMode.CLOUD_OPENAI, "https://api.example.com/v1")
        assertNotNull(h.pending)
        assertEquals(PreferredAiMode.CLOUD_OPENAI, h.pending!!.requestedMode)
        assertEquals(PreferredAiMode.LOCAL_GGUF, h.persisted)
        h.acknowledge()
        assertNull(h.pending)
        assertEquals(PreferredAiMode.CLOUD_OPENAI, h.persisted)
    }

    @Test
    fun cancellingCloudDisclosureKeepsLocalModePersisted() {
        val h = Harness()
        h.setMode(PreferredAiMode.HYBRID_LOCAL_CLOUD, "https://api.example.com/v1")
        h.cancel()
        assertNull(h.pending)
        assertEquals(PreferredAiMode.LOCAL_GGUF, h.persisted)
    }

    @Test
    fun localModeAndAcknowledgedOriginsNeedNoDisclosure() {
        assertNull(cloudDisclosureRequestFor(PreferredAiMode.LOCAL_GGUF, "https://api.example.com") { false })
        assertNull(cloudDisclosureRequestFor(PreferredAiMode.CLOUD_OPENAI, "") { false })
        assertNull(cloudDisclosureRequestFor(PreferredAiMode.CLOUD_OPENAI, "https://api.example.com") { true })
    }
}