package com.privagpt.mobile.features.filesqa

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.privagpt.mobile.BuildConfig
import com.privagpt.mobile.ai.rag.HybridRagStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Owns serial SAF/manual import work; the screen controller only receives feedback. */
internal class FilesImportCoordinator(
    private val appContext: Context,
    private val ragStore: HybridRagStore,
    private val scope: CoroutineScope,
    private val loc: (String, String) -> String,
    private val reportImport: (String) -> Unit,
    private val reportBusy: (Boolean) -> Unit
) {
    private val importMutex = Mutex()
    private val uriJobs = mutableSetOf<Job>()

    fun cancelImports() {
        synchronized(uriJobs) { uriJobs.toList() }.forEach { it.cancel() }
        reportImport(loc("تم طلب إيقاف الاستيراد. قد تنتظر العملية الحالية قليلًا.", "Import cancellation requested. Current processing may take a moment."))
    }

    fun addNote(title: String, content: String) {
        if (content.isBlank()) return
        scope.launch(Dispatchers.IO) {
            val cleanTitle = title.trim()
            try {
                importMutex.withLock {
                    val cleaned = FilesQaDocumentParser.cleanImportedText(cleanTitle, content)
                    if (cleaned.isBlank()) {
                        reportImport(loc("الملاحظة لا تحتوي على نص قابل للفهرسة", "This note contains no indexable text."))
                        return@withLock
                    }
                    ragStore.indexDocument(title = cleanTitle, sourceUri = "manual://note", content = cleaned)
                    reportImport(loc("تمت فهرسة '$cleanTitle'", "Indexed '$cleanTitle'"))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportImport(loc("تعذّر حفظ الملاحظة '$cleanTitle'", "Could not save the note '$cleanTitle'."))
            }
        }
    }

    fun installOcrModel(uri: Uri) {
        if (!BuildConfig.PRIVA_OFFLINE_OCR) return
        enqueue {
            try {
                val code = PdfOcrModels.install(appContext, uri)
                reportImport(loc("تم تثبيت نموذج القراءة المحلي: $code", "Installed local OCR model: $code"))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                reportImport(loc("لم يُقبل النموذج. استخدم ara.traineddata أو eng.traineddata من tessdata_fast 4.1.0 الرسمي.",
                    "Model rejected. Use ara.traineddata or eng.traineddata from official tessdata_fast 4.1.0."))
            }
        }
    }

    fun importUri(uri: Uri, usePdfOcr: Boolean = false, onIndexed: (Long) -> Unit = {}) {
        enqueue {
            val resolvedName = runCatching {
                appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull()?.takeIf { it.isNotBlank() }

            val title = resolvedName ?: uri.lastPathSegment?.substringAfterLast('/') ?: loc("مستند مستورد", "Imported document")
            try {
                val isPdf = title.endsWith(".pdf", ignoreCase = true) ||
                    appContext.contentResolver.getType(uri) == "application/pdf"
                if (isPdf) reportImport(loc("استخراج نص PDF محليًا…", "Extracting PDF text on this device…"))
                if (usePdfOcr && !isPdf) error("Choose a PDF for OCR")
                val content = if (isPdf) LocalPdfTextReader.read(appContext, uri, usePdfOcr) { page, total ->
                    reportImport(loc("قراءة ضوئية محلية: صفحة $page من $total…", "Local OCR: page $page of $total…"))
                }
                else appContext.contentResolver.openInputStream(uri)?.use {
                    FilesQaDocumentParser.readDocumentForIndex(title, it)
                } ?: error("Could not open selected file")
                val indexedTitle = if (content.ocrPdfPages > 0) "$title [OCR]" else title
                val indexedDocId = ragStore.indexDocument(indexedTitle, uri.toString(), content.text, content.sourceParagraphs,
                    restoreLegacyInPlace = true, sourcePages = content.sourcePages)
                onIndexed(indexedDocId)
                val skipped = content.skippedPdfPages
                val summary = if (content.ocrPdfPages > 0) {
                    loc("تمت الفهرسة محليًا: قراءة ضوئية ${content.ocrPdfPages} صفحة، تخطي $skipped بلا نص.",
                        "Indexed locally: OCR on ${content.ocrPdfPages} pages; $skipped pages without text skipped.")
                } else if (skipped == 0) {
                    loc("تمت فهرسة '$title' (${content.text.length} حرفاً)", "Indexed '$title' (${content.text.length} characters)")
                } else {
                    loc("تمت فهرسة '$title'. عدد الصفحات المستبعدة لعدم وجود نص: $skipped.",
                        "Indexed '$title'. Pages skipped because no text was found: $skipped.")
                }
                val uncertain = content.uncertainPdfPages
                reportImport(if (uncertain == 0) summary else summary + " " + loc(
                    "لم تضف القراءة الضوئية متنًا مقروءًا في $uncertain صفحة؛ راجع الأصل.",
                    "OCR added no readable body on $uncertain pages; check the original."
                ))
            } catch (e: CancellationException) {
                throw e
            } catch (e: PdfImportProblem) {
                reportImport(when (e.kind) {
                    PdfImportProblem.Kind.REQUIRES_ANDROID_15 ->
                        loc("استخراج نص PDF يتطلب أندرويد 15 أو أحدث. استورد TXT أو DOCX بدلًا منه.",
                            "PDF text extraction requires Android 15 or later. Try TXT or DOCX.")
                    PdfImportProblem.Kind.LIMIT ->
                        loc("تجاوز PDF أحد حدود الاستيراد: 16 ميبيبايت أو 150 صفحة أو كثافة النص. قسّم الملف وجرّب مجددًا.",
                            "This PDF exceeds an import limit (16 MiB, 150 pages, or text density). Split it and try again.")
                    PdfImportProblem.Kind.NO_TEXT ->
                        if (usePdfOcr) loc("لم تستخرج القراءة الضوئية نصًا مقروءًا. جرّب نسخة أوضح.",
                            "OCR found no readable text. Try a clearer scan.")
                        else if (BuildConfig.PRIVA_OFFLINE_OCR) loc("لا توجد طبقة نصية. جرّب «استيراد PDF بالقراءة الضوئية».",
                            "No text layer. Try “Import PDF with OCR”.")
                        else loc("لا توجد طبقة نصية. استورد نسخة نصية؛ القراءة الضوئية غير مفعلة في هذه النسخة.",
                            "No text layer. Import a text copy; OCR is not enabled in this build.")
                    PdfImportProblem.Kind.OCR_DISABLED ->
                        loc("القراءة الضوئية غير مفعلة في هذه النسخة.", "OCR is not enabled in this build.")
                    PdfImportProblem.Kind.OCR_MODEL ->
                        loc("أضف ملف نموذج القراءة الضوئية العربي أو الإنجليزي أولًا.", "Import the Arabic or English OCR model first.")
                    PdfImportProblem.Kind.OCR_LIMIT ->
                        loc("الملف كبير للقراءة الضوئية أو تجاوز وقت المعالجة. قسّمه إلى ملفات من ١٢ صفحة أو أقل.",
                            "OCR reached its page or processing limit. Split the PDF into files of at most 12 pages.")
                    PdfImportProblem.Kind.OCR_ENGINE ->
                        loc("تعذر تشغيل محرك القراءة الضوئية المحلي.", "Could not start the local OCR engine.")
                })
            } catch (_: Exception) {
                reportImport(loc("تعذّر استيراد '$title'. تأكد من أن الملف مقروء وغير محمي بكلمة مرور.",
                    "Could not import '$title'. Check that the file is readable and not password-protected."))
            }
        }
    }

    private fun enqueue(work: suspend () -> Unit) {
        val job = scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            importMutex.withLock { work() }
        }
        synchronized(uriJobs) {
            uriJobs += job
            reportBusy(true)
        }
        job.invokeOnCompletion {
            synchronized(uriJobs) {
                uriJobs -= job
                reportBusy(uriJobs.isNotEmpty())
            }
        }
        job.start()
    }
}
