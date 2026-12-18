package com.privagpt.mobile.ui.screens

import org.junit.Assert.*
import org.junit.Test

class FirstRunAndSettingsTest {
    @Test fun cleanInstallShowsSetupButCompletedInstallDoesNot() {
        assertTrue(FirstRunPolicy.shouldShow(false, 1000L, 1000L))
        assertFalse(FirstRunPolicy.shouldShow(true, 1000L, 1000L))
    }

    @Test fun updatesAndInvalidPackageTimestampsDoNotGateTheApp() {
        assertFalse(FirstRunPolicy.shouldShow(false, 1000L, 2000L))
        assertFalse(FirstRunPolicy.shouldShow(false, 0L, 0L))
        assertFalse(FirstRunPolicy.shouldShow(false, 2000L, 1000L))
    }

    @Test fun retainedGearRequestsFindTheActualSettingsPage() {
        val expected = listOf(SettingsPage.ENGINE, SettingsPage.PERMISSIONS, SettingsPage.SHORTCUTS,
            SettingsPage.KEYBOARD, SettingsPage.NOTIFICATIONS)
        assertEquals(expected, AssistantSetupSection.entries.map { SettingsPage.fromSetupRequest(it.name) })
        assertEquals(SettingsPage.INDEX, SettingsPage.fromSetupRequest("Unrecognized"))
    }

    @Test fun engineSectionsLinkToDistinctControlsWithoutChangingRouting() {
        val actual = SettingsPage.entries.mapNotNull { it.enginePanel() }.toSet()
        assertEquals(EngineSettingsPanel.entries.toSet() - EngineSettingsPanel.ALL, actual)
        actual.forEach { panel -> assertTrue(EngineSettingsPanel.ALL.includes(panel)); assertTrue(panel.includes(panel)) }
        assertFalse(EngineSettingsPanel.LOCAL.includes(EngineSettingsPanel.PROVIDER))
    }
}
