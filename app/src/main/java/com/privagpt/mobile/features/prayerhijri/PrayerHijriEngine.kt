package com.privagpt.mobile.features.prayerhijri

import java.time.LocalDate
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

enum class PrayerConvention(val labelAr: String, val labelEn: String, val fajrAngle: Double, val ishaAngle: Double) {
    EGYPTIAN_SURVEY("الهيئة المصرية العامة للمساحة", "Egyptian Survey Authority", 19.5, 17.5),
    UMM_AL_QURA("أم القرى (مكة)", "Umm Al-Qura (Makkah)", 18.5, 18.5),
    MWL("رابطة العالم الإسلامي", "Muslim World League", 18.0, 17.0)
}

data class CityCoord(
    val id: String,
    val nameAr: String,
    val lat: Double,
    val lon: Double,
    val timeZoneHours: Double,
    val nameEn: String = nameAr
)

data class PrayerTimesResult(
    val fajr: String,
    val sunrise: String,
    val dhuhr: String,
    val asr: String,
    val maghrib: String,
    val isha: String,
    val qiblaDegrees: Double,
    val qiblaDirectionAr: String,
    val qiblaDirectionEn: String = qiblaDirectionAr
)

data class HijriInfo(
    val day: Int,
    val month: Int,
    val monthNameAr: String,
    val year: Int,
    val formattedAr: String,
    val monthNameEn: String = monthNameAr,
    val formattedEn: String = "$day $monthNameAr $year AH"
)

/**
 * Pure Kotlin offline solar astronomy engine for Islamic prayer times, Qibla bearing,
 * and exact Umm Al-Qura Hijri conversion using `java.time.chrono.HijrahDate`.
 */
object PrayerHijriEngine {

    private const val KAABA_LAT = 21.4225
    private const val KAABA_LON = 39.8262

    // Note: Keep city labels clean without country flag emojis.
    val CITIES = listOf(
        CityCoord("cairo", "القاهرة", 30.0444, 31.2357, 2.0, "Cairo"),
        CityCoord("alex", "الإسكندرية", 31.2001, 29.9187, 2.0, "Alexandria"),
        CityCoord("aswan", "أسوان", 24.0889, 32.8998, 2.0, "Aswan"),
        CityCoord("makkah", "مكة المكرمة", 21.4225, 39.8262, 3.0, "Makkah"),
        CityCoord("madinah", "المدينة المنورة", 24.5247, 39.5692, 3.0, "Madinah"),
        CityCoord("riyadh", "الرياض", 24.7136, 46.6753, 3.0, "Riyadh"),
        CityCoord("dubai", "دبي", 25.2048, 55.2708, 4.0, "Dubai"),
        CityCoord("kuwait", "الكويت", 29.3759, 47.9774, 3.0, "Kuwait"),
        CityCoord("amman", "عمّان", 31.9454, 35.9284, 3.0, "Amman"),
        CityCoord("jerusalem", "القدس", 31.7683, 35.2137, 2.0, "Jerusalem"),
        CityCoord("london", "لندن", 51.5074, -0.1278, 0.0, "London"),
        CityCoord("nyc", "نيويورك", 40.7128, -74.0060, -5.0, "New York")
    )

    private val HIJRI_MONTHS_AR = listOf(
        "محرم", "صفر", "ربيع الأول", "ربيع الآخر",
        "جمادى الأولى", "جمادى الآخرة", "رجب", "شعبان",
        "رمضان", "شوال", "ذو القعدة", "ذو الحجة"
    )

    private val HIJRI_MONTHS_EN = listOf(
        "Muharram", "Safar", "Rabi' al-Awwal", "Rabi' al-Thani",
        "Jumada al-Ula", "Jumada al-Akhirah", "Rajab", "Sha'ban",
        "Ramadan", "Shawwal", "Dhu al-Qi'dah", "Dhu al-Hijjah"
    )

    private fun toRad(deg: Double) = deg * PI / 180.0
    private fun toDeg(rad: Double) = rad * 180.0 / PI

    private fun fixHour(h: Double): Double = h - 24.0 * floor(h / 24.0)
    private fun fixAngle(a: Double): Double = a - 360.0 * floor(a / 360.0)

    private fun julianDate(year: Int, month: Int, day: Int): Double {
        var y = year
        var m = month
        if (m <= 2) {
            y -= 1
            m += 12
        }
        val a = floor(y / 100.0)
        val b = 2 - a + floor(a / 4.0)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + day + b - 1524.5
    }

    fun computeQiblaBearing(lat: Double, lon: Double): Double {
        val phiK = toRad(KAABA_LAT)
        val lambdaK = toRad(KAABA_LON)
        val phi = toRad(lat)
        val lambda = toRad(lon)
        val dLon = lambdaK - lambda
        val num = sin(dLon)
        val den = cos(phi) * tan(phiK) - sin(phi) * cos(dLon)
        val bearing = toDeg(atan2(num, den))
        return round((fixAngle(bearing)) * 10.0) / 10.0
    }

