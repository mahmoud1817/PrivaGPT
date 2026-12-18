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
}
