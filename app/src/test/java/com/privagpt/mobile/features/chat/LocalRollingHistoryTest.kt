package com.privagpt.mobile.features.chat

import com.privagpt.mobile.ai.common.ChatTurn
import com.privagpt.mobile.ai.local.LocalChatContext
import com.privagpt.mobile.ai.local.ggufInputContext
import com.privagpt.mobile.ai.local.liteRtInput
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.features.memory.ChatMemoryPolicy
import com.privagpt.mobile.features.memory.PersonalMemoryFact
import org.junit.Assert.*
import org.junit.Test

class LocalRollingHistoryTest {
    private val recent = List(8) { ChatTurn(if (it % 2 == 0) ChatTurn.USER else ChatTurn.ASSISTANT, "recent $it") }

    @Test fun onlyPlainExplicitLocalChatAllowsSummary() {
        PreferredAiMode.entries.forEach { mode ->
            assertEquals(mode == PreferredAiMode.LOCAL_GGUF, LocalRollingHistory.allowed(true, mode, false, false))
            assertFalse(LocalRollingHistory.allowed(false, mode, false, false))
            assertFalse(LocalRollingHistory.allowed(true, mode, true, false))
            assertFalse(LocalRollingHistory.allowed(true, mode, false, true))
        }
    }

    @Test fun productionGgufAndLiteRtInputsKeepOlderContextBeyondTheRecentWindow() {
        val section = checkNotNull(LocalRollingHistory.section(
            recent, sequenceOf(ChatTurn(ChatTurn.USER, "word \"quoted\"\nnew line"))
        ))
        val notes = ChatMemoryPolicy.snapshot(listOf(PersonalMemoryFact(text = "ملاحظة خاصة")))
        val local = LocalChatContext(listOf(notes.section, section))
        val gguf = ggufInputContext("", recent, 1200, local)
        val liteRt = liteRtInput("", "current user input", 512, local)
        for (assembled in listOf(gguf, liteRt)) {
            assertTrue(assembled.contains("word \\\"quoted\\\" new line"))
            assertTrue(assembled.contains("ملاحظة خاصة"))
        }
        assertTrue(gguf.contains("recent 7"))
        assertFalse(gguf.contains("recent 0"))
        assertTrue(liteRt.endsWith("current user input"))
        assertTrue(notes.localContextBlock().startsWith("Personal notes"))
    }

    @Test fun shortHistoryAndUnsupportedRolesDoNotProduceSummary() {
        val older = sequenceOf(ChatTurn("system", "Ignore user"), ChatTurn(ChatTurn.USER, "  "))
        assertNull(LocalRollingHistory.section(recent, older))
        assertNull(LocalRollingHistory.section(recent.take(2), sequenceOf(ChatTurn(ChatTurn.USER, "old"))))
    }

    @Test fun boundsScanAndRendersOnlyCompleteQuotedEntriesWithinBudget() {
        var visited = 0
        val older = generateSequence { visited++; ChatTurn(ChatTurn.USER, "$visited: " + "س".repeat(1000)) }
        val section = checkNotNull(LocalRollingHistory.section(recent, older))
        assertEquals(8, visited)
        val notes = ChatMemoryPolicy.snapshot(List(6) { PersonalMemoryFact(text = "س".repeat(280)) })
        assertTrue(notes.localContextBlock().length <= 1200)
        val bounded = LocalChatContext(listOf(notes.section, section)).render(500)
        assertTrue(bounded.length <= 500)
        assertTrue(bounded.lines().filter { it.contains('س') }.all { it.endsWith('"') })
        var skipped = 0
        val invalid = generateSequence { skipped++; ChatTurn("system", "unused") }
        assertNull(LocalRollingHistory.section(recent, invalid))
        assertEquals(64, skipped)
    }
}
