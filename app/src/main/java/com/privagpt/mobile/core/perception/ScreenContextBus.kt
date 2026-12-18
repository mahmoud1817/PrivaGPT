package com.privagpt.mobile.core.perception

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-process reactive cache for the latest screen snapshot inside the main UI process.
 * Cross-process snapshots from `:core` VoiceInteractionSession arrive via Intent extras
 * and immediately update this bus.
 */
object ScreenContextBus {
    private val _latestSnapshot = MutableStateFlow<ScreenSnapshot?>(null)
    val latestSnapshot: StateFlow<ScreenSnapshot?> = _latestSnapshot.asStateFlow()

    fun publish(snapshot: ScreenSnapshot) {
        _latestSnapshot.value = snapshot
    }

    /**
     * Never invent a screen when capture is unavailable. A fabricated UI context is especially
     * dangerous here because the agent can use it to make decisions or take actions.
     */
    fun unavailableSnapshot(): ScreenSnapshot = ScreenSnapshot(
        pkg = "unknown",
        title = "Screen capture unavailable",
        ts = System.currentTimeMillis(),
        extractionMs = 0L,
        source = ScreenSource.ASSIST_STRUCTURE,
        nodes = emptyList()
    )
}
