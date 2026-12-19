package com.privagpt.mobile.features.chat

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal const val NEW_CHAT_DRAFT = 0L
internal const val MAX_CHAT_DRAFT_LENGTH = 2_000
internal const val MAX_CHAT_DRAFT_COUNT = 12
internal const val MAX_TOTAL_DRAFT_CHARS = 16_000

internal fun boundedChatDrafts(current: Map<Long, String>, sessionId: Long?, text: String): Map<Long, String> {
    val key = sessionId ?: NEW_CHAT_DRAFT
    val drafts = LinkedHashMap(current)
    drafts.remove(key)
    if (text.isNotEmpty()) {
        // Don't split an emoji surrogate pair at the size limit.
        val end = MAX_CHAT_DRAFT_LENGTH.coerceAtMost(text.length)
        val safeEnd = if (end < text.length && Character.isHighSurrogate(text[end - 1])) end - 1 else end
        drafts[key] = text.take(safeEnd)
    }
    while (drafts.size > MAX_CHAT_DRAFT_COUNT) drafts.remove(drafts.keys.first())
    var totalChars = drafts.values.sumOf { it.length }
    while (totalChars > MAX_TOTAL_DRAFT_CHARS && drafts.size > 1) {
        val oldestKey = drafts.keys.firstOrNull { it != key } ?: break
        totalChars -= drafts.remove(oldestKey)?.length ?: 0
    }
    return drafts
}

/** Activity saved state only. No Room rows, attached content, conversation transcript, URL, model path or API key. */
internal class ChatSessionState(private val handle: SavedStateHandle) {
    var activeSessionId: Long?
        get() = handle.get<Long>("chat.active.id")?.takeIf { it > 0 }
        set(value) { handle["chat.active.id"] = value ?: NEW_CHAT_DRAFT }

    var useConversationContext: Boolean
        get() = handle.get<Boolean>("chat.context.enabled") ?: false
        set(value) { handle["chat.context.enabled"] = value }

    private val _drafts = MutableStateFlow(readDrafts())
    val drafts = _drafts.asStateFlow()

    private fun readDrafts(): Map<Long, String> {
        val bundle = handle.get<Bundle>("chat.drafts") ?: return emptyMap()
        return bundle.keySet().filter { it.toLongOrNull() != null }.sortedBy { bundle.getLong("order:$it", Long.MAX_VALUE) }.fold(emptyMap()) { acc, raw ->
            val key = raw.toLongOrNull()?.takeIf { it >= 0 } ?: return@fold acc
            boundedChatDrafts(acc, key, bundle.getString(raw).orEmpty())
        }
    }

    fun setDraft(sessionId: Long?, text: String) {
        val next = boundedChatDrafts(_drafts.value, sessionId, text)
        _drafts.value = next
        handle["chat.drafts"] = Bundle().apply {
            next.entries.forEachIndexed { index, (id, value) ->
                putString(id.toString(), value)
                putLong("order:$id", index.toLong())
            }
        }
    }

    fun draftFor(sessionId: Long?) = _drafts.value[sessionId ?: NEW_CHAT_DRAFT].orEmpty()

    private var records = readRecords()

    private fun readRecords(): Map<Long, ChatRetryCheckpoint> {
        val bundle = handle.get<Bundle>("chat.retry") ?: return emptyMap()
        return bundle.keySet().filter { it.toLongOrNull() != null }.sortedBy { bundle.getLong("order:$it", Long.MAX_VALUE) }
            .mapNotNull { key -> bundle.getBundle(key)?.let(ChatRetryCheckpoint::fromBundle) }
            .takeLast(MAX_CHAT_DRAFT_COUNT).associateBy { it.sessionId }
    }

    fun retryFor(sessionId: Long) = records[sessionId]

    fun setRetry(sessionId: Long, checkpoint: ChatRetryCheckpoint?) {
        val next = LinkedHashMap(records)
        next.remove(sessionId)
        if (checkpoint != null) next[sessionId] = checkpoint
        while (next.size > MAX_CHAT_DRAFT_COUNT) next.remove(next.keys.first())
        records = next
        handle["chat.retry"] = Bundle().apply {
            next.values.forEachIndexed { index, value ->
                putBundle(value.sessionId.toString(), value.toBundle())
                putLong("order:${value.sessionId}", index.toLong())
            }
        }
    }
}
