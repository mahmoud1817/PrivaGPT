package com.privagpt.mobile.ui.screens

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.privagpt.mobile.core.guidance.GuidanceCatalog
import com.privagpt.mobile.core.hardware.DeviceTier
import com.privagpt.mobile.core.hardware.FreezePreset
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.features.assistanttrigger.AssistantPopupActivity
import com.privagpt.mobile.features.calltranslate.CallInterpreterService
import com.privagpt.mobile.features.livesub.LiveSubtitleService
import com.privagpt.mobile.features.screenportal.ScreenPortalActivity
import com.privagpt.mobile.features.superhub.SuperToolActivity
import com.privagpt.mobile.features.superhub.SuperToolId
import com.privagpt.mobile.service.overlay.FloatingAssistantOverlayService
import com.privagpt.mobile.ui.PrivaViewModel
import com.privagpt.mobile.ui.theme.PrivaIcons
import com.privagpt.mobile.ui.theme.isArabicUi
import com.privagpt.mobile.ui.theme.localizedDescription
import com.privagpt.mobile.ui.theme.localizedLabel
import com.privagpt.mobile.ui.theme.localizedName
import com.privagpt.mobile.ui.theme.localizedTitle
import com.privagpt.mobile.ui.theme.themeAmber
import com.privagpt.mobile.ui.theme.themeCardBorder
import com.privagpt.mobile.ui.theme.themeCrimson
import com.privagpt.mobile.ui.theme.themeCyan
import com.privagpt.mobile.ui.theme.themeEmerald
import com.privagpt.mobile.ui.theme.tr
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    vm: PrivaViewModel,
    onOpenFeatureLab: () -> Unit,
    onOpenOnboarding: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val isAr = isArabicUi()
    val cyan = themeCyan()
    val emerald = themeEmerald()
    val amber = themeAmber()
    val crimson = themeCrimson()

    val profile by vm.hardwareProfile.collectAsState()
    val config by vm.engineConfig.collectAsState()
    val shizuku by vm.shizukuState.collectAsState()
    val ramBoost by vm.ramBoostState.collectAsState()
    val accessibilityReady by vm.accessibilityConnected.collectAsState()
    val accessibilityWasPrev by vm.accessibilityWasPreviouslyEnabled.collectAsState()
    val localRuntime by vm.localRuntimeState.collectAsState()
    val benchmarkBanner by vm.benchmarkBanner.collectAsState()
    val auditLogs by vm.auditLogs.collectAsState()
    val installedAppsCount by vm.installedAppsCount.collectAsState()
    val overlayRunning by FloatingAssistantOverlayService.isRunning.collectAsState()
    val liveSubRunning by LiveSubtitleService.isRunning.collectAsState()
    val callRunning by CallInterpreterService.isRunning.collectAsState()
    var showGuidance by remember { mutableStateOf(false) }

    fun isBatteryIgnored(): Boolean = runCatching {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        pm.isIgnoringBatteryOptimizations(ctx.packageName)
    }.getOrDefault(false)

    val roleManager = remember { ctx.getSystemService(Context.ROLE_SERVICE) as? RoleManager }
    var isAssistantRoleHeld by remember {
        mutableStateOf(roleManager?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true)
    }
    var canOverlay by remember { mutableStateOf(Settings.canDrawOverlays(ctx)) }
    var hasMic by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasContacts by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        )
    }
    var batteryUnrestricted by remember { mutableStateOf(isBatteryIgnored()) }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasMic = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        hasContacts = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    }

    fun openAssistantSettings() {
        val voiceIntent = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
        val fallbackIntent = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
        runCatching { ctx.startActivity(voiceIntent) }
            .onFailure { runCatching { ctx.startActivity(fallbackIntent) } }
    }

    fun openPrivateSpaceSettings() {
        val candidates = listOf(
            Intent("hihonor.android.settings.PRIVACYSPACE_SETTINGS"),
            Intent("hihonor.settings.intent.action.PRIVACY_SPACE_SETTING"),
            Intent(Settings.ACTION_PRIVACY_SETTINGS),
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        )
        for (intent in candidates) {
            if (runCatching { ctx.startActivity(intent) }.isSuccess) return
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canOverlay = Settings.canDrawOverlays(ctx)
                hasMic = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                hasContacts = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
                batteryUnrestricted = isBatteryIgnored()
                isAssistantRoleHeld = roleManager?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true
                vm.refreshAll()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val tierColor = when (profile.tier) {
        DeviceTier.ENTRY -> amber
        DeviceTier.MID -> cyan
        DeviceTier.FLAGSHIP -> emerald
    }

    val modeLabel = when (config.activeMode) {
        PreferredAiMode.LOCAL_GGUF -> PreferredAiMode.LOCAL_GGUF.localizedTitle(isAr)
        PreferredAiMode.CLOUD_OPENAI -> config.apiModel.ifBlank { PreferredAiMode.CLOUD_OPENAI.localizedTitle(isAr) }
        PreferredAiMode.HYBRID_LOCAL_CLOUD -> PreferredAiMode.HYBRID_LOCAL_CLOUD.localizedTitle(isAr)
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
            Column(modifier = Modifier.weight(1f)) {
                Text(tr("الجهاز والصلاحيات", "Device & Permissions"), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(2.dp))
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = modeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            IconButton(
                onClick = {
                    vm.refreshAll()
                    canOverlay = Settings.canDrawOverlays(ctx)
                    hasMic = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                    isAssistantRoleHeld = roleManager?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true
                }
            ) {
                Icon(Icons.Default.Refresh, contentDescription = tr("تحديث الحالة", "Refresh status"))
            }
        }

        if (accessibilityWasPrev && !accessibilityReady) {
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = amber.copy(alpha = 0.16f))
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = amber)
                        Text(
                            tr("تم إيقاف خدمة إمكانية الوصول بواسطة النظام", "Accessibility Service Was Stopped by Android"),
                            style = MaterialTheme.typography.titleSmall,
                            color = amber
                        )
                    }
                    Text(
                        tr(
                            "أوقف مدير البطارية قارئ الشاشة. أعد تفعيله واجعل البطارية «غير مقيدة».",
                            "Your phone's battery manager stopped PrivaGPT's screen reader. Re-enable it and set battery to Unrestricted."
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
                            Text(tr("إعادة التفعيل", "Re-enable Service"))
                        }
                        OutlinedButton(
                            onClick = { runCatching { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }
                        ) {
                            Text(tr("إعدادات البطارية", "Battery Settings"))
                        }
                    }
                }
            }
        }

        Card(
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = emerald.copy(alpha = 0.12f))
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = tr("اختصارات النظام والمساعد والويدجيتس", "System Assistant, Shortcuts & Widgets"),
                    style = MaterialTheme.typography.titleSmall,
                    color = emerald,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        onClick = { ctx.startActivity(Intent(ctx, SuperToolActivity::class.java)) }
                    ) {
                        Text(tr("مركز الأدوات", "Super Hub"), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        onClick = {
                            ctx.startActivity(
                                Intent(ctx, AssistantPopupActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                }
                            )
                        }
                    ) {
                        Text(tr("المساعد العائم", "Assistant"), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        onClick = { SuperToolActivity.launch(ctx, SuperToolId.WIDGETS_GALLERY) }
                    ) {
                        Text(tr("ويدجيتس", "Widgets"), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
            }
        }

        // Hardware Card
        Card(shape = MaterialTheme.shapes.medium, modifier = Modifier.themeCardBorder()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = profile.deviceModel,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = tierColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = profile.tier.localizedName(isAr),
                            color = tierColor,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            maxLines = 1
                        )
                    }
                }

                Text(
                    text = "Android ${profile.androidVersion} (SDK ${profile.sdkInt}) • ${profile.socModel.ifBlank { profile.primaryAbi }} • ${profile.cpuCores} cores",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = tr("الذاكرة المستخدمة: ${profile.ramUsagePercent}%", "RAM Used: ${profile.ramUsagePercent}%"),
                        style = MaterialTheme.typography.labelMedium
                    )
                    Text(
                        text = tr("${profile.availRamMb} متاح / ${profile.totalRamMb} MB", "${profile.availRamMb} free / ${profile.totalRamMb} MB"),
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace
                    )
                }
                LinearProgressIndicator(
                    progress = { profile.ramUsagePercent / 100f },
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = tr(
                        "حد النموذج المحلي: <= ${profile.maxLocalModelSizeMb} MB • السياق ${config.contextSize} • ${config.threads} خيوط",
                        "Local Budget: <= ${profile.maxLocalModelSizeMb} MB • Ctx ${config.contextSize} • ${config.threads} Threads"
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = tierColor
                )
                if (profile.accelerators.isNotEmpty()) {
                    Text(
                        text = "${tr("المسرّعات:", "Accelerators:")} ${profile.accelerators.joinToString(" • ")}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val batPart = if (profile.batteryPercent >= 0) {
                    val tempPart = profile.batteryTempC?.let { String.format(Locale.US, " %.1f°C", it) }.orEmpty()
                    val chg = if (profile.isCharging) " ⚡" else ""
                    "${tr("البطارية", "Battery")} ${profile.batteryPercent}%$tempPart$chg"
                } else {
                    tr("البطارية غير متاحة", "Battery N/A")
                }
                Surface(
                    color = if (profile.thermalWarning) crimson.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = "${tr("الحرارة:", "Thermal:")} ${profile.thermalStatus} • $batPart" +
                            if (profile.thermalWarning) tr(" — قد يبطئ النموذج المحلي", " — local models may throttle") else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (profile.thermalWarning) amber else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                Text(
                    text = profile.guidanceSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${tr("المحرك المحلي:", "Local Engine:")} ${localRuntime.statusNote}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }

        // AI RAM Boost
        Card(shape = MaterialTheme.shapes.medium, modifier = Modifier.themeCardBorder()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(PrivaIcons.Memory, contentDescription = null, tint = cyan)
                        Text(tr("معزّز الذاكرة (تجميد واستعادة)", "AI RAM Boost (Freeze & Restore)"), style = MaterialTheme.typography.titleMedium)
                    }
                    if (ramBoost.frozenApps.isNotEmpty()) {
                        Surface(color = amber.copy(alpha = 0.16f), shape = RoundedCornerShape(10.dp)) {
                            Text(
                                text = tr("${ramBoost.frozenApps.size} مجمد", "${ramBoost.frozenApps.size} frozen"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = amber,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                Text(
                    text = ramBoost.selectedPreset.localizedDescription(isAr),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FreezePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = ramBoost.selectedPreset == preset,
                            onClick = { vm.setRamBoostPreset(preset) },
                            label = { Text(preset.localizedLabel(isAr), maxLines = 1) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tr("تعليق عميق (يبهت الأيقونات)", "Deep Suspend (dims icons)"), style = MaterialTheme.typography.labelLarge)
                        Text(
                            tr(
                                "يمنع إعادة تشغيل التطبيقات بالخلفية حتى تقوم باستعادتها.",
                                "Optional pm suspend — dims app icons until Restored; prevents auto-restart."
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = ramBoost.deepSuspendIcons,
                        enabled = !ramBoost.isBusy,
                        onCheckedChange = { vm.setDeepSuspendIcons(it) }
                    )
                }

                if (ramBoost.secondaryUsersRunning.isNotEmpty()) {
                    val userNames = ramBoost.secondaryUsersRunning.joinToString(", ") { "${it.name} (#${it.userId})" }
                    Surface(color = amber.copy(alpha = 0.14f), shape = RoundedCornerShape(12.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("مساحة نشطة بالذاكرة: $userNames", "Active space in RAM: $userNames"),
                                style = MaterialTheme.typography.labelSmall,
                                color = amber,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                onClick = {
                                    val first = ramBoost.secondaryUsersRunning.firstOrNull()
                                    if (first != null) {
                                        vm.stopSecondaryUserOrOpenSettings(first.userId) { openPrivateSpaceSettings() }
                                    } else {
                                        openPrivateSpaceSettings()
                                    }
                                }
                            ) {
                                Text(tr("قفل المساحة", "Lock Space"), maxLines = 1)
                            }
                        }
                    }
                }

                if (ramBoost.isBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        modifier = Modifier.weight(1f),
                        enabled = !ramBoost.isBusy,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        onClick = { vm.freezeBackgroundForAi(ramBoost.selectedPreset) }
                    ) {
                        Text(
                            text = when {
                                ramBoost.isBusy -> tr("جارٍ التنفيذ...", "Working...")
                                !shizuku.userServiceBound -> tr("ربط Shizuku", "Bind Shizuku")
                                else -> tr("تجميد الخلفية", "Freeze Background")
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        enabled = !ramBoost.isBusy,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        onClick = { vm.restoreFrozenApps() }
                    ) {
                        Text(
                            text = if (ramBoost.frozenApps.isNotEmpty()) {
                                tr("استعادة (${ramBoost.frozenApps.size})", "Restore (${ramBoost.frozenApps.size})")
                            } else {
                                tr("استعادة الكل", "Restore All")
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                ramBoost.statusMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = emerald
                    )
                }

                if (ramBoost.frozenApps.isNotEmpty()) {
                    val preview = ramBoost.frozenApps.take(8).joinToString(", ") { it.appLabel }
                    val extra = if (ramBoost.frozenApps.size > 8) " +${ramBoost.frozenApps.size - 8}" else ""
                    Text(
                        text = "${tr("مجمد:", "Frozen:")} $preview$extra",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // System Control & Readiness
        Card(shape = MaterialTheme.shapes.medium, modifier = Modifier.themeCardBorder()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("التحكم بالنظام وجاهزية الصلاحيات", "System Control & Readiness"), style = MaterialTheme.typography.titleMedium)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusChip(
                        label = if (accessibilityReady) tr("إمكانية الوصول مفعّلة", "Accessibility Active") else tr("تفعيل إمكانية الوصول", "Enable Accessibility"),
                        ready = accessibilityReady,
                        emerald = emerald,
                        amber = amber,
                        onClick = { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                    )
                    if (!accessibilityReady) {
                        StatusChip(
                            label = tr("فتح الإعدادات المقيدة", "Unlock Restricted (App Info)"),
                            ready = false,
                            emerald = emerald,
                            amber = amber,
                            onClick = {
                                ctx.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                                )
                            }
                        )
                    }
                    StatusChip(
                        label = if (shizuku.userServiceBound) "Shizuku uid=${shizuku.serviceUid}" else tr("ربط Shizuku", "Bind Shizuku"),
                        ready = shizuku.userServiceBound,
                        emerald = emerald,
                        amber = amber,
                        onClick = { vm.requestShizukuOrBenchmark() }
                    )
                    StatusChip(
                        label = if (isAssistantRoleHeld) tr("المساعد الافتراضي مفعّل", "Assistant Active") else tr("تعيين كمساعد افتراضي", "Set Assistant"),
                        ready = isAssistantRoleHeld,
                        emerald = emerald,
                        amber = amber,
                        onClick = { openAssistantSettings() }
                    )
                    StatusChip(
                        label = if (canOverlay) tr("الظهور فوق التطبيقات جاهز", "Overlay Ready") else tr("منح الظهور فوق التطبيقات", "Grant Overlay"),
                        ready = canOverlay,
                        emerald = emerald,
                        amber = amber,
                        onClick = {
                            if (!canOverlay) {
                                ctx.startActivity(
                                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                                )
                            }
                        }
                    )
                    StatusChip(
                        label = if (hasMic) tr("الميكروفون جاهز", "Mic Ready") else tr("منح الميكروفون", "Grant Mic"),
                        ready = hasMic,
                        emerald = emerald,
                        amber = amber,
                        onClick = {
                            val perms = buildList {
                                add(Manifest.permission.RECORD_AUDIO)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    add(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }.toTypedArray()
                            micLauncher.launch(perms)
                        }
                    )
                    StatusChip(
                        label = if (hasContacts) tr("جهات الاتصال جاهزة", "Contacts Ready") else tr("جهات الاتصال (اختياري)", "Contacts (Opt)"),
                        ready = hasContacts,
                        emerald = emerald,
                        amber = amber,
                        onClick = { micLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS)) }
                    )
                    StatusChip(
                        label = if (batteryUnrestricted) tr("البطارية غير مقيدة", "Battery Unrestricted") else tr("تحسين البطارية", "Battery Opt"),
                        ready = batteryUnrestricted,
                        emerald = emerald,
                        amber = amber,
                        onClick = {
                            runCatching { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                                .onFailure {
                                    ctx.startActivity(
                                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                                    )
                                }
                        }
                    )
                }

                Text(
                    text = tr(
                        "سجل التطبيقات المثبتة: تم رصد $installedAppsCount تطبيقاً قابلاً للفتح",
                        "Runtime App Registry: $installedAppsCount launchable apps detected"
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    OutlinedButton(
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        onClick = onOpenOnboarding
                    ) {
                        Text(tr("دليل الصلاحيات", "Permissions & Consent"))
                    }
                    OutlinedButton(
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        onClick = {
                            ctx.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                            )
                        }
                    ) {
                        Text(tr("إدارة من النظام", "Revoke in Settings"))
                    }
                }

                benchmarkBanner?.let { banner ->
                    Text(
                        text = banner,
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        color = cyan
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        onClick = { vm.requestShizukuOrBenchmark() }
                    ) {
                        Icon(PrivaIcons.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (shizuku.userServiceBound) tr("فحص Shizuku", "Ping Shizuku") else tr("ربط Shizuku", "Bind Shizuku"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        onClick = { openAssistantSettings() }
                    ) {
                        Icon(PrivaIcons.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isAssistantRoleHeld) tr("المساعد نشط", "Assistant On") else tr("تعيين المساعد", "Set Assistant"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Quick AI Features & Overlays
        Card(shape = MaterialTheme.shapes.medium, modifier = Modifier.themeCardBorder()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("ميزات المساعد العائمة", "AI Features & Overlays"), style = MaterialTheme.typography.titleMedium)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FeatureTileButton(
                        modifier = Modifier.weight(1f),
                        icon = PrivaIcons.CenterFocusStrong,
                        label = tr("رؤية الشاشة", "Screen AI"),
                        active = false,
                        amber = amber,
                        onClick = {
                            ctx.startActivity(
                                Intent(ctx, ScreenPortalActivity::class.java).apply {
                                    putExtra(ScreenPortalActivity.EXTRA_CAPTURE_VIA_SHIZUKU, true)
                                }
                            )
                        }
                    )
                    FeatureTileButton(
                        modifier = Modifier.weight(1f),
                        icon = PrivaIcons.Layers,
                        label = if (overlayRunning) tr("إيقاف الزر العائم", "Stop Bubble") else tr("الزر العائم", "Floating Pill"),
                        active = overlayRunning,
                        amber = amber,
                        onClick = {
                            if (!canOverlay) {
                                ctx.startActivity(
                                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                                )
                            } else if (overlayRunning) {
                                FloatingAssistantOverlayService.stop(ctx)
                            } else {
                                FloatingAssistantOverlayService.start(ctx)
                            }
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FeatureTileButton(
                        modifier = Modifier.weight(1f),
                        icon = PrivaIcons.Subtitles,
                        label = if (liveSubRunning) tr("إيقاف الترجمة", "Stop Subtitles") else tr("ترجمة حية", "Live Subtitles"),
                        active = liveSubRunning,
                        amber = amber,
                        onClick = {
                            when {
                                liveSubRunning -> LiveSubtitleService.stop(ctx)
                                !canOverlay -> ctx.startActivity(
                                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                                )
                                !hasMic -> {
                                    val perms = buildList {
                                        add(Manifest.permission.RECORD_AUDIO)
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            add(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    }.toTypedArray()
                                    micLauncher.launch(perms)
                                }
                                else -> LiveSubtitleService.startMicMode(ctx)
                            }
                        }
                    )
                    FeatureTileButton(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Default.Call,
                        label = if (callRunning) tr("إيقاف المترجم النصي", "Stop text translator") else tr("مترجم نصي عائم", "Floating text translator"),
                        active = callRunning,
                        amber = amber,
                        onClick = {
                            when {
                                callRunning -> CallInterpreterService.stop(ctx)
                                !canOverlay -> ctx.startActivity(
                                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                                )
                                else -> CallInterpreterService.start(ctx)
                            }
                        }
                    )
                }

                Text(
                    text = "${tr("وحدات الصوت:", "Speech Engine:")} ${vm.container.speechToTextEngine.backendLabel()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Button(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    onClick = onOpenFeatureLab
                ) {
                    Icon(PrivaIcons.SmartToy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tr("فتح وحدة تحكم الوكيل", "Open Agent & Task Console"))
                }
            }
        }

        // Local Action Log
        Card(shape = MaterialTheme.shapes.medium, modifier = Modifier.themeCardBorder()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(tr("سجل الإجراءات المحلي (${auditLogs.size})", "Local Action Log (${auditLogs.size})"), style = MaterialTheme.typography.titleMedium)
                    if (auditLogs.isNotEmpty()) {
                        TextButton(onClick = { vm.clearAuditLog() }) {
                            Text(tr("مسح السجل", "Clear Log"))
                        }
                    }
                }
                if (auditLogs.isEmpty()) {
                    Text(
                        text = tr(
                            "لا توجد إجراءات مسجلة بعد. يتم حفظ كل استدعاء للأدوات محلياً هنا.",
                            "No actions recorded yet. Every tool call, timestamp, and target app is logged locally here."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val timeFmt = remember { SimpleDateFormat("MMM d, HH:mm:ss", Locale.US) }
                    auditLogs.take(8).forEach { log ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${if (log.success) "OK" else "FAIL"} • ${log.actionName} • ${timeFmt.format(Date(log.ts))} (${log.latencyMs}ms)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (log.success) emerald else MaterialTheme.colorScheme.error
                                )
                                Text(
                                    text = log.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Tips & Resources
        Card(shape = MaterialTheme.shapes.medium, modifier = Modifier.themeCardBorder()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showGuidance = !showGuidance },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr("نصائح واستكشاف الأخطاء والروابط", "Tips, Troubleshooting & Resources"),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (showGuidance) tr("إخفاء", "Hide") else tr("عرض", "Show"),
                        style = MaterialTheme.typography.labelLarge,
                        color = cyan,
                        maxLines = 1
                    )
                }
                if (!showGuidance) {
                    Text(
                        text = tr(
                            "نصائح البطارية للواجهات الصينية، مقارنة المحلي بالسحابي، وروابط مفاتيح API.",
                            "OEM battery tips, local vs cloud trade-offs, API key links, LiteRT-LM docs."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(tr("استكشاف الأخطاء", "Troubleshooting"), style = MaterialTheme.typography.labelLarge, color = emerald)
                    GuidanceCatalog.TROUBLESHOOTING_TIPS.forEach { tip ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(tip.title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                Text(tip.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(tr("روابط مفيدة", "Helpful Links (Opens Browser)"), style = MaterialTheme.typography.labelLarge, color = cyan)
                    GuidanceCatalog.ECOSYSTEM_LINKS.forEach { link ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.url))) }
                                }
                        ) {
                            Column(Modifier.padding(10.dp)) {
                                Text(link.title, style = MaterialTheme.typography.labelMedium, color = cyan)
                                Text(link.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusChip(
    label: String,
    ready: Boolean,
    emerald: Color,
    amber: Color,
    onClick: () -> Unit
) {
    AssistChip(
        onClick = onClick,
        leadingIcon = {
            Icon(
                imageVector = if (ready) Icons.Default.CheckCircle else Icons.Default.Warning,
                contentDescription = null,
                tint = if (ready) emerald else amber,
                modifier = Modifier.size(16.dp)
            )
        },
        label = { Text(label, maxLines = 1) }
    )
}

@Composable
private fun FeatureTileButton(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    label: String,
    active: Boolean,
    amber: Color,
    onClick: () -> Unit
) {
    Button(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (active) amber else MaterialTheme.colorScheme.secondaryContainer,
            contentColor = if (active) Color.White else MaterialTheme.colorScheme.onSecondaryContainer
        ),
        onClick = onClick
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
