package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.voice.VoiceUiState
import kotlin.math.cos
import kotlin.math.sin

/**
 * Full-screen ChatGPT-inspired Interactive Voice Mode with audio-reactive orb,
 * instant tap-to-interrupt (barge-in), and continuous free-flow hands-free loop.
 */
@Composable
fun InteractiveVoiceOverlay(
    assistantName: String,
    voiceState: VoiceUiState,
    isGenerating: Boolean,
    streamingReply: String?,
    lastReply: String?,
    handsFreeEnabled: Boolean,
    bargeInAutoEnabled: Boolean = true,
    isArabic: Boolean,
    onToggleHandsFree: (Boolean) -> Unit,
    onToggleAutoBargeIn: (Boolean) -> Unit = {},
    onTapOrb: () -> Unit,
    onOpenVoiceLibrary: () -> Unit,
    onClose: () -> Unit,
) {
    val isSpeaking = voiceState.isSpeaking
    val isListening = voiceState.isListening
    val isThinking = isGenerating && !isSpeaking

    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary

    val rmsNormalized by animateFloatAsState(
        targetValue = if (isListening) ((voiceState.rmsDb + 2f) / 14f).coerceIn(0.08f, 1f) else 0f,
        animationSpec = tween(110),
        label = "rmsLevel",
    )

    val infinite = rememberInfiniteTransition(label = "orbMotion")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isSpeaking) 1800 else 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "phase",
    )
    val breath by infinite.animateFloat(
        initialValue = 0.94f,
        targetValue = if (isSpeaking) 1.14f else 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isSpeaking) 520 else 1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "breath",
    )

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("interactive_voice_overlay"),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    onClick = onOpenVoiceLibrary,
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant,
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
                            tint = primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = voiceState.activeVoiceName.ifBlank { assistantName },
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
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
                            }
                        )
                    },
                    modifier = Modifier.testTag("interactive_hands_free_chip"),
                )
            }

            // Center Orb + Live Subtitles
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(250.dp)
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
                        val baseRadius = size.minDimension * 0.28f
                        val energy = when {
                            isListening -> 1f + rmsNormalized * 0.34f
                            isSpeaking -> breath
                            isThinking -> 0.96f + 0.06f * sin(phase * 2f)
                            else -> breath
                        }

                        val activeColor = when {
                            isSpeaking -> primary
                            isListening -> tertiary
                            isThinking -> secondary
                            else -> primary.copy(alpha = 0.78f)
                        }

                        // Outer halo rings
                        drawCircle(
                            color = activeColor.copy(alpha = if (isListening || isSpeaking) 0.14f else 0.08f),
                            radius = baseRadius * energy * 1.65f,
                            center = Offset(cx, cy),
                        )
                        drawCircle(
                            color = activeColor.copy(alpha = if (isListening || isSpeaking) 0.22f else 0.14f),
                            radius = baseRadius * energy * 1.32f,
                            center = Offset(cx, cy),
                        )

                        // Organic animated gradient core
                        val driftX = cos(phase) * (baseRadius * 0.14f)
                        val driftY = sin(phase) * (baseRadius * 0.14f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.85f),
                                    activeColor,
                                    secondary.copy(alpha = 0.9f),
                                ),
                                center = Offset(cx + driftX, cy + driftY),
                                radius = baseRadius * energy * 1.25f,
                            ),
                            radius = baseRadius * energy,
                            center = Offset(cx, cy),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                Text(
                    text = if (isArabic) {
                        when {
                            isSpeaking -> "$assistantName يتحدث… اضغط للمقاطعة"
                            isThinking -> "يفكر…"
                            isListening -> "أستمع إليك بحرية…"
                            else -> "اضغط على الدائرة للتحدث"
                        }
                    } else {
                        when {
                            isSpeaking -> "$assistantName parle… touche pour interrompre"
                            isThinking -> "Réflexion rapide…"
                            isListening -> "Je t’écoute librement…"
                            else -> "Touche l’orbe pour parler"
                        }
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                )

                Spacer(modifier = Modifier.height(8.dp))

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
                                if (bargeInAutoEnabled) "مقاطعة تلقائية مفعّلة" else "مقاطعة باللمس فقط"
                            } else {
                                if (bargeInAutoEnabled) {
                                    if (voiceState.autoBargeInActive) "Détection voix active…" else "Coupure auto"
                                } else {
                                    "Coupure manuelle"
                                }
                            }
                        )
                    },
                    modifier = Modifier.testTag("interactive_auto_barge_in_chip"),
                )

                Spacer(modifier = Modifier.height(10.dp))

                val caption = when {
                    voiceState.partialTranscript.isNotBlank() -> "« ${voiceState.partialTranscript} »"
                    !streamingReply.isNullOrBlank() -> streamingReply
                    !voiceState.statusMessage.isNullOrBlank() -> voiceState.statusMessage
                    !lastReply.isNullOrBlank() -> lastReply
                    else -> ""
                }
                if (caption.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = caption,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                        )
                    }
                }
            }

            // Bottom controls: Interrupt/Mic + Close
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalIconButton(
                    onClick = onTapOrb,
                    modifier = Modifier
                        .size(64.dp)
                        .testTag("interactive_mic_action_button"),
                ) {
                    Icon(
                        imageVector = when {
                            isSpeaking || isThinking -> Icons.Filled.Stop
                            isListening -> Icons.Filled.MicOff
                            else -> Icons.Filled.Mic
                        },
                        contentDescription = if (isArabic) "التحكم بالصوت" else "Parler ou interrompre",
                        modifier = Modifier.size(28.dp),
                    )
                }

                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .testTag("interactive_close_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = if (isArabic) "إغلاق الوضع الصوتي" else "Fermer le mode vocal",
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
        }
    }
}