    fun directionLabelAr(deg: Double): String {
        val norm = fixAngle(deg)
        return when {
            norm < 22.5 || norm >= 337.5 -> "شمال (N)"
            norm < 67.5 -> "شمال شرق (NE)"
            norm < 112.5 -> "شرق (E)"
            norm < 157.5 -> "جنوب شرق (SE)"
            norm < 202.5 -> "جنوب (S)"
            norm < 247.5 -> "جنوب غرب (SW)"
            norm < 292.5 -> "غرب (W)"
            else -> "شمال غرب (NW)"
        }
    }

    fun directionLabelEn(deg: Double): String {
        val norm = fixAngle(deg)
        return when {
            norm < 22.5 || norm >= 337.5 -> "North (N)"
            norm < 67.5 -> "Northeast (NE)"
            norm < 112.5 -> "East (E)"
            norm < 157.5 -> "Southeast (SE)"
            norm < 202.5 -> "South (S)"
            norm < 247.5 -> "Southwest (SW)"
            norm < 292.5 -> "West (W)"
            else -> "Northwest (NW)"
        }
    }

    fun calculatePrayerTimes(
        date: LocalDate,
        lat: Double,
        lon: Double,
        timeZoneHours: Double,
        convention: PrayerConvention = PrayerConvention.EGYPTIAN_SURVEY
    ): PrayerTimesResult {
        val jd = julianDate(date.year, date.monthValue, date.dayOfMonth) - lon / (15.0 * 24.0)
        val d = jd - 2451545.0
        val g = toRad(fixAngle(357.529 + 0.98560028 * d))
        val q = fixAngle(280.459 + 0.98564736 * d)
        val l = toRad(fixAngle(q + 1.915 * sin(g) + 0.020 * sin(2 * g)))
        val e = toRad(23.439 - 0.00000036 * d)
        val declRad = asin(sin(e) * sin(l))
        val raHours = toDeg(atan2(cos(e) * sin(l), cos(l))) / 15.0
        val eqt = (q / 15.0 - fixHour(raHours)).let { raw ->
            when {
                raw > 2.0 -> raw - 24.0
                raw < -2.0 -> raw + 24.0
                else -> raw
            }
        }

        val phi = toRad(lat)
        val dhuhrHour = 12.0 + timeZoneHours - lon / 15.0 - eqt

        fun hourAngleForAltitudeDeg(altDeg: Double): Double? {
            val cosH = (sin(toRad(altDeg)) - sin(phi) * sin(declRad)) / (cos(phi) * cos(declRad))
            if (cosH !in -1.0..1.0) return null
            return toDeg(acos(cosH)) / 15.0
        }

        val sunriseDiff = hourAngleForAltitudeDeg(-0.833) ?: 6.0
        val fajrDiff = hourAngleForAltitudeDeg(-convention.fajrAngle) ?: 7.0
        val ishaDiff = hourAngleForAltitudeDeg(-convention.ishaAngle) ?: 7.0
        val asrAltDeg = toDeg(atan(1.0 / (1.0 + tan(abs(phi - declRad)))))
        val asrDiff = hourAngleForAltitudeDeg(asrAltDeg) ?: 3.0

        val fajrH = dhuhrHour - fajrDiff
        val sunriseH = dhuhrHour - sunriseDiff
        val asrH = dhuhrHour + asrDiff
        val maghribH = dhuhrHour + sunriseDiff
        val ishaH = dhuhrHour + ishaDiff

        val qibla = computeQiblaBearing(lat, lon)

        return PrayerTimesResult(
            fajr = formatHours(fajrH),
            sunrise = formatHours(sunriseH),
            dhuhr = formatHours(dhuhrHour),
            asr = formatHours(asrH),
            maghrib = formatHours(maghribH),
            isha = formatHours(ishaH),
            qiblaDegrees = qibla,
            qiblaDirectionAr = directionLabelAr(qibla),
            qiblaDirectionEn = directionLabelEn(qibla)
        )
    }

    private fun formatHours(rawHours: Double): String {
        val hNorm = fixHour(rawHours)
        val totalMinutes = (hNorm * 60.0).roundToInt()
        val hh = (totalMinutes / 60) % 24
        val mm = totalMinutes % 60
        return "%02d:%02d".format(hh, mm)
    }

    fun gregorianToHijri(date: LocalDate): HijriInfo {
        val h = HijrahDate.from(date)
        val day = h.get(ChronoField.DAY_OF_MONTH)
        val month = h.get(ChronoField.MONTH_OF_YEAR)
        val year = h.get(ChronoField.YEAR)
        val monthNameAr = HIJRI_MONTHS_AR.getOrElse(month - 1) { month.toString() }
        val monthNameEn = HIJRI_MONTHS_EN.getOrElse(month - 1) { month.toString() }
        return HijriInfo(
            day = day,
            month = month,
            monthNameAr = monthNameAr,
            year = year,
            formattedAr = "$day $monthNameAr $year هـ",
            monthNameEn = monthNameEn,
            formattedEn = "$day $monthNameEn $year AH"
        )
    }
}
