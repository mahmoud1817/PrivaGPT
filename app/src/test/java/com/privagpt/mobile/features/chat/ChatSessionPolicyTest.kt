package com.privagpt.mobile.features.chat

import com.privagpt.mobile.core.hardware.PreferredAiMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSessionPolicyTest {
    private val localId = chatRouteIdentity("synthetic:/private/local/fixture")
    private val cloudId = chatRouteIdentity("https://fixture.example/v1\u0000demo")
    private val fixture = ChatRetryCheckpoint(
        sessionId = 11, userId = 21, replyId = 22, mode = PreferredAiMode.HYBRID_LOCAL_CLOUD,
        backendMode = PreferredAiMode.LOCAL_GGUF, backendIdentity = localId,
        historyIdentity = chatRouteIdentity("fixture history"), includeHistory = true,
        attachWeb = true, attachRag = false, hadAttachment = false
    )

    private fun gate(
        checkpoint: ChatRetryCheckpoint? = fixture, session: Long = 11, user: Long = 21, reply: Long = 22,
        hasAttachment: Boolean = false, isAction: Boolean = false, identity: String? = localId,
        confirmed: Boolean = false
    ) = retryGate(checkpoint, session, user, reply, hasAttachment, isAction, identity, confirmed)

    @Test fun separateSessionDraftsDoNotOverwriteEachOther() {
        var state = boundedChatDrafts(emptyMap(), null, "scratch")
        state = boundedChatDrafts(state, 11, "first")
        state = boundedChatDrafts(state, 12, "second")
        state = boundedChatDrafts(state, 11, "edited")
        assertEquals(mapOf(0L to "scratch", 11L to "edited", 12L to "second"), state)
        val afterDelete = boundedChatDrafts(state, 11, "")
        assertNull(afterDelete[11])
        assertEquals("second", afterDelete[12])
    }

    @Test fun draftBoundRespectsRecencyAndEmojiBoundary() {
        var state: Map<Long, String> = emptyMap()
        repeat(MAX_CHAT_DRAFT_COUNT + 1) { state = boundedChatDrafts(state, it.toLong() + 1, "draft") }
        assertEquals(MAX_CHAT_DRAFT_COUNT, state.size)
        assertFalse(1L in state)
        state = boundedChatDrafts(state, 2, "a".repeat(MAX_CHAT_DRAFT_LENGTH - 1) + "😀")
        assertEquals(MAX_CHAT_DRAFT_LENGTH - 1, state[2]?.length)
        state = boundedChatDrafts(state, 99, "latest")
        assertTrue(2L in state)
        assertFalse(3L in state)
    }

    @Test fun webRetryRequiresConfirmationForExactPair() {
        assertEquals(ChatRetryGate.CONFIRM_WEB, gate())
        assertEquals(ChatRetryGate.ALLOW, gate(confirmed = true))
        assertEquals(ChatRetryGate.FRESH_REQUEST, gate(session = 12, confirmed = true))
        assertEquals(ChatRetryGate.FRESH_REQUEST, gate(user = 25, reply = 26, confirmed = true))
        assertEquals(ChatRetryGate.FRESH_REQUEST, gate(checkpoint = null, confirmed = true))
    }

    @Test fun preventsRetryingActionsOrReusingAttachment() {
        assertEquals(ChatRetryGate.NEW_ATTACHMENT, gate(hasAttachment = true, confirmed = true))
        assertEquals(ChatRetryGate.NEW_ATTACHMENT, gate(checkpoint = fixture.copy(hadAttachment = true)))
        assertEquals(ChatRetryGate.ACTION_BLOCKED, gate(isAction = true, confirmed = true))
    }

    @Test fun requiresOriginalResolvedBackendAndNeverRerunsCloudFilesContext() {
        assertNotEquals(localId, cloudId)
        assertEquals(ChatRetryGate.ROUTE_CHANGED, gate(identity = cloudId))
        assertEquals(ChatRetryGate.FRESH_REQUEST, gate(checkpoint = fixture.copy(backendMode = null)))
        assertEquals(ChatRetryGate.FRESH_REQUEST, gate(
            checkpoint = fixture.copy(backendMode = PreferredAiMode.CLOUD_OPENAI, backendIdentity = cloudId, attachRag = true),
            identity = cloudId, confirmed = true
        ))
        assertEquals(ChatRetryGate.ALLOW, gate(checkpoint = fixture.copy(attachWeb = false, attachRag = true)))
    }
}
