package com.privagpt.mobile.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.core.safety.ToolApprovalStatus
import com.privagpt.mobile.features.directchat.DirectChatScreen
import com.privagpt.mobile.features.macros.MacroRoutinesScreen
import com.privagpt.mobile.features.taskplanner.TaskPlannerScreen
import com.privagpt.mobile.ui.PrivaViewModel
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.components.VoiceMicBar
import com.privagpt.mobile.ui.theme.PrivaAmber
import com.privagpt.mobile.ui.theme.PrivaCrimson
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import com.privagpt.mobile.ui.theme.isArabicUi
import com.privagpt.mobile.ui.theme.tr

private enum class TaskerSubView {
    AGENT_CONSOLE,
    TOOL_STUDIO,
    ROUTINES,
    SCHEDULER,
    WHATSAPP_SCHEDULER
}

/**
 * Focused Tasker & AI Agent Console (under Automation):
 * multi-step autonomous task chains, clear step progress & error reporting,
 * Tool Studio controls, 1-tap routines, and scheduled triggers.
 */
@Composable
fun FeatureLabScreen(
    vm: PrivaViewModel,
    onOpenFilesTab: () -> Unit = {}
) {
    val isAr = isArabicUi()
    val chatEntries by vm.chatEntries.collectAsState()
    val busy by vm.isAgentBusy.collectAsState()
    val config by vm.engineConfig.collectAsState()
    val runtimeStatus by vm.agentRuntimeStatus.collectAsState()

    var promptDraft by rememberSaveable { mutableStateOf("") }
    var captureScreen by rememberSaveable { mutableStateOf(false) }
    var useRag by rememberSaveable { mutableStateOf(false) }
    var activeView by rememberSaveable { mutableStateOf(TaskerSubView.AGENT_CONSOLE) }

    when (activeView) {
        TaskerSubView.TOOL_STUDIO -> {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ToolBackButton(onBack = { activeView = TaskerSubView.AGENT_CONSOLE })
                    Text(tr("استوديو أدوات الوكيل", "Agent Tool Studio"), style = MaterialTheme.typography.titleMedium)
                }
                ToolStudioScreen(vm = vm)
            }
            return
        }
        TaskerSubView.ROUTINES -> {
            MacroRoutinesScreen(onBack = { activeView = TaskerSubView.AGENT_CONSOLE })
            return
        }
        TaskerSubView.SCHEDULER -> {
            TaskPlannerScreen(
                onBack = { activeView = TaskerSubView.AGENT_CONSOLE },
                onOpenWhatsAppSchedule = { activeView = TaskerSubView.WHATSAPP_SCHEDULER }
            )
            return
        }
        TaskerSubView.WHATSAPP_SCHEDULER -> {
            DirectChatScreen(
                onBack = { activeView = TaskerSubView.AGENT_CONSOLE },
                initialTab = 1
            )
            return
        }
        TaskerSubView.AGENT_CONSOLE -> Unit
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
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    tr("الوكيل والتاسكر (Tasker & AI Agent)", "Tasker & AI Agent"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    tr(
                        "سلاسل مهام متعددة الخطوات مع عرض تقدم كل خطوة ورسائل خطأ واضحة دون فشل صامت.",
                        "Multi-step task chains with live step-by-step progress and explicit error reporting."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Automation sub-modules bar (Tool Studio • Routines • Scheduler • WhatsApp Schedule)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = { activeView = TaskerSubView.WHATSAPP_SCHEDULER }) {
                Text(tr("💬 جدولة واتساب", "💬 WA Schedule"), maxLines = 1)
            }
            OutlinedButton(onClick = { activeView = TaskerSubView.SCHEDULER }) {
                Text(tr("⏰ المهام", "⏰ Tasks"), maxLines = 1)
            }
            OutlinedButton(onClick = { activeView = TaskerSubView.ROUTINES }) {
                Text(tr("⚡ الروتين", "⚡ Routines"), maxLines = 1)
            }
            OutlinedButton(onClick = { activeView = TaskerSubView.TOOL_STUDIO }) {
                Text(tr("🔧 الأدوات", "🔧 Tools"), maxLines = 1)
            }
        }

        // Global hands-free auto-approve switch for ALL system actions
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = (if (config.globalAutoApproveAllActions) PrivaEmerald else MaterialTheme.colorScheme.surfaceVariant)
                .copy(alpha = if (config.globalAutoApproveAllActions) 0.16f else 1f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        tr("⚡ الموافقة التلقائية لكل المهام", "⚡ Auto-approve all system actions"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (config.globalAutoApproveAllActions) PrivaEmerald else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        tr(
                            "يتجاوز طلب التأكيد تلقائياً في واتساب، تيليجرام، بحث الويب، وأوامر التطبيقات والنظام ما دمت منحت الصلاحية.",
                            "Bypasses confirmation prompts across WhatsApp, intents, web search, and system/app tools when permitted."
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(10.dp))
                Switch(
                    checked = config.globalAutoApproveAllActions,
                    onCheckedChange = { vm.setGlobalAutoApproveAllActions(it) }
                )
            }
        }

        // Live Step Progress Card while agent is running
        if (busy || runtimeStatus.isRunning) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = PrivaCyan.copy(alpha = 0.14f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = tr(
                            "قيد التنفيذ • خطوة ${runtimeStatus.step}/${runtimeStatus.maxSteps.coerceAtLeast(1)}",
                            "Running • Step ${runtimeStatus.step}/${runtimeStatus.maxSteps.coerceAtLeast(1)}"
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = PrivaCyan,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = runtimeStatus.statusText.ifBlank { tr("جارٍ معالجة سلسلة المهام…", "Executing task chain…") },
                        style = MaterialTheme.typography.bodySmall
                    )
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }

        // Multi-Step Tasker & Agent Console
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
                            Text(tr("مسح KV", "Clear KV"))
                        }
                        if (chatEntries.isNotEmpty() && !busy) {
                            OutlinedButton(onClick = { vm.clearChatHistory() }) {
                                Text(tr("مسح", "Clear"))
                            }
                        }
                    }
                }

                // Ready-to-run Tasker chain templates
                Text(
                    tr("سلاسل مهام جاهزة للتجربة:", "Ready Tasker Chains:"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AssistChip(
                        onClick = { vm.runSelfDiagnostics() },
                        label = { Text(tr("🩺 فحص ذاتي", "🩺 Self-Test")) }
                    )
                    AssistChip(
                        onClick = {
                            promptDraft = if (isAr) {
                                "ابحث في الويب عن أحدث أخبار الذكاء الاصطناعي المحلي ثم لخّص النتائج في 3 نقاط واضحة"
                            } else {
                                "Search the web for latest on-device AI news, summarize in 3 clear bullets"
                            }
                        },
                        label = { Text(tr("🔍 بحث ← تلخيص AI", "🔍 Web → AI Summary")) }
                    )
                    AssistChip(
                        onClick = {
                            vm.sendAgentPrompt("Open Android Settings", captureScreen = false, useRag = false)
                        },
                        label = { Text(tr("⚙️ فتح الإعدادات", "⚙️ Open Settings")) }
                    )
                    AssistChip(
                        onClick = {
                            vm.sendAgentPrompt("open wifi", captureScreen = false, useRag = false)
                        },
                        label = { Text(tr("📶 Wi-Fi", "📶 Wi-Fi")) }
                    )
                    AssistChip(
                        onClick = {
                            vm.sendAgentPrompt("open bluetooth", captureScreen = false, useRag = false)
                        },
                        label = { Text(tr("🔵 Bluetooth", "🔵 Bluetooth")) }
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
                    Text(tr("تنفيذ آلي للأدوات الآمنة", "Auto-run safe tools"), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.width(8.dp))
                    Checkbox(checked = captureScreen, onCheckedChange = { captureScreen = it })
                    Text(tr("قراءة الشاشة", "Screen"), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.width(8.dp))
                    Checkbox(checked = useRag, onCheckedChange = { useRag = it })
                    Text(tr("ملفاتي RAG", "Files RAG"), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.width(8.dp))
                    Checkbox(
                        checked = config.statelessFreshContext,
                        onCheckedChange = { vm.setStatelessFreshContext(it) }
                    )
                    Text(tr("سياق جديد", "Fresh ctx"), style = MaterialTheme.typography.bodySmall)
                }

                OutlinedTextField(
                    value = promptDraft,
                    onValueChange = { promptDraft = it },
                    label = { Text(tr("اكتب أو تحدّث بمهمة متعددة الخطوات (مثلاً: افتح الواتساب وابعت لفلان كذا كمان دقيقة)", "Type or speak a multi-step task (e.g. open WhatsApp and send a message in 1 min)")) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                VoiceMicBar(
                    idleLabelAr = "🎙️ تحدّث للمساعد",
                    idleLabelEn = "🎙️ Speak to Agent",
                    enabled = !busy,
                    onPartialText = { promptDraft = it },
                    onFinalText = { spoken ->
                        promptDraft = spoken
                        if (!busy && spoken.isNotBlank()) {
                            vm.sendAgentPrompt(spoken, captureScreen = captureScreen, useRag = useRag)
                            promptDraft = ""
                        }
                    }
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
                        Text(if (busy) tr("جارٍ التنفيذ…", "Working…") else tr("▶️ تشغيل الوكيل", "▶️ Run Tasker Agent"))
                    }
                    if (busy) {
                        OutlinedButton(
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PrivaAmber),
                            onClick = { vm.stopAgentRun() }
                        ) {
                            Text(tr("إيقاف", "Stop"))
                        }
                    }
                }

                chatEntries.forEach { entry ->
                    val hasFailure = entry.text.contains("❌ FAIL") ||
                        entry.text.contains("FAIL (", ignoreCase = true) ||
                        entry.text.contains("Error", ignoreCase = true)
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = when {
                                entry.role == "USER" -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                                hasFailure -> PrivaCrimson.copy(alpha = 0.12f)
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            }
                        )
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                text = entry.role,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (entry.role == "USER") PrivaCyan else if (hasFailure) PrivaCrimson else PrivaEmerald,
                                fontWeight = FontWeight.Bold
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
                                Text(call.tool, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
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
                                    ToolApprovalStatus.RUNNING -> Text(tr("جارٍ التنفيذ…", "Running…"))
                                    ToolApprovalStatus.DENIED -> Text(tr("مرفوض، لم يُنفّذ", "Rejected, not run"))
                                    ToolApprovalStatus.CANCELLED -> Text(tr("أُلغي قبل التنفيذ", "Cancelled before execution"))
                                    ToolApprovalStatus.INTERRUPTED -> Text(
                                        tr("توقف التنفيذ؛ تحقق من النتيجة", "Execution interrupted; verify the outcome")
                                    )
                                    ToolApprovalStatus.COMPLETED -> approval.result?.let { result ->
                                        val caption = if (result.success) tr("✅ نجح", "✅ Succeeded") else tr("❌ فشل", "❌ Failed")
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
    }
}
