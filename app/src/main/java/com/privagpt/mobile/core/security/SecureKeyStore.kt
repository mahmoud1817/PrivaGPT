package com.privagpt.mobile.core.security

import com.privagpt.mobile.ai.common.ModelRole

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.privagpt.mobile.core.hardware.HardwareProfile
import com.privagpt.mobile.core.hardware.PreferredAiMode
import android.security.keystore.KeyPermanentlyInvalidatedException
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class CloudConfigRevisionTracker(
    initialRevision: Long = 0L,
    private val persist: (Long) -> Unit = {}
) {
    private val lock = Any()
    private val _revision = MutableStateFlow(initialRevision.coerceAtLeast(0L))
    val flow: StateFlow<Long> = _revision.asStateFlow()
    val current: Long
        get() = _revision.value

    fun bump(): Long = synchronized(lock) {
        val next = (_revision.value + 1L).coerceAtLeast(1L)
        persist(next)
        _revision.value = next
        next
    }
}

enum class ApiPreset(
    val displayName: String,
    val baseUrl: String
) {
    GEMINI_OPENAI(
        displayName = "Google AI Studio (Gemini)",
        baseUrl = GeminiStudioEndpoint.BASE_URL
    ),
    LOCAL_OLLAMA(
        displayName = "Private Server / Ollama / LAN",
        baseUrl = "http://127.0.0.1:11434/v1"
    ),
    OPENROUTER(
        displayName = "OpenRouter / TokenRouter",
        baseUrl = "https://openrouter.ai/api/v1"
    ),
    OPENAI(
        displayName = "OpenAI",
        baseUrl = "https://api.openai.com/v1"
    ),
    GROQ(
        displayName = "Groq (Fast + Whisper STT)",
        baseUrl = "https://api.groq.com/openai/v1"
    )
}

/**
 * Settings store.
 * - Only the API key lives in Android-Keystore-encrypted prefs (lazy, so Tink never blocks startup).
 * - Non-secret settings live in plain private prefs: fast reads and safe to read from the `:core`
 *   VoiceInteraction process without racing Tink keyset creation across processes.
 */
