package com.privagpt.mobile.features.assistanttrigger

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceAssistantEntryPolicyTest {
    @Test
    fun oneQuestionDoesNotRequireAnOverlayOrNotifications() {
        assertEquals(VoiceEntryAction.ASK,
            VoiceAssistantEntryPolicy.action(VoiceEntryMode.ONE_QUESTION, false, true, false, false))
    }

    @Test
    fun neitherModeStartsWithoutMicrophoneAccess() {
        VoiceEntryMode.entries.forEach {
            assertEquals(VoiceEntryAction.MICROPHONE,
                VoiceAssistantEntryPolicy.action(it, false, false, true, true))
        }
    }

    @Test
    fun aFloatingSessionRequiresOverlayAndAnAvailableStopNotification() {
        assertEquals(VoiceEntryAction.OVERLAY,
            VoiceAssistantEntryPolicy.action(VoiceEntryMode.FLOATING, false, true, false, true))
        assertEquals(VoiceEntryAction.NOTIFICATIONS,
            VoiceAssistantEntryPolicy.action(VoiceEntryMode.FLOATING, false, true, true, false))
        assertEquals(VoiceEntryAction.START,
            VoiceAssistantEntryPolicy.action(VoiceEntryMode.FLOATING, false, true, true, true))
    }

    @Test
    fun stoppingAnActiveSessionNeverDependsOnPermissions() {
        VoiceEntryMode.entries.forEach {
            assertEquals(VoiceEntryAction.STOP,
                VoiceAssistantEntryPolicy.action(it, true, false, false, false))
        }
    }
}
