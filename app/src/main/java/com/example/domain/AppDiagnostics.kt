package com.example.domain

import android.app.ActivityManager
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class DiagLevel { INFO, PERF, WARN, ERROR }

data class DiagEvent(
    val id: Long,
    val timestamp: Long,
    val tag: String,
    val level: DiagLevel,
    val message: String,
)

data class DiagnosticsSnapshot(
    val sttEngineLabel: String = "Android Natif",
    val ttsVoiceLabel: String = "Initialisation…",
    val lastLatencyMs: Long? = null,
    val ttsInitMs: Long? = null,
    val errorCount: Int = 0,
    val events: List<DiagEvent> = emptyList(),
)

/**
 * Lightweight thread-safe ring buffer for on-device diagnostics, latency profiling,
 * and instant debug inspection without any network telemetry.
 */
object AppDiagnostics {
    private const val MAX_EVENTS = 120
    private var nextId = 1L
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.FRANCE)

    private val _snapshot = MutableStateFlow(DiagnosticsSnapshot())
    val snapshot: StateFlow<DiagnosticsSnapshot> = _snapshot.asStateFlow()

    @Synchronized
    fun log(tag: String, message: String, level: DiagLevel = DiagLevel.INFO) {
        val event = DiagEvent(
            id = nextId++,
            timestamp = System.currentTimeMillis(),
            tag = tag,
            level = level,
            message = message,
        )
        _snapshot.update { cur ->
            val nextEvents = (cur.events + event).takeLast(MAX_EVENTS)
            cur.copy(
                errorCount = if (level == DiagLevel.ERROR) cur.errorCount + 1 else cur.errorCount,
                events = nextEvents,
            )
        }
    }

    fun updateSttEngine(label: String) {
        _snapshot.update { it.copy(sttEngineLabel = label) }
    }

    fun updateTtsVoice(label: String, initMs: Long? = null) {
        _snapshot.update {
            it.copy(
                ttsVoiceLabel = label,
                ttsInitMs = initMs ?: it.ttsInitMs,
            )
        }
    }

    fun recordLatency(tag: String, durationMs: Long, note: String = "") {
        _snapshot.update { it.copy(lastLatencyMs = durationMs) }
        val suffix = if (note.isNotBlank()) " ($note)" else ""
        log(tag, "Réponse en ${durationMs} ms$suffix", DiagLevel.PERF)
    }

    @Synchronized
    fun clear() {
        _snapshot.update {
            it.copy(errorCount = 0, events = emptyList())
        }
    }

    fun formatForClipboard(context: Context, assistantName: String = "Mémo"): String {
        val snap = _snapshot.value
        val memInfo = ActivityManager.MemoryInfo()
        runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            am?.getMemoryInfo(memInfo)
        }
        val freeMb = memInfo.availMem / (1024L * 1024L)
        val totalMb = memInfo.totalMem / (1024L * 1024L)

        val header = buildString {
            appendLine("=== $assistantName Diagnostics ===")
            appendLine("STT actif : ${snap.sttEngineLabel}")
            appendLine("TTS actif : ${snap.ttsVoiceLabel}")
            appendLine("Init TTS : ${snap.ttsInitMs?.let { "${it}ms" } ?: "—"}")
            appendLine("Dernière latence : ${snap.lastLatencyMs?.let { "${it}ms" } ?: "—"}")
            appendLine("RAM disponible : $freeMb Mo / $totalMb Mo")
            appendLine("Erreurs session : ${snap.errorCount}")
            appendLine("------------------------")
        }
        val lines = snap.events.joinToString("\n") { ev ->
            val t = synchronized(timeFormat) { timeFormat.format(Date(ev.timestamp)) }
            "[$t] [${ev.level}] [${ev.tag}] ${ev.message}"
        }
        return header + lines
    }
}
