package com.privagpt.mobile.features.chat

import com.privagpt.mobile.core.hardware.PreferredAiMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatErrorFormatterTest {

    @Test
    fun `formats HTTP 401 and missing authentication cleanly and marks as config error`() {
        val raw = """HTTP 401: {"error":{"message":"Missing Authentication header","code":401}}"""
        val formatted = ChatErrorFormatter.formatProviderError(
            rawError = raw,
            mode = PreferredAiMode.CLOUD_OPENAI,
            baseUrl = "https://openrouter.ai/api/v1",
            model = "google/gemini-2.5-flash"
        )
        assertTrue(formatted.contains("مفتاح السحابة"))
        assertTrue(formatted.contains("Engine"))
        assertTrue(ChatErrorFormatter.isConfigurationError(formatted))
        assertTrue(ChatErrorFormatter.isConfigurationError("Error: $raw"))
    }

    @Test
    fun `formats HTTP 429, HTTP 404, and network timeouts clearly`() {
        val rate = ChatErrorFormatter.formatProviderError(
            rawError = "HTTP 429: Too Many Requests",
            mode = PreferredAiMode.CLOUD_OPENAI,
            baseUrl = "https://openrouter.ai/api/v1",
            model = "gpt-4o-mini"
        )
        assertTrue(rate.contains("429"))
        assertFalse(ChatErrorFormatter.isConfigurationError(rate))

        val missingModel = ChatErrorFormatter.formatProviderError(
            rawError = "HTTP 404: Model not found",
            mode = PreferredAiMode.CLOUD_OPENAI,
            baseUrl = "https://openrouter.ai/api/v1",
            model = "bad/model"
        )
        assertTrue(missingModel.contains("bad/model"))
        assertTrue(ChatErrorFormatter.isConfigurationError(missingModel))

        val net = ChatErrorFormatter.formatProviderError(
            rawError = "java.net.SocketTimeoutException: timed out",
            mode = PreferredAiMode.CLOUD_OPENAI,
            baseUrl = "https://openrouter.ai/api/v1",
            model = "gpt-4o-mini"
        )
        assertTrue(net.contains("تعذّر الاتصال"))
        assertFalse(ChatErrorFormatter.isConfigurationError("Hello! How can I help you today?"))
    }

    @Test
    fun `missing model guidance never displays configured endpoint in either language`() {
        val endpoint = "https://synthetic.example/path?token=fake-value"
        for (arabic in listOf(true, false)) {
            val result = ChatErrorFormatter.formatProviderError(
                rawError = "HTTP 404: Model not found ($endpoint)",
                mode = PreferredAiMode.CLOUD_OPENAI,
                baseUrl = endpoint,
                model = "fixture",
                isArabic = arabic
            )
            assertFalse(result.contains("synthetic.example"))
            assertFalse(result.contains("fake-value"))
            assertTrue(ChatErrorFormatter.isConfigurationError(result))
        }
    }
}
