package com.example

import com.example.domain.FrenchDateParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale

class FrenchDateParserTest {

    private fun fixedNow(): Long = Calendar.getInstance(Locale.FRANCE).apply {
        set(2026, Calendar.DECEMBER, 27, 14, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    @Test
    fun parsesTomorrowAtTen() {
        val now = fixedNow()
        val parsed = FrenchDateParser.parse("demain à 10 h appeler le dentiste", now)
        assertNotNull(parsed)
        val cal = Calendar.getInstance(Locale.FRANCE).apply { timeInMillis = parsed!!.epochMillis }
        assertEquals(28, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(10, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, cal.get(Calendar.MINUTE))
        assertTrue(parsed!!.formattedFr.contains("demain à 10h00"))
        assertTrue(parsed.cleanedText.contains("dentiste"))
    }

    @Test
    fun parsesRelativeMinutes() {
        val now = fixedNow()
        val parsed = FrenchDateParser.parse("dans 15 minutes sortir le gâteau", now)
        assertNotNull(parsed)
        val diffMin = (parsed!!.epochMillis - now) / 60_000L
        assertEquals(15L, diffMin)
    }

    @Test
    fun parsesNoonAndExplicitTime() {
        val now = fixedNow()
        val parsed = FrenchDateParser.parse("demain à midi déjeuner", now)
        assertNotNull(parsed)
        val cal = Calendar.getInstance(Locale.FRANCE).apply { timeInMillis = parsed!!.epochMillis }
        assertEquals(12, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, cal.get(Calendar.MINUTE))
    }
}
