package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RecordVoiceOver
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
import com.example.data.JournalEntryEntity
import com.example.domain.PendingAction
import com.example.domain.SaveProposal
import com.example.llm.LlmEngineState
import com.example.ui.components.DebugDiagnosticsSheet
import com.example.ui.components.InteractiveVoiceOverlay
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
    personalityStyle: String = "Chaleureux & concis",
    fastAnswerMode: Boolean = true,
    isArabic: Boolean = false,
    onSetInteractiveVoiceOpen: (Boolean) -> Unit,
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
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var draft by remember { mutableStateOf("") }
    var showVoiceLibrary by remember { mutableStateOf(false) }
    var showDebugSheet by remember { mutableStateOf(false) }
    var pendingInteractiveStart by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val audioPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            if (pendingInteractiveStart) {
                pendingInteractiveStart = false
                onSetInteractiveVoiceOpen(true)
                onToggleHandsFree(true)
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

    if (interactiveVoiceOpen) {
        BackHandler {
            onSetInteractiveVoiceOpen(false)
            onStopListening()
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
                // New chat / clear quick icon
                IconButton(
                    onClick = onClearJournal,
                    enabled = journalEntries.isNotEmpty(),
                    modifier = Modifier.testTag("new_chat_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.AddCircleOutline,
                        contentDescription = if (isArabic) "محادثة جديدة" else "Nouvelle conversation",
                        tint = if (journalEntries.isNotEmpty()) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                        },
                    )
                }

                // Center Assistant & Voice Pill (opens Voice Library)
                Surface(
                    onClick = { showVoiceLibrary = true },
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.testTag("header_voice_pill"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = assistantName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        val modeSubtitle = when (llmState) {
                            is LlmEngineState.Ready -> llmState.modelName
                            is LlmEngineState.Loading -> if (isArabic) "تحميل…" else "Chargement…"
                            else -> if (isArabic) {
                                if (fastAnswerMode) "سريع" else "صوتي"
                            } else {
                                if (fastAnswerMode) "Express" else "Vocal"
                            }
                        }
                        Text(
                            text = modeSubtitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowDown,
                            contentDescription = if (isArabic) "مكتبة الأصوات" else "Bibliothèque des voix",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // Right actions: Debug + Interactive Voice Mode
                Row(verticalAlignment = Alignment.CenterVertically) {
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
                                onSetInteractiveVoiceOpen(true)
                                if (!voiceState.isListening && !voiceState.isSpeaking && !isGenerating) {
                                    onStartListening()
                                }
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
                            )
                        }
                    }
                } else if (journalEntries.isEmpty() && streamingReply == null) {
                    // ChatGPT-inspired airy welcome screen
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(62.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = if (isArabic) "مرحباً، كيف أساعدك اليوم؟" else "Comment puis-je t’aider ?",
                            style = MaterialTheme.typography.headlineMedium,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "$personalityStyle • ${voiceState.activeSttModeLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(22.dp))

                        val suggestions = if (isArabic) {
                            listOf(
                                "افتح الكاميرا",
                                "ابحث في جوجل عن طقس الغد",
                                "سجل شراء الخبز",
                                "كم الساعة؟",
                            )
                        } else {
                            listOf(
                                "Ouvre l'appareil photo",
                                "Cherche sur le web le train pour Paris",
                                "Note ça : acheter du pain",
                                "Rappelle-moi demain à 10h",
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

                        Spacer(modifier = Modifier.height(18.dp))
                        OutlinedButton(
                            onClick = { showVoiceLibrary = true },
                            modifier = Modifier.testTag("empty_voice_library_button"),
                        ) {
                            Icon(Icons.Filled.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (isArabic) "مكتبة الأصوات واللغات" else "Bibliothèque des voix")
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
                                    isStreaming = false,
                                    isArabic = isArabic,
                                    onReplay = { onReplayMessage(entry.text) },
                                    onCopy = {
                                        clipboard.setText(AnnotatedString(entry.text))
                                        onShowFeedback(if (isArabic) "تم النسخ." else "Réponse copiée.")
                                    },
                                    onSaveNote = { onSaveMessageAsNote(entry.text) },
                                )
                            }
                        }
                        if (streamingReply != null) {
                            item(key = "streaming_reply") {
                                AssistantEditorialMessage(
                                    assistantName = assistantName,
                                    text = streamingReply.ifEmpty { "…" },
                                    source = (llmState as? LlmEngineState.Ready)?.modelName ?: "Express",
                                    isStreaming = true,
                                    isArabic = isArabic,
                                    onReplay = null,
                                    onCopy = null,
                                    onSaveNote = null,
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
                                    is PendingAction.ConfirmReminder ->
                                        "Confirmer le rappel « ${action.title} » pour ${action.formattedDateFr} ?"
                                    is PendingAction.ConfirmDelete ->
                                        "Déplacer « ${action.noteTitle} » dans la corbeille ?"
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
                                    Text(if (isArabic) "نعم" else "Oui")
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
                                text = "Tu veux que je le garde ? (${prop.reasonFr})",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = "« ${prop.title} » · ${prop.category}" +
                                    (prop.formattedReminderFr?.let { " · Rappel : $it" } ?: ""),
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
                                        onSetInteractiveVoiceOpen(true)
                                        onToggleHandsFree(true)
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
            InteractiveVoiceOverlay(
                assistantName = assistantName,
                voiceState = voiceState,
                isGenerating = isGenerating,
                streamingReply = streamingReply,
                lastReply = lastMemoReply,
                handsFreeEnabled = handsFreeEnabled,
                isArabic = isArabic,
                onToggleHandsFree = onToggleHandsFree,
                onTapOrb = {
                    when {
                        isGenerating -> onInterruptSpeakingAndListen()
                        voiceState.isSpeaking -> onInterruptSpeakingAndListen()
                        voiceState.isListening -> onStopListening()
                        else -> launchWithMicPermission(interactiveMode = true) { onStartListening() }
                    }
                },
                onOpenVoiceLibrary = { showVoiceLibrary = true },
                onClose = {
                    onSetInteractiveVoiceOpen(false)
                    onStopListening()
                },
            )
        }
    }

    if (showVoiceLibrary) {
        VoiceLibrarySheet(
            voiceState = voiceState,
            isArabic = isArabic,
            assistantName = assistantName,
            onDismiss = { showVoiceLibrary = false },
            onSelectVoice = onSelectVoice,
            onPreviewVoice = onPreviewVoice,
            onDownloadAndroidVoices = onDownloadAndroidVoices,
            onRefreshVoices = onRefreshVoices,
            onDownloadSttPack = onDownloadSttPack,
            onOpenVoiceInputSettings = onOpenVoiceSettings,
        )
    }

    if (showDebugSheet) {
        DebugDiagnosticsSheet(
            voiceState = voiceState,
            llmState = llmState,
            isArabic = isArabic,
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
    isStreaming: Boolean,
    isArabic: Boolean,
    onReplay: (() -> Unit)?,
    onCopy: (() -> Unit)?,
    onSaveNote: (() -> Unit)?,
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = assistantName,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (isStreaming) "• …" else "• $source",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (isStreaming && text != "…") "$text ▍" else text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (!isStreaming && (onReplay != null || onCopy != null || onSaveNote != null)) {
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
                }
            }
        }
    }
}
