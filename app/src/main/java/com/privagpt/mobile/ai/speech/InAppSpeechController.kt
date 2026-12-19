package com.privagpt.mobile.ai.speech

import com.privagpt.mobile.core.privacy.PrivacyFirewall
import com.privagpt.mobile.core.privacy.PlatformSpeechGate
import com.privagpt.mobile.core.privacy.PlatformSpeechResult
import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.privagpt.mobile.ui.theme.AppLocale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * High-speed, zero-dialog streaming SpeechRecognizer controller.
 * - Defaults explicitly to Arabic (`ar-EG`) rather than device OEM Locale.
 * - Streams partial speech results immediately in ~80–120ms without launching Google's blocking popup.
 * - Supports instant capture/cancel for WhatsApp/Telegram-style direct voice sending.
 */
class InAppSpeechController(context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var recognizer: SpeechRecognizer? = null
    private var recognitionRun = 0L
    @Volatile private var speechLease: PlatformSpeechGate.Lease? = null
    private var privacyWatch: Runnable? = null
    private var continuousMode = false
    private var currentLangTag = DEFAULT_LANG
    @Volatile private var lastPartialCaptured = ""
    private var onPartialCb: ((String) -> Unit)? = null
    private var onFinalCb: ((String) -> Unit)? = null
    private var restartRunnable: Runnable? = null

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isMicReady = MutableStateFlow(false)
    val isMicReady: StateFlow<Boolean> = _isMicReady.asStateFlow()

    private val _lastRecognitionError = MutableStateFlow<Int?>(null)
    val lastRecognitionError: StateFlow<Int?> = _lastRecognitionError.asStateFlow()

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _errorText = MutableStateFlow<String?>(null)
    val errorText: StateFlow<String?> = _errorText.asStateFlow()

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(appContext)

    fun peekTranscript(): String = if (PrivacyFirewall.platformSpeech.allows(speechLease)) {
        _partialText.value.ifBlank { lastPartialCaptured }.trim()
    } else ""

    fun startListening(
        langTag: String = DEFAULT_LANG,
        continuous: Boolean = false,
        onPartial: (String) -> Unit = {},
        onFinalResult: (String) -> Unit
    ) {
        startListening(PrivacyFirewall.beginPlatformSpeech(), langTag, continuous, onPartial, onFinalResult)
    }

    internal fun startListening(
        lease: PlatformSpeechGate.Lease?,
        langTag: String,
        continuous: Boolean,
        onPartial: (String) -> Unit,
        onFinalResult: (String) -> Unit
    ) {
        mainHandler.post {
            if (!PrivacyFirewall.platformSpeech.allows(lease)) {
                rejectForPrivacy()
                return@post
            }
            _isMicReady.value = false
            _lastRecognitionError.value = null
            val hasMic = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMic) {
                _lastRecognitionError.value = SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
                _isListening.value = false
                _errorText.value = AppLocale.pick(
                    "يرجى منح صلاحية الميكروفون أولاً",
                    "Please grant microphone permission first",
                    appContext
                )
                return@post
            }
            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                _lastRecognitionError.value = SpeechRecognizer.ERROR_CLIENT
                _isListening.value = false
                _errorText.value = AppLocale.pick(
                    "محرك التعرف الصوتي غير متوفر على هذا النظام",
                    "Speech recognition service is unavailable on this device",
                    appContext
                )
                return@post
            }

            cancelPendingRestart()
            speechLease = lease
            currentLangTag = langTag.trim().ifBlank { DEFAULT_LANG }
            continuousMode = continuous
            onPartialCb = onPartial
            onFinalCb = onFinalResult
            lastPartialCaptured = ""
            _partialText.value = ""
            _errorText.value = null
            _rmsLevel.value = 0f

            startRecognizerInternal()
        }
    }

    fun stopListening() {
        mainHandler.post {
            _isMicReady.value = false
            continuousMode = false
            cancelPendingRestart()
            runCatching { recognizer?.stopListening() }
            val stoppingRun = recognitionRun
            mainHandler.postDelayed({
                if (recognitionRun == stoppingRun && speechLease != null) {
                    val recovered = lastPartialCaptured.trim()
                    val final = onFinalCb
                    finishSpeech()
                    if (recovered.isNotEmpty()) {
                        final?.invoke(recovered)
                    }
                }
            }, 800L)
            _isListening.value = false
            _rmsLevel.value = 0f
        }
    }

    internal fun showBlockedByPrivacy() {
        mainHandler.post { rejectForPrivacy() }
    }

    fun cancelListening() {
        mainHandler.post { clearRecognition() }
    }

    fun captureAndCancel(): String {
        val captured = peekTranscript()
        cancelListening()
        return captured
    }

    fun destroy() = cancelListening()

    private fun retireRecognizer() {
        recognitionRun++
        val retired = recognizer
        recognizer = null
        runCatching { retired?.cancel() }
        runCatching { retired?.destroy() }
    }

    private fun clearRecognition() {
        speechLease = null
        continuousMode = false
        cancelPendingRestart()
        privacyWatch?.let(mainHandler::removeCallbacks)
        privacyWatch = null
        retireRecognizer()
        onPartialCb = null
        onFinalCb = null
        lastPartialCaptured = ""
        _partialText.value = ""
        _errorText.value = null
        _isMicReady.value = false
        _isListening.value = false
        _rmsLevel.value = 0f
    }

    private fun rejectForPrivacy() {
        clearRecognition()
        _lastRecognitionError.value = null
        _errorText.value = AppLocale.pick(
            "العزل المحلي يمنع خدمة الصوت الخارجية. استخدم Whisper أو اكتب.",
            "Local-only mode blocks external speech recognition. Use Whisper or type.",
            appContext
        )
    }

    private fun watchPrivacy(lease: PlatformSpeechGate.Lease) {
        privacyWatch?.let(mainHandler::removeCallbacks)
        val watcher = object : Runnable {
            override fun run() {
                if (speechLease !== lease) return
                if (!PrivacyFirewall.platformSpeech.allows(lease)) rejectForPrivacy()
                else mainHandler.postDelayed(this, 200L)
            }
        }
        privacyWatch = watcher
        mainHandler.postDelayed(watcher, 200L)
    }

    private fun cancelPendingRestart() {
        restartRunnable?.let { mainHandler.removeCallbacks(it) }
        restartRunnable = null
    }

    private fun scheduleRestart(delayMs: Long) {
        cancelPendingRestart()
        val r = Runnable {
            if (continuousMode) {
                startRecognizerInternal()
            }
        }
        restartRunnable = r
        mainHandler.postDelayed(r, delayMs)
    }

    private fun startRecognizerInternal() {
        val lease = speechLease
        // Build before the last policy check; the actual Android calls are inside the gate.
        val intent = buildRecognitionIntent(appContext.packageName, currentLangTag, continuousMode)
        if (!PrivacyFirewall.platformSpeech.dispatch(lease) {
            retireRecognizer()
            lastPartialCaptured = ""
            runCatching {
                val sr = SpeechRecognizer.createSpeechRecognizer(appContext)
                recognizer = sr
                sr.setRecognitionListener(listenerFor(recognitionRun))
                sr.startListening(intent)
                _isListening.value = true
                watchPrivacy(checkNotNull(lease))
            }.onFailure { err ->
                clearRecognition()
                _lastRecognitionError.value = SpeechRecognizer.ERROR_CLIENT
                _errorText.value = err.message ?: AppLocale.pick("تعذر بدء الاستماع", "Could not start listening", appContext)
            }
        }) rejectForPrivacy()
    }

    private fun withLiveSpeech(run: Long, action: () -> Unit) {
        if (run != recognitionRun) return
        if (!PrivacyFirewall.platformSpeech.dispatch(speechLease, action)) rejectForPrivacy()
    }

    private fun finishWatch() {
        privacyWatch?.let(mainHandler::removeCallbacks)
        privacyWatch = null
    }

    private fun finishSpeech() {
        finishWatch()
        retireRecognizer()
        speechLease = null
        onFinalCb = null
        onPartialCb = null
        lastPartialCaptured = ""
        _partialText.value = ""
    }

    private fun listenerFor(run: Long) = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = withLiveSpeech(run) {
            _isMicReady.value = true
            _isListening.value = true
            _errorText.value = null
        }

        override fun onBeginningOfSpeech() = withLiveSpeech(run) {
            _errorText.value = null
        }

        override fun onRmsChanged(rmsdB: Float) = withLiveSpeech(run) {
            _rmsLevel.value = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() = withLiveSpeech(run) {
            _isMicReady.value = false
            _rmsLevel.value = 0f
        }

        override fun onError(error: Int) = withLiveSpeech(run) {
            _isMicReady.value = false
            _rmsLevel.value = 0f
            val recoveredPartial = lastPartialCaptured.trim()
            if (continuousMode) {
                if (recoveredPartial.isNotEmpty()) {
                    lastPartialCaptured = ""
                    _partialText.value = ""
                    onFinalCb?.invoke(recoveredPartial)
                }
                val retryDelay = when (error) {
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 220L
                    SpeechRecognizer.ERROR_AUDIO -> 350L
                    else -> 55L
                }
                if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                    continuousMode = false
                    finishSpeech()
                    _isListening.value = false
                    _errorText.value = AppLocale.pick("يلزم إذن الميكروفون", "Microphone permission required", appContext)
                } else {
                    scheduleRestart(retryDelay)
                }
                return@withLiveSpeech
            }

            _isListening.value = false
            val final = onFinalCb
            finishSpeech()
            if (recoveredPartial.isNotEmpty() &&
                (error == SpeechRecognizer.ERROR_NO_MATCH ||
                    error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                    error == SpeechRecognizer.ERROR_CLIENT)
            ) {
                lastPartialCaptured = ""
                _partialText.value = ""
                final?.invoke(recoveredPartial)
                return@withLiveSpeech
            }

            _lastRecognitionError.value = error
            _errorText.value = mapErrorLocalized(error, appContext)
        }

        override fun onResults(results: Bundle?) = withLiveSpeech(run) {
            _isMicReady.value = false
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = matches?.firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
                .ifBlank { lastPartialCaptured.trim() }
            lastPartialCaptured = ""
            _partialText.value = ""
            _rmsLevel.value = 0f

            if (best.isNotEmpty()) {
                onFinalCb?.invoke(best)
            } else if (!continuousMode) {
                _lastRecognitionError.value = SpeechRecognizer.ERROR_NO_MATCH
            }
            if (continuousMode) {
                scheduleRestart(35L)
            } else {
                _isListening.value = false
                finishSpeech()
            }
        }

        override fun onPartialResults(partialResults: Bundle?) = withLiveSpeech(run) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull { !it.isNullOrBlank() }
                ?.trim()
                .orEmpty()
            if (partial.isNotEmpty() && partial != lastPartialCaptured) {
                lastPartialCaptured = partial
                _partialText.value = partial
                onPartialCb?.invoke(partial)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    companion object {
        const val DEFAULT_LANG = "ar-EG"
        const val EN_LANG = "en-US"

        fun toggleLang(current: String): String =
            if (current.startsWith("ar", ignoreCase = true)) EN_LANG else DEFAULT_LANG

        fun shortLangBadge(langTag: String): String =
            if (langTag.startsWith("ar", ignoreCase = true)) "عربي" else "EN"

        fun buildRecognitionIntent(
            callingPkg: String,
            langTag: String = DEFAULT_LANG,
            continuous: Boolean = false
        ): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            val effectiveLang = langTag.trim().ifBlank { DEFAULT_LANG }
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, effectiveLang)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, effectiveLang)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, callingPkg)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(
                RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                if (continuous) 850L else 1250L
            )
            putExtra(
                RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                if (continuous) 650L else 950L
            )
        }

        fun buildFallbackPopupIntent(langTag: String = DEFAULT_LANG, prompt: String = "تحدث الآن..."): Intent =
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                val effectiveLang = langTag.trim().ifBlank { DEFAULT_LANG }
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, effectiveLang)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, effectiveLang)
                putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
            }

        private fun mapErrorLocalized(code: Int, context: Context): String = when (code) {
            SpeechRecognizer.ERROR_AUDIO -> AppLocale.pick(
                "تعذّر التقاط الصوت من الميكروفون",
                "Unable to capture audio from mic",
                context
            )
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> AppLocale.pick(
                "يرجى تفعيل صلاحية الميكروفون",
                "Please enable microphone permission",
                context
            )
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> AppLocale.pick(
                "تعذر الاتصال بمحرك الصوت — تحقق من الشبكة",
                "Speech service unreachable — check connection",
                context
            )
            SpeechRecognizer.ERROR_NO_MATCH,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> AppLocale.pick(
                "لم يُلتقط كلام واضح. اضغط على زر الميكروفون وتحدث مباشرةً",
                "No clear speech detected — tap mic and speak",
                context
            )
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> AppLocale.pick(
                "محرك الصوت مشغول — أعد المحاولة بعد لحظة",
                "Speech recognizer busy — try again",
                context
            )
            else -> AppLocale.pick(
                "توقف الميكروفون. اضغط للمحاولة مجددًا",
                "Mic stopped — tap to try again",
                context
            )
        }
    }
}

