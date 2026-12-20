package com.privagpt.mobile.features.directchat

import android.Manifest
import com.privagpt.mobile.core.privacy.PrivacyFirewall
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import kotlinx.coroutines.delay

data class ContactPhoneMatch(
    val displayName: String,
    val rawPhone: String,
    val normalizedDigits: String,
    val score: Int
)

/**
 * Contact lookup, Accessibility-assisted hands-free WhatsApp sending,
 * and exact AlarmManager scheduling/automation manager.
 */
object WhatsAppAutomationManager {

    const val PREFS_NAME = "privagpt_direct_chat"
    const val KEY_SCHEDULED_JSON = "scheduled_wa_json"

    fun hasContactsPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    fun searchContacts(
        context: Context,
        query: String,
        defaultDial: String = "20",
        limit: Int = 25
    ): List<ContactPhoneMatch> {
        if (!hasContactsPermission(context)) return emptyList()
        val seenDigits = HashMap<String, ContactPhoneMatch>()
        val cleanQuery = query.trim()

        runCatching {
            val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            context.contentResolver.query(
                uri,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                if (nameIdx < 0 || numIdx < 0) return@use
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameIdx)?.trim().orEmpty()
                    val phone = cursor.getString(numIdx)?.trim().orEmpty()
                    val digits = DirectChatEngine.normalizePhone(phone, defaultDial)
                    if (name.isEmpty() || digits.length < 8) continue

                    val score = if (cleanQuery.isEmpty()) {
                        10
                    } else {
                        DirectChatEngine.scoreContactMatch(cleanQuery, name)
                    }
                    if (score <= 0) continue

                    val existing = seenDigits[digits]
                    if (existing == null || score > existing.score) {
                        seenDigits[digits] = ContactPhoneMatch(
                            displayName = name,
                            rawPhone = phone,
                            normalizedDigits = digits,
                            score = score
                        )
                    }
                }
            }
        }

        return seenDigits.values
            .sortedWith(compareByDescending<ContactPhoneMatch> { it.score }.thenBy { it.displayName })
            .take(limit)
    }

    fun resolveBestContactOrPhone(
        context: Context,
        rawTarget: String,
        defaultDial: String = "20"
    ): ContactPhoneMatch? {
        val trimmed = rawTarget.trim()
        if (trimmed.isEmpty()) return null
        val candidateDigits = DirectChatEngine.normalizePhone(trimmed, defaultDial)
        if (trimmed.none { it.isLetter() } && candidateDigits.length >= 8) {
            return ContactPhoneMatch(
                displayName = trimmed,
                rawPhone = trimmed,
                normalizedDigits = candidateDigits,
                score = 100
            )
        }
        return searchContacts(context, trimmed, defaultDial, limit = 1).firstOrNull()
    }

    fun resolveInstalledWhatsAppPackage(context: Context): String? {
        val candidates = listOf("com.whatsapp", "com.whatsapp.w4b")
        return candidates.firstOrNull { pkg ->
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.getPackageInfo(pkg, 0)
                }
                true
            }.getOrDefault(false)
        }
    }

    suspend fun sendWhatsAppNow(
        context: Context,
        normalizedDigits: String,
        recipientLabel: String,
        message: String,
        autoClickSend: Boolean = true
    ): Pair<Boolean, String> {
        if (PrivacyFirewall.deny("whatsapp_message")) {
            return false to com.privagpt.mobile.ui.theme.AppLocale.pick(
                "الوضع المحلي فقط يمنع تمرير الرسالة إلى واتساب.",
                "Local-only mode blocks sharing this message with WhatsApp.", context)
        }
        val cleanDigits = normalizedDigits.filter { it.isDigit() }
        if (cleanDigits.length < 8) {
            return false to "رقم غير صالح للواتساب"
        }
        val waUrl = DirectChatEngine.buildWhatsAppUrl(cleanDigits, message)
        val waPkg = resolveInstalledWhatsAppPackage(context)
        val waIntent = Intent(Intent.ACTION_VIEW, Uri.parse(waUrl)).apply {
            if (waPkg != null) setPackage(waPkg)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

        val launched = runCatching {
            context.startActivity(waIntent)
            true
        }.getOrElse {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(waUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                true
            }.getOrDefault(false)
        }

        if (!launched) {
            return false to "تعذر فتح واتساب لـ $recipientLabel"
        }

        val a11y = PrivaAccessibilityService.instance.value
        if (autoClickSend && message.isNotBlank() && a11y != null) {
            val expectedPkgs = setOf("com.whatsapp", "com.whatsapp.w4b")
            val deadline = System.currentTimeMillis() + 3800L
            while (System.currentTimeMillis() < deadline) {
                if (a11y.getForegroundPackage(excludeOwnApp = true) in expectedPkgs) break
                delay(200L)
            }
            delay(450L)

            repeat(4) { attempt ->
                val sent = a11y.tapFirstMatchingIdOrText(
                    resourceIdSuffixes = listOf("send", "conversation_send_button"),
                    textOrDescNeedles = listOf("Send", "إرسال", "ارسال"),
                    excludeOwnApp = true
                )
                if (sent.first) {
                    return true to "✅ تم فتح المحادثة وإرسال الرسالة إلى $recipientLabel تلقائياً"
                }
                if (attempt < 3) delay(350L)
            }
            return true to "تم فتح محادثة $recipientLabel وتجهيز الرسالة (اضغط إرسال للتأكيد)"
        }

        return true to if (message.isBlank()) {
            "تم فتح محادثة $recipientLabel"
        } else {
            "تم تجهيز الرسالة إلى $recipientLabel (فعّل Accessibility للإرسال التلقائي الكامل)"
        }
    }

    fun loadScheduled(context: Context): List<ScheduledWhatsAppMessage> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return DirectChatEngine.decodeScheduled(prefs.getString(KEY_SCHEDULED_JSON, null))
    }

    fun saveScheduled(context: Context, list: List<ScheduledWhatsAppMessage>) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SCHEDULED_JSON, DirectChatEngine.encodeScheduled(list))
            .apply()
    }

    fun scheduleMessage(context: Context, item: ScheduledWhatsAppMessage): List<ScheduledWhatsAppMessage> {
        val updated = DirectChatEngine.upsertScheduled(loadScheduled(context), item)
        saveScheduled(context, updated)
        registerAlarm(context, item)
        return updated
    }

    fun cancelScheduled(context: Context, id: String): List<ScheduledWhatsAppMessage> {
        val pi = PendingIntent.getBroadcast(
            context,
            id.hashCode(),
            Intent(context, WhatsAppScheduleReceiver::class.java).apply {
                action = WhatsAppScheduleReceiver.ACTION_TRIGGER_SCHEDULED
                putExtra(WhatsAppScheduleReceiver.EXTRA_ID, id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        am?.cancel(pi)
        val updated = DirectChatEngine.removeScheduled(loadScheduled(context), id)
        saveScheduled(context, updated)
        return updated
    }

    fun registerAlarm(context: Context, item: ScheduledWhatsAppMessage) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = PendingIntent.getBroadcast(
            context,
            item.id.hashCode(),
            Intent(context, WhatsAppScheduleReceiver::class.java).apply {
                action = WhatsAppScheduleReceiver.ACTION_TRIGGER_SCHEDULED
                putExtra(WhatsAppScheduleReceiver.EXTRA_ID, item.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val triggerAt = maxOf(System.currentTimeMillis() + 3_000L, item.triggerAtEpochMs)
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (canExact) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
        android.util.Log.i(
            WhatsAppSendMacro.TAG,
            "schedule_registered id=${item.id.take(8)} exact=$canExact inSec=${(triggerAt - System.currentTimeMillis()) / 1000} autoSend=${item.autoSend} repeatDaily=${item.repeatDaily}"
        )
    }
}
