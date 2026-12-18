package com.privagpt.mobile.core.security

import java.util.Collections
import java.util.IdentityHashMap

enum class CredentialStorageStatus { AVAILABLE, RETRYABLE, PERMANENTLY_INVALIDATED }

/** Permanent only when the platform explicitly identifies invalidation, never by message matching. */
internal fun credentialFailureStatus(error: Throwable, isPermanentlyInvalidated: (Throwable) -> Boolean): CredentialStorageStatus {
    val seen = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
    var cause: Throwable? = error
    while (cause != null && seen.add(cause)) {
        if (isPermanentlyInvalidated(cause)) return CredentialStorageStatus.PERMANENTLY_INVALIDATED
        cause = cause.cause
    }
    return CredentialStorageStatus.RETRYABLE
}

/** Non-destructive recovery: initialize new encrypted storage before atomically selecting it. */
internal class CredentialStoreRecovery(
    private val statusAfterReopen: () -> CredentialStorageStatus,
    private val newSlot: () -> String,
    private val initializeFresh: (String) -> Unit,
    private val activateFresh: (String) -> Unit
) {
    fun afterConfirmation(confirmed: Boolean): Boolean {
        if (!confirmed || statusAfterReopen() != CredentialStorageStatus.PERMANENTLY_INVALIDATED) return false
        return try {
            val slot = newSlot()
            initializeFresh(slot)
            activateFresh(slot)
            true
        } catch (_: Exception) {
            false
        }
    }
}
