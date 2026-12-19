package com.privagpt.mobile.features.assistanttrigger

import com.privagpt.mobile.core.speech.AppSpeech
import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.R
import com.privagpt.mobile.ai.common.AiStreamEvent
import com.privagpt.mobile.ai.common.ModelRole
import com.privagpt.mobile.ai.speech.InAppSpeechController
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.features.chat.AiAppLaunchOnly
import com.privagpt.mobile.features.chat.AiAppLauncher
import com.privagpt.mobile.service.overlay.OverlayComposeLifecycleOwner
import com.privagpt.mobile.ui.theme.AppLocale
import com.privagpt.mobile.ui.theme.PrivaGptTheme
import com.privagpt.mobile.ui.theme.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Opt-in, finite, no auto-restart after Android stops the service or the user taps Stop. */
class LiveVoiceAssistantService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val app by lazy { (application as PrivaGptApplication).container }
    private var speech: InAppSpeechController? = null
    private var speechReadyWatch: Job? = null
    private var speechErrorWatch: Job? = null
    private var startupWatch: Job? = null
    private var retry: Job? = null
    private var response: Job? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var speakingId: String? = null
    private var view: ComposeView? = null
    private var owner: OverlayComposeLifecycleOwner? = null
    private var startAt = 0L
    private var lastTurnAt = 0L
    private var consecutiveFaults = 0
    private var active = false
    private var stopping = false
    private var screenMode by mutableStateOf(LiveVoiceScreenMode.OFF)
    private var showScreenOptions by mutableStateOf(false)
    private var receiverRegistered = false
    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) endSession()
        }
    }
    private var status by mutableStateOf("")
    private var preview by mutableStateOf("")
    private var reply by mutableStateOf("")
    private var responding by mutableStateOf(false)
    private var showFullReply by mutableStateOf(false)

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildForegroundNotification(): Notification {
        val stop = PendingIntent.getService(
            this, NOTIFICATION_ID,
            Intent(this, LiveVoiceAssistantService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(text("جلسة المساعد الصوتي نشطة", "Voice assistant session active"))
            .setContentText(text("المساعد متاح خارج التطبيق. اضغط هنا للإيقاف.", "Available outside the app. Tap here to stop."))
            .setContentIntent(stop)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, text("إيقاف الميكروفون", "Stop microphone"), stop)
            .build()
    }

    private fun promoteForegroundBeforeEarlyStop(notification: Notification) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val type = if (hasMic(this)) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                else ServiceInfo.FOREGROUND_SERVICE_TYPE_MANIFEST
                startForeground(NOTIFICATION_ID, notification, type)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }.recoverCatching {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(NotificationChannel(
            CHANNEL, text("المساعد الصوتي", "Voice assistant"), NotificationManager.IMPORTANCE_LOW
        ))
        val notification = buildForegroundNotification()

        if (intent?.action != ACTION_START) {
            if (!active) promoteForegroundBeforeEarlyStop(notification)
            endSession()
            return START_NOT_STICKY
        }
        if (active || stopping) return START_NOT_STICKY
        if (!Settings.canDrawOverlays(this) || !hasMic(this)) {
            promoteForegroundBeforeEarlyStop(notification)
            endSession(text("إذن الميكروفون أو إذن الظهور فوق التطبيقات غير متاح.", "Microphone or overlay permission is unavailable."))
            return START_NOT_STICKY
        }
        if (notifications.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE ||
            !notifications.areNotificationsEnabled()) {
            promoteForegroundBeforeEarlyStop(notification)
            endSession(text("فعّل إشعارات المساعد الصوتي ليبقى زر الإيقاف ظاهرًا.", "Enable voice assistant notifications so Stop stays visible."))
            return START_NOT_STICKY
        }
        val promoted = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else startForeground(NOTIFICATION_ID, notification)
            attachOverlay()
            ContextCompat.registerReceiver(this, screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF),
                ContextCompat.RECEIVER_NOT_EXPORTED)
            receiverRegistered = true
        }.isSuccess
        if (!promoted) {
            endSession(text("ارجع للمساعد وافتح الجلسة وهو ظاهر على الشاشة.", "Return to the visible assistant and start the session again."))
            return START_NOT_STICKY
        }

        active = true
        _running.value = true
        startAt = SystemClock.elapsedRealtime()
        lastTurnAt = startAt
        if (app.keyStore.autoSpeakAssistantReply) configureTts()
        scope.launch {
            while (active) {
                delay(1_000)
                val now = SystemClock.elapsedRealtime()
                if (!hasMic(this@LiveVoiceAssistantService) || !Settings.canDrawOverlays(this@LiveVoiceAssistantService) ||
                    !notifications.areNotificationsEnabled() ||
                    notifications.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) {
                    endSession(text("توقفت الجلسة لأن أحد الأذونات اللازمة لم يعد متاحًا.", "Session stopped because an access permission was disabled."))
                } else if (now - startAt >= LiveVoiceSessionPolicy.MAX_SESSION_MS ||
                    now - lastTurnAt >= LiveVoiceSessionPolicy.SILENT_SESSION_MS) {
                    endSession(text("جلسة الصوت انتهت تلقائيًا. افتح جلسة جديدة عند الحاجة.", "Voice session ended automatically. Start a new session when needed."))
                }
            }
        }
        // The Activity first cancels its single-turn recognizer. Give the provider time to release it.
        queueListening(420L)
        return START_NOT_STICKY
    }

    private fun queueListening(waitMs: Long) {
        if (!active) return
        retry?.cancel()
        status = text("جارٍ تجهيز الميكروفون…", "Preparing microphone…")
        retry = scope.launch {
            delay(waitMs)
            if (active) listen()
        }
    }

    private fun listen() {
        releaseSpeech()
        val current = InAppSpeechController(this)
        speech = current
        startupWatch = scope.launch {
            delay(8_000L)
            if (speech === current && !current.isMicReady.value) {
                handleFault(SpeechRecognizer.ERROR_RECOGNIZER_BUSY)
            }
        }
        speechReadyWatch = scope.launch {
            current.isMicReady.collect { ready ->
                if (speech !== current) return@collect
                if (ready) {
                    startupWatch?.cancel()
                    status = text("الميكروفون نشط", "Microphone listening")
                } else if (startupWatch?.isActive != true) {
                    status = text("جارٍ إنهاء التقاط الكلام…", "Finishing speech capture…")
                    startupWatch = scope.launch {
                        delay(8_000L)
                        if (speech === current) handleFault(SpeechRecognizer.ERROR_RECOGNIZER_BUSY)
                    }
                }
            }
        }
        speechErrorWatch = scope.launch {
            handleFault(current.lastRecognitionError.filterNotNull().first())
        }
        current.startListening(
            langTag = app.keyStore.preferredSpeechLang,
            onPartial = {
                if (speech === current && active) {
                    lastTurnAt = SystemClock.elapsedRealtime()
                    preview = it.take(256)
                }
            },
            onFinalResult = { final ->
                if (speech === current && active) {
                    releaseSpeech()
                    answer(final.trim().take(3_000))
                }
            }
        )
    }

    private fun handleFault(error: Int) {
        if (!active) return
        releaseSpeech()
        preview = ""
        val silence = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
        val retryable = error in setOf(SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_AUDIO,
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER,
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED, SpeechRecognizer.ERROR_TOO_MANY_REQUESTS)
        if (!silence) consecutiveFaults++
        val delayMs = LiveVoiceSessionPolicy.restartDelayMs(silence, retryable, consecutiveFaults)
        if (delayMs == null) {
            endSession(text("محرك التعرف على الصوت وقف. افتح المساعد وحاول من جديد.", "Speech recognition stopped. Open the assistant and try again."))
        } else {
            queueListening(delayMs)
        }
    }

    private fun releaseSpeech() {
        startupWatch?.cancel()
        startupWatch = null
        speechReadyWatch?.cancel()
        speechReadyWatch = null
        speechErrorWatch?.cancel()
        speechErrorWatch = null
        speech?.destroy()
        speech = null
    }

    private fun answer(
        transcript: String, explicitScreenRequest: FloatingScreenRequest? = null, scrollDown: Boolean? = null
    ) {
        if (transcript.isBlank()) {
            queueListening(420L)
            return
        }
        val request = explicitScreenRequest ?: FloatingScreenRequest.infer(transcript)
            ?: FloatingScreenRequest.QUESTION.takeIf { screenMode != LiveVoiceScreenMode.OFF && !FloatingScreenRequest.declinesScreen(transcript) }
        val withScreen = request != null
        screenMode = screenMode.afterSpeech()
        consecutiveFaults = 0
        lastTurnAt = SystemClock.elapsedRealtime()
        preview = ""
        reply = ""
        status = text("جارٍ إعداد الرد؛ الميكروفون متوقف مؤقتًا", "Preparing a reply; microphone paused")
        responding = true
        response = scope.launch {
            try {
                if (explicitScreenRequest == null) AiAppLaunchOnly.parse(transcript)?.let { command ->
                    reply = AiAppLauncher.reply(this@LiveVoiceAssistantService, command)
                    return@launch
                }
                if (request == FloatingScreenRequest.ACTIONS) {
                    reply = if (scrollDown != null) {
                        app.orchestrator.scrollVerifiedAssistantWindow(scrollDown).output
                    } else {
                        text("اختر زر التمرير من قائمة الشاشة. جلسة الاستماع لا تنفّذ إجراءات على الشاشة تلقائيًا.",
                            "Choose a scroll button from the screen menu. Listening does not perform screen actions automatically.")
                    }
                    return@launch
                }
                val keys = app.keyStore
                val mode = if (withScreen) PreferredAiMode.LOCAL_GGUF else keys.activeAiMode
                val snapshot = if (withScreen) {
                    when (val capture = FloatingScreenCapture.read(packageName, keys.customBlockedPackages)) {
                        is FloatingScreenCapture.Found -> capture.snapshot
                        is FloatingScreenCapture.Unavailable -> {
                            reply = text(capture.arabic, capture.english)
                            return@launch
                        }
                    }
                } else null
                if (request == FloatingScreenRequest.READ && snapshot != null) {
                    reply = snapshot.toPlainReadableText()
                    return@launch
                }
                val modelRole = ModelRole.TRANSLATION.takeIf { request == FloatingScreenRequest.TRANSLATE }
                if (withScreen && keys.selectedLocalModelPath.isBlank() &&
                    (modelRole == null || keys.localModelForRole(modelRole).isBlank())) {
                    reply = text("اختر نموذجًا محليًا لمعالجة نص الشاشة. لم يُرسل النص إلى السحابة.",
                        "Select a local model for screen text. Nothing was sent to the cloud.")
                    return@launch
                }
                val buffer = StringBuilder()
                val completed = withTimeoutOrNull(60_000L) {
                    app.orchestrator.runPrompt(
                        userPrompt = request?.prompt(transcript) ?: transcript, profile = app.hardwareProfile.value,
                        screenSnapshot = snapshot, includeRag = false, includeTools = false,
                        resetContextBeforeRun = true, modeOverride = mode, modelRole = modelRole
                    ).collect { event ->
                        when (event) {
                            is AiStreamEvent.Token -> if (buffer.length < 2_000) {
                                buffer.append(event.delta.take(2_000 - buffer.length))
                                reply = buffer.toString()
                            }
                            is AiStreamEvent.Completed -> reply = event.fullText.take(2_000).ifBlank { buffer.toString() }
                            is AiStreamEvent.Error -> reply = text("تعذّر الرد. راجع إعداد النموذج.", "No response. Check the model settings.")
                            else -> Unit
                        }
                    }
                    true
                }
                if (completed != true || reply.isBlank()) {
                    reply = text("الرد ما اكتملش. جرّب سؤال أقصر.", "The reply didn’t finish. Try a shorter question.")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                reply = text("حدث خطأ أثناء إعداد الرد. راجع إعدادات النموذج.", "Could not reply. Check the model settings.")
            } finally {
                responding = false
                if (active && !speakReply()) queueListening(500L)
            }
        }
    }

    private fun screenShortcut(request: FloatingScreenRequest, prompt: String, scrollDown: Boolean? = null) {
        if (!active || responding) return
        retry?.cancel()
        releaseSpeech()
        speakingId = null
        tts?.stop()
        showFullReply = true
        answer(prompt, explicitScreenRequest = request, scrollDown = scrollDown)
    }

    private fun configureTts() {
        tts = TextToSpeech(this) { code ->
            scope.launch { ttsReady = code == TextToSpeech.SUCCESS }
        }.apply {
            setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(utteranceId: String?) = resumeAfterReply(utteranceId)
                @Deprecated("Android compatibility")
                override fun onError(utteranceId: String?) = resumeAfterReply(utteranceId)
            })
        }
    }

    private fun speakReply(): Boolean {
        val engine = tts ?: return false
        if (!ttsReady || reply.isBlank()) return false
        val id = "voice-${SystemClock.elapsedRealtime()}"
        speakingId = id
        if (!AppSpeech.speak(this, engine, reply.take(420), AppSpeech.localeForText(reply), id)) {
            speakingId = null
            status = AppSpeech.unavailable(this)
            return false
        }
        status = text("المساعد ينطق الرد؛ الميكروفون متوقف مؤقتًا", "Speaking; microphone paused")
        scope.launch {
            delay(30_000L)
            if (speakingId == id) {
                engine.stop()
                resumeAfterReply(id)
            }
        }
        return true
    }

    private fun resumeAfterReply(id: String?) {
        scope.launch {
            if (active && id != null && speakingId == id) {
                speakingId = null
                queueListening(650L)
            }
        }
    }

    private fun attachOverlay() {
        val wm = getSystemService(WindowManager::class.java)
        val lifecycle = OverlayComposeLifecycleOwner()
        val compose = ComposeView(this)
        owner = lifecycle
        view = compose
        lifecycle.attachTo(compose)
        compose.setContent {
            PrivaGptTheme {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    shadowElevation = 8.dp,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(tr("المساعد الصوتي", "Voice assistant"), style = MaterialTheme.typography.titleSmall)
                        Text(status, style = MaterialTheme.typography.labelMedium, modifier = Modifier.fillMaxWidth())
                        if (preview.isNotBlank()) Text(preview, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall)
                        if (reply.isNotBlank()) {
                            if (showFullReply) {
                                Text(reply, modifier = Modifier.heightIn(max = 170.dp).verticalScroll(rememberScrollState()),
                                    style = MaterialTheme.typography.bodySmall)
                            } else {
                                Text(reply, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = { showFullReply = !showFullReply }) {
                                Text(if (showFullReply) tr("رد مختصر", "Collapse reply") else tr("عرض الرد", "Show reply"))
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            FilterChip(
                                selected = screenMode != LiveVoiceScreenMode.OFF,
                                onClick = { showScreenOptions = !showScreenOptions },
                                label = { Text(when (screenMode) {
                                    LiveVoiceScreenMode.OFF -> tr("الشاشة: غير مرفقة", "Screen: off")
                                    LiveVoiceScreenMode.NEXT_TURN -> tr("الشاشة: السؤال التالي", "Screen: next turn")
                                    LiveVoiceScreenMode.SESSION -> tr("الشاشة: نص أثناء الجلسة", "Screen: text this session")
                                }, maxLines = 1) }
                            )
                            Button(onClick = { endSession() }) { Text(tr("إيقاف", "Stop")) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(enabled = !responding, onClick = {
                                screenShortcut(FloatingScreenRequest.READ, "اقرأ نص الشاشة")
                            }) { Text(tr("قراءة الشاشة", "Read screen")) }
                            TextButton(enabled = !responding, onClick = {
                                screenShortcut(FloatingScreenRequest.TRANSLATE, "ترجم الشاشة")
                            }) { Text(tr("ترجمة الشاشة", "Translate screen")) }
                        }
                        if (showScreenOptions) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(enabled = !responding, onClick = {
                                    screenShortcut(FloatingScreenRequest.ACTIONS, "مرّر الشاشة لأسفل", scrollDown = true)
                                }) { Text(tr("تمرير لأسفل", "Scroll down")) }
                                TextButton(enabled = !responding, onClick = {
                                    screenShortcut(FloatingScreenRequest.ACTIONS, "مرّر الشاشة لأعلى", scrollDown = false)
                                }) { Text(tr("تمرير لأعلى", "Scroll up")) }
                            }
                            TextButton(onClick = {
                                if (runCatching { AssistantPopupActivity.launch(this@LiveVoiceAssistantService) }.isSuccess) {
                                    endSession()
                                }
                            }) { Text(tr("أوامر الشاشة", "Screen commands")) }
                            TextButton(onClick = { chooseScreenMode(LiveVoiceScreenMode.OFF) }) {
                                Text(tr("بدون شاشة", "No screen context"))
                            }
                            TextButton(onClick = { chooseScreenMode(LiveVoiceScreenMode.NEXT_TURN) }) {
                                Text(tr("نص السؤال التالي فقط", "Text for next question only"))
                            }
                            TextButton(onClick = { chooseScreenMode(LiveVoiceScreenMode.SESSION) }) {
                                Text(tr("نص مع أسئلة الجلسة", "Text with questions this session"))
                            }
                        }
                        if (screenMode != LiveVoiceScreenMode.OFF) Text(tr("نص مختصر يبقى على الجهاز، دون صور أو بث.", "Short local text only. No images or stream."),
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        val density = resources.displayMetrics.density
        val maxWidth = (360 * density).toInt()
        val inset = (24 * density).toInt()
        val params = WindowManager.LayoutParams(
            minOf(maxWidth, resources.displayMetrics.widthPixels - inset).coerceAtLeast(1),
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (22 * density).toInt()
        }
        wm.addView(compose, params)
    }

    private fun chooseScreenMode(mode: LiveVoiceScreenMode) {
        showScreenOptions = false
        screenMode = mode
    }

    private fun endSession(reason: String? = null) {
        if (stopping) return
        stopping = true
        active = false
        _running.value = false
        screenMode = LiveVoiceScreenMode.OFF
        releaseSpeech()
        retry?.cancel()
        response?.cancel()
        tts?.stop()
        reason?.let { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        active = false
        _running.value = false
        releaseSpeech()
        scope.cancel()
        tts?.stop()
        tts?.shutdown()
        tts = null
        if (receiverRegistered) runCatching { unregisterReceiver(screenOffReceiver) }
        view?.let {
            it.disposeComposition()
            runCatching { getSystemService(WindowManager::class.java).removeViewImmediate(it) }
        }
        owner?.destroy()
        super.onDestroy()
    }

    private fun text(ar: String, en: String): String = AppLocale.pick(ar, en, this)

    companion object {
        private const val ACTION_START = "privagpt.foreground_voice.START"
        private const val ACTION_STOP = "privagpt.foreground_voice.STOP"
        private const val CHANNEL = "foreground_voice_assistant"
        private const val NOTIFICATION_ID = 9173
        private val _running = MutableStateFlow(false)
        val running = _running.asStateFlow()

        fun hasMic(context: Context): Boolean = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        /** Must be called from the visible Activity in response to user interaction. */
        fun startFromVisibleActivity(context: Context): Boolean {
            if (!Settings.canDrawOverlays(context) || !hasMic(context)) {
                Toast.makeText(
                    context,
                    AppLocale.pick(
                        "إذن الميكروفون أو إذن الظهور فوق التطبيقات غير متاح.",
                        "Microphone or overlay permission is unavailable.",
                        context
                    ),
                    Toast.LENGTH_LONG
                ).show()
                return false
            }
            val notifications = context.getSystemService(NotificationManager::class.java)
            if (notifications != null) {
                notifications.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL,
                        AppLocale.pick("المساعد الصوتي", "Voice assistant", context),
                        NotificationManager.IMPORTANCE_LOW
                    )
                )
                if (notifications.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE ||
                    !notifications.areNotificationsEnabled()
                ) {
                    Toast.makeText(
                        context,
                        AppLocale.pick(
                            "فعّل إشعارات المساعد الصوتي ليبقى زر الإيقاف ظاهرًا.",
                            "Enable voice assistant notifications so Stop stays visible.",
                            context
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                    return false
                }
            }
            return runCatching {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, LiveVoiceAssistantService::class.java).setAction(ACTION_START)
                )
            }.isSuccess
        }

        fun requestStop(context: Context) {
            context.stopService(Intent(context, LiveVoiceAssistantService::class.java))
        }
    }
}
