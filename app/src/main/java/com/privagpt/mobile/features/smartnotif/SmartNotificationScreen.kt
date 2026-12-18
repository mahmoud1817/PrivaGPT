package com.privagpt.mobile.features.smartnotif

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import com.privagpt.mobile.features.autoreply.AutoReplyEngine
import com.privagpt.mobile.features.chat.ChatErrorFormatter
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaAmber
import com.privagpt.mobile.ui.theme.PrivaEmerald
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SmartNotificationScreen(
    onBack: () -> Unit,
    onOpenFilesTab: (() -> Unit)? = null
) {
    val ctx = LocalContext.current
    val container = remember { (ctx.applicationContext as PrivaGptApplication).container }
    val scope = rememberCoroutineScope()

    val listenerConnected by PrivaNotificationListenerService.isConnected.collectAsState()
    val liveCaptured by PrivaNotificationListenerService.captured.collectAsState()
    var demoItems by remember { mutableStateOf<List<CapturedNotificationItem>>(emptyList()) }
    var maskSensitive by remember { mutableStateOf(container.keyStore.redactSensitiveNodes) }
    var selectedBucket by remember { mutableStateOf<NotificationPriorityBucket?>(null) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var aiSummary by remember { mutableStateOf("") }
    var isSummarizing by remember { mutableStateOf(false) }
    var errorBanner by remember { mutableStateOf<String?>(null) }
    var savedOnce by remember { mutableStateOf(false) }

    val activeItems = remember(liveCaptured, demoItems) {
        if (demoItems.isNotEmpty()) demoItems else liveCaptured
    }
    val digest = remember(activeItems, maskSensitive) {
        SmartNotificationEngine.analyzeNotifications(activeItems, maskSensitive = maskSensitive)
    }
    val visibleItems = remember(digest, selectedBucket) {
        val b = selectedBucket
        if (b == null) digest.classified else digest.classified.filter { it.bucket == b }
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
                color = if (listenerConnected) PrivaEmerald.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = if (listenerConnected) "Listener Active" else "Demo / Manual",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (listenerConnected) PrivaEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        Text("Smart Notifications & Priority Shield", style = MaterialTheme.typography.titleLarge)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AssistChip(
                onClick = {
                    demoItems = SmartNotificationEngine.sampleNotificationBurst()
                    aiSummary = ""; errorBanner = null; savedOnce = false
                    statusBanner = "⚡ Loaded 6 mixed notifications & classified in <3ms"
                },
                label = { Text("🧪 Load Demo Burst") }
            )
            AssistChip(
                onClick = {
                    runCatching {
                        ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    }
                },
                label = { Text("🔔 Notification Access") }
            )
            if (!listenerConnected) {
                AssistChip(
                    onClick = {
                        ctx.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${ctx.packageName}")
                            )
                        )
                    },
                    label = { Text("🔓 App Info (Restricted)") }
                )
            }
            FilterChip(
                selected = maskSensitive,
                onClick = { maskSensitive = !maskSensitive },
                label = { Text("🔒 Mask OTPs") }
            )
            AssistChip(
                onClick = {
                    demoItems = emptyList()
                    PrivaNotificationListenerService.clearCaptured()
                    aiSummary = ""; errorBanner = null; savedOnce = false; statusBanner = null
                },
                label = { Text("Clear") }
            )
        }

        // Executive Digest Card
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "📊 Executive Digest (${digest.totalCount} total)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DigestPill("🚨 ${digest.urgentCount} Urgent")
                    DigestPill("💬 ${digest.peopleCount} People")
                    DigestPill("📌 ${digest.workCount} Work")
                    DigestPill("🔕 ${digest.mutedNoiseCount} Muted")
                }
                Text(
                    text = digest.headlineDigest,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        modifier = Modifier.weight(1f),
                        enabled = digest.classified.isNotEmpty() && !isSummarizing,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        onClick = {
                            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
                            val safePayload = SmartNotificationEngine.formatMarkdownDigest(digest, stamp)
                            isSummarizing = true
                            errorBanner = null
                            aiSummary = ""
                            scope.launch {
                                val profile = container.refreshHardwareProfile()
                                val sb = StringBuilder()
                                var streamErr: String? = null
                                container.orchestrator.runPrompt(
                                    userPrompt = "Write a concise 3-bullet action summary from these masked notifications (ignore promotional spam):\n\n$safePayload",
                                    profile = profile,
                                    screenSnapshot = null,
                                    includeRag = false,
                                    includeTools = false,
                                    modeOverride = com.privagpt.mobile.core.hardware.PreferredAiMode.LOCAL_GGUF
                                ).collect { ev ->
                                    when (ev) {
                                        is AiStreamEvent.Token -> {
                                            sb.append(ev.delta)
                                            aiSummary = sb.toString()
                                        }
                                        is AiStreamEvent.Completed -> if (ev.fullText.isNotBlank()) {
                                            sb.clear(); sb.append(ev.fullText); aiSummary = sb.toString().trim()
                                        }
                                        is AiStreamEvent.Error -> streamErr = ev.message
                                        is AiStreamEvent.ToolCallsDetected -> Unit
                                    }
                                }
                                isSummarizing = false
                                val err = streamErr
                                if (err != null && aiSummary.isBlank()) {
                                    errorBanner = ChatErrorFormatter.formatProviderError(
                                        rawError = err,
                                        mode = com.privagpt.mobile.core.hardware.PreferredAiMode.LOCAL_GGUF,
                                        baseUrl = container.keyStore.apiBaseUrl,
                                        model = container.keyStore.apiModel
                                    )
                                }
                            }
                        }
                    ) {
                        Text("✨ AI Summary", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                    }
                    Button(
                        modifier = Modifier.weight(1f),
                        enabled = digest.classified.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        onClick = {
                            scope.launch {
                                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
                                val md = SmartNotificationEngine.formatMarkdownDigest(digest, stamp)
                                container.ragStore.indexDocument(
                                    title = "Notifications Digest $stamp",
                                    sourceUri = "smartnotif://$stamp",
                                    content = md
                                )
                                savedOnce = true
                                statusBanner = "Saved Digest to Files ✓"
                            }
                        }
                    ) {
                        Text(if (savedOnce) "Saved ✓" else "Save Digest to Files", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        if (isSummarizing) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        statusBanner?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = PrivaEmerald)
        }
        if (savedOnce && onOpenFilesTab != null) {
            FilledTonalButton(modifier = Modifier.fillMaxWidth(), onClick = onOpenFilesTab) {
                Text("📂 Open Files (ملفاتي)")
            }
        }
        errorBanner?.let { err ->
            Surface(shape = RoundedCornerShape(10.dp), color = PrivaAmber.copy(alpha = 0.14f)) {
                Text(err, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
            }
        }
        if (aiSummary.isNotBlank()) {
            Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("✨ AI Notification Briefing", style = MaterialTheme.typography.labelSmall)
                    Text(aiSummary, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
                }
            }
        }

        // Bucket Filters
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = selectedBucket == null,
                onClick = { selectedBucket = null },
                label = { Text("All (${digest.totalCount})") }
            )
            NotificationPriorityBucket.entries.forEach { b ->
                FilterChip(
                    selected = selectedBucket == b,
                    onClick = { selectedBucket = b },
                    label = { Text(b.label) }
                )
            }
        }

        // Notification Feed Cards
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            visibleItems.forEach { classified ->
                val item = classified.item
                val quickReplies = remember(item.id, classified.bucket) {
                    if (classified.bucket == NotificationPriorityBucket.PEOPLE ||
                        classified.bucket == NotificationPriorityBucket.URGENT
                    ) {
                        AutoReplyEngine.generateInstantReplies("${item.title} ${item.body}").second.take(2)
                    } else {
                        emptyList()
                    }
                }
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (classified.bucket == NotificationPriorityBucket.NOISE) {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f)
                        }
                    )
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${item.appLabel} • ${classified.bucket.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (classified.bucket == NotificationPriorityBucket.URGENT) PrivaAmber else MaterialTheme.colorScheme.primary
                            )
                            if (classified.containsSensitiveOtp) {
                                Text("🔒 OTP Shield", style = MaterialTheme.typography.labelSmall, color = PrivaEmerald)
                            }
                        }
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = classified.maskedBody,
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (quickReplies.isNotEmpty() || PrivaNotificationListenerService.hasInlineReply(item.id)) {
                            val canInlineReply = PrivaNotificationListenerService.hasInlineReply(item.id)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                AssistChip(
                                    onClick = {
                                        val opened = PrivaNotificationListenerService.openNotificationContent(
                                            ctx,
                                            item.id,
                                            item.packageName
                                        )
                                        if (!opened) {
                                            statusBanner = "Could not open ${item.appLabel}"
                                        }
                                    },
                                    label = { Text("↗ Open", style = MaterialTheme.typography.labelSmall) }
                                )
                                quickReplies.forEach { reply ->
                                    AssistChip(
                                        onClick = {
                                            if (canInlineReply && PrivaNotificationListenerService.sendInlineReply(ctx, item.id, reply.replyText)) {
                                                statusBanner = "🚀 Sent direct reply to ${item.appLabel} ✓"
                                            } else {
                                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                cm.setPrimaryClip(ClipData.newPlainText("Quick Reply", reply.replyText))
                                                statusBanner = "Copied reply: ${reply.replyText.take(36)}..."
                                            }
                                        },
                                        label = {
                                            val prefix = if (canInlineReply) "🚀" else "↩"
                                            Text("$prefix ${reply.replyText.take(32)}...", style = MaterialTheme.typography.labelSmall)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DigestPill(text: String) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}
