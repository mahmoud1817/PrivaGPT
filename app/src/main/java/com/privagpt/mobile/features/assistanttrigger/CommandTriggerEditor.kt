package com.privagpt.mobile.features.assistanttrigger

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.domain.tools.CommandTriggerRegistry
import com.privagpt.mobile.domain.tools.CommandTriggerRule
import com.privagpt.mobile.domain.tools.InstalledAppEntry
import com.privagpt.mobile.domain.tools.TriggerTargetType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/** Device-local phrase editor. This screen never runs a command or calls an AI provider. */
@Composable
internal fun CommandTriggerEditor() {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as PrivaGptApplication
    val rules by CommandTriggerRegistry.rulesFlow.collectAsState()
    var showRules by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<CommandTriggerRule?>(null) }
    var showTargets by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<CommandTriggerRule?>(null) }
    var resetConfirmation by remember { mutableStateOf(false) }
    var apps by remember { mutableStateOf<List<InstalledAppEntry>>(emptyList()) }
    var settingMessage by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { CommandTriggerRegistry.currentRules(ctx) }
    }
    LaunchedEffect(showTargets) {
        if (showTargets) apps = withContext(Dispatchers.IO) {
            app.container.installedAppRegistry.getInstalledApps(forceRefresh = true)
        }
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("أوامر سريعة بدون ذكاء اصطناعي", style = MaterialTheme.typography.titleMedium)
            Text("اربط كلمات أو جُمل بتطبيق أو أداة. ممكن تلصق لحد 500 عبارة لكل اختصار.",
                style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { showRules = true; settingMessage = "" }) { Text("إدارة الأوامر") }
        }
    }

    if (showRules && editing == null && !showTargets && deleting == null && !resetConfirmation) {
        AlertDialog(
            onDismissRequest = { showRules = false },
            title = { Text("الأوامر السريعة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (settingMessage.isNotEmpty()) Text(settingMessage, color = MaterialTheme.colorScheme.error)
                    LazyColumn(Modifier.heightIn(max = 310.dp)) {
                        items(rules, key = { it.id }) { rule ->
                            Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(rule.labelAr, style = MaterialTheme.typography.titleSmall)
                                        Text("${rule.triggers.size} عبارة",
                                            style = MaterialTheme.typography.labelSmall)
                                    }
                                    Switch(checked = rule.enabled, onCheckedChange = { enabled ->
                                        val conflicts = CommandTriggerRegistry.conflictingTriggers(rule.copy(enabled = enabled), rules)
                                        if (conflicts.isEmpty()) {
                                            settingMessage = ""
                                            CommandTriggerRegistry.toggleRuleEnabled(ctx, rule.id, enabled)
                                        } else settingMessage = "العبارة مستخدمة في أمر آخر: ${conflicts.first()}"
                                    })
                                }
                                Row {
                                    TextButton(onClick = { editing = rule }) { Text("تعديل") }
                                    TextButton(onClick = { deleting = rule }) { Text("حذف") }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { Button(onClick = { showTargets = true }) { Text("أضف أمرًا") } },
            dismissButton = {
                TextButton(onClick = { resetConfirmation = true }) { Text("الافتراضي") }
            }
        )
    }

    if (showTargets) {
        var search by remember { mutableStateOf("") }
        val tasks = CommandTriggerRegistry.BUILTIN_TASK_OPTIONS.filter {
            it.titleAr.contains(search, true) || it.titleEn.contains(search, true)
        }
        val matchingApps = apps.filter {
            it.label.contains(search, ignoreCase = true) || it.packageName.contains(search, ignoreCase = true)
        }
        AlertDialog(
            onDismissRequest = { showTargets = false },
            title = { Text("اختر التطبيق أو الأداة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(search, { search = it }, singleLine = true, label = { Text("ابحث باسم الهدف") })
                    LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        items(tasks, key = { it.targetValue }) { task ->
                            TextButton(onClick = {
                                editing = CommandTriggerRule(
                                    id = UUID.randomUUID().toString(), labelAr = task.titleAr, labelEn = task.titleEn,
                                    triggers = task.defaultTriggers, targetType = TriggerTargetType.TASK, targetValue = task.targetValue
                                )
                                showTargets = false
                            }) { Text(task.titleAr) }
                        }
                        items(matchingApps, key = { it.packageName }) { application ->
                            TextButton(onClick = {
                                editing = CommandTriggerRule(
                                    id = UUID.randomUUID().toString(), labelAr = application.label, labelEn = application.label,
                                    triggers = listOf(application.label), targetType = TriggerTargetType.APP, targetValue = application.packageName
                                )
                                showTargets = false
                            }) { Text(application.label) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showTargets = false }) { Text("رجوع") } }
        )
    }

    editing?.let { rule ->
        var title by remember(rule.id) { mutableStateOf(rule.labelAr) }
        var raw by remember(rule.id) { mutableStateOf(rule.triggers.joinToString("\n")) }
        var error by remember(rule.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("عبارات الأمر") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it.take(80) }, singleLine = true, label = { Text("اسم الأمر") })
                    OutlinedTextField(
                        value = raw, onValueChange = { raw = it.take(63_000); error = "" },
                        minLines = 3, maxLines = 6, label = { Text("عبارة في كل سطر أو افصل بفاصلة") }
                    )
                    Text("بدون إرسال أو جدولة. تنفيذ المهمة المحددة فقط.", style = MaterialTheme.typography.bodySmall)
                    if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val written = raw.split(',', '،', '\n', '\r', ';', '؛').map(String::trim).filter(String::isNotEmpty)
                    val aliases = CommandTriggerRegistry.parseTriggersInput(raw)
                    val next = rule.copy(labelAr = title.trim().ifBlank { rule.labelAr }, triggers = aliases)
                    val conflict = CommandTriggerRegistry.conflictingTriggers(next, rules).firstOrNull()
                    error = when {
                        written.size > CommandTriggerRegistry.MAX_TRIGGERS_PER_RULE -> "الحد الأقصى 500 عبارة."
                        written.any { it.length !in 2..CommandTriggerRegistry.MAX_TRIGGER_LENGTH } -> "يجب أن تتألف كل عبارة من 2 إلى 120 حرفًا."
                        aliases.isEmpty() -> "اكتب عبارة واحدة على الأقل."
                        conflict != null -> "العبارة مستخدمة في أمر آخر: $conflict"
                        else -> ""
                    }
                    if (error.isEmpty()) {
                        CommandTriggerRegistry.addOrUpdateRule(ctx, next)
                        editing = null
                    }
                }) { Text("حفظ") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("إلغاء") } }
        )
    }

    deleting?.let { rule ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("احذف أمر «${rule.labelAr}»؟") },
            confirmButton = {
                TextButton(onClick = { CommandTriggerRegistry.deleteRule(ctx, rule.id); deleting = null }) { Text("حذف") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("إلغاء") } }
        )
    }
    if (resetConfirmation) {
        AlertDialog(
            onDismissRequest = { resetConfirmation = false },
            title = { Text("استرجع الأوامر الافتراضية؟") },
            text = { Text("ستُحذف الأوامر المخصصة والتعديلات.") },
            confirmButton = {
                TextButton(onClick = { CommandTriggerRegistry.resetToDefaults(ctx); resetConfirmation = false }) { Text("استرجاع") }
            },
            dismissButton = { TextButton(onClick = { resetConfirmation = false }) { Text("إلغاء") } }
        )
    }
}
