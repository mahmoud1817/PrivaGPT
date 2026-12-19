package com.privagpt.mobile.ai.provider

import com.privagpt.mobile.ai.local.LocalChatContext
import com.privagpt.mobile.ai.common.AiStreamEvent
import com.privagpt.mobile.ai.common.ChatTurn
import com.privagpt.mobile.core.hardware.HardwareProfile
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.core.perception.ScreenSnapshot
import com.privagpt.mobile.core.privacy.PrivacyTransportBlockedException
import com.privagpt.mobile.data.db.ToolEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonArray
import java.io.File
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.util.Locale

enum class ProviderErrorKind(val badge: String) {
    NONE("OK"),
    OFFLINE("Offline"),
    PRIVACY_BLOCKED("Local-only mode"),
    BAD_KEY("Invalid Key"),
    QUOTA_EXCEEDED("Quota / Rate Limit"),
    MODEL_NOT_FOUND("Model Not Found"),
    TIMEOUT("Timeout"),
    LOCAL_OOM("Insufficient RAM"),
    SERVER_ERROR("Server Error"),
    UNKNOWN("Error")
}

data class ProviderCapabilities(
    val supportsToolCalling: Boolean,
    val supportsConstrainedDecoding: Boolean,
    val supportsVision: Boolean,
    val supportsAudio: Boolean,
    val contextLimit: Int,
    val streaming: Boolean,
    val isRemoteCloud: Boolean,
    val runtimeKind: String
)

data class ProviderHealthResult(
    val ok: Boolean,
    val latencyMs: Long,
    val message: String,
    val errorKind: ProviderErrorKind = if (ok) ProviderErrorKind.NONE else ProviderErrorKind.UNKNOWN
)

data class ProviderRequest(
    val systemPrompt: String,
    val contextBlock: String,
    val userPrompt: String,
    val history: List<ChatTurn> = emptyList(),
    val tools: List<ToolEntity> = emptyList(),
    val openAiToolsJson: JsonArray? = null,
    val compactLocalToolsBlock: String = "",
    val functionGemmaToolsBlock: String = "",
    val screenSnapshot: ScreenSnapshot? = null,
    val imageFile: File? = null,
    val profile: HardwareProfile,
    val resetContextBeforeRun: Boolean = true,
    val localModelPathOverride: String? = null,
    val modelRole: com.privagpt.mobile.ai.common.ModelRole? = null,
    val expectedCloudBaseUrl: String? = null,
    val onBackendSelected: ((PreferredAiMode) -> Unit)? = null,
    val onHybridRouteDecided: ((HybridRouteExplanation) -> Unit)? = null,
    val requiredHybridBackend: PreferredAiMode? = null,
    val localChatContext: LocalChatContext? = null,
    val expectedCloudModel: String? = null
)


/**
 * Single pluggable provider contract for local runtimes (llama.cpp / future LiteRT-LM plugin),
 * OpenAI-compatible cloud APIs, and hybrid local+cloud routing.
 */
interface AiProvider {
    val id: String
    val displayName: String
    fun capabilities(profile: HardwareProfile): ProviderCapabilities
    fun streamGenerate(request: ProviderRequest): Flow<AiStreamEvent>
    suspend fun testConnection(profile: HardwareProfile): ProviderHealthResult
    fun cancel()
}

/**
 * Pure error & endpoint classifier (JVM-testable) providing clear UI error states
 * and distinguishing local/LAN self-hosted servers from remote cloud providers.
 */
object ProviderErrorClassifier {

    fun isLocalOrLanUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return false
        val host = extractHost(trimmed).lowercase(Locale.ROOT)
        if (host.isBlank()) return false
        val bareHost = host.removePrefix("[").removeSuffix("]").removeSuffix(".")
        if (bareHost == "localhost" || bareHost == "::1" || bareHost.endsWith(".local")) return true
        val parts = bareHost.split('.')
        if (parts.size != 4 || parts.any {
            it.isEmpty() || it.length > 3 || it.any { c -> c !in '0'..'9' } ||
                (it.length > 1 && it.startsWith('0'))
        }) return false
        val octets = parts.map(String::toInt)
        if (octets.any { it !in 0..255 }) return false
        return octets[0] == 127 || octets[0] == 10 ||
            (octets[0] == 192 && octets[1] == 168) ||
            (octets[0] == 172 && octets[1] in 16..31)
    }

    fun extractHost(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return ""
        val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        return runCatching { URI(withScheme).host.orEmpty() }.getOrDefault("")
    }

    fun classifyHttpError(code: Int, rawBody: String): Pair<ProviderErrorKind, String> {
        val snippet = rawBody.replace(Regex("\\s+"), " ").trim().take(220)
        return when (code) {
            401, 403 -> ProviderErrorKind.BAD_KEY to
                "Invalid or unauthorized API key (HTTP $code). Verify your key in Engine settings.${if (snippet.isNotBlank()) " [$snippet]" else ""}"
            404 -> ProviderErrorKind.MODEL_NOT_FOUND to
                "Model or endpoint not found (HTTP 404). Check Model ID & Base URL.${if (snippet.isNotBlank()) " [$snippet]" else ""}"
            429 -> ProviderErrorKind.QUOTA_EXCEEDED to
                "Quota exceeded or rate limited (HTTP 429). Retry shortly or switch to Local Offline mode.${if (snippet.isNotBlank()) " [$snippet]" else ""}"
            in 500..599 -> ProviderErrorKind.SERVER_ERROR to
                "Provider server error (HTTP $code). Retry in a moment.${if (snippet.isNotBlank()) " [$snippet]" else ""}"
            else -> ProviderErrorKind.UNKNOWN to "HTTP $code: $snippet"
        }
    }

    fun classifyThrowable(err: Throwable): Pair<ProviderErrorKind, String> {
        val msg = err.message.orEmpty()
        return when {
            err is PrivacyTransportBlockedException -> ProviderErrorKind.PRIVACY_BLOCKED to PrivacyTransportBlockedException.MESSAGE
            err is OutOfMemoryError -> ProviderErrorKind.LOCAL_OOM to
                "Out of memory while running local model. Pick a smaller model or switch to Cloud / Hybrid."
            err is UnknownHostException || msg.contains("Unable to resolve host", ignoreCase = true) ||
                msg.contains("No address associated", ignoreCase = true) -> ProviderErrorKind.OFFLINE to
                "Offline or DNS unreachable. Check your internet connection or switch to Local Offline AI."
            err is SocketTimeoutException || msg.contains("timeout", ignoreCase = true) -> ProviderErrorKind.TIMEOUT to
                "Request timed out. The server took too long to respond."
            msg.contains("Failed to connect", ignoreCase = true) ||
                msg.contains("Connection refused", ignoreCase = true) -> ProviderErrorKind.OFFLINE to
                "Could not connect to the configured endpoint. If using Ollama/LAN, ensure the server is running."
            else -> ProviderErrorKind.UNKNOWN to (msg.ifBlank { err.javaClass.simpleName })
        }
    }

    fun isRetryableHttpCode(code: Int): Boolean = code in setOf(429, 502, 503, 504)

}
