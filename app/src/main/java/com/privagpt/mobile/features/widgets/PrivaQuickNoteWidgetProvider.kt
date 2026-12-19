package com.privagpt.mobile.features.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import com.privagpt.mobile.PRIVA_ASSISTANT_TAB
import com.privagpt.mobile.PRIVA_CHAT_TAB
import com.privagpt.mobile.PRIVA_FILES_TAB
import com.privagpt.mobile.R

class PrivaQuickNoteWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val preview = WidgetDataHelper.readLatestClipboardOrPinnedNote(context)
        appWidgetIds.forEach { widgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_quick_note)
            WidgetDataHelper.bindLabels(
                context, views,
                R.id.note_title to R.string.widget_note_title,
                R.id.note_btn_voice to R.string.nav_chat,
                R.id.note_btn_clip to R.string.nav_assistant,
                R.id.note_btn_smart to R.string.nav_files,
            )
            views.setTextViewText(R.id.note_preview_text, preview)
            views.setOnClickPendingIntent(
                R.id.note_btn_voice,
                WidgetDataHelper.openMainTabPendingIntent(context, PRIVA_CHAT_TAB, 731)
            )
            views.setOnClickPendingIntent(
                R.id.note_btn_clip,
                WidgetDataHelper.openMainTabPendingIntent(context, PRIVA_ASSISTANT_TAB, 732)
            )
            views.setOnClickPendingIntent(
                R.id.note_btn_smart,
                WidgetDataHelper.openMainTabPendingIntent(context, PRIVA_FILES_TAB, 733)
            )
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }
}
