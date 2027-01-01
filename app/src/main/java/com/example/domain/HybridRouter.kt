package com.example.domain

import com.example.data.AiRoutingMode

/**
 * Decides whether a free-form query should stay 100% local or escalate to the
 * optional Cloud API according to the user's selected AiRoutingMode.
 */
object HybridRouter {
    private val COMPLEX_HINTS_FR = listOf(
        "explique", "pourquoi", "comment faire", "compare", "analyse", "synthese",
        "resumer en detail", "resume en detail", "plan d action", "strategie",
        "redige", "ecris un", "traduis", "corrige ce texte", "programme", "code",
    )

    private val COMPLEX_HINTS_AR = listOf(
        "اشرح", "لماذا", "كيف يمكن", "قارن", "حلل", "لخص بالتفصيل",
        "خطة عمل", "استراتيجية", "اكتب مقال", "ترجم", "برمجة",
    )

    fun isComplexQuestion(rawPrompt: String): Boolean {
        val clean = rawPrompt.trim()
        if (clean.length >= 95) return true
        val words = clean.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.size >= 14) return true
        val norm = FrenchDateParser.normalize(clean)
        return COMPLEX_HINTS_FR.any { norm.contains(it) } ||
            COMPLEX_HINTS_AR.any { clean.contains(it) }
    }

    fun shouldEscalateToCloud(
        prompt: String,
        routingMode: AiRoutingMode,
        hasLocalModelAvailable: Boolean,
    ): Boolean = when (routingMode) {
        AiRoutingMode.LOCAL -> false
        AiRoutingMode.API -> true
        AiRoutingMode.HYBRID -> !hasLocalModelAvailable || isComplexQuestion(prompt)
    }
}
