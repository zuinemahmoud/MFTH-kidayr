package com.example.llm

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

sealed class LlmEngineState {
    data object Idle : LlmEngineState()
    data class Loading(val modelName: String) : LlmEngineState()
    data class Ready(val modelName: String, val fileName: String) : LlmEngineState()
    data class ReleasedLowMemory(val previousModelName: String) : LlmEngineState()
    data class Error(val message: String) : LlmEngineState()
}

/**
 * Wraps LiteRT-LM with reusable KV-cached Conversation sessions so the system prompt
 * prefix is NOT re-evaluated on every turn.
 */
class LocalLlmEngine {
    private val mutex = Mutex()
    private val engineLock = Any()
    private var engine: Engine? = null
    private var loadedFileName: String? = null
    private var loadedPath: String? = null

    // Reusable conversation session for KV prefix caching (bounded to keep RAM & latency tight)
    private var cachedConversation: Conversation? = null
    private var cachedSessionKey: String? = null
    private var cachedTurnCount: Int = 0

    private var activeStreams: Int = 0
    private var pendingClose: Engine? = null
    @Volatile private var activeGeneration: Long = 0L

    private val _state = MutableStateFlow<LlmEngineState>(LlmEngineState.Idle)
    val state: StateFlow<LlmEngineState> = _state.asStateFlow()

    val isReady: Boolean
        get() = engine != null && _state.value is LlmEngineState.Ready

    val activeDisplayName: String?
        get() = (_state.value as? LlmEngineState.Ready)?.modelName

    val isKvSessionWarm: Boolean
        get() = synchronized(engineLock) { cachedConversation != null && cachedTurnCount > 0 }

