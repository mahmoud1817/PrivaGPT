package com.privagpt.mobile.features.privacy

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "privacy_events")
data class PrivacyEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val kind: String,
    val channel: String,
    val origin: String?,
    val knownRequestBytes: Long?,
    val contentType: String?,
    val count: Int
)

@Dao
abstract class PrivacyEventDao {
    @Query("SELECT * FROM privacy_events ORDER BY id DESC LIMIT 100")
    abstract fun recent(): Flow<List<PrivacyEventEntity>>

    @Insert
    protected abstract suspend fun insert(event: PrivacyEventEntity): Long

    @Query("DELETE FROM privacy_events WHERE id < (SELECT MIN(id) FROM (SELECT id FROM privacy_events ORDER BY id DESC LIMIT 1000))")
    protected abstract suspend fun trim()

    @Transaction
    open suspend fun append(event: PrivacyEventEntity) {
        insert(event)
        trim()
    }

    @Query("DELETE FROM privacy_events")
    abstract suspend fun clear()
}
