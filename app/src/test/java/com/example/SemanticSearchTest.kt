package com.example

import com.example.data.MemoNoteEntity
import com.example.domain.SemanticSearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SemanticSearchTest {

    private fun note(id: Long, title: String, content: String, category: String = "Divers"): MemoNoteEntity =
        MemoNoteEntity(
            id = id,
            title = title,
            content = content,
            category = category,
            updatedAt = 1_700_000_000_000L + id,
            createdAt = 1_700_000_000_000L + id,
        )

    @Test
    fun findsDentistWhenQueryingMedecin() {
        val notes = listOf(
            note(1, "Appeler le dentiste", "Prendre rendez-vous pour contrôle annuel", "Rendez-vous"),
            note(2, "Liste de pain", "Baguette et croissants à la boulangerie", "Achats"),
        )
        val results = SemanticSearchEngine.search(notes, "médecin")
        assertTrue(results.isNotEmpty())
        assertEquals(1L, results.first().id)
    }

    @Test
    fun findsMilkWhenQueryingCourses() {
        val notes = listOf(
            note(1, "Acheter du lait", "Demander au supermarché du lait entier", "Achats"),
            note(2, "Idée roman", "Écrire un chapitre sur le train de nuit", "Idées"),
        )
        val results = SemanticSearchEngine.search(notes, "courses")
        assertTrue(results.isNotEmpty())
        assertEquals(1L, results.first().id)
    }

    @Test
    fun fuzzyTrigramMatchesMinorTypoAndPlural() {
        val notes = listOf(
            note(1, "Réparer le vélo", "Vérifier les freins avant le départ", "Tâches"),
            note(2, "Anniversaire Paul", "Trouver un cadeau samedi", "Personnes"),
        )
        val results = SemanticSearchEngine.search(notes, "cadeaux")
        assertTrue(results.isNotEmpty())
        assertEquals(2L, results.first().id)
    }

    @Test
    fun emptyQueryReturnsAllNotes() {
        val notes = listOf(
            note(1, "A", "Contenu A"),
            note(2, "B", "Contenu B"),
        )
        assertEquals(2, SemanticSearchEngine.search(notes, "   ").size)
    }

    @Test
    fun findsArabicNotesAndSynonymsIncludingDefiniteArticle() {
        val notes = listOf(
            note(1, "موعد الدكتور", "زيارة طبيب الأسنان يوم الإثنين", "Rendez-vous"),
            note(2, "قائمة التسوق", "شراء الحليب والخبز والفواكه", "Achats"),
        )
        val doctorResults = SemanticSearchEngine.search(notes, "طبيب")
        assertTrue(doctorResults.isNotEmpty())
        assertEquals(1L, doctorResults.first().id)

        val milkResults = SemanticSearchEngine.search(notes, "حليب")
        assertTrue(milkResults.isNotEmpty())
        assertEquals(2L, milkResults.first().id)
    }
}