class VoiceUiSessionState(
    private val controller: InAppSpeechController,
    val isListening: Boolean,
    val partialText: String,
    val rmsLevel: Float,
    val errorText: String?,
    val langTag: String,
    val onToggleLang: () -> Unit,
    val onToggleMic: () -> Unit,
    val onStartMic: (langOverride: String?, continuous: Boolean) -> Unit,
    val onStopMic: () -> Unit,
    val onCancelMic: () -> Unit,
    val onCaptureAndCancel: () -> String,
    val peekTranscript: () -> String
) {
    fun onStartMic(langOverride: String? = null) = onStartMic(langOverride, false)
}

@Composable
fun rememberInAppSpeechSession(
    initialLang: String = InAppSpeechController.DEFAULT_LANG,
    onLanguageChanged: (String) -> Unit = {},
    onPartialTranscript: (String) -> Unit = {},
    onFinalTranscript: (String) -> Unit
): VoiceUiSessionState {
    val ctx = LocalContext.current
    val controller = remember { InAppSpeechController(ctx) }
    val isListening by controller.isListening.collectAsState()
    val partialText by controller.partialText.collectAsState()
    val rmsLevel by controller.rmsLevel.collectAsState()
    val errorText by controller.errorText.collectAsState()

    var langTag by remember { mutableStateOf(initialLang.ifBlank { InAppSpeechController.DEFAULT_LANG }) }
    val latestOnPartial by rememberUpdatedState(onPartialTranscript)
    val latestOnFinal by rememberUpdatedState(onFinalTranscript)
    val latestOnLangChanged by rememberUpdatedState(onLanguageChanged)

    val fallbackTicket = remember { PlatformSpeechResult(PrivacyFirewall.platformSpeech) }
    val permissionTicket = remember { PlatformSpeechResult(PrivacyFirewall.platformSpeech) }
    var permissionLang: String? by remember { mutableStateOf(null) }
    var permissionContinuous by remember { mutableStateOf(false) }
    val fallbackPopupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        fallbackTicket.receive {
            if (res.resultCode == Activity.RESULT_OK) {
                val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim().orEmpty()
                if (spoken.isNotEmpty()) latestOnFinal(spoken)
            }
        }
    }

    fun launchWithCurrentLang(lease: PlatformSpeechGate.Lease?, overrideLang: String? = null, continuous: Boolean = false) {
        val targetLang = overrideLang?.takeIf { it.isNotBlank() } ?: langTag
        if (!PrivacyFirewall.platformSpeech.allows(lease)) {
            controller.showBlockedByPrivacy()
            return
        }
        if (controller.isAvailable()) {
            controller.startListening(
                lease = lease,
                langTag = targetLang,
                continuous = continuous,
                onPartial = { latestOnPartial(it) },
                onFinalResult = { latestOnFinal(it) }
            )
        } else {
            // Device capability is not permission; the lease is checked again at dispatch.
            // Never use "unavailable" as permission to launch another recognizer.
            val launched = runCatching {
                fallbackTicket.launch(lease) {
                    fallbackPopupLauncher.launch(InAppSpeechController.buildFallbackPopupIntent(targetLang))
                }
            }.getOrDefault(false)
            if (!launched && !PrivacyFirewall.platformSpeech.allows(lease)) controller.showBlockedByPrivacy()
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val requestedLang = permissionLang
        val requestedCont = permissionContinuous
        permissionLang = null
        permissionContinuous = false
        permissionTicket.receive { lease ->
            if (granted) launchWithCurrentLang(lease, requestedLang, requestedCont)
        }
    }

    fun startOrRequestPermission(overrideLang: String? = null, continuous: Boolean = false) {
        val lease = PrivacyFirewall.beginPlatformSpeech()
        if (lease == null) {
            controller.showBlockedByPrivacy()
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            launchWithCurrentLang(lease, overrideLang, continuous)
        } else {
            runCatching {
                permissionTicket.launch(lease) {
                    permissionLang = overrideLang
                    permissionContinuous = continuous
                    micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
    }

    fun ignorePendingResults() {
        permissionTicket.ignore()
        fallbackTicket.ignore()
    }

    DisposableEffect(Unit) {
        onDispose {
            ignorePendingResults()
            controller.destroy()
        }
    }

    return VoiceUiSessionState(
        controller = controller,
        isListening = isListening,
        partialText = partialText,
        rmsLevel = rmsLevel,
        errorText = errorText,
        langTag = langTag,
        onToggleLang = {
            val next = InAppSpeechController.toggleLang(langTag)
            langTag = next
            latestOnLangChanged(next)
            if (isListening) {
                launchWithCurrentLang(PrivacyFirewall.beginPlatformSpeech(), next)
            }
        },
        onToggleMic = {
            if (isListening) controller.stopListening() else startOrRequestPermission(null)
        },
        onStartMic = { overrideLang, continuous ->
            if (overrideLang != null) {
                langTag = overrideLang
                latestOnLangChanged(overrideLang)
            }
            startOrRequestPermission(overrideLang, continuous)
        },
        onStopMic = { controller.stopListening() },
        onCancelMic = { ignorePendingResults(); controller.cancelListening() },
        onCaptureAndCancel = { ignorePendingResults(); controller.captureAndCancel() },
        peekTranscript = { controller.peekTranscript() }
    )
}
