package com.privagpt.mobile.features.filesqa

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import com.privagpt.mobile.BuildConfig
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.annotation.RequiresApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

internal object LocalPdfTextReader {
    // Providers may expose pipes and unreliable sizes. Enforce an actual-byte cap and present
    // a seekable private descriptor to PdfRenderer. No original PDF is retained after import.
    private val nativeOcrMutex = Mutex()
    private const val MAX_BYTES = 16L * 1024L * 1024L

    suspend fun read(
        context: Context,
        uri: Uri,
        useOcr: Boolean = false,
        onOcrPage: (Int, Int) -> Unit = { _, _ -> },
    ): FilesQaDocumentParser.IndexedDocument {
        if (Build.VERSION.SDK_INT < 35) throw PdfImportProblem(PdfImportProblem.Kind.REQUIRES_ANDROID_15)
        if (useOcr && !BuildConfig.PRIVA_OFFLINE_OCR) throw PdfImportProblem(PdfImportProblem.Kind.OCR_DISABLED)
        val language = if (useOcr) PdfOcrModels.installedLanguageString(context).ifBlank {
            throw PdfImportProblem(PdfImportProblem.Kind.OCR_MODEL)
        } else null
        val input = File.createTempFile("filesqa-", ".pdf", context.cacheDir)
        try {
            val source = requireNotNull(context.contentResolver.openInputStream(uri))
            source.use { data ->
                input.outputStream().use { output ->
                    val chunk = ByteArray(32 * 1024)
                    var written = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = data.read(chunk)
                        if (read < 0) break
                        written += read
                        if (written > MAX_BYTES) throw PdfImportProblem(PdfImportProblem.Kind.LIMIT)
                        output.write(chunk, 0, read)
                    }
                }
            }
            return if (language == null) readFrameworkPdf(input, context, null, onOcrPage)
            else nativeOcrMutex.withLock { readFrameworkPdf(input, context, language, onOcrPage) }
        } finally {
            input.delete()
        }
    }

    @RequiresApi(35)
    private suspend fun readFrameworkPdf(
        file: File,
        context: Context,
        language: String?,
        onOcrPage: (Int, Int) -> Unit,
    ): FilesQaDocumentParser.IndexedDocument {
        val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        // The duplicated renderer input remains seekable by descriptor after unlink on Android.
        // If unlink fails, the caller's finally still removes the file on normal exit.
        file.delete()
        val renderer = try {
            PdfRenderer(descriptor)
        } catch (e: Exception) {
            runCatching { descriptor.close() }
            throw e
        }
        return renderer.use {
            val pages = PdfTextIndex(it.pageCount)
            if (language != null && it.pageCount > OCR_PDF_MAX_PAGES) {
                throw PdfImportProblem(PdfImportProblem.Kind.OCR_LIMIT)
            }
            val startedAt = SystemClock.elapsedRealtime()
            var rasterPages = 0
            var ocrPages = 0
            var uncertainPages = 0
            var ocr: PdfOcrSession? = null
            try {
                for (index in 0 until it.pageCount) {
                    currentCoroutineContext().ensureActive()
                    it.openPage(index).use { page ->
                        val text = page.textContents.map { it.text }
                        // Bound native text before running any page policy or normalization.
                        if (text.sumOf { it.length.toLong() } > 65_536L) {
                            throw PdfImportProblem(PdfImportProblem.Kind.LIMIT)
                        }
                        val fragments = if (language != null && needsPdfBodyOcr(text)) {
                            rasterPages++
                            if (rasterPages > OCR_MAX_RASTER_PAGES ||
                                SystemClock.elapsedRealtime() - startedAt > OCR_SOFT_DEADLINE_MS) {
                                throw PdfImportProblem(PdfImportProblem.Kind.OCR_LIMIT)
                            }
                            onOcrPage(index + 1, it.pageCount)
                            val engine = ocr ?: BuildPdfOcrEngine.open(PdfOcrModels.root(context), language).also { ocr = it }
                            currentCoroutineContext().ensureActive()
                            val size = ocrRasterSize(page.width, page.height)
                            val bitmap = Bitmap.createBitmap(size.first, size.second, Bitmap.Config.ARGB_8888)
                            val recognized = try {
                                bitmap.eraseColor(Color.WHITE)
                                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                currentCoroutineContext().ensureActive()
                                if (SystemClock.elapsedRealtime() - startedAt > OCR_SOFT_DEADLINE_MS) {
                                    throw PdfImportProblem(PdfImportProblem.Kind.OCR_LIMIT)
                                }
                                engine.recognize(bitmap)
                            } finally {
                                bitmap.recycle()
                            }
                            currentCoroutineContext().ensureActive()
                            if (SystemClock.elapsedRealtime() - startedAt > OCR_SOFT_DEADLINE_MS) {
                                throw PdfImportProblem(PdfImportProblem.Kind.OCR_LIMIT)
                            }
                            if (recognized.length > 65_536) throw PdfImportProblem(PdfImportProblem.Kind.LIMIT)
                            val extra = newPdfOcrBody(text, recognized)
                            if (extra.isNotBlank()) ocrPages++ else uncertainPages++
                            text.asSequence() + sequenceOf(extra)
                        } else text.asSequence()
                        pages.addPage(index + 1, fragments)
                    }
                }
                return@use pages.finish().copy(ocrPdfPages = ocrPages, uncertainPdfPages = uncertainPages)
            } finally {
                ocr?.close()
            }
        }
    }
}
