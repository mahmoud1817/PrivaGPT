package com.privagpt.mobile.core.privacy

/** Serializes this process's handoff with setting changes and rejects stale voice callbacks. */
internal class PlatformSpeechGate(private val blocked: () -> Boolean) {
    internal data class Lease(val generation: Long)

    private val lock = Any()
    private var generation = 0L

    fun begin(): Lease? = synchronized(lock) {
        if (blocked()) null else Lease(generation)
    }

    fun allows(lease: Lease?): Boolean = synchronized(lock) {
        lease != null && lease.generation == generation && !blocked()
    }

    fun dispatch(lease: Lease?, action: () -> Unit): Boolean = synchronized(lock) {
        if (!allows(lease)) false else {
            action()
            true
        }
    }

    fun invalidate() = synchronized(lock) { generation++; Unit }

    fun <T> policyChange(action: () -> T): T = synchronized(lock) {
        val before = blocked()
        try {
            action()
        } finally {
            if (blocked() != before) generation++
        }
    }
}

/** One ActivityResult at a time; cancel suppresses delivery but does not reuse an outstanding slot. */
internal class PlatformSpeechResult(private val gate: PlatformSpeechGate) {
    private var pending: PlatformSpeechGate.Lease? = null
    private var ignored = false

    fun launch(lease: PlatformSpeechGate.Lease?, action: () -> Unit): Boolean {
        if (pending != null) return false
        return gate.dispatch(lease) {
            pending = lease
            ignored = false
            try {
                action()
            } catch (failure: Exception) {
                pending = null
                throw failure
            }
        }
    }

    fun receive(action: (PlatformSpeechGate.Lease) -> Unit): Boolean {
        val lease = pending ?: return false
        pending = null
        if (ignored) return false
        return gate.dispatch(lease) { action(lease) }
    }

    fun ignore() {
        ignored = true
    }
}
