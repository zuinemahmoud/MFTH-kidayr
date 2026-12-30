package com.example.data

import kotlinx.coroutines.flow.Flow

class MemoRepository(
    private val noteDao: MemoNoteDao,
    private val journalDao: JournalDao,
    private val categoryDao: CategoryDao,
    private val threadDao: ChatThreadDao,
) {
    val activeNotes: Flow<List<MemoNoteEntity>> = noteDao.observeActiveNotes()
    val trashedNotes: Flow<List<MemoNoteEntity>> = noteDao.observeTrashedNotes()
    val activeNoteCount: Flow<Int> = noteDao.observeActiveCount()
    val trashCount: Flow<Int> = noteDao.observeTrashCount()
    val journalEntries: Flow<List<JournalEntryEntity>> = journalDao.observeAll()
    val journalCount: Flow<Int> = journalDao.observeCount()
    val categories: Flow<List<CustomCategoryEntity>> = categoryDao.observeAll()
    val threads: Flow<List<ChatThreadEntity>> = threadDao.observeAll()

    fun journalByThread(threadId: Long): Flow<List<JournalEntryEntity>> =
        journalDao.observeByThread(threadId)

    suspend fun getJournalByThreadSync(threadId: Long): List<JournalEntryEntity> =
        journalDao.getByThreadSync(threadId)

    suspend fun ensureDefaultThread(defaultTitle: String = "Discussion principale"): Long {
        val existing = threadDao.getById(DEFAULT_THREAD_ID)
        if (existing != null) return existing.id
        val all = threadDao.getAllSync()
        if (all.isNotEmpty()) return all.first().id
        return threadDao.insert(ChatThreadEntity(id = DEFAULT_THREAD_ID, title = defaultTitle))
    }

    suspend fun getAllThreadsSync(): List<ChatThreadEntity> = threadDao.getAllSync()

    suspend fun createThread(title: String = "Nouvelle discussion"): Long {
        val now = System.currentTimeMillis()
        return threadDao.insert(ChatThreadEntity(title = title.trim().ifBlank { "Nouvelle discussion" }, createdAt = now, updatedAt = now))
    }

    suspend fun createThreadWithTimestamps(title: String, createdAt: Long, updatedAt: Long): Long =
        threadDao.insert(
            ChatThreadEntity(
                title = title.trim().ifBlank { "Discussion" },
                createdAt = createdAt,
                updatedAt = updatedAt,
            )
        )

    suspend fun renameThread(id: Long, title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        threadDao.rename(id, clean, System.currentTimeMillis())
    }

    suspend fun touchThread(id: Long) {
        threadDao.touch(id, System.currentTimeMillis())
    }

    suspend fun deleteThread(id: Long) {
        journalDao.clearThread(id)
        threadDao.delete(id)
    }

    suspend fun clearThread(threadId: Long) {
        journalDao.clearThread(threadId)
    }

    fun upcomingReminders(now: Long = System.currentTimeMillis()): Flow<List<MemoNoteEntity>> =
        noteDao.observeUpcomingReminders(now)

    suspend fun ensureDefaultCategories() {
        categoryDao.insertAllIgnore(DefaultCategories.items)
    }

    fun searchActiveNotes(rawQuery: String): Flow<List<MemoNoteEntity>> {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return noteDao.observeActiveNotes()

        val likeQuery = "%$trimmed%"
        val ftsQuery = buildFtsQuery(trimmed)

        return if (ftsQuery != null) {
            noteDao.searchActiveNotesFts(ftsQuery, likeQuery)
        } else {
            noteDao.searchActiveNotesLike(likeQuery)
        }
    }

    suspend fun findMatchingNotesSync(rawQuery: String): List<MemoNoteEntity> {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return emptyList()
        val exact = noteDao.findMatchingNotesSync("%$trimmed%")
        if (exact.isNotEmpty()) return exact

        val words = trimmed.split(WHITESPACE_REGEX)
            .map { it.lowercase().replace(NON_WORD_REGEX, "") }
            .filter { it.length >= 3 && it !in FRENCH_STOPWORDS }
        if (words.isEmpty()) return emptyList()

        val results = linkedMapOf<Long, MemoNoteEntity>()
        for (word in words) {
            for (note in noteDao.findMatchingNotesSync("%$word%")) {
                results[note.id] = note
            }
        }
        return results.values.toList()
    }

    suspend fun getNoteById(id: Long): MemoNoteEntity? = noteDao.getNoteById(id)

    suspend fun getLastActiveNote(): MemoNoteEntity? = noteDao.getLastActiveNote()

    suspend fun getAllNotesSync(): List<MemoNoteEntity> = noteDao.getAllNotesSync()

    suspend fun getFutureRemindersSync(now: Long = System.currentTimeMillis()): List<MemoNoteEntity> =
        noteDao.getFutureRemindersSync(now)

    suspend fun saveNote(note: MemoNoteEntity): Long {
        val now = System.currentTimeMillis()
        val toSave = if (note.id == 0L) {
            note.copy(createdAt = if (note.createdAt == 0L) now else note.createdAt, updatedAt = now)
        } else {
            note.copy(updatedAt = now)
        }
        return if (toSave.id == 0L) {
            noteDao.insertNote(toSave)
        } else {
            noteDao.updateNote(toSave)
            toSave.id
        }
    }

    suspend fun togglePin(note: MemoNoteEntity) {
        noteDao.updateNote(note.copy(isPinned = !note.isPinned, updatedAt = System.currentTimeMillis()))
    }

    suspend fun togglePrivate(note: MemoNoteEntity) {
        noteDao.updateNote(note.copy(isPrivate = !note.isPrivate, updatedAt = System.currentTimeMillis()))
    }

    suspend fun moveToTrash(id: Long) {
        noteDao.moveToTrash(id, System.currentTimeMillis())
    }

    suspend fun restoreFromTrash(id: Long) {
        noteDao.restoreFromTrash(id, System.currentTimeMillis())
    }

    suspend fun clearReminder(id: Long) {
        noteDao.clearReminder(id, System.currentTimeMillis())
    }

    suspend fun deletePermanently(id: Long) {
        noteDao.deletePermanently(id)
    }

    suspend fun emptyTrash() {
        noteDao.emptyTrash()
    }

    suspend fun addJournalEntry(
        speaker: String,
        text: String,
        source: String = "Local",
        linkedNoteId: Long? = null,
        isPrivate: Boolean = false,
        timestamp: Long = System.currentTimeMillis(),
        threadId: Long = DEFAULT_THREAD_ID,
    ): Long {
        threadDao.touch(threadId, timestamp)
        return journalDao.insert(
            JournalEntryEntity(
                speaker = speaker,
                text = text,
                timestamp = timestamp,
                source = source,
                linkedNoteId = linkedNoteId,
                isPrivate = isPrivate,
                threadId = threadId,
            )
        )
    }

    suspend fun getAllJournalSync(): List<JournalEntryEntity> = journalDao.getAllSync()

    suspend fun clearJournal() = journalDao.clearAll()

    suspend fun addCategory(name: String, colorKey: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        categoryDao.upsert(CustomCategoryEntity(name = clean, colorKey = colorKey, isDefault = false))
    }

    suspend fun deleteCustomCategory(name: String) {
        categoryDao.deleteCustom(name)
    }

    suspend fun getAllCategoriesSync(): List<CustomCategoryEntity> = categoryDao.getAllSync()

    companion object {
        const val DEFAULT_THREAD_ID = 1L
        private val FTS_CLEAN_REGEX = Regex("[^\\p{L}\\p{N}\\s]+")
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val NON_WORD_REGEX = Regex("[^\\p{L}\\p{N}]")
        private val FTS_RESERVED = setOf("and", "or", "not", "near")

        fun buildFtsQuery(rawQuery: String): String? {
            val tokens = rawQuery.trim()
                .replace(FTS_CLEAN_REGEX, " ")
                .split(WHITESPACE_REGEX)
                .map { it.lowercase() }
                .filter { it.length >= 2 && it !in FTS_RESERVED }
                .map { "${it}*" }
            return if (tokens.isNotEmpty()) tokens.joinToString(" AND ") else null
        }

        private val FRENCH_STOPWORDS = setOf(
            "les", "des", "une", "est", "que", "qui", "pour", "dans", "sur", "par",
            "avec", "pas", "plus", "mais", "comme", "moi", "toi", "mon", "ton", "son",
            "mes", "tes", "ses", "nos", "vos", "leurs", "aux", "estce", "tout", "tous",
            "quoi", "quel", "quelle", "quels", "quelles", "ai", "as", "ont", "sont",
        )
    }
}
