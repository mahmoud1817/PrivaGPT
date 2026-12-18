package com.privagpt.mobile.features.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.privagpt.mobile.MainActivity
import com.privagpt.mobile.R
import com.privagpt.mobile.features.assistanttrigger.AssistantPopupActivity
import com.privagpt.mobile.features.superhub.SuperToolActivity
import com.privagpt.mobile.features.superhub.SuperToolId

/** A stable, explicit foreground route for each new widget button or pin shortcut. */
internal enum class ScenarioAction(val label: Int, private val labelRequestId: Int, private val tool: SuperToolId? = null) {
    MEMO(R.string.widget_scenario_memo, 0, SuperToolId.VOICE_MEMO),
    READER(R.string.widget_scenario_reader, 1, SuperToolId.AUDIO_READER),
    ASK(R.string.widget_scenario_ask, 2),
    VOICE(R.string.widget_scenario_voice, 3),
    FOCUS(R.string.widget_scenario_focus, 4, SuperToolId.FOCUS_POMODORO),
    CARDS(R.string.widget_scenario_cards, 5, SuperToolId.STUDY_FLASHCARDS),
    TASKS(R.string.widget_scenario_tasks, 6, SuperToolId.TASKS_PLANNER),
    HABITS(R.string.widget_scenario_habits, 7, SuperToolId.HABIT_TRACKER),
    FILES(R.string.widget_scenario_files, 8),
    PDF(R.string.widget_scenario_pdf, 9, SuperToolId.PDF_TOOLKIT),
    QR(R.string.widget_scenario_qr, 10, SuperToolId.QR_STUDIO),
    TEXT(R.string.widget_scenario_text, 11, SuperToolId.DOC_DIFF_CLEANER),
    ;

    fun intent(context: Context): Intent {
        val target = when {
            this == VOICE -> AssistantPopupActivity.newSystemVoiceEntryIntent(context, autoStartVoice = false)
            this == FILES || this == ASK -> Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_TAB, if (this == FILES) 2 else 0)
            else -> Intent(context, SuperToolActivity::class.java)
                .putExtra(SuperToolActivity.EXTRA_OPEN_TOOL_ID, requireNotNull(tool).id)
        }
        if (target.action == null) target.action = Intent.ACTION_VIEW
        return target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }

    fun pendingIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 8100 + labelRequestId, intent(context),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

abstract class PrivaScenarioWidgetProvider : AppWidgetProvider() {
    internal abstract val title: Int
    internal abstract val actions: List<ScenarioAction>

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.widget_scenario_board)
        WidgetDataHelper.bindLabels(context, views, R.id.scenario_widget_title to title)
        val slots = intArrayOf(R.id.scenario_widget_1, R.id.scenario_widget_2, R.id.scenario_widget_3, R.id.scenario_widget_4)
        for ((i, action) in actions.withIndex()) {
            WidgetDataHelper.bindLabels(context, views, slots[i] to action.label)
            views.setOnClickPendingIntent(slots[i], action.pendingIntent(context))
        }
        manager.updateAppWidget(ids, views)
    }
}

class PrivaAudioScenarioWidgetProvider : PrivaScenarioWidgetProvider() {
    override val title = R.string.widget_scenario_audio
    internal override val actions = listOf(ScenarioAction.MEMO, ScenarioAction.READER, ScenarioAction.ASK, ScenarioAction.VOICE)
}

class PrivaStudyScenarioWidgetProvider : PrivaScenarioWidgetProvider() {
    override val title = R.string.widget_scenario_study
    internal override val actions = listOf(ScenarioAction.FOCUS, ScenarioAction.CARDS, ScenarioAction.TASKS, ScenarioAction.HABITS)
}

class PrivaDocumentsScenarioWidgetProvider : PrivaScenarioWidgetProvider() {
    override val title = R.string.widget_scenario_documents
    internal override val actions = listOf(ScenarioAction.FILES, ScenarioAction.PDF, ScenarioAction.QR, ScenarioAction.TEXT)
}
