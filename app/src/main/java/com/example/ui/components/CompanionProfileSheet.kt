package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Mood
import androidx.compose.material.icons.filled.QuestionAnswer
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.SentimentVerySatisfied
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CompanionMood
import com.example.domain.FriendCompanionHelper

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CompanionProfileSheet(
    assistantName: String,
    userDisplayName: String,
    companionMood: CompanionMood,
    totalExchanges: Int,
    streakDays: Int,
    learnedFactsCount: Int,
    isArabic: Boolean,
    onDismiss: () -> Unit,
    onRenameAssistant: (String) -> Unit,
    onUserDisplayNameChange: (String) -> Unit,
    onMoodSelected: (CompanionMood) -> Unit,
    onTriggerFriendAction: (String) -> Unit,
    onOpenVoiceLibrary: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var nameDraft by remember(assistantName) { mutableStateOf(assistantName) }
    var userNameDraft by remember(userDisplayName) { mutableStateOf(userDisplayName) }

    val previewName = nameDraft.trim().ifBlank { assistantName }
    val avatarInitial = previewName.firstOrNull()?.uppercaseChar()?.toString() ?: "M"
    val rank = remember(totalExchanges, learnedFactsCount, streakDays) {
        FriendCompanionHelper.computeFriendshipRank(totalExchanges, learnedFactsCount, streakDays)
    }

    val avatarBg by animateColorAsState(
        targetValue = when (companionMood) {
            CompanionMood.WARM -> MaterialTheme.colorScheme.primaryContainer
            CompanionMood.JOYFUL -> MaterialTheme.colorScheme.tertiaryContainer
            CompanionMood.CALM -> MaterialTheme.colorScheme.secondaryContainer
            CompanionMood.MOTIVATING -> MaterialTheme.colorScheme.primary
            CompanionMood.CURIOUS -> MaterialTheme.colorScheme.secondaryContainer
        },
        label = "companion_avatar_bg",
    )
    val avatarFg by animateColorAsState(
        targetValue = when (companionMood) {
            CompanionMood.MOTIVATING -> MaterialTheme.colorScheme.onPrimary
            CompanionMood.JOYFUL -> MaterialTheme.colorScheme.onTertiaryContainer
            CompanionMood.CALM, CompanionMood.CURIOUS -> MaterialTheme.colorScheme.onSecondaryContainer
            CompanionMood.WARM -> MaterialTheme.colorScheme.onPrimaryContainer
        },
        label = "companion_avatar_fg",
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header Avatar & Live Identity
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = avatarBg,
                    contentColor = avatarFg,
                    modifier = Modifier.size(64.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = avatarInitial,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = previewName,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (isArabic) {
                            "${companionMood.statusAr} · ${rank.titleAr}"
                        } else {
                            "${companionMood.statusFr} · ${rank.titleFr}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.LocalFireDepartment,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "${streakDays.coerceAtLeast(if (totalExchanges > 0) 1 else 0)}j",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            // Friendship Level & Compact Stats
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Favorite,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = if (isArabic) "مستوى الصداقة: ${rank.titleAr}" else "Lien d’amitié : ${rank.titleFr}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Text(
                            text = "${(rank.progress * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { rank.progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceAround,
                    ) {
                        StatBadge(
                            value = totalExchanges.toString(),
                            label = if (isArabic) "رسالة" else "Échanges",
                        )
                        StatBadge(
                            value = streakDays.toString(),
                            label = if (isArabic) "أيام متتالية" else "Jours suivis",
                        )
                        StatBadge(
                            value = learnedFactsCount.toString(),
                            label = if (isArabic) "ذكريات" else "Souvenirs",
                        )
                    }
                }
            }

            // Interactive Rename Controls (instant live update!)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = if (isArabic) "تغيير اسم صديقك فوراً" else "Renommer ton compagnon",
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            OutlinedTextField(
                value = nameDraft,
                onValueChange = {
                    nameDraft = it
                    if (it.trim().length >= 2) {
                        onRenameAssistant(it.trim())
                    }
                },
                label = { Text(if (isArabic) "الاسم" else "Nom affiché partout") },
                placeholder = { Text(if (isArabic) "ميمو، نور، كريم…" else "Mémo, Léo, Aria, Nova…") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("companion_rename_input"),
            )

            OutlinedTextField(
                value = userNameDraft,
                onValueChange = {
                    userNameDraft = it
                    onUserDisplayNameChange(it)
                },
                label = { Text(if (isArabic) "بماذا أناديك؟ (اختياري)" else "Comment dois-je t’appeler ? (optionnel)") },
                placeholder = { Text(if (isArabic) "اسمك أو لقبك" else "Ton prénom ou surnom") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("companion_user_name_input"),
            )

            HorizontalDivider()

            // Mood Selector
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Filled.Mood, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = if (isArabic) "مزاج $previewName" else "Humeur de $previewName",
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CompanionMood.entries.forEach { mood ->
                    val selected = companionMood == mood
                    FilterChip(
                        selected = selected,
                        onClick = { onMoodSelected(mood) },
                        leadingIcon = if (selected) {
                            { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        label = { Text(if (isArabic) mood.labelAr else mood.labelFr) },
                        modifier = Modifier.testTag("companion_mood_${mood.name}"),
                    )
                }
            }

            HorizontalDivider()

            // Quick Friend Activities
            Text(
                text = if (isArabic) "أنشطة سريعة مع $previewName" else "Moments avec $previewName",
                style = MaterialTheme.typography.titleSmall,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FriendActivityChip(
                    icon = Icons.Filled.SentimentVerySatisfied,
                    label = if (isArabic) "نكتة" else "Une blague",
                    testTag = "friend_action_joke",
                    onClick = {
                        onDismiss()
                        onTriggerFriendAction(if (isArabic) "احكي لي نكتة" else "Raconte-moi une blague")
                    },
                )
                FriendActivityChip(
                    icon = Icons.Filled.AutoAwesome,
                    label = if (isArabic) "تحفيز" else "Motive-moi",
                    testTag = "friend_action_motivate",
                    onClick = {
                        onDismiss()
                        onTriggerFriendAction(if (isArabic) "حفزني" else "Motive-moi")
                    },
                )
                FriendActivityChip(
                    icon = Icons.Filled.SelfImprovement,
                    label = if (isArabic) "تنفس هادئ" else "Respiration",
                    testTag = "friend_action_breath",
                    onClick = {
                        onDismiss()
                        onTriggerFriendAction(if (isArabic) "تمرين تنفس" else "Respire avec moi")
                    },
                )
                FriendActivityChip(
                    icon = Icons.Filled.QuestionAnswer,
                    label = if (isArabic) "سؤال اليوم" else "Question du jour",
                    testTag = "friend_action_question",
                    onClick = {
                        onDismiss()
                        onTriggerFriendAction(if (isArabic) "سؤال اليوم" else "Pose-moi une question")
                    },
                )
                FriendActivityChip(
                    icon = Icons.Filled.Casino,
                    label = if (isArabic) "عملة حظ" else "Pile ou face",
                    testTag = "friend_action_coin",
                    onClick = {
                        onDismiss()
                        onTriggerFriendAction(if (isArabic) "عملة" else "Pile ou face")
                    },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenVoiceLibrary()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("profile_open_voice_library"),
                ) {
                    Icon(Icons.Filled.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isArabic) "الأصوات" else "Voix")
                }
                Button(
                    onClick = {
                        val finalName = nameDraft.trim()
                        if (finalName.isNotEmpty()) {
                            onRenameAssistant(finalName)
                        }
                        onUserDisplayNameChange(userNameDraft.trim())
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("companion_profile_done"),
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isArabic) "تم" else "Enregistrer")
                }
            }
        }
    }
}

@Composable
private fun StatBadge(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun FriendActivityChip(
    icon: ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        modifier = Modifier
            .height(48.dp)
            .testTag(testTag),
    ) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}
