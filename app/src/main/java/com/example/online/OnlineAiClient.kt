package com.example.online

import com.example.domain.FrenchDateParser
import com.example.domain.ValidatedLlmAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.DataOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class OnlineToolCall(
    val id: String,
    val name: String,
    val argumentsJson: String,
)

data class OnlineChatResult(
    val text: String,
    val providerName: String,
    val toolCalls: List<OnlineToolCall> = emptyList(),
)

data class CascadeResult(
    val success: OnlineChatResult?,
    val failureLog: List<String>,
)

data class SseDeltaChunk(
    val textDelta: String = "",
    val toolIndex: Int? = null,
    val toolId: String? = null,
    val toolName: String? = null,
    val toolArgsDelta: String? = null,
    val isDone: Boolean = false,
)

object OnlineAiClient {
    const val GEMINI_OPENAI_PRESET_URL = "https://generativelanguage.googleapis.com/v1beta/openai/"
    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 25_000
    private const val MAX_AUDIO_BYTES = 15L * 1024L * 1024L
    private const val MAX_OUTPUT_TOKENS = 384
    private const val USER_AGENT = "MemoAndroidApp/1.0"
    private val ALLOWED_CATEGORIES = setOf("Achats", "Rendez-vous", "Personnes", "Tâches", "Idées", "Divers")

    private fun readErrorSnippet(conn: HttpURLConnection): String {
        val raw = runCatching {
            conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        }.getOrNull().orEmpty().trim()
        if (raw.isEmpty()) return ""
        val parsed = runCatching {
            val obj = JSONObject(raw)
            obj.optJSONObject("error")?.optString("message").orEmpty()
                .ifBlank { obj.optString("message").orEmpty() }
        }.getOrDefault("")
        return (parsed.ifBlank { raw }).replace(Regex("\\s+"), " ").take(140)
    }

    private fun formatHttpError(conn: HttpURLConnection, code: Int): String {
        val base = when (code) {
            401, 403 -> "autorisation refusée ($code) — vérifie ta clé API"
            429 -> "quota dépassé (429)"
            else -> "HTTP $code"
        }
        val detail = readErrorSnippet(conn)
        return if (detail.isNotEmpty()) "$base : $detail" else base
    }

    private fun formatNetworkError(e: Exception): String = when (e) {
        is java.net.UnknownHostException -> "hors ligne ou domaine inaccessible"
        is java.net.SocketTimeoutException -> "délai dépassé"
        is java.net.ConnectException -> "connexion impossible"
        is javax.net.ssl.SSLException -> "certificat/autorité SSL invalide (vérifie la date et l’heure)"
        is org.json.JSONException -> "réponse serveur invalide ou incomplète"
        else -> e.localizedMessage ?: "erreur réseau"
    }

    /**
     * Tries each enabled provider in strict priority order.
     * On HTTP error, quota (429), timeout, or invalid config, records reason and falls through to the next.
     */
    suspend fun chatWithCascade(
        providers: List<OnlineProviderConfig>,
        systemInstruction: String,
        userPrompt: String,
    ): CascadeResult = streamChatWithCascade(
        providers = providers,
        systemInstruction = systemInstruction,
        userPrompt = userPrompt,
        enableTools = false,
        onToken = {},
    )

