package com.privagpt.mobile.features.pdfkit

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.privagpt.mobile.features.photostudio.BitmapStudioProcessor
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

@Composable
fun PdfToolkitScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) } // 0=Text->PDF, 1=Images->PDF, 2=View/Export PDF

    var docTitle by remember { mutableStateOf("PrivaGPT_Notes") }
    var textBody by remember {
        mutableStateOf("PrivaGPT Native PDF Toolkit\n\nاكتب ملاحظاتك أو ملخص المحاضرة هنا لتحويلها فوراً إلى مستند PDF متعدد الصفحات بجودة عالية ومشاركته.")
    }
    var lastPdfFile by remember { mutableStateOf<File?>(null) }
    var statusBanner by remember { mutableStateOf("جاهز لإنشاء أو قراءة ملفات PDF محلياً بدون إنترنت") }

    var pickedImages by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var openedPdfUri by remember { mutableStateOf<Uri?>(null) }
    var renderedPageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var totalPages by remember { mutableIntStateOf(0) }
    var currentPageIdx by remember { mutableIntStateOf(0) }

    fun sharePdf(file: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { ctx.startActivity(Intent.createChooser(send, "مشاركة ملف PDF")) }
    }

    fun renderPdfPage(uri: Uri, pageIdx: Int) {
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    ctx.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                        PdfRenderer(pfd).use { renderer ->
                            val count = renderer.pageCount
                            if (count <= 0) return@use 0 to null
                            val clamped = pageIdx.coerceIn(0, count - 1)
                            renderer.openPage(clamped).use { page ->
                                val bmp = Bitmap.createBitmap(
                                    (page.width * 2).coerceIn(400, 1400),
                                    (page.height * 2).coerceIn(500, 2000),
                                    Bitmap.Config.ARGB_8888
                                )
                                Canvas(bmp).drawColor(android.graphics.Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                count to bmp
                            }
                        }
                    }
                }.getOrNull()
            }
            if (res != null) {
                totalPages = res.first
                renderedPageBitmap = res.second
                currentPageIdx = pageIdx.coerceIn(0, (res.first - 1).coerceAtLeast(0))
                statusBanner = "معاينة صفحة ${currentPageIdx + 1} من $totalPages"
            } else {
                Toast.makeText(ctx, "تعذّر قراءة ملف PDF", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val imagesPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        pickedImages = uris
    }

    val openPdfPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            openedPdfUri = uri
            renderPdfPage(uri, 0)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToolBackButton(onBack = onBack)
            Surface(shape = RoundedCornerShape(999.dp), color = PrivaCyan.copy(alpha = 0.16f)) {
                Text(
                    "📑 Native PDF Toolkit",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaCyan,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("📝 نص ← PDF", "🖼️ صور ← PDF", "📖 قارئ PDF").forEachIndexed { idx, label ->
                FilterChip(selected = tab == idx, onClick = { tab = idx }, label = { Text(label, maxLines = 1) })
            }
        }

        Surface(shape = RoundedCornerShape(12.dp), color = PrivaEmerald.copy(alpha = 0.12f)) {
            Text(statusBanner, modifier = Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall, color = PrivaEmerald)
        }

        when (tab) {
            0 -> Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = docTitle,
                        onValueChange = { docTitle = it },
                        label = { Text("اسم الملف") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = textBody,
                        onValueChange = { textBody = it },
                        label = { Text("محتوى المستند") },
                        minLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            scope.launch {
                                val pages = PdfToolkitEngine.paginateText(textBody)
                                val outFile = withContext(Dispatchers.IO) {
                                    val dir = File(ctx.cacheDir, "pdfs").apply { mkdirs() }
                                    val f = File(dir, PdfToolkitEngine.sanitizePdfFileName(docTitle))
                                    val doc = PdfDocument()
                                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                        color = android.graphics.Color.BLACK
                                        textSize = 14f
                                    }
                                    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                        color = android.graphics.Color.rgb(15, 76, 129)
                                        textSize = 18f
                                        isFakeBoldText = true
                                    }
                                    val effectivePages = if (pages.isEmpty()) listOf(listOf(docTitle)) else pages
                                    effectivePages.forEachIndexed { idx, lines ->
                                        val info = PdfDocument.PageInfo.Builder(595, 842, idx + 1).create()
                                        val page = doc.startPage(info)
                                        var y = 52f
                                        if (idx == 0 && docTitle.isNotBlank()) {
                                            page.canvas.drawText(docTitle, 42f, y, titlePaint)
                                            y += 28f
                                        }
                                        lines.forEach { line ->
                                            page.canvas.drawText(line, 42f, y, paint)
                                            y += 19f
                                        }
                                        doc.finishPage(page)
                                    }
                                    FileOutputStream(f).use { doc.writeTo(it) }
                                    doc.close()
                                    f
                                }
                                lastPdfFile = outFile
                                statusBanner = "✅ تم إنشاء PDF (${outFile.length() / 1024} KB): ${outFile.name}"
                            }
                        }
                    ) { Text("📄 إنشاء PDF متعدد الصفحات") }
                }
            }

            1 -> Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { imagesPicker.launch("image/*") }
                    ) { Text("🖼️ اختيار صور متعددة (${pickedImages.size} محددة)") }

                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = pickedImages.isNotEmpty(),
                        onClick = {
                            scope.launch {
                                val outFile = withContext(Dispatchers.IO) {
                                    val dir = File(ctx.cacheDir, "pdfs").apply { mkdirs() }
                                    val f = File(dir, "Images_Merged_${System.currentTimeMillis()}.pdf")
                                    val doc = PdfDocument()
                                    pickedImages.forEachIndexed { idx, uri ->
                                        val bmp = BitmapStudioProcessor.decodeDownsampledUri(ctx, uri, 1100)
                                        if (bmp != null) {
                                            val info = PdfDocument.PageInfo.Builder(595, 842, idx + 1).create()
                                            val page = doc.startPage(info)
                                            val scale = minOf(535f / bmp.width, 782f / bmp.height)
                                            val dstW = (bmp.width * scale).toInt()
                                            val dstH = (bmp.height * scale).toInt()
                                            val left = (595 - dstW) / 2f
                                            val top = (842 - dstH) / 2f
                                            val scaled = Bitmap.createScaledBitmap(bmp, dstW.coerceAtLeast(1), dstH.coerceAtLeast(1), true)
                                            page.canvas.drawBitmap(scaled, left, top, null)
                                            doc.finishPage(page)
                                            scaled.recycle()
                                            bmp.recycle()
                                        }
                                    }
                                    FileOutputStream(f).use { doc.writeTo(it) }
                                    doc.close()
                                    f
                                }
                                lastPdfFile = outFile
                                statusBanner = "✅ تم دمج ${pickedImages.size} صور في PDF: ${outFile.name}"
                            }
                        }
                    ) { Text("📑 دمج الصور في PDF واحد") }
                }
            }

            else -> Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { openPdfPicker.launch(arrayOf("application/pdf")) }
                    ) { Text("📂 فتح ملف PDF من الهاتف") }

                    val preview = renderedPageBitmap
                    if (preview != null) {
                        Image(
                            bitmap = preview.asImageBitmap(),
                            contentDescription = "PDF Page",
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 420.dp)
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                modifier = Modifier.weight(1f),
                                enabled = currentPageIdx > 0 && openedPdfUri != null,
                                onClick = { openedPdfUri?.let { renderPdfPage(it, currentPageIdx - 1) } }
                            ) { Text("◀️ السابقة") }
                            OutlinedButton(
                                modifier = Modifier.weight(1f),
                                enabled = currentPageIdx + 1 < totalPages && openedPdfUri != null,
                                onClick = { openedPdfUri?.let { renderPdfPage(it, currentPageIdx + 1) } }
                            ) { Text("التالية ▶️") }
                        }
                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val bytes = BitmapStudioProcessor.compressToJpegBytes(preview, 92)
                                val saved = BitmapStudioProcessor.saveToGalleryMediaStore(
                                    ctx,
                                    bytes,
                                    "PrivaPDF_Page_${currentPageIdx + 1}"
                                )
                                Toast.makeText(
                                    ctx,
                                    if (saved != null) "تم تصدير الصفحة كصورة ✓" else "فشل الحفظ",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        ) { Text("🖼️ حفظ هذه الصفحة كصورة بالمعرض") }
                    }
                }
            }
        }

        lastPdfFile?.let { f ->
            Card(shape = RoundedCornerShape(14.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(f.name, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                    Button(onClick = { sharePdf(f) }) { Text("📤 مشاركة") }
                }
            }
        }
    }
}
