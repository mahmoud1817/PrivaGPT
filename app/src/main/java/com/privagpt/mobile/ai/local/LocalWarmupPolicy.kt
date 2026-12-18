package com.privagpt.mobile.ai.local

import kotlinx.coroutines.CancellationException
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import java.io.InputStream

/** Best-effort native warmup; restoring ordinary decoding and a clean KV is mandatory. */
internal suspend fun runLocalWarmup(
    configureWarmup: () -> Unit,
    generateOneToken: () -> Unit,
    restoreDecoding: () -> Unit,
    resetSession: () -> Unit,
): Boolean {
    var warm = false
    try {
        coroutineContext.ensureActive()
        configureWarmup()
        coroutineContext.ensureActive()
        generateOneToken()
        coroutineContext.ensureActive()
        warm = true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // A warmup request itself is optional; cleanup failures still propagate.
    } finally {
        try {
            restoreDecoding()
        } finally {
            resetSession()
        }
    }
    return warm
}

internal suspend fun prewarmLocalFile(
    input: InputStream,
    maxBytes: Long,
    elapsedMs: () -> Long,
    timeBudgetMs: Long,
    onProgress: (Long) -> Unit = {},
): Long {
    val began = elapsedMs()
    val buffer = ByteArray(256 * 1024)
    var bytes = 0L
    while (bytes < maxBytes && elapsedMs() - began < timeBudgetMs) {
        coroutineContext.ensureActive()
        val count = input.read(buffer, 0, minOf(buffer.size.toLong(), maxBytes - bytes).toInt())
        coroutineContext.ensureActive()
        if (count <= 0) break
        bytes += count
        onProgress(bytes)
    }
    return bytes
}
