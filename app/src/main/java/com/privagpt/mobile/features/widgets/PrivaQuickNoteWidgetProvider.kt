package com.privagpt.mobile.features.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import com.privagpt.mobile.R
import com.privagpt.mobile.features.superhub.SuperToolId

class PrivaQuickNoteWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val preview = WidgetDataHelper.readLatestClipboardOrPinnedNote(context)
        appWidgetIds.forEach { widgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_quick_note)
            WidgetDataHelper.bindLabels(
                context, views,
                R.id.note_title to R.string.widget_note_title,
                R.id.note_btn_voice to R.string.widget_note_voice,
                R.id.note_btn_clip to R.string.widget_note_clip,
                R.id.note_btn_smart to R.string.widget_note_smart,
            )
            views.setTextViewText(R.id.note_preview_text, preview)
            views.setOnClickPendingIntent(
                R.id.note_btn_voice,
                WidgetDataHelper.openToolPendingIntent(context, SuperToolId.VOICE_MEMO, 731)
            )
            views.setOnClickPendingIntent(
                R.id.note_btn_clip,
                WidgetDataHelper.openToolPendingIntent(context, SuperToolId.CLIPBOARD_VAULT, 732)
            )
            views.setOnClickPendingIntent(
                R.id.note_btn_smart,
                WidgetDataHelper.openMainTabPendingIntent(context, 2, 733)
            )
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }
}
