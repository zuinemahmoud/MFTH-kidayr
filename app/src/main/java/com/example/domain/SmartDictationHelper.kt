package com.example.domain

import java.util.Locale

data class DictationState(
    val isActive: Boolean = false,
    val segments: List<String> = emptyList(),
) {
    val combinedText: String
        get() = segments.joinToString(" ").replace(Regex("\\s+"), " ").trim()

    val wordCount: Int
        get() = combinedText.split(Regex("\\s+")).count { it.isNotBlank() }
}

data class StopDictationMatch(
    val textBeforeStop: String,
)

sealed class DictationTitleDecision {
    data object Cancel : DictationTitleDecision()
    data class Save(val title: String, val category: String) : DictationTitleDecision()
}

object SmartDictationHelper {

    private val START_PATTERNS_FR = listOf(
        Regex("""^(?:mode\s+dictee|lance\s+la\s+dictee|commence\s+(?:a\s+|la\s+)?dictee?|demarre\s+la\s+dictee|je\s+veux\s+dicter|dicter|dicte)(?:$|[\s:,-]+(.*))$"""),
    )

    private val START_PATTERNS_AR = listOf(
        Regex("""^(?:وضع\s+الاملاء|ابدا\s+الاملاء|ابدأ\s+الاملاء|شغل\s+الاملاء|اريد\s+الاملاء|املاء)(?:$|[\s:،,-]+(.*))$"""),
    )

    private val STOP_PHRASES_FR = listOf(
        "arrete de dicter",
        "arrete dicter",
        "arreter de dicter",
        "arreter dicter",
        "stop de dicter",
        "stop dicter",
        "stop la dictee",
        "stop dictee",
        "fin de la dictee",
        "fin de dictee",
        "fin dictee",
        "termine la dictee",
        "terminez la dictee",
    )

    private val STOP_PHRASES_AR = listOf(
        "اوقف الاملاء",
        "توقف عن الاملاء",
        "اوقف التسجيل",
        "انهي الاملاء",
        "انه الاملاء",
        "انتهيت من الاملاء",
        "ايقاف الاملاء",
    )

    fun extractStartDictation(rawInput: String): Pair<Boolean, String> {
        val trimmed = rawInput.trim()
        val norm = FrenchDateParser.normalize(trimmed)
        val arNorm = normalizeAr(norm)

        for (regex in START_PATTERNS_FR) {
            val m = regex.find(norm)
            if (m != null) {
                val remainder = m.groupValues.getOrNull(1).orEmpty().trim()
                val originalRemainder = if (remainder.isNotEmpty() && trimmed.length >= remainder.length) {
                    trimmed.takeLast(remainder.length).trim(' ', ':', ',', '-')
                } else ""
                return true to originalRemainder
            }
        }
        for (regex in START_PATTERNS_AR) {
            val m = regex.find(arNorm)
            if (m != null) {
                val remainder = m.groupValues.getOrNull(1).orEmpty().trim()
                val originalRemainder = if (remainder.isNotEmpty() && trimmed.length >= remainder.length) {
                    trimmed.takeLast(remainder.length).trim(' ', ':', ',', '-', '،')
                } else ""
                return true to originalRemainder
            }
        }
        return false to ""
    }

    fun matchStopDictation(rawInput: String): StopDictationMatch? {
        val trimmed = rawInput.trim()
        val norm = FrenchDateParser.normalize(trimmed)
        val arNorm = normalizeAr(norm)

        for (phrase in STOP_PHRASES_FR) {
            val idx = findPhraseIndex(norm, phrase)
            if (idx >= 0) {
                val before = trimmed.take(idx.coerceAtMost(trimmed.length)).trim(' ', ',', '.', ';', ':', '-')
                return StopDictationMatch(textBeforeStop = before)
            }
        }
        for (phrase in STOP_PHRASES_AR) {
            val idx = findPhraseIndex(arNorm, phrase)
            if (idx >= 0) {
                val before = trimmed.take(idx.coerceAtMost(trimmed.length)).trim(' ', ',', '.', ';', ':', '-', '،')
                return StopDictationMatch(textBeforeStop = before)
            }
        }
        return null
    }

    private fun findPhraseIndex(haystack: String, phrase: String): Int {
        val regex = Regex("""(?:^|\s)${Regex.escape(phrase)}(?:$|[.!?,؛:،\s])""")
        val match = regex.find(haystack) ?: return -1
        val start = match.range.first
        return if (start < haystack.length && haystack[start].isWhitespace()) start + 1 else start
    }

