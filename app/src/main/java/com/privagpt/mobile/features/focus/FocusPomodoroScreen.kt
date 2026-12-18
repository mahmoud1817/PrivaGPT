package com.privagpt.mobile.features.focus

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaCrimson
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val FOCUS_PREFS = "privagpt_focus"
private const val KEY_SESSIONS = "completed_sessions"

@Composable
fun FocusPomodoroScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences(FOCUS_PREFS, Context.MODE_PRIVATE) }

    var selectedPreset by remember { mutableStateOf(FocusSoundEngine.PRESETS.first()) }
    var isBreakPhase by remember { mutableStateOf(false) }
    var secondsLeft by remember { mutableIntStateOf(selectedPreset.workMinutes * 60) }
    var timerRunning by remember { mutableStateOf(false) }
    var sessionsDone by remember { mutableIntStateOf(prefs.getInt(KEY_SESSIONS, 0)) }

    var selectedSound by remember { mutableStateOf(AmbientSoundKind.BROWN_NOISE) }
    var soundActive by remember { mutableStateOf(false) }
    var volume by remember { mutableFloatStateOf(0.55f) }

    LaunchedEffect(timerRunning, isBreakPhase) {
        while (timerRunning) {
            delay(1000L)
            if (secondsLeft > 1) {
                secondsLeft--
            } else {
                if (!isBreakPhase) {
                    sessionsDone++
                    prefs.edit().putInt(KEY_SESSIONS, sessionsDone).apply()
                }
                isBreakPhase = !isBreakPhase
                secondsLeft = (if (isBreakPhase) selectedPreset.breakMinutes else selectedPreset.workMinutes) * 60
            }
        }
    }

    LaunchedEffect(soundActive, selectedSound, volume) {
        if (!soundActive || selectedSound == AmbientSoundKind.NONE) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            val sampleRate = 16000
            val pcmLoop = FocusSoundEngine.synthesizeLoopBuffer(selectedSound, sampleRate = sampleRate, durationSec = 2, amplitudeScale = volume)
            val minBuf = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
                .coerceAtLeast(3200)
            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull() ?: return@withContext

            try {
                track.play()
                val chunkLen = 1600
                var offset = 0
                while (isActive && soundActive) {
                    val toWrite = minOf(chunkLen, pcmLoop.size - offset)
                    track.write(pcmLoop, offset, toWrite)
                    offset = (offset + toWrite) % pcmLoop.size
                }
            } finally {
                runCatching {
                    track.stop()
                    track.release()
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            soundActive = false
            timerRunning = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToolBackButton(onBack = onBack)
            Surface(shape = RoundedCornerShape(999.dp), color = PrivaEmerald.copy(alpha = 0.16f)) {
                Text(
                    "🎧 Focus Pomodoro • الجلسات: $sessionsDone",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaEmerald,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FocusSoundEngine.PRESETS.forEach { preset ->
                FilterChip(
                    selected = selectedPreset == preset,
                    onClick = {
                        selectedPreset = preset
                        timerRunning = false
                        isBreakPhase = false
                        secondsLeft = preset.workMinutes * 60
                    },
                    label = { Text(preset.labelAr) }
                )
            }
        }

        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (isBreakPhase) PrivaEmerald.copy(alpha = 0.14f) else PrivaCyan.copy(alpha = 0.14f)
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (isBreakPhase) "☕ وقت الراحة" else "🎯 وقت التركيز والمذاكرة",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isBreakPhase) PrivaEmerald else PrivaCyan,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = FocusSoundEngine.formatCountdown(secondsLeft),
                    style = MaterialTheme.typography.displayLarge,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.ExtraBold
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        modifier = Modifier.weight(1f),
                        colors = if (timerRunning) ButtonDefaults.buttonColors(containerColor = PrivaCrimson) else ButtonDefaults.buttonColors(),
                        onClick = { timerRunning = !timerRunning }
                    ) { Text(if (timerRunning) "⏸️ إيقاف مؤقت" else "▶️ ابدأ المؤقت") }

                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            timerRunning = false
                            isBreakPhase = false
                            secondsLeft = selectedPreset.workMinutes * 60
                        }
                    ) { Text("🔄 إعادة ضبط") }
                }
            }
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("🎵 أصوات تركيز مولّدة محليًا دون اتصال", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AmbientSoundKind.entries.filter { it != AmbientSoundKind.NONE }.forEach { kind ->
                        FilterChip(
                            selected = selectedSound == kind,
                            onClick = { selectedSound = kind },
                            label = { Text("${kind.emoji} ${kind.labelAr}") }
                        )
                    }
                }
                Text("مستوى الصوت: ${(volume * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(value = volume, onValueChange = { volume = it }, valueRange = 0.1f..1.0f)
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    colors = if (soundActive) ButtonDefaults.buttonColors(containerColor = PrivaCrimson) else ButtonDefaults.buttonColors(),
                    onClick = { soundActive = !soundActive }
                ) {
                    Text(if (soundActive) "🔇 إيقاف الصوت المحيطي" else "🔊 تشغيل ${selectedSound.labelAr}")
                }
            }
        }
    }
}
