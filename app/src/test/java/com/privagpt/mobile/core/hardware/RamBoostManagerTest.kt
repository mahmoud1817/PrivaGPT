package com.privagpt.mobile.core.hardware

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RamBoostManagerTest {

    @Test
    fun `safe bloat preset keeps messaging and core protected while freezing social and carrier apps`() {
        val installed = listOf(
            "com.privagpt.mobile",
            "moe.shizuku.privileged.api",
            "com.google.android.inputmethod.latin",
            "com.hihonor.android.launcher",
            "com.whatsapp",
            "org.thunderdog.challegram",
            "com.google.android.gm",
            "com.arabiait.belal",
            "com.facebook.katana",
            "com.emeint.android.myservices",
            "com.dts.freefireth",
            "com.invalid;rm -rf /"
        )
        val dynamicProtected = setOf(
            "com.google.android.inputmethod.latin",
            "com.hihonor.android.launcher",
            "com.android.phone"
        )

        val targets = RamBoostManager.selectFreezeTargets(
            installedThirdParty = installed,
            protectedPackages = dynamicProtected,
            preset = FreezePreset.SAFE_BLOAT
        )

        assertEquals(
            listOf("com.dts.freefireth", "com.emeint.android.myservices", "com.facebook.katana"),
            targets
        )
        assertFalse(targets.contains("com.privagpt.mobile"))
        assertFalse(targets.contains("moe.shizuku.privileged.api"))
        assertFalse(targets.contains("com.whatsapp"))
    }

    @Test
    fun `extreme AI preset freezes messaging too while never touching keyboard launcher or shizuku`() {
        val installed = listOf(
            "com.privagpt.mobile",
            "moe.shizuku.privileged.api",
            "com.google.android.inputmethod.latin",
            "com.whatsapp",
            "com.facebook.katana",
            "com.emeint.android.myservices"
        )
        val targets = RamBoostManager.selectFreezeTargets(
            installedThirdParty = installed,
            protectedPackages = setOf("com.custom.launcher"),
            preset = FreezePreset.EXTREME_AI
        )

        assertEquals(
            listOf("com.emeint.android.myservices", "com.facebook.katana", "com.whatsapp"),
            targets
        )
    }

    @Test
    fun `parses running secondary users including PrivateSpace and ignores primary user 0`() {
        val output = """
            Users:
            	UserInfo{0:Owner:4c13} running
            	UserInfo{10:PrivateSpace:2000410} running
            	UserInfo{100:Parallel Space:20000410}
        """.trimIndent()

        val secondary = RamBoostManager.parseSecondaryRunningUsers(output)
        assertEquals(1, secondary.size)
        assertEquals(10, secondary[0].userId)
        assertEquals("PrivateSpace", secondary[0].name)
        assertTrue(secondary[0].isPrivateSpace)
    }

    @Test
    fun `parses suspend and unsuspend stdout lines and roundtrips JSON state`() {
        val suspOut = """
            Package com.facebook.katana new suspended state: true
            Package com.emeint.android.myservices new suspended state: true
        """.trimIndent()
        assertEquals(
            setOf("com.facebook.katana", "com.emeint.android.myservices"),
            RamBoostManager.parseSuspendedPackages(suspOut)
        )

        val unsuspOut = "Package com.facebook.katana new suspended state: false\n"
        assertEquals(
            setOf("com.facebook.katana"),
            RamBoostManager.parseUnsuspendedPackages(unsuspOut)
        )

        val records = listOf(
            FrozenAppRecord(
                packageName = "com.emeint.android.myservices",
                appLabel = "Ana Vodafone",
                suspended = true,
                restrictedBg = true,
                forceStopped = true,
                frozenAtMs = 123456789L
            )
        )
        val json = RamBoostManager.encodeFrozenRecords(records)
        val decoded = RamBoostManager.decodeFrozenRecords(json)
        assertEquals(records, decoded)
    }
}
