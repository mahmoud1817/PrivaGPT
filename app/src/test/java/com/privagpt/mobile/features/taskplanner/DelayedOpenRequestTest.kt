package com.privagpt.mobile.features.taskplanner

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DelayedOpenRequestTest {
    @Test
    fun parsesEnglishAndArabicDelays() {
        assertEquals(DelayedOpenRequest("Telegram", 120_000), DelayedOpenRequest.parse("Open Telegram after 2 minutes."))
        assertEquals(DelayedOpenRequest("Telegram", 120_000), DelayedOpenRequest.parse("open Telegram app\n after 2 minutes"))
        assertEquals(DelayedOpenRequest("تيليجرام", 120_000), DelayedOpenRequest.parse("افتح تيليجرام بعد دقيقتين"))
        assertEquals(DelayedOpenRequest("تيليجرام", 600_000), DelayedOpenRequest.parse("افتح تطبيق تيليجرام بعد ١٠ دقائق"))
        assertEquals(DelayedOpenRequest("التليجرام", 300_000), DelayedOpenRequest.parse("بعد خمس دقايق افتح التليجرام"))
        assertEquals(DelayedOpenRequest("الجيمناي", 300_000), DelayedOpenRequest.parse("بعد ٥ دقايق افتح الجيمناي"))
        assertEquals(DelayedOpenRequest("Telegram", 300_000), DelayedOpenRequest.parse("after 5 minutes open Telegram"))
        assertEquals(DelayedOpenRequest("Telegram", 300_000), DelayedOpenRequest.parse("after 5 minutes, open Telegram"))
        assertEquals(DelayedOpenRequest("Clock", 3_600_000), DelayedOpenRequest.parse("please launch Clock in an hour"))
    }

    @Test
    fun compoundAndUnsupportedCommandsDoNotBecomeReminders() {
        for (prompt in listOf("open Telegram and send hi after 2 minutes", "افتح تيليجرام وابعت رسالة بعد دقيقتين",
            "open Telegram after 2 hours then send hi", "open Telegram after 99999 hours", "open Telegram after 0 seconds",
            "بعد خمس دقايق افتح تيليجرام وابعت رسالة", "after 5 minutes open Telegram and send hello")) {
            assertNull(prompt, DelayedOpenRequest.parse(prompt))
            assertTrue(prompt, DelayedOpenRequest.looksLikeDelayedOpen(prompt))
        }
        assertNull(DelayedOpenRequest.parse("open Telegram"))
        assertFalse(DelayedOpenRequest.looksLikeDelayedOpen("open Telegram"))
    }

    @Test
    fun delayedOpenReminderCarriesKeepAnnotationAndRoundTripsJson() {
        val cls = DelayedOpenReminder::class.java
        val runtimePresent = cls.isAnnotationPresent(androidx.annotation.Keep::class.java)
        val classBytes = cls.classLoader
            ?.getResourceAsStream(cls.name.replace('.', '/') + ".class")
            ?.use { it.readBytes() }
            ?.toString(Charsets.ISO_8859_1)
            .orEmpty()
        assertTrue(
            "DelayedOpenReminder must carry @androidx.annotation.Keep for R8 preservation",
            runtimePresent || classBytes.contains("Landroidx/annotation/Keep;")
        )

        val reminder = DelayedOpenReminder(
            id = "rem-1",
            packageName = "org.telegram.messenger",
            label = "Telegram",
            dueAtMs = 1_750_000_000_000L,
            status = "SCHEDULED",
            exact = true
        )
        val json = Json { ignoreUnknownKeys = true }
        val encoded = json.encodeToString(reminder)
        val decoded = json.decodeFromString<DelayedOpenReminder>(encoded)
        assertEquals(reminder, decoded)
    }
}
