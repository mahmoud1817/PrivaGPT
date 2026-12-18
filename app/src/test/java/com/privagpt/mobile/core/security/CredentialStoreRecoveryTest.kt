package com.privagpt.mobile.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.security.GeneralSecurityException

class CredentialStoreRecoveryTest {
    private class SyntheticPlatformInvalidation : GeneralSecurityException()

    @Test
    fun classifiesOnlyExplicitPlatformInvalidationInCauseChain() {
        val wrapped = IOException("wrapper", SyntheticPlatformInvalidation())
        val classify: (Throwable) -> Boolean = { it is SyntheticPlatformInvalidation }
        assertEquals(CredentialStorageStatus.PERMANENTLY_INVALIDATED, credentialFailureStatus(wrapped, classify))
        assertEquals(CredentialStorageStatus.RETRYABLE, credentialFailureStatus(IOException("unavailable"), classify))
        assertEquals(CredentialStorageStatus.RETRYABLE, credentialFailureStatus(GeneralSecurityException("invalid ciphertext"), classify))
    }

    @Test
    fun noConfirmationDoesNotProbeOrRotate() {
        val recovery = CredentialStoreRecovery(
            statusAfterReopen = { error("no probe expected") },
            newSlot = { error("no allocation expected") },
            initializeFresh = { error("no creation expected") },
            activateFresh = { error("no activation expected") }
        )
        assertFalse(recovery.afterConfirmation(confirmed = false))
    }

    @Test
    fun transientOrRecoveredStorageDoesNotTriggerRotation() {
        for (status in listOf(CredentialStorageStatus.RETRYABLE, CredentialStorageStatus.AVAILABLE)) {
            val recovery = CredentialStoreRecovery(
                statusAfterReopen = { status },
                newSlot = { error("no allocation expected") },
                initializeFresh = { error("no creation expected") },
                activateFresh = { error("no activation expected") }
            )
            assertFalse(recovery.afterConfirmation(confirmed = true))
        }
    }

    @Test
    fun permanentFailureCreatesBeforeActivationAndPreservesOldStore() {
        val stores = mutableMapOf("old" to mutableMapOf("origin" to "synthetic-fixture-key"))
        var active = "old"
        val recovery = CredentialStoreRecovery(
            statusAfterReopen = { CredentialStorageStatus.PERMANENTLY_INVALIDATED },
            newSlot = { "new" },
            initializeFresh = { stores[it] = mutableMapOf() },
            activateFresh = {
                assertEquals("old", active)
                assertEquals(emptyMap<String, String>(), stores[it])
                active = it
            }
        )
        assertTrue(recovery.afterConfirmation(confirmed = true))
        assertEquals("new", active)
        assertEquals("synthetic-fixture-key", stores["old"]?.get("origin"))
        assertTrue(stores.getValue(active).isEmpty())
    }

    @Test
    fun initializationFailureNeverSwitchesTheActiveStore() {
        var active = "old"
        val recovery = CredentialStoreRecovery(
            statusAfterReopen = { CredentialStorageStatus.PERMANENTLY_INVALIDATED },
            newSlot = { "new" },
            initializeFresh = { throw IOException("simulated storage-write failure") },
            activateFresh = { active = it }
        )
        assertFalse(recovery.afterConfirmation(confirmed = true))
        assertEquals("old", active)
    }

    @Test
    fun failedMarkerPublicationReportsFailureAndPreservesTheOldPointer() {
        var active = "old"
        var initialized = false
        val recovery = CredentialStoreRecovery(
            statusAfterReopen = { CredentialStorageStatus.PERMANENTLY_INVALIDATED },
            newSlot = { "new" },
            initializeFresh = { initialized = true },
            activateFresh = { if (initialized) throw IOException("simulated rename refusal") else active = it }
        )
        assertFalse(recovery.afterConfirmation(confirmed = true))
        assertTrue(initialized)
        assertEquals("old", active)
    }
}
