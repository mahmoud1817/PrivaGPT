package com.privagpt.mobile.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.privagpt.mobile.BuildConfig
import com.privagpt.mobile.data.db.PrivaDatabase
import com.privagpt.mobile.features.assistanttrigger.AssistantShortcutsScreen
import com.privagpt.mobile.features.keyboardtranslate.TranslationKeyboardService
import com.privagpt.mobile.features.magicportal.FloatingSmartPortalRail
import com.privagpt.mobile.features.privacy.PrivacyCenterScreen
import com.privagpt.mobile.features.superhub.SuperToolId
import com.privagpt.mobile.features.superhub.UnifiedToolCatalog
import com.privagpt.mobile.features.widgets.WidgetsGalleryScreen
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import com.privagpt.mobile.service.overlay.FloatingAssistantOverlayService
import com.privagpt.mobile.ui.PrivaViewModel
import com.privagpt.mobile.ui.theme.*

internal enum class SettingsPage {
    INDEX, LANGUAGE, APPEARANCE, ENGINE, LOCAL_MODELS, ROLES, PROVIDER, ASSISTANT_PRIVACY,
    PRIVACY, PERMISSIONS, SHORTCUTS, KEYBOARD, NOTIFICATIONS, DEVICE, WIDGETS, VOICE, OCR, TOOLS, FLOATING;

    fun enginePanel(): EngineSettingsPanel? = when (this) {
        ENGINE -> EngineSettingsPanel.MODE
        LOCAL_MODELS -> EngineSettingsPanel.LOCAL
        ROLES -> EngineSettingsPanel.ROLES
        PROVIDER -> EngineSettingsPanel.PROVIDER
        ASSISTANT_PRIVACY -> EngineSettingsPanel.ASSISTANT_PRIVACY
        else -> null
    }

    companion object {
        fun fromSetupRequest(request: String?): SettingsPage = when (request) {
            AssistantSetupSection.ENGINE.name -> ENGINE
            AssistantSetupSection.PERMISSIONS.name -> PERMISSIONS
            AssistantSetupSection.SHORTCUTS.name -> SHORTCUTS
            AssistantSetupSection.KEYBOARD.name -> KEYBOARD
            AssistantSetupSection.NOTIFICATIONS.name -> NOTIFICATIONS
            else -> INDEX
        }
    }
}

