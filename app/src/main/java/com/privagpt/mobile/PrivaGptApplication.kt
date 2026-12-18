package com.privagpt.mobile

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import com.privagpt.mobile.ai.cloud.OpenAiCompatibleClient
import com.privagpt.mobile.ai.local.LocalLlmEngine
import com.privagpt.mobile.ai.local.LocalModelManager
import com.privagpt.mobile.ai.local.ModelDownloadManager
import com.privagpt.mobile.ai.orchestrator.PrivaAgentOrchestrator
import com.privagpt.mobile.ai.provider.AiProvider
import com.privagpt.mobile.ai.provider.CloudOpenAiProvider
import com.privagpt.mobile.ai.provider.HybridRouterProvider
import com.privagpt.mobile.ai.provider.LocalGgufProvider
import com.privagpt.mobile.ai.rag.HybridRagStore
import com.privagpt.mobile.ai.speech.SpeechToTextEngine
import com.privagpt.mobile.core.hardware.HardwareProfile
import com.privagpt.mobile.core.hardware.HardwareProfiler
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.core.hardware.RamBoostManager
import com.privagpt.mobile.core.security.SecureKeyStore
import com.privagpt.mobile.data.db.PrivaDatabase
import com.privagpt.mobile.domain.tools.InstalledAppRegistry
import com.privagpt.mobile.domain.tools.ToolRegistryRepository
import com.privagpt.mobile.shizuku.ShizukuExecutor
import com.privagpt.mobile.features.widgets.WidgetDataHelper
import com.privagpt.mobile.ui.theme.AppLocale
import com.privagpt.mobile.core.privacy.PrivacyFirewall
import com.privagpt.mobile.core.privacy.PrivacyTrace
import com.privagpt.mobile.features.privacy.PrivacyEventEntity
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AppContainer(context: Context) {

    private val appContext = context.applicationContext
    private val initScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Process-lifetime scope for fire-and-forget work that must survive the caller's UI
     * (e.g. injecting rewritten text into another app's field right after its sheet closes).
     */
    val appScope: CoroutineScope
        get() = initScope

    val keyStore: SecureKeyStore by lazy { SecureKeyStore(appContext) }
    val database: PrivaDatabase by lazy { PrivaDatabase.getInstance(appContext) }
    val toolRepository: ToolRegistryRepository by lazy { ToolRegistryRepository(database.toolDao()) }
    val ragStore: HybridRagStore by lazy { HybridRagStore(database.ragDao()) }
    val modelManager: LocalModelManager by lazy { LocalModelManager(appContext, keyStore) }
    val modelDownloadManager: ModelDownloadManager by lazy { ModelDownloadManager(appContext) }
    val localLlmEngine: LocalLlmEngine by lazy { LocalLlmEngine(modelManager) }
    val cloudClient: OpenAiCompatibleClient by lazy { OpenAiCompatibleClient() }
    val speechToTextEngine: SpeechToTextEngine by lazy { SpeechToTextEngine(keyStore, cloudClient) }
    val installedAppRegistry: InstalledAppRegistry by lazy { InstalledAppRegistry(appContext) }
    val shizukuExecutor: ShizukuExecutor by lazy { ShizukuExecutor(appContext) }
    val ramBoostManager: RamBoostManager by lazy { RamBoostManager(appContext, keyStore, shizukuExecutor) }

    val localProvider: LocalGgufProvider by lazy { LocalGgufProvider(keyStore, modelManager, localLlmEngine) }
    val cloudProvider: CloudOpenAiProvider by lazy { CloudOpenAiProvider(keyStore, cloudClient) }
    val hybridProvider: HybridRouterProvider by lazy {
        HybridRouterProvider(keyStore, modelManager, localProvider, cloudProvider)
    }

    val providers: Map<PreferredAiMode, AiProvider> by lazy {
        mapOf(
            PreferredAiMode.LOCAL_GGUF to localProvider,
            PreferredAiMode.CLOUD_OPENAI to cloudProvider,
            PreferredAiMode.HYBRID_LOCAL_CLOUD to hybridProvider,
        )
    }

    val orchestrator: PrivaAgentOrchestrator by lazy {
        PrivaAgentOrchestrator(
            context = appContext,
            keyStore = keyStore,
            toolRepository = toolRepository,
            ragStore = ragStore,
            providers = providers,
            installedAppRegistry = installedAppRegistry,
            shizukuExecutor = shizukuExecutor,
            auditDao = database.auditDao()
        )
    }

    private val _hardwareProfile = MutableStateFlow(HardwareProfiler.profile(appContext))
    val hardwareProfile: StateFlow<HardwareProfile> = _hardwareProfile.asStateFlow()

    init {
        initScope.launch {
            toolRepository.ensureBuiltInsSeeded()
            toolRepository.applyConservativeSafetyDefaultsIfNeeded(keyStore)
            installedAppRegistry.getInstalledApps(forceRefresh = true)
            val embedPath = keyStore.selectedEmbeddingModelPath
            if (embedPath.isNotBlank()) {
                ragStore.initOptionalEmbeddingModel(embedPath)
            }
        }
    }

    fun refreshHardwareProfile(): HardwareProfile {
        val updated = HardwareProfiler.profile(appContext)
        _hardwareProfile.value = updated
        return updated
    }
}

class PrivaGptApplication : Application() {

    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        AppLocale.syncFromContext(this)
        val procName = getProcessName()
        // Main and :core share the local audit. The isolated NPU worker owns no DB.
        if (procName == packageName || procName == "$packageName:core") {
            val events = Channel<Pair<Long, PrivacyTrace>>(64, BufferOverflow.DROP_OLDEST)
            PrivacyFirewall.initialize(this) { events.trySend(System.currentTimeMillis() to it) }
            val auditScope = if (procName == packageName) container.appScope
                else CoroutineScope(SupervisorJob() + Dispatchers.IO)
            auditScope.launch(Dispatchers.IO) {
                for ((time, event) in events) runCatching {
                    PrivaDatabase.getInstance(this@PrivaGptApplication).privacyEventDao().append(PrivacyEventEntity(
                        timestampMs = time, kind = event.kind,
                        channel = if (procName == packageName) event.channel else "core:${event.channel}",
                        origin = event.origin, knownRequestBytes = event.knownRequestBytes,
                        contentType = event.contentType, count = event.count
                    ))
                }
            }
        } else {
            PrivacyFirewall.initialize(this)
        }
    }
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val previous = AppLocale.currentTag()
        if (AppLocale.syncFromContext(this) != previous && getProcessName() == packageName) {
            WidgetDataHelper.refreshAllWidgets(this)
        }
    }
}
