package com.privagpt.mobile.features.assistanttrigger

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AssistantVoiceTurnTest {
    @Test fun earlyFinalWaitsForReleaseAndSubmitsOnlyOnce() {
        val turn = AssistantVoiceTurn()
        turn.beginHold(keepListeningTurn = false)
        assertNull(turn.onFinal("early transcript"))
        assertEquals("early transcript", turn.release(keepListening = false))
        assertNull(turn.onFinal("duplicate"))
        assertNull(turn.onFinishTimeout("partial"))
    }

    @Test fun normalReleasePrefersRecognizerFinalOverOlderPartial() {
        val turn = AssistantVoiceTurn()
        turn.beginHold(keepListeningTurn = false)
        assertNull(turn.release(keepListening = false))
        assertEquals("finished words", turn.onFinal(" finished words "))
        assertNull(turn.onFinishTimeout("older partial"))
    }

    @Test fun finalizationTimeoutRecoversPartialButCancelNeverSends() {
        val turn = AssistantVoiceTurn()
        turn.beginHold(keepListeningTurn = false)
        assertNull(turn.release(keepListening = false))
        assertEquals("usable partial", turn.onFinishTimeout(" usable partial "))
        assertNull(turn.onFinal("late final"))
        turn.beginHold(keepListeningTurn = false)
        assertNull(turn.onFinal("discarded speech"))
        turn.cancel()
        assertNull(turn.release(keepListening = false))
        assertNull(turn.onFinishTimeout("discarded partial"))
    }

    @Test fun shortTapKeepsRecognizerLiveUntilFinal() {
        val turn = AssistantVoiceTurn()
        turn.beginHold(keepListeningTurn = false)
        assertNull(turn.release(keepListening = true))
        assertNull(turn.onFinishTimeout("not waiting for final"))
        assertEquals("voice request", turn.onFinal("voice request"))
    }
}
