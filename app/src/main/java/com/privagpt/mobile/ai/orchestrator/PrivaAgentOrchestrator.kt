package com.privagpt.mobile.ai.orchestrator

import com.privagpt.mobile.ai.local.LocalChatContext
import com.privagpt.mobile.features.chat.AiAppLaunchOnly
import com.privagpt.mobile.features.chat.AiAppLauncher
import com.privagpt.mobile.features.memory.ChatMemoryContext
import com.privagpt.mobile.features.memory.ChatMemoryPolicy
import com.privagpt.mobile.core.privacy.PrivacyFirewall
import com.privagpt.mobile.core.privacy.toolRequiresExternalHandoff
import com.privagpt.mobile.ai.common.ModelRole
import com.privagpt.mobile.ai.provider.CloudOpenAiProvider
import com.privagpt.mobile.ai.provider.LocalGgufProvider

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.privagpt.mobile.ai.common.limitToolCalls
import com.privagpt.mobile.ai.common.AiStreamEvent
import com.privagpt.mobile.ai.common.ChatTurn
import com.privagpt.mobile.ai.common.ReplyLanguageCleaner
import com.privagpt.mobile.ai.common.ToolCallRequest
import com.privagpt.mobile.ui.theme.AppLocale
import com.privagpt.mobile.ai.provider.AiProvider
import com.privagpt.mobile.ai.provider.ProviderRequest
import com.privagpt.mobile.ai.provider.HybridRouteExplanation
import com.privagpt.mobile.ai.rag.HybridRagStore
import com.privagpt.mobile.core.hardware.HardwareProfile
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.core.perception.PrivacyRedactor
import com.privagpt.mobile.core.perception.PromptInjectionGuard
import com.privagpt.mobile.core.perception.ScreenContextBus
import com.privagpt.mobile.core.perception.ScreenSnapshot
import com.privagpt.mobile.core.safety.AgentExecutionMonitor
import com.privagpt.mobile.core.security.SecureKeyStore
import com.privagpt.mobile.data.db.AuditDao
import com.privagpt.mobile.data.db.AuditLogEntity
import com.privagpt.mobile.data.db.ToolEntity
import com.privagpt.mobile.data.db.ToolKind
import com.privagpt.mobile.domain.tools.CommandTriggerRegistry
import com.privagpt.mobile.domain.tools.InstalledAppRegistry
import com.privagpt.mobile.domain.tools.ShellSanitizer
import com.privagpt.mobile.domain.tools.ToolArgValidator
import com.privagpt.mobile.domain.tools.ToolRegistryRepository
import com.privagpt.mobile.features.assistanttrigger.AssistantPopupActivity
import com.privagpt.mobile.features.circlesearch.CircleToSearchOverlayService
import com.privagpt.mobile.features.directchat.WhatsAppAutomationManager
import com.privagpt.mobile.features.directchat.DirectChatEngine
import com.privagpt.mobile.features.livesub.LiveSubtitleService
import com.privagpt.mobile.features.screentranslate.ScreenTranslateOverlayService
import com.privagpt.mobile.features.taskplanner.DelayedOpenRequest
import com.privagpt.mobile.features.taskplanner.DelayedAppOpenScheduler
import com.privagpt.mobile.features.superhub.SuperToolActivity
import com.privagpt.mobile.features.superhub.SuperToolId
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import com.privagpt.mobile.service.overlay.FloatingAssistantOverlayService
import com.privagpt.mobile.shizuku.ShizukuExecutor
import com.privagpt.mobile.shizuku.ToolExecutionResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.Locale

sealed interface AgentLoopEvent {
    data class StepStarted(val step: Int, val status: String) : AgentLoopEvent
    data class StreamingDelta(val step: Int, val accumulatedText: String) : AgentLoopEvent
    data class ToolStarted(val step: Int, val call: ToolCallRequest) : AgentLoopEvent
    data class ToolCompleted(val step: Int, val call: ToolCallRequest, val result: ToolExecutionResult) : AgentLoopEvent
    data class ConfirmationRequired(val step: Int, val text: String, val calls: List<ToolCallRequest>) : AgentLoopEvent
    data class Finished(val fullText: String) : AgentLoopEvent
    data class Error(val message: String) : AgentLoopEvent
}

/**
 * Central Pluggable-Provider Orchestrator combining Hardware Profiling, Hybrid Offline RAG,
 * Runtime App Registry, Prompt-Injection Guard, Per-Step Timeout & Verification,
 * Privacy-Redacted Screen Snapshots, Native Accessibility Macros, and Shizuku Execution.
 */
