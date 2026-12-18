package com.privagpt.mobile.ai.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class NativeGenerationGuardTest {

    @Test
    fun `prevents pre-lock or finished flow cancellation from stopping another active owner`() {
        val guard = NativeGenerationGuard()
        val cancelCalls = AtomicInteger(0)

        // Unacquired token (0L) — e.g. caller canceled before entering withInferenceLock
        assertFalse(guard.cancelIfOwner(0L) { cancelCalls.incrementAndGet() })
        assertEquals(0, cancelCalls.get())

        // Flow 1 completes cleanly, then Flow 2 starts active generation
        val t1 = guard.begin()
        guard.end(t1)
        val t2 = guard.begin()

        // Late awaitClose from Flow 1 must NOT cancel Flow 2
        assertFalse(guard.cancelIfOwner(t1) { cancelCalls.incrementAndGet() })
        assertEquals(0, cancelCalls.get())

        // Canceling Flow 2 while active fires cancelAction exactly once
        assertTrue(guard.cancelIfOwner(t2) { cancelCalls.incrementAndGet() })
        assertEquals(1, cancelCalls.get())

        // Re-canceling an already-ended or already-canceled token is a no-op
        assertFalse(guard.cancelIfOwner(t2) { cancelCalls.incrementAndGet() })
        assertEquals(1, cancelCalls.get())
    }
}
