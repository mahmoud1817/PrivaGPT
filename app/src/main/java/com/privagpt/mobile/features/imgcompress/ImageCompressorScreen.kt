package com.privagpt.mobile.features.imgcompress

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.roundToInt

private fun encodeBitmap(bmp: Bitmap, format: CompressOutputFormat, quality: Int): ByteArray {
    val sdkFmt = when (format) {
        CompressOutputFormat.JPEG -> Bitmap.CompressFormat.JPEG
        CompressOutputFormat.PNG -> Bitmap.CompressFormat.PNG
        CompressOutputFormat.WEBP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }
    }
    return ByteArrayOutputStream().use { out ->
        bmp.compress(sdkFmt, quality.coerceIn(10, 100), out)
        out.toByteArray()
    }
}

private fun saveBytesToPictures(context: Context, bytes: ByteArray, format: CompressOutputFormat): Uri? {
    val name = "PrivaCompact_${System.currentTimeMillis()}.${format.ext}"
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, name)
        put(MediaStore.Images.Media.MIME_TYPE, format.mime)
        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/PrivaGPT")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
    return runCatching {
        resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return null
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        uri
    }.getOrElse {
        runCatching { resolver.delete(uri, null, null) }
        null
    }
}

@Composable
fun ImageCompressorScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var workingFilePath by rememberSaveable { mutableStateOf<String?>(null) }
    var sourceBmp by remember { mutableStateOf(BitmapStudioProcessor.createSampleStudioBitmap()) }
    var origBytesCount by rememberSaveable { mutableLongStateOf(240_000L) }
    var targetKb by rememberSaveable { mutableIntStateOf(150) }
    var maxEdgePx by rememberSaveable { mutableIntStateOf(1400) }
    var format by remember { mutableStateOf(CompressOutputFormat.JPEG) }
    var busy by remember { mutableStateOf(false) }

    var compressedBytes by remember { mutableStateOf<ByteArray?>(null) }
    var resultSummary by remember { mutableStateOf("اختر صورة أو اضغط النموذج الحالي للوصول للحجم المطلوب مع مسح بيانات EXIF.") }

    LaunchedEffect(workingFilePath) {
        val path = workingFilePath ?: return@LaunchedEffect
        val file = File(path)
        if (file.isFile) {
            val restored = withContext(Dispatchers.IO) { BitmapStudioProcessor.decodeWorkingFile(file, 2200) }
            if (restored != null) {
                sourceBmp = restored
                origBytesCount = file.length().coerceAtLeast(1L)
            }
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val loaded = withContext(Dispatchers.IO) {
                    val cached = BitmapStudioProcessor.copyUriToWorkingFile(ctx, uri)
                    val bmp = if (cached != null) BitmapStudioProcessor.decodeWorkingFile(cached, 2200)
                    else BitmapStudioProcessor.decodeDownsampledUri(ctx, uri, 2200)
                    Triple(cached?.absolutePath, cached?.length() ?: 0L, bmp)
                }
                if (loaded.third != null) {
                    workingFilePath = loaded.first
                    sourceBmp = loaded.third!!
                    origBytesCount = if (loaded.second > 0L) loaded.second else 320_000L
                    compressedBytes = null
                    resultSummary = "صورة جاهزة (${sourceBmp.width}×${sourceBmp.height} • ~${origBytesCount / 1024} KB)"
                }
            }
        }
    }

    fun compressNow() {
        busy = true
        scope.launch {
            val out = withContext(Dispatchers.Default) {
                val (tw, th) = ImageCompressorEngine.computeTargetDimensions(sourceBmp.width, sourceBmp.height, maxEdgePx)
                val scaled = if (tw != sourceBmp.width || th != sourceBmp.height) {
                    Bitmap.createScaledBitmap(sourceBmp, tw, th, true)
                } else {
                    sourceBmp
                }
                val res = if (format == CompressOutputFormat.PNG) {
                    encodeBitmap(scaled, format, 100)
                } else {
                    var lastBytes = ByteArray(0)
                    val (bestQ, _) = ImageCompressorEngine.findBestQualityWithinLimit(targetKb * 1024) { q ->
                        val b = encodeBitmap(scaled, format, q)
                        lastBytes = b
                        b.size
                    }
                    if (lastBytes.isEmpty()) encodeBitmap(scaled, format, bestQ) else encodeBitmap(scaled, format, bestQ)
                }
                if (scaled !== sourceBmp) scaled.recycle()
                res
            }
            compressedBytes = out
            val savedPct = ImageCompressorEngine.computeSavedPercent(origBytesCount, out.size.toLong())
            resultSummary = "✅ الناتج: ${out.size / 1024} KB (${out.size} bytes) • وفر $savedPct% • تم مسح EXIF"
            busy = false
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
            Surface(shape = RoundedCornerShape(999.dp), color = PrivaEmerald.copy(alpha = 0.16f)) {
                Text(
                    "🗜️ ضاغط الصور بالـ KB",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaEmerald,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                ) {
                    Text("🖼️ اختيار صورة من المعرض")
                }
                Image(
                    bitmap = sourceBmp.asImageBitmap(),
                    contentDescription = "Preview",
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompressOutputFormat.entries.forEach { fmt ->
                        FilterChip(selected = format == fmt, onClick = { format = fmt }, label = { Text(fmt.label) })
                    }
                }
                Text("الحد الأقصى المستهدف: $targetKb KB", style = MaterialTheme.typography.labelMedium, color = PrivaCyan)
                Slider(value = targetKb.toFloat(), onValueChange = { targetKb = it.roundToInt() }, valueRange = 40f..1000f)
                Text("أقصى بُعد للصورة: $maxEdgePx px", style = MaterialTheme.typography.labelMedium)
                Slider(value = maxEdgePx.toFloat(), onValueChange = { maxEdgePx = it.roundToInt() }, valueRange = 480f..2400f)

                if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

                Button(modifier = Modifier.fillMaxWidth(), enabled = !busy, onClick = { compressNow() }) {
                    Text("⚡ ضغط وإزالة بيانات الخصوصية EXIF")
                }
            }
        }

        Surface(shape = RoundedCornerShape(12.dp), color = PrivaEmerald.copy(alpha = 0.12f), modifier = Modifier.fillMaxWidth()) {
            Text(resultSummary, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall, color = PrivaEmerald, fontWeight = FontWeight.Bold)
        }

        compressedBytes?.let { bytes ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val saved = saveBytesToPictures(ctx, bytes, format)
                        Toast.makeText(ctx, if (saved != null) "تم الحفظ في المعرض ✓" else "فشل الحفظ", Toast.LENGTH_SHORT).show()
                    }
                ) { Text("💾 حفظ بالمعرض") }
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val file = File(File(ctx.cacheDir, "compressed").apply { mkdirs() }, "privagpt_compact.${format.ext}")
                        file.writeBytes(bytes)
                        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
                        runCatching {
                            ctx.startActivity(
                                Intent.createChooser(
                                    Intent(Intent.ACTION_SEND).apply {
                                        type = format.mime
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    },
                                    "مشاركة الصورة المضغوطة"
                                )
                            )
                        }
                    }
                ) { Text("📤 مشاركة") }
            }
        }
    }
}
