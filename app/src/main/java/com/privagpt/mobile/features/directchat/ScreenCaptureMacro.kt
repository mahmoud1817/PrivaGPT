package com.privagpt.mobile.features.directchat

import android.accessibilityservice.AccessibilityService
import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import com.privagpt.mobile.ui.theme.AppLocale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Deterministic screenshot & save-screen-as-PDF utilities powered by AccessibilityService
 * (Android 11+ takeScreenshot, zero MediaProjection dialog) and MediaStore.
 */
object ScreenCaptureMacro {
    private const val TAG = "PrivaAgent"

    data class Outcome(val success: Boolean, val message: String, val savedPath: String = "")

    data class SavedPdfResult(val success: Boolean, val displayPath: String, val contentUri: String = "")

    /**
     * Resolves a user-provided folder name into a safe MediaStore root + relative path.
     * Supports Arabic/English folder names, nested paths (up to 3 levels), and explicit Documents/Downloads prefixes.
     */
    fun resolvePdfRelativePath(rawFolder: String?): Pair<Boolean, String> {
        val cleaned = rawFolder.orEmpty()
            .trim()
            .trim('"', '\'', '“', '”', '/', '\\')
            .replace('\\', '/')
        if (cleaned.isBlank()) {
            return false to Environment.DIRECTORY_DOWNLOADS
        }
        val rawSegments = cleaned.split('/').map { it.trim() }.filter { it.isNotBlank() }
        if (rawSegments.isEmpty()) return false to Environment.DIRECTORY_DOWNLOADS

        val firstLower = rawSegments.first().lowercase()
        val useDocuments = firstLower in setOf("documents", "document", "docs", "المستندات", "مستندات")
        val stripRoot = useDocuments || firstLower in setOf("download", "downloads", "التنزيلات", "تنزيلات")
        val remaining = (if (stripRoot) rawSegments.drop(1) else rawSegments)
            .map { seg ->
                seg.replace(Regex("""[^\p{L}\p{N}_ -]+"""), "")
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                    .take(48)
            }
            .filter { it.isNotBlank() && it != "." && it != ".." }
            .take(3)

        val baseDir = if (useDocuments) Environment.DIRECTORY_DOCUMENTS else Environment.DIRECTORY_DOWNLOADS
        val relative = if (remaining.isEmpty()) baseDir else "$baseDir/${remaining.joinToString("/")}"
        return useDocuments to relative
    }

    fun savePdfDocument(
        context: Context,
        doc: PdfDocument,
        fileName: String,
        folder: String = ""
    ): SavedPdfResult = runCatching {
        val (useDocuments, relativePath) = resolvePdfRelativePath(folder)
        val displayPath = "$relativePath/$fileName"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = if (useDocuments) {
                MediaStore.Files.getContentUri("external")
            } else {
                MediaStore.Downloads.EXTERNAL_CONTENT_URI
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(collection, values)
                ?: return@runCatching SavedPdfResult(false, displayPath)
            context.contentResolver.openOutputStream(uri)?.use { out -> doc.writeTo(out) }
                ?: return@runCatching SavedPdfResult(false, displayPath)
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
            SavedPdfResult(true, displayPath, uri.toString())
        } else {
            val baseDir = if (useDocuments) {
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
            } else {
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            }
            val sub = relativePath.substringAfter('/', missingDelimiterValue = "")
            val targetDir = if (sub.isBlank()) baseDir else File(baseDir, sub)
            targetDir.mkdirs()
            val outFile = File(targetDir, fileName)
            FileOutputStream(outFile).use { out -> doc.writeTo(out) }
            SavedPdfResult(true, displayPath, outFile.toURI().toString())
        }
    }.getOrElse { SavedPdfResult(false, fileName) }

