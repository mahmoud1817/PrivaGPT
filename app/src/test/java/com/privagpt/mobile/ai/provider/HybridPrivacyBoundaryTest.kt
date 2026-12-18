package com.privagpt.mobile.ai.provider

import com.privagpt.mobile.ai.provider.HybridPrivacyBoundary.Target
import com.privagpt.mobile.core.hardware.PreferredAiMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HybridPrivacyBoundaryTest {
    @Test fun privateSourcesAndRecognizedSecretsNeverGoToCloud() {
        assertTrue(HybridPrivacyBoundary.containsPrivateMaterial(true, "", "Explain", emptyList()))
        assertTrue(HybridPrivacyBoundary.containsPrivateMaterial(false, "private document excerpt", "Explain", emptyList()))
        assertTrue(HybridPrivacyBoundary.containsPrivateMaterial(false, "", "OTP 123456", emptyList()))
        assertTrue(HybridPrivacyBoundary.containsPrivateMaterial(false, "", "Continue", listOf("OTP 123456")))
        assertFalse(HybridPrivacyBoundary.containsPrivateMaterial(false, "", "What is the capital of Sweden?", emptyList()))
        assertEquals(Target.LOCAL, HybridPrivacyBoundary.select(true, false, false, true, true))
        assertEquals(Target.LOCAL_REQUIRED, HybridPrivacyBoundary.select(true, false, false, false, true))
    }

    @Test fun automaticImageRouteCannotBypassExplicitHandoff() {
        assertEquals(Target.IMAGE_REVIEW_REQUIRED, HybridPrivacyBoundary.select(false, true, false, true, true))
    }

    @Test fun publicRequestStillSupportsChosenHybridPolicy() {
        assertEquals(Target.LOCAL, HybridPrivacyBoundary.select(false, false, true, true, true))
        assertEquals(Target.CLOUD, HybridPrivacyBoundary.select(false, false, false, true, true))
        assertEquals(Target.LOCAL, HybridPrivacyBoundary.select(false, false, false, true, false))
        assertEquals(Target.NOT_CONFIGURED, HybridPrivacyBoundary.select(false, false, false, false, false))
    }

    @Test fun retryCannotChangeBackendOrSendNewPrivateMaterial() {
        assertEquals(Target.ROUTE_CHANGED, HybridPrivacyBoundary.select(false, false, false, false, true, PreferredAiMode.LOCAL_GGUF))
        assertEquals(Target.LOCAL, HybridPrivacyBoundary.select(false, false, false, true, true, PreferredAiMode.LOCAL_GGUF))
        assertEquals(Target.ROUTE_CHANGED, HybridPrivacyBoundary.select(false, false, true, true, true, PreferredAiMode.CLOUD_OPENAI))
        assertEquals(Target.ROUTE_CHANGED, HybridPrivacyBoundary.select(true, false, false, false, true, PreferredAiMode.CLOUD_OPENAI))
    }

    @Test fun explanationMatchesChosenTargetWithoutSensitiveValues() {
        val privateRoute = HybridPrivacyBoundary.decide(true, false, false, true, true)
        assertEquals(Target.LOCAL, privateRoute.target)
        assertEquals(HybridRouteExplanation.DEVICE_FOR_PRIVACY, privateRoute.explanation)
        val cloud = HybridPrivacyBoundary.decide(false, false, false, true, true)
        assertEquals(Target.CLOUD, cloud.target)
        assertEquals(HybridRouteExplanation.CLOUD_ABOVE_LOCAL_BUDGET, cloud.explanation)
        val cloudWithoutLocal = HybridPrivacyBoundary.decide(false, false, false, false, true)
        assertEquals(HybridRouteExplanation.CLOUD_NO_LOCAL_MODEL, cloudWithoutLocal.explanation)
        val image = HybridPrivacyBoundary.decide(false, true, false, true, true)
        assertEquals(HybridRouteExplanation.BLOCKED_IMAGE, image.explanation)
    }

    @Test fun localOnlyOverridesCloudPreferenceAndBlocksCloudReplay() {
        val local = HybridPrivacyBoundary.decide(false, false, false, true, true, localOnly = true)
        assertEquals(Target.LOCAL, local.target)
        assertEquals(HybridRouteExplanation.DEVICE_FOR_LOCAL_ONLY, local.explanation)
        val unavailable = HybridPrivacyBoundary.decide(false, false, false, false, true, localOnly = true)
        assertEquals(Target.LOCAL_REQUIRED, unavailable.target)
        assertEquals(HybridRouteExplanation.BLOCKED_LOCAL_ONLY, unavailable.explanation)
        val retry = HybridPrivacyBoundary.decide(false, false, false, true, true,
            requiredBackend = PreferredAiMode.CLOUD_OPENAI, localOnly = true)
        assertEquals(Target.ROUTE_CHANGED, retry.target)
        assertEquals(HybridRouteExplanation.BLOCKED_RETRY, retry.explanation)
    }
}
