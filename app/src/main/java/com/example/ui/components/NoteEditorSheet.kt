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
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Forum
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
import com.example.domain.DeviceActionHelper
import com.example.domain.FrenchDateParser
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.PostItPalettes
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NoteEditorSheet(
    note: MemoNoteEntity?,
    categories: List<CustomCategoryEntity>,
    isArabic: Boolean = false,
    assistantName: String = "Mémo",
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
    onDiscussNote: ((MemoNoteEntity) -> Unit)? = null,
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
                    text = if (isArabic) {
                        if (note == null) "ملاحظة جديدة" else "تعديل الملاحظة"
                    } else {
                        if (note == null) "Nouvelle fiche" else "Modifier la fiche"
                    },
                    style = MaterialTheme.typography.headlineSmall,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (note != null && onDiscussNote != null) {
                        IconButton(
                            onClick = {
                                onDismiss()
                                onDiscussNote(note)
                            },
                            modifier = Modifier.testTag("editor_discuss_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Forum,
                                contentDescription = if (isArabic) "مناقشة مع $assistantName" else "Parler avec $assistantName",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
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
                                contentDescription = if (isArabic) "مشاركة" else "Partager",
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
                                contentDescription = if (isArabic) "نقل إلى المهملات" else "Mettre à la corbeille",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = if (isArabic) "إغلاق" else "Fermer")
                    }
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(if (isArabic) "العنوان" else "Titre") },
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
                Text(if (isArabic) "المحتوى" else "Contenu", style = MaterialTheme.typography.labelLarge)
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
                    label = { Text(if (isArabic) "قائمة مهام" else "Liste à cocher") },
                    modifier = Modifier.testTag("editor_checklist_toggle"),
                )
            }

            if (checklistMode) {
                val items = ChecklistHelper.parseItems(content)
                val todayStr = ChecklistHelper.todayIso()
                val overdueCount = items.count { ChecklistHelper.isOverdue(it, todayStr) }
                val nextStep = ChecklistHelper.nextDatedStep(content)
                if (nextStep != null || overdueCount > 0) {
                    Text(
                        text = buildString {
                            if (overdueCount > 0) {
                                append(if (isArabic) "$overdueCount خطوة متأخرة" else "$overdueCount étape(s) en retard")
                            }
                            if (nextStep != null) {
                                if (isNotEmpty()) append(" · ")
                                append(if (isArabic) "التالية: ${nextStep.dueDateIso}" else "Prochaine : ${nextStep.dueDateIso}")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (overdueCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items.forEach { item ->
                        val isOverdue = ChecklistHelper.isOverdue(item, todayStr)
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
                                        contentDescription = if (item.isChecked) {
                                            if (isArabic) "إلغاء التحديد" else "Décocher"
                                        } else {
                                            if (isArabic) "تحديد" else "Cocher"
                                        },
                                        tint = if (item.isChecked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        textDecoration = if (item.isChecked) TextDecoration.LineThrough else TextDecoration.None,
                                        color = if (item.isChecked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                    )
                                    item.dueDateIso?.let { iso ->
                                        Text(
                                            text = if (isOverdue) {
                                                if (isArabic) "متأخرة · $iso" else "En retard · $iso"
                                            } else {
                                                iso
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        if (item.dueDateIso != null) {
                                            content = ChecklistHelper.setItemDueDate(content, item.lineIndex, null)
                                        } else {
                                            val cal = Calendar.getInstance()
                                            DatePickerDialog(
                                                context,
                                                { _, year, month, dayOfMonth ->
                                                    val iso = ChecklistHelper.formatIsoDate(year, month, dayOfMonth)
                                                    content = ChecklistHelper.setItemDueDate(content, item.lineIndex, iso)
                                                },
                                                cal.get(Calendar.YEAR),
                                                cal.get(Calendar.MONTH),
                                                cal.get(Calendar.DAY_OF_MONTH),
                                            ).show()
                                        }
                                    },
                                    modifier = Modifier.testTag("editor_step_date_${item.lineIndex}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Event,
                                        contentDescription = if (item.dueDateIso != null) {
                                            if (isArabic) "إزالة تاريخ الخطوة" else "Retirer la date"
                                        } else {
                                            if (isArabic) "تحديد تاريخ للخطوة" else "Dater cette étape"
                                        },
                                        tint = if (item.dueDateIso != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                if (item.dueDateIso != null) {
                                    IconButton(
                                        onClick = {
                                            DeviceActionHelper.openCalendarInsert(
                                                context = context,
                                                title = item.text,
                                                description = title.trim(),
                                                beginTimeMs = item.dueDateMs,
                                                isArabic = isArabic,
                                            )
                                        },
                                        modifier = Modifier.testTag("editor_step_calendar_${item.lineIndex}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.CalendarMonth,
                                            contentDescription = if (isArabic) "إضافة إلى التقويم" else "Ajouter à l’agenda",
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { content = ChecklistHelper.removeItemAt(content, item.lineIndex) },
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = if (isArabic) "إزالة" else "Retirer",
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
                            placeholder = { Text(if (isArabic) "أضف عنصراً…" else "Ajouter un élément…") },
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
                            Icon(Icons.Filled.Add, contentDescription = if (isArabic) "إضافة" else "Ajouter")
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text(if (isArabic) "محتوى الملاحظة" else "Contenu du mémo") },
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_content_input"),
                )
            }

            Text(if (isArabic) "التصنيف" else "Catégorie", style = MaterialTheme.typography.labelLarge)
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

            Text(if (isArabic) "لون البطاقة" else "Couleur du post-it", style = MaterialTheme.typography.labelLarge)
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
                label = { Text(if (isArabic) "الوسوم (مفصولة بفاصلة)" else "Tags (séparés par des virgules)") },
                placeholder = { Text(if (isArabic) "عاجل، فكرة، عائلة" else "urgent, idée, famille") },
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
                            Text(if (isArabic) "تذكير" else "Rappel", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = reminderAt?.let { FrenchDateParser.formatShortDate(it) }
                                    ?: if (isArabic) "لا يوجد تذكير مبرمج" else "Aucun rappel programmé",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (reminderAt != null) {
                            TextButton(onClick = { reminderAt = null }) {
                                Text(if (isArabic) "إزالة" else "Retirer")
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
                            Text(
                                if (isArabic) {
                                    if (reminderAt == null) "اختيار" else "تغيير"
                                } else {
                                    if (reminderAt == null) "Choisir" else "Changer"
                                }
                            )
                        }
                    }
                }
            }

            if (reminderAt != null) {
                val recOptions = if (isArabic) {
                    listOf("NONE" to "مرة واحدة", "DAILY" to "يومياً", "WEEKLY" to "أسبوعياً")
                } else {
                    listOf("NONE" to "Une fois", "DAILY" to "Chaque jour", "WEEKLY" to "Chaque semaine")
                }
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
                    recOptions.forEach { (key, label) ->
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
                            Text(if (isArabic) "تثبيت" else "Épingler", style = MaterialTheme.typography.bodyMedium)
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
                            Text(if (isArabic) "خاصة" else "Privée", style = MaterialTheme.typography.bodyMedium)
                        }
                        Switch(checked = isPrivate, onCheckedChange = { isPrivate = it })
                    }
                }
            }

            if (isPrivate) {
                Text(
                    text = if (isArabic) {
                        "هذه الملاحظة خاصة: لن يتم إرسالها أبداً إلى أي خدمة عبر الإنترنت."
                    } else {
                        "Cette fiche est marquée privée : elle ne sera jamais envoyée à un service en ligne."
                    },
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
                Text(
                    if (isArabic) "حفظ الملاحظة" else "Enregistrer la fiche",
                    style = MaterialTheme.typography.titleSmall,
                )
            }
        }
    }

    if (showDeleteConfirm && note != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(if (isArabic) "نقل إلى المهملات؟" else "Mettre à la corbeille ?") },
            text = {
                Text(
                    if (isArabic) {
                        "سيتم نقل « ${note.title} » إلى سلة المهملات ويمكنك استعادتها لاحقاً."
                    } else {
                        "La fiche « ${note.title} » sera déplacée dans la corbeille. Tu pourras la restaurer plus tard."
                    }
                )
            },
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
                    Text(if (isArabic) "نقل إلى المهملات" else "Mettre à la corbeille")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(if (isArabic) "إلغاء" else "Annuler")
                }
            },
        )
    }
}
