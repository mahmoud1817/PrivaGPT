package com.privagpt.mobile.features.docdiff

enum class DiffOp(val prefix: String) { EQUAL(" "), ADDED("+"), REMOVED("-") }

data class DiffLine(val op: DiffOp, val text: String)

data class DiffResult(
    val lines: List<DiffLine>,
    val addedCount: Int,
    val removedCount: Int,
    val equalCount: Int
)

data class TextEntities(
    val emails: List<String>,
    val urls: List<String>,
    val wordCount: Int,
    val lineCount: Int,
    val charCount: Int
)

/**
 * Pure Kotlin LCS line-by-line text comparator, Arabic/whitespace formatter, and entity extractor.
 */
object DocDiffCleanerEngine {

    private val EMAIL_REGEX = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val URL_REGEX = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

    fun computeLineDiff(oldText: String, newText: String): DiffResult {
        val a = oldText.replace("\r\n", "\n").lines()
        val b = newText.replace("\r\n", "\n").lines()

        // Guard DP table memory on huge texts
        if (a.size > 350 || b.size > 350) {
            val aSet = a.toHashSet()
            val bSet = b.toHashSet()
            val out = mutableListOf<DiffLine>()
            a.forEach { if (it in bSet) out += DiffLine(DiffOp.EQUAL, it) else out += DiffLine(DiffOp.REMOVED, it) }
            b.forEach { if (it !in aSet) out += DiffLine(DiffOp.ADDED, it) }
            return DiffResult(out, out.count { it.op == DiffOp.ADDED }, out.count { it.op == DiffOp.REMOVED }, out.count { it.op == DiffOp.EQUAL })
        }

        val m = a.size
        val n = b.size
        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in m - 1 downTo 0) {
            for (j in n - 1 downTo 0) {
                dp[i][j] = if (a[i] == b[j]) dp[i + 1][j + 1] + 1 else maxOf(dp[i + 1][j], dp[i][j + 1])
            }
        }

        val lines = mutableListOf<DiffLine>()
        var i = 0
        var j = 0
        while (i < m && j < n) {
            when {
                a[i] == b[j] -> { lines += DiffLine(DiffOp.EQUAL, a[i]); i++; j++ }
                dp[i + 1][j] >= dp[i][j + 1] -> { lines += DiffLine(DiffOp.REMOVED, a[i]); i++ }
                else -> { lines += DiffLine(DiffOp.ADDED, b[j]); j++ }
            }
        }
        while (i < m) { lines += DiffLine(DiffOp.REMOVED, a[i]); i++ }
        while (j < n) { lines += DiffLine(DiffOp.ADDED, b[j]); j++ }

        return DiffResult(
            lines = lines,
            addedCount = lines.count { it.op == DiffOp.ADDED },
            removedCount = lines.count { it.op == DiffOp.REMOVED },
            equalCount = lines.count { it.op == DiffOp.EQUAL }
        )
    }

    fun cleanText(
        raw: String,
        stripTashkeel: Boolean = false,
        arabicDigitsToAscii: Boolean = false,
        collapseBlankLines: Boolean = true,
        deduplicateLines: Boolean = false,
        sortLines: Boolean = false
    ): String {
        var text = raw.replace("\r\n", "\n").replace("\r", "\n")
        if (stripTashkeel) {
            val sb = StringBuilder(text.length)
            for (ch in text) {
                if (ch !in '\u064B'..'\u065F' && ch != '\u0670' && ch != '\u0640') {
                    sb.append(ch)
                }
            }
            text = sb.toString()
        }
        if (arabicDigitsToAscii) {
            val sb = StringBuilder(text.length)
            for (ch in text) {
                when (ch) {
                    in '٠'..'٩' -> sb.append(('0'.code + (ch.code - '٠'.code)).toChar())
                    in '۰'..'۹' -> sb.append(('0'.code + (ch.code - '۰'.code)).toChar())
                    else -> sb.append(ch)
                }
            }
            text = sb.toString()
        }
        var linesList = text.lines().map { it.trimEnd() }
        if (collapseBlankLines) {
            linesList = linesList.filter { it.isNotBlank() }
        }
        if (deduplicateLines) {
            linesList = linesList.distinct()
        }
        if (sortLines) {
            linesList = linesList.sorted()
        }
        return linesList.joinToString("\n").trim()
    }

    fun analyzeEntities(raw: String): TextEntities {
        val clean = raw.trim()
        val words = if (clean.isEmpty()) 0 else clean.split(Regex("\\s+")).count { it.isNotBlank() }
        return TextEntities(
            emails = EMAIL_REGEX.findAll(raw).map { it.value }.distinct().toList(),
            urls = URL_REGEX.findAll(raw).map { it.value }.distinct().toList(),
            wordCount = words,
            lineCount = if (clean.isEmpty()) 0 else clean.lines().size,
            charCount = raw.length
        )
    }
}
