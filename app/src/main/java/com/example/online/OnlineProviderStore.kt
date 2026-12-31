package com.example.online

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class ProviderType(val labelFr: String, val labelAr: String) {
    OPENAI_COMPATIBLE("Compatible OpenAI", "متوافق مع OpenAI"),
    GEMINI("API Gemini", "واجهة Gemini"),
}

data class OnlineProviderConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val type: ProviderType,
    val baseUrl: String, // User-configurable for OpenAI-compatible; default Gemini endpoint editable too
    val modelName: String, // Always user-entered in settings, NEVER hardcoded!
    val apiKey: String, // Decrypted in memory only; encrypted with Android Keystore on disk!
    val enabled: Boolean = true,
    val ttsModelName: String = "", // Optional user-entered TTS model
    val sttModelName: String = "", // Optional user-entered STT model
) {
    fun maskedKey(isArabic: Boolean = false): String =
        if (apiKey.length <= 6) {
            if (apiKey.isEmpty()) {
                if (isArabic) "بدون مفتاح" else "Aucune clé"
            } else {
                "••••"
            }
        } else {
            "••••${apiKey.takeLast(4)}"
        }
}

class OnlineProviderStore(context: Context) {
    private val storeFile = File(context.filesDir, "online_providers.enc.json")

    private val _providers = MutableStateFlow<List<OnlineProviderConfig>>(emptyList())
    val providers: StateFlow<List<OnlineProviderConfig>> = _providers.asStateFlow()

    init {
        _providers.value = loadFromDisk()
    }

    suspend fun upsert(provider: OnlineProviderConfig) = withContext(Dispatchers.IO) {
        val current = _providers.value.toMutableList()
        val idx = current.indexOfFirst { it.id == provider.id }
        if (idx >= 0) current[idx] = provider else current.add(provider)
        _providers.value = current
        saveToDisk(current)
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        val updated = _providers.value.filterNot { it.id == id }
        _providers.value = updated
        saveToDisk(updated)
    }

    suspend fun moveUp(id: String) = withContext(Dispatchers.IO) {
        val list = _providers.value.toMutableList()
        val idx = list.indexOfFirst { it.id == id }
        if (idx > 0) {
            val item = list.removeAt(idx)
            list.add(idx - 1, item)
            _providers.value = list
            saveToDisk(list)
        }
    }

    suspend fun moveDown(id: String) = withContext(Dispatchers.IO) {
        val list = _providers.value.toMutableList()
        val idx = list.indexOfFirst { it.id == id }
        if (idx in 0 until list.lastIndex) {
            val item = list.removeAt(idx)
            list.add(idx + 1, item)
            _providers.value = list
            saveToDisk(list)
        }
    }

    suspend fun toggleEnabled(id: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        val updated = _providers.value.map { if (it.id == id) it.copy(enabled = enabled) else it }
        _providers.value = updated
        saveToDisk(updated)
    }

    private fun saveToDisk(list: List<OnlineProviderConfig>) {
        val arr = JSONArray()
        for (p in list) {
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("type", p.type.name)
                    .put("baseUrl", p.baseUrl)
                    .put("modelName", p.modelName)
                    .put("apiKeyEnc", KeystoreCrypto.encrypt(p.apiKey))
                    .put("enabled", p.enabled)
                    .put("ttsModelName", p.ttsModelName)
                    .put("sttModelName", p.sttModelName)
            )
        }
        storeFile.writeText(arr.toString(2), Charsets.UTF_8)
    }

    private fun loadFromDisk(): List<OnlineProviderConfig> {
        if (!storeFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(storeFile.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        OnlineProviderConfig(
                            id = obj.optString("id", UUID.randomUUID().toString()),
                            name = obj.optString("name", "Fournisseur"),
                            type = runCatching { ProviderType.valueOf(obj.optString("type")) }
                                .getOrDefault(ProviderType.OPENAI_COMPATIBLE),
                            baseUrl = obj.optString("baseUrl", ""),
                            modelName = obj.optString("modelName", ""),
                            apiKey = KeystoreCrypto.decrypt(obj.optString("apiKeyEnc", "")),
                            enabled = obj.optBoolean("enabled", true),
                            ttsModelName = obj.optString("ttsModelName", ""),
                            sttModelName = obj.optString("sttModelName", ""),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
