package com.privagpt.mobile.features.chat

import com.privagpt.mobile.ai.common.ChatTurn
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.data.db.ChatMessageEntity
import com.privagpt.mobile.features.memory.ChatMemoryPolicy
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private const val PAPERCLIP = "\uD83D\uDCCE"

// Old builds used a visual prefix, not a persisted image field. Keep exact historical UTF-8
// misdecodings as escaped fixture values, never as corrupted source text.
private val LEGACY_IMAGE_MARKERS = listOf(
    PAPERCLIP,
    "\u00F0\u009F\u0093\u008E", // UTF-8 read as ISO-8859-1
    "\u00F0\u0178\u201C\u017D", // UTF-8 read as Windows-1252
    "\u00C3\u00B0\u00C2\u009F\u00C2\u0093\u00C2\u008E",
    "\u00C3\u00B0\u00C2\u0178\u00C2\u201C\u00C2\u017D",
    "\u00C3\u00B0\u00C5\u00B8\u00E2\u0080\u009C\u00C5\u00BD",
    "\u00C3\u00B0\u00C5\u00B8\u00E2\u20AC\u0153\u00C5\u00BD",
)

private fun legacyImagePrefix(message: ChatMessageEntity): String? {
    if (message.role != ChatTurn.USER) return null
    return LEGACY_IMAGE_MARKERS.firstOrNull { marker ->
        // Old UI wrote a marker then a space. Exact matching avoids classifying ordinary text
        // that happens to contain or quote a paperclip or part of an encoding sequence.
        message.content.startsWith(marker) &&
            (message.content.length == marker.length || message.content[marker.length].isWhitespace())
    }
}

internal fun hasStoredImageAttachment(message: ChatMessageEntity): Boolean =
    message.hasImageAttachment || legacyImagePrefix(message) != null

internal fun hasStoredRetryAttachment(message: ChatMessageEntity): Boolean =
    message.documentAttachmentName != null || message.hasScreenContext || hasStoredImageAttachment(message)

internal fun isPrivateRollingHistorySource(message: ChatMessageEntity): Boolean =
    message.documentAttachmentName != null || message.hasScreenContext || message.hasRagContext || hasStoredImageAttachment(message)

/** Do not reintroduce image prompts or their replies as text after the image grant ends. */
internal fun withoutImageTurns(messages: List<ChatMessageEntity>): List<ChatMessageEntity> {
    var previousUserAttachedImage = false
    var previousSession: Long? = null
    return messages.filter { message ->
        if (message.sessionId != previousSession) previousUserAttachedImage = false
        previousSession = message.sessionId
        if (message.documentAttachmentName != null) {
            if (message.role == ChatTurn.USER) previousUserAttachedImage = true
            return@filter false
        }
        when (message.role) {
            ChatTurn.USER -> {
                previousUserAttachedImage = hasStoredImageAttachment(message)
                !previousUserAttachedImage
            }
            ChatTurn.ASSISTANT -> !message.hasImageAttachment && !previousUserAttachedImage
            else -> !message.hasImageAttachment
        }
    }
}

/** Automatic history for an outbound route must come from original cloud-only
 * exchanges, never a local reply derived from screen, image or file context. */
internal fun cloudEligibleHistory(messages: List<ChatMessageEntity>): List<ChatMessageEntity> {
    var user: ChatMessageEntity? = null
    fun allowed(row: ChatMessageEntity): Boolean =
        row.modeLabel == PreferredAiMode.CLOUD_OPENAI.title && !isPrivateRollingHistorySource(row)
    return messages.filter { row ->
        when (row.role) {
            ChatTurn.USER -> {
                user = row
                allowed(row)
            }
            ChatTurn.ASSISTANT -> {
                val prompt = user
                prompt != null && prompt.sessionId == row.sessionId && allowed(prompt) && allowed(row)
            }
            else -> false
        }
    }
}

/** Preserve the visible paperclip without storing it in the new prompt or modifying old rows. */
internal fun storedChatDisplayText(message: ChatMessageEntity): String {
    if (message.role != ChatTurn.USER) return message.content
    message.documentAttachmentName?.let { return "$PAPERCLIP $it\n${message.content}" }
    if (message.hasImageAttachment) return "$PAPERCLIP ${message.content}"
    val prefix = legacyImagePrefix(message) ?: return message.content
    return PAPERCLIP + message.content.removePrefix(prefix)
}

/** Bounded window; keyset pages are descending. Look back to a preceding user only at page boundaries. */
internal suspend fun boundedChatHistory(
    beforeId: Long, maxTurns: Int,
    loadTail: suspend (Long, Int) -> List<ChatMessageEntity>,
    loadPreviousUser: suspend (Long) -> ChatMessageEntity?,
    externalRoute: Boolean = false,
): List<ChatMessageEntity> {
    val newestFirst = ArrayList<ChatMessageEntity>(maxTurns)
    var cursor = beforeId
    val pageSize = 32
    // Privacy filtering can reject every row in very old sessions. Bound both main
    // queries and the optional preceding-user lookups, independently of accepted turns.
    repeat(16) {
        if (newestFirst.size >= maxTurns) return newestFirst
        currentCoroutineContext().ensureActive()
        val page = loadTail(cursor, pageSize).asReversed()
        val oldest = page.firstOrNull() ?: return newestFirst
        // Legacy image replies must not become ordinary text when their user row is on an older page.
        val previousUser = if (oldest.role == ChatTurn.USER) null else loadPreviousUser(oldest.id)
        val chronological = if (previousUser == null) page else listOf(previousUser) + page
        val eligible = if (externalRoute) cloudEligibleHistory(chronological) else withoutImageTurns(chronological)
        eligible.asReversed().asSequence()
            .filter { it.id >= oldest.id && it.content.isNotBlank() }
            .filter { ChatMemoryPolicy.retainedInAutomaticHistory(it.modeLabel) }
            .take(maxTurns - newestFirst.size)
            .forEach(newestFirst::add)
        if (page.size < pageSize || oldest.id >= cursor) return newestFirst
        cursor = oldest.id
    }
    return newestFirst
}
