package com.privagpt.mobile.ui.screens

import com.privagpt.mobile.ui.theme.featureIcon
import com.privagpt.mobile.ui.theme.PrivaIcons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import android.content.Intent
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.features.assistanttrigger.AssistantPopupActivity
import com.privagpt.mobile.features.assistanttrigger.AssistantShortcutsScreen
import com.privagpt.mobile.features.autoreply.AutoReplyScreen
import com.privagpt.mobile.features.calltranslate.InterpreterScreen
import com.privagpt.mobile.core.safety.ToolApprovalStatus
import com.privagpt.mobile.features.circlesearch.CircleSearchScreen
import com.privagpt.mobile.features.livesub.LiveSubtitleStudioScreen
import com.privagpt.mobile.features.magicportal.MagicPortalScreen
import com.privagpt.mobile.features.photostudio.PhotoStudioScreen
import com.privagpt.mobile.features.screenportal.ScreenPortalActivity
import com.privagpt.mobile.features.screentranslate.ScreenTranslateScreen
import com.privagpt.mobile.features.smartnotes.SmartNotesScreen
import com.privagpt.mobile.features.smartnotif.SmartNotificationScreen
import com.privagpt.mobile.features.superhub.SuperToolId
import com.privagpt.mobile.features.superhub.SuperToolRenderer
import com.privagpt.mobile.features.superhub.SuperToolsHubScreen
import com.privagpt.mobile.features.websearch.WebSearchScreen
import com.privagpt.mobile.features.widgets.WidgetsGalleryScreen
import com.privagpt.mobile.features.writing.ProcessTextActivity
import com.privagpt.mobile.ui.PrivaViewModel
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaAmber
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import com.privagpt.mobile.ui.theme.tr

private enum class ActiveFlagshipTool {
    NONE,
    TOOL_STUDIO,
    SUPER_HUB,
    SUPER_TOOL,
    ASSISTANT_SHORTCUTS,
    CIRCLE_TO_SEARCH,
    WIDGETS_GALLERY,
    LIVE_SUBTITLES,
    INTERPRETER,
    SMART_NOTES,
    MAGIC_PORTAL,
    SCREEN_TRANSLATE,
    AUTO_REPLY,
    SMART_NOTIFICATIONS,
    PHOTO_STUDIO,
    WEB_SEARCH
}

