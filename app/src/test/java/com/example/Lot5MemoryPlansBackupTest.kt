package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.backup.BackupCrypto
import com.example.data.MemoNoteEntity
import com.example.domain.ChecklistHelper
import com.example.domain.LearnedMemoryStore
import com.example.domain.LocalEmbeddingProvider
import com.example.domain.MemoryAnalyzer
import com.example.domain.SemanticSearchEngine
import kotlinx.coroutines.runBlocking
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
class Lot5MemoryPlansBackupTest {

    @Test
    fun backupCrypto_encryptDecryptRoundTripAndRejectsBadPasswordOrTampering() {
        val sampleJson = """{"formatVersion":3,"notes":[{"title":"Secret","content":"Plan d'été 🌞"}]}"""
        val envelope = BackupCrypto.encrypt(sampleJson, "motdepasse-fort-2027", iterations = 10_000)

        assertTrue(BackupCrypto.isEncryptedEnvelope(envelope))
        assertFalse(BackupCrypto.isEncryptedEnvelope(sampleJson))
        assertFalse(envelope.contains("Plan d'été"))

        val decrypted = BackupCrypto.decrypt(envelope, "motdepasse-fort-2027")
        assertTrue(decrypted.isSuccess)
        assertEquals(sampleJson, decrypted.getOrThrow())

        val wrongPass = BackupCrypto.decrypt(envelope, "mauvais-mdp")
        assertTrue(wrongPass.isFailure)

        val tampered = envelope.replaceFirst("\"ciphertext\": \"", "\"ciphertext\": \"A")
        val tamperedRes = BackupCrypto.decrypt(tampered, "motdepasse-fort-2027")
        assertTrue(tamperedRes.isFailure)
    }

    @Test(expected = IllegalArgumentException::class)
    fun backupCrypto_rejectsShortPassphrase() {
        BackupCrypto.encrypt("{}", "12345", iterations = 10_000)
    }

    @Test
    fun checklistHelper_parsesUpdatesAndTracksDatedPlanSteps() {
        val content = """
            - [ ] Réserver billet @2027-01-10
            - [x] Faire valise @2027-01-12
            - [ ] Acheter adaptateur
        """.trimIndent()

        val items = ChecklistHelper.parseItems(content)
        assertEquals(3, items.size)
        assertEquals("Réserver billet", items[0].text)
        assertEquals("2027-01-10", items[0].dueDateIso)
        assertNotNull(items[0].dueDateMs)
        assertTrue(items[1].isChecked)
        assertNull(items[2].dueDateIso)

        assertTrue(ChecklistHelper.isOverdue(items[0], todayIsoStr = "2027-01-15"))
        assertFalse(ChecklistHelper.isOverdue(items[1], todayIsoStr = "2027-01-15"))
        assertFalse(ChecklistHelper.isOverdue(items[2], todayIsoStr = "2027-01-15"))

        val next = ChecklistHelper.nextDatedStep(content)
        assertEquals("Réserver billet", next?.text)

        val toggled = ChecklistHelper.toggleItemAt(content, 0)
        assertTrue(toggled.startsWith("- [x] Réserver billet @2027-01-10"))

        val dated = ChecklistHelper.setItemDueDate(content, 2, "2027-02-01")
        assertTrue(dated.contains("- [ ] Acheter adaptateur @2027-02-01"))

        val cleared = ChecklistHelper.setItemDueDate(dated, 2, null)
        assertTrue(cleared.contains("- [ ] Acheter adaptateur"))
        assertFalse(cleared.contains("@2027-02-01"))
    }

    @Test
    fun hybridMemorySelection_surfacesFrenchAndArabicSynonyms() {
        val notes = listOf(
            MemoNoteEntity(id = 1, title = "RDV dentiste", content = "Contrôle annuel mardi", category = "Santé"),
            MemoNoteEntity(id = 2, title = "موعد اسنان", content = "فحص سنوي الثلاثاء", category = "Santé"),
            MemoNoteEntity(id = 3, title = "Courses week-end", content = "Acheter du pain et du lait", category = "Achats"),
        )

        val frMatches = MemoryAnalyzer.selectRelevantNotes(notes, "docteur", limit = 2)
        assertTrue(frMatches.any { it.id == 1L })

        val arMatches = MemoryAnalyzer.selectRelevantNotes(notes, "طبيب", limit = 2)
        assertTrue(arMatches.any { it.id == 2L })
    }

    @Test
    fun semanticSearch_supportsPluggableDenseEmbeddingProvider() {
        val notes = listOf(
            MemoNoteEntity(id = 1, title = "Alpha", content = "note un", category = "Divers"),
            MemoNoteEntity(id = 2, title = "Beta", content = "note deux", category = "Divers"),
        )
        val fakeDense = object : LocalEmbeddingProvider {
            override fun similarity(query: String, document: String): Double =
                if (document.contains("Beta")) 0.95 else 0.0
        }
        val scored = SemanticSearchEngine.searchWithScores(
            notes = notes,
            rawQuery = "requête abstraite",
            minScore = 0.2,
            denseProvider = fakeDense,
        )
        assertEquals(1, scored.size)
        assertEquals(2L, scored.first().first.id)
    }

    @Test
    fun learnedMemoryStore_updatesAndPersistsExistingFact() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = LearnedMemoryStore(context)
        store.clearAll()
        assertTrue(store.addFact("J'aime le café sucré", "Préférences"))
        val initial = store.facts.value.first()

        assertTrue(store.updateFact(initial.id, "Je préfère le café sans sucre", "Habitudes"))
        val updated = store.facts.value.first()
        assertEquals(initial.id, updated.id)
        assertEquals("Je préfère le café sans sucre", updated.fact)
        assertEquals("Habitudes", updated.category)

        val reloaded = LearnedMemoryStore(context)
        assertEquals("Je préfère le café sans sucre", reloaded.facts.value.first().fact)
        store.clearAll()
    }
}
