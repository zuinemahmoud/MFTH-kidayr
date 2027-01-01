package com.example.voice

import com.example.domain.FrenchDateParser

/**
 * Lightweight end-of-turn heuristic so the assistant doesn't cut the user off
 * mid-thought when pausing after a conjunction, preposition, or hesitation filler.
 */
object SmartEndOfTurnHelper {

    private val COMPLETE_SHORT_FR = setOf(
        "oui", "non", "ok", "okay", "stop", "merci", "bonjour", "salut", "bonsoir",
        "repete", "annule", "arrete", "pause", "chut", "silence", "continue",
        "plus lentement", "plus vite", "vas y", "vas-y", "d'accord", "d accord", "parfait",
    )

    private val COMPLETE_SHORT_AR = setOf(
        "نعم", "لا", "تمام", "شكرا", "مرحبا", "اهلا", "توقف", "قف", "اصمت",
        "اعد", "كرر", "الغ", "الغاء", "تراجع", "ابطا", "اسرع", "موافق", "حسنا",
    )

    private val TRAILING_INCOMPLETE_FR = setOf(
        "et", "mais", "donc", "or", "ni", "car", "alors", "puis", "ensuite", "ou",
        "parce", "que", "qu", "qui", "quoi", "si", "quand", "comme", "pour", "avec",
        "sans", "dans", "sur", "sous", "vers", "chez", "de", "du", "des", "au", "aux",
        "le", "la", "les", "un", "une", "mon", "ma", "mes", "ton", "ta", "tes",
        "euh", "heu", "ben", "bah", "hum", "enfin", "bref", "attends", "attend",
        "parce que", "je voulais", "je veux", "est-ce que", "c'est", "c est", "rappelle-moi",
        "rappelle moi", "note que", "je pense que", "il faut que",
    )

    private val TRAILING_INCOMPLETE_AR = setOf(
        "و", "لكن", "يعني", "لان", "لأن", "على", "في", "من", "الى", "إلى",
        "ان", "أن", "إن", "بس", "ثم", "او", "أو", "اذا", "إذا", "عندما",
        "عشان", "مثلا", "انتظر", "لحظة", "اريد ان", "أريد أن", "ذكرني ان", "ذكرني أن",
    )

    fun looksIncomplete(rawTranscript: String, isArabic: Boolean = false): Boolean {
        val trimmed = rawTranscript.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.endsWith("...") || trimmed.endsWith("…") || trimmed.endsWith(",") || trimmed.endsWith("،")) {
            return true
        }
        val norm = FrenchDateParser.normalize(trimmed)
            .trim(' ', '.', '!', '?', '؟', '،', ',')
        if (norm.isEmpty()) return false

        val hasAr = isArabic || trimmed.any { it in '\u0600'..'\u06FF' }
        val arNorm = norm.replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا').replace('ى', 'ي')

        if (norm in COMPLETE_SHORT_FR || arNorm in COMPLETE_SHORT_AR) return false

        val words = norm.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return false
        val lastWord = words.last()
        val lastTwo = if (words.size >= 2) "${words[words.size - 2]} $lastWord" else ""
        val lastThree = if (words.size >= 3) "${words[words.size - 3]} $lastTwo" else ""

        if (hasAr) {
            val arWords = arNorm.split(Regex("\\s+")).filter { it.isNotBlank() }
            val arLast = arWords.lastOrNull().orEmpty()
            val arLastTwo = if (arWords.size >= 2) "${arWords[arWords.size - 2]} $arLast" else ""
            if (arLast in TRAILING_INCOMPLETE_AR || arLastTwo in TRAILING_INCOMPLETE_AR) {
                return true
            }
        }

        if (lastWord in TRAILING_INCOMPLETE_FR ||
            lastTwo in TRAILING_INCOMPLETE_FR ||
            lastThree in TRAILING_INCOMPLETE_FR
        ) {
            return true
        }
        return false
    }

    fun mergeTurns(firstPart: String, secondPart: String): String {
        val a = firstPart.trim().trimEnd('.', '…', '،', ',')
        val b = secondPart.trim()
        if (a.isEmpty()) return b
        if (b.isEmpty()) return a
        return "$a $b"
    }
}
