package com.example.ui.components

import android.app.DatePickerDialog
import android.app.TimePickerDialog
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextDecoration
import com.example.data.CustomCategoryEntity
import com.example.data.MemoNoteEntity
import com.example.domain.ChecklistHelper
import com.example.domain.FrenchDateParser
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.PostItPalettes
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NoteEditorSheet(
    note: MemoNoteEntity?,
    categories: List<CustomCategoryEntity>,
    onDismiss: () -> Unit,
    onSave: (
        id: Long,
        title: String,
        content: String,
        category: String,
        tags: String,
        colorKey: String,
        isPinned: Boolean,
        isPrivate: Boolean,
        reminderAt: Long?,
        recurrenceRule: String,
    ) -> Unit,
    onRequestDelete: (MemoNoteEntity) -> Unit,
    onShareNote: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val isDark = LocalIsDarkTheme.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var title by remember(note?.id) { mutableStateOf(note?.title.orEmpty()) }
    var content by remember(note?.id) { mutableStateOf(note?.content.orEmpty()) }
    var category by remember(note?.id) { mutableStateOf(note?.category ?: (categories.firstOrNull()?.name ?: "Idées")) }
    var tags by remember(note?.id) { mutableStateOf(note?.tags.orEmpty()) }
    var colorKey by remember(note?.id) { mutableStateOf(note?.colorKey ?: "yellow") }
    var isPinned by remember(note?.id) { mutableStateOf(note?.isPinned ?: false) }
    var isPrivate by remember(note?.id) { mutableStateOf(note?.isPrivate ?: false) }
    var reminderAt by remember(note?.id) { mutableStateOf(note?.reminderAt) }
    var recurrenceRule by remember(note?.id) { mutableStateOf(note?.recurrenceRule ?: "NONE") }
    var checklistMode by remember(note?.id) { mutableStateOf(ChecklistHelper.hasChecklist(note?.content.orEmpty())) }
    var newChecklistItem by remember(note?.id) { mutableStateOf("") }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (note == null) "Nouvelle fiche" else "Modifier la fiche",
                    style = MaterialTheme.typography.headlineSmall,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onShareNote != null && (title.isNotBlank() || content.isNotBlank())) {
                        IconButton(
                            onClick = {
                                val textToShare = listOf(title.trim(), content.trim())
                                    .filter { it.isNotEmpty() }
                                    .joinToString("\n\n")
                                onShareNote(textToShare)
                            },
                            modifier = Modifier.testTag("editor_share_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = "Partager",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    if (note != null) {
                        IconButton(
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier.testTag("editor_delete_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Mettre à la corbeille",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Fermer")
                    }
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Titre") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editor_title_input"),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Contenu", style = MaterialTheme.typography.labelLarge)
                FilterChip(
                    selected = checklistMode,
                    onClick = {
                        if (!checklistMode && !ChecklistHelper.hasChecklist(content)) {
                            content = ChecklistHelper.convertLinesToChecklist(content)
                        }
                        checklistMode = !checklistMode
                    },
                    leadingIcon = {
                        Icon(Icons.Filled.Checklist, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("Liste à cocher") },
                    modifier = Modifier.testTag("editor_checklist_toggle"),
                )
            }

            if (checklistMode) {
                val items = ChecklistHelper.parseItems(content)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items.forEach { item ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(
                                    onClick = { content = ChecklistHelper.toggleItemAt(content, item.lineIndex) },
                                    modifier = Modifier.testTag("editor_check_item_${item.lineIndex}"),
                                ) {
                                    Icon(
                                        imageVector = if (item.isChecked) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                                        contentDescription = if (item.isChecked) "Décocher" else "Cocher",
                                        tint = if (item.isChecked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = item.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    textDecoration = if (item.isChecked) TextDecoration.LineThrough else TextDecoration.None,
                                    color = if (item.isChecked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { content = ChecklistHelper.removeItemAt(content, item.lineIndex) },
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Retirer",
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = newChecklistItem,
                            onValueChange = { newChecklistItem = it },
                            placeholder = { Text("Ajouter un élément…") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("editor_checklist_new_input"),
                        )
                        Button(
                            onClick = {
                                if (newChecklistItem.isNotBlank()) {
                                    content = ChecklistHelper.addItem(content, newChecklistItem)
                                    newChecklistItem = ""
                                }
                            },
                            enabled = newChecklistItem.isNotBlank(),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("editor_checklist_add_button"),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Ajouter")
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Contenu du mémo") },
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_content_input"),
                )
            }

            Text("Catégorie", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                categories.forEach { cat ->
                    FilterChip(
                        selected = category.equals(cat.name, ignoreCase = true),
                        onClick = {
                            category = cat.name
                            if (note == null) colorKey = cat.colorKey
                        },
                        label = { Text(cat.name) },
                    )
                }
            }

            Text("Couleur du post-it", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                PostItPalettes.forEach { pal ->
                    val swatchColor = if (isDark) pal.darkBg else pal.lightBg
                    val selected = colorKey == pal.key
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(swatchColor)
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                shape = CircleShape,
                            )
                            .clickable { colorKey = pal.key },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = pal.labelFr,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = tags,
                onValueChange = { tags = it },
                label = { Text("Tags (séparés par des virgules)") },
                placeholder = { Text("urgent, idée, famille") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            // Reminder section
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.NotificationsActive,
                            contentDescription = null,
                            tint = if (reminderAt != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Column {
                            Text("Rappel", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = reminderAt?.let { FrenchDateParser.formatShortDate(it) } ?: "Aucun rappel programmé",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (reminderAt != null) {
                            TextButton(onClick = { reminderAt = null }) {
                                Text("Retirer")
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                val cal = Calendar.getInstance().apply {
                                    timeInMillis = reminderAt ?: (System.currentTimeMillis() + 3_600_000L)
                                }
                                DatePickerDialog(
                                    context,
                                    { _, year, month, day ->
                                        cal.set(year, month, day)
                                        TimePickerDialog(
                                            context,
                                            { _, hour, minute ->
                                                cal.set(Calendar.HOUR_OF_DAY, hour)
                                                cal.set(Calendar.MINUTE, minute)
                                                cal.set(Calendar.SECOND, 0)
                                                cal.set(Calendar.MILLISECOND, 0)
                                                reminderAt = cal.timeInMillis
                                            },
                                            cal.get(Calendar.HOUR_OF_DAY),
                                            cal.get(Calendar.MINUTE),
                                            true,
                                        ).show()
                                    },
                                    cal.get(Calendar.YEAR),
                                    cal.get(Calendar.MONTH),
                                    cal.get(Calendar.DAY_OF_MONTH),
                                ).show()
                            },
                            modifier = Modifier.testTag("editor_reminder_button"),
                        ) {
                            Text(if (reminderAt == null) "Choisir" else "Changer")
                        }
                    }
                }
            }

            if (reminderAt != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Repeat,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    listOf("NONE" to "Une fois", "DAILY" to "Chaque jour", "WEEKLY" to "Chaque semaine").forEach { (key, label) ->
                        FilterChip(
                            selected = recurrenceRule == key,
                            onClick = { recurrenceRule = key },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("editor_recurrence_$key"),
                        )
                    }
                }
            }

            // Pin & Private switches
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Filled.PushPin, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Épingler", style = MaterialTheme.typography.bodyMedium)
                        }
                        Switch(checked = isPinned, onCheckedChange = { isPinned = it })
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Privée", style = MaterialTheme.typography.bodyMedium)
                        }
                        Switch(checked = isPrivate, onCheckedChange = { isPrivate = it })
                    }
                }
            }

            if (isPrivate) {
                Text(
                    text = "Cette fiche est marquée privée : elle ne sera jamais envoyée à un service en ligne.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = {
                    onSave(
                        note?.id ?: 0L,
                        title,
                        content,
                        category,
                        tags,
                        colorKey,
                        isPinned,
                        isPrivate,
                        reminderAt,
                        if (reminderAt != null) recurrenceRule else "NONE",
                    )
                    onDismiss()
                },
                enabled = title.isNotBlank() || content.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("editor_save_button"),
            ) {
                Text("Enregistrer la fiche", style = MaterialTheme.typography.titleSmall)
            }
        }
    }

    if (showDeleteConfirm && note != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Mettre à la corbeille ?") },
            text = { Text("La fiche « ${note.title} » sera déplacée dans la corbeille. Tu pourras la restaurer plus tard.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onRequestDelete(note)
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_trash_button"),
                ) {
                    Text("Mettre à la corbeille")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Annuler")
                }
            },
        )
    }
}
