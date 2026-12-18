package com.privagpt.mobile.core.safety

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ToolApprovalStatus { PENDING, RUNNING, COMPLETED, DENIED, CANCELLED, INTERRUPTED }

data class ToolApprovalResult(val success: Boolean, val output: String, val latencyMs: Long)

data class ToolApproval<T>(
    val messageId: Long,
    val actionId: Long,
    val call: T,
    val reason: String,
    val status: ToolApprovalStatus = ToolApprovalStatus.PENDING,
    val result: ToolApprovalResult? = null
)

/**
 * Process-memory consent ledger. A caller must use the proposal returned by [claim],
 * never tool parameters supplied by a click handler. Only the exact message/action pair
 * can transition once; identical proposals remain independent entries.
 */
internal class ToolApprovalQueue<T> {
    private val mutex = Any()
    private var nextActionId = 1L
    private val entries = MutableStateFlow<List<ToolApproval<T>>>(emptyList())
    val state: StateFlow<List<ToolApproval<T>>> = entries.asStateFlow()

    fun enqueue(messageId: Long, call: T, reason: String = ""): ToolApproval<T> = synchronized(mutex) {
        ToolApproval(messageId, nextActionId++, call, reason).also {
            entries.value = entries.value + it
        }
    }

    fun claim(messageId: Long, actionId: Long): ToolApproval<T>? =
        transition(messageId, actionId, ToolApprovalStatus.PENDING, ToolApprovalStatus.RUNNING)

    fun deny(messageId: Long, actionId: Long): ToolApproval<T>? =
        transition(messageId, actionId, ToolApprovalStatus.PENDING, ToolApprovalStatus.DENIED)

    fun finish(messageId: Long, actionId: Long, outcome: ToolApprovalResult): ToolApproval<T>? =
        transition(messageId, actionId, ToolApprovalStatus.RUNNING, ToolApprovalStatus.COMPLETED, outcome)

    fun interrupt(messageId: Long, actionId: Long): ToolApproval<T>? =
        transition(messageId, actionId, ToolApprovalStatus.RUNNING, ToolApprovalStatus.INTERRUPTED)

    fun isRunning(messageId: Long, actionId: Long): Boolean = entries.value.any {
        it.messageId == messageId && it.actionId == actionId && it.status == ToolApprovalStatus.RUNNING
    }

    fun cancelPending(messageId: Long? = null) = synchronized(mutex) {
        entries.value = entries.value.map {
            if (it.status == ToolApprovalStatus.PENDING && (messageId == null || messageId == it.messageId)) {
                it.copy(status = ToolApprovalStatus.CANCELLED)
            } else it
        }
    }

    fun removeMessage(messageId: Long) = synchronized(mutex) {
        entries.value = entries.value.filterNot { it.messageId == messageId }
    }

    fun clear() = synchronized(mutex) {
        // Do not reset the action nonce; delayed callbacks must not match a future proposal.
        entries.value = emptyList()
    }

    private fun transition(
        messageId: Long,
        actionId: Long,
        from: ToolApprovalStatus,
        to: ToolApprovalStatus,
        result: ToolApprovalResult? = null
    ): ToolApproval<T>? = synchronized(mutex) {
        val values = entries.value
        val index = values.indexOfFirst { it.messageId == messageId && it.actionId == actionId && it.status == from }
        if (index < 0) return@synchronized null
        val next = values[index].copy(status = to, result = result)
        entries.value = values.toMutableList().apply { set(index, next) }
        next
    }
}
