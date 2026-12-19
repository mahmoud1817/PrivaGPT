package com.privagpt.mobile.ai.provider

import com.privagpt.mobile.ai.cloud.OpenAiCompatibleClient
import com.privagpt.mobile.ai.common.AiStreamEvent
import com.privagpt.mobile.ai.local.LocalLlmEngine
import com.privagpt.mobile.ai.local.LocalModelManager
import com.privagpt.mobile.core.hardware.DeviceTier
import com.privagpt.mobile.core.hardware.HardwareProfile
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.ui.theme.AppLocale
import com.privagpt.mobile.core.security.EndpointOriginPolicy
import com.privagpt.mobile.core.security.SecureKeyStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import com.privagpt.mobile.core.privacy.PrivacyFirewall

class LocalGgufProvider(
    private val keyStore: SecureKeyStore,
    private val modelManager: LocalModelManager,
    private val localLlmEngine: LocalLlmEngine
) : AiProvider {

    override val id: String = "local_gguf"
    override val displayName: String = "Local on-device model"

    override fun capabilities(profile: HardwareProfile): ProviderCapabilities = ProviderCapabilities(
        supportsToolCalling = true,
        // This provider can host LiteRT models, which do not use GGUF grammar decoding.
        supportsConstrainedDecoding = false,
        supportsVision = false,
        supportsAudio = false,
        contextLimit = keyStore.resolvedLocalContextSize(profile),
        streaming = true,
        isRemoteCloud = false,
        runtimeKind = "Local text (GGUF / LiteRT)"
    )

    override fun streamGenerate(request: ProviderRequest): Flow<AiStreamEvent> {
        val modelPath = request.localModelPathOverride
            ?: request.modelRole?.let(keyStore::localModelForRole)?.takeIf(String::isNotBlank)
            ?: keyStore.selectedLocalModelPath
        if (request.imageFile != null) {
            return flow { emit(AiStreamEvent.Error(AppLocale.pick("استدلال الصور على الجهاز غير متاح في هذا الإصدار.", "Local image inference is not available in this version."))) }
        }
        val modelIdentity = "$modelPath ${modelManager.state.value.loadedModelName} " +
            modelManager.state.value.discoveredModels.firstOrNull { it.pathOrUri == modelPath }?.displayName.orEmpty()
        val isFunctionGemma = modelIdentity.contains("functiongemma", ignoreCase = true)
        val toolsForSystem = when {
            isFunctionGemma && request.functionGemmaToolsBlock.isNotBlank() -> request.functionGemmaToolsBlock
            request.compactLocalToolsBlock.isNotBlank() -> request.compactLocalToolsBlock
            else -> ""
        }
        val effectiveSystemPrompt = buildString {
            if (isFunctionGemma && toolsForSystem.isNotBlank()) {
                appendLine("You are a model that can do function calling with the following functions")
                append(toolsForSystem)
            } else {
                append(request.systemPrompt)
                if (toolsForSystem.isNotBlank()) {
                    if (isNotEmpty()) append("\n\n")
                    append(toolsForSystem)
                }
            }
        }
        return localLlmEngine.streamGenerate(
            modelPathOrUri = modelPath,
            profile = request.profile,
            systemPrompt = effectiveSystemPrompt,
            contextBlock = request.contextBlock,
            localChatContext = request.localChatContext,
            userPrompt = request.userPrompt,
            history = request.history,
            useStructuredToolSchema = request.tools.isNotEmpty(),
            resetContextBeforeRun = request.resetContextBeforeRun || request.modelRole != null
        ).onEach { event ->
            if (event is AiStreamEvent.Completed) {
                PrivacyFirewall.local(if (modelPath.substringBeforeLast('?').endsWith(".litertlm", ignoreCase = true)) "litert_lm" else "local_model")
            }
        }
    }

    override suspend fun testConnection(profile: HardwareProfile): ProviderHealthResult {
        val start = System.currentTimeMillis()
        val selected = keyStore.selectedLocalModelPath
        if (selected.isBlank()) {
            return ProviderHealthResult(
                ok = false,
                latencyMs = 0L,
                message = "No local model selected. Import a .gguf or .litertlm model in AI Engine.",
                errorKind = ProviderErrorKind.MODEL_NOT_FOUND
            )
        }
        val res = modelManager.ensureModelLoaded(selected, profile)
        val dt = System.currentTimeMillis() - start
        return res.fold(
            onSuccess = { name ->
                ProviderHealthResult(ok = true, latencyMs = dt, message = "Local model ready: $name (${dt}ms)")
            },
            onFailure = { err ->
                val (kind, msg) = ProviderErrorClassifier.classifyThrowable(err)
                ProviderHealthResult(ok = false, latencyMs = dt, message = msg, errorKind = kind)
            }
        )
    }

    override fun cancel() {
        localLlmEngine.cancelGeneration()
    }
}

