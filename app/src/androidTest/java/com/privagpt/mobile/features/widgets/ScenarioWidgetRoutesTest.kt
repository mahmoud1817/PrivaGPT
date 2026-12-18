package com.privagpt.mobile.features.widgets

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.privagpt.mobile.MainActivity
import com.privagpt.mobile.features.assistanttrigger.AssistantPopupActivity
import com.privagpt.mobile.features.superhub.SuperToolActivity
import com.privagpt.mobile.features.superhub.SuperToolId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScenarioWidgetRoutesTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun toolsOpenDirectlyAndDoNotDispatchServices() {
        val cases = mapOf(
            ScenarioAction.MEMO to SuperToolId.VOICE_MEMO,
            ScenarioAction.READER to SuperToolId.AUDIO_READER,
            ScenarioAction.FOCUS to SuperToolId.FOCUS_POMODORO,
            ScenarioAction.CARDS to SuperToolId.STUDY_FLASHCARDS,
            ScenarioAction.TASKS to SuperToolId.TASKS_PLANNER,
            ScenarioAction.HABITS to SuperToolId.HABIT_TRACKER,
            ScenarioAction.PDF to SuperToolId.PDF_TOOLKIT,
            ScenarioAction.QR to SuperToolId.QR_STUDIO,
            ScenarioAction.TEXT to SuperToolId.DOC_DIFF_CLEANER
        )
        cases.forEach { (action, tool) ->
            val intent = action.intent(context)
            assertEquals(SuperToolActivity::class.java.name, intent.component?.className)
            assertEquals(tool.id, intent.getStringExtra(SuperToolActivity.EXTRA_OPEN_TOOL_ID))
            assertFalse(intent.hasExtra(SuperToolActivity.EXTRA_DISPATCH_SHORTCUT))
            assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        }
        assertNotEquals(ScenarioAction.PDF.pendingIntent(context), ScenarioAction.QR.pendingIntent(context))
    }

    @Test fun filesChatAndVoiceOpenExpectedScreenWithoutAutoMic() {
        assertEquals(MainActivity::class.java.name, ScenarioAction.ASK.intent(context).component?.className)
        assertEquals(0, ScenarioAction.ASK.intent(context).getIntExtra(MainActivity.EXTRA_OPEN_TAB, -1))
        assertEquals(2, ScenarioAction.FILES.intent(context).getIntExtra(MainActivity.EXTRA_OPEN_TAB, -1))
        val voice = ScenarioAction.VOICE.intent(context)
        assertEquals(AssistantPopupActivity::class.java.name, voice.component?.className)
        assertEquals(Intent.ACTION_ASSIST, voice.action)
        assertFalse(voice.getBooleanExtra(AssistantPopupActivity.EXTRA_AUTO_START_VOICE, false))
        assertFalse(voice.getBooleanExtra(AssistantPopupActivity.EXTRA_ATTACH_SCREEN, false))
    }
}
