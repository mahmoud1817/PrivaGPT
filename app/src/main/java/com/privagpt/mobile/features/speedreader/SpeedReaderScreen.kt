package com.privagpt.mobile.features.speedreader

import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.data.db.RagDocumentEntity
import com.privagpt.mobile.ui.components.ToolTopBar
import com.privagpt.mobile.ui.theme.themeCardBorder
import com.privagpt.mobile.ui.theme.themeCrimson
import com.privagpt.mobile.ui.theme.themeCyan
import com.privagpt.mobile.ui.theme.themeEmerald
import com.privagpt.mobile.ui.theme.tr
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SpeedReaderScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val container = remember { (ctx.applicationContext as PrivaGptApplication).container }
    val scope = rememberCoroutineScope()

    var textDraft by remember {
        mutableStateOf(
            "القراءة البصرية السريعة تتيح لعينيك البقاء في نقطة تركيز ثابتة دون تحريكهما عبر السطور، " +
                "مما يرفع سرعة الاستيعاب من 200 كلمة إلى 600 كلمة في الدقيقة بسهولة. اضغط تشغيل وجرب بنفسك!"
        )
    }
    var docs by remember { mutableStateOf<List<RagDocumentEntity>>(emptyList()) }
    val tokens = remember(textDraft) { SpeedReaderEngine.tokenize(textDraft) }
    var currentIndex by remember { mutableIntStateOf(0) }
    var wpm by remember { mutableIntStateOf(320) }
    var isPlaying by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        docs = runCatching { container.database.ragDao().getAllDocumentsOnce() }.getOrDefault(emptyList())
    }

    LaunchedEffect(isPlaying, wpm, currentIndex, tokens) {
        if (!isPlaying || tokens.isEmpty()) return@LaunchedEffect
        val tok = tokens[currentIndex.coerceIn(0, tokens.lastIndex)]
        delay(SpeedReaderEngine.computeDelayMs(wpm, tok))
        if (currentIndex + 1 < tokens.size) {
            currentIndex++
        } else {
            isPlaying = false
        }
    }

    val safeToken = tokens.getOrNull(currentIndex.coerceIn(0, (tokens.size - 1).coerceAtLeast(0)))
    val progress = if (tokens.isEmpty()) 0f else ((currentIndex + 1).toFloat() / tokens.size.toFloat()).coerceIn(0f, 1f)
    val cyan = themeCyan()
    val emerald = themeEmerald()
    val crimson = themeCrimson()

    Column(modifier = Modifier.fillMaxSize()) {
        ToolTopBar(
            title = tr("⚡ القراءة السريعة (RSVP)", "⚡ RSVP Speed Reader"),
            badge = "$wpm WPM",
            badgeColor = cyan,
            onBack = onBack
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.themeCardBorder(RoundedCornerShape(22.dp))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        tr("نقطة الارتكاز البصرية (${currentIndex + 1}/${tokens.size})", "Optical focal point (${currentIndex + 1}/${tokens.size})"),
                        style = MaterialTheme.typography.labelSmall,
                        color = emerald
                    )
                    if (safeToken != null) {
                        // Color only on the focal letter so Arabic cursive ligatures remain joined.
                        val styled = buildAnnotatedString {
                            append(safeToken.prefix)
                            withStyle(SpanStyle(color = crimson)) {
                                append(safeToken.pivotChar)
                            }
                            append(safeToken.suffix)
                        }
                        Text(
                            text = styled,
                            style = MaterialTheme.typography.displayMedium.copy(
                                fontWeight = FontWeight.Bold,
                                textDirection = TextDirection.Content
                            )
                        )
                    }
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                }
            }

            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SpeedReaderEngine.WPM_PRESETS.forEach { preset ->
                    FilterChip(selected = wpm == preset, onClick = { wpm = preset }, label = { Text("$preset WPM") })
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    modifier = Modifier.weight(1f),
                    colors = if (isPlaying) ButtonDefaults.buttonColors(containerColor = crimson) else ButtonDefaults.buttonColors(),
                    onClick = {
                        if (!isPlaying && currentIndex >= tokens.lastIndex) currentIndex = 0
                        isPlaying = !isPlaying
                    }
                ) { Text(if (isPlaying) tr("⏸️ إيقاف", "⏸️ Pause") else tr("▶️ ابدأ القراءة السريعة", "▶️ Start Speed Reading")) }
                OutlinedButton(onClick = { isPlaying = false; currentIndex = 0 }) { Text(tr("🔄 من البداية", "🔄 Restart")) }
            }

            OutlinedTextField(
                value = textDraft,
                onValueChange = { textDraft = it; isPlaying = false; currentIndex = 0 },
                label = { Text(tr("النص المراد قراءته بسرعة", "Text to speed-read")) },
                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                minLines = 4,
                modifier = Modifier.fillMaxWidth()
            )

            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AssistChip(
                    onClick = {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                        if (clip.isNotBlank()) {
                            textDraft = clip
                            currentIndex = 0
                            isPlaying = false
                        }
                    },
                    label = { Text(tr("📋 لصق مقال", "📋 Paste text")) }
                )
                docs.forEach { d ->
                    AssistChip(
                        onClick = {
                            scope.launch {
                                val chunks = container.database.ragDao().getChunksForDocument(d.id)
                                textDraft = chunks.joinToString(" ") { it.content }.take(6000)
                                currentIndex = 0
                                isPlaying = false
                            }
                        },
                        label = { Text("📄 ${d.title.take(20)}") }
                    )
                }
            }
        }
    }
}
