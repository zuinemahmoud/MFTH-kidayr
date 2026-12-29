package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.NightlightRound
import androidx.compose.material.icons.filled.SentimentDissatisfied
import androidx.compose.material.icons.filled.SentimentNeutral
import androidx.compose.material.icons.filled.SentimentSatisfied
import androidx.compose.material.icons.filled.SentimentVeryDissatisfied
import androidx.compose.material.icons.filled.SentimentVerySatisfied
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Calendar

data class DailyMoodOption(
    val key: String,
    val labelFr: String,
    val labelAr: String,
    val icon: ImageVector,
)

val DailyMoodOptions = listOf(
    DailyMoodOption("great", "Super", "رائع", Icons.Filled.SentimentVerySatisfied),
    DailyMoodOption("good", "Bien", "بخير", Icons.Filled.SentimentSatisfied),
    DailyMoodOption("neutral", "Calme", "هادئ", Icons.Filled.SentimentNeutral),
    DailyMoodOption("tired", "Fatigué", "متعب", Icons.Filled.SentimentDissatisfied),
    DailyMoodOption("stressed", "Stressé", "متوتر", Icons.Filled.SentimentVeryDissatisfied),
)

@Composable
fun DailyMoodRitualCard(
    assistantName: String,
    userName: String,
    lastMoodKey: String,
    moodHistoryCsv: String,
    isArabic: Boolean,
    onSelectMood: (DailyMoodOption) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val isMorning = hour < 16
    val recentEntries = remember(moodHistoryCsv) {
        moodHistoryCsv.split(",")
            .mapNotNull { entry ->
                val parts = entry.trim().split(":")
                if (parts.size == 2) parts[0] to parts[1] else null
            }
            .takeLast(7)
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f),
        modifier = modifier
            .fillMaxWidth()
            .testTag("daily_mood_ritual_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(34.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isMorning) Icons.Filled.WbSunny else Icons.Filled.NightlightRound,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isArabic) {
                            if (isMorning) "طقس الصباح مع $assistantName" else "وقفة المساء مع $assistantName"
                        } else {
                            if (isMorning) "Petit rituel du matin" else "Petit point du soir"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (isArabic) {
                            val namePart = if (userName.isNotBlank()) " يا $userName" else ""
                            if (isMorning) "كيف مزاجك هذا الصباح$namePart؟" else "كيف مرّ يومك$namePart؟"
                        } else {
                            val namePart = if (userName.isNotBlank()) " $userName" else ""
                            if (isMorning) "Comment tu te sens ce matin$namePart ?" else "Comment s’est passée ta journée$namePart ?"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                DailyMoodOptions.forEach { option ->
                    val selected = option.key == lastMoodKey
                    Surface(
                        onClick = { onSelectMood(option) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        contentColor = if (selected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 2.dp)
                            .height(58.dp)
                            .testTag("daily_mood_${option.key}"),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp),
                        ) {
                            Icon(
                                imageVector = option.icon,
                                contentDescription = if (isArabic) option.labelAr else option.labelFr,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (isArabic) option.labelAr else option.labelFr,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            if (recentEntries.size >= 2) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = if (isArabic) "آخر ${recentEntries.size} أيام:" else "Derniers jours :",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    recentEntries.forEach { (_, moodKey) ->
                        val color = when (moodKey) {
                            "great" -> MaterialTheme.colorScheme.primary
                            "good" -> MaterialTheme.colorScheme.secondary
                            "neutral" -> MaterialTheme.colorScheme.outline
                            "tired" -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.error.copy(alpha = 0.75f)
                        }
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(color),
                        )
                    }
                    Spacer(modifier = Modifier.width(2.dp))
                }
            }
        }
    }
}
