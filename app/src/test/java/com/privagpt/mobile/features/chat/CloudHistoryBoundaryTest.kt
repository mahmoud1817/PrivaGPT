package com.privagpt.mobile.features.chat

import com.privagpt.mobile.ai.common.ChatTurn
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.data.db.ChatMessageEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CloudHistoryBoundaryTest {
    private val cloud = PreferredAiMode.CLOUD_OPENAI.title
    private val local = PreferredAiMode.LOCAL_GGUF.title
    private val hybrid = PreferredAiMode.HYBRID_LOCAL_CLOUD.title
    private fun turn(id: Long, role: String, mode: String, content: String, screen: Boolean = false, rag: Boolean = false) =
        ChatMessageEntity(id = id, sessionId = 1, role = role, modeLabel = mode, content = content,
            hasScreenContext = screen, hasRagContext = rag)

    @Test fun localHybridAndPrivateCloudPairsAreNeverAutomaticallyReusedOutside() {
        val history = listOf(
            turn(1, ChatTurn.USER, cloud, "ordinary"),
            turn(2, ChatTurn.ASSISTANT, cloud, "ordinary reply"),
            turn(3, ChatTurn.USER, local, "local question"),
            turn(4, ChatTurn.ASSISTANT, local, "PRIVATE_LOCAL"),
            turn(5, ChatTurn.USER, cloud, "screen prompt", screen = true),
            turn(6, ChatTurn.ASSISTANT, cloud, "PRIVATE_SCREEN"),
            turn(7, ChatTurn.USER, cloud, "file prompt", rag = true),
            turn(8, ChatTurn.ASSISTANT, cloud, "PRIVATE_FILE"),
            turn(9, ChatTurn.USER, hybrid, "hybrid question"),
            turn(10, ChatTurn.ASSISTANT, cloud, "PRIVATE_HYBRID"),
        )
        assertEquals(listOf("ordinary", "ordinary reply"), cloudEligibleHistory(history).map { it.content })
        assertTrue(cloudEligibleHistory(listOf(history[5])).isEmpty())
    }

    @Test fun requestHistoryFiltersDerivedReplyAcrossPageBoundaryButKeepsLocalContext() = runBlocking {
        val rows = listOf(
            turn(1, ChatTurn.USER, cloud, "ordinary"),
            turn(2, ChatTurn.ASSISTANT, cloud, "ordinary reply"),
            turn(3, ChatTurn.USER, cloud, "file prompt", rag = true),
            turn(4, ChatTurn.ASSISTANT, cloud, "PRIVATE_FILE")
        ) + (5L..35L).map { id -> turn(id, ChatTurn.USER, local, "local $id") }
        suspend fun read(external: Boolean) = boundedChatHistory(
            beforeId = 36, maxTurns = 40,
            loadTail = { before, limit -> rows.asReversed().filter { it.id < before }.take(limit) },
            loadPreviousUser = { before -> rows.lastOrNull { it.id < before && it.role == ChatTurn.USER } },
            externalRoute = external
        )
        assertEquals(listOf(2L, 1L), read(true).map { it.id })
        assertTrue(read(false).any { it.content == "PRIVATE_FILE" })
    }
}
