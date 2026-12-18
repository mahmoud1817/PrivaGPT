package com.privagpt.mobile.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.privagpt.mobile.core.guidance.GuidanceCatalog
import com.privagpt.mobile.features.taskplanner.DelayedAppOpenScheduler
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.ui.PrivaViewModel
import com.privagpt.mobile.ui.theme.PrivaIcons
import com.privagpt.mobile.ui.theme.isArabicUi
import com.privagpt.mobile.ui.theme.localizedName
import com.privagpt.mobile.ui.theme.localizedTitle
import com.privagpt.mobile.ui.theme.themeAmber
import com.privagpt.mobile.ui.theme.themeCardBorder
import com.privagpt.mobile.ui.theme.themeCyan
import com.privagpt.mobile.ui.theme.themeEmerald
import com.privagpt.mobile.ui.theme.tr

@Composable
fun OnboardingScreen(
    vm: PrivaViewModel,
    onClose: () -> Unit,
    onOpenEngine: () -> Unit,
    onOpenChat: () -> Unit,
    permissionsOnly: Boolean = false
) {
    val ctx = LocalContext.current
    val isAr = isArabicUi()
    val emerald = themeEmerald()
    val cyan = themeCyan()
    val amber = themeAmber()

    val profile by vm.hardwareProfile.collectAsState()
    val config by vm.engineConfig.collectAsState()
    val accessibilityReady by vm.accessibilityConnected.collectAsState()

    fun checkPerm(p: String): Boolean =
        ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    fun checkBatteryUnrestricted(): Boolean = runCatching {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        pm.isIgnoringBatteryOptimizations(ctx.packageName)
    }.getOrDefault(false)

    var canOverlay by remember { mutableStateOf(Settings.canDrawOverlays(ctx)) }
    var hasMic by remember { mutableStateOf(checkPerm(Manifest.permission.RECORD_AUDIO)) }
    var hasContacts by remember { mutableStateOf(checkPerm(Manifest.permission.READ_CONTACTS)) }
    var hasNotifications by remember { mutableStateOf(DelayedAppOpenScheduler.notificationsAllowed(ctx)) }
    var exactAlarms by remember { mutableStateOf(DelayedAppOpenScheduler.exactAllowed(ctx)) }
    var batteryUnrestricted by remember { mutableStateOf(checkBatteryUnrestricted()) }
    var permissionHint by rememberSaveable { mutableStateOf(false) }
    var showAccessibilityExplanation by rememberSaveable { mutableStateOf(false) }

    val singlePermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionHint = !granted
        hasMic = checkPerm(Manifest.permission.RECORD_AUDIO)
        hasContacts = checkPerm(Manifest.permission.READ_CONTACTS)
        hasNotifications = DelayedAppOpenScheduler.notificationsAllowed(ctx)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, ev ->
            if (ev == Lifecycle.Event.ON_RESUME) {
                canOverlay = Settings.canDrawOverlays(ctx)
                hasMic = checkPerm(Manifest.permission.RECORD_AUDIO)
                hasContacts = checkPerm(Manifest.permission.READ_CONTACTS)
                hasNotifications = DelayedAppOpenScheduler.notificationsAllowed(ctx)
                exactAlarms = DelayedAppOpenScheduler.exactAllowed(ctx)
                batteryUnrestricted = checkBatteryUnrestricted()
                vm.refreshAll()
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    fun openSettings(intent: Intent) {
        permissionHint = false
        runCatching { ctx.startActivity(intent) }.onFailure { permissionHint = true }
    }
    fun openAppDetailsToRevoke() {
        openSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
    }

    if (showAccessibilityExplanation) {
        AlertDialog(
            onDismissRequest = { showAccessibilityExplanation = false },
            title = { Text(tr("تفعيل إمكانية الوصول", "Enable Accessibility")) },
            text = {
                Text(tr(
                    "تتيح هذه الميزة للمساعد قراءة عناصر الشاشة والتفاعل معها عند طلبك. تظل المحادثة والبحث النصي متاحين دونها. لتفعيلها، افتح الإعدادات واختر PrivaGPT.",
                    "This lets the assistant read screen elements and interact with them when requested. Text chat and text search can still work without it. To enable it, open Settings and choose PrivaGPT."
                ))
            },
            confirmButton = {
                TextButton(onClick = {
                    showAccessibilityExplanation = false
                    openSettings(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }) { Text(tr("افتح إعدادات أندرويد", "Open Android settings")) }
            },
            dismissButton = {
                TextButton(onClick = { showAccessibilityExplanation = false }) {
                    Text(tr("ليس الآن", "Not now"))
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(PrivaIcons.AutoAwesome, contentDescription = null, tint = emerald, modifier = Modifier.size(26.dp))
                Column {
                    Text(
                        if (permissionsOnly) tr("مركز الصلاحيات", "Permission center") else tr("الصلاحيات والإعداد", "Permissions & setup"),
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = tr("اختر الأذونات بحسب الميزة", "Choose permissions by feature"),
                        style = MaterialTheme.typography.labelMedium,
                        color = cyan
                    )
                }
            }
            TextButton(
                onClick = {
                    if (!permissionsOnly) vm.completeOnboarding()
                    onClose()
                }
            ) {
                Text(tr("إغلاق", "Close"))
            }
        }

        if (!permissionsOnly) Card(shape = MaterialTheme.shapes.medium, modifier = Modifier.themeCardBorder()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("1. الخصوصية والموافقة المستنيرة", "1. Informed Consent & Safety Guardrails"), style = MaterialTheme.typography.titleMedium)
                Text(
                    text = tr(
                        "PrivaGPT لا يقرأ الشاشة أو ينفّذ إجراءات إلا عندما تطلب منه صراحةً. كلمات المرور والأرقام البنكية والحقول الحساسة تُحجب تلقائياً، وهناك زر إيقاف طارئ دائم.",
                        GuidanceCatalog.AGENT_CONSENT_SUMMARY
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(color = emerald.copy(alpha = 0.14f), shape = MaterialTheme.shapes.small) {
                    Text(
                        text = tr(
                            "يعمل البحث النصي في ملفاتك دون اتصال. للحصول على إجابات توليدية دون اتصال، اختر نموذجًا نصيًا محليًا متوافقًا من قسم النظام.",
                            "Instant file search works on this device. For offline AI answers, choose a compatible local text model in System."
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = emerald,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }

        Card(shape = MaterialTheme.shapes.medium, modifier = Modifier.themeCardBorder()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr("الصلاحيات حسب الميزة", "Permissions by feature"),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        onClick = { openAppDetailsToRevoke() }
                    ) {
                        Text(tr("إدارة / سحب", "Revoke / Manage"), maxLines = 1)
                    }
                }
                Text(
                    text = tr(
                        "تعمل المحادثة والبحث النصي من دون هذه الأذونات. امنح الإذن اللازم للميزة التي ستستخدمها فقط. تتطلب مشاركة الشاشة أو صوت الجهاز موافقة منفصلة عند الاستخدام.",
                        "Chat and text search work without these permissions. Enable only what the feature you use needs. Screen and device audio capture have separate prompts at the point of use."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (permissionHint) {
                    Text(
                        tr("إذا لم تظهر نافذة الإذن، فافتح «إدارة / سحب» واختر الأذونات. يمكنك المتابعة من دون منحه.", "If the permission prompt doesn't appear, open Manage and choose Permissions. You can continue without it."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                val localizedPerms = listOf(
                    Triple("accessibility", tr("خدمة إمكانية الوصول", "Accessibility Service"),
                        tr("لقراءة عناصر الشاشة وتنفيذ الضغط والكتابة عند طلبك.", "Reads compact UI tree and performs taps/scrolling when requested.")),
                    Triple("overlay", tr("الظهور فوق التطبيقات", "Display Over Other Apps"),
                        tr("لإظهار المساعد العائم والترجمة الحية ومؤشر الإيقاف الطارئ.", "Shows Floating Portal, Live Subtitles, and Emergency STOP.")),
                    Triple("microphone", tr("الميكروفون", "Microphone"),
                        tr("يُستخدم فقط عند الضغط على زر الميكروفون أو تشغيل الترجمة الصوتية.", "Used only when you tap voice input or Live Subtitles.")),
                    Triple("notifications", tr("إشعارات التذكير والخدمات", "Reminder and service notifications"),
                        tr("لاستلام تذكير فتح التطبيق في موعده ولعرض حالة الخدمات.", "Receive scheduled app-open reminders and see service status.")),
                    Triple("exact", tr("التنبيه الدقيق (اختياري)", "Exact alarms (optional)"),
                        tr("لتنبيهك في وقت أقرب للموعد المحدد. من غيره يفضل التذكير متاح بوقت تقريبي.", "Keeps reminders closer to the scheduled time. Without it, reminders still work with approximate timing.")),
                    Triple("contacts", tr("جهات الاتصال (اختياري)", "Contacts (optional)"),
                        tr("للبحث عن المستلم باسمه ومراجعة رقمه. يمكنك إدخال الرقم بدلًا من منح الإذن.", "Find and review a recipient by name. Type the number to avoid granting contacts access.")),
                    Triple("battery", tr("بطارية غير مقيدة", "Unrestricted Battery (OEMs)"),
                        tr("يمكنك تفعيل هذا الخيار إذا كان النظام يوقف زر المساعد أو خدمة الترجمة بعد تشغيلهما.", "Optional only if Android keeps stopping an active overlay or subtitle service."))
                )

                localizedPerms.forEach { (key, title, why) ->
                    if (key == "exact" && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return@forEach
                    if (key == "contacts" && !permissionsOnly) return@forEach
                    val granted = when (key) {
                        "accessibility" -> accessibilityReady
                        "overlay" -> canOverlay
                        "microphone" -> hasMic
                        "contacts" -> hasContacts
                        "notifications" -> hasNotifications
                        "exact" -> exactAlarms
                        "battery" -> batteryUnrestricted
                        else -> false
                    }
                    PermissionConsentRow(
                        title = title,
                        whyNeeded = why,
                        granted = granted,
                        emerald = emerald,
                        amber = amber,
                        manageLabel = tr("إدارة", "Manage"),
                        grantLabel = if (key in setOf("overlay", "accessibility", "exact", "battery") ||
                            (key == "notifications" && (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                                checkPerm(Manifest.permission.POST_NOTIFICATIONS)))) {
                            tr("إعدادات", "Settings")
                        } else tr("طلب إذن", "Request"),
                        onGrantOrManage = {
                            when (key) {
                                "accessibility" -> if (granted) {
                                    openSettings(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                } else {
                                    showAccessibilityExplanation = true
                                }
                                "overlay" -> openSettings(
                                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                                )
                                "microphone" -> if (granted) openAppDetailsToRevoke() else singlePermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                "contacts" -> if (granted) openAppDetailsToRevoke() else singlePermLauncher.launch(Manifest.permission.READ_CONTACTS)
                                "notifications" -> {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        !checkPerm(Manifest.permission.POST_NOTIFICATIONS)
                                    ) {
                                        singlePermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        openSettings(DelayedAppOpenScheduler.notificationSettings(ctx))
                                    }
                                }
                                "exact" -> openSettings(DelayedAppOpenScheduler.exactAlarmSettings(ctx))
                                "battery" -> {
                                    runCatching {
                                        ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                    }.onFailure { openAppDetailsToRevoke() }
                                }
                            }
                        }
                    )
                }
            }
        }

        if (!permissionsOnly) {
            Card(shape = MaterialTheme.shapes.medium, modifier = Modifier.themeCardBorder()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(tr("3. اختر محرك الذكاء", "3. Choose Your AI Backend"), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "${profile.deviceModel} • ${profile.totalRamMb} MB RAM (${profile.tier.localizedName(isAr)}) • ${profile.recommendedAiMode.localizedTitle(isAr)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = cyan
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PreferredAiMode.entries.forEach { mode ->
                            FilterChip(
                                selected = config.activeMode == mode,
                                onClick = { vm.setAiMode(mode) },
                                label = { Text(mode.localizedTitle(isAr)) }
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    onClick = {
                        vm.completeOnboarding()
                        onOpenEngine()
                    }
                ) {
                    Text(tr("إعداد النموذج / المفتاح", "Configure Model / Key"))
                }
                Button(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    onClick = {
                        vm.completeOnboarding()
                        onOpenChat()
                    }
                ) {
                    Text(tr("بدء المحادثة", "Start Assistant"))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun PermissionConsentRow(
    title: String,
    whyNeeded: String,
    granted: Boolean,
    emerald: Color,
    amber: Color,
    manageLabel: String,
    grantLabel: String,
    onGrantOrManage: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                        imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.Warning,
                        contentDescription = null,
                        tint = if (granted) emerald else amber,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                Text(
                    if (granted) tr("مفعّل", "On") else tr("غير مفعّل", "Off"),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (granted) emerald else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = whyNeeded,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                onClick = onGrantOrManage
            ) {
                Text(if (granted) manageLabel else grantLabel)
            }
        }
    }
}
