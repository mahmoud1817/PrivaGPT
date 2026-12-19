package com.privagpt.mobile.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.ai.provider.ProviderHealthResult
import com.privagpt.mobile.core.hardware.FreezePreset
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.core.safety.AgentExecutionMonitor
import com.privagpt.mobile.core.security.ApiPreset
import com.privagpt.mobile.data.db.AuditLogEntity
import com.privagpt.mobile.data.db.ChatMessageEntity
import com.privagpt.mobile.data.db.ChatSessionEntity
import com.privagpt.mobile.data.db.RagDocumentEntity
import com.privagpt.mobile.data.db.ToolEntity
import com.privagpt.mobile.features.agent.AgentController
import com.privagpt.mobile.features.chat.ChatController
import com.privagpt.mobile.features.engine.EngineController
import com.privagpt.mobile.features.filesqa.FilesQaController
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import kotlinx.coroutines.flow.StateFlow

typealias LiveStreamPreview = com.privagpt.mobile.features.chat.LiveStreamPreview
typealias PendingChatToolConfirmation = com.privagpt.mobile.features.chat.PendingChatToolConfirmation
typealias FilesQaMode = com.privagpt.mobile.features.filesqa.FilesQaMode
typealias FilesQaHistoryEntry = com.privagpt.mobile.features.filesqa.FilesQaHistoryEntry
typealias FilesQaUiState = com.privagpt.mobile.features.filesqa.FilesQaUiState
typealias AgentChatEntry = com.privagpt.mobile.features.agent.AgentChatEntry
typealias EngineConfigUiState = com.privagpt.mobile.features.engine.EngineConfigUiState
typealias CloudDisclosureRequest = com.privagpt.mobile.features.engine.CloudDisclosureRequest
typealias MeteredDownloadRequest = com.privagpt.mobile.features.engine.MeteredDownloadRequest

/**
 * Thin UI facade wiring modular feature controllers cleanly under one lifecycle-aware ViewModel.
 */
