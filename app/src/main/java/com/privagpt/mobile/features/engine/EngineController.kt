package com.privagpt.mobile.features.engine

import android.content.Context
import android.net.Uri
import com.privagpt.mobile.AppContainer
import com.privagpt.mobile.ai.common.ModelRole
import com.privagpt.mobile.ai.common.generationBlock
import com.privagpt.mobile.ai.local.CuratedModelCatalog
import com.privagpt.mobile.ai.local.ModelDownloadManager
import com.privagpt.mobile.ai.provider.ProviderErrorClassifier
import com.privagpt.mobile.ai.provider.ProviderHealthResult
import com.privagpt.mobile.ai.rag.RagMatch
import com.privagpt.mobile.core.hardware.FreezePreset
import com.privagpt.mobile.core.hardware.HardwareProfile
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.core.security.ApiPreset
import com.privagpt.mobile.core.security.CredentialStorageStatus
import com.privagpt.mobile.core.security.GeminiStudioEndpoint
import com.privagpt.mobile.core.security.ManualCloudModel
import com.privagpt.mobile.core.security.EndpointOriginPolicy
import com.privagpt.mobile.data.db.AuditLogEntity
import com.privagpt.mobile.ui.theme.AppLocale
import com.privagpt.mobile.ui.theme.localizedTitle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import java.io.File
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job

data class EngineConfigUiState(
    val activeMode: PreferredAiMode = PreferredAiMode.CLOUD_OPENAI,
    val baseUrl: String = ApiPreset.GEMINI_OPENAI.baseUrl,
    val apiModel: String = "",
    val selectedLocalModelPath: String = "",
    val selectedWhisperPath: String = "",
    val contextSize: Int = 2048,
    val threads: Int = 4,
    val gpuLayers: Int = 0,
    val idleUnloadSec: Int = 120,
    val subtitleLanguage: String = "Arabic",
    val redactSensitive: Boolean = true,
    val autoExecuteSafeTools: Boolean = true,
    val globalAutoApproveAllActions: Boolean = false,
    val statelessFreshContext: Boolean = true,
    val ragTestResults: List<RagMatch> = emptyList(),
    val feedbackMessage: String? = null,
    val localRoleModels: Map<ModelRole, String> = emptyMap(),
    val cloudRoleModels: Map<ModelRole, String> = emptyMap(),
    val configuredOrigins: Set<String> = emptySet(),
    val generationTemperature: Float = com.privagpt.mobile.core.security.SecureKeyStore.DEFAULT_TEMPERATURE,
    val generationMaxTokens: Int = 512,
    val isCustomMaxTokens: Boolean = false,
    val chatDefaultWebSearch: Boolean = false,
    val chatShowModelStatusBar: Boolean = true,
    val chatAutoSendVoice: Boolean = true,
    val acknowledgedCloudCount: Int = 0
)

enum class ModelUnloadState { IDLE, WAITING, RELEASED, ALREADY_UNLOADED, FAILED }

data class CloudDisclosureRequest(
    val providerKey: String,
    val providerLabel: String,
    val requestedMode: PreferredAiMode = PreferredAiMode.CLOUD_OPENAI
)

/** Pure policy: returns a disclosure request when [mode] needs consent before it may be persisted. */
internal fun cloudDisclosureRequestFor(
    mode: PreferredAiMode,
    baseUrl: String,
    isAcknowledged: (String) -> Boolean
): CloudDisclosureRequest? {
    if (mode == PreferredAiMode.LOCAL_GGUF) return null
    val base = baseUrl.trim()
    if (base.isBlank() || ProviderErrorClassifier.isLocalOrLanUrl(base)) return null
    val host = ProviderErrorClassifier.extractHost(base).ifBlank { base }
    val key = "cloud:$host"
    if (isAcknowledged(key)) return null
    return CloudDisclosureRequest(providerKey = key, providerLabel = host, requestedMode = mode)
}

data class MeteredDownloadRequest(
    val modelId: String,
    val url: String,
    val fileName: String,
    val estimatedSizeMb: Int,
    val expectedSha256: String?
)

/**
 * Self-contained controller for AI Engine, Local/Cloud models, Shizuku, and RAM Boost (`AiEngineScreen` & `DashboardScreen`).
 */
