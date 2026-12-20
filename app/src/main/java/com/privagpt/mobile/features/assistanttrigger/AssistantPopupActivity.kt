package com.privagpt.mobile.features.assistanttrigger

import com.privagpt.mobile.core.speech.AppSpeech
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import android.speech.SpeechRecognizer
import android.content.pm.PackageManager
import android.Manifest
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.core.content.ContextCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.MainActivity
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.ai.common.AiStreamEvent
import com.privagpt.mobile.ai.common.ModelRole
import com.privagpt.mobile.ai.orchestrator.ActionIntentClassifier
import com.privagpt.mobile.ai.orchestrator.AgentLoopEvent
import com.privagpt.mobile.ai.speech.InAppSpeechController
import com.privagpt.mobile.ai.speech.rememberInAppSpeechSession
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.features.chat.AiAppLaunchOnly
import com.privagpt.mobile.features.chat.AiAppLauncher
import com.privagpt.mobile.features.chat.ChatErrorFormatter
import com.privagpt.mobile.features.chat.ChatUserHandoff
import com.privagpt.mobile.features.directchat.DirectChatEngine
import com.privagpt.mobile.features.superhub.SuperToolActivity
import com.privagpt.mobile.features.superhub.SuperToolId
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import com.privagpt.mobile.service.overlay.FloatingAssistantOverlayService
import com.privagpt.mobile.ui.theme.PrivaAmber
import com.privagpt.mobile.ui.theme.PrivaCrimson
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import com.privagpt.mobile.ui.theme.PrivaGptTheme
import com.privagpt.mobile.ui.theme.PrivaIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Gemini-Style Translucent Default-Assistant, Instant Voice & Screen-Vision Overlay.
 * Opens instantly over any active app via Hardware AI button, Double Volume Press, QS Tile,
 * Voice Command intent, App Shortcut, or Default Digital Assistant role:
 * - Immediately starts Arabic/English streaming speech recognition when invoked via voice triggers
 * - Uses permitted, fresh accessibility text on request; does not capture screenshots here
 */
class AssistantPopupActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private var activeJob: Job? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private var launchSeq by mutableIntStateOf(0)
    private var currentLaunchIntent by mutableStateOf<Intent?>(null)

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
        }
    }

    private fun permitsLaunch(request: Intent?): Boolean = AssistantShortcutPolicy.permitsPopup(
        systemShortcutsEnabled = AssistantShortcutPolicy.isEnabled(this),
        isPrivateManualEntry = request?.component?.className == MANUAL_ENTRY_COMPONENT
    )

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!permitsLaunch(intent)) return
        setIntent(intent)
        currentLaunchIntent = intent
        launchSeq++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!permitsLaunch(intent)) {
            finish()
            return
        }
        tts = TextToSpeech(this, this)
        currentLaunchIntent = intent
        val container = (application as PrivaGptApplication).container

        setContent {
            PrivaGptTheme {
                val scope = rememberCoroutineScope()
                val foregroundWindowMutex = remember { Mutex() }
                val activeIntent = currentLaunchIntent ?: intent

                var draft by remember { mutableStateOf("") }
                var attachScreen by remember { mutableStateOf(false) }
                var showMessagingReview by remember { mutableStateOf(false) }
                var hideSheetForScreenOps by remember { mutableStateOf(false) }

                var answer by remember { mutableStateOf("") }
                var suggestedReplyCandidate by remember { mutableStateOf<String?>(null) }
                var statusBanner by remember { mutableStateOf("مساعد PrivaGPT جاهز") }
                var isStreaming by remember { mutableStateOf(false) }
                var isSpeakingTts by remember { mutableStateOf(false) }
                var speakVoiceReplies by remember { mutableStateOf(container.keyStore.autoSpeakAssistantReply) }
                var runSeq by remember { mutableLongStateOf(0L) }

                fun speakAnswer(text: String) {
                    if (!ttsReady || text.isBlank()) return
                    val cleanSpeak = text.take(800)
                    val engine = tts ?: return
                    isSpeakingTts = AppSpeech.speak(
                        this@AssistantPopupActivity, engine, cleanSpeak, AppSpeech.localeForText(cleanSpeak),
                        "assist_${System.nanoTime()}"
                    )
                    if (!isSpeakingTts) statusBanner = AppSpeech.unavailable(this@AssistantPopupActivity)
                }

                fun stopSpeaking() {
                    runCatching { tts?.stop() }
                    isSpeakingTts = false
                }

                suspend fun <T> withForegroundWindow(run: suspend () -> T): T = foregroundWindowMutex.withLock {
                    val transientFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_DIM_BEHIND
                    val previous = window.attributes.flags and transientFlags
                    hideSheetForScreenOps = true
                    try {
                        // Hiding only the Compose content leaves a modal, focusable activity above
                        // the target. Yield focus/touch while Android updates its interactive windows.
                        window.setFlags(
                            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                            transientFlags
                        )
                        delay(120L)
                        run()
                    } finally {
                        window.setFlags(previous, transientFlags)
                        hideSheetForScreenOps = false
                    }
                }

                fun submitQuery(
                    query: String,
                    fromVoice: Boolean = false,
                    screenRequest: FloatingScreenRequest? = null,
                    isReplySuggestion: Boolean = false,
                    scrollDown: Boolean? = null
                ) {
                    val clean = query.trim()
                    if (clean.isEmpty()) return
                    val request = screenRequest ?: FloatingScreenRequest.infer(clean)
                        ?: FloatingScreenRequest.QUESTION.takeIf { attachScreen && !FloatingScreenRequest.declinesScreen(clean) }
                    // The switch arms exactly one turn, not a saved screen snapshot.
                    attachScreen = false
                    val forceQaOnly = request != null
                    stopSpeaking()
                    activeJob?.cancel()
                    val mySeq = ++runSeq
                    isStreaming = true
                    answer = ""
                    suggestedReplyCandidate = null
                    showMessagingReview = false
                    statusBanner = "جاري التنفيذ..."

                    activeJob = scope.launch {
                        try {
                            if (screenRequest == null) AiAppLaunchOnly.parse(clean)?.let { command ->
                                answer = AiAppLauncher.reply(this@AssistantPopupActivity, command)
                                statusBanner = ""
                                return@launch
                            }
                            if (request == FloatingScreenRequest.ACTIONS) {
                                val direction = scrollDown ?: FloatingScreenRequest.scrollDirection(clean)
                                answer = if (direction != null) withForegroundWindow {
                                    container.orchestrator.scrollVerifiedAssistantWindow(direction, yieldedPopup = true).output
                                } else {
                                    "اختر «تمرير لأسفل» أو «تمرير لأعلى». لم يُنفّذ هذا الطلب أي إجراء تلقائيًا."
                                }
                                statusBanner = "أوامر الشاشة"
                                return@launch
                            }
                            val snap = if (request != null) {
                                statusBanner = "جارٍ قراءة نص النافذة الحالية…"
                                when (val capture = withForegroundWindow {
                                    FloatingScreenCapture.read(packageName, container.keyStore.customBlockedPackages, yieldedPopup = true)
                                }) {
                                    is FloatingScreenCapture.Found -> capture.snapshot
                                    is FloatingScreenCapture.Unavailable -> {
                                        answer = capture.arabic
                                        statusBanner = "لم يُرفق نص الشاشة"
                                        return@launch
                                    }
                                }
                            } else null
                            if (request == FloatingScreenRequest.READ && snap != null) {
                                answer = snap.toPlainReadableText()
                                statusBanner = "نص الشاشة المتاح، على الجهاز فقط"
                                if (fromVoice && speakVoiceReplies) speakAnswer(answer)
                                return@launch
                            }
                            val modelRole = ModelRole.TRANSLATION.takeIf { request == FloatingScreenRequest.TRANSLATE }
                            if (request != null && container.keyStore.selectedLocalModelPath.isBlank() &&
                                (modelRole == null || container.keyStore.localModelForRole(modelRole).isBlank())) {
                                answer = "اختر نموذجًا محليًا لمعالجة نص الشاشة. لم يُرسل النص إلى السحابة."
                                statusBanner = "لا يوجد نموذج محلي"
                                return@launch
                            }
                            val scheduled = if (!forceQaOnly) withContext(Dispatchers.IO) {
                                container.orchestrator.handleDelayedOpenPrompt(clean)
                            } else null
                            if (scheduled != null) {
                                answer = scheduled
                                statusBanner = ""
                                if (fromVoice && container.keyStore.autoSpeakAssistantReply) speakAnswer(scheduled)
                                return@launch
                            }
                            val dialTarget = if (!forceQaOnly) ChatUserHandoff.dialTarget(clean) else null
                            if (dialTarget != null) {
                                val opened = ChatUserHandoff.openDialer(this@AssistantPopupActivity, dialTarget)
                                answer = if (opened) "فتحت شاشة الاتصال للمراجعة. لم أجرِ مكالمة."
                                    else "تعذّر تحديد رقم مطابق واحد. أدخل الرقم أو الاسم الدقيق بعد منح إذن جهات الاتصال."
                                statusBanner = if (opened) "بانتظار مراجعتك" else "لم يتم الاتصال"
                                return@launch
                            }
                            // A voice transcript or an exported activity intent is never permission to send.
                            val waParsed = if (!forceQaOnly) DirectChatEngine.parseNaturalCommand(clean) else null
                            val isWhatsAppDraft = !forceQaOnly && ChatUserHandoff.whatsappDraft(clean) != null
                            val fastCall = if (!forceQaOnly) ActionIntentClassifier.tryFastDeterministicRoute(clean) else null
                            val isTelegram = fastCall?.tool == "telegram_message"
                            if (!forceQaOnly && !isTelegram && ActionIntentClassifier.isUnsupportedTelegramMessageRequest(clean)) {
                                answer = "لم أرسل أو أجدول رسالة على تيليجرام. افتح المحادثة في التطبيق لمراجعة المسودة."
                                statusBanner = "لم تُرسل رسالة"
                                return@launch
                            }
                            val allowAutoMessage = container.keyStore.globalAutoApproveAllActions ||
                                (!isTelegram && container.keyStore.whatsappAutoApproveSend)
                            if (!allowAutoMessage && (isTelegram || isWhatsAppDraft || waParsed != null || fastCall?.tool == "whatsapp_message")) {
                                answer = "لم أرسل أو أجدول الرسالة. افتح أداة المراسلة وراجع المستلم والنص والوقت قبل التأكيد."
                                statusBanner = "تحتاج مراجعة"
                                showMessagingReview = true
                                if (fromVoice && container.keyStore.autoSpeakAssistantReply) speakAnswer(answer)
                                return@launch
                            }

                            if (fastCall != null) {
                                if (fastCall.tool in setOf("scroll", "back", "tap_text", "input_text")) {
                                    hideSheetForScreenOps = true
                                    delay(50L)
                                }
                                val res = container.orchestrator.executeValidatedToolCall(
                                    call = fastCall,
                                    bypassConfirmation = false,
                                    modeTag = "ASSIST_POPUP"
                                )
                                hideSheetForScreenOps = false
                                val formatted = "${if (res.success) "✅" else "⚠️"} [${fastCall.tool} • ${res.latencyMs}ms]\n${res.output}"
                                answer = formatted
                                statusBanner = if (res.success) "تم في ${res.latencyMs}ms" else "لم يكتمل الطلب"
                                if (fromVoice && container.keyStore.autoSpeakAssistantReply) speakAnswer(res.output)
                                isStreaming = false
                                return@launch
                            }

                            val mode = if (snap != null) PreferredAiMode.LOCAL_GGUF else container.keyStore.activeAiMode
                            val profile = container.refreshHardwareProfile()

                            // 3) Interactive OS/Screen Agent Loop when user asks to click/type/navigate on screen
                            if (!forceQaOnly && snap == null && ActionIntentClassifier.looksLikeActionRequest(clean)) {
                                val stepLogs = mutableListOf<String>()
                                hideSheetForScreenOps = true
                                delay(50L)
                                container.orchestrator.runAutonomousAgent(
                                    userPrompt = clean,
                                    profile = profile,
                                    initialSnapshot = snap,
                                    captureLiveScreen = false,
                                    includeRag = false,
                                    includeTools = true,
                                    autoExecuteSafeTools = container.keyStore.autoExecuteSafeTools,
                                    maxSteps = 5,
                                    modeOverride = mode,
                                    modeTag = "ASSIST_GEMINI_AGENT"
                                ).collect { ev ->
                                    if (runSeq != mySeq) return@collect
                                    when (ev) {
                                        is AgentLoopEvent.StepStarted -> statusBanner = ev.status
                                        is AgentLoopEvent.ToolStarted -> {
                                            statusBanner = "جاري تنفيذ: ${ev.call.tool}..."
                                        }
                                        is AgentLoopEvent.ToolCompleted -> {
                                            stepLogs.add("${ev.call.tool}: ${ev.result.output}")
                                            answer = stepLogs.joinToString("\n")
                                        }
                                        is AgentLoopEvent.StreamingDelta -> {
                                            hideSheetForScreenOps = false
                                            answer = ev.accumulatedText
                                        }
                                        is AgentLoopEvent.ConfirmationRequired -> {
                                            hideSheetForScreenOps = false
                                            answer = ev.text
                                            isStreaming = false
                                        }
                                        is AgentLoopEvent.Finished -> {
                                            hideSheetForScreenOps = false
                                            answer = ev.fullText
                                            statusBanner = "انتهت المعالجة؛ راجع النتيجة"
                                            if (fromVoice && container.keyStore.autoSpeakAssistantReply) {
                                                speakAnswer(ev.fullText)
                                            }
                                            isStreaming = false
                                        }
                                        is AgentLoopEvent.Error -> {
                                            hideSheetForScreenOps = false
                                            answer = ChatErrorFormatter.formatProviderError(
                                                rawError = ev.message,
                                                mode = mode,
                                                baseUrl = container.keyStore.apiBaseUrl,
                                                model = container.keyStore.apiModel
                                            )
                                            isStreaming = false
                                        }
                                    }
                                }
                                hideSheetForScreenOps = false
                                return@launch
                            }

                            // Read-only local screen question, or the existing ordinary chat route.
                            val sb = StringBuilder()
                            var errMsg: String? = null
                            val t0 = System.currentTimeMillis()
                            container.orchestrator.runPrompt(
                                userPrompt = request?.prompt(clean) ?: clean,
                                profile = profile,
                                screenSnapshot = snap,
                                includeRag = false,
                                includeTools = false,
                                modeOverride = mode,
                                modelRole = modelRole,
                                resetContextBeforeRun = request != null || container.keyStore.statelessFreshContext
                            ).collect { ev ->
                                if (runSeq != mySeq) return@collect
                                when (ev) {
                                    is AiStreamEvent.Token -> {
                                        sb.append(ev.delta)
                                        answer = sb.toString()
                                    }
                                    is AiStreamEvent.Completed -> {
                                        val full = ev.fullText.ifBlank { sb.toString() }.trim()
                                        answer = full
                                        if (isReplySuggestion && full.isNotBlank()) {
                                            suggestedReplyCandidate = full
                                        }
                                        val dt = System.currentTimeMillis() - t0
                                        statusBanner = "تم الرد في ${dt}ms ✓"
                                        if (fromVoice && container.keyStore.autoSpeakAssistantReply) {
                                            speakAnswer(full)
                                        }
                                    }
                                    is AiStreamEvent.Error -> errMsg = ev.message
                                    is AiStreamEvent.ToolCallsDetected -> Unit
                                }
                            }
                            if (runSeq == mySeq) {
                                val err = errMsg
                                if (err != null && answer.isBlank()) {
                                    val readableScreen = snap?.toPlainReadableText()?.takeIf { it.isNotBlank() }
                                    answer = if (readableScreen != null) {
                                        "نص الشاشة الملتقط مباشرة:\n$readableScreen\n\n---\n${
                                            ChatErrorFormatter.formatProviderError(
                                                rawError = err,
                                                mode = mode,
                                                baseUrl = container.keyStore.apiBaseUrl,
                                                model = container.keyStore.apiModel
                                            )
                                        }"
                                    } else {
                                        ChatErrorFormatter.formatProviderError(
                                            rawError = err,
                                            mode = mode,
                                            baseUrl = container.keyStore.apiBaseUrl,
                                            model = container.keyStore.apiModel
                                        )
                                    }
                                }
                            }
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (t: Throwable) {
                            if (runSeq == mySeq) {
                                answer = t.message ?: "تعذر معالجة الطلب"
                            }
                        } finally {
                            if (runSeq == mySeq) {
                                hideSheetForScreenOps = false
                                isStreaming = false
                            }
                        }
                    }
                }

                fun submitScreenQuestion(query: String, isReplySuggestion: Boolean = false) {
                    submitQuery(query, screenRequest = FloatingScreenRequest.QUESTION, isReplySuggestion = isReplySuggestion)
                }

                val voiceTurn = remember { AssistantVoiceTurn() }
                var voiceHeld by remember { mutableStateOf(false) }
                var voiceFinishing by remember { mutableStateOf(false) }
                var voiceFinishJob by remember { mutableStateOf<Job?>(null) }

                fun submitVoiceTurn(spoken: String) {
                    if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
                    voiceFinishing = false
                    submitQuery(spoken, fromVoice = true)
                }

                val voiceSession = rememberInAppSpeechSession(
                    initialLang = container.keyStore.preferredSpeechLang,
                    onLanguageChanged = { container.keyStore.preferredSpeechLang = it },
                    onPartialTranscript = {},
                    onFinalTranscript = { spoken ->
                        voiceTurn.onFinal(spoken)?.let { text ->
                            voiceFinishJob?.cancel()
                            submitVoiceTurn(text)
                        }
                    }
                )
                val latestVoice by rememberUpdatedState(voiceSession)

                fun cancelVoiceGesture() {
                    voiceHeld = false
                    voiceFinishing = false
                    voiceFinishJob?.cancel()
                    voiceTurn.cancel()
                    latestVoice.onCancelMic()
                }

                fun finishVoiceGesture() {
                    val capture = voiceTurn.release(keepListening = false)
                    if (capture != null) {
                        latestVoice.onCancelMic()
                        submitVoiceTurn(capture)
                        return
                    }
                    val lastPartial = latestVoice.peekTranscript()
                    voiceFinishing = true
                    latestVoice.onStopMic()
                    voiceFinishJob?.cancel()
                    voiceFinishJob = scope.launch {
                        delay(AssistantVoiceTurn.FINISH_GRACE_MS)
                        val fallback = latestVoice.peekTranscript().ifBlank { lastPartial }
                        val transcript = voiceTurn.onFinishTimeout(fallback)
                        latestVoice.onCancelMic()
                        voiceFinishing = false
                        if (transcript != null) submitVoiceTurn(transcript)
                        else statusBanner = "لم يُلتقط صوت واضح؛ حاول مجددًا"
                    }
                }

                fun tapVoiceControl() {
                    stopSpeaking()
                    if (latestVoice.isListening) {
                        finishVoiceGesture()
                    } else {
                        voiceTurn.beginTap()
                        latestVoice.onStartMic(null)
                    }
                }

                DisposableEffect(Unit) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_STOP) cancelVoiceGesture()
                    }
                    lifecycle.addObserver(observer)
                    onDispose { lifecycle.removeObserver(observer) }
                }

                val assistantShortcutRevision by AssistantShortcutPolicy.revision.collectAsState()
                val assistantShortcutsEnabled = remember(assistantShortcutRevision) {
                    AssistantShortcutPolicy.isEnabled(this@AssistantPopupActivity)
                }
                val voiceShortcutVisible by FloatingAssistantOverlayService.voiceShortcutVisible.collectAsState()
                fun pinVoiceShortcut() {
                    val requested = FloatingAssistantOverlayService.keepVoiceShortcut(this@AssistantPopupActivity)
                    statusBanner = if (requested) "جارٍ إظهار زر المساعد…" else "تعذر تشغيل الزر العائم"
                }
                LaunchedEffect(voiceShortcutVisible) {
                    if (voiceShortcutVisible) statusBanner = "الزر العائم جاهز؛ اضغط Home لتجربته"
                }

                val overlayPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) {
                    if (android.provider.Settings.canDrawOverlays(this@AssistantPopupActivity)) {
                        pinVoiceShortcut()
                    } else {
                        statusBanner = "امنح إذن الظهور فوق التطبيقات ليبقى الزر ظاهرًا"
                    }
                }

                val liveRunning by LiveVoiceAssistantService.running.collectAsState()
                var justRequestedLive by remember { mutableStateOf(false) }
                val livePermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    statusBanner = if (granted) "اتمنحت الصلاحية؛ اضغط تشغيل المساعد خارج التطبيق"
                    else "الصلاحية مرفوضة؛ راجع إدارة الصلاحيات قبل تشغيل الجلسة"
                }
                fun startLiveSession() {
                    if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
                    if (!LiveVoiceAssistantService.hasMic(this@AssistantPopupActivity)) {
                        livePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        return
                    }
                    if (!android.provider.Settings.canDrawOverlays(this@AssistantPopupActivity)) {
                        runCatching {
                            startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                android.net.Uri.parse("package:" + packageName)))
                        }.onFailure { statusBanner = "فعّل الظهور فوق التطبيقات من إعدادات Android" }
                        return
                    }
                    if (Build.VERSION.SDK_INT >= 33 &&
                        ContextCompat.checkSelfPermission(this@AssistantPopupActivity, Manifest.permission.POST_NOTIFICATIONS) !=
                            PackageManager.PERMISSION_GRANTED) {
                        livePermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        return
                    }
                    cancelVoiceGesture()
                    stopSpeaking()
                    justRequestedLive = LiveVoiceAssistantService.startFromVisibleActivity(this@AssistantPopupActivity)
                    statusBanner = if (justRequestedLive) "جارٍ تشغيل جلسة المساعد الصوتي…" else "تعذّر تشغيل جلسة المساعد؛ حاول وهو ظاهر"
                }
                LaunchedEffect(liveRunning) {
                    if (liveRunning && justRequestedLive) {
                        // Dismiss the duplicate prompt; return to whatever was under this popup, not necessarily Home.
                        finish()
                    }
                }

                // Handle initial launch & onNewIntent triggers
                LaunchedEffect(launchSeq) {
                    if (launchSeq > 0) {
                        cancelVoiceGesture()
                        activeJob?.cancel()
                        runSeq++
                        isStreaming = false
                        answer = ""
                    }
                    val curIntent = activeIntent
                    val initialQuery = (curIntent?.getStringExtra(Intent.EXTRA_TEXT)
                        ?: curIntent?.getStringExtra("query")).orEmpty()
                    if (initialQuery.isNotBlank()) draft = initialQuery.take(8_000)

                    // An exported intent can prefill a draft, never trigger screen capture.
                    attachScreen = false
                    val privateAction = if (curIntent?.component?.className == MANUAL_ENTRY_COMPONENT) {
                        curIntent.getStringExtra(EXTRA_PRIVATE_SCREEN_ACTION)
                    } else null
                    when (privateAction) {
                        "read" -> {
                            submitQuery("اقرأ نص الشاشة", screenRequest = FloatingScreenRequest.READ)
                            return@LaunchedEffect
                        }
                        "translate" -> {
                            submitQuery("ترجم الشاشة", screenRequest = FloatingScreenRequest.TRANSLATE)
                            return@LaunchedEffect
                        }
                    }

                    val actionStr = curIntent?.action
                    val shouldAutoVoice = initialQuery.isBlank() && if (curIntent?.hasExtra(EXTRA_AUTO_START_VOICE) == true) {
                        curIntent.getBooleanExtra(EXTRA_AUTO_START_VOICE, false)
                    } else {
                        actionStr == Intent.ACTION_VOICE_COMMAND || actionStr == ACTION_VOICE_ASSISTANT ||
                            container.keyStore.autoVoiceOnAssistantOpen
                    }
                    if (shouldAutoVoice && !LiveVoiceAssistantService.running.value) {
                        delay(80L)
                        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                            voiceTurn.beginTap()
                            latestVoice.onStartMic(null)
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(if (hideSheetForScreenOps) 0f else 1f)
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.35f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { finish() }
                        ),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Surface(
                        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                        tonalElevation = 2.dp,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .imePadding()
                            .navigationBarsPadding()
                            .heightIn(max = 640.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Top Header
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(PrivaIcons.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp))
                                    Column {
                                        Text("مساعد PrivaGPT", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                                        Text(statusBanner, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedButton(
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        onClick = {
                                            startActivity(
                                                Intent(this@AssistantPopupActivity, MainActivity::class.java).apply {
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                                }
                                            )
                                            finish()
                                        }
                                    ) { Text("التطبيق", style = MaterialTheme.typography.labelSmall) }
                                    IconButton(
                                        onClick = { finish() }
                                    ) { Icon(Icons.Default.Close, contentDescription = "إغلاق المساعد", modifier = Modifier.size(20.dp)) }
                                }
                            }

                            Column(
                                modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                AssistChip(
                                    enabled = assistantShortcutsEnabled && !voiceShortcutVisible,
                                    onClick = {
                                        if (android.provider.Settings.canDrawOverlays(this@AssistantPopupActivity)) {
                                            pinVoiceShortcut()
                                        } else {
                                            runCatching { overlayPermissionLauncher.launch(Intent(
                                                android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                android.net.Uri.parse("package:" + packageName)
                                            )) }.onFailure {
                                                statusBanner = "افتح إعدادات الظهور فوق التطبيقات وفعّل PrivaGPT"
                                            }
                                        }
                                    },
                                    label = { Text(when {
                                        !assistantShortcutsEnabled -> "اختصارات المساعد موقوفة"
                                        voiceShortcutVisible -> "الزر العائم مفعّل"
                                        else -> "ثبّت الزر العائم"
                                    }) }
                                )

                                OutlinedButton(
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !isStreaming,
                                    onClick = {
                                        if (liveRunning) LiveVoiceAssistantService.requestStop(this@AssistantPopupActivity)
                                        else startLiveSession()
                                    }
                                ) {
                                    Text(if (liveRunning) "أوقف جلسة المساعد الصوتي"
                                    else "شغّل المساعد الصوتي خارج التطبيق")
                                }
                                Text(
                                    "يعمل الميكروفون بعد منح الإذن ويظل زر الإيقاف ظاهرًا. تُستخدم خدمة التعرّف إلى الكلام على جهازك، وقد تتصل بالإنترنت.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                if (showMessagingReview) {
                                    OutlinedButton(
                                        modifier = Modifier.fillMaxWidth(),
                                        onClick = { SuperToolActivity.launch(this@AssistantPopupActivity, SuperToolId.DIRECT_CHAT) }
                                    ) { Text("افتح أداة المراسلة للمراجعة") }
                                }

                                // Gemini Live Screen Vision Strip
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (attachScreen) {
                                                    "إرفاق الشاشة في السؤال التالي"
                                                } else {
                                                    "محادثة عادية دون إرفاق الشاشة"
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (attachScreen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = if (attachScreen) "محتوى الشاشة لا يُرسل للسحابة" else "اختر سياق الشاشة فقط وقت الحاجة",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                        FilterChip(
                                            selected = attachScreen,
                                            onClick = { attachScreen = !attachScreen },
                                            label = { Text(if (attachScreen) "السؤال التالي" else "إرفاق الشاشة", style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    AssistChip(
                                        enabled = !isStreaming && !voiceSession.isListening,
                                        onClick = {
                                            submitQuery("اقرأ نص الشاشة", screenRequest = FloatingScreenRequest.READ)
                                        },
                                        label = { Text("قراءة الشاشة") }
                                    )
                                    AssistChip(
                                        enabled = !isStreaming && !voiceSession.isListening,
                                        onClick = { submitQuery("ترجم الشاشة", screenRequest = FloatingScreenRequest.TRANSLATE) },
                                        label = { Text("ترجمة الشاشة") }
                                    )
                                }

                                // Explicit screen actions and quick voice controls.
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    val accessibilityConnected by PrivaAccessibilityService.isConnected.collectAsState()
                                    if (!accessibilityConnected) {
                                        AssistChip(
                                            onClick = {
                                                runCatching { startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                                                    .onFailure { statusBanner = "تعذّر فتح إعدادات إمكانية الوصول." }
                                            },
                                            label = { Text("تفعيل إمكانية الوصول") }
                                        )
                                    }
                                    AssistChip(
                                        enabled = !voiceSession.isListening && !voiceHeld && !voiceFinishing,
                                        onClick = { voiceSession.onToggleLang() },
                                        label = { Text("لغة الميكروفون: ${InAppSpeechController.shortLangBadge(voiceSession.langTag)}") }
                                    )
                                    AssistChip(
                                        onClick = {
                                            speakVoiceReplies = !speakVoiceReplies
                                            container.keyStore.autoSpeakAssistantReply = speakVoiceReplies
                                        },
                                        label = { Text(if (speakVoiceReplies) "نطق الرد: مفعّل" else "نطق الرد: متوقف") }
                                    )
                                    AssistChip(
                                        onClick = {
                                            submitScreenQuestion("لخّص أهم النص الظاهر على هذه الشاشة بالعربية بإيجاز شديد.")
                                        },
                                        label = { Text("✂️ لخص الشاشة") }
                                    )
                                    AssistChip(
                                        enabled = !isStreaming,
                                        onClick = {
                                            submitQuery("مرّر الشاشة لأسفل", screenRequest = FloatingScreenRequest.ACTIONS, scrollDown = true)
                                        },
                                        label = { Text("تمرير لأسفل") }
                                    )
                                    AssistChip(
                                        enabled = !isStreaming,
                                        onClick = {
                                            submitQuery("مرّر الشاشة لأعلى", screenRequest = FloatingScreenRequest.ACTIONS, scrollDown = false)
                                        },
                                        label = { Text("تمرير لأعلى") }
                                    )
                                    AssistChip(
                                        onClick = {
                                            submitScreenQuestion(
                                                "بناءً على الرسالة الظاهرة على الشاشة، اقترح رداً مناسباً ومختصراً بنفس اللغة. اكتب الرد فقط:",
                                                isReplySuggestion = true
                                            )
                                        },
                                        label = { Text("💬 اقترح رد") }
                                    )
                                    AssistChip(
                                        onClick = {
                                            finish()
                                            ShortcutDispatcher.dispatch(this@AssistantPopupActivity, ShortcutTargetAction.CIRCLE_TO_SEARCH)
                                        },
                                        label = { Text("⭕ دائرة البحث") }
                                    )
                                    AssistChip(
                                        onClick = {
                                            finish()
                                            SuperToolActivity.launch(this@AssistantPopupActivity, SuperToolId.ASSISTANT_SHORTCUTS)
                                        },
                                        label = { Text("🎛️ الاختصارات") }
                                    )
                                }

                                // Active Streaming Voice Card
                                if (voiceHeld || voiceFinishing || voiceSession.isListening || !voiceSession.errorText.isNullOrBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (voiceSession.isListening) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = when {
                                                        voiceHeld -> "أفلِت زر الميكروفون لإرسال الكلام إلى المساعد"
                                                        voiceFinishing -> "جارٍ إنهاء التفريغ…"
                                                        voiceSession.isListening -> "🎙️ تحدّث الآن… (${InAppSpeechController.shortLangBadge(voiceSession.langTag)})"
                                                        else -> voiceSession.errorText.orEmpty()
                                                    },
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (voiceSession.isListening) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                AssistChip(
                                                    onClick = { voiceSession.onToggleLang() },
                                                    label = { Text(InAppSpeechController.shortLangBadge(voiceSession.langTag)) }
                                                )
                                            }
                                            if (voiceSession.isListening) {
                                                if (voiceSession.partialText.isNotBlank()) {
                                                    Text(
                                                        text = voiceSession.partialText,
                                                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content)
                                                    )
                                                }
                                                LinearProgressIndicator(
                                                    progress = { voiceSession.rmsLevel.coerceAtLeast(0.10f) },
                                                    modifier = Modifier.fillMaxWidth().height(4.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                if (isStreaming) {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }

                                if (answer.isNotBlank()) {
                                    Card(
                                        shape = RoundedCornerShape(16.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f))
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 200.dp)
                                                .verticalScroll(rememberScrollState())
                                                .padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            SelectionContainer {
                                                Text(
                                                    text = answer,
                                                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content)
                                                )
                                            }
                                            Row(
                                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                suggestedReplyCandidate?.let { replyText ->
                                                    AssistChip(
                                                        onClick = {
                                                            val a11y = PrivaAccessibilityService.instance.value
                                                            val ok = a11y?.inputTextIntoFocusedOrFirstEditable(
                                                                text = replyText,
                                                                excludeOwnApp = true
                                                            )?.first == true
                                                            if (ok) {
                                                                Toast.makeText(this@AssistantPopupActivity, "تم كتابة الرد في الحقل ✓", Toast.LENGTH_SHORT).show()
                                                                finish()
                                                            } else {
                                                                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                                cm.setPrimaryClip(ClipData.newPlainText("Smart Reply", replyText))
                                                                statusBanner = "تم نسخ الرد للصقه مباشرة ✓"
                                                            }
                                                        },
                                                        label = { Text("💉 اكتب الرد بالخانة") }
                                                    )
                                                }
                                                AssistChip(
                                                    onClick = {
                                                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                        cm.setPrimaryClip(ClipData.newPlainText("PrivaGPT Assistant", answer))
                                                        statusBanner = "تم النسخ ✓"
                                                    },
                                                    label = { Text("📋 نسخ") }
                                                )
                                                AssistChip(
                                                    onClick = {
                                                        if (isSpeakingTts) stopSpeaking() else speakAnswer(answer)
                                                    },
                                                    label = { Text(if (isSpeakingTts) "⏹️ كتم" else "🔊 نطق") }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Composer Bar
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val listening = voiceHeld || voiceSession.isListening
                                val currentVoiceEnabled by rememberUpdatedState(!isStreaming && !voiceFinishing && !liveRunning)
                                Surface(
                                    shape = CircleShape,
                                    color = if (listening) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = if (listening) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(48.dp)
                                        .semantics {
                                            role = Role.Button
                                            onClick(label = if (listening) "إنهاء الاستماع" else "ابدأ الاستماع") {
                                                if (currentVoiceEnabled) tapVoiceControl()
                                                currentVoiceEnabled
                                            }
                                        }
                                        .pointerInput(Unit) {
                                            detectTapGestures(onPress = {
                                                if (!currentVoiceEnabled) return@detectTapGestures
                                                val ctx = this@AssistantPopupActivity
                                                val canHoldCapture = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
                                                    PackageManager.PERMISSION_GRANTED && SpeechRecognizer.isRecognitionAvailable(ctx)
                                                val beganAt = SystemClock.elapsedRealtime()
                                                val wasListening = latestVoice.isListening
                                                if (canHoldCapture) {
                                                    stopSpeaking()
                                                    voiceTurn.beginHold(keepListeningTurn = wasListening)
                                                    voiceHeld = true
                                                    if (!wasListening) latestVoice.onStartMic(null)
                                                }
                                                val completed = tryAwaitRelease()
                                                val heldLongEnough = SystemClock.elapsedRealtime() - beganAt >= AssistantVoiceTurn.HOLD_THRESHOLD_MS
                                                voiceHeld = false
                                                when {
                                                    !completed && canHoldCapture -> cancelVoiceGesture()
                                                    !completed -> Unit
                                                    !canHoldCapture && heldLongEnough -> statusBanner = "اضغط مرة واحدة لإعداد الميكروفون أو بدء التفريغ"
                                                    !canHoldCapture -> tapVoiceControl()
                                                    wasListening || heldLongEnough -> finishVoiceGesture()
                                                    else -> voiceTurn.release(keepListening = true)?.let { submitVoiceTurn(it) }
                                                }
                                            })
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            if (listening) PrivaIcons.Stop else PrivaIcons.Mic,
                                            contentDescription = "اضغط وتحدث، ثم أفلِت الزر للإرسال"
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = draft,
                                    onValueChange = { draft = it },
                                    placeholder = { Text("تحدّث أو اكتب سؤالًا أو أمرًا…") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier.weight(1f)
                                )

                                FilledIconButton(
                                    enabled = draft.isNotBlank() && !isStreaming,
                                    onClick = {
                                        val q = draft
                                        cancelVoiceGesture()
                                        draft = ""
                                        submitQuery(q, fromVoice = false)
                                    }
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Ask")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        activeJob?.cancel()
        runCatching { tts?.stop(); tts?.shutdown() }
        super.onDestroy()
    }

    companion object {
        val ACTION_VOICE_ASSISTANT = "${com.privagpt.mobile.BuildConfig.APPLICATION_ID}.ACTION_VOICE_ASSISTANT"
        val ACTION_GEMINI_SCREEN = "${com.privagpt.mobile.BuildConfig.APPLICATION_ID}.ACTION_GEMINI_SCREEN"
        const val EXTRA_AUTO_START_VOICE = "extra_auto_start_voice"
        const val EXTRA_ATTACH_SCREEN = "extra_attach_screen"
        private const val EXTRA_PRIVATE_SCREEN_ACTION = "private_screen_action"
        const val EXTRA_CAPTURE_FRESH_SCREENSHOT = "extra_capture_fresh_screenshot"

        private val MANUAL_ENTRY_COMPONENT = AssistantPopupActivity::class.java.name + "Manual"

        /** Intent from app-owned widget, tile or UI. The private alias is not externally launchable. */
        fun newVoiceEntryIntent(context: Context, autoStartVoice: Boolean): Intent =
            voiceEntryIntent(context, autoStartVoice, systemEntry = false)

        internal fun newSystemVoiceEntryIntent(context: Context, autoStartVoice: Boolean): Intent =
            voiceEntryIntent(context, autoStartVoice, systemEntry = true)

        private fun voiceEntryIntent(context: Context, autoStartVoice: Boolean, systemEntry: Boolean): Intent =
            Intent(context, AssistantPopupActivity::class.java).apply {
                if (!systemEntry) setClassName(context, MANUAL_ENTRY_COMPONENT)
                action = if (autoStartVoice) ACTION_VOICE_ASSISTANT else Intent.ACTION_ASSIST
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(EXTRA_AUTO_START_VOICE, autoStartVoice)
                putExtra(EXTRA_ATTACH_SCREEN, false)
                putExtra(EXTRA_CAPTURE_FRESH_SCREENSHOT, false)
            }

        internal fun launchScreenShortcut(context: Context, translate: Boolean) {
            context.startActivity(voiceEntryIntent(context, autoStartVoice = false, systemEntry = false).apply {
                putExtra(EXTRA_PRIVATE_SCREEN_ACTION, if (translate) "translate" else "read")
            })
        }

        fun launch(
            context: Context,
            autoStartVoice: Boolean = false,
            attachScreen: Boolean = false,
            captureFreshScreenshot: Boolean = false,
            systemEntry: Boolean = false
        ) {
            val intent = Intent(context, AssistantPopupActivity::class.java).apply {
                if (!systemEntry) setClassName(context, MANUAL_ENTRY_COMPONENT)
                action = when {
                    captureFreshScreenshot && autoStartVoice -> ACTION_GEMINI_SCREEN
                    autoStartVoice -> ACTION_VOICE_ASSISTANT
                    else -> Intent.ACTION_ASSIST
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(EXTRA_AUTO_START_VOICE, autoStartVoice)
                putExtra(EXTRA_ATTACH_SCREEN, attachScreen)
                putExtra(EXTRA_CAPTURE_FRESH_SCREENSHOT, captureFreshScreenshot)
            }
            context.startActivity(intent)
        }
    }
}