@Composable
internal fun SystemSettingsHubScreen(
    vm: PrivaViewModel,
    onOpenChat: () -> Unit,
    onOpenTool: (String) -> Unit,
    initialSection: String? = null,
    onConsumeInitialSection: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val theme = LocalAppearance.current
    val language = LocalAppLanguageSelection.current
    val reducedMotion = LocalReducedMotion.current
    val ocrSupported = BuildConfig.PRIVA_OFFLINE_OCR && Build.VERSION.SDK_INT >= 35
    var page by rememberSaveable { mutableStateOf(SettingsPage.fromSetupRequest(initialSection)) }
    val back: () -> Unit = { page = SettingsPage.INDEX }
    BackHandler(enabled = page != SettingsPage.INDEX, onBack = back)
    LaunchedEffect(initialSection) {
        if (initialSection != null) {
            page = SettingsPage.fromSetupRequest(initialSection)
            onConsumeInitialSection()
        }
    }

    PrivaDestinationTransition(page.ordinal, Modifier.fillMaxSize()) { index ->
        val current = SettingsPage.entries[index]
        when (current) {
            SettingsPage.INDEX -> SettingsSectionContent {
                Text("PrivaGPT", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                Text(tr("الإعدادات", "Settings"), style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold)
                Text(tr("واجهة التطبيق، النماذج، الخصوصية، والأدوات في مكان واحد.",
                    "Interface, models, privacy and tool settings in one place."), color = MaterialTheme.colorScheme.onSurfaceVariant)

                SectionLabel(tr("اللغة والواجهة", "Language & interface"))
                SettingsRow(SettingsPage.LANGUAGE, tr(
                    when (language) { "ar" -> "العربية"; "en" -> "الإنجليزية"; else -> "حسب لغة النظام" },
                    when (language) { "ar" -> "Arabic"; "en" -> "English"; else -> "Follows system language" }
                ), PrivaIcons.Layers) { page = it }
                SettingsRow(SettingsPage.APPEARANCE, appearanceThemeLabel(theme), PrivaIcons.AutoAwesome) { page = it }

                SectionLabel(tr("النماذج والاتصال", "Models & connection"))
                SettingsRow(SettingsPage.ENGINE, tr("المحلي والسحابي والهجين", "Local, cloud and hybrid"), PrivaIcons.Memory) { page = it }
                SettingsRow(SettingsPage.LOCAL_MODELS, tr("الاستيراد والتحميل وتفريغ الذاكرة وضبط الأداء", "Import, load, unload and tune models"), PrivaIcons.Memory) { page = it }
                SettingsRow(SettingsPage.ROLES, tr("تعيين نموذج للترجمة أو الملفات أو مهام أخرى", "Assign a model to translation, files or other tasks"), PrivaIcons.AutoAwesome) { page = it }
                SettingsRow(SettingsPage.PROVIDER, tr("عنوان المزوّد والمفتاح ومعرّف النموذج واختبار الاتصال", "Endpoint, API key, model ID and connection test"), PrivaIcons.Layers) { page = it }
                if (ocrSupported) SettingsRow(SettingsPage.OCR, tr("بيانات اللغة لقراءة ملفات PDF الممسوحة على الجهاز", "Language data for on-device reading of scanned PDFs"), PrivaIcons.Layers) { page = it }

                SectionLabel(tr("الصوت والأدوات", "Voice & tools"))
                SettingsRow(SettingsPage.VOICE, tr("معاينة أصوات القراءة المحلية واختيارها لكل لغة", "Preview and choose installed offline playback voices"), PrivaIcons.SmartToy) { page = it }
                SettingsRow(SettingsPage.FLOATING, tr("إظهار زر المساعد فوق التطبيقات أو إخفاؤه", "Show or hide the floating assistant button"), PrivaIcons.AutoAwesome) { page = it }
                SettingsRow(SettingsPage.SHORTCUTS, tr("زر المساعد والضغط المزدوج على زر الصوت", "Assistant button and volume double-press"), PrivaIcons.SmartToy) { page = it }
                SettingsRow(SettingsPage.KEYBOARD, tr("التفعيل واختيار اللوحة ونموذج الترجمة", "Enable the keyboard and configure its translation model"), PrivaIcons.Layers) { page = it }
                SettingsRow(SettingsPage.WIDGETS, tr("معرض الأدوات المصغّرة والتثبيت", "Browse and pin home-screen widgets"), PrivaIcons.Dashboard) { page = it }
                SettingsRow(SettingsPage.TOOLS, tr("الترجمة، الشاشة، المكالمات، والردود", "Translation, screen, calls and replies"), PrivaIcons.AutoAwesome) { page = it }

                SectionLabel(tr("الخصوصية والنظام", "Privacy & system"))
                SettingsRow(SettingsPage.PRIVACY, tr("الوضع المحلي فقط والسجل والذاكرة الاختيارية", "Local-only mode, logs and optional memory"), PrivaIcons.AutoAwesome) { page = it }
                SettingsRow(SettingsPage.ASSISTANT_PRIVACY, tr("سياق المهام وإخفاء البيانات الحساسة", "Task context and sensitive-data redaction"), PrivaIcons.SmartToy) { page = it }
                SettingsRow(SettingsPage.PERMISSIONS, tr("الأذونات المطلوبة لكل ميزة", "Review access required by each feature"), PrivaIcons.Dashboard) { page = it }
                SettingsRow(SettingsPage.NOTIFICATIONS, tr("إذن قراءة الإشعارات لملخّص الإشعارات", "Android access for notification summaries"), PrivaIcons.SmartToy) { page = it }
                SettingsRow(SettingsPage.DEVICE, tr("الذاكرة والبطارية وحالة الجهاز", "Memory, battery and device status"), PrivaIcons.Memory) { page = it }
            }
            SettingsPage.PRIVACY -> {
                val database = remember(ctx) { PrivaDatabase.getInstance(ctx) }
                PrivacyCenterScreen(database = database, onBack = back)
            }
            SettingsPage.PERMISSIONS -> OnboardingScreen(vm, onClose = back,
                onOpenEngine = { page = SettingsPage.ENGINE }, onOpenChat = onOpenChat, permissionsOnly = true)
            SettingsPage.SHORTCUTS -> AssistantShortcutsScreen(onBack = back)
            SettingsPage.WIDGETS -> WidgetsGalleryScreen(onBack = back)
            SettingsPage.DEVICE -> Column(Modifier.fillMaxSize()) {
                SettingsBack(back)
                Box(Modifier.weight(1f)) {
                    DashboardScreen(vm = vm, onOpenFeatureLab = { onOpenTool(UnifiedToolCatalog.KEY_OS_AGENT_CONSOLE) },
                        onOpenOnboarding = { page = SettingsPage.PERMISSIONS })
                }
            }
            else -> {
                val enginePanel = current.enginePanel()
                if (enginePanel != null) {
                    val effectivePanel = if (current == SettingsPage.ENGINE) EngineSettingsPanel.ALL else enginePanel
                    Column(Modifier.fillMaxSize()) {
                        SettingsBack(back)
                        Box(Modifier.weight(1f)) { key(effectivePanel) { AiEngineScreen(vm, effectivePanel) } }
                    }
                } else SettingsSectionContent {
                    SettingsBack(back)
                    Text(pageTitle(current), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    when (current) {
                        SettingsPage.LANGUAGE -> LanguageChoices(language, isArabicUi()) { setInterfaceLanguage(ctx, it) }
                        SettingsPage.APPEARANCE -> {
                            Text(tr("تُطبّق اختياراتك فورًا وتُحفظ على الجهاز.", "Changes apply immediately and are saved on this device."))
                            ThemeChoices(theme) { setInterfaceTheme(ctx, it) }
                            val reduceLabel = tr("تقليل الحركة", "Reduce motion")
                            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                                Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(reduceLabel, style = MaterialTheme.typography.titleSmall)
                                        Text(tr("يوقف الحركات الإضافية دون تغيير الألوان.", "Skip extra motion without changing colors."),
                                            style = MaterialTheme.typography.bodySmall)
                                    }
                                    Switch(checked = reducedMotion, onCheckedChange = { setReducedMotion(ctx, it) },
                                        modifier = Modifier.semantics { contentDescription = reduceLabel })
                                }
                            }
                        }
                        SettingsPage.VOICE -> SettingsVoicePanel()
                        SettingsPage.FLOATING -> SettingsFloatingAssistant()
                        SettingsPage.NOTIFICATIONS -> SettingsNotificationPanel(onOpenTool)
                        SettingsPage.KEYBOARD -> SettingsKeyboardPanel { page = SettingsPage.ROLES }
                        SettingsPage.OCR -> SettingsOcrPanel(vm, ocrSupported)
                        SettingsPage.TOOLS -> SettingsToolLinks(onOpenTool)
                        else -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionContent(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

@Composable
private fun SettingsBack(onBack: () -> Unit) {
    TextButton(onClick = onBack, modifier = Modifier.padding(horizontal = 6.dp)) {
        Text(tr("رجوع إلى الإعدادات", "Back to Settings"))
    }
}

@Composable
private fun SectionLabel(title: String) {
    Text(title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun SettingsRow(page: SettingsPage, subtitle: String, icon: ImageVector, onOpen: (SettingsPage) -> Unit) {
    Surface(onClick = { onOpen(page) }, modifier = Modifier.fillMaxWidth().testTag("settings-${page.name}"),
        shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(pageTitle(page), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun pageTitle(page: SettingsPage): String = when (page) {
    SettingsPage.INDEX -> tr("الإعدادات", "Settings")
    SettingsPage.LANGUAGE -> tr("لغة التطبيق", "App language")
    SettingsPage.APPEARANCE -> tr("المظهر وتقليل الحركة", "Appearance & motion")
    SettingsPage.ENGINE -> tr("وضع تشغيل الذكاء", "AI routing mode")
    SettingsPage.LOCAL_MODELS -> tr("النماذج المحلية والأداء", "Local models & performance")
    SettingsPage.ROLES -> tr("النماذج حسب المهمة", "Models by task")
    SettingsPage.PROVIDER -> tr("المزوّد السحابي والشبكة المحلية", "Cloud & LAN provider")
    SettingsPage.ASSISTANT_PRIVACY -> tr("سياق المساعد وحماية البيانات", "Assistant context & data protection")
    SettingsPage.PRIVACY -> tr("مركز الخصوصية", "Privacy center")
    SettingsPage.PERMISSIONS -> tr("الصلاحيات", "Permissions")
    SettingsPage.SHORTCUTS -> tr("اختصارات المساعد", "Assistant shortcuts")
    SettingsPage.KEYBOARD -> tr("لوحة مفاتيح PrivaGPT", "PrivaGPT keyboard")
    SettingsPage.NOTIFICATIONS -> tr("الإشعارات", "Notifications")
    SettingsPage.DEVICE -> tr("الجهاز والأداء", "Device & performance")
    SettingsPage.WIDGETS -> tr("أدوات الشاشة الرئيسية المصغّرة", "Home-screen widgets")
    SettingsPage.VOICE -> tr("صوت القراءة والنطق", "Playback & reading voice")
    SettingsPage.FLOATING -> tr("المساعد العائم", "Floating assistant")
    SettingsPage.OCR -> tr("القراءة الضوئية المحلية", "Offline OCR")
    SettingsPage.TOOLS -> tr("ضبط الأدوات", "Tool controls")
}

@Composable
private fun SettingsFloatingAssistant() {
    val ctx = LocalContext.current
    val running by FloatingAssistantOverlayService.isRunning.collectAsState()
    val a11yReady by PrivaAccessibilityService.isConnected.collectAsState()
    var overlayAllowed by remember { mutableStateOf(Settings.canDrawOverlays(ctx)) }
    var tooltipEnabled by remember { mutableStateOf(FloatingSmartPortalRail.isEnabled(ctx)) }
    var copyTriggerEnabled by remember { mutableStateOf(FloatingSmartPortalRail.isCopyTriggerEnabled(ctx)) }
    var openFailed by remember { mutableStateOf(false) }
    var toggleFailed by remember { mutableStateOf(false) }
    val emerald = themeEmerald()
    val amber = themeAmber()
    LifecycleResumeEffect(ctx) {
        overlayAllowed = Settings.canDrawOverlays(ctx)
        tooltipEnabled = FloatingSmartPortalRail.isEnabled(ctx)
        copyTriggerEnabled = FloatingSmartPortalRail.isCopyTriggerEnabled(ctx)
        onPauseOrDispose { }
    }
    Text(tr("يعرض زر المساعد فوق التطبيقات والشريط العائم الفوري عند تحديد أو نسخ النص في التطبيقات غير الحساسة.",
        "Controls the floating assistant button and instant floating tooltip for selected or copied text in non-sensitive apps."))

    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("حالة الصلاحيات المطلوبة", "Required Permissions Status"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(tr("خدمة إمكانية الوصول (Accessibility)", "Accessibility Service"), style = MaterialTheme.typography.bodySmall)
                Text(
                    if (a11yReady) tr("✓ مفعّلة", "✓ Active") else tr("⚠ غير مفعّلة", "⚠ Off"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (a11yReady) emerald else amber
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(tr("الظهور فوق التطبيقات (Overlay)", "Display Over Other Apps"), style = MaterialTheme.typography.bodySmall)
                Text(
                    if (overlayAllowed) tr("✓ ممنوح", "✓ Granted") else tr("⚠ غير ممنوح", "⚠ Not granted"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (overlayAllowed) emerald else amber
                )
            }
            if (!a11yReady) {
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        openFailed = runCatching {
                            ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }.isFailure
                    }
                ) { Text(tr("تفعيل خدمة إمكانية الوصول", "Open Accessibility Settings")) }
            }
            if (!overlayAllowed) {
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        openFailed = runCatching {
                            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                        }.isFailure
                    }
                ) { Text(tr("إدارة إذن الظهور فوق التطبيقات", "Manage Display Over Other Apps")) }
            }
        }
    }

    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(tr("الشريط العائم الفوري فوق التحديد", "Instant Floating Tooltip"), style = MaterialTheme.typography.titleSmall)
                    Text(tr("أزرار ترجمة • إعادة صياغة • تلخيص • اسأل AI فوق النص المحدد (محظور عن البنوك وكلمات المرور).",
                        "Shows Translate • Rewrite • Summarize • Ask AI pills over selected text (blocked in banking & password fields)."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = tooltipEnabled, onCheckedChange = {
                    tooltipEnabled = it
                    FloatingSmartPortalRail.setEnabled(ctx, it)
                })
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(tr("مشغّل فوري عند النسخ (Copy) فوق المتصفحات", "Instant Copy Trigger over Browsers"), style = MaterialTheme.typography.titleSmall)
                    Text(tr("يُظهر الشريط العائم فوراً عند نسخ نص في Chrome أو Firefox أو WebView.",
                        "Displays the tooltip right after copying text in Chrome, Firefox, or WebViews."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = copyTriggerEnabled, enabled = tooltipEnabled, onCheckedChange = {
                    copyTriggerEnabled = it
                    FloatingSmartPortalRail.setCopyTriggerEnabled(ctx, it)
                })
            }
        }
    }

    OutlinedButton(enabled = overlayAllowed || running, onClick = {
        toggleFailed = runCatching {
            if (running) FloatingAssistantOverlayService.stop(ctx)
            else if (Settings.canDrawOverlays(ctx)) FloatingAssistantOverlayService.start(ctx)
            else overlayAllowed = false
        }.isFailure
    }) { Text(if (running) tr("إخفاء الزر العائم", "Hide floating button") else tr("إظهار الزر العائم", "Show floating button")) }
    if (toggleFailed) Text(tr("تعذّر تغيير حالة المساعد العائم.", "Could not change the floating assistant state."),
        color = MaterialTheme.colorScheme.error)
    if (openFailed) Text(tr("افتح إذن «الظهور فوق التطبيقات» أو «إمكانية الوصول» من إعدادات Android.",
        "Open Display over other apps or Accessibility in Android settings."), color = MaterialTheme.colorScheme.error)
}

@Composable
private fun SettingsNotificationPanel(onOpenTool: (String) -> Unit) {
    val ctx = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    Text(tr("يمكنك منح إذن الوصول الاختياري لملخّص الإشعارات أو سحبه من إعدادات Android.",
        "Grant or revoke optional notification access for the app’s notification digest."))
    OutlinedButton(onClick = {
        failed = runCatching { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }.isFailure
    }) { Text(tr("فتح الوصول إلى الإشعارات", "Open notification access")) }
    if (failed) Text(tr("ابحث عن «الوصول إلى الإشعارات» في إعدادات جهازك.",
        "Search your device’s settings for Notification access."), color = MaterialTheme.colorScheme.error)
    OutlinedButton(onClick = { onOpenTool(UnifiedToolCatalog.KEY_SMART_NOTIFS) }) {
        Text(tr("فتح خيارات ملخّص الإشعارات", "Open notification digest controls"))
    }
}

@Composable
private fun SettingsKeyboardPanel(onOpenRoles: () -> Unit) {
    val ctx = LocalContext.current
    val ime = remember(ctx) { ctx.getSystemService(InputMethodManager::class.java) }
    var enabled by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(ime) {
        enabled = ime?.enabledInputMethodList?.any {
            it.serviceInfo.packageName == ctx.packageName && it.serviceInfo.name == TranslationKeyboardService::class.java.name
        } == true
        onPauseOrDispose { }
    }
    Text(tr("فعّل اللوحة في Android ثم اخترها. من شريط الترجمة في اللوحة يمكنك تغيير لغتي المصدر والهدف لكل مسودة.",
        "Enable the keyboard in Android, then select it. Use its translation bar to change source and target languages for a draft."))
    OutlinedButton(onClick = { failed = runCatching { ctx.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }.isFailure }) {
        Text(if (enabled) tr("لوحة المفاتيح مفعّلة · إدارة", "Keyboard enabled · Manage")
            else tr("تفعيل اللوحة من إعدادات Android", "Enable keyboard in Android settings"))
    }
    OutlinedButton(enabled = enabled, onClick = { failed = runCatching { requireNotNull(ime).showInputMethodPicker() }.isFailure }) {
        Text(tr("اختيار لوحة المفاتيح الحالية", "Choose active keyboard"))
    }
    SettingsKeyboardDefaults()
    TextButton(onClick = onOpenRoles) { Text(tr("تعيين نموذج للترجمة", "Assign a translation model")) }
    if (failed) Text(tr("تعذّر فتح القائمة. افتح إعدادات Android وابحث عن «لوحة المفاتيح».",
        "Could not open the menu. Search Android settings for Keyboard."), color = MaterialTheme.colorScheme.error)
}

@Composable
private fun SettingsOcrPanel(vm: PrivaViewModel, supported: Boolean) {
    if (!supported) return
    val state by vm.filesQaState.collectAsState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.take(2).forEach(vm::installOcrModel)
    }
    Text(tr("يمكن إضافة بيانات اللغة العربية والإنجليزية للقراءة الضوئية على الجهاز.",
        "Add Arabic and English language data for on-device OCR."))
    OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !state.importingFiles) {
        Text(tr("إضافة بيانات لغة للقراءة الضوئية", "Add OCR language data"))
    }
    state.importStatus?.let { Text(it) }
}

@Composable
private fun SettingsToolLinks(onOpenTool: (String) -> Unit) {
    Text(tr("اختصارات سريعة للوحدات الأساسية في Developer Preview.",
        "Quick shortcuts to core modules in Developer Preview."))
    listOf(
        SuperToolId.CIRCLE_TO_SEARCH.id,
        UnifiedToolCatalog.KEY_WHISPER_SRT_STUDIO,
        UnifiedToolCatalog.KEY_OS_AGENT_CONSOLE,
        UnifiedToolCatalog.KEY_PHOTO_STUDIO,
        SuperToolId.APP_INSPECTOR.id
    ).forEach { key ->
        val tool = AssistantToolOrganization.find(key) ?: return@forEach
        OutlinedButton(onClick = { onOpenTool(key) }, modifier = Modifier.fillMaxWidth()) {
            Text(tool.title(isArabicUi()))
        }
    }
}
