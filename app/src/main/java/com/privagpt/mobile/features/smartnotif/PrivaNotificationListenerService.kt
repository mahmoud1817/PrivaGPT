package com.privagpt.mobile.features.smartnotif

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.core.perception.PrivacyRedactor
import com.privagpt.mobile.core.security.SecureKeyStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

private data class NotificationActionHandle(
    val packageName: String,
    val contentIntent: PendingIntent?,
    val replyAction: Notification.Action?,
    val remoteInput: RemoteInput?
)

/**
 * Passive, privacy-preserving Notification Listener feeding [SmartNotificationScreen]
 * and supporting 1-tap background Android [RemoteInput] direct replies + deep-linking.
 */
class PrivaNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isConnected.value = true
        runCatching {
            activeNotifications?.forEach { onNotificationPosted(it) }
        }
    }

    override fun onListenerDisconnected() {
        _isConnected.value = false
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (sbn.packageName == applicationContext.packageName) return
        if (sbn.isOngoing) return

        val notification = sbn.notification ?: return
        if (notification.visibility == Notification.VISIBILITY_SECRET) return
        val customBlocked = (applicationContext as? PrivaGptApplication)?.container?.keyStore?.customBlockedPackages
            ?: getSharedPreferences(SecureKeyStore.PUBLIC_PREFS, Context.MODE_PRIVATE)
                .getStringSet("custom_blocked_pkgs", emptySet()).orEmpty()
        if (PrivacyRedactor.isSensitivePackage(sbn.packageName, customBlocked)) return
        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val text = bigText.ifBlank {
            extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        }
        if (title.isBlank() && text.isBlank()) return

        val appLabel = runCatching {
            val ai = packageManager.getApplicationInfo(sbn.packageName, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(sbn.packageName.substringAfterLast('.'))

        val itemId = "${sbn.packageName}:${sbn.id}:${sbn.postTime}"
        val replyPair = notification.actions?.firstNotNullOfOrNull { act ->
            val ri = act.remoteInputs?.firstOrNull { it.allowFreeFormInput }
            if (ri != null && act.actionIntent != null) act to ri else null
        }
        actionHandles[itemId] = NotificationActionHandle(
            packageName = sbn.packageName,
            contentIntent = notification.contentIntent,
            replyAction = replyPair?.first,
            remoteInput = replyPair?.second
        )

        val item = CapturedNotificationItem(
            id = itemId,
            packageName = sbn.packageName,
            appLabel = appLabel,
            title = title.ifBlank { appLabel },
            body = text,
            timestampMs = sbn.postTime
        )
        addCapturedItem(item)
    }

    companion object {
        private const val MAX_CAPTURED = 50
        private val lock = Any()
        private val actionHandles = ConcurrentHashMap<String, NotificationActionHandle>()

        private val _isConnected = MutableStateFlow(false)
        val isConnected = _isConnected.asStateFlow()

        private val _captured = MutableStateFlow<List<CapturedNotificationItem>>(emptyList())
        val captured = _captured.asStateFlow()

        private fun addCapturedItem(item: CapturedNotificationItem) {
            synchronized(lock) {
                val combined = listOf(item) + _captured.value.filterNot { it.id == item.id }
                val next = combined.take(MAX_CAPTURED)
                if (combined.size > MAX_CAPTURED) {
                    combined.drop(MAX_CAPTURED).forEach { evicted -> actionHandles.remove(evicted.id) }
                }
                _captured.value = next
            }
        }

        fun hasInlineReply(id: String): Boolean {
            val h = actionHandles[id] ?: return false
            return h.replyAction?.actionIntent != null && h.remoteInput != null
        }

        fun sendInlineReply(context: Context, id: String, replyText: String): Boolean {
            val clean = replyText.trim()
            if (clean.isEmpty()) return false
            val h = actionHandles[id] ?: return false
            val action = h.replyAction ?: return false
            val pi = action.actionIntent ?: return false
            val ri = h.remoteInput ?: return false

            return runCatching {
                val bundle = Bundle().apply {
                    putCharSequence(ri.resultKey, clean)
                }
                val fillIn = Intent()
                RemoteInput.addResultsToIntent(arrayOf(ri), fillIn, bundle)
                pi.send(context, 0, fillIn)
                true
            }.getOrDefault(false)
        }

        fun openNotificationContent(context: Context, id: String, fallbackPackage: String): Boolean {
            val h = actionHandles[id]
            if (h?.contentIntent != null) {
                if (runCatching { h.contentIntent.send() }.isSuccess) return true
            }
            val pkg = h?.packageName ?: fallbackPackage
            val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
            return runCatching {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                true
            }.getOrDefault(false)
        }

        fun clearCaptured() {
            synchronized(lock) {
                _captured.value = emptyList()
                actionHandles.clear()
            }
        }
    }
}