    /**
     * Streams tokens from OpenAI-compatible endpoints (including Gemini's OpenAI endpoint)
     * with OpenAI function calling (`tools`), or falls back seamlessly to native Gemini REST if configured.
     */
    suspend fun streamChatWithCascade(
        providers: List<OnlineProviderConfig>,
        systemInstruction: String,
        userPrompt: String,
        enableTools: Boolean = true,
        onToken: suspend (String) -> Unit,
    ): CascadeResult = withContext(Dispatchers.IO) {
        val errors = mutableListOf<String>()
        val candidates = providers.filter { it.enabled && it.apiKey.isNotBlank() && it.modelName.isNotBlank() }

        for (provider in candidates) {
            val useOpenAiClient = provider.type == ProviderType.OPENAI_COMPATIBLE ||
                provider.baseUrl.contains("/openai", ignoreCase = true)
            if (useOpenAiClient) {
                val res = streamOpenAiChat(provider, systemInstruction, userPrompt, enableTools, onToken)
                if (res.isSuccess) {
                    val chatRes = res.getOrThrow()
                    if (chatRes.text.isNotEmpty() || chatRes.toolCalls.isNotEmpty()) {
                        return@withContext CascadeResult(success = chatRes, failureLog = errors)
                    }
                    errors.add("${provider.name} : réponse vide")
                } else {
                    errors.add("${provider.name} : ${res.exceptionOrNull()?.localizedMessage ?: "erreur"}")
                }
            } else {
                val result = callGeminiChat(provider, systemInstruction, userPrompt)
                if (result.isSuccess) {
                    val text = result.getOrThrow().trim()
                    if (text.isNotEmpty()) {
                        onToken(text)
                        return@withContext CascadeResult(
                            success = OnlineChatResult(text = text, providerName = provider.name),
                            failureLog = errors,
                        )
                    }
                    errors.add("${provider.name} : réponse vide")
                } else {
                    errors.add("${provider.name} : ${result.exceptionOrNull()?.localizedMessage ?: "erreur"}")
                }
            }
        }
        CascadeResult(success = null, failureLog = errors)
    }

    fun buildOpenAiToolsSchema(): JSONArray = JSONArray()
        .put(
            JSONObject()
                .put("type", "function")
                .put(
                    "function",
                    JSONObject()
                        .put("name", "save_note")
                        .put("description", "Enregistre une nouvelle fiche/note locale sur le téléphone.")
                        .put(
                            "parameters",
                            JSONObject()
                                .put("type", "object")
                                .put(
                                    "properties",
                                    JSONObject()
                                        .put("title", JSONObject().put("type", "string"))
                                        .put("content", JSONObject().put("type", "string"))
                                        .put("category", JSONObject().put("type", "string"))
                                )
                                .put("required", JSONArray().put("title").put("content"))
                        )
                )
        )
        .put(
            JSONObject()
                .put("type", "function")
                .put(
                    "function",
                    JSONObject()
                        .put("name", "create_reminder")
                        .put("description", "Propose un rappel daté à confirmer par l'utilisateur.")
                        .put(
                            "parameters",
                            JSONObject()
                                .put("type", "object")
                                .put(
                                    "properties",
                                    JSONObject()
                                        .put("title", JSONObject().put("type", "string"))
                                        .put("content", JSONObject().put("type", "string"))
                                        .put("when", JSONObject().put("type", "string").put("description", "Ex: demain à 10h"))
                                        .put("category", JSONObject().put("type", "string"))
                                )
                                .put("required", JSONArray().put("content").put("when"))
                        )
                )
        )
        .put(
            JSONObject()
                .put("type", "function")
                .put(
                    "function",
                    JSONObject()
                        .put("name", "set_timer")
                        .put("description", "Démarre un minuteur sur l'horloge Android.")
                        .put(
                            "parameters",
                            JSONObject()
                                .put("type", "object")
                                .put(
                                    "properties",
                                    JSONObject()
                                        .put("seconds", JSONObject().put("type", "integer"))
                                        .put("label", JSONObject().put("type", "string"))
                                )
                                .put("required", JSONArray().put("seconds"))
                        )
                )
        )
        .put(
            JSONObject()
                .put("type", "function")
                .put(
                    "function",
                    JSONObject()
                        .put("name", "set_alarm")
                        .put("description", "Règle une alarme sur l'horloge Android.")
                        .put(
                            "parameters",
                            JSONObject()
                                .put("type", "object")
                                .put(
                                    "properties",
                                    JSONObject()
                                        .put("hour", JSONObject().put("type", "integer"))
                                        .put("minute", JSONObject().put("type", "integer"))
                                        .put("label", JSONObject().put("type", "string"))
                                )
                                .put("required", JSONArray().put("hour").put("minute"))
                        )
                )
        )

