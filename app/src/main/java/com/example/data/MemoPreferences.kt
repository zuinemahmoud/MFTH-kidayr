package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode(val labelFr: String, val labelAr: String) {
    SYSTEM("Système", "النظام"),
    LIGHT("Clair", "فاتح"),
    DARK("Sombre", "داكن"),
}

enum class AppThemePalette(val labelFr: String, val labelAr: String, val previewHex: Long) {
    CHATGPT_SLATE("Émeraude", "زمردي", 0xFF10A37F),
    PAPER("Papier & Encre", "ورق وحبر", 0xFFCC5432),
    MIDNIGHT_OCEAN("Océan", "محيط", 0xFF2563EB),
    FOREST_SAGE("Forêt", "غابة", 0xFF2E7D5B),
    SUNSET_AMBER("Soleil", "غروب", 0xFFD97706),
    LAVENDER_DUSK("Lavande", "خزامى", 0xFF7C3AED),
}

enum class SttEngineMode(val labelFr: String, val labelAr: String) {
    AUTO("Auto (Rapide)", "تلقائي (سريع)"),
    ANDROID_NATIVE("Android Natif", "أندرويد الأصلي"),
    ANDROID_OFFLINE("Android Hors ligne", "أندرويد دون إنترنت"),
    VOSK("Vosk Hors ligne", "Vosk دون إنترنت"),
}

enum class SaveBehavior(val labelFr: String, val subtitleFr: String) {
    ASK("Me demander", "Propose de garder avant d’enregistrer"),
    AUTO("Enregistrer seul", "Sauvegarde automatiquement ce qui est utile"),
    NEVER("Jamais seul", "Uniquement sur commande explicite"),
}

data class MemoSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val themePalette: AppThemePalette = AppThemePalette.CHATGPT_SLATE,
    val sttEngineMode: SttEngineMode = SttEngineMode.AUTO,
    val selectedTtsVoiceName: String? = null,
    val ttsPitch: Float = 1.0f,
    val journalEnabled: Boolean = true,
    val saveBehavior: SaveBehavior = SaveBehavior.ASK,
    val ttsEnabled: Boolean = true,
    val ttsSpeechRate: Float = 1.05f,
    val eveningSummaryEnabled: Boolean = false,
    val eveningSummaryHour: Int = 20,
    val eveningSummaryMinute: Int = 0,
    val autoBackupEnabled: Boolean = false,
    val backupFolderUri: String? = null,
    val lastBackupAt: Long? = null,
    val activeModelFileName: String? = null,
    val onlineModeEnabled: Boolean = false,
    val onlineTtsEnabled: Boolean = false,
    val onlineSttEnabled: Boolean = false,
    val preferVosk: Boolean = false,
    val handsFreeEnabled: Boolean = false,
    val semanticSearchEnabled: Boolean = false,
    val assistantName: String = "Mémo",
    val personalityStyle: String = "Chaleureux & concis",
    val psychologyTone: String = "Empathique & bienveillant",
    val customPersonalityInstructions: String = "",
    val fastAnswerMode: Boolean = true,
    val appLanguage: String = "fr",
)

private val Context.memoDataStore: DataStore<Preferences> by preferencesDataStore(name = "memo_settings")

