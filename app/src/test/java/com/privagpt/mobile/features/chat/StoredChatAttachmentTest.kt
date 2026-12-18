package com.privagpt.mobile.features.chat

import com.privagpt.mobile.ai.common.ChatTurn
import com.privagpt.mobile.ai.local.LocalChatContext
import com.privagpt.mobile.ai.local.ggufInputContext
import com.privagpt.mobile.data.db.ChatMessageEntity
import com.privagpt.mobile.features.memory.ChatMemoryPolicy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoredChatAttachmentTest {
    private val paperclip = "\uD83D\uDCCE"
    private fun user(text: String, image: Boolean = false) =
        ChatMessageEntity(sessionId = 1L, role = ChatTurn.USER, content = text, hasImageAttachment = image)

    @Test fun boundedHistoryPreservesLegacyImageGuardAcrossPagesAndExcludesTaintedReplies() = runBlocking {
        val rows = (1L..100L).map { id ->
            when (id) {
                68L -> user("$paperclip old picture").copy(id = id)
                69L -> user("image-derived reply").copy(id = id, role = ChatTurn.ASSISTANT)
                70L -> user("private note").copy(id = id, role = ChatTurn.ASSISTANT, modeLabel = ChatMemoryPolicy.TAINTED_REPLY_MODE)
                else -> user("ordinary turn $id").copy(id = id)
            }
        }
        val queried = mutableListOf<Pair<Long, Int>>()
        val got = boundedChatHistory(101L, 40,
            loadTail = { before, limit ->
                queried += before to limit
                rows.asReversed().filter { it.id < before }.take(limit)
            },
            loadPreviousUser = { before -> rows.lastOrNull { it.id < before && it.role == ChatTurn.USER } },
        )
        assertEquals(rows.filter { it.id !in 68L..70L }.takeLast(40).asReversed(), got)
        assertEquals(listOf(101L to 32, 69L to 32), queried)
    }

    @Test fun typedImageBlocksRetryAndDigestWithNoMarkerInStoredPrompt() {
        val image = user("Read the label", image = true)
        assertEquals("Read the label", image.content)
        assertTrue(hasStoredImageAttachment(image))
        assertTrue(hasStoredRetryAttachment(image))
        assertTrue(isPrivateRollingHistorySource(image))
        assertEquals("$paperclip Read the label", storedChatDisplayText(image))
        assertEquals(ChatRetryGate.NEW_ATTACHMENT, retryGate(
            checkpoint = null, sessionId = 1L, userId = 2L, replyId = 3L,
            hasAttachment = hasStoredRetryAttachment(image), isAction = false,
            currentBackendIdentity = null, confirmedWeb = true
        ))
    }

    @Test fun oldCleanAndMangledMarkersBlockTheSameRoutesAndShowCleanly() {
        val markers = listOf(paperclip, "\u00F0\u009F\u0093\u008E", "\u00F0\u0178\u201C\u017D",
            "\u00C3\u00B0\u00C5\u00B8\u00E2\u20AC\u0153\u00C5\u00BD")
        for (marker in markers) {
            val original = "$marker question"
            val message = user(original)
            assertFalse(message.hasImageAttachment)
            assertTrue(hasStoredRetryAttachment(message))
            assertTrue(isPrivateRollingHistorySource(message))
            assertEquals("$paperclip question", storedChatDisplayText(message))
            assertEquals(original, message.content)
        }
    }

    @Test fun plainTurnInternalMarkerAndAssistantMentionAreNotInferredAsImages() {
        for (message in listOf(user("hello $paperclip photo"), user("${paperclip}caption"),
            user("$paperclip emoji").copy(role = ChatTurn.ASSISTANT))) {
            assertFalse(hasStoredImageAttachment(message))
            assertFalse(hasStoredRetryAttachment(message))
            assertFalse(isPrivateRollingHistorySource(message))
            assertEquals(message.content, storedChatDisplayText(message))
        }
    }

    @Test fun rollingDigestDoesNotCopyNewOrLegacyImagePrompts() {
        val recent = (1..8).map { ChatTurn(if (it % 2 == 1) ChatTurn.USER else ChatTurn.ASSISTANT, "Recent $it") }
        val older = sequenceOf(
            user("Plain previous topic"),
            user("Private new image prompt", image = true),
            user("\u00F0\u0178\u201C\u017D Private old image prompt"),
        ).filterNot(::isPrivateRollingHistorySource).map { ChatTurn(it.role, it.content) }
        val section = checkNotNull(LocalRollingHistory.section(recent, older))
        val actual = ggufInputContext("", recent, 1200, LocalChatContext(listOf(section)))
        assertTrue(actual.contains("Plain previous topic"))
        assertFalse(actual.contains("Private new image prompt"))
        assertFalse(actual.contains("Private old image prompt"))
    }

    @Test fun screenAndFileSemanticsAreUnchanged() {
        val screen = user("Context").copy(hasScreenContext = true)
        assertTrue(hasStoredRetryAttachment(screen))
        assertTrue(isPrivateRollingHistorySource(screen))
        val files = user("Files").copy(hasRagContext = true)
        assertFalse(hasStoredRetryAttachment(files))
        assertTrue(isPrivateRollingHistorySource(files))
    }
    @Test fun recentHistoryCannotReplayNewOrLegacyImageTurns() {
        val legacyUser = user("$paperclip old image")
        val legacyReply = user("derived from old image").copy(role = ChatTurn.ASSISTANT)
        val typedUser = user("new image", image = true)
        val typedReply = user("derived from new image", image = true).copy(role = ChatTurn.ASSISTANT)
        val normalUser = user("plain question")
        val normalReply = user("plain reply").copy(role = ChatTurn.ASSISTANT)
        assertEquals(listOf(normalUser, normalReply), withoutImageTurns(
            listOf(legacyUser, legacyReply, typedUser, typedReply, normalUser, normalReply)
        ))
        assertEquals(emptyList<ChatMessageEntity>(), withoutImageTurns(listOf(typedReply)))
    }

    @Test fun historyStopsAt512RowsWhenRecentRowsAreAllIneligible() = runBlocking {
        var pageReads = 0
        var userReads = 0
        val got = boundedChatHistory(1000, 8,
            loadTail = { before, size ->
                pageReads++
                (1..size).map { user("filtered").copy(role = ChatTurn.ASSISTANT,
                    id = before - it, modeLabel = ChatMemoryPolicy.TAINTED_REPLY_MODE) }
            },
            loadPreviousUser = { userReads++; null },
        )
        assertTrue(got.isEmpty())
        assertEquals(16, pageReads)
        assertEquals(16, userReads)
    }
}
