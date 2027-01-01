package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.MemoDatabase
import com.example.data.MemoRepository
import com.example.data.MemoSettings
import com.example.data.SttEngineMode
import com.example.domain.CommandEngine
import com.example.domain.DeviceActionHelper
import com.example.domain.DictationState
import com.example.domain.DictationTitleDecision
import com.example.domain.DownloadsScannerHelper
import com.example.domain.PendingAction
import com.example.domain.SmartDictationHelper
import com.example.online.OnlineAiClient
import com.example.online.ProviderType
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
class AssistantUpgradeTest {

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
    fun nativeSttAndTtsAreDefaultInSettings() {
        val settings = MemoSettings()
        assertEquals(SttEngineMode.ANDROID_NATIVE, settings.sttEngineMode)
        assertTrue(settings.ttsEnabled)
        assertEquals(1800, settings.sttPauseMs)
        assertTrue(settings.sttAutoOfflineFallback)
        assertFalse(settings.floatingBubbleEnabled)
        assertNull(settings.downloadsFolderUri)
    }

    @Test
    fun onlineAiClient_normalizesDiscoveryUrlAndParsesGeminiAndOpenAiModels() {
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta",
            OnlineAiClient.normalizeDiscoveryBaseUrl(ProviderType.GEMINI, ""),
        )
        assertEquals(
            "https://api.openai.com/v1",
            OnlineAiClient.normalizeDiscoveryBaseUrl(ProviderType.OPENAI_COMPATIBLE, "https://api.openai.com/v1/chat/completions"),
        )
        assertEquals(
            "https://openrouter.ai/api/v1",
            OnlineAiClient.normalizeDiscoveryBaseUrl(ProviderType.OPENAI_COMPATIBLE, "https://openrouter.ai/api/v1/models/"),
        )

        val geminiJson = """
            {
              "models": [
                {
                  "name": "models/gemini-2.5-flash",
                  "supportedGenerationMethods": ["generateContent", "countTokens"]
                },
                {
                  "name": "models/text-embedding-004",
                  "supportedGenerationMethods": ["embedContent"]
                }
              ]
            }
        """.trimIndent()
        val geminiModels = OnlineAiClient.parseDiscoveredModels(ProviderType.GEMINI, geminiJson)
        assertEquals(listOf("gemini-2.5-flash"), geminiModels)

        val openAiJson = """{"data":[{"id":"gpt-4o-mini"},{"id":"gpt-4.1"}]}"""
        val openAiModels = OnlineAiClient.parseDiscoveredModels(ProviderType.OPENAI_COMPATIBLE, openAiJson)
        assertEquals(listOf("gpt-4.1", "gpt-4o-mini"), openAiModels)

