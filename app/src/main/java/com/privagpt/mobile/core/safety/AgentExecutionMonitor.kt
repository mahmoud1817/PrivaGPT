package com.privagpt.mobile.core.safety

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicReference

data class AgentRuntimeStatus(
    val isRunning: Boolean = false,
    val step: Int = 0,
    val maxSteps: Int = 0,
    val statusText: String = "",
    val currentApp: String = "",
    val providerLabel: String = "",
    val isRemoteCloud: Boolean = false,
    val startedAtMs: Long = 0L,
    val lastAbortReason: String? = null
)

/**
 * Process-wide live status & 1-tap Emergency Stop coordinator.
 * Observed by MainActivity, FloatingAssistantOverlayService, and notifications
 * so the user ALWAYS sees when the assistant is acting and can halt it immediately.
 */
object AgentExecutionMonitor {

    private val _status = MutableStateFlow(AgentRuntimeStatus())
    val status: StateFlow<AgentRuntimeStatus> = _status.asStateFlow()

    private val stopCallback = AtomicReference<(() -> Unit)?>(null)
    private val autoStartedOverlay = MutableStateFlow(false)

    val wasOverlayAutoStarted: StateFlow<Boolean> = autoStartedOverlay.asStateFlow()

    fun registerStopHandler(handler: () -> Unit) {
        stopCallback.set(handler)
    }

    fun startRun(
        maxSteps: Int,
        statusText: String,
        providerLabel: String,
        isRemoteCloud: Boolean,
        onStop: (() -> Unit)? = null
    ) {
        if (onStop != null) {
            stopCallback.set(onStop)
        }
        _status.value = AgentRuntimeStatus(
            isRunning = true,
            step = 1,
            maxSteps = maxSteps,
            statusText = statusText,
            providerLabel = providerLabel,
            isRemoteCloud = isRemoteCloud,
            startedAtMs = System.currentTimeMillis(),
            lastAbortReason = null
        )
    }

    fun updateStep(step: Int, statusText: String, currentApp: String = _status.value.currentApp) {
        _status.update { prev ->
            if (!prev.isRunning) prev
            else prev.copy(step = step, statusText = statusText, currentApp = currentApp)
        }
    }

    fun markOverlayAutoStarted(auto: Boolean) {
        autoStartedOverlay.value = auto
    }

    fun finishRun() {
        stopCallback.set(null)
        _status.update { prev ->
            prev.copy(
                isRunning = false,
                statusText = ""
            )
        }
    }

    fun triggerEmergencyStop(reason: String = "Stopped by user") {
        val cb = stopCallback.getAndSet(null)
        _status.update { prev ->
            prev.copy(
                isRunning = false,
                statusText = reason,
                lastAbortReason = reason
            )
        }
        runCatching { cb?.invoke() }
    }
}
