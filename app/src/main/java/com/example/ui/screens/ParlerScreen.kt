package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.AiRoutingMode
import com.example.data.ChatThreadEntity
import com.example.data.CompanionMood
import com.example.data.JournalEntryEntity
import com.example.domain.DictationState
import com.example.domain.FriendCompanionHelper
import com.example.domain.PendingAction
import com.example.domain.QuickActionItem
import com.example.domain.QuickActionKind
import com.example.domain.QuickActionsCatalog
import com.example.domain.SaveProposal
import com.example.llm.LlmEngineState
import com.example.ui.components.CompanionProfileSheet
import com.example.ui.components.DailyMoodOption
import com.example.ui.components.DailyMoodRitualCard
import com.example.ui.components.DebugDiagnosticsSheet
import com.example.ui.components.InteractiveVoiceOverlay
import com.example.ui.components.QuickActionsLibrarySheet
import com.example.ui.components.ThreadsSheet
import com.example.ui.components.VoiceLibrarySheet
import com.example.voice.TtsVoiceItem
import com.example.voice.VoiceUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ParlerScreen(
    journalEntries: List<JournalEntryEntity>,
    journalEnabled: Boolean,
    ephemeralReply: String?,
    pendingAction: PendingAction?,
    saveProposal: SaveProposal?,
    voiceState: VoiceUiState,
    llmState: LlmEngineState,
    streamingReply: String?,
    isGenerating: Boolean,
    handsFreeEnabled: Boolean,
    interactiveVoiceOpen: Boolean,
    assistantName: String = "Mémo",
    userDisplayName: String = "",
    companionMood: CompanionMood = CompanionMood.WARM,
    totalExchanges: Int = 0,
    streakDays: Int = 0,
    learnedFactsCount: Int = 0,
    personalityStyle: String = "Chaleureux & concis",
    fastAnswerMode: Boolean = true,
    isArabic: Boolean = false,
    onRenameAssistant: (String) -> Unit = {},
    onUserDisplayNameChange: (String) -> Unit = {},
    onMoodSelected: (CompanionMood) -> Unit = {},
    onSetInteractiveVoiceOpen: (Boolean) -> Unit,
    isLivePaused: Boolean = false,
    isLivePausedBySilence: Boolean = false,
    liveSessionExchangeCount: Int = 0,
    lastLiveUserText: String = "",
    onOpenLiveMode: () -> Unit = { onSetInteractiveVoiceOpen(true) },
    onCloseLiveMode: () -> Unit = { onSetInteractiveVoiceOpen(false) },
    onToggleLivePause: () -> Unit = {},
    onToggleHandsFree: (Boolean) -> Unit,
    onSendText: (String) -> Unit,
    onStartListening: () -> Unit,
    onStopListening: () -> Unit,
    onInterruptSpeakingAndListen: () -> Unit,
    onStopGeneration: () -> Unit,
    onReplayMessage: (String) -> Unit,
    onSaveMessageAsNote: (String) -> Unit,
    onShowFeedback: (String) -> Unit,
    onConfirmPending: () -> Unit,
    onCancelPending: () -> Unit,
    onConfirmProposal: () -> Unit,
    onRejectProposal: () -> Unit,
    onSelectVoice: (TtsVoiceItem) -> Unit,
    onPreviewVoice: (TtsVoiceItem) -> Unit,
    onDownloadAndroidVoices: () -> Unit,
    onRefreshVoices: () -> Unit,
    onDownloadSttPack: (String) -> Unit,
    onOpenVoiceSettings: () -> Unit,
    onClearVoiceError: () -> Unit,
    onClearJournal: () -> Unit,
    onWarmPhraseCache: () -> Unit = {},
    micMuted: Boolean = false,
    onToggleMicMute: (() -> Unit)? = null,
    threads: List<ChatThreadEntity> = emptyList(),
    activeThreadId: Long = 1L,
    onSelectThread: (Long) -> Unit = {},
    onCreateThread: () -> Unit = {},
    onRenameThread: (Long, String) -> Unit = { _, _ -> },
    onDeleteThread: (Long) -> Unit = {},
    minimalistLaunchMode: Boolean = false,
    dailyRitualEnabled: Boolean = true,
    lastUserMood: String = "",
    lastMoodDate: String = "",
    moodHistoryCsv: String = "",
    bargeInAutoEnabled: Boolean = true,
    onToggleAutoBargeIn: (Boolean) -> Unit = {},
    onSelectDailyMood: (DailyMoodOption) -> Unit = {},
    onShareText: (String) -> Unit = {},
    activeNoteCount: Int = 0,
    ttsSpeechRate: Float = 1.0f,
    ttsPitch: Float = 1.0f,
    onTtsRateChange: (Float) -> Unit = {},
    onTtsPitchChange: (Float) -> Unit = {},
    onOpenLinkedNote: (Long) -> Unit = {},
    onOpenNewNote: () -> Unit = {},
    onOpenMemoryAudit: () -> Unit = {},
    onCreateTemplateNote: (QuickActionItem) -> Unit = {},
    dictationState: DictationState = DictationState(),
    onStopDictation: () -> Unit = {},
    aiRoutingMode: AiRoutingMode = AiRoutingMode.LOCAL,
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var draft by remember { mutableStateOf("") }
    var showVoiceLibrary by remember { mutableStateOf(false) }
    var showQuickActions by remember { mutableStateOf(false) }
    var showDebugSheet by remember { mutableStateOf(false) }
    var showCompanionProfile by remember { mutableStateOf(false) }
    var showThreadsSheet by remember { mutableStateOf(false) }
    var pendingInteractiveStart by remember { mutableStateOf(false) }
    val todayKey = remember(journalEntries.size, lastMoodDate) {
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
    }
    fun executeQuickAction(item: QuickActionItem) {
        when (item.kind) {
            QuickActionKind.SEND_PROMPT -> onSendText(item.prompt(isArabic))
            QuickActionKind.OPEN_NEW_NOTE -> onOpenNewNote()
            QuickActionKind.OPEN_VOICE_LIBRARY -> showVoiceLibrary = true
            QuickActionKind.OPEN_MEMORY_AUDIT -> onOpenMemoryAudit()
            QuickActionKind.CREATE_TEMPLATE_NOTE -> onCreateTemplateNote(item)
        }
    }
    val listState = rememberLazyListState()
    val companionInitial = remember(assistantName) {
        assistantName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "M"
    }
    val friendshipRank = remember(totalExchanges, learnedFactsCount, streakDays) {
        FriendCompanionHelper.computeFriendshipRank(totalExchanges, learnedFactsCount, streakDays)
    }

    val audioPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            if (pendingInteractiveStart) {
                pendingInteractiveStart = false
                onOpenLiveMode()
            } else {
                onStartListening()
            }
        } else {
            pendingInteractiveStart = false
        }
    }

    fun launchWithMicPermission(interactiveMode: Boolean, block: () -> Unit) {
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (hasMic) {
            block()
        } else {
            pendingInteractiveStart = interactiveMode
            audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(journalEntries.size, streamingReply) {
        val target = journalEntries.size + (if (streamingReply != null) 1 else 0)
        if (target > 0) {
            listState.animateScrollToItem(target - 1)
        }
    }

    val isVoiceActive = voiceState.isListening || voiceState.isSpeaking || isGenerating
    val pulseTransition = rememberInfiniteTransition(label = "chatPulse")
    val livePulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 680, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "avatarPulse",
    )

    if (interactiveVoiceOpen) {
        BackHandler {
            onCloseLiveMode()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.Center)
                .imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Minimalist ChatGPT-style Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Threads list + quick new chat
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { showThreadsSheet = true },
                        modifier = Modifier.testTag("open_threads_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Forum,
                            contentDescription = if (isArabic) "المحادثات" else "Discussions",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    IconButton(
                        onClick = onCreateThread,
                        modifier = Modifier.testTag("new_chat_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AddCircleOutline,
                            contentDescription = if (isArabic) "محادثة جديدة" else "Nouvelle discussion",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // Center Interactive Companion Pill (opens CompanionProfileSheet to rename, mood, friend stats)
                Surface(
                    onClick = { showCompanionProfile = true },
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier.testTag("header_companion_pill"),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier
                                .size(28.dp)
                                .scale(if (isVoiceActive) livePulseScale else 1f),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = companionInitial,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.Start) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = assistantName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowDown,
                                    contentDescription = if (isArabic) "ملف الصديق وتغيير الاسم" else "Profil compagnon et renommer",
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            val modeSubtitle = when {
                                voiceState.isListening -> if (isArabic) "يستمع…" else "À l’écoute…"
                                voiceState.isSpeaking -> if (isArabic) "يتحدث…" else "En train de parler…"
                                isGenerating -> if (isArabic) "يفكر…" else "Réflexion…"
                                llmState is LlmEngineState.Ready -> llmState.modelName
                                llmState is LlmEngineState.Loading -> if (isArabic) "تحميل…" else "Chargement…"
                                else -> if (isArabic) companionMood.statusAr else companionMood.statusFr
                            }
                            AnimatedContent(
                                targetState = modeSubtitle,
                                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                                label = "headerSubtitle",
                            ) { label ->
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (aiRoutingMode != AiRoutingMode.LOCAL) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.testTag("header_cloud_mode_badge"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Cloud,
                                        contentDescription = if (isArabic) "وضع سحابي" else "Mode Cloud",
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Text(
                                        text = if (aiRoutingMode == AiRoutingMode.HYBRID) {
                                            if (isArabic) "هجين" else "Hybride"
                                        } else {
                                            if (isArabic) "سحابة" else "Cloud"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }

                // Right actions: Mic Mute + Debug + Interactive Voice Mode
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onToggleMicMute != null) {
                        IconButton(
                            onClick = onToggleMicMute,
                            modifier = Modifier.testTag("toggle_mic_mute_button"),
                        ) {
                            Icon(
                                imageVector = if (micMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                                contentDescription = if (micMuted) {
                                    if (isArabic) "تفعيل الميكروفون" else "Réactiver le micro"
                                } else {
                                    if (isArabic) "كتم الميكروفون" else "Couper le micro"
                                },
                                tint = if (micMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    IconButton(
                        onClick = { showDebugSheet = true },
                        modifier = Modifier.testTag("open_debug_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.BugReport,
                            contentDescription = if (isArabic) "التشخيص" else "Diagnostic",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = {
                            launchWithMicPermission(interactiveMode = true) {
                                onOpenLiveMode()
                            }
                        },
                        modifier = Modifier.testTag("open_interactive_mode_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.RecordVoiceOver,
                            contentDescription = if (isArabic) "الوضع الصوتي التفاعلي" else "Mode vocal interactif",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            // Conversation Feed
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                if (!journalEnabled) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = if (isArabic) "سجل المحادثة متوقف" else "Conversation éphémère",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (isArabic) {
                                "لا يتم حفظ الرسائل في السجل. يمكنك تفعيله من الإعدادات."
                            } else {
                                "Les échanges ne sont pas enregistrés. Tu peux réactiver l’historique dans Réglages."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        ephemeralReply?.let { reply ->
                            Spacer(modifier = Modifier.height(20.dp))
                            AssistantEditorialMessage(
                                assistantName = assistantName,
                                text = reply,
                                source = "Local",
                                isStreaming = false,
                                isArabic = isArabic,
                                onReplay = { onReplayMessage(reply) },
                                onCopy = {
                                    clipboard.setText(AnnotatedString(reply))
                                    onShowFeedback(if (isArabic) "تم النسخ." else "Réponse copiée.")
                                },
                                onSaveNote = { onSaveMessageAsNote(reply) },
                                onShare = { onShareText(reply) },
                            )
                        }
                    }
                } else if (journalEntries.isEmpty() && streamingReply == null) {
                    if (minimalistLaunchMode) {
                        // Ultra-fast minimalist launch view: pure greeting + giant voice orb
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Surface(
                                onClick = {
                                    launchWithMicPermission(interactiveMode = true) {
                                        onOpenLiveMode()
                                    }
                                },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier
                                    .size(124.dp)
                                    .scale(if (isVoiceActive) livePulseScale else 1f)
                                    .testTag("minimalist_voice_orb"),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.GraphicEq,
                                        contentDescription = if (isArabic) "تحدث الآن" else "Parler maintenant",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(54.dp),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(22.dp))
                            val hiName = userDisplayName.trim().takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
                            Text(
                                text = if (isArabic) "أهلاً$hiName · $assistantName" else "Salut$hiName · $assistantName",
                                style = MaterialTheme.typography.headlineMedium,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (isArabic) "المس الدائرة وتحدث فوراً" else "Touche l’orbe pour parler instantanément",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    } else {
                        // ChatGPT-inspired airy welcome screen + Daily Mood Ritual
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Surface(
                                onClick = { showCompanionProfile = true },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier
                                    .size(64.dp)
                                    .testTag("welcome_companion_avatar"),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = companionInitial,
                                        style = MaterialTheme.typography.headlineLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            val welcomeTitle = if (isArabic) {
                                val hiName = userDisplayName.trim().takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
                                "مرحباً$hiName، أنا $assistantName"
                            } else {
                                val hiName = userDisplayName.trim().takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
                                "Salut$hiName, je suis $assistantName"
                            }
                            Text(
                                text = welcomeTitle,
                                style = MaterialTheme.typography.headlineMedium,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (isArabic) {
                                    "${friendshipRank.titleAr} · ${companionMood.statusAr}"
                                } else {
                                    "${friendshipRank.titleFr} · ${companionMood.statusFr}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )

                            if (dailyRitualEnabled && lastMoodDate != todayKey) {
                                Spacer(modifier = Modifier.height(14.dp))
                                DailyMoodRitualCard(
                                    assistantName = assistantName,
                                    userName = userDisplayName,
                                    lastMoodKey = lastUserMood,
                                    moodHistoryCsv = moodHistoryCsv,
                                    isArabic = isArabic,
                                    onSelectMood = onSelectDailyMood,
                                )
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            val suggestions = if (isArabic) {
                                listOf(
                                    "مؤقت 5 دقائق",
                                    "أضف حليب إلى قائمة التسوق",
                                    "حفزني بكلمة حلوة",
                                    "احكي لي نكتة",
                                    "افتح الكاميرا",
                                    "منبه الساعة 7:30",
                                )
                            } else {
                                listOf(
                                    "Minuteur 5 minutes",
                                    "Ajoute lait à ma liste de courses",
                                    "Motive-moi",
                                    "Raconte-moi une blague",
                                    "Ouvre l'appareil photo",
                                    "Alarme à 7h30",
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                maxItemsInEachRow = 2,
                            ) {
                                suggestions.forEach { sample ->
                                    Surface(
                                        onClick = { onSendText(sample) },
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        modifier = Modifier
                                            .widthIn(min = 140.dp, max = 240.dp)
                                            .border(
                                                width = 1.dp,
                                                color = MaterialTheme.colorScheme.outlineVariant,
                                                shape = RoundedCornerShape(16.dp),
                                            ),
                                    ) {
                                        Text(
                                            text = sample,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))
                            OutlinedButton(
                                onClick = { showVoiceLibrary = true },
                                modifier = Modifier.testTag("empty_voice_library_button"),
                            ) {
                                Icon(Icons.Filled.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(if (isArabic) "مكتبة الأصوات واللغات" else "Bibliothèque des voix")
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(journalEntries, key = { it.id }) { entry ->
                            if (entry.speaker == "USER") {
                                UserMessagePill(text = entry.text)
                            } else {
                                AssistantEditorialMessage(
                                    assistantName = assistantName,
                                    text = entry.text,
                                    source = entry.source,
                                    linkedNoteId = entry.linkedNoteId,
                                    isStreaming = false,
                                    isArabic = isArabic,
                                    onReplay = { onReplayMessage(entry.text) },
                                    onCopy = {
                                        clipboard.setText(AnnotatedString(entry.text))
                                        onShowFeedback(if (isArabic) "تم النسخ." else "Réponse copiée.")
                                    },
                                    onSaveNote = { onSaveMessageAsNote(entry.text) },
                                    onShare = { onShareText(entry.text) },
                                    onOpenLinkedNote = onOpenLinkedNote,
                                )
                            }
                        }
                        if (streamingReply != null) {
                            item(key = "streaming_reply") {
                                AssistantEditorialMessage(
                                    assistantName = assistantName,
                                    text = streamingReply.ifEmpty { "…" },
                                    source = if (aiRoutingMode == AiRoutingMode.API) "Cloud" else (llmState as? LlmEngineState.Ready)?.modelName ?: "Express",
                                    isStreaming = true,
                                    isArabic = isArabic,
                                    onReplay = null,
                                    onCopy = null,
                                    onSaveNote = null,
                                    onShare = null,
                                )
                            }
                        }
                    }
                }
            }

            // Pending confirmation card
            AnimatedVisibility(visible = pendingAction != null) {
                pendingAction?.let { action ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = when (action) {
                                    is PendingAction.ConfirmReminder -> if (isArabic) {
                                        "تأكيد التذكير « ${action.title} » في ${action.formattedDateFr}؟"
                                    } else {
                                        "Confirmer le rappel « ${action.title} » pour ${action.formattedDateFr} ?"
                                    }
                                    is PendingAction.ConfirmDelete -> if (isArabic) {
                                        "نقل « ${action.noteTitle} » إلى سلة المهملات؟"
                                    } else {
                                        "Déplacer « ${action.noteTitle} » dans la corbeille ?"
                                    }
                                    is PendingAction.NameDictation -> if (isArabic) {
                                        "تسمية الإملاء؟ قل اسماً أو اضغط تلقائي (« ${action.suggestedTitle} »)"
                                    } else {
                                        "Nommer la dictée ? Dis un nom ou touche Auto (« ${action.suggestedTitle} »)"
                                    }
                                    is PendingAction.ConfirmCall -> if (isArabic) {
                                        "تأكيد فتح الاتصال بـ ${action.display}؟"
                                    } else {
                                        "Confirmer l’ouverture de l’appel vers ${action.display} ?"
                                    }
                                    is PendingAction.ConfirmSms -> if (isArabic) {
                                        "تأكيد فتح مسودة رسالة إلى ${action.target.ifBlank { "الرسائل" }}؟"
                                    } else {
                                        "Confirmer l’ouverture du brouillon SMS vers ${action.target.ifBlank { "un contact" }} ?"
                                    }
                                },
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = onConfirmPending,
                                    colors = if (action is PendingAction.ConfirmDelete) {
                                        ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                                    } else {
                                        ButtonDefaults.buttonColors()
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("pending_confirm_button"),
                                ) {
                                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        when (action) {
                                            is PendingAction.NameDictation -> if (isArabic) "تلقائي" else "Auto"
                                            else -> if (isArabic) "نعم" else "Oui"
                                        }
                                    )
                                }
                                OutlinedButton(
                                    onClick = onCancelPending,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("pending_cancel_button"),
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (isArabic) "لا" else "Non")
                                }
                            }
                        }
                    }
                }
            }

            // Active continuous dictation banner ("dicter" ... "arrête dicter")
            AnimatedVisibility(visible = dictationState.isActive) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("active_dictation_banner"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isArabic) {
                                    "وضع الإملاء نشط · ${dictationState.wordCount} كلمة"
                                } else {
                                    "Dictée en cours · ${dictationState.wordCount} mot(s)"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = dictationState.combinedText.takeLast(80).ifBlank {
                                    if (isArabic) "تحدّث الآن أو قل « أوقف الإملاء »" else "Parle maintenant ou dis « arrête dicter »"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Button(
                            onClick = onStopDictation,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("stop_dictation_button"),
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isArabic) "إنهاء" else "Arrêter")
                        }
                    }
                }
            }

            // Smart save proposal card
            AnimatedVisibility(visible = saveProposal != null) {
                saveProposal?.let { prop ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = if (isArabic) {
                                    "هل تريد أن أحفظ هذا؟ (${prop.reasonFr})"
                                } else {
                                    "Tu veux que je le garde ? (${prop.reasonFr})"
                                },
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = "« ${prop.title} » · ${prop.category}" +
                                    (prop.formattedReminderFr?.let {
                                        if (isArabic) " · تذكير: $it" else " · Rappel : $it"
                                    } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = onConfirmProposal,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("proposal_confirm_button"),
                                ) {
                                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (isArabic) "حفظ" else "Garder")
                                }
                                OutlinedButton(
                                    onClick = onRejectProposal,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("proposal_reject_button"),
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (isArabic) "لا" else "Non")
                                }
                            }
                        }
                    }
                }
            }

            // Live partial transcript or subtle error pill
            AnimatedVisibility(visible = voiceState.partialTranscript.isNotBlank() || !voiceState.statusMessage.isNullOrBlank()) {
                val msg = if (voiceState.partialTranscript.isNotBlank()) {
                    "« ${voiceState.partialTranscript} »"
                } else {
                    voiceState.statusMessage.orEmpty()
                }
                val isErr = voiceState.partialTranscript.isBlank() && !voiceState.statusMessage.isNullOrBlank()
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isErr) {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                    } else {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                    },
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clickable { if (isErr) onClearVoiceError() },
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        fontStyle = if (!isErr) FontStyle.Italic else FontStyle.Normal,
                        color = if (isErr) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }

            // Quick Actions Strip (interconnecting Chat, Notes, Voice Library & System Shortcuts)
            if (!minimalistLaunchMode && pendingAction == null && saveProposal == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        onClick = { showQuickActions = true },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                        modifier = Modifier.testTag("open_quick_actions_library"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Bolt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = if (isArabic) "المكتبة" else "Actions",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                    QuickActionsCatalog.stripShortcuts().forEach { shortcut ->
                        Surface(
                            onClick = { executeQuickAction(shortcut) },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.testTag("quick_strip_${shortcut.id}"),
                        ) {
                            Text(
                                text = shortcut.title(isArabic),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }

            // ChatGPT-style Floating Pill Composer
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .border(
                        width = 1.dp,
                        color = if (voiceState.isListening) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                        shape = RoundedCornerShape(28.dp),
                    ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 8.dp),
                    ) {
                        if (draft.isEmpty()) {
                            Text(
                                text = if (voiceState.isListening) {
                                    if (isArabic) "أستمع إليك…" else "Je t’écoute…"
                                } else {
                                    if (isArabic) "أرسل رسالة إلى $assistantName…" else "Message à $assistantName…"
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            maxLines = 4,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (draft.isNotBlank()) {
                                        onSendText(draft)
                                        draft = ""
                                    }
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("parler_text_input"),
                        )
                    }

                    // Quick Mic Dictation Button
                    IconButton(
                        onClick = {
                            if (voiceState.isListening) {
                                onStopListening()
                            } else {
                                launchWithMicPermission(interactiveMode = false) {
                                    onStartListening()
                                }
                            }
                        },
                        modifier = Modifier.testTag("parler_mic_button"),
                    ) {
                        Icon(
                            imageVector = if (voiceState.isListening) Icons.Filled.Stop else Icons.Filled.Mic,
                            contentDescription = if (isArabic) "إملاء صوتي" else "Dictée vocale",
                            tint = if (voiceState.isListening) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }

                    // Primary Action: Stop (when busy) | Send (when typing) | ChatGPT Voice Orb Button (when empty)
                    val isBusy = isGenerating || voiceState.isSpeaking
                    Surface(
                        onClick = {
                            when {
                                isBusy -> {
                                    if (isGenerating) onStopGeneration() else onInterruptSpeakingAndListen()
                                }
                                draft.isNotBlank() -> {
                                    onSendText(draft)
                                    draft = ""
                                }
                                else -> {
                                    launchWithMicPermission(interactiveMode = true) {
                                        onOpenLiveMode()
                                    }
                                }
                            }
                        },
                        shape = CircleShape,
                        color = when {
                            isBusy -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.primary
                        },
                        contentColor = when {
                            isBusy -> MaterialTheme.colorScheme.onError
                            else -> MaterialTheme.colorScheme.onPrimary
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .scale(if (isBusy || voiceState.isListening) livePulseScale else 1f)
                            .testTag("big_voice_button"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = when {
                                    isBusy -> Icons.Filled.Stop
                                    draft.isNotBlank() -> Icons.AutoMirrored.Filled.Send
                                    else -> Icons.Filled.GraphicEq
                                },
                                contentDescription = when {
                                    isBusy -> if (isArabic) "إيقاف / مقاطعة" else "Arrêter ou interrompre"
                                    draft.isNotBlank() -> if (isArabic) "إرسال" else "Envoyer"
                                    else -> if (isArabic) "الوضع التفاعلي" else "Mode vocal interactif"
                                },
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
        }

        // Full-screen ChatGPT Interactive Voice Mode Overlay
        AnimatedVisibility(
            visible = interactiveVoiceOpen,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            val lastMemoReply = journalEntries.lastOrNull { it.speaker == "MEMO" }?.text ?: ephemeralReply
            val engineBadge = when (llmState) {
                is LlmEngineState.Ready -> "${llmState.modelName} · ${voiceState.activeSttModeLabel}"
                is LlmEngineState.Loading -> if (isArabic) "جاري تحميل النموذج…" else "Chargement du modèle…"
                else -> voiceState.activeSttModeLabel
            }
            InteractiveVoiceOverlay(
                assistantName = assistantName,
                voiceState = voiceState,
                isGenerating = isGenerating,
                streamingReply = streamingReply,
                lastReply = lastMemoReply,
                lastUserTranscript = lastLiveUserText,
                engineBadgeLabel = engineBadge,
                isPaused = isLivePaused,
                isPausedBySilence = isLivePausedBySilence,
                sessionExchangeCount = liveSessionExchangeCount,
                handsFreeEnabled = handsFreeEnabled,
                bargeInAutoEnabled = bargeInAutoEnabled,
                isArabic = isArabic,
                onToggleHandsFree = onToggleHandsFree,
                onToggleAutoBargeIn = onToggleAutoBargeIn,
                onTogglePause = onToggleLivePause,
                onTapOrb = {
                    when {
                        isGenerating || voiceState.isSpeaking -> onInterruptSpeakingAndListen()
                        isLivePaused -> onToggleLivePause()
                        voiceState.isListening -> onToggleLivePause()
                        else -> launchWithMicPermission(interactiveMode = true) { onStartListening() }
                    }
                },
                onOpenVoiceLibrary = { showVoiceLibrary = true },
                onSaveLastReply = { reply ->
                    onSaveMessageAsNote(reply)
                    onShowFeedback(if (isArabic) "تم الحفظ في الملاحظات." else "Réponse enregistrée en fiche.")
                },
                onClose = onCloseLiveMode,
            )
        }
    }

    if (showQuickActions) {
        QuickActionsLibrarySheet(
            isArabic = isArabic,
            assistantName = assistantName,
            onDismiss = { showQuickActions = false },
            onSelectAction = ::executeQuickAction,
        )
    }

    if (showVoiceLibrary) {
        VoiceLibrarySheet(
            voiceState = voiceState,
            isArabic = isArabic,
            assistantName = assistantName,
            ttsSpeechRate = ttsSpeechRate,
            ttsPitch = ttsPitch,
            onTtsRateChange = onTtsRateChange,
            onTtsPitchChange = onTtsPitchChange,
            onDismiss = { showVoiceLibrary = false },
            onSelectVoice = onSelectVoice,
            onPreviewVoice = onPreviewVoice,
            onDownloadAndroidVoices = onDownloadAndroidVoices,
            onRefreshVoices = onRefreshVoices,
            onDownloadSttPack = onDownloadSttPack,
            onOpenVoiceInputSettings = onOpenVoiceSettings,
        )
    }

    if (showCompanionProfile) {
        CompanionProfileSheet(
            assistantName = assistantName,
            userDisplayName = userDisplayName,
            companionMood = companionMood,
            totalExchanges = totalExchanges,
            streakDays = streakDays,
            learnedFactsCount = learnedFactsCount,
            isArabic = isArabic,
            onDismiss = { showCompanionProfile = false },
            onRenameAssistant = onRenameAssistant,
            onUserDisplayNameChange = onUserDisplayNameChange,
            onMoodSelected = onMoodSelected,
            onTriggerFriendAction = onSendText,
            onOpenVoiceLibrary = { showVoiceLibrary = true },
        )
    }

    if (showThreadsSheet) {
        ThreadsSheet(
            threads = threads,
            activeThreadId = activeThreadId,
            assistantName = assistantName,
            isArabic = isArabic,
            onDismiss = { showThreadsSheet = false },
            onSelectThread = onSelectThread,
            onCreateThread = onCreateThread,
            onRenameThread = onRenameThread,
            onDeleteThread = onDeleteThread,
        )
    }

    if (showDebugSheet) {
        DebugDiagnosticsSheet(
            voiceState = voiceState,
            llmState = llmState,
            isArabic = isArabic,
            assistantName = assistantName,
            activeNoteCount = activeNoteCount,
            threadsCount = threads.size,
            onDismiss = { showDebugSheet = false },
            onTestTts = {
                val sample = if (isArabic) {
                    "مرحباً، أنا $assistantName. الصوت يعمل بسرعة ممتازة."
                } else {
                    "Bonjour, je suis $assistantName. La voix est prête et rapide."
                }
                onReplayMessage(sample)
            },
            onTestStt = {
                showDebugSheet = false
                launchWithMicPermission(interactiveMode = false) { onStartListening() }
            },
            onWarmPhraseCache = onWarmPhraseCache,
            onLogsCopied = {
                onShowFeedback(if (isArabic) "تم نسخ سجل التشخيص." else "Logs copiés dans le presse-papiers.")
            },
        )
    }
}

@Composable
private fun UserMessagePill(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.widthIn(max = 310.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
            )
        }
    }
}

@Composable
private fun AssistantEditorialMessage(
    assistantName: String,
    text: String,
    source: String,
    linkedNoteId: Long? = null,
    isStreaming: Boolean,
    isArabic: Boolean,
    onReplay: (() -> Unit)?,
    onCopy: (() -> Unit)?,
    onSaveNote: (() -> Unit)?,
    onShare: (() -> Unit)? = null,
    onOpenLinkedNote: ((Long) -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(30.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = assistantName,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            val isCloudSource = source.startsWith("Cloud", ignoreCase = true) ||
                source.startsWith("En ligne", ignoreCase = true) ||
                source.contains("سحابة") ||
                source.contains("عبر الإنترنت")
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = assistantName,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                if (isCloudSource) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.testTag("message_cloud_badge"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Cloud,
                                contentDescription = if (isArabic) "رد من السحابة" else "Réponse depuis le cloud",
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = source,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                } else {
                    Text(
                        text = if (isStreaming) "• …" else "• $source",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (isStreaming && text != "…") "$text ▍" else text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (!isStreaming && (onReplay != null || onCopy != null || onSaveNote != null || (linkedNoteId != null && onOpenLinkedNote != null))) {
                Row(
                    modifier = Modifier.padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onReplay != null) {
                        IconButton(onClick = onReplay) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = if (isArabic) "استماع" else "Écouter",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (onCopy != null) {
                        IconButton(onClick = onCopy) {
                            Icon(
                                imageVector = Icons.Filled.ContentCopy,
                                contentDescription = if (isArabic) "نسخ" else "Copier",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (onSaveNote != null) {
                        IconButton(onClick = onSaveNote) {
                            Icon(
                                imageVector = Icons.Filled.BookmarkAdd,
                                contentDescription = if (isArabic) "حفظ كملاحظة" else "Garder en fiche",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (onShare != null) {
                        IconButton(onClick = onShare) {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = if (isArabic) "مشاركة" else "Partager",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (linkedNoteId != null && onOpenLinkedNote != null) {
                        Surface(
                            onClick = { onOpenLinkedNote(linkedNoteId) },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                            modifier = Modifier.testTag("open_linked_note_$linkedNoteId"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.StickyNote2,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = if (isArabic) "عرض الملاحظة" else "Voir la fiche",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
