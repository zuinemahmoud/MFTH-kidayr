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
        val recurrenceRule: String = "NONE",
    ) : PendingAction()

    data class ConfirmDelete(
        val noteId: Long,
        val noteTitle: String,
        val createdAt: Long,
    ) : PendingAction()

    data class NameDictation(
        val content: String,
        val suggestedTitle: String,
        val category: String,
    ) : PendingAction()

    data class ConfirmCall(
        val target: String,
        val display: String,
    ) : PendingAction()

    data class ConfirmSms(
        val target: String,
        val body: String?,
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
    val websiteToOpen: String? = null,
    val musicQuery: String? = null,
    val openMusicOnly: Boolean = false,
    val copyText: String? = null,
    val copyLastReply: Boolean = false,
    val readClipboard: Boolean = false,
    val saveClipboardAsNote: Boolean = false,
    val scanDownloads: Boolean = false,
    val downloadsFilterQuery: String? = null,
    val openDownloadFileQuery: String? = null,
    val isContinuation: Boolean = false,
    val newAssistantName: String? = null,
    val timerSeconds: Int? = null,
    val timerLabel: String? = null,
    val alarmHour: Int? = null,
    val alarmMinute: Int? = null,
    val alarmLabel: String? = null,
    val dialTarget: String? = null,
    val smsTarget: String? = null,
    val smsBody: String? = null,
    val shareText: String? = null,
    val checklistItemsToAdd: List<String>? = null,
    val stopTalking: Boolean = false,
    val repeatLastReply: Boolean = false,
    val undoLastAction: Boolean = false,
    val correctLastText: String? = null,
    val speechRateDelta: Float? = null,
    val resetSpeechRate: Boolean = false,
    val muteProactive: Boolean = false,
    val flashlightOn: Boolean? = null,
    val volumeCommand: DeviceActionHelper.VolumeCommand? = null,
    val directionsQuery: String? = null,
    val calendarEventTitle: String? = null,
    val calendarEventTimeMs: Long? = null,
)

class CommandEngine(private val repository: MemoRepository) {

