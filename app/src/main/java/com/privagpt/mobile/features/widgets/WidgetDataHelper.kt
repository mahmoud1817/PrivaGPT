package com.privagpt.mobile.features.widgets

import android.app.ActivityManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.widget.RemoteViews
import com.privagpt.mobile.R
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.ui.theme.AppLocale
import com.privagpt.mobile.ui.theme.localizedTitle
import com.privagpt.mobile.MainActivity
import com.privagpt.mobile.core.perception.PrivacyRedactor
import com.privagpt.mobile.core.privacy.PrivacyFirewall
import com.privagpt.mobile.core.security.SecureKeyStore
import com.privagpt.mobile.features.assistanttrigger.AssistantPopupActivity
import com.privagpt.mobile.features.assistanttrigger.ShortcutTargetAction
import com.privagpt.mobile.features.smartnotif.PrivaNotificationListenerService
import com.privagpt.mobile.features.smartnotif.SmartNotificationEngine
import com.privagpt.mobile.features.superhub.SuperToolActivity
import com.privagpt.mobile.features.superhub.SuperToolId
import com.privagpt.mobile.features.vault.VAULT_CLIP_LABEL

/** Shared PendingIntent & telemetry helpers for all PrivaGPT Home Screen Widgets. */
object WidgetDataHelper {

    fun bindLabels(context: Context, view: RemoteViews, vararg labels: Pair<Int, Int>) {
        val strings = AppLocale.localizedContext(context)
        labels.forEach { (id, resource) -> view.setTextViewText(id, strings.getText(resource)) }
    }

    fun bindDescriptions(context: Context, view: RemoteViews, vararg labels: Pair<Int, Int>) {
        val strings = AppLocale.localizedContext(context)
        labels.forEach { (id, resource) -> view.setContentDescription(id, strings.getText(resource)) }
    }

