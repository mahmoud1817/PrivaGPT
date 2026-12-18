package com.privagpt.mobile.ai.local

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import org.junit.Assert.*
import org.junit.Test

class LocalWarmupPolicyTest {
    @Test fun restoresAndResetsAfterWarmupFailure() = runBlocking {
        val actions = mutableListOf<String>()
        assertFalse(runLocalWarmup(
            { actions += "set one" }, { throw IllegalStateException("synthetic failure") },
            { actions += "restore normal" }, { actions += "reset" }
        ))
        assertEquals(listOf("set one", "restore normal", "reset"), actions)
    }

    @Test fun cancellationStillRestoresBeforeEscaping() = runBlocking {
        val actions = mutableListOf<String>()
        try {
            runLocalWarmup({}, { throw CancellationException("cancelled") }, { actions += "restore" }, { actions += "reset" })
            fail("Must propagate cancellation")
        } catch (_: CancellationException) {
            assertEquals(listOf("restore", "reset"), actions)
        }
    }

    @Test fun resetStillRunsAfterRestoreFailureAndDoesNotAdvertiseReady() = runBlocking {
        var reset = false
        try {
            runLocalWarmup({}, {}, { error("restore failed") }, { reset = true })
            fail("Restoration failure is not best effort")
        } catch (_: IllegalStateException) {
            assertTrue(reset)
        }
    }

    @Test fun prefetchRespectsByteAndTimeBoundsAndCancellation() = runBlocking {
        assertEquals(100L, prewarmLocalFile(ByteArrayInputStream(ByteArray(1000)), 100, { 0L }, 750))
        var clock = 0L
        assertEquals(0L, prewarmLocalFile(ByteArrayInputStream(ByteArray(1000)), 100, { clock.also { clock += 751L } }, 750))
        try {
            prewarmLocalFile(ByteArrayInputStream(ByteArray(1000)), 100, { 0L }, 750) { throw CancellationException() }
            fail("Must not swallow cancellation")
        } catch (_: CancellationException) { }
    }
}
