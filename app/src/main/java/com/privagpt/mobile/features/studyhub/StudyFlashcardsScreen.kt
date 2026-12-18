package com.privagpt.mobile.features.studyhub

import android.content.Context
import android.widget.Toast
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.ai.common.AiStreamEvent
import com.privagpt.mobile.data.db.RagDocumentEntity
import com.privagpt.mobile.ui.components.ToolTopBar
import com.privagpt.mobile.ui.theme.AppLocale
import com.privagpt.mobile.ui.theme.themeCardBorder
import com.privagpt.mobile.ui.theme.themeCyan
import com.privagpt.mobile.ui.theme.themeEmerald
import com.privagpt.mobile.ui.theme.tr
import kotlinx.coroutines.launch

private const val STUDY_PREFS = "privagpt_study_deck"
private const val KEY_DECK = "deck_json"

@Composable
fun StudyFlashcardsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val container = remember { (ctx.applicationContext as PrivaGptApplication).container }
    val scope = rememberCoroutineScope()
    val prefs = remember { ctx.getSharedPreferences(STUDY_PREFS, Context.MODE_PRIVATE) }

    var sourceNotes by remember {
        mutableStateOf(
            "CPU Cache: ذاكرة فائقة السرعة تخزن البيانات المتكررة قريباً من المعالج.\n" +
                "HTTPS Protocol: يشفّر الاتصال بين التطبيق والخادم باستخدام TLS لمنع التنصت.\n" +
                "Vector Embedding: تمثيل رقمي للمعنى يتيح البحث الدلالي السريع داخل المستندات.\n" +
                "Garbage Collector: يدير تحرير الذاكرة غير المستخدمة تلقائياً في بيئة التشغيل."
        )
    }
    var docs by remember { mutableStateOf<List<RagDocumentEntity>>(emptyList()) }
    var cards by remember {
        mutableStateOf(
            StudyFlashcardsEngine.decodeDeck(prefs.getString(KEY_DECK, null))
                .ifEmpty { StudyFlashcardsEngine.generateCardsOffline(sourceNotes) }
        )
    }
    var tab by remember { mutableIntStateOf(0) } // 0=Flashcards, 1=MCQ Quiz, 2=Source
    var cardIndex by remember { mutableIntStateOf(0) }
    var flipped by remember { mutableStateOf(false) }
    var aiBusy by remember { mutableStateOf(false) }

    var quizIdx by remember { mutableIntStateOf(0) }
    var quizScore by remember { mutableIntStateOf(0) }
    var selectedAnswer by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(Unit) {
        docs = runCatching { container.database.ragDao().getAllDocumentsOnce() }.getOrDefault(emptyList())
    }

    fun persistDeck(next: List<StudyFlashcard>) {
        cards = next
        cardIndex = 0
        flipped = false
        quizIdx = 0
        quizScore = 0
        selectedAnswer = null
        prefs.edit().putString(KEY_DECK, StudyFlashcardsEngine.encodeDeck(next)).apply()
    }

    val quizQuestions = remember(cards) { StudyFlashcardsEngine.generateQuizOffline(cards) }
    val cyan = themeCyan()
    val emerald = themeEmerald()

    Column(modifier = Modifier.fillMaxSize()) {
        ToolTopBar(
            title = tr("🎓 البطاقات والاختبارات (${cards.size})", "🎓 Flashcards & Quiz (${cards.size})"),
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
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    tr("🗂️ البطاقات", "🗂️ Flashcards"),
                    tr("📝 اختبار MCQ", "📝 MCQ Quiz"),
                    tr("📄 المصدر (${docs.size} ملفات)", "📄 Source (${docs.size} files)")
                ).forEachIndexed { idx, label ->
                    FilterChip(selected = tab == idx, onClick = { tab = idx }, label = { Text(label, maxLines = 1) })
                }
            }

            if (aiBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

            when (tab) {
                0 -> {
                    val active = cards.getOrNull(cardIndex)
                    if (active == null) {
                        Text(tr("لا توجد بطاقات بعد — أضف نصاً أو اختر ملفاً من تبويب المصدر.", "No cards yet — add notes or pick a file from Source tab."))
                    } else {
                        Text(
                            tr("بطاقة ${cardIndex + 1} من ${cards.size} • اضغط على البطاقة لقلبها", "Card ${cardIndex + 1} of ${cards.size} • Tap card to flip"),
                            style = MaterialTheme.typography.labelMedium
                        )
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (flipped) emerald.copy(alpha = 0.16f) else cyan.copy(alpha = 0.14f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .themeCardBorder(RoundedCornerShape(20.dp))
                                .clickable { flipped = !flipped }
                        ) {
                            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = if (flipped) tr("الإجابة:", "Answer:") else tr("السؤال:", "Question:"),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (flipped) emerald else cyan,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (flipped) active.back else active.front,
                                    style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content)
                                )
                            }
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                modifier = Modifier.weight(1f),
                                enabled = cards.isNotEmpty(),
                                onClick = {
                                    cardIndex = (cardIndex - 1 + cards.size) % cards.size
                                    flipped = false
                                }
                            ) { Text(tr("◀ السابق", "◀ Prev")) }

                            Button(
                                modifier = Modifier.weight(1f),
                                onClick = { flipped = !flipped }
                            ) { Text(tr("🔄 اقلب", "🔄 Flip")) }

                            OutlinedButton(
                                modifier = Modifier.weight(1f),
                                enabled = cards.isNotEmpty(),
                                onClick = {
                                    cardIndex = (cardIndex + 1) % cards.size
                                    flipped = false
                                }
                            ) { Text(tr("التالي ▶", "Next ▶")) }
                        }
                    }
                }

                1 -> {
                    val q = quizQuestions.getOrNull(quizIdx)
                    if (q == null) {
                        Text(tr("ولّد بطاقات أولاً لبدء الاختبار.", "Generate cards first to start the quiz."))
                    } else {
                        Text(
                            tr("سؤال ${quizIdx + 1}/${quizQuestions.size} • الدرجة: $quizScore", "Question ${quizIdx + 1}/${quizQuestions.size} • Score: $quizScore"),
                            style = MaterialTheme.typography.titleSmall,
                            color = emerald
                        )
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.themeCardBorder(RoundedCornerShape(16.dp))
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(q.prompt, style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content))
                                q.options.forEachIndexed { optIdx, optText ->
                                    val picked = selectedAnswer
                                    val color = when {
                                        picked == null -> MaterialTheme.colorScheme.surfaceVariant
                                        optIdx == q.correctIndex -> emerald.copy(alpha = 0.25f)
                                        optIdx == picked -> MaterialTheme.colorScheme.errorContainer
                                        else -> MaterialTheme.colorScheme.surfaceVariant
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = color,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = selectedAnswer == null) {
                                                selectedAnswer = optIdx
                                                if (optIdx == q.correctIndex) quizScore++
                                            }
                                    ) {
                                        Text(
                                            text = "${optIdx + 1}. $optText",
                                            modifier = Modifier.padding(12.dp),
                                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content)
                                        )
                                    }
                                }
                                if (selectedAnswer != null) {
                                    Button(
                                        modifier = Modifier.fillMaxWidth(),
                                        onClick = {
                                            if (quizIdx + 1 < quizQuestions.size) {
                                                quizIdx++
                                                selectedAnswer = null
                                            } else {
                                                val msg = if (AppLocale.isArabic()) {
                                                    "انتهى الاختبار! درجتك: $quizScore / ${quizQuestions.size}"
                                                } else {
                                                    "Quiz finished! Score: $quizScore / ${quizQuestions.size}"
                                                }
                                                Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                                                quizIdx = 0
                                                quizScore = 0
                                                selectedAnswer = null
                                            }
                                        }
                                    ) { Text(if (quizIdx + 1 < quizQuestions.size) tr("السؤال التالي", "Next question") else tr("إعادة الاختبار 🔄", "Restart quiz 🔄")) }
                                }
                            }
                        }
                    }
                }

                else -> Card(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.themeCardBorder(RoundedCornerShape(16.dp))
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (docs.isNotEmpty()) {
                            Text(tr("استيراد من ملفاتي المفهرسة:", "Import from my indexed files:"), style = MaterialTheme.typography.labelMedium)
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                docs.forEach { doc ->
                                    AssistChip(
                                        onClick = {
                                            scope.launch {
                                                val chunks = container.database.ragDao().getChunksForDocument(doc.id)
                                                sourceNotes = chunks.joinToString("\n") { it.content }.take(4000)
                                                persistDeck(StudyFlashcardsEngine.generateCardsOffline(sourceNotes))
                                                tab = 0
                                            }
                                        },
                                        label = { Text("📄 ${doc.title.take(24)}") }
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = sourceNotes,
                            onValueChange = { sourceNotes = it },
                            label = { Text(tr("محتوى الدرس أو الملاحظات", "Lesson content or notes")) },
                            minLines = 5,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    persistDeck(StudyFlashcardsEngine.generateCardsOffline(sourceNotes))
                                    tab = 0
                                }
                            ) { Text(tr("⚡ توليد دون اتصال", "⚡ Offline deck")) }

                            OutlinedButton(
                                modifier = Modifier.weight(1f),
                                enabled = !aiBusy && sourceNotes.isNotBlank(),
                                onClick = {
                                    aiBusy = true
                                    scope.launch {
                                        val sb = StringBuilder()
                                        runCatching {
                                            container.orchestrator.runPrompt(
                                                userPrompt = if (AppLocale.isArabic()) {
                                                    "حوّل النص التالي إلى 6 بطاقات مذاكرة بصيغة: السؤال | الإجابة (كل بطاقة في سطر واحد فقط):\n${sourceNotes.take(2500)}"
                                                } else {
                                                    "Turn the following text into 6 study flashcards in format: Question | Answer (one card per line only):\n${sourceNotes.take(2500)}"
                                                },
                                                profile = container.refreshHardwareProfile(),
                                                includeRag = false,
                                                includeTools = false
                                            ).collect { ev ->
                                                when (ev) {
                                                    is AiStreamEvent.Token -> sb.append(ev.delta)
                                                    is AiStreamEvent.Completed -> {
                                                        val parsed = StudyFlashcardsEngine.parseAiCards(ev.fullText.ifBlank { sb.toString() })
                                                        if (parsed.isNotEmpty()) {
                                                            persistDeck(parsed)
                                                            tab = 0
                                                        }
                                                    }
                                                    else -> Unit
                                                }
                                            }
                                        }
                                        aiBusy = false
                                    }
                                }
                            ) { Text(tr("✨ توليد بالـ AI", "✨ AI generate")) }
                        }
                    }
                }
            }
        }
    }
}
