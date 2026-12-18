package com.privagpt.mobile.features.chat

import com.privagpt.mobile.ai.common.ChatTurn
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.data.db.ChatMessageEntity

internal fun cloudChatReady(endpointValid: Boolean, hasKey: Boolean, model: String, keyOptional: Boolean): Boolean =
    endpointValid && model.isNotBlank() && (hasKey || keyOptional)

internal fun chatModelReady(
    mode: PreferredAiMode,
    localReady: Boolean,
    cloudReady: Boolean,
): Boolean = when (mode) {
    PreferredAiMode.LOCAL_GGUF -> localReady
    PreferredAiMode.CLOUD_OPENAI -> cloudReady
    PreferredAiMode.HYBRID_LOCAL_CLOUD -> localReady || cloudReady
}

internal fun conversationHistory(include: Boolean, messages: List<ChatTurn>): List<ChatTurn> =
    if (!include) emptyList() else messages.filter { it.content.isNotBlank() }.takeLast(8)

/** Retry only the latest complete pair, so a missing or newer turn isn't overwritten. */
internal fun retryExchange(messages: List<ChatMessageEntity>): Pair<ChatMessageEntity, ChatMessageEntity>? {
    val assistant = messages.lastOrNull()?.takeIf { it.role == ChatTurn.ASSISTANT } ?: return null
    val user = messages.getOrNull(messages.lastIndex - 1)?.takeIf {
        it.role == ChatTurn.USER && it.sessionId == assistant.sessionId
    } ?: return null
    return user to assistant
}
