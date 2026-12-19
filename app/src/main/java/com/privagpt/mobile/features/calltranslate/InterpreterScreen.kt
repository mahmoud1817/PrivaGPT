package com.privagpt.mobile.features.calltranslate

import com.privagpt.mobile.core.speech.AppSpeech
import com.privagpt.mobile.core.speech.AppVoicePicker
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.content.pm.PackageManager
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.core.LanguageCatalog
import com.privagpt.mobile.features.livesub.MediaSubtitleOptions
import com.privagpt.mobile.features.livesub.SubtitleBackend
import com.privagpt.mobile.features.livesub.SubtitleInference
import com.privagpt.mobile.features.livesub.WavAudioUtil
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaAmber
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import com.privagpt.mobile.ui.theme.PrivaIcons
import com.privagpt.mobile.ui.theme.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun InterpreterScreen(
    onBack: () -> Unit,
    onOpenFilesTab: (() -> Unit)? = null
) {
    val ctx = LocalContext.current
    val container = remember { (ctx.applicationContext as PrivaGptApplication).container }
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val callCompanionRunning by CallInterpreterService.isRunning.collectAsState()

    var myLang by remember {
        mutableStateOf(container.keyStore.targetSubtitleLanguage.ifBlank { "Arabic" })
    }
    var partnerLang by remember {
        mutableStateOf(container.keyStore.callPartnerLanguage.ifBlank { "English" })
    }
    var selectedCategory by remember { mutableStateOf(PhraseCategory.CALLS) }
    var draft by remember { mutableStateOf("") }
    var isTranslating by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var errorBanner by remember { mutableStateOf<String?>(null) }
    var useApi by remember { mutableStateOf(false) }
    var speakTranslations by remember { mutableStateOf(false) }
    var activeCapture by remember { mutableStateOf<InterpreterTurnRecorder?>(null) }
    var voiceJob by remember { mutableStateOf<Job?>(null) }
    var savedOnce by remember { mutableStateOf(false) }
    var nextTurnId by remember { mutableLongStateOf(1L) }
    val turns = remember { mutableStateListOf<InterpreterTurn>() }

    var ttsReady by remember { mutableStateOf(false) }
    var voicePickerLanguage by remember { mutableStateOf<String?>(null) }
    val ttsHolder = remember { arrayOfNulls<TextToSpeech>(1) }
    DisposableEffect(ctx) {
        val engine = TextToSpeech(ctx) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
            }
        }
        ttsHolder[0] = engine
        onDispose {
            runCatching {
                engine.stop()
                engine.shutdown()
            }
            ttsHolder[0] = null
        }
    }

    fun speakOut(text: String, languageName: String) {
        val engine = ttsHolder[0]
        val locale = LanguageCatalog.byName(languageName).locale
        val success = ttsReady && engine != null && AppSpeech.speak(
            ctx, engine, text, locale, "interp_${System.nanoTime()}"
        )
        errorBanner = if (success) null else AppSpeech.unavailable(ctx)
    }

    voicePickerLanguage?.let { language ->
        ttsHolder[0]?.let { engine ->
            val locale = LanguageCatalog.byName(language).locale
            val example = turns.lastOrNull {
                LanguageCatalog.byName(it.targetLang).locale.language == locale.language
            }?.translated
            AppVoicePicker(engine, locale, example, onDismiss = { voicePickerLanguage = null })
        }
    }

    fun submitTurn(text: String, speaker: String, srcLang: String, dstLang: String) {
        val clean = text.trim()
        if (clean.isEmpty() || isTranslating) return
        if (srcLang.equals(dstLang, true)) {
            errorBanner = "اختار لغتين مختلفتين."
            return
        }
        errorBanner = null
        val instant = InterpreterEngine.translateInstantOffline(clean, srcLang, dstLang)

        fun addTurn(output: String) {
            turns.add(InterpreterTurn(nextTurnId++, speaker, srcLang, dstLang, clean, output))
            draft = ""
            if (speakTranslations) speakOut(output, dstLang)
        }
        if (instant != null) {
            addTurn(instant)
            statusBanner = "اترجمت من قاموس الجهاز."
            return
        }

        isTranslating = true
        statusBanner = "جاري الترجمة ($srcLang ← $dstLang)…"
        val backend = if (useApi) SubtitleBackend.API else SubtitleBackend.LOCAL
        scope.launch {
            try {
                val output = SubtitleInference.translate(
                    container = container,
                    text = clean,
                    options = MediaSubtitleOptions(
                        backend = backend,
                        sourceCode = LanguageCatalog.byName(srcLang).code,
                        targetLanguage = dstLang
                    ),
                    onPartialTranslation = { liveText ->
                        withContext(Dispatchers.Main) {
                            statusBanner = "⚡ $liveText"
                        }
                    }
                )
                if (output.isBlank()) {
                    statusBanner = null
                    errorBanner = if (backend == SubtitleBackend.LOCAL) "لم تكتمل الترجمة. راجع إعداد نموذج الترجمة المحلي."
                        else "لم تكتمل الترجمة. راجع إعدادات مزوّد واجهة البرمجة."
                } else {
                    addTurn(output)
                    statusBanner = if (speakTranslations) "اترجمت." else "اترجمت. اضغط زر النطق لسماعها."
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                errorBanner = "تعذّرت الترجمة؛ النص ما زال في خانة الكتابة."
                statusBanner = null
            } finally {
                isTranslating = false
            }
        }
    }

    fun startVoice(sourceLanguage: String) {
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        val audioManager = ctx.getSystemService(AudioManager::class.java)
        val audioMode = audioManager?.mode
        if (audioMode == AudioManager.MODE_IN_CALL || audioMode == AudioManager.MODE_IN_COMMUNICATION ||
            audioMode == AudioManager.MODE_RINGTONE
        ) {
            errorBanner = "هناك مكالمة جارية. استخدم الترجمة النصية حتى انتهائها."
            return
        }
        val backend = if (useApi) SubtitleBackend.API else SubtitleBackend.LOCAL
        val readiness = SubtitleInference.readiness(container, backend)
        if (readiness != null) {
            errorBanner = readiness
            return
        }
        val recorder = InterpreterTurnRecorder()
        activeCapture = recorder
        errorBanner = null
        statusBanner = "بيسجّل دور واحد. اضغط إيقاف للتفريغ (حد أقصى ٢٠ ثانية)."
        ttsHolder[0]?.stop()
        val localPath = container.keyStore.selectedWhisperModelPath.takeIf { backend == SubtitleBackend.LOCAL }
        voiceJob = scope.launch {
            try {
                val samples = recorder.capture()
                activeCapture = null
                if (samples.size < 4_000 || WavAudioUtil.computeRms(samples, samples.size) < 0.001) {
                    errorBanner = "التسجيل قصير أو صامت. لم يُرسل أي صوت."
                    statusBanner = null
                    return@launch
                }
                statusBanner = "جاري تفريغ الصوت…"
                val spoken = withContext(Dispatchers.IO) {
                    val wav = File.createTempFile("interpreter-", ".wav", ctx.cacheDir)
                    try {
                        WavAudioUtil.writePcm16MonoWav(samples, 16_000, wav)
                        SubtitleInference.transcribe(container, wav, backend, LanguageCatalog.byName(sourceLanguage).code, localPath)
                    } finally {
                        wav.delete()
                    }
                }
                if (spoken.isBlank()) {
                    errorBanner = "تعذّر التعرّف إلى الكلام في هذا الدور. اقترب من الميكروفون وتحدث بوضوح."
                    statusBanner = null
                } else {
                    draft = spoken
                    val isMyTurn = sourceLanguage.equals(myLang, ignoreCase = true)
                    val dstLang = if (isMyTurn) partnerLang else myLang
                    val speakerLabel = if (isMyTurn) "أنت" else "الطرف الآخر"
                    if (!sourceLanguage.equals(dstLang, ignoreCase = true)) {
                        submitTurn(spoken, speakerLabel, sourceLanguage, dstLang)
                    } else {
                        statusBanner = "راجع النص، وبعدها اضغط اتجاه الترجمة المناسب."
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                errorBanner = "تعذّر تسجيل الكلام أو تفريغه. إذا كان الميكروفون مستخدمًا في مكالمة، فاكتب النص بدلًا من تسجيله."
                statusBanner = null
            } finally {
                activeCapture = null
                voiceJob = null
            }
        }
    }

    var pendingVoiceLanguage by remember { mutableStateOf<String?>(null) }
    val permit = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        val source = pendingVoiceLanguage
        pendingVoiceLanguage = null
        if (allowed && source != null) startVoice(source)
        else errorBanner = "لم يُمنح إذن الميكروفون. يمكنك كتابة النص."
    }
    fun requestVoice(source: String) {
        if (voiceJob != null || isTranslating) return
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startVoice(source)
        } else {
            pendingVoiceLanguage = source
            permit.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    val currentStop = androidx.compose.runtime.rememberUpdatedState({
        if (voiceJob != null) {
            activeCapture?.stop()
            voiceJob?.cancel()
            statusBanner = "الدور الصوتي اتلغى لما خرجت من الشاشة."
        }
        ttsHolder[0]?.stop()
    })
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) currentStop.value()
        }
        lifecycle.addObserver(observer)
        onDispose {
            currentStop.value()
            lifecycle.removeObserver(observer)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ToolBackButton(onBack = onBack)
        Text("مترجم المحادثات", style = MaterialTheme.typography.titleLarge)
        Text(
            "ترجمة بالتناوب من الميكروفون أو النص. يُشغّل النطق عبر مخرج الصوت العادي، لا عبر خط المكالمة. لا يسجّل التطبيق المكالمات ولا يمرّر الصوت إلى خطها.",
            style = MaterialTheme.typography.bodySmall
        )
        FilledTonalButton(onClick = {
            if (callCompanionRunning) {
                CallInterpreterService.stop(ctx)
            } else if (!Settings.canDrawOverlays(ctx)) {
                val request = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                runCatching { ctx.startActivity(request) }
                statusBanner = "اسمح للنافذة العائمة من الإعدادات، وارجع اضغط مرافق المكالمة."
            } else {
                runCatching { CallInterpreterService.start(ctx) }
                    .onFailure { errorBanner = "تعذّر فتح مرافق المكالمة من هذه الشاشة." }
            }
        }) {
            Text(if (callCompanionRunning) "إغلاق مرافق المكالمة" else "فتح مرافق المكالمة (كتابة)")
        }
        Text("يمكنك الكتابة والترجمة في أثناء المكالمة. اضغط على زر النطق لسماع النص على جهازك إذا توفر مخرج الصوت، أو اقرأ النص بنفسك. لا يطلب المرافق إذن الميكروفون.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!useApi, { useApi = false }, { Text("على الجهاز") }, enabled = voiceJob == null && !isTranslating)
            FilterChip(useApi, { useApi = true }, { Text("مزوّد API") }, enabled = voiceJob == null && !isTranslating)
        }
        if (useApi) Text("وضع API يرسل المقطع الصوتي والنص للمزوّد المضبوط.", style = MaterialTheme.typography.bodySmall)

        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(myLang, partnerLang).distinct().forEach { language ->
                OutlinedButton(enabled = ttsReady && voiceJob == null, onClick = { voicePickerLanguage = language }) {
                    Text(tr("صوت النطق", "Speech voice") + " · " + LanguageCatalog.byName(language).locale.getDisplayLanguage(Locale.getDefault()))
                }
            }
        }

        // Language Pair Card
        Card(shape = RoundedCornerShape(16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    enabled = voiceJob == null && !isTranslating,
                    onClick = {
                        val next = LanguageCatalog.next(myLang)
                        myLang = next.name
                        container.keyStore.targetSubtitleLanguage = next.name
                    }
                ) {
                    Text("أنا: $myLang", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                FilledTonalButton(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    enabled = voiceJob == null && !isTranslating,
                    onClick = {
                        val oldMy = myLang
                        myLang = partnerLang
                        partnerLang = oldMy
                        container.keyStore.targetSubtitleLanguage = myLang
                        container.keyStore.callPartnerLanguage = partnerLang
                    }
                ) {
                    Text("⇄")
                }
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    enabled = voiceJob == null && !isTranslating,
                    onClick = {
                        val next = LanguageCatalog.next(partnerLang)
                        partnerLang = next.name
                        container.keyStore.callPartnerLanguage = next.name
                    }
                ) {
                    Text("الطرف الآخر: $partnerLang", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        // Dual-Turn Composer
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("اكتب الكلام أو راجع التفريغ") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                if (activeCapture != null) {
                    Button(onClick = { activeCapture?.stop() }) { Text("إيقاف التسجيل وتفريغه") }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = voiceJob == null && !isTranslating, onClick = { requestVoice(myLang) }) {
                            Icon(PrivaIcons.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(" دوري")
                        }
                        OutlinedButton(enabled = voiceJob == null && !isTranslating, onClick = { requestVoice(partnerLang) }) {
                            Icon(PrivaIcons.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(" دور الطرف الآخر")
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        enabled = draft.isNotBlank() && !isTranslating && voiceJob == null,
                        onClick = {
                            val txt = draft
                            submitTurn(txt, "You", myLang, partnerLang)
                        }
                    ) {
                        Text(
                            text = "ترجم كلامي",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    FilledTonalButton(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        enabled = draft.isNotBlank() && !isTranslating && voiceJob == null,
                        onClick = {
                            val txt = draft
                            submitTurn(txt, "Partner", partnerLang, myLang)
                        }
                    ) {
                        Text(
                            text = "ترجم كلام الطرف الآخر",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 2
                        )
                    }
                }
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = draft.isNotBlank() && voiceJob == null && !isTranslating,
                    onClick = {
                        errorBanner = null
                        speakOut(draft.trim(), myLang)
                    }
                ) {
                    Text("انطق النص زي ما هو")
                }
                FilterChip(
                    selected = speakTranslations,
                    onClick = { speakTranslations = !speakTranslations },
                    label = { Text("انطق الترجمة تلقائيًا") },
                    enabled = voiceJob == null && !isTranslating
                )
                if (isTranslating) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                statusBanner?.let { st ->
                    Text(st, style = MaterialTheme.typography.labelSmall, color = PrivaEmerald)
                }
                errorBanner?.let { err ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = PrivaAmber.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }

        // Offline Quick Phrasebook
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("عبارات سريعة على الجهاز", style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PhraseCategory.entries.forEach { category ->
                        FilterChip(
                            selected = selectedCategory == category,
                            onClick = { selectedCategory = category },
                            label = { Text(category.label) }
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    InterpreterEngine.phrasesForCategory(selectedCategory).forEach { phrase ->
                        val phraseText = phrase.textFor(myLang)
                        AssistChip(
                            onClick = { submitTurn(phraseText, "You", myLang, partnerLang) },
                            enabled = voiceJob == null && !isTranslating,
                            label = { Text(phraseText) }
                        )
                    }
                }
            }
        }

        // Conversation Log & Actions
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(tr("أدوار المحادثة (${turns.size})", "Conversation Turns (${turns.size})"), style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (turns.isNotEmpty()) {
                            OutlinedButton(
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                onClick = {
                                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
                                    val txt = InterpreterEngine.formatTranscriptMarkdown(turns.toList(), myLang, partnerLang, stamp)
                                    cm.setPrimaryClip(ClipData.newPlainText("Interpreter Session", txt))
                                    statusBanner = "Copied ✓"
                                }
                            ) {
                                Text(tr("نسخ", "Copy"))
                            }
                            OutlinedButton(
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                onClick = { turns.clear(); savedOnce = false }
                            ) {
                                Text(tr("مسح", "Clear"))
                            }
                        }
                    }
                }

                if (turns.isEmpty()) {
                    Text(
                        text = "Tap any Quick Phrase above or type a message to start instant bilingual translation.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 80.dp, max = 300.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        turns.forEach { turn ->
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = if (turn.speaker == "You") {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    }
                                )
                            ) {
                                Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${turn.speaker} • ${turn.sourceLang} → ${turn.targetLang}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (turn.speaker == "You") PrivaCyan else PrivaAmber
                                        )
                                        OutlinedButton(
                                            modifier = Modifier.height(26.dp),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                            onClick = { speakOut(turn.translated, turn.targetLang) },
                                            enabled = voiceJob == null
                                        ) {
                                            Text(tr("نطق الترجمة", "Speak translation"), style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                    Text(
                                        text = turn.original,
                                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content)
                                    )
                                    Text(
                                        text = turn.translated,
                                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        modifier = Modifier.weight(1f),
                        enabled = turns.isNotEmpty(),
                        onClick = {
                            scope.launch {
                                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
                                val md = InterpreterEngine.formatTranscriptMarkdown(
                                    turns = turns.toList(),
                                    myLang = myLang,
                                    partnerLang = partnerLang,
                                    sessionStamp = stamp
                                )
                                container.ragStore.indexDocument(
                                    title = "Interpreter $myLang-$partnerLang $stamp",
                                    sourceUri = "interpreter://$stamp",
                                    content = md
                                )
                                savedOnce = true
                                statusBanner = "Saved to Files ✓"
                            }
                        }
                    ) {
                        Text(if (savedOnce) tr("حُفظت في ملفاتي ✓", "Saved to Files ✓") else tr("حفظ في ملفاتي", "Save to Files"))
                    }
                    if (savedOnce && onOpenFilesTab != null) {
                        FilledTonalButton(onClick = onOpenFilesTab) {
                            Text("📂 Open Files")
                        }
                    }
                }
            }
        }
    }
}
