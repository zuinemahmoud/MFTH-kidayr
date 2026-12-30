package com.example.domain

import com.example.data.DefaultCategories
import java.util.Locale

data class SaveProposal(
    val title: String,
    val content: String,
    val category: String,
    val tags: String = "",
    val reminderAt: Long? = null,
    val formattedReminderFr: String? = null,
    val reasonFr: String,
)

sealed class ProposalReplyResult {
    data object Confirmed : ProposalReplyResult()
    data object Rejected : ProposalReplyResult()
    data class Corrected(val updated: SaveProposal, val feedbackFr: String) : ProposalReplyResult()
    data object Unrelated : ProposalReplyResult()
}

object SmartSaveDetector {
    private val CHITCHAT_EXACT = setOf(
        "salut", "bonjour", "bonsoir", "coucou", "hello", "hey", "yo",
        "merci", "merci beaucoup", "super", "cool", "genial", "parfait", "ok", "okay", "daccord", "d'accord",
        "ca va", "comment ca va", "tu vas bien", "tu fais quoi", "au revoir", "bonne nuit", "a plus",
        "oui", "non", "rien", "bof", "haha", "mdr", "bravo", "bien", "tres bien",
        // Arabic
        "مرحبا", "اهلا", "هلا", "السلام عليكم", "صباح الخير", "مساء الخير",
        "شكرا", "شكرا جزيلا", "تمام", "حسنا", "ممتاز", "جيد", "كيف حالك",
        "نعم", "اجل", "لا", "لا شيء", "مع السلامه", "تصبح على خير",
    )

