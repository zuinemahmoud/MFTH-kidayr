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
    val avgLatencyMs: Long? = null,
    val maxLatencyMs: Long? = null,
    val perfSampleCount: Int = 0,
    val memoryTrimCount: Int = 0,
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
    private var totalLatencyMs = 0L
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

    @Synchronized
    fun recordLatency(tag: String, durationMs: Long, note: String = "") {
        val safeMs = durationMs.coerceAtLeast(0L)
        totalLatencyMs += safeMs
        _snapshot.update { cur ->
            val count = cur.perfSampleCount + 1
            cur.copy(
                lastLatencyMs = safeMs,
                perfSampleCount = count,
                avgLatencyMs = totalLatencyMs / count,
                maxLatencyMs = maxOf(cur.maxLatencyMs ?: safeMs, safeMs),
            )
        }
        val suffix = if (note.isNotBlank()) " ($note)" else ""
        log(tag, "Réponse en ${safeMs} ms$suffix", DiagLevel.PERF)
    }

    @Synchronized
    fun recordMemoryTrim(note: String = "Pression mémoire détectée") {
        _snapshot.update { it.copy(memoryTrimCount = it.memoryTrimCount + 1) }
        log("MEM", note, DiagLevel.WARN)
    }

    @Synchronized
    fun clear() {
        totalLatencyMs = 0L
        _snapshot.update {
            it.copy(
                lastLatencyMs = null,
                avgLatencyMs = null,
                maxLatencyMs = null,
                perfSampleCount = 0,
                memoryTrimCount = 0,
                errorCount = 0,
                events = emptyList(),
            )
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
        val rt = Runtime.getRuntime()
        val heapUsedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
        val heapMaxMb = rt.maxMemory() / (1024L * 1024L)
        val storageFreeMb = runCatching { context.filesDir.usableSpace / (1024L * 1024L) }.getOrDefault(-1L)

        val header = buildString {
            appendLine("=== $assistantName Diagnostics ===")
            appendLine("Appareil : ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} (Android ${android.os.Build.VERSION.RELEASE} / API ${android.os.Build.VERSION.SDK_INT})")
            appendLine("STT actif : ${snap.sttEngineLabel}")
            appendLine("TTS actif : ${snap.ttsVoiceLabel}")
            appendLine("Init TTS : ${snap.ttsInitMs?.let { "${it}ms" } ?: "—"}")
            appendLine("Latence (dernière/moy/max) : ${snap.lastLatencyMs ?: "—"} / ${snap.avgLatencyMs ?: "—"} / ${snap.maxLatencyMs ?: "—"} ms (${snap.perfSampleCount} mesures)")
            appendLine("RAM disponible : $freeMb Mo / $totalMb Mo | Heap JVM : $heapUsedMb / $heapMaxMb Mo")
            appendLine("Stockage libre : ${if (storageFreeMb >= 0) "$storageFreeMb Mo" else "—"} | Libérations mémoire : ${snap.memoryTrimCount}")
            appendLine("Threads actifs : ${Thread.activeCount()} | Erreurs session : ${snap.errorCount}")
            appendLine("------------------------")
        }
        val lines = snap.events.joinToString("\n") { ev ->
            val t = synchronized(timeFormat) { timeFormat.format(Date(ev.timestamp)) }
            "[$t] [${ev.level}] [${ev.tag}] ${ev.message}"
        }
        return header + lines
    }
}
