package com.example.ui.screens

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PictureInPictureAlt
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
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.AppThemePalette
import com.example.data.MemoSettings
import com.example.data.SaveBehavior
import com.example.data.SttEngineMode
import com.example.data.ThemeMode
import com.example.domain.FrenchDateParser
import com.example.llm.DownloadState
import com.example.llm.InstalledModel
import com.example.llm.LlmEngineState
import com.example.llm.LocalModelSpec
import com.example.llm.RamAdvice
import com.example.online.OnlineProviderConfig
import com.example.reminders.ReminderScheduler
import com.example.data.CompanionMood
import com.example.domain.FriendCompanionHelper
import com.example.domain.LearnedFact
import com.example.ui.components.CompanionProfileSheet
import com.example.ui.components.DebugDiagnosticsSheet
import com.example.ui.components.LearnedMemoryCard
import com.example.ui.components.LocalModelsSection
import com.example.ui.components.OnlineSettingsSection
import com.example.ui.components.PersonalitySettingsCard
import com.example.ui.components.VoiceLibrarySheet
import com.example.ui.components.VoskSettingsCard
import com.example.voice.OfflinePackStatus
import com.example.voice.TtsVoiceItem
import com.example.voice.VoiceUiState
import com.example.voice.VoskUiState
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReglagesScreen(
    settings: MemoSettings,
    voiceState: VoiceUiState,
    activeNoteCount: Int,
    journalCount: Int,
    onThemeModeChange: (ThemeMode) -> Unit,
    onThemePaletteChange: (AppThemePalette) -> Unit,
    onSttEngineModeChange: (SttEngineMode) -> Unit,
    onSelectVoice: (TtsVoiceItem) -> Unit,
    onPreviewVoice: (TtsVoiceItem) -> Unit,
    onDownloadAndroidVoices: () -> Unit,
    onRefreshVoices: () -> Unit,
    onDownloadSttPack: (String) -> Unit,
    onTtsPitchChange: (Float) -> Unit,
    onStartTestStt: () -> Unit,
    onShowFeedback: (String) -> Unit,
    onAppLanguageChange: (String) -> Unit,
    onJournalEnabledChange: (Boolean) -> Unit,
    onClearJournal: () -> Unit,
    onSaveBehaviorChange: (SaveBehavior) -> Unit,
    onTtsEnabledChange: (Boolean) -> Unit,
    onTtsRateChange: (Float) -> Unit,
    onTestTts: () -> Unit,
    onWarmPhraseCache: () -> Unit = {},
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
    onUserDisplayNameChange: (String) -> Unit = {},
    onCompanionMoodChange: (CompanionMood) -> Unit = {},
    onTriggerFriendAction: (String) -> Unit = {},
    onPersonalityStyleChange: (String) -> Unit,
    onPsychologyToneChange: (String) -> Unit,
    onCustomPersonalityInstructionsChange: (String) -> Unit,
    onFastAnswerModeChange: (Boolean) -> Unit,
    onMinimalistLaunchModeChange: (Boolean) -> Unit = {},
    onDailyRitualEnabledChange: (Boolean) -> Unit = {},
    onRitualNotificationChange: (Boolean, Int, Int) -> Unit = { _, _, _ -> },
    onBargeInAutoEnabledChange: (Boolean) -> Unit = {},
    onBargeInSensitivityChange: (Float) -> Unit = {},
    onSttPauseMsChange: (Int) -> Unit = {},
    onSttAutoOfflineFallbackChange: (Boolean) -> Unit = {},
    onFloatingBubbleEnabledChange: (Boolean) -> Unit = {},
    onPickDownloadsFolder: (Uri) -> Unit = {},
    onApplySoulProfile: ((com.example.domain.CompanionProfile) -> Unit)? = null,
    onUseTutoiementChange: ((Boolean) -> Unit)? = null,
    onHumorLevelChange: ((Int) -> Unit)? = null,
    onReplyLengthChange: ((Int) -> Unit)? = null,
    onSelectLiveVoice: ((TtsVoiceItem?) -> Unit)? = null,
    onProactivityLevelChange: ((com.example.domain.ProactivityLevel) -> Unit)? = null,
    onQuietHoursChange: ((Boolean, Int, Int) -> Unit)? = null,
    onToggleProactiveMute: ((Boolean) -> Unit)? = null,
    pendingEncryptedImportUri: Uri? = null,
    onExportEncrypted: ((String) -> Unit)? = null,
    onConfirmEncryptedImport: ((Uri, String) -> Unit)? = null,
    onDismissEncryptedImport: (() -> Unit)? = null,
    onUpdateLearnedFact: ((String, String, String) -> Unit)? = null,
    onAiRoutingModeChange: (com.example.data.AiRoutingMode) -> Unit = {},
    onCloudPrivacyChange: (Boolean, Boolean, Boolean) -> Unit = { _, _, _ -> },
) {
    val context = LocalContext.current
    var showClearJournalConfirm by remember { mutableStateOf(false) }
    var showVoiceLibrary by remember { mutableStateOf(false) }
    var showDebugSheet by remember { mutableStateOf(false) }
    var showCompanionProfile by remember { mutableStateOf(false) }
    var showEncryptExportDialog by remember { mutableStateOf(false) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) onPickBackupFolder(uri)
    }

    val downloadsFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) onPickDownloadsFolder(uri)
    }

    val importPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onImportFile(uri)
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    val floatingMicPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            if (Settings.canDrawOverlays(context)) {
                onFloatingBubbleEnabledChange(true)
            } else {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}"),
                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                runCatching { context.startActivity(intent) }
                onFloatingBubbleEnabledChange(true)
            }
        }
    }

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
                    "مع ${settings.assistantName} · دون إنترنت · $activeNoteCount ملاحظة · $journalCount رسالة"
                } else {
                    "Avec ${settings.assistantName} · Hors ligne · $activeNoteCount fiche(s) · $journalCount échange(s)"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Interactive Companion Profile Banner
        val rank = remember(settings.totalExchanges, learnedFacts.size, settings.streakDays) {
            FriendCompanionHelper.computeFriendshipRank(settings.totalExchanges, learnedFacts.size, settings.streakDays)
        }
        Surface(
            onClick = { showCompanionProfile = true },
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_companion_card"),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = settings.assistantName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "M",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = settings.assistantName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (isArabic) {
                            "${rank.titleAr} · ${settings.companionMood.statusAr}"
                        } else {
                            "${rank.titleFr} · ${settings.companionMood.statusFr}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Text(
                    text = if (isArabic) "تعديل" else "Modifier",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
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

        // 1. Apparence & Thèmes
        SettingsSectionCard(
            title = if (isArabic) "المظهر والألوان" else "Apparence & Thèmes",
            icon = Icons.Filled.Palette,
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ThemeMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = settings.themeMode == mode,
                        onClick = { onThemeModeChange(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
                    ) {
                        Text(if (isArabic) mode.labelAr else mode.labelFr)
                    }
                }
            }
            Text(
                text = if (isArabic) "لوحة الألوان" else "Palette de couleurs",
                style = MaterialTheme.typography.titleSmall,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AppThemePalette.entries.forEach { palette ->
                    val selected = settings.themePalette == palette
                    FilterChip(
                        selected = selected,
                        onClick = { onThemePaletteChange(palette) },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(Color(palette.previewHex))
                                    .border(
                                        width = if (selected) 2.dp else 0.dp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        shape = CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(11.dp),
                                    )
                                }
                            }
                        },
                        label = { Text(if (isArabic) palette.labelAr else palette.labelFr) },
                        modifier = Modifier.testTag("theme_palette_${palette.name}"),
                    )
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (isArabic) "الوضع البسيط عند التشغيل" else "Mode minimaliste au lancement",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = if (isArabic) {
                            "يفتح شاشة هادئة وسريعة جداً مع زر صوتي مباشر."
                        } else {
                            "Ouvre un écran épuré ultra-rapide centré sur la voix."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.minimalistLaunchMode,
                    onCheckedChange = onMinimalistLaunchModeChange,
                    modifier = Modifier.testTag("toggle_minimalist_launch"),
                )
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
            soulProfileKey = settings.soulProfile,
            useTutoiement = settings.useTutoiement,
            humorLevel = settings.humorLevel,
            replyLength = settings.replyLength,
            onApplyProfile = onApplySoulProfile,
            onUseTutoiementChange = onUseTutoiementChange,
            onHumorLevelChange = onHumorLevelChange,
            onReplyLengthChange = onReplyLengthChange,
        )

        // 1c. Mémoire adaptative (ce que l'assistant a appris)
        LearnedMemoryCard(
            assistantName = settings.assistantName,
            facts = learnedFacts,
            isArabic = isArabic,
            onAddFact = onAddLearnedFact,
            onRemoveFact = onRemoveLearnedFact,
            onClearAll = onClearLearnedFacts,
            onUpdateFact = onUpdateLearnedFact,
        )

        // 2. Voix Android (STT natif + TTS + Bibliothèque des voix)
        SettingsSectionCard(
            title = if (isArabic) "الصوت والمكتبة الصوتية (Android)" else "Voix Android & Bibliothèque",
            icon = Icons.Filled.Mic,
        ) {
            Text(
                text = if (isArabic) "محرك الاستماع (STT)" else "Moteur de dictée (STT)",
                style = MaterialTheme.typography.titleSmall,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SttEngineMode.entries.forEach { mode ->
                    FilterChip(
                        selected = settings.sttEngineMode == mode,
                        onClick = { onSttEngineModeChange(mode) },
                        label = { Text(if (isArabic) mode.labelAr else mode.labelFr) },
                        modifier = Modifier.testTag("stt_mode_${mode.name}"),
                    )
                }
            }

            val sttLabel = if (isArabic) {
                when (voiceState.frenchPackStatus) {
                    OfflinePackStatus.READY -> "أندرويد جاهز دون إنترنت والأصلي متاح فوراً"
                    OfflinePackStatus.MISSING_CAN_DOWNLOAD -> "الصوت الأصلي متاح فوراً · الحزمة دون إنترنت قابلة للتحميل"
                    OfflinePackStatus.DOWNLOADING -> "جاري تحميل الحزمة دون إنترنت…"
                    else -> if (voiceState.nativeSttAvailable) "الإملاء الأصلي لأندرويد جاهز فوراً" else "الإملاء غير متاح"
                }
            } else {
                when (voiceState.frenchPackStatus) {
                    OfflinePackStatus.READY -> "Android Natif + pack hors ligne prêts"
                    OfflinePackStatus.MISSING_CAN_DOWNLOAD -> "Android Natif prêt dès maintenant · pack hors ligne téléchargeable"
                    OfflinePackStatus.DOWNLOADING -> "Téléchargement du pack hors ligne…"
                    else -> if (voiceState.nativeSttAvailable) "Android Natif prêt dès le démarrage" else "Dictée indisponible"
                }
            }
            Text(
                text = sttLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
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
                        Text(if (isArabic) "تحميل الحزمة" else "Télécharger pack")
                    }
                } else {
                    OutlinedButton(onClick = onOpenVoiceSettings, modifier = Modifier.weight(1f)) {
                        Text(if (isArabic) "إعدادات الصوت" else "Paramètres")
                    }
                }
            }

            Text(
                text = String.format(
                    Locale.FRANCE,
                    if (isArabic) "مهلة الصمت قبل الإرسال (STT) : %.1f ث" else "Tolérance de silence STT natif : %.1f s",
                    settings.sttPauseMs / 1000f,
                ),
                style = MaterialTheme.typography.labelMedium,
            )
            Slider(
                value = settings.sttPauseMs.toFloat(),
                onValueChange = { onSttPauseMsChange(it.toInt()) },
                valueRange = 900f..3500f,
                steps = 12,
                modifier = Modifier.testTag("stt_pause_slider"),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (isArabic) "تحويل تلقائي للوضع المحلي عند انقطاع الشبكة" else "Repli auto hors ligne si internet coupé",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        if (isArabic) "يستخدم حزمة أندرويد دون إنترنت تلقائياً" else "Passe sur le pack Android hors ligne sans erreur",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.sttAutoOfflineFallback,
                    onCheckedChange = onSttAutoOfflineFallbackChange,
                    modifier = Modifier.testTag("toggle_stt_auto_offline"),
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (isArabic) "الردود الصوتية (TTS)" else "Réponses parlées (TTS)",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = voiceState.activeVoiceName.ifBlank { if (isArabic) "جاري التهيئة…" else "Initialisation…" },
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
                    text = String.format(Locale.FRANCE, if (isArabic) "السرعة : %.2f×" else "Vitesse de parole : %.2f×", settings.ttsSpeechRate),
                    style = MaterialTheme.typography.labelMedium,
                )
                Slider(
                    value = settings.ttsSpeechRate,
                    onValueChange = onTtsRateChange,
                    valueRange = 0.7f..1.5f,
                    steps = 7,
                )
                Text(
                    text = String.format(Locale.FRANCE, if (isArabic) "نبرة الصوت : %.2f" else "Hauteur de voix : %.2f", settings.ttsPitch),
                    style = MaterialTheme.typography.labelMedium,
                )
                Slider(
                    value = settings.ttsPitch,
                    onValueChange = onTtsPitchChange,
                    valueRange = 0.8f..1.25f,
                    steps = 8,
                )
                Button(
                    onClick = { showVoiceLibrary = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_voice_library_button"),
                ) {
                    Icon(Icons.Filled.GraphicEq, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (isArabic) {
                            "فتح مكتبة الأصوات والتحميل (${voiceState.availableVoices.size})"
                        } else {
                            "Bibliothèque des voix & téléchargements (${voiceState.availableVoices.size})"
                        }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(onClick = onTestTts, modifier = Modifier.weight(1f)) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isArabic) "اختبار" else "Tester")
                    }
                    OutlinedButton(onClick = onOpenTtsSettings, modifier = Modifier.weight(1f)) {
                        Text(if (isArabic) "أصوات أندرويد" else "Système TTS")
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (isArabic) "المقاطعة التلقائية بالصوت" else "Coupure auto quand je parle",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = if (isArabic) {
                                "يقطع الصوت تلقائياً عندما تبدأ بالكلام في الوضع التفاعلي."
                            } else {
                                "Interrompt la lecture dès que tu parles en mode interactif."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = settings.bargeInAutoEnabled,
                        onCheckedChange = onBargeInAutoEnabledChange,
                        modifier = Modifier.testTag("toggle_barge_in_auto"),
                    )
                }
                if (settings.bargeInAutoEnabled) {
                    Text(
                        text = if (isArabic) {
                            "حساسية التقاط الصوت : ${(settings.bargeInSensitivity * 100).toInt()}%"
                        } else {
                            "Sensibilité détection voix : ${(settings.bargeInSensitivity * 100).toInt()}%"
                        },
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Slider(
                        value = settings.bargeInSensitivity,
                        onValueChange = onBargeInSensitivityChange,
                        valueRange = 0.25f..0.95f,
                        steps = 6,
                    )
                }
            }
        }

        // 2-bis. Bouton flottant toujours en haut & Accès Téléchargements
        val hasOverlayPerm = Settings.canDrawOverlays(context)
        SettingsSectionCard(
            title = if (isArabic) "الزر العائم ومجلد التنزيلات" else "Bouton flottant & Téléchargements",
            icon = Icons.Filled.PictureInPictureAlt,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (isArabic) "الزر العائم فوق التطبيقات" else "Bouton flottant toujours visible",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = if (isArabic) {
                            "يبقى في الأعلى حتى بالخلفية: اضغط للاستماع المباشر والرد في نافذة منبثقة وصوتياً."
                        } else {
                            "Reste en haut même en arrière-plan : écoute directe, réponse vocale et pop-up."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.floatingBubbleEnabled,
                    onCheckedChange = { enable ->
                        if (!enable) {
                            onFloatingBubbleEnabledChange(false)
                        } else {
                            val hasMic = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (!hasMic) {
                                floatingMicPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else if (!Settings.canDrawOverlays(context)) {
                                onFloatingBubbleEnabledChange(true)
                                val intent = Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}"),
                                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                                runCatching { context.startActivity(intent) }
                            } else {
                                onFloatingBubbleEnabledChange(true)
                            }
                        }
                    },
                    modifier = Modifier.testTag("toggle_floating_bubble"),
                )
            }
            if (settings.floatingBubbleEnabled && !hasOverlayPerm) {
                OutlinedButton(
                    onClick = {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}"),
                        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                        runCatching { context.startActivity(intent) }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("grant_overlay_permission_button"),
                ) {
                    Text(
                        if (isArabic) "منح إذن الظهور فوق التطبيقات" else "Autoriser l’affichage par-dessus d’autres apps",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            OutlinedButton(
                onClick = {
                    val intent = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { context.startActivity(intent) }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("default_assistant_settings_button"),
            ) {
                Text(
                    if (isArabic) "تعيين كمساعد افتراضي (النظام)"
                    else "Définir comme assistant par défaut"
                )
            }
            Text(
                text = if (isArabic) {
                    "متاح: الفقاعة العائمة، لوحة الإعدادات السريعة، الودجت، اختصارات التطبيق، ACTION_ASSIST، وزر كتم الميكروفون."
                } else {
                    "Actifs : bulle flottante, tuile rapide, widget, raccourcis, ACTION_ASSIST et bouton couper le micro. Mot de réveil permanent non embarqué (batterie)."
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (isArabic) "مجلد التنزيلات (Download)" else "Dossier Téléchargements (Download)",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = if (settings.downloadsFolderUri != null) {
                            if (isArabic) "مرتبط — جاهز للفحص الصوتي" else "Lié — prêt pour le scan vocal complet"
                        } else {
                            if (isArabic) "اختياري: اربط مجلد Download لفحص كل الملفات" else "Optionnel : lie Download pour scanner tous les fichiers"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (settings.downloadsFolderUri != null) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                OutlinedButton(
                    onClick = {
                        val initial = Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload")
                        downloadsFolderPicker.launch(initial)
                    },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("link_downloads_folder_button"),
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        if (settings.downloadsFolderUri != null) {
                            if (isArabic) "تحديث" else "Relier"
                        } else {
                            if (isArabic) "ربط" else "Lier"
                        }
                    )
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
            isArabic = isArabic,
        )

        // 3. Journal & Comportement
        SettingsSectionCard(
            title = if (isArabic) "السجل والذاكرة" else "Journal et mémoire",
            icon = Icons.Filled.History,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (isArabic) "حفظ سجل المحادثات" else "Enregistrer le journal",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = if (isArabic) {
                            "يحفظ كل تبادل مع التاريخ والوقت"
                        } else {
                            "Garde chaque échange avec la date et l’heure"
                        },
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
                    Text(
                        if (isArabic) "مسح السجل ($journalCount)" else "Effacer le journal ($journalCount)",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            Text(
                if (isArabic) "اقتراحات الحفظ التلقائي" else "Propositions de sauvegarde",
                style = MaterialTheme.typography.titleSmall,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SaveBehavior.entries.forEach { behavior ->
                    FilterChip(
                        selected = settings.saveBehavior == behavior,
                        onClick = { onSaveBehaviorChange(behavior) },
                        label = { Text(if (isArabic) behavior.labelAr else behavior.labelFr) },
                    )
                }
            }
            Text(
                text = if (isArabic) settings.saveBehavior.subtitleAr else settings.saveBehavior.subtitleFr,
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
                    Text(
                        if (isArabic) "البحث الدلالي (بالمعنى)" else "Recherche par le sens",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = if (isArabic) {
                            "فهرس محلي دون إنترنت بالمفاهيم والكلمات المتقاربة"
                        } else {
                            "Index local hors ligne par concepts et trigrammes (prêt pour EmbeddingGemma 2)"
                        },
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
        SettingsSectionCard(
            title = if (isArabic) "التذكيرات والملخص اليومي" else "Rappels et récapitulatif",
            icon = Icons.Filled.NotificationsActive,
        ) {
            if (!notificationsAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (isArabic) "إذن الإشعارات مطلوب" else "Autorisation notifications requise",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    Button(onClick = { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                        Text(if (isArabic) "سماح" else "Autoriser")
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (isArabic) "منبهات دقيقة" else "Alarmes exactes",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = if (isArabic) {
                            if (exactAlarmAllowed) {
                                "مسموح — ترن التذكيرات في الدقيقة المحددة تماماً"
                            } else {
                                "غير مسموح — قد تتأخر التذكيرات قليلاً"
                            }
                        } else {
                            if (exactAlarmAllowed) {
                                "Autorisées — les rappels sonnent à la minute près"
                            } else {
                                "Non autorisées — les rappels peuvent avoir un léger décalage"
                            }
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
                        Text(if (isArabic) "ضبط" else "Régler")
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
                    Text(
                        if (isArabic) "ملخص المساء اليومي" else "Récapitulatif du soir",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = String.format(
                            Locale.US,
                            if (isArabic) "إشعار يومي الساعة %02d:%02d" else "Notification quotidienne à %dh%02d",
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
                    Text(if (isArabic) "تغيير وقت ملخص المساء" else "Changer l’heure du récapitulatif")
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (isArabic) "طقس المزاج اليومي" else "Rituel quotidien & humeur",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = if (isArabic) {
                            "يعرض بطاقة لطيفة للسؤال عن مزاجك كل يوم."
                        } else {
                            "Affiche un petit check-in d’humeur matin ou soir sur l’accueil."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.dailyRitualEnabled,
                    onCheckedChange = onDailyRitualEnabledChange,
                    modifier = Modifier.testTag("toggle_daily_ritual"),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (isArabic) "إشعار الطقس اليومي" else "Notification du rituel",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = String.format(
                            Locale.FRANCE,
                            if (isArabic) "تذكير يومي الساعة %dh%02d" else "Petit coucou quotidien à %dh%02d",
                            settings.ritualHour,
                            settings.ritualMinute,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.ritualNotificationEnabled,
                    onCheckedChange = {
                        onRitualNotificationChange(it, settings.ritualHour, settings.ritualMinute)
                    },
                    modifier = Modifier.testTag("toggle_ritual_notification"),
                )
            }

            if (settings.ritualNotificationEnabled) {
                OutlinedButton(
                    onClick = {
                        TimePickerDialog(
                            context,
                            { _, hour, minute -> onRitualNotificationChange(true, hour, minute) },
                            settings.ritualHour,
                            settings.ritualMinute,
                            true,
                        ).show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (isArabic) "تغيير وقت إشعار الطقس" else "Changer l’heure du rituel")
                }
            }

            if (onProactivityLevelChange != null && onQuietHoursChange != null && onToggleProactiveMute != null) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text(
                    if (isArabic) "مستوى المبادرة" else "Niveau d’initiative",
                    style = MaterialTheme.typography.titleSmall,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    com.example.domain.ProactivityLevel.entries.forEach { level ->
                        FilterChip(
                            selected = settings.proactivityLevel.equals(level.name, ignoreCase = true),
                            onClick = { onProactivityLevelChange(level) },
                            label = {
                                Text(
                                    if (isArabic) "${level.labelAr} (${level.maxPerDay}/ي)"
                                    else "${level.labelFr} (${level.maxPerDay}/j)"
                                )
                            },
                            modifier = Modifier.testTag("proactivity_level_${level.name.lowercase()}"),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (isArabic) "ساعات الهدوء" else "Heures calmes",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = if (isArabic) {
                                "من ${settings.quietStartHour}:00 إلى ${settings.quietEndHour}:00 · لا إزعاج أثناء المكالمات أو الوسائط"
                            } else {
                                "De ${settings.quietStartHour}h à ${settings.quietEndHour}h · silence pendant appels, vidéos ou Ne pas déranger"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = settings.quietHoursEnabled,
                        onCheckedChange = {
                            onQuietHoursChange(it, settings.quietStartHour, settings.quietEndHour)
                        },
                        modifier = Modifier.testTag("toggle_quiet_hours"),
                    )
                }
                if (settings.quietHoursEnabled) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                TimePickerDialog(
                                    context,
                                    { _, h, _ -> onQuietHoursChange(true, h, settings.quietEndHour) },
                                    settings.quietStartHour,
                                    0,
                                    true,
                                ).show()
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(if (isArabic) "من ${settings.quietStartHour}:00" else "Début ${settings.quietStartHour}h")
                        }
                        OutlinedButton(
                            onClick = {
                                TimePickerDialog(
                                    context,
                                    { _, h, _ -> onQuietHoursChange(true, settings.quietStartHour, h) },
                                    settings.quietEndHour,
                                    0,
                                    true,
                                ).show()
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(if (isArabic) "إلى ${settings.quietEndHour}:00" else "Fin ${settings.quietEndHour}h")
                        }
                    }
                }
                val isMuted = System.currentTimeMillis() < settings.proactiveMutedUntilMs
                OutlinedButton(
                    onClick = { onToggleProactiveMute(!isMuted) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("toggle_proactive_mute_button"),
                ) {
                    Text(
                        if (isMuted) {
                            if (isArabic) "إعادة تفعيل المبادرات الآن" else "Réactiver les initiatives"
                        } else {
                            if (isArabic) "صمت حتى صباح الغد" else "Silence jusqu’à demain matin"
                        }
                    )
                }
                Text(
                    text = if (isArabic) {
                        "بعد إعادة تشغيل الهاتف تُعاد جدولة التذكيرات فقط؛ الميكروفون لا يعمل تلقائياً أبداً."
                    } else {
                        "Après un redémarrage, seuls les rappels sont replanifiés : le micro ne se relance jamais tout seul."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // 5. Sauvegardes JSON + Markdown
        SettingsSectionCard(
            title = if (isArabic) "النسخ الاحتياطي (JSON + Markdown)" else "Sauvegardes (JSON + Markdown)",
            icon = Icons.Filled.Save,
        ) {
            Text(
                text = settings.backupFolderUri?.let {
                    if (isArabic) "المجلد مهيّأ: جاهز للتصدير" else "Dossier configuré : prêt à exporter"
                } ?: if (isArabic) "لم يتم اختيار مجلد بعد" else "Aucun dossier choisi pour le moment",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            settings.lastBackupAt?.let { last ->
                Text(
                    text = if (isArabic) {
                        "آخر نسخة احتياطية: ${FrenchDateParser.formatShortDate(last)}"
                    } else {
                        "Dernière sauvegarde : ${FrenchDateParser.formatShortDate(last)}"
                    },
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
                Text(
                    if (isArabic) {
                        if (settings.backupFolderUri == null) "اختيار مجلد" else "تغيير المجلد"
                    } else {
                        if (settings.backupFolderUri == null) "Choisir un dossier" else "Changer de dossier"
                    }
                )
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
                    Text(if (isArabic) "تصدير" else "Exporter")
                }
                OutlinedButton(
                    onClick = { importPicker.launch(arrayOf("application/json", "*/*")) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("import_backup_button"),
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isArabic) "استيراد" else "Importer")
                }
            }

            if (onExportEncrypted != null) {
                OutlinedButton(
                    onClick = { showEncryptExportDialog = true },
                    enabled = settings.backupFolderUri != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("export_encrypted_backup_button"),
                ) {
                    Icon(Icons.Filled.Lock, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (isArabic) "تصدير مشفّر (AES-256)"
                        else "Exporter chiffré (AES-256-GCM)"
                    )
                }
            }

            if (showEncryptExportDialog) {
                var pass by remember { mutableStateOf("") }
                var confirmPass by remember { mutableStateOf("") }
                val valid = pass.length >= 6 && pass == confirmPass
                AlertDialog(
                    onDismissRequest = { showEncryptExportDialog = false },
                    title = {
                        Text(if (isArabic) "نسخة احتياطية مشفّرة" else "Sauvegarde chiffrée")
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = if (isArabic) {
                                    "تُشفّر الملاحظات والمحادثات والذاكرة محلياً بـ AES-256-GCM. لا يُحفظ أي رمز مرور."
                                } else {
                                    "Notes, journal et mémoire sont chiffrés localement (AES-256-GCM). Aucun mot de passe n’est stocké."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedTextField(
                                value = pass,
                                onValueChange = { pass = it },
                                label = { Text(if (isArabic) "كلمة المرور (6+ أحرف)" else "Mot de passe (6+ car.)") },
                                singleLine = true,
                                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = confirmPass,
                                onValueChange = { confirmPass = it },
                                label = { Text(if (isArabic) "تأكيد كلمة المرور" else "Confirmer le mot de passe") },
                                singleLine = true,
                                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                onExportEncrypted?.invoke(pass)
                                showEncryptExportDialog = false
                            },
                            enabled = valid,
                        ) {
                            Text(if (isArabic) "تشفير وتصدير" else "Chiffrer et exporter")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showEncryptExportDialog = false }) {
                            Text(if (isArabic) "إلغاء" else "Annuler")
                        }
                    },
                )
            }

            pendingEncryptedImportUri?.let { encUri ->
                var decryptPass by remember(encUri) { mutableStateOf("") }
                AlertDialog(
                    onDismissRequest = { onDismissEncryptedImport?.invoke() },
                    title = {
                        Text(if (isArabic) "فك تشفير النسخة" else "Déchiffrer la sauvegarde")
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = if (isArabic) {
                                    "أدخل كلمة المرور لاستعادة النسخة الاحتياطية المشفّرة."
                                } else {
                                    "Entre le mot de passe utilisé lors de l’export chiffré."
                                },
                                style = MaterialTheme.typography.bodySmall,
                            )
                            OutlinedTextField(
                                value = decryptPass,
                                onValueChange = { decryptPass = it },
                                label = { Text(if (isArabic) "كلمة المرور" else "Mot de passe") },
                                singleLine = true,
                                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                onConfirmEncryptedImport?.invoke(encUri, decryptPass)
                            },
                            enabled = decryptPass.isNotEmpty(),
                        ) {
                            Text(if (isArabic) "استعادة" else "Restaurer")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { onDismissEncryptedImport?.invoke() }) {
                            Text(if (isArabic) "إلغاء" else "Annuler")
                        }
                    },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (isArabic) "نسخ احتياطي يومي تلقائي" else "Sauvegarde automatique quotidienne",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = if (isArabic) {
                            "يصدر يومياً ملفات JSON + Markdown داخل مجلدك"
                        } else {
                            "Exporte chaque jour JSON + Markdown dans ton dossier"
                        },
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

        // 5b. Mode en ligne / Hybride (désactivé par défaut — Lot 7)
        OnlineSettingsSection(
            onlineModeEnabled = settings.onlineModeEnabled,
            onlineTtsEnabled = settings.onlineTtsEnabled,
            onlineSttEnabled = settings.onlineSttEnabled,
            providers = onlineProviders,
            isArabic = isArabic,
            aiRoutingMode = settings.aiRoutingMode,
            cloudSendNotesContext = settings.cloudSendNotesContext,
            cloudSendLearnedMemory = settings.cloudSendLearnedMemory,
            cloudSendRecentHistory = settings.cloudSendRecentHistory,
            onOnlineModeChange = onOnlineModeChange,
            onOnlineTtsChange = onOnlineTtsChange,
            onOnlineSttChange = onOnlineSttChange,
            onUpsertProvider = onUpsertProvider,
            onDeleteProvider = onDeleteProvider,
            onToggleProviderEnabled = onToggleProviderEnabled,
            onMoveProviderUp = onMoveProviderUp,
            onMoveProviderDown = onMoveProviderDown,
            onAiRoutingModeChange = onAiRoutingModeChange,
            onCloudPrivacyChange = onCloudPrivacyChange,
        )

        // 6. Mode hors ligne & transparence technique
        SettingsSectionCard(
            title = if (isArabic) "الوضع دون إنترنت والمحركات المحلية" else "Mode hors ligne et moteurs locaux",
            icon = Icons.Filled.CloudOff,
        ) {
            Text(
                text = if (isArabic) {
                    "الأولوية للعمل دون إنترنت: لا حساب، لا خادم خارجي. يبقى الوضع المتصل معطّلاً حتى تفعّله بنفسك."
                } else {
                    "Hors ligne prioritaire : aucun compte, aucun serveur, aucun Firebase. Le mode en ligne reste désactivé tant que tu ne l’actives pas."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = if (isArabic) {
                    "• صوت دون إنترنت: تعرف أندرويد على الجهاز أو احتياطي Vosk (.zip)، والتشغيل التلقائي نشط فقط أثناء عرض الشاشة."
                } else {
                    "• Voix hors ligne : reconnaissance Android sur l’appareil, secours Vosk français (.zip), mains libres actif uniquement à l’écran."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = if (isArabic) {
                    "• البحث بالمعنى: فهرس محلي سريع دون نماذج ثقيلة، ومهيّأ مستقبلاً لدعم متجهات EmbeddingGemma 2."
                } else {
                    "• Recherche par le sens : index local sans modèle (concepts français + trigrammes). Le moteur est isolé pour accueillir des vecteurs EmbeddingGemma 2 ultérieurement."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = { showDebugSheet = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_open_debug_button"),
            ) {
                Icon(Icons.Filled.BugReport, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (isArabic) "فتح التشخيص وسجل الأداء" else "Ouvrir le diagnostic & débug")
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }

    if (showVoiceLibrary) {
        VoiceLibrarySheet(
            voiceState = voiceState,
            isArabic = isArabic,
            assistantName = settings.assistantName,
            ttsSpeechRate = settings.ttsSpeechRate,
            ttsPitch = settings.ttsPitch,
            onTtsRateChange = onTtsRateChange,
            onTtsPitchChange = onTtsPitchChange,
            onDismiss = { showVoiceLibrary = false },
            onSelectVoice = onSelectVoice,
            onPreviewVoice = onPreviewVoice,
            onDownloadAndroidVoices = onDownloadAndroidVoices,
            onRefreshVoices = onRefreshVoices,
            onDownloadSttPack = onDownloadSttPack,
            onOpenVoiceInputSettings = onOpenVoiceSettings,
            liveVoiceName = settings.liveTtsVoiceName,
            onSelectLiveVoice = onSelectLiveVoice,
        )
    }

    if (showCompanionProfile) {
        CompanionProfileSheet(
            assistantName = settings.assistantName,
            userDisplayName = settings.userDisplayName,
            companionMood = settings.companionMood,
            totalExchanges = settings.totalExchanges,
            streakDays = settings.streakDays,
            learnedFactsCount = learnedFacts.size,
            isArabic = isArabic,
            onDismiss = { showCompanionProfile = false },
            onRenameAssistant = onAssistantNameChange,
            onUserDisplayNameChange = onUserDisplayNameChange,
            onMoodSelected = onCompanionMoodChange,
            onTriggerFriendAction = onTriggerFriendAction,
            onOpenVoiceLibrary = { showVoiceLibrary = true },
        )
    }

    if (showDebugSheet) {
        DebugDiagnosticsSheet(
            voiceState = voiceState,
            llmState = llmState,
            isArabic = isArabic,
            assistantName = settings.assistantName,
            activeNoteCount = activeNoteCount,
            onDismiss = { showDebugSheet = false },
            onTestTts = onTestTts,
            onTestStt = {
                showDebugSheet = false
                onStartTestStt()
            },
            onWarmPhraseCache = onWarmPhraseCache,
            onLogsCopied = {
                onShowFeedback(if (isArabic) "تم نسخ السجل." else "Logs copiés dans le presse-papiers.")
            },
        )
    }

    if (showClearJournalConfirm) {
        AlertDialog(
            onDismissRequest = { showClearJournalConfirm = false },
            title = { Text(if (isArabic) "مسح سجل المحادثات؟" else "Effacer le journal ?") },
            text = {
                Text(
                    if (isArabic) {
                        "سيتم حذف $journalCount رسالة. لن تتأثر ملاحظاتك."
                    } else {
                        "Les $journalCount échange(s) seront supprimés. Tes fiches ne seront pas touchées."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onClearJournal()
                        showClearJournalConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(if (isArabic) "مسح" else "Effacer")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearJournalConfirm = false }) { Text(if (isArabic) "إلغاء" else "Annuler") }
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
