package com.example.ui.screens

import android.Manifest
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.MemoSettings
import com.example.data.SaveBehavior
import com.example.data.ThemeMode
import com.example.domain.FrenchDateParser
import com.example.llm.DownloadState
import com.example.llm.InstalledModel
import com.example.llm.LlmEngineState
import com.example.llm.LocalModelSpec
import com.example.llm.RamAdvice
import com.example.online.OnlineProviderConfig
import com.example.reminders.ReminderScheduler
import com.example.domain.LearnedFact
import com.example.ui.components.LearnedMemoryCard
import com.example.ui.components.LocalModelsSection
import com.example.ui.components.OnlineSettingsSection
import com.example.ui.components.PersonalitySettingsCard
import com.example.ui.components.VoskSettingsCard
import com.example.voice.OfflinePackStatus
import com.example.voice.VoiceUiState
import com.example.voice.VoskUiState
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReglagesScreen(
    settings: MemoSettings,
    voiceState: VoiceUiState,
    activeNoteCount: Int,
    journalCount: Int,
    onThemeModeChange: (ThemeMode) -> Unit,
    onAppLanguageChange: (String) -> Unit,
    onJournalEnabledChange: (Boolean) -> Unit,
    onClearJournal: () -> Unit,
    onSaveBehaviorChange: (SaveBehavior) -> Unit,
    onTtsEnabledChange: (Boolean) -> Unit,
    onTtsRateChange: (Float) -> Unit,
    onTestTts: () -> Unit,
    onCheckStt: () -> Unit,
    onDownloadFrenchPack: () -> Unit,
    onOpenVoiceSettings: () -> Unit,
    onOpenTtsSettings: () -> Unit,
    onEveningSummaryChange: (Boolean, Int, Int) -> Unit,
    onPickBackupFolder: (android.net.Uri) -> Unit,
    onAutoBackupChange: (Boolean) -> Unit,
    onExportNow: () -> Unit,
    onImportFile: (android.net.Uri) -> Unit,
    ramAdvice: RamAdvice,
    llmState: LlmEngineState,
    installedModels: List<InstalledModel>,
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
    onlineProviders: List<OnlineProviderConfig>,
    onOnlineModeChange: (Boolean) -> Unit,
    onOnlineTtsChange: (Boolean) -> Unit,
    onOnlineSttChange: (Boolean) -> Unit,
    onUpsertProvider: (OnlineProviderConfig) -> Unit,
    onDeleteProvider: (String) -> Unit,
    onToggleProviderEnabled: (String, Boolean) -> Unit,
    onMoveProviderUp: (String) -> Unit,
    onMoveProviderDown: (String) -> Unit,
    voskState: VoskUiState,
    onPreferVoskChange: (Boolean) -> Unit,
    onDownloadVosk: () -> Unit,
    onImportVoskZip: (android.net.Uri) -> Unit,
    onDeleteVosk: () -> Unit,
    onSemanticSearchChange: (Boolean) -> Unit,
    learnedFacts: List<LearnedFact>,
    onAddLearnedFact: (String, String) -> Unit,
    onRemoveLearnedFact: (String) -> Unit,
    onClearLearnedFacts: () -> Unit,
    onAssistantNameChange: (String) -> Unit,
    onPersonalityStyleChange: (String) -> Unit,
    onPsychologyToneChange: (String) -> Unit,
    onCustomPersonalityInstructionsChange: (String) -> Unit,
    onFastAnswerModeChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    var showClearJournalConfirm by remember { mutableStateOf(false) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) onPickBackupFolder(uri)
    }

    val importPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onImportFile(uri)
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    val exactAlarmAllowed = remember { ReminderScheduler.canScheduleExactAlarms(context) }
    val notificationsAllowed = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    val isArabic = settings.appLanguage.lowercase().startsWith("ar")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .widthIn(max = 700.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 4.dp)) {
            Text(
                text = if (isArabic) "الإعدادات" else "Réglages",
                style = MaterialTheme.typography.headlineLarge,
            )
            Text(
                text = if (isArabic) {
                    "يعمل بالكامل دون إنترنت · $activeNoteCount ملاحظة · $journalCount رسالة"
                } else {
                    "Tout fonctionne hors ligne · $activeNoteCount fiche(s) · $journalCount échange(s)"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // 0. Langue / اللغة
        SettingsSectionCard(
            title = if (isArabic) "اللغة / Langue" else "Langue / اللغة",
            icon = Icons.Filled.Language,
        ) {
            val languages = listOf("fr" to "Français", "ar" to "العربية")
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                languages.forEachIndexed { index, (code, label) ->
                    SegmentedButton(
                        selected = (code == "ar") == isArabic,
                        onClick = { onAppLanguageChange(code) },
                        shape = SegmentedButtonDefaults.itemShape(index, languages.size),
                        modifier = Modifier.testTag("lang_chip_$code"),
                    ) {
                        Text(label)
                    }
                }
            }
            Text(
                text = if (isArabic) {
                    "تغيير اللغة يحدّث الواجهة (من اليمين لليسار)، الأوامر، التعرف الصوتي ونموذج Vosk."
                } else {
                    "Adapte l’interface (RTL en arabe), les commandes, la voix Android et Vosk."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // 1. Apparence
        SettingsSectionCard(
            title = if (isArabic) "المظهر" else "Apparence",
            icon = Icons.Filled.Palette,
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ThemeMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = settings.themeMode == mode,
                        onClick = { onThemeModeChange(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
                    ) {
                        Text(
                            if (isArabic) {
                                when (mode) {
                                    ThemeMode.SYSTEM -> "النظام"
                                    ThemeMode.LIGHT -> "فاتح"
                                    ThemeMode.DARK -> "داكن"
                                }
                            } else {
                                mode.labelFr
                            }
                        )
                    }
                }
            }
        }

        // 1b. Personnalité & Psychologie
        PersonalitySettingsCard(
            assistantName = settings.assistantName,
            personalityStyle = settings.personalityStyle,
            psychologyTone = settings.psychologyTone,
            customInstructions = settings.customPersonalityInstructions,
            fastAnswerMode = settings.fastAnswerMode,
            isArabic = isArabic,
            onAssistantNameChange = onAssistantNameChange,
            onPersonalityStyleChange = onPersonalityStyleChange,
            onPsychologyToneChange = onPsychologyToneChange,
            onCustomInstructionsChange = onCustomPersonalityInstructionsChange,
            onFastAnswerModeChange = onFastAnswerModeChange,
        )

        // 1c. Mémoire adaptative (ce que l'assistant a appris)
        LearnedMemoryCard(
            assistantName = settings.assistantName,
            facts = learnedFacts,
            onAddFact = onAddLearnedFact,
            onRemoveFact = onRemoveLearnedFact,
            onClearAll = onClearLearnedFacts,
        )

        // 2. Voix hors ligne (STT + TTS)
        SettingsSectionCard(
            title = if (isArabic) "الصوت دون إنترنت" else "Voix hors ligne",
            icon = Icons.Filled.Mic,
        ) {
            val sttLabel = if (isArabic) {
                when (voiceState.frenchPackStatus) {
                    OfflinePackStatus.READY -> "حزمة اللغة العربية دون إنترنت مثبتة"
                    OfflinePackStatus.MISSING_CAN_DOWNLOAD -> "حزمة اللغة العربية دون إنترنت غير مثبتة"
                    OfflinePackStatus.DOWNLOADING -> "جاري تحميل الحزمة العربية…"
                    OfflinePackStatus.UNAVAILABLE_ON_DEVICE -> "الإملاء دون إنترنت غير متاح على هذا الجهاز"
                    OfflinePackStatus.UNKNOWN_LEGACY_API -> "يرجى التحقق من إعدادات النظام"
                    OfflinePackStatus.CHECKING -> "جاري الفحص…"
                }
            } else {
                when (voiceState.frenchPackStatus) {
                    OfflinePackStatus.READY -> "Pack français hors ligne installé"
                    OfflinePackStatus.MISSING_CAN_DOWNLOAD -> "Pack français hors ligne manquant"
                    OfflinePackStatus.DOWNLOADING -> "Téléchargement du pack français…"
                    OfflinePackStatus.UNAVAILABLE_ON_DEVICE -> "Dictée hors ligne indisponible sur cet appareil"
                    OfflinePackStatus.UNKNOWN_LEGACY_API -> "Vérification système requise (Android 12)"
                    OfflinePackStatus.CHECKING -> "Vérification en cours…"
                }
            }
            Text(
                if (isArabic) "التعرف على الكلام (Android)" else "Reconnaissance vocale (Android)",
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = sttLabel,
                style = MaterialTheme.typography.bodySmall,
                color = if (voiceState.frenchPackStatus == OfflinePackStatus.READY) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = onCheckStt, modifier = Modifier.weight(1f)) {
                    Text(if (isArabic) "فحص" else "Vérifier")
                }
                if (voiceState.frenchPackStatus == OfflinePackStatus.MISSING_CAN_DOWNLOAD) {
                    Button(onClick = onDownloadFrenchPack, modifier = Modifier.weight(1f)) {
                        Text(if (isArabic) "تحميل" else "Télécharger")
                    }
                } else {
                    OutlinedButton(onClick = onOpenVoiceSettings, modifier = Modifier.weight(1f)) {
                        Text(if (isArabic) "الإعدادات" else "Paramètres")
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Réponses parlées (TTS)", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = voiceState.activeVoiceName.ifBlank { "Initialisation…" },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (voiceState.offlineTtsAvailable) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Switch(checked = settings.ttsEnabled, onCheckedChange = onTtsEnabledChange)
            }

            if (settings.ttsEnabled) {
                Text(
                    text = String.format(Locale.FRANCE, "Vitesse de parole : %.1f×", settings.ttsSpeechRate),
                    style = MaterialTheme.typography.labelMedium,
                )
                Slider(
                    value = settings.ttsSpeechRate,
                    onValueChange = onTtsRateChange,
                    valueRange = 0.7f..1.4f,
                    steps = 6,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(onClick = onTestTts, modifier = Modifier.weight(1f)) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Tester")
                    }
                    OutlinedButton(onClick = onOpenTtsSettings, modifier = Modifier.weight(1f)) {
                        Text("Voix Android")
                    }
                }
            }
        }

        // 2a. Dictée de secours Vosk (français / arabe hors ligne)
        VoskSettingsCard(
            voskState = voskState,
            preferVosk = settings.preferVosk,
            isArabic = isArabic,
            onPreferVoskChange = onPreferVoskChange,
            onDownloadVosk = onDownloadVosk,
            onImportVoskZip = onImportVoskZip,
            onDeleteVosk = onDeleteVosk,
        )

        // 2b. Cerveau local (LiteRT-LM — Étape 2)
        LocalModelsSection(
            ramAdvice = ramAdvice,
            engineState = llmState,
            installedModels = installedModels,
            activeModelFileName = settings.activeModelFileName,
            downloads = downloads,
            importProgress = importProgress,
            onSelectAndLoadModel = onSelectAndLoadModel,
            onUnloadModel = onUnloadModel,
            onDeleteModel = onDeleteModel,
            onImportModelUri = onImportModelUri,
            onStartDownload = onStartDownload,
            onDownloadCustomUrl = onDownloadCustomUrl,
            onPauseDownload = onPauseDownload,
            onCancelDownload = onCancelDownload,
        )

        // 3. Journal & Comportement
        SettingsSectionCard(title = "Journal et mémoire", icon = Icons.Filled.History) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Enregistrer le journal", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Garde chaque échange avec la date et l’heure",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = settings.journalEnabled, onCheckedChange = onJournalEnabledChange)
            }

            if (journalCount > 0) {
                OutlinedButton(
                    onClick = { showClearJournalConfirm = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Effacer le journal ($journalCount)", color = MaterialTheme.colorScheme.error)
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            Text("Propositions de sauvegarde", style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SaveBehavior.entries.forEach { behavior ->
                    FilterChip(
                        selected = settings.saveBehavior == behavior,
                        onClick = { onSaveBehaviorChange(behavior) },
                        label = { Text(behavior.labelFr) },
                    )
                }
            }
            Text(
                text = settings.saveBehavior.subtitleFr,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Recherche par le sens", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Index local hors ligne par concepts et trigrammes (prêt pour EmbeddingGemma 2)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.semanticSearchEnabled,
                    onCheckedChange = onSemanticSearchChange,
                )
            }
        }

        // 4. Rappels
        SettingsSectionCard(title = "Rappels et récapitulatif", icon = Icons.Filled.NotificationsActive) {
            if (!notificationsAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Autorisation notifications requise",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    Button(onClick = { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                        Text("Autoriser")
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Alarmes exactes", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = if (exactAlarmAllowed) {
                            "Autorisées — les rappels sonnent à la minute près"
                        } else {
                            "Non autorisées — les rappels peuvent avoir un léger décalage"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (exactAlarmAllowed) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                if (!exactAlarmAllowed) {
                    OutlinedButton(onClick = { ReminderScheduler.openExactAlarmSettings(context) }) {
                        Text("Régler")
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Récapitulatif du soir", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = String.format(
                            Locale.FRANCE,
                            "Notification quotidienne à %dh%02d",
                            settings.eveningSummaryHour,
                            settings.eveningSummaryMinute,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.eveningSummaryEnabled,
                    onCheckedChange = {
                        onEveningSummaryChange(it, settings.eveningSummaryHour, settings.eveningSummaryMinute)
                    },
                )
            }

            if (settings.eveningSummaryEnabled) {
                OutlinedButton(
                    onClick = {
                        TimePickerDialog(
                            context,
                            { _, hour, minute -> onEveningSummaryChange(true, hour, minute) },
                            settings.eveningSummaryHour,
                            settings.eveningSummaryMinute,
                            true,
                        ).show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Changer l’heure du récapitulatif")
                }
            }
        }

        // 5. Sauvegardes JSON + Markdown
        SettingsSectionCard(title = "Sauvegardes (JSON + Markdown)", icon = Icons.Filled.Save) {
            Text(
                text = settings.backupFolderUri?.let { "Dossier configuré : prêt à exporter" }
                    ?: "Aucun dossier choisi pour le moment",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            settings.lastBackupAt?.let { last ->
                Text(
                    text = "Dernière sauvegarde : ${FrenchDateParser.formatShortDate(last)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }

            OutlinedButton(
                onClick = { folderPicker.launch(null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pick_backup_folder_button"),
            ) {
                Icon(Icons.Filled.FolderOpen, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (settings.backupFolderUri == null) "Choisir un dossier" else "Changer de dossier")
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onExportNow,
                    enabled = settings.backupFolderUri != null,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("export_now_button"),
                ) {
                    Text("Exporter")
                }
                OutlinedButton(
                    onClick = { importPicker.launch(arrayOf("application/json", "*/*")) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("import_backup_button"),
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Importer")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Sauvegarde automatique quotidienne", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Exporte chaque jour JSON + Markdown dans ton dossier",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.autoBackupEnabled,
                    onCheckedChange = onAutoBackupChange,
                    enabled = settings.backupFolderUri != null,
                )
            }
        }

        // 5b. Mode en ligne (désactivé par défaut — Étape 4)
        OnlineSettingsSection(
            onlineModeEnabled = settings.onlineModeEnabled,
            onlineTtsEnabled = settings.onlineTtsEnabled,
            onlineSttEnabled = settings.onlineSttEnabled,
            providers = onlineProviders,
            onOnlineModeChange = onOnlineModeChange,
            onOnlineTtsChange = onOnlineTtsChange,
            onOnlineSttChange = onOnlineSttChange,
            onUpsertProvider = onUpsertProvider,
            onDeleteProvider = onDeleteProvider,
            onToggleProviderEnabled = onToggleProviderEnabled,
            onMoveProviderUp = onMoveProviderUp,
            onMoveProviderDown = onMoveProviderDown,
        )

        // 6. Mode hors ligne & transparence technique
        SettingsSectionCard(title = "Mode hors ligne et moteurs locaux", icon = Icons.Filled.CloudOff) {
            Text(
                text = "Hors ligne prioritaire : aucun compte, aucun serveur, aucun Firebase. Le mode en ligne reste désactivé tant que tu ne l’actives pas.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = "• Voix hors ligne : reconnaissance Android sur l’appareil, secours Vosk français (.zip), mains libres actif uniquement à l’écran.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "• Recherche par le sens : index local sans modèle (concepts français + trigrammes). Le moteur est isolé pour accueillir des vecteurs EmbeddingGemma 2 ultérieurement.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(20.dp))
    }

    if (showClearJournalConfirm) {
        AlertDialog(
            onDismissRequest = { showClearJournalConfirm = false },
            title = { Text("Effacer le journal ?") },
            text = { Text("Les $journalCount échange(s) seront supprimés. Tes fiches ne seront pas touchées.") },
            confirmButton = {
                Button(
                    onClick = {
                        onClearJournal()
                        showClearJournalConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("Effacer")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearJournalConfirm = false }) { Text("Annuler") }
            },
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable ColumnScope.() -> Unit,
) {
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
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(text = title, style = MaterialTheme.typography.titleLarge)
            }
            content()
        }
    }
}
