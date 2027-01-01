package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.CompanionProfile

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PersonalitySettingsCard(
    assistantName: String,
    personalityStyle: String,
    psychologyTone: String,
    customInstructions: String,
    fastAnswerMode: Boolean,
    isArabic: Boolean = false,
    onAssistantNameChange: (String) -> Unit,
    onPersonalityStyleChange: (String) -> Unit,
    onPsychologyToneChange: (String) -> Unit,
    onCustomInstructionsChange: (String) -> Unit,
    onFastAnswerModeChange: (Boolean) -> Unit,
    soulProfileKey: String = "AMI",
    useTutoiement: Boolean = true,
    humorLevel: Int = 1,
    replyLength: Int = 1,
    onApplyProfile: ((CompanionProfile) -> Unit)? = null,
    onUseTutoiementChange: ((Boolean) -> Unit)? = null,
    onHumorLevelChange: ((Int) -> Unit)? = null,
    onReplyLengthChange: ((Int) -> Unit)? = null,
) {
    var nameInput by remember(assistantName) { mutableStateOf(assistantName) }
    var instructionsInput by remember(customInstructions) { mutableStateOf(customInstructions) }

    val personalityPresets = if (isArabic) {
        listOf(
            "ودود ومختصر",
            "مباشر وعملي",
            "حكيم وهادئ",
            "مرح وخفيف الظل",
            "مدرب محفّز",
        )
    } else {
        listOf(
            "Chaleureux & concis",
            "Direct & pragmatique",
            "Philosophe & calme",
            "Humoristique & taquin",
            "Coach motivant",
        )
    }

    val psychologyPresets = if (isArabic) {
        listOf(
            "متعاطف ولطيف",
            "تحليلي ومنظم",
            "مبدع ومتحمس",
            "رزين ومتزن",
        )
    } else {
        listOf(
            "Empathique & bienveillant",
            "Analytique & structuré",
            "Créatif & enthousiaste",
            "Stoïque & posé",
        )
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Psychology,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    if (isArabic) "الشخصية والأسلوب النفسي" else "Personnalité & Psychologie",
                    style = MaterialTheme.typography.titleLarge,
                )
            }

            Text(
                text = if (isArabic) {
                    "خصّص رفيقك الصوتي: اسمه، طبعه، طريقة تفكيره وسرعة إجابته."
                } else {
                    "Personnalise ton compagnon vocal : son prénom, son caractère, sa façon de raisonner et sa rapidité."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // 0. One-tap Soul Profiles (Ami / Coach / Assistant)
            if (onApplyProfile != null) {
                Text(
                    if (isArabic) "ملف الشخصية الجاهز" else "Profil prêt à l’emploi",
                    style = MaterialTheme.typography.titleSmall,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CompanionProfile.entries.forEach { profile ->
                        FilterChip(
                            selected = soulProfileKey.equals(profile.name, ignoreCase = true),
                            onClick = { onApplyProfile(profile) },
                            label = { Text(if (isArabic) profile.labelAr else profile.labelFr) },
                            modifier = Modifier.testTag("soul_profile_chip_${profile.name.lowercase()}"),
                        )
                    }
                }
                val activeProfile = CompanionProfile.fromKey(soulProfileKey)
                Text(
                    text = if (isArabic) activeProfile.descAr else activeProfile.descFr,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            // 1. Assistant Name
            OutlinedTextField(
                value = nameInput,
                onValueChange = {
                    nameInput = it
                    onAssistantNameChange(it)
                },
                label = { Text(if (isArabic) "اسم المساعد" else "Nom de ton compagnon") },
                placeholder = { Text(if (isArabic) "ميمو، جارفيس، نور…" else "Mémo, Jarvis, Aria, Léo…") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("assistant_name_input"),
            )

            // 2. Fast Answer Mode Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                    Column {
                        Text(
                            if (isArabic) "إجابات فائقة السرعة" else "Réponses ultra-rapides",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = if (isArabic) {
                                "جملة إلى جملتين قصيرتين ومباشرتين لحوار سريع"
                            } else {
                                "1 à 2 phrases courtes et percutantes pour une discussion instantanée"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Switch(
                    checked = fastAnswerMode,
                    onCheckedChange = onFastAnswerModeChange,
                    modifier = Modifier.testTag("fast_answer_switch"),
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

            // 2b. Soul fine controls: Tutoiement / Humor / Reply Length
            if (onUseTutoiementChange != null && onHumorLevelChange != null && onReplyLengthChange != null) {
                Text(
                    if (isArabic) "أسلوب المخاطبة" else "Tutoiement & ton",
                    style = MaterialTheme.typography.titleSmall,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = useTutoiement,
                        onClick = { onUseTutoiementChange(true) },
                        label = { Text(if (isArabic) "أسلوب ودود" else "Tutoiement") },
                    )
                    FilterChip(
                        selected = !useTutoiement,
                        onClick = { onUseTutoiementChange(false) },
                        label = { Text(if (isArabic) "أسلوب رسمي" else "Vouvoiement") },
                    )
                }

                Text(
                    if (isArabic) "روح الدعابة" else "Humour",
                    style = MaterialTheme.typography.titleSmall,
                )
                val humorLabels = if (isArabic) listOf("جاد", "خفيف", "مرح") else listOf("Sérieux", "Léger", "Taquin")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    humorLabels.forEachIndexed { idx, label ->
                        FilterChip(
                            selected = humorLevel == idx,
                            onClick = { onHumorLevelChange(idx) },
                            label = { Text(label) },
                        )
                    }
                }

                Text(
                    if (isArabic) "طول الإجابة" else "Longueur des réponses",
                    style = MaterialTheme.typography.titleSmall,
                )
                val lengthLabels = if (isArabic) listOf("قصير جداً", "متوازن", "مفصّل") else listOf("Ultra-court", "Équilibré", "Détaillé")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    lengthLabels.forEachIndexed { idx, label ->
                        FilterChip(
                            selected = replyLength == idx,
                            onClick = { onReplyLengthChange(idx) },
                            label = { Text(label) },
                        )
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
            }

            // 3. Personality Style Presets
            Text(
                if (isArabic) "الطبع والمزاج" else "Caractère & Tempérament",
                style = MaterialTheme.typography.titleSmall,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                personalityPresets.forEach { style ->
                    FilterChip(
                        selected = personalityStyle == style,
                        onClick = { onPersonalityStyleChange(style) },
                        label = { Text(style) },
                    )
                }
            }

            // 4. Psychological Posture
            Text(
                if (isArabic) "الأسلوب النفسي" else "Posture psychologique",
                style = MaterialTheme.typography.titleSmall,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                psychologyPresets.forEach { tone ->
                    FilterChip(
                        selected = psychologyTone == tone,
                        onClick = { onPsychologyToneChange(tone) },
                        label = { Text(tone) },
                    )
                }
            }

            // 5. Custom instructions
            OutlinedTextField(
                value = instructionsInput,
                onValueChange = {
                    instructionsInput = it
                    onCustomInstructionsChange(it)
                },
                label = {
                    Text(
                        if (isArabic) "تعليمات نفسية وسلوكية خاصة (اختياري)"
                        else "Consignes psychologiques sur mesure (optionnel)"
                    )
                },
                placeholder = {
                    Text(
                        if (isArabic) "مثال: تصرف كصديق هادئ يشجعني على الإنجاز دون توتر…"
                        else "Ex: Agis comme un ami bienveillant qui me pousse à agir sans stresser…"
                    )
                },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("custom_personality_instructions_input"),
            )
        }
    }
}