    fun suggestTitleAndCategory(content: String, isArabic: Boolean): Pair<String, String> {
        val clean = content.replace("\n", " ").replace(Regex("\\s+"), " ").trim()
        val firstClause = clean.split(Regex("""[.!?؟\n]""")).firstOrNull()?.trim().orEmpty()
        val base = if (firstClause.length >= 4) firstClause else clean
        val clipped = if (base.length <= 44) {
            base
        } else {
            base.take(41).substringBeforeLast(" ").ifBlank { base.take(41) } + "…"
        }
        val finalTitle = clipped
            .ifBlank { if (isArabic) "ملاحظة صوتية" else "Dictée vocale" }
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.FRANCE) else it.toString() }
        val category = guessCategory(clean)
        return finalTitle to category
    }

    fun interpretTitleReply(
        rawInput: String,
        suggestedTitle: String,
        defaultCategory: String,
    ): DictationTitleDecision {
        val trimmed = rawInput.trim()
        val norm = FrenchDateParser.normalize(trimmed)
        val arNorm = normalizeAr(norm)
        val cleanNorm = norm.trim(' ', '.', '!', '?', ':')
        val cleanAr = arNorm.trim(' ', '.', '!', '؟', ':')

        if (cleanNorm in setOf("non", "nope", "annule", "annuler", "laisse tomber", "supprime") ||
            cleanAr in setOf("لا", "كلا", "الغاء", "الغي", "تجاهل")
        ) {
            return DictationTitleDecision.Cancel
        }

        if (cleanNorm in setOf("oui", "ouais", "ok", "okay", "daccord", "d'accord", "auto", "automatique", "vas y", "vas-y", "parfait") ||
            cleanAr in setOf("نعم", "اجل", "ايوه", "موافق", "تمام", "تلقائي", "اوكي", "حسنا")
        ) {
            return DictationTitleDecision.Save(suggestedTitle, defaultCategory)
        }

        var chosen = trimmed
        val prefixes = listOf(
            "sous le nom de ", "sous le nom ", "avec le nom ", "le nom ", "nomme-la ", "nomme-le ",
            "nomme la ", "nomme le ", "appelle-la ", "appelle-le ", "appelle la ", "appelle le ",
            "enregistre sous ", "sauvegarde sous ", "titre : ", "titre: ", "titre ", "nom : ", "nom: ", "nom ",
            "باسم ", "سمها ", "سمه ", "بعنوان ", "العنوان ", "احفظها باسم ",
        )
        for (p in prefixes) {
            val lowerNorm = FrenchDateParser.normalize(chosen)
            val lowerAr = normalizeAr(lowerNorm)
            if (lowerNorm.startsWith(p) || lowerAr.startsWith(p)) {
                chosen = chosen.drop(p.length).trim(' ', ':', '"', '«', '»', '.', '!', '؟')
                break
            }
        }
        chosen = chosen.trim(' ', '"', '«', '»', '.', '!', '؟')
        val finalTitle = chosen.ifBlank { suggestedTitle }
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.FRANCE) else it.toString() }
        return DictationTitleDecision.Save(finalTitle, defaultCategory)
    }

    fun guessCategory(text: String): String {
        val n = FrenchDateParser.normalize(text)
        val ar = normalizeAr(n)
        return when {
            Regex("""\b(acheter|achete|courses?|lait|pain|fromage|supermarche|pharmacie|commander)\b""").containsMatchIn(n) ||
                Regex("""(شراء|اشتري|خبز|حليب|تسوق|بقاله|صيدليه)""").containsMatchIn(ar) -> "Achats"
            Regex("""\b(rdv|rendez-vous|rendez vous|docteur|medecin|dentiste|reunion|entretien|vol|train)\b""").containsMatchIn(n) ||
                Regex("""(موعد|طبيب|اجتماع|مقابله|رحله)""").containsMatchIn(ar) -> "Rendez-vous"
            Regex("""\b(appeler|appelle|numero|tel|telephone|anniversaire|mail|email|contact)\b""").containsMatchIn(n) ||
                Regex("""(اتصل|اتصال|رقم|هاتف|عيد ميلاد)""").containsMatchIn(ar) -> "Personnes"
            Regex("""\b(faire|finir|envoyer|payer|reparer|nettoyer|ranger|verifier|preparer|tache)\b""").containsMatchIn(n) ||
                Regex("""(مهمه|انجاز|ارسال|دفع|تصليح|تنظيف|تحضير)""").containsMatchIn(ar) -> "Tâches"
            Regex("""\b(idee|projet|concept|essayer|inventer|ecrire|livre|film|recette)\b""").containsMatchIn(n) ||
                Regex("""(فكره|مشروع|كتاب|فيلم|وصفه)""").containsMatchIn(ar) -> "Idées"
            else -> "Divers"
        }
    }

    private fun normalizeAr(text: String): String =
        text.replace('ة', 'ه')
            .replace('ى', 'ي')
            .replace('ئ', 'ي')
            .replace('ؤ', 'و')
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
}
