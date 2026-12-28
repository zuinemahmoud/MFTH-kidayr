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
import com.example.data.AppThemePalette
import com.example.data.CustomCategoryEntity
import com.example.data.DefaultCategories
import com.example.data.JournalEntryEntity
import com.example.data.MemoNoteEntity
import com.example.data.MemoSettings
import com.example.data.SaveBehavior
import com.example.data.SttEngineMode
import com.example.data.ThemeMode
import com.example.domain.AppDiagnostics
import com.example.domain.DiagLevel
import com.example.domain.FrenchDateParser
import com.example.domain.DeviceActionHelper
import com.example.domain.LearnedFact
import com.example.domain.LearnedFactDetector
import com.example.domain.LearnedMemoryStore
import com.example.domain.MemoryAnalyzer
import com.example.domain.MemoryAuditReport
import com.example.domain.PendingAction
import com.example.domain.ProposalReplyResult
import com.example.domain.SaveProposal
import com.example.domain.SemanticSearchEngine
import com.example.domain.SmartSaveDetector
import com.example.llm.DownloadState
import com.example.llm.InstalledModel
import com.example.llm.LlmEngineState
import com.example.llm.LocalModelCatalog
import com.example.llm.LocalModelSpec
import com.example.llm.RamAdvice
import com.example.online.OnlineAiClient
import com.example.online.OnlineProviderConfig
import com.example.reminders.ReminderScheduler
import com.example.voice.OfflinePackStatus
import com.example.voice.SentenceStreamBuffer
import com.example.voice.TtsVoiceItem
import com.example.voice.VoiceManager
import com.example.voice.VoiceUiState
import com.example.voice.VoskManager
import com.example.voice.VoskUiState
import kotlinx.coroutines.delay
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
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
        submitUserMessage(transcript)
    }

    val voskManager = VoskManager(application) { transcript ->
        submitUserMessage(transcript)
    }

    val voskState: StateFlow<VoskUiState> = voskManager.uiState
    private var isAppInForeground: Boolean = true
    private var isHandsFreeListeningSuspendedByUser: Boolean = false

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

    val journalEntries: StateFlow<List<JournalEntryEntity>> = repo.journalEntries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val categories: StateFlow<List<CustomCategoryEntity>> = repo.categories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DefaultCategories.items)

    val trashedNotes: StateFlow<List<MemoNoteEntity>> = repo.trashedNotes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val upcomingReminders: StateFlow<List<MemoNoteEntity>> = repo.upcomingReminders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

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

    private val _isInteractiveVoiceOpen = MutableStateFlow(false)
    val isInteractiveVoiceOpen: StateFlow<Boolean> = _isInteractiveVoiceOpen.asStateFlow()

    val filteredNotes: StateFlow<List<MemoNoteEntity>> = combine(
        _searchQuery,
        _selectedCategory,
        settings.map { it.semanticSearchEnabled },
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
        voiceManager.onSpeakingFinished = {
            val shouldContinue = isAppInForeground &&
                (settings.value.handsFreeEnabled || _isInteractiveVoiceOpen.value) &&
                !isHandsFreeListeningSuspendedByUser &&
                !_isGenerating.value
            if (shouldContinue) {
                viewModelScope.launch {
                    delay(240L)
                    if (isAppInForeground &&
                        (settings.value.handsFreeEnabled || _isInteractiveVoiceOpen.value) &&
                        !isHandsFreeListeningSuspendedByUser &&
                        !voiceState.value.isSpeaking &&
                        !_isGenerating.value
                    ) {
                        startVoiceInput()
                    }
                }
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

    fun startVoiceInput() {
        isHandsFreeListeningSuspendedByUser = false
        stopGeneration()
        voiceManager.stopSpeaking()
        onlineAudio.stopPlayback()
        val s = settings.value

        // 1. Optional online STT if explicitly enabled
        val hasSttProvider = s.onlineModeEnabled && s.onlineSttEnabled &&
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
                if (!ok) {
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
        if (_isRecordingOnlineStt.value) {
            _isRecordingOnlineStt.value = false
            val recorded = onlineAudio.stopRecording()
            if (recorded == null) {
                voiceManager.startListening()
                return
            }
            viewModelScope.launch {
                val lang = settings.value.appLanguage
                val res = OnlineAiClient.transcribeAudio(onlineProviders.value, recorded, lang)
                if (res.isSuccess) {
                    submitUserMessage(res.getOrThrow().first)
                } else {
                    _feedbackMessage.value = if (lang == "ar") {
                        "التحويل الصوتي عبر الإنترنت غير متاح — العودة للإملاء المحلي."
                    } else {
                        "STT en ligne indisponible — retour à la dictée locale."
                    }
                    voiceManager.startListening()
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
        if (!inForeground) {
            // Stop mic whenever app leaves the screen ("tant que l'app est à l'écran")
            if (voskState.value.isListening) voskManager.stopListening()
            if (voiceState.value.isListening) voiceManager.stopListening()
            if (_isRecordingOnlineStt.value) {
                _isRecordingOnlineStt.value = false
                onlineAudio.stopRecording()
            }
        }
    }

    fun interruptAndListen() {
        stopGeneration()
        onlineAudio.stopPlayback()
        startVoiceInput()
    }

    fun stopGeneration() {
        generationJob?.cancel()
        generationJob = null
        _isGenerating.value = false
        val partial = _streamingReply.value
        _streamingReply.value = null
        voiceManager.stopSpeaking()
        onlineAudio.stopPlayback()
        if (!partial.isNullOrBlank() && settings.value.journalEnabled) {
            viewModelScope.launch {
                repo.addJournalEntry(
                    speaker = "MEMO",
                    text = "$partial [interrompu]",
                    source = "Local (${llmEngine.activeDisplayName ?: "modèle"})",
                )
            }
        }
    }

    fun setInteractiveVoiceOpen(open: Boolean) {
        _isInteractiveVoiceOpen.value = open
        if (!open) {
            isHandsFreeListeningSuspendedByUser = true
        } else {
            isHandsFreeListeningSuspendedByUser = false
        }
    }

    fun showFeedback(message: String) {
        _feedbackMessage.value = message
    }

    fun saveMessageAsQuickNote(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val title = clean.lineSequence().firstOrNull()?.take(48)?.ifBlank { "Mémo" } ?: "Mémo"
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
        lastTurnStartMs = System.currentTimeMillis()
        // Interrupt any ongoing reply before handling the new input.
        if (_isGenerating.value) stopGeneration()
        voiceManager.stopSpeaking()

        generationJob = viewModelScope.launch {
            val currentSettings = settings.value
            val currentPending = _pendingAction.value
            val currentProposal = _saveProposal.value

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
                            repo.addJournalEntry(speaker = "USER", text = text, source = "Local")
                        }
                        val msg = "D’accord, je ne le garde pas."
                        recordMemoReply(msg, "Local", null, false, currentSettings.journalEnabled)
                        voiceManager.speak(msg)
                        return@launch
                    }
                    is ProposalReplyResult.Corrected -> {
                        val autoConfirmed = FrenchDateParser.normalize(text).let {
                            it.startsWith("oui") || it.startsWith("ok")
                        }
                        if (currentSettings.journalEnabled) {
                            repo.addJournalEntry(speaker = "USER", text = text, source = "Local")
                        }
                        if (autoConfirmed) {
                            saveProposalAsNote(interpreted.updated, currentSettings.journalEnabled, userText = null)
                        } else {
                            _saveProposal.value = interpreted.updated
                            recordMemoReply(interpreted.feedbackFr, "Local", null, false, currentSettings.journalEnabled)
                            voiceManager.speak(interpreted.feedbackFr)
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
                val replyText = buildAuditVoiceReply(report)
                if (currentSettings.journalEnabled) {
                    repo.addJournalEntry(speaker = "USER", text = text, source = "Local")
                }
                recordMemoReply(replyText, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                voiceManager.speak(replyText)
                return@launch
            }

            val isAr = currentSettings.appLanguage.lowercase().startsWith("ar")
            val reply = engine.handleInput(text, currentPending, currentSettings.assistantName, currentSettings.appLanguage)

            // 2b. Auto-detect personal preferences & facts for adaptive memory over time
            LearnedFactDetector.detect(text)?.let { (fact, category) ->
                learnedMemoryStore.addFact(fact, category)
            }

            // 2c. Fast device actions: Open application
            if (reply.appToLaunch != null) {
                val (_, launchFeedback) = DeviceActionHelper.openAppByName(app, reply.appToLaunch, isAr)
                if (currentSettings.journalEnabled) {
                    repo.addJournalEntry(speaker = "USER", text = text, source = "Local")
                }
                recordMemoReply(launchFeedback, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                voiceManager.speak(launchFeedback)
                return@launch
            }

            // 2d. Fast device actions: Web search
            if (reply.webSearchQuery != null) {
                val (_, searchFeedback) = DeviceActionHelper.performWebSearch(app, reply.webSearchQuery, isAr)
                if (currentSettings.journalEnabled) {
                    repo.addJournalEntry(speaker = "USER", text = text, source = "Local")
                }
                recordMemoReply(searchFeedback, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                voiceManager.speak(searchFeedback)
                return@launch
            }

            // 2e. Continuation handling ("continue", "أكمل", etc.)
            val effectivePrompt = if (reply.isContinuation) {
                val lastReply = shortConversationCache.lastOrNull()?.second
                    ?: repo.getAllJournalSync().lastOrNull { it.speaker == "MEMO" }?.text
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
                val reminderPart = smartProposal.formattedReminderFr?.let { " avec rappel $it" }.orEmpty()
                val askText = "Tu veux que je le garde ? Je propose le titre « ${smartProposal.title} » dans ${smartProposal.category}$reminderPart. Réponds oui, non, ou indique une correction."
                if (currentSettings.journalEnabled) {
                    repo.addJournalEntry(speaker = "USER", text = text, source = "Local")
                }
                recordMemoReply(askText, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                voiceManager.speak(askText)
                return@launch
            }

            // 4. Online cascade (ONLY if explicitly enabled, never leaks private notes or private journal exchanges!)
            val activeOnlineProviders = onlineProviders.value.filter { it.enabled && it.apiKey.isNotBlank() && it.modelName.isNotBlank() }
            if (!reply.handledByRule && currentSettings.onlineModeEnabled && activeOnlineProviders.isNotEmpty()) {
                val allNotes = repo.getAllNotesSync()
                val directMatches = MemoryAnalyzer.selectRelevantNotes(allNotes, effectivePrompt, limit = 6)
                val touchesPrivate = directMatches.any { it.isPrivate }
                if (touchesPrivate) {
                    _feedbackMessage.value = "Fiche privée détectée : aucune donnée envoyée en ligne."
                } else {
                    if (currentSettings.journalEnabled) {
                        repo.addJournalEntry(speaker = "USER", text = text, source = "Local")
                    }
                    val safeNotes = allNotes.filter { !it.isPrivate }
                    val safeSummary = MemoryAnalyzer.buildCompactMemoryContext(safeNotes)
                    val safeRelevant = MemoryAnalyzer.selectRelevantNotes(safeNotes, effectivePrompt, limit = 6)
                    val safeJournal = repo.getAllJournalSync().filter { !it.isPrivate }.takeLast(4)

                    val memoryBlock = if (safeRelevant.isEmpty()) {
                        "Aucune fiche publique correspondante."
                    } else {
                        safeRelevant.joinToString("\n") { n ->
                            "- [${FrenchDateParser.formatDayMonth(n.createdAt)}] (${n.category}) ${n.title} : ${n.content}"
                        }
                    }
                    val recentBlock = safeJournal.joinToString("\n") { t ->
                        val who = if (t.speaker == "USER") "Utilisateur" else currentSettings.assistantName
                        "$who : ${t.text.take(240)}"
                    }
                    val learnedSummary = learnedMemoryStore.buildSummaryPrompt()
                    val systemInstruction = buildSystemInstruction(currentSettings)
                    val prompt = """
                        Résumé fiches : $safeSummary

                        Mémoire apprise sur l'utilisateur :
                        $learnedSummary

                        Fiches pertinentes :
                        $memoryBlock

                        Derniers échanges :
                        $recentBlock

                        Message : $effectivePrompt
                    """.trimIndent()

                    _isGenerating.value = true
                    _streamingReply.value = "Interrogation en ligne…"
                    val cascade = OnlineAiClient.chatWithCascade(activeOnlineProviders, systemInstruction, prompt)
                    _isGenerating.value = false
                    _streamingReply.value = null

                    if (cascade.success != null) {
                        val src = "En ligne : ${cascade.success.providerName}"
                        recordMemoReply(cascade.success.text, src, safeRelevant.firstOrNull()?.id, false, currentSettings.journalEnabled, userPrompt = text)
                        speakWithOptionalOnlineFallback(cascade.success.text, currentSettings)
                        return@launch
                    } else if (cascade.failureLog.isNotEmpty()) {
                        _feedbackMessage.value = "API en ligne en échec — bascule vers le mode local."
                    }
                }
            }

            // 5. Route free-form questions to local LiteRT-LM if loaded (or configured on disk)!
            val activeModelFile = modelManager.getModelFile(currentSettings.activeModelFileName)
            val shouldUseLocalLlm = !reply.handledByRule && (llmEngine.isReady || activeModelFile != null)

            if (shouldUseLocalLlm) {
                if (currentSettings.journalEnabled) {
                    repo.addJournalEntry(
                        speaker = "USER",
                        text = text,
                        source = "Local",
                    )
                }

                // Lazy-load the selected model if it was released for low memory or not yet loaded
                if (!llmEngine.isReady && activeModelFile != null) {
                    val label = LocalModelCatalog.models.find { it.fileName == activeModelFile.name }?.displayName
                        ?: activeModelFile.name.removeSuffix(".litertlm")
                    _streamingReply.value = "Chargement de $label…"
                    _isGenerating.value = true
                    val loaded = llmEngine.loadModel(activeModelFile, label)
                    if (loaded.isFailure) {
                        val err = loaded.exceptionOrNull()?.localizedMessage ?: "Erreur de chargement du modèle."
                        _isGenerating.value = false
                        _streamingReply.value = null
                        recordMemoReply(err, "Local", null, false, currentSettings.journalEnabled, userPrompt = text)
                        voiceManager.speak(err)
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
                repo.addJournalEntry(
                    speaker = "USER",
                    text = text,
                    source = "Local",
                    linkedNoteId = reply.linkedNoteId,
                    isPrivate = reply.isPrivate,
                )
            }
            recordMemoReply(reply.text, reply.source, reply.linkedNoteId, reply.isPrivate, currentSettings.journalEnabled, userPrompt = text)
            voiceManager.speak(reply.text)
        }
    }

    private fun buildSystemInstruction(s: MemoSettings): String {
        val isAr = s.appLanguage.lowercase().startsWith("ar")
        if (isAr) {
            val speedRule = if (s.fastAnswerMode) {
                "قاعدة السرعة القصوى: أجب باختصار شديد وبشكل مباشر في جملة أو جملتين قصيرتين كحد أقصى."
            } else {
                "أجب باللغة العربية بأسلوب قصير وواضح وطبيعي (جملتين إلى ثلاث جمل كحد أقصى)."
            }
            val customRule = if (s.customPersonalityInstructions.isNotBlank()) {
                "تعليمات سلوكية ونفسية خاصة: ${s.customPersonalityInstructions}\n"
            } else ""
            return """
                أنت ${s.assistantName}، رفيق صوتي شخصي مستقل يتحدث بلطف مع المستخدم.
                الشخصية: ${s.personalityStyle}.
                الأسلوب النفسي: ${s.psychologyTone}.
                $customRule$speedRule
                لا تخترع أبداً حقائق شخصية. إذا لم توجد المعلومة في الملاحظات أو الذاكرة المتعلّمة، أجب بدقة: « لم أسجل شيئاً عن هذا الموضوع. »
                عندما تذكّر بمعلومة من ملاحظة، اذكر تاريخها.
            """.trimIndent()
        }
        val speedRule = if (s.fastAnswerMode) {
            "RÈGLE DE RAPIDITÉ ABSOLUE : Réponds de façon ultra-concise, directe et percutante en 1 à 2 phrases courtes maximum."
        } else {
            "Réponds en français, de façon courte, claire et naturelle (2 à 3 phrases maximum)."
        }
        val customRule = if (s.customPersonalityInstructions.isNotBlank()) {
            "Consignes comportementales et psychologiques particulières : ${s.customPersonalityInstructions}\n"
        } else ""

        return """
            Tu es ${s.assistantName}, un compagnon vocal personnel autonome qui tutoie l'utilisateur.
            Personnalité : ${s.personalityStyle}.
            Posture psychologique : ${s.psychologyTone}.
            $customRule$speedRule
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
        val modelLabel = llmEngine.activeDisplayName ?: "Modèle local"
        val sourceLabel = "Local ($modelLabel)"
        val allNotes = repo.getAllNotesSync()
        val memorySummary = MemoryAnalyzer.buildCompactMemoryContext(allNotes)
        val relevantNotes = MemoryAnalyzer.selectRelevantNotes(allNotes, userText, limit = 6)
        val recentTurns = repo.getAllJournalSync().takeLast(4)

        val memoryBlock = if (relevantNotes.isEmpty()) {
            "Aucune fiche correspondante trouvée en mémoire."
        } else {
            relevantNotes.joinToString("\n") { n ->
                "- [${FrenchDateParser.formatDayMonth(n.createdAt)}] (${n.category}) ${n.title} : ${n.content}"
            }
        }

        val recentBlock = if (recentTurns.isEmpty()) {
            "Début de la conversation."
        } else {
            recentTurns.joinToString("\n") { t ->
                val who = if (t.speaker == "USER") "Utilisateur" else currentSettings.assistantName
                "$who : ${t.text.take(240)}"
            }
        }

        val learnedBlock = learnedMemoryStore.buildSummaryPrompt()
        val systemInstruction = buildSystemInstruction(currentSettings)

        val fullPrompt = """
            Résumé global de la mémoire :
            $memorySummary

            Faits importants appris sur l'utilisateur :
            $learnedBlock

            Fiches pertinentes en mémoire :
            $memoryBlock

            Derniers échanges :
            $recentBlock

            Message de l'utilisateur :
            $userText
        """.trimIndent()

        val sentenceBuffer = SentenceStreamBuffer { sentence ->
            voiceManager.speakQueued(sentence)
        }

        val accumulated = StringBuilder()
        _isGenerating.value = true
        _streamingReply.value = ""

        try {
            llmEngine.streamReply(fullPrompt, systemInstruction, fastMode = currentSettings.fastAnswerMode).collect { chunk ->
                accumulated.append(chunk)
                _streamingReply.value = accumulated.toString()
                sentenceBuffer.append(chunk)
            }
            sentenceBuffer.finish()

            val finalText = accumulated.toString().trim().ifEmpty { "Je n’ai rien noté là-dessus." }
            _isGenerating.value = false
            _streamingReply.value = null
            recordMemoReply(
                text = finalText,
                source = sourceLabel,
                linkedNoteId = relevantNotes.firstOrNull()?.id,
                isPrivate = relevantNotes.any { it.isPrivate },
                journalEnabled = journalEnabled,
                userPrompt = originalUserText,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            sentenceBuffer.reset()
            val errText = "Erreur du modèle local : ${e.localizedMessage ?: "génération interrompue"}."
            _isGenerating.value = false
            _streamingReply.value = null
            recordMemoReply(errText, sourceLabel, null, false, journalEnabled, userPrompt = originalUserText)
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
        if (userPrompt != null) {
            shortConversationCache.add(userPrompt to text)
            if (shortConversationCache.size > 4) {
                shortConversationCache.removeAt(0)
            }
        }
        val elapsed = if (lastTurnStartMs > 0L) (System.currentTimeMillis() - lastTurnStartMs).also { lastTurnStartMs = 0L } else null
        if (elapsed != null) {
            AppDiagnostics.recordLatency("ENGINE", elapsed, source)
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
            )
            _ephemeralReply.value = null
        } else {
            _ephemeralReply.value = text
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
            val msg = "D’accord, je ne le garde pas."
            recordMemoReply(msg, "Local", null, false, settings.value.journalEnabled)
            voiceManager.speak(msg)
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
            _feedbackMessage.value = "« ${note.title} » déplacée dans $newCategory."
            _auditReport.value = MemoryAnalyzer.audit(repo.getAllNotesSync())
        }
    }

    fun askAiMemorySummary() {
        submitUserMessage("Fais-moi une synthèse courte de mes fiches et signale s’il y a des priorités ou des contradictions.")
    }

    private suspend fun saveProposalAsNote(
        proposal: SaveProposal,
        journalEnabled: Boolean,
        userText: String?,
    ) {
        _saveProposal.value = null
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
        val remSuffix = proposal.formattedReminderFr?.let { " (rappel $it)" }.orEmpty()
        val msg = "C’est gardé dans ${proposal.category} : « ${proposal.title} »$remSuffix."
        if (journalEnabled && !userText.isNullOrBlank()) {
            repo.addJournalEntry(speaker = "USER", text = userText, source = "Local", linkedNoteId = noteId)
        }
        recordMemoReply(msg, "Local", noteId, false, journalEnabled)
        voiceManager.speak(msg)
    }

    private fun isAuditVoiceCommand(norm: String): Boolean =
        Regex("""\b(doublons?|contradictions?|analyse mes fiches|propose un classement|organise mes fiches|range mes fiches)\b""").containsMatchIn(norm)

    private fun buildAuditVoiceReply(report: MemoryAuditReport): String {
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
    ) {
        viewModelScope.launch {
            val cleanTitle = title.trim().ifEmpty {
                content.trim().lineSequence().firstOrNull()?.take(42)?.ifBlank { "Sans titre" } ?: "Sans titre"
            }
            val existing = if (id != 0L) repo.getNoteById(id) else null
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
            )
            val savedId = repo.saveNote(note)
            if (reminderAt != null && reminderAt > System.currentTimeMillis()) {
                val exact = ReminderScheduler.scheduleReminder(app, savedId, cleanTitle, note.content, reminderAt)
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
        viewModelScope.launch {
            repo.clearJournal()
            _feedbackMessage.value = "Journal effacé."
        }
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

    fun exportNow() {
        viewModelScope.launch {
            val uriStr = settings.value.backupFolderUri
            if (uriStr == null) {
                _feedbackMessage.value = "Choisis d’abord un dossier pour exporter."
                return@launch
            }
            val result = backupManager.exportToFolder(Uri.parse(uriStr), includeDatedSnapshot = false)
            if (result.success) {
                prefs.setLastBackupAt(System.currentTimeMillis())
            }
            _feedbackMessage.value = result.message
        }
    }

    fun importBackupFile(uri: Uri) {
        viewModelScope.launch {
            val result = backupManager.importFromFile(uri)
            _feedbackMessage.value = result.message
        }
    }

    // Online settings & provider CRUD (Étape 4)
    fun setOnlineModeEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setOnlineModeEnabled(enabled) }
    }

    fun setOnlineTtsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setOnlineTtsEnabled(enabled) }
    }

    fun setOnlineSttEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setOnlineSttEnabled(enabled) }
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
        if (!currentSettings.ttsEnabled) return
        if (currentSettings.onlineModeEnabled && currentSettings.onlineTtsEnabled) {
            val outFile = File(app.cacheDir, "tts_online.mp3")
            val res = OnlineAiClient.synthesizeSpeechToFile(onlineProviders.value, text, outFile)
            if (res.isSuccess) {
                onlineAudio.playAudioFile(outFile)
                return
            }
        }
        voiceManager.speak(text)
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
        viewModelScope.launch { prefs.setAssistantName(name) }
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

    fun clearLearnedFacts() {
        viewModelScope.launch {
            learnedMemoryStore.clearAll()
            _feedbackMessage.value = "Mémoire apprise réinitialisée."
        }
    }

    override fun onCleared() {
        super.onCleared()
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
