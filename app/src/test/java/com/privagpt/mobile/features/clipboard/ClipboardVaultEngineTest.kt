package com.privagpt.mobile.features.clipboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardVaultEngineTest {

    @Test
    fun `classifies links OTP phones emails and json accurately`() {
        assertEquals(ClipboardCategory.LINK, ClipboardVaultEngine.classify("https://openai.com/docs"))
        assertEquals(ClipboardCategory.OTP_CODE, ClipboardVaultEngine.classify("492815"))
        assertEquals(ClipboardCategory.PHONE, ClipboardVaultEngine.classify("+20 100 234 5678"))
        assertEquals(ClipboardCategory.EMAIL, ClipboardVaultEngine.classify("dev@privagpt.app"))
        assertEquals(ClipboardCategory.JSON_CODE, ClipboardVaultEngine.classify("""{"ok":true}"""))
        assertEquals(ClipboardCategory.TEXT, ClipboardVaultEngine.classify("ملاحظة لاجتماع بكرة"))
    }

    @Test
    fun `addOrPromote deduplicates preserves pins and roundtrips JSON`() {
        var list = ClipboardVaultEngine.addOrPromote(emptyList(), "First note", 100L)
        list = ClipboardVaultEngine.addOrPromote(list, "991234", 200L)
        list = ClipboardVaultEngine.togglePin(list, list.last().id) // pin "First note"
        list = ClipboardVaultEngine.addOrPromote(list, "Second unpinned", 300L)

        // Pinned item remains first even with older timestamp
        assertTrue(list.first().pinned)
        assertEquals("First note", list.first().text)

        val restored = ClipboardVaultEngine.decodeList(ClipboardVaultEngine.encodeList(list))
        assertEquals(3, restored.size)
        val onlyUnpinnedRemoved = ClipboardVaultEngine.clearUnpinned(restored)
        assertEquals(1, onlyUnpinnedRemoved.size)
    }
}
