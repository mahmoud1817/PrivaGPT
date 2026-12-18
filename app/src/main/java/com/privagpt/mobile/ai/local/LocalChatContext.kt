package com.privagpt.mobile.ai.local

/** Local-only text sections. Never concatenate private context with a remote request. */
class LocalChatContext internal constructor(internal val sections: List<Section>) {
    internal data class Section(val header: String, val quotedLines: List<String>) {
        fun render(maxChars: Int): String = buildString {
            for (line in quotedLines) {
                if (maxChars - length < line.length + 1 + if (isEmpty()) header.length else 0) continue
                if (isEmpty()) append(header)
                append('\n')
                append(line)
            }
        }
    }

    internal fun render(maxChars: Int): String {
        val present = sections.filter { it.quotedLines.isNotEmpty() }
        if (present.isEmpty() || maxChars <= 0) return ""
        val each = (maxChars - (present.size - 1) * 2) / present.size
        val initial = present.map { it.render(each) }
        var unused = maxChars - initial.sumOf(String::length) - (present.size - 1) * 2
        return initial.mapIndexed { index, block ->
            val grown = present[index].render((block.length + unused).coerceAtLeast(each))
            // Don't trade a previously selected complete entry for fewer characters.
            val selected = if (grown.length >= block.length) grown else block
            unused -= selected.length - block.length
            selected
        }.filter(String::isNotEmpty).joinToString("\n\n")
    }
}

/** GGUF adds normal recent turns after its independently budgeted private context. */
internal fun ggufInputContext(
    ordinaryContext: String,
    history: List<com.privagpt.mobile.ai.common.ChatTurn>,
    budget: Int,
    localChatContext: LocalChatContext? = null,
): String = buildString {
    append(localChatContext?.render(budget) ?: ordinaryContext.trim().take(budget))
    val recent = history.takeLast(4).filter { it.content.isNotBlank() }
    if (recent.isNotEmpty()) {
        if (isNotEmpty()) append("\n\n")
        appendLine("RECENT CHAT HISTORY:")
        recent.forEach { turn ->
            appendLine("${turn.role.uppercase(java.util.Locale.ROOT)}: ${turn.content.take(320)}")
        }
    }
}.trim()
