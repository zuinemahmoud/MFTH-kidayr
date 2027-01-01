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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.MemoApplication
import com.example.domain.AppDiagnostics
import com.example.domain.DiagLevel
import com.example.llm.LlmEngineState
import com.example.voice.VoiceUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebugDiagnosticsSheet(
    voiceState: VoiceUiState,
    llmState: LlmEngineState,
    isArabic: Boolean,
    assistantName: String = "Mémo",
    activeNoteCount: Int? = null,
    threadsCount: Int? = null,
    onDismiss: () -> Unit,
    onTestTts: () -> Unit,
    onTestStt: () -> Unit,
    onWarmPhraseCache: () -> Unit = {},
    onLogsCopied: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val snapshot by AppDiagnostics.snapshot.collectAsStateWithLifecycle()
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.FRANCE) }
    var showLatencyDashboard by remember { mutableStateOf(false) }
    var cacheRefreshTick by remember { mutableStateOf(0) }
    val appContainer = (context.applicationContext as? MemoApplication)?.container
    val kvWarm = appContainer?.localLlmEngine?.isKvSessionWarm ?: false
    val cachedPhrasesCount = remember(context, showLatencyDashboard, cacheRefreshTick, snapshot.events.size) {
        context.applicationContext.cacheDir.resolve("tts_phrases").listFiles()
            ?.count { it.isFile && it.length() > 128L } ?: 0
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.BugReport,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isArabic) "التشخيص والأداء" else "Diagnostic & Débug",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = if (isArabic) {
                            "زمن الاستجابة، المحركات الصوتية وسجل الأحداث"
                        } else {
                            "Latence temps réel, moteurs audio et journal technique"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(
                    onClick = { showLatencyDashboard = true },
                    modifier = Modifier.testTag("open_latency_dashboard_button"),
                ) {
                    Icon(Icons.Filled.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isArabic) "الكمون" else "Latence")
                }
            }

            // Metrics Grid
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MetricLine(
                        label = if (isArabic) "محرك STT" else "Moteur STT",
                        value = snapshot.sttEngineLabel,
                    )
                    MetricLine(
                        label = if (isArabic) "صوت TTS" else "Voix TTS",
                        value = voiceState.activeVoiceName.ifBlank { snapshot.ttsVoiceLabel },
                    )
                    MetricLine(
                        label = if (isArabic) "زمن تهيئة TTS" else "Init TTS",
                        value = snapshot.ttsInitMs?.let { "$it ms" } ?: "—",
                    )
                    MetricLine(
                        label = if (isArabic) "إلغاء الصدى / الضوضاء" else "Audio FX (AEC / NS)",
                        value = "${if (voiceState.aecActive) "AEC ON" else "AEC —"} · ${if (voiceState.nsActive) "NS ON" else "NS —"}",
                    )
                    MetricLine(
                        label = if (isArabic) "آخر استجابة" else "Dernière latence",
                        value = snapshot.lastLatencyMs?.let { "$it ms" } ?: "—",
                    )
                    if (snapshot.perfSampleCount > 0) {
                        MetricLine(
                            label = if (isArabic) "المتوسط / الأقصى" else "Moyenne / Max",
                            value = "${snapshot.avgLatencyMs ?: "—"} / ${snapshot.maxLatencyMs ?: "—"} ms (${snapshot.perfSampleCount})",
                        )
                    }
                    if (snapshot.memoryTrimCount > 0) {
                        MetricLine(
                            label = if (isArabic) "تحرير الذاكرة" else "Libérations RAM",
                            value = "${snapshot.memoryTrimCount}",
                        )
                    }
                    if (activeNoteCount != null || threadsCount != null) {
                        MetricLine(
                            label = if (isArabic) "البيانات المحلية" else "Mémoire locale",
                            value = if (isArabic) {
                                "${activeNoteCount ?: 0} ملاحظة · ${threadsCount ?: 1} محادثة"
                            } else {
                                "${activeNoteCount ?: 0} fiche(s) · ${threadsCount ?: 1} fil(s)"
                            },
                        )
                    }
                    MetricLine(
                        label = if (isArabic) "الذكاء المحلي" else "Modèle LLM",
                        value = when (llmState) {
                            is LlmEngineState.Ready -> llmState.modelName
                            is LlmEngineState.Loading -> if (isArabic) "جاري التحميل…" else "Chargement…"
                            is LlmEngineState.Error -> if (isArabic) "خطأ: ${llmState.message}" else "Erreur: ${llmState.message}"
                            else -> if (isArabic) "الوضع السريع (قواعد فورية)" else "Mode Express (règles instantanées)"
                        },
                    )
                }
            }

            // Quick test buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onTestStt,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isArabic) "اختبار الميكرو" else "Tester STT")
                }
                OutlinedButton(
                    onClick = onTestTts,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isArabic) "اختبار النطق" else "Tester TTS")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(AppDiagnostics.formatForClipboard(context, assistantName)))
                        onLogsCopied()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("copy_debug_logs_button"),
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isArabic) "نسخ السجل" else "Copier les logs")
                }
                OutlinedButton(
                    onClick = { AppDiagnostics.clear() },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isArabic) "مسح" else "Vider")
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Filled.Speed, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = if (isArabic) {
                        "السجل (${snapshot.events.size}) · أخطاء: ${snapshot.errorCount}"
                    } else {
                        "Événements (${snapshot.events.size}) · Erreurs : ${snapshot.errorCount}"
                    },
                    style = MaterialTheme.typography.titleSmall,
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(snapshot.events.asReversed(), key = { it.id }) { ev ->
                    val color = when (ev.level) {
                        DiagLevel.ERROR -> MaterialTheme.colorScheme.error
                        DiagLevel.WARN -> MaterialTheme.colorScheme.tertiary
                        DiagLevel.PERF -> MaterialTheme.colorScheme.primary
                        DiagLevel.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Text(
                        text = "${fmt.format(Date(ev.timestamp))} [${ev.tag}] ${ev.message}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = color,
                    )
                }
            }
        }
    }

    if (showLatencyDashboard) {
        LatencyDashboardSheet(
            isArabic = isArabic,
            assistantName = assistantName,
            cachedPhraseCount = cachedPhrasesCount,
            kvSessionWarm = kvWarm,
            onWarmPhraseCache = {
                onWarmPhraseCache()
                cacheRefreshTick++
            },
            onDismiss = { showLatencyDashboard = false },
            onReportCopied = onLogsCopied,
        )
    }
}

@Composable
private fun MetricLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
