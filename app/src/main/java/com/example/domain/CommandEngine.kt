package com.example.domain

import com.example.data.DefaultCategories
import com.example.data.MemoNoteEntity
import com.example.data.MemoRepository
import java.util.Locale

sealed class PendingAction {
    data class ConfirmReminder(
        val title: String,
        val content: String,
        val category: String,
        val reminderAt: Long,
        val formattedDateFr: String,
    ) : PendingAction()

    data class ConfirmDelete(
        val noteId: Long,
        val noteTitle: String,
        val createdAt: Long,
    ) : PendingAction()
}

data class CommandReply(
    val text: String,
    val source: String = "Local",
    val linkedNoteId: Long? = null,
    val isPrivate: Boolean = false,
    val pendingAction: PendingAction? = null,
    val clearPending: Boolean = false,
    val handledByRule: Boolean = true,
    val appToLaunch: String? = null,
    val webSearchQuery: String? = null,
    val isContinuation: Boolean = false,
)

class CommandEngine(private val repository: MemoRepository) {

    suspend fun handleInput(rawInput: String, pending: PendingAction?, assistantName: String = "Mémo"): CommandReply {
        val input = rawInput.trim()
        if (input.isEmpty()) {
            return CommandReply("Je n’ai rien entendu. Tu peux répéter ou écrire ton mémo.")
        }

        val norm = FrenchDateParser.normalize(input)

        // 1. Handle confirmation replies if there is a pending action
        if (pending != null) {
            if (isYes(norm)) {
                return executePending(pending)
            }
            if (isNo(norm)) {
                return CommandReply(
                    text = "D’accord, j’annule.",
                    clearPending = true,
                )
            }
        }

        // 2. Immediate conversational continuation: "continue", "poursuis", "développe", etc.
        if (isContinuationIntent(norm)) {
            return CommandReply(
                text = "",
                isContinuation = true,
                handledByRule = false,
            )
        }

        // 3. Fast device actions: Open apps (e.g. "ouvre YouTube", "lance l'appareil photo")
        extractAppToLaunch(input, norm)?.let { appName ->
            return CommandReply(
                text = "J’ouvre $appName.",
                appToLaunch = appName,
                handledByRule = true,
            )
        }

        // 4. Fast device actions: Web search (e.g. "cherche sur le web recette tarte", "cherche sur google...")
        extractWebSearch(input, norm)?.let { searchQuery ->
            return CommandReply(
                text = "Je lance la recherche pour « $searchQuery ».",
                webSearchQuery = searchQuery,
                handledByRule = true,
            )
        }

        // 5. Ultra-fast instant answers: Current time & date (< 1 ms latency!)
        if (isTimeQuery(norm)) {
            val cal = java.util.Calendar.getInstance(Locale.FRANCE)
            val hour = cal.get(java.util.Calendar.HOUR_OF_DAY)
            val minute = cal.get(java.util.Calendar.MINUTE)
            val timeStr = if (minute == 0) "${hour}h pile" else "${hour}h%02d".format(Locale.US, minute)
            return CommandReply("Il est $timeStr.")
        }

        if (isDateQuery(norm)) {
            val sdf = java.text.SimpleDateFormat("EEEE d MMMM yyyy", Locale.FRANCE)
            val formatted = sdf.format(java.util.Date())
            val capitalized = formatted.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.FRANCE) else it.toString() }
            return CommandReply("Nous sommes le $capitalized.")
        }

        // 6. Instant greeting & identity
        if (isGreeting(norm)) {
            return CommandReply("Bonjour ! Je suis $assistantName. Que veux-tu noter, chercher ou ouvrir ?")
        }

        if (isIdentityQuery(norm)) {
            return CommandReply("Je suis $assistantName, ton compagnon vocal autonome et post-it intelligent.")
        }

        // 7. Delete last note (NEVER deletes without confirmation!)
        if (matchesDeleteLast(norm)) {
            val last = repository.getLastActiveNote()
                ?: return CommandReply("Je n’ai rien noté là-dessus. Aucune fiche à effacer.")
            val dateStr = FrenchDateParser.formatDayMonth(last.createdAt)
            return CommandReply(
                text = "Tu veux vraiment mettre à la corbeille ta dernière fiche « ${last.title} » du $dateStr ? Réponds oui ou non.",
                linkedNoteId = last.id,
                isPrivate = last.isPrivate,
                pendingAction = PendingAction.ConfirmDelete(
                    noteId = last.id,
                    noteTitle = last.title,
                    createdAt = last.createdAt,
                ),
            )
        }

        // 3. Reminder creation (ALWAYS repeats understood date before saving!)
        extractReminderBody(input, norm)?.let { body ->
            val parsed = FrenchDateParser.parse(body)
                ?: return CommandReply(
                    "Je n’ai pas compris la date du rappel. Essaie par exemple : « rappelle-moi demain à 10h d’appeler le dentiste »."
                )
            val cleanContent = parsed.cleanedText.ifBlank { "Rappel" }
            val title = buildShortTitle(cleanContent)
            val category = guessCategory(cleanContent)
            return CommandReply(
                text = "J’ai compris : « $title » pour ${parsed.formattedFr}. Tu confirmes que je crée ce rappel ?",
                pendingAction = PendingAction.ConfirmReminder(
                    title = title,
                    content = cleanContent,
                    category = category,
                    reminderAt = parsed.epochMillis,
                    formattedDateFr = parsed.formattedFr,
                ),
            )
        }

        // 4. Save explicit note: "note ça ...", "note ...", "retiens ..."
        extractNoteBody(input, norm)?.let { body ->
            if (body.isBlank()) {
                return CommandReply("Que veux-tu que je note ? Dis par exemple : « note ça : acheter du pain ».")
            }
            val category = guessCategory(body)
            val title = buildShortTitle(body)
            val colorKey = DefaultCategories.colorKeyFor(category)
            val id = repository.saveNote(
                MemoNoteEntity(
                    title = title,
                    content = body,
                    category = category,
                    colorKey = colorKey,
                )
            )
            return CommandReply(
                text = "C’est noté dans $category : « $title ».",
                linkedNoteId = id,
            )
        }

        // 5. List upcoming reminders
        if (norm.contains("mes rappels") || norm.contains("liste les rappels") || norm == "rappels") {
            val reminders = repository.getFutureRemindersSync()
            if (reminders.isEmpty()) {
                return CommandReply("Tu n’as aucun rappel à venir pour le moment.")
            }
            val summary = reminders.take(5).joinToString("\n") { note ->
                "• ${note.title} — ${FrenchDateParser.formatFrenchDateTime(note.reminderAt ?: note.updatedAt)}"
            }
            return CommandReply("Voici tes prochains rappels :\n$summary")
        }

        // 6. Search notes explicitly
        extractSearchQuery(input, norm)?.let { query ->
            return answerSearch(query)
        }

        // 7. Quick recap / latest notes
        if (norm.contains("dernieres fiches") || norm.contains("mes fiches") || norm == "resume" || norm == "recap") {
            val all = repository.getAllNotesSync().filter { !it.isDeleted }.sortedByDescending { it.updatedAt }
            if (all.isEmpty()) {
                return CommandReply("Je n’ai rien noté pour l’instant.")
            }
            val lines = all.take(4).joinToString("\n") { note ->
                "• ${note.title} (${note.category}, le ${FrenchDateParser.formatDayMonth(note.createdAt)})"
            }
            return CommandReply("Tu as ${all.size} fiche${if (all.size > 1) "s" else ""}. Voici les plus récentes :\n$lines")
        }

        // 8. Honest fallback: try memory search first; if nothing matches, flag as unhandled so local LLM can answer!
        val found = repository.findMatchingNotesSync(input)
        if (found.isNotEmpty()) {
            return formatSearchResults(found).copy(handledByRule = false)
        }

        return CommandReply(
            text = "Je n’ai rien noté là-dessus. Sans modèle local chargé, j’utilise les commandes simples : « note ça… », « cherche… », « rappelle-moi demain à 10h… », « mes rappels » et « efface la dernière fiche ». Tu peux charger un modèle IA dans Réglages.",
            handledByRule = false,
        )
    }

    suspend fun executePending(pending: PendingAction): CommandReply {
        return when (pending) {
            is PendingAction.ConfirmReminder -> {
                val colorKey = DefaultCategories.colorKeyFor(pending.category)
                val id = repository.saveNote(
                    MemoNoteEntity(
                        title = pending.title,
                        content = pending.content,
                        category = pending.category,
                        reminderAt = pending.reminderAt,
                        colorKey = colorKey,
                    )
                )
                CommandReply(
                    text = "C’est enregistré. Je te rappellerai « ${pending.title} » ${pending.formattedDateFr}.",
                    linkedNoteId = id,
                    clearPending = true,
                )
            }
            is PendingAction.ConfirmDelete -> {
                repository.moveToTrash(pending.noteId)
                CommandReply(
                    text = "C’est fait, j’ai déplacé « ${pending.noteTitle} » dans la corbeille.",
                    linkedNoteId = pending.noteId,
                    clearPending = true,
                )
            }
        }
    }

    private suspend fun answerSearch(query: String): CommandReply {
        val clean = query.trim(' ', '?', '.', '!', ':')
        if (clean.isEmpty()) {
            return CommandReply("Que veux-tu que je cherche ?")
        }
        val matches = repository.findMatchingNotesSync(clean)
        if (matches.isEmpty()) {
            return CommandReply("Je n’ai rien noté là-dessus.")
        }
        return formatSearchResults(matches)
    }

    private fun formatSearchResults(matches: List<MemoNoteEntity>): CommandReply {
        val top = matches.take(3)
        val lines = top.joinToString("\n") { note ->
            val date = FrenchDateParser.formatDayMonth(note.createdAt)
            val snippet = note.content.replace("\n", " ").take(90)
            "• [${date}] ${note.title} : $snippet"
        }
        val more = if (matches.size > 3) "\n… et ${matches.size - 3} autre(s) fiche(s)." else ""
        val first = top.first()
        return CommandReply(
            text = "J’ai trouvé ${matches.size} fiche${if (matches.size > 1) "s" else ""} :\n$lines$more",
            linkedNoteId = first.id,
            isPrivate = top.any { it.isPrivate },
        )
    }

    private fun isYes(norm: String): Boolean =
        norm in setOf("oui", "ouais", "ok", "okay", "daccord", "d'accord", "confirme", "je confirme", "valide", "vas y", "vas-y", "cest bon", "c'est bon")

    private fun isNo(norm: String): Boolean =
        norm in setOf("non", "nope", "annule", "annuler", "laisse tomber", "pas maintenant", "stop", "abandonne")

    private fun isContinuationIntent(norm: String): Boolean {
        val clean = norm.trim(' ', '?', '.', '!', ':', ';')
        return clean in setOf("continue", "poursuis", "developpe", "dis-m'en plus", "dis men plus", "dis m'en plus", "et apres", "et ensuite", "continue ce que tu disais") ||
            clean.startsWith("continue sur") || clean.startsWith("poursuis sur")
    }

    private fun extractAppToLaunch(original: String, norm: String): String? {
        val prefixes = listOf(
            "ouvre l'application ", "ouvre l application ", "ouvre l'appli ", "ouvre l appli ", "ouvre l'app ", "ouvre l app ", "ouvre ",
            "lance l'application ", "lance l application ", "lance l'appli ", "lance l appli ", "lance l'app ", "lance l app ", "lance ",
            "demarre l'application ", "demarre l application ", "demarre l'appli ", "demarre ",
        )
        for (p in prefixes) {
            if (norm.startsWith(p)) {
                var candidate = original.drop(p.length).trim(' ', ':', '.', '!')
                for (art in listOf("l'application ", "l'appli ", "l'app ", "l application ", "l appli ", "l app ", "l'", "l’", "la ", "le ", "les ")) {
                    if (candidate.startsWith(art, ignoreCase = true)) {
                        candidate = candidate.drop(art.length).trim()
                        break
                    }
                }
                if (candidate.isNotEmpty() && !norm.contains("web") && !norm.contains("internet") && !norm.contains("google")) {
                    return candidate
                }
            }
        }
        return null
    }

    private fun extractWebSearch(original: String, norm: String): String? {
        val prefixes = listOf(
            "cherche sur le web ", "cherche sur internet ", "cherche sur google ",
            "recherche sur le web ", "recherche sur internet ", "recherche sur google ",
            "trouve sur le web ", "trouve sur internet ", "trouve sur google ",
        )
        for (p in prefixes) {
            if (norm.startsWith(p)) {
                val q = original.drop(p.length).trim(' ', ':', '.', '!')
                if (q.isNotEmpty()) return q
            }
        }
        val suffixMatch = Regex("""^cherche\s+(.+)\s+sur\s+(le\s+web|internet|google)$""").find(norm)
        if (suffixMatch != null) {
            return suffixMatch.groupValues[1].trim()
        }
        return null
    }

    private fun isTimeQuery(norm: String): Boolean {
        val clean = norm.trim(' ', '?', '.', '!', ':', ';')
        return clean in setOf(
            "quelle heure est-il", "quelle heure est il", "il est quelle heure",
            "donne-moi l'heure", "donne moi l'heure", "donne moi l heure",
            "l'heure", "l heure", "heure actuelle", "heure",
        ) || clean.startsWith("quelle heure") || clean.startsWith("il est quelle heure")
    }

    private fun isDateQuery(norm: String): Boolean {
        val clean = norm.trim(' ', '?', '.', '!', ':', ';')
        return clean in setOf(
            "on est quel jour", "quel jour on est", "quelle est la date",
            "quelle est la date d'aujourd'hui", "quelle est la date d aujourd hui",
            "la date d'aujourd'hui", "date d'aujourd'hui", "date du jour", "la date",
        ) || clean.startsWith("quel jour") || clean.startsWith("on est quel jour") || clean.startsWith("quelle est la date")
    }

    private fun isGreeting(norm: String): Boolean {
        val clean = norm.trim(' ', '?', '.', '!', ':', ';')
        return clean in setOf("bonjour", "salut", "coucou", "bonsoir", "hello", "hey")
    }

    private fun isIdentityQuery(norm: String): Boolean {
        val clean = norm.trim(' ', '?', '.', '!', ':', ';')
        return clean in setOf("qui es-tu", "qui es tu", "comment tu t'appelles", "comment tu t appelles", "quel est ton nom", "c'est quoi ton nom")
    }

    private fun matchesDeleteLast(norm: String): Boolean =
        Regex("""\b(efface|supprime|enleve)\s+la\s+derniere\s+(fiche|note)\b""").containsMatchIn(norm)

    private fun extractReminderBody(original: String, norm: String): String? {
        val prefixes = listOf(
            "rappelle-moi ", "rappelle moi ", "rappel-moi ", "rappel moi ",
            "mets un rappel ", "ajoute un rappel ", "cree un rappel ", "rappel : ", "rappel: ", "rappel "
        )
        for (p in prefixes) {
            if (norm.startsWith(p)) {
                return original.drop(p.length).trim(' ', ':', ',', '-')
            }
        }
        return null
    }

    private fun extractNoteBody(original: String, norm: String): String? {
        val prefixes = listOf(
            "note ca : ", "note ca: ", "note ca ",
            "note-moi ", "note : ", "note: ", "note ",
            "retiens que ", "retiens ca ", "retiens ",
            "enregistre ", "ecris "
        )
        for (p in prefixes) {
            if (norm.startsWith(p)) {
                return original.drop(p.length).trim(' ', ':', ',', '-')
            }
        }
        return null
    }

    private fun extractSearchQuery(original: String, norm: String): String? {
        val prefixes = listOf(
            "cherche ", "recherche ", "retrouve ",
            "qu'est-ce que j'ai note sur ", "qu est ce que j ai note sur ",
            "qu'est-ce que j'ai sur ", "tu as note quoi sur ", "montre-moi "
        )
        for (p in prefixes) {
            if (norm.startsWith(p)) {
                return original.drop(p.length).trim()
            }
        }
        return null
    }

    private fun buildShortTitle(body: String): String {
        val singleLine = body.replace("\n", " ").trim()
        val firstSentence = singleLine.split(Regex("[.!?]")).firstOrNull()?.trim().orEmpty()
        val candidate = if (firstSentence.isNotEmpty()) firstSentence else singleLine
        val truncated = if (candidate.length <= 44) candidate else candidate.take(41).substringBeforeLast(" ").ifBlank { candidate.take(41) } + "…"
        return truncated.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.FRANCE) else it.toString() }
    }

    private fun guessCategory(text: String): String {
        val n = FrenchDateParser.normalize(text)
        return when {
            Regex("""\b(acheter|achete|courses?|lait|pain|fromage|supermarche|pharmacie|commander)\b""").containsMatchIn(n) -> "Achats"
            Regex("""\b(rdv|rendez-vous|rendez vous|docteur|medecin|dentiste|reunion|entretien|vol|train)\b""").containsMatchIn(n) -> "Rendez-vous"
            Regex("""\b(appeler|appelle|numero|tel|telephone|anniversaire|mail|email|contact|voir\s+\w+)\b""").containsMatchIn(n) -> "Personnes"
            Regex("""\b(faire|finir|envoyer|payer|reparer|nettoyer|ranger|verifier|preparer|tache)\b""").containsMatchIn(n) -> "Tâches"
            Regex("""\b(idee|projet|concept|essayer|inventer|ecrire|livre|film|recette)\b""").containsMatchIn(n) -> "Idées"
            else -> "Divers"
        }
    }
}