    suspend fun loadModel(file: File, displayName: String): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!file.exists() || !file.isFile || file.length() == 0L) {
                val msg = "Fichier modèle introuvable ou vide."
                _state.value = LlmEngineState.Error(msg)
                return@withContext Result.failure(IllegalStateException(msg))
            }

            if (loadedPath == file.absolutePath && engine != null) {
                return@withContext Result.success(Unit)
            }

            closeInternal()
            _state.value = LlmEngineState.Loading(displayName)

            try {
                val t0 = System.currentTimeMillis()
                val config = EngineConfig(
                    modelPath = file.absolutePath,
                    backend = Backend.CPU(),
                )
                val newEngine = Engine(config)
                newEngine.initialize()
                synchronized(engineLock) {
                    engine = newEngine
                    loadedFileName = file.name
                    loadedPath = file.absolutePath
                }
                _state.value = LlmEngineState.Ready(displayName, file.name)
                com.example.domain.AppDiagnostics.updateLlmBackend("CPU (LiteRT-LM)")
                com.example.domain.AppDiagnostics.log(
                    "LLM",
                    "Modèle $displayName chargé en ${System.currentTimeMillis() - t0} ms",
                )
                Result.success(Unit)
            } catch (e: OutOfMemoryError) {
                closeInternal()
                val msg = "Mémoire insuffisante pour charger $displayName. Essaie un modèle plus léger (Gemma 3 1B ou Qwen3 0.6B)."
                _state.value = LlmEngineState.Error(msg)
                com.example.domain.AppDiagnostics.log("LLM", msg, com.example.domain.DiagLevel.ERROR)
                Result.failure(IllegalStateException(msg, e))
            } catch (e: Throwable) {
                closeInternal()
                val msg = "Impossible de charger $displayName : ${e.localizedMessage ?: "format invalide ou incompatible"}"
                _state.value = LlmEngineState.Error(msg)
                com.example.domain.AppDiagnostics.log("LLM", msg, com.example.domain.DiagLevel.ERROR)
                Result.failure(e)
            }
        }
    }

    fun resetConversationCache() {
        val convToClose = synchronized(engineLock) {
            cachedSessionKey = null
            cachedTurnCount = 0
            cachedConversation.also { cachedConversation = null }
        }
        if (convToClose != null && activeStreams == 0) {
            Thread({ runCatching { convToClose.close() } }, "MemoConvReset").apply {
                isDaemon = true
                start()
            }
        }
    }

    fun streamReply(
        prompt: String,
        systemInstruction: String,
        fastMode: Boolean = true,
        sessionNamespace: String = "default",
        onSessionMode: ((usedKvCache: Boolean) -> Unit)? = null,
    ): Flow<String> = flow {
        val sessionKey = "${loadedPath.orEmpty()}|$sessionNamespace|$fastMode|${systemInstruction.hashCode()}"
        val (activeEngine, startGen) = synchronized(engineLock) {
            val e = engine
            if (e != null) activeStreams++
            e to activeGeneration
        }
        if (activeEngine == null) error("Aucun modèle local chargé.")

        var conversation: Conversation? = null
        var usedCache = false
        var failed = false
        try {
            if (activeGeneration != startGen) return@flow

            val reusable = synchronized(engineLock) {
                if (cachedConversation != null &&
                    cachedSessionKey == sessionKey &&
                    cachedTurnCount < MAX_CACHED_TURNS
                ) {
                    usedCache = true
                    cachedConversation
                } else {
                    val stale = cachedConversation
                    cachedConversation = null
                    cachedSessionKey = null
                    cachedTurnCount = 0
                    stale?.let { s ->
                        Thread({ runCatching { s.close() } }, "MemoConvEvict").apply {
                            isDaemon = true
                            start()
                        }
                    }
                    null
                }
            }

            conversation = reusable ?: activeEngine.createConversation(
                ConversationConfig(
                    systemInstruction = Contents.of(systemInstruction),
                    samplerConfig = SamplerConfig(
                        topK = if (fastMode) 24 else 40,
                        topP = 0.9,
                        temperature = if (fastMode) 0.4 else 0.6,
                    ),
                )
            )
            onSessionMode?.invoke(usedCache)

            conversation.sendMessageStream(
                text = prompt,
                maxOutputToken = if (fastMode) 110 else 280,
            ).collect { message ->
                if (activeGeneration != startGen) return@collect
                val chunk = message.toString()
                if (chunk.isNotEmpty()) {
                    emit(chunk)
                }
            }

            synchronized(engineLock) {
                if (activeGeneration == startGen && engine === activeEngine) {
                    cachedConversation = conversation
                    cachedSessionKey = sessionKey
                    cachedTurnCount = if (usedCache) cachedTurnCount + 1 else 1
                } else {
                    runCatching { conversation.close() }
                }
            }
        } catch (e: CancellationException) {
            failed = true
            throw e
        } catch (e: Throwable) {
            failed = true
            throw e
        } finally {
            val staleConv = if (failed) {
                synchronized(engineLock) {
                    if (cachedConversation === conversation) {
                        cachedConversation = null
                        cachedSessionKey = null
                        cachedTurnCount = 0
                    }
                    conversation
                }
            } else {
                null
            }
            if (staleConv != null) {
                runCatching { staleConv.close() }
            }
            val deferredClose = synchronized(engineLock) {
                activeStreams = (activeStreams - 1).coerceAtLeast(0)
                if (activeStreams == 0 && pendingClose != null) {
                    val toClose = pendingClose
                    pendingClose = null
                    toClose
                } else {
                    null
                }
            }
            if (deferredClose != null) {
                closeAsync(deferredClose, "MemoLlmDeferredClose")
            }
        }
    }.flowOn(Dispatchers.IO)

    fun releaseForLowMemory() {
        val toCloseNow: Engine?
        val convToClose: Conversation?
        val previousName = (_state.value as? LlmEngineState.Ready)?.modelName
        var hadEngine = false
        synchronized(engineLock) {
            activeGeneration++
            convToClose = cachedConversation
            cachedConversation = null
            cachedSessionKey = null
            cachedTurnCount = 0
            val current = engine
            if (current != null) {
                hadEngine = true
                engine = null
                loadedFileName = null
                loadedPath = null
                if (activeStreams == 0) {
                    toCloseNow = current
                } else {
                    pendingClose = current
                    toCloseNow = null
                }
            } else {
                toCloseNow = null
            }
        }
        if (convToClose != null) {
            Thread({ runCatching { convToClose.close() } }, "MemoConvTrim").apply {
                isDaemon = true
                start()
            }
        }
        if (hadEngine) {
            _state.value = if (previousName != null) {
                LlmEngineState.ReleasedLowMemory(previousName)
            } else {
                LlmEngineState.Idle
            }
            com.example.domain.AppDiagnostics.recordMemoryTrim("Libération $previousName (mémoire faible)")
            if (toCloseNow != null) {
                // Never block main thread inside Application.onTrimMemory / onLowMemory
                closeAsync(toCloseNow, "MemoLlmClose")
            }
        }
    }

    fun unload() {
        val toCloseNow: Engine?
        val convToClose: Conversation?
        synchronized(engineLock) {
            activeGeneration++
            convToClose = cachedConversation
            cachedConversation = null
            cachedSessionKey = null
            cachedTurnCount = 0
            val current = engine
            engine = null
            loadedFileName = null
            loadedPath = null
            if (current != null && activeStreams == 0) {
                toCloseNow = current
            } else {
                if (current != null) pendingClose = current
                toCloseNow = null
            }
        }
        _state.value = LlmEngineState.Idle
        if (convToClose != null) {
            Thread({ runCatching { convToClose.close() } }, "MemoConvUnload").apply {
                isDaemon = true
                start()
            }
        }
        if (toCloseNow != null) {
            closeAsync(toCloseNow, "MemoLlmUnload")
        }
    }

    private fun closeInternal() {
        val toCloseNow: Engine?
        val convToClose: Conversation?
        synchronized(engineLock) {
            activeGeneration++
            convToClose = cachedConversation
            cachedConversation = null
            cachedSessionKey = null
            cachedTurnCount = 0
            val current = engine
            engine = null
            loadedFileName = null
            loadedPath = null
            if (current != null && activeStreams == 0) {
                toCloseNow = current
            } else {
                if (current != null) pendingClose = current
                toCloseNow = null
            }
        }
        runCatching { convToClose?.close() }
        runCatching { toCloseNow?.close() }
    }

    private fun closeAsync(target: Engine, threadName: String) {
        Thread({ runCatching { target.close() } }, threadName).apply {
            isDaemon = true
            start()
        }
    }

    companion object {
        const val MAX_CACHED_TURNS = 8
    }
}
