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

class LocalLlmEngine {
    private val mutex = Mutex()
    private var engine: Engine? = null
    private var loadedFileName: String? = null
    private var loadedPath: String? = null

    private val _state = MutableStateFlow<LlmEngineState>(LlmEngineState.Idle)
    val state: StateFlow<LlmEngineState> = _state.asStateFlow()

    val isReady: Boolean
        get() = engine != null && _state.value is LlmEngineState.Ready

    val activeDisplayName: String?
        get() = (_state.value as? LlmEngineState.Ready)?.modelName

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
                engine = newEngine
                loadedFileName = file.name
                loadedPath = file.absolutePath
                _state.value = LlmEngineState.Ready(displayName, file.name)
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

    fun streamReply(
        prompt: String,
        systemInstruction: String,
        fastMode: Boolean = true,
    ): Flow<String> = flow {
        val (activeEngine, startGen) = synchronized(engineLock) {
            val e = engine
            if (e != null) activeStreams++
            e to activeGeneration
        }
        if (activeEngine == null) error("Aucun modèle local chargé.")

        val config = ConversationConfig(
            systemInstruction = Contents.of(systemInstruction),
            samplerConfig = SamplerConfig(
                topK = if (fastMode) 24 else 40,
                topP = 0.9,
                temperature = if (fastMode) 0.4 else 0.6,
            ),
        )

        var conversation: Conversation? = null
        try {
            if (activeGeneration != startGen) return@flow
            conversation = activeEngine.createConversation(config)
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
        } catch (e: CancellationException) {
            throw e
        } finally {
            runCatching { conversation?.close() }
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

    private val engineLock = Any()
    private var activeStreams: Int = 0
    private var pendingClose: Engine? = null
    @Volatile private var activeGeneration: Long = 0L

    fun releaseForLowMemory() {
        val toCloseNow: Engine?
        val previousName = (_state.value as? LlmEngineState.Ready)?.modelName
        var hadEngine = false
        synchronized(engineLock) {
            activeGeneration++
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
        synchronized(engineLock) {
            activeGeneration++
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
        if (toCloseNow != null) {
            closeAsync(toCloseNow, "MemoLlmUnload")
        }
    }

    private fun closeInternal() {
        val toCloseNow: Engine?
        synchronized(engineLock) {
            activeGeneration++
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
        runCatching { toCloseNow?.close() }
    }

    private fun closeAsync(target: Engine, threadName: String) {
        Thread({ runCatching { target.close() } }, threadName).apply {
            isDaemon = true
            start()
        }
    }
}