class PrivaViewModel(application: Application, savedStateHandle: androidx.lifecycle.SavedStateHandle) :
    AndroidViewModel(application) {

    val container = (application as PrivaGptApplication).container

    val hardwareProfile = container.hardwareProfile
    val shizukuState = container.shizukuExecutor.state
    val ramBoostState = container.ramBoostManager.state
    val localRuntimeState = container.modelManager.state
    val modelDownloadState = container.modelDownloadManager.state
    val agentRuntimeStatus = AgentExecutionMonitor.status
    val accessibilityConnected: StateFlow<Boolean> = PrivaAccessibilityService.isConnected

    private val chatController = ChatController(
        context = application,
        scope = viewModelScope,
        database = container.database,
        keyStore = container.keyStore,
        toolRepository = container.toolRepository,
        modelManager = container.modelManager,
        localLlmEngine = container.localLlmEngine,
        orchestrator = container.orchestrator,
        hardwareProfile = container.hardwareProfile,
        savedStateHandle = savedStateHandle
    )

    private val agentController = AgentController(
        scope = viewModelScope,
        keyStore = container.keyStore,
        toolRepository = container.toolRepository,
        ragStore = container.ragStore,
        modelManager = container.modelManager,
        cloudClient = container.cloudClient,
        orchestrator = container.orchestrator,
        shizukuExecutor = container.shizukuExecutor,
        refreshHardwareProfile = { container.refreshHardwareProfile() },
        currentModelLabel = { chatController.currentModelLabel() }
    )

    private val engineController = EngineController(
        scope = viewModelScope,
        container = container,
        isChatStreaming = { chatController.isChatStreaming.value },
        isAgentBusy = { agentController.isAgentBusy.value },
        onStopChat = { chatController.stopChatGeneration() },
        onStopAgent = { agentController.stopAgentRun() },
        onSetChatStatus = { chatController.setStatus(it) }
    )

    private val filesQaController = FilesQaController(
        appContext = application.applicationContext,
        scope = viewModelScope,
        database = container.database,
        ragStore = container.ragStore,
        keyStore = container.keyStore,
        modelManager = container.modelManager,
        localLlmEngine = container.localLlmEngine,
        orchestrator = container.orchestrator,
        hardwareProfile = container.hardwareProfile,
        onFeedback = { msg -> engineController.postFeedback(msg) }
    )

    // Engine & Diagnostics state
    val onboardingCompleted: StateFlow<Boolean> = engineController.onboardingCompleted
    val accessibilityWasPreviouslyEnabled: StateFlow<Boolean> = engineController.accessibilityWasPreviouslyEnabled
    val isTestingConnection: StateFlow<Boolean> = engineController.isTestingConnection
    val connectionTestResult: StateFlow<ProviderHealthResult?> = engineController.connectionTestResult
    val isFetchingCloudModels: StateFlow<Boolean> = engineController.isFetchingCloudModels
    val discoveredCloudModels: StateFlow<List<String>> = engineController.discoveredCloudModels
    val pendingCloudDisclosure: StateFlow<CloudDisclosureRequest?> = engineController.pendingCloudDisclosure
    val pendingMeteredDownload: StateFlow<MeteredDownloadRequest?> = engineController.pendingMeteredDownload
    val installedAppsCount: StateFlow<Int> = engineController.installedAppsCount
    val engineConfig: StateFlow<EngineConfigUiState> = engineController.engineConfig
    val benchmarkBanner: StateFlow<String?> = engineController.benchmarkBanner
    internal val localBenchmark = engineController.localBenchmark
    val auditLogs: StateFlow<List<AuditLogEntity>> = engineController.auditLogs

    // Feature states
    val tools: StateFlow<List<ToolEntity>> = agentController.tools
    val chatEntries: StateFlow<List<AgentChatEntry>> = agentController.chatEntries
    val isAgentBusy: StateFlow<Boolean> = agentController.isAgentBusy
    val ragDocuments: StateFlow<List<RagDocumentEntity>> = filesQaController.documents
    val filesQaState: StateFlow<FilesQaUiState> = filesQaController.state
    val chatSessions: StateFlow<List<ChatSessionEntity>> = chatController.chatSessions
    val activeSessionId: StateFlow<Long?> = chatController.activeSessionId
    val activeChatMessages: StateFlow<List<ChatMessageEntity>> = chatController.activeChatMessages
    val isChatStreaming: StateFlow<Boolean> = chatController.isChatStreaming
    val chatStatus: StateFlow<String?> = chatController.chatStatus
    val chatRouteBadge = chatController.routeBadge
    val liveStreamPreview: StateFlow<LiveStreamPreview?> = chatController.liveStreamPreview
    val pendingChatConfirmations: StateFlow<List<PendingChatToolConfirmation>> = chatController.pendingChatConfirmations

    // Engine & Hardware delegations
    fun refreshAll() = engineController.refreshAll()
    fun setAiMode(mode: PreferredAiMode) = engineController.setAiMode(mode)
    fun acknowledgeCloudDisclosure() = engineController.acknowledgeCloudDisclosure()
    fun cancelCloudDisclosureAndStayLocal() = engineController.cancelCloudDisclosureAndStayLocal()
    fun resetCloudAcknowledgements() = engineController.resetCloudAcknowledgements()
    fun completeOnboarding() = engineController.completeOnboarding()
    fun reopenOnboarding() = engineController.reopenOnboarding()
    fun testCloudConnection(baseUrl: String? = null, apiKey: String? = null, model: String? = null) = engineController.testCloudConnection(baseUrl, apiKey, model)
    fun fetchCloudModels(baseUrl: String, apiKeyDraft: String, onReady: () -> Unit = {}) = engineController.fetchCloudModels(baseUrl, apiKeyDraft, onReady)
    fun clearAuditLog() = engineController.clearAuditLog()
    fun startCustomUrlDownload(rawInput: String, sha256: String? = null, allowMetered: Boolean = container.keyStore.allowMobileDataDownloads) = engineController.startCustomUrlDownload(rawInput, sha256, allowMetered)
    fun confirmMeteredDownload(rememberChoice: Boolean = false) = engineController.confirmMeteredDownload(rememberChoice)
    fun dismissMeteredDownload() = engineController.dismissMeteredDownload()
    fun pauseModelDownload() = engineController.pauseModelDownload()
    fun resumeModelDownload() = engineController.resumeModelDownload()
    fun cancelModelDownload() = engineController.cancelModelDownload()
    fun availableModelStorageMb(): Long = engineController.availableModelStorageMb()
    fun applyApiPreset(preset: ApiPreset) = engineController.applyApiPreset(preset)
    fun saveApiConfig(baseUrl: String, apiKey: String, model: String) = engineController.saveApiConfig(baseUrl, apiKey, model)
    fun hasSavedApiKey(baseUrl: String): Boolean = engineController.hasSavedApiKey(baseUrl)
    val credentialStorageStatus = engineController.credentialStorageStatus
    val credentialStoreOperation = engineController.credentialStoreOperation
    fun retryCredentialStorage() = engineController.retryCredentialStorage()
    fun startFreshCredentialStorage(confirmed: Boolean) = engineController.startFreshCredentialStorage(confirmed)
    fun clearCurrentOriginApiKey(baseUrl: String) = engineController.clearCurrentOriginApiKey(baseUrl)
    fun setRedactionEnabled(enabled: Boolean) = engineController.setRedactionEnabled(enabled)
    fun setAutoExecuteSafeTools(enabled: Boolean) = engineController.setAutoExecuteSafeTools(enabled)
    fun setGlobalAutoApproveAllActions(enabled: Boolean) = engineController.setGlobalAutoApproveAllActions(enabled)
    fun setStatelessFreshContext(enabled: Boolean) = engineController.setStatelessFreshContext(enabled)
    fun clearLocalContextCache() = engineController.clearLocalContextCache()
    fun setSubtitleLanguage(lang: String) = engineController.setSubtitleLanguage(lang)
    fun selectLocalModel(pathOrUri: String) = engineController.selectLocalModel(pathOrUri)
    fun removeImportedLocalModel(pathOrUri: String) = engineController.removeImportedLocalModel(pathOrUri)
    fun setLocalRoleModel(role: com.privagpt.mobile.ai.common.ModelRole, path: String) =
        engineController.setLocalRoleModel(role, path)
    fun setCloudRoleModel(role: com.privagpt.mobile.ai.common.ModelRole, baseUrl: String, model: String) =
        engineController.setCloudRoleModel(role, baseUrl, model)
    fun importWhisperModel(context: android.content.Context, uri: android.net.Uri) =
        engineController.importWhisperModel(context, uri)
    fun setWhisperModelPath(path: String) = engineController.setWhisperModelPath(path)
    fun updateLocalTuning(ctxSize: Int, threads: Int, gpuLayers: Int, idleUnloadSec: Int) = engineController.updateLocalTuning(ctxSize, threads, gpuLayers, idleUnloadSec)
    fun updateGenerationParams(temperature: Float, maxTokens: Int, ctxSize: Int, threads: Int) = engineController.updateGenerationParams(temperature, maxTokens, ctxSize, threads)
    fun resetGenerationDefaults() = engineController.resetGenerationDefaults()
    fun setChatDefaultWebSearch(enabled: Boolean) = engineController.setChatDefaultWebSearch(enabled)
    fun setChatShowModelStatusBar(enabled: Boolean) = engineController.setChatShowModelStatusBar(enabled)
    fun setChatAutoSendVoice(enabled: Boolean) = engineController.setChatAutoSendVoice(enabled)
    fun computeTempCacheBytes(context: android.content.Context): Long = engineController.computeTempCacheBytes(context)
    fun clearTempCacheSafe(context: android.content.Context, onComplete: (String) -> Unit = {}) = engineController.clearTempCacheSafe(context, onComplete)
    fun importSafGgufModel(uri: Uri) = engineController.importSafGgufModel(uri)
    fun loadSelectedLocalModel() = engineController.loadSelectedLocalModel()
    val modelUnloadState = engineController.modelUnloadState
    fun unloadLocalModel() = engineController.unloadLocalModel()
    fun testRagQuery(query: String) = engineController.testRagQuery(query)
    fun requestShizukuOrBenchmark() = engineController.requestShizukuOrBenchmark()
    fun setRamBoostPreset(preset: FreezePreset) = engineController.setRamBoostPreset(preset)
    fun setDeepSuspendIcons(enabled: Boolean) = engineController.setDeepSuspendIcons(enabled)
    fun freezeBackgroundForAi(preset: FreezePreset = ramBoostState.value.selectedPreset, deepSuspendIcons: Boolean = ramBoostState.value.deepSuspendIcons) = engineController.freezeBackgroundForAi(preset, deepSuspendIcons)
    fun restoreFrozenApps() = engineController.restoreFrozenApps()
    fun stopSecondaryUserOrOpenSettings(userId: Int, onNeedSettingsUi: () -> Unit) = engineController.stopSecondaryUserOrOpenSettings(userId, onNeedSettingsUi)
    fun benchmarkLoadedLocalModel() = engineController.benchmarkLoadedLocalModel()

    // Files Q&A delegations
    fun addRagNote(title: String, content: String) = filesQaController.addNote(title, content)
    fun importRagTextUri(uri: Uri) = filesQaController.importUri(uri)
    fun importChatDocument(uri: Uri) = filesQaController.importChatDocument(uri)
    fun importScannedPdf(uri: Uri) = filesQaController.importScannedPdf(uri)
    fun installOcrModel(uri: Uri) = filesQaController.installOcrModel(uri)
    fun deleteRagDoc(docId: Long) = filesQaController.deleteDocument(docId)
    fun setFilesQaMode(mode: FilesQaMode) = filesQaController.setMode(mode)
    fun toggleFileSelection(docId: Long) = filesQaController.toggleFileSelection(docId)
    fun selectAllFiles() = filesQaController.selectAllFiles()
    fun clearFilesQa() = filesQaController.clearAnswer()
    fun loadFilesHistory(entry: FilesQaHistoryEntry) = filesQaController.loadHistoryEntry(entry)
    fun openFilePreview(docId: Long) = filesQaController.openDocumentPreview(docId)
    fun openFileSource(source: com.privagpt.mobile.ai.rag.RagMatch) = filesQaController.openSourcePreview(source)
    fun cancelFileImport() = filesQaController.cancelImports()
    fun closeFilePreview() = filesQaController.closeDocumentPreview()
    fun stopFilesQa() = filesQaController.stop()
    fun askFilesOnly(rawQuestion: String) = filesQaController.ask(rawQuestion)
    fun approveFilesOnlineDisclosure() = filesQaController.approveOnlineCloudDisclosure()
    fun dismissFilesOnlineDisclosure() = filesQaController.dismissOnlineCloudDisclosure()

    fun moveFilesTextPage(forward: Boolean) = filesQaController.moveTextPage(forward)

    // Agent & Tool Studio delegations
    fun stopAgentRun() = agentController.stopAgentRun()
    fun clearChatHistory() = agentController.clearChatHistory()
    fun runSelfDiagnostics() = agentController.runSelfDiagnostics()
    fun createCustomTool(name: String, description: String, kind: String, template: String, requiresConfirmation: Boolean, onResult: (Result<Long>) -> Unit) = agentController.createCustomTool(name, description, kind, template, requiresConfirmation, onResult)
    fun toggleToolEnabled(tool: ToolEntity, enabled: Boolean) = agentController.toggleToolEnabled(tool, enabled)
    fun toggleToolConfirm(tool: ToolEntity, confirm: Boolean) = agentController.toggleToolConfirm(tool, confirm)
    fun deleteCustomTool(id: Long) = agentController.deleteCustomTool(id)
    fun sendAgentPrompt(prompt: String, captureScreen: Boolean, useRag: Boolean) = agentController.sendAgentPrompt(prompt, captureScreen, useRag)
    fun executePendingTool(entryId: Long, actionId: Long) = agentController.executePendingTool(entryId, actionId)
    fun rejectPendingTool(entryId: Long, actionId: Long) = agentController.rejectPendingTool(entryId, actionId)

    // Chat delegations
    fun approvePendingChatTool(messageId: Long, actionId: Long) = chatController.approvePendingChatTool(messageId, actionId)
    fun dismissPendingChatTool(messageId: Long, actionId: Long) = chatController.dismissPendingChatTool(messageId, actionId)
    fun currentModelLabel(): String = chatController.currentModelLabel()
    val useConversationContext = chatController.useConversationContext
    fun setConversationContext(enabled: Boolean) = chatController.setConversationContext(enabled)
    val useLocalRollingHistory = chatController.useLocalRollingHistory
    fun setLocalRollingHistory(enabled: Boolean) = chatController.setLocalRollingHistory(enabled)
    val useLocalChatMemory = chatController.useLocalChatMemory
    fun setLocalChatMemory(enabled: Boolean) = chatController.setLocalChatMemory(enabled)
    fun createNewChat() = chatController.createNewChat()
    fun selectChatSession(sessionId: Long) = chatController.selectChatSession(sessionId)
    fun deleteChatSession(sessionId: Long) = chatController.deleteChatSession(sessionId)
    fun clearCurrentChatMessages() = chatController.clearCurrentChatMessages()
    fun deleteSingleMessage(messageId: Long) = chatController.deleteSingleMessage(messageId)
    fun stopChatGeneration() = chatController.stopChatGeneration()
    fun sendChatMessage(rawPrompt: String, attachScreen: Boolean = false, attachRag: Boolean = false, attachWeb: Boolean = false,
                        imageUri: android.net.Uri? = null, approvedVisionBaseUrl: String? = null,
                        document: com.privagpt.mobile.features.chat.ChatDocument? = null,
                        approvedDocumentCloud: com.privagpt.mobile.features.chat.ChatDocumentCloudTarget? = null) =
        chatController.sendChatMessage(rawPrompt, attachScreen, attachRag, attachWeb, imageUri, approvedVisionBaseUrl,
            document, approvedDocumentCloud)
    val chatDocument = chatController.chatDocument
    fun attachChatDocument(uri: android.net.Uri, ownerSession: Long?) = chatController.attachChatDocument(uri, ownerSession)
    fun removeChatDocument() = chatController.removeChatDocument()
    fun retryChatDocumentOcr() = chatController.retryChatDocumentOcr()
    fun regenerateLastAssistantReply() = chatController.regenerateLastAssistantReply()
    val chatDrafts = chatController.chatDrafts
    fun updateChatDraft(sessionId: Long?, text: String) = chatController.updateChatDraft(sessionId, text)
    val pendingChatWebRetry = chatController.pendingWebRetry
    fun dismissChatWebRetry(request: com.privagpt.mobile.features.chat.PendingChatWebRetry) =
        chatController.dismissWebRetry(request)
    fun confirmChatWebRetry(request: com.privagpt.mobile.features.chat.PendingChatWebRetry) =
        chatController.confirmWebRetry(request)

}
