package com.privagpt.mobile.features.markdown

sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Bullet(val text: String, val checked: Boolean? = null) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class CodeBlock(val code: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
}

/**
 * Pure Kotlin Markdown parser and standalone responsive HTML5 + PDF-line exporter.
 */
object MarkdownStudioEngine {

    fun parseBlocks(rawMd: String): List<MdBlock> {
        val lines = rawMd.replace("\r\n", "\n").replace("\r", "\n").lines()
        val blocks = mutableListOf<MdBlock>()
        var inCode = false
        val codeBuf = StringBuilder()

        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("```")) {
                if (!inCode) {
                    inCode = true
                    codeBuf.clear()
                } else {
                    blocks += MdBlock.CodeBlock(codeBuf.toString().trimEnd())
                    inCode = false
                }
                continue
            }
            if (inCode) {
                codeBuf.appendLine(rawLine)
                continue
            }
            if (trimmed.isEmpty()) continue

            when {
                trimmed.startsWith("#") -> {
                    val level = trimmed.takeWhile { it == '#' }.length.coerceIn(1, 6)
                    val title = trimmed.drop(level).trim()
                    if (title.isNotEmpty()) blocks += MdBlock.Heading(level, title)
                }
                trimmed.startsWith("- [x] ", ignoreCase = true) || trimmed.startsWith("* [x] ", ignoreCase = true) -> {
                    blocks += MdBlock.Bullet(trimmed.drop(6).trim(), checked = true)
                }
                trimmed.startsWith("- [ ] ") || trimmed.startsWith("* [ ] ") -> {
                    blocks += MdBlock.Bullet(trimmed.drop(6).trim(), checked = false)
                }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    blocks += MdBlock.Bullet(trimmed.drop(2).trim(), checked = null)
                }
                trimmed.startsWith(">") -> {
                    blocks += MdBlock.Quote(trimmed.drop(1).trim())
                }
                else -> blocks += MdBlock.Paragraph(trimmed)
            }
        }
        if (inCode && codeBuf.isNotEmpty()) {
            blocks += MdBlock.CodeBlock(codeBuf.toString().trimEnd())
        }
        return blocks
    }

    private fun escapeHtml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun formatInlineHtml(raw: String): String {
        var out = escapeHtml(raw)
        out = Regex("""\*\*(.+?)\*\*""").replace(out) { "<strong>${it.groupValues[1]}</strong>" }
        out = Regex("""\*(.+?)\*""").replace(out) { "<em>${it.groupValues[1]}</em>" }
        out = Regex("""`(.+?)`""").replace(out) { "<code>${it.groupValues[1]}</code>" }
        return out
    }

    fun toStandaloneHtml(rawMd: String, title: String = "PrivaGPT Document", darkMode: Boolean = false): String {
        val bg = if (darkMode) "#0f172a" else "#ffffff"
        val fg = if (darkMode) "#e2e8f0" else "#1e293b"
        val cardBg = if (darkMode) "#1e293b" else "#f1f5f9"
        val blocks = parseBlocks(rawMd)

        val body = buildString {
            var inList = false
            fun closeListIfOpen() {
                if (inList) {
                    appendLine("</ul>")
                    inList = false
                }
            }
            for (b in blocks) {
                when (b) {
                    is MdBlock.Bullet -> {
                        if (!inList) {
                            appendLine("<ul>")
                            inList = true
                        }
                        val prefix = when (b.checked) {
                            true -> "☑ "
                            false -> "☐ "
                            null -> ""
                        }
                        appendLine("  <li>$prefix${formatInlineHtml(b.text)}</li>")
                    }
                    is MdBlock.Heading -> {
                        closeListIfOpen()
                        appendLine("<h${b.level}>${formatInlineHtml(b.text)}</h${b.level}>")
                    }
                    is MdBlock.Quote -> {
                        closeListIfOpen()
                        appendLine("<blockquote>${formatInlineHtml(b.text)}</blockquote>")
                    }
                    is MdBlock.CodeBlock -> {
                        closeListIfOpen()
                        appendLine("<pre><code>${escapeHtml(b.code)}</code></pre>")
                    }
                    is MdBlock.Paragraph -> {
                        closeListIfOpen()
                        appendLine("<p>${formatInlineHtml(b.text)}</p>")
                    }
                }
            }
            closeListIfOpen()
        }

        return """
            <!DOCTYPE html>
            <html dir="auto" lang="ar">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1" />
              <title>${escapeHtml(title)}</title>
              <style>
                body { font-family: system-ui, sans-serif; max-width: 780px; margin: 24px auto; padding: 0 16px; background: $bg; color: $fg; line-height: 1.7; }
                code, pre { background: $cardBg; border-radius: 8px; padding: 2px 6px; font-family: monospace; }
                pre { padding: 12px; overflow-x: auto; }
                blockquote { border-inline-start: 4px solid #10b981; margin: 12px 0; padding: 6px 12px; background: $cardBg; border-radius: 6px; }
              </style>
            </head>
            <body>
            $body
            </body>
            </html>
        """.trimIndent()
    }

    fun toPdfTextLines(rawMd: String): String = parseBlocks(rawMd).joinToString("\n") { b ->
        when (b) {
            is MdBlock.Heading -> "\n${b.text.uppercase()}"
            is MdBlock.Bullet -> when (b.checked) {
                true -> "[✓] ${b.text}"
                false -> "[ ] ${b.text}"
                null -> "• ${b.text}"
            }
            is MdBlock.Quote -> "\" ${b.text} \""
            is MdBlock.CodeBlock -> b.code
            is MdBlock.Paragraph -> b.text
        }
    }.trim()
}
