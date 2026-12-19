package com.privagpt.mobile.features.livesub

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.privagpt.mobile.MainActivity
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.R
import com.privagpt.mobile.core.overlay.OverlayPositionClamping
import com.privagpt.mobile.core.privacy.PrivacyFirewall
import com.privagpt.mobile.service.overlay.OverlayComposeLifecycleOwner
import com.privagpt.mobile.ui.theme.PrivaGptTheme
import com.privagpt.mobile.ui.theme.PrivaIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

/**
 * AI Live Subtitles & Real-Time Media/Mic Translator.
 * Decouples real-time PCM capture ([PcmAccumulator] + [EnergyVad]) from STT & translation
 * via a bounded queue so `AudioRecord.read()` never stalls during inference/network calls.
 */
class LiveSubtitleService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastAudioLevelUpdateMs = 0L
    private var captureJob: Job? = null
    private var workerJob: Job? = null
    private var translationJob: Job? = null
    private var pipelineGeneration = 0L // Accessed only on the main thread.
    private var demoJob: Job? = null
    private var mediaProjection: MediaProjection? = null
    private var projectionCallback: MediaProjection.Callback? = null
    private var audioRecord: AudioRecord? = null
    private var windowManager: WindowManager? = null
    private var overlayView: ComposeView? = null
    private var lifecycleOwner: OverlayComposeLifecycleOwner? = null

    private var originalCaption by mutableStateOf("تحدث أو شغّل الصوت للترجمة الحية...")
    private var translatedCaption by mutableStateOf("ترجمة فورية قيد الانتظار...")
    private var earlierMicTranslation by mutableStateOf("")
    private var statusHint by mutableStateOf("Active")
    private var audioLevel by mutableFloatStateOf(0f)
    private var isPaused by mutableStateOf(false)
    private var useMic by mutableStateOf(false)
    private var isDemo by mutableStateOf(false)
    private var targetLang by mutableStateOf("Arabic")
    private var options by mutableStateOf(MediaSubtitleOptions())
    private var whisperPath: String? = null
    private var lastAcceptedOriginal: String? = null
    private val transcriptLog = mutableListOf<SubtitleSegment>()

    private fun updateStatus(msg: String) {
        statusHint = msg
        _lastStatus.value = msg
    }

    private fun appendSegment(original: String, translated: String): Int {
        val seg = SubtitleSegment(
            timestampMs = System.currentTimeMillis(),
            original = original,
            translated = translated
        )
        val count = synchronized(transcriptLog) {
            transcriptLog.add(seg)
            transcriptLog.size
        }
        lastAcceptedOriginal = original
        _segmentCount.value = count
        return count - 1
    }

    private fun setProjection(projection: MediaProjection) {
        mediaProjection = projection
        val callback = object : MediaProjection.Callback() {
            override fun onStop() {
                if (mediaProjection !== projection) return
                runCatching { projection.unregisterCallback(this) }
                projectionCallback = null
                mediaProjection = null
                stopActivePipelines()
                isPaused = true
                updateStatus("انتهت مشاركة الصوت. افتح الاستوديو لبدء جلسة جديدة.")
            }
        }
        projectionCallback = callback
        projection.registerCallback(callback, Handler(Looper.getMainLooper()))
    }

    private fun stopProjection() {
        val projection = mediaProjection ?: return
        mediaProjection = null
        val callback = projectionCallback
        projectionCallback = null
        if (callback != null) runCatching { projection.unregisterCallback(callback) }
        runCatching { projection.stop() }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == ACTION_STOP) {
            stopActivePipelines()
            stopSelf()
            return START_NOT_STICKY
        }

        val isDemoAction = intent?.action == ACTION_START_DEMO
        val isMicAction = intent?.action == ACTION_START_MIC
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        @Suppress("DEPRECATION")
        val dataIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_DATA_INTENT, Intent::class.java)
        } else {
            intent?.getParcelableExtra(EXTRA_DATA_INTENT)
        }
        val hasProjectionData = !isMicAction && !isDemoAction && resultCode == Activity.RESULT_OK && dataIntent != null
        val hasMicPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        ensureChannel()
        val notification = buildNotification()
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            when {
                hasProjectionData ->
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                isMicAction && hasMicPermission ->
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                else -> ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            }
        } else when {
            hasProjectionData -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            isMicAction && hasMicPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            else -> 0
        }
        try {
            startForeground(NOTIF_ID, notification, fgType)
        } catch (_: Exception) {
            Toast.makeText(this, "ابدأ جلسة الترجمة من الاستوديو وهو مفتوح.", Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }

        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Enable 'Display over other apps' for Live Subtitles.", Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }

        stopActivePipelines()
        stopProjection()
        isPaused = false
        isDemo = isDemoAction
        useMic = isMicAction
        options = intent?.subtitleOptions() ?: MediaSubtitleOptions()
        val container = (application as PrivaGptApplication).container
        whisperPath = container.keyStore.selectedWhisperModelPath.takeIf { options.backend == SubtitleBackend.LOCAL }
        targetLang = options.targetLanguage ?: container.keyStore.targetSubtitleLanguage.ifBlank { "Arabic" }
        synchronized(transcriptLog) { transcriptLog.clear() }
        lastAcceptedOriginal = null
        _segmentCount.value = 0
        _lastMicTiming.value = null
        earlierMicTranslation = ""

        if (!isDemoAction) {
            if (!hasMicPermission) {
                Toast.makeText(this, "فعّل إذن تسجيل الصوت من الاستوديو أولاً.", Toast.LENGTH_LONG).show()
                stopSelf()
                return START_NOT_STICKY
            }
            val readiness = SubtitleInference.readiness(container, options.backend)
            if (readiness != null) {
                updateStatus(readiness)
                Toast.makeText(this, readiness, Toast.LENGTH_LONG).show()
                stopSelf()
                return START_NOT_STICKY
            }
            if (!isMicAction) {
                if (!hasProjectionData || dataIntent == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                val started = runCatching {
                    manager.getMediaProjection(resultCode, dataIntent)?.let(::setProjection)
                    mediaProjection != null
                }.getOrDefault(false)
                if (!started) {
                    stopProjection()
                    Toast.makeText(this, "تعذّرت مشاركة صوت الميديا. جرّب من الاستوديو.", Toast.LENGTH_LONG).show()
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
        }
        originalCaption = "في انتظار الصوت…"
        translatedCaption = ""
        if (overlayView == null) attachSubtitlePill()
        _isRunning.value = true
        if (isDemoAction) runDemoStream() else startCapturePipeline()
        return START_NOT_STICKY
    }

    private fun runDemoStream() {
        stopActivePipelines()
        synchronized(transcriptLog) { transcriptLog.clear() }
        lastAcceptedOriginal = null
        _segmentCount.value = 0

        demoJob = serviceScope.launch {
            val samples = LiveSubtitleEngine.demoStreamSamples(targetLang)
            withContext(Dispatchers.Main) {
                originalCaption = "Demo stream starting..."
                translatedCaption = "جارٍ تشغيل البث التجريبي للترجمة…"
                updateStatus("Demo Live • starting...")
            }
            delay(250L)
            for ((idx, pair) in samples.withIndex()) {
                if (!isActive) break
                val (orig, trans) = pair
                if (LiveSubtitleEngine.shouldAcceptSegment(orig, lastAcceptedOriginal)) {
                    appendSegment(orig, trans)
                    val segCount = synchronized(transcriptLog) { transcriptLog.size }
                    withContext(Dispatchers.Main) {
                        originalCaption = orig
                        translatedCaption = trans
                        audioLevel = 0.72f
                        updateStatus("Demo Live • $segCount segs")
                    }
                    delay(200L)
                    withContext(Dispatchers.Main) {
                        audioLevel = 0.15f
                    }
                }
                if (idx < samples.lastIndex) {
                    delay(700L)
                }
            }
        }
    }

    private fun stopActivePipelines() {
        pipelineGeneration++
        demoJob?.cancel()
        captureJob?.cancel()
        workerJob?.cancel()
        translationJob?.cancel()
        val record = audioRecord
        audioRecord = null
        runCatching { record?.stop() }
        runCatching { record?.release() }
    }

    @SuppressLint("MissingPermission")
    private fun startCapturePipeline() {
        stopActivePipelines()
        if (isPaused) return
        earlierMicTranslation = ""
        _lastMicTiming.value = null
        val container = (application as PrivaGptApplication).container
        val sampleRate = SubtitleFileEngine.RATE
        val minBuf = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val useMicNow = useMic
        val sessionOptions = options
        val responsiveMic = useMicNow && sessionOptions.backend == SubtitleBackend.LOCAL
        val selectedWhisper = whisperPath
        val generation = pipelineGeneration
        val record = try {
            if (useMicNow) {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(minBuf * 2, sampleRate * 2)
                )
            } else {
                val projection = mediaProjection ?: run {
                    updateStatus("ابدأ جلسة جديدة من الاستوديو ووافق على مشاركة صوت الوسائط.")
                    isPaused = true
                    return
                }
                val config = AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build()
                val audioFormat = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                    .build()
                AudioRecord.Builder()
                    .setAudioFormat(audioFormat)
                    .setBufferSizeInBytes(maxOf(minBuf * 2, sampleRate * 2))
                    .setAudioPlaybackCaptureConfig(config)
                    .build()
            }
        } catch (_: Exception) {
            updateStatus("تعذّر بدء تسجيل المصدر المختار. راجع الصلاحيات.")
            isPaused = true
            return
        }

        audioRecord = record
        if (record.state != AudioRecord.STATE_INITIALIZED ||
            !runCatching { record.startRecording(); record.recordingState == AudioRecord.RECORDSTATE_RECORDING }.getOrDefault(false)) {
            stopActivePipelines()
            isPaused = true
            updateStatus("تعذّر تشغيل مسجل الصوت.")
            return
        }

        val sourceLabel = if (useMicNow) "الميكروفون" else "صوت الوسائط"
        val backendLabel = if (sessionOptions.backend == SubtitleBackend.LOCAL) "على الجهاز" else "API"
        val activeStatus = "$sourceLabel • $backendLabel"
        updateStatus(activeStatus)
        val droppedSegments = AtomicInteger()
        val segmentQueue = if (responsiveMic) newResponsiveMicQueue { droppedSegments.incrementAndGet() }
            else newLiveSubtitlePcmQueue<TimedLiveMicSegment>()
        val translationRequests = Channel<LiveCaption>(Channel.CONFLATED)

        if (sessionOptions.targetLanguage != null) {
            translationJob = serviceScope.launch {
                val translate: suspend (LiveCaption) -> Unit = { caption ->
                    // Explicit session mode: use the configured translation role, never the global
                    // active/Hybrid mode as an implicit fallback. Speech and text lanes are separate.
                    val translationStartedNs = SystemClock.elapsedRealtimeNanos()
                    val translated = try {
                        SubtitleInference.translate(container, caption.original, sessionOptions) { livePartial ->
                            withContext(Dispatchers.Main) {
                                if (pipelineGeneration == generation && !isPaused) {
                                    val isCurrentLatest = synchronized(transcriptLog) {
                                        caption.logIndex == transcriptLog.lastIndex
                                    }
                                    if (isCurrentLatest) {
                                        translatedCaption = livePartial
                                    }
                                }
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        ""
                    }
                    withContext(Dispatchers.Main) {
                        if (pipelineGeneration != generation || isPaused) return@withContext
                        if (responsiveMic) {
                            val (stored, latest) = synchronized(transcriptLog) {
                                transcriptLog.storeResponsiveMicTranslation(caption.logIndex, translated) to
                                    (caption.logIndex == transcriptLog.lastIndex)
                            }
                            if (stored) {
                                val shownNs = SystemClock.elapsedRealtimeNanos()
                                val current = _lastMicTiming.value
                                _lastMicTiming.value = current?.copy(lastTranslation = MicTranslationTiming(
                                    totalMs = msBetween(caption.speechEndNs, shownNs),
                                    workMs = msBetween(translationStartedNs, shownNs),
                                ))
                                if (!latest) earlierMicTranslation = translated
                            }
                            if (!latest) return@withContext
                            if (stored) earlierMicTranslation = ""
                        } else {
                            val applied = synchronized(transcriptLog) {
                                transcriptLog.applyLatestCaptionTranslation(caption, translated)
                            }
                            if (!applied) return@withContext
                        }
                        translatedCaption = translated
                        updateStatus(if (translated.isBlank()) {
                            "التفريغ مستمر. لم تكتمل الترجمة، ويظل النص الأصلي ظاهرًا."
                        } else activeStatus)
                    }
                }
                if (responsiveMic) {
                    // Keep one in-flight translation instead of cancelling each request when ASR
                    // is faster. A conflated pending slot keeps the next segment recent.
                    translationRequests.collectResponsiveMicCaption(translate)
                } else translationRequests.collectLatestCaption(translate)
            }
        }

        workerJob = serviceScope.launch {
            var wavFile: File? = null
            try {
                val file = File.createTempFile("live-subtitle-", ".wav", cacheDir)
                wavFile = file
                for (segment in segmentQueue) {
                    val dequeuedNs = SystemClock.elapsedRealtimeNanos()
                    WavAudioUtil.writePcm16MonoWav(segment.samples, sampleRate, file)
                    val singlePassTarget = sessionOptions.targetLanguage?.takeIf {
                        sessionOptions.backend == SubtitleBackend.API && container.keyStore.apiModel.isNotBlank()
                    }
                    val singlePassPair = if (singlePassTarget != null) {
                        container.cloudClient.transcribeAndTranslateAudio(
                            baseUrl = container.keyStore.apiBaseUrl,
                            apiKey = container.keyStore.apiKey,
                            wavFile = file,
                            targetLanguage = singlePassTarget,
                            model = container.keyStore.apiModel
                        ).getOrNull()
                    } else null
                    val transcript = (singlePassPair?.first ?: SubtitleInference.transcribe(
                        container, file, sessionOptions.backend, sessionOptions.sourceCode, selectedWhisper
                    )).trim()
                    val preTranslated = singlePassPair?.second?.trim().orEmpty()
                    val asrFinishedNs = SystemClock.elapsedRealtimeNanos()
                    withContext(Dispatchers.Main) {
                        if (pipelineGeneration != generation || isPaused ||
                            !LiveSubtitleEngine.shouldAcceptSegment(transcript, lastAcceptedOriginal)
                        ) return@withContext

                        originalCaption = transcript
                        if (responsiveMic && translatedCaption.isNotBlank()) earlierMicTranslation = translatedCaption
                        translatedCaption = preTranslated
                        val logIndex = appendSegment(transcript, preTranslated)
                        if (responsiveMic) {
                            val shownNs = SystemClock.elapsedRealtimeNanos()
                            _lastMicTiming.value = MicTimingUiState(
                                original = MicCaptionTiming.measure(segment, dequeuedNs, asrFinishedNs, shownNs),
                                droppedPcmSegments = droppedSegments.get(),
                                lastTranslation = _lastMicTiming.value?.lastTranslation,
                            )
                        }
                        updateStatus(activeStatus)
                        if (sessionOptions.targetLanguage != null && preTranslated.isBlank()) {
                            translationRequests.trySend(LiveCaption(logIndex, transcript, segment.speechEndNs))
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Exception) {
                withContext(Dispatchers.Main) {
                    if (pipelineGeneration != generation) return@withContext
                    updateStatus("تعطل التفريغ: ${err.message?.take(70) ?: "راجع النموذج"}")
                    isPaused = true
                    stopActivePipelines()
                }
            } finally {
                translationRequests.close()
                wavFile?.delete()
            }
        }

        captureJob = serviceScope.launch {
            val frameSize = 800 // 50ms frames at 16kHz
            val readBuf = ShortArray(frameSize)
            val chunker = SubtitlePcmChunker(sampleRate, useMicNow, responsiveMic)

            try {
                while (isActive) {
                    val read = runCatching { record.read(readBuf, 0, frameSize) }.getOrDefault(AudioRecord.ERROR_INVALID_OPERATION)
                    if (read < 0) {
                        withContext(Dispatchers.Main) {
                            if (pipelineGeneration != generation) return@withContext
                            updateStatus("توقف تسجيل الصوت.")
                            isPaused = true
                            stopActivePipelines()
                        }
                        break
                    }
                    if (read == 0 || isPaused) {
                        delay(20L)
                        continue
                    }

                    if (chunker.shouldWarnPlaybackSilence(readBuf, read)) {
                        withContext(Dispatchers.Main) {
                            updateStatus("الصوت الداخلي صامت أو المصدر يمنع التقاطه. جرّب ملف فيديو من الاستوديو.")
                        }
                    }

                    val rms = WavAudioUtil.computeRms(readBuf, read)
                    val level = (rms / 0.12).coerceIn(0.0, 1.0).toFloat()
                    val nowMs = SystemClock.elapsedRealtime()
                    if (nowMs - lastAudioLevelUpdateMs >= 80L) {
                        lastAudioLevelUpdateMs = nowMs
                        mainHandler.post { audioLevel = level }
                    }
                    val segment = chunker.appendTimedFrame(readBuf, read, rms)
                    if (segment != null) {
                        val queuedNs = SystemClock.elapsedRealtimeNanos()
                        val silenceSamples = (segment.samples.size - (segment.endSample - segment.startSample)).coerceAtLeast(0L)
                        val speechEndNs = queuedNs - silenceSamples * 1_000_000_000L / sampleRate
                        segmentQueue.trySend(TimedLiveMicSegment(segment.samples, speechEndNs, queuedNs))
                    }
                }
            } finally {
                segmentQueue.close()
                runCatching { record.stop() }
            }
        }
    }

    private fun copyCurrentTranscript() {
        val snapshot = synchronized(transcriptLog) { transcriptLog.toList() }
        val payload = if (snapshot.isEmpty()) {
            "$originalCaption\n$translatedCaption"
        } else {
            snapshot.joinToString("\n\n") { "${it.original}\n${it.translated}" }
        }
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("PrivaGPT Live Subtitles", payload))
        updateStatus("Copied ✓")
    }

    private fun saveTranscriptToFiles() {
        val snapshot = synchronized(transcriptLog) {
            transcriptLog.toList().ifEmpty {
                listOf(
                    SubtitleSegment(
                        timestampMs = System.currentTimeMillis(),
                        original = originalCaption,
                        translated = translatedCaption
                    )
                )
            }
        }
        serviceScope.launch {
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
            val md = LiveSubtitleEngine.formatMarkdownNote(
                segments = snapshot,
                targetLanguage = targetLang,
                sessionLabel = stamp
            )
            (application as PrivaGptApplication).container.ragStore.indexDocument(
                title = "Live Subtitles $stamp",
                sourceUri = "livesub://$stamp",
                content = md
            )
            withContext(Dispatchers.Main) {
                updateStatus("Saved to Files ✓")
            }
        }
    }

    private fun exportTranscript() {
        if (PrivacyFirewall.deny("live_subtitle_export")) {
            updateStatus("الوضع المحلي فقط يمنع المشاركة الخارجية")
            return
        }
        val content = synchronized(transcriptLog) {
            LiveSubtitleEngine.formatSrt(transcriptLog)
        }
        serviceScope.launch(Dispatchers.IO) {
            val dir = File(filesDir, "transcripts").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outFile = File(dir, "privagpt_subtitles_$stamp.srt")
            outFile.writeText(content)
            val uri = FileProvider.getUriForFile(this@LiveSubtitleService, "${packageName}.fileprovider", outFile)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            withContext(Dispatchers.Main) {
                runCatching {
                    startActivity(Intent.createChooser(shareIntent, "Export Subtitles (.srt)").apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                }.onFailure {
                    updateStatus("تعذّر فتح نافذة المشاركة")
                }
            }
        }
    }

    private fun attachSubtitlePill() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = 140
        }

        val owner = OverlayComposeLifecycleOwner()
        val view = ComposeView(this).apply {
            setContent {
                PrivaGptTheme {
                    var fontScale by remember { mutableStateOf(CaptionFontScale.MEDIUM) }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        shadowElevation = 12.dp,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .widthIn(min = 300.dp, max = 380.dp)
                            .pointerInput(Unit) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    val dm = resources.displayMetrics
                                    params.x = OverlayPositionClamping.axis(
                                        params.x + dragAmount.x.roundToInt(),
                                        dm.widthPixels,
                                        this@apply.width,
                                        OverlayPositionClamping.Alignment.CENTER
                                    )
                                    params.y = OverlayPositionClamping.axis(
                                        params.y - dragAmount.y.roundToInt(),
                                        dm.heightPixels,
                                        this@apply.height,
                                        OverlayPositionClamping.Alignment.EDGE
                                    )
                                    runCatching { wm.updateViewLayout(this@apply, params) }
                                }
                            }
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = statusHint,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = if (isDemo) "Demo" else if (useMic) "Mic" else "Media",
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 5.dp)
                                    )
                                    IconButton(
                                        modifier = Modifier.size(26.dp),
                                        onClick = {
                                            isPaused = !isPaused
                                            if (isPaused) {
                                                stopActivePipelines()
                                                updateStatus("⏸ متوقف مؤقتاً")
                                            } else {
                                                if (isDemo) runDemoStream() else startCapturePipeline()
                                            }
                                        }
                                    ) {
                                        Icon(
                                            if (isPaused) Icons.Default.PlayArrow else PrivaIcons.Pause,
                                            contentDescription = "Pause/Resume",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    IconButton(
                                        modifier = Modifier.size(26.dp),
                                        onClick = { exportTranscript() }
                                    ) {
                                        Icon(PrivaIcons.Download, contentDescription = "Export SRT", modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(
                                        modifier = Modifier.size(26.dp),
                                        onClick = { stopSelf() }
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = "Stop", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }

                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = { audioLevel },
                                modifier = Modifier.fillMaxWidth().height(3.dp)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = originalCaption,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = fontScale.originalSp.sp,
                                    textDirection = TextDirection.Content
                                ),
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = translatedCaption.ifBlank {
                                    earlierMicTranslation.takeIf(String::isNotBlank)
                                        ?.let { "ترجمة مقطع سابق: $it" }.orEmpty()
                                },
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = fontScale.translatedSp.sp,
                                    textDirection = TextDirection.Content
                                ),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isDemo) "Demo" else (options.sourceCode ?: "Auto").uppercase(Locale.ROOT),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                                if (isDemo) OutlinedButton(
                                    modifier = Modifier.height(28.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    onClick = { runDemoStream() }
                                ) {
                                    Text(
                                        text = "▶ تجريبي",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                OutlinedButton(
                                    modifier = Modifier.height(28.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    onClick = { fontScale = fontScale.next() }
                                ) {
                                    Text(
                                        text = "Size: ${fontScale.label}",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                OutlinedButton(
                                    modifier = Modifier.height(28.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    onClick = { copyCurrentTranscript() }
                                ) {
                                    Text(
                                        text = "Copy",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                FilledTonalButton(
                                    modifier = Modifier.height(28.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                    onClick = { saveTranscriptToFiles() }
                                ) {
                                    Text(
                                        text = "Save to Files",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        runCatching {
            owner.attachTo(view)
            wm.addView(view, params)
            overlayView = view
            lifecycleOwner = owner
        }.onFailure {
            owner.destroy()
            stopSelf()
        }
    }

    override fun onDestroy() {
        _isRunning.value = false
        _lastStatus.value = "Idle"
        stopActivePipelines()
        stopProjection()
        overlayView?.let { runCatching { windowManager?.removeViewImmediate(it) } }
        overlayView = null
        lifecycleOwner?.destroy()
        lifecycleOwner = null
        serviceScope.cancel()
        (application as? PrivaGptApplication)?.container?.let { c ->
            c.appScope.launch { c.speechToTextEngine.release() }
        }
        super.onDestroy()
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.fgs_channel_name), NotificationManager.IMPORTANCE_LOW).apply {
                    description = getString(R.string.fgs_channel_desc)
                }
            )
        }
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(this, 201, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this,
            202,
            Intent(this, LiveSubtitleService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("PrivaGPT Live Subtitles")
            .setContentText("Translating media/speech in real time")
            .setContentIntent(openApp)
            .addAction(0, "Stop", stop)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val ACTION_START_MIC = "com.privagpt.mobile.START_LIVE_SUBS_MIC"
        const val ACTION_START_DEMO = "com.privagpt.mobile.START_LIVE_SUBS_DEMO"
        const val ACTION_STOP = "com.privagpt.mobile.STOP_LIVE_SUBS"
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_DATA_INTENT = "data_intent"
        private const val CHANNEL_ID = "privagpt_active_services"
        private const val NOTIF_ID = 4102

        private val _isRunning = MutableStateFlow(false)
        val isRunning = _isRunning.asStateFlow()

        private val _segmentCount = MutableStateFlow(0)
        val segmentCount = _segmentCount.asStateFlow()

        private val _lastStatus = MutableStateFlow("Idle")
        val lastStatus = _lastStatus.asStateFlow()

        private val _lastMicTiming = MutableStateFlow<MicTimingUiState?>(null)
        internal val lastMicTiming = _lastMicTiming.asStateFlow()

        fun startMicMode(context: Context) = startMicMode(
            context,
            MediaSubtitleOptions(
                targetLanguage = (context.applicationContext as PrivaGptApplication)
                    .container.keyStore.targetSubtitleLanguage.ifBlank { "Arabic" }
            )
        )

        internal fun startMicMode(context: Context, options: MediaSubtitleOptions) {
            val intent = Intent(context, LiveSubtitleService::class.java).apply {
                action = ACTION_START_MIC
                putSubtitleOptions(options)
            }
            context.startForegroundService(intent)
        }

        fun startDemoMode(context: Context) {
            val intent = Intent(context, LiveSubtitleService::class.java).apply {
                action = ACTION_START_DEMO
            }
            context.startForegroundService(intent)
        }

        internal fun startWithProjection(context: Context, resultCode: Int, data: Intent, options: MediaSubtitleOptions) {
            val intent = Intent(context, LiveSubtitleService::class.java).apply {
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_DATA_INTENT, data)
                putSubtitleOptions(options)
            }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, LiveSubtitleService::class.java)) }
        }
    }
}
