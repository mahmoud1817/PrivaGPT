package com.privagpt.mobile.features.magicportal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartPortalEntryTest {
    @Test fun selectedTextAndSharedTextUseOnlyTheirOwnExtra() {
        assertEquals("النص المحدد", SmartPortalEntry.selectedText(
            "android.intent.action.PROCESS_TEXT", StringBuilder(" النص المحدد "), "different share", "different internal"
        ))
        assertEquals("نص مشترك", SmartPortalEntry.selectedText(
            "android.intent.action.SEND", "different selection", " نص مشترك ", "different internal"
        ))
    }

    @Test fun absentPublicPayloadNeverFallsBackToInternalOrAnotherExtra() {
        assertEquals("", SmartPortalEntry.selectedText("android.intent.action.PROCESS_TEXT", null, "share", "internal"))
        assertEquals("", SmartPortalEntry.selectedText("android.intent.action.SEND", "selection", null, "internal"))
        assertEquals("", SmartPortalEntry.selectedText("android.intent.action.VIEW", "selection", "shared", "internal"))
    }

    @Test fun historicalAppOwnedEntryRemainsUsable() {
        assertEquals("clipboard item", SmartPortalEntry.selectedText(null, "selection", "share", "clipboard item"))
    }

    @Test fun incomingPayloadIsBoundedAndPlainEditableSpacesAreKept() {
        assertEquals(SmartPortalEntry.MAX_CHARS, SmartPortalEntry.selectedText(
            "android.intent.action.SEND", null, "a".repeat(30_000), null).length
        )
        assertEquals("كلمة ", SmartPortalEntry.limit("كلمة "))
        assertTrue(MagicPortalEngine.analyze("verification code: 928731").isSensitive)
    }

    @Test fun floatingTooltipAllowsDeferredBrowserSelectionAndBlocksSensitivePackages() {
        assertTrue(
            FloatingSmartPortalRail.hasNonEmptySelectionRange(
                fromIndex = 5, toIndex = 20, nodeSelectionStart = -1, nodeSelectionEnd = -1
            )
        )
        assertTrue(
            FloatingSmartPortalRail.hasNonEmptySelectionRange(
                fromIndex = -1, toIndex = -1, nodeSelectionStart = 2, nodeSelectionEnd = 10
            )
        )
        assertTrue(
            FloatingSmartPortalRail.isSafeClipboardPayload(
                foregroundPkg = "com.android.chrome",
                ownPackage = "com.privagpt.mobile",
                customBlockedPackages = emptySet(),
                isClipboardFlaggedSensitive = false,
                isFocusedNodeSensitive = false,
                clipText = null
            )
        )
        assertEquals(
            false,
            FloatingSmartPortalRail.isSafeClipboardPayload(
                foregroundPkg = null,
                ownPackage = "com.privagpt.mobile",
                customBlockedPackages = emptySet(),
                isClipboardFlaggedSensitive = false,
                isFocusedNodeSensitive = false,
                clipText = null
            )
        )
        assertEquals(
            false,
            FloatingSmartPortalRail.isSafeClipboardPayload(
                foregroundPkg = "com.android.chrome",
                ownPackage = "com.privagpt.mobile",
                customBlockedPackages = emptySet(),
                isClipboardFlaggedSensitive = true,
                isFocusedNodeSensitive = false,
                clipText = null
            )
        )
    }
}
