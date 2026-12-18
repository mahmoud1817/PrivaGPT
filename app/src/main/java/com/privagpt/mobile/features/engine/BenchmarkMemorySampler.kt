package com.privagpt.mobile.features.engine

import android.os.Debug
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicReference

internal suspend fun <T> sampleProcessMemory(activity: suspend () -> T): Pair<T, BenchmarkMemory> = coroutineScope {
    val records = AtomicReference(BenchmarkMemory())
    fun takeSample() {
        val pss = runCatching { Debug.MemoryInfo().also(Debug::getMemoryInfo).totalPss }.getOrNull()
        val rss = runCatching { File("/proc/self/status").useLines(block = ::benchmarkRssKiB) }.getOrNull()
        records.updateAndGet { it.observe(pss, rss) }
    }
    takeSample()
    val sampler = launch(Dispatchers.IO) {
        while (isActive) {
            delay(BENCHMARK_MEMORY_INTERVAL_MS)
            takeSample()
        }
    }
    val result = try {
        activity()
    } finally {
        sampler.cancelAndJoin()
    }
    takeSample()
    result to records.get()
}
