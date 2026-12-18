package com.privagpt.mobile.features.filesqa

import java.io.File

internal object BuildPdfOcrEngine {
    fun open(root: File, language: String): PdfOcrSession =
        throw PdfImportProblem(PdfImportProblem.Kind.OCR_DISABLED)
}
