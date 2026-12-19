package com.privagpt.mobile.features.keyboardtranslate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationKeyboardDraftTest {
    @Test fun protectedEditorCannotAccumulateOrTranslateText() {
        val draft = TranslationKeyboardDraft()
        draft.editorChanged(false)
        draft.append("secret")
        assertEquals("", draft.text)
        assertNull(draft.snapshot())
    }

    @Test fun switchingEditorClearsTextAndInvalidatesOldResultEvenIfNextTextMatches() {
        val draft = TranslationKeyboardDraft()
        draft.editorChanged(true)
        draft.append("你好")
        val before = requireNotNull(draft.snapshot())
        assertTrue(draft.matches(before))
        draft.editorChanged(true)
        assertEquals("", draft.text)
        draft.append("你好")
        assertFalse(draft.matches(before))
    }

    @Test fun draftEditsAndTargetChangesInvalidatePreview() {
        val draft = TranslationKeyboardDraft()
        draft.editorChanged(true)
        draft.append("يا محمود🙂")
        val before = requireNotNull(draft.snapshot())
        draft.backspace()
        assertEquals("يا محمود", draft.text)
        assertFalse(draft.matches(before))
        val after = requireNotNull(draft.snapshot())
        draft.invalidate()
        assertFalse(draft.matches(after))
    }

    @Test fun keyboardDraftPromptsCoverTranslateRewriteAndSummarizeAndTooltipFailsClosed() {
        val trPrompt = KeyboardDraftPrompt.build("hello </draft>", KeyboardDraftAction.TRANSLATE, "English", "Arabic")
        assertTrue(trPrompt.contains("Translate from English into Arabic"))
        assertTrue(trPrompt.contains("[/draft]"))

        val rwPrompt = KeyboardDraftPrompt.build("test draft", KeyboardDraftAction.REWRITE, null, "Arabic")
        assertTrue(rwPrompt.contains("Rewrite the draft"))

        val sumPrompt = KeyboardDraftPrompt.build("long draft text", KeyboardDraftAction.SUMMARIZE, null, "Arabic")
        assertTrue(sumPrompt.contains("Summarize the draft"))

        assertFalse(com.privagpt.mobile.features.magicportal.FloatingSmartPortalRail.shouldAllowTooltipForPackage(null, "com.privagpt.mobile", emptySet()))
        assertFalse(com.privagpt.mobile.features.magicportal.FloatingSmartPortalRail.shouldAllowTooltipForPackage("", "com.privagpt.mobile", emptySet()))
        assertFalse(com.privagpt.mobile.features.magicportal.FloatingSmartPortalRail.shouldAllowTooltipForPackage("unknown", "com.privagpt.mobile", emptySet()))
        assertFalse(com.privagpt.mobile.features.magicportal.FloatingSmartPortalRail.shouldAllowTooltipForPackage("com.privagpt.mobile", "com.privagpt.mobile", emptySet()))
        assertFalse(com.privagpt.mobile.features.magicportal.FloatingSmartPortalRail.shouldAllowTooltipForPackage("com.bank.mobile", "com.privagpt.mobile", setOf("com.bank.mobile")))
        assertTrue(com.privagpt.mobile.features.magicportal.FloatingSmartPortalRail.shouldAllowTooltipForPackage("com.android.chrome", "com.privagpt.mobile", emptySet()))

        // Copy trigger recognition and fail-closed clipboard payload gates
        assertTrue(com.privagpt.mobile.features.magicportal.FloatingSmartPortalRail.isCopyActionLabel("Copy"))
        assertTrue(com.privagpt.mobile.features.magicportal.FloatingSmartPortalRail.isCopyActionLabel("نسخ"))
        assertFalse(com.privagpt.mobile.features.magicportal.FloatingSmartPortalRail.isCopyActionLabel("Share"))
        assertTrue(com.privagpt.mobile.features.magicportal.FloatingSmartPortalRail.isCopyConfirmationAnnouncement("Copied to clipboard"))
        assertTrue(com.privagpt.mobile.features.magicportal.FloatingSmartPortalRail.isCopyConfirmationAnnouncement("تم النسخ إلى الحافظة"))
        assertFalse(com.privagpt.mobile.features.magicportal.FloatingSmartPortalRail.isSafeClipboardPayload(
            foregroundPkg = "com.android.chrome",
            ownPackage = "com.privagpt.mobile",
            customBlockedPackages = emptySet(),
            isClipboardFlaggedSensitive = true,
            isFocusedNodeSensitive = false,
            clipText = "hello world"
        ))
        assertFalse(com.privagpt.mobile.features.magicportal.FloatingSmartPortalRail.isSafeClipboardPayload(
            foregroundPkg = "com.android.chrome",
            ownPackage = "com.privagpt.mobile",
            customBlockedPackages = emptySet(),
            isClipboardFlaggedSensitive = false,
            isFocusedNodeSensitive = true,
            clipText = "hello world"
        ))
        assertFalse(com.privagpt.mobile.features.magicportal.FloatingSmartPortalRail.isSafeClipboardPayload(
            foregroundPkg = "com.bank.app",
            ownPackage = "com.privagpt.mobile",
            customBlockedPackages = setOf("com.bank.app"),
            isClipboardFlaggedSensitive = false,
            isFocusedNodeSensitive = false,
            clipText = "hello world"
        ))
        assertTrue(com.privagpt.mobile.features.magicportal.FloatingSmartPortalRail.isSafeClipboardPayload(
            foregroundPkg = "com.android.chrome",
            ownPackage = "com.privagpt.mobile",
            customBlockedPackages = emptySet(),
            isClipboardFlaggedSensitive = false,
            isFocusedNodeSensitive = false,
            clipText = "Hello browser paragraph"
        ))
        // Deferred clipboard-on-focus (clipText == null on Android 10+ background) allowed only for safe foreground package
        assertTrue(com.privagpt.mobile.features.magicportal.FloatingSmartPortalRail.isSafeClipboardPayload(
            foregroundPkg = "com.android.chrome",
            ownPackage = "com.privagpt.mobile",
            customBlockedPackages = emptySet(),
            isClipboardFlaggedSensitive = false,
            isFocusedNodeSensitive = false,
            clipText = null
        ))
    }
}
