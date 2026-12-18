package com.privagpt.mobile.features.engine

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.ceil

internal const val BENCHMARK_PROTOCOL = "local-warm-privacy-v1"
internal const val COLD_BENCHMARK_PROTOCOL = "local-unloaded-runtime-v1"
internal const val SEARCH_BENCHMARK_PROTOCOL = "local-search-fixture-v1"
internal const val FIXTURE_QUERY_COUNT = 3
internal const val P95_MIN_SAMPLES = 20

internal enum class BenchmarkDepth(val warmTrials: Int, val coldTrials: Int, val perQueryTrials: Int) {
    QUICK(3, 1, 1),
    REPEATED(20, 20, 20)
}

internal val BENCHMARK_UNMEASURED = listOf("filesystem_cache_cold_load", "peak_pss", "peak_rss", "full_rag_answer", "actual_accelerator")

internal data class BenchmarkSample(
    val ttftMs: Long?,
    val totalMs: Long?,
    val estimatedTokensPerSec: Double?,
    val outputChars: Int?,
    val lexicalSearchUs: Long? = null,
    val ragRetrievalUs: Long? = null,
    val fixtureQuery: Int? = null,
    val coldLoadMs: Long? = null,
)

internal data class BenchmarkReport(
    val capturedAtMs: Long,
    val device: String,
    val androidApi: Int,
    val model: String?,
    val format: String?,
    val architecture: String?,
    val quantizationFromName: String?,
    val modelBytes: Long?,
    val lastLoadReportedMs: Long?,
    val processPssAfterKiB: Int?,
    val samples: List<BenchmarkSample>,
    val protocol: String = BENCHMARK_PROTOCOL,
    val depth: BenchmarkDepth = BenchmarkDepth.QUICK,
    val memorySamples: Int? = null,
    val sampledMaxPssKiB: Int? = null,
    val sampledMaxRssKiB: Int? = null,
    val memorySamplingIntervalMs: Long? = null,
) {
    val ttft = benchmarkPercentiles(samples.mapNotNull { it.ttftMs })
    val total = benchmarkPercentiles(samples.mapNotNull { it.totalMs })
    val cold = benchmarkPercentiles(samples.mapNotNull { it.coldLoadMs })
    val fixtureQueries = samples.filter { it.fixtureQuery != null }.groupBy { checkNotNull(it.fixtureQuery) }
        .toSortedMap().mapValues { (_, rows) ->
            FixtureQueryStats(
                benchmarkPercentiles(rows.mapNotNull { it.lexicalSearchUs }),
                benchmarkPercentiles(rows.mapNotNull { it.ragRetrievalUs }),
            )
        }

    private fun common(): List<Pair<String, Any?>> = listOf(
        "protocol" to protocol,
        "profile" to depth.name.lowercase(java.util.Locale.ROOT),
        "p95_min_samples" to P95_MIN_SAMPLES,
        "completed_samples" to samples.size,
        "captured_at_epoch_ms" to capturedAtMs,
        "device" to device, "android_api" to androidApi, "model" to model, "format" to format,
        "architecture" to architecture, "quantization_filename_hint" to quantizationFromName,
        "model_bytes" to modelBytes, "last_app_reported_load_ms" to lastLoadReportedMs,
        "app_process_pss_after_kib" to processPssAfterKiB,
        "ttft_n" to ttft?.count, "ttft_p50_ms" to ttft?.p50, "ttft_p95_ms" to ttft?.p95,
        "total_n" to total?.count, "total_p50_ms" to total?.p50, "total_p95_ms" to total?.p95,
        "runtime_cold_load_n" to cold?.count, "runtime_cold_load_p50_ms" to cold?.p50,
        "runtime_cold_load_p95_ms" to cold?.p95,
        "process_memory_samples" to memorySamples, "memory_interval_ms" to memorySamplingIntervalMs,
        "sampled_max_process_pss_kib" to sampledMaxPssKiB,
        "sampled_max_process_rss_kib" to sampledMaxRssKiB,
        "fixture_documents" to (if (protocol == SEARCH_BENCHMARK_PROTOCOL) 48 else null),
        "fixture_embeddings" to (if (protocol == SEARCH_BENCHMARK_PROTOCOL) "hashed_offline" else null)
    )

    fun csvFields(): List<List<Pair<String, Any?>>> =
        samples.ifEmpty { listOf(null) }.mapIndexed { index, sample ->
            val query = sample?.fixtureQuery?.let { fixtureQueries[it] }
            common() + listOf(
                "unmeasured" to BENCHMARK_UNMEASURED.joinToString(";"),
                "sample" to sample?.let { index + 1 }, "ttft_ms" to sample?.ttftMs,
                "total_ms" to sample?.totalMs,
                "estimated_tokens_per_sec" to sample?.estimatedTokensPerSec,
                "output_chars" to sample?.outputChars, "runtime_cold_load_ms" to sample?.coldLoadMs,
                "fixture_query" to sample?.fixtureQuery,
                "lexical_search_us" to sample?.lexicalSearchUs, "rag_retrieval_us" to sample?.ragRetrievalUs,
                "lexical_search_n" to query?.search?.count, "lexical_search_p50_us" to query?.search?.p50,
                "lexical_search_p95_us" to query?.search?.p95, "rag_retrieval_n" to query?.retrieval?.count,
                "rag_retrieval_p50_us" to query?.retrieval?.p50, "rag_retrieval_p95_us" to query?.retrieval?.p95
            )
        }

    fun toJsonObject() = JsonObject(common().associate { (name, value) -> name to json(value) } + mapOf(
        "unmeasured" to JsonArray(BENCHMARK_UNMEASURED.map(::JsonPrimitive)),
        "fixture_query_summaries" to JsonArray(fixtureQueries.map { (query, stats) ->
            JsonObject(
                mapOf(
                    "fixture_query" to json(query),
                    "lexical_search_n" to json(stats.search?.count), "lexical_search_p50_us" to json(stats.search?.p50),
                    "lexical_search_p95_us" to json(stats.search?.p95), "rag_retrieval_n" to json(stats.retrieval?.count),
                    "rag_retrieval_p50_us" to json(stats.retrieval?.p50), "rag_retrieval_p95_us" to json(stats.retrieval?.p95),
                )
            )
        }),
        "samples" to JsonArray(samples.map {
            JsonObject(mapOf(
                "ttft_ms" to json(it.ttftMs), "total_ms" to json(it.totalMs),
                "estimated_tokens_per_sec" to json(it.estimatedTokensPerSec),
                "output_chars" to json(it.outputChars), "runtime_cold_load_ms" to json(it.coldLoadMs),
                "fixture_query" to json(it.fixtureQuery), "lexical_search_us" to json(it.lexicalSearchUs), "rag_retrieval_us" to json(it.ragRetrievalUs)
            ))
        })
    ))
}

