package com.privagpt.mobile.features.netdiag

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkDiagEngineTest {

    @Test
    fun `extracts host and port and computes ping jitter and grade`() {
        assertEquals("openrouter.ai" to 443, NetworkDiagEngine.extractHostAndPort("https://openrouter.ai/api/v1"))
        assertEquals("127.0.0.1" to 11434, NetworkDiagEngine.extractHostAndPort("http://127.0.0.1:11434/v1"))

        val stats = NetworkDiagEngine.computeStats(listOf(40L, 60L, 50L))
        assertEquals(40L, stats.minMs)
        assertEquals(60L, stats.maxMs)
        assertEquals(50L, stats.avgMs)
        assertEquals(15L, stats.jitterMs)
        assertEquals(0, stats.lossCount)
        assertTrue(stats.gradeAr.contains("ممتاز"))

        val offline = NetworkDiagEngine.computeStats(listOf(null, null))
        assertEquals(2, offline.lossCount)
        assertTrue(offline.gradeAr.contains("غير متصل"))
    }
}
