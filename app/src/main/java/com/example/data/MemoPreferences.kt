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

enum class ThemeMode(val labelFr: String) {
    SYSTEM("Système"),
    LIGHT("Clair"),
    DARK("Sombre"),
}

enum class SaveBehavior(val labelFr: String, val subtitleFr: String) {
    ASK("Me demander", "Propose de garder avant d’enregistrer"),
    AUTO("Enregistrer seul", "Sauvegarde automatiquement ce qui est utile"),
    NEVER("Jamais seul", "Uniquement sur commande explicite"),
}

data class MemoSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val journalEnabled: Boolean = true,
    val saveBehavior: SaveBehavior = SaveBehavior.ASK,
    val ttsEnabled: Boolean = true,
    val ttsSpeechRate: Float = 1.0f,
    val eveningSummaryEnabled: Boolean = false,
    val eveningSummaryHour: Int = 20,
    val eveningSummaryMinute: Int = 0,
    val autoBackupEnabled: Boolean = false,
    val backupFolderUri: String? = null,
    val lastBackupAt: Long? = null,
    val activeModelFileName: String? = null,
)

private val Context.memoDataStore: DataStore<Preferences> by preferencesDataStore(name = "memo_settings")

class MemoPreferences(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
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
    }

    val settingsFlow: Flow<MemoSettings> = context.memoDataStore.data.map { prefs ->
        MemoSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            journalEnabled = prefs[Keys.JOURNAL_ENABLED] ?: true,
            saveBehavior = prefs[Keys.SAVE_BEHAVIOR]?.let { runCatching { SaveBehavior.valueOf(it) }.getOrNull() }
                ?: SaveBehavior.ASK,
            ttsEnabled = prefs[Keys.TTS_ENABLED] ?: true,
            ttsSpeechRate = prefs[Keys.TTS_SPEECH_RATE] ?: 1.0f,
            eveningSummaryEnabled = prefs[Keys.EVENING_SUMMARY_ENABLED] ?: false,
            eveningSummaryHour = prefs[Keys.EVENING_SUMMARY_HOUR] ?: 20,
            eveningSummaryMinute = prefs[Keys.EVENING_SUMMARY_MINUTE] ?: 0,
            autoBackupEnabled = prefs[Keys.AUTO_BACKUP_ENABLED] ?: false,
            backupFolderUri = prefs[Keys.BACKUP_FOLDER_URI],
            lastBackupAt = prefs[Keys.LAST_BACKUP_AT],
            activeModelFileName = prefs[Keys.ACTIVE_MODEL_FILE],
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.memoDataStore.edit { it[Keys.THEME_MODE] = mode.name }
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
        context.memoDataStore.edit { it[Keys.TTS_SPEECH_RATE] = rate.coerceIn(0.6f, 1.5f) }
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
}
