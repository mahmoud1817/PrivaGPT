package com.privagpt.mobile.features.chat

import com.privagpt.mobile.features.websearch.WebSearchHit
import com.privagpt.mobile.features.websearch.WebSearchResponse
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class ChatWebEvidenceTest {
    private val hit = WebSearchHit("Test source", "Fact from an HTTP response.", "https://example.com/test", "example.com")
    private fun result(vararg hits: WebSearchHit, fallback: Boolean = false) =
        WebSearchResponse("example query", hits.toList(), false, 1, fallback)

    @Test fun noNetworkPolicyRunsBeforeAnyFetch() = runTest {
        val value = ChatWebEvidence.prepare("example query", { true }) { error("Must not send a request") }
        assertSame(ChatWebEvidence.OfflinePolicy, value)
    }

    @Test fun browserFallbackAndEmptyResultsNeverBecomeAPlainChatAnswer() = runTest {
        assertSame(ChatWebEvidence.Unavailable, ChatWebEvidence.prepare("query", { false }) { result(hit, fallback = true) })
        assertSame(ChatWebEvidence.Unavailable, ChatWebEvidence.prepare("query", { false }) { result() })
        assertSame(ChatWebEvidence.Unavailable, ChatWebEvidence.prepare("query", { false }) {
            result(hit.copy(url = "file:///private"))
        })
    }

    @Test fun resultsBecomeAModelIndependentPromptAndAreDiscardedIfNetworkPolicyChanges() = runTest {
        val response = ChatWebEvidence.prepare("example query", { false }) { received ->
            assertEquals("example query", received)
            result(hit)
        } as ChatWebEvidence.Grounded
        assertEquals(listOf(hit), response.hits)
        assertTrue(response.prompt.contains("[1] Test source"))
        assertTrue(response.prompt.contains("Fact from an HTTP response."))
        var blocked = false
        assertSame(ChatWebEvidence.OfflinePolicy, ChatWebEvidence.prepare("query", { blocked }) {
            blocked = true
            result(hit)
        })
    }
}
