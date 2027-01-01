package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Bundle
import android.speech.tts.TextToSpeech
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

enum class CachedPhrase(val fileKey: String, val textFr: String, val textAr: String) {
    WAIT_LOOKING("wait_looking", "Je regarde.", "دعني أرى."),
    ACK_NOTED("ack_noted", "C'est noté.", "تم التسجيل."),
    ACK_STOP("ack_stop", "D'accord.", "حسناً."),
    ACK_LISTENING("ack_listening", "Je t'écoute.", "أسمعك."),
}

/**
 * Pre-synthesizes short frequent oral phrases to local WAV files in cacheDir
 * so acknowledgement cues and "Je regarde." play instantaneously (<30 ms)
 * while the local LLM computes the first token.
 */
class PhraseCacheManager(context: Context) {
    private val cacheDir = File(context.applicationContext.cacheDir, "tts_phrases").apply { mkdirs() }
    private val readyKeys = ConcurrentHashMap.newKeySet<String>()
    private val isWarming = AtomicBoolean(false)
    @Volatile private var activeSignature: String = ""
    @Volatile private var player: MediaPlayer? = null

    fun currentSignature(lang: String, voiceId: String?, rate: Float): String {
        val cleanLang = if (lang.lowercase().startsWith("ar")) "ar" else "fr"
        val cleanVoice = voiceId.orEmpty().replace(Regex("[^A-Za-z0-9_-]"), "_").take(24)
        val rateBucket = (rate * 100f).toInt()
        return "${cleanLang}_${cleanVoice}_$rateBucket"
    }

    fun phraseFile(phrase: CachedPhrase, signature: String): File =
        File(cacheDir, "${phrase.fileKey}_$signature.wav")

    fun cachedCount(): Int = readyKeys.size

    fun warmCache(
        tts: TextToSpeech,
        lang: String,
        voiceId: String?,
        rate: Float,
    ) {
        val signature = currentSignature(lang, voiceId, rate)
        if (signature == activeSignature && readyKeys.size == CachedPhrase.entries.size) return
        if (!isWarming.compareAndSet(false, true)) return

        if (signature != activeSignature) {
            readyKeys.clear()
            activeSignature = signature
            cacheDir.listFiles()?.forEach { file ->
                if (!file.name.endsWith("_$signature.wav")) runCatching { file.delete() }
            }
        }

        val isAr = lang.lowercase().startsWith("ar")
        Thread({
            runCatching {
                Thread.sleep(450L)
                CachedPhrase.entries.forEach { phrase ->
                    val dest = phraseFile(phrase, signature)
                    if (dest.exists() && dest.length() > 128L) {
                        readyKeys.add(phrase.fileKey)
                    } else {
                        val text = if (isAr) phrase.textAr else phrase.textFr
                        val uid = "cache_${phrase.fileKey}_${System.nanoTime()}"
                        runCatching { tts.synthesizeToFile(text, Bundle(), dest, uid) }
                    }
                }
                Thread.sleep(800L)
                CachedPhrase.entries.forEach { phrase ->
                    val dest = phraseFile(phrase, signature)
                    if (dest.exists() && dest.length() > 128L) {
                        readyKeys.add(phrase.fileKey)
                    }
                }
            }
            isWarming.set(false)
        }, "MemoPhraseCacheWarm").apply {
            isDaemon = true
            start()
        }
    }

    fun isReady(phrase: CachedPhrase): Boolean {
        val sig = activeSignature
        if (sig.isEmpty()) return false
        val file = phraseFile(phrase, sig)
        val ok = file.exists() && file.length() > 128L
        if (ok) readyKeys.add(phrase.fileKey)
        return ok
    }

    fun playIfCached(
        phrase: CachedPhrase,
        onComplete: (() -> Unit)? = null,
    ): Boolean {
        val sig = activeSignature
        if (sig.isEmpty()) return false
        val file = phraseFile(phrase, sig)
        if (!file.exists() || file.length() <= 128L) return false

        stop()
        return runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(file.absolutePath)
                setOnCompletionListener { completed ->
                    runCatching { completed.release() }
                    if (player === completed) player = null
                    onComplete?.invoke()
                }
                setOnErrorListener { failed, _, _ ->
                    runCatching { failed.release() }
                    if (player === failed) player = null
                    onComplete?.invoke()
                    true
                }
                prepare()
                start()
            }
            player = mp
            true
        }.getOrDefault(false)
    }

    fun stop() {
        val current = player
        player = null
        if (current != null) {
            runCatching {
                if (current.isPlaying) current.stop()
            }
            runCatching { current.release() }
        }
    }

    fun release() {
        stop()
    }
}
