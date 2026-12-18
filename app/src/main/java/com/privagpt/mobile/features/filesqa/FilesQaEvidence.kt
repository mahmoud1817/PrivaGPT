package com.privagpt.mobile.features.filesqa

/** Accept only text that actually appears in the named excerpt sent for this question. */
internal object FilesQaEvidence {
    data class Quote(val sourceIndex: Int, val text: String)

    private val taggedQuote = Regex("""^\[S([1-9][0-9]?)\][ \t\r\n]+([\s\S]+)$""")
    private val spaces = Regex("""[\s\p{Z}]+""")
    private fun compact(text: String) = spaces.replace(text.trim(), " ")

    fun verify(raw: String, offeredExcerpts: List<String>): Quote? {
        val match = taggedQuote.matchEntire(raw.trim()) ?: return null
        val sourceIndex = match.groupValues[1].toInt() - 1
        val excerpt = offeredExcerpts.getOrNull(sourceIndex)?.let(::compact) ?: return null
        val quote = compact(match.groupValues[2])
        if (quote.length < 2 || !quote.any(Char::isLetterOrDigit)) return null
        val first = if (quote.first().isLetterOrDigit()) "(?<![\\p{L}\\p{M}\\p{N}])" else ""
        val last = if (quote.last().isLetterOrDigit()) "(?![\\p{L}\\p{M}\\p{N}])" else ""
        return Regex(first + Regex.escape(quote) + last).find(excerpt)
            ?.let { Quote(sourceIndex, it.value) }
    }
}
