package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.MemoDatabase
import com.example.data.MemoRepository
import com.example.domain.CommandEngine
import com.example.voice.SmartEndOfTurnHelper
import com.example.voice.SpeechTextNormalizer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Lot2NaturalConversationTest {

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
    fun speechTextNormalizer_stripsMarkdownLinksUrlsAndEmojis() {
        val raw = "**Rappel** 🎉 : voir [la fiche](https://example.com/a) ou https://memo.local/x\n- `code_1` — 20% & 15€"
        val spoken = SpeechTextNormalizer.cleanForSpeech(raw, isArabic = false)
        assertFalse(spoken.contains("**"))
        assertFalse(spoken.contains("🎉"))
        assertFalse(spoken.contains("https://"))
        assertTrue(spoken.contains("la fiche"))
        assertTrue(spoken.contains("un lien"))
        assertTrue(spoken.contains("20 pour cent"))
        assertTrue(spoken.contains("15 euros"))
    }

    @Test
    fun speechTextNormalizer_naturalizesFrenchDatesAndTimes() {
        val spoken = SpeechTextNormalizer.cleanForSpeech(
            "Rendez-vous le 2027-01-15 à 14:30 et appel à 12:00 ou 09h00, fini à 00:30.",
            isArabic = false,
        )
        assertTrue(spoken.contains("le 15 janvier 2027"))
        assertTrue(spoken.contains("14 heures 30"))
        assertTrue(spoken.contains("midi"))
        assertTrue(spoken.contains("9 heures"))
        assertTrue(spoken.contains("minuit 30"))
    }

    @Test
    fun speechTextNormalizer_naturalizesArabicDatesTimesAndSymbols() {
        val spoken = SpeechTextNormalizer.cleanForSpeech(
            "موعد 2027-03-05 الساعة 14:30 بنسبة 80% 👍",
            isArabic = true,
        )
        assertFalse(spoken.contains("👍"))
        assertFalse(spoken.contains("الساعة الساعة"))
        assertTrue(spoken.contains("5 مارس 2027"))
        assertTrue(spoken.contains("الساعة 14 و30 دقيقة"))
        assertTrue(spoken.contains("80 بالمئة"))
    }

    @Test
    fun smartEndOfTurn_detectsIncompleteHesitationsAndMerges() {
        assertTrue(SmartEndOfTurnHelper.looksIncomplete("Rappelle-moi de", isArabic = false))
        assertTrue(SmartEndOfTurnHelper.looksIncomplete("Je voudrais noter que euh", isArabic = false))
        assertTrue(SmartEndOfTurnHelper.looksIncomplete("Alors...", isArabic = false))
        assertTrue(SmartEndOfTurnHelper.looksIncomplete("ذكرني أن", isArabic = true))
        assertFalse(SmartEndOfTurnHelper.looksIncomplete("Oui", isArabic = false))
        assertFalse(SmartEndOfTurnHelper.looksIncomplete("Stop", isArabic = false))
        assertFalse(SmartEndOfTurnHelper.looksIncomplete("Plus lentement", isArabic = false))
        assertFalse(SmartEndOfTurnHelper.looksIncomplete("نعم", isArabic = true))
        assertEquals(
            "Rappelle-moi de acheter du pain",
            SmartEndOfTurnHelper.mergeTurns("Rappelle-moi de…", "acheter du pain"),
        )
    }

    @Test
    fun commandEngine_handlesUndoCorrectAndSpeechRateControls() = runBlocking {
        val undoFr = engine.handleInput("annule", pending = null, language = "fr")
        assertTrue(undoFr.undoLastAction)
        assertTrue(undoFr.handledByRule)

        val undoAr = engine.handleInput("تراجع", pending = null, language = "ar")
        assertTrue(undoAr.undoLastAction)

        val corrigeFr = engine.handleInput("corrige : acheter du lait bio", pending = null, language = "fr")
        assertEquals("acheter du lait bio", corrigeFr.correctLastText)

        val corrigeAr = engine.handleInput("صحح : موعد الطبيب غداً", pending = null, language = "ar")
        assertNotNull(corrigeAr.correctLastText)
        assertTrue(corrigeAr.correctLastText!!.contains("موعد الطبيب"))

        val slowerFr = engine.handleInput("parle plus lentement", pending = null, language = "fr")
        assertEquals(-0.15f, slowerFr.speechRateDelta)

        val slowerAr = engine.handleInput("تحدث ببطء", pending = null, language = "ar")
        assertEquals(-0.15f, slowerAr.speechRateDelta)

        val fasterFr = engine.handleInput("plus vite", pending = null, language = "fr")
        assertEquals(0.15f, fasterFr.speechRateDelta)

        val normalFr = engine.handleInput("vitesse normale", pending = null, language = "fr")
        assertTrue(normalFr.resetSpeechRate)
    }
}