    fun openAssistantPendingIntent(context: Context, reqCode: Int): PendingIntent =
        PendingIntent.getActivity(
            context,
            reqCode,
            AssistantPopupActivity.newSystemVoiceEntryIntent(context, autoStartVoice = false),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    fun openVoiceAssistantPendingIntent(context: Context, reqCode: Int): PendingIntent =
        PendingIntent.getActivity(
            context,
            reqCode,
            AssistantPopupActivity.newSystemVoiceEntryIntent(context, autoStartVoice = true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    fun openMainTabPendingIntent(context: Context, tabIndex: Int, reqCode: Int): PendingIntent =
        PendingIntent.getActivity(
            context,
            reqCode,
            Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(MainActivity.EXTRA_OPEN_TAB, tabIndex)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    fun openToolPendingIntent(context: Context, tool: SuperToolId, reqCode: Int): PendingIntent =
        PendingIntent.getActivity(
            context,
            reqCode,
            Intent(context, SuperToolActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(SuperToolActivity.EXTRA_OPEN_TOOL_ID, tool.id)
                SuperToolActivity.attachInternalAuth(context, this)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    fun triggerShortcutPendingIntent(context: Context, action: ShortcutTargetAction, reqCode: Int): PendingIntent =
        PendingIntent.getActivity(
            context,
            reqCode,
            Intent(context, SuperToolActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(SuperToolActivity.EXTRA_DISPATCH_SHORTCUT, action.name)
                SuperToolActivity.attachInternalAuth(context, this)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    fun refreshWidgetPendingIntent(context: Context, providerClass: Class<*>, appWidgetIds: IntArray, reqCode: Int): PendingIntent {
        val intent = Intent(context, providerClass).apply {
            action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, appWidgetIds)
        }
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun readRamSummary(context: Context): String {
        val strings = AppLocale.localizedContext(context)
        val am = context.getSystemService(ActivityManager::class.java)
            ?: return strings.getString(R.string.widget_ram_unavailable)
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        val availMb = info.availMem / (1024L * 1024L)
        val totalMb = info.totalMem / (1024L * 1024L)
        val freePct = if (totalMb > 0L) ((availMb * 100L) / totalMb).toInt() else 0
        return strings.getString(R.string.widget_ram_reading, availMb, totalMb, freePct)
    }

    fun readBatteryAndEngineLine(context: Context): String {
        val batIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = batIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val tempTenths = batIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val strings = AppLocale.localizedContext(context)
        val isAr = strings.resources.configuration.locales[0].language == "ar"
        val prefs = context.getSharedPreferences(SecureKeyStore.PUBLIC_PREFS, Context.MODE_PRIVATE)
        val mode = prefs.getString("active_ai_mode", null)?.let { saved ->
            PreferredAiMode.entries.firstOrNull { it.name == saved }
        }?.localizedTitle(isAr) ?: strings.getString(R.string.widget_engine_unknown)
        val battery = if (pct >= 0) strings.getString(R.string.widget_battery_percent, pct)
            else strings.getString(R.string.widget_battery_unknown)
        val reading = if (tempTenths > 0) strings.getString(R.string.widget_battery_temperature, battery, tempTenths / 10.0)
            else battery
        return strings.getString(R.string.widget_battery_with_engine, reading, mode)
    }

    fun readLatestClipboardOrPinnedNote(context: Context): String {
        val prompt = AppLocale.localizedContext(context).getString(R.string.widget_note_prompt)
        val prefs = context.getSharedPreferences(SecureKeyStore.PUBLIC_PREFS, Context.MODE_PRIVATE)
        val pinned = prefs.getString("widget_pinned_note_preview", null)?.trim()
        if (!pinned.isNullOrBlank()) return PrivacyRedactor.redactText(pinned).first.orEmpty().ifBlank { prompt }
        if (PrivacyFirewall.isBlocked()) return prompt
        val primaryClip = runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.primaryClip
        }.getOrNull() ?: return prompt
        if (primaryClip.itemCount <= 0 ||
            PrivacyRedactor.isClipboardMarkedSensitive(primaryClip) ||
            primaryClip.description?.label == VAULT_CLIP_LABEL
        ) {
            return prompt
        }
        val raw = runCatching {
            primaryClip.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
        }.getOrNull().orEmpty()
        val redacted = PrivacyRedactor.redactText(raw).first.orEmpty().trim()
        return redacted.take(120).takeIf { it.isNotBlank() } ?: prompt
    }

    fun readDailyBriefLines(context: Context): Pair<String, String> {
        val strings = AppLocale.localizedContext(context)
        val prefs = context.getSharedPreferences(SecureKeyStore.PUBLIC_PREFS, Context.MODE_PRIVATE)
        val blocked = prefs.getStringSet("custom_blocked_pkgs", emptySet()).orEmpty()
        val captured = PrivaNotificationListenerService.captured.value
            .filter { !PrivacyRedactor.isSensitivePackage(it.packageName, blocked) }
        val top = captured.firstOrNull()
        val alertLine = formatDailyBriefAlertLine(
            count = captured.size,
            latestAppLabel = top?.appLabel,
            noAlertsText = strings.getString(R.string.widget_brief_no_alerts),
            formatWithCountAndApp = { count, app -> strings.getString(R.string.widget_brief_alert_count, count, app) }
        )
        return alertLine to strings.getString(R.string.widget_brief_files)
    }

    internal fun formatDailyBriefAlertLine(
        count: Int,
        latestAppLabel: String?,
        noAlertsText: String,
        formatWithCountAndApp: (Int, String) -> String
    ): String {
        if (count <= 0 || latestAppLabel.isNullOrBlank()) return noAlertsText
        // Home-screen widget preview must expose only alert count and app label — never notification title or body.
        val safeApp = latestAppLabel.trim().take(32)
        return formatWithCountAndApp(count, safeApp)
    }

    fun refreshAllWidgets(context: Context) {
        val mgr = AppWidgetManager.getInstance(context)
        listOf(
            PrivaSearchBarWidgetProvider::class.java,
            PrivaCommandDeckWidgetProvider::class.java,
            PrivaSystemPulseWidgetProvider::class.java,
            PrivaQuickNoteWidgetProvider::class.java,
            PrivaDailyBriefWidgetProvider::class.java,
            PrivaAudioScenarioWidgetProvider::class.java,
            PrivaStudyScenarioWidgetProvider::class.java,
            PrivaDocumentsScenarioWidgetProvider::class.java
        ).forEach { cls ->
            val ids = mgr.getAppWidgetIds(ComponentName(context, cls))
            if (ids.isNotEmpty()) {
                val intent = Intent(context, cls).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
                context.sendBroadcast(intent)
            }
        }
    }
}
