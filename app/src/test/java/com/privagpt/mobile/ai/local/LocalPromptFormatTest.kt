package com.privagpt.mobile.ai.local

import com.privagpt.mobile.ai.common.AiStreamEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalPromptFormatTest {

    private val sampleMessages = listOf(
        "system" to "You are concise.",
        "user" to "Hi",
        "assistant" to "Hello!",
        "user" to "How are you?"
    )

    @Test
    fun qwenAndSmolLmUseChatMlTemplate() {
        val qwenPrompt = LocalLlmEngine.formatByArchitecture("qwen2", sampleMessages)
        assertTrue(qwenPrompt.contains("<|im_start|>system\nYou are concise.<|im_end|>"))
        assertTrue(qwenPrompt.contains("<|im_start|>assistant\nHello!<|im_end|>"))
        assertTrue(qwenPrompt.endsWith("<|im_start|>assistant\n"))

        val unknownPrompt = LocalLlmEngine.formatByArchitecture("unknown", sampleMessages)
        assertEquals(qwenPrompt, unknownPrompt)
    }

    @Test
    fun llamaUsesLlama3Headers() {
        val llamaPrompt = LocalLlmEngine.formatByArchitecture("llama", sampleMessages)
        assertTrue(llamaPrompt.startsWith("<|begin_of_text|>"))
        assertTrue(llamaPrompt.contains("<|start_header_id|>user<|end_header_id|>\n\nHow are you?<|eot_id|>"))
        assertTrue(llamaPrompt.endsWith("<|start_header_id|>assistant<|end_header_id|>\n\n"))
    }

    @Test
    fun phiUsesPhi3Delimiters() {
        val phiPrompt = LocalLlmEngine.formatByArchitecture("phi3", sampleMessages)
        assertTrue(phiPrompt.contains("<|system|>\nYou are concise.<|end|>"))
        assertTrue(phiPrompt.endsWith("<|assistant|>\n"))
    }

    @Test
    fun gemmaMapsAssistantToModel() {
        val gemmaPrompt = LocalLlmEngine.formatByArchitecture("gemma2", sampleMessages)
        assertTrue(gemmaPrompt.contains("<start_of_turn>model\nHello!<end_of_turn>"))
        assertTrue(gemmaPrompt.endsWith("<start_of_turn>model\n"))
    }

    @Test
    fun completedEventCapturesLatencyAndSpeed() {
        val event = AiStreamEvent.Completed(
            fullText = "Done",
            toolCalls = emptyList(),
            latencyMs = 420L,
            tokensPerSec = 18.5
        )
        assertEquals(420L, event.latencyMs)
        assertEquals(18.5, event.tokensPerSec ?: 0.0, 0.001)
    }

    @Test
    fun localReplyDoesNotStreamQwenThoughtIntoTheAnswer() {
        val qwen = LocalReplyFilter("Qwen3-0.6B-Q8_0.gguf")
        assertEquals("", qwen.visible("Draft reasoning</thi"))
        assertEquals("Hello", qwen.visible("Draft reasoning</think>\nHello"))
        assertEquals("Hello", qwen.visible("<think>Draft</think> Hello", completed = true))
        assertEquals("A plain response", qwen.visible("A plain response", completed = true))
        val plain = LocalReplyFilter("Llama")
        assertEquals("", plain.visible("<thi"))
        assertEquals("Normal streaming", plain.visible("Normal streaming"))
    }
}
