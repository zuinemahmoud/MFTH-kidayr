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

            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer ${provider.apiKey.trim()}")
            }
            conn.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body.toString()) }

            val code = conn.responseCode
            if (code !in 200..299) {
                val label = if (code == 429) "quota dépassé (429)" else "HTTP $code"
                return Result.failure(IllegalStateException(label))
            }

            val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(raw)
            val text = json.getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .optString("content", "")
            Result.success(text)
        } catch (e: Exception) {
            Result.failure(e)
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

            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("x-goog-api-key", provider.apiKey.trim())
            }
            conn.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body.toString()) }

            val code = conn.responseCode
            if (code !in 200..299) {
                val label = if (code == 429) "quota dépassé (429)" else "HTTP $code"
                return Result.failure(IllegalStateException(label))
            }

            val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(raw)
            val text = json.getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .optString("text", "")
            Result.success(text)
        } catch (e: Exception) {
            Result.failure(e)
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
            val endpoint = "$base/audio/speech"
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
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Authorization", "Bearer ${provider.apiKey.trim()}")
                }
                conn.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body.toString()) }
                if (conn.responseCode in 200..299) {
                    conn.inputStream.use { input ->
                        outputFile.outputStream().use { out -> input.copyTo(out) }
                    }
                    return@withContext Result.success(provider.name)
                }
            } catch (_: Exception) {
                // Fall through to next provider
            } finally {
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
        val endpoint = "$base/audio/transcriptions"
        val boundary = "----MemoBoundary${System.currentTimeMillis()}"
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                setRequestProperty("Authorization", "Bearer ${provider.apiKey.trim()}")
            }
            DataOutputStream(conn.outputStream).use { out ->
                out.writeBytes("--$boundary\r\n")
                out.writeBytes("Content-Disposition: form-data; name=\"model\"\r\n\r\n")
                out.writeBytes("${provider.sttModelName.trim()}\r\n")
                out.writeBytes("--$boundary\r\n")
                out.writeBytes("Content-Disposition: form-data; name=\"language\"\r\n\r\n$langCode\r\n")
                out.writeBytes("--$boundary\r\n")
                out.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"audio.m4a\"\r\n")
                out.writeBytes("Content-Type: audio/mp4\r\n\r\n")
                audioFile.inputStream().use { it.copyTo(out) }
                out.writeBytes("\r\n--$boundary--\r\n")
                out.flush()
            }
            if (conn.responseCode !in 200..299) {
                return Result.failure(IllegalStateException("HTTP ${conn.responseCode}"))
            }
            val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            Result.success(JSONObject(raw).optString("text", ""))
        } catch (e: Exception) {
            Result.failure(e)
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
        val model = provider.sttModelName.trim().removePrefix("models/")
        val endpoint = "$base/models/$model:generateContent"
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
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("x-goog-api-key", provider.apiKey.trim())
            }
            conn.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body.toString()) }
            if (conn.responseCode !in 200..299) {
                return Result.failure(IllegalStateException("HTTP ${conn.responseCode}"))
            }
            val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val text = JSONObject(raw)
                .getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts")
                .getJSONObject(0).optString("text", "")
            Result.success(text)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }
}
