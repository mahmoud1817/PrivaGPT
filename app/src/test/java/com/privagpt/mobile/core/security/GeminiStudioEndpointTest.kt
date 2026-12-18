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

    @Test fun aiStudioCredentialsUseGoogleAndLookalikesAreNeverRedirected() {
        val synthetic = "AQ.syntheticDummyNotAKey"
        val google = OpenAiCompatibleClient.resolveEffectiveEndpoint(GeminiStudioEndpoint.BASE_URL, "Bearer $synthetic")
        assertEquals(GeminiStudioEndpoint.BASE_URL to synthetic, google)
        assertEquals(GeminiStudioEndpoint.BASE_URL to synthetic,
            OpenAiCompatibleClient.resolveEffectiveEndpoint("https://openrouter.ai/api/v1", synthetic))
        val custom = "https://openrouter.ai.example.org/api/v1"
        assertEquals(custom to synthetic, OpenAiCompatibleClient.resolveEffectiveEndpoint(custom, synthetic))
        assertFalse(GeminiStudioEndpoint.isGoogleOrigin("https://generativelanguage.googleapis.com.example.org/v1beta/openai"))
    }
}