class PrivaAgentOrchestrator(
    private val context: Context,
    private val keyStore: SecureKeyStore,
    private val toolRepository: ToolRegistryRepository,
    private val ragStore: HybridRagStore,
    private val providers: Map<PreferredAiMode, AiProvider>,
    private val installedAppRegistry: InstalledAppRegistry,
    private val shizukuExecutor: ShizukuExecutor,
    private val auditDao: AuditDao
) {

    fun activeProvider(modeOverride: PreferredAiMode? = null): AiProvider {
        val mode = modeOverride ?: keyStore.activeAiMode
        return providers[mode] ?: providers.values.first()
    }

    fun supportsRoleVision(profile: HardwareProfile): Boolean {
        val provider = activeProvider(PreferredAiMode.CLOUD_OPENAI)
        return (provider as? CloudOpenAiProvider)?.supportsAssignedVision()
            ?: provider.capabilities(profile).supportsVision
    }

    fun runPrompt(
        userPrompt: String,
        profile: HardwareProfile,
        screenSnapshot: ScreenSnapshot? = null,
        includeRag: Boolean = true,
        includeTools: Boolean = true,
        history: List<ChatTurn> = emptyList(),
        screenshotFile: File? = null,
        modeOverride: PreferredAiMode? = null,
        resetContextBeforeRun: Boolean = keyStore.statelessFreshContext,
        modelRole: ModelRole? = null,
        expectedCloudBaseUrl: String? = null,
        expectedCloudModel: String? = null,
        preserveExplicitHistory: Boolean = false,
        onBackendSelected: ((PreferredAiMode) -> Unit)? = null,
        onHybridRouteDecided: ((HybridRouteExplanation) -> Unit)? = null,
        requiredHybridBackend: PreferredAiMode? = null,
        chatMemory: ChatMemoryContext? = null,
        rollingContext: LocalChatContext? = null,
    ): Flow<AiStreamEvent> = flow {
        val requestedMode = modeOverride ?: keyStore.activeAiMode
        val assignedLocalPath = modelRole?.let(keyStore::localModelForRole).orEmpty()
        val route = RequestRoutingEngine.resolve(requestedMode, modelRole, assignedLocalPath.isNotBlank())
        val activeMode = route.mode
        val localContextProvider = if (chatMemory != null || rollingContext != null) {
            // Fail closed before constructing a ProviderRequest carrying any local notes.
            val safe = ChatMemoryPolicy.eligible(
                optedIn = true,
                mode = activeMode,
                isAction = includeTools || ActionIntentClassifier.looksLikeActionRequest(userPrompt),
                hasExternalContext = includeRag || screenSnapshot != null || screenshotFile != null ||
                    modelRole != null || expectedCloudBaseUrl != null,
            ) && requiredHybridBackend != PreferredAiMode.CLOUD_OPENAI &&
                (rollingContext == null || activeMode == PreferredAiMode.LOCAL_GGUF)
            val local = providers[PreferredAiMode.LOCAL_GGUF] as? LocalGgufProvider
            if (!safe || local == null || keyStore.selectedLocalModelPath.isBlank()) {
                if (activeMode == PreferredAiMode.HYBRID_LOCAL_CLOUD) {
                    onHybridRouteDecided?.invoke(HybridRouteExplanation.BLOCKED_PRIVATE)
                }
                emit(AiStreamEvent.Error(AppLocale.pick(
                    "سياق المحادثة الخاص يحتاج نموذجًا محليًا ومسار محادثة نصية فقط. لم تُرسل البيانات للسحابة.",
                    "Private chat context requires a local model and plain-text chat. Nothing was sent to the cloud."
                )))
                return@flow
            }
            local
        } else null
        val provider = localContextProvider ?: activeProvider(activeMode)
        val isLocalPrimary = localContextProvider != null || route.isLocalPrimary

        val wantsRagNotes = RequestRoutingEngine.wantsRagNotes(includeRag, userPrompt)
        val ragContext = if (wantsRagNotes) {
            val hits = ragStore.query(userPrompt, topK = if (isLocalPrimary) 2 else 3)
            if (hits.isEmpty()) "" else hits.joinToString("\n---\n") { it.content }.let {
                if (isLocalPrimary) it.take(800) else it
            }
        } else {
            ""
        }

        // Skip sending heavy tool schemas to on-device local models on pure chat/writing prompts
        val rawTools = if (RequestRoutingEngine.wantsTools(isLocalPrimary, includeTools, userPrompt)) {
            toolRepository.getEnabledTools(profile = profile, enforceTierCap = isLocalPrimary)
        } else {
            emptyList()
        }
        val activeTools = if (isLocalPrimary && rawTools.isNotEmpty()) {
            RequestRoutingEngine.filterCompactToolsForLocal(rawTools, userPrompt, hasScreen = screenSnapshot != null)
        } else {
            filterToolsForMode(rawTools, isLocalOnly = isLocalPrimary)
        }

        val effectiveHistory = if (isLocalPrimary && resetContextBeforeRun && !preserveExplicitHistory) {
            emptyList()
        } else {
            history
        }

        val hasUntrustedScreen = screenSnapshot != null && !screenSnapshot.blockedApp && screenSnapshot.nodes.isNotEmpty()
        val systemPrompt = PromptAssemblyService.systemPrompt(
            hasTools = activeTools.isNotEmpty(),
            mode = if (localContextProvider != null) PreferredAiMode.LOCAL_GGUF else activeMode,
            hasUntrustedScreen = hasUntrustedScreen,
            userPrompt = userPrompt,
            appLanguageTag = AppLocale.currentTag(context)
        )
        val combinedContext = PromptAssemblyService.contextBlock(ragContext, screenSnapshot?.toCompactAgentPrompt())
        val privateContext = localContextProvider?.let {
            LocalChatContext(listOfNotNull(chatMemory?.section) + rollingContext?.sections.orEmpty())
        }

        val installedEnum = if (!isLocalPrimary && activeTools.any { it.name == "launch_app" }) {
            installedAppRegistry.getPrioritizedEnumForPrompt(userPrompt, maxEntries = 24)
        } else {
            emptyList()
        }
        val installedHintLine = ""

        val openAiToolsJson = if (activeTools.isNotEmpty()) {
            toolRepository.buildOpenAiToolsArray(activeTools, installedAppEnum = installedEnum)
        } else {
            null
        }
        val compactLocalToolsBlock = if (activeTools.isNotEmpty()) {
            toolRepository.buildCompactToolPromptBlock(activeTools, installedAppHint = installedHintLine)
        } else {
            ""
        }

        val allowedToolNames = activeTools.map { it.name }.toSet()
        if (localContextProvider != null) {
            onBackendSelected?.invoke(PreferredAiMode.LOCAL_GGUF)
            if (activeMode == PreferredAiMode.HYBRID_LOCAL_CLOUD) {
                onHybridRouteDecided?.invoke(HybridRouteExplanation.DEVICE_FOR_PRIVACY)
            }
        }
        val resolvedExpectedModel = expectedCloudModel
            ?: (modelRole?.let { keyStore.cloudModelForRole(it, expectedCloudBaseUrl ?: keyStore.apiBaseUrl) }
                ?.ifBlank { null }
                ?: keyStore.apiModel)
                .trim()
                .takeIf { expectedCloudBaseUrl != null && it.isNotBlank() }
        provider.streamGenerate(
            ProviderRequest(
                systemPrompt = systemPrompt,
                contextBlock = combinedContext,
                localChatContext = privateContext,
                userPrompt = userPrompt,
                history = effectiveHistory,
                tools = activeTools,
                openAiToolsJson = openAiToolsJson,
                compactLocalToolsBlock = compactLocalToolsBlock,
                screenSnapshot = screenSnapshot,
                imageFile = screenshotFile,
                profile = profile,
                resetContextBeforeRun = resetContextBeforeRun,
                modelRole = modelRole,
                localModelPathOverride = assignedLocalPath.takeIf(String::isNotBlank),
                expectedCloudBaseUrl = expectedCloudBaseUrl,
                expectedCloudModel = resolvedExpectedModel,
                onBackendSelected = onBackendSelected,
                onHybridRouteDecided = onHybridRouteDecided,
                requiredHybridBackend = requiredHybridBackend
            )
        ).collect { event -> event.limitToolCalls(allowedToolNames)?.let { emit(it) } }
    }.flowOn(Dispatchers.IO)

    /** Dedicated floating-screen button: honours tool policy without permitting shell fallback. */
    internal suspend fun scrollVerifiedAssistantWindow(down: Boolean, yieldedPopup: Boolean = false): ToolExecutionResult {
        val start = System.currentTimeMillis()
        val tool = toolRepository.findByName("scroll")
        val result = if (tool == null || !tool.enabled || tool.kind != ToolKind.BUILTIN) {
            false to "أداة التمرير غير متاحة."
        } else if (tool.requiresConfirmation) {
            false to "تتطلب أداة التمرير تأكيدًا منفصلًا. لم يُنفّذ أي إجراء."
        } else {
            val success = kotlinx.coroutines.withContext(Dispatchers.IO) {
                PrivaAccessibilityService.instance.value?.scrollAssistantForeground(
                    down, keyStore.customBlockedPackages, yieldedPopup
                ) == true
            }
            success to if (success) "تم تمرير النافذة الحالية." else "لا يمكن تمرير النافذة الحالية بأمان."
        }
        return ToolExecutionResult(result.first, "scroll", result.second, System.currentTimeMillis() - start)
            .also { logAudit("FLOATING_SCREEN_SCROLL", it) }
    }

    suspend fun executeValidatedToolCall(
        call: ToolCallRequest,
        bypassConfirmation: Boolean = false,
        modeTag: String = "AGENT"
    ): ToolExecutionResult {
        val start = System.currentTimeMillis()
        val registered = toolRepository.findByName(call.tool)
            ?: return ToolExecutionResult(
                success = false,
                toolName = call.tool,
                output = "Rejected unregistered tool '${call.tool}'. Register it in Tool Studio first.",
                latencyMs = System.currentTimeMillis() - start
            ).also { logAudit(modeTag, it) }

        if (!registered.enabled) {
            return ToolExecutionResult(
                success = false,
                toolName = call.tool,
                output = "Tool '${call.tool}' is disabled in Tool Studio.",
                latencyMs = System.currentTimeMillis() - start
            ).also { logAudit(modeTag, it) }
        }

        if ((registered.requiresConfirmation ||
                registered.kind == ToolKind.SHELL_TEMPLATE ||
                registered.kind == ToolKind.INTENT_URI) && !bypassConfirmation) {
            return ToolExecutionResult(
                success = false,
                toolName = call.tool,
                output = "CONFIRMATION_REQUIRED: '${call.tool}' requires explicit user approval.",
                latencyMs = System.currentTimeMillis() - start
            )
        }

        val paramSpecs = toolRepository.decodeParams(registered.paramSchemaJson)
        val normalizedArgs = ToolArgValidator.normalize(
            paramSpecs, ToolArgValidator.canonicalizeBuiltinArgs(registered.name.takeIf { registered.kind == ToolKind.BUILTIN }, call.args)
        ).getOrElse { err ->
            return ToolExecutionResult(
                success = false,
                toolName = call.tool,
                output = "Invalid tool arguments: ${err.message}",
                latencyMs = System.currentTimeMillis() - start
            ).also { logAudit(modeTag, it) }
        }

        if (toolRequiresExternalHandoff(registered.name, registered.kind) &&
            PrivacyFirewall.deny("agent_external_handoff")
        ) {
            return ToolExecutionResult(false, call.tool, AppLocale.pick(
                "الوضع المحلي فقط يمنع تمرير هذا الطلب لخارج بريفا.",
                "Local-only mode blocks sending this request outside PrivaGPT."
            ), System.currentTimeMillis() - start).also { logAudit(modeTag, it) }
        }
        val res = when (registered.kind) {
            ToolKind.BUILTIN -> executeBuiltinIntentOrMacro(registered.name, normalizedArgs)
                ?: shizukuExecutor.executeBuiltInTool(registered.name, normalizedArgs)
            ToolKind.SHELL_TEMPLATE -> shizukuExecutor.executeCustomShellTemplate(
                toolName = registered.name,
                template = registered.commandTemplate,
                args = normalizedArgs
            )
            ToolKind.INTENT_URI -> executeIntentTemplate(registered.name, registered.commandTemplate, normalizedArgs)
            else -> ToolExecutionResult(false, call.tool, "Unsupported tool kind: ${registered.kind}", 0)
        }

        logAudit(modeTag, res)
        return res
    }

    fun runAutonomousAgent(
        userPrompt: String,
        profile: HardwareProfile,
        initialSnapshot: ScreenSnapshot? = null,
        captureLiveScreen: Boolean = true,
        includeRag: Boolean = true,
        includeTools: Boolean = true,
        history: List<ChatTurn> = emptyList(),
        autoExecuteSafeTools: Boolean = keyStore.autoExecuteSafeTools,
        maxSteps: Int = keyStore.agentMaxSteps,
        screenshotFile: File? = null,
        modeTag: String = keyStore.activeAiMode.name,
        modeOverride: PreferredAiMode? = null
    ): Flow<AgentLoopEvent> = flow {
        // A consumer app is never a destination for an assistant prompt or a multi-step handoff.
        AiAppLaunchOnly.parse(userPrompt)?.let { command ->
            val result = if (command == AiAppLaunchOnly.Command.NoHandoff) {
                AiAppLauncher.reply(context, command)
            } else AppLocale.pick(
                "لفتح التطبيق دون نقل النص، استخدم أمر الفتح في المحادثة أو المساعد العائم.",
                "Use the open command in Chat or the floating assistant to launch the app without transferring text."
            )
            emit(AgentLoopEvent.Finished(result))
            return@flow
        }
        val stepHistory = mutableListOf<String>()
        var completedActionCount = 0
        val stepCap = maxSteps.coerceIn(1, MAX_AGENT_ACTIONS)
        val route = modeOverride ?: keyStore.activeAiMode
        val provider = activeProvider(route)
        val caps = provider.capabilities(profile)
        val stepTimeoutMs = if (route == PreferredAiMode.LOCAL_GGUF) 120_000L else 45_000L

        // Start visible Acting Indicator + 1-tap Emergency Stop monitor
        AgentExecutionMonitor.startRun(
            maxSteps = stepCap,
            statusText = "Starting agent...",
            providerLabel = provider.displayName,
            isRemoteCloud = caps.isRemoteCloud
        )

        try {
            // Fast deterministic pre-router for unambiguous commands (<15ms, zero LLM wait)
            if (includeTools && screenshotFile == null && !captureLiveScreen && initialSnapshot == null) {
                val fastCall = ActionIntentClassifier.tryFastDeterministicRoute(
                    prompt = userPrompt,
                    customRules = CommandTriggerRegistry.currentRules(context)
                )
                if (fastCall != null) {
                    val reg = toolRepository.findByName(fastCall.tool)
                    if (canFastRouteTool(reg)) {
                        if (!canAutoExecuteTool(autoExecuteSafeTools = autoExecuteSafeTools, blockedByInjectionGuard = false, registered = reg)) {
                            emit(
                                AgentLoopEvent.ConfirmationRequired(
                                    step = 1,
                                    text = "Confirm sensitive action before PrivaGPT runs it:",
                                    calls = listOf(fastCall)
                                )
                            )
                            return@flow
                        }
                        emit(AgentLoopEvent.StepStarted(1, "Executing ${fastCall.tool}..."))
                        AgentExecutionMonitor.updateStep(1, "Running ${fastCall.tool}...")
                        emit(AgentLoopEvent.ToolStarted(1, fastCall))
                        val fastRes = executeValidatedToolCall(
                            call = fastCall,
                            bypassConfirmation = false,
                            modeTag = "${modeTag}_FAST"
                        )
                        emit(AgentLoopEvent.ToolCompleted(1, fastCall, fastRes))
                        if (fastCall.tool in INSTANT_TERMINAL_TOOLS) {
                            val mark = if (fastRes.success) "✅" else "⚠️"
                            emit(AgentLoopEvent.Finished("$mark [${fastCall.tool} • ${fastRes.latencyMs}ms]\n${fastRes.output}"))
                            return@flow
                        }
                        if (fastRes.success) {
                            completedActionCount = 1
                            stepHistory.add(formatStepHistory(fastCall, fastRes))
                            delay(settleDelayMs(fastCall.tool))
                        }
                    }
                }
            }

            val freshCtx = keyStore.statelessFreshContext

            for (step in (completedActionCount + 1)..stepCap) {
                val screenNeeded = captureLiveScreen || (step == 1 && initialSnapshot != null)
                val currentSnapshot = when {
                    captureLiveScreen -> captureLiveSnapshot()
                    step == 1 -> AgentScreenSafety.fresh(initialSnapshot, System.currentTimeMillis(), keyStore.customBlockedPackages)
                    else -> null
                }
                if (screenNeeded && currentSnapshot == null) {
                    emit(AgentLoopEvent.Error(AppLocale.pick(
                        "توقفت لأنني لم أتمكن من التحقق من محتوى الشاشة الحالية. لم أستخدم لقطة قديمة.",
                        "Stopped because the current screen could not be verified. No old snapshot was used."
                    )))
                    return@flow
                }
                if (currentSnapshot != null && route !in setOf(PreferredAiMode.LOCAL_GGUF, PreferredAiMode.HYBRID_LOCAL_CLOUD)) {
                    emit(AgentLoopEvent.Error(AppLocale.pick(
                        "أوامر الشاشة تحتاج نموذجًا محليًا. لم أرسل سياق الشاشة خارج الجهاز.",
                        "Screen actions require a local model. No screen context left this device."
                    )))
                    return@flow
                }
                val stepLabel = if (stepHistory.isEmpty()) "Thinking..." else "Step $step/$stepCap: Observing screen..."
                emit(AgentLoopEvent.StepStarted(step, stepLabel))
                AgentExecutionMonitor.updateStep(step, stepLabel, currentSnapshot?.pkg.orEmpty())

                val injectionScan = PromptInjectionGuard.scanSnapshot(currentSnapshot)

                val promptForStep = PromptAssemblyService.stepPrompt(userPrompt, stepHistory)

                val deltaSb = StringBuilder()
                var completedText = ""
                var detectedCalls: List<ToolCallRequest> = emptyList()
                var streamError: String? = null

                try {
                    withTimeout(stepTimeoutMs) {
                        runPrompt(
                            userPrompt = promptForStep,
                            profile = profile,
                            screenSnapshot = currentSnapshot,
                            includeRag = includeRag && step == 1,
                            includeTools = includeTools,
                            history = if (step == 1 && !freshCtx) history else emptyList(),
                            screenshotFile = if (step == 1) screenshotFile else null,
                            resetContextBeforeRun = freshCtx || step > 1,
                            modeOverride = route,
                            modelRole = if (step == 1 && screenshotFile != null) ModelRole.VISION else ModelRole.TOOL_PLANNING
                        ).collect { ev ->
                            when (ev) {
                                is AiStreamEvent.Token -> {
                                    deltaSb.append(ev.delta)
                                    emit(AgentLoopEvent.StreamingDelta(step, deltaSb.toString()))
                                }
                                is AiStreamEvent.ToolCallsDetected -> {
                                    detectedCalls = ev.calls
                                }
                                is AiStreamEvent.Completed -> {
                                    completedText = ev.fullText.ifBlank { deltaSb.toString() }
                                    if (ev.toolCalls.isNotEmpty()) detectedCalls = ev.toolCalls
                                }
                                is AiStreamEvent.Error -> {
                                    streamError = ev.message
                                }
                            }
                        }
                    }
                } catch (_: TimeoutCancellationException) {
                    provider.cancel()
                    emit(AgentLoopEvent.Error("Step $step timed out after ${stepTimeoutMs / 1000}s. Aborted safely."))
                    return@flow
                }

                val errMsg = streamError
                if (errMsg != null) {
                    emit(AgentLoopEvent.Error(errMsg))
                    return@flow
                }

                if (detectedCalls.isEmpty()) {
                    val summaryPrefix = if (stepHistory.isNotEmpty()) {
                        stepHistory.joinToString("\n") { "• $it" } + "\n\n"
                    } else {
                        ""
                    }
                    emit(AgentLoopEvent.Finished(summaryPrefix + completedText.ifBlank { "(Completed)" }))
                    return@flow
                }

                // An assistant provider may not opt itself into reading a new private screen.
                if (detectedCalls.any { isScreenReadingTool(it.tool) } &&
                    (!captureLiveScreen || currentSnapshot == null || route != PreferredAiMode.LOCAL_GGUF)
                ) {
                    emit(AgentLoopEvent.Error(AppLocale.pick(
                        "قراءة الشاشة من الأدوات تحتاج تشغيل التقاط الشاشة واختيار الوضع المحلي.",
                        "Tool-based screen reading requires screen capture and explicit local mode."
                    )))
                    return@flow
                }
                val nextCall = detectedCalls.first()
                val registered = toolRepository.findByName(nextCall.tool)
                val blockedByInjectionGuard = injectionScan.suspicious
                if (blockedByInjectionGuard) PrivacyFirewall.guard("prompt_guard", 1)
                val canAutoExecute = canAutoExecuteTool(
                    autoExecuteSafeTools = autoExecuteSafeTools,
                    blockedByInjectionGuard = blockedByInjectionGuard,
                    registered = registered
                )

                if (!canAutoExecute) {
                    val reason = if (blockedByInjectionGuard) {
                        "Prompt-Injection Guard paused '${nextCall.tool}' because suspicious directive text appeared on screen (${injectionScan.matchedSignals.joinToString()}). Review before approving:"
                    } else {
                        completedText.ifBlank { "Tool execution requires your confirmation:" }
                    }
                    emit(
                        AgentLoopEvent.ConfirmationRequired(
                            step = step,
                            text = reason,
                            calls = detectedCalls
                        )
                    )
                    return@flow
                }

                AgentExecutionMonitor.updateStep(step, "Step $step/$stepCap: ${nextCall.tool}", currentSnapshot?.pkg.orEmpty())
                emit(AgentLoopEvent.ToolStarted(step, nextCall))
                val execResult = executeValidatedToolCall(
                    call = nextCall,
                    bypassConfirmation = false,
                    modeTag = modeTag
                )
                emit(AgentLoopEvent.ToolCompleted(step, nextCall, execResult))
                stepHistory.add(formatStepHistory(nextCall, execResult))

                if (!execResult.success && step >= stepCap) {
                    emit(AgentLoopEvent.Finished("Stopped after error: ${execResult.output}"))
                    return@flow
                }

                delay(settleDelayMs(nextCall.tool))
            }

            emit(
                AgentLoopEvent.Finished(
                    "Completed automation steps ($stepCap):\n" + stepHistory.joinToString("\n") { "• $it" }
                )
            )
        } catch (ce: CancellationException) {
            provider.cancel()
            withContext(NonCancellable) {
                logAudit(
                    modeTag,
                    ToolExecutionResult(false, "agent_stop", "Aborted by user / Emergency Stop", 0L)
                )
            }
            throw ce
        } finally {
            AgentExecutionMonitor.finishRun()
        }
    }.flowOn(Dispatchers.IO)

    /** Live agent inputs must be from verified current Accessibility windows. */
    private fun captureLiveSnapshot(): ScreenSnapshot? {
        val blocked = keyStore.customBlockedPackages
        val snapshot = PrivaAccessibilityService.instance.value?.captureSnapshot(
            redactSensitive = true,
            customBlockedPackages = blocked,
            excludeOwnApp = true,
            requireVerifiedWindows = true
        )
        val current = AgentScreenSafety.fresh(snapshot, System.currentTimeMillis(), blocked)
        PrivacyFirewall.guard("screen_redacted", snapshot?.redactedCount ?: 0)
        if (current == null) PrivacyFirewall.guard("screen_unavailable", 1)
        return current
    }

    private fun formatStepHistory(call: ToolCallRequest, result: ToolExecutionResult): String =
        formatStepHistoryEntry(call, result)

    private fun settleDelayMs(toolName: String): Long = when (toolName) {
        "launch_app", "whatsapp_message", "browser_search", "youtube_search", "open_url" -> 650L
        else -> 350L
    }

    private suspend fun executeBuiltinIntentOrMacro(toolName: String, args: Map<String, String>): ToolExecutionResult? {
        val start = System.currentTimeMillis()
        return when (toolName.lowercase(Locale.ROOT)) {
            "browser_search" -> {
                val query = args["query"].orEmpty().trim()
                if (query.isBlank()) {
                    ToolExecutionResult(false, toolName, "Missing search query", 0)
                } else {
                    val searchUri = Uri.parse("https://www.google.com/search?q=${Uri.encode(query)}")
                    launchUriWithBrowserPreference(toolName, searchUri, start, "Opened browser search for '$query'")
                }
            }
            "youtube_search" -> {
                val query = args["query"].orEmpty().trim()
                if (query.isBlank()) {
                    ToolExecutionResult(false, toolName, "Missing YouTube search query", 0)
                } else {
                    executeYouTubeSearch(toolName, query, start)
                }
            }
            "open_url" -> {
                val raw = args["url"].orEmpty().trim()
                if (raw.isBlank()) {
                    ToolExecutionResult(false, toolName, "Missing URL", 0)
                } else {
                    val normalized = if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) raw else "https://$raw"
                    launchUriWithBrowserPreference(toolName, Uri.parse(normalized), start, "Opened URL: $normalized")
                }
            }
            "whatsapp_message" -> {
                val target = args["target"].orEmpty().trim()
                val msg = args["message"].orEmpty().trim()
                executeWhatsAppMacro(toolName, target, msg, start)
            }
            "launch_app" -> {
                val target = (args["packageName"] ?: args["app"]).orEmpty().trim()
                executeSmartLaunchApp(toolName, target, start)
            }
            "wait" -> {
                val ms = (args["ms"]?.toLongOrNull() ?: 1000L).coerceIn(200L, 5000L)
                delay(ms)
                ToolExecutionResult(true, toolName, "Waited ${ms}ms", System.currentTimeMillis() - start)
            }
            "read_screen" -> {
                val snap = captureLiveSnapshot()
                if (snap == null) {
                    ToolExecutionResult(false, toolName, "Could not read screen (enable Accessibility Service).", System.currentTimeMillis() - start)
                } else {
                    ScreenContextBus.publish(snap)
                    ToolExecutionResult(
                        true,
                        toolName,
                        snap.toPlainReadableText().take(480).ifBlank { "Screen ${snap.pkg} (${snap.nodes.size} nodes)" },
                        System.currentTimeMillis() - start
                    )
                }
            }
            else -> null
        }
    }

    private fun executeYouTubeSearch(toolName: String, query: String, start: Long): ToolExecutionResult {
        val ytAppIntent = Intent(Intent.ACTION_SEARCH).apply {
            setPackage("com.google.android.youtube")
            putExtra("query", query)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val canOpenApp = ytAppIntent.resolveActivity(context.packageManager) != null
        if (canOpenApp) {
            blockedExternalHandoff(toolName, start)?.let { return it }
            runCatching {
                context.startActivity(ytAppIntent)
                return ToolExecutionResult(true, toolName, "Searched YouTube app for '$query'", System.currentTimeMillis() - start)
            }
        }
        val webUri = Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(query)}")
        return launchUriWithBrowserPreference(toolName, webUri, start, "Opened YouTube search for '$query'")
    }

    fun handleDelayedOpenPrompt(prompt: String): String? {
        val request = DelayedOpenRequest.parse(prompt)
        if (request == null) {
            if (!DelayedOpenRequest.looksLikeDelayedOpen(prompt)) return null
            return AppLocale.pick(
                "لم يُنفّذ أي إجراء ولم يُجدول. لجدولة إشعار بفتح تطبيق، اكتب: افتح تيليجرام بعد ٥ دقائق. لا تدعم هذه الأداة جدولة إرسال الرسائل.",
                "Nothing ran or was scheduled. To schedule an app-opening notification, try: open Telegram after 5 minutes. Scheduled message sending is not supported here."
            )
        }
        val lookup = installedAppRegistry.resolveLaunchTarget(request.appName)
        val pkg = lookup.packageName ?: return AppLocale.pick(
            "تعذّر تحديد التطبيق المقصود بشكل موثوق. اكتب الاسم الكامل. لم تتم الجدولة.",
            "Couldn't identify one installed app. Use its full name. Nothing was scheduled."
        )
        val label = installedAppRegistry.getInstalledApps().firstOrNull { it.packageName == pkg }?.label ?: pkg
        return when (val result = DelayedAppOpenScheduler.schedule(context, pkg, label, request.delayMs)) {
            is DelayedAppOpenScheduler.Result.Scheduled -> {
                val whenDue = java.text.DateFormat.getDateTimeInstance().format(java.util.Date(result.dueAtMs))
                if (result.exact) AppLocale.pick(
                    "جُدول إشعار لفتح $label في $whenDue. اضغط على الإشعار عند ظهوره؛ لن يُفتح التطبيق تلقائيًا.",
                    "Scheduled a notification for $label at $whenDue. Tap it then; the app will not open automatically."
                ) else AppLocale.pick(
                    "جُدول إشعار لفتح $label في موعد تقريبي: $whenDue. قد يتأخر الإشعار. فعّل المنبّهات الدقيقة من مخطط المهام إذا أردت موعدًا أدق.",
                    "Scheduled an approximate notification for $label at $whenDue. It can be delayed; enable exact alarms in Task Planner if timing matters."
                )
            }
            DelayedAppOpenScheduler.Result.Failed.NOTIFICATIONS_OFF -> AppLocale.pick(
                "لم تتم الجدولة. فعّل إشعارات PrivaGPT من مخطط المهام وحاول مجددًا.",
                "Nothing scheduled. Enable PrivaGPT notifications from Task Planner and try again."
            )
            else -> AppLocale.pick("أندرويد لم يقبل الموعد. راجع التطبيق والمواعيد في مخطط المهام.", "Android did not accept the reminder. Check the app and existing reminders in Task Planner.")
        }
    }

    private suspend fun executeSmartLaunchApp(toolName: String, rawTarget: String, start: Long): ToolExecutionResult {
        if (rawTarget.isBlank()) {
            return ToolExecutionResult(false, toolName, "Missing app name or packageName", 0)
        }
        val lower = rawTarget.trim().lowercase(Locale.ROOT)
        val isArabicTarget = ReplyLanguageCleaner.detectPromptLanguage(rawTarget, AppLocale.currentTag(context)) == "ar" ||
            AppLocale.currentTag(context) == "ar"
        if (lower.startsWith("assistant:")) {
            fun openOverlaySettingsResult(labelAr: String, labelEn: String): ToolExecutionResult {
                runCatching {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:${context.packageName}")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                }
                val msg = if (isArabicTarget) {
                    "يتطلب «$labelAr» تفعيل صلاحية الظهور فوق التطبيقات الأخرى أولاً."
                } else {
                    "$labelEn requires 'Display over other apps' permission first."
                }
                return ToolExecutionResult(false, toolName, msg, System.currentTimeMillis() - start)
            }
            return when (lower) {
                CommandTriggerRegistry.TASK_ASSISTANT_POPUP -> runCatching {
                    context.startActivity(Intent(context, AssistantPopupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    val msg = if (isArabicTarget) "تم فتح المساعد الصوتي المنبثق." else "Opened Assistant Voice Popup."
                    ToolExecutionResult(true, toolName, msg, System.currentTimeMillis() - start)
                }.getOrElse {
                    ToolExecutionResult(false, toolName, "Failed to open Assistant Popup: ${it.message}", System.currentTimeMillis() - start)
                }
                CommandTriggerRegistry.TASK_CIRCLE_BUBBLE, CommandTriggerRegistry.TASK_CIRCLE_LASSO -> {
                    if (!Settings.canDrawOverlays(context)) {
                        openOverlaySettingsResult("دائرة البحث", "Circle to Search")
                    } else runCatching {
                        CircleToSearchOverlayService.start(context)
                        val msg = if (isArabicTarget) "تم تفعيل دائرة البحث العائمة." else "Started Circle to Search overlay."
                        ToolExecutionResult(true, toolName, msg, System.currentTimeMillis() - start)
                    }.getOrElse {
                        ToolExecutionResult(false, toolName, "Failed to start Circle to Search: ${it.message}", System.currentTimeMillis() - start)
                    }
                }
                CommandTriggerRegistry.TASK_FLOATING_BUBBLE -> {
                    if (!Settings.canDrawOverlays(context)) {
                        openOverlaySettingsResult("النافذة العائمة", "Floating Bubble")
                    } else runCatching {
                        FloatingAssistantOverlayService.start(context)
                        val msg = if (isArabicTarget) "تم تشغيل النافذة العائمة السريعة." else "Started Floating Assistant Bubble."
                        ToolExecutionResult(true, toolName, msg, System.currentTimeMillis() - start)
                    }.getOrElse {
                        ToolExecutionResult(false, toolName, "Failed to start Floating Bubble: ${it.message}", System.currentTimeMillis() - start)
                    }
                }
                CommandTriggerRegistry.TASK_SCREEN_TRANSLATE -> {
                    if (!Settings.canDrawOverlays(context)) {
                        openOverlaySettingsResult("ترجمة الشاشة", "Floating Screen Translate")
                    } else runCatching {
                        ScreenTranslateOverlayService.start(context)
                        val msg = if (isArabicTarget) "تم تشغيل مترجم الشاشة العائم." else "Started Floating Screen Translate."
                        ToolExecutionResult(true, toolName, msg, System.currentTimeMillis() - start)
                    }.getOrElse {
                        ToolExecutionResult(false, toolName, "Failed to start Screen Translate: ${it.message}", System.currentTimeMillis() - start)
                    }
                }
                CommandTriggerRegistry.TASK_LIVE_SUBTITLES -> {
                    if (!Settings.canDrawOverlays(context)) {
                        openOverlaySettingsResult("الترجمة الحية", "Live Subtitles")
                    } else runCatching {
                        val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                        if (hasMic) {
                            LiveSubtitleService.startMicMode(context)
                        } else {
                            LiveSubtitleService.startDemoMode(context)
                        }
                        val msg = if (isArabicTarget) {
                            if (hasMic) "تم تشغيل الترجمة الحية." else "تم تشغيل الترجمة الحية (وضع تجريبي حتى منح صلاحية الميكروفون)."
                        } else {
                            if (hasMic) "Started Live Subtitles." else "Started Live Subtitles (demo mode until mic permission granted)."
                        }
                        ToolExecutionResult(true, toolName, msg, System.currentTimeMillis() - start)
                    }.getOrElse {
                        ToolExecutionResult(false, toolName, "Failed to start Live Subtitles: ${it.message}", System.currentTimeMillis() - start)
                    }
                }
                else -> ToolExecutionResult(false, toolName, "Unknown assistant target: $rawTarget", System.currentTimeMillis() - start)
            }
        }
        if (lower.startsWith("tool:")) {
            val toolId = SuperToolId.fromId(lower.removePrefix("tool:"))
            return if (toolId != null) {
                runCatching {
                    SuperToolActivity.launch(context, toolId)
                    val msg = if (isArabicTarget) "تم فتح الأداة: ${toolId.titleAr}" else "Opened tool: ${toolId.titleEn}"
                    ToolExecutionResult(true, toolName, msg, System.currentTimeMillis() - start)
                }.getOrElse {
                    ToolExecutionResult(false, toolName, "Failed to open tool '${toolId.id}': ${it.message}", System.currentTimeMillis() - start)
                }
            } else {
                ToolExecutionResult(false, toolName, "Unknown tool target: $rawTarget", System.currentTimeMillis() - start)
            }
        }
        val settingsAction = when (lower) {
            "settings:wifi" -> Settings.ACTION_WIFI_SETTINGS to "Wi-Fi Settings"
            "settings:bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS to "Bluetooth Settings"
            "settings:battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS to "Battery Settings"
            "settings:sound" -> Settings.ACTION_SOUND_SETTINGS to "Sound Settings"
            "settings:display" -> Settings.ACTION_DISPLAY_SETTINGS to "Display Settings"
            else -> null
        }
        if (settingsAction != null) {
            return runCatching {
                context.startActivity(Intent(settingsAction.first).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                ToolExecutionResult(true, toolName, "Opened ${settingsAction.second}", System.currentTimeMillis() - start)
            }.getOrElse {
                ToolExecutionResult(false, toolName, "Failed to open ${settingsAction.second}: ${it.message}", System.currentTimeMillis() - start)
            }
        }
        if (lower in setOf("settings", "android settings", "الاعدادات", "الإعدادات", "اعدادات", "الضبط")) {
            return runCatching {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                ToolExecutionResult(true, toolName, "Opened Android Settings", System.currentTimeMillis() - start)
            }.getOrElse {
                ToolExecutionResult(false, toolName, "Failed to open Settings: ${it.message}", System.currentTimeMillis() - start)
            }
        }
        if (lower in setOf("browser", "المتصفح", "متصفح", "chrome", "كروم", "internet")) {
            val resolvedBrowser = findInstalledBrowserPackage()
            if (resolvedBrowser != null && launchPackageViaAndroidIntent(resolvedBrowser)) {
                return ToolExecutionResult(true, toolName, "Opened browser ($resolvedBrowser)", System.currentTimeMillis() - start)
            }
            return launchUriWithBrowserPreference(toolName, Uri.parse("https://www.google.com"), start, "Opened browser")
        }

        val lookup = installedAppRegistry.resolveLaunchTarget(rawTarget)
        val resolvedPkg = lookup.packageName
        if (resolvedPkg != null) {
            if (launchPackageViaAndroidIntent(resolvedPkg)) {
                val msg = if (isArabicTarget) "تم فتح التطبيق: $resolvedPkg" else "Launched $resolvedPkg"
                return ToolExecutionResult(true, toolName, msg, System.currentTimeMillis() - start)
            }
            val shizukuRes = shizukuExecutor.executeBuiltInTool(toolName, mapOf("packageName" to resolvedPkg))
            if (shizukuRes.success) return shizukuRes
        }

        val suggestions = lookup.suggestions.joinToString(if (isArabicTarget) "، " else ", ") { it.label }
        val errMsg = if (suggestions.isNotBlank()) {
            if (isArabicTarget) "تعذّر تحديد التطبيق المقصود بـ «$rawTarget». جرّب الاسم الكامل: $suggestions. لم أفتح أي تطبيق."
            else "No unambiguous match for '$rawTarget'. Try the full name: $suggestions. No app was opened."
        } else if (isArabicTarget) {
            "تعذّر العثور على تطبيق قريب من «$rawTarget» أو تشغيله على هذا الجهاز."
        } else {
            "App '$rawTarget' was not found or cannot be launched on this device."
        }
        return ToolExecutionResult(
            false,
            toolName,
            errMsg,
            System.currentTimeMillis() - start
        )
    }

    private suspend fun executeWhatsAppMacro(
        toolName: String,
        target: String,
        msg: String,
        start: Long
    ): ToolExecutionResult {
        fun failure(message: String) = ToolExecutionResult(false, toolName, message, System.currentTimeMillis() - start)
        if (target.isBlank() || msg.isBlank()) return failure("A recipient and message are required. Nothing was sent.")
        val waPkg = WhatsAppAutomationManager.resolveInstalledWhatsAppPackage(context)
            ?: return failure("WhatsApp is not installed. Nothing was sent.")
        val hit = if (target.none(Char::isLetter)) {
            WhatsAppAutomationManager.resolveBestContactOrPhone(context, target)
        } else {
            WhatsAppAutomationManager.searchContacts(context, target, limit = 20)
                .filter { it.displayName.trim().equals(target.trim(), ignoreCase = true) }
                .distinctBy { it.normalizedDigits }.singleOrNull()
        } ?: return failure("No unique exact WhatsApp contact. Use the phone number or the exact saved name. Nothing was sent.")
        blockedExternalHandoff(toolName, start)?.let { return it }
        val opened = runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DirectChatEngine.buildWhatsAppUrl(hit.normalizedDigits, msg))).apply {
                setPackage(waPkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }.isSuccess
        if (!opened) return failure("Could not open a WhatsApp draft. Nothing was sent.")
        return ToolExecutionResult(true, toolName, AppLocale.pick(
            "فتحت واتساب لتجهيز المسودة لـ ${hit.displayName}. راجع الاسم والنص واضغط إرسال. لم تُرسل الرسالة.",
            "Opened WhatsApp for a draft to ${hit.displayName}. Verify the recipient and text, then tap Send. Nothing was sent."
        ), System.currentTimeMillis() - start)
    }

    private suspend fun waitForForegroundPackage(
        a11y: PrivaAccessibilityService,
        expectedPkg: String,
        timeoutMs: Long
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (a11y.getForegroundPackage(excludeOwnApp = true) == expectedPkg) return
            delay(150L)
        }
    }

    private fun resolvePhoneNumber(target: String): String? {
        val cleanDigits = target.filter { it.isDigit() || it == '+' }
        if (cleanDigits.count { it.isDigit() } >= 8 && target.none { it.isLetter() }) {
            return normalizePhoneForWhatsApp(cleanDigits)
        }
        val hasContactsPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasContactsPerm) return null

        return runCatching {
            val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            context.contentResolver.query(
                uri,
                projection,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$target%"),
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val numberIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    if (numberIdx >= 0) {
                        val rawNum = cursor.getString(numberIdx).orEmpty()
                        return@runCatching normalizePhoneForWhatsApp(rawNum)
                    }
                }
                null
            }
        }.getOrNull()
    }

    private fun normalizePhoneForWhatsApp(raw: String): String? {
        var digits = raw.filter { it.isDigit() || it == '+' }.removePrefix("+")
        if (digits.startsWith("00")) digits = digits.drop(2)
        if (digits.startsWith("01") && digits.length == 11) {
            digits = "2$digits"
        }
        return digits.takeIf { it.length >= 8 }
    }

    private fun findInstalledBrowserPackage(): String? {
        val candidates = listOf(
            "com.android.chrome",
            "com.sec.android.app.sbrowser.beta",
            "com.sec.android.app.sbrowser",
            "com.honor.browser",
            "org.mozilla.firefox"
        )
        return candidates.firstOrNull { isPackageInstalled(it) }
    }

    private fun isPackageInstalled(pkg: String): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(pkg, 0)
        }
        true
    }.getOrDefault(false)

    private fun launchPackageViaAndroidIntent(pkg: String): Boolean = runCatching {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return@runCatching false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        context.startActivity(launchIntent)
        true
    }.getOrDefault(false)

    private fun blockedExternalHandoff(toolName: String, start: Long): ToolExecutionResult? {
        if (!PrivacyFirewall.deny("agent_external_handoff")) return null
        return ToolExecutionResult(false, toolName, AppLocale.pick(
            "الوضع المحلي فقط يمنع تمرير هذا الطلب لخارج بريفا.",
            "Local-only mode blocks sending this request outside PrivaGPT."
        ), System.currentTimeMillis() - start)
    }

    private fun launchUriWithBrowserPreference(
        toolName: String,
        uri: Uri,
        start: Long,
        successMsg: String
    ): ToolExecutionResult {
        blockedExternalHandoff(toolName, start)?.let { return it }
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ToolExecutionResult(true, toolName, successMsg, System.currentTimeMillis() - start)
        }.getOrElse { err ->
            ToolExecutionResult(false, toolName, "Failed to open $uri: ${err.message}", System.currentTimeMillis() - start)
        }
    }

    private fun executeIntentTemplate(
        toolName: String,
        template: String,
        args: Map<String, String>
    ): ToolExecutionResult {
        val start = System.currentTimeMillis()
        val uriStr = ShellSanitizer.renderSafeUri(template, args)
            .getOrElse {
                return ToolExecutionResult(false, toolName, "URI error: ${it.message}", 0)
            }
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriStr)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ToolExecutionResult(true, toolName, "Opened Intent URI: $uriStr", System.currentTimeMillis() - start)
        }.getOrElse { err ->
            ToolExecutionResult(false, toolName, "Intent launch failed: ${err.message}", System.currentTimeMillis() - start)
        }
    }

    private suspend fun logAudit(mode: String, res: ToolExecutionResult) {
        val fgPkg = runCatching {
            PrivaAccessibilityService.instance.value?.getForegroundPackage(excludeOwnApp = true)
        }.getOrNull().orEmpty()
        val appPrefix = if (fgPkg.isNotBlank()) "[app=$fgPkg] " else ""
        val redactedDetail = PrivacyRedactor.redactText(appPrefix + res.output).first.orEmpty().take(260)
        runCatching {
            auditDao.appendBounded(
                AuditLogEntity(
                    mode = mode,
                    actionName = res.toolName,
                    detail = redactedDetail,
                    success = res.success,
                    latencyMs = res.latencyMs
                ),
                keepCount = 500
            )
        }
    }

    companion object {
        private const val MAX_AGENT_ACTIONS = 12
        private val INSTANT_TERMINAL_TOOLS = setOf(
            "launch_app", "scroll", "back", "home",
            "browser_search", "youtube_search", "open_url", "whatsapp_message"
        )

        private val SCREEN_READING_TOOLS = setOf("read_screen")

        internal fun isScreenReadingTool(toolName: String): Boolean =
            toolName.trim().lowercase(Locale.ROOT) in SCREEN_READING_TOOLS

        internal fun filterToolsForMode(tools: List<ToolEntity>, isLocalOnly: Boolean): List<ToolEntity> =
            if (isLocalOnly) tools else tools.filterNot { isScreenReadingTool(it.name) }

        internal fun formatStepHistoryEntry(call: ToolCallRequest, result: ToolExecutionResult): String {
            val normalizedTool = call.tool.trim().lowercase(Locale.ROOT)
            val status = if (result.success) "OK" else "FAIL"
            if (normalizedTool == "tap_text" || isScreenReadingTool(normalizedTool)) {
                return "${call.tool} -> $status"
            }
            return "${call.tool}(${call.args.entries.joinToString { "${it.key}=${it.value}" }}) -> $status: ${result.output}"
        }

        internal fun canFastRouteTool(registered: ToolEntity?): Boolean =
            registered != null &&
                registered.enabled &&
                registered.kind == ToolKind.BUILTIN

        internal fun canAutoExecuteTool(
            autoExecuteSafeTools: Boolean,
            blockedByInjectionGuard: Boolean,
            registered: ToolEntity?
        ): Boolean = autoExecuteSafeTools &&
            !blockedByInjectionGuard &&
            registered != null &&
            registered.enabled &&
            !registered.requiresConfirmation &&
            registered.kind == ToolKind.BUILTIN
    }
}
