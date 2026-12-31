package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.MemoDatabase
import com.example.data.MemoNoteEntity
import com.example.data.MemoRepository
import com.example.domain.ChecklistHelper
import com.example.domain.CommandEngine
import com.example.domain.MemoryAnalyzer
import com.example.domain.QuickActionCategory
import com.example.domain.QuickActionKind
import com.example.domain.QuickActionsCatalog
import com.example.llm.LocalModelCatalog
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
class ModuleInterconnectionAndLibraryTest {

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
    fun quickActionsCatalog_filtersFrenchArabicAndTemplatesCorrectly() {
        assertTrue(QuickActionsCatalog.stripShortcuts().size >= 4)

        val templates = QuickActionsCatalog.filter(QuickActionCategory.TEMPLATES, "", isArabic = false)
        assertTrue(templates.isNotEmpty())
        assertTrue(templates.all { it.kind == QuickActionKind.CREATE_TEMPLATE_NOTE })
        templates.forEach { tpl ->
            assertTrue(tpl.templateTitle(false).isNotBlank())
            assertTrue(tpl.templateTitle(true).isNotBlank())
            assertTrue(ChecklistHelper.hasChecklist(tpl.templateContent(false)))
            assertTrue(ChecklistHelper.hasChecklist(tpl.templateContent(true)))
        }

        val arSearch = QuickActionsCatalog.filter(null, "مؤقت", isArabic = true)
        assertEquals(1, arSearch.size)
        assertEquals("timer_5", arSearch.first().id)

        val frSearch = QuickActionsCatalog.filter(null, "voyage", isArabic = false)
        assertEquals(1, frSearch.size)
        assertEquals("tpl_travel", frSearch.first().id)
    }

    @Test
    fun localModelCatalog_providesBilingualAdviceAndFormattedSizes() {
        val advice = LocalModelCatalog.readRamAdvice(context)
        assertTrue(advice.headlineFr.isNotBlank())
        assertTrue(advice.headlineAr.isNotBlank())
        assertTrue(advice.recommendedModelIds.isNotEmpty())
        assertTrue(LocalModelCatalog.models.all { it.downloadUrl.startsWith("https://") && it.summaryAr.isNotBlank() })
        assertEquals("512 o", LocalModelCatalog.formatBytes(512))
        assertTrue(LocalModelCatalog.formatBytes(2_500_000).contains("Mo"))
    }

    @Test
    fun commandEngine_linksCreatedNoteAndTemplateChecklistWorks() = runBlocking {
        val reply = engine.handleInput("Note ça : acheter du café et du miel", pending = null, language = "fr")
        assertNotNull(reply.linkedNoteId)

        val savedNote = repo.getNoteById(reply.linkedNoteId!!)
        assertNotNull(savedNote)

        val tpl = QuickActionsCatalog.filter(QuickActionCategory.TEMPLATES, "", isArabic = false).first()
        val tplId = repo.saveNote(
            MemoNoteEntity(
                title = tpl.templateTitle(false),
                content = tpl.templateContent(false),
                category = tpl.templateCategory,
            )
        )
        val loadedTpl = repo.getNoteById(tplId)!!
        val itemsBefore = ChecklistHelper.parseItems(loadedTpl.content)
        assertTrue(itemsBefore.isNotEmpty())
        assertFalse(itemsBefore.first().isChecked)

        val toggled = ChecklistHelper.toggleItemAt(loadedTpl.content, itemsBefore.first().lineIndex)
        assertTrue(ChecklistHelper.parseItems(toggled).first().isChecked)

        val contextMatch = MemoryAnalyzer.selectRelevantNotes(listOf(savedNote!!, loadedTpl), "café", limit = 3)
        assertTrue(contextMatch.any { it.id == savedNote.id })
    }
}
