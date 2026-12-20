package com.privagpt.mobile.features.taskplanner

import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.annotation.Keep
import androidx.core.app.NotificationCompat
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.R
import com.privagpt.mobile.ai.common.ToolCallRequest
import com.privagpt.mobile.ui.theme.AppLocale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Keep
@Serializable
data class ScheduledToolAction(
    val id: String,
    val tool: String,
    val args: Map<String, String> = emptyMap(),
    val label: String,
    val triggerAtEpochMs: Long,
    val status: String = "PENDING",
    val lastOutput: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

/**
 * Universal exact-alarm scheduler for ALL built-in OS tools:
 * Telegram messaging, Browser search (+ optional screenshot/PDF), YouTube search, URL opening,
 * Phone calls, and generic tool plans.
 */
object ScheduledActionManager {
    const val TAG = "PrivaSchedule"
    private const val PREFS = "privagpt_scheduled_actions_v1"
    private const val KEY_LIST = "actions_json"
    private const val CHANNEL_ID = "privagpt_scheduled_actions"
    private const val MAX_ITEMS = 40
    const val ACTION_TRIGGER = "com.privagpt.mobile.TRIGGER_SCHEDULED_ACTION"
    const val ACTION_RUN_NOW = "com.privagpt.mobile.RUN_NOW_SCHEDULED_ACTION"
    const val EXTRA_ID = "scheduled_action_id"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Synchronized
    fun list(context: Context): List<ScheduledToolAction> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LIST, null)
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<ScheduledToolAction>>(raw) }.getOrDefault(emptyList())
    }

    @Synchronized
    private fun save(context: Context, items: List<ScheduledToolAction>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LIST, json.encodeToString(items.takeLast(MAX_ITEMS)))
            .apply()
    }

    @Synchronized
    fun schedule(
        context: Context,
        tool: String,
        args: Map<String, String>,
        label: String,
        delayMinutes: Int
    ): ScheduledToolAction {
        val safeDelayMin = delayMinutes.coerceIn(1, 7 * 24 * 60)
        val now = System.currentTimeMillis()
        // Strip delayMinutes from the stored execution args so firing does not re-schedule infinitely.
        val cleanArgs = args.filterKeys { !it.equals("delayMinutes", ignoreCase = true) }
        val item = ScheduledToolAction(
            id = UUID.randomUUID().toString(),
            tool = tool,
            args = cleanArgs,
            label = label.trim().take(120),
            triggerAtEpochMs = now + safeDelayMin * 60_000L,
            status = "PENDING",
            createdAtMs = now
        )
        val updated = (list(context) + item).sortedBy { it.triggerAtEpochMs }
        save(context, updated)
        registerAlarm(context, item)
        return item
    }

    @Synchronized
    fun cancel(context: Context, id: String): List<ScheduledToolAction> {
        val current = list(context)
        val target = current.firstOrNull { it.id == id }
        if (target != null) {
            val pi = PendingIntent.getBroadcast(
                context,
                target.id.hashCode(),
                triggerIntent(context, target.id, ACTION_TRIGGER),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                (context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager)?.cancel(pi)
                pi.cancel()
            }
        }
        val next = current.filterNot { it.id == id }
        save(context, next)
        return next
    }

    @Synchronized
    fun updateStatus(context: Context, id: String, status: String, output: String = "") {
        val updated = list(context).map {
            if (it.id == id) it.copy(status = status, lastOutput = output.take(180)) else it
        }
        save(context, updated)
    }

    @Synchronized
    fun recover(context: Context) {
        val now = System.currentTimeMillis()
        list(context).filter { it.status == "PENDING" }.forEach { item ->
            if (item.triggerAtEpochMs > now + 2_000L) {
                registerAlarm(context, item)
            } else {
                updateStatus(context, item.id, "DUE")
                postNotification(
                    context, item,
                    AppLocale.pick("فات موعد المهمة. اضغط تنفيذ الآن لتشغيلها.",
                        "This task is overdue. Tap Run now to start it.", context),
                    includeRunNowButton = true
                )
            }
        }
    }

    fun registerAlarm(context: Context, item: ScheduledToolAction) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = PendingIntent.getBroadcast(
            context,
            item.id.hashCode(),
            triggerIntent(context, item.id, ACTION_TRIGGER),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val triggerAt = maxOf(System.currentTimeMillis() + 3_000L, item.triggerAtEpochMs)
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (canExact) {
            runCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi) }
                .onFailure { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi) }
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
        Log.i(TAG, "action_scheduled id=${item.id.take(8)} tool=${item.tool} exact=$canExact inSec=${(triggerAt - System.currentTimeMillis()) / 1000}")
    }

    internal fun triggerIntent(context: Context, id: String, action: String): Intent =
        Intent(context, ScheduledActionReceiver::class.java).apply {
            this.action = action
            data = Uri.Builder().scheme("priva-action").authority(context.packageName).appendPath(id).build()
            putExtra(EXTRA_ID, id)
        }

    internal fun postNotification(
        context: Context,
        item: ScheduledToolAction,
        body: String,
        includeRunNowButton: Boolean
    ) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Scheduled Actions", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("⚡ ${item.label}")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)

        if (includeRunNowButton) {
            val runPi = PendingIntent.getBroadcast(
                context,
                item.id.hashCode() + 77,
                triggerIntent(context, item.id, ACTION_RUN_NOW),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, AppLocale.pick("تنفيذ الآن ▶", "Run now ▶", context), runPi)
        }
        nm.notify(item.id.hashCode(), builder.build())
    }
}

class ScheduledActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        ) {
            ScheduledActionManager.recover(context)
            return
        }
        val id = intent.getStringExtra(ScheduledActionManager.EXTRA_ID).orEmpty()
        if (id.isBlank()) return

        val item = ScheduledActionManager.list(context).firstOrNull { it.id == id } ?: return
        val forceNow = action == ScheduledActionManager.ACTION_RUN_NOW
        // A previously registered alarm may arrive after recovery marked the task due.
        if (forceNow && item.status != "DUE" && item.status != "FAILED") return
        if (!forceNow && (action != ScheduledActionManager.ACTION_TRIGGER || item.status != "PENDING")) return
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val isLocked = km?.isKeyguardLocked == true
        Log.i(ScheduledActionManager.TAG, "action_fired id=${item.id.take(8)} tool=${item.tool} locked=$isLocked forceNow=$forceNow")

        val isHeadlessPdf = item.tool.equals("open_url", ignoreCase = true) &&
            item.args["afterAction"].orEmpty().trim().lowercase() in setOf("pdf", "save_pdf", "save_screen_pdf")
        if (isLocked && !forceNow && !isHeadlessPdf) {
            ScheduledActionManager.updateStatus(context, item.id, "DUE", "Screen locked")
            ScheduledActionManager.postNotification(
                context,
                item,
                AppLocale.pick("حان موعد المهمة المجدولة (${item.label}). افتح الشاشة واضغط تنفيذ الآن.", "Scheduled task due (${item.label}). Unlock and tap Run now.", context),
                includeRunNowButton = true
            )
            return
        }

        val app = context.applicationContext as? PrivaGptApplication
        val scope = app?.container?.appScope
        if (scope == null) {
            ScheduledActionManager.updateStatus(context, item.id, "FAILED", "App container unavailable")
            return
        }
        val pendingResult = goAsync()
        ScheduledActionManager.updateStatus(context, item.id, "RUNNING")
        scope.launch(Dispatchers.IO) {
            try {
                val res = app.container.orchestrator.executeValidatedToolCall(
                    call = ToolCallRequest(tool = item.tool, args = item.args),
                    bypassConfirmation = true,
                    modeTag = "SCHEDULED_ACTION"
                )
                Log.i(ScheduledActionManager.TAG, "action_result id=${item.id.take(8)} tool=${item.tool} ok=${res.success} ms=${res.latencyMs}")
                ScheduledActionManager.updateStatus(
                    context.applicationContext,
                    item.id,
                    if (res.success) "DONE" else "FAILED",
                    res.output
                )
                ScheduledActionManager.postNotification(
                    context.applicationContext,
                    item,
                    res.output.ifBlank { if (res.success) "✅ Done" else "⚠️ Failed" },
                    includeRunNowButton = !res.success
                )
            } catch (t: Throwable) {
                Log.e(ScheduledActionManager.TAG, "action_error id=${item.id.take(8)}: ${t.javaClass.simpleName}")
                ScheduledActionManager.updateStatus(
                    context.applicationContext,
                    item.id,
                    "FAILED",
                    t.message ?: "Error"
                )
                ScheduledActionManager.postNotification(
                    context.applicationContext,
                    item,
                    AppLocale.pick("تعذّر تنفيذ المهمة المجدولة: ${t.message ?: ""}", "Scheduled task failed: ${t.message ?: ""}", context.applicationContext),
                    includeRunNowButton = true
                )
            } finally {
                pendingResult.finish()
            }
        }
    }
}
