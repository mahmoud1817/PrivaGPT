package com.privagpt.mobile.ui.screens

import com.privagpt.mobile.ai.common.generationBlock
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.privagpt.mobile.ui.components.revealEditorAboveIme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.ai.common.LocalModelInfo
import com.privagpt.mobile.ai.common.ModelRole
import com.privagpt.mobile.ai.local.CuratedModelCatalog
import com.privagpt.mobile.ai.local.DownloadPhase
import com.privagpt.mobile.ai.local.ModelFit
import com.privagpt.mobile.core.guidance.GuidanceCatalog
import com.privagpt.mobile.core.hardware.FreezePreset
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.core.security.ApiPreset
import com.privagpt.mobile.core.security.CredentialStorageStatus
import com.privagpt.mobile.core.security.GeminiStudioEndpoint
import com.privagpt.mobile.core.security.EndpointOriginPolicy
import com.privagpt.mobile.features.engine.ModelUnloadState
import com.privagpt.mobile.ui.PrivaViewModel
import com.privagpt.mobile.ui.theme.PrivaIcons
import com.privagpt.mobile.ui.theme.isArabicUi
import com.privagpt.mobile.ui.theme.localizedLabel
import com.privagpt.mobile.ui.theme.localizedName
import com.privagpt.mobile.ui.theme.localizedTitle
import com.privagpt.mobile.ui.theme.formatBadge
import com.privagpt.mobile.ui.theme.pickerDetails
import com.privagpt.mobile.ui.theme.themeAmber
import com.privagpt.mobile.ui.theme.themeCardBorder
import com.privagpt.mobile.ui.theme.themeCrimson
import com.privagpt.mobile.ui.theme.themeCyan
import com.privagpt.mobile.ui.theme.themeEmerald
import com.privagpt.mobile.ui.theme.tr
import java.util.Locale

internal enum class EngineSettingsPanel {
    ALL, MODE, LOCAL, ROLES, PROVIDER, ASSISTANT_PRIVACY;

    fun includes(panel: EngineSettingsPanel): Boolean = this == ALL || this == panel
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AiEngineScreen(vm: PrivaViewModel, panel: EngineSettingsPanel = EngineSettingsPanel.ALL) {
    val ctx = LocalContext.current
    val isAr = isArabicUi()
    val cyan = themeCyan()
    val emerald = themeEmerald()
    val amber = themeAmber()
    val crimson = themeCrimson()

    val config by vm.engineConfig.collectAsState()
    val keyStoreStatus by vm.credentialStorageStatus.collectAsState()
    val keyStoreBusy by vm.credentialStoreOperation.collectAsState()
    var confirmFreshKeyStore by remember { mutableStateOf(false) }
    LaunchedEffect(keyStoreStatus) {
        if (keyStoreStatus != CredentialStorageStatus.PERMANENTLY_INVALIDATED) confirmFreshKeyStore = false
    }
    val profile by vm.hardwareProfile.collectAsState()
    val runtime by vm.localRuntimeState.collectAsState()
    val modelUnload by vm.modelUnloadState.collectAsState()
    val downloadState by vm.modelDownloadState.collectAsState()
    val pendingMetered by vm.pendingMeteredDownload.collectAsState()
    val isTestingConn by vm.isTestingConnection.collectAsState()
    val connResult by vm.connectionTestResult.collectAsState()
    val isFetchingCloudModels by vm.isFetchingCloudModels.collectAsState()
    val discoveredCloudModels by vm.discoveredCloudModels.collectAsState()
    var showCloudModelPicker by remember { mutableStateOf(false) }
    var cloudModelFilter by remember { mutableStateOf("") }
    val ramBoost by vm.ramBoostState.collectAsState()
    val benchmarkBanner by vm.benchmarkBanner.collectAsState()

    var baseUrlDraft by remember(config.baseUrl) { mutableStateOf(config.baseUrl) }
    var apiKeyDraft by remember(config.configuredOrigins, config.baseUrl) { mutableStateOf("") }
    var showApiKey by remember { mutableStateOf(false) }
    var modelDraft by remember(config.baseUrl, config.apiModel) { mutableStateOf(config.apiModel) }

    var showTradeoffs by remember { mutableStateOf(false) }
    var showCustomUrlBox by remember { mutableStateOf(false) }
    var customModelUrl by remember { mutableStateOf("") }
    var customModelSha by remember { mutableStateOf("") }
    var pendingOversizedLoad by remember { mutableStateOf<LocalModelInfo?>(null) }

    val localModelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importSafGgufModel(uri)
    }

    val selectedModelInfo = remember(runtime.discoveredModels, config.selectedLocalModelPath) {
        runtime.discoveredModels.firstOrNull { it.pathOrUri == config.selectedLocalModelPath }
    }

    val freeStorageGb = remember(runtime.discoveredModels.size, downloadState.phase) {
        vm.availableModelStorageMb() / 1024.0
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            when (panel) {
                EngineSettingsPanel.ALL, EngineSettingsPanel.MODE -> tr("محرك الذكاء ووضع التشغيل", "AI engine & routing")
                EngineSettingsPanel.LOCAL -> tr("النماذج المحلية والأداء", "Local models & performance")
                EngineSettingsPanel.ROLES -> tr("النماذج حسب المهمة", "Models by task")
                EngineSettingsPanel.PROVIDER -> tr("المزوّد السحابي والشبكة المحلية", "Cloud & LAN provider")
                EngineSettingsPanel.ASSISTANT_PRIVACY -> tr("سياق المساعد وحماية البيانات", "Assistant context & data protection")
            },
            style = MaterialTheme.typography.titleLarge
        )

