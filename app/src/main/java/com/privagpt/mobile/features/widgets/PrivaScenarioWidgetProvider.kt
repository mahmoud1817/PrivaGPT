package com.privagpt.mobile.features.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.privagpt.mobile.MainActivity
import com.privagpt.mobile.PRIVA_ASSISTANT_TAB
import com.privagpt.mobile.PRIVA_CHAT_TAB
import com.privagpt.mobile.PRIVA_FILES_TAB
import com.privagpt.mobile.PRIVA_SETTINGS_TAB
import com.privagpt.mobile.R
import com.privagpt.mobile.features.assistanttrigger.AssistantPopupActivity
import com.privagpt.mobile.features.superhub.SuperToolActivity
import com.privagpt.mobile.features.superhub.SuperToolId

/** A stable, authenticated foreground route for each widget button or pinned shortcut. */
internal enum class ScenarioAction(
    val label: Int,
    private val labelRequestId: Int,
    private val tool: SuperToolId? = null,
    private val mainTab: Int? = null
) {
    ASK(R.string.widget_scenario_ask, 0, mainTab = PRIVA_CHAT_TAB),
    VOICE(R.string.widget_scenario_voice, 1),
    FILES(R.string.widget_scenario_files, 2, mainTab = PRIVA_FILES_TAB),
    ASSISTANT_HUB(R.string.nav_assistant, 3, mainTab = PRIVA_ASSISTANT_TAB),
    CIRCLE(R.string.circle_tile_label, 4, tool = SuperToolId.CIRCLE_TO_SEARCH),
    PERMISSIONS(R.string.widget_brief_scan, 5, tool = SuperToolId.APP_INSPECTOR),
    WIDGETS(R.string.widget_deck_hub, 6, tool = SuperToolId.WIDGETS_GALLERY),
    SETTINGS(R.string.widget_deck_call, 7, mainTab = PRIVA_SETTINGS_TAB);

    fun intent(context: Context): Intent {
        val target = when {
            this == VOICE -> AssistantPopupActivity.newSystemVoiceEntryIntent(context, autoStartVoice = false)
            mainTab != null -> Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_TAB, mainTab)
            else -> Intent(context, SuperToolActivity::class.java).apply {
                putExtra(SuperToolActivity.EXTRA_OPEN_TOOL_ID, requireNotNull(tool).id)
                SuperToolActivity.attachInternalAuth(context, this)
            }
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
    internal override val actions = listOf(
        ScenarioAction.ASK,
        ScenarioAction.VOICE,
        ScenarioAction.ASSISTANT_HUB,
        ScenarioAction.FILES
    )
}

class PrivaStudyScenarioWidgetProvider : PrivaScenarioWidgetProvider() {
    override val title = R.string.widget_scenario_study
    internal override val actions = listOf(
        ScenarioAction.CIRCLE,
        ScenarioAction.ASSISTANT_HUB,
        ScenarioAction.PERMISSIONS,
        ScenarioAction.WIDGETS
    )
}

class PrivaDocumentsScenarioWidgetProvider : PrivaScenarioWidgetProvider() {
    override val title = R.string.widget_scenario_documents
    internal override val actions = listOf(
        ScenarioAction.FILES,
        ScenarioAction.ASK,
        ScenarioAction.CIRCLE,
        ScenarioAction.PERMISSIONS
    )
}
