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

    suspend fun handleInput(
        rawInput: String,
        pending: PendingAction?,
        assistantName: String = "Mémo",
        language: String = "fr",
    ): CommandReply {
        val input = rawInput.trim()
        val isAr = language.lowercase().startsWith("ar") || containsArabic(input)
        val replyInAr = language.lowercase().startsWith("ar")
        if (input.isEmpty()) {
            return CommandReply(
                if (replyInAr) "لم أسمع شيئاً. يمكنك التكرار أو كتابة ملاحظتك."
                else "Je n’ai rien entendu. Tu peux répéter ou écrire ton mémo."
            )
        }

        val norm = FrenchDateParser.normalize(input)
        val arNorm = normalizeArabic(norm)

        // 1. Handle confirmation replies if there is a pending action
        if (pending != null) {
            if (isYes(norm) || isYesAr(arNorm)) {
                return executePending(pending, replyInAr)
            }
            if (isNo(norm) || isNoAr(arNorm)) {
                return CommandReply(
                    text = if (replyInAr) "حسناً، ألغيت العملية." else "D’accord, j’annule.",
                    clearPending = true,
                )
            }
        }

        // 2. Immediate conversational continuation: "continue", "أكمل", "تابع", etc.
        if (isContinuationIntent(norm) || isContinuationIntentAr(arNorm)) {
            return CommandReply(
                text = "",
                isContinuation = true,
                handledByRule = false,
            )
        }

        // 3. Fast device actions: Open apps (French & Arabic)
        (extractAppToLaunch(input, norm) ?: extractAppToLaunchAr(input, arNorm))?.let { appName ->
            return CommandReply(
                text = if (replyInAr) "أفتح $appName." else "J’ouvre $appName.",
                appToLaunch = appName,
                handledByRule = true,
            )
        }

        // 4. Fast device actions: Web search (French & Arabic)
        (extractWebSearch(input, norm) ?: extractWebSearchAr(input, arNorm))?.let { searchQuery ->
            return CommandReply(
                text = if (replyInAr) "جاري البحث عن « $searchQuery »." else "Je lance la recherche pour « $searchQuery ».",
                webSearchQuery = searchQuery,
                handledByRule = true,
            )
        }

        // 5. Ultra-fast instant answers: Current time & date (< 1 ms latency!)
        if (isTimeQuery(norm) || isTimeQueryAr(arNorm)) {
            val useAr = replyInAr || isTimeQueryAr(arNorm)
            val cal = java.util.Calendar.getInstance(if (useAr) Locale.forLanguageTag("ar") else Locale.FRANCE)
            val hour = cal.get(java.util.Calendar.HOUR_OF_DAY)
            val minute = cal.get(java.util.Calendar.MINUTE)
            val timeStr = if (useAr) {
                "%02d:%02d".format(Locale.US, hour, minute)
            } else if (minute == 0) {
                "${hour}h pile"
            } else {
                "${hour}h%02d".format(Locale.US, minute)
            }
            return CommandReply(if (useAr) "الساعة الآن $timeStr." else "Il est $timeStr.")
        }

        if (isDateQuery(norm) || isDateQueryAr(arNorm)) {
            val useAr = replyInAr || isDateQueryAr(arNorm)
            val locale = if (useAr) Locale.forLanguageTag("ar") else Locale.FRANCE
            val sdf = java.text.SimpleDateFormat("EEEE d MMMM yyyy", locale)
            val formatted = sdf.format(java.util.Date())
            val capitalized = formatted.replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
            return CommandReply(if (useAr) "اليوم هو $capitalized." else "Nous sommes le $capitalized.")
        }

        // 6. Instant greeting & identity
        if (isGreeting(norm) || isGreetingAr(arNorm)) {
            val useAr = replyInAr || isGreetingAr(arNorm)
            return CommandReply(
                if (useAr) "مرحباً! أنا $assistantName. ماذا تريد أن أسجل أو أبحث أو أفتح؟"
                else "Bonjour ! Je suis $assistantName. Que veux-tu noter, chercher ou ouvrir ?"
            )
        }

        if (isIdentityQuery(norm) || isIdentityQueryAr(arNorm)) {
            val useAr = replyInAr || isIdentityQueryAr(arNorm)
            return CommandReply(
                if (useAr) "أنا $assistantName، رفيقك الصوتي الذكي ومفكرتك الشخصية."
                else "Je suis $assistantName, ton compagnon vocal autonome et post-it intelligent."
            )
        }

        // 7. Delete last note (NEVER deletes without confirmation!)
        if (matchesDeleteLast(norm) || matchesDeleteLastAr(arNorm)) {
            val useAr = replyInAr || matchesDeleteLastAr(arNorm)
            val last = repository.getLastActiveNote()
                ?: return CommandReply(
                    if (useAr) "لا يوجد لدي شيء مسجل بهذا الخصوص. لا توجد ملاحظة لحذفها."
                    else "Je n’ai rien noté là-dessus. Aucune fiche à effacer."
                )
            val dateStr = FrenchDateParser.formatDayMonth(last.createdAt)
            return CommandReply(
                text = if (useAr) {
                    "هل تريد حقاً نقل آخر ملاحظة « ${last.title} » بتاريخ $dateStr إلى سلة المهملات؟ أجب بنعم أو لا."
                } else {
                    "Tu veux vraiment mettre à la corbeille ta dernière fiche « ${last.title} » du $dateStr ? Réponds oui ou non."
                },
                linkedNoteId = last.id,
                isPrivate = last.isPrivate,
                pendingAction = PendingAction.ConfirmDelete(
                    noteId = last.id,
                    noteTitle = last.title,
                    createdAt = last.createdAt,
                ),
            )
        }

        // 8. Reminder creation (ALWAYS repeats understood date before saving!)
        extractReminderBody(input, norm)?.let { body ->
            val parsed = FrenchDateParser.parse(body)
                ?: return CommandReply(
                    if (replyInAr) "لم أفهم تاريخ التذكير. جرب مثلاً: « rappelle-moi demain à 10h »."
                    else "Je n’ai pas compris la date du rappel. Essaie par exemple : « rappelle-moi demain à 10h d’appeler le dentiste »."
                )
            val cleanContent = parsed.cleanedText.ifBlank { if (replyInAr) "تذكير" else "Rappel" }
            val title = buildShortTitle(cleanContent)
            val category = guessCategory(cleanContent)
            return CommandReply(
                text = if (replyInAr) {
                    "فهمت: « $title » بتاريخ ${parsed.formattedFr}. هل تؤكد إنشاء هذا التذكير؟"
                } else {
                    "J’ai compris : « $title » pour ${parsed.formattedFr}. Tu confirmes que je crée ce rappel ?"
                },
                pendingAction = PendingAction.ConfirmReminder(
                    title = title,
                    content = cleanContent,
                    category = category,
                    reminderAt = parsed.epochMillis,
                    formattedDateFr = parsed.formattedFr,
                ),
            )
        }

        // 9. Save explicit note (French & Arabic)
        (extractNoteBody(input, norm) ?: extractNoteBodyAr(input, arNorm))?.let { body ->
            val useAr = replyInAr || isAr
            if (body.isBlank()) {
                return CommandReply(
                    if (useAr) "ماذا تريد أن أسجل؟ قل مثلاً: « سجل شراء الخبز »."
                    else "Que veux-tu que je note ? Dis par exemple : « note ça : acheter du pain »."
                )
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
                text = if (useAr) "تم التسجيل في $category: « $title »." else "C’est noté dans $category : « $title ».",
                linkedNoteId = id,
            )
        }

        // 10. List upcoming reminders
        if (norm.contains("mes rappels") || norm.contains("liste les rappels") || norm == "rappels" ||
            arNorm.contains("تذكيراتي") || arNorm == "التذكيرات" || arNorm == "تذكيرات"
        ) {
            val useAr = replyInAr || arNorm.contains("تذكير")
            val reminders = repository.getFutureRemindersSync()
            if (reminders.isEmpty()) {
                return CommandReply(
                    if (useAr) "ليس لديك أي تذكيرات قادمة حالياً."
                    else "Tu n’as aucun rappel à venir pour le moment."
                )
            }
            val summary = reminders.take(5).joinToString("\n") { note ->
                "• ${note.title} — ${FrenchDateParser.formatFrenchDateTime(note.reminderAt ?: note.updatedAt)}"
            }
            return CommandReply(if (useAr) "إليك تذكيراتك القادمة:\n$summary" else "Voici tes prochains rappels :\n$summary")
        }

        // 11. Search notes explicitly
        (extractSearchQuery(input, norm) ?: extractSearchQueryAr(input, arNorm))?.let { query ->
            return answerSearch(query, replyInAr || isAr)
        }

        // 12. Quick recap / latest notes
        if (norm.contains("dernieres fiches") || norm.contains("mes fiches") || norm == "resume" || norm == "recap" ||
            arNorm.contains("ملاحظاتي") || arNorm.contains("اخر ملاحظات") || arNorm == "ملخص"
        ) {
            val useAr = replyInAr || arNorm.contains("ملاحظ") || arNorm == "ملخص"
            val all = repository.getAllNotesSync().filter { !it.isDeleted }.sortedByDescending { it.updatedAt }
            if (all.isEmpty()) {
                return CommandReply(if (useAr) "لم أسجل أي شيء حتى الآن." else "Je n’ai rien noté pour l’instant.")
            }
            val lines = all.take(4).joinToString("\n") { note ->
                "• ${note.title} (${note.category}, ${FrenchDateParser.formatDayMonth(note.createdAt)})"
            }
            return CommandReply(
                if (useAr) "لديك ${all.size} ملاحظة. إليك الأحدث:\n$lines"
                else "Tu as ${all.size} fiche${if (all.size > 1) "s" else ""}. Voici les plus récentes :\n$lines"
            )
        }

        // 13. Honest fallback: try memory search first; if nothing matches, flag as unhandled so local LLM can answer!
        val found = repository.findMatchingNotesSync(input)
        if (found.isNotEmpty()) {
            return formatSearchResults(found, replyInAr || isAr).copy(handledByRule = false)
        }

        return CommandReply(
            text = if (replyInAr) {
                "لم أسجل شيئاً عن هذا الموضوع. بدون نموذج ذكاء اصطناعي محلي، أستخدم الأوامر البسيطة: « سجل… »، « ابحث عن… »، « افتح… »، « كم الساعة » و « ملاحظاتي ». يمكنك تحميل نموذج من الإعدادات."
            } else {
                "Je n’ai rien noté là-dessus. Sans modèle local chargé, j’utilise les commandes simples : « note ça… », « cherche… », « rappelle-moi demain à 10h… », « mes rappels » et « efface la dernière fiche ». Tu peux charger un modèle IA dans Réglages."
            },
            handledByRule = false,
        )
    }

    suspend fun executePending(pending: PendingAction, isAr: Boolean = false): CommandReply {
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
                    text = if (isAr) {
                        "تم الحفظ. سأذكّرك بـ « ${pending.title} » في ${pending.formattedDateFr}."
                    } else {
                        "C’est enregistré. Je te rappellerai « ${pending.title} » ${pending.formattedDateFr}."
                    },
                    linkedNoteId = id,
                    clearPending = true,
                )
            }
            is PendingAction.ConfirmDelete -> {
                repository.moveToTrash(pending.noteId)
                CommandReply(
                    text = if (isAr) {
                        "تم، نقلت « ${pending.noteTitle} » إلى سلة المهملات."
                    } else {
                        "C’est fait, j’ai déplacé « ${pending.noteTitle} » dans la corbeille."
                    },
                    linkedNoteId = pending.noteId,
                    clearPending = true,
                )
            }
        }
    }

    private suspend fun answerSearch(query: String, isAr: Boolean): CommandReply {
        val clean = query.trim(' ', '?', '؟', '.', '!', ':')
        if (clean.isEmpty()) {
            return CommandReply(if (isAr) "عمّ تريد أن أبحث؟" else "Que veux-tu que je cherche ?")
        }
        val matches = repository.findMatchingNotesSync(clean)
        if (matches.isEmpty()) {
            return CommandReply(if (isAr) "لم أسجل شيئاً عن هذا الموضوع." else "Je n’ai rien noté là-dessus.")
        }
        return formatSearchResults(matches, isAr)
    }

    private fun formatSearchResults(matches: List<MemoNoteEntity>, isAr: Boolean): CommandReply {
        val top = matches.take(3)
        val lines = top.joinToString("\n") { note ->
            val date = FrenchDateParser.formatDayMonth(note.createdAt)
            val snippet = note.content.replace("\n", " ").take(90)
            "• [${date}] ${note.title} : $snippet"
        }
        val more = if (matches.size > 3) {
            if (isAr) "\n… و ${matches.size - 3} ملاحظة أخرى." else "\n… et ${matches.size - 3} autre(s) fiche(s)."
        } else ""
        val first = top.first()
        return CommandReply(
            text = if (isAr) {
                "وجدت ${matches.size} ملاحظة:\n$lines$more"
            } else {
                "J’ai trouvé ${matches.size} fiche${if (matches.size > 1) "s" else ""} :\n$lines$more"
            },
            linkedNoteId = first.id,
            isPrivate = top.any { it.isPrivate },
        )
    }

    private fun containsArabic(text: String): Boolean =
        text.any { it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' }

    private fun normalizeArabic(text: String): String =
        text.replace('ة', 'ه').replace('ى', 'ي').replace('ئ', 'ي').replace('ؤ', 'و')

    private fun isYes(norm: String): Boolean =
        norm in setOf("oui", "ouais", "ok", "okay", "daccord", "d'accord", "confirme", "je confirme", "valide", "vas y", "vas-y", "cest bon", "c'est bon")

    private fun isYesAr(arNorm: String): Boolean {
        val clean = arNorm.trim(' ', '?', '؟', '.', '!', ':', ';')
        return clean in setOf("نعم", "اجل", "ايوه", "ايوة", "موافق", "حسنا", "تمام", "اكيد", "اوكي", "اوك")
    }

    private fun isNo(norm: String): Boolean =
        norm in setOf("non", "nope", "annule", "annuler", "laisse tomber", "pas maintenant", "stop", "abandonne")

    private fun isNoAr(arNorm: String): Boolean {
        val clean = arNorm.trim(' ', '?', '؟', '.', '!', ':', ';')
        return clean in setOf("لا", "كلا", "الغاء", "الغي", "توقف", "مش الان", "ليس الان")
    }

    private fun isContinuationIntent(norm: String): Boolean {
        val clean = norm.trim(' ', '?', '.', '!', ':', ';')
        return clean in setOf("continue", "poursuis", "developpe", "dis-m'en plus", "dis men plus", "dis m'en plus", "et apres", "et ensuite", "continue ce que tu disais") ||
            clean.startsWith("continue sur") || clean.startsWith("poursuis sur")
    }

    private fun isContinuationIntentAr(arNorm: String): Boolean {
        val clean = arNorm.trim(' ', '?', '؟', '.', '!', ':', ';')
        return clean in setOf("اكمل", "تابع", "استمر", "واصل", "زدني", "وبعدين", "ثم ماذا", "اكمل كلامك")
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

    private fun extractAppToLaunchAr(original: String, arNorm: String): String? {
        val prefixes = listOf(
            "افتح تطبيق ", "افتح لي تطبيق ", "افتح لي ", "افتح ",
            "شغل تطبيق ", "شغل لي ", "شغل ",
        )
        for (p in prefixes) {
            if (arNorm.startsWith(p)) {
                val candidate = original.drop(p.length).trim(' ', ':', '.', '!', '؟')
                if (candidate.isNotEmpty() && !arNorm.contains("ويب") && !arNorm.contains("انترنت") && !arNorm.contains("جوجل")) {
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

    private fun extractWebSearchAr(original: String, arNorm: String): String? {
        val prefixes = listOf(
            "ابحث في الانترنت عن ", "ابحث في الويب عن ", "ابحث في جوجل عن ",
            "ابحث علي الانترنت عن ", "ابحث علي الويب عن ", "ابحث علي جوجل عن ",
            "دور علي جوجل علي ", "دور في جوجل علي ",
        )
        for (p in prefixes) {
            if (arNorm.startsWith(p)) {
                val q = original.drop(p.length).trim(' ', ':', '.', '!', '؟')
                if (q.isNotEmpty()) return q
            }
        }
        val suffixMatch = Regex("""^ابحث\s+عن\s+(.+)\s+(?:في|علي)\s+(?:الانترنت|الويب|جوجل|غوغل)$""").find(arNorm)
        if (suffixMatch != null) {
            return suffixMatch.groupValues[1].trim(' ', '؟', '.', '!')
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

    private fun isTimeQueryAr(arNorm: String): Boolean {
        val clean = arNorm.trim(' ', '?', '؟', '.', '!', ':', ';')
        return clean in setOf("كم الساعه", "كم الساعه الان", "ما الوقت", "الساعه كم", "الوقت", "الساعه") ||
            clean.startsWith("كم الساعه")
    }

    private fun isDateQuery(norm: String): Boolean {
        val clean = norm.trim(' ', '?', '.', '!', ':', ';')
        return clean in setOf(
            "on est quel jour", "quel jour on est", "quelle est la date",
            "quelle est la date d'aujourd'hui", "quelle est la date d aujourd hui",
            "la date d'aujourd'hui", "date d'aujourd'hui", "date du jour", "la date",
        ) || clean.startsWith("quel jour") || clean.startsWith("on est quel jour") || clean.startsWith("quelle est la date")
    }

    private fun isDateQueryAr(arNorm: String): Boolean {
        val clean = arNorm.trim(' ', '?', '؟', '.', '!', ':', ';')
        return clean in setOf("ما هو اليوم", "ما اليوم", "ما التاريخ", "ما تاريخ اليوم", "تاريخ اليوم", "التاريخ") ||
            clean.startsWith("ما تاريخ") || clean.startsWith("ما هو تاريخ")
    }

    private fun isGreeting(norm: String): Boolean {
        val clean = norm.trim(' ', '?', '.', '!', ':', ';')
        return clean in setOf("bonjour", "salut", "coucou", "bonsoir", "hello", "hey")
    }

    private fun isGreetingAr(arNorm: String): Boolean {
        val clean = arNorm.trim(' ', '?', '؟', '.', '!', ':', ';')
        return clean in setOf("مرحبا", "اهلا", "سلام", "السلام عليكم", "صباح الخير", "مساء الخير", "هلا", "اهلين")
    }

    private fun isIdentityQuery(norm: String): Boolean {
        val clean = norm.trim(' ', '?', '.', '!', ':', ';')
        return clean in setOf("qui es-tu", "qui es tu", "comment tu t'appelles", "comment tu t appelles", "quel est ton nom", "c'est quoi ton nom")
    }

    private fun isIdentityQueryAr(arNorm: String): Boolean {
        val clean = arNorm.trim(' ', '?', '؟', '.', '!', ':', ';')
        return clean in setOf("من انت", "ما اسمك", "ما هو اسمك", "شو اسمك", "وش اسمك", "عرفني بنفسك")
    }

    private fun matchesDeleteLast(norm: String): Boolean =
        Regex("""\b(efface|supprime|enleve)\s+la\s+derniere\s+(fiche|note)\b""").containsMatchIn(norm)

    private fun matchesDeleteLastAr(arNorm: String): Boolean =
        Regex("""(احذف|امسح|ازل)\s+(اخر|الاخيره)\s+(ملاحظه|مذكره|بطاقه)""").containsMatchIn(arNorm) ||
            arNorm.contains("احذف اخر ملاحظه") || arNorm.contains("امسح اخر ملاحظه")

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

    private fun extractNoteBodyAr(original: String, arNorm: String): String? {
        val prefixes = listOf(
            "سجل هذا : ", "سجل هذا: ", "سجل هذا ", "سجل ",
            "دون ", "اكتب ملاحظه ", "اكتب ", "تذكر ان ", "تذكر ", "احفظ ",
        )
        for (p in prefixes) {
            if (arNorm.startsWith(p)) {
                return original.drop(p.length).trim(' ', ':', ',', '-', '،')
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

    private fun extractSearchQueryAr(original: String, arNorm: String): String? {
        val prefixes = listOf(
            "ابحث عن ", "ابحث ", "جد لي ", "اعثر علي ", "ماذا سجلت عن ", "ارني ",
        )
        for (p in prefixes) {
            if (arNorm.startsWith(p)) {
                return original.drop(p.length).trim(' ', '؟', '.', '!')
            }
        }
        return null
    }

    private fun buildShortTitle(body: String): String {
        val singleLine = body.replace("\n", " ").trim()
        val firstSentence = singleLine.split(Regex("[.!?؟]")).firstOrNull()?.trim().orEmpty()
        val candidate = if (firstSentence.isNotEmpty()) firstSentence else singleLine
        val truncated = if (candidate.length <= 44) candidate else candidate.take(41).substringBeforeLast(" ").ifBlank { candidate.take(41) } + "…"
        return truncated.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.FRANCE) else it.toString() }
    }

    private fun guessCategory(text: String): String {
        val n = FrenchDateParser.normalize(text)
        return when {
            Regex("""\b(acheter|achete|courses?|lait|pain|fromage|supermarche|pharmacie|commander)\b""").containsMatchIn(n) ||
                Regex("""(شراء|اشتري|خبز|حليب|تسوق|بقاله|صيدليه)""").containsMatchIn(normalizeArabic(n)) -> "Achats"
            Regex("""\b(rdv|rendez-vous|rendez vous|docteur|medecin|dentiste|reunion|entretien|vol|train)\b""").containsMatchIn(n) ||
                Regex("""(موعد|طبيب|اجتماع|مقابله|رحله)""").containsMatchIn(normalizeArabic(n)) -> "Rendez-vous"
            Regex("""\b(appeler|appelle|numero|tel|telephone|anniversaire|mail|email|contact|voir\s+\w+)\b""").containsMatchIn(n) ||
                Regex("""(اتصل|اتصال|رقم|هاتف|عيد ميلاد)""").containsMatchIn(normalizeArabic(n)) -> "Personnes"
            Regex("""\b(faire|finir|envoyer|payer|reparer|nettoyer|ranger|verifier|preparer|tache)\b""").containsMatchIn(n) ||
                Regex("""(مهمه|انجاز|ارسال|دفع|تصليح|تنظيف|تحضير)""").containsMatchIn(normalizeArabic(n)) -> "Tâches"
            Regex("""\b(idee|projet|concept|essayer|inventer|ecrire|livre|film|recette)\b""").containsMatchIn(n) ||
                Regex("""(فكره|مشروع|كتاب|فيلم|وصفه)""").containsMatchIn(normalizeArabic(n)) -> "Idées"
            else -> "Divers"
        }
    }
}
