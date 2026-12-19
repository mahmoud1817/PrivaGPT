package com.privagpt.mobile.features.assistanttrigger

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Build
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.R
import com.privagpt.mobile.core.security.SecureKeyStore
import com.privagpt.mobile.features.superhub.SuperToolActivity
import com.privagpt.mobile.features.superhub.SuperToolId
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.tr
import kotlin.math.roundToLong

@Composable
fun AssistantShortcutsScreen(
    onBack: () -> Unit,
    showBackButton: Boolean = true
) {
    val ctx = LocalContext.current
    val container = remember { (ctx.applicationContext as PrivaGptApplication).container }
    val prefs = remember { ctx.getSharedPreferences(SecureKeyStore.PUBLIC_PREFS, Context.MODE_PRIVATE) }

    val shortcutRevision by AssistantShortcutPolicy.revision.collectAsState()
    val shortcutsEnabled = remember(ctx, shortcutRevision) { AssistantShortcutPolicy.isEnabled(ctx) }

    val a11yConnected by PrivaAccessibilityService.isConnected.collectAsState()
    val roleManager = remember { ctx.getSystemService(Context.ROLE_SERVICE) as? RoleManager }
    var isDefaultAssistant by remember {
        mutableStateOf(roleManager?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true)
    }
    LifecycleResumeEffect(ctx) {
        isDefaultAssistant = roleManager?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true
        onPauseOrDispose { }
    }

    var volUpAction by remember {
        mutableStateOf(
            ShortcutTargetAction.fromPref(
                prefs.getString(HardwareShortcutPrefs.KEY_VOL_UP_DOUBLE, null),
                ShortcutTargetAction.VOICE_ASSISTANT_INSTANT
            )
        )
    }
    var volDownAction by remember {
        mutableStateOf(
            ShortcutTargetAction.fromPref(
                prefs.getString(HardwareShortcutPrefs.KEY_VOL_DOWN_DOUBLE, null),
                ShortcutTargetAction.CIRCLE_TO_SEARCH
            )
        )
    }
    var aiKeyAction by remember {
        mutableStateOf(
            ShortcutTargetAction.fromPref(
                prefs.getString(HardwareShortcutPrefs.KEY_AI_BUTTON, null),
                ShortcutTargetAction.VOICE_ASSISTANT_INSTANT
            )
        )
    }
    var autoVoiceAssist by remember { mutableStateOf(container.keyStore.autoVoiceOnAssistantOpen) }
    var autoSpeakReply by remember { mutableStateOf(container.keyStore.autoSpeakAssistantReply) }
    var windowMs by remember {
        mutableLongStateOf(prefs.getLong(HardwareShortcutPrefs.KEY_DOUBLE_WINDOW_MS, 380L).coerceIn(220L, 650L))
    }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        isDefaultAssistant = roleManager?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true
        statusBanner = if (isDefaultAssistant) {
            "✅ PrivaGPT هو المساعد الرقمي الافتراضي الآن!"
        } else {
            "افتح إعدادات التطبيقات الافتراضية واختر PrivaGPT"
        }
    }

    fun persistActions() {
        prefs.edit()
            .putString(HardwareShortcutPrefs.KEY_VOL_UP_DOUBLE, volUpAction.name)
            .putString(HardwareShortcutPrefs.KEY_VOL_DOWN_DOUBLE, volDownAction.name)
            .putString(HardwareShortcutPrefs.KEY_AI_BUTTON, aiKeyAction.name)
            .putLong(HardwareShortcutPrefs.KEY_DOUBLE_WINDOW_MS, windowMs)
            .apply()
        statusBanner = "تم حفظ الاختصارات (${windowMs}ms) ✓"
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
            horizontalArrangement = if (showBackButton) Arrangement.SpaceBetween else Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showBackButton) {
                ToolBackButton(onBack = onBack)
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (isDefaultAssistant) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Text(
                    text = if (isDefaultAssistant) "المساعد الافتراضي" else "المساعد الافتراضي غير مفعّل",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isDefaultAssistant) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        Text("استبدال المساعد الذكي واختصارات الأزرار", style = MaterialTheme.typography.titleLarge)

        AssistantShortcutMasterToggle(Modifier.fillMaxWidth())

        statusBanner?.let {
            Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }

        Card(shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("وصول سريع من أي شاشة", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("يبقى الزر العائم ظاهرًا بعد العودة إلى الشاشة الرئيسية. لا يعمل الميكروفون إلا عند فتح المساعد.", style = MaterialTheme.typography.bodySmall)
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        ctx.startActivity(AssistantPopupActivity.newVoiceEntryIntent(ctx, autoStartVoice = false))
                    }
                ) { Text("افتح المساعد وثبّت الزر العائم") }
                FilledTonalButton(
                    enabled = shortcutsEnabled,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        statusBanner = "إذا لم يظهر طلب الإضافة، فافتح وضع تعديل الإعدادات السريعة واختر PrivaGPT AI"
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            runCatching {
                                val manager = ctx.getSystemService(StatusBarManager::class.java)
                                manager?.requestAddTileService(
                                    ComponentName(ctx, VoiceAssistantTileService::class.java),
                                    "PrivaGPT AI",
                                    Icon.createWithResource(ctx, R.drawable.ic_launcher_foreground),
                                    ctx.mainExecutor
                                ) { code ->
                                    statusBanner = when (code) {
                                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "تمت إضافة البلاطة"
                                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "البلاطة موجودة في الإعدادات السريعة بالفعل"
                                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> "ما تمت إضافة البلاطة"
                                        else -> "افتح تعديل لوحة الإعدادات السريعة لإضافة PrivaGPT AI"
                                    }
                                }
                            }
                        }
                    }
                ) { Text("أضف بلاطة المساعد للإعدادات السريعة") }
                OutlinedButton(
                    enabled = shortcutsEnabled,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val accepted = runCatching {
                            val mgr = ctx.getSystemService(ShortcutManager::class.java)
                            if (mgr?.isRequestPinShortcutSupported != true) false
                            else mgr.requestPinShortcut(
                                ShortcutInfo.Builder(ctx, "priva_voice_home")
                                    .setShortLabel("PrivaGPT AI")
                                    .setIcon(Icon.createWithResource(ctx, R.mipmap.ic_launcher))
                                    .setIntent(AssistantPopupActivity.newSystemVoiceEntryIntent(ctx, autoStartVoice = true))
                                    .build(),
                                null
                            )
                        }.getOrDefault(false)
                        statusBanner = if (accepted) "أكد إضافة الاختصار من الشاشة الرئيسية"
                        else "مشغل الشاشة الرئيسية لا يدعم طلب إضافة الاختصار"
                    }
                ) { Text("أضف اختصار المساعد على الشاشة الرئيسية") }
                if (showBackButton) {
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { SuperToolActivity.launch(ctx, SuperToolId.WIDGETS_GALLERY) }
                    ) { Text("الويدجيتس واختصارات الترجمة ودائرة البحث") }
                }
            }
        }

        CommandTriggerEditor()

        // 1. Replace System Digital Assistant (Google Assistant / Gemini / YOYO)
        Card(shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "1️⃣ استبدال المساعد الافتراضي بالنظام (Default Assistant)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "إذا كان النظام يدعم استدعاء المساعد الافتراضي، فقد يفتح زر التشغيل أو إيماءة زاوية الشاشة PrivaGPT. في بعض أجهزة Honor، يقتصر هذا الاختصار على مساعد الشركة؛ استخدم الزر العائم أو بلاطة الإعدادات السريعة بدلًا منه.",
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content)
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = {
                            val req = roleManager?.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT)
                            if (req != null) {
                                runCatching { roleLauncher.launch(req) }
                                    .onFailure {
                                        runCatching { ctx.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }
                                    }
                            } else {
                                runCatching { ctx.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }
                            }
                        }
                    ) {
                        Text(
                            if (isDefaultAssistant) "✓ المساعد الافتراضي مفعّل" else "🤖 تعيين كمساعد افتراضي",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        onClick = {
                            runCatching { ctx.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }
                                .onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) } }
                        }
                    ) {
                        Text("إعدادات النظام", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        ShortcutDispatcher.dispatch(ctx, ShortcutTargetAction.SCREEN_GEMINI_LIVE)
                    }
                ) {
                    Text("🎙️ فتح المساعد واختيار قراءة الشاشة")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("🎙️ تشغيل الميكروفون فور استدعاء المساعد", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Switch(
                        checked = autoVoiceAssist,
                        onCheckedChange = {
                            autoVoiceAssist = it
                            container.keyStore.autoVoiceOnAssistantOpen = it
                        }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("🔊 نطق ردود المساعد صوتياً تلقائياً", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Switch(
                        checked = autoSpeakReply,
                        onCheckedChange = {
                            autoSpeakReply = it
                            container.keyStore.autoSpeakAssistantReply = it
                        }
                    )
                }
            }
        }

        // 2. Accessibility Key Interceptor Card (Double Volume Up / Down + AI Button)
        Card(shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "2️⃣ اختصارات الأزرار الفعلية (تعلية/خفض الصوت وزر AI)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                if (!shortcutsEnabled) {
                    Text(
                        tr("اختصارات الأزرار موقوفة. التعيينات محفوظة وهترجع لما تشغّلها من جديد.",
                            "Key shortcuts are paused. Your mappings are saved and apply when you resume."),
                        style = MaterialTheme.typography.bodySmall
                    )
                } else if (!a11yConnected) {
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "يتطلب الضغط مرتين على زر مستوى الصوت تفعيل خدمة PrivaGPT من إعدادات إمكانية الوصول. يمكنك استخدام الزر العائم أو البلاطة من دون هذا الإذن.",
                                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        ctx.startActivity(
                                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                                        )
                                    }
                                ) { Text("معلومات التطبيق", style = MaterialTheme.typography.labelSmall) }
                                Button(
                                    onClick = { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                                ) { Text("تفعيل Accessibility", style = MaterialTheme.typography.labelSmall) }
                            }
                        }
                    }
                } else {
                    Text(
                        text = "إمكانية الوصول مفعّلة. جرّب الاختصار للتأكد إن جهازك بيمرر ضغطات الأزرار للتطبيق.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                ShortcutPickerRow(
                    title = "🔊 ضغطتين زر تعلية الصوت (Vol + × 2)",
                    selected = volUpAction,
                    onSelect = {
                        volUpAction = it
                        persistActions()
                    }
                )
                ShortcutPickerRow(
                    title = "🔉 ضغطتين زر خفض الصوت (Vol - × 2)",
                    selected = volDownAction,
                    onSelect = {
                        volDownAction = it
                        persistActions()
                    }
                )
                ShortcutPickerRow(
                    title = "🤖 زر الـ AI / البحث المخصص بالهاتف",
                    selected = aiKeyAction,
                    onSelect = {
                        aiKeyAction = it
                        persistActions()
                    }
                )

                Text("سرعة الضغطتين (Double-Press Window): ${windowMs}ms", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = windowMs.toFloat(),
                    onValueChange = { windowMs = it.roundToLong().coerceIn(220L, 650L) },
                    onValueChangeFinished = { persistActions() },
                    valueRange = 220f..650f
                )
            }
        }

        // 3. Hardware AI Key & Power Key OEM Guide (Honor MagicOS / Samsung / Pixel)
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("📱 ربط زر الـ AI أو الباور في أجهزة Honor / Android", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "ابحث عن «الاختصارات والإيماءات» في إعدادات Honor إذا كان جهازك يدعم إيماءة زر التشغيل. تخصّص بعض الإصدارات زر الذكاء الاصطناعي لمساعد الشركة. في هذه الحالة، استخدم الزر العائم أو بلاطة PrivaGPT AI أو اختصار الشاشة الرئيسية.",
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content)
                )
            }
        }
    }
}

