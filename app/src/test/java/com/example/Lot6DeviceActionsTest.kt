package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.MemoDatabase
import com.example.data.MemoRepository
import com.example.domain.CommandEngine
import com.example.domain.DeviceActionHelper
import com.example.domain.PendingAction
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Lot6DeviceActionsTest {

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
    fun commandEngine_handlesFlashlightVolumeDirectionsAndCalendar() = runBlocking {
        val lampOn = engine.handleInput("allume la lampe", pending = null, language = "fr")
        assertEquals(true, lampOn.flashlightOn)
        val lampOff = engine.handleInput("éteins la lampe torche", pending = null, language = "fr")
        assertEquals(false, lampOff.flashlightOn)
        val lampOnAr = engine.handleInput("شغل المصباح", pending = null, language = "ar")
        assertEquals(true, lampOnAr.flashlightOn)
        val lampOffAr = engine.handleInput("اطفئ المصباح", pending = null, language = "ar")
        assertEquals(false, lampOffAr.flashlightOn)

        val volUp = engine.handleInput("monte le volume", pending = null, language = "fr")
        assertEquals(DeviceActionHelper.VolumeCommand.UP, volUp.volumeCommand)
        val volDown = engine.handleInput("baisse le volume", pending = null, language = "fr")
        assertEquals(DeviceActionHelper.VolumeCommand.DOWN, volDown.volumeCommand)
        val volMute = engine.handleInput("coupe le son", pending = null, language = "fr")
        assertEquals(DeviceActionHelper.VolumeCommand.MUTE, volMute.volumeCommand)
        val volUnmute = engine.handleInput("remets le son", pending = null, language = "fr")
        assertEquals(DeviceActionHelper.VolumeCommand.UNMUTE, volUnmute.volumeCommand)
        val volUpAr = engine.handleInput("ارفع الصوت", pending = null, language = "ar")
        assertEquals(DeviceActionHelper.VolumeCommand.UP, volUpAr.volumeCommand)
        val volMuteAr = engine.handleInput("اكتم الصوت", pending = null, language = "ar")
        assertEquals(DeviceActionHelper.VolumeCommand.MUTE, volMuteAr.volumeCommand)

        val dirFr = engine.handleInput("itinéraire vers gare de Lyon", pending = null, language = "fr")
        assertEquals("gare de Lyon", dirFr.directionsQuery)
        val dirAr = engine.handleInput("طريق إلى المطار", pending = null, language = "ar")
        assertEquals("المطار", dirAr.directionsQuery)

        val calFr = engine.handleInput("ajoute à l'agenda réunion équipe demain à 14h", pending = null, language = "fr")
        assertNotNull(calFr.calendarEventTitle)
        assertTrue(calFr.calendarEventTitle!!.contains("réunion"))
        assertNotNull(calFr.calendarEventTimeMs)

        val calAr = engine.handleInput("أضف إلى التقويم موعد الطبيب", pending = null, language = "ar")
        assertEquals("موعد الطبيب", calAr.calendarEventTitle)
    }

    @Test
    fun commandEngine_requiresConfirmationBeforeCallAndSms() = runBlocking {
        val callPrompt = engine.handleInput("appelle 0612345678", pending = null, language = "fr")
        assertNull(callPrompt.dialTarget)
        assertTrue(callPrompt.pendingAction is PendingAction.ConfirmCall)

        val callConfirmed = engine.handleInput("oui", pending = callPrompt.pendingAction, language = "fr")
        assertEquals("0612345678", callConfirmed.dialTarget)
        assertTrue(callConfirmed.clearPending)

        val callCancelled = engine.handleInput("non", pending = callPrompt.pendingAction, language = "fr")
        assertNull(callCancelled.dialTarget)
        assertTrue(callCancelled.clearPending)

        val smsPrompt = engine.handleInput("envoie un sms à 0612345678 : j'arrive", pending = null, language = "fr")
        assertNull(smsPrompt.smsTarget)
        assertTrue(smsPrompt.pendingAction is PendingAction.ConfirmSms)

        val smsConfirmed = engine.handleInput("oui", pending = smsPrompt.pendingAction, language = "fr")
        assertEquals("0612345678", smsConfirmed.smsTarget)
        assertFalse(smsConfirmed.smsBody.isNullOrBlank())
        assertTrue(smsConfirmed.clearPending)
    }
}
