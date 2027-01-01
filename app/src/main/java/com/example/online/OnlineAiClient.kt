package com.example.online

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.DataOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class OnlineChatResult(
    val text: String,
    val providerName: String,
)

data class CascadeResult(
    val success: OnlineChatResult?,
    val failureLog: List<String>,
)

object OnlineAiClient {
    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 25_000
    private const val MAX_AUDIO_BYTES = 15L * 1024L * 1024L
    private const val MAX_OUTPUT_TOKENS = 384
    private const val USER_AGENT = "MemoAndroidApp/1.0"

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
    ): CascadeResult = withContext(Dispatchers.IO) {
        val errors = mutableListOf<String>()
        val candidates = providers.filter { it.enabled && it.apiKey.isNotBlank() && it.modelName.isNotBlank() }

        for (provider in candidates) {
            val result = when (provider.type) {
                ProviderType.OPENAI_COMPATIBLE -> callOpenAiChat(provider, systemInstruction, userPrompt)
                ProviderType.GEMINI -> callGeminiChat(provider, systemInstruction, userPrompt)
            }
            if (result.isSuccess) {
                val text = result.getOrThrow().trim()
                if (text.isNotEmpty()) {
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
        CascadeResult(success = null, failureLog = errors)
    }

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

    private fun callOpenAiChat(
        provider: OnlineProviderConfig,
        systemInstruction: String,
        userPrompt: String,
    ): Result<String> {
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

            val code = conn.responseCode
            if (code !in 200..299) {
                return Result.failure(IllegalStateException(formatHttpError(conn, code)))
            }

            val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(raw)
            val text = json.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content", "")
                .orEmpty()
            Result.success(text)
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
