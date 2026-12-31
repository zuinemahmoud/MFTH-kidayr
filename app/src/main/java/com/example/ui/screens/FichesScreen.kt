package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.CustomCategoryEntity
import com.example.data.MemoNoteEntity
import com.example.domain.FrenchDateParser
import com.example.domain.MemoryAuditReport
import com.example.ui.components.MemoryAuditSheet
import com.example.ui.components.NoteEditorSheet
import com.example.ui.components.PostItNoteCard
import com.example.ui.components.TrashSheet
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.PostItPalettes

@Composable
fun FichesScreen(
    notes: List<MemoNoteEntity>,
    trashedNotes: List<MemoNoteEntity>,
    upcomingReminders: List<MemoNoteEntity>,
    categories: List<CustomCategoryEntity>,
    searchQuery: String,
    semanticSearchEnabled: Boolean,
    selectedCategory: String?,
    isArabic: Boolean = false,
    assistantName: String = "Mémo",
    onSearchQueryChange: (String) -> Unit,
    onSemanticSearchChange: (Boolean) -> Unit,
    onSelectCategory: (String?) -> Unit,
    onSaveNote: (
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
    onMoveToTrash: (MemoNoteEntity) -> Unit,
    onRestoreFromTrash: (MemoNoteEntity) -> Unit,
    onDeletePermanently: (MemoNoteEntity) -> Unit,
    onEmptyTrash: () -> Unit,
    onAddCategory: (String, String) -> Unit,
    auditReport: MemoryAuditReport?,
    hasLocalModel: Boolean,
    onRequestAudit: () -> Unit,
    onApplySuggestedCategory: (MemoNoteEntity, String) -> Unit,
    onAskAiSummary: () -> Unit,
    onToggleChecklistItem: (MemoNoteEntity, Int) -> Unit = { _, _ -> },
    onShareNote: (MemoNoteEntity) -> Unit = {},
    onShareText: (String) -> Unit = {},
    pendingNoteIdToOpen: Long? = null,
    onConsumePendingNoteToOpen: () -> Unit = {},
    onTogglePin: (MemoNoteEntity) -> Unit = {},
    onDiscussNote: (MemoNoteEntity) -> Unit = {},
) {
    var editingNote by remember { mutableStateOf<MemoNoteEntity?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var showTrash by remember { mutableStateOf(false) }
    var showAudit by remember { mutableStateOf(false) }
    var showNewCategoryDialog by remember { mutableStateOf(false) }

    LaunchedEffect(pendingNoteIdToOpen, notes) {
        val targetId = pendingNoteIdToOpen ?: return@LaunchedEffect
        if (targetId == 0L) {
            editingNote = null
            showEditor = true
            onConsumePendingNoteToOpen()
        } else {
            val match = notes.find { it.id == targetId }
            if (match != null) {
                editingNote = match
                showEditor = true
                onConsumePendingNoteToOpen()
            } else if (notes.isNotEmpty()) {
                onConsumePendingNoteToOpen()
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 900.dp)
                .align(Alignment.TopCenter),
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 14.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = if (isArabic) "الملاحظات" else "Fiches",
                        style = MaterialTheme.typography.headlineLarge,
                    )
                    Text(
                        text = if (isArabic) {
                            "${notes.size} ملاحظة" + if (selectedCategory != null) " في $selectedCategory" else ""
                        } else {
                            "${notes.size} post-it${if (notes.size > 1) "s" else ""}" +
                                if (selectedCategory != null) " dans $selectedCategory" else ""
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            onRequestAudit()
                            showAudit = true
                        },
                        modifier = Modifier.testTag("open_memory_audit_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = if (isArabic) "تحليل الذاكرة" else "Analyse mémoire",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    IconButton(
                        onClick = { showTrash = true },
                        modifier = Modifier.testTag("open_trash_button"),
                    ) {
                        BadgedBox(
                            badge = {
                                if (trashedNotes.isNotEmpty()) {
                                    Badge { Text(trashedNotes.size.toString()) }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = if (isArabic) "سلة المهملات" else "Ouvrir la corbeille",
                            )
                        }
                    }
                }
            }

            // Full-text Search
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = {
                    Text(
                        if (isArabic) {
                            if (semanticSearchEnabled) "البحث بالمعنى…" else "ابحث في ملاحظاتك…"
                        } else {
                            if (semanticSearchEnabled) "Rechercher par le sens…" else "Rechercher dans tes fiches…"
                        }
                    )
                },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Filled.Close, contentDescription = if (isArabic) "مسح البحث" else "Effacer la recherche")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(26.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("notes_search_input"),
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Search Mode Selector: Full-text vs Semantic (offline concept + trigram)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = !semanticSearchEnabled,
                    onClick = { onSemanticSearchChange(false) },
                    label = { Text(if (isArabic) "نص كامل" else "Plein texte") },
                    modifier = Modifier.testTag("search_mode_fts"),
                )
                FilterChip(
                    selected = semanticSearchEnabled,
                    onClick = { onSemanticSearchChange(true) },
                    label = { Text(if (isArabic) "بالمعنى" else "Par le sens") },
                    modifier = Modifier.testTag("search_mode_semantic"),
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Category Filter Chips + Add Custom Category
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { onSelectCategory(null) },
                    label = { Text(if (isArabic) "الكل" else "Toutes") },
                )
                categories.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory.equals(cat.name, ignoreCase = true),
                        onClick = {
                            onSelectCategory(if (selectedCategory == cat.name) null else cat.name)
                        },
                        label = { Text(cat.name) },
                    )
                }
                FilterChip(
                    selected = false,
                    onClick = { showNewCategoryDialog = true },
                    leadingIcon = {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text(if (isArabic) "تصنيف" else "Catégorie") },
                    modifier = Modifier.testTag("add_category_chip"),
                )
            }

            // Upcoming reminders quick strip
            if (upcomingReminders.isNotEmpty() && searchQuery.isEmpty() && selectedCategory == null) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    upcomingReminders.take(5).forEach { remNote ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                            modifier = Modifier.clickable {
                                editingNote = remNote
                                showEditor = true
                            },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.NotificationsActive,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "${remNote.title} · ${FrenchDateParser.formatFrenchDateTime(remNote.reminderAt ?: remNote.updatedAt)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Post-it Staggered Grid or Empty State
            if (notes.isEmpty()) {
                val previewPainter = if (LocalInspectionMode.current) {
                    painterResource(R.drawable.img_empty_memo_desk)
                } else {
                    null
                }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AsyncImage(
                        model = R.drawable.img_empty_memo_desk,
                        contentDescription = "Post-it et microphone sur bureau crème",
                        placeholder = previewPainter,
                        error = previewPainter,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(180.dp)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(28.dp)),
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = if (isArabic) {
                            if (searchQuery.isNotBlank()) "لم يُعثر على ملاحظات" else "لا توجد ملاحظات بعد"
                        } else {
                            if (searchQuery.isNotBlank()) "Aucune fiche trouvée" else "Aucune fiche pour le moment"
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (isArabic) {
                            if (searchQuery.isNotBlank()) {
                                "جرّب كلمة بحث أخرى أو فعّل البحث بالمعنى."
                            } else {
                                "قل « سجل… » لـ $assistantName أو اضغط على + لإنشاء أول ملاحظة."
                            }
                        } else {
                            if (searchQuery.isNotBlank()) {
                                if (semanticSearchEnabled) {
                                    "Aucune fiche proche trouvée par le sens. Essaie un autre terme."
                                } else {
                                    "Je n’ai rien noté là-dessus. Essaie un autre mot-clé ou la recherche par le sens."
                                }
                            } else {
                                "Dis « Note ça… » à $assistantName dans Parler ou appuie sur + pour créer ton premier post-it."
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(64.dp))
                }
            } else {
                LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Adaptive(minSize = 158.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalItemSpacing = 12.dp,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(notes, key = { it.id }) { note ->
                        PostItNoteCard(
                            note = note,
                            onClick = {
                                editingNote = note
                                showEditor = true
                            },
                            isArabic = isArabic,
                            onToggleChecklistItem = onToggleChecklistItem,
                            onShareNote = onShareNote,
                            onTogglePin = onTogglePin,
                            onDiscussNote = onDiscussNote,
                        )
                    }
                }
            }
        }

        // FAB to add new post-it
        ExtendedFloatingActionButton(
            onClick = {
                editingNote = null
                showEditor = true
            },
            icon = { Icon(Icons.Filled.Add, contentDescription = null) },
            text = { Text(if (isArabic) "ملاحظة جديدة" else "Nouvelle fiche") },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("add_note_fab"),
        )
    }

    if (showEditor) {
        NoteEditorSheet(
            note = editingNote,
            categories = categories,
            isArabic = isArabic,
            assistantName = assistantName,
            onDismiss = { showEditor = false },
            onSave = onSaveNote,
            onRequestDelete = onMoveToTrash,
            onShareNote = onShareText,
            onDiscussNote = onDiscussNote,
        )
    }

    if (showTrash) {
        TrashSheet(
            trashedNotes = trashedNotes,
            onDismiss = { showTrash = false },
            onRestore = onRestoreFromTrash,
            onDeletePermanently = onDeletePermanently,
            onEmptyTrash = onEmptyTrash,
        )
    }

    if (showAudit && auditReport != null) {
        MemoryAuditSheet(
            report = auditReport,
            hasLocalModel = hasLocalModel,
            onDismiss = { showAudit = false },
            onApplyCategory = onApplySuggestedCategory,
            onTrashDuplicate = { dup ->
                onMoveToTrash(dup)
                onRequestAudit()
            },
            onAskAiSummary = onAskAiSummary,
        )
    }

    if (showNewCategoryDialog) {
        AddCategoryDialog(
            isArabic = isArabic,
            onDismiss = { showNewCategoryDialog = false },
            onAdd = { name, color ->
                onAddCategory(name, color)
                showNewCategoryDialog = false
            },
        )
    }
}

@Composable
private fun AddCategoryDialog(
    isArabic: Boolean,
    onDismiss: () -> Unit,
    onAdd: (String, String) -> Unit,
) {
    val isDark = LocalIsDarkTheme.current
    var name by remember { mutableStateOf("") }
    var colorKey by remember { mutableStateOf("teal") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isArabic) "تصنيف جديد" else "Nouvelle catégorie") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(if (isArabic) "الاسم" else "Nom") },
                    placeholder = { Text(if (isArabic) "مثال: صحة، سفر…" else "Ex. Santé, Voyage…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    PostItPalettes.take(6).forEach { pal ->
                        val bg = if (isDark) pal.darkBg else pal.lightBg
                        val selected = colorKey == pal.key
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(bg)
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    shape = CircleShape,
                                )
                                .semantics { contentDescription = pal.labelFr }
                                .clickable { colorKey = pal.key },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(name, colorKey) },
                enabled = name.isNotBlank(),
            ) {
                Text(if (isArabic) "إضافة" else "Ajouter")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (isArabic) "إلغاء" else "Annuler") }
        },
    )
}