class MemoPreferences(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val THEME_PALETTE = stringPreferencesKey("theme_palette")
        val STT_ENGINE_MODE = stringPreferencesKey("stt_engine_mode")
        val SELECTED_TTS_VOICE = stringPreferencesKey("selected_tts_voice")
        val TTS_PITCH = floatPreferencesKey("tts_pitch")
        val JOURNAL_ENABLED = booleanPreferencesKey("journal_enabled")
        val SAVE_BEHAVIOR = stringPreferencesKey("save_behavior")
        val TTS_ENABLED = booleanPreferencesKey("tts_enabled")
        val TTS_SPEECH_RATE = floatPreferencesKey("tts_speech_rate")
        val EVENING_SUMMARY_ENABLED = booleanPreferencesKey("evening_summary_enabled")
        val EVENING_SUMMARY_HOUR = intPreferencesKey("evening_summary_hour")
        val EVENING_SUMMARY_MINUTE = intPreferencesKey("evening_summary_minute")
        val AUTO_BACKUP_ENABLED = booleanPreferencesKey("auto_backup_enabled")
        val BACKUP_FOLDER_URI = stringPreferencesKey("backup_folder_uri")
        val LAST_BACKUP_AT = longPreferencesKey("last_backup_at")
        val ACTIVE_MODEL_FILE = stringPreferencesKey("active_model_file")
        val ONLINE_MODE_ENABLED = booleanPreferencesKey("online_mode_enabled")
        val ONLINE_TTS_ENABLED = booleanPreferencesKey("online_tts_enabled")
        val ONLINE_STT_ENABLED = booleanPreferencesKey("online_stt_enabled")
        val PREFER_VOSK = booleanPreferencesKey("prefer_vosk")
        val HANDS_FREE_ENABLED = booleanPreferencesKey("hands_free_enabled")
        val SEMANTIC_SEARCH_ENABLED = booleanPreferencesKey("semantic_search_enabled")
        val ASSISTANT_NAME = stringPreferencesKey("assistant_name")
        val PERSONALITY_STYLE = stringPreferencesKey("personality_style")
        val PSYCHOLOGY_TONE = stringPreferencesKey("psychology_tone")
        val CUSTOM_PERSONALITY_INSTRUCTIONS = stringPreferencesKey("custom_personality_instructions")
        val FAST_ANSWER_MODE = booleanPreferencesKey("fast_answer_mode")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
    }

    val settingsFlow: Flow<MemoSettings> = context.memoDataStore.data.map { prefs ->
        val preferVoskLegacy = prefs[Keys.PREFER_VOSK] ?: false
        val sttMode = prefs[Keys.STT_ENGINE_MODE]?.let { runCatching { SttEngineMode.valueOf(it) }.getOrNull() }
            ?: if (preferVoskLegacy) SttEngineMode.VOSK else SttEngineMode.AUTO

        MemoSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            themePalette = prefs[Keys.THEME_PALETTE]?.let { runCatching { AppThemePalette.valueOf(it) }.getOrNull() }
                ?: AppThemePalette.CHATGPT_SLATE,
            sttEngineMode = sttMode,
            selectedTtsVoiceName = prefs[Keys.SELECTED_TTS_VOICE],
            ttsPitch = prefs[Keys.TTS_PITCH] ?: 1.0f,
            journalEnabled = prefs[Keys.JOURNAL_ENABLED] ?: true,
            saveBehavior = prefs[Keys.SAVE_BEHAVIOR]?.let { runCatching { SaveBehavior.valueOf(it) }.getOrNull() }
                ?: SaveBehavior.ASK,
            ttsEnabled = prefs[Keys.TTS_ENABLED] ?: true,
            ttsSpeechRate = prefs[Keys.TTS_SPEECH_RATE] ?: 1.05f,
            eveningSummaryEnabled = prefs[Keys.EVENING_SUMMARY_ENABLED] ?: false,
            eveningSummaryHour = prefs[Keys.EVENING_SUMMARY_HOUR] ?: 20,
            eveningSummaryMinute = prefs[Keys.EVENING_SUMMARY_MINUTE] ?: 0,
            autoBackupEnabled = prefs[Keys.AUTO_BACKUP_ENABLED] ?: false,
            backupFolderUri = prefs[Keys.BACKUP_FOLDER_URI],
            lastBackupAt = prefs[Keys.LAST_BACKUP_AT],
            activeModelFileName = prefs[Keys.ACTIVE_MODEL_FILE],
            onlineModeEnabled = prefs[Keys.ONLINE_MODE_ENABLED] ?: false,
            onlineTtsEnabled = prefs[Keys.ONLINE_TTS_ENABLED] ?: false,
            onlineSttEnabled = prefs[Keys.ONLINE_STT_ENABLED] ?: false,
            preferVosk = preferVoskLegacy,
            handsFreeEnabled = prefs[Keys.HANDS_FREE_ENABLED] ?: false,
            semanticSearchEnabled = prefs[Keys.SEMANTIC_SEARCH_ENABLED] ?: false,
            assistantName = prefs[Keys.ASSISTANT_NAME]?.takeIf { it.isNotBlank() } ?: "Mémo",
            personalityStyle = prefs[Keys.PERSONALITY_STYLE] ?: "Chaleureux & concis",
            psychologyTone = prefs[Keys.PSYCHOLOGY_TONE] ?: "Empathique & bienveillant",
            customPersonalityInstructions = prefs[Keys.CUSTOM_PERSONALITY_INSTRUCTIONS] ?: "",
            fastAnswerMode = prefs[Keys.FAST_ANSWER_MODE] ?: true,
            appLanguage = prefs[Keys.APP_LANGUAGE]?.takeIf { it.isNotBlank() } ?: "fr",
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.memoDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setThemePalette(palette: AppThemePalette) {
        context.memoDataStore.edit { it[Keys.THEME_PALETTE] = palette.name }
    }

    suspend fun setSttEngineMode(mode: SttEngineMode) {
        context.memoDataStore.edit {
            it[Keys.STT_ENGINE_MODE] = mode.name
            it[Keys.PREFER_VOSK] = (mode == SttEngineMode.VOSK)
        }
    }

    suspend fun setSelectedTtsVoiceName(voiceName: String?) {
        context.memoDataStore.edit {
            if (voiceName.isNullOrBlank()) it.remove(Keys.SELECTED_TTS_VOICE) else it[Keys.SELECTED_TTS_VOICE] = voiceName
        }
    }

    suspend fun setTtsPitch(pitch: Float) {
        context.memoDataStore.edit { it[Keys.TTS_PITCH] = pitch.coerceIn(0.75f, 1.35f) }
    }

    suspend fun setJournalEnabled(enabled: Boolean) {
        context.memoDataStore.edit { it[Keys.JOURNAL_ENABLED] = enabled }
    }

    suspend fun setSaveBehavior(behavior: SaveBehavior) {
        context.memoDataStore.edit { it[Keys.SAVE_BEHAVIOR] = behavior.name }
    }

    suspend fun setTtsEnabled(enabled: Boolean) {
        context.memoDataStore.edit { it[Keys.TTS_ENABLED] = enabled }
    }

    suspend fun setTtsSpeechRate(rate: Float) {
        context.memoDataStore.edit { it[Keys.TTS_SPEECH_RATE] = rate.coerceIn(0.6f, 1.6f) }
    }

    suspend fun setEveningSummary(enabled: Boolean, hour: Int, minute: Int) {
        context.memoDataStore.edit {
            it[Keys.EVENING_SUMMARY_ENABLED] = enabled
            it[Keys.EVENING_SUMMARY_HOUR] = hour.coerceIn(0, 23)
            it[Keys.EVENING_SUMMARY_MINUTE] = minute.coerceIn(0, 59)
        }
    }

    suspend fun setAutoBackup(enabled: Boolean) {
        context.memoDataStore.edit { it[Keys.AUTO_BACKUP_ENABLED] = enabled }
    }

    suspend fun setBackupFolderUri(uri: String?) {
        context.memoDataStore.edit {
            if (uri == null) it.remove(Keys.BACKUP_FOLDER_URI) else it[Keys.BACKUP_FOLDER_URI] = uri
        }
    }

    suspend fun setLastBackupAt(timestamp: Long) {
        context.memoDataStore.edit { it[Keys.LAST_BACKUP_AT] = timestamp }
    }

    suspend fun setActiveModelFileName(fileName: String?) {
        context.memoDataStore.edit {
            if (fileName == null) it.remove(Keys.ACTIVE_MODEL_FILE) else it[Keys.ACTIVE_MODEL_FILE] = fileName
        }
    }

    suspend fun setOnlineModeEnabled(enabled: Boolean) {
        context.memoDataStore.edit { it[Keys.ONLINE_MODE_ENABLED] = enabled }
    }

    suspend fun setOnlineTtsEnabled(enabled: Boolean) {
        context.memoDataStore.edit { it[Keys.ONLINE_TTS_ENABLED] = enabled }
    }

    suspend fun setOnlineSttEnabled(enabled: Boolean) {
        context.memoDataStore.edit { it[Keys.ONLINE_STT_ENABLED] = enabled }
    }

    suspend fun setPreferVosk(enabled: Boolean) {
        context.memoDataStore.edit {
            it[Keys.PREFER_VOSK] = enabled
            it[Keys.STT_ENGINE_MODE] = if (enabled) SttEngineMode.VOSK.name else SttEngineMode.AUTO.name
        }
    }

    suspend fun setHandsFreeEnabled(enabled: Boolean) {
        context.memoDataStore.edit { it[Keys.HANDS_FREE_ENABLED] = enabled }
    }

    suspend fun setSemanticSearchEnabled(enabled: Boolean) {
        context.memoDataStore.edit { it[Keys.SEMANTIC_SEARCH_ENABLED] = enabled }
    }

    suspend fun setAssistantName(name: String) {
        val clean = name.trim().ifBlank { "Mémo" }
        context.memoDataStore.edit { it[Keys.ASSISTANT_NAME] = clean }
    }

    suspend fun setPersonalityStyle(style: String) {
        context.memoDataStore.edit { it[Keys.PERSONALITY_STYLE] = style }
    }

    suspend fun setPsychologyTone(tone: String) {
        context.memoDataStore.edit { it[Keys.PSYCHOLOGY_TONE] = tone }
    }

    suspend fun setCustomPersonalityInstructions(instructions: String) {
        context.memoDataStore.edit { it[Keys.CUSTOM_PERSONALITY_INSTRUCTIONS] = instructions }
    }

    suspend fun setFastAnswerMode(enabled: Boolean) {
        context.memoDataStore.edit { it[Keys.FAST_ANSWER_MODE] = enabled }
    }

    suspend fun setAppLanguage(lang: String) {
        val clean = if (lang.lowercase().startsWith("ar")) "ar" else "fr"
        context.memoDataStore.edit { it[Keys.APP_LANGUAGE] = clean }
    }
}
