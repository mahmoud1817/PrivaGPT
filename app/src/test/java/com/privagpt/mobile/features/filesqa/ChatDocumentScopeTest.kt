package com.privagpt.mobile.features.filesqa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatDocumentScopeTest {
    @Test fun opensWithoutCloudOrOldScopeAndSelectsOnlyTheReturnedDocument() {
        val old = FilesQaUiState(mode = FilesQaMode.ONLINE, selectedDocIds = setOf(4, 9))
        val importing = old.beginChatDocumentImport(10)
        assertEquals(FilesQaMode.INSTANT, importing.mode)
        assertEquals(emptySet<Long>(), importing.allowedIds(setOf(4, 9, 12)))

        val ready = importing.selectImportedChatDocument(10, 12)
        assertEquals(setOf(12L), ready.allowedIds(setOf(4, 9, 12)))
        assertNull(ready.pendingChatImportToken)
    }

    @Test fun ignoresLateCompletionAfterNewPickOrExplicitScopeChange() {
        val pending = FilesQaUiState().beginChatDocumentImport(21)
        val next = pending.beginChatDocumentImport(22)
        assertEquals(next, next.selectImportedChatDocument(21, 17))

        val changed = pending.copy(selectedDocIds = setOf(18), pendingChatImportToken = null)
        assertEquals(changed, changed.selectImportedChatDocument(21, 17))
        assertEquals(next, next.selectImportedChatDocument(21, 99))
    }
}
