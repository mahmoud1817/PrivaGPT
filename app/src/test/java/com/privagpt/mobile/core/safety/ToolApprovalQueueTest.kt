package com.privagpt.mobile.core.safety

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolApprovalQueueTest {
    @Test fun anApprovalRequiresItsExactMessageAndActionPair() {
        val q = ToolApprovalQueue<String>()
        val samePayloadA = q.enqueue(12L, "open calc")
        val samePayloadB = q.enqueue(12L, "open calc")
        val newer = q.enqueue(13L, "open settings")
        assertNotEquals(samePayloadA.actionId, samePayloadB.actionId)
        assertNull(q.claim(13L, samePayloadA.actionId))
        assertNull(q.claim(12L, newer.actionId))
        assertEquals("open calc", q.claim(12L, samePayloadB.actionId)?.call)
        assertEquals(listOf(ToolApprovalStatus.PENDING, ToolApprovalStatus.RUNNING, ToolApprovalStatus.PENDING),
            q.state.value.map { it.status })
    }

    @Test fun approvingOneAndDenyingAnotherPreservesAllSiblingOutcomes() {
        val q = ToolApprovalQueue<String>()
        val first = q.enqueue(50, "first")
        val denied = q.enqueue(50, "denied")
        val failed = q.enqueue(50, "failed")
        assertNull(q.finish(50, first.actionId, ToolApprovalResult(true, "forged", 0)))
        q.claim(50, first.actionId)
        q.deny(50, denied.actionId)
        assertNull(q.claim(50, denied.actionId))
        assertNull(q.deny(50, first.actionId))
        q.claim(50, failed.actionId)
        val done = ToolApprovalResult(true, "ran once", 7)
        val error = ToolApprovalResult(false, "not available", 4)
        q.finish(50, failed.actionId, error)
        q.finish(50, first.actionId, done)
        assertEquals(listOf(done, null, error), q.state.value.map { it.result })
        assertEquals(listOf(ToolApprovalStatus.COMPLETED, ToolApprovalStatus.DENIED, ToolApprovalStatus.COMPLETED),
            q.state.value.map { it.status })
        assertNull(q.finish(50, first.actionId, error))
    }

    @Test fun cancelledAndRemovedProposalsCannotBeApprovedFromStaleUi() {
        val q = ToolApprovalQueue<String>()
        val old = q.enqueue(11, "old")
        val sibling = q.enqueue(22, "Keep")
        q.cancelPending(11L)
        assertNull(q.claim(11, old.actionId))
        assertEquals(ToolApprovalStatus.PENDING, q.state.value.last().status)
        q.removeMessage(11)
        q.clear()
        val replacement = q.enqueue(22, "replacement")
        assertNotEquals(sibling.actionId, replacement.actionId)
        assertNull(q.claim(22, sibling.actionId))
        assertEquals("replacement", q.claim(22, replacement.actionId)?.call)
    }

    @Test fun aStoppedClaimDoesNotPretendTheSideEffectWasReverted() {
        val q = ToolApprovalQueue<String>()
        val running = q.enqueue(8, "running")
        val pending = q.enqueue(8, "unstarted")
        q.claim(8, running.actionId)
        q.cancelPending()
        assertTrue(q.isRunning(8, running.actionId))
        q.interrupt(8, running.actionId)
        assertFalse(q.isRunning(8, running.actionId))
        assertEquals(listOf(ToolApprovalStatus.INTERRUPTED, ToolApprovalStatus.CANCELLED),
            q.state.value.map { it.status })
        assertNull(q.finish(8, running.actionId, ToolApprovalResult(true, "late", 100)))
        assertNull(q.claim(8, pending.actionId))
    }

    @Test fun concurrentClicksCanClaimOneProposalAtMostOnce() {
        val q = ToolApprovalQueue<String>()
        val proposal = q.enqueue(19L, "only once")
        val workers = Executors.newFixedThreadPool(8)
        val go = CountDownLatch(1)
        try {
            val decisions = (1..8).map {
                workers.submit<Boolean> {
                    check(go.await(2, TimeUnit.SECONDS))
                    q.claim(19L, proposal.actionId) != null
                }
            }
            go.countDown()
            assertEquals(1, decisions.count { it.get(2, TimeUnit.SECONDS) })
        } finally {
            workers.shutdownNow()
        }
    }
}
