package com.privagpt.mobile.features.taskplanner

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.ai.orchestrator.ActionIntentClassifier
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.components.VoiceMicBar
import com.privagpt.mobile.ui.theme.AppLocale
import com.privagpt.mobile.ui.theme.PrivaAmber
import com.privagpt.mobile.ui.theme.PrivaCrimson
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import com.privagpt.mobile.ui.theme.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

private const val TASKS_PREFS = "privagpt_tasks_planner"
private const val KEY_TASKS = "tasks_json"

@Composable
fun TaskPlannerScreen(onBack: () -> Unit, onOpenWhatsAppSchedule: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val container = remember { (ctx.applicationContext as PrivaGptApplication).container }
    val scope = rememberCoroutineScope()
    val prefs = remember { ctx.getSharedPreferences(TASKS_PREFS, Context.MODE_PRIVATE) }
    var tasks by remember { mutableStateOf(TaskPlannerEngine.decodeList(prefs.getString(KEY_TASKS, null))) }
    var draft by remember { mutableStateOf("") }
    var voiceStatus by remember { mutableStateOf<String?>(null) }
    var refreshTick by remember { mutableStateOf(0) }
    var draftQuad by remember { mutableStateOf(EisenhowerQuadrant.IMPORTANT) }
    var statusFilter by remember { mutableStateOf(TaskFilter.ALL) }
    var quadFilter by remember { mutableStateOf<EisenhowerQuadrant?>(null) }

    fun persist(next: List<TaskItem>) {
        tasks = next
        prefs.edit().putString(KEY_TASKS, TaskPlannerEngine.encodeList(next)).apply()
    }

    val progressPct = remember(tasks) { TaskPlannerEngine.completionPercent(tasks) }
    val filtered = remember(tasks, statusFilter, quadFilter) {
        TaskPlannerEngine.filterTasks(tasks, statusFilter, quadFilter)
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
            Surface(shape = RoundedCornerShape(999.dp), color = PrivaEmerald.copy(alpha = 0.16f)) {
                Text(
                    "📋 المهام ($progressPct% مكتمل)",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaEmerald,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        LinearProgressIndicator(progress = { progressPct / 100f }, modifier = Modifier.fillMaxWidth())

        DelayedOpenCard(refreshTick = refreshTick)

        ScheduledActionsCard(refreshTick = refreshTick)

        if (onOpenWhatsAppSchedule != null) {
            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = onOpenWhatsAppSchedule
            ) {
                Text(tr("💬 جدولة رسائل واتساب", "💬 Schedule WhatsApp Messages"))
            }
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                VoiceMicBar(
                    idleLabelAr = "🎙️ أضف مهمة أو جدوِل بالصوت",
                    idleLabelEn = "🎙️ Voice task or schedule",
                    onPartialText = { draft = it },
                    onFinalText = { spoken ->
                        draft = spoken
                        scope.launch {
                            val delayedMsg = withContext(Dispatchers.IO) {
                                container.orchestrator.handleDelayedOpenPrompt(spoken)
                            }
                            if (delayedMsg != null) {
                                voiceStatus = delayedMsg
                                draft = ""
                                refreshTick++
                                return@launch
                            }
                            val fastCall = ActionIntentClassifier.tryFastDeterministicRoute(spoken)
                            if (fastCall != null && fastCall.tool in setOf(
                                    "whatsapp_message", "telegram_message", "browser_search",
                                    "youtube_search", "open_url", "make_call", "manage_task"
                                )
                            ) {
                                val res = withContext(Dispatchers.IO) {
                                    container.orchestrator.executeValidatedToolCall(
                                        call = fastCall,
                                        bypassConfirmation = false,
                                        modeTag = "TASK_PLANNER_VOICE"
                                    )
                                }
                                voiceStatus = res.output
                                draft = ""
                                tasks = TaskPlannerEngine.decodeList(prefs.getString(KEY_TASKS, null))
                                refreshTick++
                                return@launch
                            }
                            val item = TaskPlannerEngine.parseQuickTask(spoken, System.currentTimeMillis(), draftQuad)
                            if (item != null) {
                                persist(listOf(item) + tasks)
                                voiceStatus = AppLocale.pick("✅ تمت إضافة المهمة: ${item.title}", "✅ Task added: ${item.title}", ctx)
                                draft = ""
                            }
                        }
                    }
                )
                voiceStatus?.let { st ->
                    Surface(shape = RoundedCornerShape(10.dp), color = PrivaCyan.copy(alpha = 0.12f)) {
                        Text(
                            text = st,
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                            color = PrivaCyan,
                            modifier = Modifier.fillMaxWidth().padding(10.dp)
                        )
                    }
                }
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("أضف مهمة أو قل: افتح تيليجرام بعد دقيقتين / ابعت لفلان كذا كمان دقيقة") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EisenhowerQuadrant.entries.forEach { q ->
                        FilterChip(
                            selected = draftQuad == q,
                            onClick = { draftQuad = q },
                            label = { Text(q.badgeAr) }
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val item = TaskPlannerEngine.parseQuickTask(draft, System.currentTimeMillis(), draftQuad)
                            if (item == null) {
                                Toast.makeText(ctx, "اكتب عنوان المهمة أولاً", Toast.LENGTH_SHORT).show()
                            } else {
                                persist(listOf(item) + tasks)
                                draft = ""
                            }
                        }
                    ) { Text("➕ إضافة مهمة") }
                    OutlinedButton(
                        enabled = tasks.any { it.completed },
                        onClick = { persist(tasks.filterNot { it.completed }) }
                    ) { Text("مسح المكتملة") }
                }
            }
        }

        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = statusFilter == TaskFilter.ALL, onClick = { statusFilter = TaskFilter.ALL }, label = { Text("الكل (${tasks.size})") })
            FilterChip(selected = statusFilter == TaskFilter.ACTIVE, onClick = { statusFilter = TaskFilter.ACTIVE }, label = { Text("قيد التنفيذ") })
            FilterChip(selected = statusFilter == TaskFilter.DONE, onClick = { statusFilter = TaskFilter.DONE }, label = { Text("مكتمل") })
            EisenhowerQuadrant.entries.forEach { q ->
                FilterChip(
                    selected = quadFilter == q,
                    onClick = { quadFilter = if (quadFilter == q) null else q },
                    label = { Text(q.badgeAr) }
                )
            }
        }

        filtered.forEach { item ->
            val accent = when (item.quadrant) {
                EisenhowerQuadrant.URGENT_IMPORTANT -> PrivaCrimson
                EisenhowerQuadrant.IMPORTANT -> PrivaCyan
                EisenhowerQuadrant.QUICK_DELEGATE -> PrivaEmerald
                EisenhowerQuadrant.LATER -> PrivaAmber
            }
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = accent.copy(alpha = 0.08f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            persist(tasks.map { if (it.id == item.id) it.copy(completed = !it.completed) else it })
                        }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Checkbox(
                        checked = item.completed,
                        onCheckedChange = {
                            persist(tasks.map { if (it.id == item.id) it.copy(completed = !it.completed) else it })
                        }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleSmall.copy(
                                textDecoration = if (item.completed) TextDecoration.LineThrough else TextDecoration.None,
                                textDirection = TextDirection.Content
                            ),
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = item.quadrant.labelAr + if (item.dueHint.isNotBlank()) " • ${item.dueHint}" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = accent
                        )
                    }
                    OutlinedButton(onClick = { persist(tasks.filterNot { it.id == item.id }) }) { Text("🗑️") }
                }
            }
        }
    }
}

