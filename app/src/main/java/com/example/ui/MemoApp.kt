package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.shortcuts.MemoLaunchContract
import com.example.ui.screens.FichesScreen
import com.example.ui.screens.ParlerScreen
import com.example.ui.screens.ReglagesScreen

private enum class MemoDestination(
    val route: String,
    val labelFr: String,
    val labelAr: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    PARLER("parler", "Parler", "تحدث", Icons.Filled.Mic, Icons.Outlined.Mic),
    FICHES("fiches", "Fiches", "الملاحظات", Icons.AutoMirrored.Filled.StickyNote2, Icons.AutoMirrored.Outlined.StickyNote2),
    REGLAGES("reglages", "Réglages", "الإعدادات", Icons.Filled.Settings, Icons.Outlined.Settings);

    fun label(isArabic: Boolean): String = if (isArabic) labelAr else labelFr
}

@Composable
fun MemoApp(viewModel: MemoViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: MemoDestination.PARLER.route

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val isArabic = settings.appLanguage.lowercase().startsWith("ar")
    val layoutDirection = if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val voskState by viewModel.voskState.collectAsStateWithLifecycle()
    val llmState by viewModel.llmState.collectAsStateWithLifecycle()
    val installedModels by viewModel.installedModels.collectAsStateWithLifecycle()
    val modelDownloads by viewModel.modelDownloads.collectAsStateWithLifecycle()
    val modelImportProgress by viewModel.modelImportProgress.collectAsStateWithLifecycle()
    val streamingReply by viewModel.streamingReply.collectAsStateWithLifecycle()
    val isGenerating by viewModel.isGenerating.collectAsStateWithLifecycle()
    val interactiveVoiceOpen by viewModel.isInteractiveVoiceOpen.collectAsStateWithLifecycle()
    val isLivePaused by viewModel.isLivePaused.collectAsStateWithLifecycle()
    val isLivePausedBySilence by viewModel.isLivePausedBySilence.collectAsStateWithLifecycle()
    val liveSessionExchangeCount by viewModel.liveSessionExchangeCount.collectAsStateWithLifecycle()
    val lastLiveUserText by viewModel.lastLiveUserText.collectAsStateWithLifecycle()
    val journalEntries by viewModel.journalEntries.collectAsStateWithLifecycle()
    val threads by viewModel.threads.collectAsStateWithLifecycle()
    val activeThreadId by viewModel.activeThreadId.collectAsStateWithLifecycle()
    val ephemeralReply by viewModel.ephemeralReply.collectAsStateWithLifecycle()
    val pendingAction by viewModel.pendingAction.collectAsStateWithLifecycle()
    val dictationState by viewModel.dictationState.collectAsStateWithLifecycle()
    val saveProposal by viewModel.saveProposal.collectAsStateWithLifecycle()
    val auditReport by viewModel.auditReport.collectAsStateWithLifecycle()
    val onlineProviders by viewModel.onlineProviders.collectAsStateWithLifecycle()
    val isRecordingOnlineStt by viewModel.isRecordingOnlineStt.collectAsStateWithLifecycle()
    val notes by viewModel.filteredNotes.collectAsStateWithLifecycle()
    val trashedNotes by viewModel.trashedNotes.collectAsStateWithLifecycle()
    val upcomingReminders by viewModel.upcomingReminders.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val activeNoteCount by viewModel.activeNoteCount.collectAsStateWithLifecycle()
    val learnedFacts by viewModel.learnedFacts.collectAsStateWithLifecycle()
    val pendingEncryptedImportUri by viewModel.pendingEncryptedImportUri.collectAsStateWithLifecycle()
    val micMuted by viewModel.micMuted.collectAsStateWithLifecycle()
    val pendingNoteIdToOpen by viewModel.pendingNoteIdToOpen.collectAsStateWithLifecycle()
    val pendingLaunchAction by viewModel.pendingLaunchAction.collectAsStateWithLifecycle()
    val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()

    fun navigateTo(dest: MemoDestination) {
        navController.navigate(dest.route) {
            popUpTo(MemoDestination.PARLER.route) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val context = LocalContext.current
    var pendingMicLaunchAction by remember { mutableStateOf<String?>(null) }
    val micLaunchPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val action = pendingMicLaunchAction
        pendingMicLaunchAction = null
        if (granted) {
            when (action) {
                MemoLaunchContract.ACTION_OPEN_LIVE -> viewModel.openLiveMode()
                MemoLaunchContract.ACTION_QUICK_DICTATION -> viewModel.startVoiceInput()
            }
        } else if (action != null) {
            viewModel.showFeedback(
                if (isArabic) "إذن الميكروفون مطلوب للمحادثة الصوتية." else "Autorisation micro requise pour parler."
            )
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.onAppForegroundChanged(true)
                    viewModel.voiceManager.refreshTtsVoices()
                    viewModel.voiceManager.checkAllSttPacks()
                    if (settings.floatingBubbleEnabled && android.provider.Settings.canDrawOverlays(context)) {
                        com.example.overlay.FloatingAssistantService.start(context)
                    }
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> viewModel.onAppForegroundChanged(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(pendingLaunchAction) {
        val action = pendingLaunchAction ?: return@LaunchedEffect
        viewModel.consumePendingLaunchAction()
        when (action) {
            MemoLaunchContract.ACTION_NEW_NOTE -> {
                viewModel.requestOpenNote(0L)
                navigateTo(MemoDestination.FICHES)
            }
            MemoLaunchContract.ACTION_OPEN_LIVE,
            MemoLaunchContract.ACTION_QUICK_DICTATION,
            -> {
                navigateTo(MemoDestination.PARLER)
                val hasMic = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO,
                ) == PackageManager.PERMISSION_GRANTED
                if (hasMic) {
                    if (action == MemoLaunchContract.ACTION_OPEN_LIVE) {
                        viewModel.openLiveMode()
                    } else {
                        viewModel.startVoiceInput()
                    }
                } else {
                    pendingMicLaunchAction = action
                    micLaunchPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
    }

    LaunchedEffect(feedback) {
        feedback?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearFeedback()
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail && !interactiveVoiceOpen) {
                    NavigationBar(windowInsets = WindowInsets.navigationBars) {
                        MemoDestination.entries.forEach { dest ->
                            val selected = currentRoute == dest.route
                            val destLabel = dest.label(isArabic)
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(dest.route) {
                                        popUpTo(MemoDestination.PARLER.route) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = destLabel,
                                    )
                                },
                                label = { Text(destLabel) },
                                modifier = Modifier.testTag("nav_${dest.route}"),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail && !interactiveVoiceOpen) {
                    NavigationRail {
                        MemoDestination.entries.forEach { dest ->
                            val selected = currentRoute == dest.route
                            val destLabel = dest.label(isArabic)
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(dest.route) {
                                        popUpTo(MemoDestination.PARLER.route) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = destLabel,
                                    )
                                },
                                label = { Text(destLabel) },
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = MemoDestination.PARLER.route,
                    ) {
                        composable(MemoDestination.PARLER.route) {
                            ParlerScreen(
                                journalEntries = journalEntries,
                                journalEnabled = settings.journalEnabled,
                                ephemeralReply = ephemeralReply,
                                pendingAction = pendingAction,
                                saveProposal = saveProposal,
                                voiceState = voiceState.copy(
                                    isListening = voiceState.isListening || isRecordingOnlineStt || voskState.isListening,
                                    partialTranscript = voiceState.partialTranscript.ifBlank { voskState.partialText },
                                ),
                                llmState = llmState,
                                streamingReply = streamingReply,
                                isGenerating = isGenerating,
                                handsFreeEnabled = settings.handsFreeEnabled,
                                interactiveVoiceOpen = interactiveVoiceOpen,
                                assistantName = settings.assistantName,
                                userDisplayName = settings.userDisplayName,
                                companionMood = settings.companionMood,
                                totalExchanges = settings.totalExchanges,
                                streakDays = settings.streakDays,
                                learnedFactsCount = learnedFacts.size,
                                personalityStyle = settings.personalityStyle,
                                fastAnswerMode = settings.fastAnswerMode,
                                isArabic = isArabic,
                                onRenameAssistant = viewModel::setAssistantName,
                                onUserDisplayNameChange = viewModel::setUserDisplayName,
                                onMoodSelected = viewModel::setCompanionMood,
                                onSetInteractiveVoiceOpen = viewModel::setInteractiveVoiceOpen,
                                isLivePaused = isLivePaused,
                                isLivePausedBySilence = isLivePausedBySilence,
                                liveSessionExchangeCount = liveSessionExchangeCount,
                                lastLiveUserText = lastLiveUserText,
                                onOpenLiveMode = viewModel::openLiveMode,
                                onCloseLiveMode = viewModel::closeLiveMode,
                                onToggleLivePause = viewModel::toggleLivePause,
                                onToggleHandsFree = viewModel::setHandsFreeEnabled,
                                onSendText = viewModel::submitUserMessage,
                                onStartListening = viewModel::startVoiceInput,
                                onStopListening = viewModel::stopVoiceInput,
                                onInterruptSpeakingAndListen = viewModel::interruptAndListen,
                                onStopGeneration = viewModel::stopGeneration,
                                onReplayMessage = viewModel.voiceManager::speak,
                                onSaveMessageAsNote = viewModel::saveMessageAsQuickNote,
                                onShowFeedback = viewModel::showFeedback,
                                onConfirmPending = viewModel::confirmPendingAction,
                                onCancelPending = viewModel::cancelPendingAction,
                                onConfirmProposal = viewModel::confirmSaveProposal,
                                onRejectProposal = viewModel::rejectSaveProposal,
                                onSelectVoice = viewModel::selectTtsVoice,
                                onPreviewVoice = viewModel::previewTtsVoice,
                                onDownloadAndroidVoices = viewModel.voiceManager::downloadTtsVoices,
                                onRefreshVoices = viewModel.voiceManager::refreshTtsVoices,
                                onDownloadSttPack = viewModel.voiceManager::downloadSttPack,
                                onOpenVoiceSettings = viewModel.voiceManager::openVoiceInputSettings,
                                onClearVoiceError = viewModel.voiceManager::clearStatusMessage,
                                onClearJournal = viewModel::clearJournal,
                                onWarmPhraseCache = viewModel::warmPhraseCache,
                                threads = threads,
                                activeThreadId = activeThreadId,
                                onSelectThread = viewModel::selectThread,
                                onCreateThread = viewModel::createNewThread,
                                onRenameThread = viewModel::renameThread,
                                onDeleteThread = viewModel::deleteThread,
                                minimalistLaunchMode = settings.minimalistLaunchMode,
                                dailyRitualEnabled = settings.dailyRitualEnabled,
                                lastUserMood = settings.lastUserMood,
                                lastMoodDate = settings.lastMoodDate,
                                moodHistoryCsv = settings.moodHistoryCsv,
                                bargeInAutoEnabled = settings.bargeInAutoEnabled,
                                onToggleAutoBargeIn = viewModel::setBargeInAutoEnabled,
                                onSelectDailyMood = viewModel::recordMoodCheckIn,
                                onShareText = viewModel::shareText,
                                activeNoteCount = activeNoteCount,
                                ttsSpeechRate = settings.ttsSpeechRate,
                                ttsPitch = settings.ttsPitch,
                                onTtsRateChange = viewModel::setTtsSpeechRate,
                                onTtsPitchChange = viewModel::setTtsPitch,
                                onOpenLinkedNote = { noteId ->
                                    viewModel.requestOpenNote(noteId)
                                    navigateTo(MemoDestination.FICHES)
                                },
                                onOpenNewNote = {
                                    viewModel.requestOpenNote(0L)
                                    navigateTo(MemoDestination.FICHES)
                                },
                                onOpenMemoryAudit = {
                                    viewModel.refreshMemoryAudit()
                                    navigateTo(MemoDestination.FICHES)
                                },
                                onCreateTemplateNote = { item ->
                                    viewModel.createTemplateAndOpen(item)
                                    navigateTo(MemoDestination.FICHES)
                                },
                                dictationState = dictationState,
                                onStopDictation = viewModel::stopDictationByButton,
                                micMuted = micMuted,
                                onToggleMicMute = viewModel::toggleMicMuted,
                                aiRoutingMode = settings.aiRoutingMode,
                            )
                        }
                        composable(MemoDestination.FICHES.route) {
                            FichesScreen(
                                notes = notes,
                                trashedNotes = trashedNotes,
                                upcomingReminders = upcomingReminders,
                                categories = categories,
                                searchQuery = searchQuery,
                                semanticSearchEnabled = settings.semanticSearchEnabled,
                                selectedCategory = selectedCategory,
                                isArabic = isArabic,
                                assistantName = settings.assistantName,
                                onSearchQueryChange = viewModel::onSearchQueryChanged,
                                onSemanticSearchChange = viewModel::setSemanticSearchEnabled,
                                onSelectCategory = viewModel::onCategorySelected,
                                onSaveNote = viewModel::saveNote,
                                onMoveToTrash = viewModel::moveNoteToTrash,
                                onRestoreFromTrash = viewModel::restoreNote,
                                onDeletePermanently = viewModel::deletePermanently,
                                onEmptyTrash = viewModel::emptyTrash,
                                onAddCategory = viewModel::addCategory,
                                auditReport = auditReport,
                                hasLocalModel = installedModels.isNotEmpty(),
                                onRequestAudit = viewModel::refreshMemoryAudit,
                                onApplySuggestedCategory = viewModel::applySuggestedCategory,
                                onAskAiSummary = {
                                    navigateTo(MemoDestination.PARLER)
                                    viewModel.askAiMemorySummary()
                                },
                                onToggleChecklistItem = viewModel::toggleNoteChecklistItem,
                                onShareNote = viewModel::shareNote,
                                onShareText = viewModel::shareText,
                                pendingNoteIdToOpen = pendingNoteIdToOpen,
                                onConsumePendingNoteToOpen = viewModel::consumePendingNoteToOpen,
                                onTogglePin = viewModel::togglePinNote,
                                onDiscussNote = { note ->
                                    navigateTo(MemoDestination.PARLER)
                                    viewModel.discussNote(note)
                                },
                            )
                        }
                        composable(MemoDestination.REGLAGES.route) {
                            ReglagesScreen(
                                settings = settings,
                                voiceState = voiceState,
                                activeNoteCount = activeNoteCount,
                                journalCount = journalEntries.size,
                                onThemeModeChange = viewModel::setThemeMode,
                                onThemePaletteChange = viewModel::setThemePalette,
                                onSttEngineModeChange = viewModel::setSttEngineMode,
                                onSelectVoice = viewModel::selectTtsVoice,
                                onPreviewVoice = viewModel::previewTtsVoice,
                                onDownloadAndroidVoices = viewModel.voiceManager::downloadTtsVoices,
                                onRefreshVoices = viewModel.voiceManager::refreshTtsVoices,
                                onDownloadSttPack = viewModel.voiceManager::downloadSttPack,
                                onTtsPitchChange = viewModel::setTtsPitch,
                                onStartTestStt = {
                                    navController.navigate(MemoDestination.PARLER.route) {
                                        popUpTo(MemoDestination.PARLER.route) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                    viewModel.startVoiceInput()
                                },
                                onShowFeedback = viewModel::showFeedback,
                                onAppLanguageChange = viewModel::setAppLanguage,
                                onJournalEnabledChange = viewModel::setJournalEnabled,
                                onClearJournal = viewModel::clearJournal,
                                onSaveBehaviorChange = viewModel::setSaveBehavior,
                                onTtsEnabledChange = viewModel::setTtsEnabled,
                                onTtsRateChange = viewModel::setTtsSpeechRate,
                                onTestTts = {
                                    val sample = if (isArabic) {
                                        "مرحباً، أنا ${settings.assistantName}. أعمل بدون إنترنت على هاتفك."
                                    } else {
                                        "Bonjour, je suis ${settings.assistantName}. Je fonctionne hors ligne sur ton téléphone."
                                    }
                                    viewModel.voiceManager.speak(sample)
                                },
                                onWarmPhraseCache = viewModel::warmPhraseCache,
                                onCheckStt = { viewModel.voiceManager.checkOnDeviceSpeechSupport(settings.appLanguage) },
                                onDownloadFrenchPack = viewModel.voiceManager::triggerFrenchPackDownload,
                                onOpenVoiceSettings = viewModel.voiceManager::openVoiceInputSettings,
                                onOpenTtsSettings = viewModel.voiceManager::openTtsSettings,
                                onEveningSummaryChange = viewModel::setEveningSummary,
                                onPickBackupFolder = viewModel::onBackupFolderSelected,
                                onAutoBackupChange = viewModel::setAutoBackupEnabled,
                                onExportNow = viewModel::exportNow,
                                onImportFile = { uri -> viewModel.importBackupFile(uri) },
                                pendingEncryptedImportUri = pendingEncryptedImportUri,
                                onExportEncrypted = viewModel::exportEncryptedNow,
                                onConfirmEncryptedImport = { uri, pass -> viewModel.importBackupFile(uri, pass) },
                                onDismissEncryptedImport = viewModel::dismissPendingEncryptedImport,
                                ramAdvice = viewModel.ramAdvice,
                                llmState = llmState,
                                installedModels = installedModels,
                                downloads = modelDownloads,
                                importProgress = modelImportProgress,
                                onSelectAndLoadModel = viewModel::loadInstalledModel,
                                onUnloadModel = viewModel::unloadModel,
                                onDeleteModel = viewModel::deleteInstalledModel,
                                onImportModelUri = viewModel::importModelUri,
                                onStartDownload = viewModel::startCatalogDownload,
                                onDownloadCustomUrl = viewModel::downloadCustomModelUrl,
                                onPauseDownload = viewModel::pauseModelDownload,
                                onCancelDownload = viewModel::cancelModelDownload,
                                onlineProviders = onlineProviders,
                                onOnlineModeChange = viewModel::setOnlineModeEnabled,
                                onOnlineTtsChange = viewModel::setOnlineTtsEnabled,
                                onOnlineSttChange = viewModel::setOnlineSttEnabled,
                                onUpsertProvider = viewModel::upsertOnlineProvider,
                                onDeleteProvider = viewModel::deleteOnlineProvider,
                                onToggleProviderEnabled = viewModel::toggleOnlineProviderEnabled,
                                onMoveProviderUp = viewModel::moveOnlineProviderUp,
                                onMoveProviderDown = viewModel::moveOnlineProviderDown,
                                voskState = voskState,
                                onPreferVoskChange = viewModel::setPreferVosk,
                                onDownloadVosk = viewModel::downloadVoskModel,
                                onImportVoskZip = viewModel::importVoskZip,
                                onDeleteVosk = viewModel::deleteVoskModel,
                                onSemanticSearchChange = viewModel::setSemanticSearchEnabled,
                                learnedFacts = learnedFacts,
                                onAddLearnedFact = viewModel::addLearnedFact,
                                onRemoveLearnedFact = viewModel::removeLearnedFact,
                                onClearLearnedFacts = viewModel::clearLearnedFacts,
                                onUpdateLearnedFact = viewModel::updateLearnedFact,
                                onAssistantNameChange = viewModel::setAssistantName,
                                onUserDisplayNameChange = viewModel::setUserDisplayName,
                                onCompanionMoodChange = viewModel::setCompanionMood,
                                onTriggerFriendAction = { prompt ->
                                    navController.navigate(MemoDestination.PARLER.route) {
                                        popUpTo(MemoDestination.PARLER.route) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                    viewModel.submitUserMessage(prompt)
                                },
                                onPersonalityStyleChange = viewModel::setPersonalityStyle,
                                onPsychologyToneChange = viewModel::setPsychologyTone,
                                onCustomPersonalityInstructionsChange = viewModel::setCustomPersonalityInstructions,
                                onFastAnswerModeChange = viewModel::setFastAnswerMode,
                                onMinimalistLaunchModeChange = viewModel::setMinimalistLaunchMode,
                                onDailyRitualEnabledChange = viewModel::setDailyRitualEnabled,
                                onRitualNotificationChange = viewModel::setRitualNotification,
                                onBargeInAutoEnabledChange = viewModel::setBargeInAutoEnabled,
                                onBargeInSensitivityChange = viewModel::setBargeInSensitivity,
                                onSttPauseMsChange = viewModel::setSttPauseMs,
                                onSttAutoOfflineFallbackChange = viewModel::setSttAutoOfflineFallback,
                                onFloatingBubbleEnabledChange = viewModel::setFloatingBubbleEnabled,
                                onPickDownloadsFolder = viewModel::onDownloadsFolderSelected,
                                onApplySoulProfile = viewModel::applySoulProfile,
                                onUseTutoiementChange = viewModel::setUseTutoiement,
                                onHumorLevelChange = viewModel::setHumorLevel,
                                onReplyLengthChange = viewModel::setReplyLength,
                                onSelectLiveVoice = viewModel::selectLiveTtsVoice,
                                onProactivityLevelChange = viewModel::setProactivityLevel,
                                onQuietHoursChange = viewModel::setQuietHours,
                                onToggleProactiveMute = viewModel::setProactiveMutedUntilTomorrow,
                                onAiRoutingModeChange = viewModel::setAiRoutingMode,
                                onCloudPrivacyChange = viewModel::setCloudPrivacy,
                            )
                        }
                    }
                }
            }
        }
    }
    }
}
