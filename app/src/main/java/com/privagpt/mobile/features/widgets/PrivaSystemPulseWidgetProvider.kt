package com.privagpt.mobile.features.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import com.privagpt.mobile.R
import com.privagpt.mobile.features.superhub.SuperToolId

class PrivaSystemPulseWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val ramText = WidgetDataHelper.readRamSummary(context)
        val batText = WidgetDataHelper.readBatteryAndEngineLine(context)
        appWidgetIds.forEach { widgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_system_pulse)
            WidgetDataHelper.bindLabels(
                context, views,
                R.id.pulse_title to R.string.widget_pulse_title,
                R.id.pulse_refresh to R.string.widget_pulse_refresh,
                R.id.pulse_open_diag to R.string.widget_pulse_diagnostic,
                R.id.pulse_open_home to R.string.widget_pulse_dashboard,
            )
            views.setTextViewText(R.id.pulse_ram_line, ramText)
            views.setTextViewText(R.id.pulse_battery_line, batText)
            views.setOnClickPendingIntent(
                R.id.pulse_refresh,
                WidgetDataHelper.refreshWidgetPendingIntent(context, PrivaSystemPulseWidgetProvider::class.java, appWidgetIds, 721)
            )
            views.setOnClickPendingIntent(
                R.id.pulse_open_diag,
                WidgetDataHelper.openToolPendingIntent(context, SuperToolId.NETWORK_DIAG, 722)
            )
            views.setOnClickPendingIntent(
                R.id.pulse_open_home,
                WidgetDataHelper.openMainTabPendingIntent(context, 4, 723)
            )
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }
}
