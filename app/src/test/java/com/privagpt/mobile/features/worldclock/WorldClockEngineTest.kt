package com.privagpt.mobile.features.worldclock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WorldClockEngineTest {

    @Test
    fun `evaluates timezone overlap and classifies work vs sleep hours`() {
        assertEquals(HourSuitability.WORK_HOURS, WorldClockEngine.classifyHour(14))
        assertEquals(HourSuitability.SLEEP_HOURS, WorldClockEngine.classifyHour(3))

        val tracked = listOf(
            WorldClockEngine.CITIES.first { it.id == "cairo" },
            WorldClockEngine.CITIES.first { it.id == "london" },
            WorldClockEngine.CITIES.first { it.id == "nyc" }
        )
        val slots = WorldClockEngine.evaluateMeetingAtBaseHour(
            baseZoneId = "Africa/Cairo",
            baseHour = 16,
            trackedCities = tracked,
            baseDate = LocalDate.of(2026, 11, 27)
        )
        assertEquals(3, slots.size)
        assertEquals(16, slots[0].localHour)
        assertTrue(WorldClockEngine.suggestBestMeetingHours("Africa/Cairo", tracked, LocalDate.of(2026, 11, 27)).size == 3)
    }
}
