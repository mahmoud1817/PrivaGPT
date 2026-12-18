package com.privagpt.mobile.features.soundmeter

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.privagpt.mobile.features.livesub.WavAudioUtil
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaAmber
import com.privagpt.mobile.ui.theme.PrivaCrimson
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun SoundDecibelScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var measuring by remember { mutableStateOf(false) }
    var currentDb by remember { mutableDoubleStateOf(36.0) }
    var peakDb by remember { mutableDoubleStateOf(36.0) }

    var toneActive by remember { mutableStateOf(false) }
    var waveform by remember { mutableStateOf(ToneWaveform.SINE) }
    var freqHz by remember { mutableFloatStateOf(440f) }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) measuring = true
        else Toast.makeText(ctx, "مطلوب إذن الميكروفون لقياس مستوى الضوضاء", Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(measuring) {
        if (!measuring) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            val sr = 16000
            val minBuf = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(3200)
            val rec = runCatching {
                AudioRecord(MediaRecorder.AudioSource.MIC, sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf)
            }.getOrNull()
            if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) {
                measuring = false
                runCatching { rec?.release() }
                return@withContext
            }
            val buf = ShortArray(1600)
            try {
                rec.startRecording()
                while (isActive && measuring) {
                    val read = rec.read(buf, 0, buf.size)
                    if (read > 0) {
                        val db = SoundDecibelEngine.rmsToDbSpl(WavAudioUtil.computeRms(buf, read))
                        withContext(Dispatchers.Main) {
                            currentDb = db
                            if (db > peakDb) peakDb = db
                        }
                    }
                }
            } finally {
                runCatching {
                    if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) rec.stop()
                    rec.release()
                }
            }
        }
    }

    LaunchedEffect(toneActive, waveform, freqHz) {
        if (!toneActive) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            val sr = 22050
            val pcm = SoundDecibelEngine.synthesizeToneBuffer(freqHz.toDouble(), waveform, sr, 0.55f, 500)
            val minBuf = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(4096)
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
                            .setSampleRate(sr)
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
                while (isActive && toneActive) {
                    track.write(pcm, 0, pcm.size)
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
            measuring = false
            toneActive = false
        }
    }

    val dbColor = when {
        currentDb >= 85.0 -> PrivaCrimson
        currentDb >= 68.0 -> PrivaAmber
        else -> PrivaEmerald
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
            Surface(shape = RoundedCornerShape(999.dp), color = dbColor.copy(alpha = 0.16f)) {
                Text(
                    "📊 مقياس الضوضاء والترددات",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = dbColor,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = dbColor.copy(alpha = 0.12f))
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("$currentDb dB SPL", style = MaterialTheme.typography.displaySmall, fontFamily = FontFamily.Monospace, color = dbColor, fontWeight = FontWeight.ExtraBold)
                Text("${SoundDecibelEngine.environmentLabelAr(currentDb)} • الذروة: $peakDb dB", style = MaterialTheme.typography.bodySmall)
                LinearProgressIndicator(progress = { ((currentDb - 20.0) / 95.0).toFloat().coerceIn(0f, 1f) }, color = dbColor, modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        modifier = Modifier.weight(1f),
                        colors = if (measuring) ButtonDefaults.buttonColors(containerColor = PrivaCrimson) else ButtonDefaults.buttonColors(),
                        onClick = {
                            if (measuring) {
                                measuring = false
                            } else if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                measuring = true
                            } else {
                                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    ) { Text(if (measuring) "⏹️ إيقاف القياس" else "🎙️ قياس الضوضاء الآن") }
                    OutlinedButton(onClick = { peakDb = currentDb }) { Text("تصفير الذروة") }
                }
            }
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("🔊 مولّد الترددات واختبار السماعة / طرد الماء", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ToneWaveform.entries.forEach { wf ->
                        FilterChip(selected = waveform == wf, onClick = { waveform = wf }, label = { Text(wf.labelAr, maxLines = 1) })
                    }
                }
                if (waveform != ToneWaveform.WATER_EJECT) {
                    Text("التردد: ${freqHz.roundToInt()} Hz", style = MaterialTheme.typography.labelMedium, color = PrivaCyan)
                    Slider(value = freqHz, onValueChange = { freqHz = it }, valueRange = 100f..8000f)
                }
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    colors = if (toneActive) ButtonDefaults.buttonColors(containerColor = PrivaCrimson) else ButtonDefaults.buttonColors(),
                    onClick = { toneActive = !toneActive }
                ) {
                    Text(if (toneActive) "🔇 إيقاف النغمة" else "🔊 تشغيل النغمة الاختبارية")
                }
            }
        }
    }
}
