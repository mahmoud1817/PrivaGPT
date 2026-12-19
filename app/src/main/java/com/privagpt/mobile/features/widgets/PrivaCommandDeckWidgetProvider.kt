package com.privagpt.mobile.features.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import com.privagpt.mobile.PRIVA_ASSISTANT_TAB
import com.privagpt.mobile.PRIVA_CHAT_TAB
import com.privagpt.mobile.PRIVA_FILES_TAB
import com.privagpt.mobile.R
import com.privagpt.mobile.features.assistanttrigger.ShortcutTargetAction
import com.privagpt.mobile.features.superhub.SuperToolId

class PrivaCommandDeckWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { widgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_command_deck)
            WidgetDataHelper.bindLabels(
                context, views,
                R.id.deck_title to R.string.widget_deck_title,
                R.id.deck_circle to R.string.widget_deck_circle,
                R.id.deck_subtitles to R.string.nav_chat,
                R.id.deck_translate to R.string.nav_files,
                R.id.deck_call to R.string.nav_assistant,
                R.id.deck_qr to R.string.widget_brief_scan,
                R.id.deck_hub to R.string.widget_deck_hub,
            )
            views.setOnClickPendingIntent(
                R.id.deck_circle,
                WidgetDataHelper.triggerShortcutPendingIntent(context, ShortcutTargetAction.CIRCLE_TO_SEARCH, 711)
            )
            views.setOnClickPendingIntent(
                R.id.deck_subtitles,
                WidgetDataHelper.openMainTabPendingIntent(context, PRIVA_CHAT_TAB, 712)
            )
            views.setOnClickPendingIntent(
                R.id.deck_translate,
                WidgetDataHelper.openMainTabPendingIntent(context, PRIVA_FILES_TAB, 713)
            )
            views.setOnClickPendingIntent(
                R.id.deck_call,
                WidgetDataHelper.openMainTabPendingIntent(context, PRIVA_ASSISTANT_TAB, 714)
            )
            views.setOnClickPendingIntent(
                R.id.deck_qr,
                WidgetDataHelper.openToolPendingIntent(context, SuperToolId.APP_INSPECTOR, 715)
            )
            views.setOnClickPendingIntent(
                R.id.deck_hub,
                WidgetDataHelper.openToolPendingIntent(context, SuperToolId.WIDGETS_GALLERY, 716)
            )
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }
}
