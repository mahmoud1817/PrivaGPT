package com.privagpt.mobile

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.privagpt.mobile.core.safety.AgentExecutionMonitor
import com.privagpt.mobile.ui.PrivaViewModel
import com.privagpt.mobile.ui.screens.AiEngineScreen
import com.privagpt.mobile.ui.screens.ChatScreen
import com.privagpt.mobile.ui.screens.ModelStatusBar
import com.privagpt.mobile.ui.screens.FirstRunPreferences
import com.privagpt.mobile.ui.screens.FirstRunScreen
import com.privagpt.mobile.ui.theme.AppLocale
import com.privagpt.mobile.ui.screens.FilesQaScreen
import com.privagpt.mobile.ui.screens.HomeCenterScreen
import com.privagpt.mobile.ui.screens.OnboardingScreen
import com.privagpt.mobile.ui.screens.PermissionAccessNotice
import com.privagpt.mobile.ui.screens.SystemSettingsHubScreen
import com.privagpt.mobile.ui.screens.AssistantSetupSection
import com.privagpt.mobile.ui.screens.PrivaOverviewScreen
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import com.privagpt.mobile.ui.theme.LocalThemeSpec
import com.privagpt.mobile.ui.theme.PrivaCrimson
import com.privagpt.mobile.ui.theme.onAccentColor
import com.privagpt.mobile.ui.theme.PrivaGptTheme
import com.privagpt.mobile.ui.theme.PrivaIcons
import com.privagpt.mobile.ui.theme.ThemeBackdrop
import com.privagpt.mobile.ui.theme.PrivaDestinationTransition
import com.privagpt.mobile.ui.theme.privaAdaptiveResize
import com.privagpt.mobile.ui.theme.auroraTabIcon
import com.privagpt.mobile.ui.theme.tr

private const val PERMISSION_PANEL = 5
private const val MODEL_PANEL = 6

class MainActivity : ComponentActivity() {

