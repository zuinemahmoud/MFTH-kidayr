package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        MemoNoteEntity::class,
        MemoNoteFtsEntity::class,
        JournalEntryEntity::class,
        CustomCategoryEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class MemoDatabase : RoomDatabase() {
    abstract fun noteDao(): MemoNoteDao
    abstract fun journalDao(): JournalDao
    abstract fun categoryDao(): CategoryDao

    companion object {
        @Volatile
        private var INSTANCE: MemoDatabase? = null

        fun getInstance(context: Context): MemoDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MemoDatabase::class.java,
                    "memo_local.db",
                ).build().also { INSTANCE = it }
            }
        }
    }
}
