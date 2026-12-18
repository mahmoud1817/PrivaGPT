package com.privagpt.mobile.features.habits

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HabitTrackerEngineTest {

    @Test
    fun `computes consecutive active streak best streak and 7-day history accurately`() {
        val today = 20_000L
        var h = HabitEntry("h1", "Reading", "📚", listOf(19_990L, 19_991L, 19_992L, 19_993L, 19_998L, 19_999L))
        val sBeforeToday = HabitTrackerEngine.computeStats(h, today)
        assertEquals(2, sBeforeToday.currentStreak)
        assertEquals(4, sBeforeToday.bestStreak)
        assertFalse(sBeforeToday.checkedToday)

        h = HabitTrackerEngine.toggleDay(h, today)
        val sAfterToday = HabitTrackerEngine.computeStats(h, today)
        assertEquals(3, sAfterToday.currentStreak)
        assertTrue(sAfterToday.checkedToday)
        assertEquals(7, HabitTrackerEngine.last7DaysHistory(h, today).size)
        assertEquals(100, HabitTrackerEngine.todayCompletionPercent(listOf(h), today))
    }
}
