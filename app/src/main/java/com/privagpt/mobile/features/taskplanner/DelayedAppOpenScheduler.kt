package com.privagpt.mobile.features.taskplanner

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.annotation.Keep
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.privagpt.mobile.R
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Keep
@Serializable
data class DelayedOpenReminder(
    val id: String,
    val packageName: String,
    val label: String,
    val dueAtMs: Long,
    val status: String,
    val exact: Boolean
)

object DelayedAppOpenScheduler {
    private const val CHANNEL = "privagpt_delayed_app_open"
    private const val PREFS = "delayed_app_open_v1"
    private const val KEY = "records"
    private const val MAX_ACTIVE = 30
    private const val RETENTION_MS = 7L * 86_400_000L
    internal const val TRIGGER = "com.privagpt.mobile.DELAYED_APP_OPEN"
    internal const val EXTRA_ID = "delayed_app_id"
    private val json = Json { ignoreUnknownKeys = true }

    sealed interface Result {
        data class Scheduled(val dueAtMs: Long, val exact: Boolean) : Result
        enum class Failed : Result { NOTIFICATIONS_OFF, APP_NOT_FOUND, INVALID_DELAY, TOO_MANY, SYSTEM_ERROR }
    }

    fun exactAllowed(context: Context): Boolean {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return false
        return Build.VERSION.SDK_INT < 31 || alarm.canScheduleExactAlarms()
    }

    fun notificationsAllowed(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun notificationSettings(context: Context): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

    fun exactAlarmSettings(context: Context): Intent =
        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null))

    @Synchronized
    fun list(context: Context): List<DelayedOpenReminder> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]").orEmpty()
        return runCatching { json.decodeFromString<List<DelayedOpenReminder>>(raw) }.getOrDefault(emptyList())
    }

    @Synchronized
    fun schedule(context: Context, packageName: String, label: String, delayMs: Long): Result {
        if (delayMs !in 1..DelayedOpenRequest.MAX_DELAY_MS) return Result.Failed.INVALID_DELAY
        if (!notificationsAllowed(context)) return Result.Failed.NOTIFICATIONS_OFF
        if (launchIntent(context, packageName) == null) return Result.Failed.APP_NOT_FOUND
        val now = System.currentTimeMillis()
        val list = list(context).filter { it.status in activeStatuses || it.dueAtMs > now - RETENTION_MS }
        if (list.count { it.status in activeStatuses } >= MAX_ACTIVE) return Result.Failed.TOO_MANY
        val item = DelayedOpenReminder(UUID.randomUUID().toString(), packageName, label.trim().take(80), now + delayMs, "PENDING", exactAllowed(context))
        if (!save(context, list + item)) return Result.Failed.SYSTEM_ERROR
        val exact = scheduleAlarm(context, item, delayMs) ?: run {
            save(context, list)
            return Result.Failed.SYSTEM_ERROR
        }
        if (exact != item.exact && !save(context, list + item.copy(exact = exact))) {
            cancelAlarm(context, item)
            save(context, list)
            return Result.Failed.SYSTEM_ERROR
        }
        return Result.Scheduled(item.dueAtMs, exact)
    }

    @Synchronized
    fun cancel(context: Context, id: String) {
        val entries = list(context)
        val item = entries.firstOrNull { it.id == id } ?: return
        if (save(context, entries.filterNot { it.id == item.id })) {
            cancelAlarm(context, item)
            context.getSystemService(NotificationManager::class.java)?.cancel(item.id, 0)
        }
    }

    /** Recover from reboot, exact-permission changes, or a permission-blocked notification. */
    @Synchronized
    fun recover(context: Context) {
        val now = System.currentTimeMillis()
        val recovered = list(context).map { item ->
            when {
                item.status !in activeStatuses -> item
                item.dueAtMs < now - RETENTION_MS -> item.copy(status = "EXPIRED")
                item.dueAtMs <= now -> publish(context, item)
                else -> {
                    val exact = scheduleAlarm(context, item, item.dueAtMs - now)
                    if (exact == null) item.copy(status = "ERROR")
                    else item.copy(status = "PENDING", exact = exact)
                }
            }
        }
        save(context, recovered)
    }

    @Synchronized
    internal fun deliver(context: Context, id: String) {
        val entries = list(context)
        val entry = entries.firstOrNull { it.id == id && it.status in activeStatuses } ?: return
        val updated = publish(context, entry)
        save(context, entries.map { if (it.id == id) updated else it })
    }

    @SuppressLint("MissingPermission")
    private fun publish(context: Context, item: DelayedOpenReminder): DelayedOpenReminder {
        if (!notificationsAllowed(context)) return item.copy(status = "WAITING_NOTIFICATIONS")
        val manager = context.getSystemService(NotificationManager::class.java) ?: return item.copy(status = "ERROR")
        val launch = launchIntent(context, item.packageName) ?: return item.copy(status = "APP_NOT_FOUND")
        val pending = PendingIntent.getActivity(
            context, item.id.hashCode(), launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "مواعيد فتح التطبيقات", NotificationManager.IMPORTANCE_DEFAULT))
        return runCatching {
            val privateView = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("تذكير من PrivaGPT")
                .setContentText("افتح القفل لعرض التذكير")
                .build()
            manager.notify(item.id, 0, NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("حان موعد فتح ${item.label}")
                .setContentText("اضغط لفتح التطبيق. لم يُفتح أو تُرسل رسالة تلقائيًا.")
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(privateView)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build())
            item.copy(status = "NOTIFIED")
        }.getOrElse { item.copy(status = "WAITING_NOTIFICATIONS") }
    }

    private fun launchIntent(context: Context, packageName: String): Intent? {
        val launch = context.packageManager.getLaunchIntentForPackage(packageName) ?: return null
        if (launch.component?.packageName != packageName) return null
        return launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @SuppressLint("ScheduleExactAlarm")
    private fun scheduleAlarm(context: Context, item: DelayedOpenReminder, fromNowMs: Long): Boolean? {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return null
        val pending = PendingIntent.getBroadcast(context, 0, triggerIntent(context, item), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val at = SystemClock.elapsedRealtime() + fromNowMs.coerceAtLeast(1000L)
        if (exactAllowed(context)) {
            try {
                manager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pending)
                return true
            } catch (_: SecurityException) {
                // Permission can be revoked between the check and set; fall back honestly.
            } catch (_: RuntimeException) {
                return null
            }
        }
        return runCatching {
            manager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pending)
            false
        }.getOrNull()
    }

    private fun cancelAlarm(context: Context, item: DelayedOpenReminder) {
        val pending = PendingIntent.getBroadcast(context, 0, triggerIntent(context, item), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) ?: return
        context.getSystemService(AlarmManager::class.java)?.cancel(pending)
        pending.cancel()
    }

    private fun triggerIntent(context: Context, item: DelayedOpenReminder): Intent =
        Intent(context, DelayedOpenReceiver::class.java).setAction(TRIGGER)
            .setData(Uri.Builder().scheme("priva-reminder").authority(context.packageName).appendPath(item.id).build())
            .putExtra(EXTRA_ID, item.id)

    private fun save(context: Context, items: List<DelayedOpenReminder>): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, json.encodeToString(items)).commit()

    private val activeStatuses = setOf("PENDING", "WAITING_NOTIFICATIONS", "ERROR")
}

class DelayedOpenReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            DelayedAppOpenScheduler.TRIGGER ->
                intent.getStringExtra(DelayedAppOpenScheduler.EXTRA_ID)?.let { DelayedAppOpenScheduler.deliver(context, it) }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED ->
                DelayedAppOpenScheduler.recover(context)
        }
    }
}
