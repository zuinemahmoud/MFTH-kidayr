package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import com.example.llm.LocalModelCatalog
import com.example.voice.VoskUiState

@Composable
fun VoskSettingsCard(
    voskState: VoskUiState,
    preferVosk: Boolean,
    isArabic: Boolean = false,
    onPreferVoskChange: (Boolean) -> Unit,
    onDownloadVosk: () -> Unit,
    onImportVoskZip: (android.net.Uri) -> Unit,
    onDeleteVosk: () -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    val zipPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onImportVoskZip(uri)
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
                    imageVector = Icons.Filled.GraphicEq,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    if (isArabic) "إملاء احتياطي (Vosk عربي)" else "Dictée de secours (Vosk français)",
                    style = MaterialTheme.typography.titleLarge,
                )
            }

            Text(
                text = if (voskState.isInstalled) {
                    if (isArabic) {
                        "النموذج العربي مثبت (${LocalModelCatalog.formatBytes(voskState.modelSizeBytes)}). يُستخدم تلقائياً عند عدم توفر Android دون إنترنت."
                    } else {
                        "Modèle français installé (${LocalModelCatalog.formatBytes(voskState.modelSizeBytes)}). Utilisé automatiquement si Android hors ligne est indisponible."
                    }
                } else {
                    if (isArabic) {
                        "نموذج عربي قياسي (~318 ميغابايت)، قابل للتحميل أو الاستيراد (.zip) للتعرف على الصوت 100% دون إنترنت."
                    } else {
                        "Petit modèle français (~41 Mo), téléchargeable ou importable (.zip) pour une reconnaissance 100% hors ligne sur tous les téléphones."
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (voskState.isInstalled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
            )

            voskState.statusMessage?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (voskState.isDownloading) {
                val p = voskState.downloadProgress
                if (p != null) {
                    LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                    Text(
                        text = "${(p * 100).toInt().coerceIn(0, 100)} %",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            } else if (voskState.isInstalled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (isArabic) "استخدام Vosk أولاً" else "Utiliser Vosk en priorité",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = if (isArabic) {
                                "تحويل الإملاء دون إنترنت إلى Vosk حتى لو كان Android جاهزاً"
                            } else {
                                "Bascule la dictée hors ligne sur Vosk même si Android est prêt"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = preferVosk, onCheckedChange = onPreferVoskChange)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(
                            Icons.Filled.DeleteOutline,
                            contentDescription = if (isArabic) "حذف نموذج Vosk" else "Supprimer le modèle Vosk",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onDownloadVosk,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("download_vosk_button"),
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isArabic) "تحميل" else "Télécharger")
                    }
                    OutlinedButton(
                        onClick = { zipPicker.launch(arrayOf("application/zip", "*/*")) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("import_vosk_button"),
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isArabic) "استيراد .zip" else "Importer .zip")
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(if (isArabic) "حذف نموذج Vosk؟" else "Supprimer le modèle Vosk ?") },
            text = { Text(if (isArabic) "يمكنك إعادة تحميله أو استيراده في أي وقت." else "Tu pourras le retélécharger ou le réimporter à tout moment.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteVosk()
                        confirmDelete = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(if (isArabic) "حذف" else "Supprimer")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(if (isArabic) "إلغاء" else "Annuler") }
            },
        )
    }
}
