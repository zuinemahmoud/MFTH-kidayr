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

enum class AiRoutingMode(val labelFr: String, val labelAr: String) {
    LOCAL("Local (défaut)", "محلي (افتراضي)"),
    HYBRID("Hybride", "هجين"),
    API("API Cloud", "سحابة API");

    companion object {
        fun fromKey(raw: String?): AiRoutingMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: LOCAL
    }
}

enum class SaveBehavior(
    val labelFr: String,
    val subtitleFr: String,
    val labelAr: String,
    val subtitleAr: String,
) {
    ASK(
        labelFr = "Me demander",
        subtitleFr = "Propose de garder avant d’enregistrer",
        labelAr = "اسألني أولاً",
        subtitleAr = "يقترح الحفظ قبل تسجيل الملاحظة",
    ),
    AUTO(
        labelFr = "Enregistrer seul",
        subtitleFr = "Sauvegarde automatiquement ce qui est utile",
        labelAr = "حفظ تلقائي",
        subtitleAr = "يحفظ المعلومات المهمة تلقائياً",
    ),
    NEVER(
        labelFr = "Jamais seul",
        subtitleFr = "Uniquement sur commande explicite",
        labelAr = "يدوياً فقط",
        subtitleAr = "يحفظ فقط عند طلبك الصريح",
    ),
}

enum class CompanionMood(val labelFr: String, val labelAr: String, val statusFr: String, val statusAr: String, val promptHintFr: String, val promptHintAr: String) {
    WARM("Complice", "ودود", "À ton écoute", "يستمع إليك", "sois chaleureux, complice et naturel comme un ami proche", "كن ودوداً وقريباً كصديق حقيقي"),
    JOYFUL("Joyeux", "مرح", "De bonne humeur", "بمزاج سعيد", "sois optimiste, souriant et légèrement taquin", "كن متفائلاً ومرحاً وخفيف الظل"),
    CALM("Calme", "هادئ", "Serein & posé", "هادئ ومطمئن", "sois apaisant, doux et réconfortant", "كن هادئاً ولطيفاً ومريحاً"),
    MOTIVATING("Motivant", "محفّز", "Prêt à te booster", "جاهز لتحفيزك", "sois encourageant, énergique et orienté action", "كن مشجعاً وإيجابياً ويدفع للعمل"),
    CURIOUS("Curieux", "فضولي", "Envie de discuter", "متحمس للدردشة", "pose parfois une petite question sincère pour prolonger la discussion", "اطرح أحياناً سؤالاً لطيفاً لتعميق الحديث"),
}

data class MemoSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val themePalette: AppThemePalette = AppThemePalette.CHATGPT_SLATE,
    val sttEngineMode: SttEngineMode = SttEngineMode.ANDROID_NATIVE,
    val sttPauseMs: Int = 1800,
    val sttAutoOfflineFallback: Boolean = true,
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
    val userDisplayName: String = "",
    val companionMood: CompanionMood = CompanionMood.WARM,
    val totalExchanges: Int = 0,
    val streakDays: Int = 0,
    val lastInteractionDay: String = "",
    val personalityStyle: String = "Chaleureux & concis",
    val psychologyTone: String = "Empathique & bienveillant",
    val customPersonalityInstructions: String = "",
    val fastAnswerMode: Boolean = true,
    val appLanguage: String = "fr",
    val activeThreadId: Long = 1L,
    val dailyRitualEnabled: Boolean = true,
    val ritualNotificationEnabled: Boolean = false,
    val ritualHour: Int = 8,
    val ritualMinute: Int = 30,
    val lastUserMood: String = "",
    val lastMoodDate: String = "",
    val moodHistoryCsv: String = "",
    val minimalistLaunchMode: Boolean = false,
    val bargeInAutoEnabled: Boolean = true,
    val bargeInSensitivity: Float = 0.65f,
    val floatingBubbleEnabled: Boolean = false,
    val downloadsFolderUri: String? = null,
    val soulProfile: String = "AMI",
    val useTutoiement: Boolean = true,
    val humorLevel: Int = 1,
    val replyLength: Int = 1,
    val liveTtsVoiceName: String? = null,
    val reminderTtsVoiceName: String? = null,
    val proactivityLevel: String = "NORMAL",
    val quietHoursEnabled: Boolean = true,
    val quietStartHour: Int = 22,
    val quietEndHour: Int = 8,
    val proactiveMutedUntilMs: Long = 0L,
    val proactiveCountDay: String = "",
    val proactiveCountToday: Int = 0,
    val preparedBriefText: String = "",
    val aiRoutingMode: AiRoutingMode = AiRoutingMode.LOCAL,
    val cloudSendNotesContext: Boolean = true,
    val cloudSendLearnedMemory: Boolean = true,
    val cloudSendRecentHistory: Boolean = false,
)

