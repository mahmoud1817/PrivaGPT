package com.privagpt.mobile.features.filesqa

import com.privagpt.mobile.ai.rag.splitSourceParagraphs

internal class PdfImportProblem(val kind: Kind) : IllegalArgumentException(kind.name) {
    enum class Kind { REQUIRES_ANDROID_15, LIMIT, NO_TEXT, OCR_DISABLED, OCR_MODEL, OCR_LIMIT, OCR_ENGINE }
}

/** Limits retained text and number of objects indexed; PDF's native decoder still works per page. */
internal class PdfTextIndex(private val pageCount: Int) {
    private var nextPage = 1
    private var totalRawChars = 0
    private val text = ArrayList<String>()
    private val pages = ArrayList<Int>()
    private var skippedPages = 0

    init {
        if (pageCount !in 1..150) throw PdfImportProblem(PdfImportProblem.Kind.LIMIT)
    }

    fun addPage(page: Int, fragments: Sequence<String>) {
        require(page == nextPage && page <= pageCount)
        nextPage++
        var pageChars = 0
        val before = text.size
        fragments.forEach { fragment ->
            if (fragment.length > 65_536 - pageChars || fragment.length > 500_000 - totalRawChars)
                throw PdfImportProblem(PdfImportProblem.Kind.LIMIT)
            pageChars += fragment.length
            totalRawChars += fragment.length
            for (paragraph in splitSourceParagraphs(fragment)) {
                if (text.size >= 5_000) throw PdfImportProblem(PdfImportProblem.Kind.LIMIT)
                if (paragraph.none(Char::isLetterOrDigit)) continue
                text.add(paragraph)
                pages.add(page)
            }
        }
        if (before == text.size) skippedPages++
    }

    fun finish(): FilesQaDocumentParser.IndexedDocument {
        require(nextPage == pageCount + 1)
        if (text.isEmpty()) throw PdfImportProblem(PdfImportProblem.Kind.NO_TEXT)
        return FilesQaDocumentParser.IndexedDocument(text.joinToString("\n\n"), text.toList(), pages.toList(), skippedPages)
    }
}
