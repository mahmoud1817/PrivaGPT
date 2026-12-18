package com.privagpt.mobile.features.worldclock

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

data class WorldCitySpec(val id: String, val labelAr: String, val zoneId: String, val labelEn: String = labelAr)

enum class HourSuitability(val labelAr: String, val labelEn: String, val emoji: String, val score: Int) {
    WORK_HOURS("ساعات عمل مثالية", "Ideal work hours", "🟢", 3),
    FLEX_HOURS("صباحي/مسائي مقبول", "Flexible hours", "🟡", 1),
    SLEEP_HOURS("وقت نوم / متأخر", "Sleep / late hours", "🔴", 0)
}

data class CityMeetingSlot(
    val city: WorldCitySpec,
    val localTimeText: String,
    val dayOffsetLabel: String,
    val localHour: Int,
    val suitability: HourSuitability,
    val dayOffsetLabelEn: String = dayOffsetLabel
)

/**
 * Pure Kotlin global timezone comparator & Meeting Overlap Planner built on `java.time`.
 */
object WorldClockEngine {

    val CITIES = listOf(
        WorldCitySpec("cairo", "القاهرة", "Africa/Cairo", "Cairo"),
        WorldCitySpec("riyadh", "الرياض", "Asia/Riyadh", "Riyadh"),
        WorldCitySpec("dubai", "دبي", "Asia/Dubai", "Dubai"),
        WorldCitySpec("kuwait", "الكويت", "Asia/Kuwait", "Kuwait"),
        WorldCitySpec("istanbul", "إسطنبول", "Europe/Istanbul", "Istanbul"),
        WorldCitySpec("london", "لندن", "Europe/London", "London"),
        WorldCitySpec("paris", "باريس", "Europe/Paris", "Paris"),
        WorldCitySpec("nyc", "نيويورك", "America/New_York", "New York"),
        WorldCitySpec("la", "لوس أنجلوس", "America/Los_Angeles", "Los Angeles"),
        WorldCitySpec("tokyo", "طوكيو", "Asia/Tokyo", "Tokyo"),
        WorldCitySpec("sg", "سنغافورة", "Asia/Singapore", "Singapore")
    )

    private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm")

    fun classifyHour(hour24: Int): HourSuitability = when (hour24) {
        in 9..17 -> HourSuitability.WORK_HOURS
        in 7..8, in 18..21 -> HourSuitability.FLEX_HOURS
        else -> HourSuitability.SLEEP_HOURS
    }

    fun evaluateMeetingAtBaseHour(
        baseZoneId: String,
        baseHour: Int,
        trackedCities: List<WorldCitySpec>,
        baseDate: LocalDate = LocalDate.now()
    ): List<CityMeetingSlot> {
        val baseZone = ZoneId.of(baseZoneId)
        val baseZdt = ZonedDateTime.of(baseDate, LocalTime.of(baseHour.coerceIn(0, 23), 0), baseZone)
        val instant = baseZdt.toInstant()

        return trackedCities.map { city ->
            val targetZdt = instant.atZone(ZoneId.of(city.zoneId))
            val dayDiff = targetZdt.toLocalDate().toEpochDay() - baseDate.toEpochDay()
            val dayLabel = when {
                dayDiff > 0L -> "+$dayDiff يوم"
                dayDiff < 0L -> "$dayDiff يوم"
                else -> "نفس اليوم"
            }
            val dayLabelEn = when {
                dayDiff > 0L -> "+$dayDiff d"
                dayDiff < 0L -> "$dayDiff d"
                else -> "Same day"
            }
            val hr = targetZdt.hour
            CityMeetingSlot(
                city = city,
                localTimeText = targetZdt.format(TIME_FMT),
                dayOffsetLabel = dayLabel,
                localHour = hr,
                suitability = classifyHour(hr),
                dayOffsetLabelEn = dayLabelEn
            )
        }
    }

    fun suggestBestMeetingHours(
        baseZoneId: String,
        trackedCities: List<WorldCitySpec>,
        baseDate: LocalDate = LocalDate.now()
    ): List<Pair<Int, Int>> {
        return (0..23).map { hr ->
            val slots = evaluateMeetingAtBaseHour(baseZoneId, hr, trackedCities, baseDate)
            val totalScore = slots.sumOf { it.suitability.score }
            hr to totalScore
        }.sortedWith(compareByDescending<Pair<Int, Int>> { it.second }.thenBy { kotlin.math.abs(it.first - 14) })
            .take(3)
    }
}
