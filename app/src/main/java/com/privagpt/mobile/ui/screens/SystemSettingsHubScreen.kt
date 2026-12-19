package com.privagpt.mobile.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.privagpt.mobile.BuildConfig
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.core.privacy.PrivacyFirewall
import com.privagpt.mobile.data.db.PrivaDatabase
import com.privagpt.mobile.features.assistanttrigger.AssistantShortcutsScreen
import com.privagpt.mobile.features.engine.ModelUnloadState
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
import java.util.Locale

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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SystemSettingsHubScreen(
    vm: PrivaViewModel,
    onOpenChat: () -> Unit,
    onOpenTool: (String) -> Unit,
    initialSection: String? = null,
    onConsumeInitialSection: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val isAr = isArabicUi()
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

    val config by vm.engineConfig.collectAsState()
    val profile by vm.hardwareProfile.collectAsState()
    val runtime by vm.localRuntimeState.collectAsState()
    val modelUnload by vm.modelUnloadState.collectAsState()
    val ragDocs by vm.ragDocuments.collectAsState()
    val localOnly by PrivacyFirewall.enabled.collectAsState()
    val a11yReady by PrivaAccessibilityService.isConnected.collectAsState()

    val emerald = themeEmerald()
    val cyan = themeCyan()
    val amber = themeAmber()
    val crimson = themeCrimson()

    val ime = remember(ctx) { ctx.getSystemService(InputMethodManager::class.java) }
    var keyboardEnabled by remember { mutableStateOf(false) }
    var overlayAllowed by remember { mutableStateOf(Settings.canDrawOverlays(ctx)) }
    var tooltipEnabled by remember { mutableStateOf(FloatingSmartPortalRail.isEnabled(ctx)) }
    var copyTriggerEnabled by remember { mutableStateOf(FloatingSmartPortalRail.isCopyTriggerEnabled(ctx)) }
    var tempCacheBytes by remember { mutableLongStateOf(vm.computeTempCacheBytes(ctx)) }
    var storageNote by remember { mutableStateOf<String?>(null) }

    var showConfirmClearCache by remember { mutableStateOf(false) }
    var showConfirmResetCloud by remember { mutableStateOf(false) }
    var showConfirmUnloadRam by remember { mutableStateOf(false) }

    var expandEngine by rememberSaveable { mutableStateOf(true) }
    var expandAdvancedGen by rememberSaveable { mutableStateOf(false) }
    var expandAppearance by rememberSaveable { mutableStateOf(true) }
    var expandSystem by rememberSaveable { mutableStateOf(true) }
    var expandPrivacy by rememberSaveable { mutableStateOf(true) }

    LifecycleResumeEffect(ctx, ime) {
        keyboardEnabled = ime?.enabledInputMethodList?.any {
            it.serviceInfo.packageName == ctx.packageName &&
                it.serviceInfo.name == TranslationKeyboardService::class.java.name
        } == true
        overlayAllowed = Settings.canDrawOverlays(ctx)
        tooltipEnabled = FloatingSmartPortalRail.isEnabled(ctx)
        copyTriggerEnabled = FloatingSmartPortalRail.isCopyTriggerEnabled(ctx)
        tempCacheBytes = vm.computeTempCacheBytes(ctx)
        onPauseOrDispose { }
    }

    PrivaDestinationTransition(page.ordinal, Modifier.fillMaxSize()) { index ->
        val current = SettingsPage.entries[index]
        when (current) {
            SettingsPage.INDEX -> SettingsSectionContent {
                Text(
                    "PrivaGPT",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge
                )
                Text(
                    tr("الإعدادات", "Settings"),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    tr(
                        "تحكم كامل وفعلي في المحرك، المظهر، خدمات النظام، الخصوصية، والتخزين.",
                        "Real controls for AI engine, appearance, system services, privacy, and storage."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                config.feedbackMessage?.let { msg ->
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                // ───────────────────────────────────────────────────────────────
                // 1) AI Engine & Models
                // ───────────────────────────────────────────────────────────────
                SettingsSectionCard(
                    title = tr("1. محرك الذكاء والنماذج", "1. AI Engine & Models"),
                    subtitle = "${config.activeMode.localizedTitle(isAr)} • ${
                        when (config.activeMode) {
                            PreferredAiMode.LOCAL_GGUF -> runtime.loadedModelName.ifBlank {
                                tr("محلي جاهز للإعداد", "Local ready to configure")
                            }
                            else -> config.apiModel.ifBlank { tr("اضبط نموذج API", "Configure API model") }
                        }
                    }",
                    icon = PrivaIcons.Memory,
                    expanded = expandEngine,
                    onToggle = { expandEngine = !expandEngine }
                ) {
                    Text(
                        tr("الوضع الافتراضي للتشغيل", "Default AI Routing Mode"),
                        style = MaterialTheme.typography.labelLarge,
                        color = cyan
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PreferredAiMode.entries.forEach { mode ->
                            FilterChip(
                                selected = config.activeMode == mode,
                                onClick = { vm.setAiMode(mode) },
                                label = { Text(mode.localizedTitle(isAr)) }
                            )
                        }
                    }

                    SettingsRow(
                        page = SettingsPage.PROVIDER,
                        subtitle = tr(
                            "Google AI Studio • Ollama / LAN • OpenAI-Compatible • /models • حفظ واختبار الاتصال",
                            "Google AI Studio • Ollama / LAN • OpenAI-Compatible • /models • Save & Test"
                        ),
                        icon = PrivaIcons.Layers
                    ) { page = it }

                    SettingsRow(
                        page = SettingsPage.LOCAL_MODELS,
                        subtitle = tr(
                            "الاستيراد، الاختيار، التحميل، تفريغ RAM، ومسح KV Cache",
                            "Import, select, load, unload RAM, and clear KV Cache"
                        ),
                        icon = PrivaIcons.Memory
                    ) { page = it }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            enabled = runtime.loadedModelPath != null && modelUnload != ModelUnloadState.WAITING,
                            onClick = { showConfirmUnloadRam = true }
                        ) {
                            Text(tr("تفريغ RAM", "Unload RAM"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = { vm.clearLocalContextCache() }
                        ) {
                            Text(tr("مسح KV Cache", "Clear KV Cache"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    Surface(
                        onClick = { expandAdvancedGen = !expandAdvancedGen },
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    tr("التحكم المتقدم في التوليد", "Advanced Generation Controls"),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    String.format(
                                        Locale.US,
                                        "Temp %.2f • Max %d • Ctx %d • %dT",
                                        config.generationTemperature,
                                        config.generationMaxTokens,
                                        config.contextSize,
                                        config.threads
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = cyan
                                )
                            }
                            Text(
                                if (expandAdvancedGen) tr("إخفاء", "Hide") else tr("تعديل", "Tune"),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    if (expandAdvancedGen) {
                        AdvancedGenerationControlsCard(vm = vm, config = config, profile = profile)
                    }

                    SettingsRow(
                        page = SettingsPage.ROLES,
                        subtitle = tr(
                            "تخصيص نموذج للترجمة أو الملفات أو الرؤية أو Whisper",
                            "Assign specialized models for translation, files, vision, or Whisper"
                        ),
                        icon = PrivaIcons.AutoAwesome
                    ) { page = it }

                    if (ocrSupported) {
                        SettingsRow(
                            page = SettingsPage.OCR,
                            subtitle = tr(
                                "بيانات القراءة الضوئية المحلية لملفات PDF الممسوحة",
                                "On-device OCR language packs for scanned PDFs"
                            ),
                            icon = PrivaIcons.Layers
                        ) { page = it }
                    }
                }

                // ───────────────────────────────────────────────────────────────
                // 2) Appearance, Language & Chat UX
                // ───────────────────────────────────────────────────────────────
                SettingsSectionCard(
                    title = tr("2. المظهر واللغة وتجربة الاستخدام", "2. Appearance, Language & Chat UX"),
                    subtitle = "${appearanceThemeLabel(theme)} • ${
                        when (language) {
                            "ar" -> "العربية"
                            "en" -> "English"
                            else -> tr("لغة النظام", "System")
                        }
                    }",
                    icon = PrivaIcons.AutoAwesome,
                    expanded = expandAppearance,
                    onToggle = { expandAppearance = !expandAppearance }
                ) {
                    val currentMode = LocalThemeMode.current
                    Text(
                        tr("وضع الإضاءة", "Display Mode"),
                        style = MaterialTheme.typography.labelLarge,
                        color = cyan
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = currentMode == THEME_MODE_DARK,
                            onClick = { setInterfaceThemeMode(ctx, THEME_MODE_DARK) },
                            modifier = Modifier.weight(1f),
                            label = { Text(tr("داكن", "Dark"), maxLines = 1) }
                        )
                        FilterChip(
                            selected = currentMode == THEME_MODE_LIGHT,
                            onClick = { setInterfaceThemeMode(ctx, THEME_MODE_LIGHT) },
                            modifier = Modifier.weight(1f),
                            label = { Text(tr("فاتح", "Light"), maxLines = 1) }
                        )
                        FilterChip(
                            selected = currentMode == THEME_MODE_AUTO,
                            onClick = { setInterfaceThemeMode(ctx, THEME_MODE_AUTO) },
                            modifier = Modifier.weight(1f),
                            label = { Text(tr("تلقائي", "Auto"), maxLines = 1) }
                        )
                    }

                    Text(
                        tr("اللغة", "Language"),
                        style = MaterialTheme.typography.labelLarge,
                        color = cyan
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = language == "ar",
                            onClick = { setInterfaceLanguage(ctx, "ar") },
                            modifier = Modifier.weight(1f),
                            label = { Text("العربية", maxLines = 1) }
                        )
                        FilterChip(
                            selected = language == "en",
                            onClick = { setInterfaceLanguage(ctx, "en") },
                            modifier = Modifier.weight(1f),
                            label = { Text("English", maxLines = 1) }
                        )
                        FilterChip(
                            selected = language == UiLanguagePolicy.FOLLOW_SYSTEM,
                            onClick = { setInterfaceLanguage(ctx, UiLanguagePolicy.FOLLOW_SYSTEM) },
                            modifier = Modifier.weight(1f),
                            label = { Text(tr("النظام", "System"), maxLines = 1) }
                        )
                    }

                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                tr("سلوك المحادثة والصوت", "Chat & Voice Behavior"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            SettingsSwitchRow(
                                title = tr("البحث بالويب كخيار افتراضي", "Enable Web Search by default"),
                                subtitle = if (localOnly) {
                                    tr("معطّل أثناء تفعيل جدار الحماية المحلي فقط.", "Disabled while Local-Only Firewall is active.")
                                } else {
                                    tr("يفعّل شريحة البحث بالويب تلقائياً عند فتح محادثة جديدة.", "Pre-enables the Web Search chip in new chat sessions.")
                                },
                                checked = config.chatDefaultWebSearch && !localOnly,
                                enabled = !localOnly,
                                onCheckedChange = { vm.setChatDefaultWebSearch(it) }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            SettingsSwitchRow(
                                title = tr("إظهار شريط حالة الموديل", "Show model status bar in Chat"),
                                subtitle = tr(
                                    "يعرض شريط حالة السياق والسرعة أسفل ترويسة المحادثة.",
                                    "Displays context status and live engine telemetry in Chat."
                                ),
                                checked = config.chatShowModelStatusBar,
                                onCheckedChange = { vm.setChatShowModelStatusBar(it) }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            SettingsSwitchRow(
                                title = tr("الإرسال التلقائي بعد الإدخال الصوتي", "Auto-send voice input"),
                                subtitle = tr(
                                    "يرسل الرسالة الصوتية مباشرة عند التوقف بدلاً من إبقائها كمسودة.",
                                    "Sends spoken prompts automatically instead of keeping them in the draft box."
                                ),
                                checked = config.chatAutoSendVoice,
                                onCheckedChange = { vm.setChatAutoSendVoice(it) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = { page = SettingsPage.APPEARANCE }
                        ) {
                            Text(tr("لوحات الألوان والحركة", "Palettes & Motion"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = { page = SettingsPage.VOICE }
                        ) {
                            Text(tr("أصوات القراءة (TTS)", "TTS Voices"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                // ───────────────────────────────────────────────────────────────
                // 3) System Services & Shortcuts
                // ───────────────────────────────────────────────────────────────
                SettingsSectionCard(
                    title = tr("3. التكامل مع النظام والاختصارات", "3. System Services & Shortcuts"),
                    subtitle = tr(
                        "لوحة المفاتيح • إمكانية الوصول • الظهور العائم • أزرار الهاردوير والويدجيتس",
                        "Keyboard • Accessibility • Overlay • Hardware keys & Home widgets"
                    ),
                    icon = PrivaIcons.Dashboard,
                    expanded = expandSystem,
                    onToggle = { expandSystem = !expandSystem }
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                tr("حالة خدمات النظام الفورية", "Live System Integration Status"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )

                            ServiceStatusActionRow(
                                label = tr("لوحة مفاتيح Priva", "Priva Keyboard (IME)"),
                                active = keyboardEnabled,
                                activeText = tr("مفعّلة", "Active"),
                                inactiveText = tr("غير مفعّلة", "Off"),
                                buttonText = tr("ضبط", "Open"),
                                emerald = emerald,
                                amber = amber,
                                onAction = { page = SettingsPage.KEYBOARD }
                            )

                            ServiceStatusActionRow(
                                label = tr("خدمة إمكانية الوصول (Accessibility)", "Accessibility Service"),
                                active = a11yReady,
                                activeText = tr("متصلة", "Connected"),
                                inactiveText = tr("متوقفة", "Off"),
                                buttonText = tr("فتح الإعداد", "Settings"),
                                emerald = emerald,
                                amber = amber,
                                onAction = {
                                    runCatching { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                                }
                            )

                            ServiceStatusActionRow(
                                label = tr("الظهور فوق التطبيقات (Overlay)", "Display Over Other Apps"),
                                active = overlayAllowed,
                                activeText = tr("ممنوح", "Granted"),
                                inactiveText = tr("مطلوب", "Required"),
                                buttonText = tr("فتح الإذن", "Grant"),
                                emerald = emerald,
                                amber = amber,
                                onAction = {
                                    runCatching {
                                        ctx.startActivity(
                                            Intent(
                                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                Uri.parse("package:${ctx.packageName}")
                                            )
                                        )
                                    }
                                }
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                            SettingsSwitchRow(
                                title = tr("الشريط العائم عند النسخ والتحديد (Floating Tooltip)", "Floating Tooltip on Copy & Selection"),
                                subtitle = tr(
                                    "يعرض أزرار ترجمة • إعادة صياغة • تلخيص • اسأل AI فوق المتصفح والتطبيقات غير الحساسة.",
                                    "Shows Translate • Rewrite • Summarize • Ask AI over browsers & non-sensitive apps."
                                ),
                                checked = tooltipEnabled && copyTriggerEnabled,
                                onCheckedChange = { enabled ->
                                    tooltipEnabled = enabled
                                    copyTriggerEnabled = enabled
                                    FloatingSmartPortalRail.setEnabled(ctx, enabled)
                                    FloatingSmartPortalRail.setCopyTriggerEnabled(ctx, enabled)
                                }
                            )
                        }
                    }

                    SettingsRow(
                        page = SettingsPage.SHORTCUTS,
                        subtitle = tr(
                            "أزرار تعلية/خفض الصوت، زر AI، المساعد الافتراضي، وأوامر التشغيل",
                            "Volume double-press, AI key, Default Assistant, and command triggers"
                        ),
                        icon = PrivaIcons.SmartToy
                    ) { page = it }

                    SettingsRow(
                        page = SettingsPage.WIDGETS,
                        subtitle = tr(
                            "تثبيت الويدجيتس واختصارات الشاشة الرئيسية والروتين بضغطة واحدة",
                            "Pin home-screen widgets, launcher shortcuts, and 1-tap routines"
                        ),
                        icon = PrivaIcons.Dashboard
                    ) { page = it }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = { page = SettingsPage.FLOATING }
                        ) {
                            Text(tr("خيارات الزر العائم", "Floating Controls"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = { page = SettingsPage.NOTIFICATIONS }
                        ) {
                            Text(tr("إذن الإشعارات", "Notifications"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                // ───────────────────────────────────────────────────────────────
                // 4) Privacy, Security & Storage
                // ───────────────────────────────────────────────────────────────
                SettingsSectionCard(
                    title = tr("4. الخصوصية والأمان والتخزين", "4. Privacy, Security & Storage"),
                    subtitle = if (localOnly) {
                        tr("الوضع المحلي فقط مفعّل • Fail-Closed نشط", "Local-Only Firewall ON • Fail-Closed active")
                    } else {
                        tr("حماية Fail-Closed نشطة • ${ragDocs.size} ملف في RAG", "Fail-Closed active • ${ragDocs.size} RAG docs")
                    },
                    icon = PrivaIcons.AutoAwesome,
                    expanded = expandPrivacy,
                    onToggle = { expandPrivacy = !expandPrivacy }
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = emerald.copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                tr("حماية Fail-Closed مفعّلة بالكامل ✓", "Fail-Closed Privacy Protection Active ✓"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = emerald
                            )
                            Text(
                                tr(
                                    "• لا يوجد تحويل صامت إلى السحابة عند تعذّر النموذج المحلي.\n• حظر تلقائي لتطبيقات البنوك وحقول كلمات المرور والحافظة الحساسة.",
                                    "• Zero silent cloud fallback when a local model fails.\n• Automatic blocklist for banking apps, password fields, and sensitive clipboard items."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    modifier = Modifier.weight(1f),
                                    onClick = { page = SettingsPage.PRIVACY }
                                ) {
                                    Text(
                                        if (localOnly) tr("جدار الحماية: مفعّل", "Firewall: ON")
                                        else tr("مركز الخصوصية", "Privacy Center"),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                OutlinedButton(
                                    modifier = Modifier.weight(1f),
                                    onClick = { showConfirmResetCloud = true }
                                ) {
                                    Text(
                                        tr("إعادة ضبط السحابة (${config.acknowledgedCloudCount})", "Reset Cloud (${config.acknowledgedCloudCount})"),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // Storage & Cache management
                    val cacheMb = tempCacheBytes / (1024.0 * 1024.0)
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                tr("إدارة التخزين والذاكرة", "Storage & Memory Management"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(tr("فهرس ملفاتي (RAG)", "Files RAG Index"), style = MaterialTheme.typography.bodySmall)
                                Text(
                                    tr("${ragDocs.size} مستند مفهرس محلياً", "${ragDocs.size} indexed locally"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = FontFamily.Monospace,
                                    color = cyan
                                )
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(tr("الكاش المؤقت للتطبيق", "Temporary App Cache"), style = MaterialTheme.typography.bodySmall)
                                Text(
                                    String.format(Locale.US, "%.1f MB", cacheMb),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = FontFamily.Monospace,
                                    color = cyan
                                )
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(tr("النموذج المحمّل في RAM", "Loaded Model in RAM"), style = MaterialTheme.typography.bodySmall)
                                Text(
                                    runtime.loadedModelName.ifBlank { tr("غير محمّل", "Unloaded") },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (runtime.loadedModelPath != null) emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            storageNote?.let { note ->
                                Text(note, style = MaterialTheme.typography.labelSmall, color = emerald)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    modifier = Modifier.weight(1f),
                                    onClick = { showConfirmClearCache = true }
                                ) {
                                    Text(tr("مسح الكاش المؤقت", "Clear Temp Cache"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    modifier = Modifier.weight(1f),
                                    enabled = runtime.loadedModelPath != null && modelUnload != ModelUnloadState.WAITING,
                                    onClick = { showConfirmUnloadRam = true }
                                ) {
                                    Text(tr("تفريغ الذاكرة", "Free RAM"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = { page = SettingsPage.ASSISTANT_PRIVACY }
                        ) {
                            Text(tr("درع إخفاء البيانات", "Redaction Guard"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = { page = SettingsPage.PERMISSIONS }
                        ) {
                            Text(tr("مراجعة الصلاحيات", "Permissions"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                // ───────────────────────────────────────────────────────────────
                // 5) About
                // ───────────────────────────────────────────────────────────────
                val primaryAbi = remember { Build.SUPPORTED_ABIS.firstOrNull()?.uppercase(Locale.US) ?: "ARM64" }
                val archLabel = remember(primaryAbi) {
                    if (primaryAbi.contains("ARM64")) "ARM64 ($primaryAbi)" else primaryAbi
                }
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier.fillMaxWidth().themeCardBorder()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                tr("5. حول التطبيق", "5. About"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = cyan.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    "Developer Preview v1.0",
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = cyan
                                )
                            }
                        }
                        Text(
                            tr(
                                "الإصدار: Developer Preview v1.0 (${BuildConfig.VERSION_NAME}) • المعمارية: $archLabel",
                                "Version: Developer Preview v1.0 (${BuildConfig.VERSION_NAME}) • Arch: $archLabel"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            tr(
                                "الذاكرة: ${profile.availRamMb} MB متاح من ${profile.totalRamMb} MB • ${profile.cpuCores} أنوية • Android ${Build.VERSION.RELEASE}",
                                "RAM: ${profile.availRamMb} MB free / ${profile.totalRamMb} MB total • ${profile.cpuCores} cores • Android ${Build.VERSION.RELEASE}"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = { page = SettingsPage.DEVICE },
                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)
                        ) {
                            Text(tr("عرض تشخيص الجهاز والأداء ←", "Open Device & Performance Diagnostics →"))
                        }
                    }
                }
            }
            SettingsPage.PRIVACY -> {
                val database = remember(ctx) { PrivaDatabase.getInstance(ctx) }
                PrivacyCenterScreen(database = database, onBack = back)
            }
            SettingsPage.PERMISSIONS -> OnboardingScreen(
                vm,
                onClose = back,
                onOpenEngine = { page = SettingsPage.ENGINE },
                onOpenChat = onOpenChat,
                permissionsOnly = true
            )
            SettingsPage.SHORTCUTS -> AssistantShortcutsScreen(onBack = back)
            SettingsPage.WIDGETS -> WidgetsGalleryScreen(onBack = back)
            SettingsPage.DEVICE -> Column(Modifier.fillMaxSize()) {
                SettingsBack(back)
                Box(Modifier.weight(1f)) {
                    DashboardScreen(
                        vm = vm,
                        onOpenFeatureLab = { onOpenTool(UnifiedToolCatalog.KEY_OS_AGENT_CONSOLE) },
                        onOpenOnboarding = { page = SettingsPage.PERMISSIONS }
                    )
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
                            val currentMode = LocalThemeMode.current
                            Text(tr("تُطبّق اختياراتك فورًا وتُحفظ على الجهاز.", "Changes apply immediately and are saved on this device."))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = currentMode == THEME_MODE_DARK,
                                    onClick = { setInterfaceThemeMode(ctx, THEME_MODE_DARK) },
                                    modifier = Modifier.weight(1f),
                                    label = { Text(tr("داكن", "Dark"), maxLines = 1) }
                                )
                                FilterChip(
                                    selected = currentMode == THEME_MODE_LIGHT,
                                    onClick = { setInterfaceThemeMode(ctx, THEME_MODE_LIGHT) },
                                    modifier = Modifier.weight(1f),
                                    label = { Text(tr("فاتح", "Light"), maxLines = 1) }
                                )
                                FilterChip(
                                    selected = currentMode == THEME_MODE_AUTO,
                                    onClick = { setInterfaceThemeMode(ctx, THEME_MODE_AUTO) },
                                    modifier = Modifier.weight(1f),
                                    label = { Text(tr("تلقائي", "Auto"), maxLines = 1) }
                                )
                            }
                            ThemeChoices(theme) { setInterfaceTheme(ctx, it) }
                            val reduceLabel = tr("تقليل الحركة", "Reduce motion")
                            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                                Row(
                                    Modifier.fillMaxWidth().padding(14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(reduceLabel, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            tr("يوقف الحركات الإضافية دون تغيير الألوان.", "Skip extra motion without changing colors."),
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                    Switch(
                                        checked = reducedMotion,
                                        onCheckedChange = { setReducedMotion(ctx, it) },
                                        modifier = Modifier.semantics { contentDescription = reduceLabel }
                                    )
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

    if (showConfirmClearCache) {
        AlertDialog(
            onDismissRequest = { showConfirmClearCache = false },
            title = { Text(tr("مسح الكاش المؤقت؟", "Clear temporary cache?")) },
            text = {
                Text(
                    tr(
                        "سيتم حذف الملفات المؤقتة فقط لتحرير المساحة. لن تُحذف محادثاتك أو ملفات RAG أو النماذج أو المفاتيح المشفرة.",
                        "Only temporary cache files will be deleted. Your chats, RAG documents, models, and encrypted keys stay untouched."
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showConfirmClearCache = false
                    vm.clearTempCacheSafe(ctx) { msg ->
                        storageNote = msg
                        tempCacheBytes = vm.computeTempCacheBytes(ctx)
                    }
                }) { Text(tr("تنظيف آمن", "Clear safely")) }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmClearCache = false }) { Text(tr("إلغاء", "Cancel")) }
            }
        )
    }

    if (showConfirmResetCloud) {
        AlertDialog(
            onDismissRequest = { showConfirmResetCloud = false },
            title = { Text(tr("إعادة ضبط موافقات السحابة؟", "Reset cloud approvals?")) },
            text = {
                Text(
                    tr(
                        "سيطلب التطبيق تأكيدك الصريح مجدداً قبل إرسال أي طلب إلى مزوّد سحابي خارجي. لن تُحذف مفاتيح API المحفوظة.",
                        "PrivaGPT will prompt for explicit consent again before using external cloud providers. Saved API keys are not deleted."
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showConfirmResetCloud = false
                    vm.resetCloudAcknowledgements()
                }) { Text(tr("إعادة ضبط", "Reset")) }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmResetCloud = false }) { Text(tr("إلغاء", "Cancel")) }
            }
        )
    }

    if (showConfirmUnloadRam) {
        AlertDialog(
            onDismissRequest = { showConfirmUnloadRam = false },
            title = { Text(tr("تفريغ النموذج من الذاكرة؟", "Unload model from RAM?")) },
            text = {
                Text(
                    tr(
                        "سيتم تفريغ النموذج المحلي الحالي من الذاكرة العشوائية لتحرير RAM فوراً. ملف النموذج يبقى محفوظاً على الجهاز.",
                        "Releases the loaded local model from RAM immediately. The model file remains stored on disk."
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showConfirmUnloadRam = false
                    vm.unloadLocalModel()
                    storageNote = if (isAr) "تم إرسال أمر تفريغ النموذج من الذاكرة RAM." else "Requested RAM release for local model."
                }) { Text(tr("تفريغ الآن", "Unload now")) }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmUnloadRam = false }) { Text(tr("إلغاء", "Cancel")) }
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth().themeCardBorder()
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    if (expanded) "▲" else "▼",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                content()
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.semantics { contentDescription = title }
        )
    }
}

@Composable
private fun ServiceStatusActionRow(
    label: String,
    active: Boolean,
    activeText: String,
    inactiveText: String,
    buttonText: String,
    emerald: Color,
    amber: Color,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                if (active) "✓ $activeText" else "⚠ $inactiveText",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (active) emerald else amber
            )
        }
        OutlinedButton(
            onClick = onAction,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(buttonText, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

@Composable
private fun SettingsSectionContent(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content
    )
}

@Composable
private fun SettingsBack(onBack: () -> Unit) {
    TextButton(onClick = onBack, modifier = Modifier.padding(horizontal = 6.dp)) {
        Text(tr("رجوع إلى الإعدادات", "Back to Settings"))
    }
}

@Composable
private fun SettingsRow(page: SettingsPage, subtitle: String, icon: ImageVector, onOpen: (SettingsPage) -> Unit) {
    Surface(
        onClick = { onOpen(page) },
        modifier = Modifier.fillMaxWidth().testTag("settings-${page.name}"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Row(
            Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
    SettingsPage.SHORTCUTS -> tr("اختصارات أزرار الهاردوير والمساعد", "Hardware & Assistant shortcuts")
    SettingsPage.KEYBOARD -> tr("لوحة مفاتيح PrivaGPT", "PrivaGPT keyboard")
    SettingsPage.NOTIFICATIONS -> tr("الإشعارات", "Notifications")
    SettingsPage.DEVICE -> tr("الجهاز والأداء", "Device & performance")
    SettingsPage.WIDGETS -> tr("الويدجيتس واختصارات الشاشة الرئيسية", "Home-screen widgets & shortcuts")
    SettingsPage.VOICE -> tr("صوت القراءة والنطق", "Playback & reading voice")
    SettingsPage.FLOATING -> tr("المساعد العائم والشريط الفوري", "Floating assistant & tooltip")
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
    Text(
        tr(
            "يعرض زر المساعد فوق التطبيقات والشريط العائم الفوري عند تحديد أو نسخ النص في التطبيقات غير الحساسة.",
            "Controls the floating assistant button and instant floating tooltip for selected or copied text in non-sensitive apps."
        )
    )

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
                    Text(
                        tr(
                            "أزرار ترجمة • إعادة صياغة • تلخيص • اسأل AI فوق النص المحدد (محظور عن البنوك وكلمات المرور).",
                            "Shows Translate • Rewrite • Summarize • Ask AI pills over selected text (blocked in banking & password fields)."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = tooltipEnabled, onCheckedChange = {
                    tooltipEnabled = it
                    FloatingSmartPortalRail.setEnabled(ctx, it)
                })
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(tr("مشغّل فوري عند النسخ (Copy) فوق المتصفحات", "Instant Copy Trigger over Browsers"), style = MaterialTheme.typography.titleSmall)
                    Text(
                        tr(
                            "يُظهر الشريط العائم فوراً عند نسخ نص في Chrome أو Firefox أو WebView.",
                            "Displays the tooltip right after copying text in Chrome, Firefox, or WebViews."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
    if (toggleFailed) Text(
        tr("تعذّر تغيير حالة المساعد العائم.", "Could not change the floating assistant state."),
        color = MaterialTheme.colorScheme.error
    )
    if (openFailed) Text(
        tr("افتح إذن «الظهور فوق التطبيقات» أو «إمكانية الوصول» من إعدادات Android.",
            "Open Display over other apps or Accessibility in Android settings."),
        color = MaterialTheme.colorScheme.error
    )
}

@Composable
private fun SettingsNotificationPanel(onOpenTool: (String) -> Unit) {
    val ctx = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    Text(
        tr(
            "يمكنك منح إذن الوصول الاختياري لملخّص الإشعارات أو سحبه من إعدادات Android.",
            "Grant or revoke optional notification access for the app’s notification digest."
        )
    )
    OutlinedButton(onClick = {
        failed = runCatching { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }.isFailure
    }) { Text(tr("فتح الوصول إلى الإشعارات", "Open notification access")) }
    if (failed) Text(
        tr("ابحث عن «الوصول إلى الإشعارات» في إعدادات جهازك.",
            "Search your device’s settings for Notification access."),
        color = MaterialTheme.colorScheme.error
    )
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
    Text(
        tr(
            "فعّل اللوحة في Android ثم اخترها. من شريط الترجمة في اللوحة يمكنك تغيير لغتي المصدر والهدف لكل مسودة.",
            "Enable the keyboard in Android, then select it. Use its translation bar to change source and target languages for a draft."
        )
    )
    OutlinedButton(onClick = { failed = runCatching { ctx.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }.isFailure }) {
        Text(
            if (enabled) tr("لوحة المفاتيح مفعّلة · إدارة", "Keyboard enabled · Manage")
            else tr("تفعيل اللوحة من إعدادات Android", "Enable keyboard in Android settings")
        )
    }
    OutlinedButton(enabled = enabled, onClick = { failed = runCatching { requireNotNull(ime).showInputMethodPicker() }.isFailure }) {
        Text(tr("اختيار لوحة المفاتيح الحالية", "Choose active keyboard"))
    }
    SettingsKeyboardDefaults()
    TextButton(onClick = onOpenRoles) { Text(tr("تعيين نموذج للترجمة", "Assign a translation model")) }
    if (failed) Text(
        tr("تعذّر فتح القائمة. افتح إعدادات Android وابحث عن «لوحة المفاتيح».",
            "Could not open the menu. Search Android settings for Keyboard."),
        color = MaterialTheme.colorScheme.error
    )
}

@Composable
private fun SettingsOcrPanel(vm: PrivaViewModel, supported: Boolean) {
    if (!supported) return
    val state by vm.filesQaState.collectAsState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.take(2).forEach(vm::installOcrModel)
    }
    Text(
        tr(
            "يمكن إضافة بيانات اللغة العربية والإنجليزية للقراءة الضوئية على الجهاز.",
            "Add Arabic and English language data for on-device OCR."
        )
    )
    OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !state.importingFiles) {
        Text(tr("إضافة بيانات لغة للقراءة الضوئية", "Add OCR language data"))
    }
    state.importStatus?.let { Text(it) }
}

@Composable
private fun SettingsToolLinks(onOpenTool: (String) -> Unit) {
    Text(
        tr(
            "اختصارات سريعة للوحدات الأساسية في Developer Preview.",
            "Quick shortcuts to core modules in Developer Preview."
        )
    )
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
