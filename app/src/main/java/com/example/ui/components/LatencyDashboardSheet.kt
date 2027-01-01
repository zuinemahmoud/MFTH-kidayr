package com.example.ui.components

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
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cached
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.AppDiagnostics
import com.example.domain.TurnLatencySample
import com.example.voice.CachedPhrase
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LatencyDashboardSheet(
    isArabic: Boolean,
    assistantName: String,
    cachedPhraseCount: Int,
    kvSessionWarm: Boolean,
    onWarmPhraseCache: () -> Unit,
    onDismiss: () -> Unit,
    onReportCopied: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val snapshot by AppDiagnostics.snapshot.collectAsStateWithLifecycle()
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val deviceSpecs = remember(context) { AppDiagnostics.readDeviceSpecs(context) }
    val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.FRANCE) }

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
                    imageVector = Icons.Filled.Speed,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isArabic) "شاشة الكمون والسرعة" else "Latence étape par étape",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = if (isArabic) {
                            "هدف الأمر السريع ≤ 1 ث · أول صوت للمحادثة ≤ 3 ث"
                        } else {
                            "Objectif : commande simple ≤ 1 s · 1er son IA ≤ 3 s"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Device Hardware Summary
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Memory,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = deviceSpecs,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 4-Stage Pipeline Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StageTile(
                    modifier = Modifier.weight(1f),
                    title = if (isArabic) "نهاية الكلام ← نص" else "Fin parole → Texte",
                    lastMs = snapshot.lastSttMs,
                    avgMs = snapshot.avgSttMs,
                    targetMs = 900L,
                )
                StageTile(
                    modifier = Modifier.weight(1f),
                    title = if (isArabic) "نص ← أول كلمة" else "Texte → 1er mot",
                    lastMs = snapshot.lastFirstTokenMs,
                    avgMs = snapshot.avgFirstTokenMs,
                    targetMs = 1800L,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StageTile(
                    modifier = Modifier.weight(1f),
                    title = if (isArabic) "نص ← أول صوت" else "Texte → 1er son",
                    lastMs = snapshot.lastFirstAudioMs,
                    avgMs = snapshot.avgFirstAudioMs,
                    targetMs = 3000L,
                )
                StageTile(
                    modifier = Modifier.weight(1f),
                    title = if (isArabic) "إجمالي الدور" else "Total du tour",
                    lastMs = snapshot.lastLatencyMs,
                    avgMs = snapshot.avgLatencyMs,
                    targetMs = 3500L,
                )
            }

            // Cache KV & Phrase Cache Status
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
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
                            Icon(Icons.Filled.Cached, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = if (isArabic) {
                                    "ذاكرة KV: ${if (kvSessionWarm) "ساخنة" else "باردة"} (${snapshot.kvCacheHits}/${snapshot.kvCacheHits + snapshot.kvCacheMisses})"
                                } else {
                                    "Cache KV : ${if (kvSessionWarm) "session chaude" else "session froide"} (${snapshot.kvCacheHits} hit / ${snapshot.kvCacheMisses} miss)"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Text(
                            text = snapshot.llmBackendLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (isArabic) {
                                "العبارات المسبقة: $cachedPhraseCount / ${CachedPhrase.entries.size}"
                            } else {
                                "Phrases pré-synthétisées : $cachedPhraseCount / ${CachedPhrase.entries.size}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = onWarmPhraseCache,
                            modifier = Modifier.testTag("warm_phrase_cache_button"),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isArabic) "تحديث" else "Pré-générer")
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(AppDiagnostics.formatForClipboard(context, assistantName)))
                        onReportCopied()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("copy_latency_report_button"),
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isArabic) "نسخ التقرير" else "Copier le rapport")
                }
                OutlinedButton(
                    onClick = { AppDiagnostics.clear() },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isArabic) "تصفير" else "Réinitialiser")
                }
            }

            Text(
                text = if (isArabic) {
                    "آخر القياسات (${snapshot.turnHistory.size})"
                } else {
                    "Derniers tours mesurés (${snapshot.turnHistory.size})"
                },
                style = MaterialTheme.typography.titleSmall,
            )

            if (snapshot.turnHistory.isEmpty()) {
                Text(
                    text = if (isArabic) {
                        "أرسل أمراً صوتياً أو نصياً لعرض زمن كل مرحلة."
                    } else {
                        "Lance une commande vocale ou un message pour mesurer chaque étape en direct."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(snapshot.turnHistory.asReversed(), key = { it.id }) { sample ->
                        TurnRow(sample = sample, fmt = fmt, isArabic = isArabic)
                    }
                }
            }
        }
    }
}

@Composable
private fun StageTile(
    modifier: Modifier = Modifier,
    title: String,
    lastMs: Long?,
    avgMs: Long?,
    targetMs: Long,
) {
    val isGood = lastMs != null && lastMs <= targetMs
    val containerColor = when {
        lastMs == null -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        isGood -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = lastMs?.let { "$it ms" } ?: "—",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = avgMs?.let { "moy. $it ms" } ?: "cible ≤ ${targetMs} ms",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TurnRow(
    sample: TurnLatencySample,
    fmt: SimpleDateFormat,
    isArabic: Boolean,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${fmt.format(Date(sample.timestamp))} · ${sample.source}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${sample.totalTurnMs} ms",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                sample.endOfSpeechToTranscriptMs?.let {
                    TinyBadge("STT ${it}ms")
                }
                sample.transcriptToFirstTokenMs?.let {
                    TinyBadge("1er mot ${it}ms")
                }
                sample.transcriptToFirstAudioMs?.let {
                    TinyBadge("1er son ${it}ms")
                }
                if (sample.isFastPath) {
                    TinyBadge(if (isArabic) "مسار سريع" else "Voie rapide", highlight = true)
                }
                if (sample.cacheHit) {
                    TinyBadge("Cache KV", highlight = true)
                }
                if (sample.fillerPlayed) {
                    TinyBadge(if (isArabic) "دعني أرى" else "« Je regarde »")
                }
            }
        }
    }
}

@Composable
private fun TinyBadge(text: String, highlight: Boolean = false) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (highlight) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (highlight) {
                Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(11.dp), tint = MaterialTheme.colorScheme.primary)
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
