package com.privagpt.mobile.features.habits

import androidx.annotation.Keep
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

@Keep
@Serializable
data class HabitEntry(
    val id: String,
    val title: String,
    val emoji: String = "🔥",
    val checkedEpochDays: List<Long> = emptyList()
)

data class HabitStats(
    val currentStreak: Int,
    val bestStreak: Int,
    val checkedToday: Boolean,
    val totalDays: Int
)

/**
 * Pure Kotlin epoch-day habit tracker engine computing live streaks, best streaks,
 * and 7-day compliance matrices with zero Android dependencies.
 */
object HabitTrackerEngine {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val DEFAULT_HABITS = listOf(
        HabitEntry("h_water", "شرب 2 لتر ماء", "💧"),
        HabitEntry("h_study", "مذاكرة / قراءة 30 دقيقة", "📚"),
        HabitEntry("h_sport", "مشي أو تمرين يومي", "🏃")
    )

    fun toggleDay(habit: HabitEntry, epochDay: Long): HabitEntry {
        val next = if (epochDay in habit.checkedEpochDays) {
            habit.checkedEpochDays.filterNot { it == epochDay }
        } else {
            (habit.checkedEpochDays + epochDay).distinct().sorted()
        }
        return habit.copy(checkedEpochDays = next)
    }

    fun computeStats(habit: HabitEntry, todayEpochDay: Long): HabitStats {
        val sorted = habit.checkedEpochDays.distinct().sorted()
        val set = sorted.toHashSet()
        val checkedToday = todayEpochDay in set

        // Active streak stays alive through yesterday even before user checks off today
        var cursor = if (checkedToday) todayEpochDay else todayEpochDay - 1L
        var current = 0
        while (cursor in set) {
            current++
            cursor--
        }

        var best = 0
        var run = 0
        var prev: Long? = null
        for (d in sorted) {
            run = if (prev != null && d == prev + 1L) run + 1 else 1
            if (run > best) best = run
            prev = d
        }

        return HabitStats(
            currentStreak = current,
            bestStreak = best,
            checkedToday = checkedToday,
            totalDays = sorted.size
        )
    }

    fun last7DaysHistory(habit: HabitEntry, todayEpochDay: Long): List<Pair<Long, Boolean>> {
        val set = habit.checkedEpochDays.toHashSet()
        return (6L downTo 0L).map { offset ->
            val day = todayEpochDay - offset
            day to (day in set)
        }
    }

    fun todayCompletionPercent(habits: List<HabitEntry>, todayEpochDay: Long): Int {
        if (habits.isEmpty()) return 0
        val done = habits.count { todayEpochDay in it.checkedEpochDays }
        return ((done * 100.0) / habits.size).roundToInt()
    }

    fun encodeList(habits: List<HabitEntry>): String = json.encodeToString(habits)

    fun decodeList(raw: String?): List<HabitEntry> {
        if (raw.isNullOrBlank()) return DEFAULT_HABITS
        return runCatching { json.decodeFromString<List<HabitEntry>>(raw) }.getOrDefault(DEFAULT_HABITS)
    }
}
