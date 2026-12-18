package com.privagpt.mobile.features.assistanttrigger

import com.privagpt.mobile.core.perception.ScreenNode
import com.privagpt.mobile.core.perception.ScreenSnapshot
import com.privagpt.mobile.core.perception.ScreenSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveVoiceSessionPolicyTest {
    @Test fun screenModeIsExplicitAndSingleUseDoesNotPersist() {
        assertEquals(LiveVoiceScreenMode.OFF, LiveVoiceScreenMode.NEXT_TURN.afterSpeech())
        assertEquals(LiveVoiceScreenMode.OFF, LiveVoiceScreenMode.OFF.afterSpeech())
        assertEquals(LiveVoiceScreenMode.SESSION, LiveVoiceScreenMode.SESSION.afterSpeech())
    }

    @Test fun onlyTransientRecognitionFaultsAreRetriedAndBackOff() {
        assertEquals(420L, LiveVoiceSessionPolicy.restartDelayMs(true, false, 0))
        assertEquals(800L, LiveVoiceSessionPolicy.restartDelayMs(false, true, 1))
        assertEquals(2400L, LiveVoiceSessionPolicy.restartDelayMs(false, true, 3))
        assertNull(LiveVoiceSessionPolicy.restartDelayMs(false, true, 4))
        assertNull(LiveVoiceSessionPolicy.restartDelayMs(false, false, 1))
    }

    @Test fun screenTextRejectsSensitiveWindowsAndDoesNotKeepCoordinatesOrInput() {
        val snap = ScreenSnapshot(
            pkg = "mock.app", title = "not transmitted", ts = 0, extractionMs = 0,
            source = ScreenSource.DEMO_SIMULATION, screenshotPath = "not transmitted",
            nodes = listOf(
                ScreenNode(text = "private editor", editable = true, center = listOf(1, 2)),
                ScreenNode(text = "sensitive", isPassword = true, center = listOf(1, 2)),
                ScreenNode(text = "safe label", center = listOf(1, 2)),
                ScreenNode(text = "safe label", center = listOf(1, 2))
            ) + (1..10).map { ScreenNode(text = "label $it", center = listOf(1, 2)) }
        )
        assertNull(LiveVoiceSessionPolicy.localText(snap.copy(redactedCount = 1), "owner"))
        assertNull(LiveVoiceSessionPolicy.localText(snap.copy(blockedApp = true), "owner"))
        assertNull(LiveVoiceSessionPolicy.localText(snap, "mock.app"))
        val capped = LiveVoiceSessionPolicy.localText(snap, "owner")!!
        assertEquals(8, capped.nodes.size)
        assertEquals(ScreenNode(text = "safe label", center = emptyList()), capped.nodes.first())
        assertEquals("", capped.title)
        assertNull(capped.screenshotPath)
    }
}
