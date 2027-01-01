package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.LearnedFact

@Composable
fun LearnedMemoryCard(
    assistantName: String,
    facts: List<LearnedFact>,
    isArabic: Boolean = false,
    onAddFact: (String, String) -> Unit,
    onRemoveFact: (String) -> Unit,
    onClearAll: () -> Unit,
    onUpdateFact: ((String, String, String) -> Unit)? = null,
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }
    var editingFact by remember { mutableStateOf<LearnedFact?>(null) }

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
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                    Text(
                        if (isArabic) "الذاكرة التكيفية" else "Mémoire adaptative",
                        style = MaterialTheme.typography.titleLarge,
                    )
                }

                OutlinedButton(
                    onClick = { showAddDialog = true },
                    modifier = Modifier.testTag("add_learned_fact_button"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isArabic) "إضافة" else "Ajouter")
                }
            }

            Text(
                text = if (isArabic) {
                    "ما تعلّمه $assistantName مع الوقت (التفضيلات، العمل، العائلة، العادات). يبقى 100٪ على هاتفك."
                } else {
                    "Ce que $assistantName a appris au fil du temps (préférences, travail, proches, habitudes). Tout reste à 100% sur ton appareil."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (facts.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (isArabic) {
                            "لا توجد ذكريات بعد. قل له تلقائياً « أحب القهوة بدون سكر » أو « اسمي كريم » وسيتذكرك دائماً!"
                        } else {
                            "Aucun fait mémorisé pour l’instant. Dis-lui spontanément « J'adore le café sans sucre » ou « Mon fils s'appelle Lucas », il l'apprendra automatiquement !"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    facts.forEach { item ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.category,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                    )
                                    Text(
                                        text = item.fact,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                                if (onUpdateFact != null) {
                                    IconButton(
                                        onClick = { editingFact = item },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Edit,
                                            contentDescription = if (isArabic) "تعديل هذه الذكرى" else "Corriger ce souvenir",
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onRemoveFact(item.id) },
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = if (isArabic) "حذف هذه الذكرى" else "Supprimer ce souvenir",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = { showClearDialog = true },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isArabic) "مسح الذاكرة المتعلّمة" else "Effacer la mémoire apprise")
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var newFact by remember { mutableStateOf("") }
        var category by remember { mutableStateOf(if (isArabic) "التفضيلات" else "Préférences") }
        val categoryOptions = if (isArabic) {
            listOf("التفضيلات", "العائلة", "العمل", "العادات", "متفرقات")
        } else {
            listOf("Préférences", "Entourage", "Travail", "Habitudes", "Divers")
        }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(if (isArabic) "تعلّم معلومة جديدة" else "Apprendre un nouveau fait") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newFact,
                        onValueChange = { newFact = it },
                        label = { Text(if (isArabic) "المعلومة للحفظ" else "Information à retenir") },
                        placeholder = {
                            Text(
                                if (isArabic) "مثال: أفضّل الاجتماعات في الصباح"
                                else "Ex: Préfère les réunions le matin"
                            )
                        },
                        singleLine = false,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(if (isArabic) "التصنيف :" else "Catégorie :", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        categoryOptions.take(3).forEach { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat) },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newFact.isNotBlank()) {
                            onAddFact(newFact, category)
                            showAddDialog = false
                        }
                    },
                    enabled = newFact.isNotBlank(),
                ) {
                    Text(if (isArabic) "حفظ" else "Enregistrer")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text(if (isArabic) "إلغاء" else "Annuler") }
            },
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(if (isArabic) "مسح الذاكرة المتعلّمة؟" else "Réinitialiser la mémoire ?") },
            text = {
                Text(
                    if (isArabic) {
                        "سيتم حذف جميع الذكريات المتعلّمة عنك. لن تتأثر ملاحظاتك أو سجل المحادثات."
                    } else {
                        "Tous les faits appris sur toi seront supprimés. Tes fiches et ton journal ne seront pas affectés."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onClearAll()
                        showClearDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(if (isArabic) "مسح الكل" else "Tout effacer")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text(if (isArabic) "إلغاء" else "Annuler") }
            },
        )
    }

    editingFact?.let { target ->
        var editedText by remember(target.id) { mutableStateOf(target.fact) }
        var editedCategory by remember(target.id) { mutableStateOf(target.category) }
        val categoryOptions = if (isArabic) {
            listOf("التفضيلات", "العائلة", "العمل", "العادات", "متفرقات")
        } else {
            listOf("Préférences", "Entourage", "Travail", "Habitudes", "Divers")
        }
        AlertDialog(
            onDismissRequest = { editingFact = null },
            title = { Text(if (isArabic) "تصحيح الذكرى" else "Corriger ce souvenir") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editedText,
                        onValueChange = { editedText = it },
                        label = { Text(if (isArabic) "المعلومة" else "Information mémorisée") },
                        singleLine = false,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(if (isArabic) "التصنيف :" else "Catégorie :", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        categoryOptions.take(3).forEach { cat ->
                            FilterChip(
                                selected = editedCategory == cat,
                                onClick = { editedCategory = cat },
                                label = { Text(cat) },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (editedText.isNotBlank()) {
                            onUpdateFact?.invoke(target.id, editedText, editedCategory)
                            editingFact = null
                        }
                    },
                    enabled = editedText.isNotBlank(),
                ) {
                    Text(if (isArabic) "حفظ" else "Enregistrer")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingFact = null }) { Text(if (isArabic) "إلغاء" else "Annuler") }
            },
        )
    }
}
