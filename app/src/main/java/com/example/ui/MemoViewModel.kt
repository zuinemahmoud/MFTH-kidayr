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
import com.example.data.CustomCategoryEntity
import com.example.data.DefaultCategories
import com.example.data.JournalEntryEntity
import com.example.data.MemoNoteEntity
import com.example.data.MemoSettings
import com.example.data.SaveBehavior
import com.example.data.ThemeMode
import com.example.domain.FrenchDateParser
import com.example.domain.PendingAction
import com.example.llm.DownloadState
import com.example.llm.InstalledModel
import com.example.llm.LlmEngineState
import com.example.llm.LocalModelCatalog
import com.example.llm.LocalModelSpec
import com.example.llm.RamAdvice
import com.example.reminders.ReminderScheduler
import com.example.voice.SentenceStreamBuffer
import com.example.voice.VoiceManager
import com.example.voice.VoiceUiState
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

    val ramAdvice: RamAdvice = LocalModelCatalog.readRamAdvice(application)

    val voiceManager = VoiceManager(application) { transcript ->
        submitUserMessage(transcript)
    }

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

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    private val _ephemeralReply = MutableStateFlow<String?>(null)
    val ephemeralReply: StateFlow<String?> = _ephemeralReply.asStateFlow()

    private val _streamingReply = MutableStateFlow<String?>(null)
    val streamingReply: StateFlow<String?> = _streamingReply.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private var generationJob: Job? = null

    val filteredNotes: StateFlow<List<MemoNoteEntity>> = combine(_searchQuery, _selectedCategory) { q, cat ->
        q to cat
    }.flatMapLatest { (query, category) ->
        repo.searchActiveNotes(query).map { notes ->
            if (category == null) notes else notes.filter { it.category.equals(category, ignoreCase = true) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            prefs.settingsFlow.collect { s ->
                voiceManager.updateTtsSettings(s.ttsEnabled, s.ttsSpeechRate)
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

    fun interruptAndListen() {
        stopGeneration()
        voiceManager.startListening()
    }

    fun stopGeneration() {
        generationJob?.cancel()
        generationJob = null
        _isGenerating.value = false
        val partial = _streamingReply.value
        _streamingReply.value = null
        voiceManager.stopSpeaking()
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

    fun submitUserMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) return
        // Interrupt any ongoing reply before handling the new input.
        if (_isGenerating.value) stopGeneration()
        voiceManager.stopSpeaking()

        generationJob = viewModelScope.launch {
            val currentSettings = settings.value
            val currentPending = _pendingAction.value
            val reply = engine.handleInput(text, currentPending)

            // Route free-form questions to local LiteRT-LM if loaded (or configured on disk)!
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
                        recordMemoReply(err, "Local", null, false, currentSettings.journalEnabled)
                        voiceManager.speak(err)
                        return@launch
                    }
                }

                streamWithLocalLlm(text, currentSettings.journalEnabled)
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
            recordMemoReply(reply.text, reply.source, reply.linkedNoteId, reply.isPrivate, currentSettings.journalEnabled)
            voiceManager.speak(reply.text)
        }
    }

    private suspend fun streamWithLocalLlm(userText: String, journalEnabled: Boolean) {
        val modelLabel = llmEngine.activeDisplayName ?: "Modèle local"
        val sourceLabel = "Local ($modelLabel)"
        val relevantNotes = repo.findMatchingNotesSync(userText).take(6)
        val recentTurns = repo.getAllJournalSync().takeLast(6)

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
                val who = if (t.speaker == "USER") "Utilisateur" else "Mémo"
                "$who : ${t.text.take(240)}"
            }
        }

        val systemInstruction = """
            Tu es Mémo, un compagnon vocal personnel hors ligne qui tutoie l'utilisateur.
            Réponds toujours en français, de façon courte, claire et naturelle (2 à 4 phrases maximum sauf demande contraire).
            N'invente jamais de faits personnels. Si l'information demandée ne figure pas dans les fiches ci-dessous, réponds exactement : « Je n'ai rien noté là-dessus. »
            Quand tu rappelles une information issue d'une fiche, cite sa date.
        """.trimIndent()

        val fullPrompt = """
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
            llmEngine.streamReply(fullPrompt, systemInstruction).collect { chunk ->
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
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            sentenceBuffer.reset()
            val errText = "Erreur du modèle local : ${e.localizedMessage ?: "génération interrompue"}."
            _isGenerating.value = false
            _streamingReply.value = null
            recordMemoReply(errText, sourceLabel, null, false, journalEnabled)
        }
    }

    private suspend fun recordMemoReply(
        text: String,
        source: String,
        linkedNoteId: Long?,
        isPrivate: Boolean,
        journalEnabled: Boolean,
    ) {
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

    override fun onCleared() {
        super.onCleared()
        generationJob?.cancel()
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
