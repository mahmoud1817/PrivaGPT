package com.privagpt.mobile.features.websearch

import com.privagpt.mobile.ui.theme.tr
import com.privagpt.mobile.core.privacy.PrivacyFirewall
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.ai.common.AiStreamEvent
import com.privagpt.mobile.features.chat.ChatErrorFormatter
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaAmber
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WebSearchScreen(
    onBack: () -> Unit,
    onOpenFilesTab: (() -> Unit)? = null
) {
    val ctx = LocalContext.current
    val container = remember { (ctx.applicationContext as PrivaGptApplication).container }
    val scope = rememberCoroutineScope()

    var queryDraft by remember { mutableStateOf("") }
    var searchResponse by remember { mutableStateOf<WebSearchResponse?>(null) }
    var isSearching by remember { mutableStateOf(false) }
    var aiAnswer by remember { mutableStateOf("") }
    var isSummarizing by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var errorBanner by remember { mutableStateOf<String?>(null) }
    var savedOnce by remember { mutableStateOf(false) }

    fun executeSearch(q: String) {
        val clean = q.trim()
        if (clean.isEmpty() || isSearching) return
        queryDraft = clean
        isSearching = true
        aiAnswer = ""
        errorBanner = null
        savedOnce = false
        statusBanner = "Searching live web sources..."
        scope.launch {
            val res = WebSearchEngine.searchLive(clean)
            searchResponse = res
            isSearching = false
            statusBanner = when {
                res.fromCache -> "⚡ 0ms (Cached) • ${res.hits.size} sources"
                res.offlineFallbackUsed -> "Offline/no instant match (${res.elapsedMs}ms) — browser link ready"
                else -> "⚡ ${res.elapsedMs}ms • ${res.hits.size} live sources"
            }
        }
    }

    val badgeText = searchResponse?.let { r ->
        if (r.fromCache) "⚡ 0ms (Cached)" else "⚡ ${r.elapsedMs}ms • ${r.hits.size} sources"
    } ?: "⚡ Ready"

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
                color = PrivaEmerald.copy(alpha = 0.16f)
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaEmerald,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        Text("Live Web Search & Grounded Answers", style = MaterialTheme.typography.titleLarge)

        // Trending quick search chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("الذكاء الاصطناعي", "Kotlin", "مصر", "Android").forEach { topic ->
                AssistChip(
                    onClick = { executeSearch(topic) },
                    label = { Text(topic) }
                )
            }
            AssistChip(
                onClick = {
                    queryDraft = ""
                    searchResponse = null
                    aiAnswer = ""
                    errorBanner = null
                    statusBanner = null
                    savedOnce = false
                },
                label = { Text("Clear") }
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = queryDraft,
                onValueChange = { queryDraft = it },
                label = { Text("Search Wikipedia & DuckDuckGo live") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { executeSearch(queryDraft) }),
                modifier = Modifier.weight(1f)
            )
            Button(
                enabled = queryDraft.isNotBlank() && !isSearching,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                onClick = { executeSearch(queryDraft) }
            ) {
                Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(tr("بحث", "Search"))
            }
        }

        if (isSearching || isSummarizing) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        statusBanner?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = PrivaEmerald)
        }

        searchResponse?.let { resp ->
            if (resp.hits.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        modifier = Modifier.weight(1f),
                        enabled = !isSummarizing && !resp.offlineFallbackUsed,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = {
                            isSummarizing = true
                            aiAnswer = ""
                            errorBanner = null
                            scope.launch {
                                val profile = container.refreshHardwareProfile()
                                val sb = StringBuilder()
                                var streamErr: String? = null
                                container.orchestrator.runPrompt(
                                    userPrompt = WebSearchEngine.buildAiSynthesisPrompt(resp.query, resp.hits),
                                    profile = profile,
                                    screenSnapshot = null,
                                    includeRag = false,
                                    includeTools = false
                                ).collect { ev ->
                                    when (ev) {
                                        is AiStreamEvent.Token -> {
                                            sb.append(ev.delta)
                                            aiAnswer = sb.toString()
                                        }
                                        is AiStreamEvent.Completed -> if (ev.fullText.isNotBlank()) {
                                            sb.clear(); sb.append(ev.fullText); aiAnswer = sb.toString().trim()
                                        }
                                        is AiStreamEvent.Error -> streamErr = ev.message
                                        is AiStreamEvent.ToolCallsDetected -> Unit
                                    }
                                }
                                isSummarizing = false
                                val err = streamErr
                                if (err != null && aiAnswer.isBlank()) {
                                    errorBanner = ChatErrorFormatter.formatProviderError(
                                        rawError = err,
                                        mode = container.keyStore.activeAiMode,
                                        baseUrl = container.keyStore.apiBaseUrl,
                                        model = container.keyStore.apiModel
                                    )
                                }
                            }
                        }
                    ) {
                        Text("✨ AI Grounded Answer", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                    }
                    Button(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = {
                            scope.launch {
                                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
                                val md = WebSearchEngine.formatMarkdownReport(resp, aiAnswer.takeIf { it.isNotBlank() })
                                container.ragStore.indexDocument(
                                    title = "Web Research: ${resp.query}".take(64),
                                    sourceUri = "websearch://$stamp",
                                    content = md
                                )
                                savedOnce = true
                                statusBanner = "Saved to Files ✓"
                            }
                        }
                    ) {
                        Text(if (savedOnce) "Saved ✓" else "📂 Save to Files", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                    }
                }
            }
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

        if (aiAnswer.isNotBlank()) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.52f))
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("✨ Cited Answer", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = aiAnswer,
                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content)
                    )
                }
            }
        }

        val hits = searchResponse?.hits.orEmpty()
        if (hits.isNotEmpty()) {
            Text("Sources (${hits.size})", style = MaterialTheme.typography.titleSmall)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                hits.forEachIndexed { idx, hit ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            ) {
                                Text(
                                    text = "[${idx + 1}] ${hit.title}",
                                    style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = hit.sourceDomain,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PrivaCyan
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = hit.snippet,
                                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedButton(
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                onClick = {
                                    if (PrivacyFirewall.deny("external_search")) {
                                        statusBanner = com.privagpt.mobile.ui.theme.AppLocale.pick(
                                            "الوضع المحلي فقط يمنع فتح الرابط في المتصفح.",
                                            "Local-only mode blocks opening links in the browser.", ctx)
                                        return@OutlinedButton
                                    }
                                    runCatching {
                                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(hit.url)))
                                    }.onFailure {
                                        statusBanner = "No browser app installed on device to open URL."
                                    }
                                }
                            ) {
                                Text("Open", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }
    }
}
