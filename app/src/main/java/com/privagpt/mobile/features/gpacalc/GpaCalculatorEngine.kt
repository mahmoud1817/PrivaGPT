package com.privagpt.mobile.features.gpacalc

import androidx.annotation.Keep
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.round

enum class GpaScale(val label: String, val maxValue: Double) {
    SCALE_4("4.0", 4.0),
    SCALE_5("5.0", 5.0),
    PERCENT_100("100%", 100.0)
}

@Keep
@Serializable
data class CourseGradeEntry(
    val id: String,
    val name: String,
    val credits: Double,
    val scorePercent: Double
)

data class GpaSummary(
    val gpaValue: Double,
    val totalCredits: Double,
    val averagePercent: Double,
    val overallLetter: String
)

/** Pure Kotlin Semester/Cumulative GPA and Target Final Exam Score calculator. */
object GpaCalculatorEngine {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun letterForPercent(pct: Double): String = when {
        pct >= 95.0 -> "A+"
        pct >= 90.0 -> "A"
        pct >= 85.0 -> "A-"
        pct >= 80.0 -> "B+"
        pct >= 75.0 -> "B"
        pct >= 70.0 -> "B-"
        pct >= 65.0 -> "C+"
        pct >= 60.0 -> "C"
        pct >= 55.0 -> "D+"
        pct >= 50.0 -> "D"
        else -> "F"
    }

    fun pointsOnScale(scorePercent: Double, scale: GpaScale): Double {
        val p = scorePercent.coerceIn(0.0, 100.0)
        return when (scale) {
            GpaScale.PERCENT_100 -> p
            GpaScale.SCALE_4 -> when {
                p >= 93.0 -> 4.0
                p >= 90.0 -> 3.7
                p >= 87.0 -> 3.3
                p >= 83.0 -> 3.0
                p >= 80.0 -> 2.7
                p >= 77.0 -> 2.3
                p >= 73.0 -> 2.0
                p >= 70.0 -> 1.7
                p >= 65.0 -> 1.3
                p >= 60.0 -> 1.0
                else -> 0.0
            }
            GpaScale.SCALE_5 -> when {
                p >= 95.0 -> 5.0
                p >= 90.0 -> 4.75
                p >= 85.0 -> 4.5
                p >= 80.0 -> 4.0
                p >= 75.0 -> 3.5
                p >= 70.0 -> 3.0
                p >= 65.0 -> 2.5
                p >= 60.0 -> 2.0
                else -> 1.0
            }
        }
    }

    fun computeSemester(courses: List<CourseGradeEntry>, scale: GpaScale): GpaSummary {
        val valid = courses.filter { it.credits > 0.0 }
        if (valid.isEmpty()) return GpaSummary(0.0, 0.0, 0.0, "N/A")
        val sumCredits = valid.sumOf { it.credits }
        val weightedPoints = valid.sumOf { pointsOnScale(it.scorePercent, scale) * it.credits }
        val weightedPct = valid.sumOf { it.scorePercent.coerceIn(0.0, 100.0) * it.credits }
        val avgPct = round2(weightedPct / sumCredits)
        val gpa = round2(weightedPoints / sumCredits)
        return GpaSummary(gpa, round2(sumCredits), avgPct, letterForPercent(avgPct))
    }

    fun computeCumulative(
        previousGpa: Double,
        previousCredits: Double,
        currentSemesterGpa: Double,
        currentSemesterCredits: Double
    ): Double {
        val totCredits = previousCredits.coerceAtLeast(0.0) + currentSemesterCredits.coerceAtLeast(0.0)
        if (totCredits <= 0.0) return 0.0
        val num = previousGpa.coerceAtLeast(0.0) * previousCredits.coerceAtLeast(0.0) +
            currentSemesterGpa.coerceAtLeast(0.0) * currentSemesterCredits.coerceAtLeast(0.0)
        return round2(num / totCredits)
    }

    /**
     * Given coursework percent earned out of [courseworkWeightPct] (or weighted score directly),
     * computes exact % needed on remaining final exam (`100 - courseworkWeightPct`) to reach [targetTotalPct].
     */
    fun requiredFinalExamPercent(
        earnedCourseworkOutOf100: Double,
        courseworkWeightPct: Double,
        targetTotalPct: Double
    ): Double? {
        val cwWeight = courseworkWeightPct.coerceIn(0.0, 99.0)
        val finalWeight = 100.0 - cwWeight
        if (finalWeight <= 0.0) return null
        val contributed = earnedCourseworkOutOf100.coerceIn(0.0, 100.0) * (cwWeight / 100.0)
        val neededFromFinal = targetTotalPct - contributed
        return round2((neededFromFinal / finalWeight) * 100.0)
    }

    fun encodeCourses(list: List<CourseGradeEntry>): String = json.encodeToString(list)

    fun decodeCourses(raw: String?): List<CourseGradeEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<CourseGradeEntry>>(raw) }.getOrDefault(emptyList())
    }

    private fun round2(v: Double): Double = round(v * 100.0) / 100.0
}
