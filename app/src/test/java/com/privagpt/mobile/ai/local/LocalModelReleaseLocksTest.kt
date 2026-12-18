package com.privagpt.mobile.ai.local

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class LocalModelReleaseLocksTest {
    @Test fun releaseWaitsForInferenceAndPrecedesLaterLoad() = runBlocking {
        val inference = Mutex()
        val model = Mutex()
        val finishInference = CompletableDeferred<Unit>()
        val operations = mutableListOf<String>()
        val generation = launch(start = CoroutineStart.UNDISPATCHED) {
            inference.withLock {
                operations += "generate"
                finishInference.await()
                operations += "finish"
            }
        }
        val unload = launch(start = CoroutineStart.UNDISPATCHED) {
            withLocalModelReleaseLocks(inference, model) { operations += "release" }
        }
        val newLoad = launch(start = CoroutineStart.UNDISPATCHED) {
            inference.withLock { model.withLock { operations += "reload" } }
        }
        assertEquals(listOf("generate"), operations)
        finishInference.complete(Unit)
        generation.join()
        unload.join()
        newLoad.join()
        assertEquals(listOf("generate", "finish", "release", "reload"), operations)
    }

    @Test fun cancelledWaitDoesNotReleaseTheModelOrBlockFutureWork() = runBlocking {
        val inference = Mutex(locked = true)
        val model = Mutex()
        var released = false
        val waiting = launch(start = CoroutineStart.UNDISPATCHED) {
            withLocalModelReleaseLocks(inference, model) { released = true }
        }
        waiting.cancelAndJoin()
        inference.unlock()
        assertEquals("available", withLocalModelReleaseLocks(inference, model) { "available" })
        assertFalse(released)
    }

    @Test fun failureDoesNotStrandEitherLock() = runBlocking {
        val inference = Mutex()
        val model = Mutex()
        val raised = runCatching {
            withLocalModelReleaseLocks(inference, model) { error("teardown failed") }
        }
        assertEquals("teardown failed", raised.exceptionOrNull()?.message)
        assertEquals("available", withLocalModelReleaseLocks(inference, model) { "available" })
    }
}
