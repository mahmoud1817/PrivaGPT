package com.privagpt.mobile.features.agent

import com.privagpt.mobile.ai.cloud.OpenAiCompatibleClient
import com.privagpt.mobile.ai.common.AiStreamEvent
import com.privagpt.mobile.ai.common.ChatTurn
import com.privagpt.mobile.ai.common.ToolCallRequest
import com.privagpt.mobile.ai.local.LocalModelManager
import com.privagpt.mobile.ai.orchestrator.AgentLoopEvent
import com.privagpt.mobile.ai.orchestrator.PrivaAgentOrchestrator
import com.privagpt.mobile.ai.provider.ProviderErrorClassifier
import com.privagpt.mobile.ai.rag.HybridRagStore
import com.privagpt.mobile.core.hardware.HardwareProfile
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.core.privacy.PrivacyFirewall
import com.privagpt.mobile.core.safety.AgentExecutionMonitor
import com.privagpt.mobile.core.safety.ToolApproval
import com.privagpt.mobile.core.safety.ToolApprovalQueue
import com.privagpt.mobile.core.safety.ToolApprovalResult
import com.privagpt.mobile.core.security.SecureKeyStore
import com.privagpt.mobile.data.db.ToolEntity
import com.privagpt.mobile.domain.tools.ToolRegistryRepository
import com.privagpt.mobile.features.chat.ChatErrorFormatter
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import com.privagpt.mobile.shizuku.ShizukuExecutor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.util.concurrent.atomic.AtomicLong

data class AgentChatEntry(
    val id: Long,
    val role: String,
    val text: String,
    val toolApprovals: List<ToolApproval<ToolCallRequest>> = emptyList()
)

/**
 * Self-contained controller for the OS Agent & Tool Studio feature (`FeatureLabScreen` & `ToolStudioScreen`).
 * Manages autonomous multi-step runs, 1-tap quick actions, self-diagnostics, pending tool approvals,
 * and custom tool CRUD operations.
 */
