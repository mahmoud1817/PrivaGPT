package com.privagpt.mobile.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

object ToolKind {
    const val BUILTIN = "BUILTIN"
    const val SHELL_TEMPLATE = "SHELL_TEMPLATE"
    const val INTENT_URI = "INTENT_URI"
}

@Entity(
    tableName = "tools",
    indices = [Index(value = ["name"], unique = true)]
)
data class ToolEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val description: String,
    val kind: String,
    val commandTemplate: String,
    val paramSchemaJson: String,
    val requiresConfirmation: Boolean = false,
    val enabled: Boolean = true,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "rag_documents")
data class RagDocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val sourceUri: String,
    val charCount: Int,
    val chunkCount: Int,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "rag_chunks",
    foreignKeys = [
        ForeignKey(
            entity = RagDocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["docId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["docId"])]
)
data class RagChunkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val docId: Long,
    val chunkIndex: Int,
    val content: String,
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val embeddingBytes: ByteArray,
    val tokenCount: Int,
    val sourcePage: Int? = null,
    val sourceParagraphIndex: Int? = null,
    @ColumnInfo(defaultValue = "") val searchContent: String = ""
)

/** Small persisted pieces of source paragraphs, independent of bounded AI chunks. */
@Entity(
    tableName = "rag_source_parts",
    primaryKeys = ["docId", "paragraphIndex", "partIndex"],
    foreignKeys = [ForeignKey(
        entity = RagDocumentEntity::class, parentColumns = ["id"], childColumns = ["docId"],
        onDelete = ForeignKey.CASCADE
    )]
)
data class RagSourcePartEntity(
    val docId: Long,
    val paragraphIndex: Int,
    val partIndex: Int,
    val text: String,
    val sourcePage: Int? = null
)

@Fts4(
    contentEntity = RagChunkEntity::class,
    tokenizer = androidx.room.FtsOptions.TOKENIZER_UNICODE61
)
@Entity(tableName = "rag_chunks_fts")
data class RagChunkFtsEntity(
    val content: String,
    val searchContent: String
)

@Entity(tableName = "audit_logs")
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val ts: Long = System.currentTimeMillis(),
    val mode: String,
    val actionName: String,
    val detail: String,
    val success: Boolean,
    val latencyMs: Long
)

@Entity(tableName = "chat_sessions")
data class ChatSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val engineMode: String,
    val modelLabel: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = ChatSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["sessionId"])]
)
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: Long,
    val role: String,
    val content: String,
    val modeLabel: String = "",
    val modelLabel: String = "",
    val tokensPerSec: Double? = null,
    val latencyMs: Long = 0L,
    val hasScreenContext: Boolean = false,
    val hasRagContext: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "0") val hasImageAttachment: Boolean = false,
    val documentAttachmentName: String? = null
)
