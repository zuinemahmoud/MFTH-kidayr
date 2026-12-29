package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MemoNoteDao {
    @Query("SELECT * FROM notes WHERE isDeleted = 0 ORDER BY isPinned DESC, updatedAt DESC")
    fun observeActiveNotes(): Flow<List<MemoNoteEntity>>

    @Query("SELECT * FROM notes WHERE isDeleted = 1 ORDER BY deletedAt DESC, updatedAt DESC")
    fun observeTrashedNotes(): Flow<List<MemoNoteEntity>>

    @Query("SELECT * FROM notes WHERE isDeleted = 0 AND reminderAt IS NOT NULL AND reminderAt > :now ORDER BY reminderAt ASC")
    fun observeUpcomingReminders(now: Long): Flow<List<MemoNoteEntity>>

    @Query(
        """
        SELECT * FROM notes
        WHERE isDeleted = 0 AND (
            id IN (SELECT rowid FROM notes_fts WHERE notes_fts MATCH :ftsQuery)
            OR title LIKE :likeQuery
            OR content LIKE :likeQuery
            OR tags LIKE :likeQuery
            OR category LIKE :likeQuery
        )
        ORDER BY isPinned DESC, updatedAt DESC
        """
    )
    fun searchActiveNotesFts(ftsQuery: String, likeQuery: String): Flow<List<MemoNoteEntity>>

    @Query(
        """
        SELECT * FROM notes
        WHERE isDeleted = 0 AND (
            title LIKE :likeQuery
            OR content LIKE :likeQuery
            OR tags LIKE :likeQuery
            OR category LIKE :likeQuery
        )
        ORDER BY isPinned DESC, updatedAt DESC
        """
    )
    fun searchActiveNotesLike(likeQuery: String): Flow<List<MemoNoteEntity>>

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    suspend fun getNoteById(id: Long): MemoNoteEntity?

    @Query("SELECT * FROM notes WHERE isDeleted = 0 ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getLastActiveNote(): MemoNoteEntity?

    @Query("SELECT * FROM notes ORDER BY createdAt ASC")
    suspend fun getAllNotesSync(): List<MemoNoteEntity>

    @Query("SELECT * FROM notes WHERE isDeleted = 0 AND reminderAt IS NOT NULL AND reminderAt > :now")
    suspend fun getFutureRemindersSync(now: Long): List<MemoNoteEntity>

    @Query(
        """
        SELECT * FROM notes
        WHERE isDeleted = 0 AND (
            title LIKE :likeQuery
            OR content LIKE :likeQuery
            OR tags LIKE :likeQuery
            OR category LIKE :likeQuery
        )
        ORDER BY updatedAt DESC
        """
    )
    suspend fun findMatchingNotesSync(likeQuery: String): List<MemoNoteEntity>

    @Query("SELECT COUNT(*) FROM notes WHERE isDeleted = 0")
    fun observeActiveCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM notes WHERE isDeleted = 1")
    fun observeTrashCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: MemoNoteEntity): Long

    @Update
    suspend fun updateNote(note: MemoNoteEntity)

    @Query("UPDATE notes SET isDeleted = 1, deletedAt = :deletedAt, reminderAt = NULL, updatedAt = :deletedAt WHERE id = :id")
    suspend fun moveToTrash(id: Long, deletedAt: Long)

    @Query("UPDATE notes SET isDeleted = 0, deletedAt = NULL, updatedAt = :restoredAt WHERE id = :id")
    suspend fun restoreFromTrash(id: Long, restoredAt: Long)

    @Query("UPDATE notes SET reminderAt = NULL, updatedAt = :updatedAt WHERE id = :id")
    suspend fun clearReminder(id: Long, updatedAt: Long)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deletePermanently(id: Long)

    @Query("DELETE FROM notes WHERE isDeleted = 1")
    suspend fun emptyTrash()
}

@Dao
interface JournalDao {
    @Query("SELECT * FROM journal ORDER BY timestamp ASC")
    fun observeAll(): Flow<List<JournalEntryEntity>>

    @Query("SELECT * FROM journal WHERE threadId = :threadId ORDER BY timestamp ASC")
    fun observeByThread(threadId: Long): Flow<List<JournalEntryEntity>>

    @Query("SELECT * FROM journal ORDER BY timestamp ASC")
    suspend fun getAllSync(): List<JournalEntryEntity>

    @Query("SELECT * FROM journal WHERE threadId = :threadId ORDER BY timestamp ASC")
    suspend fun getByThreadSync(threadId: Long): List<JournalEntryEntity>

    @Query("SELECT COUNT(*) FROM journal")
    fun observeCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: JournalEntryEntity): Long

    @Query("DELETE FROM journal WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM journal WHERE threadId = :threadId")
    suspend fun clearThread(threadId: Long)

    @Query("DELETE FROM journal")
    suspend fun clearAll()
}

@Dao
interface ChatThreadDao {
    @Query("SELECT * FROM chat_threads ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ChatThreadEntity>>

    @Query("SELECT * FROM chat_threads ORDER BY updatedAt DESC")
    suspend fun getAllSync(): List<ChatThreadEntity>

    @Query("SELECT * FROM chat_threads WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ChatThreadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(thread: ChatThreadEntity): Long

    @Query("UPDATE chat_threads SET title = :title, updatedAt = :updatedAt WHERE id = :id")
    suspend fun rename(id: Long, title: String, updatedAt: Long)

    @Query("UPDATE chat_threads SET updatedAt = :updatedAt WHERE id = :id")
    suspend fun touch(id: Long, updatedAt: Long)

    @Query("DELETE FROM chat_threads WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY isDefault DESC, sortOrder ASC, name ASC")
    fun observeAll(): Flow<List<CustomCategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY isDefault DESC, sortOrder ASC, name ASC")
    suspend fun getAllSync(): List<CustomCategoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(category: CustomCategoryEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(categories: List<CustomCategoryEntity>)

    @Query("DELETE FROM categories WHERE name = :name AND isDefault = 0")
    suspend fun deleteCustom(name: String)
}
