package com.privagpt.mobile.features.memory

import com.privagpt.mobile.core.hardware.PreferredAiMode
import org.junit.Assert.*
import org.junit.Test

class ChatMemoryPolicyTest {
    @Test fun externalOrActionRequestsCannotReadVaultEvenWhenOptedIn() {
        for (mode in PreferredAiMode.entries) {
            val localMode = mode == PreferredAiMode.LOCAL_GGUF || mode == PreferredAiMode.HYBRID_LOCAL_CLOUD
            assertEquals(localMode, ChatMemoryPolicy.eligible(true, mode, false, false))
            assertFalse(ChatMemoryPolicy.eligible(false, mode, false, false))
            assertFalse(ChatMemoryPolicy.eligible(true, mode, true, false))
            assertFalse(ChatMemoryPolicy.eligible(true, mode, false, true))
        }
    }

    @Test fun outputBoundAndQuotedAsData() {
        val facts = List(20) { PersonalMemoryFact(id = it.toLong(), text = "S$it \"quoted\"\nrow") }
        val block = ChatMemoryPolicy.snapshot(facts).localContextBlock()
        assertTrue(block.contains("S0 \\\"quoted\\\"\\nrow"))
        assertTrue(block.contains("S5 "))
        assertFalse(block.contains("S6 "))
        assertEquals(7, block.lines().size)
        val maximal = List(20) { PersonalMemoryFact(id = it.toLong(), text = "س".repeat(280)) }
        assertTrue(ChatMemoryPolicy.snapshot(maximal).localContextBlock().substringAfter('\n').length <= 1200)
    }

    @Test fun fingerprintTracksOnlyTheEffectiveLocalPayload() {
        val fact = PersonalMemoryFact(id = 2L, text = "synthetic")
        val orig = ChatMemoryPolicy.snapshot(listOf(fact))
        assertEquals(orig.fingerprint, ChatMemoryPolicy.snapshot(listOf(fact)).fingerprint)
        assertNotEquals(orig.fingerprint, ChatMemoryPolicy.snapshot(listOf(fact.copy(text = "edited"))).fingerprint)
        assertNotEquals(orig.fingerprint, ChatMemoryPolicy.snapshot(emptyList()).fingerprint)
        assertEquals(64, orig.fingerprint.length)
        assertFalse(orig.fingerprint.contains(fact.text))
    }

    @Test fun markedLocalRepliesAreNeverReusedAutomatically() {
        assertFalse(ChatMemoryPolicy.retainedInAutomaticHistory(ChatMemoryPolicy.TAINTED_REPLY_MODE))
        assertTrue(ChatMemoryPolicy.retainedInAutomaticHistory("Mode 1: Local model (Offline)"))
    }
}
