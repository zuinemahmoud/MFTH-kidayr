package com.example.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import androidx.core.content.ContextCompat
import com.example.domain.AppDiagnostics
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.sqrt

/**
 * Lightweight microphone voice-activity detector used ONLY while TTS is speaking
 * in interactive/hands-free mode so the user can interrupt naturally by speaking.
 *
 * Uses hardware AcousticEchoCanceler (AEC) and NoiseSuppressor (NS) when supported
 * by the device so speaker output does not trigger false self-interruptions.
 */
class AutoBargeInMonitor(
    private val context: Context,
) {
    private val running = AtomicBoolean(false)
    private val triggered = AtomicBoolean(false)
    private val sessionSeq = AtomicInteger(0)
    @Volatile private var workerThread: Thread? = null
    @Volatile private var audioRecord: AudioRecord? = null
    @Volatile var aecActive: Boolean = false
        private set
    @Volatile var nsActive: Boolean = false
        private set

    fun isRunning(): Boolean = running.get()

    @SuppressLint("MissingPermission")
    fun start(
        sensitivity: Float,
        onAudioFxReady: ((aec: Boolean, ns: Boolean) -> Unit)? = null,
        onSpeechDetected: () -> Unit,
    ) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        stop()
        val mySession = sessionSeq.incrementAndGet()
        triggered.set(false)
        running.set(true)

        val clamped = sensitivity.coerceIn(0.2f, 1.0f)
        // Higher sensitivity => lower multiplier above noise floor & lower minimum RMS
        val ratioThreshold = (3.6f - clamped * 1.9f).coerceIn(1.6f, 3.2f)
        val minAbsoluteRms = (1600.0 - clamped * 850.0).coerceIn(650.0, 1600.0)

        val thread = Thread({
            val sampleRate = 16000
            val channelConfig = AudioFormat.CHANNEL_IN_MONO
            val encoding = AudioFormat.ENCODING_PCM_16BIT
            val minBuf = AudioRecord.getMinBufferSize(sampleRate, channelConfig, encoding)
                .coerceAtLeast(sampleRate / 10 * 2)
            val frameSamples = 640 // ~40ms per frame
            val buffer = ShortArray(frameSamples)

            val record = createBestRecord(sampleRate, channelConfig, encoding, minBuf * 2)
                ?: run {
                    running.set(false)
                    return@Thread
                }
            audioRecord = record

            var aec: AcousticEchoCanceler? = null
            var ns: NoiseSuppressor? = null

            try {
                if (record.state != AudioRecord.STATE_INITIALIZED ||
                    !running.get() ||
                    sessionSeq.get() != mySession
                ) {
                    return@Thread
                }

                // Attach hardware Acoustic Echo Cancellation & Noise Suppression when available
                val sessionId = record.audioSessionId
                aec = runCatching {
                    if (AcousticEchoCanceler.isAvailable()) {
                        AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
                    } else null
                }.getOrNull()
                ns = runCatching {
                    if (NoiseSuppressor.isAvailable()) {
                        NoiseSuppressor.create(sessionId)?.apply { enabled = true }
                    } else null
                }.getOrNull()

                aecActive = aec?.enabled == true
                nsActive = ns?.enabled == true
                onAudioFxReady?.invoke(aecActive, nsActive)
                AppDiagnostics.log(
                    "STT",
                    "Barge-in audio FX: AEC=${if (aecActive) "ON" else "OFF"}, NS=${if (nsActive) "ON" else "OFF"}",
                )

                record.startRecording()

                var calibrationFrames = 0
                var baselineSum = 0.0
                var baselineRms = 420.0
                var consecutiveSpikes = 0
                // Wait ~360ms to learn residual echo floor (even shorter once AEC is active)
                val maxCalibrationFrames = if (aecActive) 6 else 10

                while (running.get() && sessionSeq.get() == mySession && !Thread.currentThread().isInterrupted) {
                    val read = record.read(buffer, 0, buffer.size)
                    if (read == AudioRecord.ERROR_INVALID_OPERATION ||
                        read == AudioRecord.ERROR_BAD_VALUE ||
                        read == AudioRecord.ERROR_DEAD_OBJECT
                    ) {
                        break
                    }
                    if (read <= 0) continue

                    var sumSq = 0.0
                    var zeroCrossings = 0
                    var prev = buffer[0]
                    for (i in 0 until read) {
                        val cur = buffer[i]
                        val s = cur.toDouble()
                        sumSq += s * s
                        if (i > 0 && ((cur >= 0 && prev < 0) || (cur < 0 && prev >= 0))) {
                            zeroCrossings++
                        }
                        prev = cur
                    }
                    val rms = sqrt(sumSq / read)
                    val zcr = zeroCrossings.toDouble() / read.toDouble()

                    if (calibrationFrames < maxCalibrationFrames) {
                        baselineSum += rms
                        calibrationFrames++
                        if (calibrationFrames == maxCalibrationFrames) {
                            baselineRms = (baselineSum / maxCalibrationFrames).coerceAtLeast(200.0)
                        }
                        continue
                    }

                    // Human speech generally stays within a mid-band ZCR; filter out steady hum or sharp clicks/hiss
                    val speechLikeZcr = zcr in 0.015..0.38
                    val effectiveRatio = if (aecActive) (ratioThreshold * 0.90f).coerceAtLeast(1.45f) else ratioThreshold
                    val threshold = maxOf(minAbsoluteRms, baselineRms * effectiveRatio)
                    val requiredConsecutive = if (aecActive) 3 else 4

                    if (rms > threshold && speechLikeZcr) {
                        consecutiveSpikes++
                        if (consecutiveSpikes >= requiredConsecutive &&
                            sessionSeq.get() == mySession &&
                            triggered.compareAndSet(false, true)
                        ) {
                            running.set(false)
                            onSpeechDetected()
                            break
                        }
                    } else {
                        consecutiveSpikes = 0
                        // Slowly track ambient drift while capping upward spike drift
                        baselineRms = (baselineRms * 0.96 + rms * 0.04).coerceIn(180.0, 2800.0)
                    }
                }
            } catch (_: Throwable) {
                // Gracefully exit if mic becomes unavailable
            } finally {
                running.set(false)
                aecActive = false
                nsActive = false
                runCatching { aec?.release() }
                runCatching { ns?.release() }
                runCatching {
                    if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        record.stop()
                    }
                }
                runCatching { record.release() }
                if (audioRecord === record) {
                    audioRecord = null
                }
            }
        }, "MemoAutoBargeIn")
        workerThread = thread
        thread.isDaemon = true
        thread.start()
    }

    fun stop() {
        stopInternal(waitMs = 0L)
    }

    fun stopAndWait(timeoutMs: Long = 160L) {
        stopInternal(waitMs = timeoutMs)
    }

    private fun stopInternal(waitMs: Long) {
        sessionSeq.incrementAndGet()
        running.set(false)
        val t = workerThread
        workerThread = null
        t?.interrupt()
        val rec = audioRecord
        if (rec != null && Thread.currentThread() !== t) {
            runCatching {
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
            }
        }
        if (waitMs > 0L && t != null && Thread.currentThread() !== t && t.isAlive) {
            runCatching { t.join(waitMs) }
        }
    }

    @SuppressLint("MissingPermission")
    private fun createBestRecord(
        sampleRate: Int,
        channelConfig: Int,
        encoding: Int,
        bufferSize: Int,
    ): AudioRecord? {
        val sources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.MIC,
        )
        for (source in sources) {
            val rec = runCatching {
                AudioRecord(source, sampleRate, channelConfig, encoding, bufferSize)
            }.getOrNull()
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                return rec
            }
            runCatching { rec?.release() }
        }
        return null
    }
}
