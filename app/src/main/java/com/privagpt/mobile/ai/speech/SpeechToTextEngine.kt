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
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Single shared speech-to-text engine (offline whisper.cpp or cloud Whisper API).
 * Serializes all native whisper access behind a mutex so Whisper SRT Studio and other
 * callers never touch the native context concurrently, and surfaces native errors explicitly.
 */
class SpeechToTextEngine(
    private val keyStore: SecureKeyStore,
    private val cloudClient: OpenAiCompatibleClient
) {
    private val mutex = Mutex()

    private val _loadedLocalModel = MutableStateFlow<String?>(null)
    val loadedLocalModel = _loadedLocalModel.asStateFlow()

    private val _isLoadingModel = MutableStateFlow(false)
    val isLoadingModel = _isLoadingModel.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError = _lastError.asStateFlow()

    private var loadedWhisperPath: String?
        get() = _loadedLocalModel.value
        set(value) { _loadedLocalModel.value = value }

    /** User-selected preload: no microphone, transcription, or remote fallback. */
    suspend fun prepareLocal(modelPath: String): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (!File(modelPath).isFile) {
                _lastError.value = "ملف نموذج Whisper غير موجود على الجهاز."
                return@withContext false
            }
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
                val path = modelPath ?: localWhisperPath()
                    ?: error("اختر نموذج Whisper محلياً (.bin) أولاً.")
                val modelFile = File(path)
                require(modelFile.isFile) { "ملف نموذج Whisper المحدد غير موجود: ${modelFile.name}" }
                validatePcm16Mono16kWav(wav)
                ensureWhisperLoaded(path)
                check(loadedWhisperPath == path) {
                    _lastError.value ?: "تعذّر تحميل نموذج Whisper المحلي (${modelFile.name})."
                }
                val effectiveLang = languageCode?.trim()?.takeIf { it.isNotBlank() } ?: "auto"
                val raw = try {
                    WhisperBridge.transcribeWav(wav.absolutePath, effectiveLang, null)
                } catch (t: Throwable) {
                    val msg = "خطأ في مكتبة Whisper الأصلية: ${t.message ?: t::class.java.simpleName}"
                    _lastError.value = msg
                    throw IllegalStateException(msg, t)
                }
                val validated = try {
                    validateNativeTranscript(raw)
                } catch (e: IllegalStateException) {
                    _lastError.value = e.message
                    throw e
                }
                _lastError.value = null
                TranscriptCleaner.clean(validated)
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
                    validatePcm16Mono16kWav(wav)
                    ensureWhisperLoaded(modelPath)
                    if (loadedWhisperPath != modelPath) {
                        throw IllegalStateException(_lastError.value ?: "Could not load selected local Whisper model.")
                    }
                    val effectiveLang = languageCode?.trim()?.takeIf { it.isNotBlank() } ?: "auto"
                    validateNativeTranscript(WhisperBridge.transcribeWav(wav.absolutePath, effectiveLang, null))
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
        val file = File(path)
        if (!file.isFile || file.length() < 1024 * 1024) {
            _lastError.value = "ملف نموذج Whisper ناقص أو غير صالح (${file.name})."
            loadedWhisperPath = null
            return
        }
        val headerErr = validateWhisperModelMagic(file)
        if (headerErr != null) {
            _lastError.value = headerErr
            loadedWhisperPath = null
            return
        }
        _isLoadingModel.value = true
        try {
            if (loadedWhisperPath != null) runCatching { WhisperBridge.release() }
            val ok = try {
                WhisperBridge.initModel(path)
            } catch (t: Throwable) {
                _lastError.value = "تعذّر تهيئة محرك Whisper (${t::class.java.simpleName}: ${t.message ?: "native init failed"})"
                false
            }
            if (ok) {
                loadedWhisperPath = path
                _lastError.value = null
            } else {
                loadedWhisperPath = null
                if (_lastError.value.isNullOrBlank()) {
                    _lastError.value = "رفض محرك Whisper تحميل الملف (${file.name}). تأكد أنه نموذج ggml whisper.cpp متوافق (مثل ggml-tiny أو ggml-base) مع وجود ذاكرة كافية."
                }
            }
        } finally {
            _isLoadingModel.value = false
        }
    }

    suspend fun release() = mutex.withLock {
        if (loadedWhisperPath != null) {
            runCatching { WhisperBridge.release() }
            loadedWhisperPath = null
        }
    }

    companion object {
        private val VALID_WHISPER_MAGICS = listOf(
            byteArrayOf(0x6c, 0x6d, 0x67, 0x67), // lmgg (ggml)
            byteArrayOf(0x66, 0x6d, 0x67, 0x67), // fmgg (ggmf)
            byteArrayOf(0x74, 0x6a, 0x67, 0x67)  // tjgg (ggjt)
        )

        internal fun isValidWhisperMagic(magic: ByteArray): Boolean =
            magic.size >= 4 && VALID_WHISPER_MAGICS.any { expected ->
                magic[0] == expected[0] && magic[1] == expected[1] &&
                    magic[2] == expected[2] && magic[3] == expected[3]
            }

        internal fun validateWhisperModelMagic(file: File): String? {
            return runCatching {
                val magic = ByteArray(4)
                RandomAccessFile(file, "r").use { raf ->
                    if (raf.length() < 4) return@runCatching "ملف Whisper فارغ أو تالف."
                    raf.readFully(magic)
                }
                if (!isValidWhisperMagic(magic)) {
                    "الملف (${file.name}) ليس نموذج whisper.cpp GGML (.bin) صالحاً."
                } else {
                    null
                }
            }.getOrElse { "تعذّر قراءة ملف Whisper: ${it.message}" }
        }

        /**
         * libllama_jni.so returns "ERROR: ..." or {"error":"..."} strings instead of throwing Java exceptions.
         * Detect them explicitly so errors are surfaced cleanly rather than written into SRT cues.
         */
        internal fun validateNativeTranscript(raw: String?): String {
            val text = raw?.trim().orEmpty()
            if (text.isEmpty()) return ""
            if (text.startsWith("ERROR:", ignoreCase = true)) {
                val detail = text.removePrefix("ERROR:").trim()
                val friendly = when {
                    detail.contains("not initialized", ignoreCase = true) ->
                        "نموذج Whisper غير محمّل في الذاكرة ($detail). أعد تحميل النموذج."
                    detail.contains("PCM16 mono 16kHz", ignoreCase = true) ->
                        "صيغة الصوت المؤقتة غير مطابقة لـ 16kHz Mono PCM16 ($detail)."
                    detail.contains("whisper_full failed", ignoreCase = true) ->
                        "فشل تفريغ المقطع داخل Whisper ($detail). جرّب نموذجاً أصغر أو ملفاً أوضح."
                    else -> "فشل Whisper المحلي: $detail"
                }
                throw IllegalStateException(friendly)
            }
            if (text.startsWith("{\"error\"", ignoreCase = true)) {
                throw IllegalStateException("فشل Whisper المحلي: $text")
            }
            return text
        }

        internal fun validatePcm16Mono16kWav(wav: File) {
            require(wav.isFile && wav.length() > 44L) {
                "ملف الصوت المؤقت (WAV) فارغ أو غير صالح."
            }
            val header = ByteArray(44)
            RandomAccessFile(wav, "r").use { it.readFully(header) }
            val riff = String(header, 0, 4, Charsets.US_ASCII)
            val wave = String(header, 8, 4, Charsets.US_ASCII)
            val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
            val audioFormat = bb.getShort(20).toInt()
            val channels = bb.getShort(22).toInt()
            val sampleRate = bb.getInt(24)
            val bitsPerSample = bb.getShort(34).toInt()
            require(riff == "RIFF" && wave == "WAVE" && audioFormat == 1 &&
                channels == 1 && sampleRate == 16_000 && bitsPerSample == 16) {
                "صيغة WAV المطلوبة لـ Whisper هي 16kHz Mono PCM16 (المُكتشف: ${sampleRate}Hz, ${channels}ch, ${bitsPerSample}bit)."
            }
        }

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
                return TranscriptCleaner.clean(validateNativeTranscript(raw))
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
