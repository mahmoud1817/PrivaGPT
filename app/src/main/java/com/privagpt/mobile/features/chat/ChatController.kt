package com.privagpt.mobile.features.chat

import com.privagpt.mobile.ai.local.LocalChatContext
import com.privagpt.mobile.features.memory.ChatMemoryContext
import com.privagpt.mobile.features.memory.ChatMemoryPolicy
import com.privagpt.mobile.core.privacy.PrivacyFirewall
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.privagpt.mobile.ai.common.AiStreamEvent
import com.privagpt.mobile.ai.common.ModelRole
import com.privagpt.mobile.ai.common.ToolCallParser
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import com.privagpt.mobile.ai.common.ChatTurn
import com.privagpt.mobile.ai.common.generationBlock
import com.privagpt.mobile.ai.provider.ProviderErrorClassifier
import com.privagpt.mobile.ai.common.LocalModelFormat
import com.privagpt.mobile.core.security.EndpointOriginPolicy
import com.privagpt.mobile.core.perception.PrivacyRedactor
import com.privagpt.mobile.ai.common.ReplyLanguageCleaner
import com.privagpt.mobile.ai.common.ToolCallRequest
import com.privagpt.mobile.ui.theme.AppLocale
import com.privagpt.mobile.ai.local.LocalLlmEngine
import com.privagpt.mobile.ai.local.LocalModelManager
import com.privagpt.mobile.ai.orchestrator.ActionIntentClassifier
import com.privagpt.mobile.ai.orchestrator.PrivaAgentOrchestrator
import com.privagpt.mobile.core.hardware.HardwareProfile
import com.privagpt.mobile.core.hardware.PreferredAiMode
import androidx.lifecycle.SavedStateHandle
import androidx.room.withTransaction
import kotlinx.coroutines.ensureActive
import com.privagpt.mobile.core.safety.ToolApproval
import com.privagpt.mobile.core.safety.ToolApprovalQueue
import com.privagpt.mobile.core.safety.ToolApprovalResult
import com.privagpt.mobile.core.safety.ToolApprovalStatus
import com.privagpt.mobile.core.security.SecureKeyStore
import com.privagpt.mobile.data.db.ChatDao
import com.privagpt.mobile.data.db.ChatMessageEntity
import com.privagpt.mobile.data.db.ChatSessionEntity
import com.privagpt.mobile.data.db.PrivaDatabase
import com.privagpt.mobile.data.db.ToolEntity
import com.privagpt.mobile.data.db.ToolKind
import com.privagpt.mobile.ai.provider.HybridRouteExplanation
import com.privagpt.mobile.domain.tools.ToolRegistryRepository
import com.privagpt.mobile.features.websearch.WebSearchEngine
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class LiveStreamPreview(
    val messageId: Long,
    val content: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class ChatRouteBadge(val sessionId: Long, val messageId: Long, val explanation: HybridRouteExplanation)

data class PendingChatWebRetry(val sessionId: Long, val userMessageId: Long, val replyId: Long)

data class ChatToolProposal(val sessionId: Long, val request: ToolCallRequest)
typealias PendingChatToolConfirmation = ToolApproval<ChatToolProposal>

/**
 * Self-contained controller for the Chat feature (`ChatScreen`).
 * Manages sessions, low-latency in-memory token streaming, fast deterministic action routing,
 * confirmation guards, smart bilingual error recovery, and session clearing.
 */
class ChatController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val database: PrivaDatabase,
    private val keyStore: SecureKeyStore,
    private val toolRepository: ToolRegistryRepository,
    private val modelManager: LocalModelManager,
    private val localLlmEngine: LocalLlmEngine,
    private val orchestrator: PrivaAgentOrchestrator,
    private val hardwareProfile: StateFlow<HardwareProfile>,
    savedStateHandle: SavedStateHandle
) {
    val chatSessions: StateFlow<List<ChatSessionEntity>> = database.chatDao()
        .observeSessions()
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val chatSavedState = ChatSessionState(savedStateHandle)
    val chatDrafts = chatSavedState.drafts
    private val _pendingWebRetry = MutableStateFlow<PendingChatWebRetry?>(null)
    val pendingWebRetry = _pendingWebRetry.asStateFlow()

    private val _chatDocument = MutableStateFlow<ChatDocumentState>(ChatDocumentState.Empty)
    val chatDocument = _chatDocument.asStateFlow()
    private var documentReadJob: Job? = null
    private var documentUri: Uri? = null
    private var documentReadId = 0L

    fun removeChatDocument() {
        documentReadId++
        documentReadJob?.cancel()
        documentReadJob = null
        documentUri = null
        _chatDocument.value = ChatDocumentState.Empty
    }

    fun attachChatDocument(uri: Uri, ownerSession: Long?) {
        if (ownerSession != _activeSessionId.value || _isChatStreaming.value || _hasApprovalJobs.value) return
        prepareDocument(uri, ocr = false)
    }

    fun retryChatDocumentOcr() {
        val canRead = when (val file = _chatDocument.value) {
            is ChatDocumentState.Problem -> file.canTryOcr
            is ChatDocumentState.Ready -> file.document.canTryOcr
            else -> false
        }
        if (canRead && !_isChatStreaming.value && !_hasApprovalJobs.value) {
            documentUri?.let { prepareDocument(it, ocr = true) }
        }
    }

    private fun prepareDocument(uri: Uri, ocr: Boolean) {
        val readId = ++documentReadId
        documentReadJob?.cancel()
        documentUri = uri
        val previous = (_chatDocument.value as? ChatDocumentState.Ready)?.document.takeIf { ocr }
        _chatDocument.value = ChatDocumentState.Reading(AppLocale.pick("جارٍ قراءة الملف على الجهاز…", "Reading on this device…"))
        documentReadJob = scope.launch(Dispatchers.Main.immediate) {
            try {
                val parsed = ChatDocumentReader.read(context, uri, ocr) { page, total ->
                    // Publish status on the UI lane; a removed file must not reappear.
                    launch(Dispatchers.Main.immediate) {
                        if (readId == documentReadId && _chatDocument.value is ChatDocumentState.Reading) _chatDocument.value = ChatDocumentState.Reading(
                            AppLocale.pick("القراءة الضوئية: الصفحة $page من $total…", "OCR: page $page of $total…")
                        )
                    }
                }
                ensureActive()
                if (readId == documentReadId) _chatDocument.value = ChatDocumentState.Ready(parsed)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (readId == documentReadId) {
                    val problem = ChatDocumentReader.problem(error, ocr)
                    _chatDocument.value = ChatDocumentState.Problem(problem.message, previous != null || problem.canTryOcr)
                    // An explicit OCR retry must not silently switch back to incomplete evidence.
                }
            }
        }
    }

    fun updateChatDraft(sessionId: Long?, value: String) {
        if (sessionId == _activeSessionId.value) chatSavedState.setDraft(sessionId, value)
    }

    private fun assignSession(sessionId: Long?, creatingFirstThreadForDraft: Boolean = false) {
        if (sessionId != _activeSessionId.value && !creatingFirstThreadForDraft) {
            removeChatDocument()
            _useLocalChatMemory.value = false
        }
        if (sessionId != _activeSessionId.value) _useLocalRollingHistory.value = false
        chatSavedState.activeSessionId = sessionId
        _activeSessionId.value = sessionId
    }

    private val _activeSessionId = MutableStateFlow(chatSavedState.activeSessionId)
    val activeSessionId: StateFlow<Long?> = _activeSessionId.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeChatMessages: StateFlow<List<ChatMessageEntity>> = _activeSessionId
        .flatMapLatest { sessionId ->
            if (sessionId == null) flowOf(emptyList())
            else database.chatDao().observeMessages(sessionId)
        }
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val sessionStore = ChatSessionStore(database)

    private val _isChatStreaming = MutableStateFlow(false)
    private val _hasApprovalJobs = MutableStateFlow(false)
    val isChatStreaming: StateFlow<Boolean> = combine(_isChatStreaming, _hasApprovalJobs) { generating, acting ->
        generating || acting
    }.stateIn(scope, SharingStarted.Eagerly, false)

    private val _chatStatus = MutableStateFlow<String?>(null)
    val chatStatus: StateFlow<String?> = _chatStatus.asStateFlow()

    private val _routeBadge = MutableStateFlow<ChatRouteBadge?>(null)
    val routeBadge: StateFlow<ChatRouteBadge?> = _routeBadge.asStateFlow()

    private val _liveStreamPreview = MutableStateFlow<LiveStreamPreview?>(null)
    val liveStreamPreview: StateFlow<LiveStreamPreview?> = _liveStreamPreview.asStateFlow()

    private val approvals = ToolApprovalQueue<ChatToolProposal>()
    val pendingChatConfirmations: StateFlow<List<PendingChatToolConfirmation>> = approvals.state
    private val approvalLock = Any()
    private val approvalExecutor = Mutex()
    private data class ApprovalJob(val messageId: Long, val job: Job)
    private val approvalJobs = mutableMapOf<Long, ApprovalJob>()

    private var activeChatJob: Job? = null
    @Volatile private var chatRunSeq = 0L

    private val _useConversationContext = MutableStateFlow(chatSavedState.useConversationContext)
    val useConversationContext: StateFlow<Boolean> = _useConversationContext.asStateFlow()

    private val _useLocalRollingHistory = MutableStateFlow(false)
    val useLocalRollingHistory: StateFlow<Boolean> = _useLocalRollingHistory.asStateFlow()

    fun setLocalRollingHistory(enabled: Boolean) {
        _useLocalRollingHistory.value = enabled && _useConversationContext.value &&
            keyStore.activeAiMode == PreferredAiMode.LOCAL_GGUF
    }

    private val _useLocalChatMemory = MutableStateFlow(false)
    val useLocalChatMemory = _useLocalChatMemory.asStateFlow()

    fun setLocalChatMemory(enabled: Boolean) {
        _useLocalChatMemory.value = enabled
    }

    private fun isMemoryVaultEnabled() = context.getSharedPreferences(
        ChatMemoryPolicy.PREFS_NAME, Context.MODE_PRIVATE
    ).getBoolean(ChatMemoryPolicy.ENABLED_KEY, false)

    private suspend fun readChatMemory(): ChatMemoryContext? {
        if (!isMemoryVaultEnabled()) return null
        val snapshot = ChatMemoryPolicy.snapshot(database.personalMemoryDao().latestChatFacts())
        return snapshot.takeIf { isMemoryVaultEnabled() }
    }

    fun setConversationContext(enabled: Boolean) {
        if (!enabled) _useLocalRollingHistory.value = false
        chatSavedState.useConversationContext = enabled
        _useConversationContext.value = enabled
    }

    fun setStatus(status: String?) {
        _chatStatus.value = status
    }

    fun currentModelLabel(): String {
        return when (keyStore.activeAiMode) {
            PreferredAiMode.LOCAL_GGUF -> {
                val selectedPath = keyStore.selectedLocalModelPath
                val runtime = modelManager.state.value
                if (selectedPath.isBlank()) AppLocale.pick("لم يُضبط النموذج", "Model not set")
                else runtime.loadedModelName.takeIf { it.isNotBlank() && runtime.loadedModelPath == selectedPath }
                    ?: runtime.discoveredModels.firstOrNull { it.pathOrUri == selectedPath }?.displayName
                    ?: if (selectedPath.startsWith("content://")) AppLocale.pick("نموذج محلي مختار", "Selected local model")
                    else selectedPath.substringAfterLast('/').substringAfterLast(':')
            }
            PreferredAiMode.CLOUD_OPENAI -> keyStore.apiModel.ifBlank { "Cloud API" }
            PreferredAiMode.HYBRID_LOCAL_CLOUD -> "Hybrid • ${keyStore.apiModel.ifBlank { "Local+Cloud" }}"
        }
    }

    private suspend fun createNewChatInternal(): Long {
        val now = System.currentTimeMillis()
        return sessionStore.createSession(
            title = AppLocale.pick("محادثة جديدة", "New Chat"),
            modeLabel = keyStore.activeAiMode.title,
            selectedModel = currentModelLabel(),
            now = now
        )
    }

    fun createNewChat() {
        stopChatGeneration()
        removeChatDocument()
        assignSession(null)
        setConversationContext(false)
    }

    fun selectChatSession(sessionId: Long) {
        stopChatGeneration()
        assignSession(sessionId)
        setConversationContext(true)
    }

    fun deleteChatSession(sessionId: Long) {
        chatSavedState.setDraft(sessionId, "")
        chatSavedState.setRetry(sessionId, null)
        val runningJob = activeChatJob.takeIf { _activeSessionId.value == sessionId }
        if (_activeSessionId.value == sessionId) createNewChat()
        scope.launch(Dispatchers.IO) {
            runningJob?.join()
            database.chatDao().deleteSession(sessionId)
        }
    }

    fun clearCurrentChatMessages() {
        removeChatDocument()
        val runningJob = activeChatJob
        stopChatGeneration()
        val sid = _activeSessionId.value ?: return
        chatSavedState.setDraft(sid, "")
        chatSavedState.setRetry(sid, null)
        scope.launch(Dispatchers.IO) {
            val chatDao = database.chatDao()
            runningJob?.join()
            chatDao.clearSessionMessages(sid)
            chatDao.updateSessionMetadata(
                sessionId = sid,
                title = AppLocale.pick("محادثة جديدة", "New Chat"),
                engineMode = keyStore.activeAiMode.title,
                modelLabel = currentModelLabel(),
                updatedAtMs = System.currentTimeMillis()
            )
        }
    }

    fun deleteSingleMessage(messageId: Long) {
        synchronized(approvalLock) {
            approvals.removeMessage(messageId)
            approvalJobs.values.filter { it.messageId == messageId }.toList().forEach { it.job.cancel() }
        }
        scope.launch(Dispatchers.IO) {
            database.chatDao().deleteMessage(messageId)
        }
    }

    fun approvePendingChatTool(messageId: Long, actionId: Long) = synchronized(approvalLock) {
        if (_isChatStreaming.value) return@synchronized
        val entry = approvals.state.value.firstOrNull {
            it.messageId == messageId && it.actionId == actionId && it.call.sessionId == _activeSessionId.value
        } ?: return@synchronized
        val picked = approvals.claim(entry.messageId, entry.actionId) ?: return@synchronized
        val proposal = picked.call
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                approvalExecutor.withLock {
                    ensureActive()
                    if (_activeSessionId.value != proposal.sessionId || !approvals.isRunning(messageId, actionId) ||
                        !database.chatDao().hasAssistantMessage(proposal.sessionId, messageId)) {
                        approvals.interrupt(messageId, actionId)
                        return@withLock
                    }
                    ensureActive()
                    if (_activeSessionId.value != proposal.sessionId || !approvals.isRunning(messageId, actionId)) {
                        approvals.interrupt(messageId, actionId)
                        return@withLock
                    }
                    val res = orchestrator.executeValidatedToolCall(
                        call = proposal.request, bypassConfirmation = true, modeTag = "CHAT_CONFIRMED"
                    )
                    approvals.finish(messageId, actionId, ToolApprovalResult(res.success, res.output, res.latencyMs))
                    val mark = if (res.success) "✅" else "⚠️"
                    sessionStore.appendApprovalOutcome(
                        proposal.sessionId, messageId,
                        "$mark [${proposal.request.tool} • ${res.latencyMs}ms] ${res.output}"
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                val text = AppLocale.pick("تعذّر تأكيد نتيجة الإجراء. تحقّق قبل إعادة التشغيل.",
                    "Could not confirm the action result. Verify before trying again.")
                approvals.interrupt(messageId, actionId)
                if (_activeSessionId.value == proposal.sessionId) setStatus(text)
            }
        }
        approvalJobs[actionId] = ApprovalJob(messageId, job)
        _hasApprovalJobs.value = true
        job.invokeOnCompletion { cause ->
            if (cause != null) approvals.interrupt(messageId, actionId)
            synchronized(approvalLock) {
                approvalJobs.remove(actionId)
                _hasApprovalJobs.value = approvalJobs.isNotEmpty()
            }
        }
        job.start()
        Unit
    }

    fun dismissPendingChatTool(messageId: Long, actionId: Long) {
        val rejected = synchronized(approvalLock) {
            val entry = approvals.state.value.firstOrNull {
                it.messageId == messageId && it.actionId == actionId && it.call.sessionId == _activeSessionId.value
            } ?: return
            approvals.deny(entry.messageId, entry.actionId)
        } ?: return
        scope.launch(Dispatchers.IO) {
            try {
                sessionStore.appendApprovalOutcome(
                    rejected.call.sessionId, messageId,
                    AppLocale.pick("رُفض '${rejected.call.request.tool}' ولم يُنفّذ.",
                        "Rejected '${rejected.call.request.tool}' without running it.")
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (_activeSessionId.value == rejected.call.sessionId) setStatus(
                    AppLocale.pick("لم يُنفّذ الإجراء، وتعذّر حفظ قرار الرفض.", "The action wasn't run; the rejection could not be saved.")
                )
            }
        }
    }

    private fun publishApprovalProposals(
        runId: Long, sessionId: Long, messageId: Long, proposals: List<Pair<ToolCallRequest, String>>
    ) = synchronized(approvalLock) {
        if (chatRunSeq != runId || _activeSessionId.value != sessionId) return@synchronized
        proposals.forEach { (call, reason) ->
            approvals.enqueue(messageId, ChatToolProposal(sessionId, call.copy(args = call.args.toMap())), reason)
        }
    }

    fun stopChatGeneration() {
        _pendingWebRetry.value = null
        synchronized(approvalLock) {
            chatRunSeq++
            approvals.cancelPending()
            approvalJobs.toMap().forEach { (actionId, running) ->
                approvals.interrupt(running.messageId, actionId)
                running.job.cancel()
            }
        }
        _liveStreamPreview.value = null
        if (activeChatJob?.isActive == true) {
            activeChatJob?.cancel()
            // Cancel only this Flow; its native owner guard handles cancellation.
        }
        activeChatJob = null
        _isChatStreaming.value = false
        _chatStatus.value = null
    }

    fun sendChatMessage(
        rawPrompt: String,
        attachScreen: Boolean = false,
        attachRag: Boolean = false,
        attachWeb: Boolean = false,
        imageUri: Uri? = null,
        approvedVisionBaseUrl: String? = null,
        document: ChatDocument? = null,
        approvedDocumentCloud: ChatDocumentCloudTarget? = null,
    ) {
        val prompt = rawPrompt.trim()
        if (document != null && prompt.length > 2000) {
            setStatus(AppLocale.pick("اختصر سؤال الملف إلى ٢٠٠٠ حرف أو أقل.", "Shorten your document question to 2,000 characters or fewer."))
            return
        }
        val launchOnly = if (document == null) AiAppLaunchOnly.parse(prompt) else null
        if (prompt.isEmpty() || _isChatStreaming.value || _hasApprovalJobs.value) return
        if (document != null && (document !== (_chatDocument.value as? ChatDocumentState.Ready)?.document ||
                imageUri != null || attachScreen || attachWeb || attachRag)) {
            setStatus(AppLocale.pick("اختر الملف مجددًا وأرسله دون مرفقات أو مصادر أخرى.", "Select the file again and send it without other attachments or sources."))
            return
        }

        stopChatGeneration()
        val myRunId = ++chatRunSeq
        val chosenSession = _activeSessionId.value
        val submittedDraft = chatSavedState.draftFor(chosenSession)
        val includeConversationHistory = _useConversationContext.value
        val rollingHistoryOptIn = _useLocalRollingHistory.value
        val localMemoryOptIn = _useLocalChatMemory.value
        val documentMode = document?.let { chatDocumentMode(keyStore.activeAiMode) }
        val fileRole = ModelRole.FILES_QA
        val fileLocalPath = document?.let { keyStore.localModelForRole(fileRole).ifBlank { keyStore.selectedLocalModelPath } }
        val fileBase = keyStore.apiBaseUrl.trim().trimEnd('/')
        val fileCloudModel = keyStore.cloudModelForRole(fileRole, fileBase).ifBlank { keyStore.apiModel }
        val fileTarget = ChatDocumentCloudTarget(fileBase, fileCloudModel)
        _isChatStreaming.value = true
        _chatStatus.value = AppLocale.pick("جارٍ تجهيز السياق...", "Preparing context...")

        activeChatJob = scope.launch(Dispatchers.IO) {
            val chatDao = database.chatDao()
            val profile = hardwareProfile.value
            val activeMode = documentMode ?: if (imageUri != null) PreferredAiMode.CLOUD_OPENAI else keyStore.activeAiMode
            val endpointAtStart = keyStore.apiBaseUrl.trim().trimEnd('/')
            val localIdentityAtStart = backendIdentity(PreferredAiMode.LOCAL_GGUF)
            val cloudIdentityAtStart = backendIdentity(PreferredAiMode.CLOUD_OPENAI)
            val backendSelected = AtomicReference<PreferredAiMode?>(null)
            var dispatchedHistoryIdentity: String? = null
            var dispatchedMemoryFingerprint: String? = null
            val isActionPrompt = document == null && (launchOnly != null ||
                (imageUri == null && !attachScreen && !attachWeb && ActionIntentClassifier.looksLikeActionRequest(prompt)))
            val requestRoleAtStart = if (imageUri != null) ModelRole.VISION else if (isActionPrompt) ModelRole.TOOL_PLANNING else null
            val pinnedCloudModelAtStart = (
                requestRoleAtStart?.let { keyStore.cloudModelForRole(it, approvedVisionBaseUrl ?: endpointAtStart) }
                    ?.ifBlank { null }
                    ?: keyStore.apiModel
                ).trim().takeIf { activeMode != PreferredAiMode.LOCAL_GGUF && it.isNotBlank() }
            // Explicit OS launch (or a refused handoff) is not a cloud conversation turn.
            val storedModeLabel = if (launchOnly == null) activeMode.title else "Local · App launcher"
            val includeHistory = document == null && launchOnly == null && includeConversationHistory && imageUri == null
            val useRolling = LocalRollingHistory.allowed(rollingHistoryOptIn, activeMode,
                document != null || attachWeb || attachRag || attachScreen || imageUri != null, isActionPrompt)
            val fileModel = modelManager.state.value.discoveredModels.firstOrNull { it.pathOrUri == fileLocalPath }
            fun responseModel() = if (document != null) {
                if (activeMode == PreferredAiMode.CLOUD_OPENAI) fileCloudModel
                else fileModel?.displayName ?: AppLocale.pick("نموذج الملفات المحلي", "Local file model")
            } else if (imageUri != null) keyStore.cloudModelForRole(ModelRole.VISION, approvedVisionBaseUrl.orEmpty()).ifBlank { keyStore.apiModel }
                else currentModelLabel()
            val started = try {
                database.withTransaction {
                    ensureActive()
                    val sessionId = chosenSession ?: createNewChatInternal()
                    val history = readRequestHistory(chatDao, sessionId, Long.MAX_VALUE, includeHistory, useRolling, activeMode)
                    val modelLabel = responseModel()
                    val now = System.currentTimeMillis()
                    val title = chatDao.firstUserContent(sessionId)
                        ?.replace('\n', ' ')?.take(44) ?: prompt.replace('\n', ' ').take(44)
                    chatDao.updateSessionMetadata(sessionId, title, activeMode.title, modelLabel, now)
                    val userMsgId = chatDao.insertMessage(
                        ChatMessageEntity(
                            sessionId = sessionId,
                            role = ChatTurn.USER,
                            content = prompt,
                            hasImageAttachment = imageUri != null,
                            documentAttachmentName = document?.name,
                            modeLabel = storedModeLabel,
                            modelLabel = modelLabel,
                            hasScreenContext = attachScreen,
                            hasRagContext = attachRag,
                            createdAtMs = now
                        )
                    )
                    val assistantMsgId = chatDao.insertMessage(
                        ChatMessageEntity(
                            sessionId = sessionId,
                            role = ChatTurn.ASSISTANT,
                            content = "",
                            hasImageAttachment = imageUri != null,
                            documentAttachmentName = document?.name,
                            modeLabel = storedModeLabel,
                            modelLabel = modelLabel,
                            createdAtMs = System.currentTimeMillis()
                        )
                    )
                    // Roll back both rows if the user left the selected conversation mid-write.
                    ensureActive()
                    if (chatRunSeq != myRunId) throw CancellationException("Chat session changed")
                    Triple(sessionId, history, userMsgId to assistantMsgId)
                }
            } catch (cancelled: CancellationException) {
                if (chatRunSeq == myRunId) {
                    _isChatStreaming.value = false
                    _chatStatus.value = null
                }
                throw cancelled
            } catch (_: Exception) {
                if (chatRunSeq == myRunId) {
                    _isChatStreaming.value = false
                    _chatStatus.value = AppLocale.pick(
                        "تعذّر حفظ الرسالة على الجهاز. لم يُرسل الطلب. جرّب مرة أخرى.",
                        "Couldn’t save your message on the device. Nothing was sent. Try again."
                    )
                }
                return@launch
            }
            val (sessionId, requestHistory, ids) = started
            val (userMsgId, assistantMsgId) = ids

            val sb = StringBuilder()
            val t0 = System.currentTimeMillis()
            var lastDbFlush = 0L
            var terminalEventSeen = false
            var beforeDispatchStatus: String? = null

            var attachmentFile: File? = null
            try {
                withContext(Dispatchers.Main.immediate) {
                    if (chatRunSeq == myRunId) {
                        if (chatSavedState.draftFor(chosenSession) == submittedDraft) chatSavedState.setDraft(chosenSession, "")
                        if (chosenSession == null) assignSession(sessionId, creatingFirstThreadForDraft = true)
                    }
                }
                ensureActive()
                launchOnly?.let { command ->
                    val detail = if (imageUri == null && !attachScreen && !attachWeb && !attachRag) {
                        AiAppLauncher.reply(context, command)
                    } else AppLocale.pick(
                        "لفتح التطبيق فقط، أعد الأمر دون مرفقات أو سياق إضافي. لم يُنقل شيء.",
                        "To only open the app, repeat the command without attachments or added context. Nothing was transferred."
                    )
                    chatDao.updateMessage(messageId = assistantMsgId, content = detail, modeLabel = storedModeLabel,
                        modelLabel = "App launcher", tokensPerSec = null, latencyMs = System.currentTimeMillis() - t0)
                    return@launch
                }

                val documentEvidence = if (document != null) {
                    val local = activeMode == PreferredAiMode.LOCAL_GGUF
                    val message = when {
                        chatDocumentMode(keyStore.activeAiMode) != documentMode ->
                            AppLocale.pick("تغيّر مسار المعالجة. لم يُرسل الملف. أعد المحاولة.", "The processing route changed. Nothing was sent. Try again.")
                        local && (fileLocalPath.isNullOrBlank() || fileModel?.let(::generationBlock) != null ||
                            keyStore.localModelForRole(fileRole).ifBlank { keyStore.selectedLocalModelPath } != fileLocalPath) ->
                            AppLocale.pick("اختَر نموذجًا محليًا نصيًا للملفات أو للمحادثة. لن ينتقل الملف إلى السحابة تلقائيًا.",
                                "Choose a local text model for Files or Chat. The file will not fall back to cloud.")
                        !local && !chatDocumentCloudApproved(fileTarget, approvedDocumentCloud, PrivacyFirewall.isBlocked()) ->
                            AppLocale.pick("لم يُرسل الملف. راجع مزود السحابة وموافقته أو اختر نموذجًا محليًا.",
                                "Nothing was sent. Review the cloud destination and approval or select a local model.")
                        else -> null
                    }
                    val window = if (local) {
                        val configured = keyStore.resolvedLocalContextSize(profile)
                        // Respect the runtime's actual limits; unknown metadata uses the tighter safe window.
                        if (fileModel == null || fileModel.format == LocalModelFormat.LITERT_LM || keyStore.localContextSize <= 0)
                            configured.coerceIn(512, 2048)
                        else configured.coerceIn(512, maxOf(profile.recommendedContextSize, 4096))
                    } else null
                    val evidence = if (message == null) ChatDocumentPrompt.prepare(document, prompt, window) else null
                    if (evidence == null) {
                        chatDao.updateMessage(
                            messageId = assistantMsgId,
                            content = message ?: AppLocale.pick(
                                "لم يتسع سياق النموذج للسؤال ومقتطف من الملف. اختصر السؤال أو اختر نموذجًا بسياق أوسع.",
                                "The model context did not fit the question and an excerpt. Shorten the question or choose a larger context."
                            ),
                            modeLabel = activeMode.title, modelLabel = responseModel(), tokensPerSec = null, latencyMs = 0,
                        )
                        return@launch
                    }
                    evidence
                } else null

                // Capture before any routing or network work. Never reuse an older screen or
                // turn a screen question into a tool action if the current capture is unavailable.
                val freshChatScreen = if (attachScreen && imageUri == null) {
                    val blockedPackages = keyStore.customBlockedPackages
                    PrivaAccessibilityService.instance.value?.captureSnapshot(
                        redactSensitive = true,
                        customBlockedPackages = blockedPackages,
                        requireVerifiedWindows = true
                    )?.takeIf { !it.blockedApp && it.nodes.isNotEmpty() }
                } else null
                if (imageUri != null) {
                    if (approvedVisionBaseUrl.isNullOrBlank() || keyStore.apiBaseUrl != approvedVisionBaseUrl ||
                        !orchestrator.supportsRoleVision(profile)
                    ) {
                        chatDao.updateMessage(
                            messageId = assistantMsgId,
                            content = AppLocale.pick("لم تُرفع الصورة. اضبط مزودًا سحابيًا يدعم الرؤية وحاول مجددًا.",
                                "Image not uploaded. Configure a vision-capable cloud provider, then try again."),
                            modeLabel = activeMode.title, modelLabel = responseModel(),
                            tokensPerSec = null, latencyMs = 0L
                        )
                        return@launch
                    }
                    attachmentFile = ChatImageAttachment.makeJpeg(context, imageUri)
                    check(keyStore.apiBaseUrl == approvedVisionBaseUrl) { "Vision endpoint changed; reattach the image and approve again." }
                }
                val snapshot = freshChatScreen
                if (attachScreen && snapshot == null) {
                    chatDao.updateMessage(
                        messageId = assistantMsgId,
                        content = AppLocale.pick(
                            "لم يُرسل الطلب. تعذّر إرفاق سياق حديث ومسموح به من الشاشة. أعد الالتقاط أو أرسل الطلب دون إرفاق الشاشة.",
                            "Request not sent. Fresh, permitted screen context was unavailable. Capture again or send without screen context."
                        ),
                        modeLabel = activeMode.title, modelLabel = responseModel(),
                        tokensPerSec = null, latencyMs = 0L
                    )
                    return@launch
                }

                val scheduled = if (document == null && imageUri == null && !attachScreen) orchestrator.handleDelayedOpenPrompt(prompt) else null
                if (scheduled != null) {
                    chatDao.updateMessage(messageId = assistantMsgId, content = scheduled, modeLabel = activeMode.title,
                        modelLabel = "Instant Router", tokensPerSec = null, latencyMs = System.currentTimeMillis() - t0)
                    return@launch
                }
                val dial = if (document == null && imageUri == null && !attachScreen) ChatUserHandoff.dialTarget(prompt) else null
                if (dial != null) {
                    val opened = ChatUserHandoff.openDialer(context, dial)
                    chatDao.updateMessage(messageId = assistantMsgId, content = if (opened) AppLocale.pick(
                        "فتحت لوحة الاتصال بالرقم. راجعه واضغط اتصال بنفسك؛ لم أجرِ مكالمة.",
                        "Opened the dialer with the number. Verify it and tap Call. No call was placed."
                    ) else AppLocale.pick(
                        "تعذّر تحديد جهة اتصال مطابقة واحدة أو فتح شاشة الاتصال. أدخل الرقم أو الاسم الكامل وتحقق من إذن جهات الاتصال.",
                        "No unique exact contact or dialer unavailable. Use the number or exact saved name and check Contacts permission."
                    ), modeLabel = activeMode.title, modelLabel = "Instant Router",
                        tokensPerSec = null, latencyMs = System.currentTimeMillis() - t0)
                    return@launch
                }
                val telegramDraft = if (document == null && imageUri == null && !attachScreen) ChatUserHandoff.telegramSavedDraft(prompt) else null
                if (telegramDraft != null) {
                    val blockedHandoff = PrivacyFirewall.deny("chat_external_draft")
                    // Telegram remains a separately reviewed recipient workflow.
                    val staged = !blockedHandoff && (shareDraft("org.telegram.messenger", telegramDraft) ||
                        shareDraft("org.telegram.messenger.web", telegramDraft))
                    val detail = if (staged) AppLocale.pick(
                        "فُتحت مسودة في مشاركة تيليجرام. اختر الرسائل المحفوظة وأرسلها بنفسك.",
                        "Opened Telegram sharing with a draft. Select Saved Messages and tap Send yourself."
                    ) else AppLocale.pick(
                        "لم تُمرّر المسودة إلى تيليجرام ولم تُرسل.",
                        "The draft was not passed to Telegram or sent."
                    )
                    chatDao.updateMessage(messageId = assistantMsgId, content = detail, modeLabel = activeMode.title,
                        modelLabel = "Telegram draft", tokensPerSec = null, latencyMs = System.currentTimeMillis() - t0)
                    return@launch
                }
                val tgFast = if (document == null && imageUri == null && !attachScreen && !attachWeb) {
                    ActionIntentClassifier.tryFastDeterministicRoute(prompt)?.takeIf { it.tool == "telegram_message" }
                } else null
                if (document == null && imageUri == null && tgFast == null && ActionIntentClassifier.isUnsupportedTelegramMessageRequest(prompt)) {
                    chatDao.updateMessage(
                        messageId = assistantMsgId,
                        content = AppLocale.pick(
                            "إرسال رسائل تيليجرام أو جدولتها غير مدعوم حاليًا. لم أفتح تيليجرام ولم أرسل أو أجدول أي رسالة.",
                            "Sending or scheduling Telegram messages is not supported yet. I did not open Telegram, send a message, or schedule one."
                        ),
                        modeLabel = activeMode.title,
                        modelLabel = "Instant Router",
                        tokensPerSec = null,
                        latencyMs = 0L
                    )
                    return@launch
                }
                if (document == null && imageUri == null && !attachScreen && !attachWeb) {
                    val draft = ChatUserHandoff.whatsappDraft(prompt)
                    val fastCall = draft?.let { ToolCallRequest("whatsapp_message", mapOf("target" to it.first, "message" to it.second)) }
                        ?: ActionIntentClassifier.tryFastDeterministicRoute(prompt)
                    if (fastCall != null) {
                        val reg = toolRepository.findByName(fastCall.tool)
                        if (chatFastRouteEligible(reg)) {
                            if (chatToolNeedsConfirmation(
                                    keyStore.autoExecuteSafeTools,
                                    fastCall.tool,
                                    reg,
                                    keyStore.whatsappAutoApproveSend,
                                    keyStore.globalAutoApproveAllActions
                                )
                            ) {
                                val argsSummary = fastCall.args.entries.joinToString(", ") { "${it.key}=${it.value}" }
                                val confirmText = AppLocale.pick(
                                    "مطلوب تأكيدك قبل تنفيذ الإجراء الحساس:\n• ${fastCall.tool}($argsSummary)",
                                    "Confirmation required before running sensitive action:\n• ${fastCall.tool}($argsSummary)"
                                )
                                chatDao.updateMessage(
                                    messageId = assistantMsgId,
                                    content = confirmText,
                                    modeLabel = "${activeMode.title} (Safety Guard)",
                                    modelLabel = AppLocale.pick("بانتظار التأكيد", "Awaiting Confirmation"),
                                    tokensPerSec = null,
                                    latencyMs = 1L
                                )
                                publishApprovalProposals(myRunId, sessionId, assistantMsgId, listOf(fastCall to AppLocale.pick(
                                    "الإجراء الحساس '${fastCall.tool}' يحتاج موافقتك.",
                                    "Sensitive action '${fastCall.tool}' requires your explicit approval."
                                )))
                                return@launch
                            }
                            _chatStatus.value = AppLocale.pick("جارٍ تنفيذ ${fastCall.tool}...", "Executing ${fastCall.tool}...")
                            val execRes = orchestrator.executeValidatedToolCall(
                                call = fastCall,
                                bypassConfirmation = false,
                                modeTag = "CHAT_FAST"
                            )
                            val statusPrefix = if (execRes.success) "✅" else "⚠️"
                            val fastReply = "$statusPrefix [${fastCall.tool} • ${execRes.latencyMs}ms]\n${execRes.output}"
                            chatDao.updateMessage(
                                messageId = assistantMsgId,
                                content = fastReply,
                                modeLabel = "${activeMode.title} (Fast Route)",
                                modelLabel = "Instant Router",
                                tokensPerSec = null,
                                latencyMs = execRes.latencyMs.coerceAtLeast(1L)
                            )
                            return@launch
                        }
                    }
                }

                val path = keyStore.selectedLocalModelPath
                val known = modelManager.state.value.discoveredModels.firstOrNull { it.pathOrUri == path }
                val cloudBase = keyStore.apiBaseUrl
                val ready = chatModelReady(
                    mode = activeMode,
                    localReady = if (document != null) !fileLocalPath.isNullOrBlank() && fileModel?.let(::generationBlock) == null
                        else path.isNotBlank() && known?.let(::generationBlock) == null,
                    cloudReady = cloudChatReady(
                        endpointValid = EndpointOriginPolicy.normalizeOrigin(cloudBase).isNotBlank(),
                        hasKey = keyStore.hasApiKeyForUrl(cloudBase),
                        model = if (imageUri == null && document == null) keyStore.apiModel else responseModel(),
                        keyOptional = ProviderErrorClassifier.isLocalOrLanUrl(cloudBase)
                    ),
                )
                if (!ready) {
                    chatDao.updateMessage(
                        messageId = assistantMsgId,
                        content = if (activeMode != PreferredAiMode.LOCAL_GGUF && keyStore.credentialStorageUnavailable) {
                            AppLocale.pick(
                                "مخزن مفاتيح API غير متاح مؤقتًا. افتح قفل الجهاز وحاول مجددًا؛ لم يُعَد ضبط المخزن.",
                                "The API key store is temporarily unavailable. Unlock the device and retry; the store was not reset."
                            )
                        } else AppLocale.pick("اختَر أو أضِف نموذجًا مناسبًا من إعدادات محرك الذكاء.",
                            "Choose or add a compatible model in AI Engine settings."),
                        modeLabel = activeMode.title, modelLabel = responseModel(),
                        tokensPerSec = null, latencyMs = 0L
                    )
                    return@launch
                }

                val wantsMemory = ChatMemoryPolicy.eligible(
                    optedIn = localMemoryOptIn,
                    mode = activeMode,
                    isAction = isActionPrompt,
                    hasExternalContext = document != null || attachWeb || attachRag || attachScreen || imageUri != null || snapshot != null,
                )
                val localMemory = if (wantsMemory) readChatMemory() else null
                if (wantsMemory && (localMemory == null || !_useLocalChatMemory.value)) {
                    chatDao.updateMessage(
                        messageId = assistantMsgId,
                        content = AppLocale.pick(
                            "فعّل خزنة الذاكرة من الإعدادات أو أوقف استخدامها في المحادثة. لم يُرسل الطلب.",
                            "Enable the memory vault in Settings or turn personal memory off in Chat. Nothing was sent."
                        ),
                        modeLabel = activeMode.title, modelLabel = responseModel(), tokensPerSec = null, latencyMs = 0L
                    )
                    return@launch
                }

                var webSources = emptyList<com.privagpt.mobile.features.websearch.WebSearchHit>()
                val effectiveUserPrompt = if (attachWeb && imageUri == null) {
                    if (chatRunSeq == myRunId) {
                        _chatStatus.value = AppLocale.pick("🌐 جارٍ البحث في الويب...", "🌐 Searching live web...")
                    }
                    if (PrivacyRedactor.redactText(prompt).second) {
                        chatDao.updateMessage(
                            messageId = assistantMsgId, content = privateWebBlocked(),
                            modeLabel = activeMode.title, modelLabel = responseModel(),
                            tokensPerSec = null, latencyMs = 0L
                        )
                        return@launch
                    }
                    when (val evidence = ChatWebEvidence.prepare(prompt, PrivacyFirewall::isBlocked) {
                        WebSearchEngine.searchLive(it)
                    }) {
                        is ChatWebEvidence.Grounded -> {
                            webSources = evidence.hits
                            evidence.prompt
                        }
                        else -> {
                            chatDao.updateMessage(
                                messageId = assistantMsgId, content = webUnavailable(evidence),
                                modeLabel = "Local · Web search unavailable", modelLabel = responseModel(),
                                tokensPerSec = null, latencyMs = System.currentTimeMillis() - t0
                            )
                            return@launch
                        }
                    }
                } else {
                    prompt
                }

                if (chatRunSeq == myRunId) {
                    _chatStatus.value = AppLocale.pick("جارٍ التوليد...", "Streaming...")
                }
                if (localMemory != null) {
                    ensureActive()
                    fun memoryStillAllowed(): Boolean {
                        if (chatRunSeq != myRunId || _activeSessionId.value != sessionId) return false
                        if (_useLocalChatMemory.value && isMemoryVaultEnabled() && keyStore.activeAiMode == activeMode) return true
                        beforeDispatchStatus = AppLocale.pick(
                            "لم يُرسل الطلب لأن إعداد الذاكرة أو وضع المحرك تغيّر. أرسله مجددًا.",
                            "Memory settings or engine mode changed. Nothing was sent. Send the request again."
                        )
                        return false
                    }
                    if (!memoryStillAllowed()) return@launch
                    if (!localMemory.isEmpty && chatDao.markLocalMemoryReply(sessionId, assistantMsgId) != 1) {
                        beforeDispatchStatus = AppLocale.pick(
                            "تعذّر إعداد الرد المحلي. لم يُرسل الطلب. حاول مجددًا.",
                            "Couldn't prepare the local reply. Nothing was sent. Try again."
                        )
                        return@launch
                    }
                    // Recheck after the suspend call that records taint, before dispatch.
                    ensureActive()
                    if (!memoryStillAllowed()) return@launch
                    dispatchedMemoryFingerprint = localMemory.fingerprint
                }
                if (document == null) dispatchedHistoryIdentity = historyFingerprint(requestHistory)
                if (activeMode != PreferredAiMode.HYBRID_LOCAL_CLOUD) backendSelected.set(activeMode)
                val stream = if (documentEvidence != null) {
                    orchestrator.activeProvider(activeMode).streamGenerate(documentEvidence.request(
                        profile,
                        path = fileLocalPath.takeIf { activeMode == PreferredAiMode.LOCAL_GGUF },
                        cloud = approvedDocumentCloud.takeIf { activeMode == PreferredAiMode.CLOUD_OPENAI },
                    ))
                } else orchestrator.runPrompt(
                    userPrompt = effectiveUserPrompt,
                    profile = profile,
                    screenSnapshot = snapshot,
                    includeRag = imageUri == null && attachRag,
                    includeTools = isActionPrompt,
                    history = requestHistory.recent,
                    rollingContext = requestHistory.rolling?.let { LocalChatContext(listOf(it)) },
                    resetContextBeforeRun = true,
                    preserveExplicitHistory = true,
                    screenshotFile = attachmentFile,
                    modeOverride = if (imageUri != null) PreferredAiMode.CLOUD_OPENAI else activeMode,
                    modelRole = requestRoleAtStart,
                    expectedCloudBaseUrl = (approvedVisionBaseUrl ?: endpointAtStart.takeIf { activeMode != PreferredAiMode.LOCAL_GGUF }).takeIf { localMemory == null },
                    expectedCloudModel = pinnedCloudModelAtStart.takeIf { localMemory == null },
                    chatMemory = localMemory,
                    onBackendSelected = { backendSelected.compareAndSet(null, it) },
                    onHybridRouteDecided = { outcome ->
                        if (chatRunSeq == myRunId && _activeSessionId.value == sessionId) {
                            _routeBadge.value = ChatRouteBadge(sessionId, assistantMsgId, outcome)
                        }
                    },
                )
                stream.collect { ev ->
                    if (chatRunSeq != myRunId) return@collect
                    when (ev) {
                        is AiStreamEvent.Token -> {
                            sb.append(ev.delta)
                            if (isActionPrompt) return@collect // never flash JSON for tool requests
                            val t = System.currentTimeMillis()
                            val prevUi = _liveStreamPreview.value
                            if (prevUi == null || prevUi.messageId != assistantMsgId || t - prevUi.updatedAtMs >= 35L) {
                                _liveStreamPreview.value = LiveStreamPreview(assistantMsgId, sb.toString(), t)
                            }
                            if (t - lastDbFlush >= 900L) {
                                lastDbFlush = t
                                chatDao.updateMessage(
                                    messageId = assistantMsgId,
                                    content = sb.toString(),
                                    modeLabel = activeMode.title,
                                    modelLabel = responseModel(),
                                    tokensPerSec = null,
                                    latencyMs = t - t0
                                )
                            }
                        }
                        is AiStreamEvent.ToolCallsDetected -> {
                            if (document != null) return@collect
                            _chatStatus.value = AppLocale.pick(
                                "أداة مقترحة: ${ev.calls.joinToString { it.tool }}",
                                "Tool detected: ${ev.calls.joinToString { it.tool }}"
                            )
                        }
                        is AiStreamEvent.Completed -> {
                            if (terminalEventSeen) return@collect
                            terminalEventSeen = true
                            val proposedApprovals = mutableListOf<Pair<ToolCallRequest, String>>()
                            val visible = ev.fullText.ifBlank { sb.toString() }
                            val rawBase = if (ev.toolCalls.isEmpty()) visible
                                else ToolCallParser.removeToolJsonFromReply(visible, ev.toolCalls)
                            val baseContent = ReplyLanguageCleaner.stripUnrequestedTranslationNotes(rawBase, prompt)
                            val finalContent = if (document == null && ev.toolCalls.isNotEmpty()) {
                                val execNotes = mutableListOf<String>()
                                for (idx in ev.toolCalls.indices) {
                                    val call = ev.toolCalls[idx]
                                    val nextCall = ev.toolCalls.getOrNull(idx + 1)
                                    if (isChatToolBlockedForMode(activeMode, call.tool)) {
                                        execNotes.add(
                                            AppLocale.pick(
                                                "⛔ [${call.tool}]: أدوات قراءة الشاشة محجوبة في وضع السحابة لحماية خصوصيتك.",
                                                "⛔ [${call.tool}]: Screen-reading tools are blocked in Cloud mode to protect your privacy."
                                            )
                                        )
                                        continue
                                    }
                                    val reg = toolRepository.findByName(call.tool)
                                    val needsConfirm = chatToolNeedsConfirmation(
                                        autoExecuteSafeTools = keyStore.autoExecuteSafeTools,
                                        toolName = call.tool,
                                        registered = reg,
                                        whatsappAutoApproveSend = keyStore.whatsappAutoApproveSend,
                                        globalAutoApproveAllActions = keyStore.globalAutoApproveAllActions
                                    )
                                    if (needsConfirm && reg != null && reg.enabled) {
                                        proposedApprovals += call to AppLocale.pick(
                                            "تأكيد '${call.tool}' قبل التنفيذ.",
                                            "Confirm '${call.tool}' before executing."
                                        )
                                        execNotes.add(
                                            AppLocale.pick(
                                                "⏸ [${call.tool}]: بانتظار تأكيدك بالأسفل.",
                                                "⏸ [${call.tool}]: Awaiting your confirmation below."
                                            )
                                        )
                                    } else {
                                        if (chatRunSeq == myRunId) {
                                            _chatStatus.value = AppLocale.pick(
                                                "جارٍ تنفيذ ${call.tool} (${idx + 1}/${ev.toolCalls.size})...",
                                                "Running ${call.tool} (${idx + 1}/${ev.toolCalls.size})..."
                                            )
                                        }
                                        val r = orchestrator.executeValidatedToolCall(
                                            call = call,
                                            bypassConfirmation = false,
                                            modeTag = "CHAT"
                                        )
                                        val mark = if (r.success) "✅" else "⚠️"
                                        val safeOutput = sanitizeChatToolOutput(activeMode, call.tool, r)
                                        execNotes.add("$mark [${call.tool} • ${r.latencyMs}ms]: $safeOutput")
                                        if (!r.success) break
                                        if (nextCall != null) {
                                            val waitMs = com.privagpt.mobile.ai.orchestrator.SemanticPlan.transitionDelayMs(call.tool, nextCall.tool)
                                            if (waitMs > 0L) kotlinx.coroutines.delay(waitMs)
                                        }
                                    }
                                }
                                buildString {
                                    if (baseContent.isNotBlank()) {
                                        appendLine(baseContent)
                                        appendLine()
                                    }
                                    append(execNotes.joinToString("\n"))
                                }
                            } else {
                                baseContent
                            }
                            val finalLatency = if (ev.latencyMs > 0L) ev.latencyMs else (System.currentTimeMillis() - t0)
                            chatDao.updateMessage(
                                messageId = assistantMsgId,
                                content = if (documentEvidence != null) documentAnswer(finalContent, documentEvidence, document)
                                    else attachWebSources(finalContent, webSources),
                                modeLabel = activeMode.title,
                                modelLabel = if (proposedApprovals.isEmpty()) responseModel() else "Awaiting Confirmation",
                                tokensPerSec = ev.tokensPerSec,
                                latencyMs = finalLatency
                            )
                            publishApprovalProposals(myRunId, sessionId, assistantMsgId, proposedApprovals)
                        }
                        is AiStreamEvent.Error -> {
                            terminalEventSeen = true
                            val formattedErr = ChatErrorFormatter.formatProviderError(
                                rawError = ev.message,
                                mode = activeMode,
                                baseUrl = keyStore.apiBaseUrl,
                                model = currentModelLabel(),
                                isArabic = AppLocale.isArabic()
                            )
                            val finalText = buildString {
                                if (!ActionIntentClassifier.looksLikeActionRequest(prompt) && sb.isNotBlank()) {
                                    append(sb)
                                    append("\n\n")
                                }
                                append(formattedErr)
                            }
                            chatDao.updateMessage(
                                messageId = assistantMsgId,
                                content = finalText,
                                modeLabel = activeMode.title,
                                modelLabel = responseModel(),
                                tokensPerSec = null,
                                latencyMs = System.currentTimeMillis() - t0
                            )
                        }
                    }
                }
                if (!terminalEventSeen && chatRunSeq == myRunId) {
                    val fallback = ReplyLanguageCleaner.stripUnrequestedTranslationNotes(
                        sb.toString().ifBlank { AppLocale.pick("⚠️ انتهى البث بشكل غير متوقع.", "⚠️ Stream ended unexpectedly.") },
                        prompt
                    )
                    chatDao.updateMessage(
                        messageId = assistantMsgId,
                        content = fallback,
                        modeLabel = activeMode.title,
                        modelLabel = responseModel(),
                        tokensPerSec = null,
                        latencyMs = System.currentTimeMillis() - t0
                    )
                }
            } catch (ce: CancellationException) {
                withContext(NonCancellable) {
                    if (sb.isNotBlank() && !ActionIntentClassifier.looksLikeActionRequest(prompt)) {
                        chatDao.updateMessage(
                            messageId = assistantMsgId,
                            content = ReplyLanguageCleaner.stripUnrequestedTranslationNotes(sb.toString(), prompt),
                            modeLabel = activeMode.title,
                            modelLabel = responseModel(),
                            tokensPerSec = null,
                            latencyMs = System.currentTimeMillis() - t0
                        )
                    }
                }
                throw ce
            } catch (t: Throwable) {
                runCatching {
                    val formattedErr = ChatErrorFormatter.formatProviderError(
                        rawError = t.message ?: t.javaClass.simpleName,
                        mode = activeMode,
                        baseUrl = keyStore.apiBaseUrl,
                        model = currentModelLabel(),
                        isArabic = AppLocale.isArabic()
                    )
                    chatDao.updateMessage(
                        messageId = assistantMsgId,
                        content = buildString {
                            if (sb.isNotBlank()) {
                                append(sb)
                                append("\n\n")
                            }
                            append(formattedErr)
                        },
                        modeLabel = activeMode.title,
                        modelLabel = responseModel(),
                        tokensPerSec = null,
                        latencyMs = System.currentTimeMillis() - t0
                    )
                }
            } finally {
                attachmentFile?.delete()
                // A committed user message must survive, but aborts (including local-memory
                // revocation or cancellation) must not strand the run's blank assistant row.
                // Only delete the exact still-empty row: a saved reply or error wins the race.
                val removedPlaceholder = withContext(NonCancellable) {
                    runCatching { chatDao.deleteEmptyAssistantPlaceholder(sessionId, assistantMsgId) > 0 }
                        .getOrDefault(false)
                }
                withContext(NonCancellable + Dispatchers.Main.immediate) {
                    if (_liveStreamPreview.value?.messageId == assistantMsgId) _liveStreamPreview.value = null
                    if (chatRunSeq == myRunId) {
                        val selected = backendSelected.get()
                        val identity = if (selected == PreferredAiMode.LOCAL_GGUF) localIdentityAtStart else cloudIdentityAtStart
                        dispatchedHistoryIdentity?.let { historyId ->
                            if (!removedPlaceholder && _activeSessionId.value == sessionId && selected != null && identity != null) {
                                chatSavedState.setRetry(sessionId, ChatRetryCheckpoint(
                                    sessionId, userMsgId, assistantMsgId, activeMode, selected, identity, historyId,
                                    includeConversationHistory, attachWeb, attachRag, attachScreen || imageUri != null,
                                    localMemoryFingerprint = dispatchedMemoryFingerprint,
                                ))
                            }
                        }
                        _isChatStreaming.value = false
                        _chatStatus.value = beforeDispatchStatus.takeIf { _activeSessionId.value == sessionId }
                    }
                }
            }
        }
    }

    private fun shareDraft(packageName: String, text: String): Boolean = runCatching {
        if (PrivacyFirewall.deny("chat_external_draft")) return false
        context.startActivity(Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            setPackage(packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
        true
    }.getOrDefault(false)

    private fun backendIdentity(mode: PreferredAiMode?): String? = when (mode) {
        PreferredAiMode.LOCAL_GGUF -> keyStore.selectedLocalModelPath.takeIf { it.isNotBlank() }?.let(::chatRouteIdentity)
        PreferredAiMode.CLOUD_OPENAI -> {
            val url = keyStore.apiBaseUrl.trim().trimEnd('/')
            val model = keyStore.apiModel
            if (model.isNotBlank() && EndpointOriginPolicy.validateRequestTransport(url) == null) {
                chatRouteIdentity("$url\u0000$model")
            } else null
        }
        else -> null
    }

    private data class RequestHistory(
        val recent: List<ChatTurn>,
        val rolling: LocalChatContext.Section? = null,
    )

    private suspend fun readRequestHistory(
        dao: ChatDao, sessionId: Long, beforeId: Long, include: Boolean, useRolling: Boolean,
        mode: PreferredAiMode,
    ): RequestHistory {
        if (!include) return RequestHistory(emptyList())
        val maxTurns = if (useRolling) 8 + 64 else 8
        val newestFirst = boundedChatHistory(beforeId, maxTurns,
            loadTail = { cursor, size -> dao.getMessageTailBefore(sessionId, cursor, size) },
            loadPreviousUser = { cursor -> dao.previousUserBefore(sessionId, cursor) },
            externalRoute = mode != PreferredAiMode.LOCAL_GGUF,
        )
        val recent = newestFirst.take(8).asReversed().map { ChatTurn(it.role, it.content) }
        if (!useRolling || recent.size < 8) return RequestHistory(recent)
        val earlier = newestFirst.asSequence().drop(recent.size)
            .filterNot(::isPrivateRollingHistorySource).map { ChatTurn(it.role, it.content) }
        return RequestHistory(recent, LocalRollingHistory.section(recent, earlier))
    }

    private fun historyFingerprint(history: RequestHistory): String {
        val recent = history.recent.joinToString("") { "${it.role.length}:${it.role}${it.content.length}:${it.content}" }
        val rolling = history.rolling?.let { section ->
            listOf(section.header).plus(section.quotedLines).joinToString("") { "${it.length}:$it" }
        }
        return chatRouteIdentity(if (rolling == null) recent else "$recent|local-context-v2|$rolling")
    }

    private fun webUnavailable(evidence: ChatWebEvidence): String =
        if (evidence == ChatWebEvidence.OfflinePolicy) AppLocale.pick(
            "وضع «محلي فقط» يمنع الاتصال بالويب. اترك النموذج محليًا وأوقف منع الاتصال إذا أردت البحث.",
            "Local-only privacy blocks web access. Keep your local model and turn off the network block if you want to search."
        ) else AppLocale.pick(
            "لم أتمكّن من جلب نتائج من الويب. تحقّق من الاتصال أو غيّر صيغة البحث، أو أوقف «الويب» لطلب جواب دون بحث.",
            "No web results could be fetched. Check the connection or refine the query, or turn off Web for a reply without search."
        )

    private fun documentAnswer(text: String, evidence: ChatDocumentEvidence, document: ChatDocument?): String {
        val reply = text.trim().ifBlank {
            AppLocale.pick("لم يُنتج النموذج إجابة نصية عن الملف.", "The model did not produce a text answer about the file.")
        }
        if (!evidence.partial && (document?.skippedPages ?: 0) == 0 && (document?.uncertainPages ?: 0) == 0) return reply
        return "$reply\n\n" + AppLocale.pick(
            "استند الرد إلى النص المقروء والمقتطفات المتاحة فقط، وليس الملف كاملًا.",
            "This answer used only readable text and available excerpts, not the entire file."
        )
    }

    private fun attachWebSources(content: String, hits: List<com.privagpt.mobile.features.websearch.WebSearchHit>): String =
        if (content.isBlank() || hits.isEmpty()) content else buildString {
            append(content.trimEnd())
            append("\n\n")
            appendLine(AppLocale.pick("روابط نتائج البحث:", "Retrieved web results:"))
            hits.forEachIndexed { i, hit -> appendLine("[${i + 1}] ${hit.url}") }
        }.trimEnd()

    private fun privateWebBlocked() = AppLocale.pick(
        "لم نرسل طلبك إلى الويب. احذف البيانات الحساسة واكتب طلبًا جديدًا.",
        "Your request was not sent to web search. Remove sensitive text and send a new request."
    )

    fun regenerateLastAssistantReply() {
        if (_pendingWebRetry.value == null) prepareRetry(null)
    }

    fun dismissWebRetry(visible: PendingChatWebRetry) {
        _pendingWebRetry.compareAndSet(visible, null)
    }

    fun confirmWebRetry(visible: PendingChatWebRetry) {
        if (!_pendingWebRetry.compareAndSet(visible, null)) return
        prepareRetry(visible)
    }

    private fun prepareRetry(confirmed: PendingChatWebRetry?) {
        if (_isChatStreaming.value || _hasApprovalJobs.value || approvals.state.value.any {
                it.call.sessionId == _activeSessionId.value && it.status == ToolApprovalStatus.PENDING
            }) return
        val sessionId = _activeSessionId.value ?: return
        if (confirmed != null && confirmed.sessionId != sessionId) return
        val checkpoint = chatSavedState.retryFor(sessionId)
        val endpoint = keyStore.apiBaseUrl.trim().trimEnd('/')
        val pinnedCloudModel = keyStore.apiModel.trim().takeIf { it.isNotBlank() }
        stopChatGeneration()
        val run = ++chatRunSeq
        _isChatStreaming.value = true
        setStatus(AppLocale.pick("جارٍ تجهيز رد بديل… الرد الأصلي محفوظ.", "Preparing a new reply… the original is kept."))

        activeChatJob = scope.launch(Dispatchers.IO) {
            val dao = database.chatDao()
            var feedback: String? = null
            var webConfirmation: PendingChatWebRetry? = null
            val kept = AppLocale.pick("الرد الأصلي محفوظ.", "The original reply was kept.")
            try {
                val (user, original) = retryExchange(dao.getLatestExchangeRows(sessionId).asReversed()) ?: return@launch
                if (confirmed != null && (confirmed.userMessageId != user.id || confirmed.replyId != original.id)) return@launch
                val gate = retryGate(
                    checkpoint, sessionId, user.id, original.id,
                    hasAttachment = hasStoredRetryAttachment(user),
                    isAction = ActionIntentClassifier.looksLikeActionRequest(user.content) ||
                        original.modelLabel in setOf("Instant Router", "App handoff", "Confirmed Action", "Safety Guard", "Awaiting Confirmation", "بانتظار التأكيد"),
                    currentBackendIdentity = backendIdentity(checkpoint?.backendMode)
                        .takeIf { keyStore.activeAiMode == checkpoint?.mode },
                    confirmedWeb = confirmed != null
                )
                if (gate != ChatRetryGate.ALLOW) {
                    feedback = when (gate) {
                        ChatRetryGate.NEW_ATTACHMENT -> AppLocale.pick("أعد إرفاق الملف أو الصورة أو الشاشة في طلب جديد.", "Attach the file, image, or screen in a new request.")
                        ChatRetryGate.ACTION_BLOCKED -> AppLocale.pick("اكتب طلبًا جديدًا للأوامر؛ لم يُكرر أي إجراء.", "Enter a new request for actions; nothing was repeated.")
                        ChatRetryGate.FRESH_REQUEST -> AppLocale.pick("لا يمكن إثبات مسار الطلب القديم بأمان. اكتب طلبًا جديدًا.", "The earlier route cannot be verified safely. Send a new request.")
                        ChatRetryGate.ROUTE_CHANGED -> AppLocale.pick("اتغير النموذج أو مسار الطلب. اكتب طلبًا جديدًا.", "The model or route has changed. Send a new request.")
                        ChatRetryGate.CONFIRM_WEB -> {
                            if (PrivacyRedactor.redactText(user.content).second) privateWebBlocked()
                            else {
                                webConfirmation = PendingChatWebRetry(sessionId, user.id, original.id)
                                null
                            }
                        }
                        ChatRetryGate.ALLOW -> null
                    }
                    return@launch
                }
                checkNotNull(checkpoint)
                val mode = checkpoint.mode
                val requestHistory = readRequestHistory(
                    dao, sessionId, beforeId = user.id,
                    include = checkpoint.includeHistory,
                    mode = mode,
                    useRolling = LocalRollingHistory.allowed(
                        _useLocalRollingHistory.value, mode,
                        checkpoint.attachWeb || checkpoint.attachRag || checkpoint.hadAttachment,
                        ActionIntentClassifier.looksLikeActionRequest(user.content)
                    )
                )
                if (historyFingerprint(requestHistory) != checkpoint.historyIdentity) {
                    feedback = AppLocale.pick("سياق المحادثة اتغير. اكتب طلبًا جديدًا.", "Conversation context changed. Send a new request.")
                    return@launch
                }
                val wantsMemory = ChatMemoryPolicy.eligible(
                    optedIn = _useLocalChatMemory.value,
                    mode = mode,
                    isAction = ActionIntentClassifier.looksLikeActionRequest(user.content),
                    hasExternalContext = checkpoint.attachWeb || checkpoint.attachRag || checkpoint.hadAttachment,
                )
                val localMemory = if (wantsMemory) readChatMemory() else null
                if ((wantsMemory && localMemory == null) || localMemory?.fingerprint != checkpoint.localMemoryFingerprint ||
                    (!ChatMemoryPolicy.retainedInAutomaticHistory(original.modeLabel) && localMemory == null)
                ) {
                    feedback = AppLocale.pick(
                        "الذاكرة الشخصية أو إعدادها اتغيّر. اكتب طلبًا جديدًا. الرد الأصلي محفوظ.",
                        "Personal memory or its settings changed. Send a new request. The original reply was kept."
                    )
                    return@launch
                }
                var retryWebSources = emptyList<com.privagpt.mobile.features.websearch.WebSearchHit>()
                val retryPrompt = if (checkpoint.attachWeb) {
                    if (PrivacyRedactor.redactText(user.content).second) {
                        feedback = privateWebBlocked()
                        return@launch
                    }
                    ensureActive()
                    if (chatRunSeq != run || _activeSessionId.value != sessionId) return@launch
                    when (val evidence = ChatWebEvidence.prepare(user.content, PrivacyFirewall::isBlocked) {
                        WebSearchEngine.searchLive(it)
                    }) {
                        is ChatWebEvidence.Grounded -> {
                            retryWebSources = evidence.hits
                            evidence.prompt
                        }
                        else -> {
                            feedback = webUnavailable(evidence) + " " + kept
                            return@launch
                        }
                    }
                } else user.content
                ensureActive()
                if (chatRunSeq != run || _activeSessionId.value != sessionId ||
                    keyStore.activeAiMode != mode || backendIdentity(checkpoint.backendMode) != checkpoint.backendIdentity
                ) {
                    feedback = kept
                    return@launch
                }

                if (localMemory != null && (!_useLocalChatMemory.value || !isMemoryVaultEnabled() ||
                    checkpoint.backendMode != PreferredAiMode.LOCAL_GGUF)
                ) {
                    feedback = kept
                    return@launch
                }
                var completed: AiStreamEvent.Completed? = null
                var failed = false
                val buffer = StringBuilder()
                val t0 = System.currentTimeMillis()
                orchestrator.runPrompt(
                    userPrompt = retryPrompt, profile = hardwareProfile.value, modeOverride = mode,
                    includeRag = checkpoint.attachRag, includeTools = false, history = requestHistory.recent,
                    rollingContext = requestHistory.rolling?.let { LocalChatContext(listOf(it)) },
                    resetContextBeforeRun = true, preserveExplicitHistory = true,
                    expectedCloudBaseUrl = endpoint.takeIf { checkpoint.backendMode == PreferredAiMode.CLOUD_OPENAI },
                    expectedCloudModel = pinnedCloudModel.takeIf { checkpoint.backendMode == PreferredAiMode.CLOUD_OPENAI },
                    requiredHybridBackend = checkpoint.backendMode.takeIf { mode == PreferredAiMode.HYBRID_LOCAL_CLOUD },
                    chatMemory = localMemory,
                ).collect { event ->
                    when (event) {
                        is AiStreamEvent.Token -> buffer.append(event.delta)
                        is AiStreamEvent.Completed -> completed = event
                        is AiStreamEvent.Error -> failed = true
                        else -> Unit
                    }
                }
                val result = completed
                val answer = ReplyLanguageCleaner.stripUnrequestedTranslationNotes(
                    result?.fullText.orEmpty().ifBlank { buffer.toString() }, user.content
                ).trim()
                if (failed || result == null || answer.isBlank()) {
                    feedback = AppLocale.pick("تعذّر توليد رد بديل. ", "Couldn't generate a new reply. ") + kept
                    return@launch
                }

                // Commit only a successful reply to the original row. A concurrent deletion,
                // session switch, or edit must not overwrite a newer exchange.
                val replaced = database.withTransaction {
                    ensureActive()
                    if (chatRunSeq != run || _activeSessionId.value != sessionId) return@withTransaction false
                    if (dao.getLatestExchangeRows(sessionId).asReversed() != listOf(user, original)) return@withTransaction false
                    dao.updateMessage(
                        messageId = original.id, content = attachWebSources(answer, retryWebSources), modeLabel = original.modeLabel,
                        modelLabel = original.modelLabel, tokensPerSec = result.tokensPerSec,
                        latencyMs = result.latencyMs.takeIf { it > 0L } ?: (System.currentTimeMillis() - t0)
                    )
                    ensureActive()
                    if (chatRunSeq != run || _activeSessionId.value != sessionId) throw CancellationException()
                    true
                }
                if (!replaced) feedback = kept
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                feedback = AppLocale.pick("تعذّر توليد رد بديل. ", "Couldn't generate a new reply. ") + kept
            } finally {
                withContext(NonCancellable + Dispatchers.Main.immediate) {
                    if (chatRunSeq == run) {
                        _isChatStreaming.value = false
                        if (_activeSessionId.value == sessionId) _pendingWebRetry.value = webConfirmation
                        setStatus(feedback)
                    }
                }
            }
        }
    }
}

internal fun isChatToolBlockedForMode(mode: PreferredAiMode, toolName: String): Boolean =
    mode != PreferredAiMode.LOCAL_GGUF && PrivaAgentOrchestrator.isScreenReadingTool(toolName)

internal fun sanitizeChatToolOutput(
    mode: PreferredAiMode,
    toolName: String,
    result: com.privagpt.mobile.shizuku.ToolExecutionResult
): String {
    val normalized = toolName.trim().lowercase(java.util.Locale.ROOT)
    if (normalized == "tap_text" || (mode != PreferredAiMode.LOCAL_GGUF && PrivaAgentOrchestrator.isScreenReadingTool(normalized))) {
        return if (result.success) "OK" else "FAIL"
    }
    return result.output
}

internal fun chatFastRouteEligible(registered: ToolEntity?): Boolean =
    registered != null && registered.enabled && registered.kind == ToolKind.BUILTIN

internal fun chatToolNeedsConfirmation(
    autoExecuteSafeTools: Boolean,
    toolName: String,
    registered: ToolEntity?,
    whatsappAutoApproveSend: Boolean = false,
    globalAutoApproveAllActions: Boolean = false
): Boolean = when {
    registered == null || !registered.enabled -> true
    globalAutoApproveAllActions -> false
    !autoExecuteSafeTools -> true
    registered.requiresConfirmation || registered.kind != ToolKind.BUILTIN -> true
    toolName == "whatsapp_message" && !whatsappAutoApproveSend -> true
    else -> false
}
