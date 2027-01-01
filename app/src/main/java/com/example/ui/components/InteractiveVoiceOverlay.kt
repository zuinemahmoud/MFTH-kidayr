package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.voice.VoiceUiState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Full-screen dynamic Live Voice Mode with ambient state-reactive gradients,
 * orbiting equalizer bars driven by live mic RMS, smooth spring physics,
 * dual live captions, pause/mute toggle, and resilient one-tap retry.
 */
@Composable
fun InteractiveVoiceOverlay(
    assistantName: String,
    voiceState: VoiceUiState,
    isGenerating: Boolean,
    streamingReply: String?,
    lastReply: String?,
    lastUserTranscript: String = "",
    engineBadgeLabel: String = "",
    isPaused: Boolean = false,
    isPausedBySilence: Boolean = false,
    sessionExchangeCount: Int = 0,
    handsFreeEnabled: Boolean,
    bargeInAutoEnabled: Boolean = true,
    isArabic: Boolean,
    onToggleHandsFree: (Boolean) -> Unit,
    onToggleAutoBargeIn: (Boolean) -> Unit = {},
    onTogglePause: () -> Unit = {},
    onTapOrb: () -> Unit,
    onOpenVoiceLibrary: () -> Unit,
    onSaveLastReply: ((String) -> Unit)? = null,
    onClose: () -> Unit,
) {
    val isSpeaking = voiceState.isSpeaking
    val isListening = voiceState.isListening && !isPaused
    val isThinking = isGenerating && !isSpeaking
    val hasError = !isListening && !isSpeaking && !isThinking && !isPaused && !voiceState.statusMessage.isNullOrBlank()

    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val errorColor = MaterialTheme.colorScheme.error
    val bgBase = MaterialTheme.colorScheme.background
    val onSurfaceVar = MaterialTheme.colorScheme.onSurfaceVariant

    val targetAccent = when {
        hasError -> errorColor
        isPaused -> onSurfaceVar
        isSpeaking -> primary
        isListening -> tertiary
        isThinking -> secondary
        else -> primary
    }
    val accentColor by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "liveAccent",
    )

    val rmsNormalized by animateFloatAsState(
        targetValue = when {
            isListening -> ((voiceState.rmsDb + 2f) / 13f).coerceIn(0.10f, 1f)
            isSpeaking -> 0.58f
            isThinking -> 0.34f
            else -> 0.04f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "rmsLevel",
    )

    val infinite = rememberInfiniteTransition(label = "liveMotion")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when {
                    isSpeaking -> 2200
                    isThinking -> 1900
                    isListening -> 3200
                    else -> 5800
                },
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orbPhase",
    )
    val breath by infinite.animateFloat(
        initialValue = 0.93f,
        targetValue = if (isSpeaking) 1.12f else if (isListening) 1.07f else 1.02f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when {
                    isSpeaking -> 540
                    isListening -> 900
                    else -> 1900
                },
                easing = FastOutSlowInEasing,
            ),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "orbBreath",
    )

    val scrollState = rememberScrollState()
    LaunchedEffect(streamingReply, voiceState.partialTranscript) {
        scrollState.animateScrollTo(scrollState.maxValue)
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("interactive_voice_overlay"),
        color = bgBase,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val glowStrength = when {
                        isSpeaking -> 0.26f
                        isListening -> 0.22f + rmsNormalized * 0.12f
                        isThinking -> 0.20f
                        hasError -> 0.16f
                        isPaused -> 0.08f
                        else -> 0.12f
                    }
                    val driftX = cos(phase * 0.5f) * size.width * 0.08f
                    val driftY = sin(phase * 0.5f) * size.height * 0.05f
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accentColor.copy(alpha = glowStrength),
                                secondary.copy(alpha = glowStrength * 0.35f),
                                bgBase,
                            ),
                            center = Offset(size.width * 0.5f + driftX, size.height * 0.43f + driftY),
                            radius = size.maxDimension * 0.62f,
                        ),
                    )
                },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Top bar: Voice Library pill + Live mode badge + Hands-free toggle
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            onClick = onOpenVoiceLibrary,
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f),
                            modifier = Modifier.testTag("interactive_voice_library_pill"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.GraphicEq,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = voiceState.activeVoiceName.ifBlank { assistantName },
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.width(120.dp),
                                )
                            }
                        }

                        FilterChip(
                            selected = handsFreeEnabled,
                            onClick = { onToggleHandsFree(!handsFreeEnabled) },
                            leadingIcon = {
                                Icon(Icons.Filled.Hearing, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            label = {
                                Text(
                                    if (isArabic) {
                                        if (handsFreeEnabled) "حوار حر" else "تلقائي"
                                    } else {
                                        if (handsFreeEnabled) "Libre" else "Continu"
                                    },
                                )
                            },
                            modifier = Modifier.testTag("interactive_hands_free_chip"),
                        )
                    }

                    // Active engine & mode status chip
                    val subtitleEngine = engineBadgeLabel.ifBlank { voiceState.activeSttModeLabel }
                    if (subtitleEngine.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = accentColor.copy(alpha = 0.12f),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(accentColor),
                                )
                                Text(
                                    text = if (sessionExchangeCount > 0) {
                                        if (isArabic) {
                                            "$subtitleEngine · $sessionExchangeCount تبادل (ملخص تلقائي)"
                                        } else {
                                            "$subtitleEngine · $sessionExchangeCount échange(s) (résumé auto)"
                                        }
                                    } else {
                                        subtitleEngine
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                // Center Dynamic Orb + Orbiting Equalizer + Dual Live Captions
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(276.dp)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onTapOrb,
                            )
                            .testTag("interactive_voice_orb"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val baseRadius = size.minDimension * 0.255f
                            val energy = when {
                                isListening -> 1f + rmsNormalized * 0.24f
                                isSpeaking -> breath
                                isThinking -> 0.96f + 0.05f * sin(phase * 2f)
                                isPaused -> 0.92f
                                else -> breath
                            }

                            // Soft concentric atmosphere rings
                            drawCircle(
                                color = accentColor.copy(alpha = if (isListening || isSpeaking) 0.13f else 0.06f),
                                radius = baseRadius * energy * 1.82f,
                                center = Offset(cx, cy),
                            )
                            drawCircle(
                                color = accentColor.copy(alpha = if (isListening || isSpeaking) 0.20f else 0.11f),
                                radius = baseRadius * energy * 1.44f,
                                center = Offset(cx, cy),
                            )

                            // Subtle orbiting ring when thinking
                            if (isThinking) {
                                drawCircle(
                                    color = accentColor.copy(alpha = 0.45f),
                                    radius = baseRadius * 1.38f,
                                    center = Offset(cx, cy),
                                    style = Stroke(width = 3.dp.toPx()),
                                )
                                val dotAngle = phase * 2f
                                val dotOffset = Offset(
                                    cx + cos(dotAngle) * baseRadius * 1.38f,
                                    cy + sin(dotAngle) * baseRadius * 1.38f,
                                )
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.9f),
                                    radius = 5.dp.toPx(),
                                    center = dotOffset,
                                )
                            }

                            // 24 Radial Audio-Reactive Equalizer Bars
                            val barCount = 24
                            val innerRing = baseRadius * energy * 1.12f
                            for (i in 0 until barCount) {
                                val angle = (i * (2.0 * PI / barCount)).toFloat() + (if (isThinking) phase * 0.5f else 0f)
                                val harmonic = when {
                                    isListening -> (0.3f + 0.7f * abs(sin(phase * 2f + i * 0.65f))) * rmsNormalized
                                    isSpeaking -> (0.28f + 0.72f * abs(sin(phase * 2.4f + i * 0.52f))) * 0.78f
                                    isThinking -> 0.18f + 0.20f * abs(sin(phase * 3f + i * 0.8f))
                                    isPaused -> 0.06f
                                    else -> 0.10f + 0.06f * abs(sin(phase + i * 0.4f))
                                }
                                val barLen = (4.dp.toPx() + 26.dp.toPx() * harmonic).coerceAtMost(32.dp.toPx())
                                val start = Offset(
                                    cx + cos(angle) * innerRing,
                                    cy + sin(angle) * innerRing,
                                )
                                val end = Offset(
                                    cx + cos(angle) * (innerRing + barLen),
                                    cy + sin(angle) * (innerRing + barLen),
                                )
                                drawLine(
                                    color = accentColor.copy(alpha = if (isPaused) 0.28f else 0.72f),
                                    start = start,
                                    end = end,
                                    strokeWidth = 3.5.dp.toPx(),
                                    cap = StrokeCap.Round,
                                )
                            }

                            // Organic animated gradient core sphere
                            val driftX = cos(phase) * (baseRadius * 0.18f)
                            val driftY = sin(phase) * (baseRadius * 0.18f)
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = if (isPaused) 0.55f else 0.90f),
                                        accentColor,
                                        secondary.copy(alpha = if (isPaused) 0.45f else 0.88f),
                                    ),
                                    center = Offset(cx + driftX, cy + driftY),
                                    radius = baseRadius * energy * 1.25f,
                                ),
                                radius = baseRadius * energy,
                                center = Offset(cx, cy),
                            )
                        }

                        // Center icon hint
                        AnimatedContent(
                            targetState = when {
                                isPaused -> "paused"
                                isSpeaking -> "speaking"
                                isThinking -> "thinking"
                                isListening -> "listening"
                                hasError -> "error"
                                else -> "idle"
                            },
                            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                            label = "orbIcon",
                        ) { stateKey ->
                            Icon(
                                imageVector = when (stateKey) {
                                    "paused" -> Icons.Filled.MicOff
                                    "speaking" -> Icons.Filled.GraphicEq
                                    "thinking" -> Icons.Filled.AutoAwesome
                                    "listening" -> Icons.Filled.Mic
                                    "error" -> Icons.Filled.Refresh
                                    else -> Icons.Filled.Mic
                                },
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.92f),
                                modifier = Modifier.size(34.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Animated state headline
                    val statusHeadline = if (isArabic) {
                        when {
                            isPaused && isPausedBySilence -> "وقفة هادئة · المس للتحدث"
                            isPaused -> "متوقف مؤقتاً · المس للاستئناف"
                            isSpeaking -> "$assistantName يتحدث… المس للمقاطعة"
                            isThinking -> "يفكر…"
                            isListening -> "أستمع إليك بحرية…"
                            hasError -> "توقف الاستماع مؤقتاً"
                            else -> "المس الدائرة للتحدث"
                        }
                    } else {
                        when {
                            isPaused && isPausedBySilence -> "Pause silencieuse · touche pour reparler"
                            isPaused -> "En pause · touche pour reprendre"
                            isSpeaking -> "$assistantName parle… touche pour interrompre"
                            isThinking -> "Réflexion rapide…"
                            isListening -> "Je t’écoute librement…"
                            hasError -> "Écoute interrompue"
                            else -> "Touche l’orbe pour parler"
                        }
                    }
                    AnimatedContent(
                        targetState = statusHeadline,
                        transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(160)) },
                        label = "liveHeadline",
                    ) { headline ->
                        Text(
                            text = headline,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center,
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Auto-barge-in chip
                    FilterChip(
                        selected = bargeInAutoEnabled,
                        onClick = { onToggleAutoBargeIn(!bargeInAutoEnabled) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.GraphicEq,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = {
                            Text(
                                if (isArabic) {
                                    if (bargeInAutoEnabled) {
                                        val fx = if (voiceState.aecActive) " · AEC" else ""
                                        if (voiceState.autoBargeInActive) "كشف الصوت نشط$fx" else "مقاطعة تلقائية"
                                    } else {
                                        "مقاطعة باللمس فقط"
                                    }
                                } else {
                                    if (bargeInAutoEnabled) {
                                        val fx = if (voiceState.aecActive) " · AEC" else ""
                                        if (voiceState.autoBargeInActive) "Coupure voix active$fx" else "Coupure auto"
                                    } else {
                                        "Coupure manuelle"
                                    }
                                },
                            )
                        },
                        modifier = Modifier.testTag("interactive_auto_barge_in_chip"),
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Dual Live Caption area
                    val activeTranscript = voiceState.partialTranscript
                    val showUserLine = activeTranscript.isBlank() && lastUserTranscript.isNotBlank() && !hasError
                    if (showUserLine) {
                        Text(
                            text = if (isArabic) "أنت : « $lastUserTranscript »" else "Toi : « $lastUserTranscript »",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }

                    val caption = when {
                        activeTranscript.isNotBlank() -> "« $activeTranscript »"
                        !streamingReply.isNullOrBlank() -> streamingReply
                        !voiceState.statusMessage.isNullOrBlank() -> voiceState.statusMessage
                        !lastReply.isNullOrBlank() -> lastReply
                        else -> ""
                    }
                    if (caption.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = if (hasError) {
                                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.56f)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize()
                                .border(
                                    width = 1.dp,
                                    color = if (hasError) errorColor.copy(alpha = 0.35f) else accentColor.copy(alpha = 0.18f),
                                    shape = RoundedCornerShape(20.dp),
                                ),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 120.dp)
                                        .verticalScroll(scrollState),
                                ) {
                                    Text(
                                        text = if (!streamingReply.isNullOrBlank() && activeTranscript.isBlank()) "$caption ▍" else caption,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontStyle = if (activeTranscript.isNotBlank()) FontStyle.Italic else FontStyle.Normal,
                                        color = if (hasError) {
                                            MaterialTheme.colorScheme.onErrorContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                if (hasError) {
                                    FilledTonalButton(
                                        onClick = onTapOrb,
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surface,
                                            contentColor = MaterialTheme.colorScheme.onSurface,
                                        ),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("interactive_retry_button"),
                                    ) {
                                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (isArabic) "إعادة المحاولة" else "Réessayer")
                                    }
                                } else if (onSaveLastReply != null && !lastReply.isNullOrBlank() && activeTranscript.isBlank() && streamingReply.isNullOrBlank()) {
                                    FilledTonalButton(
                                        onClick = { onSaveLastReply(lastReply) },
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surface,
                                            contentColor = MaterialTheme.colorScheme.onSurface,
                                        ),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("interactive_save_reply_button"),
                                    ) {
                                        Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (isArabic) "حفظ كملاحظة" else "Garder en fiche")
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom Ergonomic 3-Button Control Dock
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Pause / Resume Mic without exiting Live Mode
                    FilledTonalIconButton(
                        onClick = onTogglePause,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = if (isPaused) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
                            },
                        ),
                        modifier = Modifier
                            .size(58.dp)
                            .testTag("interactive_mute_button"),
                    ) {
                        Icon(
                            imageVector = if (isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                            contentDescription = if (isArabic) {
                                if (isPaused) "استئناف الميكروفون" else "إيقاف مؤقت"
                            } else {
                                if (isPaused) "Reprendre le micro" else "Mettre en pause"
                            },
                            modifier = Modifier.size(26.dp),
                        )
                    }

                    // Primary Center Orb Action: Stop/Interrupt | Mute/Retry | Speak
                    Surface(
                        onClick = onTapOrb,
                        shape = CircleShape,
                        color = accentColor,
                        contentColor = Color.White,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .size(72.dp)
                            .border(
                                width = 3.dp,
                                color = accentColor.copy(alpha = 0.30f),
                                shape = CircleShape,
                            )
                            .testTag("interactive_mic_action_button"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = when {
                                    isSpeaking || isThinking -> Icons.Filled.Stop
                                    hasError -> Icons.Filled.Refresh
                                    isListening -> Icons.Filled.MicOff
                                    else -> Icons.Filled.Mic
                                },
                                contentDescription = if (isArabic) "التحكم بالصوت" else "Parler ou interrompre",
                                modifier = Modifier.size(30.dp),
                            )
                        }
                    }

                    // End Live Session
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.errorContainer)
                            .testTag("interactive_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = if (isArabic) "إغلاق الوضع الصوتي" else "Fermer le mode vocal",
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
            }
        }
    }
}