        config.feedbackMessage?.let { msg ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
            }
        }

        val localMode = config.activeMode == PreferredAiMode.LOCAL_GGUF ||
            config.activeMode == PreferredAiMode.HYBRID_LOCAL_CLOUD
        val cloudMode = config.activeMode == PreferredAiMode.CLOUD_OPENAI ||
            config.activeMode == PreferredAiMode.HYBRID_LOCAL_CLOUD
        val modeRequired = (panel == EngineSettingsPanel.LOCAL && !localMode) ||
            (panel == EngineSettingsPanel.PROVIDER && !cloudMode)
        if (modeRequired) Text(
            if (panel == EngineSettingsPanel.LOCAL)
                tr("الوضع النشط حاليًا سحابي؛ يمكنك إدارة واستيراد النماذج المحلية بالأسفل أو التبديل إلى الوضع المحلي / الهجين.",
                    "Current mode is Cloud; manage or import local models below, or switch to Local / Hybrid.")
            else tr("الوضع النشط حاليًا محلي؛ يمكنك ضبط خادم OpenAI-Compatible بالأسفل أو التبديل إلى الوضع السحابي / الهجين.",
                "Current mode is Local; configure your OpenAI-compatible endpoint below or switch to Cloud / Hybrid."),
            style = MaterialTheme.typography.bodyMedium
        )

        // Wrap all four modes instead of clipping a horizontally scrolling selector in RTL.
        if (panel.includes(EngineSettingsPanel.MODE) || modeRequired) FlowRow(
            modifier = Modifier.fillMaxWidth(),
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

        if (panel.includes(EngineSettingsPanel.ROLES)) SpecializedModelCard(vm, config, runtime.discoveredModels)

        // Trade-offs card
        if (panel.includes(EngineSettingsPanel.MODE)) Card(shape = MaterialTheme.shapes.medium, modifier = Modifier.themeCardBorder()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showTradeoffs = !showTradeoffs },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        tr("الفرق بين المحلي والسحابي والهجين", "Local vs Cloud vs Hybrid Trade-offs"),
                        style = MaterialTheme.typography.labelLarge,
                        color = cyan
                    )
                    Text(
                        if (showTradeoffs) tr("إخفاء", "Hide") else tr("قراءة", "Read"),
                        style = MaterialTheme.typography.labelSmall,
                        color = cyan
                    )
                }
                if (showTradeoffs) {
                    Text(
                        text = tr(
                            "الوضع المحلي يبقي 100% من أوامرك وملفاتك على الهاتف بدون إنترنت أو تكلفة، لكنه يستهلك ذاكرة وبطارية أكثر. الوضع السحابي يمنح سرعة ودقة عالية حتى على هواتف 3GB RAM. الوضع الهجين يجمع بينهما.",
                            GuidanceCatalog.LOCAL_VS_CLOUD_SUMMARY
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Privacy Redactor Card
        if (panel.includes(EngineSettingsPanel.ASSISTANT_PRIVACY)) Card(shape = MaterialTheme.shapes.medium, modifier = Modifier.themeCardBorder()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        tr("درع إخفاء البيانات الحساسة", "Privacy Redaction Guard"),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        tr(
                            "يُخفي كلمات المرور وأكواد OTP والبطاقات وتطبيقات البنوك قبل وصول أي محتوى للنموذج.",
                            "Masks passwords, OTPs, PANs, API tokens, secure views & banking apps before context reaches any model."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = config.redactSensitive,
                    onCheckedChange = { vm.setRedactionEnabled(it) }
                )
            }
        }

        // Conversation Memory toggle (visible in all modes: Local, Cloud, Hybrid)
        if (panel.includes(EngineSettingsPanel.ASSISTANT_PRIVACY)) Card(shape = MaterialTheme.shapes.medium, modifier = Modifier.themeCardBorder()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        tr("سياق مهام المساعد", "Assistant task context"),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        if (!config.statelessFreshContext) {
                            tr(
                                "مفعّل للمساعد. لسياق المحادثات المحفوظة زر مستقل في شاشة المحادثة.",
                                "On for Assistant. Saved conversations use a separate switch in Chat."
                            )
                        } else {
                            tr(
                                "متوقف للمساعد. يمكنك تفعيل السياق لمحادثة بعينها من شاشة المحادثة.",
                                "Off for Assistant. You can enable context for an individual conversation in Chat."
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = !config.statelessFreshContext,
                    onCheckedChange = { rememberHistory ->
                        vm.setStatelessFreshContext(!rememberHistory)
                    }
                )
            }
        }

        if (panel.includes(EngineSettingsPanel.MODE) && config.activeMode == PreferredAiMode.HYBRID_LOCAL_CLOUD) {
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f))
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        tr("الوضع الهجين الذكي (محلي + سحابي)", "Smart Hybrid (Local Router + Cloud Fallback)"),
                        style = MaterialTheme.typography.titleSmall,
                        color = cyan
                    )
                    Text(
                        tr(
                            "الأوامر القصيرة تعمل محلياً على نموذج متوافق إن ناسب الذاكرة، وتُحوّل المهام الثقيلة أو الصور للسحابة تلقائياً.",
                            "Short commands & offline tasks run on your local model when it fits RAM. Vision screenshots, heavy contexts, or local errors escalate automatically to Cloud API below."
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        // Local Model Manager (always accessible on LOCAL & ALL panels so users can import, switch, load/unload, and clear cache anytime)
        if (panel.includes(EngineSettingsPanel.LOCAL)) {
            Card(shape = MaterialTheme.shapes.medium, modifier = Modifier.themeCardBorder()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            tr("إدارة النماذج المحلية", "Local model manager"),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = String.format(Locale.US, tr("%.1f GB متاح", "%.1f GB free"), freeStorageGb),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = cyan
                        )
                    }
                    Text(
                        text = tr(
                            "حد الذاكرة: <= ${profile.maxLocalModelSizeMb} MB • تخزين خارجي • تفريغ تلقائي بعد ${config.idleUnloadSec} ث",
                            "Tier Budget: <= ${profile.maxLocalModelSizeMb} MB • Stored outside APK • Idle unload ${config.idleUnloadSec}s"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        tr("يدعم المحرك ملفات النص GGUF وLiteRT-LM (امتداد ‎.litertlm). يدعم LiteRT-LM النصوص فقط، ولا يدعم الصور أو الصوت.",
                            "Import GGUF or LiteRT-LM (.litertlm) text files. LiteRT-LM support is text-only, not images or audio."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        tr("تشغيل LiteRT-LM هنا على المعالج (CPU). تشغيل Qualcomm NPU يحتاج حزمة متوافقة مع الجهاز ونموذجًا مخصصًا له.",
                            "LiteRT-LM uses the CPU in this version. Qualcomm NPU requires a matching device runtime and model."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = runtime.statusNote,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace
                    )

                    if (downloadState.phase != DownloadPhase.IDLE) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "${downloadState.phase.name}: ${downloadState.fileName}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                if (downloadState.phase == DownloadPhase.DOWNLOADING || downloadState.phase == DownloadPhase.VERIFYING) {
                                    if (downloadState.totalBytes > 0L) {
                                        LinearProgressIndicator(
                                            progress = { downloadState.progressFraction },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    } else {
                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    }
                                }
                                Text(
                                    text = downloadState.message,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (downloadState.phase == DownloadPhase.FAILED) crimson else emerald
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    when (downloadState.phase) {
                                        DownloadPhase.DOWNLOADING -> {
                                            OutlinedButton(onClick = { vm.pauseModelDownload() }) { Text(tr("إيقاف مؤقت", "Pause")) }
                                            OutlinedButton(onClick = { vm.cancelModelDownload() }) { Text(tr("إلغاء", "Cancel")) }
                                        }
                                        DownloadPhase.PAUSED, DownloadPhase.FAILED -> {
                                            Button(onClick = { vm.resumeModelDownload() }) { Text(tr("استئناف", "Resume")) }
                                            OutlinedButton(onClick = { vm.cancelModelDownload() }) { Text(tr("إلغاء", "Cancel")) }
                                        }
                                        DownloadPhase.COMPLETED -> {
                                            OutlinedButton(onClick = { vm.cancelModelDownload() }) { Text(tr("إغلاق", "Dismiss")) }
                                        }
                                        else -> Unit
                                    }
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            onClick = { localModelPicker.launch(arrayOf("*/*")) }
                        ) {
                            Text(tr("استيراد نموذج", "Import model"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            onClick = { vm.refreshAll() }
                        ) {
                            Text(tr("إعادة الفحص", "Rescan Models"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { showCustomUrlBox = !showCustomUrlBox }
                    ) {
                        Text(
                            if (showCustomUrlBox) tr("إخفاء حقل الرابط", "Hide URL field")
                            else tr("تنزيل نموذج من رابط", "Download model from URL")
                        )
                    }

                    if (showCustomUrlBox) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(tr("تنزيل عبر رابط مباشر أو Hugging Face", "Download by URL or Hugging Face Repo"), style = MaterialTheme.typography.labelLarge)
                                OutlinedTextField(
                                    value = customModelUrl,
                                    onValueChange = { customModelUrl = it },
                                    label = { Text("https://...gguf or owner/repo/file.gguf") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = customModelSha,
                                    onValueChange = { customModelSha = it },
                                    label = { Text(tr("بصمة SHA-256 (مطلوبة)", "SHA-256 checksum (required)")) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    tr("يدعم التنزيل الموثَّق عبر HTTPS فقط. للملف الموجود على الجهاز استخدم «استيراد نموذج».",
                                        "Only verified HTTPS downloads are supported. For a file you already have, use Import model."),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = customModelUrl.isNotBlank() && Regex("[a-fA-F0-9]{64}").matches(customModelSha.trim()) &&
                                        downloadState.phase != DownloadPhase.DOWNLOADING,
                                    onClick = { vm.startCustomUrlDownload(customModelUrl, customModelSha) }
                                ) {
                                    Text(tr("تنزيل (Wi-Fi افتراضياً)", "Download (Wi-Fi default)"))
                                }
                            }
                        }
                    }

                    if (runtime.discoveredModels.isEmpty()) {
                        Text(
                            text = tr(
                                "لا توجد نماذج محلية بعد. اختر ملف ‎.gguf أو ‎.litertlm، أو أدخل رابط التنزيل.",
                                "No local models yet. Import a .gguf or .litertlm file, or enter a download URL."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        runtime.discoveredModels.forEach { m ->
                            val selected = m.pathOrUri == config.selectedLocalModelPath
                            val fit = CuratedModelCatalog.evaluateFit(m.sizeMb, profile)
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    }
                                )
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(m.displayName, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                m.pickerDetails(),
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                        Spacer(Modifier.width(6.dp))
                                        FitBadge(fit = fit, isAr = isAr, emerald = emerald, amber = amber, crimson = crimson)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = when (fit) {
                                                ModelFit.FITS -> tr("مناسب للجهاز (${profile.availRamMb}MB متاح)", "Fits device tier (${profile.availRamMb}MB free)")
                                                ModelFit.TIGHT -> tr("الذاكرة ضيقة (${profile.availRamMb}MB متاح)", "Tight in free RAM (${profile.availRamMb}MB free)")
                                                ModelFit.WONT_FIT -> tr("يتجاوز الحد الآمن ${profile.maxLocalModelSizeMb}MB", "Exceeds ${profile.maxLocalModelSizeMb}MB safe budget")
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = when (fit) {
                                                ModelFit.FITS -> emerald
                                                ModelFit.TIGHT -> amber
                                                ModelFit.WONT_FIT -> crimson
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            val blocked = generationBlock(m)
                                            val isLoaded = blocked == null && runtime.loadedModelPath == m.pathOrUri
                                            if (blocked != null) {
                                                Text(tr(blocked.ar, blocked.en), modifier = Modifier.width(112.dp),
                                                    style = MaterialTheme.typography.labelSmall)
                                            } else {
                                                if (m.pathOrUri.startsWith("content://")) {
                                                    TextButton(
                                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                                                        onClick = { vm.removeImportedLocalModel(m.pathOrUri) }
                                                    ) {
                                                        Text(tr("إزالة", "Remove"), color = crimson, style = MaterialTheme.typography.labelSmall)
                                                    }
                                                }
                                                if (isLoaded) {
                                                    Surface(
                                                        shape = RoundedCornerShape(999.dp),
                                                        color = emerald.copy(alpha = 0.16f)
                                                    ) {
                                                        Text(
                                                            tr("✓ محمّل", "✓ Loaded"),
                                                            color = emerald,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                                        )
                                                    }
                                                } else {
                                                    OutlinedButton(
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                        onClick = {
                                                            vm.selectLocalModel(m.pathOrUri)
                                                            if (!localMode) vm.setAiMode(PreferredAiMode.LOCAL_GGUF)
                                                            if (fit == ModelFit.WONT_FIT) {
                                                                pendingOversizedLoad = m
                                                            } else {
                                                                vm.loadSelectedLocalModel()
                                                            }
                                                        }
                                                    ) {
                                                        Text(if (selected) tr("تحميل", "Load") else tr("استخدام وتحميل", "Use & Load"))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    LocalModelUnloadControl(runtime, modelUnload, vm::unloadLocalModel)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            enabled = !ramBoost.isBusy,
                            onClick = { vm.freezeBackgroundForAi(FreezePreset.EXTREME_AI) }
                        ) {
                            Text(if (ramBoost.isBusy) tr("جارٍ التجميد...", "Freezing...") else tr("تحرير الذاكرة بإيقاف تطبيقات الخلفية", "Extreme RAM Boost"))
                        }
                        if (ramBoost.frozenApps.isNotEmpty()) {
                            OutlinedButton(
                                modifier = Modifier.weight(1f),
                                enabled = !ramBoost.isBusy,
                                onClick = { vm.restoreFrozenApps() }
                            ) {
                                Text(tr("استعادة (${ramBoost.frozenApps.size})", "Restore (${ramBoost.frozenApps.size})"))
                            }
                        }
                    }

                    ramBoost.statusMessage?.let { boostNote ->
                        Text(
                            text = boostNote,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = emerald
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            modifier = Modifier.weight(1f),
                            enabled = config.selectedLocalModelPath.isNotBlank() && !runtime.isLoading &&
                                modelUnload != ModelUnloadState.WAITING,
                            onClick = {
                                val info = selectedModelInfo
                                if (info != null && CuratedModelCatalog.evaluateFit(info.sizeMb, profile) == ModelFit.WONT_FIT) {
                                    pendingOversizedLoad = info
                                } else {
                                    vm.loadSelectedLocalModel()
                                }
                            }
                        ) {
                            Text(if (runtime.isLoading) tr("جارٍ التحميل...", "Loading...") else tr("تحميل النموذج", "Load Model"))
                        }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = { vm.clearLocalContextCache() }
                        ) {
                            Text(tr("مسح الكاش KV", "Clear KV Cache"))
                        }
                    }

                    val speedTag = runtime.lastTokPerSec?.let { " • ${String.format(Locale.US, "%.1f", it)} tok/s" }.orEmpty()
                    Text(
                        text = "${config.contextSize} ctx • ${config.threads}T • ${config.idleUnloadSec}s • arch=${runtime.loadedArchitecture}$speedTag",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LocalBenchmarkLab(
                        runner = vm.localBenchmark,
                        ready = config.selectedLocalModelPath.isNotBlank() &&
                            config.selectedLocalModelPath == runtime.loadedModelPath && !runtime.isLoading,
                        coldReady = config.selectedLocalModelPath.isNotBlank() &&
                            runtime.loadedModelPath == null && !runtime.isLoading &&
                            selectedModelInfo?.let { CuratedModelCatalog.evaluateFit(it.sizeMb, profile) != ModelFit.WONT_FIT } == true,
                    )

                    if (!benchmarkBanner.isNullOrBlank()) {
                        Text(
                            text = benchmarkBanner.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = emerald
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = config.contextSize == 1024 && config.threads == 2,
                            onClick = { vm.updateLocalTuning(1024, 2, 0, 90) },
                            label = { Text(tr("خفيف (1K/2T)", "Entry Safe (1K/2T)")) }
                        )
                        FilterChip(
                            selected = config.contextSize == 2048 && config.threads == 4,
                            onClick = { vm.updateLocalTuning(2048, 4, 0, 180) },
                            label = { Text(tr("متوازن (2K/4T)", "Balanced (2K/4T)")) }
                        )
                        FilterChip(
                            selected = config.contextSize == 4096 && config.threads == 6,
                            onClick = { vm.updateLocalTuning(4096, 6, 0, 600) },
                            label = { Text(tr("قوي (4K/6T)", "High (4K/6T)")) }
                        )
                        FilterChip(
                            selected = config.contextSize == 4096 && config.threads >= 8,
                            onClick = { vm.updateLocalTuning(4096, profile.cpuCores.coerceAtMost(8), 0, 900) },
                            label = { Text(tr("فائق (4K/8T)", "Ultra (4K/8T)")) }
                        )
                    }


                }
            }
        }

        // Cloud API config (always accessible on PROVIDER & ALL panels so users can configure OpenAI-compatible endpoints freely)
        if (panel.includes(EngineSettingsPanel.PROVIDER)) {
            val isGeminiSelected = GeminiStudioEndpoint.isGoogleOrigin(baseUrlDraft)
            val isLanSelected = !isGeminiSelected && (
                baseUrlDraft.trim().trimEnd('/').equals(ApiPreset.LOCAL_OLLAMA.baseUrl.trimEnd('/'), ignoreCase = true) ||
                    com.privagpt.mobile.ai.provider.ProviderErrorClassifier.isLocalOrLanUrl(baseUrlDraft)
                )
            val isCustomSelected = !isGeminiSelected && !isLanSelected
            val matchedPreset = when {
                isGeminiSelected -> ApiPreset.GEMINI_OPENAI
                isLanSelected -> ApiPreset.LOCAL_OLLAMA
                else -> ApiPreset.entries.firstOrNull {
                    it != ApiPreset.OPENROUTER &&
                        baseUrlDraft.trim().trimEnd('/').equals(it.baseUrl.trimEnd('/'), ignoreCase = true)
                }
            }
            val keyHelpLink = matchedPreset?.let { GuidanceCatalog.apiKeyHelpForPreset(it) }
            val transportIssue = baseUrlDraft.isNotBlank() &&
                EndpointOriginPolicy.validateRequestTransport(baseUrlDraft.trim()) != null

            Card(shape = MaterialTheme.shapes.medium, modifier = Modifier.themeCardBorder()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (config.activeMode == PreferredAiMode.HYBRID_LOCAL_CLOUD) {
                            tr("إعدادات السحابة الاحتياطية", "Cloud Fallback API")
                        } else {
                            tr("نقطة اتصال السحابة / LAN", "Cloud / LAN Endpoint")
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        tr(
                            "كل مزوّد أو نطاق يحتفظ بمفتاحه المستقل مشفراً عبر Android Keystore لمنع تسرّب المفاتيح بين المزوّدين.",
                            "Each host origin stores its own API key encrypted via Android Keystore, isolating credentials across providers."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (keyStoreStatus != CredentialStorageStatus.AVAILABLE) {
                        val permanent = keyStoreStatus == CredentialStorageStatus.PERMANENTLY_INVALIDATED
                        Text(
                            if (permanent) tr(
                                "مفتاح التشفير القديم أبطلَه أندرويد نهائيًا. بياناته لم تُحذف.",
                                "Android permanently invalidated the old encryption key. Its data was not deleted."
                            ) else tr(
                                "مخزن المفاتيح غير متاح حاليًا. افتح قفل الجهاز وجرّب مرة أخرى. بياناتك لم تُحذف.",
                                "Key storage is unavailable. Unlock your device and try again. Your data was not deleted."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = crimson
                        )
                        OutlinedButton(
                            onClick = { vm.retryCredentialStorage() },
                            enabled = !keyStoreBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(tr("إعادة محاولة فتح المخزن", "Retry opening key store")) }
                        if (permanent) {
                            OutlinedButton(
                                onClick = { confirmFreshKeyStore = true },
                                enabled = !keyStoreBusy,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(tr("ابدأ بمخزن مشفّر جديد", "Start a new encrypted store")) }
                        }
                    }
                    Text(
                        tr(
                            "اختر مزوّداً جاهزاً أو خادماً مخصصاً متوافقاً مع OpenAI:",
                            "Choose a ready preset or a custom OpenAI-compatible server:"
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = cyan
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val hasGeminiKey = EndpointOriginPolicy.normalizeOrigin(ApiPreset.GEMINI_OPENAI.baseUrl) in config.configuredOrigins
                        FilterChip(
                            selected = isGeminiSelected,
                            onClick = {
                                vm.applyApiPreset(ApiPreset.GEMINI_OPENAI)
                                baseUrlDraft = "${GeminiStudioEndpoint.BASE_URL}/"
                                apiKeyDraft = ""
                                showApiKey = false
                            },
                            label = {
                                Text(
                                    if (hasGeminiKey) tr("✓ Google AI Studio (Gemini)", "✓ Google AI Studio (Gemini)")
                                    else tr("✨ Google AI Studio (Gemini)", "✨ Google AI Studio (Gemini)")
                                )
                            }
                        )
                        FilterChip(
                            selected = isLanSelected,
                            onClick = {
                                vm.applyApiPreset(ApiPreset.LOCAL_OLLAMA)
                                baseUrlDraft = ApiPreset.LOCAL_OLLAMA.baseUrl
                                apiKeyDraft = ""
                                showApiKey = false
                            },
                            label = {
                                Text(tr("🏠 خادم خاص / شبكة محلية (Ollama / LAN)", "🏠 Private Server / LAN (Ollama)"))
                            }
                        )
                        FilterChip(
                            selected = isCustomSelected,
                            onClick = {
                                if (!isCustomSelected) {
                                    baseUrlDraft = ""
                                    apiKeyDraft = ""
                                    modelDraft = ""
                                    showApiKey = false
                                }
                            },
                            label = {
                                Text(tr("🔧 OpenAI-Compatible مخصص", "🔧 Custom OpenAI-Compatible"))
                            }
                        )
                    }
                    if (isGeminiSelected) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = cyan.copy(alpha = 0.12f)
                        ) {
                            Text(
                                tr(
                                    "Google AI Studio (Gemini): الرابط القياسي https://generativelanguage.googleapis.com/v1beta/openai/ — أضف مفتاح Gemini ثم اضغط «جلب النماذج (/models)» واختر النموذج.",
                                    "Google AI Studio (Gemini): standard endpoint https://generativelanguage.googleapis.com/v1beta/openai/ — add your Gemini API key, then tap Fetch Models (/models)."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    } else if (isLanSelected) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = emerald.copy(alpha = 0.12f)
                        ) {
                            Text(
                                tr(
                                    "خادم خاص / شبكة محلية (Ollama / vLLM / LM Studio): يعمل على جهازك أو شبكتك الخاصة دون مغادرة البيانات لأي شركة خارجية.",
                                    "Private Server / LAN (Ollama / vLLM / LM Studio): runs on your own machine or private network with zero external vendor lock-in."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    } else {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                        ) {
                            Text(
                                tr(
                                    "خادم OpenAI-Compatible مخصص: اكتب أي رابط Base URL ومفتاح API ومعرّف نموذج تريده، ثم اضغط «جلب النماذج» أو «حفظ واختبار الاتصال».",
                                    "Custom OpenAI-Compatible endpoint: enter any Base URL, API Key, and Model ID, then tap Fetch Models or Save & Test Connection."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = baseUrlDraft,
                        onValueChange = { nextUrl ->
                            if (EndpointOriginPolicy.normalizeOrigin(nextUrl) != EndpointOriginPolicy.normalizeOrigin(baseUrlDraft)) {
                                apiKeyDraft = ""
                                showApiKey = false
                            }
                            baseUrlDraft = nextUrl
                        },
                        label = { Text(tr("رابط الخادم (Base URL)", "Base URL")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().revealEditorAboveIme()
                    )
                    val draftOrigin = EndpointOriginPolicy.normalizeOrigin(baseUrlDraft)
                    val hasSavedKey = keyStoreStatus == CredentialStorageStatus.AVAILABLE && !keyStoreBusy &&
                        vm.hasSavedApiKey(baseUrlDraft)
                    if (draftOrigin.isNotBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("النطاق المرتبط بالمفتاح: $draftOrigin", "Key isolated to origin: $draftOrigin"),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            if (hasSavedKey) {
                                Text(
                                    text = tr("مسح المفتاح", "Clear key"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = crimson,
                                    modifier = Modifier.clickable {
                                        vm.clearCurrentOriginApiKey(baseUrlDraft)
                                        apiKeyDraft = ""
                                    }
                                )
                            }
                        }
                    }
                    if (transportIssue) {
                        Text(
                            text = tr(
                                "استخدم HTTPS لعناوين الشبكة المحلية أو الإنترنت. يُسمح بـ HTTP فقط لخادم محلي على نفس الجهاز.",
                                "Use HTTPS for LAN or remote endpoints. HTTP is allowed only for localhost on this device."
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = crimson
                        )
                    }
                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = { apiKeyDraft = it },
                        label = { Text(tr("أضف أو استبدل مفتاح API", "Add or replace API key")) },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Password
                        ),
                        supportingText = {
                            Text(if (hasSavedKey)
                                tr("مفتاح محفوظ على هذا الجهاز. اترك الخانة فارغة للإبقاء عليه.", "Key saved on this device. Leave blank to keep it.")
                            else tr("لا يوجد مفتاح محفوظ لهذا النطاق.", "No key saved for this endpoint."))
                        },
                        visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showApiKey = !showApiKey }) {
                                Icon(
                                    imageVector = if (showApiKey) PrivaIcons.VisibilityOff else PrivaIcons.Visibility,
                                    contentDescription = if (showApiKey) tr("إخفاء المفتاح", "Hide API key") else tr("إظهار المفتاح", "Show API key")
                                )
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().revealEditorAboveIme()
                    )
                    if (keyHelpLink != null) {
                        Text(
                            text = "${tr("الحصول على مفتاح:", "Where do I get this?")} ${keyHelpLink.title}",
                            style = MaterialTheme.typography.labelSmall,
                            color = cyan,
                            modifier = Modifier.clickable {
                                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(keyHelpLink.url))) }
                            }
                        )
                    }
                    OutlinedTextField(
                        value = modelDraft,
                        onValueChange = { modelDraft = it },
                        label = { Text(tr("معرّف النموذج (Model ID)", "Model ID")) },
                        supportingText = { Text(tr("أدخل معرّف النموذج أو اضغط «جلب النماذج» من أي خادم متوافق مع OpenAI.", "Enter Model ID or tap Fetch Models from any OpenAI-compatible server.")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("ai_engine_cloud_model_id").revealEditorAboveIme()
                    )
                    OutlinedButton(
                        onClick = {
                            cloudModelFilter = ""
                            vm.fetchCloudModels(baseUrlDraft, apiKeyDraft) {
                                showCloudModelPicker = true
                            }
                        },
                        enabled = !isFetchingCloudModels && !keyStoreBusy && !transportIssue && baseUrlDraft.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (isFetchingCloudModels) tr("جارٍ جلب النماذج من /models...", "Fetching /models...")
                            else tr("🔄 جلب النماذج المتاحة من الخادم (OpenAI /models)", "🔄 Fetch Available Models (/models)")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            modifier = Modifier.weight(1.35f),
                            enabled = !isTestingConn && !keyStoreBusy && !transportIssue && baseUrlDraft.isNotBlank(),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            onClick = {
                                vm.testCloudConnection(baseUrlDraft, apiKeyDraft, modelDraft)
                                apiKeyDraft = ""
                                showApiKey = false
                            }
                        ) {
                            Text(
                                if (isTestingConn) tr("جارٍ الاختبار...", "Testing...")
                                else tr("حفظ واختبار الاتصال", "Save & Test Connection"),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            modifier = Modifier.weight(0.85f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            enabled = !keyStoreBusy && !transportIssue && baseUrlDraft.isNotBlank(),
                            onClick = {
                                val saved = vm.saveApiConfig(baseUrlDraft, apiKeyDraft, modelDraft)
                                apiKeyDraft = ""
                                showApiKey = false
                                if (saved && !cloudMode) {
                                    vm.setAiMode(PreferredAiMode.CLOUD_OPENAI)
                                }
                            }
                        ) {
                            Text(
                                if (cloudMode) tr("حفظ فقط", "Save Only")
                                else tr("حفظ وتفعيل", "Save & Use"),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (isTestingConn) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    connResult?.let { res ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = if (res.ok) emerald.copy(alpha = 0.14f) else crimson.copy(alpha = 0.14f)
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (res.ok) {
                                        tr("✓ تم الاتصال بنجاح • ${res.latencyMs}ms", "✓ Connected • ${res.latencyMs}ms")
                                    } else {
                                        tr("✗ فشل الاتصال (${res.errorKind.badge}) • ${res.latencyMs}ms", "✗ Connection failed (${res.errorKind.badge}) • ${res.latencyMs}ms")
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (res.ok) emerald else crimson
                                )
                                Text(text = res.message, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        if (panel.includes(EngineSettingsPanel.LOCAL) || panel.includes(EngineSettingsPanel.PROVIDER)) {
            AdvancedGenerationControlsCard(vm = vm, config = config, profile = profile)
        }

    }

    if (showCloudModelPicker && discoveredCloudModels.isNotEmpty()) {
        val visibleModels = remember(discoveredCloudModels, cloudModelFilter) {
            val q = cloudModelFilter.trim()
            if (q.isEmpty()) discoveredCloudModels
            else discoveredCloudModels.filter { it.contains(q, ignoreCase = true) }
        }
        AlertDialog(
            onDismissRequest = { showCloudModelPicker = false },
            title = { Text(tr("اختر نموذجًا (${discoveredCloudModels.size})", "Select Model (${discoveredCloudModels.size})")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = cloudModelFilter,
                        onValueChange = { cloudModelFilter = it },
                        label = { Text(tr("تصفية النماذج", "Filter models")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Column(
                        modifier = Modifier
                            .heightIn(max = 280.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        visibleModels.take(150).forEach { id ->
                            TextButton(
                                onClick = {
                                    modelDraft = id
                                    vm.saveApiConfig(baseUrlDraft, apiKeyDraft, id)
                                    apiKeyDraft = ""
                                    showApiKey = false
                                    showCloudModelPicker = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(id, modifier = Modifier.fillMaxWidth(), fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCloudModelPicker = false }) { Text(tr("إغلاق", "Close")) }
            }
        )
    }

    if (confirmFreshKeyStore && keyStoreStatus == CredentialStorageStatus.PERMANENTLY_INVALIDATED) {
        AlertDialog(
            onDismissRequest = { confirmFreshKeyStore = false },
            title = { Text(tr("فتح مخزن مفاتيح جديد؟", "Start a new key store?")) },
            text = { Text(tr(
                "سيكون المخزن الجديد فارغًا، وستحتاج إلى إعادة إضافة مفاتيح مزوّديك. لن يحذف التطبيق المخزن القديم أو محادثاتك.",
                "The new store starts empty. You will need to re-enter all provider keys. The old store and your chats will not be deleted."
            )) },
            confirmButton = {
                TextButton(enabled = !keyStoreBusy, onClick = {
                    confirmFreshKeyStore = false
                    apiKeyDraft = ""
                    showApiKey = false
                    vm.startFreshCredentialStorage(confirmed = true)
                }) { Text(tr("ابدأ بمخزن جديد", "Start a new store")) }
            },
            dismissButton = {
                TextButton(onClick = { confirmFreshKeyStore = false }) { Text(tr("إلغاء", "Cancel")) }
            }
        )
    }

    pendingOversizedLoad?.let { target ->
        val estRam = CuratedModelCatalog.estimateRamMb(target.sizeMb)
        AlertDialog(
            onDismissRequest = { pendingOversizedLoad = null },
            title = { Text(tr("النموذج أكبر من ذاكرة الجهاز", "Model Exceeds Device RAM Tier")) },
            text = {
                Text(
                    tr(
                        "'${target.displayName}' (${target.sizeMb} MB، يحتاج ~${estRam} MB) يتجاوز الحد الآمن (${profile.maxLocalModelSizeMb} MB). قد يتسبب في بطء أو إغلاق التطبيق.",
                        "'${target.displayName}' (${target.sizeMb} MB, ~${estRam} MB RAM needed) exceeds the safe budget for ${profile.tier.displayName} (<= ${profile.maxLocalModelSizeMb} MB)."
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingOversizedLoad = null
                        vm.loadSelectedLocalModel()
                    }
                ) { Text(tr("تحميل على أي حال", "Load Anyway")) }
            },
            dismissButton = {
                OutlinedButton(onClick = { pendingOversizedLoad = null }) { Text(tr("إلغاء", "Cancel")) }
            }
        )
    }

    if (!panel.includes(EngineSettingsPanel.LOCAL)) return
    pendingMetered?.let { req ->
        AlertDialog(
            onDismissRequest = { vm.dismissMeteredDownload() },
            title = { Text(tr("التنزيل عبر بيانات الهاتف؟", "Download Over Mobile Data?")) },
            text = {
                val sizeStr = if (req.estimatedSizeMb > 0) " (~${req.estimatedSizeMb} MB)" else ""
                Text(
                    tr(
                        "شبكة Wi-Fi غير متصلة. هل تريد تنزيل '${req.fileName}'$sizeStr عبر بيانات الهاتف؟",
                        "Wi-Fi is not active. Download '${req.fileName}'$sizeStr using mobile data?"
                    )
                )
            },
            confirmButton = {
                Button(onClick = { vm.confirmMeteredDownload(rememberChoice = false) }) {
                    Text(tr("استخدام البيانات مرة", "Use Mobile Data Once"))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { vm.dismissMeteredDownload() }) {
                    Text(tr("انتظار Wi-Fi", "Wait for Wi-Fi"))
                }
            }
        )
    }
}

@Composable
internal fun AdvancedGenerationControlsCard(
    vm: PrivaViewModel,
    config: com.privagpt.mobile.features.engine.EngineConfigUiState,
    profile: com.privagpt.mobile.core.hardware.HardwareProfile
) {
    val cyan = themeCyan()
    val maxCores = profile.cpuCores.coerceAtLeast(1)
    var tempDraft by remember(config.generationTemperature) { mutableFloatStateOf(config.generationTemperature) }
    var maxTokensDraft by remember(config.generationMaxTokens) { mutableIntStateOf(config.generationMaxTokens) }
    var ctxDraft by remember(config.contextSize) { mutableIntStateOf(config.contextSize) }
    var threadsDraft by remember(config.threads, maxCores) { mutableIntStateOf(config.threads.coerceIn(1, maxCores)) }

    Card(shape = MaterialTheme.shapes.medium, modifier = Modifier.themeCardBorder()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        tr("التحكم المتقدم في التوليد", "Advanced Generation Controls"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        tr(
                            "تُطبّق القيم فعلياً على التوليد المحلي والسحابي.",
                            "Applied directly to both Local GGUF and Cloud API generation."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = { vm.resetGenerationDefaults() }) {
                    Text(tr("استعادة الافتراضي", "Reset defaults"))
                }
            }

            // Temperature
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(tr("درجة الإبداع (Temperature)", "Temperature"), style = MaterialTheme.typography.labelLarge)
                    Text(
                        String.format(Locale.US, "%.2f", tempDraft),
                        style = MaterialTheme.typography.labelLarge,
                        fontFamily = FontFamily.Monospace,
                        color = cyan
                    )
                }
                Slider(
                    value = tempDraft,
                    onValueChange = { tempDraft = ((it * 20f).roundToInt() / 20f).coerceIn(0.0f, 1.5f) },
                    onValueChangeFinished = {
                        vm.updateGenerationParams(tempDraft, maxTokensDraft, ctxDraft, threadsDraft)
                    },
                    valueRange = 0.0f..1.5f
                )
            }

            // Max Tokens
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(tr("الحد الأقصى للرموز (Max Tokens)", "Max Tokens"), style = MaterialTheme.typography.labelLarge)
                    Text(
                        if (config.isCustomMaxTokens) "$maxTokensDraft" else "$maxTokensDraft (${tr("تلقائي", "Auto")})",
                        style = MaterialTheme.typography.labelLarge,
                        fontFamily = FontFamily.Monospace,
                        color = cyan
                    )
                }
                Slider(
                    value = maxTokensDraft.toFloat().coerceIn(128f, 4096f),
                    onValueChange = { raw ->
                        maxTokensDraft = ((raw / 128f).roundToInt() * 128).coerceIn(128, 4096)
                    },
                    onValueChangeFinished = {
                        vm.updateGenerationParams(tempDraft, maxTokensDraft, ctxDraft, threadsDraft)
                    },
                    valueRange = 128f..4096f
                )
            }

            // Local Context Size
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(tr("حجم السياق المحلي (Context Size)", "Local Context Size"), style = MaterialTheme.typography.labelLarge)
                    Text(
                        "$ctxDraft tokens",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        color = cyan
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(1024, 2048, 4096).forEach { size ->
                        FilterChip(
                            selected = ctxDraft == size,
                            onClick = {
                                ctxDraft = size
                                vm.updateGenerationParams(tempDraft, maxTokensDraft, ctxDraft, threadsDraft)
                            },
                            label = { Text("${size / 1024}K") }
                        )
                    }
                }
            }

            // Local CPU Threads
            if (maxCores > 1) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(tr("خيوط المعالج للمحلي (CPU Threads)", "Local CPU Threads"), style = MaterialTheme.typography.labelLarge)
                        Text(
                            "$threadsDraft / $maxCores",
                            style = MaterialTheme.typography.labelLarge,
                            fontFamily = FontFamily.Monospace,
                            color = cyan
                        )
                    }
                    Slider(
                        value = threadsDraft.toFloat(),
                        onValueChange = { threadsDraft = it.roundToInt().coerceIn(1, maxCores) },
                        onValueChangeFinished = {
                            vm.updateGenerationParams(tempDraft, maxTokensDraft, ctxDraft, threadsDraft)
                        },
                        valueRange = 1f..maxCores.toFloat(),
                        steps = (maxCores - 2).coerceAtLeast(0)
                    )
                }
            }
        }
    }
}

@Composable
private fun FitBadge(
    fit: ModelFit,
    isAr: Boolean,
    emerald: Color,
    amber: Color,
    crimson: Color
) {
    val color = when (fit) {
        ModelFit.FITS -> emerald
        ModelFit.TIGHT -> amber
        ModelFit.WONT_FIT -> crimson
    }
    Surface(
        color = color.copy(alpha = 0.16f),
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = fit.localizedLabel(isAr),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun SpecializedModelCard(
    vm: PrivaViewModel,
    config: com.privagpt.mobile.features.engine.EngineConfigUiState,
    discoveredModels: List<LocalModelInfo>
) {
    val context = LocalContext.current
    val chooseWhisper = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.importWhisperModel(context, it) }
    }
    var expanded by remember { mutableStateOf(false) }
    var localPicker by remember { mutableStateOf<ModelRole?>(null) }
    var cloudPicker by remember(config.baseUrl) { mutableStateOf<ModelRole?>(null) }
    Card(shape = MaterialTheme.shapes.medium, modifier = Modifier.themeCardBorder()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("توزيع النماذج حسب المهمة", "Models by task"), style = MaterialTheme.typography.titleMedium)
            Text(
                tr(
                    "المحادثة لها نموذجها الأساسي. اختار نماذج مستقلة للترجمة والملفات وتخطيط الأوامر. نماذج النص المحلية تتبدل عند الحاجة ولا تُحمَّل كلها معًا.",
                    "Chat keeps its own default. Assign separate models to translation, files, and command planning. Local text models swap on demand instead of all loading together."
                ),
                style = MaterialTheme.typography.bodySmall
            )
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) tr("إخفاء الاختيارات", "Hide assignments") else tr("اختيار النماذج", "Configure assignments"))
            }
            if (expanded) {
                Text(
                    tr(
                        "الاختيار المحلي يعمل في الوضع المحلي، ويمنع الرجوع للسحابة في الهجين لتلك المهمة. إعدادات السحابة تعمل مع مسار API وعلى النطاق المحفوظ فقط.",
                        "Local assignments apply in Local mode and prevent Hybrid cloud fallback for that task. Cloud assignments apply to API requests and are saved per endpoint origin."
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
                ModelRole.entries.forEach { role ->
                    Text(role.title(), style = MaterialTheme.typography.titleSmall)
                    if (role.localGgufSupported) {
                        val path = config.localRoleModels[role].orEmpty()
                        val label = discoveredModels.firstOrNull { it.pathOrUri == path }?.displayName
                            ?: path.substringAfterLast('/').ifBlank { tr("النموذج الافتراضي", "Default model") }
                        OutlinedButton(onClick = { localPicker = role }, modifier = Modifier.fillMaxWidth()) {
                            Text(tr("محلي: ", "Local: ") + label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        Text(tr("قراءة الصور فقط، لا توليد. تحليل الصور يحتاج مزوّد سحابي يدعم الرؤية.", "Image understanding only, not generation. Choose a cloud provider with vision support."), style = MaterialTheme.typography.bodySmall)
                    }
                    val cloud = config.cloudRoleModels[role].orEmpty().ifBlank { tr("النموذج الافتراضي", "Default model") }
                    OutlinedButton(onClick = { cloudPicker = role }, modifier = Modifier.fillMaxWidth()) {
                        Text(tr("API: ", "API: ") + cloud, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                Text(tr("تحويل الصوت إلى نص (Whisper)", "Speech to text (Whisper)"), style = MaterialTheme.typography.titleSmall)
                OutlinedButton(onClick = { chooseWhisper.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
                    Text(tr("استيراد ملف Whisper من الجهاز", "Import Whisper model file"))
                }
                var speechPath by remember(config.selectedWhisperPath) { mutableStateOf(config.selectedWhisperPath) }
                OutlinedTextField(
                    value = speechPath,
                    onValueChange = { speechPath = it },
                    label = { Text(tr("مسار نموذج Whisper المحلي", "Local Whisper model path")) },
                    supportingText = { Text(tr("نموذج صوتي منفصل بامتداد ‎.bin، وليس نموذج محادثة.", "Separate .bin speech model, not a chat model.")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = { vm.setWhisperModelPath(speechPath) }, enabled = speechPath.trim() != config.selectedWhisperPath) {
                    Text(tr("حفظ مسار النموذج الصوتي", "Save speech model path"))
                }
            }
        }
    }

    localPicker?.let { role ->
        val models = discoveredModels.filter(role::acceptsLocalModel)
        AlertDialog(
            onDismissRequest = { localPicker = null },
            title = { Text(role.title()) },
            text = {
                Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                    TextButton(onClick = { vm.setLocalRoleModel(role, ""); localPicker = null }) {
                        Text(tr("استخدم النموذج الافتراضي", "Use the default model"))
                    }
                    models.forEach { model ->
                        TextButton(onClick = { vm.setLocalRoleModel(role, model.pathOrUri); localPicker = null }) {
                            Text("${model.formatBadge()} · ${model.displayName} · ${model.sizeMb} MB", maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (models.isEmpty()) {
                        Text(tr("أضف نموذج نص محلي متوافق أولًا.", "Import a compatible local text model first."))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { localPicker = null }) { Text(tr("إغلاق", "Close")) } }
        )
    }
    cloudPicker?.let { role ->
        var draft by remember(role, config.baseUrl) { mutableStateOf(config.cloudRoleModels[role].orEmpty()) }
        AlertDialog(
            onDismissRequest = { cloudPicker = null },
            title = { Text(role.title()) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(EndpointOriginPolicy.normalizeOrigin(config.baseUrl))
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        singleLine = true,
                        label = { Text(tr("معرّف النموذج لدى المزوّد", "Provider model ID")) },
                        modifier = Modifier.fillMaxWidth().revealEditorAboveIme(),
                        supportingText = {
                            Text(if (role == ModelRole.VISION)
                                tr("اختر نموذجًا يدعم إدخال الصور. اترك الحقل فارغًا لاستخدام النموذج الافتراضي.", "Use a model that accepts image input; leave blank for default.")
                            else tr("اتركه فارغًا لاستخدام الافتراضي.", "Leave blank to use the default."))
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.setCloudRoleModel(role, config.baseUrl, draft); cloudPicker = null }) {
                    Text(tr("حفظ", "Save"))
                }
            },
            dismissButton = { TextButton(onClick = { cloudPicker = null }) { Text(tr("إلغاء", "Cancel")) } }
        )
    }
}

@Composable
private fun ModelRole.title(): String = when (this) {
    ModelRole.TRANSLATION -> tr("الترجمة", "Translation")
    ModelRole.FILES_QA -> tr("أسئلة الملفات", "Files Q&A")
    ModelRole.TOOL_PLANNING -> tr("تخطيط إجراءات المساعد", "Assistant action planning")
    ModelRole.VISION -> tr("قراءة الصور", "Image understanding")
}
