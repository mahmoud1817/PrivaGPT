package com.privagpt.mobile.features.calltranslate

import com.privagpt.mobile.core.speech.AppSpeech
import com.privagpt.mobile.core.overlay.MeasuredOverlayPosition
import com.privagpt.mobile.core.overlay.OverlayPositionClamping
import android.app.AppOpsManager
import android.content.res.Configuration
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import com.privagpt.mobile.ui.theme.PrivaIcons
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import com.privagpt.mobile.MainActivity
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.R
import com.privagpt.mobile.core.LanguageCatalog
import com.privagpt.mobile.features.livesub.MediaSubtitleOptions
import com.privagpt.mobile.features.livesub.SubtitleBackend
import com.privagpt.mobile.features.livesub.SubtitleInference
import com.privagpt.mobile.features.autoreply.AutoReplyEngine
import com.privagpt.mobile.features.autoreply.CallScreenScenario
import com.privagpt.mobile.service.overlay.OverlayComposeLifecycleOwner
import com.privagpt.mobile.ui.theme.PrivaGptTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class CallTurn(
    val speaker: String,
    val original: String,
    val translated: String,
    val source: String,
    val target: String
)

/** Legacy text-only translator overlay. Never opens the microphone or captures call audio. */
class CallInterpreterService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tts: TextToSpeech? = null
    private var windowManager: WindowManager? = null
    private var overlayView: ComposeView? = null
    private var measuredPosition: MeasuredOverlayPosition? = null
    private val overlayPermissionListener = AppOpsManager.OnOpChangedListener { _, changedPackage ->
        if (changedPackage == packageName) android.os.Handler(mainLooper).post {
            if (!Settings.canDrawOverlays(this)) stopSelf()
        }
    }
    private val positionPrefs by lazy { getSharedPreferences("call_interpreter_overlay_position", MODE_PRIVATE) }
    private var lifecycleOwner: OverlayComposeLifecycleOwner? = null

    private val turns = mutableStateListOf<CallTurn>()
    private var replyDraft by mutableStateOf("")
    private var targetLanguage by mutableStateOf("English")
    private var incomingLanguage by mutableStateOf("Arabic")
    private var statusText by mutableStateOf("يبقى النص على الجهاز. لا يستمع المرافق إلى المكالمة ولا يرسل صوتًا عبرها.")
    private var isTranslating by mutableStateOf(false)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        tts = TextToSpeech(this) { /* Voice availability is checked when requested. */ }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        ensureChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification, 0)
        }

        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Grant overlay permission to display Call Interpreter.", Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }

        val ks = (application as PrivaGptApplication).container.keyStore
        incomingLanguage = ks.targetSubtitleLanguage.ifBlank { "Arabic" }
        targetLanguage = ks.callPartnerLanguage.ifBlank { "English" }

        if (overlayView == null && runCatching { attachOverlay() }.isFailure) {
            Toast.makeText(this, "منع Android ظهور النافذة فوق هذه الشاشة.", Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }

        getSystemService(AppOpsManager::class.java)?.let { appOps ->
            runCatching {
                appOps.startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, packageName, overlayPermissionListener)
            }
        }
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        _isRunning.value = true
        return START_NOT_STICKY
    }

    private fun translateTypedTurn(rawInput: String, myTurn: Boolean) {
        if (rawInput.isBlank() || isTranslating) return
        val draft = rawInput.trim()
        val source = if (myTurn) incomingLanguage else targetLanguage
        val target = if (myTurn) targetLanguage else incomingLanguage
        if (source.equals(target, true)) {
            statusText = "اختار لغتين مختلفتين."
            return
        }
        isTranslating = true
        scope.launch {
            val translated = try {
                translateText(draft, target, source)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ""
            }
            withContext(Dispatchers.Main) {
                isTranslating = false
                if (translated.isBlank()) {
                    statusText = "تعذّرت الترجمة. راجع إعدادات النموذج المحلي."
                    return@withContext
                }
                if (replyDraft == draft) replyDraft = ""
                turns.add(CallTurn(if (myTurn) "أنا" else "الطرف الآخر", draft, translated, source, target))
                statusText = "الترجمة جاهزة. اقرأها بنفسك أو جرّب النطق على جهازك."
            }
        }
    }

    private fun speakOffline(text: String, language: String) {
        val engine = tts
        val locale = LanguageCatalog.byName(language).locale
        val spoken = engine != null && AppSpeech.speak(
            this, engine, text, locale, "interp_reply_${System.nanoTime()}"
        )
        statusText = if (spoken) {
            "طُلب النطق على جهازك فقط؛ لن يُرسل الصوت عبر المكالمة."
        } else AppSpeech.unavailable(this)
    }

    private fun saveCallLogToFiles() {
        val snapshot = turns.mapIndexed { idx, t ->
            InterpreterTurn(
                id = (idx + 1).toLong(),
                speaker = t.speaker,
                sourceLang = t.source,
                targetLang = t.target,
                original = t.original,
                translated = t.translated
            )
        }
        if (snapshot.isEmpty()) {
            statusText = "No call turns to save yet"
            return
        }
        scope.launch {
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
            val md = InterpreterEngine.formatTranscriptMarkdown(
                turns = snapshot,
                myLang = incomingLanguage,
                partnerLang = targetLanguage,
                sessionStamp = stamp
            )
            (application as PrivaGptApplication).container.ragStore.indexDocument(
                title = "Call Interpreter $stamp",
                sourceUri = "calltranslate://$stamp",
                content = md
            )
            withContext(Dispatchers.Main) {
                statusText = "Saved to Files ✓"
            }
        }
    }

    private suspend fun translateText(text: String, destLang: String, sourceHint: String): String {
        InterpreterEngine.translateInstantOffline(text, sourceHint, destLang)?.let { return it }
        val container = (application as PrivaGptApplication).container
        return SubtitleInference.translate(container, text, MediaSubtitleOptions(
            backend = SubtitleBackend.LOCAL,
            sourceCode = LanguageCatalog.byName(sourceHint).code,
            targetLanguage = destLang
        ))
    }

    private fun attachOverlay() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = positionPrefs.getInt("x", 0)
            y = positionPrefs.getInt("y", 120)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }

        val owner = OverlayComposeLifecycleOwner()
        val view = ComposeView(this).apply {
            setContent {
                PrivaGptTheme {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        shadowElevation = 14.dp,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .widthIn(min = 315.dp, max = 385.dp)
                            .pointerInput(Unit) {
                                detectDragGestures(onDragEnd = {
                                    measuredPosition?.let {
                                        positionPrefs.edit().putInt("x", it.desiredX).putInt("y", it.desiredY).apply()
                                    }
                                }) { change, dragAmount ->
                                    change.consume()
                                    measuredPosition?.drag(dragAmount.x.roundToInt(), dragAmount.y.roundToInt())
                                }
                            }
                    ) {
                        Column(
                            modifier = Modifier.heightIn(max = 520.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "مرافق المكالمة",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedButton(
                                        modifier = Modifier.height(26.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                        onClick = { saveCallLogToFiles() }
                                    ) {
                                        Text("حفظ", style = MaterialTheme.typography.labelSmall)
                                    }
                                    OutlinedButton(
                                        modifier = Modifier.height(26.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                        onClick = {
                                            val next = LanguageCatalog.next(incomingLanguage)
                                            incomingLanguage = next.name
                                            (application as PrivaGptApplication).container.keyStore.targetSubtitleLanguage = next.name
                                        }
                                    ) {
                                        Text("In: ${LanguageCatalog.byName(incomingLanguage).code.uppercase(Locale.US)}", style = MaterialTheme.typography.labelSmall)
                                    }
                                    IconButton(
                                        modifier = Modifier.size(28.dp),
                                        onClick = { stopSelf() }
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = "Close", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Spacer(Modifier.height(4.dp))
                            Spacer(Modifier.height(8.dp))

                            val turnsScroll = rememberScrollState()
                            LaunchedEffect(turns.size) {
                                if (turns.isNotEmpty()) {
                                    turnsScroll.animateScrollTo(turnsScroll.maxValue)
                                }
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 75.dp, max = 165.dp)
                                    .verticalScroll(turnsScroll),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (turns.isEmpty()) {
                                    Text(
                                        text = "اكتب النص بنفسك. لا تسجّل هذه النافذة الصوت ولا تستمع إلى المكالمات.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    turns.takeLast(12).forEach { turn ->
                                        Card(
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(Modifier.padding(8.dp)) {
                                                Text(
                                                    text = "${turn.speaker}: ${turn.original}",
                                                    style = MaterialTheme.typography.bodySmall.copy(
                                                        textDirection = TextDirection.Content
                                                    )
                                                )
                                                Text(
                                                    text = turn.translated,
                                                    style = MaterialTheme.typography.bodyMedium.copy(
                                                        textDirection = TextDirection.Content
                                                    ),
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                OutlinedButton(onClick = { speakOffline(turn.translated, turn.target) }) {
                                                    Text("نطق على الجهاز")
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                CallScreenScenario.entries.forEach { scenario ->
                                    AssistChip(
                                        onClick = {
                                            val spokenText = AutoReplyEngine.callScreenScript(scenario, targetLanguage)
                                            turns.add(CallTurn("عبارة جاهزة", "${scenario.emoji} ${scenario.titleAr}", spokenText, "Arabic", targetLanguage))
                                            statusText = "العبارة جاهزة. لم يُرسل أي رد عبر المكالمة."
                                        },
                                        label = { Text("${scenario.emoji} ${scenario.titleAr}", style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }

                            Spacer(Modifier.height(4.dp))
                            OutlinedTextField(
                                value = replyDraft,
                                onValueChange = { replyDraft = it },
                                label = { Text("اكتب النص الذي تريد ترجمته") },
                                maxLines = 2,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                enabled = replyDraft.isNotBlank(),
                                onClick = { speakOffline(replyDraft.trim(), incomingLanguage) }
                            ) { Text("انطق النص زي ما هو") }
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                                    onClick = {
                                        val next = LanguageCatalog.next(targetLanguage)
                                        targetLanguage = next.name
                                        (application as PrivaGptApplication).container.keyStore.callPartnerLanguage = next.name
                                    }
                                ) {
                                    Text(
                                        text = "Out: ${LanguageCatalog.byName(targetLanguage).code.uppercase(Locale.US)}",
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                Button(
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                                    enabled = replyDraft.isNotBlank() && !isTranslating,
                                    onClick = { translateTypedTurn(replyDraft, myTurn = true) }
                                ) { Text("ترجم كلامي", maxLines = 2) }
                                OutlinedButton(
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                                    enabled = replyDraft.isNotBlank() && !isTranslating,
                                    onClick = { translateTypedTurn(replyDraft, myTurn = false) }
                                ) { Text("ترجم كلامه", maxLines = 2) }
                            }
                        }
                    }
                }
            }
        }

        owner.attachTo(view)
        lifecycleOwner = owner
        val position = MeasuredOverlayPosition(
            view, wm, params, OverlayPositionClamping.Alignment.CENTER
        ) { stopSelf() }
        measuredPosition = position
        // A changed IME frame can require clamping even when the overlay's size did not change.
        view.viewTreeObserver.addOnGlobalLayoutListener { position.restore() }
        wm.addView(view, params)
        overlayView = view
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        overlayView?.post {
            if (Settings.canDrawOverlays(this)) measuredPosition?.restore() else stopSelf()
        }
    }

    override fun onDestroy() {
        getSystemService(AppOpsManager::class.java)?.let { appOps ->
            runCatching { appOps.stopWatchingMode(overlayPermissionListener) }
        }
        measuredPosition = null
        _isRunning.value = false
        runCatching { tts?.stop(); tts?.shutdown() }
        overlayView?.let { runCatching { windowManager?.removeViewImmediate(it) } }
        overlayView = null
        lifecycleOwner?.destroy()
        lifecycleOwner = null
        scope.cancel()
        super.onDestroy()
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.fgs_channel_name), NotificationManager.IMPORTANCE_LOW).apply {
                    description = getString(R.string.fgs_channel_desc)
                }
            )
        }
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(this, 301, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this,
            302,
            Intent(this, CallInterpreterService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("PrivaGPT Text Interpreter")
            .setContentText("ترجمة نصية، بدون تسجيل صوت")
            .setContentIntent(openApp)
            .addAction(0, "Stop", stop)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val ACTION_STOP = "com.privagpt.mobile.STOP_CALL_INTERPRETER"
        private const val CHANNEL_ID = "privagpt_active_services"
        private const val NOTIF_ID = 4103

        private val _isRunning = MutableStateFlow(false)
        val isRunning = _isRunning.asStateFlow()

        fun start(context: Context) {
            context.startForegroundService(Intent(context, CallInterpreterService::class.java))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, CallInterpreterService::class.java).apply { action = ACTION_STOP })
        }
    }
}
