package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.MemoNoteEntity
import com.example.domain.ChecklistHelper
import com.example.domain.FrenchDateParser
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.postItPaletteFor

@Composable
fun LocalStatusBadge(
    label: String = "Local",
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.secondary)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PostItNoteCard(
    note: MemoNoteEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isArabic: Boolean = false,
    onToggleChecklistItem: ((MemoNoteEntity, Int) -> Unit)? = null,
    onShareNote: ((MemoNoteEntity) -> Unit)? = null,
    onTogglePin: ((MemoNoteEntity) -> Unit)? = null,
    onDiscussNote: ((MemoNoteEntity) -> Unit)? = null,
) {
    val isDark = LocalIsDarkTheme.current
    val palette = postItPaletteFor(note.colorKey)
    val bgColor = if (isDark) palette.darkBg else palette.lightBg
    val foldColor = if (isDark) palette.darkHeader else palette.lightHeader
    val textColor = MaterialTheme.colorScheme.onSurface
    val subtleText = MaterialTheme.colorScheme.onSurfaceVariant
    val cardShape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp, bottomStart = 14.dp, bottomEnd = 4.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(bgColor)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.55f else 0.7f),
                shape = cardShape,
            )
            .clickable(onClick = onClick)
            .testTag("note_card_${note.id}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = note.category.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = subtleText,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (note.isPrivate) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = if (isArabic) "ملاحظة خاصة" else "Fiche privée",
                            tint = subtleText,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    if (note.isPinned) {
                        Icon(
                            imageVector = Icons.Filled.PushPin,
                            contentDescription = if (isArabic) "ملاحظة مثبتة" else "Fiche épinglée",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = note.title,
                style = MaterialTheme.typography.titleMedium,
                color = textColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            val checklistItems = ChecklistHelper.parseItems(note.content)
            if (checklistItems.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    checklistItems.take(3).forEach { item ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .then(
                                    if (onToggleChecklistItem != null) {
                                        Modifier.clickable { onToggleChecklistItem(note, item.lineIndex) }
                                    } else Modifier
                                )
                                .padding(vertical = 4.dp),
                        ) {
                            Icon(
                                imageVector = if (item.isChecked) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                                contentDescription = if (item.isChecked) {
                                    if (isArabic) "تم" else "Fait"
                                } else {
                                    if (isArabic) "مطلوب" else "À faire"
                                },
                                tint = if (item.isChecked) MaterialTheme.colorScheme.primary else subtleText,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = item.text,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (item.isChecked) subtleText.copy(alpha = 0.7f) else textColor,
                                textDecoration = if (item.isChecked) TextDecoration.LineThrough else TextDecoration.None,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    ChecklistHelper.progressSummary(note.content)?.let { summary ->
                        Text(
                            text = if (checklistItems.size > 3) "$summary • +${checklistItems.size - 3}" else summary,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            } else if (note.content.isNotBlank() && note.content.trim() != note.title.trim()) {
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = note.content,
                    style = MaterialTheme.typography.bodySmall,
                    color = subtleText,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            val tags = note.tagList()
            if (tags.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    tags.take(3).forEach { tag ->
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = foldColor.copy(alpha = 0.65f),
                        ) {
                            Text(
                                text = "#$tag",
                                style = MaterialTheme.typography.labelSmall,
                                color = textColor.copy(alpha = 0.85f),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }

            note.reminderAt?.let { rem ->
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.NotificationsActive,
                            contentDescription = "Rappel programmé",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(12.dp),
                        )
                        if (note.recurrenceRule == "DAILY" || note.recurrenceRule == "WEEKLY") {
                            Icon(
                                imageVector = Icons.Filled.Repeat,
                                contentDescription = if (note.recurrenceRule == "DAILY") "Quotidien" else "Hebdomadaire",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(12.dp),
                            )
                        }
                        Text(
                            text = FrenchDateParser.formatFrenchDateTime(rem),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = FrenchDateParser.formatDayMonth(note.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = subtleText.copy(alpha = 0.8f),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onTogglePin != null) {
                        IconButton(
                            onClick = { onTogglePin(note) },
                            modifier = Modifier.testTag("note_pin_${note.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PushPin,
                                contentDescription = if (isArabic) {
                                    if (note.isPinned) "إلغاء التثبيت" else "تثبيت"
                                } else {
                                    if (note.isPinned) "Désépingler" else "Épingler"
                                },
                                tint = if (note.isPinned) MaterialTheme.colorScheme.primary else subtleText,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    if (onDiscussNote != null) {
                        IconButton(
                            onClick = { onDiscussNote(note) },
                            modifier = Modifier.testTag("note_discuss_${note.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Forum,
                                contentDescription = if (isArabic) "مناقشة الملاحظة" else "Parler de cette fiche",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    if (onShareNote != null) {
                        IconButton(
                            onClick = { onShareNote(note) },
                            modifier = Modifier.testTag("note_share_${note.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = if (isArabic) "مشاركة" else "Partager",
                                tint = subtleText,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        // Folded sticky-note corner in bottom-right
        Canvas(
            modifier = Modifier
                .size(16.dp)
                .align(Alignment.BottomEnd),
        ) {
            val foldPath = Path().apply {
                moveTo(0f, size.height)
                lineTo(size.width, 0f)
                lineTo(size.width, size.height)
                close()
            }
            drawPath(path = foldPath, color = Color.Black.copy(alpha = if (isDark) 0.25f else 0.08f))
            val flapPath = Path().apply {
                moveTo(0f, size.height)
                lineTo(0f, 0f)
                lineTo(size.width, 0f)
                close()
            }
            drawPath(path = flapPath, color = foldColor)
        }
    }
}