class AgentController(
    private val scope: CoroutineScope,
    private val keyStore: SecureKeyStore,
    private val toolRepository: ToolRegistryRepository,
    private val ragStore: HybridRagStore,
    private val modelManager: LocalModelManager,
    private val cloudClient: OpenAiCompatibleClient,
    private val orchestrator: PrivaAgentOrchestrator,
    private val shizukuExecutor: ShizukuExecutor,
    private val refreshHardwareProfile: () -> HardwareProfile,
    private val currentModelLabel: () -> String
) {
    val tools: StateFlow<List<ToolEntity>> = toolRepository.toolsFlow
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _chatEntries = MutableStateFlow<List<AgentChatEntry>>(emptyList())
    private val approvals = ToolApprovalQueue<ToolCallRequest>()
    val chatEntries: StateFlow<List<AgentChatEntry>> = combine(_chatEntries, approvals.state) { entries, actions ->
        val byMessage = actions.groupBy { it.messageId }
        entries.map { it.copy(toolApprovals = byMessage[it.id].orEmpty()) }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val _isAgentBusy = MutableStateFlow(false)
    private val _hasActionJobs = MutableStateFlow(false)
    val isAgentBusy: StateFlow<Boolean> = combine(_isAgentBusy, _hasActionJobs) { generating, runningTools ->
        generating || runningTools
    }.stateIn(scope, SharingStarted.Eagerly, false)

    private val runLock = Any()
    private val actionExecution = Mutex()
    private data class RunningAction(val messageId: Long, val job: Job)
    private val actionJobs = mutableMapOf<Long, RunningAction>()
    private var activePromptJob: Job? = null
    @Volatile private var agentRunSeq = 0L
    private val entryIdSeq = AtomicLong(1L)

    fun stopAgentRun() = synchronized(runLock) {
        agentRunSeq++
        activePromptJob?.cancel()
        activePromptJob = null
        approvals.cancelPending()
        val running = actionJobs.toMap()
        running.forEach { (actionId, action) ->
            approvals.interrupt(action.messageId, actionId)
            action.job.cancel()
        }
        _isAgentBusy.value = false
    }

    fun clearChatHistory() = synchronized(runLock) {
        stopAgentRun()
        approvals.clear()
        _chatEntries.value = emptyList()
    }

    fun createCustomTool(
        name: String,
        description: String,
        kind: String,
        template: String,
        requiresConfirmation: Boolean,
        onResult: (Result<Long>) -> Unit
    ) {
        scope.launch {
            val res = toolRepository.createCustomTool(
                name = name,
                description = description,
                kind = kind,
                commandTemplate = template,
                requiresConfirmation = requiresConfirmation
            )
            onResult(res)
        }
    }

    fun toggleToolEnabled(tool: ToolEntity, enabled: Boolean) {
        scope.launch { toolRepository.setEnabled(tool, enabled) }
    }

    fun toggleToolConfirm(tool: ToolEntity, confirm: Boolean) {
        scope.launch { toolRepository.setRequiresConfirmation(tool, confirm) }
    }

    fun deleteCustomTool(id: Long) {
        scope.launch { toolRepository.deleteCustomTool(id) }
    }

    fun executePendingTool(entryId: Long, actionId: Long) = synchronized(runLock) {
        if (_isAgentBusy.value) return@synchronized
        val approved = approvals.claim(entryId, actionId) ?: return@synchronized
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                actionExecution.withLock {
                    currentCoroutineContext().ensureActive()
                    if (!approvals.isRunning(entryId, actionId)) return@withLock
                    val res = orchestrator.executeValidatedToolCall(
                        call = approved.call,
                        // Only after atomically claiming this exact displayed proposal.
                        bypassConfirmation = true,
                        modeTag = keyStore.activeAiMode.name
                    )
                    approvals.finish(entryId, actionId, ToolApprovalResult(res.success, res.output, res.latencyMs))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                val detail = e.message?.take(140).orEmpty()
                approvals.finish(
                    entryId,
                    actionId,
                    ToolApprovalResult(false, detail.ifBlank { "فشل تنفيذ الأداة؛ تحقق من الصلاحيات." }, 0L)
                )
            }
        }
        actionJobs[actionId] = RunningAction(entryId, job)
        _hasActionJobs.value = true
        job.invokeOnCompletion { cause ->
            if (cause != null) approvals.interrupt(entryId, actionId)
            synchronized(runLock) {
                actionJobs.remove(actionId)
                _hasActionJobs.value = actionJobs.isNotEmpty()
            }
        }
        job.start()
        Unit
    }

    fun rejectPendingTool(entryId: Long, actionId: Long) {
        approvals.deny(entryId, actionId)
    }

    fun sendAgentPrompt(
        prompt: String,
        captureScreen: Boolean,
        useRag: Boolean
    ) = synchronized(runLock) {
        if (prompt.isBlank() || _isAgentBusy.value || actionJobs.isNotEmpty()) return@synchronized
        activePromptJob?.cancel()
        approvals.cancelPending()
        val myRunId = ++agentRunSeq
        _isAgentBusy.value = true

        val userId = entryIdSeq.getAndIncrement()
        val assistantId = entryIdSeq.getAndIncrement()
        _chatEntries.update {
            it + AgentChatEntry(userId, "USER", prompt) + AgentChatEntry(assistantId, "PRIVA", "Thinking...")
        }

        activePromptJob = scope.launch {
            currentCoroutineContext().ensureActive()
            AgentExecutionMonitor.registerStopHandler { stopAgentRun() }
            val profile = refreshHardwareProfile()
            val historySnapshot = if (keyStore.statelessFreshContext) {
                emptyList()
            } else {
                _chatEntries.value
                    .dropLast(2)
                    .takeLast(6)
                    .map {
                        ChatTurn(
                            role = if (it.role == "USER") ChatTurn.USER else ChatTurn.ASSISTANT,
                            content = it.text
                        )
                    }
            }

            val stepTrace = mutableListOf<String>()
            try {
                orchestrator.runAutonomousAgent(
                    userPrompt = prompt,
                    profile = profile,
                    initialSnapshot = null,
                    captureLiveScreen = captureScreen,
                    includeRag = useRag,
                    includeTools = true,
                    history = historySnapshot,
                    autoExecuteSafeTools = keyStore.autoExecuteSafeTools,
                    maxSteps = keyStore.agentMaxSteps
                ).collect { ev ->
                    if (agentRunSeq != myRunId) return@collect
                    when (ev) {
                        is AgentLoopEvent.StepStarted -> {
                            val prefix = if (stepTrace.isEmpty()) "" else stepTrace.joinToString("\n") + "\n"
                            updateAssistantEntry(assistantId, prefix + "⏳ [${ev.step}] ${ev.status}")
                        }
                        is AgentLoopEvent.StreamingDelta -> {
                            val prefix = if (stepTrace.isEmpty()) "" else stepTrace.joinToString("\n") + "\n\n"
                            updateAssistantEntry(assistantId, prefix + ev.accumulatedText)
                        }
                        is AgentLoopEvent.ToolStarted -> {
                            val prefix = if (stepTrace.isEmpty()) "" else stepTrace.joinToString("\n") + "\n"
                            updateAssistantEntry(
                                assistantId,
                                "${prefix}▶ خطوة ${ev.step}: تشغيل ${ev.call.tool}…"
                            )
                        }
                        is AgentLoopEvent.ToolCompleted -> {
                            val tag = if (ev.result.success) "✅ OK" else "❌ FAIL"
                            val outPreview = ev.result.output.trim().ifBlank {
                                if (ev.result.success) "تم بنجاح" else "لم يُرجع نتيجة"
                            }
                            stepTrace.add("[$tag · خطوة ${ev.step} · ${ev.result.latencyMs}ms] ${ev.call.tool}: $outPreview")
                            updateAssistantEntry(assistantId, stepTrace.joinToString("\n"))
                        }
                        is AgentLoopEvent.ConfirmationRequired -> {
                            val prefix = if (stepTrace.isEmpty()) "" else stepTrace.joinToString("\n") + "\n\n"
                            synchronized(runLock) confirmation@{
                                if (agentRunSeq != myRunId) return@confirmation
                                updateAssistantEntry(assistantId, prefix + ev.text)
                                ev.calls.forEach { call ->
                                    approvals.enqueue(assistantId, call.copy(args = call.args.toMap()), ev.text)
                                }
                            }
                        }
                        is AgentLoopEvent.Finished -> {
                            val finalBody = ev.fullText.trim()
                            val combined = if (stepTrace.isNotEmpty() && !finalBody.contains(stepTrace.first())) {
                                stepTrace.joinToString("\n") + "\n\n" + finalBody
                            } else {
                                finalBody
                            }
                            updateAssistantEntry(assistantId, combined.ifBlank { "اكتملت المهمة." })
                        }
                        is AgentLoopEvent.Error -> {
                            val formattedErr = ChatErrorFormatter.formatProviderError(
                                rawError = ev.message,
                                mode = keyStore.activeAiMode,
                                baseUrl = keyStore.apiBaseUrl,
                                model = currentModelLabel()
                            )
                            val prefix = if (stepTrace.isEmpty()) "" else stepTrace.joinToString("\n") + "\n\n"
                            updateAssistantEntry(assistantId, prefix + formattedErr)
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (agentRunSeq == myRunId) {
                    val formattedErr = ChatErrorFormatter.formatProviderError(
                        rawError = t.message ?: t.javaClass.simpleName,
                        mode = keyStore.activeAiMode,
                        baseUrl = keyStore.apiBaseUrl,
                        model = currentModelLabel()
                    )
                    updateAssistantEntry(assistantId, formattedErr)
                }
            } finally {
                synchronized(runLock) {
                    if (agentRunSeq == myRunId) _isAgentBusy.value = false
                }
            }
        }
    }

    fun runSelfDiagnostics() = synchronized(runLock) {
        if (_isAgentBusy.value || actionJobs.isNotEmpty()) return@synchronized
        activePromptJob?.cancel()
        approvals.cancelPending()
        val myRunId = ++agentRunSeq
        _isAgentBusy.value = true

        val userId = entryIdSeq.getAndIncrement()
        val assistantId = entryIdSeq.getAndIncrement()
        _chatEntries.update {
            it + AgentChatEntry(userId, "USER", "Run Self-Diagnostics") +
                AgentChatEntry(assistantId, "PRIVA", "Running system diagnostics...")
        }
        activePromptJob = scope.launch {
            try {
                currentCoroutineContext().ensureActive()
                val profile = refreshHardwareProfile()
                val accReady = PrivaAccessibilityService.isConnected.value
                val shizuku = shizukuExecutor.state.value
                val localState = modelManager.state.value
                val ragCount = runCatching { ragStore.documentsFlow.first().size }.getOrDefault(0)

                val isLocalOffline = keyStore.activeAiMode == PreferredAiMode.LOCAL_GGUF || PrivacyFirewall.isBlocked()
                val apiStatus = when {
                    isLocalOffline -> "Skipped (Local Offline / Local-only mode active)"
                    keyStore.apiKey.isBlank() && !ProviderErrorClassifier.isLocalOrLanUrl(keyStore.apiBaseUrl) ->
                        "Not configured (API key empty)"
                    else -> {
                        val t0 = System.currentTimeMillis()
                        try {
                            val cloudProvider = orchestrator.activeProvider(PreferredAiMode.CLOUD_OPENAI)
                            val health = withTimeout(15_000L) { cloudProvider.testConnection(profile) }
                            val dt = health.latencyMs.takeIf { it > 0L } ?: (System.currentTimeMillis() - t0)
                            if (health.ok) {
                                "OK (${dt}ms, model=${keyStore.apiModel}): ${health.message.trim().take(60)}"
                            } else {
                                "FAIL (${dt}ms): ${health.message}"
                            }
                        } catch (_: TimeoutCancellationException) {
                            "FAIL (${System.currentTimeMillis() - t0}ms): Timed out after 15s"
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (t: Throwable) {
                            "FAIL (${System.currentTimeMillis() - t0}ms): ${t.message ?: t.javaClass.simpleName}"
                        }
                    }
                }

                if (agentRunSeq != myRunId) return@launch
                val report = buildString {
                    appendLine("=== PrivaGPT Self-Diagnostics ===")
                    appendLine("1. Active Mode: ${keyStore.activeAiMode.title}")
                    appendLine("2. Accessibility Service: ${if (accReady) "CONNECTED (<5ms UI tree)" else "DISCONNECTED (Enable in Settings)"}")
                    appendLine("3. Shizuku Fallback: ${if (shizuku.userServiceBound) "BOUND uid=${shizuku.serviceUid}" else "Not bound"}")
                    appendLine("4. Local GGUF: ${localState.discoveredModels.size} found | ${localState.statusNote}")
                    appendLine("5. Files Store: $ragCount indexed documents")
                    if (isLocalOffline) {
                        appendLine("6. Cloud API: $apiStatus")
                    } else {
                        appendLine("6. Cloud API (${keyStore.apiBaseUrl.trim()}): $apiStatus")
                    }
                    append("Hardware Tier: ${profile.tier.displayName} (${profile.totalRamMb} MB RAM)")
                }
                updateAssistantEntry(assistantId, report)
            } catch (ce: CancellationException) {
                if (agentRunSeq == myRunId) {
                    updateAssistantEntry(assistantId, "Self-diagnostics cancelled.")
                }
                throw ce
            } finally {
                synchronized(runLock) {
                    if (agentRunSeq == myRunId) {
                        activePromptJob = null
                        _isAgentBusy.value = false
                    }
                }
            }
        }
    }

    private fun updateAssistantEntry(id: Long, text: String) {
        _chatEntries.update { list ->
            list.map { if (it.id == id) it.copy(text = text) else it }
        }
    }
}
