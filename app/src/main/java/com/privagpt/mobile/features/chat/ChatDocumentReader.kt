package com.privagpt.mobile.features.chat

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.privagpt.mobile.BuildConfig
import com.privagpt.mobile.features.filesqa.FilesQaDocumentParser
import com.privagpt.mobile.features.filesqa.LocalPdfTextReader
import com.privagpt.mobile.features.filesqa.PdfImportProblem
import com.privagpt.mobile.ui.theme.AppLocale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Select exactly one document; extract locally without indexing, retaining a copy, or calling a model. */
internal object ChatDocumentReader {
    suspend fun read(context: Context, uri: Uri, ocr: Boolean, onPage: (Int, Int) -> Unit): ChatDocument = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val rawName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { row ->
            if (row.moveToFirst()) row.getString(0) else null
        }
        val mime = resolver.getType(uri)?.lowercase().orEmpty()
        val name = safeChatDocumentName(rawName ?: AppLocale.pick("مستند", "Document"))
        val extension = name.substringAfterLast('.', "").lowercase()
        val isPdf = extension == "pdf" || mime == "application/pdf"
        val parserName = when (mime) {
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "source.docx"
            "application/json" -> "source.json"
            "text/csv" -> "source.csv"
            "text/tab-separated-values" -> "source.tsv"
            "text/html" -> "source.html"
            "text/xml", "application/xml" -> "source.xml"
            else -> name
        }
        val doc = if (isPdf) LocalPdfTextReader.read(context, uri, ocr, onPage)
        else {
            require(extension in setOf("docx", "txt", "md", "csv", "tsv", "json", "html", "htm", "xml") ||
                mime.startsWith("text/") || parserName != name)
            requireNotNull(resolver.openInputStream(uri)).use { FilesQaDocumentParser.readDocumentForIndex(parserName, it) }
        }
        require(doc.text.length <= 500_000 && doc.sourceParagraphs.size <= 5_000)
        val source = doc.sourceParagraphs.ifEmpty { listOf(doc.text) }
        ChatDocument(name, source.mapIndexed { index, text ->
            val page = doc.sourcePages?.getOrNull(index)
            ChatDocumentPassage(if (page != null) "P$page" else "S${index + 1}", text)
        }, doc.skippedPdfPages, doc.ocrPdfPages, doc.uncertainPdfPages,
            canTryOcr = isPdf && BuildConfig.PRIVA_OFFLINE_OCR && !ocr && doc.skippedPdfPages > 0)
    }

    fun problem(error: Exception, ocr: Boolean): ChatDocumentState.Problem {
        fun loc(ar: String, en: String) = AppLocale.pick(ar, en)
        val kind = (error as? PdfImportProblem)?.kind
        val message = when (kind) {
            PdfImportProblem.Kind.REQUIRES_ANDROID_15 ->
                loc("قراءة PDF تتطلب أندرويد 15 أو أحدث. جرّب DOCX أو TXT.", "PDF reading requires Android 15 or later. Try DOCX or TXT.")
            PdfImportProblem.Kind.LIMIT, PdfImportProblem.Kind.OCR_LIMIT ->
                loc("تجاوز الملف حدود القراءة. قسّمه إلى ملفات أصغر.", "This file exceeded reading limits. Split it into smaller files.")
            PdfImportProblem.Kind.NO_TEXT ->
                if (!ocr && BuildConfig.PRIVA_OFFLINE_OCR)
                    loc("لا توجد طبقة نصية. جرّب القراءة الضوئية المحلية.", "No text layer. Try on-device OCR.")
                else loc("لم يظهر نص مقروء. جرّب نسخة نصية أو مسحًا أوضح.", "No readable text. Try a text copy or a clearer scan.")
            PdfImportProblem.Kind.OCR_MODEL ->
                loc("ثبّت نموذج القراءة الضوئية العربي أو الإنجليزي من «ملفاتي»، ثم أعد المحاولة.",
                    "Install Arabic or English OCR data in My Files, then retry.")
            PdfImportProblem.Kind.OCR_DISABLED, PdfImportProblem.Kind.OCR_ENGINE ->
                loc("القراءة الضوئية غير متاحة في هذه النسخة أو تعذّر تشغيلها.", "On-device OCR is unavailable in this build or could not start.")
            null -> loc("تعذّرت قراءة الملف. جرّب PDF أو DOCX أو TXT غير محمي.", "Couldn’t read the file. Try an unprotected PDF, DOCX, or TXT.")
        }
        return ChatDocumentState.Problem(message,
            BuildConfig.PRIVA_OFFLINE_OCR && ((!ocr && kind == PdfImportProblem.Kind.NO_TEXT) || kind == PdfImportProblem.Kind.OCR_MODEL))
    }
}
