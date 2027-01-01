package com.example

import com.example.domain.CompanionProfile
import com.example.domain.SoulPromptBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Lot3VoicesAndSoulTest {

    @Test
    fun companionProfile_presetsAndFallbackWork() {
        assertEquals(CompanionProfile.COACH, CompanionProfile.fromKey("coach"))
        assertEquals(CompanionProfile.ASSISTANT, CompanionProfile.fromKey("ASSISTANT"))
        assertEquals(CompanionProfile.AMI, CompanionProfile.fromKey("unknown"))

        assertTrue(CompanionProfile.AMI.useTutoiement)
        assertTrue(CompanionProfile.COACH.useTutoiement)
        assertFalse(CompanionProfile.ASSISTANT.useTutoiement)
        assertEquals(0, CompanionProfile.ASSISTANT.replyLength)
    }

    @Test
    fun soulPromptBuilder_generatesFrenchAndArabicDirectives() {
        val frFormal = SoulPromptBuilder.buildDirectives(
            useTutoiement = false,
            humorLevel = 0,
            replyLength = 0,
            isArabic = false,
        )
        assertTrue(frFormal.contains("Vouvoie"))
        assertTrue(frFormal.contains("sans blague"))
        assertTrue(frFormal.contains("1 phrase"))

        val frPlayful = SoulPromptBuilder.buildDirectives(
            useTutoiement = true,
            humorLevel = 2,
            replyLength = 2,
            isArabic = false,
        )
        assertTrue(frPlayful.contains("Tutoie"))
        assertTrue(frPlayful.contains("taquin"))
        assertTrue(frPlayful.contains("3 à 4 phrases"))

        val arDirective = SoulPromptBuilder.buildDirectives(
            useTutoiement = false,
            humorLevel = 0,
            replyLength = 1,
            isArabic = true,
        )
        assertTrue(arDirective.contains("رسمي"))
        assertTrue(arDirective.contains("جادة"))
        assertTrue(arDirective.contains("جملتين"))
    }
}
