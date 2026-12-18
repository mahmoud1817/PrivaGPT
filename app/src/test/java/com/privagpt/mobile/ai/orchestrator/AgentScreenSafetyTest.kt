package com.privagpt.mobile.ai.orchestrator

import com.privagpt.mobile.core.perception.ScreenNode
import com.privagpt.mobile.core.perception.ScreenSnapshot
import com.privagpt.mobile.core.perception.ScreenSource
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AgentScreenSafetyTest {
    private val now = 100_000L
    private val valid = ScreenSnapshot(
        pkg = "org.example.fixture", ts = now - 100, extractionMs = 1, source = ScreenSource.ASSIST_STRUCTURE,
        nodes = listOf(ScreenNode(center = listOf(1, 2), text = "Synthetic selection")), verifiedWindows = true
    )

    @Test fun onlyCurrentVerifiedAccessibilityIsAccepted() {
        assertNotNull(AgentScreenSafety.fresh(valid, now, emptySet()))
        assertNull(AgentScreenSafety.fresh(null, now, emptySet()))
        assertNull(AgentScreenSafety.fresh(valid.copy(verifiedWindows = false), now, emptySet()))
        assertNull(AgentScreenSafety.fresh(valid.copy(ts = now - 20_001), now, emptySet()))
        assertNull(AgentScreenSafety.fresh(valid.copy(ts = now + 1), now, emptySet()))
        assertNull(AgentScreenSafety.fresh(valid.copy(source = ScreenSource.SHIZUKU_UI_DUMP), now, emptySet()))
    }

    @Test fun unknownBlockedAndEmptyWindowsDoNotReachTheAgent() {
        assertNull(AgentScreenSafety.fresh(valid.copy(pkg = "unknown"), now, emptySet()))
        assertNull(AgentScreenSafety.fresh(valid.copy(blockedApp = true), now, emptySet()))
        assertNull(AgentScreenSafety.fresh(valid.copy(nodes = emptyList()), now, emptySet()))
        assertNull(AgentScreenSafety.fresh(valid, now, setOf(valid.pkg)))
    }
}
