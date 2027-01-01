package com.example.domain

import android.app.ActivityManager
import android.content.Context
import android.os.Build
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

data class TurnLatencySample(
    val id: Long,
    val timestamp: Long,
    val source: String,
    val endOfSpeechToTranscriptMs: Long? = null,
    val transcriptToFirstTokenMs: Long? = null,
    val transcriptToFirstAudioMs: Long? = null,
    val totalTurnMs: Long = 0L,
    val cacheHit: Boolean = false,
    val fillerPlayed: Boolean = false,
    val isFastPath: Boolean = false,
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
    val lastSttMs: Long? = null,
    val avgSttMs: Long? = null,
    val lastFirstTokenMs: Long? = null,
    val avgFirstTokenMs: Long? = null,
    val lastFirstAudioMs: Long? = null,
    val avgFirstAudioMs: Long? = null,
    val kvCacheHits: Int = 0,
    val kvCacheMisses: Int = 0,
    val llmBackendLabel: String = "CPU (LiteRT-LM)",
    val turnHistory: List<TurnLatencySample> = emptyList(),
    val events: List<DiagEvent> = emptyList(),
)

/**
 * Lightweight thread-safe ring buffer for on-device diagnostics, per-stage latency profiling,
 * and instant debug inspection without any network telemetry.
 */
object AppDiagnostics {
    private const val MAX_EVENTS = 120
    private const val MAX_TURNS = 25
    private var nextId = 1L
    private var nextTurnId = 1L
    private var totalLatencyMs = 0L

    // Active turn trace (monitored strictly on-device with monotonic elapsedRealtime / currentTimeMillis)
    private var activeTurnStartMs: Long = 0L
    private var pendingSttMs: Long? = null
    private var activeFirstTokenMs: Long? = null
    private var activeFirstAudioMs: Long? = null
    private var activeCacheHit: Boolean = false
    private var activeFillerPlayed: Boolean = false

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

