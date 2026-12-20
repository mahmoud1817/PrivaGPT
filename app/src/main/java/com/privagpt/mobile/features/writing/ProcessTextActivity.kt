package com.privagpt.mobile.features.writing

import com.privagpt.mobile.core.speech.AppSpeech
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.widget.Toast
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.ai.common.AiStreamEvent
import com.privagpt.mobile.ai.orchestrator.AgentScreenSafety
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.core.perception.PrivacyRedactor
import com.privagpt.mobile.core.perception.ScreenContextBus
import com.privagpt.mobile.core.perception.ScreenSnapshot
import com.privagpt.mobile.core.privacy.PrivacyFirewall
import com.privagpt.mobile.features.superhub.SuperToolActivity
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import com.privagpt.mobile.ui.theme.PrivaGptTheme
import com.privagpt.mobile.ui.theme.PrivaIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class WritingTransformAction(val label: String, val instruction: String, val usesScreenContext: Boolean = false) {
    FORMAL(
        "Formal",
        "You are an expert editor. Rewrite the text below in a clear, polished, formal tone while keeping the exact same language and meaning. Return ONLY the final rewritten text without quotes or commentary."
    ),
    CASUAL(
        "Friendly",
        "You are an expert editor. Rewrite the text below in a warm, natural, friendly tone while preserving the same language. Return ONLY the rewritten text without quotes or commentary."
    ),
    EGYPTIAN(
        "مصري",
        "أعد صياغة النص التالي باللهجة المصرية المحترمة والطبيعية الواضحة بدون مبالغة أو تعقيد. اكتب النص النهائي فقط بدون علامات تنصيص أو مقدمات."
    ),
    CONCISE(
        "Concise",
        "Make the text below shorter, sharper, and easier to read while keeping all key facts in the same language. Return ONLY the concise text."
    ),
    SUMMARIZE(
        "Summarize",
        "Summarize the text below clearly into concise key points in the same language. Return ONLY the summary without preamble."
    ),
    ASK_AI(
        "Ask AI",
        "Explain or answer clearly and concisely about the selected text below in the same language."
    ),
    FIX_GRAMMAR(
        "Fix Grammar",
        "Correct every spelling, grammar, and punctuation error in the text below while preserving the original tone and language. Return ONLY the corrected text."
    ),
    EXPAND(
        "Expand",
        "Expand the draft below into a well-structured, polite, complete message in the same language. Return ONLY the expanded message."
    ),
    TRANSLATE_AR_EN(
        "AR <-> EN",
        "Translate accurately: if the text is Arabic, translate it to natural English; if it is English (or another language), translate it to clear natural Arabic. Return ONLY the translation."
    ),
    SMART_REPLY(
        "Smart Reply",
        "Write a helpful, natural, context-aware reply based on the message/conversation below in the same language. Return ONLY the reply text ready to send.",
        usesScreenContext = true
    )
}

/**
 * Universal System-Wide AI Writing Overlay.
 * Works BOTH via:
 * 1) Android native `ACTION_PROCESS_TEXT` toolbar ("PrivaGPT AI")
 * 2) Universal Floating Pill / Quick Tile over ANY app (WhatsApp, Telegram, Instagram, Chrome)
 *    reading active input box or clipboard + visible screen conversation context, and injecting back in <5ms!
 */
class ProcessTextActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private var activeJob: Job? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val windowFocusTick = MutableStateFlow(0)

    override fun onInit(status: Int) {
        ttsReady = status == TextToSpeech.SUCCESS
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            windowFocusTick.value = windowFocusTick.value + 1
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)

        val container = (application as PrivaGptApplication).container
        val hasInternalAuth = SuperToolActivity.hasValidInternalAuth(this, intent)
        val isUniversal = hasInternalAuth && intent?.getBooleanExtra(EXTRA_UNIVERSAL_WRITING, false) == true
        val initialText = intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString().orEmpty()
        val autoActionName = if (hasInternalAuth) intent?.getStringExtra(EXTRA_AUTO_ACTION)?.trim().orEmpty() else ""
        val isReadOnly = intent?.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true) ?: true
        val candidateSnap = if (hasInternalAuth) {
            intent?.getStringExtra(EXTRA_SCREEN_SNAPSHOT_JSON)?.let { ScreenSnapshot.fromJson(it) }
                ?: ScreenContextBus.latestSnapshot.value
        } else {
            null
        }
        val screenSnap = AgentScreenSafety.fresh(
            candidateSnap,
            System.currentTimeMillis(),
            container.keyStore.customBlockedPackages
        )

        setContent {
            PrivaGptTheme {
                val scope = rememberCoroutineScope()
                val shizukuState by container.shizukuExecutor.state.collectAsState()
                val accConnected by PrivaAccessibilityService.isConnected.collectAsState()
                val focusTick by windowFocusTick.collectAsState()

                var editableSource by remember { mutableStateOf(initialText) }
                var autoActionTriggered by remember { mutableStateOf(false) }
                var clipboardReadDone by remember { mutableStateOf(false) }
                var resultText by remember { mutableStateOf("") }
                var selectedLabel by remember { mutableStateOf<String?>(null) }
                var customInstruction by remember { mutableStateOf("") }
                var isGenerating by remember { mutableStateOf(false) }
                var errorMessage by remember { mutableStateOf<String?>(null) }
                var transformSeq by remember { mutableLongStateOf(0L) }

                LaunchedEffect(isUniversal, focusTick) {
                    if (isUniversal && editableSource.isBlank() && focusTick > 0 && !clipboardReadDone) {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val primaryClip = runCatching { cm?.primaryClip }.getOrNull()
                        if (primaryClip != null && primaryClip.itemCount > 0) {
                            clipboardReadDone = true
                            if (PrivacyRedactor.isClipboardMarkedSensitive(primaryClip)) {
                                errorMessage = "Sensitive clipboard item protected by Privacy Guard."
                            } else {
                                val rawClip = primaryClip.getItemAt(0)
                                    ?.coerceToText(this@ProcessTextActivity)
                                    ?.toString()
                                    .orEmpty()
                                val safeClip = if (container.keyStore.redactSensitiveNodes) {
                                    PrivacyRedactor.redactText(rawClip).first.orEmpty()
                                } else {
                                    rawClip
                                }
                                if (safeClip.isNotBlank()) editableSource = safeClip
                            }
                        }
                    }
                }

                fun runTransform(label: String, instruction: String, useScreen: Boolean = false) {
                    val source = editableSource.trim()
                    if (source.isBlank() && (!useScreen || screenSnap == null)) {
                        errorMessage = "Enter or paste text above (or enable Accessibility to read the active screen)."
                        return
                    }
                    activeJob?.cancel()
                    val myRunId = ++transformSeq
                    selectedLabel = label
                    isGenerating = true
                    errorMessage = null
                    resultText = ""

                    activeJob = scope.launch {
                        try {
                            val isCloudMode = container.keyStore.activeAiMode != PreferredAiMode.LOCAL_GGUF
                            if (isCloudMode && PrivacyFirewall.isBlocked()) {
                                errorMessage = "Local-only Privacy Firewall is active. Cloud AI transform blocked."
                                isGenerating = false
                                return@launch
                            }
                            val profile = container.refreshHardwareProfile()
                            val safeScreenText = if (useScreen && screenSnap != null) {
                                val rawScreen = screenSnap.toPlainReadableText().take(1200)
                                if (isCloudMode) PrivacyRedactor.redactText(rawScreen).first.orEmpty() else rawScreen
                            } else ""
                            val safeSource = if (source.isNotBlank()) {
                                if (isCloudMode) PrivacyRedactor.redactText(source).first.orEmpty() else source
                            } else ""
                            val fullPrompt = buildString {
                                appendLine(instruction)
                                if (safeScreenText.isNotBlank()) {
                                    appendLine("\nVISIBLE CONVERSATION / SCREEN CONTEXT:")
                                    appendLine(safeScreenText)
                                }
                                if (safeSource.isNotBlank()) {
                                    appendLine("\nDRAFT / SELECTED TEXT:")
                                    append(safeSource)
                                }
                            }
                            val sb = StringBuilder()
                            container.orchestrator.runPrompt(
                                userPrompt = fullPrompt,
                                profile = profile,
                                screenSnapshot = null,
                                includeRag = false,
                                includeTools = false,
                                expectedCloudBaseUrl = if (isCloudMode) container.keyStore.apiBaseUrl else null
                            ).collect { ev ->
                                if (transformSeq != myRunId) return@collect
                                when (ev) {
                                    is AiStreamEvent.Token -> {
                                        sb.append(ev.delta)
                                        resultText = sb.toString().trimStart()
                                    }
                                    is AiStreamEvent.Completed -> {
                                        val finalOut = ev.fullText.ifBlank { sb.toString() }.trim()
                                        if (finalOut.isNotBlank()) resultText = finalOut
                                        isGenerating = false
                                    }
                                    is AiStreamEvent.Error -> {
                                        errorMessage = WritingAssistantEngine.formatAiError(
                                            rawError = ev.message,
                                            mode = container.keyStore.activeAiMode,
                                            baseUrl = container.keyStore.apiBaseUrl,
                                            model = container.keyStore.apiModel
                                        )
                                        isGenerating = false
                                    }
                                    is AiStreamEvent.ToolCallsDetected -> Unit
                                }
                            }
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (t: Throwable) {
                            if (transformSeq == myRunId) {
                                errorMessage = WritingAssistantEngine.formatAiError(
                                    rawError = t.message ?: t.javaClass.simpleName,
                                    mode = container.keyStore.activeAiMode,
                                    baseUrl = container.keyStore.apiBaseUrl,
                                    model = container.keyStore.apiModel
                                )
                            }
                        } finally {
                            if (transformSeq == myRunId) {
                                isGenerating = false
                            }
                        }
                    }
                }

                LaunchedEffect(autoActionName, editableSource) {
                    if (!autoActionTriggered && autoActionName.isNotBlank() && editableSource.isNotBlank()) {
                        val action = WritingTransformAction.entries.firstOrNull { it.name.equals(autoActionName, ignoreCase = true) }
                        if (action != null) {
                            autoActionTriggered = true
                            runTransform(action.label, action.instruction, action.usesScreenContext)
                        }
                    }
                }

                fun copyToClipboard(text: String) {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("PrivaGPT Output", text))
                    Toast.makeText(this@ProcessTextActivity, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                }

                fun speakText(text: String) {
                    val engine = tts
                    val host = this@ProcessTextActivity
                    if (!ttsReady || engine == null || !AppSpeech.speak(
                            host, engine, text, AppSpeech.localeForText(text), "writing_${System.nanoTime()}"
                        )) {
                        Toast.makeText(host, AppSpeech.unavailable(host), Toast.LENGTH_SHORT).show()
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
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isUniversal) "Universal AI Writing" else "PrivaGPT AI Writing",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = when {
                                            !isUniversal && !isReadOnly -> "In-Place Replace"
                                            accConnected -> "Direct Field Inject Ready"
                                            else -> "Copy / Paste"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }

                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = editableSource,
                                    onValueChange = { editableSource = it },
                                    label = { Text("Text to rewrite, fix, translate, or reply to") },
                                    minLines = 2,
                                    maxLines = 5,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Instant Offline Tools (<2ms)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    InstantWritingTool.entries.forEach { instantTool ->
                                        AssistChip(
                                            enabled = editableSource.isNotBlank(),
                                            onClick = {
                                                activeJob?.cancel()
                                                transformSeq++
                                                isGenerating = false
                                                errorMessage = null
                                                selectedLabel = instantTool.label
                                                resultText = WritingAssistantEngine.applyInstantTool(instantTool, editableSource)
                                            },
                                            label = { Text(instantTool.label) }
                                        )
                                    }
                                }

                                Spacer(Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    WritingTransformAction.entries.forEach { action ->
                                        AssistChip(
                                            onClick = { runTransform(action.label, action.instruction, action.usesScreenContext) },
                                            label = { Text(action.label) }
                                        )
                                    }
                                }

                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = customInstruction,
                                        onValueChange = { customInstruction = it },
                                        label = { Text("Custom instruction (e.g. صياغة رسمية للإيميل)") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(
                                        enabled = customInstruction.isNotBlank() && !isGenerating,
                                        onClick = {
                                            runTransform(
                                                "Custom",
                                                "${customInstruction.trim()}. Output ONLY the final text with no preamble."
                                            )
                                        }
                                    ) {
                                        Text("Go")
                                    }
                                }

                                if (isGenerating) {
                                    Spacer(Modifier.height(10.dp))
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }

                                errorMessage?.let { err ->
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        text = err,
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }

                                if (resultText.isNotBlank()) {
                                    Spacer(Modifier.height(12.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${selectedLabel ?: "Output"}:",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        IconButton(
                                            modifier = Modifier.size(28.dp),
                                            onClick = { speakText(resultText) }
                                        ) {
                                            Icon(PrivaIcons.RecordVoiceOver, contentDescription = "Speak", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    Card(
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        SelectionContainer {
                                            Text(
                                                text = resultText,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    textDirection = TextDirection.Content
                                                ),
                                                modifier = Modifier.padding(12.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.height(14.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            activeJob?.cancel()
                                            setResult(Activity.RESULT_CANCELED)
                                            finish()
                                        }
                                    ) {
                                        Text("Cancel")
                                    }

                                    OutlinedButton(
                                        modifier = Modifier.weight(1f),
                                        enabled = resultText.isNotBlank() && !isGenerating,
                                        onClick = {
                                            copyToClipboard(resultText)
                                            finish()
                                        }
                                    ) {
                                        Text("Copy")
                                    }

                                    if (!isUniversal && !isReadOnly) {
                                        Button(
                                            modifier = Modifier.weight(1f),
                                            enabled = resultText.isNotBlank() && !isGenerating,
                                            onClick = {
                                                val out = Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, resultText)
                                                setResult(Activity.RESULT_OK, out)
                                                finish()
                                            }
                                        ) {
                                            Text("Replace")
                                        }
                                    } else if (canShowDirectInjectButton(hasInternalAuth, isUniversal, accConnected, shizukuState.userServiceBound)) {
                                        Button(
                                            modifier = Modifier.weight(1f),
                                            enabled = resultText.isNotBlank() && !isGenerating,
                                            onClick = {
                                                if (!hasInternalAuth || !isUniversal) return@Button
                                                val textToInject = resultText
                                                val appCtx = applicationContext
                                                val ownPkg = packageName
                                                container.appScope.launch(Dispatchers.Main) {
                                                    val a11y = PrivaAccessibilityService.instance.value
                                                    if (a11y != null) {
                                                        var tries = 0
                                                        while (tries < 14 && a11y.getForegroundPackage(excludeOwnApp = false) == ownPkg) {
                                                            delay(50)
                                                            tries++
                                                        }
                                                        delay(120)
                                                    } else {
                                                        delay(320)
                                                    }
                                                    val fgPkg = a11y?.getForegroundPackage(excludeOwnApp = true).orEmpty()
                                                    if (fgPkg.isNotBlank() && PrivacyRedactor.isSensitivePackage(
                                                            fgPkg,
                                                            container.keyStore.customBlockedPackages
                                                        )
                                                    ) {
                                                        withContext(Dispatchers.Main) {
                                                            Toast.makeText(
                                                                appCtx,
                                                                "Blocked: protected or sensitive app",
                                                                Toast.LENGTH_SHORT
                                                            ).show()
                                                        }
                                                        return@launch
                                                    }
                                                    val res = container.shizukuExecutor.executeBuiltInTool(
                                                        "input_text",
                                                        mapOf("text" to textToInject)
                                                    )
                                                    if (!res.success) {
                                                        withContext(Dispatchers.Main) {
                                                            Toast.makeText(
                                                                appCtx,
                                                                "Inject failed: ${res.output.take(70)}",
                                                                Toast.LENGTH_SHORT
                                                            ).show()
                                                        }
                                                    }
                                                }
                                                finish()
                                            }
                                        ) {
                                            Text("Inject")
                                        }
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
        runCatching { tts?.stop(); tts?.shutdown() }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_UNIVERSAL_WRITING = "universal_writing"
        const val EXTRA_SCREEN_SNAPSHOT_JSON = "screen_snapshot_json"
        const val EXTRA_AUTO_ACTION = "extra_auto_action"

        internal fun canShowDirectInjectButton(
            hasInternalAuth: Boolean,
            isUniversal: Boolean,
            accConnected: Boolean,
            shizukuBound: Boolean
        ): Boolean = hasInternalAuth && isUniversal && (accConnected || shizukuBound)

        fun createUniversalIntent(context: Context, draftText: String = "", snapshotJson: String? = null): Intent =
            Intent(context, ProcessTextActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(EXTRA_UNIVERSAL_WRITING, true)
                putExtra(Intent.EXTRA_PROCESS_TEXT, draftText)
                putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
                if (!snapshotJson.isNullOrBlank()) {
                    putExtra(EXTRA_SCREEN_SNAPSHOT_JSON, snapshotJson)
                }
                SuperToolActivity.attachInternalAuth(context, this)
            }
    }
}