private val Context.memoDataStore: DataStore<Preferences> by preferencesDataStore(name = "memo_settings")

class MemoPreferences(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val THEME_PALETTE = stringPreferencesKey("theme_palette")
        val STT_ENGINE_MODE = stringPreferencesKey("stt_engine_mode")
        val SELECTED_TTS_VOICE = stringPreferencesKey("selected_tts_voice")
        val LIVE_TTS_VOICE = stringPreferencesKey("live_tts_voice")
        val REMINDER_TTS_VOICE = stringPreferencesKey("reminder_tts_voice")
        val TTS_PITCH = floatPreferencesKey("tts_pitch")
        val SOUL_PROFILE = stringPreferencesKey("soul_profile")
        val USE_TUTOIEMENT = booleanPreferencesKey("use_tutoiement")
        val HUMOR_LEVEL = intPreferencesKey("humor_level")
        val REPLY_LENGTH = intPreferencesKey("reply_length")
        val PROACTIVITY_LEVEL = stringPreferencesKey("proactivity_level")
        val QUIET_HOURS_ENABLED = booleanPreferencesKey("quiet_hours_enabled")
        val QUIET_START_HOUR = intPreferencesKey("quiet_start_hour")
        val QUIET_END_HOUR = intPreferencesKey("quiet_end_hour")
        val PROACTIVE_MUTED_UNTIL = longPreferencesKey("proactive_muted_until")
        val PROACTIVE_COUNT_DAY = stringPreferencesKey("proactive_count_day")
        val PROACTIVE_COUNT_TODAY = intPreferencesKey("proactive_count_today")
        val PREPARED_BRIEF_TEXT = stringPreferencesKey("prepared_brief_text")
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
        val USER_DISPLAY_NAME = stringPreferencesKey("user_display_name")
        val COMPANION_MOOD = stringPreferencesKey("companion_mood")
        val TOTAL_EXCHANGES = intPreferencesKey("total_exchanges")
        val STREAK_DAYS = intPreferencesKey("streak_days")
        val LAST_INTERACTION_DAY = stringPreferencesKey("last_interaction_day")
        val PERSONALITY_STYLE = stringPreferencesKey("personality_style")
        val PSYCHOLOGY_TONE = stringPreferencesKey("psychology_tone")
        val CUSTOM_PERSONALITY_INSTRUCTIONS = stringPreferencesKey("custom_personality_instructions")
        val FAST_ANSWER_MODE = booleanPreferencesKey("fast_answer_mode")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val ACTIVE_THREAD_ID = longPreferencesKey("active_thread_id")
        val DAILY_RITUAL_ENABLED = booleanPreferencesKey("daily_ritual_enabled")
        val RITUAL_NOTIFICATION_ENABLED = booleanPreferencesKey("ritual_notification_enabled")
        val RITUAL_HOUR = intPreferencesKey("ritual_hour")
        val RITUAL_MINUTE = intPreferencesKey("ritual_minute")
        val LAST_USER_MOOD = stringPreferencesKey("last_user_mood")
        val LAST_MOOD_DATE = stringPreferencesKey("last_mood_date")
        val MOOD_HISTORY_CSV = stringPreferencesKey("mood_history_csv")
        val MINIMALIST_LAUNCH_MODE = booleanPreferencesKey("minimalist_launch_mode")
        val BARGE_IN_AUTO_ENABLED = booleanPreferencesKey("barge_in_auto_enabled")
        val BARGE_IN_SENSITIVITY = floatPreferencesKey("barge_in_sensitivity")
        val STT_PAUSE_MS = intPreferencesKey("stt_pause_ms")
        val STT_AUTO_OFFLINE_FALLBACK = booleanPreferencesKey("stt_auto_offline_fallback")
        val FLOATING_BUBBLE_ENABLED = booleanPreferencesKey("floating_bubble_enabled")
        val DOWNLOADS_FOLDER_URI = stringPreferencesKey("downloads_folder_uri")
        val AI_ROUTING_MODE = stringPreferencesKey("ai_routing_mode")
        val CLOUD_SEND_NOTES_CONTEXT = booleanPreferencesKey("cloud_send_notes_context")
        val CLOUD_SEND_LEARNED_MEMORY = booleanPreferencesKey("cloud_send_learned_memory")
        val CLOUD_SEND_RECENT_HISTORY = booleanPreferencesKey("cloud_send_recent_history")
    }

    val settingsFlow: Flow<MemoSettings> = context.memoDataStore.data.map { prefs ->
        val preferVoskLegacy = prefs[Keys.PREFER_VOSK] ?: false
        val sttMode = prefs[Keys.STT_ENGINE_MODE]?.let { runCatching { SttEngineMode.valueOf(it) }.getOrNull() }
            ?: if (preferVoskLegacy) SttEngineMode.VOSK else SttEngineMode.ANDROID_NATIVE

        MemoSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            themePalette = prefs[Keys.THEME_PALETTE]?.let { runCatching { AppThemePalette.valueOf(it) }.getOrNull() }
                ?: AppThemePalette.CHATGPT_SLATE,
            sttEngineMode = sttMode,
            sttPauseMs = (prefs[Keys.STT_PAUSE_MS] ?: 1800).coerceIn(900, 3500),
            sttAutoOfflineFallback = prefs[Keys.STT_AUTO_OFFLINE_FALLBACK] ?: true,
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
            userDisplayName = prefs[Keys.USER_DISPLAY_NAME].orEmpty(),
            companionMood = prefs[Keys.COMPANION_MOOD]?.let { runCatching { CompanionMood.valueOf(it) }.getOrNull() }
                ?: CompanionMood.WARM,
            totalExchanges = prefs[Keys.TOTAL_EXCHANGES] ?: 0,
            streakDays = prefs[Keys.STREAK_DAYS] ?: 0,
            lastInteractionDay = prefs[Keys.LAST_INTERACTION_DAY].orEmpty(),
            personalityStyle = prefs[Keys.PERSONALITY_STYLE] ?: "Chaleureux & concis",
            psychologyTone = prefs[Keys.PSYCHOLOGY_TONE] ?: "Empathique & bienveillant",
            customPersonalityInstructions = prefs[Keys.CUSTOM_PERSONALITY_INSTRUCTIONS] ?: "",
            fastAnswerMode = prefs[Keys.FAST_ANSWER_MODE] ?: true,
            appLanguage = prefs[Keys.APP_LANGUAGE]?.takeIf { it.isNotBlank() } ?: "fr",
            activeThreadId = prefs[Keys.ACTIVE_THREAD_ID] ?: 1L,
            dailyRitualEnabled = prefs[Keys.DAILY_RITUAL_ENABLED] ?: true,
            ritualNotificationEnabled = prefs[Keys.RITUAL_NOTIFICATION_ENABLED] ?: false,
            ritualHour = prefs[Keys.RITUAL_HOUR] ?: 8,
            ritualMinute = prefs[Keys.RITUAL_MINUTE] ?: 30,
            lastUserMood = prefs[Keys.LAST_USER_MOOD].orEmpty(),
            lastMoodDate = prefs[Keys.LAST_MOOD_DATE].orEmpty(),
            moodHistoryCsv = prefs[Keys.MOOD_HISTORY_CSV].orEmpty(),
            minimalistLaunchMode = prefs[Keys.MINIMALIST_LAUNCH_MODE] ?: false,
            bargeInAutoEnabled = prefs[Keys.BARGE_IN_AUTO_ENABLED] ?: true,
            bargeInSensitivity = prefs[Keys.BARGE_IN_SENSITIVITY] ?: 0.65f,
            floatingBubbleEnabled = prefs[Keys.FLOATING_BUBBLE_ENABLED] ?: false,
            downloadsFolderUri = prefs[Keys.DOWNLOADS_FOLDER_URI],
            soulProfile = prefs[Keys.SOUL_PROFILE] ?: "AMI",
            useTutoiement = prefs[Keys.USE_TUTOIEMENT] ?: true,
            humorLevel = (prefs[Keys.HUMOR_LEVEL] ?: 1).coerceIn(0, 2),
            replyLength = (prefs[Keys.REPLY_LENGTH] ?: 1).coerceIn(0, 2),
            liveTtsVoiceName = prefs[Keys.LIVE_TTS_VOICE],
            reminderTtsVoiceName = prefs[Keys.REMINDER_TTS_VOICE],
            proactivityLevel = prefs[Keys.PROACTIVITY_LEVEL] ?: "NORMAL",
            quietHoursEnabled = prefs[Keys.QUIET_HOURS_ENABLED] ?: true,
            quietStartHour = (prefs[Keys.QUIET_START_HOUR] ?: 22).coerceIn(0, 23),
            quietEndHour = (prefs[Keys.QUIET_END_HOUR] ?: 8).coerceIn(0, 23),
            proactiveMutedUntilMs = prefs[Keys.PROACTIVE_MUTED_UNTIL] ?: 0L,
            proactiveCountDay = prefs[Keys.PROACTIVE_COUNT_DAY].orEmpty(),
            proactiveCountToday = prefs[Keys.PROACTIVE_COUNT_TODAY] ?: 0,
            preparedBriefText = prefs[Keys.PREPARED_BRIEF_TEXT].orEmpty(),
            aiRoutingMode = prefs[Keys.AI_ROUTING_MODE]?.let { AiRoutingMode.fromKey(it) }
                ?: if (prefs[Keys.ONLINE_MODE_ENABLED] == true) AiRoutingMode.API else AiRoutingMode.LOCAL,
            cloudSendNotesContext = prefs[Keys.CLOUD_SEND_NOTES_CONTEXT] ?: true,
            cloudSendLearnedMemory = prefs[Keys.CLOUD_SEND_LEARNED_MEMORY] ?: true,
            cloudSendRecentHistory = prefs[Keys.CLOUD_SEND_RECENT_HISTORY] ?: false,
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
        context.memoDataStore.edit { prefs ->
            prefs[Keys.ONLINE_MODE_ENABLED] = enabled
            if (!enabled) {
                prefs[Keys.AI_ROUTING_MODE] = AiRoutingMode.LOCAL.name
            } else {
                val cur = AiRoutingMode.fromKey(prefs[Keys.AI_ROUTING_MODE])
                prefs[Keys.AI_ROUTING_MODE] = if (cur == AiRoutingMode.LOCAL) AiRoutingMode.API.name else cur.name
            }
        }
    }

    suspend fun setAiRoutingMode(mode: AiRoutingMode) {
        context.memoDataStore.edit { prefs ->
            prefs[Keys.AI_ROUTING_MODE] = mode.name
            prefs[Keys.ONLINE_MODE_ENABLED] = mode != AiRoutingMode.LOCAL
        }
    }

    suspend fun setCloudPrivacy(sendNotes: Boolean, sendMemory: Boolean, sendHistory: Boolean) {
        context.memoDataStore.edit { prefs ->
            prefs[Keys.CLOUD_SEND_NOTES_CONTEXT] = sendNotes
            prefs[Keys.CLOUD_SEND_LEARNED_MEMORY] = sendMemory
            prefs[Keys.CLOUD_SEND_RECENT_HISTORY] = sendHistory
        }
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
            it[Keys.STT_ENGINE_MODE] = if (enabled) SttEngineMode.VOSK.name else SttEngineMode.ANDROID_NATIVE.name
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

    suspend fun setUserDisplayName(name: String) {
        context.memoDataStore.edit { it[Keys.USER_DISPLAY_NAME] = name.trim() }
    }

    suspend fun setCompanionMood(mood: CompanionMood) {
        context.memoDataStore.edit { it[Keys.COMPANION_MOOD] = mood.name }
    }

    suspend fun recordExchangeToday() {
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val cal = java.util.Calendar.getInstance()
        val today = fmt.format(cal.time)
        cal.add(java.util.Calendar.DAY_OF_YEAR, -1)
        val yesterday = fmt.format(cal.time)

        context.memoDataStore.edit { prefs ->
            val currentTotal = prefs[Keys.TOTAL_EXCHANGES] ?: 0
            prefs[Keys.TOTAL_EXCHANGES] = currentTotal + 1
            val lastDay = prefs[Keys.LAST_INTERACTION_DAY].orEmpty()
            val currentStreak = prefs[Keys.STREAK_DAYS] ?: 0
            if (lastDay != today) {
                prefs[Keys.STREAK_DAYS] = if (lastDay == yesterday) currentStreak + 1 else 1
                prefs[Keys.LAST_INTERACTION_DAY] = today
            }
        }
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

    suspend fun setActiveThreadId(threadId: Long) {
        context.memoDataStore.edit { it[Keys.ACTIVE_THREAD_ID] = threadId.coerceAtLeast(1L) }
    }

    suspend fun setDailyRitualEnabled(enabled: Boolean) {
        context.memoDataStore.edit { it[Keys.DAILY_RITUAL_ENABLED] = enabled }
    }

    suspend fun setRitualNotification(enabled: Boolean, hour: Int, minute: Int) {
        context.memoDataStore.edit {
            it[Keys.RITUAL_NOTIFICATION_ENABLED] = enabled
            it[Keys.RITUAL_HOUR] = hour.coerceIn(0, 23)
            it[Keys.RITUAL_MINUTE] = minute.coerceIn(0, 59)
        }
    }

    suspend fun recordUserMood(moodKey: String) {
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val today = fmt.format(java.util.Date())
        context.memoDataStore.edit { prefs ->
            prefs[Keys.LAST_USER_MOOD] = moodKey
            prefs[Keys.LAST_MOOD_DATE] = today
            val existing = prefs[Keys.MOOD_HISTORY_CSV].orEmpty()
                .split(",")
                .map { it.trim() }
                .filter { it.contains(":") && !it.startsWith("$today:") }
                .takeLast(13)
            prefs[Keys.MOOD_HISTORY_CSV] = (existing + "$today:$moodKey").joinToString(",")
        }
    }

    suspend fun setMinimalistLaunchMode(enabled: Boolean) {
        context.memoDataStore.edit { it[Keys.MINIMALIST_LAUNCH_MODE] = enabled }
    }

    suspend fun setBargeInAutoEnabled(enabled: Boolean) {
        context.memoDataStore.edit { it[Keys.BARGE_IN_AUTO_ENABLED] = enabled }
    }

    suspend fun setBargeInSensitivity(sensitivity: Float) {
        context.memoDataStore.edit { it[Keys.BARGE_IN_SENSITIVITY] = sensitivity.coerceIn(0.2f, 1.0f) }
    }

    suspend fun setSttPauseMs(pauseMs: Int) {
        context.memoDataStore.edit { it[Keys.STT_PAUSE_MS] = pauseMs.coerceIn(900, 3500) }
    }

    suspend fun setSttAutoOfflineFallback(enabled: Boolean) {
        context.memoDataStore.edit { it[Keys.STT_AUTO_OFFLINE_FALLBACK] = enabled }
    }

    suspend fun setFloatingBubbleEnabled(enabled: Boolean) {
        context.memoDataStore.edit { it[Keys.FLOATING_BUBBLE_ENABLED] = enabled }
    }

    suspend fun setDownloadsFolderUri(uri: String?) {
        context.memoDataStore.edit {
            if (uri.isNullOrBlank()) it.remove(Keys.DOWNLOADS_FOLDER_URI) else it[Keys.DOWNLOADS_FOLDER_URI] = uri
        }
    }

    suspend fun setSoulProfile(profileKey: String) {
        context.memoDataStore.edit { it[Keys.SOUL_PROFILE] = profileKey }
    }

    suspend fun setUseTutoiement(enabled: Boolean) {
        context.memoDataStore.edit { it[Keys.USE_TUTOIEMENT] = enabled }
    }

    suspend fun setHumorLevel(level: Int) {
        context.memoDataStore.edit { it[Keys.HUMOR_LEVEL] = level.coerceIn(0, 2) }
    }

    suspend fun setReplyLength(level: Int) {
        context.memoDataStore.edit { it[Keys.REPLY_LENGTH] = level.coerceIn(0, 2) }
    }

    suspend fun setLiveTtsVoiceName(voiceName: String?) {
        context.memoDataStore.edit {
            if (voiceName.isNullOrBlank()) it.remove(Keys.LIVE_TTS_VOICE) else it[Keys.LIVE_TTS_VOICE] = voiceName
        }
    }

    suspend fun setReminderTtsVoiceName(voiceName: String?) {
        context.memoDataStore.edit {
            if (voiceName.isNullOrBlank()) it.remove(Keys.REMINDER_TTS_VOICE) else it[Keys.REMINDER_TTS_VOICE] = voiceName
        }
    }

    suspend fun setProactivityLevel(levelKey: String) {
        context.memoDataStore.edit { it[Keys.PROACTIVITY_LEVEL] = levelKey }
    }

    suspend fun setQuietHours(enabled: Boolean, startHour: Int, endHour: Int) {
        context.memoDataStore.edit {
            it[Keys.QUIET_HOURS_ENABLED] = enabled
            it[Keys.QUIET_START_HOUR] = startHour.coerceIn(0, 23)
            it[Keys.QUIET_END_HOUR] = endHour.coerceIn(0, 23)
        }
    }

    suspend fun setProactiveMutedUntil(untilMs: Long) {
        context.memoDataStore.edit { it[Keys.PROACTIVE_MUTED_UNTIL] = untilMs.coerceAtLeast(0L) }
    }

    suspend fun recordProactiveSentToday(dayKey: String) {
        context.memoDataStore.edit { prefs ->
            val currentDay = prefs[Keys.PROACTIVE_COUNT_DAY].orEmpty()
            val count = if (currentDay == dayKey) (prefs[Keys.PROACTIVE_COUNT_TODAY] ?: 0) else 0
            prefs[Keys.PROACTIVE_COUNT_DAY] = dayKey
            prefs[Keys.PROACTIVE_COUNT_TODAY] = count + 1
        }
    }

    suspend fun setPreparedBriefText(text: String) {
        context.memoDataStore.edit { it[Keys.PREPARED_BRIEF_TEXT] = text }
    }
}