    private val PHONE_REGEX = Regex("""(?:\+33|0)\s?[1-9](?:[\s.-]?\d{2}){4}""")
    private val EMAIL_REGEX = Regex("""[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}""")
    private val PREFERENCE_REGEX = Regex("""\b(j['’]aime|je prefere|je deteste|je n['’]aime pas|mon .* prefere|ma .* preferee|je suis allergique|je ne mange pas|je prends toujours)\b""")
    private val TASK_REGEX = Regex("""\b(il faut|faut que je|je dois|ne pas oublier|oublie pas|penser a|pense a|a faire|acheter|commander|payer|envoyer|appeler|prendre rdv|reserver|renouveler|reparer)\b""")
    private val IDEA_REGEX = Regex("""\b(j['’]ai une idee|idee|concept|projet|et si on|j['’]aimerais essayer|envie de|livre a lire|film a voir|recette)\b""")
    private val PERSON_INFO_REGEX = Regex("""\b(anniversaire de|adresse de|numero de|tel de|habite|travaille chez|contact de)\b""")
    private val APPOINTMENT_KEYWORDS = Regex("""\b(rdv|rendez-vous|rendez vous|docteur|medecin|dentiste|reunion|diner|dejeuner|vol|train|anniversaire)\b""")
    private val SHOPPING_KEYWORDS = Regex("""\b(acheter|courses?|pain|lait|supermarche|pharmacie|commander)\b""")
    private val CLAUSE_SPLIT_REGEX = Regex("[.!?؟]")
    private val TITLE_CORRECTION_REGEX = Regex(
        """^(?:change(?:r)? le titre (?:en|par)|titre\s*:?|appelle[\s-](?:la|le)|nomme[\s-](?:la|le))\s+(.+)$""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Detects whether a natural message contains useful information worth saving.
     * Returns null for greetings, small talk, or questions so Mémo never nags unnecessarily.
     */
    fun detectUsefulInfo(rawInput: String, nowMillis: Long = System.currentTimeMillis()): SaveProposal? {
        val text = rawInput.trim()
        if (text.length < 8) return null
        val norm = normalizeForSmartSave(text).trim(' ', '!', '.', '?', '؟', ',', '،')

        // Ignore small talk and questions
        if (norm in CHITCHAT_EXACT) return null
        if ((text.endsWith("?") || text.endsWith("؟")) && !PHONE_REGEX.containsMatchIn(text)) return null
        if (norm.startsWith("comment ") || norm.startsWith("pourquoi ") || norm.startsWith("est-ce que") ||
            norm.startsWith("est ce que") || norm.startsWith("c est quoi") || norm.startsWith("c'est quoi") ||
            norm.startsWith("quel ") || norm.startsWith("quelle ") || norm.startsWith("quand ") ||
            norm.startsWith("ou est") || norm.startsWith("qui est") ||
            norm.startsWith("كيف ") || norm.startsWith("لماذا ") || norm.startsWith("هل ") ||
            norm.startsWith("ما هو ") || norm.startsWith("ما هي ") || norm.startsWith("متى ") ||
            norm.startsWith("اين ") || norm.startsWith("من هو ")
        ) {
            return null
        }

        val parsedDate = FrenchDateParser.parse(text, nowMillis)
        val hasPhone = PHONE_REGEX.containsMatchIn(text)
        val hasEmail = EMAIL_REGEX.containsMatchIn(text)
        val hasPreference = PREFERENCE_REGEX.containsMatchIn(norm)
        val hasTask = TASK_REGEX.containsMatchIn(norm)
        val hasIdea = IDEA_REGEX.containsMatchIn(norm)
        val hasPerson = PERSON_INFO_REGEX.containsMatchIn(norm)

        val reason: String
        val category: String
        val tagList = mutableListOf<String>()

        when {
            hasPhone || hasEmail || hasPerson -> {
                reason = "un contact ou numéro"
                category = "Personnes"
                if (hasPhone) tagList.add("téléphone")
                if (hasEmail) tagList.add("email")
            }
            parsedDate != null -> {
                reason = "une date"
                category = if (APPOINTMENT_KEYWORDS.containsMatchIn(norm)) {
                    "Rendez-vous"
                } else {
                    "Tâches"
                }
                tagList.add("date")
            }
            hasPreference -> {
                reason = "une préférence"
                category = "Divers"
                tagList.add("préférence")
            }
            hasTask -> {
                reason = "une tâche"
                category = if (SHOPPING_KEYWORDS.containsMatchIn(norm)) {
                    "Achats"
                } else {
                    "Tâches"
                }
            }
            hasIdea -> {
                reason = "une idée"
                category = "Idées"
                tagList.add("idée")
            }
            else -> return null
        }

        val cleanTitle = buildTitle(text)
        return SaveProposal(
            title = cleanTitle,
            content = text,
            category = category,
            tags = tagList.joinToString(", "),
            reminderAt = parsedDate?.epochMillis,
            formattedReminderFr = parsedDate?.formattedFr,
            reasonFr = reason,
        )
    }

    /**
     * Parses a spoken/typed response to an active SaveProposal: yes, no, or inline correction.
     */
    fun interpretReply(
        rawReply: String,
        proposal: SaveProposal,
        availableCategories: List<String>,
        nowMillis: Long = System.currentTimeMillis(),
    ): ProposalReplyResult {
        val norm = normalizeForSmartSave(rawReply).trim(' ', '.', '!', ',', '?', '؟', '،')

        if (norm in YES_WORDS) return ProposalReplyResult.Confirmed
        if (norm in NO_WORDS) return ProposalReplyResult.Rejected

        var updated = proposal
        val changes = mutableListOf<String>()

        // Title correction: "titre : ...", "appelle-la ...", "nomme-la ..."
        TITLE_CORRECTION_REGEX.find(rawReply.trim())?.let { m ->
            val newTitle = m.groupValues[1].trim(' ', '«', '»', '"', '.')
            if (newTitle.isNotEmpty()) {
                updated = updated.copy(title = newTitle.replaceFirstChar { it.titlecase(Locale.FRANCE) })
                changes.add("titre « ${updated.title} »")
            }
        }

        // Category correction: "mets-le dans Achats", "catégorie Idées", "plutôt en Tâches"
        val allCats = (DefaultCategories.items.map { it.name } + availableCategories).distinct()
        for (cat in allCats) {
            val catNorm = normalizeForSmartSave(cat).trim()
            if (catNorm.isEmpty()) continue
            val escapedCat = Regex.escape(catNorm)
            val pattern = Regex("""(?:^|\s)(?:dans|en|categorie|classe dans|mets[\s-]?(?:le|la)?\s+dans|plutot|في|ضمن|قسم)\s+(?:la\s+categorie\s+)?$escapedCat(?=$|\s|[.!?,،؟])""")
            if (pattern.containsMatchIn(norm) || norm == catNorm) {
                updated = updated.copy(category = cat)
                changes.add("catégorie $cat")
                break
            }
        }

        // Date / reminder correction: "plutôt demain à 14h"
        val parsedDate = FrenchDateParser.parse(rawReply, nowMillis)
        if (parsedDate != null) {
            updated = updated.copy(
                reminderAt = parsedDate.epochMillis,
                formattedReminderFr = parsedDate.formattedFr,
            )
            changes.add("date ${parsedDate.formattedFr}")
        }

        // If the user explicitly said "non ..." with a correction, keep updating rather than canceling
        return if (changes.isNotEmpty()) {
            val wantsImmediateSave = norm.startsWith("oui") || norm.startsWith("ok") ||
                norm.startsWith("نعم") || norm.startsWith("تمام") || norm.startsWith("حسنا")
            if (wantsImmediateSave) {
                ProposalReplyResult.Corrected(updated, "C’est noté avec ${changes.joinToString(", ")}.")
            } else {
                ProposalReplyResult.Corrected(updated, "J’ai corrigé : ${changes.joinToString(", ")}. Tu confirmes que je garde « ${updated.title} » dans ${updated.category} ?")
            }
        } else {
            ProposalReplyResult.Unrelated
        }
    }

    private fun normalizeForSmartSave(input: String): String =
        FrenchDateParser.normalize(input)
            .replace('ة', 'ه')
            .replace('ى', 'ي')
            .replace('ئ', 'ي')
            .replace('ؤ', 'و')
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')

    private fun buildTitle(text: String): String {
        val clean = text.replace("\n", " ").trim()
        val firstClause = clean.split(CLAUSE_SPLIT_REGEX).firstOrNull()?.trim().orEmpty().ifEmpty { clean }
        val shortened = if (firstClause.length <= 42) firstClause else firstClause.take(39).substringBeforeLast(" ").ifBlank { firstClause.take(39) } + "…"
        return shortened.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.FRANCE) else it.toString() }
    }

    private val YES_WORDS = setOf(
        "oui", "ouais", "garde", "garde-le", "garde le", "garde-la", "garde la",
        "ok", "okay", "daccord", "d'accord", "vas-y", "vas y", "confirme", "enregistre", "sauvegarde",
        // Arabic
        "نعم", "اجل", "حسنا", "تمام", "احفظ", "احفظها", "احفظه", "سجل", "سجلها", "سجله", "موافق", "تاكيد",
    )

    private val NO_WORDS = setOf(
        "non", "nope", "non merci", "laisse tomber", "pas besoin", "oublie", "annule", "ne garde pas", "non garde pas",
        // Arabic
        "لا", "لا شكرا", "الغاء", "الغي", "انسى", "لا تحفظ", "لا داعي",
    )
}
