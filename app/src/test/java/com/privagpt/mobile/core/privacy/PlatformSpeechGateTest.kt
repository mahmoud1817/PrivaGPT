package com.privagpt.mobile.core.privacy

import org.junit.Assert.*
import org.junit.Test

class PlatformSpeechGateTest {
    @Test fun blockedPolicyDispatchesNeitherEmbeddedNorFallback() {
        val gate = PlatformSpeechGate { true }
        val result = PlatformSpeechResult(gate)
        var embedded = 0
        var external = 0
        val lease = gate.begin()
        assertNull(lease)
        assertFalse(gate.dispatch(lease) { embedded++ })
        assertFalse(result.launch(lease) { external++ })
        assertFalse(result.receive { error("No registration, no transcript") })
        assertEquals(0, embedded)
        assertEquals(0, external)
    }

    @Test fun queuedRequestCannotDispatchAfterLocalOnlyTransition() {
        var blocked = false
        val gate = PlatformSpeechGate { blocked }
        val popup = PlatformSpeechResult(gate)
        val lease = gate.begin()
        gate.policyChange { blocked = true }
        assertFalse(gate.dispatch(lease) { error("No embedded start") })
        assertFalse(popup.launch(lease) { error("No external launch") })
        gate.policyChange { blocked = false }
        assertFalse(gate.dispatch(lease) { error("Old lease still expired") })
        assertTrue(gate.dispatch(gate.begin()) {})
    }

    @Test fun latePermissionAndExternalResultsCannotRestartOrPublishAfterToggling() {
        var blocked = false
        val gate = PlatformSpeechGate { blocked }
        val permission = PlatformSpeechResult(gate)
        val popup = PlatformSpeechResult(gate)
        val lease = gate.begin()
        assertTrue(permission.launch(lease) {})
        assertTrue(popup.launch(lease) {})
        gate.policyChange { blocked = true }
        gate.policyChange { blocked = false }
        assertFalse(permission.receive { error("A permission result must not start speech") })
        assertFalse(popup.receive { error("An old transcript must not be published") })
    }

    @Test fun cancellationOrAnOutsidePolicyChangeDoesNotDeliverActivityResult() {
        var blocked = false
        val gate = PlatformSpeechGate { blocked }
        val popup = PlatformSpeechResult(gate)
        val lease = gate.begin()
        assertTrue(popup.launch(lease) {})
        popup.ignore()
        assertFalse(popup.launch(lease) { error("Must not replace the pending result") })
        assertFalse(popup.receive { error("Cancelled") })
        assertTrue(popup.launch(lease) {})
        blocked = true // Simulates an on-disk policy change in another process.
        assertFalse(popup.receive { error("External policy now blocks speech") })
    }

    @Test fun openPolicyAllowsOneExplicitResultAndClearsAThrowingLauncher() {
        val gate = PlatformSpeechGate { false }
        val result = PlatformSpeechResult(gate)
        val lease = gate.begin()
        assertThrows(IllegalStateException::class.java) { result.launch(lease) { error("missing activity") } }
        assertTrue(result.launch(lease) {})
        assertTrue(result.receive { assertSame(lease, it) })
        assertFalse(result.receive { error("No duplicate result") })
    }
}
