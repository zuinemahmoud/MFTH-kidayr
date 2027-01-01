package com.example

import com.example.data.AiRoutingMode
import com.example.data.MemoSettings
import com.example.domain.HybridRouter
import com.example.domain.ValidatedLlmAction
import com.example.online.OnlineAiClient
import com.example.online.OnlineToolCall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Lot7CloudClientTest {

    @Test
    fun hybridRouter_respectsLocalDefaultAndEscalatesComplexOrMissingLocal() {
        assertFalse(HybridRouter.shouldEscalateToCloud("explique la relativité générale en détail", AiRoutingMode.LOCAL, hasLocalModelAvailable = false))
        assertTrue(HybridRouter.shouldEscalateToCloud("salut", AiRoutingMode.API, hasLocalModelAvailable = true))

        // Hybride: simple query with local model stays local
        assertFalse(HybridRouter.shouldEscalateToCloud("bonjour comment ça va", AiRoutingMode.HYBRID, hasLocalModelAvailable = true))
        // Hybride: complex query escalates to cloud
        assertTrue(HybridRouter.shouldEscalateToCloud("compare l'architecture MVVM et Clean Architecture avec avantages", AiRoutingMode.HYBRID, hasLocalModelAvailable = true))
        assertTrue(HybridRouter.shouldEscalateToCloud("قارن بين الشبكات العصبية المحلية والسحابية بالتفصيل", AiRoutingMode.HYBRID, hasLocalModelAvailable = true))
        // Hybride: no local model installed escalates to cloud
        assertTrue(HybridRouter.shouldEscalateToCloud("quelle est la capitale du Japon", AiRoutingMode.HYBRID, hasLocalModelAvailable = false))
    }

    @Test
    fun onlineClient_hasGeminiOpenAiPresetAndToolSchema() {
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/openai/",
            OnlineAiClient.GEMINI_OPENAI_PRESET_URL,
        )
        val tools = OnlineAiClient.buildOpenAiToolsSchema()
        val names = (0 until tools.length()).map { tools.getJSONObject(it).getJSONObject("function").getString("name") }
        assertEquals(listOf("save_note", "create_reminder", "set_timer", "set_alarm"), names)
    }

    @Test
    fun onlineClient_parsesSseTextToolDeltasAndDone() {
        val textChunk = OnlineAiClient.parseSseLine(
            """data: {"choices":[{"delta":{"content":"Bonjour "}}]}"""
        )
        assertNotNull(textChunk)
        assertEquals("Bonjour ", textChunk!!.textDelta)
        assertFalse(textChunk.isDone)

        val toolChunk1 = OnlineAiClient.parseSseLine(
            """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_1","function":{"name":"set_timer","arguments":"{\"seconds\":"}}]}}]}"""
        )
        assertNotNull(toolChunk1)
        assertEquals(0, toolChunk1!!.toolIndex)
        assertEquals("call_1", toolChunk1.toolId)
        assertEquals("set_timer", toolChunk1.toolName)
        assertEquals("{\"seconds\":", toolChunk1.toolArgsDelta)

        val toolChunk2 = OnlineAiClient.parseSseLine(
            """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"300}"}}]}}]}"""
        )
        assertEquals("300}", toolChunk2?.toolArgsDelta)

        val doneChunk = OnlineAiClient.parseSseLine("data: [DONE]")
        assertNotNull(doneChunk)
        assertTrue(doneChunk!!.isDone)
    }

    @Test
    fun onlineClient_validatesAndConstrainsToolCalls() {
        val now = 1_760_000_000_000L

        val noteAct = OnlineAiClient.validateToolCall(
            OnlineToolCall("1", "save_note", """{"title":"Courses","content":"Lait et pain","category":"Achats"}"""),
            nowMillis = now,
        )
        assertTrue(noteAct is ValidatedLlmAction.CreateNote)
        assertEquals("Achats", (noteAct as ValidatedLlmAction.CreateNote).category)

        val timerAct = OnlineAiClient.validateToolCall(
            OnlineToolCall("2", "set_timer", """{"seconds":180,"label":"Thé"}"""),
            nowMillis = now,
        )
        assertEquals(ValidatedLlmAction.CreateTimer(180, "Thé"), timerAct)

        val invalidTimer = OnlineAiClient.validateToolCall(
            OnlineToolCall("3", "set_timer", """{"seconds":999999}"""),
            nowMillis = now,
        )
        assertNull(invalidTimer)

        val alarmAct = OnlineAiClient.validateToolCall(
            OnlineToolCall("4", "set_alarm", """{"hour":7,"minute":30,"label":"Réveil"}"""),
            nowMillis = now,
        )
        assertEquals(ValidatedLlmAction.CreateAlarm(7, 30, "Réveil"), alarmAct)

        val invalidAlarm = OnlineAiClient.validateToolCall(
            OnlineToolCall("5", "set_alarm", """{"hour":25,"minute":0}"""),
            nowMillis = now,
        )
        assertNull(invalidAlarm)

        val reminderAct = OnlineAiClient.validateToolCall(
            OnlineToolCall("6", "create_reminder", """{"content":"Appeler dentiste","when":"demain à 10h"}"""),
            nowMillis = now,
        )
        assertTrue(reminderAct is ValidatedLlmAction.SuggestReminder)
    }

    @Test
    fun memoSettings_defaultsAreOfflineAndPrivacySafe() {
        val defaults = MemoSettings()
        assertEquals(AiRoutingMode.LOCAL, defaults.aiRoutingMode)
        assertFalse(defaults.onlineModeEnabled)
        assertTrue(defaults.cloudSendNotesContext)
        assertTrue(defaults.cloudSendLearnedMemory)
        assertFalse(defaults.cloudSendRecentHistory)
    }
}