class EngineController(
    private val scope: CoroutineScope,
    private val container: AppContainer,
    private val isChatStreaming: () -> Boolean,
    private val isAgentBusy: () -> Boolean,
    private val onStopChat: () -> Unit,
    private val onStopAgent: () -> Unit,
    private val onSetChatStatus: (String?) -> Unit
) {
    private val _onboardingCompleted = MutableStateFlow(container.keyStore.onboardingCompleted)
    val onboardingCompleted: StateFlow<Boolean> = _onboardingCompleted.asStateFlow()

    private val _accessibilityWasPreviouslyEnabled = MutableStateFlow(container.keyStore.accessibilityWasEnabled)
    val accessibilityWasPreviouslyEnabled: StateFlow<Boolean> = _accessibilityWasPreviouslyEnabled.asStateFlow()

    val credentialStorageStatus = container.keyStore.credentialStatus
    private val _credentialStoreOperation = MutableStateFlow(false)
    val credentialStoreOperation = _credentialStoreOperation.asStateFlow()

    private val _isTestingConnection = MutableStateFlow(false)
    val isTestingConnection: StateFlow<Boolean> = _isTestingConnection.asStateFlow()

    private val _connectionTestResult = MutableStateFlow<ProviderHealthResult?>(null)
    val connectionTestResult: StateFlow<ProviderHealthResult?> = _connectionTestResult.asStateFlow()

    private val _isFetchingCloudModels = MutableStateFlow(false)
    val isFetchingCloudModels: StateFlow<Boolean> = _isFetchingCloudModels.asStateFlow()

    private val _discoveredCloudModels = MutableStateFlow<List<String>>(emptyList())
    val discoveredCloudModels: StateFlow<List<String>> = _discoveredCloudModels.asStateFlow()

    private val _pendingCloudDisclosure = MutableStateFlow<CloudDisclosureRequest?>(null)
    val pendingCloudDisclosure: StateFlow<CloudDisclosureRequest?> = _pendingCloudDisclosure.asStateFlow()

    private val _pendingMeteredDownload = MutableStateFlow<MeteredDownloadRequest?>(null)
    val pendingMeteredDownload: StateFlow<MeteredDownloadRequest?> = _pendingMeteredDownload.asStateFlow()

    private val _installedAppsCount = MutableStateFlow(0)
    val installedAppsCount: StateFlow<Int> = _installedAppsCount.asStateFlow()

    private val _engineConfig = MutableStateFlow(loadEngineConfig())
    val engineConfig: StateFlow<EngineConfigUiState> = _engineConfig.asStateFlow()

    private val _modelUnloadState = MutableStateFlow(ModelUnloadState.IDLE)
    val modelUnloadState = _modelUnloadState.asStateFlow()

    private val _benchmarkBanner = MutableStateFlow<String?>(null)
    val benchmarkBanner: StateFlow<String?> = _benchmarkBanner.asStateFlow()
    internal val localBenchmark = LocalBenchmarkRunner(scope, container) { isChatStreaming() || isAgentBusy() }

    val auditLogs: StateFlow<List<AuditLogEntity>> = container.database.auditDao().observeRecent()
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        refreshAll()
    }

    fun postFeedback(message: String?) {
        _engineConfig.update { it.copy(feedbackMessage = message) }
    }

    fun refreshAll() {
        val profile = container.refreshHardwareProfile()
        container.shizukuExecutor.refreshStatusAndAutoBind()
        _accessibilityWasPreviouslyEnabled.value = container.keyStore.accessibilityWasEnabled
        scope.launch(Dispatchers.IO) {
            val models = container.modelManager.scanModels(profile)
            val saved = container.keyStore.selectedLocalModelPath
            val issue = models.firstOrNull { it.pathOrUri == saved }?.let(::generationBlock)
            if (issue != null && container.keyStore.selectedLocalModelPath == saved) {
                container.keyStore.selectedLocalModelPath = ""
            }
            val freshConfig = loadEngineConfig(profile)
            _engineConfig.update { prev ->
                freshConfig.copy(
                    ragTestResults = prev.ragTestResults,
                    feedbackMessage = issue?.let { AppLocale.pick(it.ar, it.en) } ?: prev.feedbackMessage
                )
            }
            container.ramBoostManager.refreshState()
            _installedAppsCount.value = container.installedAppRegistry.getInstalledApps().size
        }
    }

    private fun loadEngineConfig(profile: HardwareProfile = container.hardwareProfile.value): EngineConfigUiState {
        val ks = container.keyStore
        return EngineConfigUiState(
            activeMode = ks.activeAiMode,
            baseUrl = ks.apiBaseUrl,
            apiModel = ks.apiModel,
            selectedLocalModelPath = ks.selectedLocalModelPath,
            selectedWhisperPath = ks.selectedWhisperModelPath,
            contextSize = ks.resolvedLocalContextSize(profile),
            threads = ks.resolvedLocalThreads(profile),
            gpuLayers = ks.resolvedLocalGpuLayers(profile),
            idleUnloadSec = ks.resolvedIdleUnloadSec(profile),
            subtitleLanguage = ks.targetSubtitleLanguage,
            redactSensitive = ks.redactSensitiveNodes,
            autoExecuteSafeTools = ks.autoExecuteSafeTools,
            globalAutoApproveAllActions = ks.globalAutoApproveAllActions,
            statelessFreshContext = ks.statelessFreshContext,
            localRoleModels = localRoleModels(),
            cloudRoleModels = cloudRoleModels(),
            configuredOrigins = ks.configuredPresetOrigins(),
            generationTemperature = ks.generationTemperature,
            generationMaxTokens = ks.resolvedGenerationMaxTokens(profile),
            isCustomMaxTokens = ks.generationMaxTokens > 0,
            chatDefaultWebSearch = ks.chatDefaultWebSearch,
            chatShowModelStatusBar = ks.chatShowModelStatusBar,
            chatAutoSendVoice = ks.chatAutoSendVoice,
            acknowledgedCloudCount = ks.acknowledgedCloudProviders.size
        )
    }

    fun setAiMode(mode: PreferredAiMode) {
        if (isChatStreaming()) onStopChat()
        if (isAgentBusy()) onStopAgent()
        val ks = container.keyStore
        val request = cloudDisclosureRequestFor(mode, ks.apiBaseUrl, ks::isCloudProviderAcknowledged)
        if (request != null) {
            // Do not persist Cloud/Hybrid before the user acknowledges the disclosure.
            _pendingCloudDisclosure.value = request
            return
        }
        commitAiMode(mode)
    }

    private fun commitAiMode(mode: PreferredAiMode) {
        container.keyStore.activeAiMode = mode
        _engineConfig.update {
            it.copy(
                activeMode = mode,
                feedbackMessage = AppLocale.pick(
                    "تم التبديل إلى: ${mode.localizedTitle(true)}",
                    "Switched to ${mode.localizedTitle(false)}"
                )
            )
        }
    }

    fun acknowledgeCloudDisclosure() {
        val req = _pendingCloudDisclosure.value ?: return
        container.keyStore.acknowledgeCloudProvider(req.providerKey)
        _pendingCloudDisclosure.value = null
        _engineConfig.update { it.copy(acknowledgedCloudCount = container.keyStore.acknowledgedCloudProviders.size) }
        commitAiMode(req.requestedMode)
    }

    fun resetCloudAcknowledgements() {
        container.keyStore.clearAcknowledgedCloudProviders()
        _engineConfig.update {
            it.copy(
                acknowledgedCloudCount = 0,
                feedbackMessage = AppLocale.pick(
                    "تمت إعادة ضبط موافقات السحابة. سيطلب التطبيق تأكيدك مجدداً قبل أي اتصال سحابي.",
                    "Cloud approvals reset. PrivaGPT will ask for confirmation again before any cloud connection."
                )
            )
        }
    }

    fun cancelCloudDisclosureAndStayLocal() {
        _pendingCloudDisclosure.value = null
        container.keyStore.activeAiMode = PreferredAiMode.LOCAL_GGUF
        _engineConfig.update {
            it.copy(
                activeMode = PreferredAiMode.LOCAL_GGUF,
                feedbackMessage = AppLocale.pick(
                    "لا يزال الوضع المحلي يعمل دون اتصال",
                    "Kept 100% Local Offline mode"
                )
            )
        }
    }

    fun completeOnboarding() {
        container.keyStore.onboardingCompleted = true
        _onboardingCompleted.value = true
    }

    fun reopenOnboarding() {
        _onboardingCompleted.value = false
    }

    fun testCloudConnection(baseUrl: String? = null, apiKey: String? = null, model: String? = null) {
        if (_isTestingConnection.value) return
        _isTestingConnection.value = true
        _connectionTestResult.value = null
        scope.launch {
            try {
                if (baseUrl != null && apiKey != null && model != null) {
                    val trimmedBase = baseUrl.trim()
                    if (trimmedBase.isBlank()) {
                        val errMsg = AppLocale.pick(
                            "أدخل رابط الخادم (Base URL) أولاً قبل اختبار الاتصال.",
                            "Enter a Base URL first before testing the connection."
                        )
                        _connectionTestResult.value = ProviderHealthResult(
                            ok = false,
                            latencyMs = 0L,
                            errorKind = com.privagpt.mobile.ai.provider.ProviderErrorKind.UNKNOWN,
                            message = errMsg
                        )
                        postFeedback(errMsg)
                        return@launch
                    }
                    if (!saveApiConfig(baseUrl, apiKey, model)) {
                        return@launch
                    }
                    if (model.trim().isBlank()) {
                        val errMsg = AppLocale.pick(
                            "تم حفظ الرابط والمفتاح، لكن خانة معرّف النموذج (Model ID) فارغة. اكتب معرّف النموذج أو اضغط «جلب النماذج (/models)».",
                            "URL and key saved, but Model ID is empty. Enter a Model ID or tap Fetch Models (/models)."
                        )
                        _connectionTestResult.value = ProviderHealthResult(
                            ok = false,
                            latencyMs = 0L,
                            errorKind = com.privagpt.mobile.ai.provider.ProviderErrorKind.MODEL_NOT_FOUND,
                            message = errMsg
                        )
                        postFeedback(errMsg)
                        return@launch
                    }
                }
                val profile = container.refreshHardwareProfile()
                val res = container.cloudProvider.testConnection(profile)
                _connectionTestResult.value = res
                postFeedback(
                    if (res.ok) AppLocale.pick(
                        "تم الاتصال بنجاح (${res.latencyMs}ms): ${res.message}",
                        "Connected (${res.latencyMs}ms): ${res.message}"
                    ) else AppLocale.pick(
                        "فشل الاتصال: ${res.message}",
                        "Connection failed: ${res.message}"
                    )
                )
            } finally {
                _isTestingConnection.value = false
            }
        }
    }

    fun fetchCloudModels(baseUrl: String, apiKeyDraft: String, onReady: () -> Unit = {}) {
        if (_isFetchingCloudModels.value) return
        _isFetchingCloudModels.value = true
        scope.launch {
            try {
                val trimmedUrl = baseUrl.trim()
                val suppliedKey = EndpointOriginPolicy.sanitizeApiKey(apiKeyDraft)
                if (suppliedKey.isNotBlank()) {
                    saveApiConfig(trimmedUrl, suppliedKey, _engineConfig.value.apiModel)
                }
                val effectiveUrl = _engineConfig.value.baseUrl.takeIf { suppliedKey.isNotBlank() } ?: trimmedUrl
                val keyToUse = suppliedKey.ifBlank { container.keyStore.getApiKeyForUrl(effectiveUrl) }
                val res = container.cloudClient.fetchAvailableModels(effectiveUrl, keyToUse)
                res.onSuccess { list ->
                    _discoveredCloudModels.value = list
                    if (list.isEmpty()) {
                        postFeedback(AppLocale.pick(
                            "لم يُرجع المزوّد قائمة نماذج تلقائية؛ يمكنك كتابة معرّف النموذج يدويًا.",
                            "The provider returned an empty model list; enter the Model ID manually."
                        ))
                    } else {
                        onReady()
                    }
                }.onFailure { err ->
                    postFeedback(err.message ?: AppLocale.pick("تعذّر جلب قائمة النماذج من الخادم.", "Could not fetch models from endpoint."))
                }
            } finally {
                _isFetchingCloudModels.value = false
            }
        }
    }

    fun clearAuditLog() {
        scope.launch(Dispatchers.IO) {
            container.database.auditDao().clear()
            _engineConfig.update {
                it.copy(feedbackMessage = AppLocale.pick("تم مسح سجل العمليات", "Action log cleared"))
            }
        }
    }

    fun startCustomUrlDownload(rawInput: String, sha256: String? = null, allowMetered: Boolean = container.keyStore.allowMobileDataDownloads) {
        val verifiedSha = sha256?.trim().orEmpty()
        if (!Regex("[a-fA-F0-9]{64}").matches(verifiedSha)) {
            postFeedback(AppLocale.pick(
                "يتطلب تنزيل النموذج بصمة SHA-256 موثوقة من الناشر. إذا كان الملف بحوزتك، فاستخدم «استيراد نموذج».",
                "Download requires a publisher-verified SHA-256. If you already have the file, use Import model."
            ))
            return
        }
        val resolved = CuratedModelCatalog.resolveDownloadUrl(rawInput)
        resolved.onFailure { err ->
            _engineConfig.update { it.copy(feedbackMessage = err.message) }
        }.onSuccess { (url, fileName) ->
            startDownloadInternal(
                modelId = fileName,
                url = url,
                fileName = fileName,
                estimatedSizeMb = 0,
                expectedSha256 = verifiedSha,
                allowMetered = allowMetered
            )
        }
    }

    private fun startDownloadInternal(
        modelId: String,
        url: String,
        fileName: String,
        estimatedSizeMb: Int,
        expectedSha256: String?,
        allowMetered: Boolean
    ) {
        val res = container.modelDownloadManager.startOrResumeDownload(
            modelId = modelId,
            url = url,
            fileName = fileName,
            estimatedSizeMb = estimatedSizeMb,
            expectedSha256 = expectedSha256,
            allowMeteredMobileData = allowMetered,
            onCompleted = { downloadedFile ->
                scope.launch {
                    val profile = container.refreshHardwareProfile()
                    val info = container.modelManager.scanModels(profile)
                        .firstOrNull { it.pathOrUri == downloadedFile.absolutePath }
                    if (info != null) {
                        selectLocalModel(info.pathOrUri)
                        if (generationBlock(info) == null) postFeedback("Downloaded & verified ${downloadedFile.name}")
                    } else {
                        postFeedback(AppLocale.pick("تعذّر التحقق من نموذج التنزيل.", "The downloaded model could not be verified."))
                    }
                }
            }
        )
        res.onFailure { err ->
            if (err is ModelDownloadManager.MeteredNetworkException) {
                _pendingMeteredDownload.value = MeteredDownloadRequest(
                    modelId = modelId,
                    url = url,
                    fileName = fileName,
                    estimatedSizeMb = estimatedSizeMb,
                    expectedSha256 = expectedSha256
                )
            } else {
                _engineConfig.update { it.copy(feedbackMessage = err.message) }
            }
        }
    }

    fun confirmMeteredDownload(rememberChoice: Boolean = false) {
        val req = _pendingMeteredDownload.value ?: return
        _pendingMeteredDownload.value = null
        if (rememberChoice) {
            container.keyStore.allowMobileDataDownloads = true
        }
        startDownloadInternal(
            modelId = req.modelId,
            url = req.url,
            fileName = req.fileName,
            estimatedSizeMb = req.estimatedSizeMb,
            expectedSha256 = req.expectedSha256,
            allowMetered = true
        )
    }

    fun dismissMeteredDownload() {
        _pendingMeteredDownload.value = null
    }

    fun pauseModelDownload() {
        container.modelDownloadManager.pauseDownload()
    }

    fun resumeModelDownload() {
        val st = container.modelDownloadManager.state.value
        if (st.url.isBlank() || st.fileName.isBlank()) return
        startDownloadInternal(
            modelId = st.modelId,
            url = st.url,
            fileName = st.fileName,
            estimatedSizeMb = (st.totalBytes / (1024L * 1024L)).toInt(),
            expectedSha256 = st.expectedSha256,
            allowMetered = container.keyStore.allowMobileDataDownloads
        )
    }

    fun cancelModelDownload() {
        container.modelDownloadManager.cancelAndCleanPartial()
    }

    fun availableModelStorageMb(): Long = container.modelDownloadManager.availableStorageMb()

    fun applyApiPreset(preset: ApiPreset) {
        val keys = container.keyStore
        val savedModel = ManualCloudModel.forProviderSwitch(
            currentUrl = keys.apiBaseUrl,
            currentModel = keys.apiModel,
            targetUrl = preset.baseUrl,
            savedTargetModel = keys.getSavedModelForUrl(preset.baseUrl)
        )
        val currentUrl = keys.apiBaseUrl
        if (keys.getSavedModelForUrl(currentUrl) == null && keys.apiModel.isNotBlank()) {
            keys.setSavedModelForUrl(currentUrl, keys.apiModel)
        }
        keys.apiBaseUrl = preset.baseUrl
        keys.apiModel = savedModel
        _connectionTestResult.value = null
        _engineConfig.update {
            it.copy(
                baseUrl = preset.baseUrl,
                apiModel = savedModel,
                cloudRoleModels = cloudRoleModels(),
                configuredOrigins = container.keyStore.configuredPresetOrigins(),
                feedbackMessage = AppLocale.pick(
                    "تم اختيار ${preset.displayName} (مفتاح مستقل للنطاق)",
                    "Applied ${preset.displayName} preset (origin-isolated credentials)"
                )
            )
        }
    }

    fun hasSavedApiKey(baseUrl: String): Boolean = container.keyStore.hasApiKeyForUrl(baseUrl)

    fun retryCredentialStorage() = runCredentialRecovery(confirmed = false)

    fun startFreshCredentialStorage(confirmed: Boolean) {
        if (confirmed) runCredentialRecovery(confirmed = true)
    }

    private fun runCredentialRecovery(confirmed: Boolean) {
        if (!_credentialStoreOperation.compareAndSet(false, true)) return
        scope.launch(Dispatchers.IO) {
            try {
                val ks = container.keyStore
                val ready = if (confirmed) ks.startFreshCredentialStorage(confirmed = true)
                    else ks.retryCredentialStorage() == CredentialStorageStatus.AVAILABLE
                val origins = if (ks.credentialStatus.value == CredentialStorageStatus.AVAILABLE) ks.configuredPresetOrigins() else emptySet()
                _connectionTestResult.value = null
                _engineConfig.update { st ->
                    st.copy(
                        configuredOrigins = origins,
                        feedbackMessage = when {
                            ready && confirmed -> AppLocale.pick(
                                "تم فتح مخزن مشفّر جديد. أضف مفاتيح المزودين من جديد. لم تُحذف البيانات القديمة.",
                                "A new encrypted store is active. Re-enter provider keys. The old data was not deleted."
                            )
                            ready -> AppLocale.pick("مخزن المفاتيح متاح الآن.", "The key store is available now.")
                            confirmed -> AppLocale.pick("لم يتم تبديل المخزن. لم تُحذف المفاتيح.", "The store was not switched. No keys were deleted.")
                            else -> AppLocale.pick("ما زال مخزن المفاتيح غير متاح. لم تُحذف المفاتيح.", "The store is still unavailable. No keys were deleted.")
                        }
                    )
                }
            } finally {
                _credentialStoreOperation.value = false
            }
        }
    }

    fun clearCurrentOriginApiKey(baseUrl: String) {
        if (!container.keyStore.clearApiKeyForUrl(baseUrl)) {
            showCredentialStorageError()
            return
        }
        _connectionTestResult.value = null
        _engineConfig.update { st ->
            st.copy(
                configuredOrigins = container.keyStore.configuredPresetOrigins(),
                feedbackMessage = AppLocale.pick(
                    "تم مسح مفتاح API لهذا النطاق",
                    "Cleared API key for this endpoint origin"
                )
            )
        }
    }

    fun saveApiConfig(baseUrl: String, apiKey: String, model: String): Boolean {
        val suppliedKey = EndpointOriginPolicy.sanitizeApiKey(apiKey)
        var resolvedBaseUrl = baseUrl.trim()
        val suppliedModel = model.trim()
        var autoSwitchedNote: String? = null

        val isEmptyBase = resolvedBaseUrl.isBlank()

        if (GeminiStudioEndpoint.isGoogleOrigin(resolvedBaseUrl)) {
            val compatible = GeminiStudioEndpoint.compatibilityBase(resolvedBaseUrl)
            if (compatible == null) {
                _connectionTestResult.value = null
                _engineConfig.update { it.copy(feedbackMessage = AppLocale.pick(
                    "اختر Google AI Studio (Gemini) لاستخدام رابط جوجل الصحيح. ضع المفتاح في خانته، لا في الرابط. لم تُحفظ التغييرات.",
                    "Select Google AI Studio (Gemini) to use Google's supported URL. Enter the key in its field, not in the URL. Changes were not saved."
                )) }
                return false
            }
            resolvedBaseUrl = compatible
        } else if (GeminiStudioEndpoint.isGeminiKey(suppliedKey) && isEmptyBase) {
            resolvedBaseUrl = ApiPreset.GEMINI_OPENAI.baseUrl
            autoSwitchedNote = AppLocale.pick(
                "تم اكتشاف مفتاح Gemini — تم تحويل النطاق إلى Google AI Studio",
                "Detected Gemini API key — switched endpoint to Google AI Studio"
            )
        } else if (suppliedKey.startsWith("gsk_") && isEmptyBase) {
            resolvedBaseUrl = ApiPreset.GROQ.baseUrl
            autoSwitchedNote = AppLocale.pick(
                "تم اكتشاف مفتاح Groq — تم تحويل النطاق إلى Groq",
                "Detected Groq API key — switched endpoint to Groq"
            )
        }

        val ks = container.keyStore
        val modelId = if (autoSwitchedNote != null && suppliedModel == ks.apiModel &&
            EndpointOriginPolicy.normalizeOrigin(resolvedBaseUrl) != EndpointOriginPolicy.normalizeOrigin(ks.apiBaseUrl)
        ) ks.getSavedModelForUrl(resolvedBaseUrl).orEmpty() else suppliedModel
        val resolvedModel = ManualCloudModel.normalize(resolvedBaseUrl, modelId)
        if (suppliedKey.isNotBlank() && !ks.setApiKeyForUrl(resolvedBaseUrl, suppliedKey)) {
            showCredentialStorageError()
            return false
        }
        // Saving a model or endpoint without a pasted value never writes an empty key.
        ks.apiBaseUrl = resolvedBaseUrl
        ks.apiModel = resolvedModel
        container.keyStore.setSavedModelForUrl(resolvedBaseUrl, resolvedModel)
        _connectionTestResult.value = null
        val originLabel = EndpointOriginPolicy.normalizeOrigin(resolvedBaseUrl)
        _engineConfig.update {
            it.copy(
                baseUrl = resolvedBaseUrl,
                apiModel = resolvedModel,
                cloudRoleModels = cloudRoleModels(),
                configuredOrigins = container.keyStore.configuredPresetOrigins(),
                feedbackMessage = autoSwitchedNote ?: AppLocale.pick(
                    "تم حفظ إعدادات النطاق ($originLabel) بتشفير Keystore",
                    "Saved origin-bound Keystore config ($originLabel)"
                )
            )
        }
        return true
    }

    private fun showCredentialStorageError() {
        _connectionTestResult.value = null
        _engineConfig.update { it.copy(feedbackMessage = AppLocale.pick(
            "تعذّر الوصول إلى مخزن مفاتيح API أو تغيير المفتاح. لم تُعَد تهيئة المخزن. افتح قفل الجهاز وحاول مجددًا.",
            "Couldn't access the API key store or change the key. The store was not reset. Unlock your device and retry."
        )) }
    }

    fun setRedactionEnabled(enabled: Boolean) {
        container.keyStore.redactSensitiveNodes = enabled
        _engineConfig.update { it.copy(redactSensitive = enabled) }
    }

    fun setAutoExecuteSafeTools(enabled: Boolean) {
        container.keyStore.autoExecuteSafeTools = enabled
        _engineConfig.update { it.copy(autoExecuteSafeTools = enabled) }
    }

    fun setGlobalAutoApproveAllActions(enabled: Boolean) {
        container.keyStore.globalAutoApproveAllActions = enabled
        container.keyStore.whatsappAutoApproveSend = enabled
        if (enabled) container.keyStore.autoExecuteSafeTools = true
        _engineConfig.update {
            it.copy(
                globalAutoApproveAllActions = enabled,
                autoExecuteSafeTools = if (enabled) true else it.autoExecuteSafeTools
            )
        }
    }

    fun setStatelessFreshContext(enabled: Boolean) {
        container.keyStore.statelessFreshContext = enabled
        _engineConfig.update {
            it.copy(
                statelessFreshContext = enabled,
                feedbackMessage = if (enabled) {
                    AppLocale.pick(
                        "سياق مستقل: كل رسالة تبدأ نظيفة بدون سجل المحادثة السابق",
                        "Fresh Context ON — each turn starts clean without prior history"
                    )
                } else {
                    AppLocale.pick(
                        "ذاكرة المحادثة مفعّلة — يتم تذكّر الرسائل السابقة في السياق",
                        "Conversation Memory ON — includes prior turns in context"
                    )
                }
            )
        }
        onSetChatStatus(
            if (enabled) AppLocale.pick("سياق مستقل مفعّل", "Fresh Context ON")
            else AppLocale.pick("ذاكرة المحادثة مفعّلة", "Memory ON")
        )
    }

    fun clearLocalContextCache() {
        scope.launch {
            val res = container.modelManager.clearContextCache()
            val msg = res.fold(
                onSuccess = { it },
                onFailure = { AppLocale.pick("تعذّر مسح الكاش KV: ${it.message}", "KV reset failed: ${it.message}") }
            )
            _engineConfig.update { it.copy(feedbackMessage = msg) }
            onSetChatStatus(msg)
        }
    }

    fun setSubtitleLanguage(lang: String) {
        container.keyStore.targetSubtitleLanguage = lang
        _engineConfig.update { it.copy(subtitleLanguage = lang) }
    }

    fun selectLocalModel(pathOrUri: String) {
        val model = container.modelManager.state.value.discoveredModels.firstOrNull { it.pathOrUri == pathOrUri }
        if (model == null) {
            postFeedback(AppLocale.pick("افحص ملف النموذج قبل اختياره.", "Scan the model file before selecting it."))
            return
        }
        generationBlock(model)?.let { issue ->
            postFeedback(AppLocale.pick(issue.ar, issue.en))
            return
        }
        container.keyStore.selectedLocalModelPath = pathOrUri
        _engineConfig.update {
            it.copy(
                selectedLocalModelPath = pathOrUri,
                feedbackMessage = AppLocale.pick(
                    "تم اختيار النموذج المحلي: ${model.displayName}",
                    "Selected local model: ${model.displayName}"
                )
            )
        }
    }

    fun removeImportedLocalModel(pathOrUri: String) {
        if (!pathOrUri.startsWith("content://")) return
        scope.launch {
            if (container.modelManager.state.value.loadedModelPath == pathOrUri) {
                container.modelManager.unloadModel("Removed imported model", waitForInFlight = true)
            }
            container.keyStore.removeImportedSafModel(pathOrUri)
            if (container.keyStore.selectedLocalModelPath == pathOrUri) {
                container.keyStore.selectedLocalModelPath = ""
            }
            val profile = container.refreshHardwareProfile()
            container.modelManager.scanModels(profile)
            _engineConfig.update {
                it.copy(
                    selectedLocalModelPath = container.keyStore.selectedLocalModelPath,
                    feedbackMessage = AppLocale.pick(
                        "تمت إزالة النموذج من القائمة (لم يُحذف الملف الأصلي من الجهاز).",
                        "Removed model from list (original file on device was not deleted)."
                    )
                )
            }
        }
    }

    private fun localRoleModels() =
        ModelRole.entries.filter(ModelRole::localGgufSupported).associateWith(container.keyStore::localModelForRole)

    private fun cloudRoleModels() =
        ModelRole.entries.associateWith { container.keyStore.cloudModelForRole(it) }

    fun setLocalRoleModel(role: ModelRole, path: String) {
        if (!role.localGgufSupported) return
        if (path.isNotBlank() && container.modelManager.state.value.discoveredModels.none {
                it.pathOrUri == path && role.acceptsLocalModel(it)
            }) {
            postFeedback(AppLocale.pick("النموذج غير مناسب للمهمة.", "The model is not eligible for this role."))
            return
        }
        container.keyStore.setLocalModelForRole(role, path)
        _engineConfig.update { it.copy(localRoleModels = localRoleModels()) }
    }

    fun setCloudRoleModel(role: ModelRole, baseUrl: String, model: String) {
        val current = EndpointOriginPolicy.normalizeOrigin(container.keyStore.apiBaseUrl)
        if (current.isBlank() || current != EndpointOriginPolicy.normalizeOrigin(baseUrl)) return
        container.keyStore.setCloudModelForRole(role, baseUrl, model)
        _engineConfig.update { it.copy(cloudRoleModels = cloudRoleModels()) }
    }

    private var whisperImportJob: Job? = null

    /** Only reads the selected document. No storage permission and no network needed. */
    fun importWhisperModel(context: Context, uri: Uri) {
        if (whisperImportJob?.isActive == true || uri.scheme != "content") return
        val app = context.applicationContext
        whisperImportJob = scope.launch(Dispatchers.IO) {
            postFeedback(AppLocale.pick("جارٍ استيراد نموذج Whisper محليًا…", "Importing Whisper model on device…"))
            var staged: File? = null
            try {
                val dir = File(app.filesDir, "whisper-models").apply { mkdirs() }
                val target = File.createTempFile("whisper-", ".bin", dir).also { staged = it }
                val limit = 1600L * 1024L * 1024L
                val raw = app.contentResolver.openInputStream(uri) ?: error("Selected file is unreadable")
                raw.buffered().use { input ->
                    val magic = ByteArray(4)
                    java.io.DataInputStream(input).readFully(magic)
                    check(com.privagpt.mobile.ai.speech.SpeechToTextEngine.isValidWhisperMagic(magic)) {
                        "الملف ليس نموذج whisper.cpp GGML (.bin) صالحاً"
                    }
                    target.outputStream().buffered().use { output ->
                        output.write(magic)
                        val buf = ByteArray(128 * 1024)
                        var total = magic.size.toLong()
                        while (true) {
                            ensureActive()
                            val count = input.read(buf)
                            if (count < 0) break
                            total += count
                            check(total <= limit) { "حجم النموذج يتجاوز 1.6 GiB" }
                            output.write(buf, 0, count)
                        }
                        check(total >= 1024 * 1024) { "ملف النموذج غير مكتمل" }
                    }
                }
                setWhisperModelPath(target.absolutePath)
                staged = null
                postFeedback(AppLocale.pick("تم استيراد نموذج Whisper محليًا بنجاح.", "Whisper model imported on device."))
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                val detail = e.message?.take(120).orEmpty()
                postFeedback(AppLocale.pick(
                    "تعذّر استيراد Whisper: ${detail.ifBlank { "اختَر نموذج .bin كامل وتأكد من المساحة." }}",
                    "Whisper import failed: ${detail.ifBlank { "Choose a complete .bin model and check storage." }}"
                ))
            } finally {
                staged?.delete()
            }
        }
    }

    fun setWhisperModelPath(path: String) {
        container.keyStore.selectedWhisperModelPath = path.trim()
        _engineConfig.update { it.copy(selectedWhisperPath = path.trim()) }
    }

    fun updateLocalTuning(ctxSize: Int, threads: Int, gpuLayers: Int, idleUnloadSec: Int) {
        container.keyStore.localContextSize = ctxSize
        container.keyStore.localThreads = threads
        container.keyStore.localGpuLayers = gpuLayers
        container.keyStore.localIdleUnloadSec = idleUnloadSec
        _engineConfig.update {
            it.copy(
                contextSize = ctxSize,
                threads = threads,
                gpuLayers = gpuLayers,
                idleUnloadSec = idleUnloadSec
            )
        }
        scope.launch {
            container.modelManager.applyLiveGenerationParams(container.hardwareProfile.value)
        }
    }

    fun updateGenerationParams(temperature: Float, maxTokens: Int, ctxSize: Int, threads: Int) {
        val ks = container.keyStore
        val cleanTemp = temperature.coerceIn(0.0f, 1.5f)
        val cleanMax = maxTokens.coerceIn(128, 4096)
        val profile = container.hardwareProfile.value
        val cleanCtx = ctxSize.coerceIn(512, maxOf(profile.recommendedContextSize, 4096))
        val cleanThreads = threads.coerceIn(1, profile.cpuCores.coerceAtLeast(1))
        ks.generationTemperature = cleanTemp
        ks.generationMaxTokens = cleanMax
        ks.localContextSize = cleanCtx
        ks.localThreads = cleanThreads
        _engineConfig.update {
            it.copy(
                generationTemperature = cleanTemp,
                generationMaxTokens = cleanMax,
                isCustomMaxTokens = true,
                contextSize = cleanCtx,
                threads = cleanThreads
            )
        }
        scope.launch {
            container.modelManager.applyLiveGenerationParams(profile)
        }
    }

    fun resetGenerationDefaults() {
        val profile = container.refreshHardwareProfile()
        container.keyStore.resetGenerationDefaults()
        val ks = container.keyStore
        _engineConfig.update {
            it.copy(
                generationTemperature = ks.generationTemperature,
                generationMaxTokens = ks.resolvedGenerationMaxTokens(profile),
                isCustomMaxTokens = false,
                contextSize = ks.resolvedLocalContextSize(profile),
                threads = ks.resolvedLocalThreads(profile),
                gpuLayers = ks.resolvedLocalGpuLayers(profile),
                idleUnloadSec = ks.resolvedIdleUnloadSec(profile),
                feedbackMessage = AppLocale.pick(
                    "تمت استعادة إعدادات التوليد الافتراضية",
                    "Restored default generation parameters"
                )
            )
        }
        scope.launch {
            container.modelManager.applyLiveGenerationParams(profile)
        }
    }

    fun setChatDefaultWebSearch(enabled: Boolean) {
        container.keyStore.chatDefaultWebSearch = enabled
        _engineConfig.update { it.copy(chatDefaultWebSearch = enabled) }
    }

    fun setChatShowModelStatusBar(enabled: Boolean) {
        container.keyStore.chatShowModelStatusBar = enabled
        _engineConfig.update { it.copy(chatShowModelStatusBar = enabled) }
    }

    fun setChatAutoSendVoice(enabled: Boolean) {
        container.keyStore.chatAutoSendVoice = enabled
        _engineConfig.update { it.copy(chatAutoSendVoice = enabled) }
    }

    fun computeTempCacheBytes(context: Context): Long {
        fun dirSize(file: File): Long {
            if (!file.exists()) return 0L
            if (file.isFile) return file.length()
            return file.listFiles()?.sumOf { dirSize(it) } ?: 0L
        }
        return runCatching { dirSize(context.cacheDir) }.getOrDefault(0L)
    }

    fun clearTempCacheSafe(context: Context, onComplete: (String) -> Unit = {}) {
        scope.launch(Dispatchers.IO) {
            val cacheRoot = context.cacheDir
            var freedBytes = 0L
            fun purgeChildren(dir: File) {
                dir.listFiles()?.forEach { child ->
                    // Never remove an actively loaded SAF GGUF cache directory while a model is loaded
                    if (child.name == "gguf-saf" && container.modelManager.state.value.loadedModelPath != null) {
                        return@forEach
                    }
                    if (child.isDirectory) {
                        purgeChildren(child)
                        if (child.listFiles().isNullOrEmpty()) runCatching { child.delete() }
                    } else {
                        val len = child.length()
                        if (runCatching { child.delete() }.getOrDefault(false)) {
                            freedBytes += len
                        }
                    }
                }
            }
            runCatching { purgeChildren(cacheRoot) }
            val freedMb = freedBytes / (1024.0 * 1024.0)
            val msg = AppLocale.pick(
                String.format(Locale.US, "تم تنظيف الكاش المؤقت بأمان (%.1f MB)", freedMb),
                String.format(Locale.US, "Safely cleared temporary cache (%.1f MB)", freedMb)
            )
            _engineConfig.update { it.copy(feedbackMessage = msg) }
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                onComplete(msg)
            }
        }
    }

    fun importSafGgufModel(uri: Uri) {
        scope.launch {
            val profile = container.refreshHardwareProfile()
            val res = container.modelManager.importOrSelectSafModel(uri, profile)
            res.onSuccess { info ->
                _engineConfig.update {
                    it.copy(
                        selectedLocalModelPath = container.keyStore.selectedLocalModelPath,
                        feedbackMessage = generationBlock(info)?.let { issue -> AppLocale.pick(issue.ar, issue.en) }
                            ?: "Imported ${info.displayName} (${info.sizeMb}MB, arch=${info.architecture})"
                    )
                }
            }.onFailure { err ->
                _engineConfig.update { it.copy(feedbackMessage = "Import failed: ${err.message}") }
            }
        }
    }

    fun loadSelectedLocalModel() {
        if (_modelUnloadState.value == ModelUnloadState.WAITING) return
        scope.launch {
            val profile = container.refreshHardwareProfile()
            val res = container.modelManager.ensureModelLoaded(container.keyStore.selectedLocalModelPath, profile)
            val note = container.modelManager.state.value.statusNote
            _engineConfig.update {
                it.copy(
                    feedbackMessage = res.fold(
                        onSuccess = { name -> "Loaded & warmed $name in RAM — $note" },
                        onFailure = { err -> err.message }
                    )
                )
            }
        }
    }

    fun unloadLocalModel() {
        val previous = _modelUnloadState.value
        if (previous == ModelUnloadState.WAITING ||
            !_modelUnloadState.compareAndSet(previous, ModelUnloadState.WAITING)) return
        scope.launch {
            try {
                val unloaded = container.modelManager.unloadModel("User requested RAM release", waitForInFlight = true)
                _modelUnloadState.value = if (unloaded) ModelUnloadState.RELEASED
                    else ModelUnloadState.ALREADY_UNLOADED
            } catch (cancelled: CancellationException) {
                _modelUnloadState.value = ModelUnloadState.IDLE
                throw cancelled
            } catch (_: Exception) {
                _modelUnloadState.value = ModelUnloadState.FAILED
            }
        }
    }

    fun testRagQuery(query: String) {
        scope.launch {
            val hits = container.ragStore.query(query, topK = 4)
            _engineConfig.update { it.copy(ragTestResults = hits) }
        }
    }

    fun requestShizukuOrBenchmark() {
        val exec = container.shizukuExecutor
        if (!exec.state.value.userServiceBound) {
            exec.requestPermissionOrBind()
            return
        }
        scope.launch {
            val ms = exec.benchmarkRoundtripMs()
            val ops = exec.grantSelfAppOps()
            container.ramBoostManager.refreshState()
            _benchmarkBanner.value = if (ms != null) {
                "Shizuku Binder RTT: ${String.format(Locale.US, "%.2f", ms)} ms (uid=${exec.state.value.serviceUid}, PROJECT_MEDIA AppOps=${if (ops) "ALLOW" else "pending"})"
            } else {
                "Shizuku not bound yet"
            }
        }
    }

    fun setRamBoostPreset(preset: FreezePreset) {
        container.ramBoostManager.setPreset(preset)
    }

    fun setDeepSuspendIcons(enabled: Boolean) {
        container.ramBoostManager.setDeepSuspendIcons(enabled)
    }

    fun freezeBackgroundForAi(
        preset: FreezePreset = container.ramBoostManager.state.value.selectedPreset,
        deepSuspendIcons: Boolean = container.ramBoostManager.state.value.deepSuspendIcons
    ) {
        if (!container.shizukuExecutor.state.value.userServiceBound) {
            container.shizukuExecutor.requestPermissionOrBind()
            return
        }
        scope.launch {
            container.ramBoostManager.freezeBackgroundApps(preset, deepSuspendIcons)
            container.refreshHardwareProfile()
        }
    }

    fun restoreFrozenApps() {
        if (!container.shizukuExecutor.state.value.userServiceBound) {
            container.shizukuExecutor.requestPermissionOrBind()
            return
        }
        scope.launch {
            container.ramBoostManager.restoreFrozenApps()
            container.refreshHardwareProfile()
        }
    }

    fun stopSecondaryUserOrOpenSettings(userId: Int, onNeedSettingsUi: () -> Unit) {
        scope.launch {
            val res = container.ramBoostManager.tryStopSecondaryUser(userId)
            container.refreshHardwareProfile()
            if (res.isFailure) {
                onNeedSettingsUi()
            }
        }
    }

    fun benchmarkLoadedLocalModel() = localBenchmark.start()
}
