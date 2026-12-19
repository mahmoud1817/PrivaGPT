package com.privagpt.mobile.features.circlesearch

import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.core.perception.ScreenSnapshot
import com.privagpt.mobile.core.perception.ScreenSource
import com.privagpt.mobile.features.screentranslate.ConsentLaunchResult
import com.privagpt.mobile.features.screentranslate.PendingUnverifiedImageApproval
import com.privagpt.mobile.features.screentranslate.ScreenTranslateApprovalStore
import com.privagpt.mobile.features.screentranslate.ScreenTranslateCaptureOutcome
import com.privagpt.mobile.features.screentranslate.isScreenTranslateApprovalValid
import com.privagpt.mobile.features.screentranslate.launchConsentWithApprovalGuard
import com.privagpt.mobile.features.screentranslate.runScreenTranslateCaptureGuarded
import com.privagpt.mobile.features.screentranslate.shouldAbortPostCaptureUpload
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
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

        // Same origin, different path (/v1 vs /v2) MUST invalidate approval
        val changedPathSameOrigin = evaluateCircleVisionPrivacyGate(
            useImage = true,
            activeMode = PreferredAiMode.CLOUD_OPENAI,
            localOnlyBlocked = false,
            cloudBaseUrl = "https://openrouter.ai/api/v2",
            visionModel = "qwen/qwen2.5-vl-72b-instruct",
            approved = approval,
            currentSelectionId = 7L
        )
        assertEquals(CircleVisionDecision.REQUIRE_CLOUD_CONFIRMATION, changedPathSameOrigin.decision)

        // Same origin and path with trailing slash / surrounding whitespace remains valid
        val normalizedSamePath = evaluateCircleVisionPrivacyGate(
            useImage = true,
            activeMode = PreferredAiMode.CLOUD_OPENAI,
            localOnlyBlocked = false,
            cloudBaseUrl = "  https://openrouter.ai/api/v1/  ",
            visionModel = "qwen/qwen2.5-vl-72b-instruct",
            approved = approval,
            currentSelectionId = 7L
        )
        assertEquals(CircleVisionDecision.ALLOW_CLOUD_PINNED, normalizedSamePath.decision)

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
    fun screenTranslateApprovalBoundToFullBaseUrlIndependentCaptureIdConsentLaunchAndSingleUse() {
        val approval = PendingUnverifiedImageApproval(
            captureId = 11L,
            cloudBaseUrl = "https://openrouter.ai/api/v1",
            visionModel = "google/gemini-2.5-flash"
        )
        assertTrue(
            isScreenTranslateApprovalValid(
                approval = approval,
                currentCaptureId = 11L,
                cloudBaseUrl = "  https://openrouter.ai/api/v1/  ",
                visionModel = "google/gemini-2.5-flash"
            )
        )
        // Same origin but different path (/v1 vs /v2) must be rejected
        assertFalse(
            "Changing baseUrl path on the same origin must invalidate approval",
            isScreenTranslateApprovalValid(
                approval = approval,
                currentCaptureId = 11L,
                cloudBaseUrl = "https://openrouter.ai/api/v2",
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

        // Independent capture IDs, single-use consume, settings drift invalidation, and consent-launch failure cleanup
        val store = ScreenTranslateApprovalStore()
        val id1 = store.startNewCapture()
        val id2 = store.startNewCapture()
        assertNotEquals("Each capture attempt must get an independent captureId", id1, id2)

        // 1. Consent launch failure immediately invalidates stored approval
        store.recordUnverifiedApproval(
            PendingUnverifiedImageApproval(
                captureId = id2,
                cloudBaseUrl = "https://openrouter.ai/api/v1",
                visionModel = "google/gemini-2.5-flash"
            )
        )
        assertTrue(store.hasRecordedApproval())
        val failedLaunch = launchConsentWithApprovalGuard(
            store = store,
            captureId = id2,
            currentBaseUrl = "https://openrouter.ai/api/v1",
            currentVisionModel = "google/gemini-2.5-flash",
            requireExistingApproval = true,
            launchConsentActivity = { throw IllegalStateException("Consent activity launch failed") }
        )
        assertEquals(ConsentLaunchResult.CONSENT_LAUNCH_FAILED, failedLaunch)
        assertFalse("Approval must be cleared immediately on consent launch failure", store.hasRecordedApproval())
        assertFalse("Pending consent must be cleared immediately on consent launch failure", store.hasPendingConsent())
        assertNull(
            store.consumeConsentForCapture(
                returnedCaptureId = id2,
                currentBaseUrl = "https://openrouter.ai/api/v1",
                currentVisionModel = "google/gemini-2.5-flash"
            )
        )

        // 2. Successful consent launch + single-use consumption
        val id3 = store.startNewCapture()
        store.recordUnverifiedApproval(
            PendingUnverifiedImageApproval(
                captureId = id3,
                cloudBaseUrl = "https://openrouter.ai/api/v1",
                visionModel = "google/gemini-2.5-flash"
            )
        )
        var launchedId = -1L
        val okLaunch = launchConsentWithApprovalGuard(
            store = store,
            captureId = id3,
            currentBaseUrl = "https://openrouter.ai/api/v1/",
            currentVisionModel = "google/gemini-2.5-flash",
            requireExistingApproval = true,
            launchConsentActivity = { launchedId = it }
        )
        assertEquals(ConsentLaunchResult.LAUNCHED, okLaunch)
        assertEquals(id3, launchedId)

        // Wrong captureId returns null and invalidates single-use store
        val wrongId = store.consumeConsentForCapture(
            returnedCaptureId = id3 + 99L,
            currentBaseUrl = "https://openrouter.ai/api/v1",
            currentVisionModel = "google/gemini-2.5-flash"
        )
        assertNull("Mismatched captureId must reject consent", wrongId)
        assertFalse(store.hasRecordedApproval())
        assertFalse(store.hasPendingConsent())

        // Valid single-use consume succeeds once and fails on second replay
        val id4 = store.startNewCapture()
        store.recordUnverifiedApproval(
            PendingUnverifiedImageApproval(
                captureId = id4,
                cloudBaseUrl = "https://openrouter.ai/api/v1",
                visionModel = "google/gemini-2.5-flash"
            )
        )
        assertEquals(
            ConsentLaunchResult.LAUNCHED,
            launchConsentWithApprovalGuard(
                store = store,
                captureId = id4,
                currentBaseUrl = "https://openrouter.ai/api/v1",
                currentVisionModel = "google/gemini-2.5-flash",
                requireExistingApproval = true,
                launchConsentActivity = {}
            )
        )
        val firstConsume = store.consumeConsentForCapture(
            returnedCaptureId = id4,
            currentBaseUrl = "https://openrouter.ai/api/v1",
            currentVisionModel = "google/gemini-2.5-flash"
        )
        assertNotNull("First consume with matching captureId/baseUrl/model must succeed", firstConsume)
        assertTrue(firstConsume!!.hasExplicitUnverifiedApproval)
        val secondConsume = store.consumeConsentForCapture(
            returnedCaptureId = id4,
            currentBaseUrl = "https://openrouter.ai/api/v1",
            currentVisionModel = "google/gemini-2.5-flash"
        )
        assertNull("Approval must be single-use and cannot be replayed", secondConsume)

        // 3. Settings path drift (/v1 -> /v2) while consent is in flight rejects even when Accessibility is clean
        val id5 = store.startNewCapture()
        store.recordUnverifiedApproval(
            PendingUnverifiedImageApproval(
                captureId = id5,
                cloudBaseUrl = "https://openrouter.ai/api/v1",
                visionModel = "google/gemini-2.5-flash"
            )
        )
        assertEquals(
            ConsentLaunchResult.LAUNCHED,
            launchConsentWithApprovalGuard(
                store = store,
                captureId = id5,
                currentBaseUrl = "https://openrouter.ai/api/v1",
                currentVisionModel = "google/gemini-2.5-flash",
                requireExistingApproval = true,
                launchConsentActivity = {}
            )
        )
        val driftedConsume = store.consumeConsentForCapture(
            returnedCaptureId = id5,
            currentBaseUrl = "https://openrouter.ai/api/v2",
            currentVisionModel = "google/gemini-2.5-flash"
        )
        assertNull("Path drift (/v1 -> /v2) must invalidate consent unconditionally", driftedConsume)
    }

    @Test
    fun projectionLifecycleGuardedHandlesBusyExitLostPostSnapPackageSwitchAndAlwaysCleansUp() = runBlocking {
        val cleanNewsSnap = ScreenSnapshot(
            pkg = "com.example.news",
            ts = System.currentTimeMillis(),
            extractionMs = 2L,
            source = ScreenSource.ASSIST_STRUCTURE,
            nodes = emptyList(),
            blockedApp = false
        )
        val otherAppSnap = ScreenSnapshot(
            pkg = "com.example.messages",
            ts = System.currentTimeMillis(),
            extractionMs = 2L,
            source = ScreenSource.ASSIST_STRUCTURE,
            nodes = emptyList(),
            blockedApp = false
        )
        val unknownPkgSnap = ScreenSnapshot(
            pkg = "unknown",
            ts = System.currentTimeMillis(),
            extractionMs = 2L,
            source = ScreenSource.ASSIST_STRUCTURE,
            nodes = emptyList(),
            blockedApp = false
        )
        val bankingSnap = ScreenSnapshot(
            pkg = "com.instapay.app",
            ts = System.currentTimeMillis(),
            extractionMs = 2L,
            source = ScreenSource.ASSIST_STRUCTURE,
            nodes = emptyList(),
            blockedApp = true
        )

        // 1. Busy early exit (isWorking == true): initProjection and upload are NEVER called, no projection leaked
        var busyInitCalled = false
        var busyUploadCalled = false
        var busyCallbackCalled = false
        var busyReleaseCalled = false
        val busyOutcome = runScreenTranslateCaptureGuarded(
            tryAcquireWork = { false },
            releaseWork = { busyReleaseCalled = true },
            validateAndConsumeConsent = { true },
            capturePreSnapshot = { cleanNewsSnap },
            canProceedPreCapture = { true },
            initProjection = { busyInitCalled = true; true },
            captureFrameFile = { null },
            capturePostSnapshot = { cleanNewsSnap },
            shouldAbortPostCapture = { _, _ -> false },
            upload = { busyUploadCalled = true },
            cleanupProjection = {},
            onBusy = { busyCallbackCalled = true }
        )
        assertEquals(ScreenTranslateCaptureOutcome.SKIPPED_BUSY, busyOutcome)
        assertFalse("MediaProjection must not be created when already working", busyInitCalled)
        assertFalse(busyUploadCalled)
        assertFalse("Busy exit must not release the active job's work lock", busyReleaseCalled)
        assertTrue(busyCallbackCalled)

        // 2. Settings drift / invalid consent rejects even when Accessibility preSnap is clean
        val driftStore = ScreenTranslateApprovalStore()
        val driftId = driftStore.startNewCapture()
        driftStore.recordUnverifiedApproval(
            PendingUnverifiedImageApproval(driftId, "https://openrouter.ai/api/v1", "google/gemini-2.5-flash")
        )
        launchConsentWithApprovalGuard(
            store = driftStore,
            captureId = driftId,
            currentBaseUrl = "https://openrouter.ai/api/v1",
            currentVisionModel = "google/gemini-2.5-flash",
            requireExistingApproval = true,
            launchConsentActivity = {}
        )
        var driftCleanup = 0
        var driftRelease = 0
        var driftInitCalled = false
        var driftUploadCalled = false
        val driftOutcome = runScreenTranslateCaptureGuarded(
            tryAcquireWork = { true },
            releaseWork = { driftRelease++ },
            validateAndConsumeConsent = {
                driftStore.consumeConsentForCapture(
                    returnedCaptureId = driftId,
                    currentBaseUrl = "https://openrouter.ai/api/v2",
                    currentVisionModel = "google/gemini-2.5-flash"
                ) != null
            },
            capturePreSnapshot = { cleanNewsSnap },
            canProceedPreCapture = { true },
            initProjection = { driftInitCalled = true; true },
            captureFrameFile = { null },
            capturePostSnapshot = { cleanNewsSnap },
            shouldAbortPostCapture = { _, _ -> false },
            upload = { driftUploadCalled = true },
            cleanupProjection = { driftCleanup++ }
        )
        assertEquals(ScreenTranslateCaptureOutcome.CONSENT_INVALID, driftOutcome)
        assertFalse("Invalid/drifted consent must abort before MediaProjection creation even if a11y is clean", driftInitCalled)
        assertFalse(driftUploadCalled)
        assertEquals(1, driftCleanup)
        assertEquals(1, driftRelease)

        // 3. Lost postSnap (preSnap != null -> postSnap == null) without explicit unverified approval aborts & deletes temp file
        val lostSnapFile = File.createTempFile("privagpt_lost_postsnap_", ".jpg").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        assertTrue(
            shouldAbortPostCaptureUpload(
                localOnlyBlocked = false,
                preSnap = cleanNewsSnap,
                postSnap = null,
                hasExplicitUnverifiedApprovalForCapture = false
            )
        )
        var lostCleanup = 0
        var lostRelease = 0
        var lostUpload = false
        var lostAborted = false
        val lostOutcome = runScreenTranslateCaptureGuarded(
            tryAcquireWork = { true },
            releaseWork = { lostRelease++ },
            validateAndConsumeConsent = { true },
            capturePreSnapshot = { cleanNewsSnap },
            canProceedPreCapture = { true },
            initProjection = { true },
            captureFrameFile = { lostSnapFile },
            capturePostSnapshot = { null },
            shouldAbortPostCapture = { pre, post ->
                shouldAbortPostCaptureUpload(
                    localOnlyBlocked = false,
                    preSnap = pre,
                    postSnap = post,
                    hasExplicitUnverifiedApprovalForCapture = false
                )
            },
            upload = { lostUpload = true },
            cleanupProjection = { lostCleanup++ },
            onPostCaptureAborted = { lostAborted = true }
        )
        assertEquals(ScreenTranslateCaptureOutcome.ABORTED_POST_CAPTURE_TOCTOU, lostOutcome)
        assertFalse("Upload must abort when postSnap verification is lost", lostUpload)
        assertTrue(lostAborted)
        assertFalse("Temp screenshot must be deleted when postSnap is lost", lostSnapFile.exists())
        assertEquals(1, lostCleanup)
        assertEquals(1, lostRelease)

        // 4. Foreground package switch between preSnap and postSnap (and unknown postSnap pkg) aborts & deletes temp file
        assertTrue(
            shouldAbortPostCaptureUpload(
                localOnlyBlocked = false,
                preSnap = cleanNewsSnap,
                postSnap = otherAppSnap,
                hasExplicitUnverifiedApprovalForCapture = false
            )
        )
        assertTrue(
            shouldAbortPostCaptureUpload(
                localOnlyBlocked = false,
                preSnap = cleanNewsSnap,
                postSnap = unknownPkgSnap,
                hasExplicitUnverifiedApprovalForCapture = true
            )
        )
        assertTrue(
            shouldAbortPostCaptureUpload(
                localOnlyBlocked = false,
                preSnap = cleanNewsSnap,
                postSnap = bankingSnap,
                hasExplicitUnverifiedApprovalForCapture = true
            )
        )
        assertFalse(
            shouldAbortPostCaptureUpload(
                localOnlyBlocked = false,
                preSnap = cleanNewsSnap,
                postSnap = cleanNewsSnap,
                hasExplicitUnverifiedApprovalForCapture = false
            )
        )

        val switchedPkgFile = File.createTempFile("privagpt_pkg_switch_", ".jpg").apply {
            writeBytes(byteArrayOf(5, 6, 7, 8))
        }
        var switchCleanup = 0
        var switchRelease = 0
        var switchUpload = false
        var switchAborted = false
        val switchOutcome = runScreenTranslateCaptureGuarded(
            tryAcquireWork = { true },
            releaseWork = { switchRelease++ },
            validateAndConsumeConsent = { true },
            capturePreSnapshot = { cleanNewsSnap },
            canProceedPreCapture = { true },
            initProjection = { true },
            captureFrameFile = { switchedPkgFile },
            capturePostSnapshot = { otherAppSnap },
            shouldAbortPostCapture = { pre, post ->
                shouldAbortPostCaptureUpload(
                    localOnlyBlocked = false,
                    preSnap = pre,
                    postSnap = post,
                    hasExplicitUnverifiedApprovalForCapture = false
                )
            },
            upload = { switchUpload = true },
            cleanupProjection = { switchCleanup++ },
            onPostCaptureAborted = { switchAborted = true }
        )
        assertEquals(ScreenTranslateCaptureOutcome.ABORTED_POST_CAPTURE_TOCTOU, switchOutcome)
        assertFalse("Upload must abort when foreground package changes between pre and post capture", switchUpload)
        assertTrue(switchAborted)
        assertFalse("Temp screenshot must be deleted immediately on package switch", switchedPkgFile.exists())
        assertEquals(1, switchCleanup)
        assertEquals(1, switchRelease)

        // 5. Exception thrown inside initProjection still cleans up projection and releases work
        var initThrowCleanup = 0
        var initThrowRelease = 0
        var caughtInitFailure = false
        try {
            runScreenTranslateCaptureGuarded(
                tryAcquireWork = { true },
                releaseWork = { initThrowRelease++ },
                validateAndConsumeConsent = { true },
                capturePreSnapshot = { cleanNewsSnap },
                canProceedPreCapture = { true },
                initProjection = { throw IllegalStateException("createVirtualDisplay failed") },
                captureFrameFile = { null },
                capturePostSnapshot = { cleanNewsSnap },
                shouldAbortPostCapture = { _, _ -> false },
                upload = {},
                cleanupProjection = { initThrowCleanup++ }
            )
        } catch (_: IllegalStateException) {
            caughtInitFailure = true
        }
        assertTrue(caughtInitFailure)
        assertEquals("Projection cleanup must run when initProjection throws", 1, initThrowCleanup)
        assertEquals("Work lock must be released when initProjection throws", 1, initThrowRelease)
    }
}
