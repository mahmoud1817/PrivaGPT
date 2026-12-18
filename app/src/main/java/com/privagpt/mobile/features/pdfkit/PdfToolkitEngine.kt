package com.privagpt.mobile.features.pdfkit

/**
 * Pure Kotlin line wrapper, A4 page paginator, and page-range parser for Native PDF Toolkit.
 */
object PdfToolkitEngine {

    fun paginateText(
        text: String,
        maxCharsPerLine: Int = 66,
        maxLinesPerPage: Int = 38
    ): List<List<String>> {
        val safeLineWidth = maxCharsPerLine.coerceIn(24, 120)
        val safePageLines = maxLinesPerPage.coerceIn(10, 70)
        val normalized = text.replace("\r\n", "\n").replace("\r", "\n")
        if (normalized.isBlank()) return emptyList()

        val wrappedLines = mutableListOf<String>()
        normalized.split('\n').forEach { paragraph ->
            val trimmed = paragraph.trimEnd()
            if (trimmed.isEmpty()) {
                wrappedLines.add("")
            } else {
                var current = StringBuilder()
                trimmed.split(Regex("\\s+")).forEach { word ->
                    if (word.length > safeLineWidth) {
                        if (current.isNotEmpty()) {
                            wrappedLines.add(current.toString())
                            current = StringBuilder()
                        }
                        var idx = 0
                        while (idx < word.length) {
                            val end = minOf(idx + safeLineWidth, word.length)
                            wrappedLines.add(word.substring(idx, end))
                            idx = end
                        }
                    } else if (current.isEmpty()) {
                        current.append(word)
                    } else if (current.length + 1 + word.length <= safeLineWidth) {
                        current.append(' ').append(word)
                    } else {
                        wrappedLines.add(current.toString())
                        current = StringBuilder(word)
                    }
                }
                if (current.isNotEmpty()) wrappedLines.add(current.toString())
            }
        }
        return wrappedLines.chunked(safePageLines)
    }

    /** Parses e.g. `"1,3-5"` into sorted 0-based page indices bounded by [totalPages]. */
    fun parsePageRange(spec: String, totalPages: Int): List<Int> {
        if (totalPages <= 0) return emptyList()
        val clean = spec.trim()
        if (clean.isEmpty()) return (0 until totalPages).toList()

        val out = sortedSetOf<Int>()
        clean.split(',').forEach { part ->
            val token = part.trim()
            if (token.contains('-')) {
                val bounds = token.split('-', limit = 2)
                val start1 = bounds.getOrNull(0)?.trim()?.toIntOrNull()
                val end1 = bounds.getOrNull(1)?.trim()?.toIntOrNull()
                if (start1 != null && end1 != null) {
                    val lo = minOf(start1, end1).coerceIn(1, totalPages)
                    val hi = maxOf(start1, end1).coerceIn(1, totalPages)
                    for (p in lo..hi) out.add(p - 1)
                }
            } else {
                token.toIntOrNull()?.takeIf { it in 1..totalPages }?.let { out.add(it - 1) }
            }
        }
        return if (out.isEmpty()) (0 until totalPages).toList() else out.toList()
    }

    fun sanitizePdfFileName(raw: String): String {
        val withoutExt = raw.trim().let {
            if (it.endsWith(".pdf", ignoreCase = true)) it.dropLast(4) else it
        }
        val base = withoutExt
            .replace(Regex("[^A-Za-z0-9_\\-\\u0600-\\u06FF]+"), "_")
            .trim('_')
            .ifBlank { "privagpt_doc" }
            .take(48)
        return "$base.pdf"
    }
}