    fun parseSseLine(line: String): SseDeltaChunk? {
        val trimmed = line.trim()
        if (!trimmed.startsWith("data:")) return null
        val payload = trimmed.removePrefix("data:").trim()
        if (payload.isEmpty()) return null
        if (payload == "[DONE]") return SseDeltaChunk(isDone = true)
        return runCatching {
            val obj = JSONObject(payload)
            val choice = obj.optJSONArray("choices")?.optJSONObject(0) ?: return@runCatching null
            val delta = choice.optJSONObject("delta") ?: choice.optJSONObject("message") ?: return@runCatching null
            val content = if (delta.has("content") && !delta.isNull("content")) {
                delta.optString("content", "")
            } else ""
            val tc = delta.optJSONArray("tool_calls")?.optJSONObject(0)
            val fn = tc?.optJSONObject("function")
            SseDeltaChunk(
                textDelta = content,
                toolIndex = tc?.optInt("index", 0),
                toolId = tc?.optString("id", "")?.takeIf { it.isNotBlank() },
                toolName = fn?.optString("name", "")?.takeIf { it.isNotBlank() },
                toolArgsDelta = fn?.optString("arguments", "")?.takeIf { it.isNotEmpty() },
            )
        }.getOrNull()
    }

    fun validateToolCall(
        toolCall: OnlineToolCall,
        nowMillis: Long = System.currentTimeMillis(),
        isArabic: Boolean = false,
    ): ValidatedLlmAction? = runCatching {
        val obj = JSONObject(toolCall.argumentsJson.ifBlank { "{}" })
        when (toolCall.name.trim().lowercase()) {
            "save_note" -> {
                val content = obj.optString("content").trim().take(2000)
                val title = obj.optString("title").trim().take(80).ifBlank { content.take(40).trim() }
                if (title.isBlank() || content.isBlank()) return@runCatching null
                val rawCat = obj.optString("category").trim()
                val category = ALLOWED_CATEGORIES.firstOrNull { it.equals(rawCat, ignoreCase = true) } ?: "Divers"
                ValidatedLlmAction.CreateNote(title, content, category)
            }
            "create_reminder" -> {
                val whenExpr = obj.optString("when").trim()
                val content = obj.optString("content").trim().take(500)
                if (whenExpr.isBlank() || content.isBlank()) return@runCatching null
                val parsed = FrenchDateParser.parse(whenExpr, nowMillis) ?: return@runCatching null
                if (parsed.epochMillis <= nowMillis) return@runCatching null
                val title = obj.optString("title").trim().take(80).ifBlank { content.take(40).trim() }
                val rawCat = obj.optString("category").trim()
                val category = ALLOWED_CATEGORIES.firstOrNull { it.equals(rawCat, ignoreCase = true) } ?: "Rendez-vous"
                val formatted = if (isArabic) {
                    FrenchDateParser.formatArabicDateTime(parsed.epochMillis, nowMillis)
                } else {
                    parsed.formattedFr
                }
                ValidatedLlmAction.SuggestReminder(title, content, category, parsed.epochMillis, formatted)
            }
            "set_timer" -> {
                val seconds = obj.optInt("seconds", -1)
                if (seconds !in 1..86_400) return@runCatching null
                val label = obj.optString("label").trim().take(60).ifBlank { null }
                ValidatedLlmAction.CreateTimer(seconds, label)
            }
            "set_alarm" -> {
                val hour = obj.optInt("hour", -1)
                val minute = obj.optInt("minute", -1)
                if (hour !in 0..23 || minute !in 0..59) return@runCatching null
                val label = obj.optString("label").trim().take(60).ifBlank { null }
                ValidatedLlmAction.CreateAlarm(hour, minute, label)
            }
            else -> null
        }
    }.getOrNull()

