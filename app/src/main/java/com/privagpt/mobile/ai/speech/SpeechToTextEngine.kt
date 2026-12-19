package com.privagpt.mobile.ai.speech

import com.llamatik.library.platform.WhisperBridge
import com.privagpt.mobile.ai.cloud.OpenAiCompatibleClient
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.core.privacy.PrivacyFirewall
import com.privagpt.mobile.core.security.SecureKeyStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Single shared speech-to-text engine (offline whisper.cpp or cloud Whisper API).
 * Serializes all native whisper access behind a mutex so Live Subtitles, Call Interpreter and the
 * system RecognitionService can never touch the native context concurrently.
 */
class SpeechToTextEngine(
    private val keyStore: SecureKeyStore,
    private val cloudClient: OpenAiCompatibleClient
) {
    private val mutex = Mutex()

    private val _loadedLocalModel = MutableStateFlow<String?>(null)
    val loadedLocalModel = _loadedLocalModel.asStateFlow()

    private var loadedWhisperPath: String?
        get() = _loadedLocalModel.value
        set(value) { _loadedLocalModel.value = value }

    /** User-selected preload: no microphone, transcription, or remote fallback. */
    suspend fun prepareLocal(modelPath: String): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (!File(modelPath).isFile) return@withContext false
            ensureWhisperLoaded(modelPath)
            loadedWhisperPath == modelPath
        }
    }

    private fun configuredWhisperPath(): String? =
        keyStore.selectedWhisperModelPath.trim().takeIf { it.isNotBlank() }

    private fun localWhisperPath(): String? =
        configuredWhisperPath()?.takeIf { File(it).isFile }

    fun isAvailable(): Boolean = localWhisperPath() != null || keyStore.apiKey.isNotBlank()

    fun backendLabel(): String = when {
        localWhisperPath() != null -> "Offline whisper.cpp"
        keyStore.apiKey.isNotBlank() -> "Cloud Whisper API"
        else -> "Not configured"
    }

    /** Strict local entry point: never retries with a remote service. */
    suspend fun transcribeLocal(wav: File, languageCode: String? = null, modelPath: String? = null): String =
        mutex.withLock {
            withContext(Dispatchers.IO) {
                val path = modelPath ?: localWhisperPath() ?: error("Select a local Whisper model first")
                require(File(path).isFile) { "The selected local Whisper model is missing" }
                ensureWhisperLoaded(path)
                check(loadedWhisperPath == path) { "Could not load the selected local Whisper model" }
                TranscriptCleaner.clean(WhisperBridge.transcribeWav(wav.absolutePath, languageCode, null))
            }
        }

    suspend fun transcribe(wav: File, languageCode: String? = null): String = mutex.withLock {
        withContext(Dispatchers.IO) {
            transcribeRouted(
                selectedWhisperPath = configuredWhisperPath(),
                activeAiMode = keyStore.activeAiMode,
                firewallBlocked = PrivacyFirewall.isBlocked(),
                apiKey = keyStore.apiKey,
                runLocal = { modelPath ->
                    if (!File(modelPath).isFile) {
                        throw IllegalStateException("Selected local Whisper model is missing on disk.")
                    }
                    ensureWhisperLoaded(modelPath)
                    if (loadedWhisperPath != modelPath) {
                        throw IllegalStateException("Could not load selected local Whisper model.")
                    }
                    WhisperBridge.transcribeWav(wav.absolutePath, languageCode, null)
                },
                runCloud = {
                    cloudClient.transcribeWavAudio(
                        baseUrl = keyStore.apiBaseUrl,
                        apiKey = keyStore.apiKey,
                        wavFile = wav,
                        languageHint = languageCode,
                        model = if (com.privagpt.mobile.core.security.GeminiStudioEndpoint.isGoogleOrigin(keyStore.apiBaseUrl)) {
                            keyStore.apiModel.trim()
                        } else {
                            ""
                        }
                    ).getOrDefault("")
                }
            )
        }
    }

    private fun ensureWhisperLoaded(path: String) {
        if (loadedWhisperPath == path) return
        if (loadedWhisperPath != null) runCatching { WhisperBridge.release() }
        val ok = runCatching { WhisperBridge.initModel(path) }.getOrDefault(false)
        loadedWhisperPath = if (ok) path else null
    }

    suspend fun release() = mutex.withLock {
        if (loadedWhisperPath != null) {
            runCatching { WhisperBridge.release() }
            loadedWhisperPath = null
        }
    }

    companion object {
        internal fun canUseCloudSpeech(
            activeAiMode: PreferredAiMode,
            firewallBlocked: Boolean,
            apiKey: String
        ): Boolean = activeAiMode != PreferredAiMode.LOCAL_GGUF && !firewallBlocked && apiKey.isNotBlank()

        internal suspend fun transcribeRouted(
            selectedWhisperPath: String?,
            activeAiMode: PreferredAiMode,
            firewallBlocked: Boolean,
            apiKey: String,
            runLocal: suspend (modelPath: String) -> String,
            runCloud: suspend () -> String
        ): String {
            val configured = selectedWhisperPath?.trim()?.takeIf { it.isNotBlank() }
            if (configured != null) {
                val raw = try {
                    runLocal(configured)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: IllegalStateException) {
                    throw e
                } catch (t: Throwable) {
                    throw IllegalStateException(
                        "Local Whisper transcription failed: ${t.message ?: t::class.java.simpleName}",
                        t
                    )
                }
                return TranscriptCleaner.clean(raw)
            }
            if (!canUseCloudSpeech(activeAiMode, firewallBlocked, apiKey)) return ""
            val raw = try {
                runCloud()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                ""
            }
            return TranscriptCleaner.clean(raw)
        }

        internal suspend fun transcribeCloudIfAllowed(
            wav: File,
            languageCode: String?,
            activeAiMode: PreferredAiMode,
            firewallBlocked: Boolean,
            apiBaseUrl: String,
            apiKey: String,
            cloudClient: OpenAiCompatibleClient,
            selectedWhisperPath: String = ""
        ): String = transcribeRouted(
            selectedWhisperPath = selectedWhisperPath,
            activeAiMode = activeAiMode,
            firewallBlocked = firewallBlocked,
            apiKey = apiKey,
            runLocal = { modelPath ->
                if (!File(modelPath).isFile) {
                    throw IllegalStateException("Selected local Whisper model is missing on disk.")
                }
                throw IllegalStateException("Selected local Whisper model must execute locally without cloud fallback.")
            },
            runCloud = {
                cloudClient.transcribeWavAudio(
                    baseUrl = apiBaseUrl,
                    apiKey = apiKey,
                    wavFile = wav,
                    languageHint = languageCode
                ).getOrDefault("")
            }
        )
    }
}
