package com.privagpt.mobile.ai.orchestrator

import com.privagpt.mobile.ai.common.ToolCallRequest
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.data.db.ToolEntity
import com.privagpt.mobile.data.db.ToolKind
import com.privagpt.mobile.features.chat.isChatToolBlockedForMode
import com.privagpt.mobile.features.chat.sanitizeChatToolOutput
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import com.privagpt.mobile.shizuku.ToolExecutionResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityCloudLeakageTest {

    @Test
    fun readScreenIsBlockedInCloudAndHybridChatModesAndToolSchemas() {
        assertTrue(isChatToolBlockedForMode(PreferredAiMode.CLOUD_OPENAI, "read_screen"))
        assertTrue(isChatToolBlockedForMode(PreferredAiMode.HYBRID_LOCAL_CLOUD, "read_screen"))
        assertTrue(isChatToolBlockedForMode(PreferredAiMode.CLOUD_OPENAI, " READ_SCREEN "))
        assertFalse(isChatToolBlockedForMode(PreferredAiMode.LOCAL_GGUF, "read_screen"))
        assertFalse(isChatToolBlockedForMode(PreferredAiMode.CLOUD_OPENAI, "launch_app"))

        val tools = listOf(
            ToolEntity(
                name = "read_screen",
                description = "Read screen",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:read_screen",
                paramSchemaJson = "[]"
            ),
            ToolEntity(
                name = "launch_app",
                description = "Launch app",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:launch_app",
                paramSchemaJson = "[]"
            )
        )
        val cloudTools = PrivaAgentOrchestrator.filterToolsForMode(tools, isLocalOnly = false)
        assertFalse("Cloud tool list must exclude read_screen", cloudTools.any { it.name == "read_screen" })
        assertTrue("Cloud tool list should keep non-screen tools", cloudTools.any { it.name == "launch_app" })

        val localTools = PrivaAgentOrchestrator.filterToolsForMode(tools, isLocalOnly = true)
        assertTrue("Local tool list may include read_screen", localTools.any { it.name == "read_screen" })
    }

    @Test
    fun tapTextResultsAndStepHistoryNeverLeakScreenLabelsOnSuccessOrFailure() {
        val secretLabel = "OTP 918273 Transfer 5000 EGP"
        val tapCall = ToolCallRequest("tap_text", mapOf("text" to "Confirm"))
        val okRes = ToolExecutionResult(true, "tap_text", "Clicked '$secretLabel'", 12L)
        val failRes = ToolExecutionResult(false, "tap_text", "Visible: $secretLabel", 15L)

        val okHistory = PrivaAgentOrchestrator.formatStepHistoryEntry(tapCall, okRes)
        val failHistory = PrivaAgentOrchestrator.formatStepHistoryEntry(tapCall, failRes)
        assertFalse("Success stepHistory must not contain screen text", okHistory.contains(secretLabel))
        assertFalse("Failure stepHistory must not contain screen text", failHistory.contains(secretLabel))
        assertTrue(okHistory.contains("OK"))
        assertTrue(failHistory.contains("FAIL"))

        val okChat = sanitizeChatToolOutput(PreferredAiMode.CLOUD_OPENAI, "tap_text", okRes)
        val failChat = sanitizeChatToolOutput(PreferredAiMode.CLOUD_OPENAI, "tap_text", failRes)
        assertFalse(okChat.contains(secretLabel))
        assertFalse(failChat.contains(secretLabel))

        val okA11y = PrivaAccessibilityService.formatTapTextResult(found = true, success = true, viaGesture = false, blocked = false)
        val failA11y = PrivaAccessibilityService.formatTapTextResult(found = false, success = false, viaGesture = false, blocked = false)
        assertFalse(okA11y.contains("Visible:"))
        assertFalse(failA11y.contains("Visible:"))
    }

    @Test
    fun tapTextBlocksProtectedAndCustomBlockedAppsBeforeSearching() {
        assertTrue(
            "Known banking package must be blocked before node search",
            PrivaAccessibilityService.isTapTextBlockedPackage(
                rootPackages = listOf("com.instapay.app"),
                customBlocked = emptySet()
            )
        )
        assertTrue(
            "User-blocked package must be blocked before node search",
            PrivaAccessibilityService.isTapTextBlockedPackage(
                rootPackages = listOf("com.android.systemui", "com.private.notes"),
                customBlocked = setOf("com.private.notes")
            )
        )
        assertFalse(
            "Regular non-sensitive app should not be blocked",
            PrivaAccessibilityService.isTapTextBlockedPackage(
                rootPackages = listOf("com.example.calculator"),
                customBlocked = emptySet()
            )
        )
    }

    @Test
    fun tapTextFailsClosedWhenAnyRootHasNullBlankOrUnknownPackageName() {
        assertTrue(
            "Null root packageName must be blocked fail-closed before tree search",
            PrivaAccessibilityService.isTapTextBlockedPackage(
                rootPackages = listOf(null),
                customBlocked = emptySet()
            )
        )
        assertTrue(
            "Empty root packageName must be blocked fail-closed before tree search",
            PrivaAccessibilityService.isTapTextBlockedPackage(
                rootPackages = listOf(""),
                customBlocked = emptySet()
            )
        )
        assertTrue(
            "Whitespace root packageName must be blocked fail-closed before tree search",
            PrivaAccessibilityService.isTapTextBlockedPackage(
                rootPackages = listOf("   "),
                customBlocked = emptySet()
            )
        )
        assertTrue(
            "Unknown root packageName must be blocked fail-closed before tree search",
            PrivaAccessibilityService.isTapTextBlockedPackage(
                rootPackages = listOf("unknown"),
                customBlocked = emptySet()
            )
        )
        assertTrue(
            "Mixed roots containing a null packageName must fail-closed",
            PrivaAccessibilityService.isTapTextBlockedPackage(
                rootPackages = listOf("com.example.calculator", null),
                customBlocked = emptySet()
            )
        )
        assertTrue(
            "Mixed roots containing a blank packageName must fail-closed",
            PrivaAccessibilityService.isTapTextBlockedPackage(
                rootPackages = listOf("com.example.calculator", ""),
                customBlocked = emptySet()
            )
        )
        assertTrue(
            "Empty root package list must fail-closed",
            PrivaAccessibilityService.isTapTextBlockedPackage(
                rootPackages = emptyList(),
                customBlocked = emptySet()
            )
        )
    }

    @Test
    fun candidateRootCollectionFailsClosedOnMixedWindowsContainingAnyUnknownPackage() {
        data class FakeWindowRoot(val id: String, val pkg: String?)

        val ownPkg = "com.privagpt.mobile"
        val validRoot = FakeWindowRoot("calc", "com.example.calculator")
        val systemUiRoot = FakeWindowRoot("sysui", "com.android.systemui")
        val ownRoot = FakeWindowRoot("own", ownPkg)
        val bankingRoot = FakeWindowRoot("bank", "com.instapay.app")

        // Mixed windows (valid root + null/blank/unknown root) MUST fail closed BEFORE filtering
        // and MUST NOT fall back to activeRoot.
        val unknownVariants = listOf(null, "", "   ", "unknown", "UNKNOWN")
        for (badPkg in unknownVariants) {
            val mixed = listOf(validRoot, FakeWindowRoot("mystery", badPkg))
            val rawCollection = PrivaAccessibilityService.collectCandidateRootsFailClosed(
                windowRoots = mixed,
                activeRoot = validRoot,
                ownPackage = ownPkg,
                excludeOwnApp = true,
                packageOf = { it.pkg }
            )
            assertTrue("Mixed roots with '$badPkg' must be rejected", rawCollection.isRejected)
            assertEquals(
                PrivaAccessibilityService.CandidateRootRejection.UNKNOWN_PACKAGE,
                rawCollection.rejection
            )
            assertTrue("Rejected mixed roots must return empty list", rawCollection.roots.isEmpty())

            val tapResolution = PrivaAccessibilityService.resolveTapTextCandidateRoots(
                windowRoots = mixed,
                activeRoot = validRoot,
                ownPackage = ownPkg,
                excludeOwnApp = true,
                customBlocked = emptySet(),
                packageOf = { it.pkg }
            )
            assertTrue("Tap resolution must fail closed for mixed roots with '$badPkg'", tapResolution.isRejected)
            assertEquals(
                PrivaAccessibilityService.CandidateRootRejection.UNKNOWN_PACKAGE,
                tapResolution.rejection
            )
            assertTrue(tapResolution.roots.isEmpty())
        }

        // Mixed windows with a valid root + sensitive banking root must be rejected as BLOCKED_PACKAGE
        val blockedResolution = PrivaAccessibilityService.resolveTapTextCandidateRoots(
            windowRoots = listOf(validRoot, bankingRoot),
            activeRoot = validRoot,
            ownPackage = ownPkg,
            excludeOwnApp = true,
            customBlocked = emptySet(),
            packageOf = { it.pkg }
        )
        assertEquals(
            PrivaAccessibilityService.CandidateRootRejection.BLOCKED_PACKAGE,
            blockedResolution.rejection
        )
        assertTrue(blockedResolution.roots.isEmpty())

        // Clean mixed windows (systemui + own app + valid external app) succeed and filter out systemui/own
        val validResolution = PrivaAccessibilityService.resolveTapTextCandidateRoots(
            windowRoots = listOf(systemUiRoot, ownRoot, validRoot),
            activeRoot = null,
            ownPackage = ownPkg,
            excludeOwnApp = true,
            customBlocked = emptySet(),
            packageOf = { it.pkg }
        )
        assertFalse(validResolution.isRejected)
        assertEquals(listOf(validRoot), validResolution.roots)

        // Empty window list with unknown activeRoot must fail closed
        val unknownActive = PrivaAccessibilityService.resolveTapTextCandidateRoots(
            windowRoots = emptyList(),
            activeRoot = FakeWindowRoot("active_unknown", null),
            ownPackage = ownPkg,
            excludeOwnApp = true,
            customBlocked = emptySet(),
            packageOf = { it.pkg }
        )
        assertEquals(
            PrivaAccessibilityService.CandidateRootRejection.UNKNOWN_PACKAGE,
            unknownActive.rejection
        )
        assertTrue(unknownActive.roots.isEmpty())
    }
}
