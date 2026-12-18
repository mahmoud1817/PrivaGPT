package com.privagpt.mobile.ai.cloud

import com.privagpt.mobile.ai.common.AiStreamEvent
import com.privagpt.mobile.ai.provider.ProviderErrorClassifier
import com.privagpt.mobile.ai.provider.ProviderErrorKind
import com.privagpt.mobile.core.privacy.PrivacyTrace
import com.privagpt.mobile.core.privacy.PrivacyTransportBlockedException
import com.privagpt.mobile.core.privacy.PrivacyTransportInterceptor
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.net.ConnectException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

class OpenAiPrivacyBlockTest {
    private val base = "http://127.0.0.1:1/private-fixture"

    @Test fun streamEmitsOneTerminalPrivacyErrorWithoutRetryOrDownstream() = runBlocking {
        val traces = CopyOnWriteArrayList<PrivacyTrace>()
        val downstream = AtomicInteger()
        val client = OpenAiCompatibleClient(OkHttpClient.Builder()
            .addInterceptor(PrivacyTransportInterceptor("cloud_ai", { true }, traces::add))
            .addInterceptor {
                downstream.incrementAndGet()
                error("No transport expected")
            }.build())
        val events = withTimeout(5000) {
            client.streamChat(base, "", "fixture-model", "", "synthetic fixture").toList()
        }
        assertEquals(listOf(AiStreamEvent.Error(PrivacyTransportBlockedException.MESSAGE)), events)
        assertEquals(listOf(PrivacyTrace("blocked", "cloud_ai", "http://127.0.0.1:1")), traces)
        assertEquals(0, downstream.get())

        val health = client.testConnection(base, "", "fixture-model")
        assertFalse(health.ok)
        assertEquals(ProviderErrorKind.PRIVACY_BLOCKED, health.errorKind)
        assertEquals(2, traces.size)
        assertEquals(0, downstream.get())
    }

    @Test fun endpointConnectErrorDoesNotEchoRawTransportMessage() {
        val (kind, message) = ProviderErrorClassifier.classifyThrowable(ConnectException(
            "Failed to connect to https://synthetic.example/private-fixture?token=fake-value"
        ))
        assertEquals(ProviderErrorKind.OFFLINE, kind)
        assertFalse(message.contains("synthetic.example"))
        assertFalse(message.contains("fake-value"))
    }
}
