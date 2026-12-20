package com.privagpt.mobile.features.autoreply

import com.privagpt.mobile.core.speech.AppSpeech
import com.privagpt.mobile.core.privacy.PrivacyFirewall
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.speech.tts.TextToSpeech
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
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
import com.privagpt.mobile.core.LanguageCatalog
import com.privagpt.mobile.core.perception.ScreenContextBus
import com.privagpt.mobile.features.calltranslate.CallInterpreterService
import com.privagpt.mobile.features.chat.ChatErrorFormatter
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaAmber
import com.privagpt.mobile.ui.theme.PrivaCrimson
import com.privagpt.mobile.ui.theme.PrivaEmerald
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

private const val PREFS_NAME = "privagpt_autoreply_rules"
private const val KEY_RULES_JSON = "custom_rules_json"

@Composable
fun AutoReplyScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val container = remember { (ctx.applicationContext as PrivaGptApplication).container }
    val prefs = remember { ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    val callOverlayRunning by CallInterpreterService.isRunning.collectAsState()

    var activeModeTab by remember { mutableIntStateOf(0) } // 0 = Call Screen, 1 = Smart Replies
    var scriptLang by remember {
        mutableStateOf(container.keyStore.targetSubtitleLanguage.ifBlank { "Arabic" })
    }
    var incomingMessage by remember { mutableStateOf("") }
    var customRules by remember { mutableStateOf(loadRules(prefs)) }
    var newKeyword by remember { mutableStateOf("") }
    var newTemplate by remember { mutableStateOf("") }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var aiReply by remember { mutableStateOf("") }
    var isGeneratingAi by remember { mutableStateOf(false) }
    var errorBanner by remember { mutableStateOf<String?>(null) }

    var ttsReady by remember { mutableStateOf(false) }
    val ttsHolder = remember { arrayOfNulls<TextToSpeech>(1) }
    DisposableEffect(ctx) {
        val tts = TextToSpeech(ctx) { status ->
            if (status == TextToSpeech.SUCCESS) ttsReady = true
        }
        ttsHolder[0] = tts
        onDispose {
            runCatching { tts.stop(); tts.shutdown() }
            ttsHolder[0] = null
        }
    }

    fun speakScript(text: String) {
        if (!ttsReady) {
            statusBanner = "Speech engine initializing — copied script to clipboard"
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Call Screen Script", text))
            return
        }
        val engine = ttsHolder[0]
        val spoken = engine != null && AppSpeech.speak(
            ctx, engine, text, LanguageCatalog.byName(scriptLang).locale, "call_screen_${System.nanoTime()}"
        )
        statusBanner = if (spoken) "🔊 طُلب نطق الرد." else AppSpeech.unavailable(ctx)
    }

    fun copyText(text: String, label: String = "Copied ✓") {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("PrivaGPT Auto-Reply", text))
        statusBanner = label
    }

    fun copyAndJumpToLastApp(text: String) {
        if (PrivacyFirewall.deny("auto_reply")) {
            statusBanner = com.privagpt.mobile.ui.theme.AppLocale.pick(
                "الوضع المحلي فقط يمنع تمرير الرد لتطبيق آخر.",
                "Local-only mode blocks sending this reply to another app.", ctx)
            return
        }
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("PrivaGPT Auto-Reply", text))
        val lastPkg = ScreenContextBus.latestSnapshot.value?.pkg
            ?.takeIf { it.isNotBlank() && it != ctx.packageName && it != "unknown" }
        val injected = PrivaAccessibilityService.instance.value
            ?.inputTextIntoFocusedOrFirstEditable(text, excludeOwnApp = true)
        if (injected?.first == true) {
            statusBanner = "⚡ ${injected.second}"
            return
        }
        val launchIntent = lastPkg?.let { ctx.packageManager.getLaunchIntentForPackage(it) }
        if (launchIntent != null) {
            ctx.startActivity(launchIntent)
            statusBanner = "⚡ Copied & opening ${lastPkg.substringAfterLast('.')} ✓"
        } else {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            ctx.startActivity(Intent.createChooser(send, "Send Auto-Reply"))
        }
    }

    fun toggleCallOverlay() {
        if (callOverlayRunning) {
            CallInterpreterService.stop(ctx)
            return
        }
        if (!Settings.canDrawOverlays(ctx)) {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
            )
            return
        }
        CallInterpreterService.start(ctx)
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
                color = PrivaEmerald.copy(alpha = 0.16f)
            ) {
                Text(
                    text = "⚡ <1ms Offline",
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaEmerald,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        Text("AI Call Screen & Smart Auto-Reply", style = MaterialTheme.typography.titleLarge)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                modifier = Modifier.weight(1f),
                selected = activeModeTab == 0,
                onClick = { activeModeTab = 0 },
                label = { Text("📞 Call Screen", maxLines = 1) }
            )
            FilterChip(
                modifier = Modifier.weight(1f),
                selected = activeModeTab == 1,
                onClick = { activeModeTab = 1 },
                label = { Text("💬 Smart Auto-Replies", maxLines = 1) }
            )
        }

        statusBanner?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = PrivaEmerald)
        }

        if (activeModeTab == 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LanguageCatalog.options.forEach { opt ->
                    FilterChip(
                        selected = scriptLang.equals(opt.name, ignoreCase = true),
                        onClick = { scriptLang = opt.name },
                        label = { Text("${opt.name} (${opt.code.uppercase()})") }
                    )
                }
            }

            Button(
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (callOverlayRunning) PrivaCrimson else MaterialTheme.colorScheme.secondary,
                    contentColor = if (callOverlayRunning) com.privagpt.mobile.ui.theme.onAccentColor(PrivaCrimson) else MaterialTheme.colorScheme.onSecondary
                ),
                onClick = { toggleCallOverlay() }
            ) {
                Text(if (callOverlayRunning) "⏹ Stop floating text translator" else "🌐 Open floating text translator")
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CallScreenScenario.entries.forEach { scenario ->
                    val script = remember(scenario, scriptLang) {
                        AutoReplyEngine.callScreenScript(scenario, scriptLang)
                    }
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f))
                    ) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "${scenario.emoji} ${scenario.titleAr} • ${scenario.titleEn}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = script,
                                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    onClick = { speakScript(script) }
                                ) {
                                    Text("🔊 Speak Aloud", style = MaterialTheme.typography.labelMedium)
                                }
                                OutlinedButton(
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    onClick = { copyText(script, "Copied Call Screen script ✓") }
                                ) {
                                    Text("Copy", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val (detectedIntent, instantReplies) = remember(incomingMessage, customRules) {
                AutoReplyEngine.generateInstantReplies(incomingMessage, customRules)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AssistChip(
                    onClick = {
                        incomingMessage = AutoReplyEngine.sampleIncomingMessage(MessageIntentKind.MEETING)
                        aiReply = ""; errorBanner = null
                    },
                    label = { Text("💼 Meeting Invite") }
                )
                AssistChip(
                    onClick = {
                        incomingMessage = AutoReplyEngine.sampleIncomingMessage(MessageIntentKind.DELIVERY)
                        aiReply = ""; errorBanner = null
                    },
                    label = { Text("📦 Courier Ar") }
                )
                AssistChip(
                    onClick = {
                        incomingMessage = AutoReplyEngine.sampleIncomingMessage(MessageIntentKind.PRICING_PAYMENT)
                        aiReply = ""; errorBanner = null
                    },
                    label = { Text("💰 Price Inquiry") }
                )
                AssistChip(
                    onClick = {
                        incomingMessage = ""; aiReply = ""; errorBanner = null
                    },
                    label = { Text("Clear") }
                )
            }

            OutlinedTextField(
                value = incomingMessage,
                onValueChange = { incomingMessage = it },
                label = { Text("Paste incoming WhatsApp/SMS message") },
                minLines = 2,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Detected: ${detectedIntent.label}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                FilledTonalButton(
                    enabled = incomingMessage.isNotBlank() && !isGeneratingAi,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    onClick = {
                        val msg = incomingMessage.trim()
                        isGeneratingAi = true
                        aiReply = ""
                        errorBanner = null
                        scope.launch {
                            val profile = container.refreshHardwareProfile()
                            val sb = StringBuilder()
                            var streamErr: String? = null
                            container.orchestrator.runPrompt(
                                userPrompt = "Write a concise, polite natural reply (same language as message, max 2 sentences) to:\n$msg",
                                profile = profile,
                                screenSnapshot = null,
                                includeRag = false,
                                includeTools = false
                            ).collect { ev ->
                                when (ev) {
                                    is AiStreamEvent.Token -> {
                                        sb.append(ev.delta)
                                        aiReply = sb.toString()
                                    }
                                    is AiStreamEvent.Completed -> if (ev.fullText.isNotBlank()) {
                                        sb.clear()
                                        sb.append(ev.fullText)
                                        aiReply = sb.toString().trim()
                                    }
                                    is AiStreamEvent.Error -> streamErr = ev.message
                                    is AiStreamEvent.ToolCallsDetected -> Unit
                                }
                            }
                            isGeneratingAi = false
                            val err = streamErr
                            if (err != null && aiReply.isBlank()) {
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
                    Text("✨ AI Custom Reply", style = MaterialTheme.typography.labelMedium)
                }
            }

            if (isGeneratingAi) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            errorBanner?.let { err ->
                Surface(shape = RoundedCornerShape(10.dp), color = PrivaAmber.copy(alpha = 0.14f)) {
                    Text(err, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                }
            }
            if (aiReply.isNotBlank()) {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("✨ AI Tailored Reply", style = MaterialTheme.typography.labelSmall)
                        Text(aiReply, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { copyText(aiReply) }) { Text("Copy") }
                            FilledTonalButton(onClick = { copyAndJumpToLastApp(aiReply) }) {
                                Text("⚡ Copy & Send")
                            }
                        }
                    }
                }
            }

            if (instantReplies.isNotEmpty()) {
                Text("Instant Replies (${instantReplies.size})", style = MaterialTheme.typography.titleSmall)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    instantReplies.forEach { option ->
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f))
                        ) {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = option.badge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = option.replyText,
                                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        onClick = { copyText(option.replyText) }
                                    ) {
                                        Text("Copy", style = MaterialTheme.typography.labelSmall)
                                    }
                                    FilledTonalButton(
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        onClick = { copyAndJumpToLastApp(option.replyText) }
                                    ) {
                                        Text("⚡ Copy & Send", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Custom Keyword Auto-Rule Builder
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("⚡ Custom Keyword Auto-Rules (${customRules.size})", style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        value = newKeyword,
                        onValueChange = { newKeyword = it },
                        label = { Text("Trigger keyword (e.g. instapay / انستاباي / wifi)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newTemplate,
                        onValueChange = { newTemplate = it },
                        label = { Text("Instant auto-reply template") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = newKeyword.isNotBlank() && newTemplate.isNotBlank(),
                        onClick = {
                            val rule = CustomAutoReplyRule(
                                id = System.currentTimeMillis().toString(),
                                triggerKeyword = newKeyword.trim(),
                                responseTemplate = newTemplate.trim()
                            )
                            val updated = customRules + rule
                            customRules = updated
                            saveRules(prefs, updated)
                            newKeyword = ""
                            newTemplate = ""
                            statusBanner = "Saved Auto-Rule '${rule.triggerKeyword}' ✓"
                        }
                    ) {
                        Text("Save Auto-Rule")
                    }
                    customRules.forEach { rule ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "• [${rule.triggerKeyword}] → ${rule.responseTemplate}",
                                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                onClick = {
                                    val updated = customRules.filterNot { it.id == rule.id }
                                    customRules = updated
                                    saveRules(prefs, updated)
                                }
                            ) {
                                Text("✕", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun loadRules(prefs: android.content.SharedPreferences): List<CustomAutoReplyRule> {
    val raw = prefs.getString(KEY_RULES_JSON, null).orEmpty()
    if (raw.isBlank()) return emptyList()
    return runCatching {
        Json.parseToJsonElement(raw).jsonArray.mapNotNull { elem ->
            val obj = elem.jsonObject
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val kw = obj["triggerKeyword"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val tpl = obj["responseTemplate"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            CustomAutoReplyRule(id, kw, tpl)
        }
    }.getOrDefault(emptyList())
}

private fun saveRules(prefs: android.content.SharedPreferences, rules: List<CustomAutoReplyRule>) {
    val arr = buildJsonArray {
        rules.forEach { r ->
            add(
                buildJsonObject {
                    put("id", r.id)
                    put("triggerKeyword", r.triggerKeyword)
                    put("responseTemplate", r.responseTemplate)
                }
            )
        }
    }
    prefs.edit().putString(KEY_RULES_JSON, arr.toString()).apply()
}
