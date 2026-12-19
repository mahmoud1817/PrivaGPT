package com.privagpt.mobile.ai.local

import com.privagpt.mobile.ai.common.ChatTurn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiteRtPromptPolicyTest {
    @Test
    fun explicitHistoryKeepsOnlyLatestCompleteUserModelPairs() {
        val input = listOf(ChatTurn(ChatTurn.ASSISTANT, "orphan")) +
            (1..5).flatMap { i -> listOf(ChatTurn(ChatTurn.USER, "q$i"), ChatTurn(ChatTurn.ASSISTANT, "a$i")) } +
            ChatTurn(ChatTurn.USER, "unfinished")
        assertEquals(
            listOf("q2", "a2", "q3", "a3", "q4", "a4", "q5", "a5"),
            liteRtHistory(input, 2048).map(ChatTurn::content)
        )
    }

    @Test
    fun contextIsBoundedButCurrentUserQuestionIsKept() {
        val user = "Translate this."
        assertEquals(user, liteRtInput(" ", user, 512))
        assertEquals("x".repeat(256) + "\n\n" + user, liteRtInput("x".repeat(5000), user, 512))
    }

    @Test
    fun officialAcceleratorModelNamesDoNotReachCpu() {
        assertTrue(liteRtLooksAcceleratorOnly("gemma-4-E2B-it_qualcomm_sm8750.litertlm"))
        assertTrue(liteRtLooksAcceleratorOnly("Gemma3-1B-IT_q4_ekv1280_sm8750.litertlm"))
        assertTrue(liteRtLooksAcceleratorOnly("my_model-NPU.litertlm"))
        assertFalse(liteRtLooksAcceleratorOnly("gemma-4-E2B-it.litertlm"))
    }

    @Test
    fun liteRtInputPreservesOrdinaryContextAlongsideLocalChatContext() {
        val local = LocalChatContext(
            listOf(LocalChatContext.Section("Personal notes:", listOf("- \"Prefers concise Arabic\"")))
        )
        val ordinary = "TOOLS: open_settings, get_battery\nSCREEN: Settings"
        val combined = liteRtInput(ordinary, "Check battery", 1024, local)
        assertTrue(combined.contains("Personal notes:"))
        assertTrue(combined.contains("TOOLS: open_settings, get_battery"))
        assertTrue(combined.endsWith("Check battery"))

        val emptyLocal = LocalChatContext(listOf(LocalChatContext.Section("Personal notes:", emptyList())))
        val fallback = liteRtInput(ordinary, "Check battery", 1024, emptyLocal)
        assertTrue(fallback.contains("TOOLS: open_settings, get_battery"))
        assertTrue(fallback.endsWith("Check battery"))
    }
}
