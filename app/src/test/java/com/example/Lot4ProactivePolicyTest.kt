package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.MemoDatabase
import com.example.data.MemoNoteEntity
import com.example.data.MemoRepository
import com.example.domain.CommandEngine
import com.example.domain.ProactiveDecision
import com.example.domain.ProactivePolicy
import com.example.domain.ProactivityLevel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Lot4ProactivePolicyTest {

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

    @Test
    fun quietHours_handlesOvernightSameDayAndEqualBounds() {
        // Overnight: 22 -> 8
        assertTrue(ProactivePolicy.isWithinQuietHours(22, 22, 8))
        assertTrue(ProactivePolicy.isWithinQuietHours(23, 22, 8))
        assertTrue(ProactivePolicy.isWithinQuietHours(0, 22, 8))
        assertTrue(ProactivePolicy.isWithinQuietHours(7, 22, 8))
        assertFalse(ProactivePolicy.isWithinQuietHours(8, 22, 8))
        assertFalse(ProactivePolicy.isWithinQuietHours(14, 22, 8))
        assertFalse(ProactivePolicy.isWithinQuietHours(21, 22, 8))

        // Same-day: 13 -> 15
        assertTrue(ProactivePolicy.isWithinQuietHours(13, 13, 15))
        assertTrue(ProactivePolicy.isWithinQuietHours(14, 13, 15))
        assertFalse(ProactivePolicy.isWithinQuietHours(15, 13, 15))
        assertFalse(ProactivePolicy.isWithinQuietHours(12, 13, 15))

        // Equal bounds never quiet
        assertFalse(ProactivePolicy.isWithinQuietHours(8, 8, 8))
        assertFalse(ProactivePolicy.isWithinQuietHours(23, 8, 8))
    }

    @Test
    fun evaluate_enforcesMuteCallDndQuietHoursAndDailyCaps() {
        val nowMs = 1_800_000_000_000L

        assertEquals(
            ProactiveDecision.Allow,
            ProactivePolicy.evaluate(
                level = ProactivityLevel.NORMAL,
                sentToday = 0,
                quietHoursEnabled = true,
                quietStartHour = 22,
                quietEndHour = 8,
                nowHour = 10,
                mutedUntilMs = 0L,
                nowMs = nowMs,
                isCallOrMediaActive = false,
                isDndActive = false,
            ),
        )

        assertEquals(
            ProactiveDecision.Suppress("muted"),
            ProactivePolicy.evaluate(
                level = ProactivityLevel.BAVARD,
                sentToday = 0,
                quietHoursEnabled = false,
                quietStartHour = 22,
                quietEndHour = 8,
                nowHour = 10,
                mutedUntilMs = nowMs + 60_000L,
                nowMs = nowMs,
                isCallOrMediaActive = false,
                isDndActive = false,
            ),
        )

        assertEquals(
            ProactiveDecision.Suppress("call_or_media"),
            ProactivePolicy.evaluate(
                level = ProactivityLevel.BAVARD,
                sentToday = 0,
                quietHoursEnabled = false,
                quietStartHour = 22,
                quietEndHour = 8,
                nowHour = 10,
                mutedUntilMs = 0L,
                nowMs = nowMs,
                isCallOrMediaActive = true,
                isDndActive = false,
            ),
        )

        assertEquals(
            ProactiveDecision.Suppress("dnd"),
            ProactivePolicy.evaluate(
                level = ProactivityLevel.BAVARD,
                sentToday = 0,
                quietHoursEnabled = false,
                quietStartHour = 22,
                quietEndHour = 8,
                nowHour = 10,
                mutedUntilMs = 0L,
                nowMs = nowMs,
                isCallOrMediaActive = false,
                isDndActive = true,
            ),
        )

        assertEquals(
            ProactiveDecision.Suppress("quiet_hours"),
            ProactivePolicy.evaluate(
                level = ProactivityLevel.BAVARD,
                sentToday = 0,
                quietHoursEnabled = true,
                quietStartHour = 22,
                quietEndHour = 8,
                nowHour = 23,
                mutedUntilMs = 0L,
                nowMs = nowMs,
                isCallOrMediaActive = false,
                isDndActive = false,
            ),
        )

        // Daily caps: DISCRET=1, NORMAL=3, BAVARD=6
        assertEquals(
            ProactiveDecision.Suppress("daily_cap"),
            ProactivePolicy.evaluate(
                level = ProactivityLevel.DISCRET,
                sentToday = 1,
                quietHoursEnabled = false,
                quietStartHour = 22,
                quietEndHour = 8,
                nowHour = 10,
                mutedUntilMs = 0L,
                nowMs = nowMs,
                isCallOrMediaActive = false,
                isDndActive = false,
            ),
        )
        assertEquals(
            ProactiveDecision.Allow,
            ProactivePolicy.evaluate(
                level = ProactivityLevel.NORMAL,
                sentToday = 2,
                quietHoursEnabled = false,
                quietStartHour = 22,
                quietEndHour = 8,
                nowHour = 10,
                mutedUntilMs = 0L,
                nowMs = nowMs,
                isCallOrMediaActive = false,
                isDndActive = false,
            ),
        )
        assertEquals(
            ProactiveDecision.Suppress("daily_cap"),
            ProactivePolicy.evaluate(
                level = ProactivityLevel.NORMAL,
                sentToday = 3,
                quietHoursEnabled = false,
                quietStartHour = 22,
                quietEndHour = 8,
                nowHour = 10,
                mutedUntilMs = 0L,
                nowMs = nowMs,
                isCallOrMediaActive = false,
                isDndActive = false,
            ),
        )
        assertEquals(
            ProactiveDecision.Suppress("daily_cap"),
            ProactivePolicy.evaluate(
                level = ProactivityLevel.BAVARD,
                sentToday = 6,
                quietHoursEnabled = false,
                quietStartHour = 22,
                quietEndHour = 8,
                nowHour = 10,
                mutedUntilMs = 0L,
                nowMs = nowMs,
                isCallOrMediaActive = false,
                isDndActive = false,
            ),
        )
    }

    @Test
    fun morningBrief_buildsFrenchAndArabicSummariesAndIgnoresDeleted() {
        val now = Calendar.getInstance().apply {
            set(2027, Calendar.JANUARY, 15, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val emptyFr = ProactivePolicy.buildMorningBrief(emptyList(), "Yanis", isArabic = false, nowMs = now)
        assertTrue(emptyFr.contains("Bonjour Yanis"))
        assertTrue(emptyFr.contains("Rien d’urgent"))

        val emptyAr = ProactivePolicy.buildMorningBrief(emptyList(), "أمين", isArabic = true, nowMs = now)
        assertTrue(emptyAr.contains("صباح الخير يا أمين"))

        val notes = listOf(
            MemoNoteEntity(
                title = "Appeler dentiste",
                content = "",
                category = "Perso",
                reminderAt = now + 3_600_000L,
            ),
            MemoNoteEntity(
                title = "Note supprimée",
                content = "",
                category = "Perso",
                reminderAt = now + 7_200_000L,
                isDeleted = true,
            ),
        )
        val briefFr = ProactivePolicy.buildMorningBrief(notes, "Yanis", isArabic = false, nowMs = now)
        assertTrue(briefFr.contains("1 rappel(s)"))
        assertTrue(briefFr.contains("Appeler dentiste"))
        assertFalse(briefFr.contains("Note supprimée"))

        val briefAr = ProactivePolicy.buildMorningBrief(notes, "أمين", isArabic = true, nowMs = now)
        assertTrue(briefAr.contains("1 تذكير اليوم"))
        assertTrue(briefAr.contains("Appeler dentiste"))
    }

    @Test
    fun eveningRecap_buildsFrenchAndArabicSummaries() {
        val now = Calendar.getInstance().apply {
            set(2027, Calendar.JANUARY, 15, 20, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val tomorrowNoon = Calendar.getInstance().apply {
            timeInMillis = now
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 12)
        }.timeInMillis

        val emptyFr = ProactivePolicy.buildEveningRecap(emptyList(), isArabic = false, nowMs = now)
        assertTrue(emptyFr.contains("Aucune nouvelle fiche"))
        assertTrue(emptyFr.contains("Rien de planifié demain"))

        val notes = listOf(
            MemoNoteEntity(
                title = "Idée projet",
                content = "Détails",
                category = "Travail",
                createdAt = now - 3_600_000L,
            ),
            MemoNoteEntity(
                title = "Réunion équipe",
                content = "",
                category = "Travail",
                createdAt = now - 86_400_000L * 3,
                reminderAt = tomorrowNoon,
            ),
        )

        val recapFr = ProactivePolicy.buildEveningRecap(notes, isArabic = false, nowMs = now)
        assertTrue(recapFr.contains("1 fiche(s) ajoutée(s)"))
        assertTrue(recapFr.contains("Idée projet"))
        assertTrue(recapFr.contains("Demain : 1 rappel(s)"))
        assertTrue(recapFr.contains("Réunion équipe"))

        val recapAr = ProactivePolicy.buildEveningRecap(notes, isArabic = true, nowMs = now)
        assertTrue(recapAr.contains("1 ملاحظة أُضيفت اليوم"))
        assertTrue(recapAr.contains("غداً: 1 تذكير"))
    }

    @Test
    fun muteUntilNextMorning_targetsNextDayAndClampsWakeHour() {
        val now = Calendar.getInstance().apply {
            set(2027, Calendar.JANUARY, 15, 14, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val target = ProactivePolicy.muteUntilNextMorning(nowMs = now, wakeHour = 8)
        val cal = Calendar.getInstance().apply { timeInMillis = target }
        assertEquals(2027, cal.get(Calendar.YEAR))
        assertEquals(Calendar.JANUARY, cal.get(Calendar.MONTH))
        assertEquals(16, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(8, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, cal.get(Calendar.MINUTE))

        val clamped = Calendar.getInstance().apply {
            timeInMillis = ProactivePolicy.muteUntilNextMorning(nowMs = now, wakeHour = 2)
        }
        assertEquals(5, clamped.get(Calendar.HOUR_OF_DAY))
    }

    @Test
    fun commandEngine_handlesFrenchAndArabicMuteProactiveCommands() = runBlocking {
        val fr = engine.handleInput("ne me dérange plus", pending = null, language = "fr")
        assertTrue(fr.muteProactive)
        assertTrue(fr.handledByRule)

        val frAlt = engine.handleInput("silence jusqu'à demain", pending = null, language = "fr")
        assertTrue(frAlt.muteProactive)

        val ar = engine.handleInput("لا تزعجني", pending = null, language = "ar")
        assertTrue(ar.muteProactive)
        assertTrue(ar.handledByRule)
    }
}
