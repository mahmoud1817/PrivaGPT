package com.privagpt.mobile.features.photostudio

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.privagpt.mobile.features.imgcompress.ImageCompressorEngine
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import com.privagpt.mobile.ui.theme.isArabicUi
import com.privagpt.mobile.ui.theme.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Unified Privacy Photo & Blur Studio:
 * - 100% on-device touch pixelation/blur, crop, rotate, filters, EXIF stripping, and target-KB compression
 * - Uses single-pass ImageDecoder + rememberSaveable working cache path so gallery photos never vanish
 */
@Composable
fun PhotoStudioScreen(
    onBack: () -> Unit,
    initialImageUri: Uri? = null
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val isAr = isArabicUi()
    fun pick(ar: String, en: String) = if (isAr) ar else en

    var workingFilePath by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedPresetName by rememberSaveable { mutableStateOf(PhotoFilterPreset.ORIGINAL.name) }
    var cropPresetName by rememberSaveable { mutableStateOf(CropAspectPreset.FREE.name) }
    var rotationDegrees by rememberSaveable { mutableIntStateOf(0) }
    var jpegQuality by rememberSaveable { mutableIntStateOf(82) }
    var useTargetKb by rememberSaveable { mutableStateOf(false) }
    var targetKb by rememberSaveable { mutableIntStateOf(200) }
    var drawRedactMode by rememberSaveable { mutableStateOf(false) }

    val selectedPreset = remember(selectedPresetName) {
        PhotoFilterPreset.entries.firstOrNull { it.name == selectedPresetName } ?: PhotoFilterPreset.ORIGINAL
    }
    val cropPreset = remember(cropPresetName) {
        CropAspectPreset.entries.firstOrNull { it.name == cropPresetName } ?: CropAspectPreset.FREE
    }

    var baseBitmap by remember { mutableStateOf(BitmapStudioProcessor.createSampleStudioBitmap()) }
    var previewBitmap by remember { mutableStateOf(baseBitmap) }
    var customRedactBoxes by remember { mutableStateOf<List<NormalizedRect>>(emptyList()) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragEnd by remember { mutableStateOf<Offset?>(null) }
    var baseRawBytes by remember { mutableLongStateOf(baseBitmap.allocationByteCount.toLong()) }
    var compressedBytes by remember { mutableStateOf(ByteArray(0)) }
    var effectiveQuality by remember { mutableIntStateOf(82) }
    var filterLatencyMs by remember { mutableLongStateOf(0L) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    suspend fun loadPickedUri(uri: Uri, sourceLabel: String) {
        val loaded = withContext(Dispatchers.IO) {
            val cached = BitmapStudioProcessor.copyUriToWorkingFile(ctx, uri)
            val bmp = if (cached != null) {
                BitmapStudioProcessor.decodeWorkingFile(cached, 1440)
            } else {
                BitmapStudioProcessor.decodeDownsampledUri(ctx, uri, 1440)
            }
            Triple(cached?.absolutePath, cached?.length() ?: 0L, bmp)
        }
        val bmp = loaded.third
        if (bmp != null) {
            workingFilePath = loaded.first
            baseBitmap = bmp
            baseRawBytes = if (loaded.second > 0L) loaded.second else bmp.allocationByteCount.toLong()
            rotationDegrees = 0
            selectedPresetName = PhotoFilterPreset.ORIGINAL.name
            cropPresetName = CropAspectPreset.FREE.name
            customRedactBoxes = emptyList()
            statusBanner = "$sourceLabel (${bmp.width}×${bmp.height}) ✓"
        } else {
            statusBanner = pick("تعذّر فتح الصورة المختارة. جرّب صورة أخرى (JPG/PNG/WebP/HEIC).", "Could not decode selected image.")
        }
    }

    // Restore working file after Activity recreation / picker return
    LaunchedEffect(workingFilePath) {
        val path = workingFilePath ?: return@LaunchedEffect
        val file = File(path)
        if (file.isFile) {
            val restored = withContext(Dispatchers.IO) { BitmapStudioProcessor.decodeWorkingFile(file, 1440) }
            if (restored != null) {
                baseBitmap = restored
                baseRawBytes = file.length().coerceAtLeast(1L)
            }
        }
    }

    LaunchedEffect(initialImageUri) {
        if (initialImageUri != null) {
            loadPickedUri(initialImageUri, pick("تم تحميل الصورة المشتركة", "Shared photo loaded"))
        }
    }

    val visualPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch { loadPickedUri(uri, pick("تم تحميل الصورة من المعرض", "Loaded photo")) }
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch { loadPickedUri(uri, pick("تم تحميل الصورة من الملفات", "Loaded image file")) }
        }
    }

    LaunchedEffect(baseBitmap, selectedPreset, rotationDegrees, jpegQuality, useTargetKb, targetKb, cropPreset, customRedactBoxes) {
        val result = withContext(Dispatchers.Default) {
            val start = System.nanoTime()
            val processed = BitmapStudioProcessor.applyPreset(
                source = baseBitmap,
                preset = selectedPreset,
                rotationDegrees = rotationDegrees,
                customRedactBoxes = customRedactBoxes,
                cropPreset = cropPreset
            )
            val (finalQ, jpeg) = if (useTargetKb) {
                var bestBytes = ByteArray(0)
                val (q, _) = ImageCompressorEngine.findBestQualityWithinLimit(targetKb * 1024) { candQ ->
                    val b = BitmapStudioProcessor.compressToJpegBytes(processed, candQ)
                    bestBytes = b
                    b.size
                }
                q to (if (bestBytes.isNotEmpty()) BitmapStudioProcessor.compressToJpegBytes(processed, q) else bestBytes)
            } else {
                jpegQuality to BitmapStudioProcessor.compressToJpegBytes(processed, jpegQuality)
            }
            val elapsed = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
            QuadStudioResult(processed, jpeg, finalQ, elapsed)
        }
        previewBitmap = result.bitmap
        compressedBytes = result.jpeg
        effectiveQuality = result.quality
        filterLatencyMs = result.elapsedMs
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
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = PrivaEmerald.copy(alpha = 0.16f)
            ) {
                Text(
                    text = "⚡ ${filterLatencyMs}ms • ${previewBitmap.width}×${previewBitmap.height}",
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaEmerald,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        Text(
            tr("استوديو الخصوصية للصور (طمس وضغط محلي)", "Privacy Photo & Blur Studio"),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            tr(
                "طمس البيانات الحساسة باللمس (Blur/Pixelate) + ضغط الحجم بالـ KB + حذف بيانات الموقع EXIF محلياً بالكامل بدون إنترنت أو AI.",
                "Local touch blur/pixelation, target-KB compression, and automatic EXIF metadata stripping — 100% offline."
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Source controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                onClick = {
                    visualPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            ) {
                Text(tr("🖼️ المعرض", "🖼️ Gallery"), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
            }
            FilledTonalButton(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                onClick = { documentPickerLauncher.launch(arrayOf("image/*")) }
            ) {
                Text(tr("📂 ملف صورة", "📂 Files"), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                onClick = {
                    rotationDegrees = (rotationDegrees + 90) % 360
                    customRedactBoxes = emptyList()
                }
            ) {
                Text(tr("↻ تدوير", "↻ Rotate"), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
            }
        }

        // Live preview + touch redaction overlay
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
        ) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .onSizeChanged { boxSize = it }
                        .then(
                            if (drawRedactMode) {
                                Modifier.pointerInput(boxSize, previewBitmap.width, previewBitmap.height) {
                                    detectDragGestures(
                                        onDragStart = { start ->
                                            dragStart = start
                                            dragEnd = start
                                        },
                                        onDragCancel = {
                                            dragStart = null
                                            dragEnd = null
                                        },
                                        onDragEnd = {
                                            val s = dragStart
                                            val e = dragEnd
                                            dragStart = null
                                            dragEnd = null
                                            if (s != null && e != null && boxSize.width > 0 && boxSize.height > 0 &&
                                                previewBitmap.width > 0 && previewBitmap.height > 0
                                            ) {
                                                val boxW = boxSize.width.toFloat()
                                                val boxH = boxSize.height.toFloat()
                                                val bmpW = previewBitmap.width.toFloat()
                                                val bmpH = previewBitmap.height.toFloat()
                                                val scale = min(boxW / bmpW, boxH / bmpH)
                                                val renderedW = bmpW * scale
                                                val renderedH = bmpH * scale
                                                val ox = (boxW - renderedW) / 2f
                                                val oy = (boxH - renderedH) / 2f
                                                val rect = NormalizedRect(
                                                    left = ((s.x - ox) / renderedW).coerceIn(0f, 1f),
                                                    top = ((s.y - oy) / renderedH).coerceIn(0f, 1f),
                                                    right = ((e.x - ox) / renderedW).coerceIn(0f, 1f),
                                                    bottom = ((e.y - oy) / renderedH).coerceIn(0f, 1f)
                                                ).normalized()
                                                customRedactBoxes = customRedactBoxes + rect
                                                statusBanner = pick(
                                                    "🕵️ تم طمس منطقة حساسة (${customRedactBoxes.size})",
                                                    "🕵️ Redacted zone (${customRedactBoxes.size})"
                                                )
                                            }
                                        }
                                    ) { change, dragAmount ->
                                        change.consume()
                                        dragEnd = (dragEnd ?: change.position) + dragAmount
                                    }
                                }
                            } else {
                                Modifier
                            }
                        )
                ) {
                    Image(
                        bitmap = previewBitmap.asImageBitmap(),
                        contentDescription = tr("معاينة الصورة", "Privacy photo preview"),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                    val s = dragStart
                    val e = dragEnd
                    if (drawRedactMode && s != null && e != null) {
                        val accentCyan = PrivaCyan
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val left = minOf(s.x, e.x)
                            val top = minOf(s.y, e.y)
                            val w = kotlin.math.abs(e.x - s.x).coerceAtLeast(8f)
                            val h = kotlin.math.abs(e.y - s.y).coerceAtLeast(8f)
                            drawRect(
                                color = accentCyan.copy(alpha = 0.25f),
                                topLeft = Offset(left, top),
                                size = Size(w, h)
                            )
                            drawRect(
                                color = accentCyan,
                                topLeft = Offset(left, top),
                                size = Size(w, h),
                                style = Stroke(width = 4f)
                            )
                        }
                    }
                }
                Text(
                    text = "${selectedPreset.label} • ${cropPreset.label} • EXIF محذوف | ${
                        PhotoStudioEngine.formatSizeComparison(baseRawBytes, compressedBytes.size.toLong())
                    }",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Touch-to-Redact & Crop Aspect Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = drawRedactMode,
                onClick = { drawRedactMode = !drawRedactMode },
                label = {
                    Text(
                        if (drawRedactMode) tr("✏️ اسحب على الصورة للطمس", "✏️ Drag photo to blur")
                        else tr("✏️ طمس باللمس (${customRedactBoxes.size})", "✏️ Touch Blur (${customRedactBoxes.size})")
                    )
                }
            )
            if (customRedactBoxes.isNotEmpty()) {
                AssistChip(
                    onClick = { customRedactBoxes = customRedactBoxes.dropLast(1) },
                    label = { Text(tr("↩ تراجع", "↩ Undo")) }
                )
                AssistChip(
                    onClick = { customRedactBoxes = emptyList() },
                    label = { Text(tr("🗑️ مسح الطمس", "🗑️ Clear")) }
                )
            }
            CropAspectPreset.entries.forEach { preset ->
                FilterChip(
                    selected = cropPreset == preset,
                    onClick = {
                        cropPresetName = preset.name
                        customRedactBoxes = emptyList()
                    },
                    label = { Text("✂️ ${preset.label}") }
                )
            }
        }

        // Local Filter Presets
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PhotoFilterPreset.entries.forEach { preset ->
                FilterChip(
                    selected = selectedPreset == preset,
                    onClick = { selectedPresetName = preset.name },
                    label = { Text(preset.label) }
                )
            }
        }

        // Compression + EXIF Stripping Card (merges Image Compressor cleanly into Privacy Photo Studio)
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        tr("ضغط لحد حجم مستهدف (Target KB) ومسح EXIF", "Target-KB Compression & EXIF Strip"),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = useTargetKb, onCheckedChange = { useTargetKb = it })
                }
                if (useTargetKb) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(tr("الحد الأقصى المستهدف:", "Target size limit:"), style = MaterialTheme.typography.labelMedium)
                        Text("$targetKb KB (Q=$effectiveQuality%)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = PrivaCyan)
                    }
                    Slider(
                        value = targetKb.toFloat(),
                        onValueChange = { targetKb = it.roundToInt().coerceIn(40, 1000) },
                        valueRange = 40f..1000f
                    )
                } else {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(tr("جودة الضغط (JPEG بدون EXIF):", "JPEG Quality (EXIF-stripped):"), style = MaterialTheme.typography.labelMedium)
                        Text("$jpegQuality%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = jpegQuality.toFloat(),
                        onValueChange = { jpegQuality = it.roundToInt().coerceIn(50, 95) },
                        valueRange = 50f..95f
                    )
                }
            }
        }

        // Save & Share (100% local privacy-safe export)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                modifier = Modifier.weight(1f),
                enabled = compressedBytes.isNotEmpty(),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                onClick = {
                    val bytes = compressedBytes
                    scope.launch {
                        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                        val savedUri = withContext(Dispatchers.IO) {
                            BitmapStudioProcessor.saveToGalleryMediaStore(ctx, bytes, "PrivaSafe_$stamp")
                        }
                        statusBanner = if (savedUri != null) {
                            pick("تم الحفظ في المعرض بدون EXIF ✓ (Pictures/PrivaGPT)", "Saved EXIF-free photo to Gallery ✓")
                        } else {
                            pick("تعذّر الحفظ في المعرض.", "Failed saving to MediaStore Gallery.")
                        }
                    }
                }
            ) {
                Text(tr("💾 حفظ في المعرض", "💾 Save to Gallery"), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                modifier = Modifier.weight(1f),
                enabled = compressedBytes.isNotEmpty(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                onClick = {
                    val bytes = compressedBytes
                    scope.launch {
                        val file = withContext(Dispatchers.IO) { BitmapStudioProcessor.writeTempJpeg(ctx, bytes) }
                        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "image/jpeg"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        ctx.startActivity(Intent.createChooser(share, pick("مشاركة صورة نظيفة", "Share Clean Image")))
                    }
                }
            ) {
                Text(tr("📤 مشاركة نظيفة", "📤 Share Clean"), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
            }
        }

        statusBanner?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                color = PrivaEmerald,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

private data class QuadStudioResult(
    val bitmap: android.graphics.Bitmap,
    val jpeg: ByteArray,
    val quality: Int,
    val elapsedMs: Long
)