    /**
     * Discovers available chat/generative models from Gemini or any OpenAI-compatible /models endpoint.
     */
    suspend fun discoverModels(
        type: ProviderType,
        rawBaseUrl: String,
        rawApiKey: String,
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        val key = rawApiKey.trim()
        if (key.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Clé API requise pour découvrir les modèles."))
        }
        val cleanBase = normalizeDiscoveryBaseUrl(type, rawBaseUrl)
        if (!cleanBase.startsWith("https://") && !cleanBase.startsWith("http://")) {
            return@withContext Result.failure(IllegalArgumentException("URL de base invalide."))
        }

        val endpoint = "$cleanBase/models"
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
                when (type) {
                    ProviderType.GEMINI -> setRequestProperty("x-goog-api-key", key)
                    ProviderType.OPENAI_COMPATIBLE -> setRequestProperty("Authorization", "Bearer $key")
                }
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException(formatHttpError(conn, code)))
            }
            val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val models = parseDiscoveredModels(type, raw)
            if (models.isEmpty()) {
                Result.failure(IllegalStateException("Aucun modèle compatible détecté dans la réponse."))
            } else {
                Result.success(models)
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException(formatNetworkError(e), e))
        } finally {
            conn?.disconnect()
        }
    }

    fun normalizeDiscoveryBaseUrl(type: ProviderType, rawUrl: String): String {
        var base = rawUrl.trim().trimEnd('/')
        if (base.isEmpty() && type == ProviderType.GEMINI) {
            return "https://generativelanguage.googleapis.com/v1beta"
        }
        val suffixes = listOf("/chat/completions", "/models")
        for (suffix in suffixes) {
            if (base.endsWith(suffix, ignoreCase = true)) {
                base = base.dropLast(suffix.length).trimEnd('/')
            }
        }
        return base
    }

    fun parseDiscoveredModels(type: ProviderType, rawJson: String): List<String> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return emptyList()
        val found = linkedSetOf<String>()
        if (type == ProviderType.GEMINI) {
            val obj = JSONObject(trimmed)
            val arr = obj.optJSONArray("models") ?: return emptyList()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val methods = item.optJSONArray("supportedGenerationMethods")
                val supportsGen = if (methods == null || methods.length() == 0) {
                    true
                } else {
                    (0 until methods.length()).any { idx ->
                        val m = methods.optString(idx)
                        m.equals("generateContent", ignoreCase = true) ||
                            m.equals("streamGenerateContent", ignoreCase = true)
                    }
                }
                if (!supportsGen) continue
                val id = item.optString("name", "").removePrefix("models/").trim()
                if (id.isNotEmpty()) found.add(id)
            }
        } else {
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) {
                    val str = arr.optString(i, "").trim()
                    if (str.isNotEmpty() && !str.startsWith("{")) {
                        found.add(str)
                    } else {
                        val id = arr.optJSONObject(i)?.optString("id", "")?.trim().orEmpty()
                        if (id.isNotEmpty()) found.add(id)
                    }
                }
            } else {
                val obj = JSONObject(trimmed)
                val arr = obj.optJSONArray("data") ?: obj.optJSONArray("models") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i)
                    val id = item?.optString("id", "")?.trim()
                        ?.ifEmpty { item.optString("name", "").trim() }
                        ?: arr.optString(i, "").trim()
                    if (id.isNotEmpty()) found.add(id)
                }
            }
        }
        return found.sorted()
    }

    private suspend fun streamOpenAiChat(
        provider: OnlineProviderConfig,
        systemInstruction: String,
        userPrompt: String,
        enableTools: Boolean,
        onToken: suspend (String) -> Unit,
    ): Result<OnlineChatResult> {
        val base = provider.baseUrl.trim().trimEnd('/')
        if (!base.startsWith("https://") && !base.startsWith("http://")) {
            return Result.failure(IllegalArgumentException("URL invalide"))
        }
        val endpoint = if (base.endsWith("/chat/completions")) base else "$base/chat/completions"

        var conn: HttpURLConnection? = null
        return try {
            val body = JSONObject()
                .put("model", provider.modelName.trim())
                .put(
                    "messages",
                    JSONArray()
                        .put(JSONObject().put("role", "system").put("content", systemInstruction))
                        .put(JSONObject().put("role", "user").put("content", userPrompt))
                )
                .put("temperature", 0.4)
                .put("max_tokens", MAX_OUTPUT_TOKENS)
                .put("stream", true)
            if (enableTools) {
                body.put("tools", buildOpenAiToolsSchema())
                body.put("tool_choice", "auto")
            }

            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "text/event-stream, application/json")
                setRequestProperty("Authorization", "Bearer ${provider.apiKey.trim()}")
            }
            conn.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body.toString()) }

            val code = conn.responseCode
            if (code !in 200..299) {
                return Result.failure(IllegalStateException(formatHttpError(conn, code)))
            }

            val contentType = conn.contentType.orEmpty().lowercase()
            if (!contentType.contains("text/event-stream")) {
                val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val json = JSONObject(raw)
                val msgObj = json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
                val text = msgObj?.optString("content", "")?.takeUnless { it == "null" }.orEmpty().trim()
                val calls = buildList {
                    val arr = msgObj?.optJSONArray("tool_calls") ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        val tc = arr.optJSONObject(i) ?: continue
                        val fn = tc.optJSONObject("function") ?: continue
                        val name = fn.optString("name", "").trim()
                        if (name.isNotEmpty()) {
                            add(OnlineToolCall(tc.optString("id", "tc_$i"), name, fn.optString("arguments", "{}")))
                        }
                    }
                }
                if (text.isNotEmpty()) onToken(text)
                return Result.success(OnlineChatResult(text = text, providerName = provider.name, toolCalls = calls))
            }

            val fullText = StringBuilder()
            val toolIds = mutableMapOf<Int, String>()
            val toolNames = mutableMapOf<Int, String>()
            val toolArgs = mutableMapOf<Int, StringBuilder>()

            conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    val chunk = parseSseLine(line) ?: continue
                    if (chunk.isDone) break
                    if (chunk.textDelta.isNotEmpty()) {
                        fullText.append(chunk.textDelta)
                        onToken(chunk.textDelta)
                    }
                    val idx = chunk.toolIndex
                    if (idx != null) {
                        chunk.toolId?.let { toolIds[idx] = it }
                        chunk.toolName?.let { toolNames[idx] = it }
                        chunk.toolArgsDelta?.let { delta ->
                            toolArgs.getOrPut(idx) { StringBuilder() }.append(delta)
                        }
                    }
                }
            }
            val toolCalls = toolNames.entries.sortedBy { it.key }.map { (idx, name) ->
                OnlineToolCall(
                    id = toolIds[idx] ?: "tc_$idx",
                    name = name,
                    argumentsJson = toolArgs[idx]?.toString().orEmpty(),
                )
            }
            Result.success(OnlineChatResult(text = fullText.toString().trim(), providerName = provider.name, toolCalls = toolCalls))
        } catch (e: Exception) {
            Result.failure(IllegalStateException(formatNetworkError(e), e))
        } finally {
            conn?.disconnect()
        }
    }

    private fun callGeminiChat(
        provider: OnlineProviderConfig,
        systemInstruction: String,
        userPrompt: String,
    ): Result<String> {
        val base = provider.baseUrl.trim().ifEmpty { "https://generativelanguage.googleapis.com/v1beta" }.trimEnd('/')
        val model = provider.modelName.trim().removePrefix("models/")
        val endpoint = "$base/models/$model:generateContent"

        var conn: HttpURLConnection? = null
        return try {
            val body = JSONObject()
                .put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", systemInstruction))
                    )
                )
                .put(
                    "contents",
                    JSONArray().put(
                        JSONObject()
                            .put("role", "user")
                            .put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
                    )
                )

                .put(
                    "generationConfig",
                    JSONObject()
                        .put("temperature", 0.4)
                        .put("maxOutputTokens", MAX_OUTPUT_TOKENS)
                )

            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("x-goog-api-key", provider.apiKey.trim())
            }
            conn.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body.toString()) }

            val code = conn.responseCode
            if (code !in 200..299) {
                return Result.failure(IllegalStateException(formatHttpError(conn, code)))
            }

            val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(raw)
            val text = json.optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optString("text", "")
                .orEmpty()
            Result.success(text)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(formatNetworkError(e), e))
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Optional online TTS via OpenAI-compatible /audio/speech endpoint.
     * Returns downloaded MP3 file on success so AudioHelper can play it; returns failure to fallback to local TTS.
     */
    suspend fun synthesizeSpeechToFile(
        providers: List<OnlineProviderConfig>,
        text: String,
        outputFile: File,
    ): Result<String> = withContext(Dispatchers.IO) {
        val candidates = providers.filter {
            it.enabled && it.type == ProviderType.OPENAI_COMPATIBLE && it.apiKey.isNotBlank() && it.ttsModelName.isNotBlank()
        }
        for (provider in candidates) {
            val base = provider.baseUrl.trim().trimEnd('/')
            if (!base.startsWith("https://") && !base.startsWith("http://")) continue
            val endpoint = "$base/audio/speech"
            val tmpFile = File(outputFile.parentFile ?: outputFile.absoluteFile.parentFile, "${outputFile.name}.tmp")
            var conn: HttpURLConnection? = null
            try {
                val body = JSONObject()
                    .put("model", provider.ttsModelName.trim())
                    .put("input", text)
                    .put("voice", "alloy")
                conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    doOutput = true
                    setRequestProperty("User-Agent", USER_AGENT)
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Authorization", "Bearer ${provider.apiKey.trim()}")
                }
                conn.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body.toString()) }
                if (conn.responseCode in 200..299) {
                    conn.inputStream.use { input ->
                        tmpFile.outputStream().use { out -> input.copyTo(out) }
                    }
                    if (tmpFile.exists() && tmpFile.length() > 0L) {
                        if (outputFile.exists()) outputFile.delete()
                        if (!tmpFile.renameTo(outputFile)) {
                            tmpFile.copyTo(outputFile, overwrite = true)
                            tmpFile.delete()
                        }
                        return@withContext Result.success(provider.name)
                    }
                }
            } catch (_: Exception) {
                // Fall through to next provider
            } finally {
                if (tmpFile.exists()) tmpFile.delete()
                conn?.disconnect()
            }
        }
        Result.failure(IllegalStateException("Aucun service TTS en ligne disponible"))
    }

    /**
     * Optional online STT via OpenAI-compatible /audio/transcriptions or Gemini multimodal audio.
     */
    suspend fun transcribeAudio(
        providers: List<OnlineProviderConfig>,
        audioFile: File,
        language: String = "fr",
    ): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        val candidates = providers.filter {
            it.enabled && it.apiKey.isNotBlank() && it.sttModelName.isNotBlank()
        }
        for (provider in candidates) {
            val res = when (provider.type) {
                ProviderType.OPENAI_COMPATIBLE -> transcribeOpenAi(provider, audioFile, language)
                ProviderType.GEMINI -> transcribeGemini(provider, audioFile, language)
            }
            if (res.isSuccess) {
                val txt = res.getOrThrow().trim()
                if (txt.isNotEmpty()) return@withContext Result.success(txt to provider.name)
            }
        }
        Result.failure(IllegalStateException("Transcription en ligne indisponible"))
    }

    private fun transcribeOpenAi(provider: OnlineProviderConfig, audioFile: File, language: String): Result<String> {
        val langCode = if (language.lowercase().startsWith("ar")) "ar" else "fr"
        val base = provider.baseUrl.trim().trimEnd('/')
        if (!base.startsWith("https://") && !base.startsWith("http://")) {
            return Result.failure(IllegalArgumentException("URL invalide"))
        }
        val endpoint = "$base/audio/transcriptions"
        val boundary = "----MemoBoundary${System.currentTimeMillis()}"
        if (!audioFile.exists() || audioFile.length() == 0L || audioFile.length() > MAX_AUDIO_BYTES) {
            return Result.failure(IllegalArgumentException("Fichier audio vide ou trop volumineux"))
        }
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                setRequestProperty("Authorization", "Bearer ${provider.apiKey.trim()}")
            }
            DataOutputStream(conn.outputStream).use { out ->
                fun writeUtf8(s: String) = out.write(s.toByteArray(Charsets.UTF_8))
                writeUtf8("--$boundary\r\n")
                writeUtf8("Content-Disposition: form-data; name=\"model\"\r\n\r\n")
                writeUtf8("${provider.sttModelName.trim()}\r\n")
                writeUtf8("--$boundary\r\n")
                writeUtf8("Content-Disposition: form-data; name=\"language\"\r\n\r\n$langCode\r\n")
                writeUtf8("--$boundary\r\n")
                writeUtf8("Content-Disposition: form-data; name=\"file\"; filename=\"audio.m4a\"\r\n")
                writeUtf8("Content-Type: audio/mp4\r\n\r\n")
                audioFile.inputStream().use { it.copyTo(out) }
                writeUtf8("\r\n--$boundary--\r\n")
                out.flush()
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return Result.failure(IllegalStateException(formatHttpError(conn, code)))
            }
            val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            Result.success(JSONObject(raw).optString("text", ""))
        } catch (e: Exception) {
            Result.failure(IllegalStateException(formatNetworkError(e), e))
        } finally {
            conn?.disconnect()
        }
    }

    private fun transcribeGemini(provider: OnlineProviderConfig, audioFile: File, language: String): Result<String> {
        val isAr = language.lowercase().startsWith("ar")
        val promptText = if (isAr) {
            "فرّغ هذا التسجيل الصوتي بدقة باللغة العربية بدون أي تعليق إضافي."
        } else {
            "Transcris exactement cet audio en français, sans commentaire."
        }
        val base = provider.baseUrl.trim().ifEmpty { "https://generativelanguage.googleapis.com/v1beta" }.trimEnd('/')
        if (!base.startsWith("https://") && !base.startsWith("http://")) {
            return Result.failure(IllegalArgumentException("URL invalide"))
        }
        val model = provider.sttModelName.trim().removePrefix("models/")
        val endpoint = "$base/models/$model:generateContent"
        if (!audioFile.exists() || audioFile.length() == 0L || audioFile.length() > MAX_AUDIO_BYTES) {
            return Result.failure(IllegalArgumentException("Fichier audio vide ou trop volumineux"))
        }
        var conn: HttpURLConnection? = null
        return try {
            val b64 = android.util.Base64.encodeToString(audioFile.readBytes(), android.util.Base64.NO_WRAP)
            val body = JSONObject().put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray()
                            .put(JSONObject().put("text", promptText))
                            .put(
                                JSONObject().put(
                                    "inline_data",
                                    JSONObject().put("mime_type", "audio/mp4").put("data", b64)
                                )
                            )
                    )
                )
            )
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("x-goog-api-key", provider.apiKey.trim())
            }
            conn.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body.toString()) }
            val code = conn.responseCode
            if (code !in 200..299) {
                return Result.failure(IllegalStateException(formatHttpError(conn, code)))
            }
            val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val text = JSONObject(raw)
                .optJSONArray("candidates")?.optJSONObject(0)
                ?.optJSONObject("content")?.optJSONArray("parts")
                ?.optJSONObject(0)?.optString("text", "")
                .orEmpty()
            Result.success(text)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(formatNetworkError(e), e))
        } finally {
            conn?.disconnect()
        }
    }
}
