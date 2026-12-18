package com.privagpt.mobile.features.filesqa

import java.util.Locale

private val pdfWord = Regex("[\\p{L}\\p{M}\\p{N}]+")
private val pdfMarks = Regex("[\\p{M}\\u0640]")
private fun pdfTextKey(text: String): String = pdfWord.findAll(
    text.lowercase(Locale.ROOT).replace(pdfMarks, "")
        .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا').replace('ة', 'ه')
).joinToString(" ") { it.value }

/** Intentionally conservative; only the explicit local OCR importer invokes this rule. */
internal fun needsPdfBodyOcr(fragments: List<String>): Boolean {
    // Stop once there's enough evidence without concatenating an arbitrary text layer.
    var words = 0
    var letters = 0
    for (fragment in fragments) {
        for (word in pdfWord.findAll(fragment)) {
            val n = word.value.count(Char::isLetter)
            if (n < 2) continue
            letters += n
            words++
            if (words >= 6 && letters >= 36) return false
        }
    }
    return true
}

/** Keep the exact native text; add only conservatively nonduplicate OCR text. */
internal fun newPdfOcrBody(native: List<String>, recognized: String): String {
    val nativeKey = " " + native.asSequence().map(::pdfTextKey).filter(String::isNotEmpty).joinToString(" ") + " "
    val seen = mutableSetOf<String>()
    return recognized.lineSequence().filter { line ->
        val key = pdfTextKey(line)
        // Without layout coordinates a bare number may be a table cell, not a page
        // marker. Retain each numeric line, even when the same value appears elsewhere.
        val numericLine = line.any(Char::isDigit) && !line.any(Char::isLetter)
        numericLine || (key.any(Char::isLetterOrDigit) &&
            !nativeKey.contains(" $key ") && seen.add(key))
    }.joinToString("\n").trim()
}
