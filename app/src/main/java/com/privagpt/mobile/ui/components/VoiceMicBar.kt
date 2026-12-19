package com.privagpt.mobile.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.ai.speech.InAppSpeechController
import com.privagpt.mobile.ai.speech.rememberInAppSpeechSession
import com.privagpt.mobile.core.privacy.PrivacyFirewall
import com.privagpt.mobile.features.livesub.PcmAccumulator
import com.privagpt.mobile.features.livesub.WavAudioUtil
import com.privagpt.mobile.ui.theme.AppLocale
import com.privagpt.mobile.ui.theme.PrivaAmber
import com.privagpt.mobile.ui.theme.PrivaCrimson
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import com.privagpt.mobile.ui.theme.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Reusable voice input bar supporting BOTH:
 * 1) Fast live Android SpeechRecognizer (~100ms streaming), and
 * 2) 100% Offline local Whisper.cpp transcription when a local `.bin` Whisper model is configured
 *    (also used automatically when Local-Only privacy mode blocks platform speech).
 */
@Composable
fun VoiceMicBar(
    modifier: Modifier = Modifier,
    idleLabelAr: String = "🎙️ تحدّث بالأمر",
    idleLabelEn: String = "🎙️ Speak command",
    enabled: Boolean = true,
    onPartialText: (String) -> Unit = {},
    onFinalText: (String) -> Unit
) {
    val ctx = LocalContext.current
    val container = remember { (ctx.applicationContext as PrivaGptApplication).container }
    val keyStore = container.keyStore
    val sttEngine = container.speechToTextEngine
    val scope = rememberCoroutineScope()

    val hasWhisperModel = remember(keyStore.selectedWhisperModelPath) {
        val path = keyStore.selectedWhisperModelPath.trim()
        path.isNotBlank() && File(path).isFile
    }
    var useWhisper by remember(hasWhisperModel) {
        mutableStateOf(hasWhisperModel && PrivacyFirewall.isBlocked())
    }
    var whisperRecording by remember { mutableStateOf(false) }
    var whisperTranscribing by remember { mutableStateOf(false) }
    var whisperError by remember { mutableStateOf<String?>(null) }

    val latestOnPartial by rememberUpdatedState(onPartialText)
    val latestOnFinal by rememberUpdatedState(onFinalText)

    val speechSession = rememberInAppSpeechSession(
        initialLang = keyStore.preferredSpeechLang.ifBlank { InAppSpeechController.DEFAULT_LANG },
        onLanguageChanged = { keyStore.preferredSpeechLang = it },
        onPartialTranscript = { latestOnPartial(it) },
        onFinalTranscript = { spoken ->
            val clean = spoken.trim()
            if (clean.isNotEmpty()) latestOnFinal(clean)
        }
    )

    val stopFlag = remember { AtomicBoolean(false) }
    var recordJob by remember { mutableStateOf<Job?>(null) }
    val pcmHolder = remember { arrayOfNulls<PcmAccumulator>(1) }

    fun cancelWhisper() {
        stopFlag.set(true)
        recordJob?.cancel()
        recordJob = null
        pcmHolder[0] = null
        whisperRecording = false
        whisperTranscribing = false
    }

    @SuppressLint("MissingPermission")
    fun startWhisperRecording() {
        if (whisperRecording || whisperTranscribing) return
        whisperError = null
        stopFlag.set(false)
        val sampleRate = 16_000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3200)
        val recorder = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        }.getOrNull()
        if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { recorder?.release() }
            whisperError = AppLocale.pick("تعذّر فتح الميكروفون لتسجيل Whisper.", "Could not open microphone for Whisper.", ctx)
            return
        }
        val accumulator = PcmAccumulator(sampleRate * 8)
        pcmHolder[0] = accumulator
        whisperRecording = true

        recordJob = scope.launch(Dispatchers.IO) {
            val chunk = ShortArray(1600)
            val maxSamples = sampleRate * 30 // 30s safety cap
            try {
                recorder.startRecording()
                while (isActive && !stopFlag.get() && accumulator.size < maxSamples) {
                    val n = recorder.read(chunk, 0, chunk.size)
                    if (n > 0) accumulator.append(chunk, n)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                withContext(Dispatchers.Main) {
                    whisperError = t.message ?: AppLocale.pick("توقف التسجيل الصوتي.", "Audio recording stopped.", ctx)
                }
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
            }
        }
    }

    fun stopAndTranscribeWhisper() {
        if (!whisperRecording) return
        stopFlag.set(true)
        whisperRecording = false
        whisperTranscribing = true
        val activeJob = recordJob
        val acc = pcmHolder[0]
        pcmHolder[0] = null
        val langCode = if (speechSession.langTag.startsWith("ar", ignoreCase = true)) "ar" else "en"

        scope.launch {
            var tempWav: File? = null
            try {
                activeJob?.join()
                val samples = acc?.drain() ?: ShortArray(0)
                if (samples.size < 3200 || WavAudioUtil.isAllSilence(samples, samples.size)) {
                    whisperError = AppLocale.pick("لم يُلتقط صوت واضح. جرّب التحدث قرب الميكروفون.", "No clear audio captured. Speak closer to the mic.", ctx)
                    return@launch
                }
                val transcript = withContext(Dispatchers.IO) {
                    val wav = File.createTempFile("priva_whisper_", ".wav", ctx.cacheDir)
                    tempWav = wav
                    WavAudioUtil.writePcm16MonoWav(samples, 16_000, wav)
                    sttEngine.transcribeLocal(wav, languageCode = langCode)
                }.trim()
                if (transcript.isNotEmpty()) {
                    whisperError = null
                    latestOnPartial(transcript)
                    latestOnFinal(transcript)
                } else {
                    whisperError = AppLocale.pick("لم يتعرف Whisper على كلام واضح.", "Whisper did not detect clear speech.", ctx)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                whisperError = t.message ?: AppLocale.pick("تعذّر التفريغ بـ Whisper.", "Whisper transcription failed.", ctx)
            } finally {
                tempWav?.delete()
                whisperTranscribing = false
                recordJob = null
            }
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startWhisperRecording()
        else whisperError = AppLocale.pick("يرجى منح صلاحية الميكروفون أولاً.", "Please grant microphone permission first.", ctx)
    }

    fun toggleWhisperMic() {
        if (whisperRecording) {
            stopAndTranscribeWhisper()
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) startWhisperRecording()
        else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    DisposableEffect(Unit) {
        onDispose { cancelWhisper() }
    }

    val isRecordingAny = speechSession.isListening || whisperRecording
    val isArabicLang = speechSession.langTag.startsWith("ar", ignoreCase = true)
    val activeError = if (useWhisper) whisperError else speechSession.errorText

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val micBtnBg = when {
                isRecordingAny -> PrivaCrimson
                useWhisper -> PrivaEmerald
                else -> MaterialTheme.colorScheme.secondaryContainer
            }
            val micBtnFg = if (isRecordingAny || useWhisper) {
                com.privagpt.mobile.ui.theme.onAccentColor(micBtnBg)
            } else {
                MaterialTheme.colorScheme.onSecondaryContainer
            }
            Button(
                modifier = Modifier.weight(1f),
                enabled = enabled && !whisperTranscribing,
                colors = ButtonDefaults.buttonColors(
                    containerColor = micBtnBg,
                    contentColor = micBtnFg
                ),
                onClick = {
                    whisperError = null
                    if (useWhisper && hasWhisperModel) {
                        toggleWhisperMic()
                    } else if (PrivacyFirewall.isBlocked() && hasWhisperModel) {
                        useWhisper = true
                        toggleWhisperMic()
                    } else {
                        speechSession.onToggleMic()
                    }
                }
            ) {
                val label = when {
                    whisperTranscribing -> tr("🧠 جارٍ تفريغ Whisper…", "🧠 Transcribing with Whisper…")
                    whisperRecording -> tr("⏹️ إيقاف وتفريغ (Whisper)", "⏹️ Stop & Transcribe (Whisper)")
                    speechSession.isListening -> tr("⏹️ إيقاف الاستماع…", "⏹️ Stop Listening…")
                    useWhisper -> tr("🧠 $idleLabelAr (Whisper)", "🧠 $idleLabelEn (Whisper)")
                    else -> tr(idleLabelAr, idleLabelEn)
                }
                Text(label, maxLines = 1)
            }

            OutlinedButton(
                enabled = enabled && !isRecordingAny && !whisperTranscribing,
                onClick = { speechSession.onToggleLang() }
            ) {
                Text(if (isArabicLang) "AR" else "EN", fontWeight = FontWeight.Bold)
            }

            if (hasWhisperModel) {
                FilterChip(
                    selected = useWhisper,
                    enabled = enabled && !isRecordingAny && !whisperTranscribing,
                    onClick = {
                        whisperError = null
                        useWhisper = !useWhisper
                    },
                    label = { Text(if (useWhisper) "Whisper" else tr("سريع", "Fast")) }
                )
            }
        }

        if (isRecordingAny || whisperTranscribing) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = (if (whisperTranscribing) PrivaCyan else PrivaCrimson).copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = when {
                            whisperTranscribing -> tr("🧠 جارٍ تحويل الصوت إلى نص محليًا بـ Whisper.cpp…", "🧠 Transcribing locally with Whisper.cpp…")
                            whisperRecording -> tr("🔴 جارٍ التسجيل لـ Whisper المحلي… اضغط إيقاف عند الانتهاء.", "🔴 Recording for offline Whisper… tap Stop when done.")
                            speechSession.partialText.isNotBlank() -> "🎙️ ${speechSession.partialText}"
                            else -> tr("🔴 أتسمّع الآن… تحدّث مباشرة.", "🔴 Listening now… speak clearly.")
                        },
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                        color = if (whisperTranscribing) PrivaCyan else PrivaCrimson
                    )
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }

        if (!activeError.isNullOrBlank()) {
            Text(
                text = "⚠️ $activeError",
                style = MaterialTheme.typography.labelSmall,
                color = PrivaAmber
            )
        }
    }
}
