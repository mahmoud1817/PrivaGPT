package com.privagpt.mobile.features.photostudio

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.ai.common.AiStreamEvent
import com.privagpt.mobile.features.chat.ChatErrorFormatter
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaAmber
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun PhotoStudioScreen(
    onBack: () -> Unit,
    initialImageUri: Uri? = null
) {
    val ctx = LocalContext.current
    val container = remember { (ctx.applicationContext as PrivaGptApplication).container }
    val scope = rememberCoroutineScope()

    var baseBitmap by remember { mutableStateOf(BitmapStudioProcessor.createSampleStudioBitmap()) }
    var previewBitmap by remember { mutableStateOf(baseBitmap) }
    var selectedPreset by remember { mutableStateOf(PhotoFilterPreset.ORIGINAL) }
    var cropPreset by remember { mutableStateOf(CropAspectPreset.FREE) }
    var customRedactBoxes by remember { mutableStateOf<List<NormalizedRect>>(emptyList()) }
    var drawRedactMode by remember { mutableStateOf(false) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragEnd by remember { mutableStateOf<Offset?>(null) }
    var rotationDegrees by remember { mutableIntStateOf(0) }
    var jpegQuality by remember { mutableIntStateOf(82) }
    var baseRawBytes by remember { mutableLongStateOf((baseBitmap.allocationByteCount).toLong()) }
    var compressedBytes by remember { mutableStateOf(ByteArray(0)) }
    var filterLatencyMs by remember { mutableLongStateOf(0L) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var visionAnswer by remember { mutableStateOf("") }
    var isAskingVision by remember { mutableStateOf(false) }
    var errorBanner by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(initialImageUri) {
        if (initialImageUri != null) {
            val loaded = withContext(Dispatchers.IO) {
                BitmapStudioProcessor.decodeDownsampledUri(ctx, initialImageUri, 1280)
            }
            if (loaded != null) {
                baseBitmap = loaded
                baseRawBytes = loaded.allocationByteCount.toLong()
                rotationDegrees = 0
                selectedPreset = PhotoFilterPreset.ORIGINAL
                cropPreset = CropAspectPreset.FREE
                customRedactBoxes = emptyList()
                visionAnswer = ""
                errorBanner = null
                statusBanner = "Shared image loaded (${loaded.width}×${loaded.height}) ✓"
            }
        }
    }

    val pickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val loaded = withContext(Dispatchers.IO) {
                    BitmapStudioProcessor.decodeDownsampledUri(ctx, uri, 1280)
                }
                if (loaded != null) {
                    baseBitmap = loaded
                    baseRawBytes = loaded.allocationByteCount.toLong()
                    rotationDegrees = 0
                    selectedPreset = PhotoFilterPreset.ORIGINAL
                    cropPreset = CropAspectPreset.FREE
                    customRedactBoxes = emptyList()
                    visionAnswer = ""
                    errorBanner = null
                    statusBanner = "Loaded photo (${loaded.width}×${loaded.height})"
                } else {
                    statusBanner = "Could not decode selected image."
                }
            }
        }
    }

    LaunchedEffect(baseBitmap, selectedPreset, rotationDegrees, jpegQuality, cropPreset, customRedactBoxes) {
        val result = withContext(Dispatchers.Default) {
            val start = System.nanoTime()
            val processed = BitmapStudioProcessor.applyPreset(
                source = baseBitmap,
                preset = selectedPreset,
                rotationDegrees = rotationDegrees,
                customRedactBoxes = customRedactBoxes,
                cropPreset = cropPreset
            )
            val jpeg = BitmapStudioProcessor.compressToJpegBytes(processed, jpegQuality)
            val elapsed = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
            Triple(processed, jpeg, elapsed)
        }
        previewBitmap = result.first
        compressedBytes = result.second
        filterLatencyMs = result.third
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

        Text("AI Photo Studio & Doc Scanner", style = MaterialTheme.typography.titleLarge)

        // Source controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                onClick = { pickerLauncher.launch("image/*") }
            ) {
                Text("🖼️ Pick Photo", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
            }
            FilledTonalButton(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                onClick = {
                    val sample = BitmapStudioProcessor.createSampleStudioBitmap()
                    baseBitmap = sample
                    baseRawBytes = sample.allocationByteCount.toLong()
                    rotationDegrees = 0
                    selectedPreset = PhotoFilterPreset.ORIGINAL
                    cropPreset = CropAspectPreset.FREE
                    customRedactBoxes = emptyList()
                    visionAnswer = ""; errorBanner = null
                    statusBanner = "Loaded sample card (${sample.width}×${sample.height})"
                }
            ) {
                Text("🎨 Sample Card", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                onClick = {
                    rotationDegrees = (rotationDegrees + 90) % 360
                    customRedactBoxes = emptyList()
                }
            ) {
                Text("↻ Rotate", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
            }
        }

        // Live 60fps Image Preview + Touch-to-Redact Gesture Surface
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
                                                statusBanner = "🕵️ Redacted custom zone (${customRedactBoxes.size} boxes)"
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
                        contentDescription = "Photo Studio Preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                    val s = dragStart
                    val e = dragEnd
                    if (drawRedactMode && s != null && e != null) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val left = minOf(s.x, e.x)
                            val top = minOf(s.y, e.y)
                            val w = kotlin.math.abs(e.x - s.x).coerceAtLeast(8f)
                            val h = kotlin.math.abs(e.y - s.y).coerceAtLeast(8f)
                            drawRect(
                                color = PrivaCyan.copy(alpha = 0.25f),
                                topLeft = Offset(left, top),
                                size = Size(w, h)
                            )
                            drawRect(
                                color = PrivaCyan,
                                topLeft = Offset(left, top),
                                size = Size(w, h),
                                style = Stroke(width = 4f)
                            )
                        }
                    }
                }
                Text(
                    text = "${selectedPreset.label} • Crop ${cropPreset.label} | ${
                        PhotoStudioEngine.formatSizeComparison(baseRawBytes, compressedBytes.size.toLong())
                    }",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Interactive Touch-to-Redact & Crop Aspect Controls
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
                        if (drawRedactMode) "✏️ Drawing ON (Drag Photo)" else "✏️ Touch Redact (${customRedactBoxes.size})"
                    )
                }
            )
            if (customRedactBoxes.isNotEmpty()) {
                AssistChip(
                    onClick = { customRedactBoxes = customRedactBoxes.dropLast(1) },
                    label = { Text("↩ Undo Box") }
                )
                AssistChip(
                    onClick = { customRedactBoxes = emptyList() },
                    label = { Text("🗑️ Clear Boxes") }
                )
            }
            CropAspectPreset.entries.forEach { preset ->
                FilterChip(
                    selected = cropPreset == preset,
                    onClick = {
                        cropPreset = preset
                        customRedactBoxes = emptyList()
                    },
                    label = { Text("✂️ ${preset.label}") }
                )
            }
        }

        // Filter Preset Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PhotoFilterPreset.entries.forEach { preset ->
                FilterChip(
                    selected = selectedPreset == preset,
                    onClick = { selectedPreset = preset },
                    label = { Text(preset.label) }
                )
            }
        }

        // JPEG Compression Quality Slider
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Smart JPEG Compression Quality", style = MaterialTheme.typography.labelMedium)
                    Text("$jpegQuality%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = jpegQuality.toFloat(),
                    onValueChange = { jpegQuality = it.roundToInt().coerceIn(50, 95) },
                    valueRange = 50f..95f
                )
            }
        }

        // Save, Share, Ask Vision AI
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
                            BitmapStudioProcessor.saveToGalleryMediaStore(ctx, bytes, "PrivaGPT_$stamp")
                        }
                        statusBanner = if (savedUri != null) {
                            "Saved to Gallery ✓ (Pictures/PrivaGPT)"
                        } else {
                            "Failed saving to MediaStore Gallery"
                        }
                    }
                }
            ) {
                Text("💾 Save to Gallery", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
            }
            OutlinedButton(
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
                        ctx.startActivity(Intent.createChooser(share, "Share Image"))
                    }
                }
            ) {
                Text("📤 Share", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
            }
            FilledTonalButton(
                modifier = Modifier.weight(1f),
                enabled = compressedBytes.isNotEmpty() && !isAskingVision,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                onClick = {
                    val bytes = compressedBytes
                    isAskingVision = true
                    visionAnswer = ""
                    errorBanner = null
                    scope.launch {
                        val tempJpeg = withContext(Dispatchers.IO) { BitmapStudioProcessor.writeTempJpeg(ctx, bytes) }
                        val sb = StringBuilder()
                        var streamErr: String? = null
                        container.cloudClient.streamChat(
                            baseUrl = container.keyStore.apiBaseUrl,
                            apiKey = container.keyStore.apiKey,
                            model = container.keyStore.apiModel,
                            systemPrompt = "You are a concise multimodal assistant. Inspect the image and summarize visible text, numbers, and key details cleanly.",
                            userPrompt = "Describe what is in this image and extract any key text or figures.",
                            imageJpegFile = tempJpeg
                        ).collect { ev ->
                            when (ev) {
                                is AiStreamEvent.Token -> {
                                    sb.append(ev.delta)
                                    visionAnswer = sb.toString()
                                }
                                is AiStreamEvent.Completed -> if (ev.fullText.isNotBlank()) {
                                    sb.clear(); sb.append(ev.fullText); visionAnswer = sb.toString().trim()
                                }
                                is AiStreamEvent.Error -> streamErr = ev.message
                                is AiStreamEvent.ToolCallsDetected -> Unit
                            }
                        }
                        isAskingVision = false
                        val err = streamErr
                        if (err != null && visionAnswer.isBlank()) {
                            errorBanner = ChatErrorFormatter.formatProviderError(
                                rawError = err,
                                mode = container.keyStore.activeAiMode,
                                baseUrl = container.keyStore.apiBaseUrl,
                                model = container.keyStore.apiModel
                            )
                        }
                    }
                }
            ) {
                Text("🔍 Ask Vision AI", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
            }
        }

        if (isAskingVision) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        statusBanner?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = PrivaEmerald)
        }
        errorBanner?.let { err ->
            Surface(shape = RoundedCornerShape(10.dp), color = PrivaAmber.copy(alpha = 0.14f)) {
                Text(err, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
            }
        }
        if (visionAnswer.isNotBlank()) {
            Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("🔍 Vision AI Analysis", style = MaterialTheme.typography.labelSmall)
                    Text(visionAnswer, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
                }
            }
        }
    }
}
