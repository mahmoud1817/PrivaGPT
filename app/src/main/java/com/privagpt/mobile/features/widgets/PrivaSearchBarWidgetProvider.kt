package com.privagpt.mobile.features.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import com.privagpt.mobile.PRIVA_ASSISTANT_TAB
import com.privagpt.mobile.PRIVA_FILES_TAB
import com.privagpt.mobile.R
import com.privagpt.mobile.features.assistanttrigger.ShortcutTargetAction

class PrivaSearchBarWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { widgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_search_bar)
            WidgetDataHelper.bindLabels(
                context, views,
                R.id.btn_ask_bar to R.string.widget_search_ask,
            )
            WidgetDataHelper.bindDescriptions(
                context, views,
                R.id.btn_voice to R.string.voice_title,
                R.id.btn_circle to R.string.circle_tile_label,
                R.id.btn_translate to R.string.nav_assistant,
                R.id.btn_files to R.string.nav_files,
            )
            views.setOnClickPendingIntent(R.id.btn_ask_bar, WidgetDataHelper.openAssistantPendingIntent(context, 701))
            views.setOnClickPendingIntent(R.id.btn_voice, WidgetDataHelper.openVoiceAssistantPendingIntent(context, 702))
            views.setOnClickPendingIntent(
                R.id.btn_circle,
                WidgetDataHelper.triggerShortcutPendingIntent(context, ShortcutTargetAction.CIRCLE_TO_SEARCH, 703)
            )
            views.setOnClickPendingIntent(
                R.id.btn_translate,
                WidgetDataHelper.openMainTabPendingIntent(context, PRIVA_ASSISTANT_TAB, 704)
            )
            views.setOnClickPendingIntent(R.id.btn_files, WidgetDataHelper.openMainTabPendingIntent(context, PRIVA_FILES_TAB, 705))
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }
}
