package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        MemoNoteEntity::class,
        MemoNoteFtsEntity::class,
        JournalEntryEntity::class,
        CustomCategoryEntity::class,
        ChatThreadEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class MemoDatabase : RoomDatabase() {
    abstract fun noteDao(): MemoNoteDao
    abstract fun journalDao(): JournalDao
    abstract fun categoryDao(): CategoryDao
    abstract fun chatThreadDao(): ChatThreadDao

    companion object {
        @Volatile
        private var INSTANCE: MemoDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notes ADD COLUMN recurrenceRule TEXT NOT NULL DEFAULT 'NONE'")
                db.execSQL("ALTER TABLE journal ADD COLUMN threadId INTEGER NOT NULL DEFAULT 1")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS chat_threads (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        title TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                val now = System.currentTimeMillis()
                db.execSQL(
                    "INSERT OR IGNORE INTO chat_threads (id, title, createdAt, updatedAt) VALUES (1, 'Discussion principale', $now, $now)"
                )
            }
        }

        fun getInstance(context: Context): MemoDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MemoDatabase::class.java,
                    "memo_local.db",
                ).addMigrations(MIGRATION_1_2).build().also { INSTANCE = it }
            }
        }
    }
}
