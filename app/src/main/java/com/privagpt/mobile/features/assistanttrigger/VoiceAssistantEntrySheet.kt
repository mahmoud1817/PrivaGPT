package com.privagpt.mobile.features.assistanttrigger

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.privagpt.mobile.ui.theme.tr
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VoiceAssistantEntrySheet(
    running: Boolean,
    accessibilityAvailable: Boolean,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val appUri = remember(ctx) { Uri.parse("package:${ctx.packageName}") }
    val error = tr("تعذّر فتح الإعدادات. راجع إعدادات التطبيق في أندرويد.", "Could not open settings. Check this app’s Android settings.")
    var mic by remember { mutableStateOf(LiveVoiceAssistantService.hasMic(ctx)) }
    var overlay by remember { mutableStateOf(Settings.canDrawOverlays(ctx)) }
    var notifications by remember { mutableStateOf(NotificationManagerCompat.from(ctx).areNotificationsEnabled()) }
    var micDenied by remember { mutableStateOf(false) }
    var notificationsDenied by remember { mutableStateOf(false) }
    var starting by remember { mutableStateOf(false) }
    var failedStart by remember { mutableStateOf(false) }
    var failedSettings by remember { mutableStateOf(false) }
    val micRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        mic = it
        micDenied = !it
    }
    val notificationRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notifications = it && NotificationManagerCompat.from(ctx).areNotificationsEnabled()
        notificationsDenied = !it
    }
    LifecycleResumeEffect(ctx) {
        mic = LiveVoiceAssistantService.hasMic(ctx)
        overlay = Settings.canDrawOverlays(ctx)
        notifications = NotificationManagerCompat.from(ctx).areNotificationsEnabled()
        if (mic) micDenied = false
        if (notifications) notificationsDenied = false
        onPauseOrDispose { }
    }
    LaunchedEffect(starting, running) {
        if (starting && running) {
            starting = false
            onDismiss()
        } else if (starting) {
            // The foreground service may reject a revoked permission or a blocked channel.
            delay(3_000)
            starting = false
            failedStart = true
        }
    }
    fun openSettings(intent: Intent) {
        failedSettings = runCatching { ctx.startActivity(intent) }.isFailure
    }
    fun handle(action: VoiceEntryAction) {
        failedStart = false
        failedSettings = false
        when (action) {
            VoiceEntryAction.STOP -> LiveVoiceAssistantService.requestStop(ctx)
            VoiceEntryAction.MICROPHONE -> if (micDenied) {
                openSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appUri))
            } else {
                micRequest.launch(Manifest.permission.RECORD_AUDIO)
            }
            VoiceEntryAction.OVERLAY -> openSettings(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, appUri))
            VoiceEntryAction.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= 33 && !notificationsDenied &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                openSettings(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
            }
            VoiceEntryAction.ASK -> {
                val intent = AssistantPopupActivity.newVoiceEntryIntent(ctx, autoStartVoice = true)
                if (runCatching { ctx.startActivity(intent) }.isSuccess) onDismiss() else failedStart = true
            }
            VoiceEntryAction.START -> {
                starting = LiveVoiceAssistantService.startFromVisibleActivity(ctx)
                failedStart = !starting
            }
        }
    }

    val oneQuestion = VoiceAssistantEntryPolicy.action(VoiceEntryMode.ONE_QUESTION, running, mic, overlay, notifications)
    val floating = VoiceAssistantEntryPolicy.action(VoiceEntryMode.FLOATING, running, mic, overlay, notifications)

    ModalBottomSheet(onDismissRequest = { if (!starting) onDismiss() }) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(tr("المساعد الصوتي", "Voice assistant"), style = MaterialTheme.typography.headlineSmall)
            Text(tr(
                "تحدّث بدل الكتابة: اسأل سؤالًا أو اطلب تلخيص نص تقوله. يظهر الرد مكتوبًا، ويمكن سماعه عند تفعيل نطق الردود.",
                "Speak instead of typing: ask a question or request a summary of something you say. Get a written reply, or hear it if spoken replies are enabled."
            ))
            Text(tr(
                "جرّب: «ما الفرق بين الملف والمجلد؟» أو «لخّص ما سأقوله في جملة». الإجابات تستخدم النموذج الذي ضبطته.",
                "Try: “What’s the difference between a file and a folder?” or “Summarize what I say in one sentence.” Answers use the model you’ve configured."
            ), style = MaterialTheme.typography.bodySmall)
            Text(when {
                running -> tr("جلسة عائمة نشطة. تُظهر النافذة هل يستمع المساعد أم يُعدّ الرد.", "A floating session is active. Its window shows when the assistant is listening or replying.")
                starting -> tr("جارٍ بدء الجلسة العائمة…", "Starting the floating session…")
                else -> tr("لا توجد جلسة استماع نشطة.", "No listening session is active.")
            }, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)

            if (running) {
                Button(onClick = { handle(floating) }, modifier = Modifier.fillMaxWidth()) {
                    Text(tr("إنهاء جلسة الاستماع", "End listening session"))
                }
            } else {
                Text(tr("سؤال واحد: يتوقف الميكروفون بعد التقاط سؤالك.", "One question: the microphone stops after capturing your question."),
                    style = MaterialTheme.typography.bodySmall)
                Button(onClick = { handle(oneQuestion) }, enabled = !starting, modifier = Modifier.fillMaxWidth()) {
                    Text(if (oneQuestion == VoiceEntryAction.MICROPHONE) tr("منح إذن الميكروفون", "Allow microphone") else tr("اسأل الآن", "Ask now"))
                }
                Text(tr(
                    "جلسة عائمة: واصل طرح الأسئلة فوق التطبيقات. أوقفها من النافذة أو الإشعار.",
                    "Floating session: ask more questions over other apps. Stop from its window or notification."
                ), style = MaterialTheme.typography.bodySmall)
                if (floating != VoiceEntryAction.MICROPHONE) {
                    OutlinedButton(onClick = { handle(floating) }, enabled = !starting, modifier = Modifier.fillMaxWidth()) {
                        Text(when (floating) {
                            VoiceEntryAction.OVERLAY -> tr("السماح بالظهور فوق التطبيقات", "Allow display over apps")
                            VoiceEntryAction.NOTIFICATIONS -> tr("تفعيل إشعار الإيقاف", "Enable Stop notification")
                            else -> tr("بدء جلسة عائمة", "Start floating session")
                        })
                    }
                } else {
                    Text(tr("يلزم إذن الميكروفون أولًا للبدء بأي من الطريقتين.", "Both modes need microphone permission first."),
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            Text(if (accessibilityAvailable) tr(
                "للشاشة، افتح التطبيق المطلوب ثم قل «اقرأ نص الشاشة» أو «ترجم الشاشة». لا يُرفق نص الشاشة إلا بطلبك أو باختيارك، ويبقى على الجهاز.",
                "For screen help, open the target app, then say “Read the screen text” or “Translate the screen.” Screen text is only included if requested or enabled, and stays on-device."
            ) else tr(
                "الأسئلة العادية لا تحتاج إلى إمكانية الوصول. فعّلها فقط إذا أردت قراءة النص الظاهر في تطبيق آخر أو ترجمته.",
                "Ordinary questions don’t need Accessibility. Enable it only if you want to read or translate visible text in another app."
            ), style = MaterialTheme.typography.bodySmall)
            Text(tr(
                "قد تتصل خدمة التعرّف إلى الكلام في أندرويد بالإنترنت. وقد يُرسل نص السؤال العادي إلى المزوّد إذا اخترت المعالجة السحابية.",
                "Android’s speech recognition may use the internet. Ordinary questions may be sent to your configured provider if cloud processing is enabled."
            ), style = MaterialTheme.typography.bodySmall)
            if (failedSettings || failedStart) Text(
                if (failedSettings) error else tr(
                    "تعذّر بدء المساعد. راجع إذن الميكروفون، وللجلسة العائمة راجع الظهور فوق التطبيقات وإشعار المساعد الصوتي.",
                    "Could not start the assistant. Check microphone access and, for floating sessions, display-over-apps and voice assistant notifications."
                ),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
