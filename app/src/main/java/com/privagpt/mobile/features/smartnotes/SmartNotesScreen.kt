package com.privagpt.mobile.features.smartnotes

import com.privagpt.mobile.core.privacy.PrivacyFirewall
import com.privagpt.mobile.core.privacy.PlatformSpeechResult
import com.privagpt.mobile.ui.theme.AppLocale
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.ai.common.AiStreamEvent
import com.privagpt.mobile.core.perception.PrivacyRedactor
import com.privagpt.mobile.features.chat.ChatErrorFormatter
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaAmber
import com.privagpt.mobile.ui.theme.PrivaEmerald
import com.privagpt.mobile.ui.theme.PrivaIcons
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SmartNotesScreen(
    initialText: String = "",
    onBack: () -> Unit,
    onOpenFilesTab: (() -> Unit)? = null
) {
    val ctx = LocalContext.current
    val container = remember { (ctx.applicationContext as PrivaGptApplication).container }
    val scope = rememberCoroutineScope()

    var noteInput by remember { mutableStateOf(initialText) }
    var organizedNote by remember { mutableStateOf<StructuredSmartNote?>(null) }
    val checkedActions = remember { mutableStateMapOf<Int, Boolean>() }
    var aiSummary by remember { mutableStateOf("") }
    var isAiSummarizing by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var errorBanner by remember { mutableStateOf<String?>(null) }
    var savedToFiles by remember { mutableStateOf(false) }

    fun runInstantOrganize(textToAnalyze: String) {
        val clean = textToAnalyze.trim()
        if (clean.isEmpty()) return
        val startNs = System.nanoTime()
        val structured = SmartNotesEngine.analyzeInstant(clean)
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        organizedNote = structured
        checkedActions.clear()
        errorBanner = null
        savedToFiles = false
        statusBanner = "⚡ Organized in ${elapsedMs}ms (Offline)"
    }

    LaunchedEffect(initialText) {
        if (initialText.isNotBlank()) {
            noteInput = initialText
            runInstantOrganize(initialText)
        }
    }

    val dictateTicket = remember { PlatformSpeechResult(PrivacyFirewall.platformSpeech) }
    val dictateLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        dictateTicket.receive {
            if (res.resultCode == Activity.RESULT_OK) {
                val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
                if (!spoken.isNullOrBlank()) {
                    noteInput = if (noteInput.isBlank()) spoken else "$noteInput\n$spoken"
                }
            }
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
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                val words = organizedNote?.wordCount
                    ?: noteInput.trim().split(Regex("\\s+")).count { it.isNotBlank() }
                Text(
                    text = "$words words",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        Text("AI Smart Notes & Action Items", style = MaterialTheme.typography.titleLarge)

        // Quick Input Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AssistChip(
                onClick = {
                    noteInput = SmartNotesEngine.sampleMeetingMemo()
                    savedToFiles = false
                    errorBanner = null
                    statusBanner = "Loaded sample meeting memo"
                },
                label = { Text("🧪 Load Sample") }
            )
            AssistChip(
                onClick = {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val clip = cm.primaryClip
                    if (PrivacyRedactor.isClipboardMarkedSensitive(clip)) {
                        statusBanner = "🔒 Clipboard marked sensitive — skipped auto-paste"
                    } else {
                        val pasted = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                        if (pasted.isNotBlank()) {
                            noteInput = pasted
                            savedToFiles = false
                            statusBanner = "Pasted clipboard text"
                        } else {
                            statusBanner = "Clipboard is empty"
                        }
                    }
                },
                label = { Text("📋 Paste") }
            )
            AssistChip(
                onClick = {
                    val lease = PrivacyFirewall.beginPlatformSpeech()
                    val launched = runCatching {
                        dictateTicket.launch(lease) {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            }
                            dictateLauncher.launch(intent)
                        }
                    }.getOrDefault(false)
                    if (!launched) {
                        val blocked = !PrivacyFirewall.platformSpeech.allows(lease)
                        Toast.makeText(ctx, if (blocked) AppLocale.pick(
                            "العزل المحلي يمنع الإملاء الخارجي. اكتب الملاحظة أو الصقها.",
                            "Local-only mode blocks external dictation. Type or paste your note.", ctx
                        ) else AppLocale.pick(
                            "الإملاء غير متاح. اكتب الملاحظة أو الصقها.",
                            "Voice dictation unavailable. Type or paste your note.", ctx
                        ), Toast.LENGTH_SHORT).show()
                    }
                },
                leadingIcon = { Icon(PrivaIcons.Mic, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("Dictate") }
            )
            AssistChip(
                onClick = {
                    noteInput = ""
                    organizedNote = null
                    checkedActions.clear()
                    aiSummary = ""
                    statusBanner = null
                    errorBanner = null
                    savedToFiles = false
                },
                label = { Text("Clear") }
            )
        }

        OutlinedTextField(
            value = noteInput,
            onValueChange = { noteInput = it },
            label = { Text("Meeting transcript, lecture note, or voice memo") },
            minLines = 4,
            maxLines = 9,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                enabled = noteInput.isNotBlank(),
                onClick = { runInstantOrganize(noteInput) }
            ) {
                Text("⚡ Instant Organize", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
            }
            FilledTonalButton(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                enabled = noteInput.isNotBlank() && !isAiSummarizing,
                onClick = {
                    val draft = noteInput.trim()
                    if (organizedNote == null) runInstantOrganize(draft)
                    isAiSummarizing = true
                    errorBanner = null
                    aiSummary = ""
                    statusBanner = "Generating AI deep summary..."
                    scope.launch {
                        val profile = container.refreshHardwareProfile()
                        val sb = StringBuilder()
                        var streamErr: String? = null
                        container.orchestrator.runPrompt(
                            userPrompt = SmartNotesEngine.buildAiPolishPrompt(draft),
                            profile = profile,
                            screenSnapshot = null,
                            includeRag = false,
                            includeTools = false
                        ).collect { ev ->
                            when (ev) {
                                is AiStreamEvent.Token -> {
                                    sb.append(ev.delta)
                                    aiSummary = sb.toString()
                                }
                                is AiStreamEvent.Completed -> if (ev.fullText.isNotBlank()) {
                                    sb.clear()
                                    sb.append(ev.fullText)
                                    aiSummary = sb.toString().trim()
                                }
                                is AiStreamEvent.Error -> streamErr = ev.message
                                is AiStreamEvent.ToolCallsDetected -> Unit
                            }
                        }
                        isAiSummarizing = false
                        val capturedErr = streamErr
                        if (capturedErr != null && aiSummary.isBlank()) {
                            errorBanner = ChatErrorFormatter.formatProviderError(
                                rawError = capturedErr,
                                mode = container.keyStore.activeAiMode,
                                baseUrl = container.keyStore.apiBaseUrl,
                                model = container.keyStore.apiModel
                            )
                            statusBanner = "Instant Offline organization remains ready below"
                        } else if (aiSummary.isNotBlank()) {
                            statusBanner = "AI Deep Summary ready ✓"
                        }
                    }
                }
            ) {
                Text("✨ AI Deep Summary", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
            }
        }

        if (isAiSummarizing) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        statusBanner?.let { st ->
            Text(st, style = MaterialTheme.typography.labelSmall, color = PrivaEmerald)
        }

        errorBanner?.let { err ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = PrivaAmber.copy(alpha = 0.14f)
            ) {
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        organizedNote?.let { note ->
            // Summary Header Card
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = note.suggestedTitle,
                        style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${note.wordCount} words • ~${note.estimatedReadSec}s read • ${note.actionItems.size} actions • ${note.datesAndFigures.size} dates/figures",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Key Points
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("📌 Key Points", style = MaterialTheme.typography.titleSmall)
                    if (note.keyPoints.isEmpty()) {
                        Text("No key points extracted.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        note.keyPoints.forEach { pt ->
                            Text(
                                text = "• $pt",
                                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content)
                            )
                        }
                    }
                }
            }

            // Interactive Action Items
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("✅ Action Items (${note.actionItems.size})", style = MaterialTheme.typography.titleSmall)
                    if (note.actionItems.isEmpty()) {
                        Text(
                            "No explicit action items detected in this note.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        note.actionItems.forEachIndexed { idx, action ->
                            val isChecked = checkedActions[idx] == true
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { checkedActions[idx] = !isChecked }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checkedActions[idx] = it }
                                )
                                Text(
                                    text = action,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        textDirection = TextDirection.Content,
                                        textDecoration = if (isChecked) TextDecoration.LineThrough else TextDecoration.None
                                    ),
                                    color = if (isChecked) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            // Dates & Figures
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("📅 Dates & Figures", style = MaterialTheme.typography.titleSmall)
                    if (note.datesAndFigures.isEmpty()) {
                        Text(
                            "No dates, times, or amounts detected.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            note.datesAndFigures.forEach { entity ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                ) {
                                    Text(
                                        text = entity,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (aiSummary.isNotBlank()) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("✨ AI Executive Summary", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = aiSummary,
                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content)
                        )
                    }
                }
            }

            // Export Row
            val markdownPayload = buildString {
                if (aiSummary.isNotBlank()) {
                    appendLine("## ✨ AI Summary")
                    appendLine(aiSummary)
                    appendLine()
                }
                append(note.formattedMarkdown)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        scope.launch {
                            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                            container.ragStore.indexDocument(
                                title = "Smart Note: ${note.suggestedTitle}".take(64),
                                sourceUri = "smartnotes://$stamp",
                                content = markdownPayload
                            )
                            savedToFiles = true
                            statusBanner = "Saved to Files ✓"
                        }
                    }
                ) {
                    Text(if (savedToFiles) "Saved to Files ✓" else "Save to Files")
                }
                OutlinedButton(
                    onClick = {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText(note.suggestedTitle, markdownPayload))
                        statusBanner = "Copied Markdown ✓"
                    }
                ) {
                    Text("Copy")
                }
                OutlinedButton(
                    onClick = {
                        if (PrivacyFirewall.deny("smart_notes_share")) {
                            Toast.makeText(ctx, AppLocale.pick(
                                "مشاركة الملاحظات متوقفة في وضع «محلي فقط».",
                                "Sharing notes is blocked in Local-only mode."
                            ), Toast.LENGTH_SHORT).show()
                            return@OutlinedButton
                        }
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, note.suggestedTitle)
                            putExtra(Intent.EXTRA_TEXT, markdownPayload)
                        }
                        ctx.startActivity(Intent.createChooser(send, "Share Smart Note"))
                    }
                ) {
                    Text("Share")
                }
            }
            if (savedToFiles && onOpenFilesTab != null) {
                FilledTonalButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onOpenFilesTab
                ) {
                    Text("📂 Open Files (ملفاتي)")
                }
            }
        }
    }
}

