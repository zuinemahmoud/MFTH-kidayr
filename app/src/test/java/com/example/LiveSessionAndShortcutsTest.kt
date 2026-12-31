package com.example

import com.example.data.SaveBehavior
import com.example.domain.LiveSessionSummaryHelper
import com.example.online.OnlineProviderConfig
import com.example.online.ProviderType
import com.example.shortcuts.MemoLaunchContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveSessionAndShortcutsTest {

    @Test
    fun summaryNoteReturnsNullForEmptySession() {
        assertNull(
            LiveSessionSummaryHelper.buildSummaryNote(
                turns = emptyList(),
                isArabic = false,
                assistantName = "Mémo",
            )
        )
        assertNull(
            LiveSessionSummaryHelper.buildSummaryNote(
                turns = listOf("   " to "   "),
                isArabic = true,
                assistantName = "ميمو",
            )
        )
    }

    @Test
    fun summaryNoteExtractsChecklistTasksAndRespectsPrivacy() {
        val note = LiveSessionSummaryHelper.buildSummaryNote(
            turns = listOf(
                "Il faut acheter du pain et du lait ce soir" to "Noté pour ce soir.",
                "Résume ma journée" to "Tu as avancé sur deux projets.",
            ),
            isArabic = false,
            assistantName = "Mémo",
            hasPrivateTurn = true,
            timestampMs = 1_700_000_000_000L,
        )
        assertNotNull(note)
        assertEquals("Tâches", note!!.category)
        assertTrue(note.isPrivate)
        assertTrue(note.title.startsWith("Session vocale ·"))
        assertTrue(note.content.contains("- [ ] Il faut acheter du pain et du lait ce soir"))
        assertTrue(note.content.contains("2 échange(s) avec Mémo"))
    }

    @Test
    fun summaryNoteBuildsArabicIdeasWhenNoActionDetected() {
        val note = LiveSessionSummaryHelper.buildSummaryNote(
            turns = listOf("ما رأيك في فكرة السفر هذا الصيف؟" to "فكرة رائعة للتخطيط المبكر."),
            isArabic = true,
            assistantName = "ميمو",
            hasPrivateTurn = false,
            timestampMs = 1_700_000_000_000L,
        )
        assertNotNull(note)
        assertEquals("Idées", note!!.category)
        assertFalse(note.isPrivate)
        assertTrue(note.title.startsWith("جلسة صوتية ·"))
        assertTrue(note.content.contains("1 تبادل(ات) مع ميمو"))
        assertTrue(note.tags.contains("ملخص"))
    }

    @Test
    fun launchContractValidatesExpectedActions() {
        assertTrue(MemoLaunchContract.isSupportedAction(MemoLaunchContract.ACTION_OPEN_LIVE))
        assertTrue(MemoLaunchContract.isSupportedAction(MemoLaunchContract.ACTION_QUICK_DICTATION))
        assertTrue(MemoLaunchContract.isSupportedAction(MemoLaunchContract.ACTION_NEW_NOTE))
        assertFalse(MemoLaunchContract.isSupportedAction(null))
        assertFalse(MemoLaunchContract.isSupportedAction("android.intent.action.MAIN"))
    }

    @Test
    fun saveBehaviorAndProviderTypesExposeArabicTranslations() {
        SaveBehavior.entries.forEach { behavior ->
            assertTrue(behavior.labelAr.isNotBlank())
            assertTrue(behavior.subtitleAr.isNotBlank())
        }
        ProviderType.entries.forEach { type ->
            assertTrue(type.labelAr.isNotBlank())
        }
        val emptyKeyProvider = OnlineProviderConfig(
            name = "Test",
            type = ProviderType.GEMINI,
            baseUrl = "https://example.com",
            modelName = "gemini-pro",
            apiKey = "",
        )
        assertEquals("بدون مفتاح", emptyKeyProvider.maskedKey(isArabic = true))
        assertEquals("Aucune clé", emptyKeyProvider.maskedKey(isArabic = false))
    }
}
