package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.MemoDatabase
import com.example.data.MemoRepository
import com.example.domain.CommandEngine
import com.example.domain.FrenchDateParser
import com.example.domain.PendingAction
import com.example.online.OnlineAudioHelper
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CommandEngineAndReminderTest {

    private lateinit var context: Context
    private lateinit var db: MemoDatabase
    private lateinit var repo: MemoRepository
    private lateinit var engine: CommandEngine

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, MemoDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = MemoRepository(db.noteDao(), db.journalDao(), db.categoryDao(), db.chatThreadDao())
        engine = CommandEngine(repo)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun fixedNow(): Long = Calendar.getInstance(Locale.FRANCE).apply {
        set(2026, Calendar.DECEMBER, 27, 14, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    @Test
    fun frenchDateParser_parsesArabicRelativeAndCalendarReminders() {
        val now = fixedNow()

        val halfHour = FrenchDateParser.parse("بعد نصف ساعة أخذ الدواء", now)
        assertNotNull(halfHour)
        assertEquals(30L, (halfHour!!.epochMillis - now) / 60_000L)
        assertTrue(halfHour.cleanedText.contains("الدواء"))

        val relativeMins = FrenchDateParser.parse("بعد 20 دقيقة الاتصال بأمي", now)
        assertNotNull(relativeMins)
        assertEquals(20L, (relativeMins!!.epochMillis - now) / 60_000L)

        val tomorrowEvening = FrenchDateParser.parse("غداً الساعة 8 مساءً موعد الطبيب", now)
        assertNotNull(tomorrowEvening)
        val cal = Calendar.getInstance(Locale.FRANCE).apply { timeInMillis = tomorrowEvening!!.epochMillis }
        assertEquals(28, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(20, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, cal.get(Calendar.MINUTE))
        assertTrue(tomorrowEvening!!.cleanedText.contains("الطبيب"))
    }

    @Test
    fun commandEngine_createsAndConfirmsArabicRecurringReminder() = runBlocking {
        val askReply = engine.handleInput(
            rawInput = "ذكرني كل يوم الساعة 8:30 بأخذ الفيتامينات",
            pending = null,
            language = "ar",
        )
        val pending = askReply.pendingAction as? PendingAction.ConfirmReminder
        assertNotNull(pending)
        assertEquals("DAILY", pending!!.recurrenceRule)
        assertTrue(askReply.text.contains("يومياً"))

        val confirmReply = engine.handleInput(
            rawInput = "نعم",
            pending = pending,
            language = "ar",
        )
        assertTrue(confirmReply.clearPending)
        assertNotNull(confirmReply.linkedNoteId)
        val saved = repo.getNoteById(confirmReply.linkedNoteId!!)
        assertNotNull(saved)
        assertEquals("DAILY", saved!!.recurrenceRule)
        assertNotNull(saved.reminderAt)
    }

    @Test
    fun commandEngine_isolatesJournalByThread() = runBlocking {
        val t1 = repo.ensureDefaultThread()
        val t2 = repo.createThread("Thread 2")
        repo.addJournalEntry(speaker = "USER", text = "Premier fil", threadId = t1)
        repo.addJournalEntry(speaker = "MEMO", text = "Réponse premier fil", threadId = t1)
        repo.addJournalEntry(speaker = "USER", text = "Deuxième fil", threadId = t2)

        val j1 = repo.getJournalByThreadSync(t1)
        val j2 = repo.getJournalByThreadSync(t2)
        assertEquals(2, j1.size)
        assertEquals(1, j2.size)
        assertEquals("Deuxième fil", j2.first().text)

        repo.clearThread(t1)
        assertTrue(repo.getJournalByThreadSync(t1).isEmpty())
        assertEquals(1, repo.getJournalByThreadSync(t2).size)
    }

    @Test
    fun onlineAudioHelper_cancelAndStopWhenIdleAreSafe() {
        val helper = OnlineAudioHelper(context)
        assertNull(helper.stopRecording())
        helper.cancelRecording()
        helper.stopPlayback()
        helper.release()
    }
}
