package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.AiRoutingMode
import com.example.online.OnlineAiClient
import com.example.online.OnlineProviderConfig
import com.example.online.ProviderType
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnlineSettingsSection(
    onlineModeEnabled: Boolean,
    onlineTtsEnabled: Boolean,
    onlineSttEnabled: Boolean,
    providers: List<OnlineProviderConfig>,
    isArabic: Boolean = false,
    aiRoutingMode: AiRoutingMode = if (onlineModeEnabled) AiRoutingMode.API else AiRoutingMode.LOCAL,
    cloudSendNotesContext: Boolean = true,
    cloudSendLearnedMemory: Boolean = true,
    cloudSendRecentHistory: Boolean = false,
    onOnlineModeChange: (Boolean) -> Unit,
    onOnlineTtsChange: (Boolean) -> Unit,
    onOnlineSttChange: (Boolean) -> Unit,
    onUpsertProvider: (OnlineProviderConfig) -> Unit,
    onDeleteProvider: (String) -> Unit,
    onToggleProviderEnabled: (String, Boolean) -> Unit,
    onMoveProviderUp: (String) -> Unit,
    onMoveProviderDown: (String) -> Unit,
    onAiRoutingModeChange: (AiRoutingMode) -> Unit = { mode ->
        onOnlineModeChange(mode != AiRoutingMode.LOCAL)
    },
    onCloudPrivacyChange: (Boolean, Boolean, Boolean) -> Unit = { _, _, _ -> },
) {
    var editingProvider by remember { mutableStateOf<OnlineProviderConfig?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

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
                    imageVector = Icons.Filled.Cloud,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = if (isArabic) "الوضع المتصل بالإنترنت (اختياري)" else "Mode en ligne (optionnel)",
                    style = MaterialTheme.typography.titleLarge,
                )
            }

            // Privacy guarantee banner
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = if (isArabic) {
                            "معطّل افتراضياً. المفاتيح مشفّرة عبر Android Keystore. الملاحظات الخاصة لا تُرسل أبداً."
                        } else {
                            "Désactivé par défaut. Clés chiffrées avec Android Keystore. Les fiches privées et leurs échanges ne sont jamais envoyés."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }

            Text(
                text = if (isArabic) "وضع التوجيه السحابي" else "Mode d’exécution IA",
                style = MaterialTheme.typography.titleSmall,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AiRoutingMode.entries.forEach { mode ->
                    FilterChip(
                        selected = aiRoutingMode == mode,
                        onClick = { onAiRoutingModeChange(mode) },
                        label = { Text(if (isArabic) mode.labelAr else mode.labelFr) },
                        modifier = Modifier.testTag("ai_routing_${mode.name.lowercase()}"),
                    )
                }
            }
            Text(
                text = when (aiRoutingMode) {
                    AiRoutingMode.LOCAL -> if (isArabic) {
                        "وضع محلي صرف: لا يغادر أي شيء هاتفك."
                    } else {
                        "100 % hors ligne par défaut : rien ne sort du téléphone."
                    }
                    AiRoutingMode.HYBRID -> if (isArabic) {
                        "هجين: المحلي أولاً، ثم السحابة للأسئلة المعقدة أو عند عدم توفر نموذج محلي (مع رجوع محلي تلقائي)."
                    } else {
                        "Hybride : local d’abord pour les commandes et échanges simples, API uniquement pour les questions complexes (avec repli local automatique)."
                    }
                    AiRoutingMode.API -> if (isArabic) {
                        "سحابة API: استخدام المزوّد المتصل مع بث حي واستدعاء الأدوات، ورجوع تلقائي للمحلي عند التعذر."
                    } else {
                        "API Cloud : streaming compatible OpenAI + function calling, avec repli local automatique en cas d’erreur ou hors ligne."
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (aiRoutingMode != AiRoutingMode.LOCAL) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                Text(
                    text = if (isArabic) "ما الذي يُسمح بإرساله إلى السحابة؟" else "Données autorisées vers le cloud",
                    style = MaterialTheme.typography.titleSmall,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (isArabic) "الملاحظات العامة ذات الصلة" else "Fiches publiques pertinentes",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = if (isArabic) "الملاحظات الخاصة محظورة دائماً" else "Les fiches privées ne sont jamais envoyées",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = cloudSendNotesContext,
                        onCheckedChange = {
                            onCloudPrivacyChange(it, cloudSendLearnedMemory, cloudSendRecentHistory)
                        },
                        modifier = Modifier.testTag("cloud_send_notes_switch"),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (isArabic) "الذاكرة المتعلّمة" else "Mémoire apprise (faits sur toi)",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = cloudSendLearnedMemory,
                        onCheckedChange = {
                            onCloudPrivacyChange(cloudSendNotesContext, it, cloudSendRecentHistory)
                        },
                        modifier = Modifier.testTag("cloud_send_memory_switch"),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (isArabic) "المحادثة الأخيرة" else "Historique récent de discussion",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = cloudSendRecentHistory,
                        onCheckedChange = {
                            onCloudPrivacyChange(cloudSendNotesContext, cloudSendLearnedMemory, it)
                        },
                        modifier = Modifier.testTag("cloud_send_history_switch"),
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (isArabic) "النطق عبر الإنترنت (اختياري)" else "TTS en ligne (optionnel)",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = if (isArabic) {
                                "رجوع تلقائي إلى النطق المحلي عند تعذّر الاتصال"
                            } else {
                                "Retour automatique au TTS local si indisponible"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = onlineTtsEnabled, onCheckedChange = onOnlineTtsChange)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (isArabic) "التعرف الصوتي عبر الإنترنت (اختياري)" else "STT en ligne (optionnel)",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = if (isArabic) {
                                "رجوع تلقائي إلى الإملاء المحلي عند انقطاع الشبكة"
                            } else {
                                "Retour automatique à la dictée locale si indisponible"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = onlineSttEnabled, onCheckedChange = onOnlineSttChange)
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (isArabic) "المزوّدون (حسب الأولوية)" else "Fournisseurs (ordre de priorité)",
                    style = MaterialTheme.typography.titleSmall,
                )
                OutlinedButton(
                    onClick = { showAddDialog = true },
                    modifier = Modifier.testTag("add_provider_button"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isArabic) "إضافة" else "Ajouter")
                }
            }

            if (providers.isEmpty()) {
                Text(
                    text = if (isArabic) {
                        "لا يوجد مزوّد مضاف. أضف واجهة Gemini أو OpenAI متوافقة."
                    } else {
                        "Aucun fournisseur configuré. Ajoute une API compatible OpenAI ou Gemini."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                providers.forEachIndexed { index, provider ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${index + 1}. ${provider.name}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "${if (isArabic) provider.type.labelAr else provider.type.labelFr} · ${provider.modelName} · ${provider.maskedKey(isArabic)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = provider.enabled,
                                    onCheckedChange = { onToggleProviderEnabled(provider.id, it) },
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(
                                    onClick = { onMoveProviderUp(provider.id) },
                                    enabled = index > 0,
                                ) {
                                    Icon(
                                        Icons.Filled.ArrowUpward,
                                        contentDescription = if (isArabic) "رفع الأولوية" else "Monter la priorité",
                                    )
                                }
                                IconButton(
                                    onClick = { onMoveProviderDown(provider.id) },
                                    enabled = index < providers.lastIndex,
                                ) {
                                    Icon(
                                        Icons.Filled.ArrowDownward,
                                        contentDescription = if (isArabic) "خفض الأولوية" else "Descendre la priorité",
                                    )
                                }
                                IconButton(onClick = { editingProvider = provider }) {
                                    Icon(
                                        Icons.Filled.Edit,
                                        contentDescription = if (isArabic) "تعديل ${provider.name}" else "Modifier ${provider.name}",
                                    )
                                }
                                IconButton(onClick = { onDeleteProvider(provider.id) }) {
                                    Icon(
                                        Icons.Filled.DeleteOutline,
                                        contentDescription = if (isArabic) "حذف ${provider.name}" else "Supprimer ${provider.name}",
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog || editingProvider != null) {
        ProviderEditorDialog(
            existing = editingProvider,
            isArabic = isArabic,
            onDismiss = {
                showAddDialog = false
                editingProvider = null
            },
            onSave = { config ->
                onUpsertProvider(config)
                showAddDialog = false
                editingProvider = null
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderEditorDialog(
    existing: OnlineProviderConfig?,
    isArabic: Boolean,
    onDismiss: () -> Unit,
    onSave: (OnlineProviderConfig) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var type by remember { mutableStateOf(existing?.type ?: ProviderType.OPENAI_COMPATIBLE) }
    var name by remember { mutableStateOf(existing?.name ?: "Gemini (OpenAI)") }
    var baseUrl by remember {
        mutableStateOf(
            existing?.baseUrl ?: if (type == ProviderType.OPENAI_COMPATIBLE) {
                OnlineAiClient.GEMINI_OPENAI_PRESET_URL
            } else {
                "https://generativelanguage.googleapis.com/v1beta"
            }
        )
    }
    var modelName by remember { mutableStateOf(existing?.modelName ?: if (existing == null) "gemini-2.5-flash" else "") }
    var apiKey by remember { mutableStateOf(existing?.apiKey.orEmpty()) }
    var ttsModel by remember { mutableStateOf(existing?.ttsModelName.orEmpty()) }
    var sttModel by remember { mutableStateOf(existing?.sttModelName.orEmpty()) }

    var discoveredModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var isDiscovering by remember { mutableStateOf(false) }
    var discoveryStatus by remember { mutableStateOf<String?>(null) }
    var discoveryIsError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (isArabic) {
                    if (existing == null) "إضافة مزوّد" else "تعديل المزوّد"
                } else {
                    if (existing == null) "Ajouter un fournisseur" else "Modifier le fournisseur"
                }
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProviderType.entries.forEach { t ->
                        FilterChip(
                            selected = type == t,
                            onClick = {
                                type = t
                                discoveredModels = emptyList()
                                discoveryStatus = null
                                if (t == ProviderType.GEMINI && (baseUrl.isBlank() || baseUrl.contains("/openai"))) {
                                    baseUrl = "https://generativelanguage.googleapis.com/v1beta"
                                    if (name.isBlank() || name == "Gemini (OpenAI)") name = "Gemini"
                                } else if (t == ProviderType.OPENAI_COMPATIBLE && !baseUrl.contains("/openai")) {
                                    baseUrl = OnlineAiClient.GEMINI_OPENAI_PRESET_URL
                                    if (name.isBlank() || name == "Gemini") name = "Gemini (OpenAI)"
                                }
                            },
                            label = { Text(if (isArabic) t.labelAr else t.labelFr) },
                            modifier = Modifier.testTag("provider_type_${t.name}"),
                        )
                    }
                }
                if (existing == null) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val presets = listOf(
                            Triple("Gemini (OpenAI)", ProviderType.OPENAI_COMPATIBLE, OnlineAiClient.GEMINI_OPENAI_PRESET_URL),
                            Triple("OpenAI", ProviderType.OPENAI_COMPATIBLE, "https://api.openai.com/v1"),
                            Triple("OpenRouter", ProviderType.OPENAI_COMPATIBLE, "https://openrouter.ai/api/v1"),
                            Triple("Groq", ProviderType.OPENAI_COMPATIBLE, "https://api.groq.com/openai/v1"),
                            Triple("Gemini REST", ProviderType.GEMINI, "https://generativelanguage.googleapis.com/v1beta"),
                        )
                        presets.forEach { (presetLabel, presetType, presetUrl) ->
                            FilterChip(
                                selected = type == presetType && baseUrl.trimEnd('/') == presetUrl.trimEnd('/'),
                                onClick = {
                                    type = presetType
                                    baseUrl = presetUrl
                                    if (name.isBlank() || presets.any { it.first == name } || name == "Gemini") {
                                        name = presetLabel
                                    }
                                    if (presetUrl == OnlineAiClient.GEMINI_OPENAI_PRESET_URL && modelName.isBlank()) {
                                        modelName = "gemini-2.5-flash"
                                    }
                                    discoveredModels = emptyList()
                                    discoveryStatus = null
                                },
                                label = { Text(presetLabel) },
                                modifier = Modifier.testTag("provider_preset_$presetLabel"),
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(if (isArabic) "الاسم المعروض" else "Nom affiché") },
                    placeholder = {
                        Text(
                            if (isArabic) {
                                if (type == ProviderType.GEMINI) "Gemini الخاص بي" else "OpenRouter / Groq / API مخصصة"
                            } else {
                                if (type == ProviderType.GEMINI) "Mon Gemini" else "OpenRouter / Groq / API perso"
                            }
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("provider_name_input"),
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text(if (isArabic) "رابط HTTPS الأساسي" else "URL de base HTTPS") },
                    placeholder = {
                        Text(
                            if (type == ProviderType.GEMINI) "https://generativelanguage.googleapis.com/v1beta"
                            else "https://api.exemple.com/v1"
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("provider_url_input"),
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text(if (isArabic) "مفتاح API (مشفر عبر Keystore)" else "Clé API (chiffrée via Keystore)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("provider_key_input"),
                )
                OutlinedButton(
                    onClick = {
                        if (isDiscovering) return@OutlinedButton
                        isDiscovering = true
                        discoveryStatus = null
                        discoveryIsError = false
                        scope.launch {
                            val res = OnlineAiClient.discoverModels(type, baseUrl, apiKey)
                            isDiscovering = false
                            if (res.isSuccess) {
                                val list = res.getOrThrow()
                                discoveredModels = list
                                discoveryIsError = false
                                discoveryStatus = if (isArabic) {
                                    "تم العثور على ${list.size} نموذجاً — اختر واحداً:"
                                } else {
                                    "${list.size} modèle(s) détecté(s) — touche pour sélectionner :"
                                }
                                if (modelName.isBlank() && list.isNotEmpty()) {
                                    modelName = list.first()
                                }
                            } else {
                                discoveredModels = emptyList()
                                discoveryIsError = true
                                discoveryStatus = res.exceptionOrNull()?.localizedMessage
                                    ?: if (isArabic) "تعذر جلب قائمة النماذج." else "Impossible de récupérer les modèles."
                            }
                        }
                    },
                    enabled = !isDiscovering && apiKey.isNotBlank() &&
                        (type == ProviderType.GEMINI || baseUrl.startsWith("https://") || baseUrl.startsWith("http://")),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("discover_models_button"),
                ) {
                    if (isDiscovering) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isArabic) "جاري البحث…" else "Découverte en cours…")
                    } else {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isArabic) "اكتشاف النماذج تلقائياً" else "Découvrir les modèles auto")
                    }
                }
                discoveryStatus?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (discoveryIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                }
                if (discoveredModels.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        discoveredModels.take(18).forEach { id ->
                            FilterChip(
                                selected = modelName.trim() == id,
                                onClick = { modelName = id },
                                label = { Text(id, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = modelName,
                    onValueChange = { modelName = it },
                    label = { Text(if (isArabic) "اسم النموذج (إلزامي)" else "Nom du modèle (obligatoire)") },
                    placeholder = { Text(if (isArabic) "أدخل الاسم أو استخدم الاكتشاف التلقائي" else "Saisis le nom ou découvre-le au-dessus") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("provider_model_input"),
                )
                OutlinedTextField(
                    value = ttsModel,
                    onValueChange = { ttsModel = it },
                    label = { Text(if (isArabic) "نموذج النطق عبر الإنترنت (اختياري)" else "Modèle TTS en ligne (optionnel)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = sttModel,
                    onValueChange = { sttModel = it },
                    label = { Text(if (isArabic) "نموذج التحويل الصوتي عبر الإنترنت (اختياري)" else "Modèle STT en ligne (optionnel)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val normalizedBase = if (type == ProviderType.GEMINI && baseUrl.isBlank()) {
                        "https://generativelanguage.googleapis.com/v1beta"
                    } else {
                        baseUrl.trim()
                    }
                    onSave(
                        OnlineProviderConfig(
                            id = existing?.id ?: UUID.randomUUID().toString(),
                            name = name.trim().ifEmpty { if (isArabic) type.labelAr else type.labelFr },
                            type = type,
                            baseUrl = normalizedBase,
                            modelName = modelName.trim(),
                            apiKey = apiKey.trim(),
                            enabled = existing?.enabled ?: true,
                            ttsModelName = ttsModel.trim(),
                            sttModelName = sttModel.trim(),
                        )
                    )
                },
                enabled = modelName.isNotBlank() && apiKey.isNotBlank() &&
                    (type == ProviderType.GEMINI || baseUrl.startsWith("https://")),
                modifier = Modifier.testTag("save_provider_button"),
            ) {
                Text(if (isArabic) "حفظ" else "Enregistrer")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (isArabic) "إلغاء" else "Annuler") }
        },
    )
}
