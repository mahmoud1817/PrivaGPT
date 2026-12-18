package com.privagpt.mobile.features.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownStudioEngineTest {

    @Test
    fun `parses markdown headings lists code blocks and exports escaped HTML5`() {
        val md = """
            # Title <script>
            > Note **bold**
            - [x] Done task
            ```
            val x = 1
            ```
        """.trimIndent()
        val blocks = MarkdownStudioEngine.parseBlocks(md)
        assertEquals(4, blocks.size)
        val html = MarkdownStudioEngine.toStandaloneHtml(md, "MyDoc")
        assertTrue(html.contains("&lt;script&gt;"))
        assertTrue(html.contains("<strong>bold</strong>"))
        assertTrue(html.contains("☑"))
        assertTrue(MarkdownStudioEngine.toPdfTextLines(md).contains("[✓] Done task"))
    }
}
