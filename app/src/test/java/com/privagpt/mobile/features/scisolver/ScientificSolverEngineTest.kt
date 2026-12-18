package com.privagpt.mobile.features.scisolver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScientificSolverEngineTest {

    @Test
    fun `evaluates scientific expressions trig factorials and implicit multiplication`() {
        assertEquals(17.0, ScientificSolverEngine.evaluate("2 + 3 * 5").getOrThrow(), 1e-6)
        assertEquals(1.0, ScientificSolverEngine.evaluate("sin(30) + cos(60)", useDegrees = true).getOrThrow(), 1e-6)
        assertEquals(120.0, ScientificSolverEngine.evaluate("5!").getOrThrow(), 1e-6)
        assertEquals(512.0, ScientificSolverEngine.evaluate("2^3^2").getOrThrow(), 1e-6)
        assertTrue(ScientificSolverEngine.evaluate("sqrt(144) / 0").isFailure)
    }

    @Test
    fun `solves quadratic and 2x2 linear equations cleanly`() {
        val quad = ScientificSolverEngine.solveQuadratic(1.0, -5.0, 6.0)
        assertEquals(listOf(3.0, 2.0), quad.roots)

        val sys = ScientificSolverEngine.solveLinear2x2(2.0, 3.0, 13.0, 1.0, -1.0, -1.0)
        assertEquals(2.0, sys.x!!, 1e-6)
        assertEquals(3.0, sys.y!!, 1e-6)
    }
}
