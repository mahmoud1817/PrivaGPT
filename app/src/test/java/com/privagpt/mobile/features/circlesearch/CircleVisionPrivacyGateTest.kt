package com.privagpt.mobile.features.circlesearch

import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.core.perception.ScreenSnapshot
import com.privagpt.mobile.core.perception.ScreenSource
import com.privagpt.mobile.core.security.CloudConfigRevisionTracker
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

    @Test
    fun screenTranslateApprovalInvalidatedOnAtoBtoASettingsOscillationViaRevision() = runBlocking {
        val baseUrlA = "https://openrouter.ai/api/v1"
        val modelA = "google/gemini-2.5-flash"
        val tracker = CloudConfigRevisionTracker(initialRevision = 10L)

        // 1. User approves unverified capture at config A (revision = 10)
        val revAtApproval = tracker.current
        val store = ScreenTranslateApprovalStore()
        val captureId = store.startNewCapture()
        val approvalAtA = PendingUnverifiedImageApproval(
            captureId = captureId,
            cloudBaseUrl = baseUrlA,
            visionModel = modelA,
            settingsRevision = revAtApproval
        )
        store.recordUnverifiedApproval(approvalAtA)
        assertEquals(
            ConsentLaunchResult.LAUNCHED,
            launchConsentWithApprovalGuard(
                store = store,
                captureId = captureId,
                currentBaseUrl = baseUrlA,
                currentVisionModel = modelA,
                requireExistingApproval = true,
                currentSettingsRevision = revAtApproval,
                launchConsentActivity = {}
            )
        )

        // 2. While waiting for system MediaProjection consent, settings change A -> B -> A.
        // Even if the immediate observer hadn't fired yet, monotonic revision catches the oscillation.
        val revAtB = tracker.bump()
        val revBackAtA = tracker.bump()
        assertEquals(11L, revAtB)
        assertEquals(12L, revBackAtA)

        // 3. Even though baseUrl and model strings are identical to A, revision mismatch MUST reject!
        assertFalse(
            "A -> B -> A must invalidate PendingUnverifiedImageApproval via settingsRevision",
            isScreenTranslateApprovalValid(
                approval = approvalAtA,
                currentCaptureId = captureId,
                cloudBaseUrl = baseUrlA,
                visionModel = modelA,
                currentSettingsRevision = revBackAtA
            )
        )
        var initCalled = false
        var uploadCalled = false
        var cleanupCount = 0
        var releaseCount = 0
        val outcome = runScreenTranslateCaptureGuarded(
            tryAcquireWork = { true },
            releaseWork = { releaseCount++ },
            validateAndConsumeConsent = {
                store.consumeConsentForCapture(
                    returnedCaptureId = captureId,
                    currentBaseUrl = baseUrlA,
                    currentVisionModel = modelA,
                    currentSettingsRevision = revBackAtA
                ) != null
            },
            capturePreSnapshot = { null },
            canProceedPreCapture = { true },
            initProjection = { initCalled = true; true },
            captureFrameFile = { null },
            capturePostSnapshot = { null },
            shouldAbortPostCapture = { _, _ -> false },
            upload = { uploadCalled = true },
            cleanupProjection = { cleanupCount++ }
        )
        assertEquals(ScreenTranslateCaptureOutcome.CONSENT_INVALID, outcome)
        assertFalse("Projection must not start after A -> B -> A settings oscillation", initCalled)
        assertFalse("Upload must not occur after A -> B -> A settings oscillation", uploadCalled)
        assertEquals(1, cleanupCount)
        assertEquals(1, releaseCount)

        // 4. Immediate settings change event also clears pending approval and consent immediately at A -> B
        val captureId2 = store.startNewCapture()
        val revBeforeChange = tracker.current
        store.recordUnverifiedApproval(
            PendingUnverifiedImageApproval(
                captureId = captureId2,
                cloudBaseUrl = baseUrlA,
                visionModel = modelA,
                settingsRevision = revBeforeChange
            )
        )
        assertEquals(
            ConsentLaunchResult.LAUNCHED,
            launchConsentWithApprovalGuard(
                store = store,
                captureId = captureId2,
                currentBaseUrl = baseUrlA,
                currentVisionModel = modelA,
                requireExistingApproval = true,
                currentSettingsRevision = revBeforeChange,
                launchConsentActivity = {}
            )
        )
        assertTrue(store.hasRecordedApproval())
        assertTrue(store.hasPendingConsent())
        val revAfterChange = tracker.bump()
        assertTrue(
            "Settings change notification must immediately invalidate pending approval & consent",
            store.onSettingsRevisionChanged(revAfterChange)
        )
        assertFalse(store.hasRecordedApproval())
        assertFalse(store.hasPendingConsent())
    }

    @Test
    fun lostPostSnapVerificationAbortsEvenWithExplicitUnverifiedApprovalAndCleansUp() = runBlocking {
        val cleanNewsSnap = ScreenSnapshot(
            pkg = "com.example.news",
            ts = System.currentTimeMillis(),
            extractionMs = 2L,
            source = ScreenSource.ASSIST_STRUCTURE,
            nodes = emptyList(),
            blockedApp = false
        )

        // Losing verification mid-capture (preSnap != null && postSnap == null) MUST abort
        // unconditionally even when hasExplicitUnverifiedApprovalForCapture == true.
        assertTrue(
            "preSnap != null && postSnap == null must abort even when explicit approval is true",
            shouldAbortPostCaptureUpload(
                localOnlyBlocked = false,
                preSnap = cleanNewsSnap,
                postSnap = null,
                hasExplicitUnverifiedApprovalForCapture = true
            )
        )
        // Explicit unverified approval only permits null postSnap when preSnap was ALSO null.
        assertFalse(
            "preSnap == null && postSnap == null remains permitted only with explicit unverified approval",
            shouldAbortPostCaptureUpload(
                localOnlyBlocked = false,
                preSnap = null,
                postSnap = null,
                hasExplicitUnverifiedApprovalForCapture = true
            )
        )

        val tempFile = File.createTempFile("privagpt_lost_postsnap_explicit_", ".jpg").apply {
            writeBytes(byteArrayOf(9, 8, 7, 6))
        }
        var uploadCalled = false
        var postCaptureAbortedCalled = false
        var cleanupCount = 0
        var releaseCount = 0
        val outcome = runScreenTranslateCaptureGuarded(
            tryAcquireWork = { true },
            releaseWork = { releaseCount++ },
            validateAndConsumeConsent = { true },
            capturePreSnapshot = { cleanNewsSnap },
            canProceedPreCapture = { true },
            initProjection = { true },
            captureFrameFile = { tempFile },
            capturePostSnapshot = { null },
            shouldAbortPostCapture = { pre, post ->
                shouldAbortPostCaptureUpload(
                    localOnlyBlocked = false,
                    preSnap = pre,
                    postSnap = post,
                    hasExplicitUnverifiedApprovalForCapture = true
                )
            },
            upload = { uploadCalled = true },
            cleanupProjection = { cleanupCount++ },
            onPostCaptureAborted = { postCaptureAbortedCalled = true }
        )
        assertEquals(ScreenTranslateCaptureOutcome.ABORTED_POST_CAPTURE_TOCTOU, outcome)
        assertFalse("Upload must be blocked when verification is lost mid-capture despite approval=true", uploadCalled)
        assertTrue("Post-capture abort callback must fire", postCaptureAbortedCalled)
        assertFalse("Temp screenshot file must be deleted on verification loss", tempFile.exists())
        assertEquals("Projection cleanup must be called", 1, cleanupCount)
        assertEquals("Work lock must be released", 1, releaseCount)
    }
}
