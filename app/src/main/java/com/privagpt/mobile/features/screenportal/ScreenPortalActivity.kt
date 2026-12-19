package com.privagpt.mobile.features.screenportal

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.ai.common.ToolCallRequest
import com.privagpt.mobile.ai.orchestrator.AgentLoopEvent
import com.privagpt.mobile.ai.orchestrator.AgentScreenSafety
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.core.perception.ScreenContextBus
import com.privagpt.mobile.core.perception.ScreenSnapshot
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import com.privagpt.mobile.ui.theme.PrivaGptTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Contextual Screen AI Portal launched from VoiceInteractionSession,
 * Quick Settings Tile, Dashboard, or the Floating Portal Pill.
 */
class ScreenPortalActivity : ComponentActivity() {

    private var activeJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as PrivaGptApplication).container

        val initialSnapshot = AgentScreenSafety.fresh(
            intent?.getStringExtra(EXTRA_SNAPSHOT_JSON)?.let { ScreenSnapshot.fromJson(it) },
            System.currentTimeMillis(),
            container.keyStore.customBlockedPackages
        ) ?: ScreenContextBus.unavailableSnapshot()

        setContent {
            PrivaGptTheme {
                val scope = rememberCoroutineScope()
                var snapshot by remember { mutableStateOf(initialSnapshot) }
                var customQuestion by remember { mutableStateOf("") }
                var aiOutput by remember { mutableStateOf("") }
                var statusLabel by remember { mutableStateOf<String?>(null) }
                var pendingCalls by remember { mutableStateOf<List<ToolCallRequest>>(emptyList()) }
                var isLoading by remember { mutableStateOf(false) }
                var portalRunSeq by remember { mutableLongStateOf(0L) }
                val sheetScroll = rememberScrollState()
                val hasScreenContext = snapshot.pkg != "unknown" && snapshot.nodes.isNotEmpty()

                fun captureVerifiedScreen(): ScreenSnapshot? {
                    val blocked = container.keyStore.customBlockedPackages
                    return AgentScreenSafety.fresh(
                        PrivaAccessibilityService.instance.value?.captureSnapshot(
                            redactSensitive = true,
                            customBlockedPackages = blocked,
                            excludeOwnApp = true,
                            requireVerifiedWindows = true
                        ), System.currentTimeMillis(), blocked
                    )
                }

                LaunchedEffect(Unit) {
                    val initial = if (hasScreenContext) initialSnapshot else captureVerifiedScreen()
                    snapshot = initial ?: ScreenContextBus.unavailableSnapshot()
                    initial?.let(ScreenContextBus::publish)
                }

                fun askOverScreen(prompt: String, includeTools: Boolean = true) {
                    activeJob?.cancel()
                    val myRunId = ++portalRunSeq
                    isLoading = true
                    aiOutput = ""
                    statusLabel = "Thinking..."
                    pendingCalls = emptyList()
                    activeJob = scope.launch {
                        com.privagpt.mobile.core.safety.AgentExecutionMonitor.registerStopHandler {
                            portalRunSeq++
                            activeJob?.cancel()
                            activeJob = null
                            isLoading = false
                            statusLabel = "Stopped"
                        }
                        try {
                            val profile = container.refreshHardwareProfile()
                            val logs = mutableListOf<String>()
                            container.orchestrator.runAutonomousAgent(
                                userPrompt = prompt,
                                profile = profile,
                                initialSnapshot = snapshot,
                                captureLiveScreen = includeTools,
                                includeRag = false,
                                includeTools = includeTools,
                                autoExecuteSafeTools = includeTools && container.keyStore.autoExecuteSafeTools,
                                maxSteps = 6,
                                modeOverride = PreferredAiMode.LOCAL_GGUF,
                                modeTag = "SCREEN_PORTAL"
                            ).collect { ev ->
                                if (portalRunSeq != myRunId) return@collect
                                when (ev) {
                                    is AgentLoopEvent.StepStarted -> statusLabel = ev.status
                                    is AgentLoopEvent.StreamingDelta -> {
                                        aiOutput = if (logs.isEmpty()) ev.accumulatedText else logs.joinToString("\n") + "\n\n" + ev.accumulatedText
                                    }
                                    is AgentLoopEvent.ToolStarted -> {
                                        statusLabel = "Step ${ev.step}: Running ${ev.call.tool}..."
                                    }
                                    is AgentLoopEvent.ToolCompleted -> {
                                        logs.add("Step ${ev.step} • ${ev.call.tool}: ${ev.result.output}")
                                        aiOutput = logs.joinToString("\n")
                                    }
                                    is AgentLoopEvent.ConfirmationRequired -> {
                                        statusLabel = "Confirmation needed"
                                        aiOutput = (logs + ev.text).joinToString("\n")
                                        pendingCalls = ev.calls
                                        isLoading = false
                                    }
                                    is AgentLoopEvent.Finished -> {
                                        statusLabel = null
                                        aiOutput = ev.fullText
                                        isLoading = false
                                    }
                                    is AgentLoopEvent.Error -> {
                                        statusLabel = null
                                        aiOutput = com.privagpt.mobile.features.chat.ChatErrorFormatter.formatProviderError(
                                            rawError = ev.message,
                                            mode = PreferredAiMode.LOCAL_GGUF,
                                            baseUrl = container.keyStore.apiBaseUrl,
                                            model = container.keyStore.apiModel
                                        )
                                        isLoading = false
                                    }
                                }
                            }
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (t: Throwable) {
                            if (portalRunSeq == myRunId) {
                                aiOutput = com.privagpt.mobile.features.chat.ChatErrorFormatter.formatProviderError(
                                    rawError = t.message ?: t.javaClass.simpleName,
                                    mode = PreferredAiMode.LOCAL_GGUF,
                                    baseUrl = container.keyStore.apiBaseUrl,
                                    model = container.keyStore.apiModel
                                )
                            }
                        } finally {
                            if (portalRunSeq == myRunId) {
                                isLoading = false
                                statusLabel = null
                                com.privagpt.mobile.core.safety.AgentExecutionMonitor.finishRun()
                            }
                        }
                    }
                }

                LaunchedEffect(aiOutput.length) {
                    if (aiOutput.isNotBlank() && isLoading) {
                        sheetScroll.scrollTo(sheetScroll.maxValue)
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.5f)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .navigationBarsPadding()
                            .imePadding(),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 680.dp),
                            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp)
                                    .verticalScroll(sheetScroll)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Screen AI Portal",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "${snapshot.nodes.size} nodes • ${snapshot.extractionMs}ms • ${snapshot.redactedCount} redacted",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }

                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "App: ${snapshot.pkg} (${snapshot.source.name})",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace
                                )

                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    AssistChip(
                                        enabled = hasScreenContext && !isLoading,
                                        onClick = {
                                            aiOutput = ScreenPortalHelper.formatOfflineDigest(snapshot)
                                        },
                                        label = { Text("⚡ Instant Digest") }
                                    )
                                    AssistChip(
                                        enabled = hasScreenContext && !isLoading,
                                        onClick = {
                                            askOverScreen(
                                                "Translate all visible content on this screen into Arabic (or English if already Arabic), cleanly structured.",
                                                includeTools = false
                                            )
                                        },
                                        label = { Text("Translate Screen") }
                                    )
                                    AssistChip(
                                        enabled = hasScreenContext && !isLoading,
                                        onClick = {
                                            askOverScreen(
                                                "Summarize what is shown on this screen in 3-5 clear bullet points.",
                                                includeTools = false
                                            )
                                        },
                                        label = { Text("Summarize Page") }
                                    )
                                    AssistChip(
                                        enabled = hasScreenContext && !isLoading,
                                        onClick = {
                                            val localEntities = ScreenPortalHelper.extractStructuredOffline(snapshot)
                                            aiOutput = buildString {
                                                appendLine("Instant Offline Extraction:")
                                                appendLine("URLs: ${localEntities.urls.ifEmpty { listOf("none") }.joinToString()}")
                                                appendLine("Emails: ${localEntities.emails.ifEmpty { listOf("none") }.joinToString()}")
                                                appendLine("Phones: ${localEntities.phones.ifEmpty { listOf("none") }.joinToString()}")
                                                appendLine("Prices: ${localEntities.prices.ifEmpty { listOf("none") }.joinToString()}")
                                                appendLine("Interactive controls: ${localEntities.interactiveNodesCount}")
                                            }
                                        },
                                        label = { Text("Extract Data") }
                                    )
                                    AssistChip(
                                        enabled = !isLoading,
                                        onClick = {
                                            scope.launch {
                                                val fresh = captureVerifiedScreen()
                                                snapshot = fresh ?: ScreenContextBus.unavailableSnapshot()
                                                if (fresh != null) ScreenContextBus.publish(fresh)
                                                else aiOutput = "Couldn't verify the current screen. Check Accessibility and capture again; the old snapshot was cleared."
                                            }
                                        },
                                        label = { Text("Capture Screen") }
                                    )
                                }

                                Spacer(Modifier.height(10.dp))
                                if (!hasScreenContext) {
                                    Text(
                                        text = "No active foreground screen was captured yet. You can load a demo screen to test instantly or enable Accessibility:",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        AssistChip(
                                            onClick = {
                                                val demo = ScreenPortalHelper.buildDemoSnapshot()
                                                snapshot = demo
                                                ScreenContextBus.publish(demo)
                                                aiOutput = ScreenPortalHelper.formatOfflineDigest(demo)
                                            },
                                            label = { Text("Load Demo Screen") }
                                        )
                                        AssistChip(
                                            onClick = {
                                                runCatching {
                                                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                                }
                                            },
                                            label = { Text("Enable Accessibility") }
                                        )
                                    }
                                    Spacer(Modifier.height(10.dp))
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = customQuestion,
                                        onValueChange = { customQuestion = it },
                                        label = { Text("Ask AI or run task (e.g. open WhatsApp...)") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(
                                        enabled = customQuestion.isNotBlank() && !isLoading,
                                        onClick = { askOverScreen(customQuestion, includeTools = true) }
                                    ) {
                                        Text("Go")
                                    }
                                }

                                if (isLoading) {
                                    Spacer(Modifier.height(10.dp))
                                    statusLabel?.let {
                                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                                        Spacer(Modifier.height(4.dp))
                                    }
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }

                                if (aiOutput.isNotBlank()) {
                                    Spacer(Modifier.height(12.dp))
                                    Card(
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        SelectionContainer {
                                            Text(
                                                text = aiOutput,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    textDirection = TextDirection.Content
                                                ),
                                                modifier = Modifier.padding(12.dp)
                                            )
                                        }
                                    }
                                }

                                if (pendingCalls.isNotEmpty()) {
                                    Spacer(Modifier.height(10.dp))
                                    Button(
                                        modifier = Modifier.fillMaxWidth(),
                                        onClick = {
                                            scope.launch {
                                                val results = mutableListOf<String>()
                                                for (call in pendingCalls) {
                                                    val res = container.orchestrator.executeValidatedToolCall(
                                                        call = call,
                                                        bypassConfirmation = true,
                                                        modeTag = "SCREEN_PORTAL"
                                                    )
                                                    results.add("${call.tool}: ${res.output}")
                                                }
                                                aiOutput = results.joinToString("\n")
                                                pendingCalls = emptyList()
                                            }
                                        }
                                    ) {
                                        Text("Approve & Execute (${pendingCalls.size})")
                                    }
                                }

                                Spacer(Modifier.height(14.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (isLoading) {
                                        OutlinedButton(
                                            modifier = Modifier.weight(1f),
                                            onClick = {
                                                portalRunSeq++
                                                activeJob?.cancel()
                                                activeJob = null
                                                isLoading = false
                                                statusLabel = "Stopped"
                                            }
                                        ) {
                                            Text("Stop")
                                        }
                                    }
                                    OutlinedButton(
                                        modifier = Modifier.weight(1f),
                                        onClick = { finish() }
                                    ) {
                                        Text("Dismiss")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        activeJob?.cancel()
        activeJob = null
        com.privagpt.mobile.core.safety.AgentExecutionMonitor.finishRun()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_SNAPSHOT_JSON = "snapshot_json"
        const val EXTRA_SCREENSHOT_PATH = "screenshot_path"
        const val EXTRA_CAPTURE_VIA_SHIZUKU = "capture_via_shizuku"
    }
}
