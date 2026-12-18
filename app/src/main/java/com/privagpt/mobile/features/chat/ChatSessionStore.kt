package com.privagpt.mobile.features.chat

import androidx.room.withTransaction
import com.privagpt.mobile.ai.common.ChatTurn
import com.privagpt.mobile.data.db.ChatSessionEntity
import com.privagpt.mobile.data.db.PrivaDatabase

/** Persistence for session creation and per-message action receipts. */
internal class ChatSessionStore(private val database: PrivaDatabase) {
    suspend fun createSession(title: String, modeLabel: String, selectedModel: String, now: Long): Long =
        database.chatDao().insertSession(
            ChatSessionEntity(title = title, engineMode = modeLabel, modelLabel = selectedModel,
                createdAtMs = now, updatedAtMs = now)
        )

    suspend fun appendApprovalOutcome(sessionId: Long, messageId: Long, note: String) {
        database.withTransaction {
            val dao = database.chatDao()
            val message = dao.getMessagesOnce(sessionId).firstOrNull { it.id == messageId && it.role == ChatTurn.ASSISTANT }
                ?: return@withTransaction
            // Re-read inside the transaction: approvals may finish out of order.
            val combined = listOf(message.content, note).filter(String::isNotBlank).joinToString("\n\n")
            dao.updateMessage(
                messageId = message.id, content = combined, modeLabel = message.modeLabel,
                modelLabel = "Confirmed Action", tokensPerSec = message.tokensPerSec, latencyMs = message.latencyMs
            )
        }
    }
}