@Composable
private fun ScheduledActionsCard(refreshTick: Int = 0) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var items by remember { mutableStateOf(ScheduledActionManager.list(context).sortedByDescending { it.triggerAtEpochMs }) }

    fun reload() {
        items = ScheduledActionManager.list(context).sortedByDescending { it.triggerAtEpochMs }
    }

    LaunchedEffect(refreshTick) { reload() }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) reload()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    if (items.isEmpty()) return

    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                tr("⚡ المهام والأوامر المجدولة (${items.count { it.status == "PENDING" }})", "⚡ Scheduled Actions (${items.count { it.status == "PENDING" }})"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            items.take(20).forEach { action ->
                val badge = when (action.status) {
                    "PENDING" -> tr("⏰ مجدول", "⏰ Scheduled")
                    "RUNNING" -> tr("▶ قيد التنفيذ", "▶ Running")
                    "DONE" -> tr("✅ تم التنفيذ", "✅ Done")
                    "DUE" -> tr("🔔 حان الموعد", "🔔 Due")
                    else -> tr("⚠️ تعذّر", "⚠️ Failed")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            action.label,
                            style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "$badge • ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(action.triggerAtEpochMs))}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(onClick = {
                        ScheduledActionManager.cancel(context, action.id)
                        reload()
                    }) {
                        Text("🗑️")
                    }
                }
            }
        }
    }
}

