package com.privagpt.mobile.service.overlay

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
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import com.privagpt.mobile.MainActivity
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.R
import com.privagpt.mobile.core.perception.PrivacyRedactor
import com.privagpt.mobile.core.perception.ScreenContextBus
import com.privagpt.mobile.core.safety.AgentExecutionMonitor
import com.privagpt.mobile.features.magicportal.MagicPortalActivity
import com.privagpt.mobile.features.assistanttrigger.AssistantPopupActivity
import com.privagpt.mobile.features.assistanttrigger.AssistantShortcutPolicy
import com.privagpt.mobile.features.superhub.SuperToolActivity
import com.privagpt.mobile.features.writing.ProcessTextActivity
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import com.privagpt.mobile.ui.theme.PrivaCrimson
import com.privagpt.mobile.ui.theme.PrivaGptTheme
import com.privagpt.mobile.ui.theme.PrivaIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Persistent lightweight floating AI Portal pill offering:
 * - Explicit one-shot local screen reading and translation via the assistant sheet
 * - 1-tap Universal AI Writing over ANY app (WhatsApp/Telegram/Chrome input box + context)
 * - Expand/Collapse into an unobtrusive edge pill
 */
class FloatingAssistantOverlayService : Service() {

    private val overlayScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var windowManager: WindowManager? = null
    private var composeView: ComposeView? = null
    private var lifecycleOwner: OverlayComposeLifecycleOwner? = null
    private var expanded by mutableStateOf(true)
    private var voiceShortcut by mutableStateOf(false)
    private val overlayPrefs by lazy { getSharedPreferences(POSITION_PREFS, MODE_PRIVATE) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_EMERGENCY_STOP) {
            AgentExecutionMonitor.triggerEmergencyStop("Emergency stopped from notification")
            if (AgentExecutionMonitor.wasOverlayAutoStarted.value) {
                AgentExecutionMonitor.markOverlayAutoStarted(false)
                stopSelf()
            }
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_STOP) {
            AgentExecutionMonitor.markOverlayAutoStarted(false)
            hideOverlay()
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_KEEP_VOICE || intent == null) {
            voiceShortcut = overlayPrefs.getBoolean(KEY_KEEP_VOICE, false)
            if (voiceShortcut) expanded = false
        }
        ensureNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (composeView == null) {
            val attached = runCatching { attachOverlay() }.isSuccess
            if (!attached) {
                stopSelf()
                return START_NOT_STICKY
            }
        }
        _isRunning.value = true
        _voiceShortcutVisible.value = voiceShortcut
        return START_STICKY
    }

    private fun attachOverlay() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = overlayPrefs.getInt(KEY_X, 24)
            y = overlayPrefs.getInt(KEY_Y, 260)
        }
        clampOverlayPosition(params)

        val owner = OverlayComposeLifecycleOwner()
        val view = ComposeView(this).apply {
            setContent {
                PrivaGptTheme {
                    val agentStatus by AgentExecutionMonitor.status.collectAsState()
                    val shortcutRevision by AssistantShortcutPolicy.revision.collectAsState()
                    val shortcutsEnabled = remember(shortcutRevision) {
                        AssistantShortcutPolicy.isEnabled(this@FloatingAssistantOverlayService)
                    }
                    LaunchedEffect(shortcutsEnabled, voiceShortcut) {
                        _voiceShortcutVisible.value = voiceShortcut && shortcutsEnabled
                    }
                    // Hide only the Assistant shortcut. Keep a running agent's STOP control reachable.
                    if (voiceShortcut && !shortcutsEnabled && !agentStatus.isRunning) return@PrivaGptTheme
                    val activeBg = PrivaCrimson
                    val activeFg = com.privagpt.mobile.ui.theme.onAccentColor(activeBg)
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        shadowElevation = 10.dp,
                        color = if (agentStatus.isRunning) {
                            activeBg.copy(alpha = 0.96f)
                        } else {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
                        },
                        contentColor = if (agentStatus.isRunning) {
                            activeFg
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.pointerInput(Unit) {
                            detectDragGestures(
                                onDragEnd = {
                                    snapToNearestEdge(params)
                                    runCatching { wm.updateViewLayout(this@apply, params) }
                                    persistOverlayPosition(params)
                                }
                            ) { change, dragAmount ->
                                change.consume()
                                params.x += dragAmount.x.roundToInt()
                                params.y += dragAmount.y.roundToInt()
                                clampOverlayPosition(params)
                                runCatching { wm.updateViewLayout(this@apply, params) }
                            }
                        }
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                            if (agentStatus.isRunning) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        PrivaIcons.SmartToy,
                                        contentDescription = "Agent Active",
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(modifier = Modifier.padding(end = 4.dp)) {
                                        Text(
                                            text = "PrivaGPT Acting (${agentStatus.step}/${agentStatus.maxSteps})",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                        Text(
                                            text = agentStatus.statusText.ifBlank { "Executing..." },
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Button(
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = activeFg,
                                            contentColor = activeBg
                                        ),
                                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                            horizontal = 12.dp,
                                            vertical = 4.dp
                                        ),
                                        onClick = {
                                            AgentExecutionMonitor.triggerEmergencyStop("Emergency stopped from overlay")
                                        }
                                    ) {
                                        Text("STOP", fontWeight = FontWeight.ExtraBold)
                                    }
                                }
                            } else if (voiceShortcut && !expanded) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    FilledTonalIconButton(
                                        onClick = {
                                            AssistantPopupActivity.launch(
                                                context = this@FloatingAssistantOverlayService,
                                                autoStartVoice = true,
                                                attachScreen = false,
                                                systemEntry = true
                                            )
                                        }
                                    ) {
                                        Icon(PrivaIcons.Mic, contentDescription = "فتح المساعد الصوتي")
                                    }
                                    IconButton(onClick = { expanded = true }) {
                                        Icon(PrivaIcons.AutoAwesome, contentDescription = "أدوات المساعد")
                                    }
                                    IconButton(onClick = { hideOverlay() }) {
                                        Icon(Icons.Default.Close, contentDescription = "إخفاء المساعد العائم")
                                    }
                                }
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FilledTonalIconButton(
                                        onClick = { launchScreenShortcut(translate = false) }
                                    ) {
                                        Icon(PrivaIcons.AutoAwesome, contentDescription = "قراءة الشاشة", modifier = Modifier.size(20.dp))
                                    }

                                    if (expanded) {
                                        FilledTonalIconButton(
                                            modifier = Modifier.size(34.dp),
                                            onClick = { launchUniversalWriting() }
                                        ) {
                                            Icon(PrivaIcons.EditNote, contentDescription = "AI Write Anywhere", modifier = Modifier.size(18.dp))
                                        }

                                        FilledTonalIconButton(
                                            modifier = Modifier.size(34.dp),
                                            onClick = {
                                                startActivity(
                                                    Intent(this@FloatingAssistantOverlayService, MagicPortalActivity::class.java).apply {
                                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    }
                                                )
                                            }
                                        ) {
                                            Icon(PrivaIcons.Bolt, contentDescription = "Smart Portal", modifier = Modifier.size(18.dp))
                                        }

                                        FilledTonalIconButton(
                                            modifier = Modifier.size(34.dp),
                                            onClick = {
                                                startActivity(
                                                    Intent(this@FloatingAssistantOverlayService, MainActivity::class.java).apply {
                                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                                    }
                                                )
                                            }
                                        ) {
                                            Icon(PrivaIcons.SmartToy, contentDescription = "Open PrivaGPT", modifier = Modifier.size(18.dp))
                                        }

                                        Text(
                                            text = "Priva",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .clickable { expanded = false }
                                                .padding(horizontal = 4.dp)
                                        )

                                        IconButton(
                                            modifier = Modifier.size(28.dp),
                                            onClick = { hideOverlay() }
                                        ) {
                                            Icon(Icons.Default.Close, contentDescription = "Close overlay", modifier = Modifier.size(16.dp))
                                        }
                                    } else {
                                        Text(
                                            text = "+",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .clickable { expanded = true }
                                                .padding(horizontal = 6.dp)
                                        )
                                    }
                                }
                            }
                            if (expanded && !agentStatus.isRunning) {
                                androidx.compose.material3.TextButton(onClick = { launchScreenShortcut(translate = true) }) {
                                    Text("ترجمة الشاشة")
                                }
                            }
                        }
                    }
                }
            }
        }

        runCatching {
            owner.attachTo(view)
            wm.addView(view, params)
            composeView = view
            lifecycleOwner = owner
        }.onFailure {
            owner.destroy()
            stopSelf()
        }
    }

    private fun hideOverlay() {
        overlayPrefs.edit().putBoolean(KEY_KEEP_VOICE, false).apply()
        stopSelf()
    }

    private fun clampOverlayPosition(params: WindowManager.LayoutParams) {
        val metrics = resources.displayMetrics
        // Keep at least the bubble's touch target on-screen across rotations and fold changes.
        val maxX = (metrics.widthPixels - MIN_VISIBLE_PX).coerceAtLeast(0)
        val maxY = (metrics.heightPixels - MIN_VISIBLE_PX).coerceAtLeast(0)
        params.x = params.x.coerceIn(0, maxX)
        params.y = params.y.coerceIn(0, maxY)
    }

    private fun snapToNearestEdge(params: WindowManager.LayoutParams) {
        clampOverlayPosition(params)
        val metrics = resources.displayMetrics
        val maxX = (metrics.widthPixels - MIN_VISIBLE_PX).coerceAtLeast(0)
        params.x = if (params.x < metrics.widthPixels / 2) 0 else maxX
    }

    private fun persistOverlayPosition(params: WindowManager.LayoutParams) {
        overlayPrefs.edit()
            .putInt(KEY_X, params.x)
            .putInt(KEY_Y, params.y)
            .apply()
    }

    private fun launchUniversalWriting() {
        overlayScope.launch {
            val container = (application as PrivaGptApplication).container
            val a11y = PrivaAccessibilityService.instance.value
            val screenSnap = a11y?.captureSnapshot(
                redactSensitive = container.keyStore.redactSensitiveNodes,
                customBlockedPackages = container.keyStore.customBlockedPackages,
                excludeOwnApp = true
            ) ?: if (container.shizukuExecutor.state.value.userServiceBound) {
                container.shizukuExecutor.captureFreshUiSnapshot(
                    redactSensitive = container.keyStore.redactSensitiveNodes,
                    customBlockedPackages = container.keyStore.customBlockedPackages
                )
            } else {
                null
            }
            if (screenSnap?.blockedApp == true ||
                PrivacyRedactor.isSensitivePackage(screenSnap?.pkg.orEmpty(), container.keyStore.customBlockedPackages)
            ) {
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(
                        this@FloatingAssistantOverlayService,
                        "هذا التطبيق محمي بواسطة حارس الخصوصية",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
                return@launch
            }
            val activeFieldText = a11y?.readActiveEditableText(excludeOwnApp = true).orEmpty()
            if (screenSnap != null) ScreenContextBus.publish(screenSnap)

            val launchIntent = Intent(this@FloatingAssistantOverlayService, ProcessTextActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(ProcessTextActivity.EXTRA_UNIVERSAL_WRITING, true)
                putExtra(Intent.EXTRA_PROCESS_TEXT, activeFieldText)
                putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
                if (screenSnap != null) {
                    putExtra(ProcessTextActivity.EXTRA_SCREEN_SNAPSHOT_JSON, screenSnap.toCompactJson())
                }
            }
            SuperToolActivity.attachInternalAuth(this@FloatingAssistantOverlayService, launchIntent)
            startActivity(launchIntent)
        }
    }

    private fun launchScreenShortcut(translate: Boolean) {
        runCatching { AssistantPopupActivity.launchScreenShortcut(this, translate) }
            .onFailure { android.widget.Toast.makeText(this, "تعذّر فتح المساعد العائم.", android.widget.Toast.LENGTH_SHORT).show() }
    }

    override fun onDestroy() {
        _isRunning.value = false
        _voiceShortcutVisible.value = false
        overlayScope.cancel()
        composeView?.let { v ->
            runCatching { windowManager?.removeViewImmediate(v) }
        }
        composeView = null
        lifecycleOwner?.destroy()
        lifecycleOwner = null
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.fgs_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = getString(R.string.fgs_channel_desc)
                }
            )
        }
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            101,
            if (voiceShortcut) {
                AssistantPopupActivity.newSystemVoiceEntryIntent(this, autoStartVoice = false)
            } else Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            102,
            Intent(this, FloatingAssistantOverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE
        )
        val emergencyStopIntent = PendingIntent.getService(
            this,
            103,
            Intent(this, FloatingAssistantOverlayService::class.java).apply { action = ACTION_EMERGENCY_STOP },
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("PrivaGPT Assistant Active")
            .setContentText(if (voiceShortcut) "زر المساعد ظاهر • الميكروفون متوقف" else "Tap EMERGENCY STOP anytime to halt agent actions")
            .setContentIntent(openApp)
            .addAction(0, "EMERGENCY STOP", emergencyStopIntent)
            .addAction(0, "Hide Pill", stopIntent)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val ACTION_STOP = "com.privagpt.mobile.STOP_FLOATING_PORTAL"
        const val ACTION_EMERGENCY_STOP = "com.privagpt.mobile.EMERGENCY_STOP_AGENT"
        private const val CHANNEL_ID = "privagpt_active_services"
        private const val NOTIF_ID = 4101
        private const val POSITION_PREFS = "floating_assistant_position"
        private const val ACTION_KEEP_VOICE = "com.privagpt.mobile.KEEP_VOICE_SHORTCUT"
        private const val KEY_KEEP_VOICE = "keep_voice"
        private const val KEY_X = "x"
        private const val KEY_Y = "y"
        private const val MIN_VISIBLE_PX = 56

        private val _isRunning = MutableStateFlow(false)
        val isRunning = _isRunning.asStateFlow()
        private val _voiceShortcutVisible = MutableStateFlow(false)
        val voiceShortcutVisible = _voiceShortcutVisible.asStateFlow()

        /** User-visible entry point only; the service never owns or listens to the microphone. */
        fun keepVoiceShortcut(context: Context): Boolean {
            if (!AssistantShortcutPolicy.isEnabled(context) || !Settings.canDrawOverlays(context)) return false
            val prefs = context.getSharedPreferences(POSITION_PREFS, MODE_PRIVATE)
            prefs.edit().putBoolean(KEY_KEEP_VOICE, true).apply()
            val started = runCatching {
                context.startForegroundService(
                    Intent(context, FloatingAssistantOverlayService::class.java).setAction(ACTION_KEEP_VOICE)
                )
            }.isSuccess
            if (!started) prefs.edit().putBoolean(KEY_KEEP_VOICE, false).apply()
            return started
        }

        fun start(context: Context) {
            context.startForegroundService(Intent(context, FloatingAssistantOverlayService::class.java))
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, FloatingAssistantOverlayService::class.java)) }
        }
    }
}
