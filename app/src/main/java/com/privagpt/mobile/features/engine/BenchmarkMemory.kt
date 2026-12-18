package com.privagpt.mobile.features.engine

internal const val BENCHMARK_MEMORY_INTERVAL_MS = 500L

internal data class BenchmarkMemory(
    val samples: Int = 0,
    val maxPssKiB: Int? = null,
    val maxRssKiB: Int? = null,
    val lastPssKiB: Int? = null,
) {
    fun observe(pssKiB: Int?, rssKiB: Int?): BenchmarkMemory {
        val pss = pssKiB?.takeIf { it > 0 }
        val rss = rssKiB?.takeIf { it > 0 }
        return copy(
            samples = samples + if (pss != null || rss != null) 1 else 0,
            maxPssKiB = maxOf(maxPssKiB ?: 0, pss ?: 0).takeIf { it > 0 },
            maxRssKiB = maxOf(maxRssKiB ?: 0, rss ?: 0).takeIf { it > 0 },
            lastPssKiB = pss,
        )
    }
}

internal fun benchmarkRssKiB(status: Sequence<String>): Int? =
    status.firstOrNull { it.startsWith("VmRSS:") }
        ?.substringAfter(':')?.trim()?.split(Regex("\\s+"))
        ?.takeIf { it.size == 2 && it[1] == "kB" }?.firstOrNull()?.toIntOrNull()?.takeIf { it > 0 }

