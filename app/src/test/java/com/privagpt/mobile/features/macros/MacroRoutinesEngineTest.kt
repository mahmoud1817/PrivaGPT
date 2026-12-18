package com.privagpt.mobile.features.macros

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MacroRoutinesEngineTest {

    @Test
    fun `presets exist and custom routines roundtrip cleanly through JSON`() {
        assertTrue(MacroRoutinesEngine.BUILT_IN_PRESETS.size >= 5)
        val custom = MacroRoutinesEngine.buildCustomRoutine(
            id = "c1",
            title = "Night Mode",
            includeRamBoost = true,
            includeClearClip = true,
            targetToolId = "focus_pomodoro",
            ttsNote = "Ready"
        )
        assertEquals(4, custom.steps.size)
        val decoded = MacroRoutinesEngine.decodeList(MacroRoutinesEngine.encodeList(listOf(custom)))
        assertEquals(1, decoded.size)
        assertEquals("Night Mode", decoded.first().titleAr)
        assertEquals(MacroStepKind.CLEAR_CLIPBOARD, decoded.first().steps.first().kind)
    }
}
