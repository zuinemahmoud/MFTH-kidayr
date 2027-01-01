package com.example.ui.components

import android.speech.tts.Voice
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.voice.OfflinePackStatus
import com.example.voice.SttPackInfo
import com.example.voice.TtsVoiceItem
import com.example.voice.VoiceUiState
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VoiceLibrarySheet(
    voiceState: VoiceUiState,
    isArabic: Boolean,
    assistantName: String,
    ttsSpeechRate: Float? = null,
    ttsPitch: Float? = null,
    onTtsRateChange: ((Float) -> Unit)? = null,
    onTtsPitchChange: ((Float) -> Unit)? = null,
    onDismiss: () -> Unit,
    onSelectVoice: (TtsVoiceItem) -> Unit,
    onPreviewVoice: (TtsVoiceItem) -> Unit,
    onDownloadAndroidVoices: () -> Unit,
    onRefreshVoices: () -> Unit,
    onDownloadSttPack: (String) -> Unit,
    onOpenVoiceInputSettings: () -> Unit,
    liveVoiceName: String? = null,
    onSelectLiveVoice: ((TtsVoiceItem?) -> Unit)? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val activeLang = if (isArabic) "ar" else "fr"
    var showAllLanguages by remember { mutableStateOf(false) }
    var offlineOnly by remember { mutableStateOf(false) }
    var assignToLiveMode by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    val offlineInstalledCount = remember(voiceState.availableVoices) {
        voiceState.availableVoices.count { it.isOffline && it.isInstalled }
    }

    val displayedVoices = remember(voiceState.availableVoices, showAllLanguages, offlineOnly, searchQuery, activeLang) {
        val byLang = if (showAllLanguages) {
            voiceState.availableVoices
        } else {
            val filtered = voiceState.availableVoices.filter { it.languageCode == activeLang }
            filtered.ifEmpty { voiceState.availableVoices }
        }
        val byOffline = if (offlineOnly) byLang.filter { it.isOffline } else byLang
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            byOffline
        } else {
            byOffline.filter {
                it.displayName.lowercase().contains(q) ||
                    it.localeTag.lowercase().contains(q) ||
                    it.localeDisplay.lowercase().contains(q) ||
                    it.languageCode.lowercase().contains(q)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.GraphicEq,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column {
                        Text(
                            text = if (isArabic) "مكتبة الأصوات واللغات" else "Bibliothèque des voix",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = if (isArabic) {
                                "${voiceState.availableVoices.size} صوت · $offlineInstalledCount دون إنترنت"
                            } else {
                                "${voiceState.availableVoices.size} voix détectées · $offlineInstalledCount hors ligne"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(
                    onClick = onRefreshVoices,
                    modifier = Modifier.testTag("refresh_voices_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = if (isArabic) "تحديث القائمة" else "Rafraîchir les voix",
                    )
                }
            }

            // Direct download button for Android TTS voices
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onDownloadAndroidVoices,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("download_tts_voices_button"),
                ) {
                    Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isArabic) "تحميل أصوات عالية الجودة" else "Télécharger des voix Android")
                }
            }

            voiceState.statusMessage?.takeIf { it.isNotBlank() }?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text(if (isArabic) "ابحث بالاسم أو اللغة…" else "Filtrer par nom ou langue…")
                },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = if (isArabic) "مسح" else "Effacer")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("voice_library_search_input"),
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChip(
                    selected = !showAllLanguages,
                    onClick = { showAllLanguages = false },
                    label = { Text(if (isArabic) "العربية فقط" else "Français uniquement") },
                )
                FilterChip(
                    selected = showAllLanguages,
                    onClick = { showAllLanguages = true },
                    label = { Text(if (isArabic) "كل اللغات (${voiceState.availableVoices.size})" else "Toutes (${voiceState.availableVoices.size})") },
                )
                FilterChip(
                    selected = offlineOnly,
                    onClick = { offlineOnly = !offlineOnly },
                    label = { Text(if (isArabic) "دون إنترنت فقط" else "Hors ligne") },
                    modifier = Modifier.testTag("voice_offline_filter_chip"),
                )
            }

            if (onSelectLiveVoice != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = if (isArabic) "تخصيص الصوت حسب الوضع" else "Voix par mode",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            FilterChip(
                                selected = !assignToLiveMode,
                                onClick = { assignToLiveMode = false },
                                label = { Text(if (isArabic) "المحادثة العادية" else "Discussion") },
                            )
                            FilterChip(
                                selected = assignToLiveMode,
                                onClick = { assignToLiveMode = true },
                                label = {
                                    Text(
                                        if (isArabic) {
                                            if (liveVoiceName.isNullOrBlank()) "الوضع المباشر (تلقائي)" else "الوضع المباشر ✓"
                                        } else {
                                            if (liveVoiceName.isNullOrBlank()) "Mode Live (auto)" else "Mode Live ✓"
                                        }
                                    )
                                },
                                modifier = Modifier.testTag("voice_mode_live_chip"),
                            )
                            if (!liveVoiceName.isNullOrBlank()) {
                                FilterChip(
                                    selected = false,
                                    onClick = { onSelectLiveVoice(null) },
                                    label = { Text(if (isArabic) "مسح صوت Live" else "Réinit. Live") },
                                )
                            }
                        }
                    }
                }
            }

            Text(
                text = if (isArabic) {
                    "المحرك النشط: Android TTS (يعمل دون إنترنت للأصوات المثبتة) · محركا Piper وKokoro غير مضمّنين في هذه النسخة."
                } else {
                    "Moteur actif : Android TTS (hors ligne si voix installée) · Piper/Kokoro (sherpa-onnx) non inclus dans cette version."
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (ttsSpeechRate != null && ttsPitch != null && onTtsRateChange != null && onTtsPitchChange != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = String.format(Locale.FRANCE, if (isArabic) "السرعة: %.2f×" else "Vitesse : %.2f×", ttsSpeechRate),
                                style = MaterialTheme.typography.labelMedium,
                            )
                            Text(
                                text = String.format(Locale.FRANCE, if (isArabic) "النبرة: %.2f" else "Hauteur : %.2f", ttsPitch),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Slider(
                                value = ttsSpeechRate,
                                onValueChange = onTtsRateChange,
                                valueRange = 0.7f..1.5f,
                                steps = 7,
                                modifier = Modifier.weight(1f),
                            )
                            Slider(
                                value = ttsPitch,
                                onValueChange = onTtsPitchChange,
                                valueRange = 0.8f..1.25f,
                                steps = 8,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Section 1: Android TTS Voices
                item(key = "tts_header") {
                    Text(
                        text = if (isArabic) "أصوات النطق ($assistantName)" else "Voix de synthèse ($assistantName)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }

                if (displayedVoices.isEmpty()) {
                    item(key = "tts_empty") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = if (isArabic) {
                                    "لا توجد أصوات مطابقة للفلتر الحالي. اضغط على «تحميل أصوات عالية الجودة» لإضافة أصوات."
                                } else {
                                    "Aucune voix correspondante. Ajuste les filtres ou appuie sur « Télécharger des voix Android »."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(14.dp),
                            )
                        }
                    }
                } else {
                    items(displayedVoices, key = { it.name }) { voice ->
                        val selectedInTarget = if (assignToLiveMode && onSelectLiveVoice != null) {
                            voice.name == liveVoiceName
                        } else {
                            voice.isSelected
                        }
                        VoiceCatalogRow(
                            voice = voice.copy(isSelected = selectedInTarget),
                            isArabic = isArabic,
                            isLiveSlot = assignToLiveMode && voice.name == liveVoiceName,
                            onSelect = {
                                if (assignToLiveMode && onSelectLiveVoice != null) {
                                    onSelectLiveVoice(voice)
                                } else {
                                    onSelectVoice(voice)
                                }
                            },
                            onPreview = { onPreviewVoice(voice) },
                            onInstall = onDownloadAndroidVoices,
                        )
                    }
                }

                // Section 2: Android Offline STT Packs
                item(key = "stt_header") {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Text(
                        text = if (isArabic) "حزم التعرف على الصوت دون إنترنت (STT)" else "Packs reconnaissance vocale (STT hors ligne)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                items(voiceState.sttPacks, key = { it.langCode }) { pack ->
                    SttPackRow(
                        pack = pack,
                        isArabic = isArabic,
                        onDownload = { onDownloadSttPack(pack.langCode) },
                        onOpenSettings = onOpenVoiceInputSettings,
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceCatalogRow(
    voice: TtsVoiceItem,
    isArabic: Boolean,
    isLiveSlot: Boolean = false,
    onSelect: () -> Unit,
    onPreview: () -> Unit,
    onInstall: () -> Unit,
) {
    val isHd = voice.quality >= Voice.QUALITY_HIGH
    Surface(
        onClick = { if (voice.isInstalled) onSelect() else onInstall() },
        shape = RoundedCornerShape(14.dp),
        color = if (voice.isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("voice_item_${voice.name}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = if (voice.isSelected) Icons.Filled.CheckCircle else Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = null,
                tint = if (voice.isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = voice.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = voice.languageCode.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                    if (isHd) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Text(
                                text = "HD",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
                val badgeText = buildString {
                    append(if (voice.isOffline) (if (isArabic) "دون إنترنت" else "Hors ligne") else (if (isArabic) "شبكة" else "Réseau"))
                    append(" • ")
                    append(
                        if (voice.isInstalled) {
                            if (isArabic) "مثبت" else "Installée"
                        } else {
                            if (isArabic) "متاح للتحميل" else "À télécharger"
                        }
                    )
                    voice.measuredFirstAudioMs?.let { ms ->
                        append(" • ~${ms} ms")
                    }
                    if (isLiveSlot) {
                        append(if (isArabic) " • Live" else " • Mode Live")
                    }
                }
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (voice.isInstalled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (voice.isInstalled) {
                IconButton(onClick = onPreview) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = if (isArabic) "تجربة الصوت" else "Écouter un extrait",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            } else {
                OutlinedButton(onClick = onInstall) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isArabic) "تحميل" else "Installer")
                }
            }
        }
    }
}

@Composable
private fun SttPackRow(
    pack: SttPackInfo,
    isArabic: Boolean,
    onDownload: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Mic,
                    contentDescription = null,
                    tint = if (pack.status == OfflinePackStatus.READY) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${if (isArabic) pack.labelAr else pack.labelFr} (${pack.localeTag})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val statusText = if (isArabic) {
                        when (pack.status) {
                            OfflinePackStatus.READY -> "مثبت وجاهز دون إنترنت"
                            OfflinePackStatus.MISSING_CAN_DOWNLOAD -> "جاهز للتحميل المباشر"
                            OfflinePackStatus.DOWNLOADING -> "جاري التحميل…"
                            OfflinePackStatus.UNAVAILABLE_ON_DEVICE -> "يستخدم الصوت الأصلي عبر النظام"
                            else -> "متاح عبر نظام أندرويد"
                        }
                    } else {
                        when (pack.status) {
                            OfflinePackStatus.READY -> "Installé et prêt hors ligne"
                            OfflinePackStatus.MISSING_CAN_DOWNLOAD -> "Téléchargeable directement"
                            OfflinePackStatus.DOWNLOADING -> "Téléchargement en cours…"
                            OfflinePackStatus.UNAVAILABLE_ON_DEVICE -> "Utilise Android Natif"
                            else -> "Géré par le système Android"
                        }
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                when (pack.status) {
                    OfflinePackStatus.READY -> {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    OfflinePackStatus.MISSING_CAN_DOWNLOAD -> {
                        Button(onClick = onDownload) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isArabic) "تحميل" else "Installer")
                        }
                    }
                    OfflinePackStatus.DOWNLOADING -> Unit
                    else -> {
                        OutlinedButton(onClick = onOpenSettings) {
                            Text(if (isArabic) "الإعدادات" else "Régler")
                        }
                    }
                }
            }
            if (pack.status == OfflinePackStatus.DOWNLOADING) {
                val p = pack.progress
                if (p != null) {
                    LinearProgressIndicator(progress = { p / 100f }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}
