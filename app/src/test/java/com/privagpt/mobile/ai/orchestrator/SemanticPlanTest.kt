package com.privagpt.mobile.ai.orchestrator

import com.privagpt.mobile.ai.common.ToolCallRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SemanticPlanTest {

    @Test
    fun `parsePlanFromText extracts compact JSON plan for small local models`() {
        val raw = """
            ```json
            {"plan":[
              {"tool":"browser_search","args":{"query":"AI news"}},
              {"tool":"take_screenshot","args":{}}
            ]}
            ```
        """.trimIndent()
        val steps = SemanticPlan.parsePlanFromText(raw)
        assertEquals(2, steps.size)
        assertEquals("browser_search", steps[0].tool)
        assertEquals("AI news", steps[0].args["query"])
        assertEquals("take_screenshot", steps[1].tool)
    }

    @Test
    fun `extractExecutionQueue filters disallowed tools and prefers native tool_calls`() {
        val native = listOf(ToolCallRequest("send_message", mapOf("app" to "telegram", "target" to "saved messages", "message" to "hi")))
        val queue = SemanticPlan.extractExecutionQueue(native, "", allowedTools = setOf("send_message", "launch_app"))
        assertEquals(1, queue.size)
        assertEquals("send_message", queue[0].tool)

        val blocked = SemanticPlan.extractExecutionQueue(native, "", allowedTools = setOf("launch_app"))
        assertTrue(blocked.isEmpty())
    }

    @Test
    fun `transitionDelayMs waits longer after browser navigation before capture`() {
        assertTrue(SemanticPlan.transitionDelayMs("browser_search", "take_screenshot") >= 2_000L)
        assertTrue(SemanticPlan.transitionDelayMs("open_url", "save_screen_pdf") >= 2_000L)
        assertEquals(0L, SemanticPlan.transitionDelayMs("take_screenshot", null))
    }

    @Test
    fun `shouldFinishAfterQueue keeps loop open on failure for semantic recovery`() {
        val singleShot = setOf("send_message", "whatsapp_message", "telegram_message")
        assertTrue(SemanticPlan.shouldFinishAfterQueue(queueSize = 2, allSucceeded = true, lastTool = "take_screenshot", singleShotTools = singleShot))
        assertFalse(SemanticPlan.shouldFinishAfterQueue(queueSize = 2, allSucceeded = false, lastTool = "take_screenshot", singleShotTools = singleShot))
        assertTrue(SemanticPlan.shouldFinishAfterQueue(queueSize = 1, allSucceeded = true, lastTool = "send_message", singleShotTools = singleShot))
        assertFalse(SemanticPlan.shouldFinishAfterQueue(queueSize = 1, allSucceeded = true, lastTool = "launch_app", singleShotTools = singleShot))
    }
}
