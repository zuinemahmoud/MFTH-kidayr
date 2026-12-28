package com.example.voice

/**
 * Accumulates streamed text tokens and emits complete sentences immediately
 * so Android TextToSpeech can start reading aloud before generation finishes.
 */
class SentenceStreamBuffer(
    private val onSentenceReady: (String) -> Unit,
) {
    private val buffer = StringBuilder()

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
    }

    private fun flushCompleteSentences(forceAll: Boolean) {
        while (buffer.isNotEmpty()) {
            val content = buffer.toString()
            val boundaryIndex = findSentenceBoundary(content)
            if (boundaryIndex >= 0) {
                val sentence = content.substring(0, boundaryIndex + 1).trim()
                buffer.delete(0, boundaryIndex + 1)
                if (sentence.any { it.isLetterOrDigit() }) {
                    onSentenceReady(sentence)
                }
            } else if (forceAll) {
                val remaining = content.trim()
                buffer.clear()
                if (remaining.any { it.isLetterOrDigit() }) {
                    onSentenceReady(remaining)
                }
            } else {
                break
            }
        }
    }

    private fun findSentenceBoundary(text: String): Int {
        for (i in text.indices) {
            val ch = text[i]
            when (ch) {
                '\n' -> return i
                '.', '!', '?' -> {
                    // Avoid splitting decimals like 3.14 or abbreviations when followed immediately by a letter/digit
                    val next = text.getOrNull(i + 1)
                    if (next == null || next.isWhitespace() || next == '»' || next == '"') {
                        if (i >= 4) return i
                    }
                }
                ';', ':' -> {
                    val next = text.getOrNull(i + 1)
                    if (i >= 55 && (next == null || next.isWhitespace())) {
                        return i
                    }
                }
            }
        }
        return -1
    }
}
