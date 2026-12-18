package com.privagpt.mobile.core.security

import com.privagpt.mobile.ai.cloud.OpenAiCompatibleClient
import org.junit.Assert.*
import org.junit.Test

class GeminiStudioEndpointTest {
    @Test fun googlePresetUsesGooglesDocumentedCompatibilityPath() {
        assertEquals("https://generativelanguage.googleapis.com/v1beta/openai", ApiPreset.GEMINI_OPENAI.baseUrl)
        assertTrue(ApiPreset.GEMINI_OPENAI.displayName.contains("Google AI Studio"))
        assertEquals(GeminiStudioEndpoint.BASE_URL, GeminiStudioEndpoint.compatibilityBase(GeminiStudioEndpoint.ORIGIN))
        assertEquals(GeminiStudioEndpoint.BASE_URL, GeminiStudioEndpoint.compatibilityBase("${GeminiStudioEndpoint.ORIGIN}/v1beta"))
        assertEquals(GeminiStudioEndpoint.BASE_URL, GeminiStudioEndpoint.compatibilityBase("${GeminiStudioEndpoint.BASE_URL}/chat/completions"))
        assertNull(GeminiStudioEndpoint.compatibilityBase("${GeminiStudioEndpoint.ORIGIN}/v1beta/models/test:generateContent"))
        assertNull(GeminiStudioEndpoint.compatibilityBase("${GeminiStudioEndpoint.BASE_URL}?key=synthetic"))
    }

    @Test fun resolveEffectiveEndpointNeverRewritesOpenRouterToGoogleOrGroq() {
        val syntheticAq = "AQ.syntheticDummyNotAKey"
        val syntheticAiza = "AIzaSyDummySyntheticKey1234567890"
        val syntheticGroq = "gsk_1234567890abcdefGHIJKL99"

        val google = OpenAiCompatibleClient.resolveEffectiveEndpoint(GeminiStudioEndpoint.BASE_URL, "Bearer $syntheticAq")
        assertEquals(GeminiStudioEndpoint.BASE_URL to syntheticAq, google)

        val openRouterBase = "https://openrouter.ai/api/v1"
        assertEquals(
            openRouterBase to syntheticAiza,
            OpenAiCompatibleClient.resolveEffectiveEndpoint(openRouterBase, syntheticAiza)
        )
        assertEquals(
            openRouterBase to syntheticAq,
            OpenAiCompatibleClient.resolveEffectiveEndpoint(openRouterBase, syntheticAq)
        )
        assertEquals(
            openRouterBase to syntheticGroq,
            OpenAiCompatibleClient.resolveEffectiveEndpoint(openRouterBase, syntheticGroq)
        )

        val custom = "https://openrouter.ai.example.org/api/v1"
        assertEquals(custom to syntheticAq, OpenAiCompatibleClient.resolveEffectiveEndpoint(custom, syntheticAq))
        assertFalse(GeminiStudioEndpoint.isGoogleOrigin("https://generativelanguage.googleapis.com.example.org/v1beta/openai"))
    }
}
