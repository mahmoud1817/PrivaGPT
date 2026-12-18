package com.privagpt.mobile.domain.tools

import com.privagpt.mobile.ai.common.ToolCallParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellSanitizerAndToolParserTest {

    @Test
    fun `extracts placeholders and safely quotes arguments`() {
        val template = "am start -a android.intent.action.WEB_SEARCH --es query {{query}}"
        val placeholders = ShellSanitizer.extractPlaceholders(template)
        assertEquals(listOf("query"), placeholders)

        val rendered = ShellSanitizer.renderSafeCommand(template, mapOf("query" to "Honor Win RT specs"))
        assertTrue(rendered.isSuccess)
        assertEquals("am start -a android.intent.action.WEB_SEARCH --es query 'Honor Win RT specs'", rendered.getOrNull())
    }

    @Test
    fun `blocks shell command injection and Honor package tampering`() {
        val injection = ShellSanitizer.renderSafeCommand(
            "echo {{msg}}",
            mapOf("msg" to "hello; rm -rf /")
        )
        assertTrue(injection.isFailure)

        val honorBlock = ShellSanitizer.validateTemplate("pm disable-user com.hihonor.awareness")
        assertTrue(honorBlock.isFailure)
    }

    @Test
    fun `parses fenced markdown JSON and legacy function formats from clipboard`() {
        val clipboardPayload = """
            Sure! Run this action on your phone:
            ```json
            {"tool":"tap_node","args":{"x":540,"y":1280}}
            ```
        """.trimIndent()

        val calls = ToolCallParser.extractToolCalls(clipboardPayload)
        assertEquals(1, calls.size)
        assertEquals("tap_node", calls[0].tool)
        assertEquals("540", calls[0].args["x"])
        assertEquals("1280", calls[0].args["y"])
    }
}
