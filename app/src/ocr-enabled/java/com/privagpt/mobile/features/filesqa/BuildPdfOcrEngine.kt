package com.privagpt.mobile.features.filesqa

import android.graphics.Bitmap
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File

internal object BuildPdfOcrEngine {
    fun open(root: File, language: String): PdfOcrSession {
        // Do not call stop() or recycle concurrently with the blocking getUTF8Text().
        val api = try {
            TessBaseAPI()
        } catch (_: LinkageError) {
            throw PdfImportProblem(PdfImportProblem.Kind.OCR_ENGINE)
        }

        try {
            val initialized = api.init(root.absolutePath, language, TessBaseAPI.OEM_LSTM_ONLY)
            if (!initialized) throw PdfImportProblem(PdfImportProblem.Kind.OCR_ENGINE)
            api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
        } catch (failure: Exception) {
            api.recycle()
            throw failure
        }
        return object : PdfOcrSession {
            override fun recognize(bitmap: Bitmap): String {
                return try {
                    api.setImage(bitmap)
                    api.getUTF8Text().orEmpty()
                } finally {
                    api.clear()
                }
            }

            override fun close() = api.recycle()
        }
    }
}
