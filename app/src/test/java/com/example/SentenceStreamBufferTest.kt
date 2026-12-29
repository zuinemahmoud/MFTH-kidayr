package com.example

import com.example.voice.SentenceStreamBuffer
import org.junit.Assert.assertEquals
import org.junit.Test

class SentenceStreamBufferTest {

    @Test
    fun splitsSentencesIncrementallyWithoutWaitingForEnd() {
        val emitted = mutableListOf<String>()
        val buffer = SentenceStreamBuffer { emitted.add(it) }

        buffer.append("Bonjour ! ")
        assertEquals(listOf("Bonjour !"), emitted)

        buffer.append("Tu as un rendez-vous demain à 10h. ")
        assertEquals(listOf("Bonjour !", "Tu as un rendez-vous demain à 10h."), emitted)

        buffer.append("Il faut aussi acheter 2.5 kg de pommes")
        assertEquals(2, emitted.size)

        buffer.finish()
        assertEquals(3, emitted.size)
        assertEquals("Il faut aussi acheter 2.5 kg de pommes", emitted[2])
    }

    @Test
    fun flushesOnEllipsisAndArabicComma() {
        val ellipsisEmitted = mutableListOf<String>()
        val ellipsisBuffer = SentenceStreamBuffer { ellipsisEmitted.add(it) }
        ellipsisBuffer.append("Un instant… ")
        assertEquals(listOf("Un instant…"), ellipsisEmitted)

        val arEmitted = mutableListOf<String>()
        val arBuffer = SentenceStreamBuffer { arEmitted.add(it) }
        arBuffer.append("مرحباً بك يا صديقي العزيز في يومك الجميل، كيف حالك اليوم؟")
        assertEquals(2, arEmitted.size)
        assertEquals("كيف حالك اليوم؟", arEmitted[1])
    }
}
