package com.privagpt.mobile.features.livesub

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import com.privagpt.mobile.ui.PrivaViewModel
import com.privagpt.mobile.ui.theme.tr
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
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.core.LanguageCatalog
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaCrimson
import com.privagpt.mobile.ui.theme.PrivaEmerald
import com.privagpt.mobile.ui.theme.PrivaIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LiveSubtitleStudioScreen(
    onBack: () -> Unit,
    onOpenFilesTab: (() -> Unit)? = null
) {
    val ctx = LocalContext.current
    val container = remember { (ctx.applicationContext as PrivaGptApplication).container }
    val isRunning by LiveSubtitleService.isRunning.collectAsState()
    val segmentCount by LiveSubtitleService.segmentCount.collectAsState()
    val lastStatus by LiveSubtitleService.lastStatus.collectAsState()
    val micTiming by LiveSubtitleService.lastMicTiming.collectAsState()

    var selectedLang by remember {
        mutableStateOf(container.keyStore.targetSubtitleLanguage.ifBlank { "Arabic" })
    }
    var sourceCode by remember { mutableStateOf<String?>(null) }
    var backend by remember { mutableStateOf(SubtitleBackend.LOCAL) }
    var translate by remember { mutableStateOf(true) }
    var fileStatus by remember { mutableStateOf("اختار فيديو أو ملف صوت") }
    var fileResult by remember { mutableStateOf<SubtitleFileResult?>(null) }
    var fileJob by remember { mutableStateOf<Job?>(null) }
    val fileScope = rememberCoroutineScope()
    val options = MediaSubtitleOptions(backend, sourceCode, selectedLang.takeIf { translate })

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
                fileStatus = "اتحفظ ملف SRT."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                fileStatus = "تعذّر حفظ ملف SRT. جرّب مسارًا آخر."
            }
        }
    }
    val mediaLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && fileJob?.isActive != true) {
            fileResult = null
            fileStatus = "جاري تجهيز الصوت…"
            fileJob = fileScope.launch {
                try {
                    val result = SubtitleFileEngine.generate(ctx, container, uri, options) { msg ->
                        withContext(Dispatchers.Main) { fileStatus = msg }
                    }
                    fileResult = result
                    fileStatus = buildString {
                        append("جاهز: ${result.cues.size} مقطع.")
                        if (result.failedTranslations > 0) append(" ${result.failedTranslations} مقطع بالنص الأصلي فقط.")
                        if (result.unrecognizedChunks > 0) append(" عدد المقاطع التي تعذّر التعرّف فيها إلى الكلام: ${result.unrecognizedChunks}.")
                    }
                } catch (cancelled: CancellationException) {
                    fileStatus = "اتلغى التفريغ."
                    throw cancelled
                } catch (err: Exception) {
                    fileStatus = "لم يكتمل التفريغ: ${err.message?.take(120) ?: "الملف غير مدعوم أو حدث خطأ في النموذج."}"
                } finally {
                    fileJob = null
                }
            }
        }
    }
    val vm: PrivaViewModel = viewModel()
    val config by vm.engineConfig.collectAsState()
    val runtime by vm.localRuntimeState.collectAsState()
    val readiness = remember(config, runtime.discoveredModels, backend, translate) {
        liveSubtitleModelSetup(config, runtime.discoveredModels, backend, translate)
    }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val micGranted = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val action = pendingAction
        pendingAction = null
        if (micGranted) action?.invoke()
    }

    fun ensureOverlay(onGranted: () -> Unit) {
        if (!Settings.canDrawOverlays(ctx)) {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
            )
            return
        }
        onGranted()
    }

    fun ensureOverlayAndMic(onGranted: () -> Unit) {
        if (!readiness.ready) return
        ensureOverlay {
            val hasMic = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (hasMic) {
                onGranted()
            } else {
                pendingAction = onGranted
                val perms = buildList {
                    add(Manifest.permission.RECORD_AUDIO)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }.toTypedArray()
                micPermLauncher.launch(perms)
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
                color = if (isRunning) PrivaEmerald.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = if (isRunning) "LIVE • $segmentCount segments" else "Idle",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isRunning) PrivaEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        Text(tr("الترجمة الحية وملفات الترجمة", "Live subtitles and subtitle files"), style = MaterialTheme.typography.titleLarge)
        Text(
            text = "Status: $lastStatus",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary
        )

        micTiming?.let { sample ->
            val o = sample.original
            val captionStats = tr(
                "آخر تفريغ للميكروفون: نحو ${o.originalVisibleMs} مللي ثانية (تقسيم ${o.segmentWaitMs}، انتظار ${o.queueWaitMs}، تفريغ ${o.asrWorkMs}). تم تجاوز ${sample.droppedPcmSegments} من مقاطع الصوت عند التراكم.",
                "Last mic transcript: about ${o.originalVisibleMs} ms (segmentation ${o.segmentWaitMs}, queue ${o.queueWaitMs}, transcription ${o.asrWorkMs}). ${sample.droppedPcmSegments} audio segments skipped under load."
            )
            val translationStats = sample.lastTranslation?.let { timing -> tr(
                " آخر ترجمة مكتملة: نحو ${timing.totalMs} مللي ثانية من نهاية الكلام (معالجة ${timing.workMs}).",
                " Last completed translation: about ${timing.totalMs} ms after speech end (${timing.workMs} processing)."
            ) }.orEmpty()
            Text(captionStats + translationStats, style = MaterialTheme.typography.bodySmall)
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("إعدادات التفريغ والترجمة", "Transcription and translation settings"), style = MaterialTheme.typography.titleSmall)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(backend == SubtitleBackend.LOCAL, { backend = SubtitleBackend.LOCAL }, { Text(tr("على الجهاز", "On this device")) })
                    FilterChip(backend == SubtitleBackend.API, { backend = SubtitleBackend.API }, { Text(tr("عبر الإنترنت", "Online provider")) })
                    FilterChip(translate, { translate = !translate }, { Text(if (translate) tr("تفريغ وترجمة", "Transcribe and translate") else tr("تفريغ فقط", "Transcribe only")) })
                }
                Text(
                    if (backend == SubtitleBackend.LOCAL) "يبقى الصوت على جهازك. اختر نموذجًا للصوت، واختر نموذجًا نصيًا منفصلًا إذا أردت الترجمة."
                    else "يرسل مقاطع الصوت والنص المطلوب ترجمته إلى مزوّد الـAPI المضبوط.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text("لغة الصوت", style = MaterialTheme.typography.labelLarge)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(null to "تلقائي", "en" to "إنجليزي", "ja" to "ياباني", "ar" to "عربي").forEach { (code, label) ->
                        FilterChip(sourceCode == code, { sourceCode = code }, { Text(label) })
                    }
                }
                if (translate) Text("ترجم إلى", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (translate) LanguageCatalog.options.forEach { opt ->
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

        LiveSubtitleModelCard(vm = vm, setup = readiness, backend = backend, translate = translate,
            busy = isRunning || fileJob != null)

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("تشغيل الترجمة العائمة", "Launch floating subtitles"), style = MaterialTheme.typography.titleSmall)
                Text(
                    when {
                        !readiness.ready && backend == SubtitleBackend.LOCAL -> tr(
                            "قبل البدء، اختر نموذج Whisper للصوت من بطاقة النماذج أعلاه. إذا كانت الترجمة مفعّلة، فاختر نموذجًا نصيًا أيضًا.",
                            "Before starting, choose a Whisper speech model in the card above. If translation is on, also choose a text model."
                        )
                        !readiness.ready -> tr(
                            "قبل البدء، اضبط مزوّدًا يدعم تحويل الصوت إلى نص من بطاقة النماذج أعلاه.",
                            "Before starting, set up a provider that supports speech-to-text in the card above."
                        )
                        else -> tr(
                            "يظهر النص فور اكتمال تفريغه، وتظهر الترجمة بعده من دون إيقاف التفريغ.",
                            "The transcript appears as soon as it's ready; translation follows without pausing transcription."
                        )
                    },
                    style = MaterialTheme.typography.bodySmall
                )

                Button(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = fileJob == null,
                    onClick = {
                        ensureOverlay {
                            LiveSubtitleService.startDemoMode(ctx)
                        }
                    }
                ) {
                    Text(tr("جرّب العرض بدون نموذج", "Try demo without a model"))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        enabled = fileJob == null && readiness.ready,
                        onClick = { ensureOverlayAndMic { LiveSubtitleService.startMicMode(ctx, options) } }
                    ) {
                        Icon(PrivaIcons.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("صوت الميكروفون", "Mic subtitles"), maxLines = 2)
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        enabled = fileJob == null && readiness.ready,
                        onClick = {
                            ensureOverlayAndMic {
                                MediaProjectionConsentActivity.launch(ctx, options)
                            }
                        }
                    ) {
                        Icon(PrivaIcons.Headphones, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("صوت الفيديو", "Media audio"), maxLines = 2)
                    }
                }

                if (isRunning) {
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = PrivaCrimson),
                        onClick = { LiveSubtitleService.stop(ctx) }
                    ) {
                        Text(tr("أوقف الترجمة العائمة", "Stop floating subtitles"))
                    }
                }

                if (onOpenFilesTab != null) {
                    FilledTonalButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onOpenFilesTab
                    ) {
                        Text("📂 Open Files (ملفاتي) to Search Saved Transcripts")
                    }
                }
            }
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("تفريغ فيديو محفوظ وتصدير SRT", style = MaterialTheme.typography.titleSmall)
                Text("لا يلزم تشغيل الفيديو أو منح إذن الميكروفون. يُقدّر التوقيت لكل مقطع صوتي، والحد الأقصى لمدة الملف ساعة واحدة.", style = MaterialTheme.typography.bodySmall)
                Text(fileStatus, style = MaterialTheme.typography.bodySmall)
                if (fileJob != null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    OutlinedButton(onClick = { fileJob?.cancel() }) { Text("إلغاء") }
                } else {
                    Button(onClick = { mediaLauncher.launch(arrayOf("video/*", "audio/*")) }, enabled = !isRunning && readiness.ready) {
                        Text(tr("اختيار فيديو أو صوت", "Choose video or audio"))
                    }
                    if (isRunning) Text("أوقف الترجمة الحية قبل تفريغ الملف.", style = MaterialTheme.typography.bodySmall)
                    else if (!readiness.ready) Text(
                        tr("أكمل أولًا إعداد النماذج من البطاقة أعلاه.", "Finish setup in the model card above first."),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (fileResult != null) {
                    FilledTonalButton(onClick = { exportLauncher.launch("PrivaGPT-subtitles.srt") }) {
                        Text("حفظ ملف الترجمة SRT")
                    }
                }
            }
        }

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("SRT Export & Save to «ملفاتي»", style = MaterialTheme.typography.titleSmall)
                Text(
                    "• يتوقف التقاط الصوت الداخلي على سماح تطبيق الفيديو ونظام Android بذلك. لا يُشغَّل الميكروفون تلقائيًا.\n" +
                        "• Tap Size (S/M/L) to resize original and translated captions dynamically.\n" +
                        "• اضغط «حفظ في ملفاتي» لفهرسة النص بتوقيته.\n" +
                        "• Tap the Download icon to export an .srt subtitle track via Share.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