class CloudOpenAiProvider(
    private val keyStore: SecureKeyStore,
    private val cloudClient: OpenAiCompatibleClient
) : AiProvider {

    override val id: String = "cloud_openai"
    override val displayName: String = "Cloud API (OpenAI-Compatible)"

    override fun capabilities(profile: HardwareProfile): ProviderCapabilities {
        val base = keyStore.apiBaseUrl
        val isLocal = ProviderErrorClassifier.isLocalOrLanUrl(base)
        val isGoogleStudio = com.privagpt.mobile.core.security.GeminiStudioEndpoint.isGoogleOrigin(base)
        val modelLower = keyStore.apiModel.lowercase()
        return ProviderCapabilities(
            supportsToolCalling = true,
            supportsConstrainedDecoding = false,
            supportsVision = isGoogleStudio || looksVisionCapable(modelLower),
            supportsAudio = isGoogleStudio ||
                modelLower.contains("gemini") || modelLower.contains("audio"),
            contextLimit = 32_768,
            streaming = true,
            isRemoteCloud = !isLocal,
            runtimeKind = when {
                isLocal -> "Self-Hosted LAN / Ollama"
                isGoogleStudio -> "Google AI Studio (OpenAI-Compatible)"
                else -> "OpenAI-Compatible API"
            }
        )
    }

    fun supportsAssignedVision(): Boolean {
        val base = keyStore.apiBaseUrl.trim()
        val assigned = keyStore.cloudModelForRole(com.privagpt.mobile.ai.common.ModelRole.VISION, base)
        return assigned.isNotBlank() || looksVisionCapable(keyStore.apiModel) || keyStore.apiModel.isNotBlank()
    }

    private fun looksVisionCapable(modelId: String): Boolean {
        val lower = modelId.lowercase()
        return lower.contains("gemini") || lower.contains("gpt-4") || lower.contains("gpt-5") ||
            lower.contains("o1") || lower.contains("o3") || lower.contains("o4") ||
            lower.contains("claude") || lower.contains("vision") || lower.contains("vl") ||
            lower.contains("pixtral") || lower.contains("gemma-3") || lower.contains("gemma-4") ||
            lower.contains("llava") || lower.contains("molmo") || lower.contains("minicpm") ||
            lower.contains("kimi") || lower.contains("nova") || lower.contains("omni")
    }

    override fun streamGenerate(request: ProviderRequest): Flow<AiStreamEvent> {
        if (request.localChatContext != null) {
            return flow { emit(AiStreamEvent.Error(AppLocale.pick("سياق المحادثة الخاص يبقى على الجهاز فقط.", "Private chat context is local-only."))) }
        }
        val base = keyStore.apiBaseUrl.trim()
        EndpointOriginPolicy.validateRequestTransport(base)?.let { message ->
            return flow { emit(AiStreamEvent.Error(message)) }
        }
        if (request.expectedCloudBaseUrl != null &&
            base.trimEnd('/') != request.expectedCloudBaseUrl.trim().trimEnd('/')) {
            return flow { emit(AiStreamEvent.Error(AppLocale.pick("تغيّر عنوان الـ API. راجع الوجهة الجديدة ووافق عليها قبل الإرسال.", "The API endpoint changed. Review and approve the new destination before sending."))) }
        }
        val apiKey = keyStore.getApiKeyForUrl(base)
        val model = request.modelRole?.let { keyStore.cloudModelForRole(it, base) }?.takeIf(String::isNotBlank)
            ?: keyStore.apiModel
        val effectiveBase = OpenAiCompatibleClient.resolveEffectiveEndpoint(base, apiKey).first
        if (EndpointOriginPolicy.normalizeOrigin(effectiveBase) != EndpointOriginPolicy.normalizeOrigin(base)) {
            return flow { emit(AiStreamEvent.Error(AppLocale.pick(
                "المفتاح لا يطابق المزود الذي وافقت عليه. اختر المزود الصحيح وأعد الإرسال.",
                "The key does not match the approved provider. Select the correct provider and send again."
            ))) }
        }
        if (request.expectedCloudModel != null && model != request.expectedCloudModel) {
            return flow { emit(AiStreamEvent.Error(AppLocale.pick(
                "تغيّر النموذج السحابي. راجع الوجهة وأعد الموافقة قبل الإرسال.",
                "The cloud model changed. Review the destination and approve again before sending."
            ))) }
        }
        if (model.isBlank()) {
            return flow { emit(AiStreamEvent.Error(AppLocale.pick("اختر نموذجًا سحابيًا من إعدادات محرك الذكاء الاصطناعي.", "Select a cloud model in AI Engine settings."))) }
        }
        if (apiKey.isBlank() && !ProviderErrorClassifier.isLocalOrLanUrl(base)) {
            return flow {
                emit(AiStreamEvent.Error(AppLocale.pick("HTTP 401: مفتاح API غير موجود. أضف مفتاحًا لمزوّد السحابة المختار.", "HTTP 401: Missing API key. Configure a key for the selected Cloud API provider.")))
            }
        }
        val fullUserPrompt = buildString {
            if (request.contextBlock.isNotBlank()) {
                appendLine(request.contextBlock)
                appendLine()
            }
            append(request.userPrompt)
        }
        return cloudClient.streamChat(
            baseUrl = base,
            apiKey = apiKey,
            model = model,
            systemPrompt = request.systemPrompt,
            userPrompt = fullUserPrompt,
            history = request.history,
            toolsArray = request.openAiToolsJson,
            imageJpegFile = request.imageFile,
            temperature = keyStore.generationTemperature.toDouble(),
            maxTokens = keyStore.generationMaxTokens.takeIf { it > 0 }
        )
    }

    override suspend fun testConnection(profile: HardwareProfile): ProviderHealthResult {
        return cloudClient.testConnection(
            baseUrl = keyStore.apiBaseUrl,
            apiKey = keyStore.apiKey,
            model = keyStore.apiModel
        )
    }

    override fun cancel() = Unit
}

