package com.example

import com.example.data.MemoNoteEntity
import com.example.domain.LearnedFactDetector
import com.example.domain.MemoryAnalyzer
import com.example.domain.ProposalReplyResult
import com.example.domain.SaveProposal
import com.example.domain.SmartSaveDetector
import com.example.reminders.ReminderScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainHardeningTest {

    @Test
    fun memoryAnalyzer_selectsRelevantArabicNotesWithNormalization() {
        val notes = listOf(
            MemoNoteEntity(id = 1, title = "قائمة المشتريات", content = "شراء الحليب والخبز والجبنة", category = "Achats"),
            MemoNoteEntity(id = 2, title = "موعد الطبيب", content = "فحص الاسنان يوم الاثنين", category = "Rendez-vous"),
            MemoNoteEntity(id = 3, title = "فكرة مشروع", content = "تطبيق بسيط للملاحظات", category = "Idées"),
        )

        val shopping = MemoryAnalyzer.selectRelevantNotes(notes, "حليب")
        assertTrue(shopping.isNotEmpty())
        assertEquals(1L, shopping.first().id)

        val dentist = MemoryAnalyzer.selectRelevantNotes(notes, "طبيب أسنان")
        assertTrue(dentist.isNotEmpty())
        assertEquals(2L, dentist.first().id)
    }

    @Test
    fun memoryAnalyzer_detectsArabicDuplicatesAndReclassifications() {
        val notes = listOf(
            MemoNoteEntity(id = 1, title = "شراء حليب وخبز", content = "من السوبرماركت اليوم", category = "Divers"),
            MemoNoteEntity(id = 2, title = "شراء حليب وخبز", content = "من السوبرماركت", category = "Divers"),
            MemoNoteEntity(id = 3, title = "موعد طبيب", content = "دكتور الأسنان الساعة العاشرة", category = "Divers"),
        )

        val duplicates = MemoryAnalyzer.findDuplicates(notes)
        assertTrue(duplicates.any { setOf(it.noteA.id, it.noteB.id) == setOf(1L, 2L) })

        val suggestions = MemoryAnalyzer.suggestReclassifications(notes)
        assertTrue(suggestions.any { it.note.id == 1L && it.suggestedCategory == "Achats" })
        assertTrue(suggestions.any { it.note.id == 3L && it.suggestedCategory == "Rendez-vous" })
    }

    @Test
    fun memoryAnalyzer_detectsArabicPreferenceContradiction() {
        val notes = listOf(
            MemoNoteEntity(id = 1, title = "تفضيل القهوة", content = "أحب القهوة في الصباح", category = "Divers"),
            MemoNoteEntity(id = 2, title = "ملاحظة القهوة", content = "لا أحب القهوة أبداً", category = "Divers"),
        )

        val hints = MemoryAnalyzer.findContradictions(notes)
        assertTrue(hints.isNotEmpty())
    }

    @Test
    fun smartSaveDetector_escapesRegexSpecialCharsInCustomCategories() {
        val proposal = SaveProposal(
            title = "Apprendre les templates",
            content = "Revoir les bases du langage",
            category = "Divers",
            reasonFr = "une idée",
        )
        val categories = listOf("C++ (Test)", "A/B [Proj]")

        val result = SmartSaveDetector.interpretReply(
            rawReply = "mets-le dans C++ (Test)",
            proposal = proposal,
            availableCategories = categories,
        )
        assertTrue(result is ProposalReplyResult.Corrected)
        val corrected = result as ProposalReplyResult.Corrected
        assertEquals("C++ (Test)", corrected.updated.category)
    }

    @Test
    fun smartSaveDetector_handlesArabicSmallTalkQuestionsAndReplies() {
        assertNull(SmartSaveDetector.detectUsefulInfo("مرحبا"))
        assertNull(SmartSaveDetector.detectUsefulInfo("السلام عليكم"))
        assertNull(SmartSaveDetector.detectUsefulInfo("ما هو الطقس اليوم؟"))
        assertNull(SmartSaveDetector.detectUsefulInfo("هل يمكنني حفظ هذا؟"))

        val proposal = SaveProposal(
            title = "Test",
            content = "Contenu test",
            category = "Divers",
            reasonFr = "une tâche",
        )
        assertEquals(ProposalReplyResult.Confirmed, SmartSaveDetector.interpretReply("نعم", proposal, emptyList()))
        assertEquals(ProposalReplyResult.Confirmed, SmartSaveDetector.interpretReply("احفظها", proposal, emptyList()))
        assertEquals(ProposalReplyResult.Rejected, SmartSaveDetector.interpretReply("لا شكراً", proposal, emptyList()))
        assertEquals(ProposalReplyResult.Rejected, SmartSaveDetector.interpretReply("إلغاء", proposal, emptyList()))
    }

    @Test
    fun learnedFactDetector_handlesAccentsLigaturesAndArabicSafely() {
        val fr = LearnedFactDetector.detect("Je m'appelle Élodie-Claire")
        assertNotNull(fr)
        assertEquals("Identité", fr?.second)
        assertTrue(fr?.first?.contains("Élodie-Claire") == true)

        // Ligature / combining marks cause NFD length mismatch — must not throw IndexOutOfBoundsException
        val diacritic = LearnedFactDetector.detect("e\u0301tude je m’appelle François-Xavier")
        assertNotNull(diacritic)
        assertEquals("Identité", diacritic?.second)
        assertTrue(diacritic?.first?.contains("François-Xavier") == true)

        val ar = LearnedFactDetector.detect("اسمي أحمد")
        assertNotNull(ar)
        assertEquals("Identité", ar?.second)
        assertTrue(ar?.first?.contains("احمد") == true)
    }

    @Test
    fun reminderScheduler_nextRecurrenceAdvancesOverdueTimestamps() {
        val now = System.currentTimeMillis()
        val threeDaysAgo = now - 3L * 24L * 60L * 60L * 1000L

        val nextDaily = ReminderScheduler.nextRecurrenceMillis(threeDaysAgo, "DAILY")
        assertNotNull(nextDaily)
        assertTrue(nextDaily!! > now)

        val nextWeekly = ReminderScheduler.nextRecurrenceMillis(threeDaysAgo, "WEEKLY")
        assertNotNull(nextWeekly)
        assertTrue(nextWeekly!! > now)

        assertNull(ReminderScheduler.nextRecurrenceMillis(now, "NONE"))
    }
}
