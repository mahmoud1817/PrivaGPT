package com.privagpt.mobile.core.security

import org.junit.Assert.assertEquals
import org.junit.Test

class ManualCloudModelTest {
    private val openRouter = "https://openrouter.ai/api/v1"
    private val google = GeminiStudioEndpoint.BASE_URL

    @Test
    fun firstProviderSelectionDoesNotPrefillModel() {
        assertEquals("", ManualCloudModel.forProviderSwitch(openRouter, "account/model", google, null))
        assertEquals("", ManualCloudModel.forProviderSwitch(openRouter, "", openRouter, null))
    }

    @Test
    fun restoresOnlyTheTargetProvidersSavedModel() {
        assertEquals("manual-gemini-id", ManualCloudModel.forProviderSwitch(
            openRouter, "other-provider-model", google, "google/manual-gemini-id"
        ))
        assertEquals("account/model", ManualCloudModel.forProviderSwitch(
            google, "manual-gemini-id", openRouter, "account/model"
        ))
    }

    @Test
    fun reselectingSameOriginKeepsCurrentIdAcrossEndpointAliases() {
        assertEquals("current-model", ManualCloudModel.forProviderSwitch(
            "https://OPENROUTER.ai:443", "current-model", openRouter, "older-id"
        ))
        assertEquals("", ManualCloudModel.forProviderSwitch(openRouter, "", openRouter, "older-id"))
    }

    @Test
    fun blankIdStaysBlankAndPrefixesAreOnlyNormalizedForGoogle() {
        assertEquals("", ManualCloudModel.normalize(google, " google/ "))
        assertEquals("", ManualCloudModel.normalize(openRouter, "  "))
        assertEquals("google/example-model", ManualCloudModel.normalize(openRouter, " google/example-model  "))
    }
}
