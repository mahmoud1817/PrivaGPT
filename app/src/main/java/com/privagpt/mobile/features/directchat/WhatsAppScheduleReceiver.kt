package com.privagpt.mobile.features.directchat

import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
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
        val canAutoExecute = !isLocked && (forceNow || (item.autoSend && PrivaAccessibilityService.instance.value != null))

        // Update state immediately (reschedule +24h if repeatDaily)
        val updatedList = if (item.repeatDaily && !forceNow) {
            val nextItem = item.copy(
                triggerAtEpochMs = item.triggerAtEpochMs + 24L * 60L * 60L * 1000L,
                status = "PENDING"
            )
            WhatsAppAutomationManager.registerAlarm(context, nextItem)
            DirectChatEngine.upsertScheduled(list, nextItem)
        } else {
            DirectChatEngine.updateScheduleStatus(
                list,
                item.id,
                if (canAutoExecute) "SENT" else "DUE"
            )
        }
        WhatsAppAutomationManager.saveScheduled(context, updatedList)

        if (canAutoExecute) {
            val app = context.applicationContext as? PrivaGptApplication
            val pendingResult = goAsync()
            val scope = app?.container?.appScope
            if (scope != null) {
                scope.launch(Dispatchers.Main) {
                    try {
                        val (_, msg) = WhatsAppAutomationManager.sendWhatsAppNow(
                            context = context.applicationContext,
                            normalizedDigits = item.normalizedDigits,
                            recipientLabel = item.recipientName,
                            message = item.message,
                            autoClickSend = item.autoSend
                        )
                        postStatusNotification(context, item, msg, includeSendBtn = false)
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
