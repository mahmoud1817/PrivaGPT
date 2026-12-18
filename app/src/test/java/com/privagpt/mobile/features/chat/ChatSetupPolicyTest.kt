package com.privagpt.mobile.features.chat

import com.privagpt.mobile.ai.common.ChatTurn
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.data.db.ChatMessageEntity
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSetupPolicyTest {
    @Test fun aRemoteChatNeedsAnEndpointKeyAndModel() {
        assertFalse(cloudChatReady(false, true, "gemini", false))
        assertFalse(cloudChatReady(true, false, "gemini", false))
        assertFalse(cloudChatReady(true, true, "", false))
        assertTrue(cloudChatReady(true, true, "gemini", false))
        assertTrue(cloudChatReady(true, false, "ollama", true))
    }

    @Test fun selectedModeMustHaveAUsableRoute() {
        assertFalse(chatModelReady(PreferredAiMode.LOCAL_GGUF, false, true))
        assertFalse(chatModelReady(PreferredAiMode.CLOUD_OPENAI, true, false))
        assertFalse(chatModelReady(PreferredAiMode.HYBRID_LOCAL_CLOUD, false, false))
        assertTrue(chatModelReady(PreferredAiMode.HYBRID_LOCAL_CLOUD, true, false))
        assertTrue(chatModelReady(PreferredAiMode.HYBRID_LOCAL_CLOUD, false, true))
    }

    @Test fun retryTargetsOnlyTheLatestCompletePairInOneSession() {
        val prompt = ChatMessageEntity(id = 1L, sessionId = 7L, role = ChatTurn.USER, content = "Question")
        val reply = ChatMessageEntity(id = 2L, sessionId = 7L, role = ChatTurn.ASSISTANT, content = "Original reply")
        assertEquals(prompt to reply, retryExchange(listOf(prompt, reply)))
        assertNull(retryExchange(listOf(prompt, reply, prompt.copy(id = 3L))))
        assertNull(retryExchange(listOf(prompt, reply.copy(sessionId = 8L))))
        assertNull(retryExchange(listOf(reply)))
    }

    @Test fun contextIsExplicitAndUsesOnlyRecentNonEmptyTurns() {
        val turns = (1..12).map { ChatTurn(ChatTurn.USER, "turn $it") } + ChatTurn(ChatTurn.ASSISTANT, " ")
        assertTrue(conversationHistory(false, turns).isEmpty())
        assertEquals((5..12).map { "turn $it" }, conversationHistory(true, turns).map { it.content })
    }
}
