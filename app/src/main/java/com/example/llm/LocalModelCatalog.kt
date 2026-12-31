package com.example.llm

import android.app.ActivityManager
import android.content.Context
import java.util.Locale

data class LocalModelSpec(
    val id: String,
    val displayName: String,
    val fileName: String,
    val downloadUrl: String,
    val approxSizeLabel: String,
    val minRamGb: Int,
    val summaryFr: String,
    val summaryAr: String = summaryFr,
    val mayRequireHfToken: Boolean = false,
)

data class RamAdvice(
    val totalRamGb: Double,
    val recommendedModelIds: List<String>,
    val headlineFr: String,
    val headlineAr: String = headlineFr,
)

object LocalModelCatalog {
    val models: List<LocalModelSpec> = listOf(
        LocalModelSpec(
            id = "gemma-4-e2b",
            displayName = "Gemma 4 E2B",
            fileName = "gemma-4-E2B-it.litertlm",
            downloadUrl = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm",
            approxSizeLabel = "~2,3 Go",
            minRamGb = 6,
            summaryFr = "Public (sans jeton). Idéal avec 6 Go de RAM ou plus, meilleure compréhension en français.",
            summaryAr = "متاح مباشرة دون رمز. مثالي لهواتف 6 غيغابايت رام فأكثر مع فهم ممتاز.",
            mayRequireHfToken = false,
        ),
        LocalModelSpec(
            id = "gemma-3-1b",
            displayName = "Gemma 3 1B",
            fileName = "gemma3-1b-it-int4.litertlm",
            downloadUrl = "https://huggingface.co/litert-community/Gemma3-1B-IT/resolve/main/gemma3-1b-it-int4.litertlm",
            approxSizeLabel = "~550 Mo",
            minRamGb = 4,
            summaryFr = "Léger et équilibré (4 Go+ RAM). Nécessite d’accepter la licence Gemma + jeton Hugging Face.",
            summaryAr = "خفيف ومتوازن (4 غيغابايت+ رام). يتطلب قبول رخصة Gemma مع رمز Hugging Face.",
            mayRequireHfToken = true,
        ),
        LocalModelSpec(
            id = "qwen3-0.6b",
            displayName = "Qwen3 0.6B",
            fileName = "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
            downloadUrl = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
            approxSizeLabel = "~330 Mo",
            minRamGb = 3,
            summaryFr = "Très compact et rapide pour les téléphones modestes (moins de 6 Go de RAM).",
            summaryAr = "صغير جداً وسريع للهواتف المتوسطة (أقل من 6 غيغابايت رام).",
            mayRequireHfToken = false,
        ),
    )

    fun readRamAdvice(context: Context): RamAdvice {
        val am = context.getSystemService(ActivityManager::class.java)
        val info = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(info)
        val gb = if (info.totalMem > 0L) info.totalMem / (1024.0 * 1024.0 * 1024.0) else 0.0
        val rounded = String.format(Locale.FRANCE, "%.1f", gb)
        return if (gb >= 5.5) {
            RamAdvice(
                totalRamGb = gb,
                recommendedModelIds = listOf("gemma-4-e2b"),
                headlineFr = "$rounded Go de RAM détectés — conseil : Gemma 4 E2B",
                headlineAr = "تم رصد $rounded غيغابايت رام — المقترح: Gemma 4 E2B",
            )
        } else {
            RamAdvice(
                totalRamGb = gb,
                recommendedModelIds = listOf("gemma-3-1b", "qwen3-0.6b"),
                headlineFr = "$rounded Go de RAM détectés — conseil : Gemma 3 1B ou Qwen3 0.6B",
                headlineAr = "تم رصد $rounded غيغابايت رام — المقترح: Gemma 3 1B أو Qwen3 0.6B",
            )
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes o"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.FRANCE, "%.0f Ko", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.FRANCE, "%.1f Mo", mb)
        return String.format(Locale.FRANCE, "%.2f Go", mb / 1024.0)
    }
}
