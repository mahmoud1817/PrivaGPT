package com.privagpt.mobile.data.db

import com.privagpt.mobile.features.memory.ChatMemoryPolicy
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ToolDao {
    @Query("SELECT * FROM tools ORDER BY kind ASC, id ASC")
    fun observeAll(): Flow<List<ToolEntity>>

    @Query("SELECT * FROM tools WHERE enabled = 1 ORDER BY kind ASC, id ASC")
    suspend fun getEnabledOnce(): List<ToolEntity>

    @Query("SELECT * FROM tools WHERE name = :name LIMIT 1")
    suspend fun findByName(name: String): ToolEntity?

    @Query("SELECT * FROM tools WHERE lower(trim(name)) = lower(trim(:name)) LIMIT 1")
    suspend fun findByNameIgnoreCase(name: String): ToolEntity?

    @Query("SELECT COUNT(*) FROM tools")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(tool: ToolEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertStrict(tool: ToolEntity): Long

    @Transaction
    suspend fun upsertCustomTool(tool: ToolEntity): Long {
        require(tool.kind != ToolKind.BUILTIN) { "Custom tool cannot use BUILTIN kind" }
        val existing = findByNameIgnoreCase(tool.name)
        if (existing != null) {
            if (existing.kind == ToolKind.BUILTIN) {
                throw IllegalArgumentException("Cannot overwrite built-in tool '${existing.name}'")
            }
            update(tool.copy(id = existing.id))
            return existing.id
        }
        return insertStrict(tool)
    }

    @Update
    suspend fun update(tool: ToolEntity)

    @Query("DELETE FROM tools WHERE id = :id AND kind != 'BUILTIN'")
    suspend fun deleteCustom(id: Long)
}

internal const val RAG_FTS_RANK = """
    CASE WHEN :phrase != '' AND (instr(lower(candidate.content), :phrase) > 0 OR instr(candidate.searchContent, :phrase) > 0) THEN 7 ELSE 0 END +
    CASE WHEN substr(:alt1, 1, 2) = '*[' THEN
        CASE WHEN (' ' || candidate.content || ' ') GLOB :alt1 THEN 8 ELSE 0 END
    WHEN :term1 != '' AND (instr(lower(candidate.content), :term1) > 0 OR instr(candidate.searchContent, :term1) > 0 OR (:alt1 != '' AND (instr(lower(candidate.content), :alt1) > 0 OR instr(candidate.searchContent, :alt1) > 0))) THEN 1 ELSE 0 END +
    CASE WHEN substr(:alt2, 1, 2) = '*[' THEN
        CASE WHEN (' ' || candidate.content || ' ') GLOB :alt2 THEN 8 ELSE 0 END
    WHEN :term2 != '' AND (instr(lower(candidate.content), :term2) > 0 OR instr(candidate.searchContent, :term2) > 0 OR (:alt2 != '' AND (instr(lower(candidate.content), :alt2) > 0 OR instr(candidate.searchContent, :alt2) > 0))) THEN 1 ELSE 0 END +
    CASE WHEN substr(:alt3, 1, 2) = '*[' THEN
        CASE WHEN (' ' || candidate.content || ' ') GLOB :alt3 THEN 8 ELSE 0 END
    WHEN :term3 != '' AND (instr(lower(candidate.content), :term3) > 0 OR instr(candidate.searchContent, :term3) > 0 OR (:alt3 != '' AND (instr(lower(candidate.content), :alt3) > 0 OR instr(candidate.searchContent, :alt3) > 0))) THEN 1 ELSE 0 END +
    CASE WHEN substr(:alt4, 1, 2) = '*[' THEN
        CASE WHEN (' ' || candidate.content || ' ') GLOB :alt4 THEN 8 ELSE 0 END
    WHEN :term4 != '' AND (instr(lower(candidate.content), :term4) > 0 OR instr(candidate.searchContent, :term4) > 0 OR (:alt4 != '' AND (instr(lower(candidate.content), :alt4) > 0 OR instr(candidate.searchContent, :alt4) > 0))) THEN 1 ELSE 0 END +
    CASE WHEN substr(:alt5, 1, 2) = '*[' THEN
        CASE WHEN (' ' || candidate.content || ' ') GLOB :alt5 THEN 8 ELSE 0 END
    WHEN :term5 != '' AND (instr(lower(candidate.content), :term5) > 0 OR instr(candidate.searchContent, :term5) > 0 OR (:alt5 != '' AND (instr(lower(candidate.content), :alt5) > 0 OR instr(candidate.searchContent, :alt5) > 0))) THEN 1 ELSE 0 END +
    CASE WHEN substr(:alt6, 1, 2) = '*[' THEN
        CASE WHEN (' ' || candidate.content || ' ') GLOB :alt6 THEN 8 ELSE 0 END
    WHEN :term6 != '' AND (instr(lower(candidate.content), :term6) > 0 OR instr(candidate.searchContent, :term6) > 0 OR (:alt6 != '' AND (instr(lower(candidate.content), :alt6) > 0 OR instr(candidate.searchContent, :alt6) > 0))) THEN 1 ELSE 0 END
"""

data class RankedRagChunk(
    @androidx.room.Embedded val chunk: RagChunkEntity,
    val lexicalRank: Int,
)

@Dao
interface RagDao {
    @Query("SELECT * FROM rag_documents ORDER BY createdAtMs DESC")
    fun observeDocuments(): Flow<List<RagDocumentEntity>>

    @Query("SELECT * FROM rag_documents")
    suspend fun getAllDocumentsOnce(): List<RagDocumentEntity>

    @Query("SELECT * FROM rag_documents WHERE id = :docId LIMIT 1")
    suspend fun getDocumentById(docId: Long): RagDocumentEntity?

    @Query("SELECT * FROM rag_chunks WHERE docId = :docId ORDER BY chunkIndex ASC")
    suspend fun getChunksForDocument(docId: Long): List<RagChunkEntity>

    @Query("SELECT * FROM rag_documents WHERE sourceUri = :sourceUri ORDER BY createdAtMs DESC, id DESC")
    suspend fun getDocumentsForSource(sourceUri: String): List<RagDocumentEntity>

    @Transaction
    suspend fun attachOriginalParagraphsIfUnchanged(
        sourceUri: String, expectedChunks: List<String>, sourceParts: List<RagSourcePartEntity>
    ): Long? {
        if (expectedChunks.isEmpty() || sourceParts.isEmpty()) return null
        for (doc in getDocumentsForSource(sourceUri)) {
            if (doc.chunkCount != expectedChunks.size) continue
            if (getChunksForDocument(doc.id).map { it.content } != expectedChunks) continue
            val proposed = sourceParts.map { it.copy(docId = doc.id) }
            val existing = getSourceParts(doc.id)
            if (existing == proposed) return doc.id
            if (existing.isNotEmpty()) continue
            insertSourceParts(proposed)
            return doc.id
        }
        return null
    }

    @Insert
    suspend fun insertDocument(doc: RagDocumentEntity): Long

    @Insert
    suspend fun insertChunks(chunks: List<RagChunkEntity>)

    @Insert
    suspend fun insertSourceParts(parts: List<RagSourcePartEntity>)

    @Query("SELECT * FROM rag_source_parts WHERE docId = :docId ORDER BY paragraphIndex, partIndex")
    suspend fun getSourceParts(docId: Long): List<RagSourcePartEntity>

    @Transaction
    suspend fun insertIndexedDocument(
        document: RagDocumentEntity, chunks: List<RagChunkEntity>, sourceParts: List<RagSourcePartEntity>
    ): Long {
        val id = insertDocument(document)
        insertChunks(chunks.map { it.copy(docId = id) })
        insertSourceParts(sourceParts.map { it.copy(docId = id) })
        return id
    }

    @Query("SELECT MAX(id) FROM rag_documents")
    suspend fun latestDocumentId(): Long?

    @Query("SELECT * FROM rag_documents WHERE id > :after AND id <= :through ORDER BY id LIMIT 1")
    suspend fun nextDocument(after: Long, through: Long): RagDocumentEntity?

    @Query("SELECT DISTINCT paragraphIndex FROM rag_source_parts WHERE docId = :docId AND paragraphIndex > :after ORDER BY paragraphIndex LIMIT :limit")
    suspend fun paragraphIndices(docId: Long, after: Long, limit: Int): List<Int>

    @Query("SELECT * FROM rag_source_parts WHERE docId = :docId AND paragraphIndex = :paragraph ORDER BY partIndex")
    suspend fun paragraphParts(docId: Long, paragraph: Int): List<RagSourcePartEntity>

    @Query("SELECT * FROM rag_chunks WHERE docId = :docId AND id > :after ORDER BY id LIMIT :limit")
    suspend fun nextLegacyChunks(docId: Long, after: Long, limit: Int): List<RagChunkEntity>

    @Query("SELECT * FROM rag_chunks ORDER BY id LIMIT :limit")
    suspend fun sampleChunks(limit: Int): List<RagChunkEntity>

    @Query("SELECT * FROM rag_chunks WHERE docId IN (:docIds) ORDER BY id LIMIT :limit")
    suspend fun sampleChunksInDocuments(docIds: List<Long>, limit: Int): List<RagChunkEntity>

    // Collapse exact text after applying scope, before any repeated hit can spend the candidate budget.
    // MIN(id) selects an existing citation row; neither the index nor any source paragraphs are removed.
    @Query(
        """
        SELECT rag_chunks.*, ranked.lexicalRank FROM (
            SELECT MIN(candidate.id) AS candidateId,
                   (""" + RAG_FTS_RANK + """) AS lexicalRank
            FROM rag_chunks_fts
            CROSS JOIN rag_chunks AS candidate ON candidate.id = rag_chunks_fts.rowid
            WHERE rag_chunks_fts MATCH :ftsQuery
            GROUP BY candidate.content COLLATE BINARY
            ORDER BY lexicalRank DESC, candidateId ASC
            LIMIT :limit
        ) AS ranked
        JOIN rag_chunks ON rag_chunks.id = ranked.candidateId
        ORDER BY ranked.lexicalRank DESC, rag_chunks.id ASC
        """
    )
    suspend fun searchRankedFts(
        ftsQuery: String, limit: Int, phrase: String,
        term1: String, alt1: String,
        term2: String, alt2: String,
        term3: String, alt3: String,
        term4: String, alt4: String,
        term5: String, alt5: String,
        term6: String, alt6: String,
    ): List<RankedRagChunk>

    @Query(
        """
        SELECT rag_chunks.*, ranked.lexicalRank FROM (
            SELECT MIN(candidate.id) AS candidateId,
                   (""" + RAG_FTS_RANK + """) AS lexicalRank
            FROM rag_chunks_fts
            CROSS JOIN rag_chunks AS candidate ON candidate.id = rag_chunks_fts.rowid
            WHERE rag_chunks_fts MATCH :ftsQuery AND candidate.docId IN (:docIds)
            GROUP BY candidate.content COLLATE BINARY
            ORDER BY lexicalRank DESC, candidateId ASC
            LIMIT :limit
        ) AS ranked
        JOIN rag_chunks ON rag_chunks.id = ranked.candidateId
        ORDER BY ranked.lexicalRank DESC, rag_chunks.id ASC
        """
    )
    suspend fun searchRankedFtsInDocuments(
        ftsQuery: String, docIds: List<Long>, limit: Int, phrase: String,
        term1: String, alt1: String,
        term2: String, alt2: String,
        term3: String, alt3: String,
        term4: String, alt4: String,
        term5: String, alt5: String,
        term6: String, alt6: String,
    ): List<RankedRagChunk>

    @Query("DELETE FROM rag_documents WHERE id = :docId")
    suspend fun deleteDocument(docId: Long)

    @Query("SELECT COUNT(*) FROM rag_chunks")
    suspend fun chunkCount(): Int
}

@Dao
interface AuditDao {
    @Query("SELECT * FROM audit_logs ORDER BY ts DESC LIMIT 80")
    fun observeRecent(): Flow<List<AuditLogEntity>>

    @Insert
    suspend fun insert(log: AuditLogEntity)

    @Query("DELETE FROM audit_logs WHERE id NOT IN (SELECT id FROM audit_logs ORDER BY ts DESC, id DESC LIMIT :keepCount)")
    suspend fun trimToLatest(keepCount: Int = 500)

    @Transaction
    suspend fun appendBounded(log: AuditLogEntity, keepCount: Int = 500) {
        insert(log)
        trimToLatest(keepCount)
    }

    @Query("DELETE FROM audit_logs")
    suspend fun clear()
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_sessions WHERE EXISTS (SELECT 1 FROM chat_messages WHERE chat_messages.sessionId = chat_sessions.id) ORDER BY updatedAtMs DESC")
    fun observeSessions(): Flow<List<ChatSessionEntity>>

    @Insert
    suspend fun insertSession(session: ChatSessionEntity): Long

    @Query("UPDATE chat_sessions SET title = :title, updatedAtMs = :updatedAtMs, engineMode = :engineMode, modelLabel = :modelLabel WHERE id = :sessionId")
    suspend fun updateSessionMetadata(
        sessionId: Long,
        title: String,
        engineMode: String,
        modelLabel: String,
        updatedAtMs: Long
    )

    @Query("DELETE FROM chat_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: Long)

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY id ASC")
    fun observeMessages(sessionId: Long): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY id ASC")
    suspend fun getMessagesOnce(sessionId: Long): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId AND id < :beforeId ORDER BY id DESC LIMIT :limit")
    suspend fun getMessageTailBefore(sessionId: Long, beforeId: Long, limit: Int): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY id DESC LIMIT 2")
    suspend fun getLatestExchangeRows(sessionId: Long): List<ChatMessageEntity>

    @Query("SELECT content FROM chat_messages WHERE sessionId = :sessionId AND role = 'user' ORDER BY id ASC LIMIT 1")
    suspend fun firstUserContent(sessionId: Long): String?

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId AND role = 'user' AND id < :beforeId ORDER BY id DESC LIMIT 1")
    suspend fun previousUserBefore(sessionId: Long, beforeId: Long): ChatMessageEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM chat_messages WHERE sessionId = :sessionId AND id = :messageId AND role = 'assistant')")
    suspend fun hasAssistantMessage(sessionId: Long, messageId: Long): Boolean

    @Insert
    suspend fun insertMessage(message: ChatMessageEntity): Long

    @Query("UPDATE chat_messages SET modeLabel = '" + ChatMemoryPolicy.TAINTED_REPLY_MODE + "' WHERE id = :messageId AND sessionId = :sessionId AND role = 'assistant'")
    suspend fun markLocalMemoryReply(sessionId: Long, messageId: Long): Int

    @Query("UPDATE chat_messages SET content = :content, modeLabel = CASE WHEN modeLabel = '" + ChatMemoryPolicy.TAINTED_REPLY_MODE + "' THEN modeLabel ELSE :modeLabel END, modelLabel = :modelLabel, tokensPerSec = :tokensPerSec, latencyMs = :latencyMs WHERE id = :messageId")
    suspend fun updateMessage(
        messageId: Long,
        content: String,
        modeLabel: String,
        modelLabel: String,
        tokensPerSec: Double?,
        latencyMs: Long
    )

    @Query("DELETE FROM chat_messages WHERE id = :messageId")
    suspend fun deleteMessage(messageId: Long)

    @Query(
        """
        DELETE FROM chat_messages
        WHERE sessionId = :sessionId AND id = :messageId AND role = 'assistant'
          AND trim(content, char(9, 10, 11, 12, 13, 32, 160)) = ''
        """
    )
    suspend fun deleteEmptyAssistantPlaceholder(sessionId: Long, messageId: Long): Int

    @Query("DELETE FROM chat_messages WHERE sessionId = :sessionId")
    suspend fun clearSessionMessages(sessionId: Long)
}
