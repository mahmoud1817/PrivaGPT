package com.privagpt.mobile.features.filesqa

/** Selects an original, contiguous excerpt without increasing the existing route budget. */
internal object FilesQaExcerptWindow {
    private val sourceWords = Regex("""[\p{L}\p{M}\p{N}]+""")

    fun select(source: String, maxChars: Int, terms: Set<String>, normalize: (String) -> String): String {
        if (maxChars <= 0) return ""
        val text = source.trim()
        if (text.length <= maxChars) return text
        val words = sourceWords.findAll(text).toList()
        val tokens = words.map { normalize(it.value) }
        val hits = words.indices.filter { tokens[it] in terms }
        val cap = text.length - maxChars
        val starts = linkedSetOf(0)
        for (index in hits) {
            val target = (words[index].range.first - maxChars / 5).coerceIn(0, cap)
            val start = words.firstOrNull { it.range.first >= target }?.range?.first ?: target
            starts += start
        }
        data class Window(val start: Int, val end: Int, val coverage: Int, val proximity: Int)
        val chosen = starts.map { start ->
            val limit = (start + maxChars).coerceAtMost(text.length)
            val lastFull = words.lastOrNull { it.range.first >= start && it.range.last < limit }
            val partial = words.firstOrNull { limit in it.range }
            val end = if (partial != null && partial.range.first < limit && lastFull != null) {
                partial.range.first
            } else if (limit < text.length && text[limit].isLowSurrogate()) {
                limit - 1
            } else limit
            val inside = hits.filter { words[it].range.first >= start && words[it].range.last < end }
            val positions = inside.distinctBy { tokens[it] }
            val span = if (positions.size < 2) maxChars
                else words[positions.last()].range.last - words[positions.first()].range.first
            Window(start, end, positions.size, span)
        }.minWith(compareByDescending<Window> { it.coverage }.thenBy { it.proximity }.thenBy { it.start })
        return text.substring(chosen.start, chosen.end).trim()
    }
}