    suspend fun takeScreenshot(context: Context): Outcome = withContext(Dispatchers.IO) {
        val a11y = PrivaAccessibilityService.instance.value
            ?: return@withContext Outcome(
                false,
                AppLocale.pick(
                    "أخذ سكرين شوت يحتاج تفعيل خدمة إمكانية الوصول لبريفا.",
                    "Taking a screenshot needs PrivaGPT Accessibility enabled."
                )
            )

        val tempFile = File(context.cacheDir, "priva_shot_${System.currentTimeMillis()}.jpg")
        val captured = a11y.captureScreenshotFile(tempFile, jpegQuality = 90)
        if (captured != null && captured.exists()) {
            val savedName = saveImageToGallery(context, captured)
            captured.delete()
            if (savedName != null) {
                Log.i(TAG, "screenshot saved to gallery: $savedName")
                return@withContext Outcome(
                    true,
                    AppLocale.pick(
                        "✅ تم أخذ سكرين شوت وحفظه في المعرض (Pictures/PrivaGPT/$savedName).",
                        "✅ Screenshot saved to Gallery (Pictures/PrivaGPT/$savedName)."
                    )
                )
            }
        }

        // Fallback to native Android global screenshot action
        val globalOk = a11y.performGlobal(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
        if (globalOk) {
            return@withContext Outcome(
                true,
                AppLocale.pick("✅ تم أخذ سكرين شوت للنظام.", "✅ Triggered system screenshot.")
            )
        }
        Outcome(
            false,
            AppLocale.pick("تعذّر أخذ سكرين شوت للشاشة الحالية.", "Couldn't capture a screenshot of the current screen.")
        )
    }

    suspend fun saveScreenPdf(context: Context, title: String = "", folder: String = ""): Outcome = withContext(Dispatchers.IO) {
        val a11y = PrivaAccessibilityService.instance.value
            ?: return@withContext Outcome(
                false,
                AppLocale.pick(
                    "حفظ الشاشة كـ PDF يحتاج تفعيل خدمة إمكانية الوصول لبريفا.",
                    "Saving the screen as PDF needs PrivaGPT Accessibility enabled."
                )
            )

        val tempImg = File(context.cacheDir, "priva_pdf_src_${System.currentTimeMillis()}.jpg")
        val captured = a11y.captureScreenshotFile(tempImg, jpegQuality = 92)
            ?: return@withContext Outcome(
                false,
                AppLocale.pick("تعذّر التقاط الشاشة لتحويلها إلى PDF.", "Couldn't capture the screen for PDF export.")
            )

        try {
            val bmp = BitmapFactory.decodeFile(captured.absolutePath)
                ?: return@withContext Outcome(
                    false,
                    AppLocale.pick("تعذّر قراءة صورة الشاشة.", "Couldn't decode the captured screenshot.")
                )
            val safeTitle = title.trim()
                .replace(Regex("""[^\p{L}\p{N}_ -]+"""), "")
                .replace(Regex("""\s+"""), "_")
                .take(36)
                .ifBlank { "Page" }
            val fileName = "PrivaGPT_${safeTitle}_${System.currentTimeMillis()}.pdf"

            val doc = PdfDocument()
            val pageInfo = PdfDocument.PageInfo.Builder(bmp.width, bmp.height, 1).create()
            val page = doc.startPage(pageInfo)
            page.canvas.drawBitmap(bmp, 0f, 0f, null)
            doc.finishPage(page)
            bmp.recycle()

            val saved = savePdfDocument(context, doc, fileName, folder)
            doc.close()

            if (saved.success) {
                Log.i(TAG, "pdf saved: ${saved.displayPath}")
                Outcome(
                    true,
                    AppLocale.pick(
                        "✅ تم حفظ الصفحة كملف PDF في (${saved.displayPath}).",
                        "✅ Saved page as PDF in (${saved.displayPath})."
                    ),
                    savedPath = saved.displayPath
                )
            } else {
                Outcome(
                    false,
                    AppLocale.pick("تعذّر حفظ ملف PDF في المجلد المطلوب.", "Couldn't save the PDF to the target folder.")
                )
            }
        } finally {
            captured.delete()
        }
    }

    private fun saveImageToGallery(context: Context, src: File): String? = runCatching {
        val name = "PrivaGPT_${System.currentTimeMillis()}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/PrivaGPT")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching null
        context.contentResolver.openOutputStream(uri)?.use { out ->
            src.inputStream().use { input -> input.copyTo(out) }
        } ?: return@runCatching null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
        }
        name
    }.getOrNull()
}
