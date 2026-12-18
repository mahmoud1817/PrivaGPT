package com.privagpt.mobile.features.engine

import com.privagpt.mobile.ai.local.allowsRuntimeColdBenchmark
import com.privagpt.mobile.ai.local.matchesBenchmarkRuntime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BenchmarkReportTest {
    @Test
    fun percentilesStayNullUntilMeasuredAndUseObservedNearestRank() {
        assertNull(benchmarkPercentiles(emptyList()))
        assertEquals(BenchmarkPercentiles(3, 30, null), benchmarkPercentiles(listOf(30, 10, 40)))
        assertNull(benchmarkPercentiles((1L..19L).toList())?.p95)
        assertEquals(BenchmarkPercentiles(20, 10, 19), benchmarkPercentiles((1L..20L).reversed().toList()))
    }

    @Test
    fun quantizationIsAFileNameHintOnly() {
        assertEquals("Q4_K_M", benchmarkQuantizationHint("Example.Q4_K_M.gguf"))
        assertEquals("IQ2_XXS", benchmarkQuantizationHint("Example-IQ2_XXS.gguf"))
        assertNull(benchmarkQuantizationHint("opaque.litertlm"))
    }

    @Test
    fun exportsKeepNullsAndNeutralizeSpreadsheetText() {
        val report = BenchmarkReport(10, "Test device", 36, "=مدخل,\"x\"", "LITERT_LM",
            null, null, null, null, 1_024, listOf(BenchmarkSample(null, 20, null, 50)))
        val json = Json.parseToJsonElement(benchmarkJson(listOf(report))).jsonObject
        val row = json.getValue("reports").jsonArray.single().jsonObject
        val sample = row.getValue("samples").jsonArray.single().jsonObject
        assertEquals(JsonNull, sample["ttft_ms"])
        assertEquals(JsonNull, sample["estimated_tokens_per_sec"])
        assertTrue(row.getValue("unmeasured").jsonArray.any { it.toString() == "\"peak_pss\"" })
        val csv = benchmarkCsv(listOf(report))
        assertTrue(csv.contains("\"'=مدخل,\"\"x\"\"\""))
        assertEquals(2, csv.lineSequence().filter { it.isNotEmpty() }.count())
    }

    @Test
    fun coldReportWithoutGenerationStillExportsACsvRow() {
        val report = BenchmarkReport(10, "Test phone", 36, "Qwen", "GGUF",
            null, null, null, null, null, listOf(BenchmarkSample(null, null, null, null, coldLoadMs = 1_201)),
            COLD_BENCHMARK_PROTOCOL)
        assertEquals(2, benchmarkCsv(listOf(report)).lineSequence().count { it.isNotEmpty() })
        assertTrue(benchmarkCsv(listOf(report)).contains("\"1201\""))
        val row = report.toJsonObject()
        assertEquals("\"local-unloaded-runtime-v1\"", row["protocol"].toString())
        assertEquals(JsonNull, row["ttft_p50_ms"])
        assertEquals("1201", row["runtime_cold_load_p50_ms"].toString())
    }

    @Test
    fun fixtureQueryDoesNotInventGenerationDuration() {
        val report = BenchmarkReport(10, "Test phone", 36, null, null, null,
            null, null, null, null, listOf(BenchmarkSample(null, null, null, null, 11L, 90L, fixtureQuery = 1)),
            SEARCH_BENCHMARK_PROTOCOL)
        assertNull(report.total)
        assertEquals(BenchmarkPercentiles(1, 11, null), report.fixtureQueries[1]?.search)
        assertEquals(BenchmarkPercentiles(1, 90, null), report.fixtureQueries[1]?.retrieval)
        assertEquals(JsonNull, report.toJsonObject()["app_process_pss_after_kib"])
    }

    @Test
    fun memoryTracksOnlyPositiveSamplesAndNeverFabricatesMissingRss() {
        val memory = BenchmarkMemory().observe(100, null).observe(200, null).observe(125, null).observe(null, null)
        assertEquals(3, memory.samples)
        assertEquals(200, memory.maxPssKiB)
        assertNull(memory.maxRssKiB)
        assertNull(memory.lastPssKiB)
        assertEquals(125, benchmarkRssKiB(sequenceOf("Name: app", "VmRSS:\t 125 kB")))
        assertNull(benchmarkRssKiB(sequenceOf("VmRSS: 125 bytes")))
    }

    @Test
    fun repeatedReportNeverPoolsSparseQueriesOrMissingFirstTokens() {
        val report = BenchmarkReport(0, "Phone", 36, null, null, null, null, null, null, null,
            (1L..20L).map { BenchmarkSample(null, null, null, null, it, it * 2, fixtureQuery = 1) } +
                BenchmarkSample(null, null, null, null, 1L, 2L, fixtureQuery = 2),
            SEARCH_BENCHMARK_PROTOCOL, BenchmarkDepth.REPEATED)
        assertEquals(19L, report.fixtureQueries[1]?.search?.p95)
        assertNull(report.fixtureQueries[2]?.search?.p95)
        assertNull(report.ttft)
        val json = report.toJsonObject()
        assertEquals(2, json.getValue("fixture_query_summaries").jsonArray.size)
        assertEquals(JsonNull, json["ttft_p95_ms"])
        assertEquals(22, benchmarkCsv(listOf(report)).lineSequence().count { it.isNotEmpty() })
    }

    @Test
    fun sameFileReloadCannotInheritWarmIdentityAndColdRepeatsOnlyUnloadTheirOwnInstance() {
        assertTrue(matchesBenchmarkRuntime("model-a", 1, "model-a", 1, false))
        assertFalse(matchesBenchmarkRuntime("model-a", 1, "model-a", 2, false))
        assertTrue(allowsRuntimeColdBenchmark("model-a", "model-a", null, null, null, false))
        assertFalse(allowsRuntimeColdBenchmark("model-a", "model-a", null, "model-a", 1, false))
        assertTrue(allowsRuntimeColdBenchmark("model-a", "model-a", 1, "model-a", 1, false))
        assertFalse(allowsRuntimeColdBenchmark("model-a", "model-a", 1, "model-a", 2, false))
        assertFalse(allowsRuntimeColdBenchmark("model-a", "model-b", 1, null, null, false))
    }
}
