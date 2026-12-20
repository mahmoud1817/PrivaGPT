package com.privagpt.mobile.features.directchat

import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.R
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Executes scheduled WhatsApp messages when their AlarmManager trigger arrives.
 * Sends automatically via Accessibility when the screen is unlocked, or posts a 1-tap notification
 * action when locked/unsupervised.
 */
class WhatsAppScheduleReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val id = intent?.getStringExtra(EXTRA_ID).orEmpty()
        if (id.isBlank()) return

        val list = WhatsAppAutomationManager.loadScheduled(context)
        val item = list.firstOrNull { it.id == id } ?: return

        val forceNow = intent?.action == ACTION_SEND_NOW
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val isLocked = km?.isKeyguardLocked == true
        val a11yReady = PrivaAccessibilityService.instance.value != null
        val canAutoExecute = !isLocked && (forceNow || item.autoSend)
        Log.i(
            WhatsAppSendMacro.TAG,
            "schedule_fired id=${item.id.take(8)} forceNow=$forceNow locked=$isLocked autoSend=${item.autoSend} a11y=$a11yReady canAuto=$canAutoExecute"
        )

        // Reschedule +24h immediately if repeatDaily, otherwise mark DUE until execution finishes.
        val updatedList = if (item.repeatDaily && !forceNow) {
            val nextItem = item.copy(
                triggerAtEpochMs = item.triggerAtEpochMs + 24L * 60L * 60L * 1000L,
                status = "PENDING"
            )
            WhatsAppAutomationManager.registerAlarm(context, nextItem)
            DirectChatEngine.upsertScheduled(list, nextItem)
        } else {
            DirectChatEngine.updateScheduleStatus(list, item.id, "DUE")
        }
        WhatsAppAutomationManager.saveScheduled(context, updatedList)

        if (canAutoExecute) {
            val app = context.applicationContext as? PrivaGptApplication
            val pendingResult = goAsync()
            val scope = app?.container?.appScope
            if (scope != null) {
                scope.launch(Dispatchers.IO) {
                    try {
                        val outcome = WhatsAppSendMacro.prepare(
                            context = context.applicationContext,
                            target = item.normalizedDigits.ifBlank { item.recipientName },
                            message = item.message,
                            autoSendOverride = forceNow || item.autoSend
                        )
                        Log.i(
                            WhatsAppSendMacro.TAG,
                            "schedule_result id=${item.id.take(8)} success=${outcome.success} route=${outcome.route}"
                        )
                        if (!item.repeatDaily || forceNow) {
                            val latest = WhatsAppAutomationManager.loadScheduled(context.applicationContext)
                            val newStatus = when {
                                outcome.success && outcome.route.endsWith("_autosent") -> "SENT"
                                outcome.success -> "DUE"
                                else -> "FAILED"
                            }
                            WhatsAppAutomationManager.saveScheduled(
                                context.applicationContext,
                                DirectChatEngine.updateScheduleStatus(latest, item.id, newStatus)
                            )
                        }
                        postStatusNotification(
                            context,
                            item,
                            outcome.message,
                            includeSendBtn = !outcome.route.endsWith("_autosent")
                        )
                    } catch (t: Throwable) {
                        Log.e(WhatsAppSendMacro.TAG, "schedule_error id=${item.id.take(8)}: ${t.javaClass.simpleName}")
                        postStatusNotification(
                            context,
                            item,
                            "تعذّر تنفيذ الرسالة المجدولة إلى ${item.recipientName}. اضغط «إرسال الآن» للمحاولة مجدداً.",
                            includeSendBtn = true
                        )
                    } finally {
                        pendingResult.finish()
                    }
                }
                return
            }
            pendingResult.finish()
        }

        postStatusNotification(
            context,
            item,
            "حان موعد رسالة إلى ${item.recipientName}: ${item.message.take(60)}",
            includeSendBtn = true
        )
    }

    private fun postStatusNotification(
        context: Context,
        item: ScheduledWhatsAppMessage,
        body: String,
        includeSendBtn: Boolean
    ) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "WhatsApp Schedules", NotificationManager.IMPORTANCE_HIGH)
            )
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("💬 ${item.recipientName}")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)

        if (includeSendBtn) {
            val sendPi = PendingIntent.getBroadcast(
                context,
                item.id.hashCode() + 99,
                Intent(context, WhatsAppScheduleReceiver::class.java).apply {
                    action = ACTION_SEND_NOW
                    putExtra(EXTRA_ID, item.id)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "إرسال الآن 🟢", sendPi)
        }
        nm.notify(item.id.hashCode(), builder.build())
    }

    companion object {
        const val ACTION_TRIGGER_SCHEDULED = "com.privagpt.mobile.TRIGGER_SCHEDULED_WA"
        const val ACTION_SEND_NOW = "com.privagpt.mobile.SEND_NOW_SCHEDULED_WA"
        const val EXTRA_ID = "scheduled_wa_id"
        private const val CHANNEL_ID = "privagpt_wa_schedules"
    }
}
