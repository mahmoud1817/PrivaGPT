package com.privagpt.mobile.features.appinspector

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppInspectorEngineTest {

    @Test
    fun `scores high sensitivity permissions and filters cleanly`() {
        val highRisk = AppInspectorEngine.scorePermissions(
            packageName = "com.example.tracker",
            appLabel = "Ad Tracker",
            isSystemApp = false,
            requestedPermissions = listOf(
                "android.permission.CAMERA",
                "android.permission.RECORD_AUDIO",
                "android.permission.ACCESS_FINE_LOCATION"
            )
        )
        assertEquals(RiskBand.HIGH, highRisk.riskBand)
        assertEquals(60, highRisk.riskScore)
        assertTrue(PrivacyCapTag.MIC in highRisk.tags)
        assertTrue(PrivacyCapTag.CAMERA in highRisk.tags)

        val safeSys = AppInspectorEngine.scorePermissions(
            packageName = "com.android.calc",
            appLabel = "Calculator",
            isSystemApp = true,
            requestedPermissions = listOf("android.permission.VIBRATE")
        )
        assertEquals(RiskBand.LOW, safeSys.riskBand)
        assertEquals(0, safeSys.riskScore)

        val filtered = AppInspectorEngine.filterApps(
            apps = listOf(safeSys, highRisk),
            query = "",
            requiredTag = PrivacyCapTag.MIC,
            highRiskOnly = true,
            includeSystem = false
        )
        assertEquals(1, filtered.size)
        assertEquals("com.example.tracker", filtered.first().packageName)
    }
}
