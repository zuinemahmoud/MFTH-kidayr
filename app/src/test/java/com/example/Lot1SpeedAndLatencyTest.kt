package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.MemoDatabase
import com.example.data.MemoNoteEntity
import com.example.data.MemoRepository
import com.example.domain.AppDiagnostics
import com.example.domain.CommandEngine
import com.example.domain.StructuredActionValidator
import com.example.domain.ValidatedLlmAction
import com.example.voice.CachedPhrase
import com.example.voice.PhraseCacheManager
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Lot1SpeedAndLatencyTest {

    private lateinit var context: Context
    private lateinit var db: MemoDatabase
    private lateinit var repo: MemoRepository
    private lateinit var engine: CommandEngine

    @Before
    fun setUp() {
        AppDiagnostics.clear()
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
        AppDiagnostics.clear()
    }

    @Test
    fun appDiagnostics_tracksPerStageLatencyAndKvCacheStats() {
        AppDiagnostics.recordSttFinalization(320L)
        AppDiagnostics.beginTurnTrace(1_000L)
        AppDiagnostics.recordFirstToken(elapsedFromTurnStartMs = 780L, cacheHit = true)
        AppDiagnostics.recordFirstAudio(elapsedFromTurnStartMs = 950L)
        AppDiagnostics.recordFillerPlayed()
        AppDiagnostics.recordLatency("ENGINE", 1_450L, "Local (Qwen3)", isFastPath = false)

        val snap = AppDiagnostics.snapshot.value
        assertEquals(320L, snap.lastSttMs)
        assertEquals(780L, snap.lastFirstTokenMs)
        assertEquals(950L, snap.lastFirstAudioMs)
        assertEquals(1_450L, snap.lastLatencyMs)
        assertEquals(1, snap.kvCacheHits)
        assertEquals(0, snap.kvCacheMisses)
        assertEquals(1, snap.turnHistory.size)
        val turn = snap.turnHistory.first()
        assertTrue(turn.cacheHit)
        assertTrue(turn.fillerPlayed)
        assertEquals(320L, turn.endOfSpeechToTranscriptMs)
        assertEquals(780L, turn.transcriptToFirstTokenMs)
        assertEquals(950L, turn.transcriptToFirstAudioMs)
    }

    @Test
    fun structuredActionValidator_acceptsValidActionsAndRejectsBadOnes() {
        val now = Calendar.getInstance().apply {
            set(2027, Calendar.JANUARY, 1, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val noteRes = StructuredActionValidator.parseAndValidate(
            """C'est noté ! <action>{"type":"note","title":"Lait","content":"Acheter 2 litres","category":"Achats"}</action>""",
            nowMillis = now,
        )
        assertEquals("C'est noté !", noteRes.cleanSpokenText)
        val noteAct = noteRes.action as? ValidatedLlmAction.CreateNote
        assertNotNull(noteAct)
        assertEquals("Achats", noteAct!!.category)

        val timerBad = StructuredActionValidator.parseAndValidate(
            """Minuteur <action>{"type":"timer","seconds":999999}</action>""",
            nowMillis = now,
        )
        assertEquals("Minuteur", timerBad.cleanSpokenText)
        assertNull(timerBad.action)
        assertNotNull(timerBad.rejectedReason)

        val alarmOk = StructuredActionValidator.parseAndValidate(
            """Alarme prête. <action>{"type":"alarm","hour":7,"minute":30,"label":"Réveil"}</action>""",
            nowMillis = now,
        )
        val alarmAct = alarmOk.action as? ValidatedLlmAction.CreateAlarm
        assertNotNull(alarmAct)
        assertEquals(7, alarmAct!!.hour)
        assertEquals(30, alarmAct.minute)

        val reminderOk = StructuredActionValidator.parseAndValidate(
            """Je prépare le rappel. <action>{"type":"reminder","title":"Dentiste","content":"Aller au dentiste","when":"demain à 15h"}</action>""",
            nowMillis = now,
        )
        assertTrue(reminderOk.action is ValidatedLlmAction.SuggestReminder)
        assertNull(StructuredActionValidator.parseAndValidate("""<action>{bad json</action>""", now).action)
    }

    @Test
    fun commandEngine_handlesStopRepeatAndDailyScheduleFastPath() = runBlocking {
        val stopFr = engine.handleInput("stop", pending = null)
        assertTrue(stopFr.stopTalking)
        assertTrue(stopFr.handledByRule)

        val stopAr = engine.handleInput("توقف", pending = null, language = "ar")
        assertTrue(stopAr.stopTalking)

        val repeatFr = engine.handleInput("répète", pending = null)
        assertTrue(repeatFr.repeatLastReply)
        assertTrue(repeatFr.handledByRule)

        val repeatAr = engine.handleInput("أعد", pending = null, language = "ar")
        assertTrue(repeatAr.repeatLastReply)

        val todayMillis = Calendar.getInstance().timeInMillis
        repo.saveNote(
            MemoNoteEntity(
                title = "Appel client",
                content = "Confirmer le contrat",
                category = "Rendez-vous",
                reminderAt = todayMillis,
            )
        )
        repo.saveNote(
            MemoNoteEntity(
                title = "Préparer slides",
                content = "Synthèse projet",
                category = "Tâches",
                isPinned = true,
            )
        )

        val scheduleFr = engine.handleInput("programme du jour", pending = null)
        assertTrue(scheduleFr.handledByRule)
        assertTrue(scheduleFr.text.contains("Appel client"))
        assertTrue(scheduleFr.text.contains("Préparer slides"))

        val scheduleAr = engine.handleInput("برنامجي اليوم", pending = null, language = "ar")
        assertTrue(scheduleAr.handledByRule)
        assertTrue(scheduleAr.text.contains("Appel client"))
    }

    @Test
    fun phraseCacheManager_buildsStableSignatures() {
        val cache = PhraseCacheManager(context)
        val sigFr = cache.currentSignature("fr", "fr-fr-x-frc-local", 1.05f)
        val sigAr = cache.currentSignature("ar", "ar-xa-local", 1.0f)
        assertTrue(sigFr.startsWith("fr_"))
        assertTrue(sigAr.startsWith("ar_"))
        assertTrue(cache.phraseFile(CachedPhrase.WAIT_LOOKING, sigFr).name.endsWith("$sigFr.wav"))
    }
}