@Composable
fun FeatureLabScreen(
    vm: PrivaViewModel,
    onOpenFilesTab: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val chatEntries by vm.chatEntries.collectAsState()
    val busy by vm.isAgentBusy.collectAsState()
    val config by vm.engineConfig.collectAsState()

    var promptDraft by remember { mutableStateOf("") }
    var captureScreen by remember { mutableStateOf(false) }
    var useRag by remember { mutableStateOf(false) }
    var activeTool by remember { mutableStateOf(ActiveFlagshipTool.NONE) }
    var activeSuperTool by remember { mutableStateOf<SuperToolId?>(null) }
    var smartNotesInitialText by remember { mutableStateOf("") }
    var writingSandbox by remember {
        mutableStateOf("Hello doctor, i will send the final benchmark report tomorrow morning if thats okay with you")
    }

    when (activeTool) {
        ActiveFlagshipTool.TOOL_STUDIO -> {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ToolBackButton(onBack = { activeTool = ActiveFlagshipTool.NONE })
                    Text(tr("استوديو الأدوات", "Tool Studio"), style = MaterialTheme.typography.titleMedium)
                }
                ToolStudioScreen(vm = vm)
            }
            return
        }
        ActiveFlagshipTool.SUPER_HUB -> {
            SuperToolsHubScreen(
                onBack = { activeTool = ActiveFlagshipTool.NONE },
                onOpenTool = { chosen ->
                    activeSuperTool = chosen
                    activeTool = ActiveFlagshipTool.SUPER_TOOL
                }
            )
            return
        }
        ActiveFlagshipTool.SUPER_TOOL -> {
            val chosen = activeSuperTool
            if (chosen == null) {
                activeTool = ActiveFlagshipTool.SUPER_HUB
            } else {
                SuperToolRenderer(
                    tool = chosen,
                    onBack = {
                        activeSuperTool = null
                        activeTool = ActiveFlagshipTool.SUPER_HUB
                    }
                )
            }
            return
        }
        ActiveFlagshipTool.ASSISTANT_SHORTCUTS -> {
            AssistantShortcutsScreen(onBack = { activeTool = ActiveFlagshipTool.NONE })
            return
        }
        ActiveFlagshipTool.CIRCLE_TO_SEARCH -> {
            CircleSearchScreen(onBack = { activeTool = ActiveFlagshipTool.NONE })
            return
        }
        ActiveFlagshipTool.WIDGETS_GALLERY -> {
            WidgetsGalleryScreen(onBack = { activeTool = ActiveFlagshipTool.NONE })
            return
        }
        ActiveFlagshipTool.LIVE_SUBTITLES -> {
            LiveSubtitleStudioScreen(
                onBack = { activeTool = ActiveFlagshipTool.NONE },
                onOpenFilesTab = onOpenFilesTab
            )
            return
        }
        ActiveFlagshipTool.INTERPRETER -> {
            InterpreterScreen(
                onBack = { activeTool = ActiveFlagshipTool.NONE },
                onOpenFilesTab = onOpenFilesTab
            )
            return
        }
        ActiveFlagshipTool.SMART_NOTES -> {
            SmartNotesScreen(
                initialText = smartNotesInitialText,
                onBack = {
                    smartNotesInitialText = ""
                    activeTool = ActiveFlagshipTool.NONE
                },
                onOpenFilesTab = onOpenFilesTab
            )
            return
        }
        ActiveFlagshipTool.MAGIC_PORTAL -> {
            MagicPortalScreen(
                onBack = { activeTool = ActiveFlagshipTool.NONE },
                onOpenSmartNotes = { text ->
                    smartNotesInitialText = text
                    activeTool = ActiveFlagshipTool.SMART_NOTES
                },
                onOpenFilesTab = onOpenFilesTab
            )
            return
        }
        ActiveFlagshipTool.SCREEN_TRANSLATE -> {
            ScreenTranslateScreen(
                onBack = { activeTool = ActiveFlagshipTool.NONE },
                onOpenFilesTab = onOpenFilesTab
            )
            return
        }
        ActiveFlagshipTool.AUTO_REPLY -> {
            AutoReplyScreen(
                onBack = { activeTool = ActiveFlagshipTool.NONE }
            )
            return
        }
        ActiveFlagshipTool.SMART_NOTIFICATIONS -> {
            SmartNotificationScreen(
                onBack = { activeTool = ActiveFlagshipTool.NONE },
                onOpenFilesTab = onOpenFilesTab
            )
            return
        }
        ActiveFlagshipTool.PHOTO_STUDIO -> {
            PhotoStudioScreen(
                onBack = { activeTool = ActiveFlagshipTool.NONE }
            )
            return
        }
        ActiveFlagshipTool.WEB_SEARCH -> {
            WebSearchScreen(
                onBack = { activeTool = ActiveFlagshipTool.NONE },
                onOpenFilesTab = onOpenFilesTab
            )
            return
        }
        else -> Unit
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("OS Agent & Action Suite", style = MaterialTheme.typography.titleLarge)
            OutlinedButton(onClick = { activeTool = ActiveFlagshipTool.TOOL_STUDIO }) {
                Text("Tool Studio")
            }
        }

        // Super Hub Banner (20 New Features + System Assistant + 5 Widgets + Circle Search)
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = PrivaEmerald.copy(alpha = 0.12f))
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "🚀 المساعد البديل + الويدجيتس + 20 ميزة مستقلة",
                    style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 9.dp),
                        onClick = { activeTool = ActiveFlagshipTool.SUPER_HUB }
                    ) {
                        Icon(PrivaIcons.Dashboard, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("مركز الأدوات", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 9.dp),
                        onClick = {
                            ctx.startActivity(
                                Intent(ctx, AssistantPopupActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                }
                            )
                        }
                    ) {
                        Icon(PrivaIcons.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("المساعد العائم", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 9.dp),
                        onClick = { activeTool = ActiveFlagshipTool.ASSISTANT_SHORTCUTS }
                    ) {
                        Icon(featureIcon("assistant_shortcuts"), contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("اختصارات الأزرار", style = MaterialTheme.typography.labelMedium)
                    }
                    Button(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 9.dp),
                        onClick = { activeTool = ActiveFlagshipTool.CIRCLE_TO_SEARCH }
                    ) {
                        Icon(PrivaIcons.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Circle Search", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 9.dp),
                        onClick = { activeTool = ActiveFlagshipTool.WIDGETS_GALLERY }
                    ) {
                        Icon(PrivaIcons.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Widgets", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        // Multi-Step OS Agent Console
        Card(shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = config.activeMode.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            enabled = !busy,
                            onClick = { vm.clearLocalContextCache() }
                        ) {
                            Text("Clear KV")
                        }
                        if (chatEntries.isNotEmpty() && !busy) {
                            OutlinedButton(onClick = { vm.clearChatHistory() }) {
                                Text("Clear")
                            }
                        }
                    }
                }

                // Quick task templates
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AssistChip(
                        onClick = { vm.runSelfDiagnostics() },
                        label = { Text("Self-Test") }
                    )
                    AssistChip(
                        onClick = {
                            vm.sendAgentPrompt("Open Android Settings", captureScreen = false, useRag = false)
                        },
                        label = { Text("Open Settings") }
                    )
                    AssistChip(
                        onClick = {
                            vm.sendAgentPrompt("open wifi", captureScreen = false, useRag = false)
                        },
                        label = { Text("Open Wi-Fi") }
                    )
                    AssistChip(
                        onClick = {
                            vm.sendAgentPrompt("open bluetooth", captureScreen = false, useRag = false)
                        },
                        label = { Text("Open Bluetooth") }
                    )
                    AssistChip(
                        onClick = {
                            vm.sendAgentPrompt(
                                "Search browser for Cairo weather forecast today",
                                captureScreen = false,
                                useRag = false
                            )
                        },
                        label = { Text("Search Web") }
                    )
                    AssistChip(
                        onClick = { promptDraft = "Open WhatsApp and send a message to Ahmed saying Salam Alaikum" },
                        label = { Text("WhatsApp Msg") }
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = config.autoExecuteSafeTools,
                        onCheckedChange = { vm.setAutoExecuteSafeTools(it) }
                    )
                    Text("Auto-Run enabled tools", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.width(8.dp))
                    Checkbox(checked = captureScreen, onCheckedChange = { captureScreen = it })
                    Text("Current Screen", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.width(8.dp))
                    Checkbox(checked = useRag, onCheckedChange = { useRag = it })
                    Text("Offline RAG", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.width(8.dp))
                    Checkbox(
                        checked = config.statelessFreshContext,
                        onCheckedChange = { vm.setStatelessFreshContext(it) }
                    )
                    Text("Fresh Context", style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    "Tools marked Confirm in Tool Studio always pause for you; every other enabled tool runs automatically when Auto-Run is on.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = promptDraft,
                    onValueChange = { promptDraft = it },
                    label = { Text("Ask AI or issue multi-step task (Arabic / English)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        modifier = Modifier.weight(1f),
                        enabled = promptDraft.isNotBlank() && !busy,
                        onClick = {
                            vm.sendAgentPrompt(promptDraft, captureScreen = captureScreen, useRag = useRag)
                            promptDraft = ""
                        }
                    ) {
                        Text(if (busy) "Working..." else "Run Agent")
                    }
                    if (busy) {
                        OutlinedButton(
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PrivaAmber),
                            onClick = { vm.stopAgentRun() }
                        ) {
                            Text("Stop")
                        }
                    }
                }

                if (busy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                chatEntries.forEach { entry ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (entry.role == "USER") {
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                        )
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                text = entry.role,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (entry.role == "USER") PrivaCyan else PrivaEmerald
                            )
                            Text(
                                text = entry.text,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    textDirection = TextDirection.Content
                                )
                            )

                            entry.toolApprovals.forEach { approval ->
                                val call = approval.call
                                Spacer(Modifier.height(8.dp))
                                Text(call.tool, style = MaterialTheme.typography.titleSmall)
                                if (call.args.isNotEmpty()) {
                                    Text(
                                        call.args.toSortedMap().entries.joinToString("\n") { "${it.key}: ${it.value}" },
                                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content)
                                    )
                                }
                                when (approval.status) {
                                    ToolApprovalStatus.PENDING -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(onClick = { vm.executePendingTool(approval.messageId, approval.actionId) }) {
                                            Text(tr("وافق ونفّذ", "Approve & run"))
                                        }
                                        OutlinedButton(onClick = { vm.rejectPendingTool(approval.messageId, approval.actionId) }) {
                                            Text(tr("ارفض", "Reject"))
                                        }
                                    }
                                    ToolApprovalStatus.RUNNING -> Text(tr("جارٍ التنفيذ أو الانتظار", "Queued or running"))
                                    ToolApprovalStatus.DENIED -> Text(tr("مرفوض، لم يُنفّذ", "Rejected, not run"))
                                    ToolApprovalStatus.CANCELLED -> Text(tr("أُلغي قبل التنفيذ", "Cancelled before execution"))
                                    ToolApprovalStatus.INTERRUPTED -> Text(
                                        tr("توقف التنفيذ؛ تحقق من النتيجة", "Execution interrupted; verify the outcome")
                                    )
                                    ToolApprovalStatus.COMPLETED -> approval.result?.let { result ->
                                        val caption = if (result.success) tr("نجح", "Succeeded") else tr("لم ينجح", "Did not succeed")
                                        Text(
                                            "$caption (${result.latencyMs} ms): ${result.output}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = if (result.success) PrivaEmerald else MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // System-Wide AI Writing Sandbox
        Card(shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("1. System-Wide AI Writing (Text Selection)", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Highlight text in WhatsApp, Chrome, or Notes and pick 'PrivaGPT AI', or test directly below:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = writingSandbox,
                    onValueChange = { writingSandbox = it },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        ctx.startActivity(
                            Intent(ctx, ProcessTextActivity::class.java).apply {
                                action = Intent.ACTION_PROCESS_TEXT
                                type = "text/plain"
                                putExtra(Intent.EXTRA_PROCESS_TEXT, writingSandbox)
                                putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
                            }
                        )
                    }
                ) {
                    Text("Test AI Writing Sheet")
                }
            }
        }

        // Flagship Phone AI Suite (5x2 Categorized Grid)
        Card(shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("2. Flagship Phone AI Suite", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = { activeTool = ActiveFlagshipTool.LIVE_SUBTITLES }
                    ) {
                        Icon(PrivaIcons.Subtitles, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Live Subtitles", style = MaterialTheme.typography.labelMedium)
                    }
                    Button(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = { activeTool = ActiveFlagshipTool.INTERPRETER }
                    ) {
                        Icon(featureIcon("flagship_call_interpreter"), contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Live Interpreter", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = { activeTool = ActiveFlagshipTool.AUTO_REPLY }
                    ) {
                        Icon(featureIcon("in_app_voice_call"), contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Auto-Reply & Call", style = MaterialTheme.typography.labelMedium)
                    }
                    Button(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = { activeTool = ActiveFlagshipTool.SMART_NOTIFICATIONS }
                    ) {
                        Icon(featureIcon("flagship_smart_notifications"), contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Smart Alerts", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = { activeTool = ActiveFlagshipTool.SCREEN_TRANSLATE }
                    ) {
                        Icon(PrivaIcons.Subtitles, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Screen Translate", style = MaterialTheme.typography.labelMedium)
                    }
                    Button(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = { activeTool = ActiveFlagshipTool.MAGIC_PORTAL }
                    ) {
                        Icon(PrivaIcons.ContentPasteGo, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Smart Portal", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = { activeTool = ActiveFlagshipTool.PHOTO_STUDIO }
                    ) {
                        Icon(PrivaIcons.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("AI Photo Studio", style = MaterialTheme.typography.labelMedium)
                    }
                    Button(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = { activeTool = ActiveFlagshipTool.WEB_SEARCH }
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Live Web Search", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = {
                            smartNotesInitialText = ""
                            activeTool = ActiveFlagshipTool.SMART_NOTES
                        }
                    ) {
                        Icon(PrivaIcons.EditNote, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("AI Smart Notes", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = {
                            ctx.startActivity(
                                Intent(ctx, ScreenPortalActivity::class.java).apply {
                                    putExtra(ScreenPortalActivity.EXTRA_CAPTURE_VIA_SHIZUKU, true)
                                }
                            )
                        }
                    ) {
                        Icon(PrivaIcons.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Screen AI Portal", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