        val arrayJson = """["llama-3.3-70b","qwen-2.5"]"""
        val arrayModels = OnlineAiClient.parseDiscoveredModels(ProviderType.OPENAI_COMPATIBLE, arrayJson)
        assertEquals(listOf("llama-3.3-70b", "qwen-2.5"), arrayModels)
    }

    @Test
    fun smartDictationHelper_handlesStartStopNamingAndState() {
        val (started, remainder) = SmartDictationHelper.extractStartDictation("Dicter réunion projet demain matin")
        assertTrue(started)
        assertEquals("réunion projet demain matin", remainder)

        val (arStarted, arRemainder) = SmartDictationHelper.extractStartDictation("ابدأ الإملاء شراء مستلزمات المكتب")
        assertTrue(arStarted)
        assertTrue(arRemainder.contains("شراء"))

        val stopMatch = SmartDictationHelper.matchStopDictation("Penser à appeler Karim demain matin. Arrête dicter")
        assertNotNull(stopMatch)
        assertEquals("Penser à appeler Karim demain matin", stopMatch!!.textBeforeStop)

        val arStop = SmartDictationHelper.matchStopDictation("مراجعة الملفات غداً أوقف الإملاء")
        assertNotNull(arStop)
        assertEquals("مراجعة الملفات غداً", arStop!!.textBeforeStop)

        val state = DictationState(isActive = true, segments = listOf("Acheter du lait", "et du pain"))
        assertEquals("Acheter du lait et du pain", state.combinedText)
        assertEquals(6, state.wordCount)

        val (suggestedTitle, category) = SmartDictationHelper.suggestTitleAndCategory("Acheter du lait et du pain", isArabic = false)
        assertEquals("Acheter du lait et du pain", suggestedTitle)
        assertEquals("Achats", category)

        assertEquals(
            DictationTitleDecision.Save("Acheter du lait et du pain", "Achats"),
            SmartDictationHelper.interpretTitleReply("auto", suggestedTitle, category),
        )
        assertEquals(
            DictationTitleDecision.Save("Liste courses", "Achats"),
            SmartDictationHelper.interpretTitleReply("sous le nom Liste courses", suggestedTitle, category),
        )
        assertEquals(
            DictationTitleDecision.Cancel,
            SmartDictationHelper.interpretTitleReply("non", suggestedTitle, category),
        )
    }

    @Test
    fun commandEngine_routesClipboardWebsitesMusicDownloadsAndDictationNaming() = runBlocking {
        val copyDirect = engine.handleInput("Copie bonjour tout le monde", pending = null)
        assertEquals("bonjour tout le monde", copyDirect.copyText)

        val copyLast = engine.handleInput("Copie ta réponse", pending = null)
        assertTrue(copyLast.copyLastReply)

        val readClip = engine.handleInput("Lis le presse-papier", pending = null)
        assertTrue(readClip.readClipboard)

        val saveClip = engine.handleInput("Enregistre le presse-papier", pending = null)
        assertTrue(saveClip.saveClipboardAsNote)

        val openSite = engine.handleInput("Ouvre le site wikipedia.org", pending = null)
        assertEquals("wikipedia.org", openSite.websiteToOpen)
        assertEquals("https://wikipedia.org", DeviceActionHelper.normalizeWebsiteUrl("wikipedia.org"))
        assertEquals("https://www.youtube.com", DeviceActionHelper.normalizeWebsiteUrl("YouTube"))

        val playMusic = engine.handleInput("Mets de la musique de Fairouz", pending = null)
        assertEquals("Fairouz", playMusic.musicQuery)

        val openMusic = engine.handleInput("Ouvre la musique", pending = null)
        assertTrue(openMusic.openMusicOnly)

        val scanDl = engine.handleInput("Scanne mon dossier téléchargements", pending = null)
        assertTrue(scanDl.scanDownloads)
        assertNull(scanDl.downloadsFilterQuery)

        val filterDl = engine.handleInput("Cherche facture dans téléchargements", pending = null)
        assertTrue(filterDl.scanDownloads)
        assertEquals("facture", filterDl.downloadsFilterQuery)

        val openDl = engine.handleInput("Ouvre dernier téléchargement", pending = null)
        assertNotNull(openDl.openDownloadFileQuery)

        val namingReply = engine.handleInput(
            rawInput = "sous le nom Idée application",
            pending = PendingAction.NameDictation(
                content = "Créer un assistant vocal hors ligne rapide",
                suggestedTitle = "Créer un assistant vocal…",
                category = "Idées",
            ),
        )
        assertTrue(namingReply.clearPending)
        assertNotNull(namingReply.linkedNoteId)
        val savedNote = repo.getNoteById(namingReply.linkedNoteId!!)
        assertNotNull(savedNote)
        assertEquals("Idée application", savedNote!!.title)
        assertEquals("Créer un assistant vocal hors ligne rapide", savedNote.content)
    }

    @Test
    fun downloadsScannerHelper_formatsSizesReadable() {
        assertEquals("512 o", DownloadsScannerHelper.formatBytes(512L))
        assertTrue(DownloadsScannerHelper.formatBytes(2048L).contains("Ko"))
        assertTrue(DownloadsScannerHelper.formatBytes(3L * 1024L * 1024L).contains("Mo"))
    }
}