/** Shared switch for Assistant Shortcuts and the dashboard. Leaves the Android role unchanged. */
@Composable
fun AssistantShortcutMasterToggle(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val revision by AssistantShortcutPolicy.revision.collectAsState()
    val enabled = remember(context, revision) { AssistantShortcutPolicy.isEnabled(context) }
    var saveFailed by remember { mutableStateOf(false) }
    val title = tr("اختصارات المساعد", "Assistant shortcuts")
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (enabled) tr("مفعّلة", "On") else tr("موقوفة", "Paused"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = { saveFailed = !AssistantShortcutPolicy.setEnabled(context, it) },
                    modifier = Modifier.semantics { contentDescription = title }
                )
            }
            Text(
                tr("يشمل أزرار الجهاز وإيماءة النظام والزر العائم وبلاطة الإعدادات السريعة واختصارات الشاشة الرئيسية. يمكنك فتح المساعد من داخل التطبيق.",
                    "Includes hardware keys, system gesture, and the Assistant’s floating button, tile and home shortcuts. In-app Assistant stays available."),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            if (!enabled) {
                Text(
                    tr("اختيار المساعد الافتراضي في أندرويد ما بيتغيّرش من هنا.",
                        "This does not change Android’s default assistant assignment."),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (saveFailed) {
                Text(
                    tr("تعذّر حفظ الإعداد. حاول مجددًا.", "Could not save the setting. Try again."),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun ShortcutPickerRow(
    title: String,
    selected: ShortcutTargetAction,
    onSelect: (ShortcutTargetAction) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ShortcutTargetAction.entries.forEach { opt ->
                FilterChip(
                    selected = selected == opt,
                    onClick = { onSelect(opt) },
                    label = { Text(opt.titleAr, style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                )
            }
        }
    }
}
