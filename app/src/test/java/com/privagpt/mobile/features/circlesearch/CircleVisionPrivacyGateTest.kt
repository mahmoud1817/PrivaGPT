package com.privagpt.mobile.features.circlesearch

import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.core.perception.ScreenSnapshot
import com.privagpt.mobile.core.perception.ScreenSource
import com.privagpt.mobile.features.screentranslate.PendingUnverifiedImageApproval
import com.privagpt.mobile.features.screentranslate.isScreenTranslateApprovalValid
import com.privagpt.mobile.features.screentranslate.runScreenTranslateCaptureGuarded
import com.privagpt.mobile.features.screentranslate.shouldAbortPostCaptureUpload
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CircleVisionPrivacyGateTest {

    @Test
    fun hybridModeRequiresExplicitVisionCloudApprovalAndBlocksUnderLocalOnly() {
        val baseUrl = "https://openrouter.ai/api/v1"
        val visionModel = "qwen/qwen2.5-vl-72b-instruct"
        val matchingApproval = PendingVisionApproval(
            question = "Explain",
            cloudHost = "openrouter.ai",
            cloudBaseUrl = baseUrl,
            visionModel = visionModel,
            selectionId = 42L
        )

        // 1. Local-only firewall blocks completely even if previously confirmed
        val blockedPlan = evaluateCircleVisionPrivacyGate(
            useImage = true,
            activeMode = PreferredAiMode.HYBRID_LOCAL_CLOUD,
            localOnlyBlocked = true,
            cloudBaseUrl = baseUrl,
            visionModel = visionModel,
            approved = matchingApproval,
            currentSelectionId = 42L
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
            approved = null,
            currentSelectionId = 42L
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
            approved = null,
            currentSelectionId = 42L
        )
        assertEquals(CircleVisionDecision.REQUIRE_CLOUD_CONFIRMATION, unconfirmedCloud.decision)

        // 4. Once confirmed with matching destination, model, and selectionId, uploads pinned
        val confirmedHybrid = evaluateCircleVisionPrivacyGate(
            useImage = true,
            activeMode = PreferredAiMode.HYBRID_LOCAL_CLOUD,
            localOnlyBlocked = false,
            cloudBaseUrl = baseUrl,
            visionModel = visionModel,
            approved = matchingApproval,
            currentSelectionId = 42L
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
            approved = null,
            currentSelectionId = 42L
        )
        assertEquals(CircleVisionDecision.ALLOW_LOCAL, localMode.decision)
        assertEquals(PreferredAiMode.LOCAL_GGUF, localMode.effectiveMode)
        assertNull(localMode.expectedCloudBaseUrl)
        assertNull(localMode.expectedCloudModel)
    }

    @Test
    fun circleVisionApprovalInvalidatedWhenBaseUrlModelOrSelectionChanges() {
        val approval = PendingVisionApproval(
            question = "Explain",
            cloudHost = "openrouter.ai",
            cloudBaseUrl = "https://openrouter.ai/api/v1",
            visionModel = "qwen/qwen2.5-vl-72b-instruct",
            selectionId = 7L
        )

        val changedHost = evaluateCircleVisionPrivacyGate(
            useImage = true,
            activeMode = PreferredAiMode.CLOUD_OPENAI,
            localOnlyBlocked = false,
            cloudBaseUrl = "https://api.openai.com/v1",
            visionModel = "qwen/qwen2.5-vl-72b-instruct",
            approved = approval,
            currentSelectionId = 7L
        )
        assertEquals(CircleVisionDecision.REQUIRE_CLOUD_CONFIRMATION, changedHost.decision)

        val changedModel = evaluateCircleVisionPrivacyGate(
            useImage = true,
            activeMode = PreferredAiMode.CLOUD_OPENAI,
            localOnlyBlocked = false,
            cloudBaseUrl = "https://openrouter.ai/api/v1",
            visionModel = "gpt-4o",
            approved = approval,
            currentSelectionId = 7L
        )
        assertEquals(CircleVisionDecision.REQUIRE_CLOUD_CONFIRMATION, changedModel.decision)

        val redrawnSelection = evaluateCircleVisionPrivacyGate(
            useImage = true,
            activeMode = PreferredAiMode.CLOUD_OPENAI,
            localOnlyBlocked = false,
            cloudBaseUrl = "https://openrouter.ai/api/v1",
            visionModel = "qwen/qwen2.5-vl-72b-instruct",
            approved = approval,
            currentSelectionId = 8L
        )
        assertEquals(CircleVisionDecision.REQUIRE_CLOUD_CONFIRMATION, redrawnSelection.decision)
    }

    @Test
    fun screenTranslateApprovalBoundToCaptureIdBaseUrlAndModel() {
        val approval = PendingUnverifiedImageApproval(
            captureId = 11L,
            cloudBaseUrl = "https://openrouter.ai/api/v1",
            visionModel = "google/gemini-2.5-flash"
        )
        assertTrue(
            isScreenTranslateApprovalValid(
                approval = approval,
                currentCaptureId = 11L,
                cloudBaseUrl = "https://openrouter.ai/api/v1",
                visionModel = "google/gemini-2.5-flash"
            )
        )
        assertFalse(
            isScreenTranslateApprovalValid(
                approval = approval,
                currentCaptureId = 12L,
                cloudBaseUrl = "https://openrouter.ai/api/v1",
                visionModel = "google/gemini-2.5-flash"
            )
        )
        assertFalse(
            isScreenTranslateApprovalValid(
                approval = approval,
                currentCaptureId = 11L,
                cloudBaseUrl = "https://api.groq.com/openai/v1",
                visionModel = "google/gemini-2.5-flash"
            )
        )
        assertFalse(
            isScreenTranslateApprovalValid(
                approval = approval,
                currentCaptureId = 11L,
                cloudBaseUrl = "https://openrouter.ai/api/v1",
                visionModel = "gpt-4o-mini"
            )
        )
    }

    @Test
    fun projectionCleanupAlwaysRunsOnEarlyFailureAndPostCaptureToctouDeletesTempFile() = runBlocking {
        // 1. Early failure (e.g. timeout / blocked / missing model returning null) still runs cleanupProjection
        var earlyCleanupCount = 0
        var earlyUploadCalled = false
        val earlyResult = runScreenTranslateCaptureGuarded(
            captureAndValidate = { null },
            postCaptureCheck = { false },
            upload = { earlyUploadCalled = true },
            cleanupProjection = { earlyCleanupCount++ }
        )
        assertFalse(earlyResult)
        assertFalse(earlyUploadCalled)
        assertEquals("Projection cleanup must run on early exit", 1, earlyCleanupCount)

        // 2. Post-capture screen change to protected app aborts upload, deletes file, and cleans up projection
        val tmpFile = File.createTempFile("privagpt_toctou_", ".jpg")
        tmpFile.writeBytes(byteArrayOf(1, 2, 3, 4))
        assertTrue(tmpFile.exists())

        val bankingSnap = ScreenSnapshot(
            pkg = "com.instapay.app",
            ts = System.currentTimeMillis(),
            extractionMs = 2L,
            source = ScreenSource.ASSIST_STRUCTURE,
            nodes = emptyList(),
            blockedApp = true
        )
        assertTrue(shouldAbortPostCaptureUpload(localOnlyBlocked = false, postSnap = bankingSnap))

        var toctouCleanupCount = 0
        var toctouUploadCalled = false
        var abortCallbackCalled = false
        val toctouResult = runScreenTranslateCaptureGuarded(
            captureAndValidate = { tmpFile },
            postCaptureCheck = { shouldAbortPostCaptureUpload(localOnlyBlocked = false, postSnap = bankingSnap) },
            upload = { toctouUploadCalled = true },
            cleanupProjection = { toctouCleanupCount++ },
            onPostCaptureAborted = { abortCallbackCalled = true }
        )
        assertFalse("Upload must abort when foreground switches to protected app", toctouResult)
        assertFalse("Cloud upload must never be invoked after TOCTOU abort", toctouUploadCalled)
        assertTrue("Abort handler must run", abortCallbackCalled)
        assertFalse("Temporary screenshot must be deleted immediately", tmpFile.exists())
        assertEquals("Projection cleanup must run after TOCTOU abort", 1, toctouCleanupCount)
    }
}
