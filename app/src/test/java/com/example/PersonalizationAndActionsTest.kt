package com.example

import com.example.data.CategoryDao
import com.example.data.CustomCategoryEntity
import com.example.data.JournalDao
import com.example.data.JournalEntryEntity
import com.example.data.MemoNoteDao
import com.example.data.MemoNoteEntity
import com.example.data.MemoRepository
import com.example.domain.CommandEngine
import com.example.domain.LearnedFactDetector
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalizationAndActionsTest {

    private val fakeNoteDao = object : MemoNoteDao {
        override fun observeActiveNotes(): Flow<List<MemoNoteEntity>> = flowOf(emptyList())
        override fun observeTrashedNotes(): Flow<List<MemoNoteEntity>> = flowOf(emptyList())
        override fun observeUpcomingReminders(now: Long): Flow<List<MemoNoteEntity>> = flowOf(emptyList())
        override fun searchActiveNotesFts(ftsQuery: String, likeQuery: String): Flow<List<MemoNoteEntity>> = flowOf(emptyList())
        override fun searchActiveNotesLike(likeQuery: String): Flow<List<MemoNoteEntity>> = flowOf(emptyList())
        override suspend fun getNoteById(id: Long): MemoNoteEntity? = null
        override suspend fun getLastActiveNote(): MemoNoteEntity? = null
        override suspend fun getAllNotesSync(): List<MemoNoteEntity> = emptyList()
        override suspend fun getFutureRemindersSync(now: Long): List<MemoNoteEntity> = emptyList()
        override suspend fun findMatchingNotesSync(likeQuery: String): List<MemoNoteEntity> = emptyList()
        override fun observeActiveCount(): Flow<Int> = flowOf(0)
        override fun observeTrashCount(): Flow<Int> = flowOf(0)
        override suspend fun insertNote(note: MemoNoteEntity): Long = 1L
        override suspend fun updateNote(note: MemoNoteEntity) {}
        override suspend fun moveToTrash(id: Long, deletedAt: Long) {}
        override suspend fun restoreFromTrash(id: Long, restoredAt: Long) {}
        override suspend fun clearReminder(id: Long, updatedAt: Long) {}
        override suspend fun deletePermanently(id: Long) {}
        override suspend fun emptyTrash() {}
    }

    private val fakeJournalDao = object : JournalDao {
        override fun observeAll(): Flow<List<JournalEntryEntity>> = flowOf(emptyList())
        override suspend fun getAllSync(): List<JournalEntryEntity> = emptyList()
        override fun observeCount(): Flow<Int> = flowOf(0)
        override suspend fun insert(entry: JournalEntryEntity): Long = 1L
        override suspend fun deleteById(id: Long) {}
        override suspend fun clearAll() {}
    }

    private val fakeCategoryDao = object : CategoryDao {
        override fun observeAll(): Flow<List<CustomCategoryEntity>> = flowOf(emptyList())
        override suspend fun getAllSync(): List<CustomCategoryEntity> = emptyList()
        override suspend fun upsert(category: CustomCategoryEntity) {}
        override suspend fun insertAllIgnore(categories: List<CustomCategoryEntity>) {}
        override suspend fun deleteCustom(name: String) {}
    }

    private val repository = MemoRepository(fakeNoteDao, fakeJournalDao, fakeCategoryDao)
    private val engine = CommandEngine(repository)

    @Test
    fun detectsAppOpeningCommand() = runBlocking {
        val reply = engine.handleInput("ouvre l'appareil photo", null, "Jarvis")
        assertTrue(reply.handledByRule)
        assertEquals("appareil photo", reply.appToLaunch?.lowercase())
        assertTrue(reply.text.contains("J’ouvre"))
    }

    @Test
    fun detectsWebSearchCommand() = runBlocking {
        val reply = engine.handleInput("cherche sur le web la météo de demain", null, "Jarvis")
        assertTrue(reply.handledByRule)
        assertEquals("la météo de demain", reply.webSearchQuery)
        assertTrue(reply.text.contains("Je lance la recherche"))
    }

    @Test
    fun detectsContinuationIntent() = runBlocking {
        val reply = engine.handleInput("continue", null, "Jarvis")
        assertTrue(reply.isContinuation)
    }

    @Test
    fun answersCurrentTimeAndDateFast() = runBlocking {
        val timeReply = engine.handleInput("quelle heure est-il ?", null, "Jarvis")
        assertTrue(timeReply.handledByRule)
        assertTrue(timeReply.text.contains("Il est"))

        val dateReply = engine.handleInput("on est quel jour ?", null, "Jarvis")
        assertTrue(dateReply.handledByRule)
        assertTrue(dateReply.text.contains("Nous sommes le"))
    }

    @Test
    fun usesCustomAssistantNameInGreeting() = runBlocking {
        val reply = engine.handleInput("bonjour", null, "Aria")
        assertTrue(reply.handledByRule)
        assertTrue(reply.text.contains("Aria"))
    }

    @Test
    fun learnsPersonalFactsAutomatically() {
        val nameFact = LearnedFactDetector.detect("Je m'appelle Thomas")
        assertNotNull(nameFact)
        assertEquals("Identité", nameFact!!.second)
        assertTrue(nameFact.first.contains("Thomas"))

        val preferenceFact = LearnedFactDetector.detect("J'adore le café sans sucre")
        assertNotNull(preferenceFact)
        assertEquals("Préférences", preferenceFact!!.second)

        val familyFact = LearnedFactDetector.detect("Mon fils s'appelle Lucas")
        assertNotNull(familyFact)
        assertEquals("Entourage", familyFact!!.second)

        val workFact = LearnedFactDetector.detect("Je suis développeur")
        assertNotNull(workFact)
        assertEquals("Travail", workFact!!.second)
    }

    @Test
    fun detectsArabicCommandsAndInstantReplies() = runBlocking {
        val openReply = engine.handleInput("افتح الكاميرا", null, "ميمو", "ar")
        assertTrue(openReply.handledByRule)
        assertEquals("الكاميرا", openReply.appToLaunch)

        val searchReply = engine.handleInput("ابحث في جوجل عن طقس الغد", null, "ميمو", "ar")
        assertTrue(searchReply.handledByRule)
        assertEquals("طقس الغد", searchReply.webSearchQuery)

        val contReply = engine.handleInput("أكمل", null, "ميمو", "ar")
        assertTrue(contReply.isContinuation)

        val timeReply = engine.handleInput("كم الساعة؟", null, "ميمو", "ar")
        assertTrue(timeReply.handledByRule)
        assertTrue(timeReply.text.contains("الساعة الآن"))

        val greetReply = engine.handleInput("مرحباً", null, "نور", "ar")
        assertTrue(greetReply.handledByRule)
        assertTrue(greetReply.text.contains("نور"))

        val noteReply = engine.handleInput("سجل شراء الخبز", null, "ميمو", "ar")
        assertTrue(noteReply.handledByRule)
        assertTrue(noteReply.text.contains("تم التسجيل"))
    }

    @Test
    fun learnsArabicPersonalFacts() {
        val nameFact = LearnedFactDetector.detect("اسمي كريم")
        assertNotNull(nameFact)
        assertEquals("Identité", nameFact!!.second)
        assertTrue(nameFact.first.contains("كريم"))

        val workFact = LearnedFactDetector.detect("أنا مبرمج")
        assertNotNull(workFact)
        assertEquals("Travail", workFact!!.second)
    }

    @Test
    fun sentenceBufferFlushesQuicklyAndHandlesArabic() {
        val emitted = mutableListOf<String>()
        val buffer = com.example.voice.SentenceStreamBuffer { emitted.add(it) }
        buffer.append("Bonjour, je suis prêt pour t'aider rapidement, ")
        buffer.append("et voici la suite؟ ")
        buffer.finish()
        assertTrue(emitted.size >= 2)
        assertTrue(emitted.first().startsWith("Bonjour"))
    }

    @Test
    fun diagnosticsRecordsLatencyAndErrors() {
        com.example.domain.AppDiagnostics.clear()
        com.example.domain.AppDiagnostics.recordLatency("ENGINE", 14L, "Express")
        val snap = com.example.domain.AppDiagnostics.snapshot.value
        assertEquals(14L, snap.lastLatencyMs)
        assertTrue(snap.events.any { it.tag == "ENGINE" && it.message.contains("14 ms") })
    }
}
