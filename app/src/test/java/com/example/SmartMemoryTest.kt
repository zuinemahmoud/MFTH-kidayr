package com.example

import com.example.data.MemoNoteEntity
import com.example.domain.MemoryAnalyzer
import com.example.domain.ProposalReplyResult
import com.example.domain.SmartSaveDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartMemoryTest {

    @Test
    fun ignoresChitchatAndQuestions() {
        assertNull(SmartSaveDetector.detectUsefulInfo("Bonjour"))
        assertNull(SmartSaveDetector.detectUsefulInfo("Merci beaucoup !"))
        assertNull(SmartSaveDetector.detectUsefulInfo("Comment ça va ?"))
        assertNull(SmartSaveDetector.detectUsefulInfo("Est-ce que tu sais où sont mes clés ?"))
    }

    @Test
    fun detectsPhonePreferenceAndTask() {
        val phone = SmartSaveDetector.detectUsefulInfo("Le numéro de Marie est 06 12 34 56 78")
        assertNotNull(phone)
        assertEquals("Personnes", phone!!.category)

        val pref = SmartSaveDetector.detectUsefulInfo("Je préfère le thé vert sans sucre")
        assertNotNull(pref)
        assertEquals("préférence", pref!!.tags)

        val task = SmartSaveDetector.detectUsefulInfo("Il faut acheter du café moulu")
        assertNotNull(task)
        assertEquals("Achats", task!!.category)
    }

    @Test
    fun interpretsCategoryAndTitleCorrections() {
        val proposal = SmartSaveDetector.detectUsefulInfo("Il faut acheter du café")!!
        val res = SmartSaveDetector.interpretReply("mets-le dans Tâches", proposal, emptyList())
        assertTrue(res is ProposalReplyResult.Corrected)
        assertEquals("Tâches", (res as ProposalReplyResult.Corrected).updated.category)

        val titleRes = SmartSaveDetector.interpretReply("titre : Café Arabica", proposal, emptyList())
        assertTrue(titleRes is ProposalReplyResult.Corrected)
        assertEquals("Café Arabica", (titleRes as ProposalReplyResult.Corrected).updated.title)
    }

    @Test
    fun auditsDuplicatesReclassificationAndContradictions() {
        val notes = listOf(
            MemoNoteEntity(1, "Acheter du lait", "Acheter du lait demi-écrémé au magasin", "Divers"),
            MemoNoteEntity(2, "Acheter du lait", "Acheter du lait demi-écrémé au magasin bio", "Achats"),
            MemoNoteEntity(3, "Marie", "Numéro de Marie : 06 11 22 33 44", "Personnes"),
            MemoNoteEntity(4, "Marie", "Numéro de Marie : 06 99 88 77 66", "Personnes"),
        )
        val report = MemoryAnalyzer.audit(notes)
        assertTrue(report.duplicates.isNotEmpty())
        assertTrue(report.reclassifications.any { it.note.id == 1L && it.suggestedCategory == "Achats" })
        assertTrue(report.contradictions.isNotEmpty())
    }
}
