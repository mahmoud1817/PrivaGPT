package com.privagpt.mobile.features.screentranslate

import com.privagpt.mobile.ai.common.ModelRole

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.ai.common.AiStreamEvent
import com.privagpt.mobile.core.LanguageCatalog
import com.privagpt.mobile.features.chat.ChatErrorFormatter
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaAmber
import com.privagpt.mobile.ui.theme.PrivaCrimson
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import com.privagpt.mobile.ui.theme.tr
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ScreenTranslateScreen(
    onBack: () -> Unit,
    onOpenFilesTab: (() -> Unit)? = null
) {
    val ctx = LocalContext.current
    val container = remember { (ctx.applicationContext as PrivaGptApplication).container }
    val scope = rememberCoroutineScope()
    val overlayRunning by ScreenTranslateOverlayService.isRunning.collectAsState()
    val accessibilityConnected by PrivaAccessibilityService.isConnected.collectAsState()

    var targetLang by remember {
        mutableStateOf(container.keyStore.targetSubtitleLanguage.ifBlank { "Arabic" })
    }
    var showDemo by remember { mutableStateOf(false) }
    var aiOverrideBlocks by remember { mutableStateOf<List<TranslatedScreenBlock>?>(null) }
    var batchJob by remember { mutableStateOf<Job?>(null) }
    var isBatchTranslating by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var errorBanner by remember { mutableStateOf<String?>(null) }
    var savedOnce by remember { mutableStateOf(false) }

    // This page owns only synthetic demo text. External capture is action-scoped
    // in the floating translator and never imported into this page.
    val displayResult = remember(showDemo, targetLang, aiOverrideBlocks) {
        if (!showDemo) null else {
            val demo = ScreenTranslatorEngine.buildDemoForeignSnapshot()
            val instant = ScreenTranslatorEngine.translateSnapshotInstant(demo, targetLang)
            aiOverrideBlocks?.let { instant.copy(blocks = it) } ?: instant
        }
    }

    fun resetDemoResult() {
        batchJob?.cancel()
        batchJob = null
        isBatchTranslating = false
        aiOverrideBlocks = null
        savedOnce = false
        errorBanner = null
        statusBanner = null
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
            if (displayResult != null) Surface(
                shape = RoundedCornerShape(999.dp),
                color = PrivaEmerald.copy(alpha = 0.16f)
            ) {
                Text(
                    text = "⚡ ${displayResult.elapsedMs}ms • ${displayResult.blocks.size} blocks",
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaEmerald,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        Text(tr("ترجمة الشاشة", "Screen translation"), style = MaterialTheme.typography.titleLarge)

        Button(
            modifier = Modifier.fillMaxWidth(),
            colors = if (overlayRunning) {
                ButtonDefaults.buttonColors(containerColor = PrivaCrimson, contentColor = com.privagpt.mobile.ui.theme.onAccentColor(PrivaCrimson))
            } else {
                ButtonDefaults.buttonColors()
            },
            onClick = {
                if (overlayRunning) {
                    ScreenTranslateOverlayService.stop(ctx)
                } else if (!Settings.canDrawOverlays(ctx)) {
                    ctx.startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                    )
                } else {
                    ScreenTranslateOverlayService.start(ctx)
                    statusBanner = "Floating 🌍 Translate bubble active over other apps ✓"
                }
            }
        ) {
            Text(
                text = if (overlayRunning) {
                    "⏹ إيقاف زر الترجمة العائم"
                } else {
                    "🌍 تشغيل زر الترجمة العائم فوق التطبيقات"
                },
                maxLines = 1
            )
        }

        if (!accessibilityConnected) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = PrivaAmber.copy(alpha = 0.14f))
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "🔓 حل مشكلة الصلاحيات المقيدة (Android 13–17 / Honor MagicOS)",
                        style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                        fontWeight = FontWeight.Bold,
                        color = PrivaAmber
                    )
                    Text(
                        text = "إذا كان خيار إمكانية الوصول مخفيًا أو مقيّدًا، فافتح «1️⃣ معلومات التطبيق» ← اضغط (⋮) أعلى الشاشة ← اختر «السماح بالإعدادات المقيّدة (Allow restricted settings)» ثم افتح «2️⃣ إمكانية الوصول». يمكنك أيضًا استخدام الزر العائم لاستخراج النص من لقطة الشاشة دون إذن إمكانية الوصول.",
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            onClick = {
                                ctx.startActivity(
                                    Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:${ctx.packageName}")
                                    )
                                )
                            }
                        ) {
                            Text("1️⃣ معلومات التطبيق", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            onClick = {
                                ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                            }
                        ) {
                            Text("2️⃣ Accessibility", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        // Zero-latency language switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LanguageCatalog.options.forEach { opt ->
                FilterChip(
                    selected = targetLang.equals(opt.name, ignoreCase = true),
                    onClick = {
                        targetLang = opt.name
                        container.keyStore.targetSubtitleLanguage = opt.name
                        resetDemoResult()
                    },
                    label = { Text("${opt.name} (${opt.code.uppercase()})") }
                )
            }
        }

        Text(
            text = tr(
                "لترجمة محتوى تطبيق آخر، افتحه واضغط على زر الترجمة العائم فيه. لا تعرض هذه الصفحة محتوى التطبيقات الأخرى.",
                "To translate another app, open it and use the floating Translate button there. This page never shows other apps’ content."
            ),
            style = MaterialTheme.typography.bodySmall
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                resetDemoResult()
                showDemo = true
            }) {
                Text(tr("جرّب بمثال", "Try a demo"))
            }
            if (showDemo) {
                OutlinedButton(onClick = {
                    resetDemoResult()
                    showDemo = false
                }) {
                    Text(tr("امسح المثال", "Clear demo"))
                }
            }
        }

        if (displayResult == null && statusBanner != null) {
            Text(statusBanner.orEmpty(), style = MaterialTheme.typography.labelSmall, color = PrivaEmerald)
        }
        if (displayResult == null) return@Column

        // Smart Currency & Unit Conversions Strip
        if (displayResult.inlineConversions.isNotEmpty()) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = PrivaCyan.copy(alpha = 0.12f))
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "💱 Smart Currency & Unit Conversions",
                        style = MaterialTheme.typography.titleSmall,
                        color = PrivaCyan
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        displayResult.inlineConversions.forEach { hint ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Text(
                                    text = hint,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Batch AI + Export row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                modifier = Modifier.weight(1f),
                enabled = displayResult.blocks.isNotEmpty() && !isBatchTranslating,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                onClick = {
                    val originals = displayResult.blocks.map { it.original }
                    val prompt = ScreenTranslatorEngine.buildBatchAiPrompt(originals, targetLang)
                    isBatchTranslating = true
                    errorBanner = null
                    statusBanner = "Translating ${originals.size} blocks via AI..."
                    batchJob = scope.launch {
                        val profile = container.refreshHardwareProfile()
                        val sb = StringBuilder()
                        var streamErr: String? = null
                        container.orchestrator.runPrompt(
                            userPrompt = prompt,
                            profile = profile,
                            screenSnapshot = null,
                            includeRag = false,
                            includeTools = false,
                            modelRole = ModelRole.TRANSLATION
                        ).collect { ev ->
                            when (ev) {
                                is AiStreamEvent.Token -> sb.append(ev.delta)
                                is AiStreamEvent.Completed -> if (ev.fullText.isNotBlank()) {
                                    sb.clear()
                                    sb.append(ev.fullText)
                                }
                                is AiStreamEvent.Error -> streamErr = ev.message
                                is AiStreamEvent.ToolCallsDetected -> Unit
                            }
                        }
                        isBatchTranslating = false
                        val capturedErr = streamErr
                        val raw = sb.toString().trim()
                        if (capturedErr != null && raw.isBlank()) {
                            errorBanner = ChatErrorFormatter.formatProviderError(
                                rawError = capturedErr,
                                mode = container.keyStore.activeAiMode,
                                baseUrl = container.keyStore.apiBaseUrl,
                                model = container.keyStore.apiModel
                            )
                            statusBanner = "Offline instant translations remain ready below"
                        } else if (raw.isNotBlank()) {
                            aiOverrideBlocks = ScreenTranslatorEngine.parseBatchAiResponse(raw, originals)
                            statusBanner = "Full AI Batch Translation complete ✓"
                        }
                    }
                }
            ) {
                Text("✨ Full AI Batch", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                enabled = displayResult.blocks.isNotEmpty(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                onClick = {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val md = ScreenTranslatorEngine.formatMarkdownExport(displayResult)
                    cm.setPrimaryClip(ClipData.newPlainText("Screen Translation", md))
                    statusBanner = "Copied All ✓"
                }
            ) {
                Text("Copy All", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
            }
            Button(
                enabled = displayResult.blocks.isNotEmpty(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                onClick = {
                    scope.launch {
                        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
                        val md = ScreenTranslatorEngine.formatMarkdownExport(displayResult)
                        container.ragStore.indexDocument(
                            title = "Screen Translate ${displayResult.appPackage} $stamp".take(64),
                            sourceUri = "screentranslate://$stamp",
                            content = md
                        )
                        savedOnce = true
                        statusBanner = "Saved to Files ✓"
                    }
                }
            ) {
                Text(if (savedOnce) "Saved ✓" else "Save to Files", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
            }
        }

        if (isBatchTranslating) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        statusBanner?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = PrivaEmerald)
        }
        if (savedOnce && onOpenFilesTab != null) {
            FilledTonalButton(modifier = Modifier.fillMaxWidth(), onClick = onOpenFilesTab) {
                Text("📂 Open Files (ملفاتي)")
            }
        }
        errorBanner?.let { err ->
            Surface(shape = RoundedCornerShape(10.dp), color = PrivaAmber.copy(alpha = 0.14f)) {
                Text(err, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
            }
        }

        // Bilingual blocks
        Text(
            tr("مثال تجريبي", "Demo example") + " → ${displayResult.targetLanguage}",
            style = MaterialTheme.typography.titleSmall
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            displayResult.blocks.forEach { block ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f))
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "${block.index}. ${block.original}",
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = block.translated,
                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        block.unitHint?.let { hint ->
                            Spacer(Modifier.height(2.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = PrivaCyan.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = "💱 $hint",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PrivaCyan,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
