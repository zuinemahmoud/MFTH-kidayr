package com.example.online

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import java.io.File

class OnlineAudioHelper(private val context: Context) {
    private var mediaRecorder: MediaRecorder? = null
    private var mediaPlayer: MediaPlayer? = null
    private var currentAudioFile: File? = null

    @Synchronized
    fun startRecording(): File? {
        cancelRecording()
        var targetFile: File? = null
        return runCatching {
            val file = File(context.cacheDir, "stt_capture_${System.currentTimeMillis()}.m4a")
            targetFile = file
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(16000)
                setAudioEncodingBitRate(64000)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = recorder
            currentAudioFile = file
            file
        }.onFailure {
            runCatching { mediaRecorder?.release() }
            mediaRecorder = null
            currentAudioFile = null
            runCatching { targetFile?.delete() }
        }.getOrNull()
    }

    @Synchronized
    fun stopRecording(): File? {
        val file = currentAudioFile
        runCatching {
            mediaRecorder?.stop()
        }
        runCatching {
            mediaRecorder?.release()
        }
        mediaRecorder = null
        currentAudioFile = null
        return if (file != null && file.exists() && file.length() > 0L) {
            file
        } else {
            runCatching { file?.delete() }
            null
        }
    }

    @Synchronized
    fun cancelRecording() {
        val file = currentAudioFile
        runCatching { mediaRecorder?.stop() }
        runCatching { mediaRecorder?.release() }
        mediaRecorder = null
        currentAudioFile = null
        runCatching { file?.delete() }
    }

    @Synchronized
    fun playAudioFile(file: File, onFinished: () -> Unit = {}) {
        stopPlayback()
        runCatching {
            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    stopPlayback()
                    onFinished()
                }
                setOnErrorListener { _, _, _ ->
                    stopPlayback()
                    onFinished()
                    true
                }
                prepare()
                start()
            }
        }.onFailure {
            stopPlayback()
            onFinished()
        }
    }

    @Synchronized
    fun stopPlayback() {
        runCatching {
            if (mediaPlayer?.isPlaying == true) {
                mediaPlayer?.stop()
            }
        }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
    }

    @Synchronized
    fun release() {
        cancelRecording()
        stopPlayback()
    }
}
