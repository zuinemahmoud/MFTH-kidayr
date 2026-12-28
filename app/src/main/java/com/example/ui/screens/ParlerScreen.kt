package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.JournalEntryEntity
import com.example.domain.FrenchDateParser
import com.example.domain.PendingAction
import com.example.domain.SaveProposal
import com.example.llm.LlmEngineState
import com.example.ui.components.LocalStatusBadge
import com.example.voice.OfflinePackStatus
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
    assistantName: String = "Mémo",
    personalityStyle: String = "Chaleureux & concis",
    fastAnswerMode: Boolean = true,
    isArabic: Boolean = false,
    onToggleHandsFree: (Boolean) -> Unit,
    onSendText: (String) -> Unit,
    onStartListening: () -> Unit,
    onStopListening: () -> Unit,
    onInterruptSpeakingAndListen: () -> Unit,
    onStopGeneration: () -> Unit,
    onReplayMessage: (String) -> Unit,
    onConfirmPending: () -> Unit,
    onCancelPending: () -> Unit,
    onConfirmProposal: () -> Unit,
    onRejectProposal: () -> Unit,
    onDownloadFrenchPack: () -> Unit,
    onOpenVoiceSettings: () -> Unit,
    onClearVoiceError: () -> Unit,
) {
    val context = LocalContext.current
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    val audioPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            onStartListening()
        }
    }

    LaunchedEffect(journalEntries.size) {
        if (journalEntries.isNotEmpty()) {
            listState.animateScrollToItem(journalEntries.size - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 680.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = assistantName,
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = when (llmState) {
                        is LlmEngineState.Ready -> "$personalityStyle • ${llmState.modelName}"
                        is LlmEngineState.Loading -> if (isArabic) "جاري تحميل: ${llmState.modelName}…" else "Chargement : ${llmState.modelName}…"
                        is LlmEngineState.ReleasedLowMemory -> if (isArabic) "تم تحرير النموذج (ذاكرة منخفضة)" else "Modèle libéré (mémoire faible)"
                        else -> "$personalityStyle • ${
                            if (isArabic) {
                                if (fastAnswerMode) "إجابات سريعة" else "رفيق صوتي"
                            } else {
                                if (fastAnswerMode) "Réponses express" else "Compagnon vocal"
                            }
                        }"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LocalStatusBadge(
                label = if (isArabic) {
                    if (llmState is LlmEngineState.Ready) "محلي • ذكاء" else "محلي"
                } else {
                    if (llmState is LlmEngineState.Ready) "Local • IA" else "Local"
                }
            )
        }

        // Honest offline speech pack banner (only when missing/unavailable)
        AnimatedVisibility(
            visible = voiceState.frenchPackStatus == OfflinePackStatus.MISSING_CAN_DOWNLOAD ||
                voiceState.frenchPackStatus == OfflinePackStatus.UNAVAILABLE_ON_DEVICE ||
                voiceState.frenchPackStatus == OfflinePackStatus.DOWNLOADING,
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = if (voiceState.frenchPackStatus == OfflinePackStatus.DOWNLOADING) {
                            Icons.Filled.Download
                        } else {
                            Icons.Filled.WarningAmber
                        },
                        contentDescription = null,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isArabic) {
                                when (voiceState.frenchPackStatus) {
                                    OfflinePackStatus.MISSING_CAN_DOWNLOAD -> "حزمة الصوت العربي دون إنترنت غير مثبتة"
                                    OfflinePackStatus.DOWNLOADING -> "جاري تحميل الحزمة العربية…"
                                    else -> "الإملاء دون إنترنت غير متاح"
                                }
                            } else {
                                when (voiceState.frenchPackStatus) {
                                    OfflinePackStatus.MISSING_CAN_DOWNLOAD -> "Pack vocal français hors ligne manquant"
                                    OfflinePackStatus.DOWNLOADING -> "Téléchargement du pack français…"
                                    else -> "Dictée hors ligne indisponible"
                                }
                            },
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Text(
                            text = voiceState.statusMessage
                                ?: if (isArabic) "استخدم لوحة المفاتيح أو ثبّت حزمة اللغة." else "Utilise le clavier ou installe le pack vocal Android.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (voiceState.frenchPackStatus == OfflinePackStatus.MISSING_CAN_DOWNLOAD) {
                        Button(
                            onClick = onDownloadFrenchPack,
                            modifier = Modifier.testTag("download_fr_pack_button"),
                        ) {
                            Text(if (isArabic) "تثبيت" else "Installer")
                        }
                    } else if (voiceState.frenchPackStatus == OfflinePackStatus.UNAVAILABLE_ON_DEVICE) {
                        OutlinedButton(onClick = onOpenVoiceSettings) {
                            Text(if (isArabic) "الإعدادات" else "Réglages")
                        }
                    }
                }
            }
        }

        // Journal / Conversation feed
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
                        text = "Le journal est désactivé",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Tes échanges ne sont pas enregistrés. Tu peux réactiver le journal dans Réglages.",
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ephemeralReply?.let { reply ->
                        Spacer(modifier = Modifier.height(20.dp))
                        JournalBubble(
                            speaker = "MEMO",
                            text = reply,
                            timestamp = System.currentTimeMillis(),
                            source = "Local",
                            onReplay = { onReplayMessage(reply) },
                        )
                    }
                }
            } else if (journalEntries.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = if (isArabic) "قل لي ما تريد أن أتذكره" else "Dis-moi ce que tu veux retenir",
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (isArabic) "كل شيء يبقى على هاتفك، حتى في وضع الطيران." else "Tout reste sur ton téléphone, même en mode avion.",
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val suggestions = if (isArabic) {
                            listOf(
                                "افتح الكاميرا",
                                "ابحث في جوجل عن طقس الغد",
                                "كم الساعة؟",
                                "سجل شراء الخبز",
                                "ملاحظاتي",
                                "مرحباً",
                            )
                        } else {
                            listOf(
                                "Ouvre l'appareil photo",
                                "Cherche sur le web le train pour Paris",
                                "Quelle heure est-il ?",
                                "Note ça : acheter du pain",
                                "Rappelle-moi demain à 10h",
                                "Mes rappels",
                            )
                        }
                        suggestions.forEach { sample ->
                            AssistChip(
                                onClick = { onSendText(sample) },
                                label = { Text(sample) },
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(journalEntries, key = { it.id }) { entry ->
                        JournalBubble(
                            speaker = entry.speaker,
                            text = entry.text,
                            timestamp = entry.timestamp,
                            source = entry.source,
                            onReplay = if (entry.speaker == "MEMO") {
                                { onReplayMessage(entry.text) }
                            } else {
                                null
                            },
                        )
                    }
                    if (streamingReply != null) {
                        item(key = "streaming_reply") {
                            JournalBubble(
                                speaker = "MEMO",
                                text = streamingReply.ifEmpty { "…" },
                                timestamp = System.currentTimeMillis(),
                                source = "Local (${(llmState as? LlmEngineState.Ready)?.modelName ?: "IA"}) • en cours",
                                onReplay = null,
                            )
                        }
                    }
                }
            }
        }

        // Pending confirmation card (reminders & deletions ALWAYS confirm!)
        AnimatedVisibility(visible = pendingAction != null) {
            pendingAction?.let { action ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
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
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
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
                                Text("Oui")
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
                                Text("Non")
                            }
                        }
                    }
                }
            }
        }

        // Smart save proposal card ("Tu veux que je le garde ?")
        AnimatedVisibility(visible = saveProposal != null) {
            saveProposal?.let { prop ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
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
                        Text(
                            text = "Tu peux dire « oui », « non », ou corriger (ex. « mets-le dans Achats »).",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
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
                                Text("Garder")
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
                                Text("Non")
                            }
                        }
                    }
                }
            }
        }

        // Live voice feedback status + big tactile voice button + always-on text input
        Surface(
            tonalElevation = 2.dp,
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (voiceState.partialTranscript.isNotBlank()) {
                    Text(
                        text = "« ${voiceState.partialTranscript} »",
                        style = MaterialTheme.typography.bodyMedium,
                        fontStyle = FontStyle.Italic,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                } else if (voiceState.statusMessage != null && voiceState.frenchPackStatus == OfflinePackStatus.READY) {
                    Text(
                        text = voiceState.statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .clickable { onClearVoiceError() }
                            .padding(bottom = 6.dp),
                    )
                }

                // Big Mic / Interrupt Button
                BigVoiceButton(
                    isListening = voiceState.isListening,
                    isSpeaking = voiceState.isSpeaking || isGenerating,
                    onClick = {
                        when {
                            isGenerating -> onStopGeneration()
                            voiceState.isSpeaking -> onInterruptSpeakingAndListen()
                            voiceState.isListening -> onStopListening()
                            else -> {
                                val hasMic = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO,
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasMic) {
                                    onStartListening()
                                } else {
                                    audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        }
                    },
                )

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (isArabic) {
                        when {
                            isGenerating -> "جاري الرد… اضغط للإيقاف"
                            voiceState.isSpeaking -> "أتحدث… اضغط للمقاطعة"
                            voiceState.isListening -> "أستمع إليك… اضغط للإيقاف"
                            handsFreeEnabled -> "وضع التحدث الحر نشط"
                            else -> "اضغط للتحدث"
                        }
                    } else {
                        when {
                            isGenerating -> "Réponse en cours… appuie pour arrêter"
                            voiceState.isSpeaking -> "Je parle… appuie pour m’interrompre"
                            voiceState.isListening -> "Je t’écoute… appuie pour arrêter"
                            handsFreeEnabled -> "Mains libres actif (micro coupé quand je parle)"
                            else -> "Appuie pour parler"
                        }
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (voiceState.isListening || voiceState.isSpeaking || isGenerating) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )

                Spacer(modifier = Modifier.height(6.dp))
                FilterChip(
                    selected = handsFreeEnabled,
                    onClick = {
                        val next = !handsFreeEnabled
                        if (next) {
                            val hasMic = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasMic) {
                                onToggleHandsFree(true)
                            } else {
                                audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        } else {
                            onToggleHandsFree(false)
                        }
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Hearing,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    label = {
                        Text(
                            if (isArabic) {
                                if (handsFreeEnabled) "التحدث الحر مفعل" else "التحدث الحر"
                            } else {
                                if (handsFreeEnabled) "Mains libres activé" else "Mains libres"
                            }
                        )
                    },
                    modifier = Modifier.testTag("hands_free_chip"),
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Always-available keyboard input
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = {
                            Text(
                                if (isArabic) "اكتب ملاحظة أو أمراً…" else "Écrire un mémo ou une commande…"
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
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
                            .weight(1f)
                            .testTag("parler_text_input"),
                    )
                    IconButton(
                        onClick = {
                            if (draft.isNotBlank()) {
                                onSendText(draft)
                                draft = ""
                            }
                        },
                        enabled = draft.isNotBlank(),
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (draft.isNotBlank()) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant
                            )
                            .testTag("parler_send_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Envoyer",
                            tint = if (draft.isNotBlank()) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BigVoiceButton(
    isListening: Boolean,
    isSpeaking: Boolean,
    onClick: () -> Unit,
) {
    val active = isListening || isSpeaking
    val pulseTransition = rememberInfiniteTransition(label = "voicePulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (active) 1.24f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulseScale",
    )

    Box(
        modifier = Modifier.size(98.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (active) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .scale(pulseScale)
                    .clip(CircleShape)
                    .background(
                        (if (isSpeaking) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary)
                            .copy(alpha = 0.22f)
                    )
            )
        }
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = when {
                isSpeaking -> MaterialTheme.colorScheme.secondary
                isListening -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.primary
            },
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shadowElevation = if (active) 6.dp else 3.dp,
            modifier = Modifier
                .size(76.dp)
                .testTag("big_voice_button"),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = when {
                        isSpeaking -> Icons.Filled.Stop
                        isListening -> Icons.Filled.Stop
                        else -> Icons.Filled.Mic
                    },
                    contentDescription = when {
                        isSpeaking -> "Interrompre la parole"
                        isListening -> "Arrêter l’écoute"
                        else -> "Parler à Mémo"
                    },
                    modifier = Modifier.size(34.dp),
                )
            }
        }
    }
}

@Composable
private fun JournalBubble(
    speaker: String,
    text: String,
    timestamp: Long,
    source: String,
    onReplay: (() -> Unit)?,
) {
    val isUser = speaker == "USER"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 18.dp,
            ),
            color = if (isUser) {
                MaterialTheme.colorScheme.surfaceVariant
            } else {
                MaterialTheme.colorScheme.surface
            },
            modifier = Modifier
                .widthIn(max = 320.dp)
                .then(
                    if (!isUser) {
                        Modifier.border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp),
                        )
                    } else {
                        Modifier
                    }
                ),
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = FrenchDateParser.formatShortDate(timestamp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!isUser) {
                        Text(
                            text = "• $source",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                    if (onReplay != null) {
                        IconButton(
                            onClick = onReplay,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = "Relire à voix haute",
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