    fun updateLlmBackend(label: String) {
        _snapshot.update { it.copy(llmBackendLabel = label) }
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
    fun recordSttFinalization(endOfSpeechToTranscriptMs: Long) {
        val safe = endOfSpeechToTranscriptMs.coerceAtLeast(0L)
        pendingSttMs = safe
        _snapshot.update { cur ->
            val samples = (cur.turnHistory.mapNotNull { it.endOfSpeechToTranscriptMs } + safe).takeLast(MAX_TURNS)
            cur.copy(
                lastSttMs = safe,
                avgSttMs = samples.average().toLong(),
            )
        }
        log("STT", "Fin parole → texte en ${safe} ms", DiagLevel.PERF)
    }

    @Synchronized
    fun beginTurnTrace(startMs: Long = System.currentTimeMillis()) {
        activeTurnStartMs = startMs
        activeFirstTokenMs = null
        activeFirstAudioMs = null
        activeCacheHit = false
        activeFillerPlayed = false
    }

    @Synchronized
    fun recordFirstToken(elapsedFromTurnStartMs: Long? = null, cacheHit: Boolean = false) {
        if (activeFirstTokenMs != null) return
        val baseStart = activeTurnStartMs
        val elapsed = elapsedFromTurnStartMs
            ?: if (baseStart > 0L) (System.currentTimeMillis() - baseStart).coerceAtLeast(0L) else return
        activeFirstTokenMs = elapsed
        activeCacheHit = cacheHit
        _snapshot.update { cur ->
            val samples = (cur.turnHistory.mapNotNull { it.transcriptToFirstTokenMs } + elapsed).takeLast(MAX_TURNS)
            cur.copy(
                lastFirstTokenMs = elapsed,
                avgFirstTokenMs = samples.average().toLong(),
                kvCacheHits = if (cacheHit) cur.kvCacheHits + 1 else cur.kvCacheHits,
                kvCacheMisses = if (!cacheHit) cur.kvCacheMisses + 1 else cur.kvCacheMisses,
            )
        }
        val tag = if (cacheHit) "cache KV" else "nouvelle session"
        log("LLM", "1er mot en ${elapsed} ms ($tag)", DiagLevel.PERF)
    }

    @Synchronized
    fun recordFirstAudio(elapsedFromTurnStartMs: Long? = null) {
        if (activeFirstAudioMs != null) return
        val baseStart = activeTurnStartMs
        val elapsed = elapsedFromTurnStartMs
            ?: if (baseStart > 0L) (System.currentTimeMillis() - baseStart).coerceAtLeast(0L) else return
        activeFirstAudioMs = elapsed
        _snapshot.update { cur ->
            val samples = (cur.turnHistory.mapNotNull { it.transcriptToFirstAudioMs } + elapsed).takeLast(MAX_TURNS)
            cur.copy(
                lastFirstAudioMs = elapsed,
                avgFirstAudioMs = samples.average().toLong(),
            )
        }
        log("TTS", "1er son en ${elapsed} ms", DiagLevel.PERF)
    }

    @Synchronized
    fun recordFillerPlayed() {
        activeFillerPlayed = true
        log("TTS", "Indice oral rapide joué (« Je regarde… »)", DiagLevel.PERF)
    }

    @Synchronized
    fun recordLatency(
        tag: String,
        durationMs: Long,
        note: String = "",
        isFastPath: Boolean = false,
    ) {
        val safeMs = durationMs.coerceAtLeast(0L)
        totalLatencyMs += safeMs
        val sample = TurnLatencySample(
            id = nextTurnId++,
            timestamp = System.currentTimeMillis(),
            source = note.ifBlank { tag },
            endOfSpeechToTranscriptMs = pendingSttMs,
            transcriptToFirstTokenMs = activeFirstTokenMs,
            transcriptToFirstAudioMs = activeFirstAudioMs,
            totalTurnMs = safeMs,
            cacheHit = activeCacheHit,
            fillerPlayed = activeFillerPlayed,
            isFastPath = isFastPath,
        )
        pendingSttMs = null
        activeTurnStartMs = 0L
        activeFirstTokenMs = null
        activeFirstAudioMs = null
        activeCacheHit = false
        activeFillerPlayed = false

        _snapshot.update { cur ->
            val count = cur.perfSampleCount + 1
            val history = (cur.turnHistory + sample).takeLast(MAX_TURNS)
            cur.copy(
                lastLatencyMs = safeMs,
                perfSampleCount = count,
                avgLatencyMs = totalLatencyMs / count,
                maxLatencyMs = maxOf(cur.maxLatencyMs ?: safeMs, safeMs),
                turnHistory = history,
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
        pendingSttMs = null
        activeTurnStartMs = 0L
        activeFirstTokenMs = null
        activeFirstAudioMs = null
        activeCacheHit = false
        activeFillerPlayed = false
        _snapshot.update {
            it.copy(
                lastLatencyMs = null,
                avgLatencyMs = null,
                maxLatencyMs = null,
                perfSampleCount = 0,
                memoryTrimCount = 0,
                errorCount = 0,
                lastSttMs = null,
                avgSttMs = null,
                lastFirstTokenMs = null,
                avgFirstTokenMs = null,
                lastFirstAudioMs = null,
                avgFirstAudioMs = null,
                kvCacheHits = 0,
                kvCacheMisses = 0,
                turnHistory = emptyList(),
                events = emptyList(),
            )
        }
    }

    fun readDeviceSpecs(context: Context): String {
        val memInfo = ActivityManager.MemoryInfo()
        runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            am?.getMemoryInfo(memInfo)
        }
        val freeMb = memInfo.availMem / (1024L * 1024L)
        val totalMb = memInfo.totalMem / (1024L * 1024L)
        val cores = Runtime.getRuntime().availableProcessors()
        val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "—" }
        return "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · $freeMb/$totalMb Mo RAM · $cores cœurs ($abi)"
    }

    fun formatForClipboard(context: Context, assistantName: String = "Mémo"): String {
        val snap = _snapshot.value
        val rt = Runtime.getRuntime()
        val heapUsedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
        val heapMaxMb = rt.maxMemory() / (1024L * 1024L)
        val storageFreeMb = runCatching { context.filesDir.usableSpace / (1024L * 1024L) }.getOrDefault(-1L)

        val header = buildString {
            appendLine("=== $assistantName Diagnostics & Latence ===")
            appendLine("Appareil : ${readDeviceSpecs(context)}")
            appendLine("STT actif : ${snap.sttEngineLabel}")
            appendLine("TTS actif : ${snap.ttsVoiceLabel} (init ${snap.ttsInitMs?.let { "${it}ms" } ?: "—"})")
            appendLine("Backend LLM : ${snap.llmBackendLabel}")
            appendLine("Cache KV : ${snap.kvCacheHits} hits / ${snap.kvCacheMisses} miss")
            appendLine("STT fin→texte (dernier/moy) : ${snap.lastSttMs ?: "—"} / ${snap.avgSttMs ?: "—"} ms")
            appendLine("1er mot LLM (dernier/moy) : ${snap.lastFirstTokenMs ?: "—"} / ${snap.avgFirstTokenMs ?: "—"} ms")
            appendLine("1er son TTS (dernier/moy) : ${snap.lastFirstAudioMs ?: "—"} / ${snap.avgFirstAudioMs ?: "—"} ms")
            appendLine("Total tour (dernière/moy/max) : ${snap.lastLatencyMs ?: "—"} / ${snap.avgLatencyMs ?: "—"} / ${snap.maxLatencyMs ?: "—"} ms (${snap.perfSampleCount} mesures)")
            appendLine("Heap JVM : $heapUsedMb / $heapMaxMb Mo | Stockage libre : ${if (storageFreeMb >= 0) "$storageFreeMb Mo" else "—"}")
            appendLine("Libérations mémoire : ${snap.memoryTrimCount} | Threads : ${Thread.activeCount()} | Erreurs : ${snap.errorCount}")
            appendLine("------------------------")
        }
        val lines = snap.events.joinToString("\n") { ev ->
            val t = synchronized(timeFormat) { timeFormat.format(Date(ev.timestamp)) }
            "[$t] [${ev.level}] [${ev.tag}] ${ev.message}"
        }
        return header + lines
    }
}
