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
        val activeEngine = mutex.withLock { engine }
            ?: error("Aucun modèle local chargé.")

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
            conversation = activeEngine.createConversation(config)
            conversation.sendMessageStream(
                text = prompt,
                maxOutputToken = if (fastMode) 110 else 280,
            ).collect { message ->
                val chunk = message.toString()
                if (chunk.isNotEmpty()) {
                    emit(chunk)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } finally {
            runCatching { conversation?.close() }
        }
    }.flowOn(Dispatchers.IO)

    fun releaseForLowMemory() {
        val previousName = (_state.value as? LlmEngineState.Ready)?.modelName
        if (engine != null) {
            closeInternal()
            if (previousName != null) {
                _state.value = LlmEngineState.ReleasedLowMemory(previousName)
            } else {
                _state.value = LlmEngineState.Idle
            }
        }
    }

    fun unload() {
        closeInternal()
        _state.value = LlmEngineState.Idle
    }

    private fun closeInternal() {
        runCatching { engine?.close() }
        engine = null
        loadedFileName = null
        loadedPath = null
    }
}