@Suppress("DEPRECATION")
class SecureKeyStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = appContext.getSharedPreferences(PUBLIC_PREFS, Context.MODE_PRIVATE)
    private val credentialLock = Any()
    private val slotFile by lazy { File(appContext.noBackupFilesDir, "api_credentials.active") }
    private var openedSlot: String? = null
    private var openedStore: OriginCredentialStore? = null
    private val cachedKeysByOrigin = mutableMapOf<String, String>()
    private val _credentialStatus = MutableStateFlow(CredentialStorageStatus.AVAILABLE)
    val credentialStatus = _credentialStatus.asStateFlow()
    val credentialStorageUnavailable: Boolean
        get() = _credentialStatus.value != CredentialStorageStatus.AVAILABLE
    private val cloudConfigRevisionTracker = CloudConfigRevisionTracker(
        initialRevision = prefs.getLong(KEY_CLOUD_CONFIG_REVISION, 0L),
        persist = { next -> prefs.edit { putLong(KEY_CLOUD_CONFIG_REVISION, next) } }
    )
    val cloudConfigRevisionFlow: StateFlow<Long> = cloudConfigRevisionTracker.flow
    val cloudConfigRevision: Long
        get() = cloudConfigRevisionTracker.current

    private fun selectedSlot(): String = try {
        Files.newInputStream(slotFile.toPath()).use { input ->
            val bytes = ByteArray(33)
            var count = 0
            while (count < bytes.size) {
                val read = input.read(bytes, count, bytes.size - count)
                if (read < 0) break
                count += read
            }
            val slot = String(bytes, 0, count, Charsets.US_ASCII)
            check(SLOT_PATTERN.matches(slot)) { "Invalid encrypted credential store marker" }
            slot
        }
    } catch (_: NoSuchFileException) {
        PRIMARY_SLOT
    }

    private fun buildEncrypted(slot: String): SharedPreferences {
        val name = if (slot == PRIMARY_SLOT) SECURE_PREFS else "${SECURE_PREFS}_$slot"
        val builder = if (slot == PRIMARY_SLOT) MasterKey.Builder(appContext)
            else MasterKey.Builder(appContext, "priva_api_recovery_$slot")
        val masterKey = builder.setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        return EncryptedSharedPreferences.create(
            appContext, name, masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    private fun openStore(slot: String, force: Boolean = false): OriginCredentialStore {
        if (!force && openedSlot == slot) openedStore?.let { return it }
        discardHandle()
        val securePrefs = buildEncrypted(slot)
        // Force decrypt on an explicit probe; never display, serialize, or log its result.
        if (force) securePrefs.all.size
        val store = OriginCredentialStore(
            read = { key -> securePrefs.getString(key, null) },
            write = { key, value ->
                val editor = securePrefs.edit()
                if (value == null) editor.remove(key) else editor.putString(key, value)
                check(editor.commit()) { "Could not persist the encrypted credential" }
            }
        )
        // Never copy stale secrets out of an earlier slot after credential recovery.
        if (slot == PRIMARY_SLOT) store.migrateLegacyKeyIfNeeded(apiBaseUrl)
        openedSlot = slot
        openedStore = store
        return store
    }

    private fun discardHandle() {
        openedSlot = null
        openedStore = null
        cachedKeysByOrigin.clear()
    }

    private fun markCredentialError(error: Exception) {
        discardHandle()
        _credentialStatus.value = credentialFailureStatus(error) { it is KeyPermanentlyInvalidatedException }
    }

    fun retryCredentialStorage(): CredentialStorageStatus = synchronized(credentialLock) {
        try {
            openStore(selectedSlot(), force = true)
            _credentialStatus.value = CredentialStorageStatus.AVAILABLE
        } catch (error: Exception) {
            markCredentialError(error)
        }
        _credentialStatus.value
    }

    /** No deletion, no background recovery, no creation unless the current slot still fails permanently. */
    fun startFreshCredentialStorage(confirmed: Boolean): Boolean = synchronized(credentialLock) {
        if (!confirmed || _credentialStatus.value != CredentialStorageStatus.PERMANENTLY_INVALIDATED ||
            Application.getProcessName() != appContext.packageName) return@synchronized false
        try {
            // Other processes only read the atomic pointer, and do not activate a recovery slot.
            RandomAccessFile(File(slotFile.parentFile, "api_credentials.recovery.lock"), "rw").use { lock ->
                lock.channel.lock().use {
                    val rotated = CredentialStoreRecovery(
                        statusAfterReopen = ::retryCredentialStorage,
                        newSlot = { UUID.randomUUID().toString().replace("-", "") },
                        initializeFresh = { slot ->
                            val fresh = buildEncrypted(slot)
                            check(fresh.all.isEmpty() && fresh.edit().commit()) { "Could not initialize a fresh credential store" }
                        },
                        activateFresh = { slot ->
                            val temp = File.createTempFile("api-credentials-", ".pending", slotFile.parentFile)
                            try {
                                FileOutputStream(temp).use { stream ->
                                    stream.write(slot.toByteArray(Charsets.US_ASCII))
                                    stream.fd.sync()
                                }
                                Files.move(temp.toPath(), slotFile.toPath(),
                                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                            } finally {
                                temp.delete()
                            }
                        }
                    ).afterConfirmation(confirmed = true)
                    if (rotated) {
                        discardHandle()
                        _credentialStatus.value = CredentialStorageStatus.AVAILABLE
                    }
                    rotated
                }
            }
        } catch (_: Exception) {
            false
        }
    }

    var apiKey: String
        get() = getApiKeyForUrl(apiBaseUrl)
        set(value) {
            setApiKeyForUrl(apiBaseUrl, value)
        }

    fun getApiKeyForUrl(url: String): String {
        val origin = EndpointOriginPolicy.normalizeOrigin(url)
        if (origin.isBlank()) return ""
        return synchronized(credentialLock) {
            try {
                val slot = selectedSlot()
                if (openedSlot == slot && !credentialStorageUnavailable) {
                    cachedKeysByOrigin[origin]?.let { return@synchronized it }
                }
                openStore(slot).getKey(origin).also {
                    if (it.isNotBlank()) cachedKeysByOrigin[origin] = it else cachedKeysByOrigin.remove(origin)
                    _credentialStatus.value = CredentialStorageStatus.AVAILABLE
                }
            } catch (error: Exception) {
                markCredentialError(error)
                ""
            }
        }
    }

    fun setApiKeyForUrl(url: String, value: String): Boolean {
        val origin = EndpointOriginPolicy.normalizeOrigin(url)
        if (origin.isBlank()) return false
        val clean = EndpointOriginPolicy.sanitizeApiKey(value)
        return synchronized(credentialLock) {
            try {
                openStore(selectedSlot()).setKey(origin, clean)
                if (clean.isBlank()) cachedKeysByOrigin.remove(origin) else cachedKeysByOrigin[origin] = clean
                _credentialStatus.value = CredentialStorageStatus.AVAILABLE
                cloudConfigRevisionTracker.bump()
                true
            } catch (error: Exception) {
                markCredentialError(error)
                false
            }
        }
    }

    fun hasApiKeyForUrl(url: String): Boolean = getApiKeyForUrl(url).isNotBlank()

    fun clearApiKeyForUrl(url: String) = setApiKeyForUrl(url, "")

    fun configuredPresetOrigins(): Set<String> = buildSet {
        ApiPreset.entries.forEach { preset ->
            val origin = EndpointOriginPolicy.normalizeOrigin(preset.baseUrl)
            if (origin.isNotBlank() && hasApiKeyForUrl(preset.baseUrl)) {
                add(origin)
            }
        }
        val activeOrigin = EndpointOriginPolicy.normalizeOrigin(apiBaseUrl)
        if (activeOrigin.isNotBlank() && hasApiKeyForUrl(apiBaseUrl)) {
            add(activeOrigin)
        }
    }

    fun getSavedModelForUrl(url: String): String? {
        val key = EndpointOriginPolicy.storageKeyForOrigin(
            EndpointOriginPolicy.normalizeOrigin(url),
            prefix = "api_model_origin_"
        )
        if (key.isBlank()) return null
        return prefs.getString(key, null)?.takeIf { it.isNotBlank() }
    }

    fun setSavedModelForUrl(url: String, model: String) {
        val key = EndpointOriginPolicy.storageKeyForOrigin(
            EndpointOriginPolicy.normalizeOrigin(url),
            prefix = "api_model_origin_"
        )
        if (key.isBlank()) return
        val trimmed = model.trim()
        prefs.edit {
            if (trimmed.isBlank()) remove(key) else putString(key, trimmed)
        }
        cloudConfigRevisionTracker.bump()
    }

    var activeAiMode: PreferredAiMode
        get() = PreferredAiMode.fromStoredPreference(prefs.getString(KEY_ACTIVE_MODE, null))
        set(value) {
            prefs.edit { putString(KEY_ACTIVE_MODE, value.name) }
            cloudConfigRevisionTracker.bump()
        }

    var apiBaseUrl: String
        get() = prefs.getString(KEY_API_BASE_URL, ApiPreset.GEMINI_OPENAI.baseUrl).orEmpty()
        set(value) {
            prefs.edit { putString(KEY_API_BASE_URL, value.trim()) }
            cloudConfigRevisionTracker.bump()
        }

    var apiModel: String
        get() = prefs.getString(KEY_API_MODEL, "").orEmpty()
        set(value) {
            prefs.edit { putString(KEY_API_MODEL, value.trim()) }
            cloudConfigRevisionTracker.bump()
        }

    fun localModelForRole(role: ModelRole): String =
        if (role.localGgufSupported) prefs.getString("role_gguf_${role.preferenceId}", "").orEmpty() else ""

    fun setLocalModelForRole(role: ModelRole, path: String) {
        require(role.localGgufSupported)
        val key = "role_gguf_${role.preferenceId}"
        prefs.edit { if (path.isBlank()) remove(key) else putString(key, path) }
    }

    fun cloudModelForRole(role: ModelRole, baseUrl: String = apiBaseUrl): String {
        val key = EndpointOriginPolicy.storageKeyForOrigin(
            EndpointOriginPolicy.normalizeOrigin(baseUrl), "role_api_${role.preferenceId}_"
        )
        return if (key.isBlank()) "" else prefs.getString(key, "").orEmpty()
    }

    fun setCloudModelForRole(role: ModelRole, baseUrl: String, model: String) {
        val key = EndpointOriginPolicy.storageKeyForOrigin(
            EndpointOriginPolicy.normalizeOrigin(baseUrl), "role_api_${role.preferenceId}_"
        )
        if (key.isBlank()) return
        prefs.edit { if (model.isBlank()) remove(key) else putString(key, model.trim().take(250)) }
        cloudConfigRevisionTracker.bump()
    }

    fun importedSafModels(): Set<String> = prefs.getStringSet("local_saf_models", emptySet()).orEmpty().toSet()

    @Synchronized
    fun addImportedSafModel(path: String) {
        if (path.startsWith("content://")) prefs.edit { putStringSet("local_saf_models", importedSafModels() + path) }
    }

    @Synchronized
    fun removeImportedSafModel(path: String) {
        prefs.edit { putStringSet("local_saf_models", importedSafModels() - path) }
    }

    var selectedLocalModelPath: String
        get() = prefs.getString(KEY_LOCAL_MODEL_PATH, "").orEmpty()
        set(value) = prefs.edit { putString(KEY_LOCAL_MODEL_PATH, value) }

    var selectedEmbeddingModelPath: String
        get() = prefs.getString(KEY_EMBED_MODEL_PATH, "").orEmpty()
        set(value) = prefs.edit { putString(KEY_EMBED_MODEL_PATH, value) }

    var selectedWhisperModelPath: String
        get() = prefs.getString(KEY_WHISPER_MODEL_PATH, "").orEmpty()
        set(value) = prefs.edit { putString(KEY_WHISPER_MODEL_PATH, value) }

    var localContextSize: Int
        get() = prefs.getInt(KEY_LOCAL_CTX, -1)
        set(value) = prefs.edit { putInt(KEY_LOCAL_CTX, value) }

    var localThreads: Int
        get() = prefs.getInt(KEY_LOCAL_THREADS, -1)
        set(value) = prefs.edit { putInt(KEY_LOCAL_THREADS, value) }

    var localGpuLayers: Int
        get() = prefs.getInt(KEY_LOCAL_GPU_LAYERS, -1)
        set(value) = prefs.edit { putInt(KEY_LOCAL_GPU_LAYERS, value) }

    var localIdleUnloadSec: Int
        get() = prefs.getInt(KEY_LOCAL_IDLE_SEC, -1)
        set(value) = prefs.edit { putInt(KEY_LOCAL_IDLE_SEC, value) }

    var generationTemperature: Float
        get() = prefs.getFloat(KEY_GEN_TEMPERATURE, DEFAULT_TEMPERATURE).coerceIn(0.0f, 1.5f)
        set(value) = prefs.edit { putFloat(KEY_GEN_TEMPERATURE, value.coerceIn(0.0f, 1.5f)) }

    var generationMaxTokens: Int
        get() = prefs.getInt(KEY_GEN_MAX_TOKENS, -1)
        set(value) = prefs.edit { putInt(KEY_GEN_MAX_TOKENS, if (value <= 0) -1 else value.coerceIn(128, 4096)) }

    var chatDefaultWebSearch: Boolean
        get() = prefs.getBoolean(KEY_CHAT_DEFAULT_WEB, false)
        set(value) = prefs.edit { putBoolean(KEY_CHAT_DEFAULT_WEB, value) }

    var chatShowModelStatusBar: Boolean
        get() = prefs.getBoolean(KEY_CHAT_SHOW_MODEL_BAR, true)
        set(value) = prefs.edit { putBoolean(KEY_CHAT_SHOW_MODEL_BAR, value) }

    var chatAutoSendVoice: Boolean
        get() = prefs.getBoolean(KEY_CHAT_AUTO_SEND_VOICE, true)
        set(value) = prefs.edit { putBoolean(KEY_CHAT_AUTO_SEND_VOICE, value) }

    fun resolvedLocalContextSize(profile: HardwareProfile): Int =
        localContextSize.takeIf { it > 0 } ?: profile.recommendedContextSize

    fun resolvedLocalThreads(profile: HardwareProfile): Int =
        localThreads.takeIf { it > 0 } ?: profile.recommendedThreads

    fun resolvedLocalGpuLayers(profile: HardwareProfile): Int =
        localGpuLayers.takeIf { it >= 0 } ?: profile.recommendedGpuLayers

    fun resolvedIdleUnloadSec(profile: HardwareProfile): Int =
        localIdleUnloadSec.takeIf { it > 0 } ?: profile.idleUnloadTimeoutSec

    fun resolvedGenerationMaxTokens(profile: HardwareProfile): Int =
        generationMaxTokens.takeIf { it > 0 }?.coerceIn(128, 4096) ?: defaultMaxTokensFor(profile)

    fun resetGenerationDefaults() {
        prefs.edit {
            remove(KEY_GEN_TEMPERATURE)
            remove(KEY_GEN_MAX_TOKENS)
            remove(KEY_LOCAL_CTX)
            remove(KEY_LOCAL_THREADS)
            remove(KEY_LOCAL_GPU_LAYERS)
            remove(KEY_LOCAL_IDLE_SEC)
        }
    }

    /** The user's own language (subtitles and caller speech are translated into it). */
    var targetSubtitleLanguage: String
        get() = prefs.getString(KEY_TARGET_SUB_LANG, "Arabic").orEmpty()
        set(value) = prefs.edit { putString(KEY_TARGET_SUB_LANG, value) }

    /** The other party's language in the Call Interpreter. */
    var callPartnerLanguage: String
        get() = prefs.getString(KEY_CALL_PARTNER_LANG, "English").orEmpty()
        set(value) = prefs.edit { putString(KEY_CALL_PARTNER_LANG, value) }

    var agentMaxSteps: Int
        get() = prefs.getInt(KEY_AGENT_MAX_STEPS, 8)
        set(value) = prefs.edit { putInt(KEY_AGENT_MAX_STEPS, value.coerceIn(1, 25)) }

    var autoExecuteSafeTools: Boolean
        get() = prefs.getBoolean(KEY_AUTO_EXEC_SAFE_TOOLS, true)
        set(value) = prefs.edit { putBoolean(KEY_AUTO_EXEC_SAFE_TOOLS, value) }

    /**
     * When true, WhatsApp single-shot actions (macro & scheduled sends) automatically press
     * WhatsApp's Send button after verifying the chat and draft, instead of stopping on the
     * Confirm Send overlay or chat confirmation card. Off by default for safety.
     */
    var whatsappAutoApproveSend: Boolean
        get() = prefs.getBoolean(KEY_WA_AUTO_APPROVE_SEND, false)
        set(value) = prefs.edit { putBoolean(KEY_WA_AUTO_APPROVE_SEND, value) }

    /**
     * Global hands-free auto-approval toggle requested by the user: when explicitly enabled,
     * PrivaGPT executes all registered enabled system tasks automatically without asking for
     * confirmation (WhatsApp send, intents, web search, shell/app actions, etc.) as long as the
     * required OS permissions are granted. Off by default for safety.
     */
    var globalAutoApproveAllActions: Boolean
        get() = prefs.getBoolean(KEY_GLOBAL_AUTO_APPROVE_ALL, false)
        set(value) = prefs.edit { putBoolean(KEY_GLOBAL_AUTO_APPROVE_ALL, value) }

    var redactSensitiveNodes: Boolean
        get() = prefs.getBoolean(KEY_REDACT_SENSITIVE, true)
        set(value) = prefs.edit { putBoolean(KEY_REDACT_SENSITIVE, value) }

    var customBlockedPackages: Set<String>
        get() = prefs.getStringSet(KEY_BLOCKED_PKGS, emptySet()) ?: emptySet()
        set(value) = prefs.edit { putStringSet(KEY_BLOCKED_PKGS, value) }

    var frozenAppStatesJson: String
        get() = prefs.getString(KEY_FROZEN_APP_STATES, "[]").orEmpty()
        set(value) = prefs.edit { putString(KEY_FROZEN_APP_STATES, value) }

    /**
     * When enabled, clears conversation history & native llama.cpp KV cache between tasks
     * so an on-device assistant handles independent short commands without prompt prefill bloat.
     */
    var statelessFreshContext: Boolean
        get() = prefs.getBoolean(KEY_STATELESS_FRESH_CTX, true)
        set(value) = prefs.edit { putBoolean(KEY_STATELESS_FRESH_CTX, value) }

    var onboardingCompleted: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_DONE, false)
        set(value) = prefs.edit { putBoolean(KEY_ONBOARDING_DONE, value) }

    var acknowledgedCloudProviders: Set<String>
        get() = prefs.getStringSet(KEY_ACK_CLOUD_PROVIDERS, emptySet()) ?: emptySet()
        set(value) = prefs.edit { putStringSet(KEY_ACK_CLOUD_PROVIDERS, value) }

    fun acknowledgeCloudProvider(providerKey: String) {
        if (providerKey.isBlank()) return
        val updated = acknowledgedCloudProviders + providerKey.lowercase()
        acknowledgedCloudProviders = updated
    }

    fun isCloudProviderAcknowledged(providerKey: String): Boolean {
        if (providerKey.isBlank()) return true
        return acknowledgedCloudProviders.contains(providerKey.lowercase())
    }

    fun clearAcknowledgedCloudProviders() {
        acknowledgedCloudProviders = emptySet()
    }

    var allowMobileDataDownloads: Boolean
        get() = prefs.getBoolean(KEY_ALLOW_MOBILE_DOWNLOADS, false)
        set(value) = prefs.edit { putBoolean(KEY_ALLOW_MOBILE_DOWNLOADS, value) }

    var accessibilityWasEnabled: Boolean
        get() = prefs.getBoolean(KEY_A11Y_WAS_ENABLED, false)
        set(value) = prefs.edit { putBoolean(KEY_A11Y_WAS_ENABLED, value) }

    var safetyDefaultsVersion: Int
        get() = prefs.getInt(KEY_SAFETY_DEFAULTS_VER, 0)
        set(value) = prefs.edit { putInt(KEY_SAFETY_DEFAULTS_VER, value) }

    /** Explicit BCP-47 speech recognition language (defaults to Arabic Egypt, never OEM English locale). */
    var preferredSpeechLang: String
        get() = prefs.getString(KEY_PREFERRED_SPEECH_LANG, "ar-EG")?.takeIf { it.isNotBlank() } ?: "ar-EG"
        set(value) = prefs.edit { putString(KEY_PREFERRED_SPEECH_LANG, value.trim().ifBlank { "ar-EG" }) }

    var autoVoiceOnAssistantOpen: Boolean
        get() = prefs.getBoolean(KEY_AUTO_VOICE_ASSIST, false)
        set(value) = prefs.edit { putBoolean(KEY_AUTO_VOICE_ASSIST, value) }

    var autoSpeakAssistantReply: Boolean
        get() = prefs.getBoolean(KEY_AUTO_SPEAK_REPLY, true)
        set(value) = prefs.edit { putBoolean(KEY_AUTO_SPEAK_REPLY, value) }

    companion object {
        const val PUBLIC_PREFS = "privagpt_settings"
        private const val SECURE_PREFS = "privagpt_secure_prefs"
        private const val PRIMARY_SLOT = ""
        private val SLOT_PATTERN = Regex("[0-9a-f]{32}")
        private const val KEY_ACTIVE_MODE = "active_ai_mode"
        private const val KEY_API_BASE_URL = "api_base_url"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_API_MODEL = "api_model"
        private const val KEY_LOCAL_MODEL_PATH = "local_model_path"
        private const val KEY_EMBED_MODEL_PATH = "embed_model_path"
        private const val KEY_WHISPER_MODEL_PATH = "whisper_model_path"
        private const val KEY_LOCAL_CTX = "local_ctx_size"
        private const val KEY_LOCAL_THREADS = "local_threads"
        private const val KEY_LOCAL_GPU_LAYERS = "local_gpu_layers"
        private const val KEY_LOCAL_IDLE_SEC = "local_idle_unload_sec"
        private const val KEY_GEN_TEMPERATURE = "gen_temperature"
        private const val KEY_GEN_MAX_TOKENS = "gen_max_tokens"
        private const val KEY_CHAT_DEFAULT_WEB = "chat_default_web_search"
        private const val KEY_CHAT_SHOW_MODEL_BAR = "chat_show_model_status_bar"
        private const val KEY_CHAT_AUTO_SEND_VOICE = "chat_auto_send_voice"
        const val DEFAULT_TEMPERATURE = 0.45f

        fun defaultMaxTokensFor(profile: HardwareProfile): Int = when (profile.tier) {
            com.privagpt.mobile.core.hardware.DeviceTier.ENTRY -> 384
            com.privagpt.mobile.core.hardware.DeviceTier.MID -> 512
            com.privagpt.mobile.core.hardware.DeviceTier.FLAGSHIP -> 768
        }
        private const val KEY_TARGET_SUB_LANG = "target_sub_lang"
        private const val KEY_CALL_PARTNER_LANG = "call_partner_lang"
        private const val KEY_AGENT_MAX_STEPS = "agent_max_steps"
        private const val KEY_AUTO_EXEC_SAFE_TOOLS = "auto_exec_safe_tools"
        private const val KEY_WA_AUTO_APPROVE_SEND = "wa_auto_approve_send"
        private const val KEY_GLOBAL_AUTO_APPROVE_ALL = "global_auto_approve_all"
        private const val KEY_REDACT_SENSITIVE = "redact_sensitive_nodes"
        private const val KEY_BLOCKED_PKGS = "custom_blocked_pkgs"
        private const val KEY_FROZEN_APP_STATES = "frozen_app_states_json"
        private const val KEY_STATELESS_FRESH_CTX = "stateless_fresh_ctx"
        private const val KEY_ONBOARDING_DONE = "onboarding_completed"
        private const val KEY_ACK_CLOUD_PROVIDERS = "acknowledged_cloud_providers"
        private const val KEY_ALLOW_MOBILE_DOWNLOADS = "allow_mobile_data_downloads"
        private const val KEY_A11Y_WAS_ENABLED = "accessibility_was_enabled"
        private const val KEY_SAFETY_DEFAULTS_VER = "safety_defaults_version"
        private const val KEY_PREFERRED_SPEECH_LANG = "preferred_speech_lang"
        private const val KEY_AUTO_VOICE_ASSIST = "auto_voice_on_assist_open"
        private const val KEY_AUTO_SPEAK_REPLY = "auto_speak_assist_reply"
        private const val KEY_CLOUD_CONFIG_REVISION = "cloud_config_revision"

        /**
         * Lightweight cross-process read used by the `:core` VoiceInteractionSession.
         */
        @Suppress("DEPRECATION")
        fun readPrivacySettings(context: Context): Pair<Boolean, Set<String>> {
            val p = context.getSharedPreferences(PUBLIC_PREFS, Context.MODE_MULTI_PROCESS)
            return p.getBoolean(KEY_REDACT_SENSITIVE, true) to (p.getStringSet(KEY_BLOCKED_PKGS, emptySet()) ?: emptySet())
        }

        @Suppress("DEPRECATION")
        fun readAutoVoiceOnAssist(context: Context): Boolean {
            val p = context.getSharedPreferences(PUBLIC_PREFS, Context.MODE_MULTI_PROCESS)
            return p.getBoolean(KEY_AUTO_VOICE_ASSIST, false)
        }
    }
}