internal data class FixtureQueryStats(val search: BenchmarkPercentiles?, val retrieval: BenchmarkPercentiles?)
internal data class BenchmarkPercentiles(val count: Int, val p50: Long, val p95: Long?)

/** Nearest rank so reports include observed values and no artificial precision. */
internal fun benchmarkPercentiles(values: List<Long>): BenchmarkPercentiles? {
    val sorted = values.sorted()
    if (sorted.isEmpty()) return null
    fun percentile(fraction: Double) = sorted[ceil(sorted.size * fraction).toInt() - 1]
    return BenchmarkPercentiles(sorted.size, percentile(0.50), percentile(0.95).takeIf { sorted.size >= P95_MIN_SAMPLES })
}

internal fun benchmarkQuantizationHint(model: String): String? =
    Regex("""(?:^|[. -])((?:[IQ]?Q\d+)[A-Z0-9_]*|F16|BF16|F32)(?=$|[. -])""", RegexOption.IGNORE_CASE)
        .find(model)?.groupValues?.get(1)?.uppercase(java.util.Locale.ROOT)

internal fun benchmarkJson(reports: List<BenchmarkReport>): String = JsonObject(mapOf(
    "schema_version" to JsonPrimitive(3), "reports" to JsonArray(reports.map { it.toJsonObject() })
)).toString()

internal fun benchmarkCsv(reports: List<BenchmarkReport>): String {
    val rows = reports.flatMap { it.csvFields() }
    if (rows.isEmpty()) return ""
    return buildString {
        append(rows.first().joinToString(",") { csvCell(it.first) }).append("\r\n")
        for (row in rows) append(row.joinToString(",") { csvCell(it.second) }).append("\r\n")
    }
}

private fun json(value: Any?) = when (value) {
    null -> JsonNull
    is Number -> JsonPrimitive(value)
    else -> JsonPrimitive(value.toString())
}

private fun csvCell(value: Any?): String {
    val text = value?.toString().orEmpty()
    // User-imported model names are untrusted in spreadsheet exports.
    val safe = if (value is String && (text.firstOrNull() in listOf('\t', '\r', '\n') ||
            text.trimStart().firstOrNull() in listOf('=', '+', '-', '@'))
    ) "'$text" else text
    return "\"${safe.replace("\"", "\"\"")}\""
}
