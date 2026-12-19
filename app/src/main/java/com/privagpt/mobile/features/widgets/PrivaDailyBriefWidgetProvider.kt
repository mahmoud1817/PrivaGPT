package com.privagpt.mobile.features.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import com.privagpt.mobile.PRIVA_ASSISTANT_TAB
import com.privagpt.mobile.R
import com.privagpt.mobile.features.superhub.SuperToolId

class PrivaDailyBriefWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val (line1, line2) = WidgetDataHelper.readDailyBriefLines(context)
        appWidgetIds.forEach { widgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_daily_brief)
            WidgetDataHelper.bindLabels(
                context, views,
                R.id.brief_title to R.string.widget_brief_title,
                R.id.brief_open_scam to R.string.widget_brief_scan,
                R.id.brief_open_macros to R.string.nav_assistant,
            )
            WidgetDataHelper.bindDescriptions(context, views, R.id.brief_refresh to R.string.widget_refresh_label)
            views.setTextViewText(R.id.brief_alerts_line, line1)
            views.setTextViewText(R.id.brief_files_line, line2)
            views.setOnClickPendingIntent(
                R.id.brief_refresh,
                WidgetDataHelper.refreshWidgetPendingIntent(context, PrivaDailyBriefWidgetProvider::class.java, appWidgetIds, 741)
            )
            views.setOnClickPendingIntent(
                R.id.brief_open_scam,
                WidgetDataHelper.openToolPendingIntent(context, SuperToolId.APP_INSPECTOR, 742)
            )
            views.setOnClickPendingIntent(
                R.id.brief_open_macros,
                WidgetDataHelper.openMainTabPendingIntent(context, PRIVA_ASSISTANT_TAB, 743)
            )
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }
}
