package com.privagpt.mobile.features.appinspector

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppInspectorEngineTest {

    @Test
    fun `scores strictly on granted permissions and reserves red high band for risky granted combos`() {
        // Everyday chat/camera app with Camera + Mic + foreground Location granted must NOT be red HIGH
        val everydayApp = AppInspectorEngine.scorePermissions(
            packageName = "com.example.chat",
            appLabel = "Chat App",
            isSystemApp = false,
            requestedPermissions = listOf(
                "android.permission.CAMERA",
                "android.permission.RECORD_AUDIO",
                "android.permission.ACCESS_FINE_LOCATION"
            ),
            grantedPermissions = listOf(
                "android.permission.CAMERA",
                "android.permission.RECORD_AUDIO",
                "android.permission.ACCESS_FINE_LOCATION"
            )
        )
        assertEquals(RiskBand.MEDIUM, everydayApp.riskBand)
        assertEquals(34, everydayApp.riskScore)
        assertTrue(PrivacyCapTag.MIC in everydayApp.grantedTags)
        assertTrue(PrivacyCapTag.CAMERA in everydayApp.grantedTags)

        // Requested dangerous permissions that were DENIED must NOT raise score or trigger red
        val deniedDangerous = AppInspectorEngine.scorePermissions(
            packageName = "com.example.denied",
            appLabel = "Denied Tracker",
            isSystemApp = false,
            requestedPermissions = listOf(
                "android.permission.READ_SMS",
                "android.permission.READ_CALL_LOG",
                "android.permission.REQUEST_INSTALL_PACKAGES",
                "android.permission.SYSTEM_ALERT_WINDOW"
            ),
            grantedPermissions = emptyList()
        )
        assertEquals(RiskBand.LOW, deniedDangerous.riskBand)
        assertEquals(0, deniedDangerous.riskScore)
        assertTrue(deniedDangerous.grantedTags.isEmpty())
        assertEquals(4, deniedDangerous.deniedTags.size)

        // Genuinely risky GRANTED combination (SMS + Call Log + Installer = 78 >= 70) triggers HIGH
        val highRisk = AppInspectorEngine.scorePermissions(
            packageName = "com.example.spyware",
            appLabel = "Spyware",
            isSystemApp = false,
            requestedPermissions = listOf(
                "android.permission.READ_SMS",
                "android.permission.READ_CALL_LOG",
                "android.permission.REQUEST_INSTALL_PACKAGES",
                "android.permission.RECORD_AUDIO"
            ),
            grantedPermissions = listOf(
                "android.permission.READ_SMS",
                "android.permission.READ_CALL_LOG",
                "android.permission.REQUEST_INSTALL_PACKAGES",
                "android.permission.RECORD_AUDIO"
            )
        )
        assertEquals(RiskBand.HIGH, highRisk.riskBand)
        assertTrue(highRisk.riskScore >= 70)

        val safeSys = AppInspectorEngine.scorePermissions(
            packageName = "com.android.calc",
            appLabel = "Calculator",
            isSystemApp = true,
            requestedPermissions = listOf("android.permission.VIBRATE"),
            grantedPermissions = listOf("android.permission.VIBRATE")
        )
        assertEquals(RiskBand.LOW, safeSys.riskBand)
        assertEquals(0, safeSys.riskScore)

        val filtered = AppInspectorEngine.filterApps(
            apps = listOf(safeSys, everydayApp, deniedDangerous, highRisk),
            query = "",
            requiredTag = PrivacyCapTag.MIC,
            highRiskOnly = true,
            includeSystem = false
        )
        assertEquals(1, filtered.size)
        assertEquals("com.example.spyware", filtered.first().packageName)
    }
}
