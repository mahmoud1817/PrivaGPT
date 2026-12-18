package com.privagpt.mobile.features.gpacalc

import org.junit.Assert.assertEquals
import org.junit.Test

class GpaCalculatorEngineTest {

    @Test
    fun `computes weighted GPA cumulative GPA and required final exam score`() {
        val courses = listOf(
            CourseGradeEntry("1", "Math", 4.0, 95.0),
            CourseGradeEntry("2", "CS", 2.0, 80.0)
        )
        val summary = GpaCalculatorEngine.computeSemester(courses, GpaScale.SCALE_4)
        // (4.0*4 + 2.7*2) / 6 = 21.4 / 6 = 3.57
        assertEquals(3.57, summary.gpaValue, 0.01)
        assertEquals(6.0, summary.totalCredits, 0.01)

        val cum = GpaCalculatorEngine.computeCumulative(3.2, 30.0, 3.8, 15.0)
        assertEquals(3.4, cum, 0.01)

        val req = GpaCalculatorEngine.requiredFinalExamPercent(80.0, 40.0, 86.0)!!
        // 80*0.4 = 32; need 54 from 60% -> 90%
        assertEquals(90.0, req, 0.01)
    }
}
