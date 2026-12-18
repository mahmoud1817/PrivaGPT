package com.privagpt.mobile.features.chat

import android.os.Bundle
import com.privagpt.mobile.core.hardware.PreferredAiMode
import java.security.MessageDigest

internal fun chatRouteIdentity(value: String): String =
    MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

internal data class ChatRetryCheckpoint(
    val sessionId: Long,
    val userId: Long,
    val replyId: Long,
    val mode: PreferredAiMode,
    val backendMode: PreferredAiMode?,
    val backendIdentity: String,
    val historyIdentity: String,
    val includeHistory: Boolean,
    val attachWeb: Boolean,
    val attachRag: Boolean,
    val hadAttachment: Boolean,
    val localMemoryFingerprint: String? = null,
) {
    fun matches(session: Long, userMessage: Long, reply: Long) =
        sessionId == session && userId == userMessage && replyId == reply

    fun toBundle() = Bundle().apply {
        putLong("s", sessionId); putLong("u", userId); putLong("r", replyId)
        putString("m", mode.name); putString("frozen_backend", backendMode?.name); putString("b", backendIdentity)
        putString("history_id", historyIdentity)
        putBoolean("h", includeHistory); putBoolean("w", attachWeb)
        putBoolean("f", attachRag); putBoolean("a", hadAttachment)
        putString("local_memory_id", localMemoryFingerprint)
    }

    companion object {
        fun fromBundle(data: Bundle): ChatRetryCheckpoint? {
            val modeId = data.getString("m") ?: return null
            val mode = PreferredAiMode.entries.firstOrNull { it.name == modeId } ?: return null
            val identity = data.getString("b")?.takeIf { it.length == 64 } ?: return null
            val historyId = data.getString("history_id")?.takeIf { it.length == 64 } ?: return null
            val backendMode = PreferredAiMode.entries.firstOrNull { it.name == data.getString("frozen_backend") }
            val s = data.getLong("s").takeIf { it > 0 } ?: return null
            val u = data.getLong("u").takeIf { it > 0 } ?: return null
            val r = data.getLong("r").takeIf { it > u } ?: return null
            if (listOf("h", "w", "f", "a").any { !data.containsKey(it) }) return null
            val memoryId = data.getString("local_memory_id")
            if (memoryId != null && (!memoryId.matches(Regex("[a-f0-9]{64}")) || backendMode != PreferredAiMode.LOCAL_GGUF)) return null
            return ChatRetryCheckpoint(s, u, r, mode, backendMode, identity, historyId, data.getBoolean("h"),
                data.getBoolean("w"), data.getBoolean("f"), data.getBoolean("a"), memoryId)
        }
    }
}

enum class ChatRetryGate { ALLOW, CONFIRM_WEB, FRESH_REQUEST, NEW_ATTACHMENT, ACTION_BLOCKED, ROUTE_CHANGED }

internal fun retryGate(
    checkpoint: ChatRetryCheckpoint?,
    sessionId: Long, userId: Long, replyId: Long,
    hasAttachment: Boolean, isAction: Boolean,
    currentBackendIdentity: String?,
    confirmedWeb: Boolean,
): ChatRetryGate = when {
    hasAttachment || checkpoint?.hadAttachment == true -> ChatRetryGate.NEW_ATTACHMENT
    isAction -> ChatRetryGate.ACTION_BLOCKED
    checkpoint == null || !checkpoint.matches(sessionId, userId, replyId) ||
        checkpoint.backendMode !in listOf(PreferredAiMode.LOCAL_GGUF, PreferredAiMode.CLOUD_OPENAI) -> ChatRetryGate.FRESH_REQUEST
    checkpoint.attachRag && checkpoint.backendMode == PreferredAiMode.CLOUD_OPENAI -> ChatRetryGate.FRESH_REQUEST
    currentBackendIdentity == null || checkpoint.backendIdentity != currentBackendIdentity -> ChatRetryGate.ROUTE_CHANGED
    checkpoint.attachWeb && !confirmedWeb -> ChatRetryGate.CONFIRM_WEB
    else -> ChatRetryGate.ALLOW
}
