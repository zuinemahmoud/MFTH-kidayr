package com.example

import com.example.data.MemoNoteEntity
import com.example.data.MemoRepository
import com.example.domain.ChecklistHelper
import com.example.domain.SemanticSearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchAndFtsHardeningTest {

    @Test
    fun buildFtsQuery_filtersReservedOperatorsAndHandlesFrenchOr() {
        assertNull(MemoRepository.buildFtsQuery("OR"))
        assertNull(MemoRepository.buildFtsQuery("and or NOT near"))
        assertNull(MemoRepository.buildFtsQuery("   ?!  "))
        assertEquals("bague* AND massif*", MemoRepository.buildFtsQuery("bague OR massif"))
        assertEquals("pain* AND lait*", MemoRepository.buildFtsQuery("pain AND lait"))
    }

    @Test
    fun semanticSearch_matchesArabicHamzaVariantsViaClusterLookup() {
        val notes = listOf(
            MemoNoteEntity(id = 1, title = "موعد العيادة", content = "زيارة طبيب الأسنان صباحا", category = "Rendez-vous"),
            MemoNoteEntity(id = 2, title = "سفر الصيف", content = "حجز تذكرة الطائرة والفندق", category = "Divers"),
            MemoNoteEntity(id = 3, title = "قائمة البيت", content = "تنظيف المطبخ وترتيب الغرفة", category = "Tâches"),
        )

        val healthHits = SemanticSearchEngine.search(notes, "دكتور اسنان")
        assertTrue(healthHits.isNotEmpty())
        assertEquals(1L, healthHits.first().id)

        val travelHits = SemanticSearchEngine.search(notes, "إجازة رحلة")
        assertTrue(travelHits.isNotEmpty())
        assertEquals(2L, travelHits.first().id)
    }

    @Test
    fun checklistHelper_handlesAddToggleRemoveAndConvert() {
        val converted = ChecklistHelper.convertLinesToChecklist("- Pain\nLait\n- [x] Oeufs")
        val items = ChecklistHelper.parseItems(converted)
        assertEquals(3, items.size)
        assertEquals("1/3", ChecklistHelper.progressSummary(converted))

        val toggled = ChecklistHelper.toggleItemAt(converted, 0)
        assertEquals("2/3", ChecklistHelper.progressSummary(toggled))

        val added = ChecklistHelper.addItem(toggled, "Fromage")
        assertEquals("2/4", ChecklistHelper.progressSummary(added))

        val removed = ChecklistHelper.removeItemAt(added, 3)
        assertEquals("2/3", ChecklistHelper.progressSummary(removed))
    }
}
