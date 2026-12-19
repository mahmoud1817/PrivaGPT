package com.privagpt.mobile.ui.screens

import com.privagpt.mobile.core.speech.AppSpeech
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import kotlinx.coroutines.launch
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.result.PickVisualMediaRequest
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.ai.common.generationBlock
import com.privagpt.mobile.R
import com.privagpt.mobile.ai.common.ChatTurn
import com.privagpt.mobile.ai.common.ModelRole
import com.privagpt.mobile.core.privacy.PrivacyFirewall
import com.privagpt.mobile.ai.local.CuratedModelCatalog
import com.privagpt.mobile.ai.local.ModelFit
import com.privagpt.mobile.features.chat.ChatDocument
import com.privagpt.mobile.features.chat.ChatDocumentState
import com.privagpt.mobile.features.chat.ChatDocumentCloudTarget
import com.privagpt.mobile.features.chat.chatDocumentMode
import com.privagpt.mobile.ai.common.ReplyLanguageCleaner
import com.privagpt.mobile.ai.provider.ProviderErrorClassifier
import com.privagpt.mobile.ai.speech.InAppSpeechController
import com.privagpt.mobile.ai.speech.rememberInAppSpeechSession
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.core.security.ApiPreset
import com.privagpt.mobile.core.safety.ToolApprovalStatus
import com.privagpt.mobile.core.security.EndpointOriginPolicy
import com.privagpt.mobile.features.chat.chatModelReady
import com.privagpt.mobile.features.chat.cloudChatReady
import com.privagpt.mobile.ai.orchestrator.ActionIntentClassifier
import com.privagpt.mobile.features.chat.ChatBubble
import com.privagpt.mobile.features.chat.AiAppLaunchOnly
import com.privagpt.mobile.features.chat.ChatUserHandoff
import com.privagpt.mobile.features.taskplanner.DelayedOpenRequest
import com.privagpt.mobile.features.chat.EmptyChatHero
import com.privagpt.mobile.ui.PrivaViewModel
import com.privagpt.mobile.ui.theme.AuroraPulse
import com.privagpt.mobile.ui.theme.PrivaIcons
import com.privagpt.mobile.ui.theme.isArabicUi
import com.privagpt.mobile.ui.theme.localizedTitle
import com.privagpt.mobile.ui.theme.formatBadge
import com.privagpt.mobile.ui.theme.pickerDetails
import com.privagpt.mobile.ui.theme.themeAmber
import com.privagpt.mobile.ui.theme.themeCrimson
import com.privagpt.mobile.ui.theme.themeCyan
import com.privagpt.mobile.ui.theme.tr
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val CHAT_DOCUMENT_TYPES = arrayOf(
    "text/*", "application/json", "application/xml", "application/pdf",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    vm: PrivaViewModel,
    onOpenEngineSettings: () -> Unit,
    onOpenFiles: () -> Unit
) {
    val ctx = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    fun hideKeyboardForVoice() {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }
    val isAr = isArabicUi()
    val cyan = themeCyan()
    val amber = themeAmber()
    val crimson = themeCrimson()
    val defaultImagePrompt = tr("اشرح محتوى هذه الصورة.", "Describe this image.")
    val defaultDocumentPrompt = tr("لخّص هذا الملف.", "Summarize this file.")

    val config by vm.engineConfig.collectAsState()
    val runtime by vm.localRuntimeState.collectAsState()
    val sessions by vm.chatSessions.collectAsState()
    val activeSessionId by vm.activeSessionId.collectAsState()
    val storedMessages by vm.activeChatMessages.collectAsState()
    val messages = remember(activeSessionId, storedMessages) { storedMessages.filter { it.sessionId == activeSessionId } }
    val useConversationContext by vm.useConversationContext.collectAsState()
    val useLocalRollingHistory by vm.useLocalRollingHistory.collectAsState()
    val useLocalChatMemory by vm.useLocalChatMemory.collectAsState()
    val isStreaming by vm.isChatStreaming.collectAsState()
    val chatStatus by vm.chatStatus.collectAsState()
    val chatRouteBadge by vm.chatRouteBadge.collectAsState()
    val livePreview by vm.liveStreamPreview.collectAsState()
    val chatApprovals by vm.pendingChatConfirmations.collectAsState()
    val pendingChatConfirmations = chatApprovals.filter {
        it.call.sessionId == activeSessionId && it.status == ToolApprovalStatus.PENDING
    }

    val drafts by vm.chatDrafts.collectAsState()
    val inputDraft = drafts[activeSessionId ?: 0L].orEmpty()
    fun updateDraft(value: String) { vm.updateChatDraft(activeSessionId, value) }
    fun currentDraftFor(session: Long?) = vm.chatDrafts.value[session ?: 0L].orEmpty()
    val pendingWebRetry by vm.pendingChatWebRetry.collectAsState()
    val documentState by vm.chatDocument.collectAsState()
    val selectedDocument = (documentState as? ChatDocumentState.Ready)?.document
    val hasDocument = documentState !is ChatDocumentState.Empty
    var documentApproval by remember(activeSessionId) { mutableStateOf<Triple<ChatDocument, String, ChatDocumentCloudTarget>?>(null) }
    var pickerDocumentOwner by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedImage by remember(activeSessionId) { mutableStateOf<Uri?>(null) }
    var imageApprovalPrompt by remember(activeSessionId) { mutableStateOf<String?>(null) }
    var photoPickerSession by remember { mutableStateOf<Long?>(null) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val owner = photoPickerSession
        photoPickerSession = null
        if (uri != null && owner != null && owner == (vm.activeSessionId.value ?: 0L)) {
            vm.removeChatDocument()
            documentApproval = null
            selectedImage = uri
        }
    }
    val localOnly by PrivacyFirewall.enabled.collectAsState()
    var attachWeb by remember(activeSessionId, config.chatDefaultWebSearch) {
        mutableStateOf(config.chatDefaultWebSearch && !localOnly)
    }
    val hardwareProfile by vm.hardwareProfile.collectAsState()
    var oversizedLoadPath by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(localOnly) { if (localOnly) attachWeb = false }
    val autoSendVoice = config.chatAutoSendVoice
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val drawerScope = rememberCoroutineScope()
    var showModelSheet by remember { mutableStateOf(false) }

    var clearSessionId by remember { mutableStateOf<Long?>(null) }
    var deleteSessionId by remember { mutableStateOf<Long?>(null) }

    var isHoldRecording by remember { mutableStateOf(false) }
    var micPressInProgress by remember { mutableStateOf(false) }
    var reviewVoiceOnly by remember { mutableStateOf(false) }
    var voiceDraftOwner by remember { mutableStateOf<Long?>(null) }
    var earlyFinalSpeech by remember { mutableStateOf("") }
    var pendingAutoSendOnFinal by remember { mutableStateOf(false) }
    var voiceSeconds by remember { mutableIntStateOf(0) }

    val listState = rememberLazyListState()
    var followLatest by remember(activeSessionId) { mutableStateOf(true) }
    val readingScroll = remember(activeSessionId) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) followLatest = false
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(listState, activeSessionId) {
        snapshotFlow { !listState.isScrollInProgress && !listState.canScrollForward }
            .collect { atEnd -> if (atEnd) followLatest = true }
    }
    var lastScrolledSessionId by remember { mutableStateOf<Long?>(null) }
    var lastMessageCount by remember { mutableIntStateOf(0) }

    var ttsReady by remember(ctx) { mutableStateOf(false) }
    val tts = remember(ctx) { TextToSpeech(ctx) { status -> ttsReady = status == TextToSpeech.SUCCESS } }
    DisposableEffect(tts) {
        onDispose {
            tts.stop()
            tts.shutdown()
        }
    }

    val localModelSelected = config.selectedLocalModelPath.isNotBlank() &&
        runtime.discoveredModels.firstOrNull { it.pathOrUri == config.selectedLocalModelPath }?.let(::generationBlock) == null
    val origin = EndpointOriginPolicy.normalizeOrigin(config.baseUrl)
    val keyOptional = ProviderErrorClassifier.isLocalOrLanUrl(config.baseUrl)
    val hasCloudKey = origin in config.configuredOrigins
    val cloudConfigured = cloudChatReady(origin.isNotBlank(), hasCloudKey, config.apiModel, keyOptional)
    val modelReady = chatModelReady(config.activeMode, localModelSelected, cloudConfigured)
    val setupLabel = when (config.activeMode) {
        PreferredAiMode.LOCAL_GGUF -> tr("اختَر أو أضِف نموذجًا محليًا", "Choose or add a local model")
        PreferredAiMode.CLOUD_OPENAI -> when {
            origin.isBlank() -> tr("اضبط مزوّد السحابة", "Set up a cloud provider")
            !keyOptional && !hasCloudKey -> tr("أضِف مفتاح المزوّد", "Add the provider API key")
            else -> tr("اختَر نموذجًا سحابيًا", "Choose a cloud model")
        }
        PreferredAiMode.HYBRID_LOCAL_CLOUD -> tr("أضِف نموذجًا محليًا أو سحابيًا", "Add a local or cloud model")
    }

    val documentMode = chatDocumentMode(config.activeMode)
    val documentPath = config.localRoleModels[ModelRole.FILES_QA].orEmpty().ifBlank { config.selectedLocalModelPath }
    val documentLocalModel = runtime.discoveredModels.firstOrNull { it.pathOrUri == documentPath }
    val documentLocalReady = documentPath.isNotBlank() && documentLocalModel?.let(::generationBlock) == null
    val documentCloudModel = config.cloudRoleModels[ModelRole.FILES_QA].orEmpty().ifBlank { config.apiModel }
    val documentTarget = ChatDocumentCloudTarget(config.baseUrl.trim().trimEnd('/'), documentCloudModel)
    val documentCloudReady = cloudChatReady(origin.isNotBlank(), hasCloudKey, documentCloudModel, keyOptional)
    val documentBlocked = documentMode == PreferredAiMode.CLOUD_OPENAI && PrivacyFirewall.isBlocked()
    val documentReady = if (documentMode == PreferredAiMode.LOCAL_GGUF) documentLocalReady else documentCloudReady && !documentBlocked

    val imageSendAllowed = cloudConfigured && !localOnly && config.activeMode != PreferredAiMode.LOCAL_GGUF

    fun canSendText(text: String): Boolean = modelReady || (!attachWeb && (
        DelayedOpenRequest.looksLikeDelayedOpen(text) ||
            ActionIntentClassifier.tryFastDeterministicRoute(text) != null ||
            ChatUserHandoff.dialTarget(text) != null ||
            ChatUserHandoff.whatsappDraft(text) != null ||
            AiAppLaunchOnly.parse(text) != null ||
            ChatUserHandoff.telegramSavedDraft(text) != null ||
            ActionIntentClassifier.isUnsupportedTelegramMessageRequest(text)
        ))

    fun dispatchVoicePrompt(spoken: String) {
        val clean = spoken.trim()
        if (clean.isBlank()) return
        val original = currentDraftFor(activeSessionId)
        val fullPrompt = if (original.isBlank()) clean else "$original $clean"
        if (vm.isChatStreaming.value || selectedImage != null ||
            vm.chatDocument.value !is ChatDocumentState.Empty || !canSendText(fullPrompt)) {
            updateDraft(fullPrompt)
            return
        }
        updateDraft(fullPrompt)
        vm.sendChatMessage(
            rawPrompt = fullPrompt,
            attachRag = false,
            attachWeb = attachWeb
        )
    }

    val keyStore = remember(ctx) { (ctx.applicationContext as PrivaGptApplication).container.keyStore }
    val voiceSession = rememberInAppSpeechSession(
        initialLang = keyStore.preferredSpeechLang,
        onLanguageChanged = { keyStore.preferredSpeechLang = it },
        onFinalTranscript = onFinal@ { spoken ->
            if (voiceDraftOwner != (vm.activeSessionId.value ?: 0L)) return@onFinal
            if (reviewVoiceOnly) {
                reviewVoiceOnly = false
                voiceDraftOwner = null
                val previous = currentDraftFor(activeSessionId)
                updateDraft(listOf(previous.trim(), spoken.trim()).filter(String::isNotBlank).joinToString(" "))
            } else if (micPressInProgress) {
                earlyFinalSpeech = listOf(earlyFinalSpeech.trim(), spoken.trim())
                    .filter(String::isNotBlank)
                    .joinToString(" ")
            } else if (pendingAutoSendOnFinal || autoSendVoice) {
                pendingAutoSendOnFinal = false
                val combinedSpoken = listOf(earlyFinalSpeech.trim(), spoken.trim())
                    .filter(String::isNotBlank)
                    .joinToString(" ")
                earlyFinalSpeech = ""
                dispatchVoicePrompt(combinedSpoken)
            } else {
                updateDraft(if (inputDraft.isBlank()) spoken else "$inputDraft $spoken")
            }
        }
    )

    val currentVoice by androidx.compose.runtime.rememberUpdatedState(voiceSession)

    // Keyboard and accessibility activation never sends automatically, even in auto-send mode.
    fun toggleMicForReview(): Boolean {
        if (vm.isChatStreaming.value || micPressInProgress || vm.activeSessionId.value != activeSessionId) return false
        pendingAutoSendOnFinal = false
        if (currentVoice.isListening) {
            voiceDraftOwner = null
            reviewVoiceOnly = false
            val text = currentVoice.onCaptureAndCancel().trim()
            if (text.isNotBlank()) {
                updateDraft(listOf(currentDraftFor(activeSessionId).trim(), text)
                    .filter(String::isNotBlank).joinToString(" "))
            }
        } else {
            hideKeyboardForVoice()
            voiceDraftOwner = activeSessionId ?: 0L
            reviewVoiceOnly = true
            currentVoice.onStartMic(null)
        }
        return true
    }

    fun cancelMicReview(): Boolean {
        if (!currentVoice.isListening) return false
        voiceDraftOwner = null
        reviewVoiceOnly = false
        pendingAutoSendOnFinal = false
        earlyFinalSpeech = ""
        currentVoice.onCancelMic()
        return true
    }

    fun resetConversationComposer() {
        reviewVoiceOnly = false
        voiceDraftOwner = null
        photoPickerSession = null
        currentVoice.onCaptureAndCancel()
        micPressInProgress = false
        pendingAutoSendOnFinal = false
        earlyFinalSpeech = ""
        selectedImage = null
        imageApprovalPrompt = null
        attachWeb = config.chatDefaultWebSearch && !localOnly
    }

    LaunchedEffect(pendingAutoSendOnFinal) {
        if (pendingAutoSendOnFinal) {
            delay(2500L)
            pendingAutoSendOnFinal = false
            val recover = currentVoice.onCaptureAndCancel()
            if (recover.isNotBlank()) {
                updateDraft(listOf(inputDraft.trim(), recover.trim()).filter { it.isNotBlank() }.joinToString(" "))
            }
        }
    }

    LaunchedEffect(voiceSession.isListening, micPressInProgress, pendingAutoSendOnFinal) {
        if (voiceSession.isListening || micPressInProgress || pendingAutoSendOnFinal) {
            hideKeyboardForVoice()
        }
    }

    LaunchedEffect(voiceSession.isListening) {
        if (voiceSession.isListening) {
            voiceSeconds = 0
            while (voiceSession.isListening) {
                delay(1000L)
                voiceSeconds++
            }
        } else {
            voiceSeconds = 0
            isHoldRecording = false
        }
    }

    val documentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val owner = pickerDocumentOwner
        pickerDocumentOwner = null
        if (uri != null && owner != null && owner == (vm.activeSessionId.value ?: 0L)) {
            attachWeb = false
            selectedImage = null
            imageApprovalPrompt = null
            documentApproval = null
            vm.attachChatDocument(uri, owner.takeUnless { it == 0L })
        }
    }

    val localModelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            vm.importSafGgufModel(uri)
            vm.setAiMode(PreferredAiMode.LOCAL_GGUF)
        }
    }

    LaunchedEffect(activeSessionId, messages.size) {
        if (messages.isEmpty()) {
            lastMessageCount = 0
            lastScrolledSessionId = activeSessionId
            return@LaunchedEffect
        }
        val switchedSession = lastScrolledSessionId != activeSessionId
        if (switchedSession || lastMessageCount == 0) {
            listState.scrollToItem(messages.lastIndex, scrollOffset = 100_000)
        } else if (messages.size > lastMessageCount && followLatest) {
            listState.animateScrollToItem(messages.lastIndex, scrollOffset = 100_000)
        }
        lastScrolledSessionId = activeSessionId
        lastMessageCount = messages.size
    }

    LaunchedEffect(followLatest, activeSessionId, isStreaming) {
        if (followLatest && isStreaming) {
            snapshotFlow { livePreview?.updatedAtMs }.collect {
                if (messages.isNotEmpty() && !listState.isScrollInProgress) {
                    listState.scrollToItem(messages.lastIndex, scrollOffset = 100_000)
                }
            }
        }
    }

    val modelBadgeLabel = remember(config, runtime, isAr) {
        when (config.activeMode) {
            PreferredAiMode.LOCAL_GGUF -> {
                val selectedInfo = runtime.discoveredModels.firstOrNull { it.pathOrUri == config.selectedLocalModelPath }
                val activeName = runtime.loadedModelName.takeIf { runtime.loadedModelPath == config.selectedLocalModelPath }
                    .orEmpty().ifBlank {
                    selectedInfo?.displayName ?: if (config.selectedLocalModelPath.startsWith("content://")) {
                            if (isAr) "نموذج محلي مختار" else "Selected local model"
                        } else config.selectedLocalModelPath.substringAfterLast('/').substringAfterLast(':')
                }
                if (activeName.isBlank()) {
                    if (isAr) "محلي (بدون نموذج)" else "Local (no model)"
                } else {
                    val format = selectedInfo?.formatBadge()
                    if (format == null) activeName else "$format · $activeName"
                }
            }
            PreferredAiMode.CLOUD_OPENAI -> config.apiModel.ifBlank {
                if (isAr) "سحابي (API)" else "Cloud API"
            }.take(26)
            PreferredAiMode.HYBRID_LOCAL_CLOUD -> {
                val prefix = if (isAr) "هجين" else "Hybrid"
                val fallback = if (isAr) "محلي+سحابي" else "Local+Cloud"
                "$prefix • ${config.apiModel.ifBlank { fallback }}".take(26)
            }
        }
    }

    val lastUserPrompt = remember(messages) {
        messages.lastOrNull { it.role == ChatTurn.USER }?.content.orEmpty()
    }
    val copiedLabel = tr("تم النسخ", "Copied")

    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = drawer.isOpen,
        drawerContent = {
            ModalDrawerSheet(drawerState = drawer) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            tr("سجل المحادثات (${sessions.size})", "Conversations (${sessions.size})"),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                resetConversationComposer()
                                vm.createNewChat()
                                drawerScope.launch { drawer.close() }
                            }
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.new_chat_label))
                        }
                    }
                    Text(
                        tr("تُحفظ المحادثات على الجهاز. افتح محادثة لمتابعة سياقها أو ابدأ محادثة جديدة بدون سياق سابق.",
                           "Conversations are saved on this device. Reopen one to continue its context, or start fresh."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HorizontalDivider()
                    var historyQuery by rememberSaveable { mutableStateOf("") }
                    val filtered = remember(sessions, historyQuery) {
                        sessions.filter { it.title.contains(historyQuery.trim(), ignoreCase = true) }
                    }
                    OutlinedTextField(value = historyQuery, onValueChange = { historyQuery = it },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                        label = { Text(tr("بحث بعنوان المحادثة", "Search conversations by title")) })
                    val formatter = remember(isAr) {
                        java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT,
                            if (isAr) Locale.forLanguageTag("ar") else Locale.ENGLISH)
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (filtered.isEmpty()) item {
                            Text(tr("لا توجد محادثات مطابقة", "No matching conversations"), Modifier.padding(12.dp))
                        }
                        items(filtered, key = { it.id }) { session ->
                            val isSelected = session.id == activeSessionId
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        resetConversationComposer()
                                        vm.selectChatSession(session.id)
                                        drawerScope.launch { drawer.close() }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = session.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${session.engineMode} • ${session.modelLabel} • ${formatter.format(Date(session.updatedAtMs))}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(onClick = { deleteSessionId = session.id }) {
                                        Icon(Icons.Default.Delete, contentDescription = tr("حذف المحادثة", "Delete session"))
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
        ) {
            // Top Header
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(onClick = { drawerScope.launch { drawer.open() } }) {
                            Icon(PrivaIcons.History, contentDescription = stringResource(R.string.history_label))
                        }

                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { showModelSheet = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                !modelReady -> MaterialTheme.colorScheme.outline
                                                config.activeMode == PreferredAiMode.LOCAL_GGUF && runtime.loadedModelPath != null -> MaterialTheme.colorScheme.primary
                                                config.activeMode == PreferredAiMode.LOCAL_GGUF -> amber
                                                else -> cyan
                                            }
                                        )
                                )
                                Text(
                                    text = if (modelReady) modelBadgeLabel else tr("لم يُضبط النموذج", "Model not set"),
                                    color = if (modelReady) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.outline,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (messages.isNotEmpty() && !isStreaming) {
                                IconButton(onClick = { clearSessionId = activeSessionId }) {
                                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.clear_chat_label))
                                }
                            }
                            IconButton(onClick = { resetConversationComposer(); vm.createNewChat() }) {
                                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.new_chat_label))
                            }
                        }
                    }

                    if (config.chatShowModelStatusBar) {
                        TextButton(
                            onClick = { vm.setConversationContext(!useConversationContext) },
                            enabled = selectedImage == null,
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
                        ) {
                            Text(
                                when {
                                    selectedImage != null -> tr("الصورة بدون سياق سابق", "Image without prior messages")
                                    useConversationContext && config.activeMode != PreferredAiMode.LOCAL_GGUF ->
                                        tr("السياق السابق: المحادثة السحابية فقط", "History: prior cloud chat only")
                                    useConversationContext -> tr("سياق المحادثة: مفعّل", "Conversation context: on")
                                    else -> tr("سياق المحادثة: متوقف", "Conversation context: off")
                                },
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    if (isStreaming || runtime.isLoading) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(2.dp),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (!modelReady) {
                OutlinedButton(
                    onClick = { showModelSheet = true },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                ) {
                    Text(setupLabel, color = MaterialTheme.colorScheme.error)
                }
            }

            // Message List / Empty Hero
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (messages.isEmpty()) {
                    EmptyChatHero(
                        mode = config.activeMode,
                        needsCloudKey = !hasCloudKey && !ProviderErrorClassifier.isLocalOrLanUrl(config.baseUrl),
                        onSetup = onOpenEngineSettings,
                        onFiles = onOpenFiles,
                        onPickPrompt = { updateDraft(it) }
                    )
                } else {
                    val lastAssistantId = messages.lastOrNull { it.role == ChatTurn.ASSISTANT }?.id
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize().nestedScroll(readingScroll)
                    ) {
                        items(messages, key = { it.id }) { msg ->
                            val activePreview = livePreview
                            val displayMsg = if (activePreview != null &&
                                activePreview.messageId == msg.id &&
                                activePreview.content.length >= msg.content.length
                            ) {
                                val cleanedPreview = ReplyLanguageCleaner.stripUnrequestedTranslationNotes(
                                    activePreview.content,
                                    lastUserPrompt
                                )
                                msg.copy(content = cleanedPreview)
                            } else {
                                msg
                            }
                            Column {
                                chatRouteBadge?.takeIf { it.sessionId == activeSessionId && it.messageId == msg.id }
                                    ?.let { badge ->
                                        HybridRouteBadge(badge.explanation, Modifier.padding(bottom = 4.dp))
                                    }
                                ChatBubble(
                                    msg = displayMsg,
                                    isStreamingThis = isStreaming && msg.id == lastAssistantId,
                                    canRegenerate = !isStreaming && msg.id == lastAssistantId,
                                    onCopy = { textToCopy ->
                                        copyTextToClipboard(ctx, textToCopy)
                                        Toast.makeText(ctx, copiedLabel, Toast.LENGTH_SHORT).show()
                                    },
                                    onSpeak = { textToSpeak ->
                                        if (!ttsReady || !AppSpeech.speak(
                                                ctx, tts, textToSpeak.take(1500), AppSpeech.localeForText(textToSpeak),
                                                "privagpt_chat_${System.nanoTime()}"
                                            )) {
                                            Toast.makeText(ctx, AppSpeech.unavailable(ctx), Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    onRegenerate = { vm.regenerateLastAssistantReply() },
                                    onOpenEngineSettings = onOpenEngineSettings
                                )
                            }
                        }
                    }
                    if (!followLatest && listState.canScrollForward) {
                        val scope = androidx.compose.runtime.rememberCoroutineScope()
                        androidx.compose.material3.FilledTonalButton(
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
                            onClick = {
                                followLatest = true
                                scope.launch { listState.scrollToItem(messages.lastIndex, 100_000) }
                            }
                        ) { Text(tr("أحدث رسالة ↓", "Latest message ↓")) }
                    }
                }
            }

            // Inline confirmation card for sensitive actions
            pendingChatConfirmations.firstOrNull()?.let { pending ->
                Surface(
                    color = amber.copy(alpha = 0.16f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (pendingChatConfirmations.size == 1) pending.reason else tr(
                                "${pendingChatConfirmations.size} إجراءات بانتظار القرار. ${pending.reason}",
                                "${pendingChatConfirmations.size} actions awaiting a decision. ${pending.reason}"
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = amber
                        )
                        Text(
                            text = "${pending.call.request.tool}(${pending.call.request.args.entries.joinToString { "${it.key}=${it.value}" }})",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                modifier = Modifier.weight(1f),
                                onClick = { vm.dismissPendingChatTool(pending.messageId, pending.actionId) }
                            ) {
                                Text(tr("إلغاء", "Cancel"))
                            }
                            Button(
                                modifier = Modifier.weight(1f),
                                enabled = !isStreaming,
                                onClick = { vm.approvePendingChatTool(pending.messageId, pending.actionId) }
                            ) {
                                Text(tr("تأكيد وتشغيل", "Approve & Run"))
                            }
                        }
                    }
                }
            }

            // Composer Bar
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                tonalElevation = 3.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AssistChip(
                            enabled = !isStreaming,
                            onClick = {
                                photoPickerSession = activeSessionId ?: 0L
                                imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text(tr("صورة", "Image")) }
                        )
                        if (selectedImage != null) {
                            AssistChip(
                                onClick = { selectedImage = null },
                                label = { Text(tr("صورة مرفقة ×", "Image attached ×")) }
                            )
                        }
                        AssistChip(
                            enabled = !isStreaming,
                            onClick = {
                                pickerDocumentOwner = activeSessionId ?: 0L
                                documentPicker.launch(CHAT_DOCUMENT_TYPES)
                            },
                            leadingIcon = { Icon(PrivaIcons.Layers, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text(tr("ملف", "File")) }
                        )
                        FilterChip(
                            selected = attachWeb && !hasDocument,
                            enabled = !hasDocument && !localOnly,
                            onClick = { if (!localOnly) attachWeb = !attachWeb },
                            label = { Text(stringResource(R.string.chat_web)) }
                        )
                        AssistChip(
                            onClick = { voiceSession.onToggleLang() },
                            label = { Text("🌐 ${InAppSpeechController.shortLangBadge(voiceSession.langTag)}") }
                        )
                    }
                    if (localOnly) {
                        Text(
                            tr("البحث عبر الإنترنت محجوب أثناء تفعيل الوضع المحلي فقط.", "Web search is blocked while Local-only mode is active."),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (selectedImage != null && !imageSendAllowed) {
                        Text(
                            tr("رفع الصور للتحليل يتطلب وضع السحابة أو الهجين مع إيقاف الوضع المحلي فقط.", "Vision upload requires Cloud/Hybrid mode with Local-only off."),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (hasDocument) {
                        val state = documentState
                        val file = (state as? ChatDocumentState.Ready)?.document
                        val ocr = file?.canTryOcr == true || (state as? ChatDocumentState.Problem)?.canTryOcr == true
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 10.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    if (file != null) {
                                        Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.labelLarge)
                                        val route = when {
                                            documentBlocked -> tr("وضع «محلي فقط» يمنع الإرسال إلى السحابة.", "Local-only mode blocks cloud sharing.")
                                            !documentReady && documentMode == PreferredAiMode.LOCAL_GGUF ->
                                                tr("اختر نموذجًا نصيًا محليًا. لا يوجد تحويل تلقائي إلى السحابة.", "Choose a local text model. No cloud fallback.")
                                            !documentReady -> tr("اضبط نموذج الملفات السحابي في إعدادات المحرك.", "Set up a cloud file model in AI Engine.")
                                            documentMode == PreferredAiMode.LOCAL_GGUF ->
                                                tr("معالجة على الجهاز • ${documentLocalModel?.displayName ?: "نموذج نصي محلي"}",
                                                    "On-device • ${documentLocalModel?.displayName ?: "Local text model"}")
                                            else -> tr("سحابي بعد موافقتك • $documentCloudModel", "Cloud only after approval • $documentCloudModel")
                                        }
                                        Text(route, style = MaterialTheme.typography.labelSmall)
                                        if (file.skippedPages > 0 || file.uncertainPages > 0) {
                                            Text(tr("لم تُقرأ بعض الصفحات كاملةً.", "Some pages could not be read fully."),
                                                color = amber, style = MaterialTheme.typography.labelSmall)
                                        }
                                        if (!documentReady && !documentBlocked) TextButton(onClick = onOpenEngineSettings) {
                                            Text(tr("إعداد النموذج", "Model settings"))
                                        }
                                    } else when (state) {
                                        is ChatDocumentState.Reading -> Text(state.message, style = MaterialTheme.typography.labelSmall)
                                        is ChatDocumentState.Problem -> Text(state.message, color = MaterialTheme.colorScheme.error,
                                            style = MaterialTheme.typography.labelSmall)
                                        else -> Unit
                                    }
                                    if (ocr && !isStreaming) TextButton(onClick = vm::retryChatDocumentOcr) {
                                        Text(tr("القراءة الضوئية", "Read with OCR"))
                                    }
                                }
                                IconButton(enabled = !isStreaming, onClick = {
                                    documentApproval = null
                                    vm.removeChatDocument()
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = tr("إزالة المرفق", "Remove file attachment"))
                                }
                            }
                        }
                    }
                    if (config.chatShowModelStatusBar && !chatStatus.isNullOrBlank()) {
                        Text(
                            text = chatStatus.orEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.labelSmall,
                            color = cyan
                        )
                    }

                    // WhatsApp / Telegram-style Direct Voice Recording Bar
                    if (voiceSession.isListening || pendingAutoSendOnFinal || !voiceSession.errorText.isNullOrBlank()) {
                        val isActiveVoice = voiceSession.isListening || pendingAutoSendOnFinal
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = if (isActiveVoice) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                            } else {
                                amber.copy(alpha = 0.14f)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (isActiveVoice) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        IconButton(
                                            onClick = {
                                                pendingAutoSendOnFinal = false
                                                voiceSession.onCancelMic()
                                            },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = tr("إلغاء التسجيل", "Cancel voice"),
                                                tint = crimson,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }

                                        AuroraPulse(
                                            color = crimson,
                                            amplitudeScale = 0.7f + voiceSession.rmsLevel * 0.6f
                                        )

                                        val timerText = String.format(Locale.US, "%02d:%02d", voiceSeconds / 60, voiceSeconds % 60)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = when {
                                                    voiceSession.partialText.isNotBlank() -> voiceSession.partialText
                                                    isHoldRecording -> tr("اترك الزر للإرسال فوراً • $timerText", "Release mic to send now • $timerText")
                                                    pendingAutoSendOnFinal -> tr("جارٍ إنهاء الصوت والإرسال...", "Finalizing voice message...")
                                                    else -> tr("تحدث الآن • $timerText", "Listening • $timerText")
                                                },
                                                style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Content),
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        IconButton(
                                            onClick = {
                                                pendingAutoSendOnFinal = false
                                                val captured = voiceSession.onCaptureAndCancel()
                                                if (captured.isNotBlank()) {
                                                    updateDraft(if (inputDraft.isBlank()) captured else "$inputDraft $captured")
                                                }
                                            },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(
                                                PrivaIcons.EditNote,
                                                contentDescription = tr("تحرير كنص", "Edit as text"),
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }

                                        FilledIconButton(
                                            onClick = {
                                                val captured = voiceSession.peekTranscript()
                                                if (captured.isNotBlank()) {
                                                    pendingAutoSendOnFinal = false
                                                    voiceSession.onCaptureAndCancel()
                                                    dispatchVoicePrompt(captured)
                                                } else {
                                                    pendingAutoSendOnFinal = true
                                                    voiceSession.onStopMic()
                                                }
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Filled.Send,
                                                contentDescription = tr("إرسال صوتي مباشر", "Send voice now"),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = tr(
                                                "اضغط مطولًا على الميكروفون، ثم أفلِت الزر للإرسال الفوري",
                                                "Tip: Hold Mic & release to send like WhatsApp"
                                            ),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f)
                                        )
                                        FilterChip(
                                            selected = autoSendVoice,
                                            onClick = { vm.setChatAutoSendVoice(!autoSendVoice) },
                                            label = {
                                                Text(
                                                    tr("إرسال تلقائي", "Auto-send"),
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            }
                                        )
                                    }
                                } else {
                                    Text(
                                        text = voiceSession.errorText.orEmpty(),
                                        style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Content),
                                        color = amber,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val micBg = if (voiceSession.isListening) crimson else MaterialTheme.colorScheme.secondaryContainer
                        val micFg = if (voiceSession.isListening) com.privagpt.mobile.ui.theme.onAccentColor(crimson) else MaterialTheme.colorScheme.onSecondaryContainer
                        val reviewLabel = if (currentVoice.isListening) tr("أوقف التسجيل وراجع المسودة", "Stop recording and review draft")
                            else tr("سجّل صوتًا للمراجعة", "Record voice to review")
                        val cancelRecordingLabel = tr("إلغاء التسجيل", "Cancel recording")
                        val recordingLabel = if (currentVoice.isListening) tr("جارٍ التسجيل", "Recording")
                            else tr("الميكروفون متوقف", "Microphone off")

                        Surface(
                            shape = CircleShape,
                            color = micBg,
                            contentColor = micFg,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .semantics {
                                    role = Role.Button
                                    contentDescription = reviewLabel
                                    stateDescription = recordingLabel
                                    if (isStreaming) disabled()
                                    onClick(label = reviewLabel, action = { toggleMicForReview() })
                                    if (currentVoice.isListening) {
                                        customActions = listOf(CustomAccessibilityAction(cancelRecordingLabel, ::cancelMicReview))
                                    }
                                }
                                .onKeyEvent { event ->
                                    val isActivation = event.key in setOf(Key.Enter, Key.NumPadEnter, Key.Spacebar, Key.DirectionCenter)
                                    when {
                                        isActivation && !isStreaming -> {
                                            if (event.type == KeyEventType.KeyUp) toggleMicForReview()
                                            true
                                        }
                                        event.key == Key.Escape && currentVoice.isListening -> {
                                            if (event.type == KeyEventType.KeyUp) cancelMicReview()
                                            true
                                        }
                                        else -> false
                                    }
                                }
                                .focusable(enabled = !isStreaming)
                                .pointerInput(isStreaming, activeSessionId) {
                                    val cancelDragPx = 96.dp.toPx()
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        if (isStreaming) return@awaitEachGesture
                                        if (reviewVoiceOnly && currentVoice.isListening) {
                                            do {
                                                val ev = awaitPointerEvent()
                                            } while (ev.changes.any { it.pressed })
                                            toggleMicForReview()
                                            return@awaitEachGesture
                                        }
                                        reviewVoiceOnly = false
                                        val gestureSession = activeSessionId
                                        val wasListening = currentVoice.isListening
                                        val pressStart = android.os.SystemClock.elapsedRealtime()
                                        val startX = down.position.x
                                        var swipedToCancel = false
                                        var pointerCanceled = false
                                        micPressInProgress = true
                                        earlyFinalSpeech = ""
                                        if (!wasListening) {
                                            hideKeyboardForVoice()
                                            isHoldRecording = true
                                            pendingAutoSendOnFinal = false
                                            voiceDraftOwner = gestureSession ?: 0L
                                            currentVoice.onStartMic(null, true)
                                        }
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val activeChange = event.changes.firstOrNull { it.id == down.id }
                                                ?: event.changes.firstOrNull()
                                            if (activeChange != null && kotlin.math.abs(activeChange.position.x - startX) > cancelDragPx) {
                                                swipedToCancel = true
                                                break
                                            }
                                            if (event.changes.none { it.pressed }) {
                                                break
                                            }
                                        }
                                        if (vm.activeSessionId.value != gestureSession) {
                                            micPressInProgress = false
                                            isHoldRecording = false
                                            return@awaitEachGesture
                                        }
                                        val heldMs = android.os.SystemClock.elapsedRealtime() - pressStart
                                        micPressInProgress = false
                                        isHoldRecording = false
                                        if (swipedToCancel || pointerCanceled) {
                                            earlyFinalSpeech = ""
                                            pendingAutoSendOnFinal = false
                                            currentVoice.onCancelMic()
                                        } else if (wasListening && heldMs < 260L) {
                                            // Tap to finish an already-running tap-recording: auto-send if autoSendVoice is on, else save draft
                                            val partialNow = currentVoice.peekTranscript()
                                            val txt = listOf(earlyFinalSpeech.trim(), partialNow.trim())
                                                .filter(String::isNotBlank)
                                                .joinToString(" ")
                                            earlyFinalSpeech = ""
                                            if (autoSendVoice) {
                                                if (txt.isNotBlank()) {
                                                    currentVoice.onCaptureAndCancel()
                                                    dispatchVoicePrompt(txt)
                                                } else {
                                                    pendingAutoSendOnFinal = true
                                                    currentVoice.onStopMic()
                                                }
                                            } else {
                                                val cap = txt.ifBlank { currentVoice.onCaptureAndCancel() }
                                                val gestureDraft = currentDraftFor(gestureSession)
                                                if (cap.isNotBlank()) {
                                                    vm.updateChatDraft(gestureSession, if (gestureDraft.isBlank()) cap else "$gestureDraft $cap")
                                                }
                                            }
                                        } else if (heldMs >= 260L) {
                                            // WhatsApp / Telegram Hold-to-Talk & Release-to-Send immediately!
                                            val livePartial = currentVoice.peekTranscript()
                                            val immediateFull = listOf(earlyFinalSpeech.trim(), livePartial.trim())
                                                .filter(String::isNotBlank)
                                                .joinToString(" ")
                                            if (immediateFull.isNotBlank()) {
                                                earlyFinalSpeech = ""
                                                pendingAutoSendOnFinal = false
                                                currentVoice.onCaptureAndCancel()
                                                dispatchVoicePrompt(immediateFull)
                                            } else {
                                                pendingAutoSendOnFinal = true
                                                currentVoice.onStopMic()
                                            }
                                        } else if (earlyFinalSpeech.isNotBlank()) {
                                            val finished = earlyFinalSpeech
                                            earlyFinalSpeech = ""
                                            if (autoSendVoice) {
                                                dispatchVoicePrompt(finished)
                                            } else {
                                                val gestureDraft = currentDraftFor(gestureSession)
                                                vm.updateChatDraft(gestureSession, listOf(gestureDraft.trim(), finished).filter { it.isNotEmpty() }.joinToString(" "))
                                            }
                                        }
                                    }
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    if (currentVoice.isListening) PrivaIcons.Stop else PrivaIcons.Mic,
                                    contentDescription = null
                                )
                            }
                        }

                        OutlinedTextField(
                            value = inputDraft,
                            onValueChange = { updateDraft(it) },
                            readOnly = voiceSession.isListening || micPressInProgress,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                            placeholder = { Text(stringResource(R.string.chat_hint)) },
                            maxLines = 5,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.weight(1f)
                        )

                        if (isStreaming) {
                            FilledIconButton(
                                onClick = { vm.stopChatGeneration() },
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.error
                                )
                            ) {
                                Icon(PrivaIcons.Stop, contentDescription = tr("إيقاف", "Stop Generation"))
                            }
                        } else {
                            FilledIconButton(
                                enabled = if (hasDocument) selectedDocument != null && documentReady
                                else if (selectedImage != null) imageSendAllowed else {
                                    val draft = listOf(inputDraft, voiceSession.partialText).joinToString(" ").trim()
                                    draft.isNotBlank() && canSendText(draft)
                                },
                                onClick = {
                                    val spoken = if (voiceSession.isListening) voiceSession.onCaptureAndCancel() else ""
                                    val combined = listOf(inputDraft.trim(), spoken.trim())
                                        .filter { it.isNotEmpty() }
                                        .joinToString(" ")
                                    val file = selectedDocument
                                    if (file != null) {
                                        val question = combined.ifBlank { defaultDocumentPrompt }
                                        if (documentMode == PreferredAiMode.CLOUD_OPENAI) {
                                            documentApproval = Triple(file, question, documentTarget)
                                        } else {
                                            followLatest = true
                                            updateDraft(question)
                                            vm.sendChatMessage(question, document = file)
                                        }
                                    } else if (selectedImage != null) {
                                        imageApprovalPrompt = combined.ifBlank { defaultImagePrompt }
                                    } else if (combined.isNotBlank()) {
                                        followLatest = true
                                        updateDraft(combined)
                                        vm.sendChatMessage(
                                            rawPrompt = combined,
                                            attachRag = false,
                                            attachWeb = attachWeb
                                        )
                                    }
                                }
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = tr("إرسال", "Send"))
                            }
                        }
                    }
                }
            }
        }
    }

    oversizedLoadPath?.let { path ->
        AlertDialog(
            onDismissRequest = { oversizedLoadPath = null },
            text = {
                Text(tr("حجم النموذج يتجاوز الذاكرة المتاحة وقد يسبب إغلاق التطبيق. هل تريد التحميل رغم ذلك؟",
                    "This model exceeds safe RAM headroom and may crash the app. Load anyway?"))
            },
            confirmButton = {
                TextButton(onClick = {
                    oversizedLoadPath = null
                    vm.selectLocalModel(path)
                    vm.loadSelectedLocalModel()
                    showModelSheet = false
                }) { Text(tr("تحميل", "Load")) }
            },
            dismissButton = {
                TextButton(onClick = { oversizedLoadPath = null }) { Text(tr("إلغاء", "Cancel")) }
            }
        )
    }

    pendingWebRetry?.let { request ->
        AlertDialog(
            onDismissRequest = { vm.dismissChatWebRetry(request) },
            title = { Text(tr("تكرار البحث على الويب؟", "Repeat the web search?")) },
            text = { Text(tr(
                "سيُرسل نص سؤالك مجددًا إلى خدمة البحث، دون محادثاتك أو مرفقاتك. سيبقى الرد الأصلي محفوظًا حتى يكتمل الرد الجديد بنجاح.",
                "Your question will be sent again to the search service. Your chats and attachments are not sent to search. The original reply stays until the new one succeeds."
            )) },
            confirmButton = {
                TextButton(onClick = { vm.confirmChatWebRetry(request) }) { Text(tr("أعد البحث", "Repeat search")) }
            },
            dismissButton = {
                TextButton(onClick = { vm.dismissChatWebRetry(request) }) { Text(tr("إلغاء", "Cancel")) }
            }
        )
    }

    documentApproval?.let { (file, question, target) ->
        val host = EndpointOriginPolicy.normalizeOrigin(target.baseUrl)
        AlertDialog(
            onDismissRequest = { documentApproval = null },
            title = { Text(tr("إرسال نص الملف إلى السحابة؟", "Send document text to the cloud?")) },
            text = { Text(tr(
                "سيُرسل سؤالك والنص المقروء من «${file.name}»، أو مقتطفات منه، إلى $host عبر ${target.modelId}. لن يُرسل أصل الملف أو سجل المحادثة أو ملفات أخرى.",
                "Your question and readable text (or excerpts) from ${file.name} will go to $host using ${target.modelId}. The original file, chat history and other files aren’t sent."
            )) },
            confirmButton = {
                TextButton(enabled = selectedDocument === file && target == documentTarget &&
                    documentMode == PreferredAiMode.CLOUD_OPENAI && documentReady && host.isNotBlank() && !isStreaming,
                    onClick = {
                        documentApproval = null
                        followLatest = true
                        updateDraft(question)
                        vm.sendChatMessage(question, document = file, approvedDocumentCloud = target)
                    }
                ) { Text(tr("إرسال النص", "Send text")) }
            },
            dismissButton = { TextButton(onClick = { documentApproval = null }) { Text(tr("إلغاء", "Cancel")) } },
        )
    }

    val imagePrompt = imageApprovalPrompt
    val pendingImage = selectedImage
    if (imagePrompt != null && pendingImage != null) {
        val endpoint = config.baseUrl.trim()
        val cloudHost = EndpointOriginPolicy.normalizeOrigin(endpoint)
        AlertDialog(
            onDismissRequest = { imageApprovalPrompt = null },
            title = { Text(tr("تحليل الصورة سحابيًا", "Analyze image in the cloud")) },
            text = { Text(tr(
                "سنعرض الصورة والنص فقط على المزود: ${cloudHost.ifBlank { "غير مضبوط" }}. لن نرسل محادثتك أو ملفاتك الأخرى.",
                "Only the selected image and prompt will be sent to ${cloudHost.ifBlank { "an unconfigured endpoint" }}. No chat history or other files are sent."
            )) },
            confirmButton = {
                TextButton(enabled = cloudHost.isNotBlank(), onClick = {
                    followLatest = true
                    imageApprovalPrompt = null
                    selectedImage = null
                    vm.sendChatMessage(imagePrompt, imageUri = pendingImage, approvedVisionBaseUrl = endpoint)
                }) { Text(tr("إرسال الصورة", "Send image")) }
            },
            dismissButton = { TextButton(onClick = { imageApprovalPrompt = null }) { Text(tr("إلغاء", "Cancel")) } }
        )
    }

    if (clearSessionId != null || deleteSessionId != null) {
        val deleting = deleteSessionId != null
        val dismiss = {
            deleteSessionId = null
            clearSessionId = null
        }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text(stringResource(if (deleting) R.string.chat_delete_title else R.string.chat_clear_title)) },
            text = { Text(stringResource(if (deleting) R.string.chat_delete_body else R.string.chat_clear_body)) },
            confirmButton = {
                TextButton(onClick = {
                    if (deleteSessionId == activeSessionId) resetConversationComposer()
                    deleteSessionId?.let(vm::deleteChatSession)
                    if (clearSessionId != null && clearSessionId == activeSessionId) vm.clearCurrentChatMessages()
                    dismiss()
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.action_cancel)) } }
        )
    }

    if (showModelSheet) {
        val isFetchingCloudModels by vm.isFetchingCloudModels.collectAsState()
        val discoveredCloudModels by vm.discoveredCloudModels.collectAsState()
        var showChatCloudModelPicker by remember { mutableStateOf(false) }
        var chatCloudModelFilter by remember { mutableStateOf("") }

        ModalBottomSheet(onDismissRequest = { showModelSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(stringResource(R.string.switch_model), style = MaterialTheme.typography.titleMedium)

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

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            tr("سياق هذه المحادثة", "This conversation’s context"),
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            if (useConversationContext) {
                                tr("تُضاف رسائل نصية حديثة من هذه المحادثة فقط. قد تُرسل للمزوّد في الوضع السحابي أو الهجين.", "Includes recent text from this thread only. Cloud or Hybrid may send it to the provider.")
                            } else {
                                tr("كل رسالة مستقلة. سجل المحادثات منفصل عن ذاكرة النموذج المؤقتة.", "Each message is independent. Saved history is separate from the model’s temporary cache.")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = useConversationContext,
                        onCheckedChange = { vm.setConversationContext(it) }
                    )
                }

                HorizontalDivider()

                if (config.activeMode == PreferredAiMode.LOCAL_GGUF || config.activeMode == PreferredAiMode.HYBRID_LOCAL_CLOUD) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tr("استخدام الذاكرة الشخصية محليًا", "Use personal memory locally"), style = MaterialTheme.typography.labelLarge)
                            Text(
                                tr("يستخدم ملاحظات الخزنة في النص فقط على جهازك. عند تفعيله يتوقف المسار السحابي التلقائي في الهجين لهذه الطلبات.",
                                   "Uses saved vault notes for plain text on this device only. Hybrid won’t fall back to the cloud for these requests."),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        Switch(checked = useLocalChatMemory, onCheckedChange = vm::setLocalChatMemory)
                    }
                }
                if (useConversationContext && config.activeMode == PreferredAiMode.LOCAL_GGUF) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tr("ملخّص السياق المحلي", "Local rolling context"), style = MaterialTheme.typography.labelLarge)
                            Text(
                                tr("يضيف مقتطفات من الرسائل الأقدم لهذه المحادثة. ليس للأوامر أو المرفقات ولا يُرسل للسحابة.",
                                   "Adds excerpts from older messages in this open chat. Never used for tools, attachments, or cloud requests."),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        Switch(checked = useLocalRollingHistory, onCheckedChange = vm::setLocalRollingHistory)
                    }
                }

                if (config.activeMode == PreferredAiMode.CLOUD_OPENAI || config.activeMode == PreferredAiMode.HYBRID_LOCAL_CLOUD) {
                    val activeOrigin = EndpointOriginPolicy.normalizeOrigin(config.baseUrl)
                    val isGemini = com.privagpt.mobile.core.security.GeminiStudioEndpoint.isGoogleOrigin(config.baseUrl)
                    val isLan = !isGemini && com.privagpt.mobile.ai.provider.ProviderErrorClassifier.isLocalOrLanUrl(config.baseUrl)
                    val hasKeyForOrigin = activeOrigin in config.configuredOrigins

                    Text(
                        tr("المزوّد السحابي / الشبكة المحلية", "Cloud / LAN Provider"),
                        style = MaterialTheme.typography.labelMedium
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val hasGeminiKey = EndpointOriginPolicy.normalizeOrigin(ApiPreset.GEMINI_OPENAI.baseUrl) in config.configuredOrigins
                        FilterChip(
                            selected = isGemini,
                            onClick = { vm.applyApiPreset(ApiPreset.GEMINI_OPENAI) },
                            label = {
                                Text(
                                    if (hasGeminiKey) "✓ Google AI Studio (Gemini)" else "✨ Google AI Studio (Gemini)",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                        FilterChip(
                            selected = isLan,
                            onClick = { vm.applyApiPreset(ApiPreset.LOCAL_OLLAMA) },
                            label = {
                                Text(
                                    tr("🏠 خادم خاص / LAN", "🏠 Private / LAN"),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                        FilterChip(
                            selected = !isGemini && !isLan,
                            onClick = {
                                showModelSheet = false
                                onOpenEngineSettings()
                            },
                            label = {
                                Text(
                                    tr("🔧 OpenAI-Compatible مخصص", "🔧 Custom OpenAI-Compatible"),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }

                    if (!hasKeyForOrigin && !isLan) {
                        Text(
                            tr(
                                "لا يوجد مفتاح API محفوظ لهذا النطاق ($activeOrigin). أضفه من إعدادات المحرك.",
                                "No API key saved for this origin ($activeOrigin). Add one in Engine Settings."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Text(
                        text = config.apiModel.ifBlank {
                            tr("لم يُضبط معرّف النموذج بعد.", "No model ID configured yet.")
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            enabled = !isFetchingCloudModels && config.baseUrl.isNotBlank(),
                            onClick = {
                                chatCloudModelFilter = ""
                                vm.fetchCloudModels(config.baseUrl, "") {
                                    showChatCloudModelPicker = true
                                }
                            }
                        ) {
                            Text(
                                if (isFetchingCloudModels) tr("جارٍ الجلب...", "Fetching...")
                                else tr("🔄 تبديل النموذج (/models)", "🔄 Switch Model (/models)"),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Button(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                showModelSheet = false
                                onOpenEngineSettings()
                            }
                        ) {
                            Text(
                                tr("إعدادات المزوّد", "Provider Settings"),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (config.activeMode == PreferredAiMode.LOCAL_GGUF || config.activeMode == PreferredAiMode.HYBRID_LOCAL_CLOUD) {
                    if (config.activeMode == PreferredAiMode.HYBRID_LOCAL_CLOUD) {
                        HorizontalDivider()
                    }
                    val modelUnload by vm.modelUnloadState.collectAsState()
                    if (runtime.discoveredModels.isEmpty()) {
                        Text(
                            tr(
                                "لا توجد نماذج محلية بعد. أضِف ملف ‎.gguf أو ‎.litertlm متوافقًا، أو افحص مجلد النماذج.",
                                "No local models yet. Add a compatible .gguf or .litertlm file, or rescan your model folder."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(tr("النماذج المحلية المكتشفة", "Discovered local models"), style = MaterialTheme.typography.labelMedium)
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            runtime.discoveredModels.forEach { model ->
                                val selected = config.selectedLocalModelPath == model.pathOrUri
                                val blocked = generationBlock(model)
                                val isLoaded = blocked == null && runtime.loadedModelPath == model.pathOrUri
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = blocked == null &&
                                            modelUnload != com.privagpt.mobile.features.engine.ModelUnloadState.WAITING) {
                                            vm.selectLocalModel(model.pathOrUri)
                                            if (CuratedModelCatalog.evaluateFit(model.sizeMb, hardwareProfile) == ModelFit.WONT_FIT) {
                                                oversizedLoadPath = model.pathOrUri
                                            } else {
                                                vm.loadSelectedLocalModel()
                                                showModelSheet = false
                                            }
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(model.displayName, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                blocked?.let { tr(it.ar, it.en) }
                                                    ?: model.pickerDetails(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (isLoaded) {
                                            Icon(
                                                Icons.Default.CheckCircle,
                                                contentDescription = tr("محمّل", "Loaded"),
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        } else {
                                            Text(
                                                when {
                                                    blocked != null -> tr("غير متوافق", "Not compatible")
                                                    selected -> tr("تحميل", "Load")
                                                    else -> tr("اختيار وتحميل", "Use & Load")
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = cyan
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    LocalModelUnloadControl(runtime, modelUnload, vm::unloadLocalModel)

                    val modelActionPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            modifier = Modifier.weight(1.1f),
                            contentPadding = modelActionPadding,
                            onClick = { localModelPicker.launch(arrayOf("*/*")) }
                        ) {
                            Text(tr("استيراد", "Import"), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            modifier = Modifier.weight(1.1f),
                            contentPadding = modelActionPadding,
                            onClick = { vm.clearLocalContextCache() }
                        ) {
                            Text(tr("مسح الكاش", "Clear KV"), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            modifier = Modifier.weight(0.9f),
                            contentPadding = modelActionPadding,
                            onClick = { vm.refreshAll() }
                        ) {
                            Text(tr("فحص", "Rescan"), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                        Button(
                            modifier = Modifier.weight(0.9f),
                            contentPadding = modelActionPadding,
                            onClick = {
                                showModelSheet = false
                                onOpenEngineSettings()
                            }
                        ) {
                            Text(tr("الإعدادات", "Settings"), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }

        if (showChatCloudModelPicker && discoveredCloudModels.isNotEmpty()) {
            val visibleModels = remember(discoveredCloudModels, chatCloudModelFilter) {
                val q = chatCloudModelFilter.trim()
                if (q.isEmpty()) discoveredCloudModels
                else discoveredCloudModels.filter { it.contains(q, ignoreCase = true) }
            }
            AlertDialog(
                onDismissRequest = { showChatCloudModelPicker = false },
                title = { Text(tr("اختر نموذجًا (${discoveredCloudModels.size})", "Select Model (${discoveredCloudModels.size})")) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = chatCloudModelFilter,
                            onValueChange = { chatCloudModelFilter = it },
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
                                        vm.saveApiConfig(config.baseUrl, "", id)
                                        showChatCloudModelPicker = false
                                        showModelSheet = false
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(id, modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showChatCloudModelPicker = false }) { Text(tr("إغلاق", "Close")) }
                }
            )
        }
    }
}

private fun copyTextToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("PrivaGPT Chat", text))
}

