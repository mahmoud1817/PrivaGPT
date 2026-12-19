package com.privagpt.mobile.features.audioreader

import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.core.speech.AppSpeech
import com.privagpt.mobile.core.speech.AppVoicePicker
import com.privagpt.mobile.ui.theme.tr
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.data.db.RagDocumentEntity
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaCrimson
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun AudioReaderScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val container = remember { (ctx.applicationContext as PrivaGptApplication).container }
    val scope = rememberCoroutineScope()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var sourceText by remember {
        mutableStateOf(
            "مرحباً بك في القارئ الصوتي ثنائي اللغة.\nThis bilingual reader automatically switches voice accent between Arabic and English sentences.\nاضغط تشغيل للاستماع لجملة تلو الأخرى مع تتبع بصري واضح."
        )
    }
    var docs by remember { mutableStateOf<List<RagDocumentEntity>>(emptyList()) }
    val sentences = remember(sourceText) { AudioReaderEngine.splitSentences(sourceText) }
    var activeIdx by remember { mutableIntStateOf(0) }
    var isPlaying by remember { mutableStateOf(false) }
    var speed by remember { mutableFloatStateOf(1.0f) }
    var ttsReady by remember { mutableStateOf(false) }
    var voiceLocale by remember { mutableStateOf<Locale?>(null) }
    var voiceError by remember { mutableStateOf<String?>(null) }
    var currentReadId by remember { mutableStateOf<String?>(null) }

    val estMinutes = remember(sourceText, speed) { AudioReaderEngine.estimateMinutes(sourceText, speed) }

    var speakSentenceFn: ((Int) -> Unit)? by remember { mutableStateOf(null) }

    val tts = remember {
        var inst: TextToSpeech? = null
        inst = TextToSpeech(ctx) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
            }
        }
        inst
    }

    LaunchedEffect(Unit) {
        docs = runCatching { container.database.ragDao().getAllDocumentsOnce() }.getOrDefault(emptyList())
    }

    fun stopReading() {
        currentReadId = null
        isPlaying = false
        runCatching { tts.stop() }
    }

    speakSentenceFn = { idx ->
        val list = AudioReaderEngine.splitSentences(sourceText)
        if (ttsReady && idx in list.indices) {
            activeIdx = idx
            val text = list[idx]
            val locale = if (AudioReaderEngine.isMostlyArabic(text)) Locale.forLanguageTag("ar-EG") else Locale.US
            val id = "reader-${System.nanoTime()}"
            currentReadId = id
            voiceError = null
            if (!AppSpeech.speak(ctx, tts, text, locale, id, speed = speed)) {
                stopReading()
                voiceError = AppSpeech.unavailable(ctx)
            }
        } else {
            stopReading()
        }
    }

    voiceLocale?.let { locale ->
        AppVoicePicker(tts, locale, example = null, onDismiss = {
            runCatching { tts.stop() }
            voiceLocale = null
        })
    }

    DisposableEffect(Unit) {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                mainHandler.post {
                    if (utteranceId != null && utteranceId == currentReadId) {
                        stopReading()
                        voiceError = AppSpeech.unavailable(ctx)
                    }
                }
            }
            override fun onDone(utteranceId: String?) {
                mainHandler.post {
                    if (utteranceId == null || utteranceId != currentReadId) return@post
                    currentReadId = null
                    val list = AudioReaderEngine.splitSentences(sourceText)
                    val next = activeIdx + 1
                    if (isPlaying && next in list.indices) {
                        speakSentenceFn?.invoke(next)
                    } else {
                        isPlaying = false
                    }
                }
            }
        })
        onDispose {
            currentReadId = null
            isPlaying = false
            runCatching { tts.stop(); tts.shutdown() }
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
            Surface(shape = RoundedCornerShape(999.dp), color = PrivaCyan.copy(alpha = 0.16f)) {
                Text(
                    "📖 قارئ صوتي ثنائي اللغة (~$estMinutes د)",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaCyan,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = sourceText,
                    onValueChange = { stopReading(); sourceText = it; activeIdx = 0 },
                    label = { Text("الصق المقال أو الكتاب أو استورده من ملفاتك") },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AssistChip(
                        onClick = {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                            if (clip.isNotBlank()) {
                                stopReading()
                                sourceText = clip
                                activeIdx = 0
                            }
                        },
                        label = { Text("📋 لصق مقال") }
                    )
                    docs.forEach { d ->
                        AssistChip(
                            onClick = {
                                scope.launch {
                                    val chunks = container.database.ragDao().getChunksForDocument(d.id)
                                    stopReading()
                                    sourceText = chunks.joinToString("\n") { it.content }.take(5000)
                                    activeIdx = 0
                                }
                            },
                            label = { Text("📄 ${d.title.take(20)}") }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = ttsReady, onClick = {
                        stopReading()
                        voiceLocale = Locale.forLanguageTag("ar-EG")
                    }) { Text(tr("الصوت العربي", "Arabic voice")) }
                    OutlinedButton(enabled = ttsReady, onClick = {
                        stopReading()
                        voiceLocale = Locale.US
                    }) { Text(tr("الصوت الإنجليزي", "English voice")) }
                }
                voiceError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Text("سرعة القراءة: ${speed}x", style = MaterialTheme.typography.labelMedium)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AudioReaderEngine.SPEED_PRESETS.forEach { spd ->
                        FilterChip(
                            selected = speed == spd,
                            onClick = {
                                speed = spd
                                if (isPlaying) speakSentenceFn?.invoke(activeIdx)
                            },
                            label = { Text("${spd}x") }
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        enabled = activeIdx > 0,
                        onClick = {
                            val prev = (activeIdx - 1).coerceAtLeast(0)
                            if (isPlaying) speakSentenceFn?.invoke(prev) else activeIdx = prev
                        }
                    ) { Text("⏮️ السابق") }

                    Button(
                        modifier = Modifier.weight(1f),
                        enabled = ttsReady && sentences.isNotEmpty(),
                        colors = if (isPlaying) ButtonDefaults.buttonColors(containerColor = PrivaCrimson, contentColor = com.privagpt.mobile.ui.theme.onAccentColor(PrivaCrimson)) else ButtonDefaults.buttonColors(),
                        onClick = {
                            if (isPlaying) {
                                stopReading()
                            } else {
                                isPlaying = true
                                speakSentenceFn?.invoke(activeIdx.coerceIn(0, sentences.lastIndex))
                            }
                        }
                    ) { Text(if (isPlaying) "⏹️ إيقاف" else "▶️ استمع") }

                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        enabled = activeIdx + 1 < sentences.size,
                        onClick = {
                            val next = (activeIdx + 1).coerceAtMost(sentences.lastIndex)
                            if (isPlaying) speakSentenceFn?.invoke(next) else activeIdx = next
                        }
                    ) { Text("التالي ⏭️") }
                }
            }
        }

        sentences.forEachIndexed { idx, line ->
            val current = idx == activeIdx
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (current) PrivaEmerald.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        activeIdx = idx
                        if (isPlaying) speakSentenceFn?.invoke(idx)
                    }
            ) {
                Text(
                    text = "${idx + 1}. $line",
                    modifier = Modifier.padding(10.dp),
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                    fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                    color = if (current) PrivaEmerald else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