@Composable
private fun DelayedOpenCard(refreshTick: Int = 0) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var records by remember { mutableStateOf<List<DelayedOpenReminder>>(emptyList()) }
    var notifyOn by remember { mutableStateOf(false) }
    var exactOn by remember { mutableStateOf(false) }

    fun refresh(retry: Boolean = false) {
        scope.launch {
            val (list, notify, exact) = withContext(Dispatchers.IO) {
                if (retry) DelayedAppOpenScheduler.recover(context)
                Triple(
                    DelayedAppOpenScheduler.list(context),
                    DelayedAppOpenScheduler.notificationsAllowed(context),
                    DelayedAppOpenScheduler.exactAllowed(context)
                )
            }
            records = list.sortedByDescending { it.dueAtMs }
            notifyOn = notify
            exactOn = exact
        }
    }

    val requestNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        refresh(retry = it)
    }
    val settingsUnavailable = tr("تعذّر فتح الإعدادات", "Could not open system settings")
    fun openSettings(intent: android.content.Intent) {
        runCatching { context.startActivity(intent) }
            .onFailure { Toast.makeText(context, settingsUnavailable, Toast.LENGTH_SHORT).show() }
    }
    LaunchedEffect(refreshTick) { refresh() }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("مواعيد فتح التطبيقات", "App-open reminders"), style = MaterialTheme.typography.titleMedium)
            Text(
                tr("اكتب في المحادثة: افتح تيليجرام بعد دقيقتين. عند حلول الموعد، اضغط على الإشعار لفتح التطبيق.", "Try in Chat: Open Telegram after 2 minutes. At the due time, tap the notification to open the app."),
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                if (exactOn) tr("أذونات التنبيه الدقيق متاحة.", "Exact alarm permission is available.")
                else tr("التنبيه تقريبي وقد يتأخر في وضع توفير الطاقة.", "The reminder is approximate and may be delayed by battery saver."),
                style = MaterialTheme.typography.bodySmall
            )
            if (!notifyOn) {
                if (Build.VERSION.SDK_INT >= 33) {
                    OutlinedButton(onClick = { requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                        Text(tr("السماح بالإشعارات", "Allow notifications"))
                    }
                }
                OutlinedButton(onClick = { openSettings(DelayedAppOpenScheduler.notificationSettings(context)) }) {
                    Text(tr("إعدادات الإشعارات", "Notification settings"))
                }
            }
            if (!exactOn && Build.VERSION.SDK_INT >= 31) {
                OutlinedButton(onClick = { openSettings(DelayedAppOpenScheduler.exactAlarmSettings(context)) }) {
                    Text(tr("إعدادات التنبيه الدقيق", "Exact alarm settings"))
                }
            }
            if (records.isNotEmpty()) {
                OutlinedButton(onClick = { refresh(retry = true) }) {
                    Text(tr("حدّث المواعيد وأعِد محاولة المتوقف", "Refresh and retry reminders"))
                }
            }
            records.take(30).forEach { item ->
                val status = when (item.status) {
                    "PENDING" -> if (item.exact) tr("مجدول", "Scheduled") else tr("مجدول تقريبًا", "Scheduled (approx.)")
                    "NOTIFIED" -> tr("تم نشر الإشعار، ولم يُفتح التطبيق تلقائيًا", "Notification posted; app not opened automatically")
                    "WAITING_NOTIFICATIONS" -> tr("الإشعارات متوقفة", "Notifications blocked")
                    "APP_NOT_FOUND" -> tr("التطبيق غير متاح", "App unavailable")
                    "EXPIRED" -> tr("انتهت صلاحية التذكير", "Reminder expired")
                    else -> tr("تعذّر التنفيذ؛ أعد المحاولة", "System error; try again")
                }
                val whenDue = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(item.dueAtMs))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item.label, style = MaterialTheme.typography.titleSmall)
                        Text("$whenDue · $status", style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedButton(onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) { DelayedAppOpenScheduler.cancel(context, item.id) }
                            refresh()
                        }
                    }) {
                        Text(tr("حذف", "Remove"))
                    }
                }
            }
        }
    }
}
