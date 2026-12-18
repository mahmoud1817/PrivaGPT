package com.privagpt.mobile.features.memory

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "personal_memory_facts")
data class PersonalMemoryFact(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
)

@Dao
abstract class PersonalMemoryDao {
    @Query("SELECT * FROM personal_memory_facts ORDER BY id DESC")
    abstract fun observeFacts(): Flow<List<PersonalMemoryFact>>

    @Query("SELECT * FROM personal_memory_facts ORDER BY id DESC LIMIT 6")
    abstract suspend fun latestChatFacts(): List<PersonalMemoryFact>

    @Query("SELECT COUNT(*) FROM personal_memory_facts")
    protected abstract suspend fun countFacts(): Int

    @Insert
    protected abstract suspend fun insertFact(fact: PersonalMemoryFact): Long

    @Query("UPDATE personal_memory_facts SET text = :text WHERE id = :id")
    protected abstract suspend fun updateFact(id: Long, text: String): Int

    @Query("DELETE FROM personal_memory_facts WHERE id = :id")
    abstract suspend fun deleteFact(id: Long): Int

    @Transaction
    open suspend fun saveFact(id: Long?, raw: String): MemorySaveResult {
        val text = PersonalMemoryPolicy.validText(raw) ?: return MemorySaveResult.INVALID
        if (id != null) {
            return if (updateFact(id, text) == 1) MemorySaveResult.SAVED else MemorySaveResult.MISSING
        }
        if (countFacts() >= PersonalMemoryPolicy.MAX_FACTS) return MemorySaveResult.FULL
        insertFact(PersonalMemoryFact(text = text))
        return MemorySaveResult.SAVED
    }
}
