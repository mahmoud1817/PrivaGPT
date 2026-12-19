package com.privagpt.mobile.features.circlesearch

import com.privagpt.mobile.core.hardware.PreferredAiMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CircleVisionPrivacyGateTest {

    @Test
    fun hybridModeRequiresExplicitVisionCloudApprovalAndBlocksUnderLocalOnly() {
        val baseUrl = "https://openrouter.ai/api/v1"
        val visionModel = "qwen/qwen2.5-vl-72b-instruct"

        // 1. Local-only firewall blocks completely even if previously confirmed
        val blockedPlan = evaluateCircleVisionPrivacyGate(
            useImage = true,
            activeMode = PreferredAiMode.HYBRID_LOCAL_CLOUD,
            localOnlyBlocked = true,
            cloudBaseUrl = baseUrl,
            visionModel = visionModel,
            userConfirmedCloudVision = true
        )
        assertEquals(CircleVisionDecision.BLOCK_LOCAL_ONLY, blockedPlan.decision)
        assertNull(blockedPlan.expectedCloudBaseUrl)
        assertNull(blockedPlan.expectedCloudModel)

        // 2. HYBRID mode must NOT silently upload to Cloud Vision without explicit confirmation
        val unconfirmedHybrid = evaluateCircleVisionPrivacyGate(
            useImage = true,
            activeMode = PreferredAiMode.HYBRID_LOCAL_CLOUD,
            localOnlyBlocked = false,
            cloudBaseUrl = baseUrl,
            visionModel = visionModel,
            userConfirmedCloudVision = false
        )
        assertEquals(CircleVisionDecision.REQUIRE_CLOUD_CONFIRMATION, unconfirmedHybrid.decision)
        assertEquals(PreferredAiMode.CLOUD_OPENAI, unconfirmedHybrid.effectiveMode)
        assertEquals(baseUrl, unconfirmedHybrid.expectedCloudBaseUrl)
        assertEquals(visionModel, unconfirmedHybrid.expectedCloudModel)

        // 3. CLOUD_OPENAI mode also requires explicit confirmation before crop upload
        val unconfirmedCloud = evaluateCircleVisionPrivacyGate(
            useImage = true,
            activeMode = PreferredAiMode.CLOUD_OPENAI,
            localOnlyBlocked = false,
            cloudBaseUrl = baseUrl,
            visionModel = visionModel,
            userConfirmedCloudVision = false
        )
        assertEquals(CircleVisionDecision.REQUIRE_CLOUD_CONFIRMATION, unconfirmedCloud.decision)

        // 4. Once confirmed, uploads with pinned cloud destination and Vision model
        val confirmedHybrid = evaluateCircleVisionPrivacyGate(
            useImage = true,
            activeMode = PreferredAiMode.HYBRID_LOCAL_CLOUD,
            localOnlyBlocked = false,
            cloudBaseUrl = baseUrl,
            visionModel = visionModel,
            userConfirmedCloudVision = true
        )
        assertEquals(CircleVisionDecision.ALLOW_CLOUD_PINNED, confirmedHybrid.decision)
        assertEquals(PreferredAiMode.CLOUD_OPENAI, confirmedHybrid.effectiveMode)
        assertEquals(baseUrl, confirmedHybrid.expectedCloudBaseUrl)
        assertEquals(visionModel, confirmedHybrid.expectedCloudModel)

        // 5. LOCAL_GGUF stays local without cloud escalation
        val localMode = evaluateCircleVisionPrivacyGate(
            useImage = true,
            activeMode = PreferredAiMode.LOCAL_GGUF,
            localOnlyBlocked = false,
            cloudBaseUrl = baseUrl,
            visionModel = visionModel,
            userConfirmedCloudVision = false
        )
        assertEquals(CircleVisionDecision.ALLOW_LOCAL, localMode.decision)
        assertEquals(PreferredAiMode.LOCAL_GGUF, localMode.effectiveMode)
        assertNull(localMode.expectedCloudBaseUrl)
        assertNull(localMode.expectedCloudModel)
    }
}
