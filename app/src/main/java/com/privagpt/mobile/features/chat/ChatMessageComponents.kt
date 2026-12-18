package com.privagpt.mobile.features.chat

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.privagpt.mobile.R
import com.privagpt.mobile.ai.common.ChatTurn
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.data.db.ChatMessageEntity
import com.privagpt.mobile.ui.theme.AURORA
import com.privagpt.mobile.ui.theme.AuroraPulse
import com.privagpt.mobile.ui.theme.AuroraSky
import com.privagpt.mobile.ui.theme.LocalAppearance
import com.privagpt.mobile.ui.theme.LocalThemeSpec
import com.privagpt.mobile.ui.theme.PrivaIcons
import com.privagpt.mobile.ui.theme.themeCardBorder
import com.privagpt.mobile.ui.theme.themeCyan
import com.privagpt.mobile.ui.theme.tr
import java.util.Locale

data class ChatSegment(
    val isCode: Boolean,
    val lang: String,
    val body: String
)

@Composable
fun EmptyChatHero(
    mode: PreferredAiMode,
    needsCloudKey: Boolean,
    onSetup: () -> Unit,
    onFiles: () -> Unit,
    onPickPrompt: (String) -> Unit
) {
    val modeDescription = when (mode) {
        PreferredAiMode.LOCAL_GGUF -> R.string.chat_local
        PreferredAiMode.CLOUD_OPENAI -> if (needsCloudKey) R.string.chat_key_needed else R.string.chat_cloud
        PreferredAiMode.HYBRID_LOCAL_CLOUD -> R.string.chat_hybrid
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        if (LocalAppearance.current == AURORA) {
            AuroraSky()
        } else {
            Icon(
                PrivaIcons.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp)
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(stringResource(R.string.chat_intro), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(modeDescription),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onSetup) { Text(stringResource(R.string.chat_setup)) }
            OutlinedButton(onClick = onFiles) { Text(stringResource(R.string.chat_files)) }
        }
        Spacer(Modifier.height(12.dp))
        for (id in listOf(R.string.chat_starter_study, R.string.chat_starter_email)) {
            val prompt = stringResource(id)
            AssistChip(onClick = { onPickPrompt(prompt) }, label = { Text(prompt) })
        }
    }
}

@Composable
fun ChatBubble(
    msg: ChatMessageEntity,
    isStreamingThis: Boolean,
    canRegenerate: Boolean,
    onCopy: (String) -> Unit,
    onSpeak: (String) -> Unit,
    onRegenerate: () -> Unit,
    onOpenEngineSettings: () -> Unit
) {
    val spec = LocalThemeSpec.current
    val isUser = msg.role == ChatTurn.USER
    val containerColor = if (isUser) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val bubbleShape = if (isUser) spec.userBubbleShape else spec.assistantBubbleShape
    val bubbleModifier = if (isUser) {
        Modifier.widthIn(max = 330.dp)
    } else {
        Modifier
            .widthIn(max = 330.dp)
            .themeCardBorder(bubbleShape)
    }
    val cyan = themeCyan()

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Card(
            shape = bubbleShape,
            colors = CardDefaults.cardColors(containerColor = containerColor),
            modifier = bubbleModifier
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (msg.content.isBlank() && isStreamingThis) {
                    if (spec.hasAmbientMotion) AuroraPulse()
                    Text(
                        text = stringResource(R.string.reply_pending),
                        style = MaterialTheme.typography.bodyMedium,
                        color = cyan
                    )
                } else {
                    SelectionContainer {
                        FormattedChatBody(text = storedChatDisplayText(msg), onCopyCode = onCopy)
                    }
                }

                if (!isUser && msg.content.isNotBlank()) {
                    val metricsParts = buildList {
                        if (msg.modelLabel.isNotBlank()) add(msg.modelLabel)
                        msg.tokensPerSec?.let { add(String.format(Locale.US, "%.1f tok/s", it)) }
                        if (msg.latencyMs > 0L) add("${msg.latencyMs}ms")
                    }
                    if (metricsParts.isNotEmpty()) {
                        Text(
                            text = metricsParts.joinToString(" • "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (ChatErrorFormatter.isConfigurationError(msg.content)) {
                        OutlinedButton(
                            onClick = onOpenEngineSettings,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                tr("فتح إعدادات المحرك", "Open Engine Settings"),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = { onCopy(msg.content) },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Icon(PrivaIcons.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr("نسخ", "Copy"), style = MaterialTheme.typography.labelSmall)
                        }
                        TextButton(
                            onClick = { onSpeak(msg.content) },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Icon(PrivaIcons.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr("استماع", "Speak"), style = MaterialTheme.typography.labelSmall)
                        }
                        if (canRegenerate) {
                            TextButton(
                                onClick = onRegenerate,
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(tr("إعادة", "Retry"), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FormattedChatBody(
    text: String,
    onCopyCode: (String) -> Unit
) {
    val segments = remember(text) { parseMarkdownSegments(text) }
    val inlineBg = MaterialTheme.colorScheme.surfaceVariant
    val codeBg = MaterialTheme.colorScheme.surfaceContainer
    val cyan = themeCyan()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        segments.forEach { seg ->
            if (seg.isCode) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = codeBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = seg.lang.ifBlank { "code" },
                                style = MaterialTheme.typography.labelSmall,
                                color = cyan
                            )
                            Text(
                                text = tr("نسخ", "Copy"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable { onCopyCode(seg.body) }
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = seg.body,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        )
                    }
                }
            } else {
                Text(
                    text = formatInlineMarkdown(seg.body, inlineBg),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        textDirection = TextDirection.Content
                    )
                )
            }
        }
    }
}

fun parseMarkdownSegments(input: String): List<ChatSegment> {
    val result = mutableListOf<ChatSegment>()
    val regex = Regex("```([a-zA-Z0-9_+-]*)\\r?\\n([\\s\\S]*?)```")
    var cursor = 0
    for (match in regex.findAll(input)) {
        if (match.range.first > cursor) {
            val plain = input.substring(cursor, match.range.first).trim()
            if (plain.isNotEmpty()) result.add(ChatSegment(isCode = false, lang = "", body = plain))
        }
        val lang = match.groupValues[1].trim()
        val code = match.groupValues[2].trimEnd()
        result.add(ChatSegment(isCode = true, lang = lang, body = code))
        cursor = match.range.last + 1
    }
    if (cursor < input.length) {
        val tail = input.substring(cursor).trim()
        if (tail.isNotEmpty()) result.add(ChatSegment(isCode = false, lang = "", body = tail))
    }
    if (result.isEmpty()) {
        result.add(ChatSegment(isCode = false, lang = "", body = input))
    }
    return result
}

fun formatInlineMarkdown(text: String, inlineCodeBg: Color = Color(0xFF1B2436)): AnnotatedString {
    return buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("**", i) -> {
                    val end = text.indexOf("**", i + 2)
                    if (end > i + 2) {
                        val inner = text.substring(i + 2, end)
                        pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                        append(inner)
                        pop()
                        i = end + 2
                    } else {
                        append("**")
                        i += 2
                    }
                }
                text[i] == '`' -> {
                    val end = text.indexOf('`', i + 1)
                    if (end > i + 1) {
                        val inner = text.substring(i + 1, end)
                        pushStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                background = inlineCodeBg
                            )
                        )
                        append(inner)
                        pop()
                        i = end + 1
                    } else {
                        append('`')
                        i++
                    }
                }
                else -> {
                    append(text[i])
                    i++
                }
            }
        }
    }
}