    private val pendingExternalTab = mutableIntStateOf(-1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        val initialTab = intent?.getIntExtra(EXTRA_OPEN_TAB, -1) ?: -1
        val initialModels = intent?.getBooleanExtra(EXTRA_OPEN_MODELS, false) == true

        val needsFirstRun = FirstRunPreferences.shouldShow(this)
        AppLocale.syncFromContext(this)
        setContent {
            PrivaGptTheme {
                val themeSpec = LocalThemeSpec.current
                LaunchedEffect(themeSpec.isLight) {
                    val barStyle = if (themeSpec.isLight) {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    } else {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    }
                    enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
                }

                var showFirstRun by rememberSaveable { mutableStateOf(needsFirstRun) }
                if (showFirstRun && needsFirstRun) {
                    FirstRunScreen { language, theme ->
                        FirstRunPreferences.finish(this@MainActivity, language, theme).also { saved ->
                            if (saved) showFirstRun = false
                        }
                    }
                    return@PrivaGptTheme
                }

                val vm: PrivaViewModel = viewModel()
                var selectedTab by rememberSaveable {
                    mutableIntStateOf(initialPrivaTab(initialTab))
                }
                var showPermissionCenter by rememberSaveable { mutableStateOf(false) }
                var showModelManager by rememberSaveable { mutableStateOf(initialModels) }
                var requestedAssistantToolKey by rememberSaveable { mutableStateOf<String?>(null) }
                var requestedSetupKey by rememberSaveable { mutableStateOf<String?>(null) }
                val visibleTab = initialPrivaTab(selectedTab)

                LaunchedEffect(pendingExternalTab.intValue) {
                    val req = pendingExternalTab.intValue
                    if (req == MODEL_PANEL || isPrivaTabRequest(req)) {
                        showPermissionCenter = false
                        showModelManager = req == MODEL_PANEL
                        if (req != MODEL_PANEL) selectedTab = initialPrivaTab(req)
                        pendingExternalTab.intValue = -1
                    }
                }
                androidx.activity.compose.BackHandler(enabled = showPermissionCenter || showModelManager || visibleTab != PRIVA_DASHBOARD_TAB) {
                    when {
                        showPermissionCenter -> showPermissionCenter = false
                        showModelManager -> showModelManager = false
                        else -> selectedTab = PRIVA_DASHBOARD_TAB
                    }
                }
                val agentStatus by vm.agentRuntimeStatus.collectAsState()
                val cloudDisclosure by vm.pendingCloudDisclosure.collectAsState()

                cloudDisclosure?.let { req ->
                    AlertDialog(
                        onDismissRequest = { vm.cancelCloudDisclosureAndStayLocal() },
                        title = { Text(tr("تفعيل الذكاء الاصطناعي الأونلاين؟", "Enable Online AI Mode?")) },
                        text = {
                            Text(
                                tr(
                                    "في هذا الوضع ستُرسل أسئلتك إلى الخادم المحدد (${req.providerLabel}) بصيغة متوافقة مع OpenAI. يمكنك تعديل الرابط والمفتاح والنموذج في إعدادات المزوّد السحابي، كما يمكنك إيقاف الاتصال في أي وقت.",
                                    "Prompts in this mode are sent to your configured OpenAI-compatible provider (${req.providerLabel}). You can edit the endpoint, API key, and model ID anytime."
                                )
                            )
                        },
                        confirmButton = {
                            Button(onClick = { vm.acknowledgeCloudDisclosure() }) {
                                Text(tr("تفعيل والمتابعة", "Enable & Continue"))
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { vm.cancelCloudDisclosureAndStayLocal() }) {
                                Text(tr("البقاء في الوضع المحلي", "Stay Local"))
                            }
                        }
                    )
                }

                val tabState = rememberSaveableStateHolder()
                val tabs = mapOf(
                    PRIVA_DASHBOARD_TAB to (tr("الرئيسية", "Home") to PrivaIcons.Dashboard),
                    PRIVA_CHAT_TAB to (stringResource(R.string.nav_chat) to PrivaIcons.Chat),
                    PRIVA_ASSISTANT_TAB to (stringResource(R.string.nav_assistant) to PrivaIcons.AutoAwesome),
                    PRIVA_FILES_TAB to (stringResource(R.string.nav_files) to PrivaIcons.Layers),
                    PRIVA_SETTINGS_TAB to (tr("الإعدادات", "Settings") to Icons.Filled.Settings)
                )

                fun routeToolKey(toolKey: String?) {
                    requestedAssistantToolKey = toolKey
                    selectedTab = PRIVA_ASSISTANT_TAB
                }

                fun routeSetup(setup: AssistantSetupSection) {
                    showPermissionCenter = false
                    showModelManager = false
                    requestedSetupKey = setup.name
                    selectedTab = PRIVA_SETTINGS_TAB
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    ThemeBackdrop()

                    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                    Scaffold(
                        modifier = Modifier.imePadding(),
                        containerColor = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.onBackground,
                        topBar = {
                            Column(Modifier.fillMaxWidth().statusBarsPadding().privaAdaptiveResize()) {
                                if (agentStatus.isRunning) {
                                    val bannerBg = PrivaCrimson
                                    val bannerFg = onAccentColor(bannerBg)
                                    Surface(
                                        color = bannerBg,
                                        contentColor = bannerFg,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                modifier = Modifier.weight(1f),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    PrivaIcons.SmartToy,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Column {
                                                    Text(
                                                        text = tr(
                                                            "الوكيل يعمل • خطوة ${agentStatus.step}/${agentStatus.maxSteps}",
                                                            "Agent Acting • Step ${agentStatus.step}/${agentStatus.maxSteps}"
                                                        ),
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    Text(
                                                        text = agentStatus.statusText.ifBlank {
                                                            tr("جارٍ التنفيذ على الجهاز...", "Executing on device...")
                                                        },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                            Button(
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = bannerFg,
                                                    contentColor = bannerBg
                                                ),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                                onClick = { AgentExecutionMonitor.triggerEmergencyStop("Stopped from app banner") }
                                            ) {
                                                Text(tr("إيقاف", "STOP"), fontWeight = FontWeight.ExtraBold)
                                            }
                                        }
                                    }
                                } else if (!showPermissionCenter) {
                                    ModelStatusBar(vm = vm, onManage = { routeSetup(AssistantSetupSection.ENGINE) })
                                    if (!showModelManager) PermissionAccessNotice(
                                        vm = vm,
                                        onManagePermissions = { routeSetup(AssistantSetupSection.PERMISSIONS) }
                                    )
                                }
                            }
                        },
                        bottomBar = {
                            if (!keyboardVisible) Column {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                ) {
                                    PRIVA_TAB_ORDER.forEach { idx ->
                                        val (label, icon) = tabs.getValue(idx)
                                        NavigationBarItem(
                                            selected = visibleTab == idx,
                                            onClick = { showPermissionCenter = false; showModelManager = false; selectedTab = idx },
                                            icon = {
                                                Icon(
                                                    icon,
                                                    contentDescription = null,
                                                    modifier = Modifier.auroraTabIcon(visibleTab == idx)
                                                )
                                            },
                                            label = {
                                                Text(
                                                    text = label,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        val route = when {
                            showPermissionCenter -> PERMISSION_PANEL
                            showModelManager -> MODEL_PANEL
                            else -> visibleTab
                        }
                        PrivaDestinationTransition(
                            route,
                            Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding)
                        ) { destination ->
                            when (destination) {
                                PERMISSION_PANEL -> {
                                    OnboardingScreen(
                                        vm = vm,
                                        onClose = { showPermissionCenter = false },
                                        onOpenEngine = { showPermissionCenter = false; showModelManager = true },
                                        onOpenChat = { showPermissionCenter = false; selectedTab = 0 },
                                        permissionsOnly = true
                                    )
                                }
                                MODEL_PANEL -> {
                                    Column(Modifier.fillMaxSize()) {
                                        TextButton(onClick = { showModelManager = false }) {
                                            Text(tr("رجوع", "Back"))
                                        }
                                        Box(Modifier.weight(1f)) { AiEngineScreen(vm = vm) }
                                    }
                                }
                                PRIVA_CHAT_TAB -> tabState.SaveableStateProvider("chat") {
                                    ChatScreen(
                                        vm = vm,
                                        onOpenEngineSettings = { routeSetup(AssistantSetupSection.ENGINE) },
                                        onOpenFiles = { selectedTab = 2 }
                                    )
                                }
                                PRIVA_ASSISTANT_TAB -> tabState.SaveableStateProvider("assistant") {
                                    HomeCenterScreen(
                                        vm = vm,
                                        onOpenFilesTab = { selectedTab = PRIVA_FILES_TAB },
                                        onOpenSetup = ::routeSetup,
                                        initialToolKey = requestedAssistantToolKey,
                                        onConsumeInitialToolKey = { requestedAssistantToolKey = null }
                                    )
                                }
                                PRIVA_FILES_TAB -> tabState.SaveableStateProvider("files") {
                                    FilesQaScreen(vm = vm, onOpenEngineSettings = { routeSetup(AssistantSetupSection.ENGINE) })
                                }
                                PRIVA_SETTINGS_TAB -> tabState.SaveableStateProvider("settings") {
                                    SystemSettingsHubScreen(
                                        vm = vm,
                                        onOpenChat = { selectedTab = PRIVA_CHAT_TAB },
                                        onOpenTool = ::routeToolKey,
                                        initialSection = requestedSetupKey,
                                        onConsumeInitialSection = { requestedSetupKey = null }
                                    )
                                }
                                else -> PrivaOverviewScreen(
                                    onChat = { selectedTab = PRIVA_CHAT_TAB },
                                    onAssistant = { selectedTab = PRIVA_ASSISTANT_TAB },
                                    onFiles = { selectedTab = PRIVA_FILES_TAB }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val tab = intent.getIntExtra(EXTRA_OPEN_TAB, -1)
        if (intent.getBooleanExtra(EXTRA_OPEN_MODELS, false)) {
            pendingExternalTab.intValue = MODEL_PANEL
        } else if (isPrivaTabRequest(tab)) {
            pendingExternalTab.intValue = tab
        }
    }

    companion object {
        const val EXTRA_OPEN_TAB = "extra_open_tab"
        const val EXTRA_OPEN_MODELS = "extra_open_models"
    }
}
