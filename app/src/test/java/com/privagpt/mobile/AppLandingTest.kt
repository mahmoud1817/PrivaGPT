package com.privagpt.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLandingTest {
    @Test fun plainLaunchAndInvalidIdsLandOnDashboard() {
        assertEquals(PRIVA_DASHBOARD_TAB, initialPrivaTab(-1))
        assertEquals(PRIVA_DASHBOARD_TAB, initialPrivaTab(99))
        assertFalse(isPrivaTabRequest(99))
    }

    @Test fun oldWidgetAndSavedToolsLinksOpenAssistantWithoutReusingTheIdForSettings() {
        for (id in listOf(0, 1, 2, 4)) assertEquals(id, initialPrivaTab(id))
        assertTrue(isPrivaTabRequest(3))
        assertEquals(PRIVA_ASSISTANT_TAB, initialPrivaTab(3))
        assertEquals(PRIVA_SETTINGS_TAB, initialPrivaTab(PRIVA_SETTINGS_TAB))
    }

    @Test fun homeIsFirstAndAssistantIsCenteredWithSettingsLast() {
        assertEquals(listOf(4, 0, 1, 2, 7), PRIVA_TAB_ORDER)
    }
}
