package com.privagpt.mobile.features.assistanttrigger

/** A single capture: callbacks can finalize on silence before the user releases the mic. */
internal class AssistantVoiceTurn {
    private enum class Phase { IDLE, TAP, HELD, FINISHING }
    private var phase = Phase.IDLE
    private var best = ""

    fun beginTap() {
        phase = Phase.TAP
        best = ""
    }

    fun beginHold(keepListeningTurn: Boolean) {
        if (!keepListeningTurn) best = ""
        phase = Phase.HELD
    }

    fun onFinal(text: String): String? {
        if (phase == Phase.IDLE || text.isBlank()) return null
        best = text.trim()
        return if (phase == Phase.HELD) null else take()
    }

    fun release(keepListening: Boolean): String? {
        if (phase != Phase.HELD && phase != Phase.TAP) return null
        phase = if (keepListening) Phase.TAP else Phase.FINISHING
        return if (best.isBlank()) null else take()
    }

    fun onFinishTimeout(fallback: String): String? {
        if (phase != Phase.FINISHING) return null
        return take() ?: fallback.trim().takeIf(String::isNotBlank)
    }

    fun cancel() {
        phase = Phase.IDLE
        best = ""
    }

    private fun take(): String? = best.takeIf(String::isNotBlank).also { cancel() }

    companion object {
        const val FINISH_GRACE_MS = 700L
        const val HOLD_THRESHOLD_MS = 330L
    }
}
