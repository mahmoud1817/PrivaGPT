package com.privagpt.mobile.features.livesub

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.core.LanguageCatalog
import com.privagpt.mobile.ui.PrivaViewModel
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.AppLocale
import com.privagpt.mobile.ui.theme.PrivaCrimson
import com.privagpt.mobile.ui.theme.PrivaEmerald
import com.privagpt.mobile.ui.theme.isArabicUi
import com.privagpt.mobile.ui.theme.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Focused Whisper SRT Studio: offline whisper.cpp transcription for audio/video files
 * with clean SRT export and optional SRT translation via Local LLM or configured API.
 */
@Composable
fun LiveSubtitleStudioScreen(
    onBack: () -> Unit,
    onOpenFilesTab: (() -> Unit)? = null
) {
    val ctx = LocalContext.current
    val container = remember { (ctx.applicationContext as PrivaGptApplication).container }
    val vm: PrivaViewModel = viewModel()
    val config by vm.engineConfig.collectAsState()
    val runtime by vm.localRuntimeState.collectAsState()
    val whisperLoading by container.speechToTextEngine.isLoadingModel.collectAsState()
    val whisperError by container.speechToTextEngine.lastError.collectAsState()

    val isAr = isArabicUi()
    fun pick(ar: String, en: String) = if (isAr) ar else en
    var selectedLang by remember {
        mutableStateOf(container.keyStore.targetSubtitleLanguage.ifBlank { "Arabic" })
    }
    var sourceCode by remember { mutableStateOf<String?>(null) }
    var translate by remember { mutableStateOf(true) }
    var translationBackend by remember { mutableStateOf(SubtitleBackend.LOCAL) }
    var fileStatus by remember { mutableStateOf(pick("اختر ملف فيديو أو صوت لتوليد ترجمة SRT محلياً بـ Whisper.", "Choose a video or audio file to generate SRT locally with Whisper.")) }
    var errorDetail by remember { mutableStateOf<String?>(null) }
    var fileResult by remember { mutableStateOf<SubtitleFileResult?>(null) }
    var fileJob by remember { mutableStateOf<Job?>(null) }
    var savedToFiles by remember { mutableStateOf(false) }
    val fileScope = rememberCoroutineScope()

    val options = MediaSubtitleOptions(
        backend = SubtitleBackend.LOCAL,
        sourceCode = sourceCode,
        targetLanguage = selectedLang.takeIf { translate },
        translationBackend = translationBackend
    )

    val readiness = remember(config, runtime.discoveredModels, translate, translationBackend) {
        liveSubtitleModelSetup(
            config = config,
            discovered = runtime.discoveredModels,
            backend = SubtitleBackend.LOCAL,
            translate = translate,
            translationBackend = translationBackend
        )
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/x-subrip")
    ) { uri ->
        val result = fileResult
        if (uri != null && result != null) fileScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    ctx.contentResolver.openOutputStream(uri, "w")?.bufferedWriter(Charsets.UTF_8)?.use {
                        it.write(TimedSrt.render(result.cues))
                    } ?: error("تعذّر فتح ملف التصدير.")
                }
                fileStatus = pick("تم حفظ ملف SRT بنجاح ✓", "SRT file exported successfully ✓")
                errorDetail = null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                errorDetail = pick("تعذّر حفظ ملف SRT: ${e.message.orEmpty()}", "Could not save SRT file: ${e.message.orEmpty()}")
            }
        }
    }

    val mediaLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && fileJob?.isActive != true) {
            fileResult = null
            savedToFiles = false
            errorDetail = null
            fileStatus = pick("جارٍ فك الصوت وتحويله إلى 16kHz Mono PCM…", "Decoding audio to 16kHz Mono PCM…")
            fileJob = fileScope.launch {
                try {
                    val result = SubtitleFileEngine.generate(
                        context = ctx,
                        container = container,
                        input = uri,
                        options = options,
                        segmentSeconds = 12
                    ) { msg ->
                        withContext(Dispatchers.Main) { fileStatus = msg }
                    }
                    fileResult = result
                    fileStatus = buildString {
                        append(pick("تم توليد SRT بنجاح: ${result.cues.size} مقطع ✓", "SRT ready: ${result.cues.size} cues ✓"))
                        if (result.failedTranslations > 0) {
                            append(pick(" (${result.failedTranslations} مقطع بدون ترجمة)", " (${result.failedTranslations} untranslated)"))
                        }
                        if (result.unrecognizedChunks > 0) {
                            append(pick(" • مقاطع صامتة/غير واضحة: ${result.unrecognizedChunks}", " • silent/unclear chunks: ${result.unrecognizedChunks}"))
                        }
                    }
                    errorDetail = result.lastTranslationError?.let {
                        pick("ملاحظة الترجمة: $it", "Translation notice: $it")
                    }
                } catch (cancelled: CancellationException) {
                    fileStatus = pick("تم إلغاء التفريغ.", "Transcription cancelled.")
                    throw cancelled
                } catch (err: Throwable) {
                    errorDetail = err.message?.take(220)
                        ?: pick("حدث خطأ غير متوقع أثناء تشغيل Whisper.", "Unexpected error while running Whisper.")
                    fileStatus = pick("لم يكتمل توليد ملف SRT.", "SRT generation did not complete.")
                } finally {
                    fileJob = null
                }
            }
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
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = PrivaEmerald.copy(alpha = 0.16f)
            ) {
                Text(
                    text = tr("Whisper محلي · SRT", "Offline Whisper · SRT"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = PrivaEmerald,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        Text(
            tr("استوديو ترجمة الملفات (Whisper SRT Studio)", "Whisper SRT Studio"),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            tr(
                "تفريغ صوت وفيديو محلياً 100% باستخدام whisper.cpp وتصدير ملف SRT نظيف مع خيار الترجمة عبر المحرك المحلي أو API.",
                "100% on-device whisper.cpp audio/video transcription with clean SRT export and optional Local or API translation."
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("إعدادات التفريغ وترجمة SRT", "Transcription & SRT translation settings"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

                Text(tr("لغة الصوت الأصلي", "Audio source language"), style = MaterialTheme.typography.labelLarge)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        null to tr("تلقائي (Auto)", "Auto"),
                        "en" to tr("إنجليزي", "English"),
                        "ar" to tr("عربي", "Arabic"),
                        "ja" to tr("ياباني", "Japanese"),
                        "fr" to tr("فرنسي", "French")
                    ).forEach { (code, label) ->
                        FilterChip(selected = sourceCode == code, onClick = { sourceCode = code }, label = { Text(label) })
                    }
                }

                Text(tr("ترجمة ملف الـ SRT الناتج", "SRT translation engine"), style = MaterialTheme.typography.labelLarge)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !translate,
                        onClick = { translate = false },
                        label = { Text(tr("تفريغ SRT فقط", "Transcribe only")) }
                    )
                    FilterChip(
                        selected = translate && translationBackend == SubtitleBackend.LOCAL,
                        onClick = {
                            translate = true
                            translationBackend = SubtitleBackend.LOCAL
                        },
                        label = { Text(tr("ترجمة محلياً (Local)", "Translate Local")) }
                    )
                    FilterChip(
                        selected = translate && translationBackend == SubtitleBackend.API,
                        onClick = {
                            translate = true
                            translationBackend = SubtitleBackend.API
                        },
                        label = { Text(tr("ترجمة عبر API", "Translate via API")) }
                    )
                }

                if (translate) {
                    Text(tr("ترجم إلى", "Translate to"), style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LanguageCatalog.options.forEach { opt ->
                            FilterChip(
                                selected = selectedLang.equals(opt.name, ignoreCase = true),
                                onClick = {
                                    selectedLang = opt.name
                                    container.keyStore.targetSubtitleLanguage = opt.name
                                },
                                label = { Text("${opt.name} (${opt.code.uppercase()})") }
                            )
                        }
                    }
                }
            }
        }

        LiveSubtitleModelCard(
            vm = vm,
            setup = readiness,
            backend = SubtitleBackend.LOCAL,
            translate = translate,
            busy = fileJob != null,
            translationBackend = translationBackend
        )

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("توليد ملف SRT من فيديو أو صوت", "Generate SRT from video or audio"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    tr("يدعم MP4 / MKV / MP3 / M4A / WAV / OGG حتى ساعة واحدة، ويحوّل الصوت تلقائياً إلى 16kHz Mono PCM لـ Whisper.", "Supports MP4 / MKV / MP3 / M4A / WAV / OGG up to 1 hour, automatically resampled to 16kHz Mono PCM for Whisper."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(fileStatus, style = MaterialTheme.typography.bodySmall, color = PrivaEmerald, fontWeight = FontWeight.SemiBold)

                val visibleErr = errorDetail ?: whisperError
                if (!visibleErr.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = PrivaCrimson.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = visibleErr,
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                            color = PrivaCrimson,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (fileJob != null || whisperLoading) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (fileJob != null) {
                        OutlinedButton(onClick = { fileJob?.cancel() }) {
                            Text(tr("إلغاء التفريغ", "Cancel"))
                        }
                    }
                } else {
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { mediaLauncher.launch(arrayOf("video/*", "audio/*")) },
                        enabled = readiness.ready
                    ) {
                        Text(tr("🎬 اختيار فيديو أو ملف صوت للتفريغ بـ Whisper", "🎬 Choose Video or Audio for Whisper SRT"))
                    }
                    if (!readiness.ready) {
                        Text(
                            tr("أكمل اختيار نموذج Whisper (.bin) ومحرك الترجمة من البطاقة أعلاه للبدء.", "Select your local Whisper (.bin) model and translation engine above to start."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                fileResult?.let { result ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            modifier = Modifier.weight(1f),
                            onClick = { exportLauncher.launch("PrivaGPT-subtitles.srt") }
                        ) {
                            Text(tr("💾 تصدير SRT", "💾 Export SRT"))
                        }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            enabled = !savedToFiles,
                            onClick = {
                                fileScope.launch {
                                    runCatching {
                                        container.ragStore.indexDocument(
                                            title = "Whisper SRT (${result.cues.size} cues)",
                                            sourceUri = "whisper-srt://${UUID.randomUUID()}",
                                            content = TimedSrt.render(result.cues)
                                        )
                                        savedToFiles = true
                                        fileStatus = pick("تم حفظ التفريغ في «ملفاتي» ✓", "Saved transcript to My Files ✓")
                                    }.onFailure { err ->
                                        errorDetail = pick("تعذّر الحفظ في ملفاتي: ${err.message}", "Failed saving to My Files: ${err.message}")
                                    }
                                }
                            }
                        ) {
                            Text(if (savedToFiles) tr("✓ في ملفاتي", "✓ Saved") else tr("📁 حفظ في ملفاتي", "📁 Save to Files"))
                        }
                    }

                    val previewSrt = remember(result) { TimedSrt.render(result.cues).take(2200) }
                    if (previewSrt.isNotBlank()) {
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        ) {
                            Text(
                                text = previewSrt,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    textDirection = TextDirection.Content
                                ),
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    if (savedToFiles && onOpenFilesTab != null) {
                        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = onOpenFilesTab) {
                            Text(tr("📂 فتح «ملفاتي» للبحث في التفريغ", "📂 Open My Files"))
                        }
                    }
                }
            }
        }
    }
}
