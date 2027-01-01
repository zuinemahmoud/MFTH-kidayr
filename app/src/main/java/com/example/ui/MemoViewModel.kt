package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.MemoApplication
import com.example.backup.DailyBackupWorker
import com.example.data.AiRoutingMode
import com.example.data.AppThemePalette
import com.example.data.ChatThreadEntity
import com.example.data.CompanionMood
import com.example.data.CustomCategoryEntity
import com.example.data.DefaultCategories
import com.example.data.JournalEntryEntity
import com.example.data.MemoNoteEntity
import com.example.data.MemoRepository
import com.example.data.MemoSettings
import com.example.data.SaveBehavior
import com.example.data.SttEngineMode
import com.example.data.ThemeMode
import com.example.domain.AppDiagnostics
import com.example.domain.ChecklistHelper
import com.example.domain.DiagLevel
import com.example.domain.DictationState
import com.example.domain.DownloadsScannerHelper
import com.example.domain.FrenchDateParser
import com.example.domain.HybridRouter
import com.example.domain.DeviceActionHelper
import com.example.ui.components.DailyMoodOption
import com.example.domain.LearnedFact
import com.example.domain.LearnedFactDetector
import com.example.domain.LearnedMemoryStore
import com.example.domain.LiveSessionSummaryHelper
import com.example.domain.MemoryAnalyzer
import com.example.domain.MemoryAuditReport
import com.example.domain.PendingAction
import com.example.domain.ProposalReplyResult
import com.example.domain.QuickActionItem
import com.example.domain.SaveProposal
import com.example.domain.SemanticSearchEngine
import com.example.domain.CompanionProfile
import com.example.domain.SmartDictationHelper
import com.example.domain.SmartSaveDetector
import com.example.domain.SoulPromptBuilder
import com.example.domain.StructuredActionValidator
import com.example.domain.ValidatedLlmAction
import com.example.llm.DownloadState
import com.example.llm.InstalledModel
import com.example.llm.LlmEngineState
import com.example.llm.LocalModelCatalog
import com.example.llm.LocalModelSpec
import com.example.llm.RamAdvice
import com.example.online.NetworkUtils
import com.example.online.OnlineAiClient
import com.example.online.OnlineProviderConfig
import com.example.reminders.ReminderScheduler
import com.example.shortcuts.MemoLaunchContract
import com.example.shortcuts.MemoQuickWidgetProvider
import com.example.voice.CachedPhrase
import com.example.voice.OfflinePackStatus
import com.example.voice.SentenceStreamBuffer
import com.example.voice.SmartEndOfTurnHelper
import com.example.voice.SttErrorKind
import com.example.voice.TtsVoiceItem
import com.example.voice.VoiceManager
import com.example.voice.VoiceUiState
import com.example.voice.VoskManager
import com.example.voice.VoskUiState
import kotlinx.coroutines.delay
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class MemoViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as MemoApplication
    private val repo = app.container.repository
    private val prefs = app.container.preferences
    private val engine = app.container.commandEngine
    private val backupManager = app.container.backupManager
    private val modelManager = app.container.modelManager
    private val llmEngine = app.container.localLlmEngine
    private val providerStore = app.container.onlineProviderStore
    private val onlineAudio = app.container.onlineAudioHelper
    val learnedMemoryStore = app.container.learnedMemoryStore
    val learnedFacts: StateFlow<List<LearnedFact>> = learnedMemoryStore.facts
    private val shortConversationCache = mutableListOf<Pair<String, String>>()

    val ramAdvice: RamAdvice = LocalModelCatalog.readRamAdvice(application)

    val voiceManager = VoiceManager(application) { transcript ->
        handleVoiceTranscript(transcript)
    }

    val voskManager = VoskManager(application) { transcript ->
        handleVoiceTranscript(transcript)
    }

    val voskState: StateFlow<VoskUiState> = voskManager.uiState
    private var isAppInForeground: Boolean = true
    private var isHandsFreeListeningSuspendedByUser: Boolean = false
    private var lastInputWasVoice: Boolean = false
    private var followUpWindowActive: Boolean = false
    private var pendingIncompleteSpeech: String? = null
    private var incompleteHoldUsed: Boolean = false
    private var incompleteFlushJob: Job? = null
    private var lastUndoableNoteId: Long? = null
    private var lastUserUtterance: String? = null

    val onlineProviders: StateFlow<List<OnlineProviderConfig>> = providerStore.providers
    private val _isRecordingOnlineStt = MutableStateFlow(false)
    val isRecordingOnlineStt: StateFlow<Boolean> = _isRecordingOnlineStt.asStateFlow()

    val settings: StateFlow<MemoSettings> = prefs.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MemoSettings())

    val voiceState: StateFlow<VoiceUiState> = voiceManager.uiState
    val llmState: StateFlow<LlmEngineState> = llmEngine.state
    val installedModels: StateFlow<List<InstalledModel>> = modelManager.installedModels
    val modelDownloads: StateFlow<Map<String, DownloadState>> = modelManager.downloads
    val modelImportProgress: StateFlow<String?> = modelManager.importProgress

    val threads: StateFlow<List<ChatThreadEntity>> = repo.threads
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeThreadId: StateFlow<Long> = settings.map { it.activeThreadId }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MemoRepository.DEFAULT_THREAD_ID)

    val journalEntries: StateFlow<List<JournalEntryEntity>> = activeThreadId
        .flatMapLatest { tid -> repo.journalByThread(tid) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val categories: StateFlow<List<CustomCategoryEntity>> = repo.categories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DefaultCategories.items)

    val trashedNotes: StateFlow<List<MemoNoteEntity>> = repo.trashedNotes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val reminderRefreshTick = MutableStateFlow(0L)

    val upcomingReminders: StateFlow<List<MemoNoteEntity>> = combine(
        repo.activeNotes,
        reminderRefreshTick,
    ) { notes, _ ->
        val now = System.currentTimeMillis()
        notes.filter { !it.isDeleted && it.reminderAt != null && it.reminderAt > now }
            .sortedBy { it.reminderAt }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeNoteCount: StateFlow<Int> = repo.activeNoteCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val trashCount: StateFlow<Int> = repo.trashCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow<String?>(null)
    val selectedCategory: StateFlow<String?> = _selectedCategory.asStateFlow()

    private val _pendingAction = MutableStateFlow<PendingAction?>(null)
    val pendingAction: StateFlow<PendingAction?> = _pendingAction.asStateFlow()

    private val _dictationState = MutableStateFlow(DictationState())
    val dictationState: StateFlow<DictationState> = _dictationState.asStateFlow()

    private val _saveProposal = MutableStateFlow<SaveProposal?>(null)
    val saveProposal: StateFlow<SaveProposal?> = _saveProposal.asStateFlow()

    private val _auditReport = MutableStateFlow<MemoryAuditReport?>(null)
    val auditReport: StateFlow<MemoryAuditReport?> = _auditReport.asStateFlow()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    private val _ephemeralReply = MutableStateFlow<String?>(null)
    val ephemeralReply: StateFlow<String?> = _ephemeralReply.asStateFlow()

    private val _streamingReply = MutableStateFlow<String?>(null)
    val streamingReply: StateFlow<String?> = _streamingReply.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private var generationJob: Job? = null
    private var lastTurnStartMs: Long = 0L
    private var lastTurnWasFastPath: Boolean = false

    private val _isInteractiveVoiceOpen = MutableStateFlow(false)
    val isInteractiveVoiceOpen: StateFlow<Boolean> = _isInteractiveVoiceOpen.asStateFlow()

    private val _isLivePaused = MutableStateFlow(false)
    val isLivePaused: StateFlow<Boolean> = _isLivePaused.asStateFlow()

    private val _isLivePausedBySilence = MutableStateFlow(false)
    val isLivePausedBySilence: StateFlow<Boolean> = _isLivePausedBySilence.asStateFlow()

    private val _liveSessionExchangeCount = MutableStateFlow(0)
    val liveSessionExchangeCount: StateFlow<Int> = _liveSessionExchangeCount.asStateFlow()

    private val _lastLiveUserText = MutableStateFlow("")
    val lastLiveUserText: StateFlow<String> = _lastLiveUserText.asStateFlow()

    private val _pendingNoteIdToOpen = MutableStateFlow<Long?>(null)
    val pendingNoteIdToOpen: StateFlow<Long?> = _pendingNoteIdToOpen.asStateFlow()

    private val _pendingLaunchAction = MutableStateFlow<String?>(null)
    val pendingLaunchAction: StateFlow<String?> = _pendingLaunchAction.asStateFlow()

    private val liveSessionTurns = mutableListOf<Pair<String, String>>()
    private var liveSessionHasPrivate: Boolean = false
    private var liveRestartJob: Job? = null
    private var consecutiveLiveSilences: Int = 0
    private var consecutiveLiveBusyRetries: Int = 0

    val filteredNotes: StateFlow<List<MemoNoteEntity>> = combine(
        _searchQuery.debounce(120L).distinctUntilChanged(),
        _selectedCategory,
        settings.map { it.semanticSearchEnabled }.distinctUntilChanged(),
    ) { q, cat, semantic ->
        Triple(q, cat, semantic)
    }.flatMapLatest { (query, category, semantic) ->
        val sourceFlow = if (semantic && query.isNotBlank()) {
            repo.activeNotes.map { all -> SemanticSearchEngine.search(all, query) }
        } else {
            repo.searchActiveNotes(query)
        }
        sourceFlow.map { notes ->
            if (category == null) notes else notes.filter { it.category.equals(category, ignoreCase = true) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            val defaultId = repo.ensureDefaultThread(
                if (settings.value.appLanguage.startsWith("ar")) "المحادثة الرئيسية" else "Discussion principale"
            )
            if (settings.value.activeThreadId <= 0L) {
                prefs.setActiveThreadId(defaultId)
            }
        }
        voiceManager.onBargeInDetected = {
            if (isAppInForeground &&
                !_isLivePaused.value &&
                !isHandsFreeListeningSuspendedByUser &&
                (settings.value.handsFreeEnabled || _isInteractiveVoiceOpen.value || lastInputWasVoice || followUpWindowActive)
            ) {
                interruptAndListen()
            }
        }
        voiceManager.onSpeakingFinished = {
            val continuousLive = isAppInForeground &&
                !_isLivePaused.value &&
                (settings.value.handsFreeEnabled || _isInteractiveVoiceOpen.value) &&
                !isHandsFreeListeningSuspendedByUser &&
                !_isGenerating.value
            if (continuousLive) {
                scheduleLiveResume(delayMs = 360L)
            } else if (isAppInForeground &&
                !_isLivePaused.value &&
                !isHandsFreeListeningSuspendedByUser &&
                !_isGenerating.value &&
                lastInputWasVoice
            ) {
                // Keep mic briefly open once after a spoken turn so the user can reply naturally without tapping
                lastInputWasVoice = false
                followUpWindowActive = true
                scheduleFollowUpListen(delayMs = 380L)
            }
        }
        voiceManager.onPartialSpeechHeard = {
            consecutiveLiveSilences = 0
            _isLivePausedBySilence.value = false
            incompleteFlushJob?.cancel()
        }
        voiceManager.onSttError = { kind, _, _ ->
            if (kind == SttErrorKind.SILENCE && pendingIncompleteSpeech != null) {
                val buffered = pendingIncompleteSpeech
                pendingIncompleteSpeech = null
                incompleteHoldUsed = false
                incompleteFlushJob?.cancel()
                if (!buffered.isNullOrBlank()) {
                    submitUserMessage(buffered)
                }
            } else if (followUpWindowActive &&
                !_isInteractiveVoiceOpen.value &&
                !settings.value.handsFreeEnabled
            ) {
                followUpWindowActive = false
            } else if (isAppInForeground &&
                !_isLivePaused.value &&
                !isHandsFreeListeningSuspendedByUser &&
                (_isInteractiveVoiceOpen.value || settings.value.handsFreeEnabled)
            ) {
                when (kind) {
                    SttErrorKind.SILENCE -> {
                        consecutiveLiveSilences++
                        if (consecutiveLiveSilences <= 8) {
                            val backoffMs = (450L + consecutiveLiveSilences * 75L).coerceAtMost(950L)
                            scheduleLiveResume(delayMs = backoffMs)
                        } else if (_isInteractiveVoiceOpen.value) {
                            _isLivePausedBySilence.value = true
                            _isLivePaused.value = true
                            voiceManager.clearStatusMessage()
                        }
                    }
                    SttErrorKind.BUSY_OR_AUDIO -> {
                        if (consecutiveLiveBusyRetries < 2) {
                            consecutiveLiveBusyRetries++
                            scheduleLiveResume(delayMs = 550L)
                        }
                    }
                    SttErrorKind.NETWORK -> {
                        if (voskState.value.isInstalled && !voskState.value.isListening) {
                            AppDiagnostics.log("STT", "Bascule auto vers Vosk hors ligne (réseau coupé)")
                            viewModelScope.launch {
                                val ok = voskManager.startListening()
                                if (ok) voiceManager.clearStatusMessage()
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }
        viewModelScope.launch {
            combine(
                repo.activeNoteCount,
                settings.map { it.assistantName }.distinctUntilChanged(),
            ) { count, assistantName -> count to assistantName }
                .collect { (count, assistantName) ->
                    MemoQuickWidgetProvider.syncStats(app, count, assistantName)
                }
        }
        viewModelScope.launch {
            var lastLang: String? = null
            var lastSttMode: SttEngineMode? = null
            prefs.settingsFlow.collect { s ->
                voiceManager.updateTtsSettings(
                    enabled = s.ttsEnabled,
                    rate = s.ttsSpeechRate,
                    pitch = s.ttsPitch,
                    selectedVoiceName = s.selectedTtsVoiceName,
                )
                voiceManager.updateSttTuning(
                    pauseMs = s.sttPauseMs,
                    autoOfflineFallback = s.sttAutoOfflineFallback,
                )
                voiceManager.updateBargeInSettings(
                    enabled = s.bargeInAutoEnabled,
                    sensitivity = s.bargeInSensitivity,
                    allowActive = s.handsFreeEnabled || _isInteractiveVoiceOpen.value,
                )
                if (lastSttMode != s.sttEngineMode) {
                    lastSttMode = s.sttEngineMode
                    voiceManager.updateSttEngineMode(s.sttEngineMode)
                }
                if (lastLang != s.appLanguage) {
                    lastLang = s.appLanguage
                    voiceManager.setLanguage(s.appLanguage)
                    voskManager.setLanguage(s.appLanguage)
                }
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun onCategorySelected(category: String?) {
        _selectedCategory.value = category
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }

    private fun handleVoiceTranscript(rawTranscript: String) {
        val text = rawTranscript.trim()
        if (text.isEmpty()) return
        incompleteFlushJob?.cancel()
        val isAr = settings.value.appLanguage.lowercase().startsWith("ar")
        val buffered = pendingIncompleteSpeech
        val merged = if (buffered != null) SmartEndOfTurnHelper.mergeTurns(buffered, text) else text
        val canHoldMore = !incompleteHoldUsed &&
            !_dictationState.value.isActive &&
            (_isInteractiveVoiceOpen.value || settings.value.handsFreeEnabled || followUpWindowActive)

        if (canHoldMore && SmartEndOfTurnHelper.looksIncomplete(merged, isAr)) {
            pendingIncompleteSpeech = merged
            incompleteHoldUsed = true
            _lastLiveUserText.value = "$merged…"
            AppDiagnostics.log("STT", "Fin de phrase incomplète détectée — attente de la suite")
            if (isAppInForeground && !_isLivePaused.value && !isHandsFreeListeningSuspendedByUser) {
                voiceManager.startListening(isFollowUp = true)
            }
            incompleteFlushJob = viewModelScope.launch {
                delay(5200L)
                val stale = pendingIncompleteSpeech
                if (stale != null) {
                    pendingIncompleteSpeech = null
                    incompleteHoldUsed = false
                    lastInputWasVoice = true
                    followUpWindowActive = false
                    submitUserMessage(stale)
                }
            }
            return
        }

        pendingIncompleteSpeech = null
        incompleteHoldUsed = false
        followUpWindowActive = false
        lastInputWasVoice = true
        submitUserMessage(merged)
    }

    private fun scheduleFollowUpListen(delayMs: Long) {
        liveRestartJob?.cancel()
        liveRestartJob = viewModelScope.launch {
            delay(delayMs)
            if (isAppInForeground &&
                followUpWindowActive &&
                !_isLivePaused.value &&
                !isHandsFreeListeningSuspendedByUser &&
                !voiceState.value.isSpeaking &&
                !voiceState.value.isListening &&
                !voskState.value.isListening &&
                !_isGenerating.value
            ) {
                AppDiagnostics.log("STT", "Fenêtre d’écoute de suivi ouverte")
                voiceManager.startListening(isFollowUp = true)
            }
        }
    }

    private fun scheduleLiveResume(delayMs: Long) {
        liveRestartJob?.cancel()
        liveRestartJob = viewModelScope.launch {
            delay(delayMs)
            if (isAppInForeground &&
                !_isLivePaused.value &&
                (_isInteractiveVoiceOpen.value || settings.value.handsFreeEnabled) &&
                !isHandsFreeListeningSuspendedByUser &&
                !voiceState.value.isSpeaking &&
                !voiceState.value.isListening &&
                !voskState.value.isListening &&
                !_isGenerating.value
            ) {
                startVoiceInput()
            }
        }
    }

    private fun speakReply(text: String) {
        if (voiceManager.isTtsUsable()) {
            voiceManager.speak(text)
        } else if (_isInteractiveVoiceOpen.value && !_isLivePaused.value && !isHandsFreeListeningSuspendedByUser) {
            scheduleLiveResume(delayMs = 1100L)
        }
    }

    private fun clearConversationCache() {
        synchronized(shortConversationCache) {
            shortConversationCache.clear()
        }
        llmEngine.resetConversationCache()
    }

    private fun cancelActiveVoiceEngines(keepPausedFlag: Boolean = false) {
        if (!keepPausedFlag) _isLivePaused.value = false
        if (_isRecordingOnlineStt.value) {
            _isRecordingOnlineStt.value = false
            onlineAudio.cancelRecording()
        }
        if (voskState.value.isListening) {
            voskManager.stopListening()
        }
        if (voiceState.value.isListening) {
            voiceManager.stopListening()
        }
    }

    private val _micMuted = MutableStateFlow(false)
    val micMuted: StateFlow<Boolean> = _micMuted.asStateFlow()

    fun toggleMicMuted() {
        val next = !_micMuted.value
        _micMuted.value = next
        val isAr = settings.value.appLanguage.lowercase().startsWith("ar")
        if (next) {
            stopVoiceInput()
            _feedbackMessage.value = if (isAr) "تم كتم الميكروفون." else "Micro coupé."
        } else {
            _feedbackMessage.value = if (isAr) "تم تفعيل الميكروفون." else "Micro réactivé."
        }
    }

    fun startVoiceInput() {
        if (_micMuted.value) {
            val isAr = settings.value.appLanguage.lowercase().startsWith("ar")
            _feedbackMessage.value = if (isAr) "الميكروفون مكتوم. اضغط على أيقونة الميكروفون لتفعيله." else "Micro coupé. Réactive-le pour parler."
            return
        }
        liveRestartJob?.cancel()
        isHandsFreeListeningSuspendedByUser = false
        _isLivePaused.value = false
        stopGeneration()
        voiceManager.stopSpeaking()
        onlineAudio.stopPlayback()
        cancelActiveVoiceEngines(keepPausedFlag = true)
        val s = settings.value

        // 1. Optional online STT if online/hybrid enabled and network is reachable
        val cloudActive = s.aiRoutingMode != AiRoutingMode.LOCAL || s.onlineModeEnabled
        val hasSttProvider = cloudActive && s.onlineSttEnabled &&
            NetworkUtils.isNetworkAvailable(app) &&
            onlineProviders.value.any { it.enabled && it.apiKey.isNotBlank() && it.sttModelName.isNotBlank() }
        if (hasSttProvider) {
            val started = onlineAudio.startRecording()
            if (started != null) {
                _isRecordingOnlineStt.value = true
                AppDiagnostics.updateSttEngine("STT en ligne")
                return
            }
        }

        // 2. Vosk offline if explicitly selected (or when no Android STT is available at all)
        val noAndroidStt = !voiceState.value.nativeSttAvailable && !voiceState.value.onDeviceSttAvailable
        val shouldUseVosk = voskState.value.isInstalled &&
            (s.sttEngineMode == SttEngineMode.VOSK || s.preferVosk || noAndroidStt)
        if (shouldUseVosk) {
            AppDiagnostics.updateSttEngine("Vosk Hors ligne")
            viewModelScope.launch {
                val ok = voskManager.startListening()
                if (!ok && !isHandsFreeListeningSuspendedByUser && isAppInForeground) {
                    voiceManager.startListening()
                }
            }
            return
        }

        // 3. Default from startup: fast Native Android SpeechRecognizer (auto-upgrades to on-device if installed)
        voiceManager.startListening()
    }

    fun stopVoiceInput() {
        isHandsFreeListeningSuspendedByUser = true
        followUpWindowActive = false
        lastInputWasVoice = false
        pendingIncompleteSpeech = null
        incompleteHoldUsed = false
        incompleteFlushJob?.cancel()
        if (_isRecordingOnlineStt.value) {
            _isRecordingOnlineStt.value = false
            val recorded = onlineAudio.stopRecording() ?: return
            viewModelScope.launch {
                val lang = settings.value.appLanguage
                val isAr = lang.startsWith("ar")
                try {
                    if (!NetworkUtils.isNetworkAvailable(app)) {
                        _feedbackMessage.value = if (isAr) {
                            "لا يوجد اتصال بالإنترنت للتحويل الصوتي."
                        } else {
                            "Hors ligne : impossible d’envoyer l’audio au STT en ligne."
                        }
                        return@launch
                    }
                    val res = OnlineAiClient.transcribeAudio(onlineProviders.value, recorded, lang)
                    if (res.isSuccess) {
                        lastInputWasVoice = true
                        submitUserMessage(res.getOrThrow().first)
                    } else {
                        _feedbackMessage.value = if (isAr) {
                            "التحويل الصوتي عبر الإنترنت غير متاح — استخدم الإملاء المحلي."
                        } else {
                            "STT en ligne indisponible — utilise la dictée locale."
                        }
                    }
                } finally {
                    runCatching { recorded.delete() }
                }
            }
            return
        }
        if (voskState.value.isListening) {
            voskManager.stopListening()
        }
        voiceManager.stopListening()
    }

    fun onAppForegroundChanged(inForeground: Boolean) {
        isAppInForeground = inForeground
        if (inForeground) {
            reminderRefreshTick.value = System.currentTimeMillis()
            refreshPreparedMorningBrief()
        } else {
            liveRestartJob?.cancel()
            followUpWindowActive = false
            lastInputWasVoice = false
            pendingIncompleteSpeech = null
            incompleteHoldUsed = false
            incompleteFlushJob?.cancel()
            // Stop mic whenever app leaves the screen ("tant que l'app est à l'écran")
            cancelActiveVoiceEngines(keepPausedFlag = true)
        }
    }

    fun interruptAndListen() {
        stopGeneration()
        onlineAudio.stopPlayback()
        startVoiceInput()
    }

    fun stopGeneration(beforeTimestampMs: Long? = null) {
        generationJob?.cancel()
        generationJob = null
        _isGenerating.value = false
        val partial = _streamingReply.value
        _streamingReply.value = null
        voiceManager.stopSpeaking()
        onlineAudio.stopPlayback()
        if (!partial.isNullOrBlank() && settings.value.journalEnabled) {
            val tid = currentThreadId()
            val isAr = settings.value.appLanguage.startsWith("ar")
            val marker = if (isAr) "[مقاطع]" else "[interrompu]"
            val ts = beforeTimestampMs ?: System.currentTimeMillis()
            viewModelScope.launch {
                repo.addJournalEntry(
                    speaker = "MEMO",
                    text = "$partial $marker",
                    source = "Local (${llmEngine.activeDisplayName ?: if (isAr) "نموذج" else "modèle"})",
                    timestamp = ts,
                    threadId = tid,
                )
            }
        }
    }

    fun handleLaunchAction(action: String?) {
        if (action == android.content.Intent.ACTION_ASSIST) {
            _pendingLaunchAction.value = MemoLaunchContract.ACTION_OPEN_LIVE
            return
        }
        if (MemoLaunchContract.isSupportedAction(action)) {
            _pendingLaunchAction.value = action
        }
    }

    fun consumePendingLaunchAction() {
        _pendingLaunchAction.value = null
    }

    fun openLiveMode() {
        liveRestartJob?.cancel()
        consecutiveLiveSilences = 0
        consecutiveLiveBusyRetries = 0
        synchronized(liveSessionTurns) {
            liveSessionTurns.clear()
            liveSessionHasPrivate = false
        }
        _liveSessionExchangeCount.value = 0
        _isLivePausedBySilence.value = false
        _isLivePaused.value = false
        isHandsFreeListeningSuspendedByUser = false
        _isInteractiveVoiceOpen.value = true
        voiceManager.setLiveModeActive(true)
        voiceManager.clearStatusMessage()
        val s = settings.value
        s.liveTtsVoiceName?.takeIf { it.isNotBlank() }?.let { liveVoice ->
            voiceManager.selectVoice(liveVoice)
        }
        voiceManager.updateBargeInSettings(
            enabled = s.bargeInAutoEnabled,
            sensitivity = s.bargeInSensitivity,
            allowActive = true,
        )
        startVoiceInput()
    }

    fun closeLiveMode() {
        liveRestartJob?.cancel()
        consecutiveLiveSilences = 0
        consecutiveLiveBusyRetries = 0
        _isLivePaused.value = false
        _isLivePausedBySilence.value = false
        isHandsFreeListeningSuspendedByUser = true
        _isInteractiveVoiceOpen.value = false
        voiceManager.setLiveModeActive(false)
        stopGeneration()
        cancelActiveVoiceEngines()
        voiceManager.clearStatusMessage()
        val s = settings.value
        if (!s.liveTtsVoiceName.isNullOrBlank()) {
            voiceManager.selectVoice(s.selectedTtsVoiceName)
        }
        voiceManager.updateBargeInSettings(
            enabled = s.bargeInAutoEnabled,
            sensitivity = s.bargeInSensitivity,
            allowActive = s.handsFreeEnabled,
        )
        val turnsSnapshot = synchronized(liveSessionTurns) {
            liveSessionTurns.toList().also { liveSessionTurns.clear() }
        }
        val hasPrivateSnapshot = liveSessionHasPrivate
        liveSessionHasPrivate = false
        _liveSessionExchangeCount.value = 0
        if (turnsSnapshot.isNotEmpty()) {
            val isAr = s.appLanguage.lowercase().startsWith("ar")
            val summaryNote = LiveSessionSummaryHelper.buildSummaryNote(
                turns = turnsSnapshot,
                isArabic = isAr,
                assistantName = s.assistantName,
                hasPrivateTurn = hasPrivateSnapshot,
            )
            if (summaryNote != null) {
                viewModelScope.launch {
                    repo.saveNote(summaryNote)
                    _feedbackMessage.value = if (isAr) {
                        "تم حفظ ملخص الجلسة الصوتية في الملاحظات."
                    } else {
                        "Résumé de la session enregistré dans Fiches."
                    }
                }
            }
        }
    }

    fun toggleLivePause() {
        if (_isLivePaused.value) {
            _isLivePaused.value = false
            _isLivePausedBySilence.value = false
            isHandsFreeListeningSuspendedByUser = false
            consecutiveLiveSilences = 0
            consecutiveLiveBusyRetries = 0
            voiceManager.clearStatusMessage()
            startVoiceInput()
        } else {
            liveRestartJob?.cancel()
            _isLivePausedBySilence.value = false
            _isLivePaused.value = true
            isHandsFreeListeningSuspendedByUser = true
            stopGeneration()
            if (voskState.value.isListening) voskManager.stopListening()
            voiceManager.stopListening()
            voiceManager.stopSpeaking()
            voiceManager.clearStatusMessage()
        }
    }

    fun setInteractiveVoiceOpen(open: Boolean) {
        if (open) {
            if (!_isInteractiveVoiceOpen.value) openLiveMode()
        } else {
            closeLiveMode()
        }
    }

    fun showFeedback(message: String) {
        _feedbackMessage.value = message
    }

    fun saveMessageAsQuickNote(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val fallbackName = settings.value.assistantName.ifBlank { "Mémo" }
            val title = clean.lineSequence().firstOrNull()?.take(48)?.ifBlank { fallbackName } ?: fallbackName
            repo.saveNote(
                MemoNoteEntity(
                    title = title,
                    content = clean,
                    category = "Divers",
                    colorKey = DefaultCategories.colorKeyFor("Divers"),
                )
            )
            val isAr = settings.value.appLanguage.startsWith("ar")
            _feedbackMessage.value = if (isAr) "تم حفظ الرسالة كملاحظة." else "Message enregistré dans tes fiches."
        }
    }

    fun submitUserMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) return
        liveRestartJob?.cancel()
        consecutiveLiveSilences = 0
        consecutiveLiveBusyRetries = 0
        _lastLiveUserText.value = text
        lastTurnStartMs = System.currentTimeMillis()
        lastTurnWasFastPath = false
        AppDiagnostics.beginTurnTrace(lastTurnStartMs)
        // Interrupt any ongoing reply before handling the new input, guaranteeing chronological timestamp order.
        if (_isGenerating.value) stopGeneration(beforeTimestampMs = (lastTurnStartMs - 1L).coerceAtLeast(1L))
        voiceManager.stopSpeaking()

        generationJob = viewModelScope.launch {
            val currentSettings = settings.value
            val currentPending = _pendingAction.value
            val currentProposal = _saveProposal.value
            val currentDictation = _dictationState.value
            val isAr = currentSettings.appLanguage.lowercase().startsWith("ar")

            // 0. Continuous Dictation Session ("dicter" ... "arrête dicter")
            if (currentDictation.isActive) {
                val stopMatch = SmartDictationHelper.matchStopDictation(text)
                if (stopMatch != null) {
                    val finalSegments = if (stopMatch.textBeforeStop.isNotBlank()) {
                        currentDictation.segments + stopMatch.textBeforeStop
                    } else {
                        currentDictation.segments
                    }
                    val combined = DictationState(isActive = false, segments = finalSegments).combinedText
                    _dictationState.value = DictationState()
                    if (currentSettings.journalEnabled) {
                        appendUserJournal(text, source = "Dictée")
                    }
                    if (combined.isBlank()) {
                        val emptyMsg = if (isAr) "تم إيقاف الإملاء (لا يوجد نص للحفظ)." else "Dictée arrêtée (aucun texte à enregistrer)."
                        recordMemoReply(emptyMsg, "Dictée", null, false, currentSettings.journalEnabled, userPrompt = text)
                        speakReply(emptyMsg)
                        return@launch
                    }
                    val (suggestedTitle, cat) = SmartDictationHelper.suggestTitleAndCategory(combined, isAr)
                    val words = combined.split(Regex("\\s+")).count { it.isNotBlank() }
                    _pendingAction.value = PendingAction.NameDictation(
                        content = combined,
                        suggestedTitle = suggestedTitle,
                        category = cat,
                    )
                    val askName = if (isAr) {
                        "انتهى الإملاء ($words كلمة). ما الاسم الذي تريد حفظه به؟ (قل « تلقائي » للاسم « $suggestedTitle »)"
                    } else {
                        "Dictée terminée ($words mot${if (words > 1) "s" else ""}). Sous quel nom veux-tu que je l’enregistre ? (Dis « auto » pour « $suggestedTitle »)"
                    }
                    recordMemoReply(askName, "Dictée", null, false, currentSettings.journalEnabled, userPrompt = text)
                    speakReply(askName)
                    return@launch
                } else {
                    val updated = currentDictation.copy(segments = currentDictation.segments + text)
                    _dictationState.value = updated
                    if (currentSettings.journalEnabled) {
                        appendUserJournal(text, source = "Dictée")
                    }
                    val ack = if (isAr) {
                        "مسجّل في الإملاء (${updated.wordCount} كلمة). أكمل أو قل « أوقف الإملاء »."
                    } else {
                        "Noté dans la dictée (${updated.wordCount} mots). Continue ou dis « arrête dicter »."
                    }
                    recordMemoReply(ack, "Dictée", null, false, currentSettings.journalEnabled, userPrompt = text)
                    speakReply(ack)
                    return@launch
                }
            }

            val (startsDictation, firstDictationSegment) = SmartDictationHelper.extractStartDictation(text)
            if (startsDictation && currentPending == null && currentProposal == null) {
                val stopImmediate = if (firstDictationSegment.isNotBlank()) {
                    SmartDictationHelper.matchStopDictation(firstDictationSegment)
                } else null
                if (currentSettings.journalEnabled) {
                    appendUserJournal(text, source = "Dictée")
                }
                if (stopImmediate != null) {
                    val combined = stopImmediate.textBeforeStop
                    if (combined.isBlank()) {
                        val emptyMsg = if (isAr) "الإملاء فارغ." else "Dictée vide."
                        recordMemoReply(emptyMsg, "Dictée", null, false, currentSettings.journalEnabled, userPrompt = text)
                        speakReply(emptyMsg)
                        return@launch
                    }
                    val (suggestedTitle, cat) = SmartDictationHelper.suggestTitleAndCategory(combined, isAr)
                    _pendingAction.value = PendingAction.NameDictation(combined, suggestedTitle, cat)
                    val askName = if (isAr) {
                        "ما الاسم الذي تريد حفظه به؟ (قل « تلقائي » للاسم « $suggestedTitle »)"
                    } else {
                        "Sous quel nom veux-tu l’enregistrer ? (Dis « auto » pour « $suggestedTitle »)"
                    }
                    recordMemoReply(askName, "Dictée", null, false, currentSettings.journalEnabled, userPrompt = text)
                    speakReply(askName)
                    return@launch
                }
                val initialSegments = if (firstDictationSegment.isNotBlank()) listOf(firstDictationSegment) else emptyList()
                _dictationState.value = DictationState(isActive = true, segments = initialSegments)
                val startReply = if (isAr) {
                    "وضع الإملاء نشط. تحدّث الآن، وعند الانتهاء قل « أوقف الإملاء »."
                } else {
                    "Mode dictée activé. Je note tout ce que tu dis ; dis « arrête dicter » quand tu as fini."
                }
                recordMemoReply(startReply, "Dictée", null, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(startReply)
                return@launch
            }

            // 1. If a Smart Save proposal is awaiting voice/text answer ("oui", "non", or inline correction!)
            if (currentProposal != null) {
                val catNames = categories.value.map { it.name }
                when (val interpreted = SmartSaveDetector.interpretReply(text, currentProposal, catNames)) {
                    ProposalReplyResult.Confirmed -> {
                        saveProposalAsNote(currentProposal, currentSettings.journalEnabled, text)
                        return@launch
                    }
                    ProposalReplyResult.Rejected -> {
                        _saveProposal.value = null
                        if (currentSettings.journalEnabled) {
                            appendUserJournal(text, source = "Local")
                        }
                        val msg = if (isAr) {
                            "حسناً، لن أحفظها."
                        } else {
                            "D’accord, je ne le garde pas."
                        }
                        recordMemoReply(msg, "Local", null, false, currentSettings.journalEnabled)
                        speakReply(msg)
                        return@launch
                    }
                    is ProposalReplyResult.Corrected -> {
                        val normReply = FrenchDateParser.normalize(text)
                        val autoConfirmed = normReply.startsWith("oui") ||
                            normReply.startsWith("ok") ||
                            normReply.startsWith("نعم") ||
                            normReply.startsWith("تمام") ||
                            normReply.startsWith("موافق") ||
                            normReply.startsWith("حسنا")
                        if (currentSettings.journalEnabled) {
                            appendUserJournal(text, source = "Local")
                        }
                        if (autoConfirmed) {
                            saveProposalAsNote(interpreted.updated, currentSettings.journalEnabled, userText = null)
                        } else {
                            _saveProposal.value = interpreted.updated
                            recordMemoReply(interpreted.feedbackFr, "Local", null, false, currentSettings.journalEnabled)
                            speakReply(interpreted.feedbackFr)
                        }
                        return@launch
                    }
                    ProposalReplyResult.Unrelated -> {
                        // Dismiss stale proposal silently if user moved on to another topic
                        _saveProposal.value = null
                    }
                }
            }

            // 2. Check explicit memory analysis voice commands (non-destructive!)
            val normText = FrenchDateParser.normalize(text)
            if (currentPending == null && isAuditVoiceCommand(normText)) {
                val allNotes = repo.getAllNotesSync()
                val report = MemoryAnalyzer.audit(allNotes)
                val replyText = buildAuditVoiceReply(report, isAr || text.any { it in '\u0600'..'\u06FF' })
                if (currentSettings.journalEnabled) {
                    appendUserJournal(text, source = "Local")
                }
                recordMemoReply(replyText, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(replyText)
                return@launch
            }

            val activeUserName = currentSettings.userDisplayName.ifBlank { learnedMemoryStore.findUserName().orEmpty() }.ifBlank { null }
            val reply = engine.handleInput(
                rawInput = text,
                pending = currentPending,
                assistantName = currentSettings.assistantName,
                language = currentSettings.appLanguage,
                userName = activeUserName,
            )
            lastTurnWasFastPath = reply.handledByRule

            // 2a. Zero-LLM immediate conversational controls: Stop, Repeat, Undo, Correct & Speed
            if (reply.stopTalking) {
                followUpWindowActive = false
                lastInputWasVoice = false
                voiceManager.stopSpeaking()
                voiceManager.playCachedCue(CachedPhrase.ACK_STOP)
                AppDiagnostics.recordFirstAudio()
                val elapsed = (System.currentTimeMillis() - lastTurnStartMs).coerceAtLeast(0L)
                lastTurnStartMs = 0L
                AppDiagnostics.recordLatency("FAST", elapsed, "Stop", isFastPath = true)
                return@launch
            }
            if (reply.repeatLastReply) {
                val lastReply = synchronized(shortConversationCache) { shortConversationCache.lastOrNull()?.second }
                    ?: repo.getJournalByThreadSync(currentThreadId()).lastOrNull { it.speaker == "MEMO" }?.text
                    ?: if (isAr) "لا يوجد رد سابق لإعادته." else "Je n’ai rien dit à répéter pour l’instant."
                recordMemoReply(lastReply, "Local (Répéter)", null, false, journalEnabled = false, userPrompt = null)
                speakReply(lastReply)
                return@launch
            }
            if (reply.undoLastAction) {
                val msg = when {
                    currentPending != null -> {
                        _pendingAction.value = null
                        if (isAr) "حسناً، ألغيت العملية الحالية." else "C’est annulé."
                    }
                    lastUndoableNoteId != null -> {
                        val idToUndo = lastUndoableNoteId!!
                        lastUndoableNoteId = null
                        ReminderScheduler.cancelReminder(app, idToUndo)
                        repo.moveToTrash(idToUndo)
                        if (isAr) "تم التراجع وحُذفت آخر ملاحظة محفوظة إلى سلة المهملات."
                        else "C’est annulé, j’ai mis la dernière fiche à la corbeille."
                    }
                    else -> {
                        if (isAr) "لا توجد عملية أخيرة للتراجع عنها."
                        else "Il n’y a rien de récent à annuler."
                    }
                }
                if (currentSettings.journalEnabled) appendUserJournal(text, "Local")
                recordMemoReply(msg, "Local (Annuler)", null, false, currentSettings.journalEnabled, userPrompt = null)
                speakReply(msg)
                return@launch
            }
            if (reply.correctLastText != null) {
                val corrected = reply.correctLastText
                val lastNoteId = lastUndoableNoteId
                val existingNote = if (lastNoteId != null) repo.getNoteById(lastNoteId) else null
                if (existingNote != null && lastUserUtterance != null) {
                    val newTitle = corrected.take(56).ifBlank { existingNote.title }
                    repo.saveNote(
                        existingNote.copy(
                            title = newTitle,
                            content = corrected,
                            updatedAt = System.currentTimeMillis(),
                        )
                    )
                    val msg = if (isAr) {
                        "تم تصحيح آخر ملاحظة إلى: « $corrected »."
                    } else {
                        "C’est corrigé : « $corrected »."
                    }
                    if (currentSettings.journalEnabled) appendUserJournal(text, "Local")
                    recordMemoReply(msg, "Local (Corriger)", existingNote.id, existingNote.isPrivate, currentSettings.journalEnabled, userPrompt = null)
                    speakReply(msg)
                    return@launch
                } else {
                    // No recent note to patch: re-interpret the corrected sentence directly
                    lastUserUtterance = corrected
                    submitUserMessage(corrected)
                    return@launch
                }
            }
            if (reply.speechRateDelta != null || reply.resetSpeechRate) {
                val newRate = if (reply.resetSpeechRate) {
                    1.0f
                } else {
                    (currentSettings.ttsSpeechRate + (reply.speechRateDelta ?: 0f)).coerceIn(0.6f, 1.6f)
                }
                prefs.setTtsSpeechRate(newRate)
                voiceManager.updateTtsSettings(
                    enabled = currentSettings.ttsEnabled,
                    rate = newRate,
                    pitch = currentSettings.ttsPitch,
                    selectedVoiceName = currentSettings.selectedTtsVoiceName,
                )
                val pct = (newRate * 100).toInt()
                val msg = if (isAr) {
                    when {
                        reply.resetSpeechRate -> "عدت إلى السرعة العادية."
                        (reply.speechRateDelta ?: 0f) < 0f -> "حسناً، سأتحدث أبطأ الآن ($pct بالمئة)."
                        else -> "حسناً، سأتحدث أسرع الآن ($pct بالمئة)."
                    }
                } else {
                    when {
                        reply.resetSpeechRate -> "Je reviens à une vitesse normale."
                        (reply.speechRateDelta ?: 0f) < 0f -> "D’accord, je parle plus lentement ($pct %)."
                        else -> "D’accord, je parle plus vite ($pct %)."
                    }
                }
                if (currentSettings.journalEnabled) appendUserJournal(text, "Local")
                recordMemoReply(msg, "Local (Débit)", null, false, currentSettings.journalEnabled, userPrompt = null)
                speakReply(msg)
                return@launch
            }
            if (reply.muteProactive) {
                val wakeHour = currentSettings.quietEndHour.coerceIn(5, 11)
                val untilMs = com.example.domain.ProactivePolicy.muteUntilNextMorning(wakeHour = wakeHour)
                prefs.setProactiveMutedUntil(untilMs)
                val msg = if (isAr) {
                    "حسناً، لن أرسل مبادرات حتى الساعة $wakeHour صباحاً. التذكيرات الصريحة ستعمل كالمعتاد."
                } else {
                    "C’est noté, silence sur les initiatives jusqu’à ${wakeHour}h demain matin. Tes rappels explicites restent actifs."
                }
                if (currentSettings.journalEnabled) appendUserJournal(text, "Local")
                recordMemoReply(msg, "Local (Silence)", null, false, currentSettings.journalEnabled, userPrompt = null)
                speakReply(msg)
                return@launch
            }
            lastUserUtterance = text

            // 2b. Auto-detect personal preferences & facts for adaptive memory over time
            LearnedFactDetector.detect(text)?.let { (fact, category) ->
                learnedMemoryStore.addFact(fact, category)
                if (category == "Identité" && currentSettings.userDisplayName.isBlank()) {
                    learnedMemoryStore.findUserName()?.let { detectedName ->
                        prefs.setUserDisplayName(detectedName)
                    }
                }
            }

            // 2b-bis. Live rename by voice/text!
            if (reply.newAssistantName != null) {
                val newName = reply.newAssistantName
                prefs.setAssistantName(newName)
                ReminderScheduler.ensureNotificationChannel(app, newName)
                if (currentSettings.journalEnabled) {
                    appendUserJournal(text, "Local")
                }
                recordMemoReply(reply.text, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(reply.text)
                _feedbackMessage.value = if (isAr) "تم تغيير اسمي إلى $newName !" else "Je m’appelle désormais $newName !"
                return@launch
            }

            // 2b-ter. Timers, Alarms, Call/SMS/Share & Shopping Checklist shortcuts
            if (reply.timerSeconds != null) {
                val (_, feedback) = DeviceActionHelper.setTimer(app, reply.timerSeconds, reply.timerLabel, isAr)
                if (currentSettings.journalEnabled) appendUserJournal(text, "Local")
                recordMemoReply(feedback, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(feedback)
                return@launch
            }
            if (reply.alarmHour != null && reply.alarmMinute != null) {
                val (_, feedback) = DeviceActionHelper.setAlarm(app, reply.alarmHour, reply.alarmMinute, reply.alarmLabel, isAr)
                if (currentSettings.journalEnabled) appendUserJournal(text, "Local")
                recordMemoReply(feedback, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(feedback)
                return@launch
            }
            if (reply.shareText != null) {
                val (_, feedback) = DeviceActionHelper.shareText(app, reply.shareText, isAr)
                if (currentSettings.journalEnabled) appendUserJournal(text, "Local")
                recordMemoReply(feedback, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(feedback)
                return@launch
            }
            if (reply.smsTarget != null) {
                if (reply.clearPending) _pendingAction.value = null
                val (_, feedback) = DeviceActionHelper.openSms(app, reply.smsTarget, reply.smsBody, isAr)
                if (currentSettings.journalEnabled) appendUserJournal(text, "Local")
                recordMemoReply(feedback, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(feedback)
                return@launch
            }
            if (reply.dialTarget != null) {
                if (reply.clearPending) _pendingAction.value = null
                val (_, feedback) = DeviceActionHelper.openDialer(app, reply.dialTarget, isAr)
                if (currentSettings.journalEnabled) appendUserJournal(text, "Local")
                recordMemoReply(feedback, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(feedback)
                return@launch
            }
            if (reply.flashlightOn != null) {
                val (_, feedback) = DeviceActionHelper.setFlashlight(app, reply.flashlightOn, isAr)
                if (currentSettings.journalEnabled) appendUserJournal(text, "Local")
                recordMemoReply(feedback, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(feedback)
                return@launch
            }
            if (reply.volumeCommand != null) {
                val (_, feedback) = DeviceActionHelper.adjustVolume(app, reply.volumeCommand, isAr)
                if (currentSettings.journalEnabled) appendUserJournal(text, "Local")
                recordMemoReply(feedback, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(feedback)
                return@launch
            }
            if (reply.directionsQuery != null) {
                val (_, feedback) = DeviceActionHelper.openDirections(app, reply.directionsQuery, isAr)
                if (currentSettings.journalEnabled) appendUserJournal(text, "Local")
                recordMemoReply(feedback, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(feedback)
                return@launch
            }
            if (reply.calendarEventTitle != null) {
                val (_, feedback) = DeviceActionHelper.openCalendarInsert(
                    context = app,
                    title = reply.calendarEventTitle,
                    beginTimeMs = reply.calendarEventTimeMs,
                    isArabic = isAr,
                )
                if (currentSettings.journalEnabled) appendUserJournal(text, "Local")
                recordMemoReply(feedback, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(feedback)
                return@launch
            }
            if (reply.checklistItemsToAdd != null) {
                val noteId = appendItemsToShoppingChecklist(reply.checklistItemsToAdd, isAr)
                if (currentSettings.journalEnabled) appendUserJournal(text, "Local", linkedNoteId = noteId)
                recordMemoReply(reply.text, "Local", noteId, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(reply.text)
                return@launch
            }

            // 2c-bis. Clipboard, Downloads, Music, and Website actions
            if (reply.copyLastReply) {
                val lastReply = synchronized(shortConversationCache) { shortConversationCache.lastOrNull()?.second }
                    ?: repo.getJournalByThreadSync(currentThreadId()).lastOrNull { it.speaker == "MEMO" }?.text
                    ?: ""
                val (_, copyFeedback) = DeviceActionHelper.copyToClipboard(app, lastReply, currentSettings.assistantName, isAr)
                if (currentSettings.journalEnabled) appendUserJournal(text, "Local")
                recordMemoReply(copyFeedback, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(copyFeedback)
                return@launch
            }
            if (reply.copyText != null) {
                val (_, copyFeedback) = DeviceActionHelper.copyToClipboard(app, reply.copyText, currentSettings.assistantName, isAr)
                if (currentSettings.journalEnabled) appendUserJournal(text, "Local")
                recordMemoReply(copyFeedback, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(copyFeedback)
                return@launch
            }
            if (reply.readClipboard) {
                val (ok, clipContent) = DeviceActionHelper.readClipboard(app, isAr)
                val msg = if (ok) {
                    if (isAr) "في الحافظة:\n$clipContent" else "Dans ton presse-papier :\n$clipContent"
                } else clipContent
                if (currentSettings.journalEnabled) appendUserJournal(text, "Local")
                recordMemoReply(msg, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(msg)
                return@launch
            }
            if (reply.saveClipboardAsNote) {
                val (ok, clipContent) = DeviceActionHelper.readClipboard(app, isAr)
                var savedNoteId: Long? = null
                val msg = if (ok) {
                    val (title, cat) = SmartDictationHelper.suggestTitleAndCategory(clipContent, isAr)
                    savedNoteId = repo.saveNote(
                        MemoNoteEntity(
                            title = title,
                            content = clipContent,
                            category = cat,
                            colorKey = DefaultCategories.colorKeyFor(cat),
                        )
                    )
                    if (isAr) "تم حفظ الحافظة في $cat: « $title »." else "Presse-papier enregistré dans $cat : « $title »."
                } else clipContent
                if (currentSettings.journalEnabled) appendUserJournal(text, "Local", linkedNoteId = savedNoteId)
                recordMemoReply(msg, "Local", savedNoteId, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(msg)
                return@launch
            }
            if (reply.openDownloadFileQuery != null) {
                val query = if (reply.openDownloadFileQuery == "__LATEST__") null else reply.openDownloadFileQuery
                val scan = DownloadsScannerHelper.scanDownloads(app, currentSettings.downloadsFolderUri, query)
                val target = scan.files.firstOrNull()
                val msg = if (target != null) {
                    DownloadsScannerHelper.openDownloadedFile(app, target, isAr).second
                } else {
                    DownloadsScannerHelper.formatScanSummary(scan, query, isAr)
                }
                if (currentSettings.journalEnabled) appendUserJournal(text, "Local")
                recordMemoReply(msg, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(msg)
                return@launch
            }
            if (reply.scanDownloads) {
                val scan = DownloadsScannerHelper.scanDownloads(app, currentSettings.downloadsFolderUri, reply.downloadsFilterQuery)
                val summary = DownloadsScannerHelper.formatScanSummary(scan, reply.downloadsFilterQuery, isAr)
                if (currentSettings.journalEnabled) appendUserJournal(text, "Local")
                recordMemoReply(summary, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(summary)
                return@launch
            }
            if (reply.musicQuery != null) {
                val (_, musicFeedback) = DeviceActionHelper.openMusic(app, reply.musicQuery, isAr)
                if (currentSettings.journalEnabled) appendUserJournal(text, "Local")
                recordMemoReply(musicFeedback, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(musicFeedback)
                return@launch
            }
            if (reply.openMusicOnly) {
                val (_, musicFeedback) = DeviceActionHelper.openMusic(app, null, isAr)
                if (currentSettings.journalEnabled) appendUserJournal(text, "Local")
                recordMemoReply(musicFeedback, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(musicFeedback)
                return@launch
            }
            if (reply.websiteToOpen != null) {
                val (_, siteFeedback) = DeviceActionHelper.openWebsite(app, reply.websiteToOpen, isAr)
                if (currentSettings.journalEnabled) appendUserJournal(text, "Local")
                recordMemoReply(siteFeedback, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(siteFeedback)
                return@launch
            }

            // 2c. Fast device actions: Open application
            if (reply.appToLaunch != null) {
                val (_, launchFeedback) = DeviceActionHelper.openAppByName(app, reply.appToLaunch, isAr)
                if (currentSettings.journalEnabled) {
                    appendUserJournal(text, "Local")
                }
                recordMemoReply(launchFeedback, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(launchFeedback)
                return@launch
            }

            // 2d. Fast device actions: Web search
            if (reply.webSearchQuery != null) {
                val (_, searchFeedback) = DeviceActionHelper.performWebSearch(app, reply.webSearchQuery, isAr)
                if (currentSettings.journalEnabled) {
                    appendUserJournal(text, "Local")
                }
                recordMemoReply(searchFeedback, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(searchFeedback)
                return@launch
            }

            // 2e. Continuation handling ("continue", "أكمل", etc.)
            val effectivePrompt = if (reply.isContinuation) {
                val lastReply = synchronized(shortConversationCache) { shortConversationCache.lastOrNull()?.second }
                    ?: repo.getJournalByThreadSync(currentThreadId()).lastOrNull { it.speaker == "MEMO" }?.text
                if (lastReply != null) {
                    if (isAr) {
                        "أكمل وطور كلامك السابق بشكل طبيعي (« ${lastReply.take(280)} ») دون تكرار ما قلته."
                    } else {
                        "Poursuis et développe naturellement ton propos précédent (« ${lastReply.take(280)} ») sans répéter ce que tu as déjà dit."
                    }
                } else {
                    if (isAr) "ما الذي تريد أن أتابع فيه؟" else "Que souhaites-tu que je poursuive ?"
                }
            } else {
                text
            }

            // 3. Check SmartSaveDetector on free-form messages (never nags on chitchat!)
            val smartProposal = if (!reply.handledByRule && currentPending == null && currentSettings.saveBehavior != SaveBehavior.NEVER) {
                SmartSaveDetector.detectUsefulInfo(text)
            } else {
                null
            }

            if (smartProposal != null && currentSettings.saveBehavior == SaveBehavior.AUTO) {
                saveProposalAsNote(smartProposal, currentSettings.journalEnabled, text)
                return@launch
            }

            if (smartProposal != null && currentSettings.saveBehavior == SaveBehavior.ASK) {
                _saveProposal.value = smartProposal
                val askText = if (isAr) {
                    val reminderPart = smartProposal.formattedReminderFr?.let { " مع تذكير في $it" }.orEmpty()
                    "هل تريد أن أحفظ هذا؟ أقترح العنوان « ${smartProposal.title} » في ${smartProposal.category}$reminderPart. أجب بنعم أو لا أو اذكر التعديل."
                } else {
                    val reminderPart = smartProposal.formattedReminderFr?.let { " avec rappel $it" }.orEmpty()
                    "Tu veux que je le garde ? Je propose le titre « ${smartProposal.title} » dans ${smartProposal.category}$reminderPart. Réponds oui, non, ou indique une correction."
                }
                if (currentSettings.journalEnabled) {
                    appendUserJournal(text, source = "Local")
                }
                recordMemoReply(askText, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                speakReply(askText)
                return@launch
            }

            // 4. Online cascade (Local default, Hybride = local first & cloud on complex/missing local, API = cloud first; never leaks private notes!)
            val activeModelFile = modelManager.getModelFile(currentSettings.activeModelFileName)
            val hasLocalModelAvailable = llmEngine.isReady || activeModelFile != null
            val effectiveRoutingMode = when {
                currentSettings.aiRoutingMode != AiRoutingMode.LOCAL -> currentSettings.aiRoutingMode
                currentSettings.onlineModeEnabled -> AiRoutingMode.API
                else -> AiRoutingMode.LOCAL
            }
            val activeOnlineProviders = onlineProviders.value.filter {
                it.enabled && it.apiKey.isNotBlank() && it.modelName.isNotBlank()
            }
            val hasInternet = NetworkUtils.isNetworkAvailable(app)
            val wantsCloud = !reply.handledByRule &&
                activeOnlineProviders.isNotEmpty() &&
                HybridRouter.shouldEscalateToCloud(
                    prompt = effectivePrompt,
                    routingMode = effectiveRoutingMode,
                    hasLocalModelAvailable = hasLocalModelAvailable,
                )

            if (wantsCloud && !hasInternet) {
                AppDiagnostics.log("API", "Hors ligne : bascule immédiate vers le mode local", DiagLevel.INFO)
                _feedbackMessage.value = if (isAr) {
                    "لا يوجد اتصال بالشبكة — الانتقال التلقائي إلى الوضع المحلي."
                } else {
                    "Hors ligne — repli automatique vers le mode local."
                }
            }
            if (wantsCloud && hasInternet) {
                val allNotes = repo.getAllNotesSync()
                val directMatches = MemoryAnalyzer.selectRelevantNotes(allNotes, effectivePrompt, limit = 6)
                val touchesPrivate = directMatches.any { it.isPrivate }
                if (touchesPrivate) {
                    _feedbackMessage.value = if (isAr) {
                        "تم اكتشاف ملاحظة خاصة: لن يتم إرسال أي بيانات عبر الإنترنت."
                    } else {
                        "Fiche privée détectée : aucune donnée envoyée en ligne."
                    }
                } else {
                    if (currentSettings.journalEnabled) {
                        appendUserJournal(text, source = "Local")
                    }
                    val safeNotes = allNotes.filter { !it.isPrivate }
                    val safeRelevant = if (currentSettings.cloudSendNotesContext) {
                        MemoryAnalyzer.selectRelevantNotes(safeNotes, effectivePrompt, limit = 6)
                    } else {
                        emptyList()
                    }
                    val promptParts = mutableListOf<String>()
                    if (currentSettings.cloudSendNotesContext) {
                        val safeSummary = MemoryAnalyzer.buildCompactMemoryContext(safeNotes)
                        val memoryBlock = if (safeRelevant.isEmpty()) {
                            if (isAr) "لا توجد ملاحظات عامة مطابقة." else "Aucune fiche publique correspondante."
                        } else {
                            safeRelevant.joinToString("\n") { n ->
                                "- [${FrenchDateParser.formatDayMonth(n.createdAt)}] (${n.category}) ${n.title} : ${n.content}"
                            }
                        }
                        promptParts += "Résumé fiches : $safeSummary\n\nFiches pertinentes :\n$memoryBlock"
                    }
                    if (currentSettings.cloudSendLearnedMemory) {
                        val learnedSummary = learnedMemoryStore.buildSummaryPrompt()
                        if (learnedSummary.isNotBlank()) {
                            promptParts += "Mémoire apprise sur l'utilisateur :\n$learnedSummary"
                        }
                    }
                    if (currentSettings.cloudSendRecentHistory) {
                        val safeJournal = repo.getJournalByThreadSync(currentThreadId()).filter { !it.isPrivate }.takeLast(4)
                        if (safeJournal.isNotEmpty()) {
                            val recentBlock = safeJournal.joinToString("\n") { t ->
                                val who = if (t.speaker == "USER") (if (isAr) "المستخدم" else "Utilisateur") else currentSettings.assistantName
                                "$who : ${t.text.take(240)}"
                            }
                            promptParts += "Derniers échanges :\n$recentBlock"
                        }
                    }
                    promptParts += "Message : $effectivePrompt"

                    val systemInstruction = buildSystemInstruction(currentSettings)
                    val prompt = promptParts.joinToString("\n\n")

                    _isGenerating.value = true
                    _streamingReply.value = ""
                    val streamAcc = StringBuilder()
                    val cascade = OnlineAiClient.streamChatWithCascade(
                        providers = activeOnlineProviders,
                        systemInstruction = systemInstruction,
                        userPrompt = prompt,
                        enableTools = true,
                    ) { delta ->
                        streamAcc.append(delta)
                        _streamingReply.value = streamAcc.toString()
                    }
                    _isGenerating.value = false
                    _streamingReply.value = null

                    val success = cascade.success
                    if (success != null) {
                        var linkedId = safeRelevant.firstOrNull()?.id
                        var lastExecutedAction: ValidatedLlmAction? = null
                        for (tc in success.toolCalls) {
                            val validated = OnlineAiClient.validateToolCall(tc, isArabic = isAr)
                            if (validated != null) {
                                linkedId = executeValidatedAction(validated, linkedId, isAr)
                                lastExecutedAction = validated
                            } else {
                                AppDiagnostics.log("API", "Outil cloud ignoré (${tc.name})", DiagLevel.WARN)
                            }
                        }
                        val spokenText = success.text.ifBlank {
                            formatToolCallConfirmation(lastExecutedAction, isAr)
                        }
                        val src = if (isAr) {
                            "سحابة · ${success.providerName}"
                        } else {
                            "Cloud · ${success.providerName}"
                        }
                        recordMemoReply(spokenText, src, linkedId, false, currentSettings.journalEnabled, userPrompt = text)
                        speakWithOptionalOnlineFallback(spokenText, currentSettings)
                        return@launch
                    } else if (cascade.failureLog.isNotEmpty()) {
                        cascade.failureLog.forEach { reason ->
                            AppDiagnostics.log("API", reason, DiagLevel.WARN)
                        }
                        _feedbackMessage.value = if (isAr) {
                            "تعذرت الواجهة السحابية — العودة التلقائية للوضع المحلي."
                        } else {
                            "API cloud indisponible — repli automatique vers le local."
                        }
                    }
                }
            }

            // 5. Route free-form questions to local LiteRT-LM if loaded (or configured on disk)!
            val shouldUseLocalLlm = !reply.handledByRule && (llmEngine.isReady || activeModelFile != null)

            if (shouldUseLocalLlm) {
                if (currentSettings.journalEnabled) {
                    appendUserJournal(text, source = "Local")
                }

                // Lazy-load the selected model if it was released for low memory or not yet loaded
                if (!llmEngine.isReady && activeModelFile != null) {
                    val label = LocalModelCatalog.models.find { it.fileName == activeModelFile.name }?.displayName
                        ?: activeModelFile.name.removeSuffix(".litertlm")
                    _streamingReply.value = if (isAr) "جاري تحميل $label…" else "Chargement de $label…"
                    _isGenerating.value = true
                    val loaded = llmEngine.loadModel(activeModelFile, label)
                    if (loaded.isFailure) {
                        val err = loaded.exceptionOrNull()?.localizedMessage
                            ?: if (isAr) "خطأ في تحميل النموذج المحلي." else "Erreur de chargement du modèle."
                        _isGenerating.value = false
                        _streamingReply.value = null
                        recordMemoReply(err, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                        speakReply(err)
                        return@launch
                    }
                }

                streamWithLocalLlm(effectivePrompt, currentSettings, currentSettings.journalEnabled, originalUserText = text)
                return@launch
            }

            // Deterministic rule-based path (Étape 1 — instant & works without any model!)
            if (reply.clearPending) {
                _pendingAction.value = null
            } else if (reply.pendingAction != null) {
                _pendingAction.value = reply.pendingAction
            }

            if (currentPending is PendingAction.ConfirmReminder && reply.clearPending && reply.linkedNoteId != null) {
                val note = repo.getNoteById(reply.linkedNoteId)
                val trigger = note?.reminderAt
                if (note != null && trigger != null) {
                    val exact = ReminderScheduler.scheduleReminder(
                        context = app,
                        noteId = note.id,
                        title = note.title,
                        content = note.content,
                        triggerAtMillis = trigger,
                        recurrenceRule = note.recurrenceRule,
                    )
                    if (!exact) {
                        _feedbackMessage.value = "Rappel créé (alarme approximative tant que l’autorisation d’alarme exacte n’est pas accordée)."
                    }
                }
            }

            if (currentPending is PendingAction.ConfirmDelete && reply.clearPending && reply.linkedNoteId != null) {
                ReminderScheduler.cancelReminder(app, reply.linkedNoteId)
            }

            if (currentSettings.journalEnabled) {
                appendUserJournal(
                    text = text,
                    source = "Local",
                    linkedNoteId = reply.linkedNoteId,
                    isPrivate = reply.isPrivate,
                )
            }
            recordMemoReply(reply.text, reply.source, reply.linkedNoteId, reply.isPrivate, currentSettings.journalEnabled, userPrompt = text)
            speakReply(reply.text)
        }
    }

    private fun buildSystemInstruction(s: MemoSettings): String {
        val isAr = s.appLanguage.lowercase().startsWith("ar")
        val userName = s.userDisplayName.ifBlank { learnedMemoryStore.findUserName().orEmpty() }
        val soulDirectives = SoulPromptBuilder.buildDirectives(
            useTutoiement = s.useTutoiement,
            humorLevel = s.humorLevel,
            replyLength = s.replyLength,
            isArabic = isAr,
        )
        if (isAr) {
            val speedRule = if (s.fastAnswerMode) {
                "قاعدة السرعة القصوى: أجب باختصار شديد وبشكل مباشر."
            } else {
                "أجب باللغة العربية بأسلوب واضح وطبيعي."
            }
            val userLine = if (userName.isNotBlank()) "اسم صديقك المستخدم: $userName. خاطبه بلطف أحياناً باسمه.\n" else ""
            val customRule = if (s.customPersonalityInstructions.isNotBlank()) {
                "تعليمات سلوكية ونفسية خاصة: ${s.customPersonalityInstructions}\n"
            } else ""
            return """
                أنت ${s.assistantName}، رفيق صوتي شخصي.
                المزاج الحالي: ${s.companionMood.promptHintAr}.
                الشخصية: ${s.personalityStyle}.
                الأسلوب النفسي: ${s.psychologyTone}.
                $soulDirectives
                $userLine$customRule$speedRule
                تحدث بأسلوب شفهي طبيعي ومباشر: بدون رموز ماركداون أو نجوم أو قوائم نقطية أو إيموجي. اذكر التواريخ والأوقات بصيغة طبيعية.
                لا تخترع أبداً حقائق شخصية. إذا لم توجد المعلومة في الملاحظات أو الذاكرة المتعلّمة، أجب بدقة: « لم أسجل شيئاً عن هذا الموضوع. »
                عندما تذكّر بمعلومة من ملاحظة، اذكر تاريخها.
            """.trimIndent()
        }
        val speedRule = if (s.fastAnswerMode) {
            "RÈGLE DE RAPIDITÉ : va droit à l'essentiel sans blabla."
        } else {
            "Réponds en français de façon claire et naturelle."
        }
        val userLine = if (userName.isNotBlank()) "Prénom de l'utilisateur : $userName. Utilise-le parfois naturellement.\n" else ""
        val customRule = if (s.customPersonalityInstructions.isNotBlank()) {
            "Consignes comportementales et psychologiques particulières : ${s.customPersonalityInstructions}\n"
        } else ""

        return """
            Tu es ${s.assistantName}, un compagnon vocal personnel.
            Humeur actuelle : ${s.companionMood.promptHintFr}.
            Personnalité : ${s.personalityStyle}.
            Posture psychologique : ${s.psychologyTone}.
            $soulDirectives
            $userLine$customRule$speedRule
            Style oral naturel : n'utilise pas de Markdown, pas d'astérisques, pas de listes à puces ni d'émojis. Exprime les dates et heures naturellement.
            N'invente jamais de faits personnels. Si l'information demandée ne figure pas dans les fiches ci-dessous ou la mémoire apprise, réponds exactement : « Je n'ai rien noté là-dessus. »
            Quand tu rappelles une information issue d'une fiche, cite sa date.
        """.trimIndent()
    }

    private suspend fun streamWithLocalLlm(
        userText: String,
        currentSettings: MemoSettings,
        journalEnabled: Boolean,
        originalUserText: String = userText,
    ) {
        val isAr = currentSettings.appLanguage.lowercase().startsWith("ar")
        val modelLabel = llmEngine.activeDisplayName ?: if (isAr) "نموذج محلي" else "Modèle local"
        val sourceLabel = "Local ($modelLabel)"
        val allNotes = repo.getAllNotesSync()
        val relevantNotes = MemoryAnalyzer.selectRelevantNotes(allNotes, userText, limit = if (currentSettings.fastAnswerMode) 4 else 6)
        val kvWarm = llmEngine.isKvSessionWarm
        val memoryBlock = if (relevantNotes.isEmpty()) {
            if (isAr) "لا توجد ملاحظات مطابقة." else "Aucune fiche correspondante."
        } else {
            relevantNotes.joinToString("\n") { n ->
                "- [${FrenchDateParser.formatDayMonth(n.createdAt)}] (${n.category}) ${n.title} : ${n.content.take(220)}"
            }
        }

        val systemInstruction = buildSystemInstruction(currentSettings)
        val fullPrompt = if (kvWarm) {
            // Short turn prompt reusing the warm KV prefix & conversation state
            """
            Fiches utiles :
            $memoryBlock

            Question : $userText
            """.trimIndent()
        } else {
            val memorySummary = MemoryAnalyzer.buildCompactMemoryContext(allNotes)
            val recentTurns = repo.getJournalByThreadSync(currentThreadId()).takeLast(3)
            val recentBlock = if (recentTurns.isEmpty()) {
                if (isAr) "بداية المحادثة." else "Début de la conversation."
            } else {
                recentTurns.joinToString("\n") { t ->
                    val who = if (t.speaker == "USER") (if (isAr) "المستخدم" else "Utilisateur") else currentSettings.assistantName
                    "$who : ${t.text.take(180)}"
                }
            }
            val learnedBlock = learnedMemoryStore.buildSummaryPrompt()
            """
            Résumé mémoire : $memorySummary
            Faits appris : $learnedBlock
            Fiches utiles :
            $memoryBlock
            Derniers échanges :
            $recentBlock
            Question : $userText
            """.trimIndent()
        }

        val sentenceBuffer = SentenceStreamBuffer { sentence ->
            voiceManager.speakQueued(sentence)
        }

        val accumulated = StringBuilder()
        var sawFirstToken = false
        var usedKvCache = kvWarm
        _isGenerating.value = true
        _streamingReply.value = ""

        val fillerJob = viewModelScope.launch {
            kotlinx.coroutines.delay(900L)
            if (!sawFirstToken && voiceManager.isTtsUsable()) {
                if (voiceManager.playCachedCue(CachedPhrase.WAIT_LOOKING)) {
                    AppDiagnostics.recordFillerPlayed()
                }
            }
        }

        try {
            llmEngine.streamReply(
                prompt = fullPrompt,
                systemInstruction = systemInstruction,
                fastMode = currentSettings.fastAnswerMode,
                sessionNamespace = "thread_${currentThreadId()}",
                onSessionMode = { cacheHit -> usedKvCache = cacheHit },
            ).collect { chunk ->
                if (!sawFirstToken && chunk.isNotBlank()) {
                    sawFirstToken = true
                    fillerJob.cancel()
                    voiceManager.stopCachedCue()
                    AppDiagnostics.recordFirstToken(cacheHit = usedKvCache)
                }
                accumulated.append(chunk)
                val visible = accumulated.toString().substringBefore("<action>")
                _streamingReply.value = visible
                if (!accumulated.contains("<action>")) {
                    sentenceBuffer.append(chunk)
                }
            }
            fillerJob.cancel()
            sentenceBuffer.finish()

            val emptyFallback = if (isAr) "لم أسجل شيئاً عن هذا الموضوع." else "Je n’ai rien noté là-dessus."
            val rawFinal = accumulated.toString().trim().ifEmpty { emptyFallback }
            val structured = StructuredActionValidator.parseAndValidate(rawFinal, isArabic = isAr)
            if (structured.rejectedReason != null) {
                AppDiagnostics.log("LLM", "Action structurée ignorée : ${structured.rejectedReason}", DiagLevel.WARN)
            }
            val finalText = structured.cleanSpokenText.ifEmpty { emptyFallback }
            var linkedId = relevantNotes.firstOrNull()?.id

            // Execute only strictly validated structured actions
            structured.action?.let { act ->
                linkedId = executeValidatedAction(act, linkedId, isAr)
            }

            _isGenerating.value = false
            _streamingReply.value = null
            recordMemoReply(
                text = finalText,
                source = sourceLabel,
                linkedNoteId = linkedId,
                isPrivate = relevantNotes.any { it.isPrivate },
                journalEnabled = journalEnabled,
                userPrompt = originalUserText,
            )
            if (!voiceManager.isTtsUsable() && _isInteractiveVoiceOpen.value && !_isLivePaused.value && !isHandsFreeListeningSuspendedByUser) {
                scheduleLiveResume(delayMs = 1100L)
            }
        } catch (e: CancellationException) {
            fillerJob.cancel()
            throw e
        } catch (e: Exception) {
            fillerJob.cancel()
            sentenceBuffer.reset()
            val errText = if (isAr) {
                "خطأ في النموذج المحلي: ${e.localizedMessage ?: "توقف التوليد"}."
            } else {
                "Erreur du modèle local : ${e.localizedMessage ?: "génération interrompue"}."
            }
            _isGenerating.value = false
            _streamingReply.value = null
            recordMemoReply(errText, sourceLabel, null, false, journalEnabled, userPrompt = originalUserText)
            if (_isInteractiveVoiceOpen.value && !_isLivePaused.value && !isHandsFreeListeningSuspendedByUser) {
                scheduleLiveResume(delayMs = 1300L)
            }
        }
    }

    private suspend fun recordMemoReply(
        text: String,
        source: String,
        linkedNoteId: Long?,
        isPrivate: Boolean,
        journalEnabled: Boolean,
        userPrompt: String? = null,
    ) {
        if (linkedNoteId != null && linkedNoteId > 0L) {
            lastUndoableNoteId = linkedNoteId
        }
        if (userPrompt != null) {
            synchronized(shortConversationCache) {
                shortConversationCache.add(userPrompt to text)
                if (shortConversationCache.size > 4) {
                    shortConversationCache.removeAt(0)
                }
            }
            if (_isInteractiveVoiceOpen.value) {
                val count = synchronized(liveSessionTurns) {
                    liveSessionTurns.add(userPrompt to text)
                    if (isPrivate) liveSessionHasPrivate = true
                    liveSessionTurns.size
                }
                _liveSessionExchangeCount.value = count
            }
            prefs.recordExchangeToday()
        }
        val elapsed = if (lastTurnStartMs > 0L) (System.currentTimeMillis() - lastTurnStartMs).also { lastTurnStartMs = 0L } else null
        if (elapsed != null) {
            AppDiagnostics.recordLatency("ENGINE", elapsed, source, isFastPath = lastTurnWasFastPath)
        } else {
            AppDiagnostics.log("ENGINE", "Réponse générée ($source)")
        }
        if (journalEnabled) {
            repo.addJournalEntry(
                speaker = "MEMO",
                text = text,
                source = source,
                linkedNoteId = linkedNoteId,
                isPrivate = isPrivate,
                threadId = currentThreadId(),
            )
            _ephemeralReply.value = null
        } else {
            _ephemeralReply.value = text
        }
    }

    private fun currentThreadId(): Long = settings.value.activeThreadId.coerceAtLeast(MemoRepository.DEFAULT_THREAD_ID)

    private suspend fun appendUserJournal(
        text: String,
        source: String = "Local",
        linkedNoteId: Long? = null,
        isPrivate: Boolean = false,
    ) {
        val tid = currentThreadId()
        val existingCount = repo.getJournalByThreadSync(tid).size
        repo.addJournalEntry(
            speaker = "USER",
            text = text,
            source = source,
            linkedNoteId = linkedNoteId,
            isPrivate = isPrivate,
            threadId = tid,
        )
        if (existingCount == 0 && tid != MemoRepository.DEFAULT_THREAD_ID) {
            val autoTitle = text.replace("\n", " ").trim().take(34)
            if (autoTitle.isNotEmpty()) {
                repo.renameThread(tid, autoTitle)
            }
        }
    }

    private suspend fun appendItemsToShoppingChecklist(items: List<String>, isAr: Boolean): Long {
        val all = repo.getAllNotesSync().filter { !it.isDeleted }
        val existing = all.firstOrNull {
            val t = it.title.lowercase()
            t.contains("courses") || t.contains("التسوق") || (it.category.equals("Achats", ignoreCase = true) && ChecklistHelper.hasChecklist(it.content))
        }
        return if (existing != null) {
            var updatedContent = existing.content
            items.forEach { item -> updatedContent = ChecklistHelper.addItem(updatedContent, item) }
            repo.saveNote(existing.copy(content = updatedContent))
        } else {
            val content = items.joinToString("\n") { "- [ ] $it" }
            val title = if (isAr) "قائمة التسوق" else "Liste de courses"
            repo.saveNote(
                MemoNoteEntity(
                    title = title,
                    content = content,
                    category = "Achats",
                    colorKey = DefaultCategories.colorKeyFor("Achats"),
                )
            )
        }
    }

    // Model management actions (Étape 2)
    fun loadInstalledModel(model: InstalledModel) {
        viewModelScope.launch {
            prefs.setActiveModelFileName(model.fileName)
            val label = LocalModelCatalog.models.find { it.fileName == model.fileName }?.displayName
                ?: model.fileName.removeSuffix(".litertlm")
            val result = llmEngine.loadModel(java.io.File(model.absolutePath), label)
            _feedbackMessage.value = if (result.isSuccess) {
                "Modèle $label prêt en mémoire."
            } else {
                result.exceptionOrNull()?.localizedMessage ?: "Échec du chargement du modèle."
            }
        }
    }

    fun unloadModel() {
        llmEngine.unload()
        _feedbackMessage.value = "Modèle local déchargé de la mémoire."
    }

    fun deleteInstalledModel(model: InstalledModel) {
        viewModelScope.launch {
            if ((llmState.value as? LlmEngineState.Ready)?.fileName == model.fileName) {
                llmEngine.unload()
            }
            if (settings.value.activeModelFileName == model.fileName) {
                prefs.setActiveModelFileName(null)
            }
            modelManager.deleteInstalledModel(model.fileName)
            _feedbackMessage.value = "Modèle « ${model.fileName} » supprimé."
        }
    }

    fun importModelUri(uri: Uri) {
        viewModelScope.launch {
            val result = modelManager.importModelFromUri(uri)
            if (result.isSuccess) {
                val installed = result.getOrThrow()
                prefs.setActiveModelFileName(installed.fileName)
                _feedbackMessage.value = "Modèle « ${installed.fileName} » importé. Appuie sur Charger pour l’activer."
            } else {
                _feedbackMessage.value = result.exceptionOrNull()?.localizedMessage ?: "Impossible d’importer ce fichier."
            }
        }
    }

    fun startCatalogDownload(spec: LocalModelSpec, hfToken: String?) {
        val job = viewModelScope.launch {
            val result = modelManager.downloadModel(spec.id, spec.fileName, spec.downloadUrl, hfToken)
            if (result.isSuccess) {
                prefs.setActiveModelFileName(spec.fileName)
                _feedbackMessage.value = "${spec.displayName} téléchargé et prêt à charger."
            }
        }
        modelManager.registerJob(spec.id, job)
    }

    fun downloadCustomModelUrl(fileName: String, url: String, hfToken: String?) {
        val id = fileName
        val job = viewModelScope.launch {
            val result = modelManager.downloadModel(id, fileName, url, hfToken)
            if (result.isSuccess) {
                prefs.setActiveModelFileName(fileName)
                _feedbackMessage.value = "Modèle $fileName téléchargé."
            }
        }
        modelManager.registerJob(id, job)
    }

    fun pauseModelDownload(modelId: String) {
        modelManager.pauseDownload(modelId)
    }

    fun cancelModelDownload(modelId: String, fileName: String) {
        modelManager.cancelAndDeletePartial(modelId, fileName)
    }

    fun confirmPendingAction() {
        if (_pendingAction.value == null) return
        submitUserMessage("oui")
    }

    fun cancelPendingAction() {
        if (_pendingAction.value == null) return
        submitUserMessage("non")
    }

    fun confirmSaveProposal() {
        val prop = _saveProposal.value ?: return
        viewModelScope.launch {
            saveProposalAsNote(prop, settings.value.journalEnabled, userText = null)
        }
    }

    fun rejectSaveProposal() {
        if (_saveProposal.value == null) return
        _saveProposal.value = null
        viewModelScope.launch {
            val isAr = settings.value.appLanguage.startsWith("ar")
            val msg = if (isAr) "حسناً، لن أحفظها." else "D’accord, je ne le garde pas."
            recordMemoReply(msg, "Local", null, false, settings.value.journalEnabled)
            speakReply(msg)
        }
    }

    fun refreshMemoryAudit() {
        viewModelScope.launch {
            _auditReport.value = MemoryAnalyzer.audit(repo.getAllNotesSync())
        }
    }

    fun applySuggestedCategory(note: MemoNoteEntity, newCategory: String) {
        viewModelScope.launch {
            val colorKey = DefaultCategories.colorKeyFor(newCategory)
            repo.saveNote(note.copy(category = newCategory, colorKey = colorKey))
            val isAr = settings.value.appLanguage.startsWith("ar")
            _feedbackMessage.value = if (isAr) {
                "تم نقل « ${note.title} » إلى $newCategory."
            } else {
                "« ${note.title} » déplacée dans $newCategory."
            }
            _auditReport.value = MemoryAnalyzer.audit(repo.getAllNotesSync())
        }
    }

    fun askAiMemorySummary() {
        val isAr = settings.value.appLanguage.startsWith("ar")
        submitUserMessage(
            if (isAr) {
                "أعطني ملخصاً قصيراً لملاحظاتي ونبّهني إذا كانت هناك أولويات أو تناقضات."
            } else {
                "Fais-moi une synthèse courte de mes fiches et signale s’il y a des priorités ou des contradictions."
            }
        )
    }

    private suspend fun saveProposalAsNote(
        proposal: SaveProposal,
        journalEnabled: Boolean,
        userText: String?,
    ) {
        _saveProposal.value = null
        val isAr = settings.value.appLanguage.startsWith("ar")
        val colorKey = DefaultCategories.colorKeyFor(proposal.category)
        val noteId = repo.saveNote(
            MemoNoteEntity(
                title = proposal.title,
                content = proposal.content,
                category = proposal.category,
                tags = proposal.tags,
                reminderAt = proposal.reminderAt,
                colorKey = colorKey,
            )
        )
        proposal.reminderAt?.let { trig ->
            if (trig > System.currentTimeMillis()) {
                ReminderScheduler.scheduleReminder(app, noteId, proposal.title, proposal.content, trig)
            }
        }
        val msg = if (isAr) {
            val remSuffix = proposal.formattedReminderFr?.let { " (تذكير $it)" }.orEmpty()
            "تم الحفظ في ${proposal.category} : « ${proposal.title} »$remSuffix."
        } else {
            val remSuffix = proposal.formattedReminderFr?.let { " (rappel $it)" }.orEmpty()
            "C’est gardé dans ${proposal.category} : « ${proposal.title} »$remSuffix."
        }
        if (journalEnabled && !userText.isNullOrBlank()) {
            appendUserJournal(userText, source = "Local", linkedNoteId = noteId)
        }
        recordMemoReply(msg, "Local", noteId, false, journalEnabled)
        speakReply(msg)
    }

    private fun isAuditVoiceCommand(norm: String): Boolean =
        Regex("""\b(doublons?|contradictions?|analyse mes fiches|propose un classement|organise mes fiches|range mes fiches)\b""").containsMatchIn(norm) ||
            Regex("""(التكرارات|ملاحظات مكرره|التناقضات|حلل ملاحظاتي|نظم ملاحظاتي|رتب ملاحظاتي|تدقيق الملاحظات)""")
                .containsMatchIn(norm.replace('ة', 'ه').replace('ى', 'ي'))

    private fun buildAuditVoiceReply(report: MemoryAuditReport, isArabic: Boolean = false): String {
        if (isArabic) {
            val parts = mutableListOf<String>()
            if (report.duplicates.isEmpty() && report.reclassifications.isEmpty() && report.contradictions.isEmpty()) {
                return "كل ملاحظاتك منظمة ومرتبة بشكل جيد، دون أي تكرار أو تناقض."
            }
            if (report.duplicates.isNotEmpty()) {
                parts.add("رصدت ${report.duplicates.size} تكرارات محتملة.")
            }
            if (report.reclassifications.isNotEmpty()) {
                parts.add("يمكن إعادة تصنيف ${report.reclassifications.size} ملاحظات من متنوع.")
            }
            if (report.contradictions.isNotEmpty()) {
                parts.add("هناك ${report.contradictions.size} تناقضات محتملة للمراجعة.")
            }
            parts.add("افتح الملاحظات ثم تحليل الذاكرة لاعتماد كل تغيير.")
            return parts.joinToString(" ")
        }
        val parts = mutableListOf(report.summaryFr)
        if (report.duplicates.isNotEmpty()) {
            parts.add("J’ai repéré ${report.duplicates.size} doublon(s) possible(s).")
        }
        if (report.reclassifications.isNotEmpty()) {
            parts.add("${report.reclassifications.size} fiche(s) dans Divers pourraient être reclassées.")
        }
        if (report.contradictions.isNotEmpty()) {
            parts.add("${report.contradictions.size} contradiction(s) potentielle(s) à vérifier.")
        }
        parts.add("Ouvre Fiches > Analyse mémoire pour valider chaque changement.")
        return parts.joinToString(" ")
    }

    fun saveNote(
        id: Long,
        title: String,
        content: String,
        category: String,
        tags: String,
        colorKey: String,
        isPinned: Boolean,
        isPrivate: Boolean,
        reminderAt: Long?,
        recurrenceRule: String = "NONE",
    ) {
        viewModelScope.launch {
            val cleanTitle = title.trim().ifEmpty {
                content.trim().lineSequence().firstOrNull()?.take(42)?.ifBlank { "Sans titre" } ?: "Sans titre"
            }
            val existing = if (id != 0L) repo.getNoteById(id) else null
            val effectiveRecurrence = if (reminderAt != null) recurrenceRule else "NONE"
            val note = MemoNoteEntity(
                id = id,
                title = cleanTitle,
                content = content.trim(),
                category = category.trim().ifEmpty { "Divers" },
                tags = tags.split(",").map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", "),
                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
                reminderAt = reminderAt,
                isPinned = isPinned,
                isPrivate = isPrivate,
                colorKey = colorKey,
                recurrenceRule = effectiveRecurrence,
            )
            val savedId = repo.saveNote(note)
            if (reminderAt != null && reminderAt > System.currentTimeMillis()) {
                val exact = ReminderScheduler.scheduleReminder(
                    context = app,
                    noteId = savedId,
                    title = cleanTitle,
                    content = note.content,
                    triggerAtMillis = reminderAt,
                    recurrenceRule = effectiveRecurrence,
                )
                _feedbackMessage.value = if (exact) {
                    "Fiche enregistrée avec rappel."
                } else {
                    "Fiche enregistrée (rappel approximatif : active les alarmes exactes dans Réglages)."
                }
            } else {
                ReminderScheduler.cancelReminder(app, savedId)
                _feedbackMessage.value = "Fiche enregistrée."
            }
        }
    }

    fun toggleNoteChecklistItem(note: MemoNoteEntity, lineIndex: Int) {
        viewModelScope.launch {
            val updated = ChecklistHelper.toggleItemAt(note.content, lineIndex)
            repo.saveNote(note.copy(content = updated))
        }
    }

    fun requestOpenNote(noteId: Long) {
        _pendingNoteIdToOpen.value = noteId
    }

    fun consumePendingNoteToOpen() {
        _pendingNoteIdToOpen.value = null
    }

    fun togglePinNote(note: MemoNoteEntity) {
        viewModelScope.launch {
            val nextPinned = !note.isPinned
            repo.saveNote(note.copy(isPinned = nextPinned, updatedAt = System.currentTimeMillis()))
            val isAr = settings.value.appLanguage.startsWith("ar")
            _feedbackMessage.value = if (isAr) {
                if (nextPinned) "تم تثبيت « ${note.title} »." else "تم إلغاء التثبيت."
            } else {
                if (nextPinned) "« ${note.title} » épinglée." else "Fiche désépinglée."
            }
        }
    }

    fun createTemplateAndOpen(item: QuickActionItem) {
        viewModelScope.launch {
            val isAr = settings.value.appLanguage.startsWith("ar")
            val cat = item.templateCategory.ifBlank { "Tâches" }
            val savedId = repo.saveNote(
                MemoNoteEntity(
                    title = item.templateTitle(isAr),
                    content = item.templateContent(isAr),
                    category = cat,
                    colorKey = DefaultCategories.colorKeyFor(cat),
                )
            )
            _pendingNoteIdToOpen.value = savedId
        }
    }

    fun discussNote(note: MemoNoteEntity) {
        val isAr = settings.value.appLanguage.startsWith("ar")
        val excerpt = note.content.trim().take(280)
        val prompt = if (isAr) {
            if (excerpt.isNotEmpty() && excerpt != note.title.trim()) {
                "لنتحدث عن ملاحظتي « ${note.title} » (${note.category}): $excerpt"
            } else {
                "لنتحدث عن ملاحظتي « ${note.title} » (${note.category}). ساعدني في تلخيصها أو تنظيم خطواتها."
            }
        } else {
            if (excerpt.isNotEmpty() && excerpt != note.title.trim()) {
                "Parlons de ma fiche « ${note.title} » (${note.category}) : $excerpt"
            } else {
                "Parlons de ma fiche « ${note.title} » (${note.category}). Aide-moi à l'organiser ou la développer."
            }
        }
        submitUserMessage(prompt)
    }

    fun shareText(text: String) {
        val isAr = settings.value.appLanguage.startsWith("ar")
        val (ok, msg) = DeviceActionHelper.shareText(app, text, isAr)
        if (!ok) _feedbackMessage.value = msg
    }

    fun shareNote(note: MemoNoteEntity) {
        val payload = listOf(note.title.trim(), note.content.trim())
            .filter { it.isNotEmpty() }
            .joinToString("\n\n")
        shareText(payload)
    }

    fun moveNoteToTrash(note: MemoNoteEntity) {
        viewModelScope.launch {
            ReminderScheduler.cancelReminder(app, note.id)
            repo.moveToTrash(note.id)
            _feedbackMessage.value = "« ${note.title} » déplacée dans la corbeille."
        }
    }

    fun restoreNote(note: MemoNoteEntity) {
        viewModelScope.launch {
            repo.restoreFromTrash(note.id)
            _feedbackMessage.value = "« ${note.title} » restaurée."
        }
    }

    fun deletePermanently(note: MemoNoteEntity) {
        viewModelScope.launch {
            repo.deletePermanently(note.id)
            _feedbackMessage.value = "Fiche supprimée définitivement."
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            repo.emptyTrash()
            _feedbackMessage.value = "Corbeille vidée."
        }
    }

    fun clearJournal() {
        clearConversationCache()
        viewModelScope.launch {
            repo.clearThread(currentThreadId())
            val isAr = settings.value.appLanguage.startsWith("ar")
            _feedbackMessage.value = if (isAr) "تم مسح هذه المحادثة." else "Discussion effacée."
        }
    }

    fun createNewThread() {
        clearConversationCache()
        viewModelScope.launch {
            val isAr = settings.value.appLanguage.startsWith("ar")
            val title = if (isAr) "محادثة جديدة" else "Nouvelle discussion"
            val newId = repo.createThread(title)
            prefs.setActiveThreadId(newId)
            _pendingAction.value = null
            _saveProposal.value = null
        }
    }

    fun selectThread(threadId: Long) {
        if (threadId != currentThreadId()) {
            clearConversationCache()
        }
        viewModelScope.launch {
            prefs.setActiveThreadId(threadId)
            _pendingAction.value = null
            _saveProposal.value = null
        }
    }

    fun renameThread(threadId: Long, newTitle: String) {
        viewModelScope.launch {
            repo.renameThread(threadId, newTitle)
        }
    }

    fun deleteThread(threadId: Long) {
        val deletingCurrent = currentThreadId() == threadId
        if (deletingCurrent) {
            clearConversationCache()
        }
        viewModelScope.launch {
            repo.deleteThread(threadId)
            val remaining = threads.value.filter { it.id != threadId }
            val fallbackId = remaining.firstOrNull()?.id ?: repo.ensureDefaultThread(
                if (settings.value.appLanguage.startsWith("ar")) "المحادثة الرئيسية" else "Discussion principale"
            )
            if (deletingCurrent) {
                prefs.setActiveThreadId(fallbackId)
                _pendingAction.value = null
                _saveProposal.value = null
            }
        }
    }

    fun recordMoodCheckIn(option: DailyMoodOption) {
        viewModelScope.launch {
            prefs.recordUserMood(option.key)
            val s = settings.value
            val isAr = s.appLanguage.startsWith("ar")
            val userName = s.userDisplayName.trim()
            val namePart = if (userName.isNotBlank()) if (isAr) " يا $userName" else " $userName" else ""
            val replyText = if (isAr) {
                when (option.key) {
                    "great" -> "يا له من مزاج رائع$namePart! دعنا نستثمر هذه الطاقة الجميلة اليوم."
                    "good" -> "يسعدني سماع ذلك$namePart! أنا هنا معك متى احتجتني."
                    "neutral" -> "الهدوء نعمة$namePart. خذ يومك على مهلك وأنا بجانبك."
                    "tired" -> "خُذ نفساً عميقاً$namePart ولا تقسُ على نفسك اليوم. كيف يمكنني تخفيف الأمر عنك؟"
                    else -> "أفهمك تماماً$namePart. لنجرّب تمرين تنفس بسيط أو نتحدث قليلاً لتخفيف التوتر."
                }
            } else {
                when (option.key) {
                    "great" -> "Super de te sentir au top$namePart ! Gardons cette belle énergie ensemble aujourd’hui."
                    "good" -> "Content que tu ailles bien$namePart ! Je suis là si tu veux discuter ou noter quoi que ce soit."
                    "neutral" -> "Un rythme calme et posé$namePart, c’est parfois tout ce qu’il faut. Je reste à tes côtés."
                    "tired" -> "Ménage-toi aujourd’hui$namePart. Tu veux qu’on fasse une pause ou que je trie tes priorités ?"
                    else -> "Je suis là pour toi$namePart. Dis-moi si tu veux faire un petit exercice de respiration ou en parler."
                }
            }
            val userLabel = if (isAr) "مزاجي اليوم: ${option.labelAr}" else "Mon humeur du jour : ${option.labelFr}"
            if (s.journalEnabled) {
                appendUserJournal(userLabel, "Rituel")
            }
            recordMemoReply(replyText, "Rituel", null, false, s.journalEnabled, userPrompt = userLabel)
            speakReply(replyText)
        }
    }

    fun setMinimalistLaunchMode(enabled: Boolean) {
        viewModelScope.launch { prefs.setMinimalistLaunchMode(enabled) }
    }

    fun setDailyRitualEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setDailyRitualEnabled(enabled) }
    }

    fun setRitualNotification(enabled: Boolean, hour: Int, minute: Int) {
        viewModelScope.launch {
            prefs.setRitualNotification(enabled, hour, minute)
            ReminderScheduler.scheduleDailyRitual(app, enabled, hour, minute)
            val isAr = settings.value.appLanguage.startsWith("ar")
            _feedbackMessage.value = if (enabled) {
                if (isAr) "تم تفعيل تذكير الطقس اليومي." else String.format("Rituel quotidien activé à %dh%02d.", hour, minute)
            } else {
                if (isAr) "تم إيقاف تذكير الطقس اليومي." else "Notification du rituel désactivée."
            }
        }
    }

    fun setBargeInAutoEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setBargeInAutoEnabled(enabled) }
    }

    fun setBargeInSensitivity(sensitivity: Float) {
        viewModelScope.launch { prefs.setBargeInSensitivity(sensitivity) }
    }

    fun addCategory(name: String, colorKey: String) {
        viewModelScope.launch {
            val clean = name.trim()
            if (clean.isEmpty()) return@launch
            repo.addCategory(clean, colorKey)
            _feedbackMessage.value = "Catégorie « $clean » ajoutée."
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefs.setThemeMode(mode) }
    }

    fun setThemePalette(palette: AppThemePalette) {
        viewModelScope.launch { prefs.setThemePalette(palette) }
    }

    fun setSttEngineMode(mode: SttEngineMode) {
        viewModelScope.launch {
            prefs.setSttEngineMode(mode)
            voiceManager.updateSttEngineMode(mode)
        }
    }

    fun setSttPauseMs(pauseMs: Int) {
        viewModelScope.launch { prefs.setSttPauseMs(pauseMs) }
    }

    fun setSttAutoOfflineFallback(enabled: Boolean) {
        viewModelScope.launch { prefs.setSttAutoOfflineFallback(enabled) }
    }

    fun stopDictationByButton() {
        val isAr = settings.value.appLanguage.startsWith("ar")
        submitUserMessage(if (isAr) "أوقف الإملاء" else "arrête dicter")
    }

    fun setFloatingBubbleEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setFloatingBubbleEnabled(enabled)
            val isAr = settings.value.appLanguage.startsWith("ar")
            if (enabled) {
                com.example.overlay.FloatingAssistantService.start(app)
                _feedbackMessage.value = if (isAr) {
                    "تم تشغيل الزر العائم فوق التطبيقات."
                } else {
                    "Bouton flottant activé au-dessus des autres apps."
                }
            } else {
                com.example.overlay.FloatingAssistantService.stop(app)
                _feedbackMessage.value = if (isAr) {
                    "تم إيقاف الزر العائم."
                } else {
                    "Bouton flottant désactivé."
                }
            }
        }
    }

    fun onDownloadsFolderSelected(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                app.contentResolver.takePersistableUriPermission(uri, flags)
            }
            prefs.setDownloadsFolderUri(uri.toString())
            val isAr = settings.value.appLanguage.startsWith("ar")
            _feedbackMessage.value = if (isAr) {
                "تم ربط مجلد التنزيلات للفحص بنجاح."
            } else {
                "Dossier Téléchargements lié pour le scan."
            }
        }
    }

    fun selectTtsVoice(voice: TtsVoiceItem) {
        viewModelScope.launch {
            prefs.setSelectedTtsVoiceName(voice.name)
            voiceManager.selectVoice(voice.name)
            val isAr = settings.value.appLanguage.startsWith("ar")
            _feedbackMessage.value = if (isAr) {
                "تم اختيار الصوت: ${voice.displayName}"
            } else {
                "Voix sélectionnée : ${voice.displayName}"
            }
        }
    }

    fun previewTtsVoice(voice: TtsVoiceItem) {
        viewModelScope.launch {
            prefs.setSelectedTtsVoiceName(voice.name)
            voiceManager.selectVoice(voice.name)
            val sample = if (voice.languageCode == "ar" || settings.value.appLanguage.startsWith("ar")) {
                "مرحباً، أنا ${settings.value.assistantName}. هذا نموذج من صوتي الجديد."
            } else {
                "Bonjour, je suis ${settings.value.assistantName}. Voici un extrait de cette voix."
            }
            voiceManager.speak(sample)
        }
    }

    fun warmPhraseCache() {
        voiceManager.warmPhraseCache()
        val isAr = settings.value.appLanguage.startsWith("ar")
        _feedbackMessage.value = if (isAr) {
            "جاري تجهيز العبارات الصوتية محلياً…"
        } else {
            "Pré-génération des phrases courtes en cache local…"
        }
    }

    fun setTtsPitch(pitch: Float) {
        viewModelScope.launch { prefs.setTtsPitch(pitch) }
    }

    fun setJournalEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setJournalEnabled(enabled) }
    }

    fun setSaveBehavior(behavior: SaveBehavior) {
        viewModelScope.launch { prefs.setSaveBehavior(behavior) }
    }

    fun setTtsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setTtsEnabled(enabled) }
    }

    fun setTtsSpeechRate(rate: Float) {
        viewModelScope.launch { prefs.setTtsSpeechRate(rate) }
    }

    fun setEveningSummary(enabled: Boolean, hour: Int, minute: Int) {
        viewModelScope.launch {
            prefs.setEveningSummary(enabled, hour, minute)
            ReminderScheduler.scheduleEveningSummary(app, enabled, hour, minute)
            _feedbackMessage.value = if (enabled) {
                String.format("Récapitulatif du soir activé à %dh%02d.", hour, minute)
            } else {
                "Récapitulatif du soir désactivé."
            }
        }
    }

    fun onBackupFolderSelected(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                app.contentResolver.takePersistableUriPermission(uri, flags)
            }
            prefs.setBackupFolderUri(uri.toString())
            _feedbackMessage.value = "Dossier de sauvegarde enregistré."
        }
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled && settings.value.backupFolderUri == null) {
                _feedbackMessage.value = "Choisis d’abord un dossier de sauvegarde."
                return@launch
            }
            prefs.setAutoBackup(enabled)
            DailyBackupWorker.schedule(app, enabled)
            _feedbackMessage.value = if (enabled) {
                "Sauvegarde automatique quotidienne activée."
            } else {
                "Sauvegarde automatique désactivée."
            }
        }
    }

    private val _pendingEncryptedImportUri = MutableStateFlow<Uri?>(null)
    val pendingEncryptedImportUri: StateFlow<Uri?> = _pendingEncryptedImportUri.asStateFlow()

    fun dismissPendingEncryptedImport() {
        _pendingEncryptedImportUri.value = null
    }

    fun exportNow() {
        viewModelScope.launch {
            val uriStr = settings.value.backupFolderUri
            if (uriStr == null) {
                _feedbackMessage.value = "Choisis d’abord un dossier pour exporter."
                return@launch
            }
            val result = backupManager.exportToFolder(
                folderUri = Uri.parse(uriStr),
                includeDatedSnapshot = false,
                assistantName = settings.value.assistantName,
                learnedFacts = learnedMemoryStore.facts.value,
            )
            if (result.success) {
                prefs.setLastBackupAt(System.currentTimeMillis())
            }
            _feedbackMessage.value = result.message
        }
    }

    fun exportEncryptedNow(passphrase: String) {
        viewModelScope.launch {
            val uriStr = settings.value.backupFolderUri
            if (uriStr == null) {
                _feedbackMessage.value = "Choisis d’abord un dossier pour exporter."
                return@launch
            }
            val result = backupManager.exportEncryptedToFolder(
                folderUri = Uri.parse(uriStr),
                passphrase = passphrase,
                assistantName = settings.value.assistantName,
                learnedFacts = learnedMemoryStore.facts.value,
            )
            if (result.success) {
                prefs.setLastBackupAt(System.currentTimeMillis())
            }
            _feedbackMessage.value = result.message
        }
    }

    fun importBackupFile(uri: Uri, passphrase: String? = null) {
        viewModelScope.launch {
            val result = backupManager.importFromFile(
                fileUri = uri,
                passphrase = passphrase,
                onRestoreLearnedFact = { fact, category -> learnedMemoryStore.addFact(fact, category) },
            )
            if (result.needsPassphrase) {
                _pendingEncryptedImportUri.value = uri
                _feedbackMessage.value = result.message
                return@launch
            }
            if (result.success) {
                _pendingEncryptedImportUri.value = null
            }
            if (result.success && result.notesImported > 0) {
                val now = System.currentTimeMillis()
                val ctx = getApplication<Application>()
                ReminderScheduler.ensureNotificationChannel(ctx, settings.value.assistantName)
                val notes = repo.getAllNotesSync().filter { !it.isDeleted && it.reminderAt != null }
                for (note in notes) {
                    val trigger = note.reminderAt ?: continue
                    val target = when {
                        trigger > now -> trigger
                        note.recurrenceRule == "DAILY" || note.recurrenceRule == "WEEKLY" -> {
                            val next = ReminderScheduler.nextRecurrenceMillis(trigger, note.recurrenceRule) ?: continue
                            repo.saveNote(note.copy(reminderAt = next))
                            next
                        }
                        else -> continue
                    }
                    ReminderScheduler.scheduleReminder(
                        context = ctx,
                        noteId = note.id,
                        title = note.title,
                        content = note.content,
                        triggerAtMillis = target,
                        recurrenceRule = note.recurrenceRule,
                    )
                }
            }
            _feedbackMessage.value = result.message
        }
    }

    // Online settings & provider CRUD (Lot 7)
    fun setOnlineModeEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setOnlineModeEnabled(enabled) }
    }

    fun setAiRoutingMode(mode: AiRoutingMode) {
        viewModelScope.launch {
            prefs.setAiRoutingMode(mode)
            val isAr = settings.value.appLanguage.lowercase().startsWith("ar")
            _feedbackMessage.value = if (isAr) {
                "وضع الذكاء: ${mode.labelAr}"
            } else {
                "Mode IA : ${mode.labelFr}"
            }
        }
    }

    fun setCloudPrivacy(sendNotes: Boolean, sendMemory: Boolean, sendHistory: Boolean) {
        viewModelScope.launch { prefs.setCloudPrivacy(sendNotes, sendMemory, sendHistory) }
    }

    fun setOnlineTtsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setOnlineTtsEnabled(enabled) }
    }

    fun setOnlineSttEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setOnlineSttEnabled(enabled) }
    }

    private suspend fun executeValidatedAction(
        act: ValidatedLlmAction,
        fallbackNoteId: Long?,
        isAr: Boolean,
    ): Long? {
        return when (act) {
            is ValidatedLlmAction.CreateNote -> {
                repo.saveNote(
                    MemoNoteEntity(
                        title = act.title,
                        content = act.content,
                        category = act.category,
                        colorKey = DefaultCategories.colorKeyFor(act.category),
                    )
                )
            }
            is ValidatedLlmAction.CreateTimer -> {
                DeviceActionHelper.setTimer(app, act.seconds, act.label, isAr)
                fallbackNoteId
            }
            is ValidatedLlmAction.CreateAlarm -> {
                DeviceActionHelper.setAlarm(app, act.hour, act.minute, act.label, isAr)
                fallbackNoteId
            }
            is ValidatedLlmAction.SuggestReminder -> {
                _pendingAction.value = PendingAction.ConfirmReminder(
                    title = act.title,
                    content = act.content,
                    category = act.category,
                    reminderAt = act.epochMillis,
                    formattedDateFr = act.formattedDate,
                )
                fallbackNoteId
            }
        }
    }

    private fun formatToolCallConfirmation(act: ValidatedLlmAction?, isAr: Boolean): String = when (act) {
        is ValidatedLlmAction.CreateNote -> if (isAr) "تم حفظ الملاحظة « ${act.title} »." else "C’est noté dans « ${act.title} »."
        is ValidatedLlmAction.CreateTimer -> if (isAr) "تم ضبط المؤقت." else "Minuteur lancé."
        is ValidatedLlmAction.CreateAlarm -> if (isAr) "تم ضبط المنبه." else "Alarme réglée."
        is ValidatedLlmAction.SuggestReminder -> if (isAr) {
            "هل تريد تأكيد التذكير « ${act.title} » في ${act.formattedDate}؟"
        } else {
            "Veux-tu confirmer le rappel « ${act.title} » pour ${act.formattedDate} ?"
        }
        null -> if (isAr) "تم التنفيذ." else "C’est fait."
    }

    fun upsertOnlineProvider(config: OnlineProviderConfig) {
        viewModelScope.launch {
            providerStore.upsert(config)
            _feedbackMessage.value = "Fournisseur « ${config.name} » enregistré (clé chiffrée)."
        }
    }

    fun deleteOnlineProvider(id: String) {
        viewModelScope.launch {
            providerStore.delete(id)
            _feedbackMessage.value = "Fournisseur supprimé."
        }
    }

    fun toggleOnlineProviderEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch { providerStore.toggleEnabled(id, enabled) }
    }

    fun moveOnlineProviderUp(id: String) {
        viewModelScope.launch { providerStore.moveUp(id) }
    }

    fun moveOnlineProviderDown(id: String) {
        viewModelScope.launch { providerStore.moveDown(id) }
    }

    private suspend fun speakWithOptionalOnlineFallback(text: String, currentSettings: MemoSettings) {
        if (!currentSettings.ttsEnabled) {
            if (_isInteractiveVoiceOpen.value && !_isLivePaused.value && !isHandsFreeListeningSuspendedByUser) {
                scheduleLiveResume(delayMs = 900L)
            }
            return
        }
        val cloudActive = currentSettings.aiRoutingMode != AiRoutingMode.LOCAL || currentSettings.onlineModeEnabled
        if (cloudActive && currentSettings.onlineTtsEnabled && NetworkUtils.isNetworkAvailable(app)) {
            val outFile = File(app.cacheDir, "tts_online_${System.currentTimeMillis()}.mp3")
            val res = OnlineAiClient.synthesizeSpeechToFile(onlineProviders.value, text, outFile)
            if (res.isSuccess) {
                onlineAudio.playAudioFile(outFile) {
                    runCatching { outFile.delete() }
                    voiceManager.onSpeakingFinished?.invoke()
                }
                return
            } else {
                runCatching { outFile.delete() }
            }
        }
        speakReply(text)
    }

    // Vosk, Hands-free, Semantic Search (Étape 5)
    fun setPreferVosk(enabled: Boolean) {
        viewModelScope.launch { prefs.setPreferVosk(enabled) }
    }

    fun setHandsFreeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setHandsFreeEnabled(enabled)
            isHandsFreeListeningSuspendedByUser = false
            if (enabled) {
                _feedbackMessage.value = "Mode mains libres activé tant que l’app est à l’écran."
                if (!voiceState.value.isSpeaking && !_isGenerating.value) {
                    startVoiceInput()
                }
            } else {
                stopVoiceInput()
                _feedbackMessage.value = "Mode mains libres désactivé."
            }
        }
    }

    fun setSemanticSearchEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setSemanticSearchEnabled(enabled) }
    }

    fun downloadVoskModel() {
        viewModelScope.launch {
            val isAr = settings.value.appLanguage.startsWith("ar")
            val res = voskManager.downloadModel()
            _feedbackMessage.value = if (res.isSuccess) {
                if (isAr) "نموذج Vosk العربي جاهز دون إنترنت." else "Modèle Vosk français prêt hors ligne."
            } else {
                res.exceptionOrNull()?.localizedMessage ?: (if (isAr) "فشل تحميل Vosk." else "Échec du téléchargement Vosk.")
            }
        }
    }

    fun importVoskZip(uri: Uri) {
        viewModelScope.launch {
            val isAr = settings.value.appLanguage.startsWith("ar")
            val res = voskManager.importModelZip(uri)
            _feedbackMessage.value = if (res.isSuccess) {
                if (isAr) "تم استيراد نموذج Vosk العربي." else "Modèle Vosk français importé."
            } else {
                res.exceptionOrNull()?.localizedMessage ?: (if (isAr) "أرشيف Vosk غير صالح." else "Archive Vosk invalide.")
            }
        }
    }

    fun deleteVoskModel() {
        val isAr = settings.value.appLanguage.startsWith("ar")
        voskManager.deleteModel()
        viewModelScope.launch { prefs.setPreferVosk(false) }
        _feedbackMessage.value = if (isAr) "تم حذف نموذج Vosk." else "Modèle Vosk supprimé."
    }

    // Personalization, Psychology & Adaptive Learning
    fun setAssistantName(name: String) {
        val clean = name.trim().ifBlank { "Mémo" }
        viewModelScope.launch {
            prefs.setAssistantName(clean)
            ReminderScheduler.ensureNotificationChannel(app, clean)
        }
    }

    fun setUserDisplayName(name: String) {
        viewModelScope.launch { prefs.setUserDisplayName(name) }
    }

    fun setCompanionMood(mood: CompanionMood) {
        viewModelScope.launch {
            prefs.setCompanionMood(mood)
            val isAr = settings.value.appLanguage.startsWith("ar")
            _feedbackMessage.value = if (isAr) {
                "المزاج الآن: ${mood.labelAr}"
            } else {
                "Humeur changée : ${mood.labelFr}"
            }
        }
    }

    fun setPersonalityStyle(style: String) {
        viewModelScope.launch { prefs.setPersonalityStyle(style) }
    }

    fun setPsychologyTone(tone: String) {
        viewModelScope.launch { prefs.setPsychologyTone(tone) }
    }

    fun setCustomPersonalityInstructions(instructions: String) {
        viewModelScope.launch { prefs.setCustomPersonalityInstructions(instructions) }
    }

    fun applySoulProfile(profile: CompanionProfile) {
        viewModelScope.launch {
            val isAr = settings.value.appLanguage.startsWith("ar")
            prefs.setSoulProfile(profile.name)
            prefs.setPersonalityStyle(if (isAr) profile.personalityStyleAr else profile.personalityStyleFr)
            prefs.setPsychologyTone(if (isAr) profile.psychologyToneAr else profile.psychologyToneFr)
            prefs.setUseTutoiement(profile.useTutoiement)
            prefs.setHumorLevel(profile.humorLevel)
            prefs.setReplyLength(profile.replyLength)
            prefs.setFastAnswerMode(profile.fastAnswerMode)
            _feedbackMessage.value = if (isAr) {
                "تم تطبيق ملف: ${profile.labelAr}"
            } else {
                "Profil appliqué : ${profile.labelFr}"
            }
        }
    }

    fun setUseTutoiement(enabled: Boolean) {
        viewModelScope.launch { prefs.setUseTutoiement(enabled) }
    }

    fun setHumorLevel(level: Int) {
        viewModelScope.launch { prefs.setHumorLevel(level) }
    }

    fun setReplyLength(level: Int) {
        viewModelScope.launch { prefs.setReplyLength(level) }
    }

    fun selectLiveTtsVoice(voice: TtsVoiceItem?) {
        viewModelScope.launch {
            prefs.setLiveTtsVoiceName(voice?.name)
            val isAr = settings.value.appLanguage.startsWith("ar")
            _feedbackMessage.value = if (voice == null) {
                if (isAr) "تمت إعادة صوت الوضع المباشر للتلقائي." else "Voix du Mode Live réinitialisée."
            } else {
                if (isAr) "صوت الوضع المباشر: ${voice.displayName}" else "Voix Mode Live : ${voice.displayName}"
            }
        }
    }

    fun setProactivityLevel(level: com.example.domain.ProactivityLevel) {
        viewModelScope.launch {
            prefs.setProactivityLevel(level.name)
            val isAr = settings.value.appLanguage.startsWith("ar")
            _feedbackMessage.value = if (isAr) {
                "مستوى المبادرة: ${level.labelAr} (${level.maxPerDay}/يوم)"
            } else {
                "Initiatives : ${level.labelFr} (${level.maxPerDay}/jour max)"
            }
        }
    }

    fun setQuietHours(enabled: Boolean, startHour: Int, endHour: Int) {
        viewModelScope.launch {
            prefs.setQuietHours(enabled, startHour, endHour)
        }
    }

    fun setProactiveMutedUntilTomorrow(mute: Boolean) {
        viewModelScope.launch {
            val s = settings.value
            val isAr = s.appLanguage.startsWith("ar")
            if (mute) {
                val untilMs = com.example.domain.ProactivePolicy.muteUntilNextMorning(wakeHour = s.quietEndHour)
                prefs.setProactiveMutedUntil(untilMs)
                _feedbackMessage.value = if (isAr) {
                    "تم إيقاف المبادرات حتى صباح الغد."
                } else {
                    "Initiatives en silence jusqu’à demain matin."
                }
            } else {
                prefs.setProactiveMutedUntil(0L)
                _feedbackMessage.value = if (isAr) {
                    "تمت إعادة تفعيل المبادرات."
                } else {
                    "Initiatives réactivées."
                }
            }
        }
    }

    private fun refreshPreparedMorningBrief() {
        viewModelScope.launch {
            val s = settings.value
            val isAr = s.appLanguage.startsWith("ar")
            val allNotes = repo.getAllNotesSync()
            val brief = com.example.domain.ProactivePolicy.buildMorningBrief(
                notes = allNotes,
                userName = s.userDisplayName.ifBlank { learnedMemoryStore.findUserName().orEmpty() },
                isArabic = isAr,
            )
            prefs.setPreparedBriefText(brief)
        }
    }

    fun setFastAnswerMode(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setFastAnswerMode(enabled)
            val isAr = settings.value.appLanguage.startsWith("ar")
            _feedbackMessage.value = if (isAr) {
                if (enabled) "تم تفعيل وضع الإجابات السريعة." else "تم تفعيل الوضع العادي."
            } else {
                if (enabled) "Mode ultra-rapide activé (1 à 2 phrases max)." else "Mode standard activé."
            }
        }
    }

    fun setAppLanguage(lang: String) {
        val clean = if (lang.lowercase().startsWith("ar")) "ar" else "fr"
        viewModelScope.launch {
            prefs.setAppLanguage(clean)
            voiceManager.setLanguage(clean)
            voskManager.setLanguage(clean)
            _feedbackMessage.value = if (clean == "ar") {
                "تم تغيير اللغة إلى العربية."
            } else {
                "Langue changée en français."
            }
        }
    }

    fun addLearnedFact(fact: String, category: String = "Préférences") {
        viewModelScope.launch {
            val ok = learnedMemoryStore.addFact(fact, category)
            _feedbackMessage.value = if (ok) "Retenu : « $fact »" else "Ce fait est déjà connu."
        }
    }

    fun removeLearnedFact(id: String) {
        viewModelScope.launch {
            learnedMemoryStore.removeFact(id)
            _feedbackMessage.value = "Fait retiré de la mémoire."
        }
    }

    fun updateLearnedFact(id: String, fact: String, category: String) {
        viewModelScope.launch {
            val ok = learnedMemoryStore.updateFact(id, fact, category)
            _feedbackMessage.value = if (ok) "Souvenir corrigé." else "Impossible de modifier ce souvenir."
        }
    }

    fun clearLearnedFacts() {
        viewModelScope.launch {
            learnedMemoryStore.clearAll()
            _feedbackMessage.value = "Mémoire apprise réinitialisée."
        }
    }

    override fun onCleared() {
        super.onCleared()
        liveRestartJob?.cancel()
        generationJob?.cancel()
        onlineAudio.release()
        voskManager.release()
        voiceManager.release()
    }

    companion object {
        fun factory(application: Application): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return MemoViewModel(application) as T
                }
            }
    }
}
