package com.privagpt.mobile.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.data.db.ToolKind
import com.privagpt.mobile.domain.tools.ShellSanitizer
import com.privagpt.mobile.ui.PrivaViewModel
import com.privagpt.mobile.ui.theme.PrivaAmber
import com.privagpt.mobile.ui.theme.PrivaEmerald
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ToolStudioScreen(vm: PrivaViewModel) {
    val tools by vm.tools.collectAsState()
    val profile by vm.hardwareProfile.collectAsState()
    val auditLogs by vm.auditLogs.collectAsState()

    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(ToolKind.SHELL_TEMPLATE) }
    var template by remember { mutableStateOf("am start -a android.intent.action.WEB_SEARCH --es query {{query}}") }
    var confirmRequired by remember { mutableStateOf(true) }
    var feedback by remember { mutableStateOf<String?>(null) }

    val activeCount = tools.count { it.enabled }
    val placeholders = remember(template) { ShellSanitizer.extractPlaceholders(template) }
    val validation = remember(template, kind) {
        if (kind == ToolKind.SHELL_TEMPLATE) ShellSanitizer.validateTemplate(template) else Result.success(Unit)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Custom Tool & Macro Studio", style = MaterialTheme.typography.titleLarge)

        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (activeCount > profile.maxActiveTools) {
                    PrivaAmber.copy(alpha = 0.16f)
                } else {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f)
                }
            )
        ) {
            Column(Modifier.padding(14.dp)) {
                Text(
                    text = "Active Tools: $activeCount (Tier Budget: ${profile.maxActiveTools})",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (activeCount > profile.maxActiveTools) PrivaAmber else MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Tip: Enable 1-2 simple tools for <500MB local models; enable full multi-step automation for 3B+ models or Cloud API.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        // Custom tool creator
        Card(shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Create Custom User Tool", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = kind == ToolKind.SHELL_TEMPLATE,
                        onClick = { kind = ToolKind.SHELL_TEMPLATE },
                        label = { Text("Shizuku Shell Template") }
                    )
                    FilterChip(
                        selected = kind == ToolKind.INTENT_URI,
                        onClick = { kind = ToolKind.INTENT_URI },
                        label = { Text("DeepLink / Intent URI") }
                    )
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Tool Name (e.g. search_maps)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("LLM Trigger Description") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = template,
                    onValueChange = { template = it },
                    label = { Text("Command / URI Template with {{arg}}") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Detected {{args}}: ${placeholders.ifEmpty { listOf("none") }.joinToString()} • " +
                        if (validation.isSuccess) "Sanitizer Ready" else validation.exceptionOrNull()?.message.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = if (validation.isSuccess) PrivaEmerald else MaterialTheme.colorScheme.error
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = confirmRequired, onCheckedChange = { confirmRequired = it })
                    Text("Require confirmation before execution", style = MaterialTheme.typography.bodySmall)
                }

                Button(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = name.isNotBlank() && validation.isSuccess,
                    onClick = {
                        vm.createCustomTool(name, description, kind, template, confirmRequired) { res ->
                            feedback = res.fold(
                                onSuccess = {
                                    name = ""
                                    description = ""
                                    "Custom tool persisted & injected into active LLM schema!"
                                },
                                onFailure = { "Error: ${it.message}" }
                            )
                        }
                    }
                ) {
                    Text("Save Custom Tool")
                }

                feedback?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                }
            }
        }

        Text("Registered Tools (${tools.size})", style = MaterialTheme.typography.titleMedium)

        tools.forEach { tool ->
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${tool.name} [${tool.kind}]", style = MaterialTheme.typography.titleSmall)
                                if (tool.requiresConfirmation) {
                                    Surface(
                                        color = PrivaAmber.copy(alpha = 0.16f),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = "Confirm",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = PrivaAmber,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                tool.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = tool.enabled,
                            onCheckedChange = { vm.toggleToolEnabled(tool, it) }
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        tool.commandTemplate,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = tool.requiresConfirmation,
                                onCheckedChange = { vm.toggleToolConfirm(tool, it) }
                            )
                            Text("Ask before running", style = MaterialTheme.typography.labelSmall)
                        }
                        if (tool.kind != ToolKind.BUILTIN) {
                            OutlinedButton(onClick = { vm.deleteCustomTool(tool.id) }) {
                                Text("Delete")
                            }
                        }
                    }
                }
            }
        }

        if (auditLogs.isNotEmpty()) {
            val timeFmt = remember { SimpleDateFormat("MMM d, HH:mm:ss", Locale.US) }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Local Action Audit Log (${auditLogs.size})", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { vm.clearAuditLog() }) {
                    Text("Clear Log")
                }
            }
            auditLogs.take(20).forEach { log ->
                Card(shape = RoundedCornerShape(12.dp)) {
                    Column(Modifier.padding(10.dp)) {
                        Text(
                            text = "${if (log.success) "OK" else "FAIL"} • ${log.actionName} (${log.mode}) • ${timeFmt.format(Date(log.ts))} • ${log.latencyMs}ms",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (log.success) PrivaEmerald else MaterialTheme.colorScheme.error
                        )
                        Text(log.detail, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
