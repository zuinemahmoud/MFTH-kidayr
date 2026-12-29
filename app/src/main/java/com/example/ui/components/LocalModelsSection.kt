package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.llm.DownloadState
import com.example.llm.InstalledModel
import com.example.llm.LlmEngineState
import com.example.llm.LocalModelCatalog
import com.example.llm.LocalModelSpec
import com.example.llm.RamAdvice

@Composable
fun LocalModelsSection(
    ramAdvice: RamAdvice,
    engineState: LlmEngineState,
    installedModels: List<InstalledModel>,
    activeModelFileName: String?,
    downloads: Map<String, DownloadState>,
    importProgress: String?,
    onSelectAndLoadModel: (InstalledModel) -> Unit,
    onUnloadModel: () -> Unit,
    onDeleteModel: (InstalledModel) -> Unit,
    onImportModelUri: (android.net.Uri) -> Unit,
    onStartDownload: (LocalModelSpec, String?) -> Unit,
    onDownloadCustomUrl: (String, String, String?) -> Unit,
    onPauseDownload: (String) -> Unit,
    onCancelDownload: (String, String) -> Unit,
) {
    var modelToDelete by remember { mutableStateOf<InstalledModel?>(null) }
    var downloadSpecForToken by remember { mutableStateOf<LocalModelSpec?>(null) }
    var showCustomUrlDialog by remember { mutableStateOf(false) }

    val modelPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onImportModelUri(uri)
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Memory,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(text = "Cerveau local (LiteRT-LM)", style = MaterialTheme.typography.titleLarge)
            }

            // Real RAM detection advice
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = ramAdvice.headlineFr,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }

            // Engine runtime state
            val stateText = when (engineState) {
                is LlmEngineState.Idle -> "Aucun modèle chargé en mémoire. Les commandes simples fonctionnent toujours."
                is LlmEngineState.Loading -> "Chargement de ${engineState.modelName}…"
                is LlmEngineState.Ready -> "Actif en mémoire : ${engineState.modelName}"
                is LlmEngineState.ReleasedLowMemory -> "Modèle ${engineState.previousModelName} libéré automatiquement (mémoire faible)."
                is LlmEngineState.Error -> engineState.message
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    if (engineState is LlmEngineState.Loading) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    }
                    Text(
                        text = stateText,
                        style = MaterialTheme.typography.bodySmall,
                        color = when (engineState) {
                            is LlmEngineState.Error -> MaterialTheme.colorScheme.error
                            is LlmEngineState.Ready -> MaterialTheme.colorScheme.secondary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                if (engineState is LlmEngineState.Ready) {
                    TextButton(onClick = onUnloadModel) {
                        Text("Décharger")
                    }
                }
            }

            // Import from phone storage
            if (importProgress != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(importProgress, style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { modelPicker.launch(arrayOf("*/*")) },
                    enabled = importProgress == null,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("import_litertlm_button"),
                ) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Importer .litertlm")
                }
                OutlinedButton(
                    onClick = { showCustomUrlDialog = true },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Lien direct")
                }
            }

            // Installed models
            if (installedModels.isNotEmpty()) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                Text("Modèles installés (${installedModels.size})", style = MaterialTheme.typography.titleSmall)
                installedModels.forEach { installed ->
                    val isSelected = installed.fileName == activeModelFileName
                    val isLoaded = engineState is LlmEngineState.Ready && engineState.fileName == installed.fileName
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = installed.fileName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    if (isLoaded) {
                                        Icon(
                                            Icons.Filled.CheckCircle,
                                            contentDescription = "Chargé",
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = LocalModelCatalog.formatBytes(installed.sizeBytes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (!isLoaded) {
                                TextButton(onClick = { onSelectAndLoadModel(installed) }) {
                                    Text("Charger")
                                }
                            }
                            IconButton(onClick = { modelToDelete = installed }) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = "Supprimer ${installed.fileName}",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }

            // Catalog
            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
            Text("Modèles recommandés (téléchargement avec reprise)", style = MaterialTheme.typography.titleSmall)

            LocalModelCatalog.models.forEach { spec ->
                val installed = installedModels.find { it.fileName == spec.fileName }
                val dl = downloads[spec.id]
                val recommended = spec.id in ramAdvice.recommendedModelIds

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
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
                                Text(spec.displayName, style = MaterialTheme.typography.titleSmall)
                                if (recommended) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                    ) {
                                        Text(
                                            text = "Conseillé",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                            Text(
                                text = spec.approxSizeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Text(
                            text = spec.summaryFr,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        if (dl != null) {
                            val frac = dl.progressFraction
                            if (frac != null) {
                                LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                            } else if (dl.isDownloading) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            val sizeLine = if (dl.totalBytes > 0L) {
                                "${LocalModelCatalog.formatBytes(dl.downloadedBytes)} / ${LocalModelCatalog.formatBytes(dl.totalBytes)}"
                            } else {
                                LocalModelCatalog.formatBytes(dl.downloadedBytes)
                            }
                            Text(
                                text = dl.errorMessage ?: if (dl.isDownloading) "Téléchargement : $sizeLine" else "En pause : $sizeLine",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (dl.errorMessage != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (dl.isDownloading) {
                                    OutlinedButton(onClick = { onPauseDownload(spec.id) }) {
                                        Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Pause")
                                    }
                                } else {
                                    Button(onClick = {
                                        if (spec.mayRequireHfToken || dl.requiresAuth) {
                                            downloadSpecForToken = spec
                                        } else {
                                            onStartDownload(spec, null)
                                        }
                                    }) {
                                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(if (dl.requiresAuth) "Jeton HF" else "Reprendre")
                                    }
                                }
                                TextButton(onClick = { onCancelDownload(spec.id, spec.fileName) }) {
                                    Text("Annuler", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        } else if (installed != null) {
                            Text(
                                text = "Déjà installé dans le stockage privé.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                Button(
                                    onClick = {
                                        if (spec.mayRequireHfToken) {
                                            downloadSpecForToken = spec
                                        } else {
                                            onStartDownload(spec, null)
                                        }
                                    },
                                    modifier = Modifier.testTag("download_model_${spec.id}"),
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Télécharger")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    downloadSpecForToken?.let { spec ->
        var hfToken by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { downloadSpecForToken = null },
            title = { Text("Télécharger ${spec.displayName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Certains modèles Gemma sur Hugging Face demandent d’accepter leur licence. Tu peux laisser vide pour tenter un téléchargement public, ou coller un jeton d’accès Hugging Face (non enregistré sur disque).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = hfToken,
                        onValueChange = { hfToken = it },
                        label = { Text("Jeton Hugging Face (optionnel)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onStartDownload(spec, hfToken.takeIf { it.isNotBlank() })
                    downloadSpecForToken = null
                }) {
                    Text("Lancer")
                }
            },
            dismissButton = {
                TextButton(onClick = { downloadSpecForToken = null }) { Text("Annuler") }
            },
        )
    }

    if (showCustomUrlDialog) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        var token by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCustomUrlDialog = false },
            title = { Text("Télécharger depuis un lien direct") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Nom du fichier (.litertlm)") },
                        placeholder = { Text("mon-modele.litertlm") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("URL HTTPS directe") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        label = { Text("Jeton Bearer (optionnel)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val fileName = name.trim().ifEmpty { "modele-perso.litertlm" }.let {
                            if (it.endsWith(".litertlm", true)) it else "$it.litertlm"
                        }
                        onDownloadCustomUrl(fileName, url.trim(), token.takeIf { it.isNotBlank() })
                        showCustomUrlDialog = false
                    },
                    enabled = url.startsWith("https://"),
                ) {
                    Text("Télécharger")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomUrlDialog = false }) { Text("Annuler") }
            },
        )
    }

    modelToDelete?.let { model ->
        AlertDialog(
            onDismissRequest = { modelToDelete = null },
            title = { Text("Supprimer ce modèle ?") },
            text = {
                Text("« ${model.fileName} » (${LocalModelCatalog.formatBytes(model.sizeBytes)}) sera supprimé du stockage privé.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteModel(model)
                        modelToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("Supprimer")
                }
            },
            dismissButton = {
                TextButton(onClick = { modelToDelete = null }) { Text("Annuler") }
            },
        )
    }
}
