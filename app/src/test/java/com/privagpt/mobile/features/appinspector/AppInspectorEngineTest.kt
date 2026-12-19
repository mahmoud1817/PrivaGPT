package com.privagpt.mobile.features.appinspector

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppInspectorEngineTest {

    @Test
    fun `lists only actually granted permissions neutrally and filters by capability`() {
        val chatApp = AppInspectorEngine.inspectPermissions(
            packageName = "com.example.chat",
            appLabel = "Chat App",
            isSystemApp = false,
            requestedPermissions = listOf(
                "android.permission.CAMERA",
                "android.permission.RECORD_AUDIO",
                "android.permission.ACCESS_FINE_LOCATION",
                "android.permission.READ_CONTACTS"
            ),
            grantedPermissions = listOf(
                "android.permission.CAMERA",
                "android.permission.RECORD_AUDIO",
                "android.permission.ACCESS_FINE_LOCATION"
            )
        )
        assertEquals(3, chatApp.grantedTags.size)
        assertEquals(3, chatApp.totalGrantedPermissions)
        assertTrue(PrivacyCapTag.CAMERA in chatApp.grantedTags)
        assertTrue(PrivacyCapTag.MIC in chatApp.grantedTags)
        assertTrue(PrivacyCapTag.LOCATION in chatApp.grantedTags)
        assertTrue(PrivacyCapTag.CONTACTS !in chatApp.grantedTags)
        assertEquals("3 صلاحيات ممنوحة", AppInspectorEngine.formatGrantedCountLabel(chatApp.grantedTags.size, isAr = true))

        // Denied requested permissions must NEVER appear in grantedTags
        val deniedApp = AppInspectorEngine.inspectPermissions(
            packageName = "com.example.denied",
            appLabel = "Denied App",
            isSystemApp = false,
            requestedPermissions = listOf(
                "android.permission.READ_SMS",
                "android.permission.READ_CALL_LOG",
                "android.permission.CAMERA",
                "android.permission.READ_MEDIA_IMAGES"
            ),
            grantedPermissions = emptyList()
        )
        assertTrue(deniedApp.grantedTags.isEmpty())
        assertEquals(0, deniedApp.totalGrantedPermissions)
        assertEquals("لا توجد صلاحيات ممنوحة", AppInspectorEngine.formatGrantedCountLabel(0, isAr = true))

        val galleryApp = AppInspectorEngine.inspectPermissions(
            packageName = "com.example.gallery",
            appLabel = "Gallery",
            isSystemApp = false,
            requestedPermissions = listOf("android.permission.READ_MEDIA_IMAGES"),
            grantedPermissions = listOf("android.permission.READ_MEDIA_IMAGES")
        )
        assertEquals(listOf(PrivacyCapTag.FILES), galleryApp.grantedTags)

        val sysCalc = AppInspectorEngine.inspectPermissions(
            packageName = "com.android.calc",
            appLabel = "Calculator",
            isSystemApp = true,
            requestedPermissions = listOf("android.permission.VIBRATE"),
            grantedPermissions = listOf("android.permission.VIBRATE")
        )
        assertTrue(sysCalc.grantedTags.isEmpty())

        val micApps = AppInspectorEngine.filterApps(
            apps = listOf(sysCalc, chatApp, deniedApp, galleryApp),
            query = "",
            requiredTag = PrivacyCapTag.MIC,
            onlyWithGrantedCapabilities = false,
            includeSystem = false
        )
        assertEquals(1, micApps.size)
        assertEquals("com.example.chat", micApps.first().packageName)

        val filesApps = AppInspectorEngine.filterApps(
            apps = listOf(sysCalc, chatApp, deniedApp, galleryApp),
            query = "",
            requiredTag = PrivacyCapTag.FILES,
            onlyWithGrantedCapabilities = false,
            includeSystem = false
        )
        assertEquals(1, filesApps.size)
        assertEquals("com.example.gallery", filesApps.first().packageName)

        val grantedOnly = AppInspectorEngine.filterApps(
            apps = listOf(sysCalc, chatApp, deniedApp, galleryApp),
            query = "",
            requiredTag = null,
            onlyWithGrantedCapabilities = true,
            includeSystem = false
        )
        assertEquals(listOf("com.example.chat", "com.example.gallery"), grantedOnly.map { it.packageName })
    }
}