    suspend fun handleInput(
        rawInput: String,
        pending: PendingAction?,
        assistantName: String = "Mémo",
        language: String = "fr",
        userName: String? = null,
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

        // 1. Handle confirmation & naming replies if there is a pending action
        if (pending != null) {
            if (pending is PendingAction.NameDictation) {
                val useAr = replyInAr || isAr
                return when (val decision = SmartDictationHelper.interpretTitleReply(input, pending.suggestedTitle, pending.category)) {
                    DictationTitleDecision.Cancel -> CommandReply(
                        text = if (useAr) "حسناً، تم إلغاء حفظ الإملاء." else "D’accord, j’annule l’enregistrement de la dictée.",
                        clearPending = true,
                    )
                    is DictationTitleDecision.Save -> {
                        val colorKey = DefaultCategories.colorKeyFor(decision.category)
                        val savedId = repository.saveNote(
                            MemoNoteEntity(
                                title = decision.title,
                                content = pending.content,
                                category = decision.category,
                                colorKey = colorKey,
                            )
                        )
                        CommandReply(
                            text = if (useAr) {
                                "تم حفظ الإملاء بعنوان « ${decision.title} » في ${decision.category}."
                            } else {
                                "Dictée enregistrée sous « ${decision.title} » dans ${decision.category}."
                            },
                            linkedNoteId = savedId,
                            clearPending = true,
                        )
                    }
                }
            }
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

        // 2. Immediate conversational controls: stop / repeat / continue (zero-LLM instant path!)
        if (isStopCommand(norm, arNorm)) {
            return CommandReply(
                text = "",
                stopTalking = true,
                handledByRule = true,
            )
        }
        if (isRepeatCommand(norm, arNorm)) {
            return CommandReply(
                text = "",
                repeatLastReply = true,
                handledByRule = true,
            )
        }
        if (isUndoCommand(norm, arNorm)) {
            return CommandReply(
                text = "",
                undoLastAction = true,
                handledByRule = true,
            )
        }
        extractCorrectionCommand(input, norm, arNorm)?.let { corrected ->
            return CommandReply(
                text = "",
                correctLastText = corrected,
                handledByRule = true,
            )
        }
        detectSpeechRateControl(norm, arNorm)?.let { (delta, reset) ->
            return CommandReply(
                text = "",
                speechRateDelta = delta,
                resetSpeechRate = reset,
                handledByRule = true,
            )
        }
        if (isMuteProactiveCommand(norm, arNorm)) {
            return CommandReply(
                text = "",
                muteProactive = true,
                handledByRule = true,
            )
        }
        if (isContinuationIntent(norm) || isContinuationIntentAr(arNorm)) {
            return CommandReply(
                text = "",
                isContinuation = true,
                handledByRule = false,
            )
        }

        // 2b. Live voice/text rename of the companion (French & Arabic)
        (FriendCompanionHelper.extractRenameTarget(input, norm)
            ?: FriendCompanionHelper.extractRenameTargetAr(input, arNorm))?.let { newName ->
            val useAr = replyInAr || isAr
            return CommandReply(
                text = if (useAr) {
                    "رائع! من الآن فصاعداً اسمي $newName. يسعدني أن أكون صديقك!"
                } else {
                    "Super ! À partir de maintenant, je m’appelle $newName. Ravi d’être ton compagnon !"
                },
                newAssistantName = newName,
                handledByRule = true,
            )
        }

        // 2c. Friend companion activities (before app-launch so "lance un dé" / "lance une pièce" don't hit "lance ")
        if (norm.contains("blague") || norm.contains("fais-moi rire") || norm.contains("fais moi rire") ||
            arNorm.contains("نكته") || arNorm.contains("اضحكني")
        ) {
            return CommandReply(text = FriendCompanionHelper.randomJoke(replyInAr || isAr))
        }
        if (norm.contains("motive-moi") || norm.contains("motive moi") || norm.contains("motivation") ||
            norm.contains("encourage-moi") || norm.contains("encourage moi") || norm.contains("citation") ||
            arNorm.contains("حفزني") || arNorm.contains("شجعني") || arNorm.contains("اقتباس") || arNorm.contains("تحفيز")
        ) {
            return CommandReply(text = FriendCompanionHelper.randomMotivation(userName, replyInAr || isAr))
        }
        if (norm.contains("respir") || norm.contains("calme-moi") || norm.contains("calme moi") ||
            arNorm.contains("تنفس") || arNorm.contains("هديني") || arNorm.contains("هدئني")
        ) {
            return CommandReply(text = FriendCompanionHelper.breathingExercise(replyInAr || isAr))
        }
        if (norm.contains("pile ou face") || norm.contains("lance une piece") || norm.contains("lance la piece") ||
            arNorm.contains("عمله") || arNorm.contains("وجه ام ظهر")
        ) {
            return CommandReply(text = FriendCompanionHelper.coinFlip(replyInAr || isAr))
        }
        if (norm.contains("lance un de") || norm.contains("lancer un de") || norm.contains("jette un de") ||
            arNorm.contains("نرد") || arNorm.contains("ارمي النرد")
        ) {
            return CommandReply(text = FriendCompanionHelper.diceRoll(replyInAr || isAr))
        }
        if (norm.contains("question du jour") || norm.contains("pose-moi une question") || norm.contains("pose moi une question") ||
            arNorm.contains("سوال اليوم") || arNorm.contains("اسالني")
        ) {
            return CommandReply(text = FriendCompanionHelper.randomQuestion(replyInAr || isAr))
        }

        // 2d. Voice timers & alarms (French & Arabic)
        extractTimerCommand(norm, arNorm)?.let { (seconds, label) ->
            val useAr = replyInAr || isAr
            val formatted = DeviceActionHelper.formatDuration(seconds, useAr)
            return CommandReply(
                text = if (useAr) "جاري ضبط مؤقت لمدة $formatted." else "Je lance un minuteur de $formatted.",
                timerSeconds = seconds,
                timerLabel = label,
                handledByRule = true,
            )
        }
        extractAlarmCommand(norm, arNorm)?.let { (hour, minute, label) ->
            val useAr = replyInAr || isAr
            val hhmm = "%02d:%02d".format(Locale.US, hour, minute)
            return CommandReply(
                text = if (useAr) "جاري ضبط منبه الساعة $hhmm." else "Je règle une alarme pour $hhmm.",
                alarmHour = hour,
                alarmMinute = minute,
                alarmLabel = label,
                handledByRule = true,
            )
        }

        // 2e. Call / SMS / Share shortcuts (Play-policy compliant intents only)
        extractShareCommand(input, norm, arNorm)?.let { shareBody ->
            val useAr = replyInAr || isAr
            return CommandReply(
                text = if (useAr) "أفتح نافذة المشاركة." else "J’ouvre le partage pour ce texte.",
                shareText = shareBody,
                handledByRule = true,
            )
        }
        extractSmsCommand(input, norm, arNorm)?.let { (target, body) ->
            val useAr = replyInAr || isAr
            val preview = target.ifBlank { if (useAr) "الرسائل" else "un contact" }
            return CommandReply(
                text = if (useAr) {
                    "تأكيد فتح مسودة رسالة إلى $preview؟ (نعم / لا)"
                } else {
                    "Confirmer l’ouverture du brouillon SMS vers $preview ? (oui / non)"
                },
                pendingAction = PendingAction.ConfirmSms(target = target, body = body),
                handledByRule = true,
            )
        }
        extractDialCommand(input, norm, arNorm)?.let { target ->
            val useAr = replyInAr || isAr
            val display = target.ifBlank { if (useAr) "الهاتف" else "le clavier" }
            return CommandReply(
                text = if (useAr) {
                    "تأكيد فتح الاتصال بـ $display؟ (نعم / لا)"
                } else {
                    "Confirmer l’ouverture de l’appel vers $display ? (oui / non)"
                },
                pendingAction = PendingAction.ConfirmCall(target = target, display = display),
                handledByRule = true,
            )
        }

        // 2e-bis. Flashlight, volume, directions & calendar shortcuts (zero extra permissions)
        extractFlashlightCommand(norm, arNorm)?.let { enable ->
            val useAr = replyInAr || isAr
            return CommandReply(
                text = if (enable) {
                    if (useAr) "جاري تشغيل المصباح." else "J’allume la lampe."
                } else {
                    if (useAr) "جاري إطفاء المصباح." else "J’éteins la lampe."
                },
                flashlightOn = enable,
                handledByRule = true,
            )
        }
        extractVolumeCommand(norm, arNorm)?.let { volCmd ->
            val useAr = replyInAr || isAr
            return CommandReply(
                text = if (useAr) "أعدّل مستوى الصوت." else "Je règle le volume.",
                volumeCommand = volCmd,
                handledByRule = true,
            )
        }
        extractDirectionsCommand(input, norm, arNorm)?.let { dest ->
            val useAr = replyInAr || isAr
            return CommandReply(
                text = if (useAr) "أفتح المسار نحو « $dest »." else "J’ouvre l’itinéraire vers « $dest ».",
                directionsQuery = dest,
                handledByRule = true,
            )
        }
        extractCalendarCommand(input, norm, arNorm)?.let { (title, timeMs) ->
            val useAr = replyInAr || isAr
            return CommandReply(
                text = if (useAr) "أفتح التقويم لإضافة « $title »." else "J’ouvre l’agenda pour « $title ».",
                calendarEventTitle = title,
                calendarEventTimeMs = timeMs,
                handledByRule = true,
            )
        }

        // 2f. Shopping / checklist items ("ajoute lait et pain à ma liste de courses")
        extractChecklistItems(input, norm, arNorm)?.let { items ->
            val useAr = replyInAr || isAr
            val preview = items.joinToString(if (useAr) "، " else ", ")
            return CommandReply(
                text = if (useAr) "أضفت إلى قائمة التسوق: $preview." else "J’ajoute à ta liste de courses : $preview.",
                checklistItemsToAdd = items,
                handledByRule = true,
            )
        }

        // 2g. Clipboard Copy / Paste actions (French & Arabic)
        extractCopyCommand(input, norm, arNorm)?.let { copyResult ->
            val useAr = replyInAr || isAr
            return if (copyResult == "__LAST_REPLY__") {
                CommandReply(
                    text = if (useAr) "جاري نسخ آخر رد." else "Je copie ma dernière réponse.",
                    copyLastReply = true,
                    handledByRule = true,
                )
            } else {
                CommandReply(
                    text = if (useAr) "تم النسخ إلى الحافظة." else "Je copie ce texte.",
                    copyText = copyResult,
                    handledByRule = true,
                )
            }
        }
        if (isSaveClipboardCommand(norm, arNorm)) {
            val useAr = replyInAr || isAr
            return CommandReply(
                text = if (useAr) "جاري قراءة الحافظة وحفظها." else "Je récupère le presse-papier pour le noter.",
                saveClipboardAsNote = true,
                handledByRule = true,
            )
        }
        if (isReadClipboardCommand(norm, arNorm)) {
            val useAr = replyInAr || isAr
            return CommandReply(
                text = if (useAr) "جاري قراءة الحافظة." else "Je regarde ton presse-papier.",
                readClipboard = true,
                handledByRule = true,
            )
        }

        // 2h. Downloads folder scan & open file (SAF + MediaStore)
        extractOpenDownloadedFileCommand(input, norm, arNorm)?.let { fileQuery ->
            val useAr = replyInAr || isAr
            return CommandReply(
                text = if (useAr) "جاري فتح الملف من التنزيلات." else "Je cherche ce fichier dans tes téléchargements.",
                openDownloadFileQuery = fileQuery,
                handledByRule = true,
            )
        }
        extractScanDownloadsCommand(input, norm, arNorm)?.let { filter ->
            val useAr = replyInAr || isAr
            return CommandReply(
                text = if (useAr) "جاري فحص مجلد التنزيلات…" else "Je scanne ton dossier Téléchargements…",
                scanDownloads = true,
                downloadsFilterQuery = filter.takeIf { it.isNotBlank() },
                handledByRule = true,
            )
        }

        // 2i. Music playback / launcher (before generic app launcher)
        extractMusicCommand(input, norm, arNorm)?.let { (hasQuery, musicQuery) ->
            val useAr = replyInAr || isAr
            return if (hasQuery) {
                CommandReply(
                    text = if (useAr) "أشغّل الموسيقى: $musicQuery." else "Je lance la musique : $musicQuery.",
                    musicQuery = musicQuery,
                    handledByRule = true,
                )
            } else {
                CommandReply(
                    text = if (useAr) "أفتح الموسيقى." else "J’ouvre la musique.",
                    openMusicOnly = true,
                    handledByRule = true,
                )
            }
        }

        // 2j. Open website directly (before app launcher so "ouvre youtube.com" or "ouvre le site ..." routes cleanly)
        extractWebsiteCommand(input, norm, arNorm)?.let { site ->
            val useAr = replyInAr || isAr
            return CommandReply(
                text = if (useAr) "أفتح الموقع $site." else "J’ouvre le site $site.",
                websiteToOpen = site,
                handledByRule = true,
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

        // 4b. Quick safe mental math (instant offline!)
        FriendCompanionHelper.tryEvaluateMath(input, norm, arNorm, replyInAr || isAr)?.let { mathReply ->
            return CommandReply(text = mathReply, handledByRule = true)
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

        // 6. Instant warm friend greeting, small talk & identity
        if (isGreeting(norm) || isGreetingAr(arNorm)) {
            val useAr = replyInAr || isGreetingAr(arNorm)
            return CommandReply(FriendCompanionHelper.warmGreeting(assistantName, userName, useAr))
        }

        FriendCompanionHelper.friendSmallTalkReply(norm, arNorm, assistantName, userName, replyInAr || isAr)?.let { reply ->
            return CommandReply(text = reply, handledByRule = true)
        }

        if (isIdentityQuery(norm) || isIdentityQueryAr(arNorm)) {
            val useAr = replyInAr || isIdentityQueryAr(arNorm)
            return CommandReply(
                if (useAr) "أنا $assistantName، صديقك ورفيقك الصوتي الشخصي. يمكنك تغيير اسمي متى شئت بالضغط على اسمي في الأعلى أو بقول: « غيّر اسمك إلى… »."
                else "Je suis $assistantName, ton compagnon ami et mémoire vocale. Tu peux me renommer quand tu veux en appuyant sur mon nom en haut ou en disant : « appelle-toi… »."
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

        // 8. Reminder creation (ALWAYS repeats understood date before saving, supports DAILY / WEEKLY in FR & AR!)
        (extractReminderBody(input, norm) ?: extractReminderBodyAr(input, arNorm))?.let { body ->
            val useAr = replyInAr || isAr
            val (recurrenceRule, strippedBody) = extractRecurrenceRule(body)
            val parsed = FrenchDateParser.parse(strippedBody)
                ?: return CommandReply(
                    if (useAr) "لم أفهم تاريخ التذكير. جرب مثلاً: « ذكرني غداً الساعة 10 » أو « ذكرني بعد ساعة »."
                    else "Je n’ai pas compris la date du rappel. Essaie par exemple : « rappelle-moi demain à 10h d’appeler le dentiste » ou « chaque jour à 8h de prendre mes vitamines »."
                )
            val cleanContent = parsed.cleanedText.ifBlank { if (useAr) "تذكير" else "Rappel" }
            val title = buildShortTitle(cleanContent)
            val category = guessCategory(cleanContent)
            val displayDate = if (useAr) FrenchDateParser.formatArabicDateTime(parsed.epochMillis) else parsed.formattedFr
            val freqLabel = when (recurrenceRule) {
                "DAILY" -> if (useAr) " (يومياً)" else " (chaque jour)"
                "WEEKLY" -> if (useAr) " (أسبوعياً)" else " (chaque semaine)"
                else -> ""
            }
            return CommandReply(
                text = if (useAr) {
                    "فهمت: « $title » في $displayDate$freqLabel. هل تؤكد إنشاء هذا التذكير؟"
                } else {
                    "J’ai compris : « $title » pour ${parsed.formattedFr}$freqLabel. Tu confirmes que je crée ce rappel ?"
                },
                pendingAction = PendingAction.ConfirmReminder(
                    title = title,
                    content = cleanContent,
                    category = category,
                    reminderAt = parsed.epochMillis,
                    formattedDateFr = displayDate,
                    recurrenceRule = recurrenceRule,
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

        // 10. Today's schedule / programme du jour (instant Room query, no LLM!)
        if (isTodayScheduleQuery(norm, arNorm)) {
            val useAr = replyInAr || isTodayScheduleQueryAr(arNorm)
            return buildTodayScheduleReply(useAr)
        }

        // 10b. List upcoming reminders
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
                val recSuffix = when (note.recurrenceRule.uppercase()) {
                    "DAILY" -> if (useAr) " (يومياً)" else " (chaque jour)"
                    "WEEKLY" -> if (useAr) " (أسبوعياً)" else " (chaque semaine)"
                    else -> ""
                }
                "• ${note.title} — ${FrenchDateParser.formatFrenchDateTime(note.reminderAt ?: note.updatedAt)}$recSuffix"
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
                        recurrenceRule = pending.recurrenceRule,
                    )
                )
                val freqSuffix = when (pending.recurrenceRule) {
                    "DAILY" -> if (isAr) " (يومياً)" else " (chaque jour)"
                    "WEEKLY" -> if (isAr) " (أسبوعياً)" else " (chaque semaine)"
                    else -> ""
                }
                CommandReply(
                    text = if (isAr) {
                        "تم الحفظ. سأذكّرك بـ « ${pending.title} » في ${pending.formattedDateFr}$freqSuffix."
                    } else {
                        "C’est enregistré. Je te rappellerai « ${pending.title} » ${pending.formattedDateFr}$freqSuffix."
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
            is PendingAction.NameDictation -> {
                val colorKey = DefaultCategories.colorKeyFor(pending.category)
                val id = repository.saveNote(
                    MemoNoteEntity(
                        title = pending.suggestedTitle,
                        content = pending.content,
                        category = pending.category,
                        colorKey = colorKey,
                    )
                )
                CommandReply(
                    text = if (isAr) {
                        "تم حفظ الإملاء بعنوان « ${pending.suggestedTitle} »."
                    } else {
                        "Dictée enregistrée sous « ${pending.suggestedTitle} »."
                    },
                    linkedNoteId = id,
                    clearPending = true,
                )
            }
            is PendingAction.ConfirmCall -> CommandReply(
                text = if (isAr) "أفتح الاتصال بـ ${pending.display}." else "J’ouvre l’appel vers ${pending.display}.",
                dialTarget = pending.target,
                clearPending = true,
            )
            is PendingAction.ConfirmSms -> CommandReply(
                text = if (isAr) "أفتح مسودة الرسالة." else "J’ouvre le brouillon SMS.",
                smsTarget = pending.target,
                smsBody = pending.body,
                clearPending = true,
            )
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

    private fun extractReminderBodyAr(original: String, arNorm: String): String? {
        val prefixes = listOf(
            "ذكرني بـ", "ذكرني ب ", "ذكرني ان ", "ذكرني ",
            "ذكري ", "نبهني ب ", "نبهني ",
            "اضف تذكير ", "تذكير : ", "تذكير: ", "تذكير ",
        )
        for (p in prefixes) {
            if (arNorm.startsWith(p)) {
                return original.drop(p.length).trim(' ', ':', ',', '-', '،')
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

    private fun extractRecurrenceRule(rawBody: String): Pair<String, String> {
        val hasDayKeywordRegex = Regex(
            """\b(demain|aujourd|lundi|mardi|mercredi|jeudi|vendredi|samedi|dimanche|dans\s+\d)\b|(اليوم|غد|بكر|بعد)""",
            RegexOption.IGNORE_CASE,
        )
        val dailyPatterns = listOf(
            Regex("""\b(chaque\s+jour|tous\s+les\s+jours|quotidiennement|chaque\s+matin|chaque\s+soir)\b""", RegexOption.IGNORE_CASE),
            Regex("""(كل\s+يوم|يوميا|يومياً)"""),
        )
        for (regex in dailyPatterns) {
            if (regex.containsMatchIn(rawBody)) {
                val cleaned = rawBody.replace(regex, " ").replace(Regex("\\s+"), " ").trim()
                val withFallback = if (hasDayKeywordRegex.containsMatchIn(cleaned)) {
                    cleaned
                } else if (containsArabic(rawBody)) {
                    "اليوم $cleaned"
                } else {
                    "aujourd'hui $cleaned"
                }
                return "DAILY" to withFallback
            }
        }
        val weeklyPatterns = listOf(
            Regex("""\b(chaque\s+semaine|toutes\s+les\s+semaines|hebdomadaire)\b""", RegexOption.IGNORE_CASE),
            Regex("""(كل\s+اسبوع|كل\s+أسبوع|اسبوعيا|أسبوعياً)"""),
        )
        for (regex in weeklyPatterns) {
            if (regex.containsMatchIn(rawBody)) {
                val cleaned = rawBody.replace(regex, " ").replace(Regex("\\s+"), " ").trim()
                val withFallback = if (hasDayKeywordRegex.containsMatchIn(cleaned)) {
                    cleaned
                } else if (containsArabic(rawBody)) {
                    "اليوم $cleaned"
                } else {
                    "aujourd'hui $cleaned"
                }
                return "WEEKLY" to withFallback
            }
        }
        return "NONE" to rawBody
    }

    private fun extractTimerCommand(norm: String, arNorm: String): Pair<Int, String?>? {
        val isFrTimer = Regex("""\b(minuteur|chrono|timer|compte a rebours)\b""").containsMatchIn(norm)
        val isArTimer = arNorm.contains("موقت") || arNorm.contains("مؤقت") || arNorm.contains("تايمر") || arNorm.contains("عد تنازلي")
        if (!isFrTimer && !isArTimer) return null

        var totalSeconds = 0
        val hourMatch = Regex("""(\d+)\s*(?:heures?|h\b|ساعه|ساعات|ساعتين)""").find(if (isArTimer) arNorm else norm)
        val minMatch = Regex("""(\d+)\s*(?:minutes?|min\b|دقيقه|دقايق|دقائق|دقيقتين)""").find(if (isArTimer) arNorm else norm)
        val secMatch = Regex("""(\d+)\s*(?:secondes?|sec\b|s\b|ثانيه|ثواني)""").find(if (isArTimer) arNorm else norm)
        hourMatch?.groupValues?.get(1)?.toIntOrNull()?.let { totalSeconds += it * 3600 }
        minMatch?.groupValues?.get(1)?.toIntOrNull()?.let { totalSeconds += it * 60 }
        secMatch?.groupValues?.get(1)?.toIntOrNull()?.let { totalSeconds += it }

        if (totalSeconds <= 0) {
            if (norm.contains("une minute") || arNorm.contains("دقيقه")) totalSeconds = 60
            else if (norm.contains("une heure") || arNorm.contains("ساعه")) totalSeconds = 3600
        }
        if (totalSeconds <= 0) return null
        return totalSeconds to null
    }

    private fun extractAlarmCommand(norm: String, arNorm: String): Triple<Int, Int, String?>? {
        val isFrAlarm = Regex("""\b(alarme|reveil)\b""").containsMatchIn(norm)
        val isArAlarm = arNorm.contains("منبه") || arNorm.contains("ايقظني")
        if (!isFrAlarm && !isArAlarm) return null

        val source = if (isArAlarm) arNorm else norm
        val match = Regex("""(\d{1,2})\s*(?:h|:)\s*(\d{1,2})?""").find(source)
            ?: Regex("""(?:الساعه|ساعه|a)\s*(\d{1,2})(?:\s*(\d{2}))?""").find(source)
            ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues.getOrNull(2)?.takeIf { it.isNotBlank() }?.toIntOrNull() ?: 0
        if (hour !in 0..23 || minute !in 0..59) return null
        return Triple(hour, minute, null)
    }

    private fun extractDialCommand(original: String, norm: String, arNorm: String): String? {
        val frPrefixes = listOf("appelle le ", "appelle ", "telephone a ", "telephoner a ", "composer ", "compose ")
        for (p in frPrefixes) {
            if (norm.startsWith(p)) {
                val target = original.drop(p.length).trim(' ', ':', '.', '!')
                if (target.isNotEmpty()) return target
            }
        }
        val arPrefixes = listOf("اتصل ب ", "اتصل بـ", "اتصل على ", "اتصل علي ", "اتصل ")
        for (p in arPrefixes) {
            if (arNorm.startsWith(p)) {
                val target = original.drop(p.length).trim(' ', ':', '.', '!', '؟')
                if (target.isNotEmpty()) return target
            }
        }
        return null
    }

    private fun extractSmsCommand(original: String, norm: String, arNorm: String): Pair<String, String?>? {
        val frMatch = Regex("""^(?:envoie\s+un\s+)?(?:sms|message)\s+(?:a|au)\s+(.+)$""").find(norm)
        if (frMatch != null) {
            val raw = frMatch.groupValues[1].trim()
            val parts = raw.split(Regex("""\s*(?::|pour dire|disant)\s*"""), limit = 2)
            val target = parts.getOrNull(0).orEmpty().trim()
            val body = parts.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
            if (target.isNotEmpty()) return target to body
        }
        val arMatch = Regex("""^(?:ارسل\s+)?رساله\s+(?:الي|إلى|ل)\s*(.+)$""").find(arNorm)
        if (arMatch != null) {
            val raw = arMatch.groupValues[1].trim()
            val parts = raw.split(Regex("""\s*:\s*"""), limit = 2)
            val target = parts.getOrNull(0).orEmpty().trim()
            val body = parts.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
            if (target.isNotEmpty()) return target to body
        }
        return null
    }

    private fun extractShareCommand(original: String, norm: String, arNorm: String): String? {
        val frPrefixes = listOf("partage ca : ", "partage ca: ", "partage ca ", "partage : ", "partage: ", "partage ")
        for (p in frPrefixes) {
            if (norm.startsWith(p)) {
                val text = original.drop(p.length).trim(' ', ':', '.', '!')
                if (text.isNotEmpty()) return text
            }
        }
        val arPrefixes = listOf("شارك هذا : ", "شارك هذا ", "شارك : ", "شارك ")
        for (p in arPrefixes) {
            if (arNorm.startsWith(p)) {
                val text = original.drop(p.length).trim(' ', ':', '.', '!', '؟')
                if (text.isNotEmpty()) return text
            }
        }
        return null
    }

    private fun extractChecklistItems(original: String, norm: String, arNorm: String): List<String>? {
        val frListMatch = Regex("""^(?:ajoute|mets)\s+(.+?)\s+(?:a|dans|sur)\s+(?:ma\s+)?liste\s+de\s+courses$""").find(norm)
        val frDirectMatch = Regex("""^(?:liste\s+de\s+courses|courses)\s*:\s*(.+)$""").find(norm)
        val arListMatch = Regex("""^(?:اضف|أضف)\s+(.+?)\s+(?:الي|إلى|في)\s+قا[يئ]مه\s+التسوق$""").find(arNorm)
        val arDirectMatch = Regex("""^قا[يئ]مه\s+التسوق\s*:\s*(.+)$""").find(arNorm)

        val rawItems = frListMatch?.groupValues?.get(1)
            ?: frDirectMatch?.groupValues?.get(1)
            ?: arListMatch?.groupValues?.get(1)
            ?: arDirectMatch?.groupValues?.get(1)
            ?: return null

        val items = rawItems.split(Regex("""\s*(?:,|;|،|\bet\b|\bو\b)\s*|\s+و(?=\S)"""))
            .map { it.trim(' ', '.', '!', '؟', ':') }
            .filter { it.isNotEmpty() }
            .map { item -> item.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.FRANCE) else it.toString() } }
        return items.takeIf { it.isNotEmpty() }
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

    private fun extractCopyCommand(original: String, norm: String, arNorm: String): String? {
        val lastReplyPhrases = setOf(
            "copie ca", "copie ça", "copie ta reponse", "copie la reponse", "copie la derniere reponse",
            "copier ta reponse", "copier la derniere reponse",
            "انسخ ردك", "انسخ الرد", "انسخ اخر رد", "انسخ هذا",
        )
        val cleanNorm = norm.trim(' ', '.', '!', '?')
        val cleanAr = arNorm.trim(' ', '.', '!', '؟')
        if (cleanNorm in lastReplyPhrases || cleanAr in lastReplyPhrases) {
            return "__LAST_REPLY__"
        }
        val frPrefixes = listOf("copie dans le presse-papier ", "copie dans le presse papier ", "copie : ", "copie: ", "copie ", "copier : ", "copier ")
        for (p in frPrefixes) {
            if (norm.startsWith(p)) {
                val payload = original.drop(p.length).trim(' ', ':', '"', '«', '»')
                if (payload.isNotEmpty()) return payload
            }
        }
        val arPrefixes = listOf("انسخ الي الحافظه ", "انسخ في الحافظه ", "انسخ : ", "انسخ: ", "انسخ ")
        for (p in arPrefixes) {
            if (arNorm.startsWith(p)) {
                val payload = original.drop(p.length).trim(' ', ':', '"', '«', '»', '،')
                if (payload.isNotEmpty()) return payload
            }
        }
        return null
    }

    private fun isReadClipboardCommand(norm: String, arNorm: String): Boolean {
        val clean = norm.trim(' ', '.', '!', '?')
        val cleanAr = arNorm.trim(' ', '.', '!', '؟')
        return clean in setOf(
            "colle", "coller", "lis le presse-papier", "lis le presse papier",
            "contenu du presse-papier", "qu'y a-t-il dans le presse-papier",
            "qu y a t il dans le presse-papier", "affiche le presse-papier",
        ) || cleanAr in setOf("الصق", "اقرا الحافظه", "ما في الحافظه", "اعرض الحافظه")
    }

    private fun isSaveClipboardCommand(norm: String, arNorm: String): Boolean {
        val clean = norm.trim(' ', '.', '!', '?')
        val cleanAr = arNorm.trim(' ', '.', '!', '؟')
        return clean.contains("enregistre le presse-papier") ||
            clean.contains("enregistre le presse papier") ||
            clean.contains("note le presse-papier") ||
            clean.contains("colle et note") ||
            cleanAr.contains("احفظ الحافظه") ||
            cleanAr.contains("سجل الحافظه")
    }

    private fun extractWebsiteCommand(original: String, norm: String, arNorm: String): String? {
        val frSitePrefixes = listOf(
            "ouvre le site web ", "ouvre le site internet ", "ouvre le site ", "va sur le site ",
            "va sur ", "visite le site ", "visite ", "affiche le site ", "ouvre l'url ", "ouvre url ",
        )
        for (p in frSitePrefixes) {
            if (norm.startsWith(p)) {
                val site = original.drop(p.length).trim(' ', ':', '.', '!')
                if (site.isNotEmpty()) return site
            }
        }
        val arSitePrefixes = listOf("افتح موقع ", "افتح الموقع ", "اذهب الي موقع ", "اذهب الي ", "ادخل الي ")
        for (p in arSitePrefixes) {
            if (arNorm.startsWith(p)) {
                val site = original.drop(p.length).trim(' ', ':', '.', '!', '؟')
                if (site.isNotEmpty()) return site
            }
        }
        // Direct domain detection with "ouvre <domain.tld>"
        val openDomain = Regex("""^(?:ouvre|lance|افتح)\s+([a-zA-Z0-9-]+(?:\.[a-zA-Z]{2,})(?:/\S*)?)$""", RegexOption.IGNORE_CASE).find(original.trim())
        if (openDomain != null) {
            return openDomain.groupValues[1].trim()
        }
        return null
    }

    private fun extractMusicCommand(original: String, norm: String, arNorm: String): Pair<Boolean, String>? {
        val clean = norm.trim(' ', '.', '!', '?')
        val cleanAr = arNorm.trim(' ', '.', '!', '؟')
        if (clean in setOf(
                "ouvre la musique", "lance la musique", "mets de la musique", "met de la musique",
                "joue de la musique", "ecoute de la musique", "musique",
            ) || cleanAr in setOf("افتح الموسيقي", "شغل الموسيقي", "شغل موسيقي", "موسيقي")
        ) {
            return false to ""
        }
        val frPrefixes = listOf(
            "mets de la musique de ", "mets la chanson ", "mets ", "joue de la musique de ",
            "joue la chanson ", "joue ", "ecoute de la musique de ", "ecoute ", "lance la musique ",
        )
        for (p in frPrefixes) {
            if (norm.startsWith(p) && (p != "mets " || norm.contains("musique") || norm.contains("chanson"))) {
                val q = original.drop(p.length).trim(' ', ':', '.', '!')
                if (q.isNotEmpty() && !q.contains("alarme") && !q.contains("rappel") && !q.contains("minuteur") && !q.contains("courses")) {
                    return true to q
                }
            }
        }
        val arPrefixes = listOf("شغل موسيقي ", "شغل اغنيه ", "اسمع ", "شغل نشيد ")
        for (p in arPrefixes) {
            if (arNorm.startsWith(p)) {
                val q = original.drop(p.length).trim(' ', ':', '.', '!', '؟')
                if (q.isNotEmpty()) return true to q
            }
        }
        return null
    }

    private fun extractScanDownloadsCommand(original: String, norm: String, arNorm: String): String? {
        val searchMatch = Regex("""^(?:cherche|trouve)\s+(.+?)\s+(?:dans\s+)?(?:mon\s+dossier\s+|le\s+dossier\s+|les\s+|mes\s+)?(?:telechargements?|download|downloads)$""").find(norm)
            ?: Regex("""^scanne\s+(.+?)\s+dans\s+(?:mon\s+dossier\s+|le\s+dossier\s+|les\s+|mes\s+)?(?:telechargements?|download|downloads)$""").find(norm)
        if (searchMatch != null) {
            val candidate = searchMatch.groupValues[1].trim()
            if (candidate !in setOf("mon dossier", "le dossier", "dossier", "les fichiers", "mes fichiers")) {
                return candidate
            }
        }
        val arSearchMatch = Regex("""^(?:ابحث\s+عن|افحص)\s+(.+?)\s+في\s+(?:التنزيلات|التحميلات|مجلد\s+التنزيلات)$""").find(arNorm)
        if (arSearchMatch != null) {
            val candidate = arSearchMatch.groupValues[1].trim()
            if (candidate !in setOf("مجلد", "ملفات", "الملفات")) {
                return candidate
            }
        }
        val isGeneralFr = (norm.contains("telechargement") || norm.contains("download")) &&
            (norm.contains("scan") || norm.contains("analyse") || norm.contains("liste") ||
                norm.contains("ouvre") || norm.contains("montre") || norm.contains("affiche") ||
                norm.contains("dossier") || norm.contains("fichiers") || norm.contains("qu'y a-t-il"))
        val isGeneralAr = (arNorm.contains("تنزيلات") || arNorm.contains("تحميلات") || arNorm.contains("download")) &&
            (arNorm.contains("افحص") || arNorm.contains("امسح") || arNorm.contains("اعرض") ||
                arNorm.contains("افتح") || arNorm.contains("ملفات") || arNorm.contains("مجلد"))
        if (isGeneralFr || isGeneralAr) {
            return ""
        }
        return null
    }

    private fun extractOpenDownloadedFileCommand(original: String, norm: String, arNorm: String): String? {
        val frMatch = Regex("""^ouvre\s+(?:le\s+fichier\s+|le\s+)?(.+?)\s+dans\s+(?:mes\s+|les\s+)?(?:telechargements?|download)$""").find(norm)
        if (frMatch != null) {
            return frMatch.groupValues[1].trim()
        }
        if (norm in setOf("ouvre le dernier telechargement", "ouvre dernier telechargement", "ouvre le dernier fichier telecharge")) {
            return "__LATEST__"
        }
        val arMatch = Regex("""^افتح\s+(?:ملف\s+)?(.+?)\s+(?:من|في)\s+(?:التنزيلات|التحميلات)$""").find(arNorm)
        if (arMatch != null) {
            return arMatch.groupValues[1].trim()
        }
        if (arNorm in setOf("افتح اخر تنزيل", "افتح اخر ملف")) {
            return "__LATEST__"
        }
        return null
    }

    private fun isStopCommand(norm: String, arNorm: String): Boolean {
        val clean = norm.trim(' ', '.', '!', '?', ',')
        val cleanAr = arNorm.trim(' ', '.', '!', '؟', '،')
        return clean in setOf("stop", "arrete", "arrete toi", "chut", "silence", "tais toi", "tais-toi", "pause") ||
            cleanAr in setOf("توقف", "قف", "اصمت", "اسكت", "توقف عن الكلام", "كفي", "كفى")
    }

    private fun isRepeatCommand(norm: String, arNorm: String): Boolean {
        val clean = norm.trim(' ', '.', '!', '?', ',')
        val cleanAr = arNorm.trim(' ', '.', '!', '؟', '،')
        return clean in setOf("repete", "repete ca", "repete s'il te plait", "redire", "redis", "qu'est-ce que tu as dit", "qu est ce que tu as dit") ||
            cleanAr in setOf("اعد", "كرر", "اعد ذلك", "ماذا قلت", "لم اسمع")
    }

    private fun isUndoCommand(norm: String, arNorm: String): Boolean {
        val clean = norm.trim(' ', '.', '!', '?', ',')
        val cleanAr = arNorm.trim(' ', '.', '!', '؟', '،')
        return clean in setOf("annule", "annuler", "annule ca", "annule le dernier", "annule la derniere", "defais", "defaire", "reviens en arriere", "efface le dernier") ||
            cleanAr in setOf("الغ", "الغاء", "الغي", "تراجع", "تراجع عن ذلك", "الغ ذلك", "امسح الاخيرة", "احذف الاخيرة")
    }

    private fun extractCorrectionCommand(original: String, norm: String, arNorm: String): String? {
        val frPrefixes = listOf(
            "corrige :", "corrige:", "corrige par ", "corrige en ", "corrige ",
            "non je voulais dire ", "non, je voulais dire ", "je voulais dire ",
            "je veux dire ", "rectifie ", "rectifie :", "rectifie:",
        )
        for (p in frPrefixes) {
            if (norm.startsWith(p) && original.length > p.length) {
                val tail = original.substring(p.length).trim().trim('"', '«', '»', ' ')
                if (tail.isNotEmpty()) return tail
            }
        }
        val arPrefixes = listOf("صحح :", "صحح:", "صحح ", "عدل :", "عدل:", "عدل ", "اقصد ", "قصدي ", "بل اقصد ", "لا قصدي ")
        for (p in arPrefixes) {
            if (arNorm.startsWith(p) && original.length > p.length) {
                val tail = original.substring(p.length).trim().trim('"', '«', '»', ' ')
                if (tail.isNotEmpty()) return tail
            }
        }
        return null
    }

    private fun detectSpeechRateControl(norm: String, arNorm: String): Pair<Float?, Boolean>? {
        val clean = norm.trim(' ', '.', '!', '?', ',')
        val cleanAr = arNorm.trim(' ', '.', '!', '؟', '،')
        if (clean in setOf("vitesse normale", "debit normal", "rythme normal", "parle normalement") ||
            cleanAr in setOf("السرعه العاديه", "سرعه عاديه", "تحدث بشكل طبيعي")
        ) {
            return null to true
        }
        if (clean in setOf("plus lentement", "parle plus lentement", "moins vite", "ralentis", "ralenti", "un peu plus lentement", "doucement") ||
            clean.contains("plus lentement") ||
            cleanAr in setOf("ابطا", "ابطء", "تحدث ببطء", "ببطء اكثر", "ببطء", "اخف سرعه") ||
            arNorm.contains("ببطء") || arNorm.contains("ابطا")
        ) {
            return -0.15f to false
        }
        if (clean in setOf("plus vite", "parle plus vite", "accelere", "un peu plus vite", "plus rapide") ||
            clean.contains("plus vite") ||
            cleanAr in setOf("اسرع", "تحدث اسرع", "بسرعه اكثر", "اسرع قليلا") ||
            arNorm.contains("اسرع")
        ) {
            return 0.15f to false
        }
        return null
    }

    private fun isMuteProactiveCommand(norm: String, arNorm: String): Boolean {
        val clean = norm.trim(' ', '.', '!', '?', ',')
        val cleanAr = arNorm.trim(' ', '.', '!', '؟', '،')
        return clean in setOf(
            "ne me derange plus", "ne me derange pas", "silence jusqu'a demain",
            "silence jusqu a demain", "tais toi jusqu'a demain", "mode discret",
            "arrete les notifications", "plus de notifications",
        ) || cleanAr in setOf("لا تزعجني", "صمت حتى الغد", "اوقف الاشعارات", "لا ترسل اشعارات")
    }

    private fun extractFlashlightCommand(norm: String, arNorm: String): Boolean? {
        val hasLampFr = norm.contains("lampe") || norm.contains("torche")
        val hasLampAr = arNorm.contains("مصباح") || arNorm.contains("فلاش") || arNorm.contains("كشاف")
        if (!hasLampFr && !hasLampAr) return null
        val off = norm.contains("etein") || norm.contains("coupe") || norm.contains("arrete") ||
            norm.contains("off") || norm.contains("ferme") ||
            arNorm.contains("اطف") || arNorm.contains("اغلق") || arNorm.contains("اوقف")
        val on = norm.contains("allum") || norm.contains("active") || norm.contains("met") ||
            norm.contains("ouvre") || norm.contains("on") ||
            arNorm.contains("شغل") || arNorm.contains("افتح") || arNorm.contains("ضوء")
        return when {
            off -> false
            on -> true
            else -> null
        }
    }

    private fun extractVolumeCommand(norm: String, arNorm: String): DeviceActionHelper.VolumeCommand? {
        val hasVolFr = norm.contains("volume") || norm.contains("le son")
        val hasVolAr = arNorm.contains("صوت")
        if (!hasVolFr && !hasVolAr) return null
        return when {
            norm.contains("coupe") || norm.contains("muet") || norm.contains("silence") || arNorm.contains("اكتم") || arNorm.contains("كتم") ->
                DeviceActionHelper.VolumeCommand.MUTE
            norm.contains("remet") || norm.contains("reactive") || norm.contains("retabli") || arNorm.contains("اعد الصوت") ->
                DeviceActionHelper.VolumeCommand.UNMUTE
            norm.contains("monte") || norm.contains("augmente") || norm.contains("plus fort") || arNorm.contains("ارفع") || arNorm.contains("علي") ->
                DeviceActionHelper.VolumeCommand.UP
            norm.contains("baisse") || norm.contains("diminue") || norm.contains("moins fort") || arNorm.contains("اخفض") || arNorm.contains("نقص") ->
                DeviceActionHelper.VolumeCommand.DOWN
            else -> null
        }
    }

    private fun extractDirectionsCommand(original: String, norm: String, arNorm: String): String? {
        val frPrefixes = listOf(
            "itineraire vers ", "itineraire pour ", "itineraire a ",
            "emmene-moi a ", "emmene moi a ", "emmene-moi au ", "emmene moi au ",
            "guide-moi vers ", "guide moi vers ", "direction ", "navigue vers ",
        )
        for (p in frPrefixes) {
            if (norm.startsWith(p) && original.length > p.length) {
                val dest = original.substring(p.length).trim(' ', '.', '!', '?', '"', '«', '»')
                if (dest.isNotEmpty()) return dest
            }
        }
        val arPrefixes = listOf("طريق الي ", "طريق إلى ", "خذني الي ", "خذني إلى ", "اتجاه ", "المسار الي ", "المسار إلى ")
        for (p in arPrefixes) {
            if ((arNorm.startsWith(p) || original.startsWith(p)) && original.length > p.length) {
                val dest = original.substring(p.length).trim(' ', '.', '!', '؟', '"')
                if (dest.isNotEmpty()) return dest
            }
        }
        return null
    }

    private fun extractCalendarCommand(original: String, norm: String, arNorm: String): Pair<String, Long?>? {
        val frPrefixes = listOf(
            "ajoute a l'agenda ", "ajoute a l agenda ", "ajoute a mon agenda ",
            "cree un evenement ", "ajoute au calendrier ", "met dans l'agenda ",
        )
        for (p in frPrefixes) {
            if (norm.startsWith(p) && original.length > p.length) {
                val body = original.substring(p.length).trim(' ', '.', '!', '?', ':')
                if (body.isNotEmpty()) {
                    val parsed = FrenchDateParser.parse(body)
                    val title = (parsed?.cleanedText ?: body).ifBlank { body }
                    return title to parsed?.epochMillis
                }
            }
        }
        val arPrefixes = listOf("اضف الي التقويم ", "أضف إلى التقويم ", "اضف للتقويم ", "اضف موعد في التقويم ")
        for (p in arPrefixes) {
            if ((arNorm.startsWith(p) || original.startsWith(p)) && original.length > p.length) {
                val body = original.substring(p.length).trim(' ', '.', '!', '؟', ':')
                if (body.isNotEmpty()) {
                    val parsed = FrenchDateParser.parse(body)
                    val title = (parsed?.cleanedText ?: body).ifBlank { body }
                    return title to parsed?.epochMillis
                }
            }
        }
        return null
    }

    private fun isTodayScheduleQueryAr(arNorm: String): Boolean =
        arNorm.contains("برنامجي") ||
            arNorm.contains("برنامج اليوم") ||
            arNorm.contains("جدول اليوم") ||
            arNorm.contains("ما لدي اليوم") ||
            arNorm.contains("مواعيد اليوم")

    private fun isTodayScheduleQuery(norm: String, arNorm: String): Boolean =
        norm.contains("programme du jour") ||
            norm.contains("mon programme") ||
            norm.contains("mon planning") ||
            norm.contains("agenda du jour") ||
            norm.contains("mon agenda") ||
            norm.contains("qu'est-ce que j'ai aujourd") ||
            norm.contains("qu est ce que j ai aujourd") ||
            norm.contains("quoi aujourd'hui") ||
            norm.contains("quoi de prevu aujourd") ||
            isTodayScheduleQueryAr(arNorm)

    private suspend fun buildTodayScheduleReply(useAr: Boolean): CommandReply {
        val all = repository.getAllNotesSync().filter { !it.isDeleted }
        val cal = java.util.Calendar.getInstance()
        val year = cal.get(java.util.Calendar.YEAR)
        val dayOfYear = cal.get(java.util.Calendar.DAY_OF_YEAR)

        val todayReminders = all.filter { note ->
            val rem = note.reminderAt ?: return@filter false
            val rc = java.util.Calendar.getInstance().apply { timeInMillis = rem }
            rc.get(java.util.Calendar.YEAR) == year && rc.get(java.util.Calendar.DAY_OF_YEAR) == dayOfYear
        }.sortedBy { it.reminderAt ?: Long.MAX_VALUE }

        val pinnedTasks = all.filter { it.isPinned && it.reminderAt == null }.take(3)
        if (todayReminders.isEmpty() && pinnedTasks.isEmpty()) {
            return CommandReply(
                if (useAr) "ليس لديك أي مواعيد أو مهام مجدولة اليوم."
                else "Tu n’as rien de prévu dans ton programme du jour."
            )
        }

        val lines = buildList {
            for (r in todayReminders.take(5)) {
                val rem = r.reminderAt ?: continue
                val formatted = if (useAr) FrenchDateParser.formatArabicDateTime(rem) else FrenchDateParser.formatFrenchDateTime(rem)
                add("• ${r.title} ($formatted)")
            }
            for (p in pinnedTasks) {
                add(if (useAr) "• [مثبّت] ${p.title}" else "• [Épinglé] ${p.title}")
            }
        }
        val header = if (useAr) "برنامجك اليوم:" else "Voici ton programme du jour :"
        return CommandReply("$header\n${lines.joinToString("\n")}")
    }
}
