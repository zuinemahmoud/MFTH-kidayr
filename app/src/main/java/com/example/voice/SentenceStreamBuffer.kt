package com.example.voice

/**
 * Accumulates streamed text tokens and emits complete sentences immediately
 * so Android TextToSpeech can start reading aloud before generation finishes.
 */
class SentenceStreamBuffer(
    private val onSentenceReady: (String) -> Unit,
) {
    private val buffer = StringBuilder()
    private var emittedAny = false

    fun append(chunk: String) {
        if (chunk.isEmpty()) return
        buffer.append(chunk)
        flushCompleteSentences(forceAll = false)
    }

    fun finish() {
        flushCompleteSentences(forceAll = true)
    }

    fun reset() {
        buffer.clear()
        emittedAny = false
    }

    private fun flushCompleteSentences(forceAll: Boolean) {
        while (buffer.isNotEmpty()) {
            val boundaryIndex = findSentenceBoundary(buffer)
            if (boundaryIndex >= 0) {
                val sentence = buffer.substring(0, boundaryIndex + 1).trim()
                buffer.delete(0, boundaryIndex + 1)
                if (sentence.any { it.isLetterOrDigit() }) {
                    emittedAny = true
                    onSentenceReady(sentence)
                }
            } else if (forceAll) {
                val remaining = buffer.toString().trim()
                buffer.clear()
                if (remaining.any { it.isLetterOrDigit() }) {
                    emittedAny = true
                    onSentenceReady(remaining)
                }
            } else {
                break
            }
        }
    }

    private fun findSentenceBoundary(text: CharSequence): Int {
        for (i in 0 until text.length) {
            val ch = text[i]
            when (ch) {
                '\n' -> return i
                '.', '!', '?', '؟', '…' -> {
                    val next = if (i + 1 < text.length) text[i + 1] else null
                    if (next == null || next.isWhitespace() || next == '»' || next == '"') {
                        if (i >= 3) return i
                    }
                }
                ',', '،' -> {
                    // Flush the very first clause quickly so voice response begins immediately
                    val next = if (i + 1 < text.length) text[i + 1] else null
                    if (!emittedAny && i >= 24 && (next == null || next.isWhitespace())) {
                        return i
                    }
                }
                ';', '؛', ':' -> {
                    val next = if (i + 1 < text.length) text[i + 1] else null
                    if (i >= 36 && (next == null || next.isWhitespace())) {
                        return i
                    }
                }
            }
        }
        return -1
    }
}
