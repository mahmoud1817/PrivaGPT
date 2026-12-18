package com.privagpt.mobile.ai.orchestrator

import com.privagpt.mobile.core.perception.PrivacyRedactor
import com.privagpt.mobile.core.perception.ScreenSnapshot
import com.privagpt.mobile.core.perception.ScreenSource

/** Expiring, verified inputs only. A failed refresh must never reuse an earlier snapshot. */
internal object AgentScreenSafety {
    fun fresh(snapshot: ScreenSnapshot?, now: Long, blocked: Set<String>): ScreenSnapshot? {
        return snapshot?.takeIf {
            it.verifiedWindows && it.source == ScreenSource.ASSIST_STRUCTURE &&
                !it.blockedApp && it.nodes.isNotEmpty() && it.pkg != "unknown" && it.pkg.isNotBlank() &&
                it.ts in (now - 20_000L)..now &&
                !PrivacyRedactor.isSensitivePackage(it.pkg, blocked)
        }
    }
}
