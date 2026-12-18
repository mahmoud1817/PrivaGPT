package com.privagpt.mobile.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.privagpt.mobile.features.memory.PersonalMemoryDao
import com.privagpt.mobile.features.memory.PersonalMemoryFact
import com.privagpt.mobile.features.privacy.PrivacyEventDao
import com.privagpt.mobile.features.privacy.PrivacyEventEntity

@Database(
    entities = [
        ToolEntity::class,
        RagDocumentEntity::class,
        RagChunkEntity::class,
        RagSourcePartEntity::class,
        RagChunkFtsEntity::class,
        AuditLogEntity::class,
        ChatSessionEntity::class,
        ChatMessageEntity::class,
        PrivacyEventEntity::class,
        PersonalMemoryFact::class
    ],
    version = 5,
    exportSchema = true
)
abstract class PrivaDatabase : RoomDatabase() {
    abstract fun toolDao(): ToolDao
    abstract fun ragDao(): RagDao
    abstract fun auditDao(): AuditDao
    abstract fun chatDao(): ChatDao
    abstract fun privacyEventDao(): PrivacyEventDao
    abstract fun personalMemoryDao(): PersonalMemoryDao

    companion object {
        @Volatile
        private var INSTANCE: PrivaDatabase? = null

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `chat_sessions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `engineMode` TEXT NOT NULL,
                        `modelLabel` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `chat_messages` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `sessionId` INTEGER NOT NULL,
                        `role` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `modeLabel` TEXT NOT NULL,
                        `modelLabel` TEXT NOT NULL,
                        `tokensPerSec` REAL,
                        `latencyMs` INTEGER NOT NULL,
                        `hasScreenContext` INTEGER NOT NULL,
                        `hasRagContext` INTEGER NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        FOREIGN KEY(`sessionId`) REFERENCES `chat_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_chat_messages_sessionId` ON `chat_messages` (`sessionId`)"
                )
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `rag_source_parts` (
                        `docId` INTEGER NOT NULL,
                        `paragraphIndex` INTEGER NOT NULL,
                        `partIndex` INTEGER NOT NULL,
                        `text` TEXT NOT NULL,
                        PRIMARY KEY(`docId`, `paragraphIndex`, `partIndex`),
                        FOREIGN KEY(`docId`) REFERENCES `rag_documents`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN hasImageAttachment INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE rag_chunks ADD COLUMN sourcePage INTEGER")
                db.execSQL("ALTER TABLE rag_chunks ADD COLUMN sourceParagraphIndex INTEGER")
                db.execSQL("ALTER TABLE rag_source_parts ADD COLUMN sourcePage INTEGER")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS privacy_events (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        timestampMs INTEGER NOT NULL, kind TEXT NOT NULL, channel TEXT NOT NULL,
                        origin TEXT, knownRequestBytes INTEGER, contentType TEXT, count INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE TABLE IF NOT EXISTS personal_memory_facts (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, text TEXT NOT NULL)")
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN documentAttachmentName TEXT")
            }
        }

        fun getInstance(context: Context): PrivaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PrivaDatabase::class.java,
                    "privagpt_db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .enableMultiInstanceInvalidation()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
