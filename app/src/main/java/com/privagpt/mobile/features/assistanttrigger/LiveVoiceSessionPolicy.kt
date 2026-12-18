package com.privagpt.mobile.features.assistanttrigger

import com.privagpt.mobile.core.perception.ScreenNode
import com.privagpt.mobile.core.perception.ScreenSnapshot

internal enum class LiveVoiceScreenMode {
    OFF, NEXT_TURN, SESSION;
    fun afterSpeech(): LiveVoiceScreenMode = if (this == NEXT_TURN) OFF else this
}

internal object LiveVoiceSessionPolicy {
    const val SILENT_SESSION_MS = 120_000L
    const val MAX_SESSION_MS = 900_000L
    const val MAX_CONSECUTIVE_RETRIES = 3

    /** End-of-utterance silence is normal; microphone/provider faults are bounded. */
    fun restartDelayMs(silence: Boolean, recoverableFault: Boolean, consecutiveFaults: Int): Long? = when {
        silence -> 420L
        recoverableFault && consecutiveFaults in 1..MAX_CONSECUTIVE_RETRIES -> 800L * consecutiveFaults
        else -> null
    }

    /** Never send images, editable values, coordinates or raw screenshots in this mode. */
    fun localText(snapshot: ScreenSnapshot?, appPackage: String): ScreenSnapshot? {
        if (snapshot == null || snapshot.blockedApp || snapshot.redactedCount > 0 ||
            snapshot.pkg in setOf(appPackage, "unknown", "com.android.systemui")) return null
        val labels = snapshot.nodes.asSequence()
            .filter { !it.isPassword && !it.editable }
            .mapNotNull { (it.text?.takeIf(String::isNotBlank) ?: it.desc)?.trim()?.take(64) }
            .filter(String::isNotBlank)
            .distinct()
            .take(8)
            .map { ScreenNode(text = it, center = emptyList()) }
            .toList()
        if (labels.isEmpty()) return null
        return snapshot.copy(title = "", nodes = labels, screenshotPath = null)
    }
}