/**
 * Hybrid selects Local or Cloud before sending. Only eligible ordinary text can route to Cloud.
 * Tool planning, file/screen context and recognized secrets stay local. Images require a separate
 * explicit handoff. A failed local request is never retried remotely.
 */
class HybridRouterProvider(
    private val keyStore: SecureKeyStore,
    private val modelManager: LocalModelManager,
    private val localProvider: LocalGgufProvider,
    private val cloudProvider: CloudOpenAiProvider
) : AiProvider {

    override val id: String = "hybrid_local_cloud"
    override val displayName: String = "Hybrid (Local or Cloud)"

    override fun capabilities(profile: HardwareProfile): ProviderCapabilities {
        val cloudCap = cloudProvider.capabilities(profile)
        return cloudCap.copy(
            supportsConstrainedDecoding = false,
            runtimeKind = "Hybrid (Local or Cloud)"
        )
    }

    private fun shouldPreferLocal(request: ProviderRequest): Boolean {
        // A chosen local override or task assignment always stays local.
        val localOverride = request.localModelPathOverride
            ?: request.modelRole?.let(keyStore::localModelForRole)?.takeIf(String::isNotBlank)
        if (!localOverride.isNullOrBlank()) return true
        if (keyStore.selectedLocalModelPath.isBlank()) return false
        val totalChars = request.userPrompt.length + request.contextBlock.length
        // On Entry phones, only keep short single-shot requests local and escalate heavy context to cloud
        if (request.profile.tier == DeviceTier.ENTRY && totalChars > 1400) return false
        if (totalChars > 3200) return false
        return true
    }

    private fun isCloudConfigured(request: ProviderRequest? = null): Boolean {
        val base = keyStore.apiBaseUrl.trim()
        val model = request?.modelRole?.let { keyStore.cloudModelForRole(it, base) }.orEmpty().ifBlank { keyStore.apiModel }
        return EndpointOriginPolicy.validateRequestTransport(base) == null && model.isNotBlank() &&
            (keyStore.apiKey.isNotBlank() || ProviderErrorClassifier.isLocalOrLanUrl(base))
    }

    override fun streamGenerate(request: ProviderRequest): Flow<AiStreamEvent> = flow {
        if (request.localChatContext != null) {
            emit(AiStreamEvent.Error("Private chat context requires direct local dispatch."))
            return@flow
        }
        val localOverride = request.localModelPathOverride
            ?: request.modelRole?.let(keyStore::localModelForRole)?.takeIf(String::isNotBlank)
        val localConfigured = !localOverride.isNullOrBlank() || keyStore.selectedLocalModelPath.isNotBlank()
        val localOnly = PrivacyFirewall.isBlocked()
        // Tool schemas may embed installed apps and capability data; Hybrid plans them on-device.
        val needsLocalToolPlanning = request.tools.isNotEmpty()
        val privateContent = HybridPrivacyBoundary.containsPrivateMaterial(
            screenAttached = request.screenSnapshot != null,
            localExcerpts = request.contextBlock,
            prompt = request.userPrompt,
            recentTurns = request.history.map { it.content }
        )
        val privateMaterial = privateContent || needsLocalToolPlanning
        val decision = HybridPrivacyBoundary.decide(
            privateMaterial = privateMaterial,
            imageAttached = request.imageFile != null,
            preferLocal = shouldPreferLocal(request),
            localConfigured = localConfigured,
            cloudConfigured = !localOnly && !privateMaterial && request.imageFile == null && isCloudConfigured(request),
            requiredBackend = request.requiredHybridBackend,
            localOnly = localOnly
        )
        val explanation = when {
            needsLocalToolPlanning && !privateContent && decision.explanation == HybridRouteExplanation.DEVICE_FOR_PRIVACY ->
                HybridRouteExplanation.DEVICE_FOR_TOOL_PLANNING
            needsLocalToolPlanning && !privateContent && decision.explanation == HybridRouteExplanation.BLOCKED_PRIVATE ->
                HybridRouteExplanation.BLOCKED_TOOL_PLANNING
            else -> decision.explanation
        }
        request.onHybridRouteDecided?.invoke(explanation)
        when (val selected = decision.target) {
            HybridPrivacyBoundary.Target.LOCAL -> {
                request.onBackendSelected?.invoke(PreferredAiMode.LOCAL_GGUF)
                // Fail closed: local errors are never retried remotely.
                localProvider.streamGenerate(request).collect { emit(it) }
            }
            HybridPrivacyBoundary.Target.CLOUD -> {
                request.onBackendSelected?.invoke(PreferredAiMode.CLOUD_OPENAI)
                cloudProvider.streamGenerate(request).collect { emit(it) }
            }
            else -> {
                val message = when (selected) {
                    HybridPrivacyBoundary.Target.LOCAL_REQUIRED -> if (explanation == HybridRouteExplanation.BLOCKED_TOOL_PLANNING) AppLocale.pick(
                        "الوضع الهجين يخطط لاستخدام الأدوات على الجهاز فقط. اختَر نموذجًا محليًا؛ لم يُرسل الطلب.",
                        "Hybrid plans tool use on-device only. Choose a local model; nothing was sent."
                    ) else if (localOnly) AppLocale.pick(
                        "وضع محلي فقط مفعّل. اختَر نموذجًا على الجهاز.",
                        "Local-only mode is on. Select an on-device model."
                    ) else AppLocale.pick(
                        "الطلب فيه سياق خاص ومحتاج نموذجًا محليًا. لم تُرسل البيانات للسحابة.",
                        "This request contains private context and needs a local model. Nothing was sent to the cloud."
                    )
                    HybridPrivacyBoundary.Target.IMAGE_REVIEW_REQUIRED -> AppLocale.pick(
                        "راجع وجهة إرسال الصورة من زر الإرفاق. لم تُرسل الصورة.",
                        "Review the image destination from the attachment control. The image was not sent."
                    )
                    HybridPrivacyBoundary.Target.ROUTE_CHANGED -> AppLocale.pick(
                        "مسار الطلب السابق لم يعد متاحًا. أرسل طلبًا جديدًا بعد مراجعة الإعدادات.",
                        "The previous request route is no longer available. Review settings and send a new request."
                    )
                    else -> AppLocale.pick(
                        "اضبط نموذجًا محليًا أو خدمة سحابية للوضع الهجين.",
                        "Hybrid mode requires a configured local model or cloud provider."
                    )
                }
                emit(AiStreamEvent.Error(message))
            }
        }
    }

    override suspend fun testConnection(profile: HardwareProfile): ProviderHealthResult {
        val cloudOk = if (isCloudConfigured()) cloudProvider.testConnection(profile) else null
        val localConfigured = keyStore.selectedLocalModelPath.isNotBlank()
        return when {
            cloudOk != null && cloudOk.ok -> ProviderHealthResult(
                ok = true,
                latencyMs = cloudOk.latencyMs,
                message = "Hybrid ready • Cloud OK (${cloudOk.latencyMs}ms) • Local: ${if (localConfigured) "configured" else "optional"}"
            )
            localConfigured -> ProviderHealthResult(
                ok = true,
                latencyMs = 0L,
                message = "Hybrid (Offline-only) • Local configured${cloudOk?.let { " • Cloud: ${it.errorKind.badge}" }.orEmpty()}"
            )
            cloudOk != null -> cloudOk
            else -> ProviderHealthResult(
                ok = false,
                latencyMs = 0L,
                message = "Configure a local model and/or Cloud API key to use Hybrid mode.",
                errorKind = ProviderErrorKind.BAD_KEY
            )
        }
    }

    override fun cancel() {
        localProvider.cancel()
        cloudProvider.cancel()
    }
}
