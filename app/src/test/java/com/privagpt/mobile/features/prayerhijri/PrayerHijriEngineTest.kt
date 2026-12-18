package com.privagpt.mobile.features.prayerhijri

import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PrayerHijriEngineTest {

    @Test
    fun `calculates accurate Cairo solar prayer times qibla and hijri date`() {
        val cairo = PrayerHijriEngine.CITIES.first { it.id == "cairo" }
        val res = PrayerHijriEngine.calculatePrayerTimes(
            date = LocalDate.of(2026, 11, 27),
            lat = cairo.lat,
            lon = cairo.lon,
            timeZoneHours = cairo.timeZoneHours,
            convention = PrayerConvention.EGYPTIAN_SURVEY
        )
        // Cairo late November: Fajr ~04:55, Dhuhr ~11:42, Maghrib ~16:54; verify strictly chronological & reasonable
        assertTrue(res.fajr < res.sunrise)
        assertTrue(res.sunrise < res.dhuhr)
        assertTrue(res.dhuhr < res.asr)
        assertTrue(res.asr < res.maghrib)
        assertTrue(res.maghrib < res.isha)
        // Qibla from Cairo to Makkah is ~136 degrees (South-East)
        assertTrue("Expected ~136 deg, got ${res.qiblaDegrees}", res.qiblaDegrees in 130.0..142.0)

        val hijri = PrayerHijriEngine.gregorianToHijri(LocalDate.of(2026, 11, 27))
        assertTrue(hijri.year >= 1448)
        assertTrue(hijri.month in 1..12)
    }
}
