package com.example

import com.example.data.CategoryDao
import com.example.data.ChatThreadDao
import com.example.data.ChatThreadEntity
import com.example.data.CustomCategoryEntity
import com.example.data.JournalDao
import com.example.data.JournalEntryEntity
import com.example.data.MemoNoteDao
import com.example.data.MemoNoteEntity
import com.example.data.MemoRepository
import com.example.domain.ChecklistHelper
import com.example.domain.CommandEngine
import com.example.domain.LearnedFactDetector
import com.example.domain.PendingAction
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
        override fun observeByThread(threadId: Long): Flow<List<JournalEntryEntity>> = flowOf(emptyList())
        override suspend fun getAllSync(): List<JournalEntryEntity> = emptyList()
        override suspend fun getByThreadSync(threadId: Long): List<JournalEntryEntity> = emptyList()
        override fun observeCount(): Flow<Int> = flowOf(0)
        override suspend fun insert(entry: JournalEntryEntity): Long = 1L
        override suspend fun deleteById(id: Long) {}
        override suspend fun clearThread(threadId: Long) {}
        override suspend fun clearAll() {}
    }

    private val fakeCategoryDao = object : CategoryDao {
        override fun observeAll(): Flow<List<CustomCategoryEntity>> = flowOf(emptyList())
        override suspend fun getAllSync(): List<CustomCategoryEntity> = emptyList()
        override suspend fun upsert(category: CustomCategoryEntity) {}
        override suspend fun insertAllIgnore(categories: List<CustomCategoryEntity>) {}
        override suspend fun deleteCustom(name: String) {}
    }

    private val fakeThreadDao = object : ChatThreadDao {
        override fun observeAll(): Flow<List<ChatThreadEntity>> = flowOf(emptyList())
        override suspend fun getAllSync(): List<ChatThreadEntity> = emptyList()
        override suspend fun getById(id: Long): ChatThreadEntity? = null
        override suspend fun insert(thread: ChatThreadEntity): Long = 1L
        override suspend fun rename(id: Long, title: String, updatedAt: Long) {}
        override suspend fun touch(id: Long, updatedAt: Long) {}
        override suspend fun delete(id: Long) {}
    }

    private val repository = MemoRepository(fakeNoteDao, fakeJournalDao, fakeCategoryDao, fakeThreadDao)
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
        com.example.domain.AppDiagnostics.recordLatency("ENGINE", 26L, "Express")
        com.example.domain.AppDiagnostics.recordMemoryTrim("Test low RAM")
        val snap = com.example.domain.AppDiagnostics.snapshot.value
        assertEquals(26L, snap.lastLatencyMs)
        assertEquals(20L, snap.avgLatencyMs)
        assertEquals(26L, snap.maxLatencyMs)
        assertEquals(2, snap.perfSampleCount)
        assertEquals(1, snap.memoryTrimCount)
        assertTrue(snap.events.any { it.tag == "ENGINE" && it.message.contains("14 ms") })
        assertTrue(snap.events.any { it.tag == "MEM" && it.message.contains("Test low RAM") })
    }

    @Test
    fun detectsVoiceRenameInFrenchAndArabic() = runBlocking {
        val frRename = engine.handleInput("appelle-toi Nova", null, "Mémo", "fr")
        assertTrue(frRename.handledByRule)
        assertEquals("Nova", frRename.newAssistantName)
        assertTrue(frRename.text.contains("Nova"))

        val arRename = engine.handleInput("غير اسمك الى نور", null, "ميمو", "ar")
        assertTrue(arRename.handledByRule)
        assertEquals("نور", arRename.newAssistantName)
        assertTrue(arRename.text.contains("نور"))
    }

    @Test
    fun answersFriendSmallTalkAndActivitiesInFrenchAndArabic() = runBlocking {
        val howAreYou = engine.handleInput("comment vas-tu ?", null, "Aria", "fr", userName = "Samir")
        assertTrue(howAreYou.handledByRule)
        assertTrue(howAreYou.text.contains("Samir"))

        val joke = engine.handleInput("raconte-moi une blague", null, "Aria", "fr")
        assertTrue(joke.handledByRule)
        assertTrue(joke.text.isNotBlank())

        val motivation = engine.handleInput("حفزني", null, "نور", "ar", userName = "كريم")
        assertTrue(motivation.handledByRule)
        assertTrue(motivation.text.contains("كريم"))

        val breath = engine.handleInput("respire avec moi", null, "Aria", "fr")
        assertTrue(breath.handledByRule)
        assertTrue(breath.text.contains("secondes"))

        val coin = engine.handleInput("pile ou face", null, "Aria", "fr")
        assertTrue(coin.text.contains("Pile") || coin.text.contains("Face"))

        val dice = engine.handleInput("lance un dé", null, "Aria", "fr")
        assertTrue(dice.text.contains("sur 6"))
    }

    @Test
    fun evaluatesQuickMentalMathSafely() = runBlocking {
        val mult = engine.handleInput("combien font 12 * 4 ?", null, "Mémo", "fr")
        assertTrue(mult.handledByRule)
        assertTrue(mult.text.contains("48"))

        val arAdd = engine.handleInput("كم يساوي 15 + 25", null, "ميمو", "ar")
        assertTrue(arAdd.handledByRule)
        assertTrue(arAdd.text.contains("40"))

        val divZero = engine.handleInput("calcul 10 / 0", null, "Mémo", "fr")
        assertTrue(divZero.text.contains("zéro"))
    }

    @Test
    fun computesFriendshipRankProgression() {
        val newbie = com.example.domain.FriendCompanionHelper.computeFriendshipRank(2, 0, 1)
        assertEquals("Nouvel ami", newbie.titleFr)

        val close = com.example.domain.FriendCompanionHelper.computeFriendshipRank(25, 4, 3)
        assertEquals("Complice", close.titleFr)

        val best = com.example.domain.FriendCompanionHelper.computeFriendshipRank(80, 10, 10)
        assertEquals("Meilleur ami", best.titleFr)
        assertEquals(1f, best.progress)
    }

    @Test
    fun usesUserNameInWarmTimeOfDayGreeting() = runBlocking {
        val morning = com.example.domain.FriendCompanionHelper.warmGreeting("Nova", "Lina", isAr = false, hourOfDay = 9)
        assertTrue(morning.contains("Nova"))
        assertTrue(morning.contains("Lina"))
        assertTrue(morning.contains("Bonjour"))

        val eveningAr = com.example.domain.FriendCompanionHelper.warmGreeting("نور", "سارة", isAr = true, hourOfDay = 20)
        assertTrue(eveningAr.contains("نور"))
        assertTrue(eveningAr.contains("سارة"))
        assertTrue(eveningAr.contains("مساء الخير"))
    }

    @Test
    fun checklistHelperParsesTogglesAddsRemovesAndSummarizes() {
        var content = ChecklistHelper.addItem("", "Pain")
        content = ChecklistHelper.addItem(content, "Lait")
        assertTrue(ChecklistHelper.hasChecklist(content))
        assertEquals("0/2", ChecklistHelper.progressSummary(content))

        content = ChecklistHelper.toggleItemAt(content, 0)
        assertEquals("1/2", ChecklistHelper.progressSummary(content))
        val items = ChecklistHelper.parseItems(content)
        assertTrue(items[0].isChecked)
        assertEquals("Lait", items[1].text)

        content = ChecklistHelper.removeItemAt(content, 1)
        assertEquals("1/1", ChecklistHelper.progressSummary(content))
    }

    @Test
    fun detectsRecurringRemindersDailyAndWeekly() = runBlocking {
        val daily = engine.handleInput("rappelle-moi chaque jour à 8h de prendre mes vitamines", null, "Mémo", "fr")
        val pendingDaily = daily.pendingAction as? PendingAction.ConfirmReminder
        assertNotNull(pendingDaily)
        assertEquals("DAILY", pendingDaily!!.recurrenceRule)
        assertTrue(daily.text.contains("chaque jour"))

        val weekly = engine.handleInput("rappelle-moi chaque semaine lundi à 9h la réunion", null, "Mémo", "fr")
        val pendingWeekly = weekly.pendingAction as? PendingAction.ConfirmReminder
        assertNotNull(pendingWeekly)
        assertEquals("WEEKLY", pendingWeekly!!.recurrenceRule)
    }

    @Test
    fun detectsTimersAndAlarmsInFrenchAndArabic() = runBlocking {
        val timerFr = engine.handleInput("mets un minuteur de 5 minutes", null, "Mémo", "fr")
        assertEquals(300, timerFr.timerSeconds)

        val timerAr = engine.handleInput("مؤقت 2 دقائق", null, "ميمو", "ar")
        assertEquals(120, timerAr.timerSeconds)

        val alarmFr = engine.handleInput("alarme à 7h30", null, "Mémo", "fr")
        assertEquals(7, alarmFr.alarmHour)
        assertEquals(30, alarmFr.alarmMinute)

        val alarmAr = engine.handleInput("منبه الساعة 6:45", null, "ميمو", "ar")
        assertEquals(6, alarmAr.alarmHour)
        assertEquals(45, alarmAr.alarmMinute)
    }

    @Test
    fun detectsCallSmsShareAndShoppingListCommands() = runBlocking {
        val dialPrompt = engine.handleInput("appelle 0612345678", null, "Mémo", "fr")
        val dial = engine.handleInput("oui", dialPrompt.pendingAction, "Mémo", "fr")
        assertEquals("0612345678", dial.dialTarget)

        val smsPrompt = engine.handleInput("envoie un sms à 0612345678 : j'arrive", null, "Mémo", "fr")
        val sms = engine.handleInput("oui", smsPrompt.pendingAction, "Mémo", "fr")
        assertEquals("0612345678", sms.smsTarget)
        assertEquals("j'arrive", sms.smsBody)

        val share = engine.handleInput("partage : RDV demain à 14h", null, "Mémo", "fr")
        assertEquals("RDV demain à 14h", share.shareText)

        val listFr = engine.handleInput("ajoute lait, pain et pommes à ma liste de courses", null, "Mémo", "fr")
        assertEquals(listOf("Lait", "Pain", "Pommes"), listFr.checklistItemsToAdd)

        val listAr = engine.handleInput("أضف حليب وخبز إلى قائمة التسوق", null, "ميمو", "ar")
        assertEquals(listOf("حليب", "خبز"), listAr.checklistItemsToAdd)
    }
}
