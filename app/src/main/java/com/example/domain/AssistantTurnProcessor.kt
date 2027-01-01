package com.example.domain

import android.content.Context
import com.example.data.AiRoutingMode
import com.example.data.DefaultCategories
import com.example.data.MemoNoteEntity
import com.example.data.MemoRepository
import com.example.data.MemoSettings
import com.example.llm.LocalLlmEngine
import com.example.llm.LocalModelCatalog
import com.example.llm.ModelManager
import com.example.online.NetworkUtils
import com.example.online.OnlineAiClient
import com.example.online.OnlineProviderConfig
import com.example.reminders.ReminderScheduler

data class OverlayTurnOutcome(
    val userText: String,
    val replyText: String,
    val source: String,
    val nextPending: PendingAction?,
    val nextDictation: DictationState,
    val linkedNoteId: Long? = null,
    val openedExternalTarget: Boolean = false,
)

/**
 * Shared synchronous/coroutine assistant turn processor used by the Floating Assistant Overlay
 * (and mirrored with MemoViewModel capabilities) so background voice/pop-up interactions support
 * continuous dictation, clipboard, websites, music, Downloads scan, Online APIs, and Local LLM.
 */
object AssistantTurnProcessor {

    suspend fun processOverlayTurn(
        context: Context,
        rawText: String,
        settings: MemoSettings,
        onlineProviders: List<OnlineProviderConfig>,
        repository: MemoRepository,
        commandEngine: CommandEngine,
        learnedMemoryStore: LearnedMemoryStore,
        modelManager: ModelManager,
        llmEngine: LocalLlmEngine,
        currentPending: PendingAction?,
        currentDictation: DictationState,
        lastAssistantReply: String?,
        lastReplyTextRef: String? = lastAssistantReply,
    ): OverlayTurnOutcome {
        val text = rawText.trim()
        val isAr = settings.appLanguage.lowercase().startsWith("ar")
        if (text.isEmpty()) {
            return OverlayTurnOutcome(
                userText = "",
                replyText = if (isAr) "لم أسمع شيئاً." else "Je n’ai rien entendu.",
                source = "Local",
                nextPending = currentPending,
                nextDictation = currentDictation,
            )
        }

        // 1. Handle active continuous dictation session ("dicter" ... "arrête dicter")
        if (currentDictation.isActive) {
            val stopMatch = SmartDictationHelper.matchStopDictation(text)
            if (stopMatch != null) {
                val finalSegments = if (stopMatch.textBeforeStop.isNotBlank()) {
                    currentDictation.segments + stopMatch.textBeforeStop
                } else {
                    currentDictation.segments
                }
                val combined = DictationState(isActive = false, segments = finalSegments).combinedText
                if (combined.isBlank()) {
                    return OverlayTurnOutcome(
                        userText = text,
                        replyText = if (isAr) "تم إيقاف الإملاء (النص فارغ)." else "Dictée arrêtée (aucun texte enregistré).",
                        source = "Dictée",
                        nextPending = null,
                        nextDictation = DictationState(),
                    )
                }
                val (suggestedTitle, category) = SmartDictationHelper.suggestTitleAndCategory(combined, isAr)
                val wordCount = combined.split(Regex("\\s+")).count { it.isNotBlank() }
                val prompt = if (isAr) {
                    "انتهى الإملاء ($wordCount كلمة). ما الاسم الذي تريد حفظه به؟ (أو قل « تلقائي » للاسم « $suggestedTitle »)"
                } else {
                    "Dictée terminée ($wordCount mot${if (wordCount > 1) "s" else ""}). Sous quel nom veux-tu l’enregistrer ? (Dis « auto » pour « $suggestedTitle »)"
                }
                return OverlayTurnOutcome(
                    userText = text,
                    replyText = prompt,
                    source = "Dictée",
                    nextPending = PendingAction.NameDictation(
                        content = combined,
                        suggestedTitle = suggestedTitle,
                        category = category,
                    ),
                    nextDictation = DictationState(),
                )
            } else {
                val updated = currentDictation.copy(segments = currentDictation.segments + text)
                val reply = if (isAr) {
                    "مسجّل (${updated.wordCount} كلمة). أكمل أو قل « أوقف الإملاء »."
                } else {
                    "Ajouté à la dictée (${updated.wordCount} mots). Continue ou dis « arrête dicter »."
                }
                return OverlayTurnOutcome(
                    userText = text,
                    replyText = reply,
                    source = "Dictée",
                    nextPending = currentPending,
                    nextDictation = updated,
                )
            }
        }

        // 2. Check start of continuous dictation session ("dicter")
        val (startsDictation, firstSegment) = SmartDictationHelper.extractStartDictation(text)
        if (startsDictation && currentPending == null) {
            val stopRightAway = if (firstSegment.isNotBlank()) SmartDictationHelper.matchStopDictation(firstSegment) else null
            if (stopRightAway != null) {
                val combined = stopRightAway.textBeforeStop
                if (combined.isBlank()) {
                    return OverlayTurnOutcome(
                        userText = text,
                        replyText = if (isAr) "الإملاء فارغ." else "Dictée vide.",
                        source = "Dictée",
                        nextPending = null,
                        nextDictation = DictationState(),
                    )
                }
                val (suggestedTitle, category) = SmartDictationHelper.suggestTitleAndCategory(combined, isAr)
                return OverlayTurnOutcome(
                    userText = text,
                    replyText = if (isAr) {
                        "ما الاسم الذي تريد حفظه به؟ (قل « تلقائي » للاسم « $suggestedTitle »)"
                    } else {
                        "Sous quel nom veux-tu enregistrer cette dictée ? (Dis « auto » pour « $suggestedTitle »)"
                    },
                    source = "Dictée",
                    nextPending = PendingAction.NameDictation(combined, suggestedTitle, category),
                    nextDictation = DictationState(),
                )
            }
            val segments = if (firstSegment.isNotBlank()) listOf(firstSegment) else emptyList()
            val state = DictationState(isActive = true, segments = segments)
            val reply = if (isAr) {
                "وضع الإملاء نشط. تحدّث الآن، وعند الانتهاء قل « أوقف الإملاء »."
            } else {
                "Mode dictée activé. Je note tout ce que tu dis ; dis « arrête dicter » quand tu as fini."
            }
            return OverlayTurnOutcome(
                userText = text,
                replyText = reply,
                source = "Dictée",
                nextPending = currentPending,
                nextDictation = state,
            )
        }

        // 3. Deterministic command engine (includes PendingAction.NameDictation, clipboard, websites, music, Downloads, apps, web search, notes, reminders)
        val activeUserName = settings.userDisplayName.ifBlank { learnedMemoryStore.findUserName().orEmpty() }.ifBlank { null }
        val reply = commandEngine.handleInput(
            rawInput = text,
            pending = currentPending,
            assistantName = settings.assistantName,
            language = settings.appLanguage,
            userName = activeUserName,
        )

        val nextPendingAfterReply = when {
            reply.clearPending -> null
            reply.pendingAction != null -> reply.pendingAction
            else -> currentPending
        }

        // Schedule exact reminder if confirmed
        if (currentPending is PendingAction.ConfirmReminder && reply.clearPending && reply.linkedNoteId != null) {
            val note = repository.getNoteById(reply.linkedNoteId)
            val trig = note?.reminderAt
            if (note != null && trig != null) {
                ReminderScheduler.scheduleReminder(context, note.id, note.title, note.content, trig, note.recurrenceRule)
            }
        }
        if (currentPending is PendingAction.ConfirmDelete && reply.clearPending && reply.linkedNoteId != null) {
            ReminderScheduler.cancelReminder(context, reply.linkedNoteId)
        }

        if (reply.dialTarget != null) {
            val (_, msg) = DeviceActionHelper.openDialer(context, reply.dialTarget, isAr)
            return OverlayTurnOutcome(text, msg, "Local", nextPendingAfterReply, DictationState())
        }
        if (reply.smsTarget != null) {
            val (_, msg) = DeviceActionHelper.openSms(context, reply.smsTarget, reply.smsBody, isAr)
            return OverlayTurnOutcome(text, msg, "Local", nextPendingAfterReply, DictationState())
        }
        if (reply.flashlightOn != null) {
            val (_, msg) = DeviceActionHelper.setFlashlight(context, reply.flashlightOn, isAr)
            return OverlayTurnOutcome(text, msg, "Local", nextPendingAfterReply, DictationState())
        }
        if (reply.volumeCommand != null) {
            val (_, msg) = DeviceActionHelper.adjustVolume(context, reply.volumeCommand, isAr)
            return OverlayTurnOutcome(text, msg, "Local", nextPendingAfterReply, DictationState())
        }
        if (reply.directionsQuery != null) {
            val (_, msg) = DeviceActionHelper.openDirections(context, reply.directionsQuery, isAr)
            return OverlayTurnOutcome(text, msg, "Local", nextPendingAfterReply, DictationState())
        }
        if (reply.calendarEventTitle != null) {
            val (_, msg) = DeviceActionHelper.openCalendarInsert(
                context = context,
                title = reply.calendarEventTitle,
                beginTimeMs = reply.calendarEventTimeMs,
                isArabic = isAr,
            )
            return OverlayTurnOutcome(text, msg, "Local", nextPendingAfterReply, DictationState())
        }

        if (reply.copyLastReply) {
            val (_, msg) = DeviceActionHelper.copyToClipboard(
                context,
                lastReplyTextRef.orEmpty(),
                label = settings.assistantName,
                isArabic = isAr,
            )
            return OverlayTurnOutcome(text, msg, "Local", nextPendingAfterReply, DictationState())
        }
        if (reply.copyText != null) {
            val (_, msg) = DeviceActionHelper.copyToClipboard(context, reply.copyText, settings.assistantName, isAr)
            return OverlayTurnOutcome(text, msg, "Local", nextPendingAfterReply, DictationState())
        }
        if (reply.readClipboard) {
            val (ok, contentOrErr) = DeviceActionHelper.readClipboard(context, isAr)
            val msg = if (ok) {
                if (isAr) "في الحافظة:\n$contentOrErr" else "Dans ton presse-papier :\n$contentOrErr"
            } else contentOrErr
            return OverlayTurnOutcome(text, msg, "Local", nextPendingAfterReply, DictationState())
        }
        if (reply.saveClipboardAsNote) {
            val (ok, contentOrErr) = DeviceActionHelper.readClipboard(context, isAr)
            val msg = if (ok) {
                val (title, cat) = SmartDictationHelper.suggestTitleAndCategory(contentOrErr, isAr)
                repository.saveNote(
                    MemoNoteEntity(
                        title = title,
                        content = contentOrErr,
                        category = cat,
                        colorKey = DefaultCategories.colorKeyFor(cat),
                    )
                )
                if (isAr) "تم حفظ الحافظة كملاحظة « $title »." else "Presse-papier enregistré dans $cat : « $title »."
            } else contentOrErr
            return OverlayTurnOutcome(text, msg, "Local", nextPendingAfterReply, DictationState())
        }
        if (reply.openDownloadFileQuery != null) {
            val query = if (reply.openDownloadFileQuery == "__LATEST__") null else reply.openDownloadFileQuery
            val scan = DownloadsScannerHelper.scanDownloads(context, settings.downloadsFolderUri, query)
            val target = scan.files.firstOrNull()
            val msg = if (target != null) {
                DownloadsScannerHelper.openDownloadedFile(context, target, isAr).second
            } else {
                DownloadsScannerHelper.formatScanSummary(scan, query, isAr)
            }
            return OverlayTurnOutcome(text, msg, "Local", nextPendingAfterReply, DictationState(), openedExternalTarget = target != null)
        }
        if (reply.scanDownloads) {
            val scan = DownloadsScannerHelper.scanDownloads(context, settings.downloadsFolderUri, reply.downloadsFilterQuery)
            val summary = DownloadsScannerHelper.formatScanSummary(scan, reply.downloadsFilterQuery, isAr)
            return OverlayTurnOutcome(text, summary, "Local", nextPendingAfterReply, DictationState())
        }
        if (reply.musicQuery != null) {
            val (ok, msg) = DeviceActionHelper.openMusic(context, reply.musicQuery, isAr)
            return OverlayTurnOutcome(text, msg, "Local", nextPendingAfterReply, DictationState(), openedExternalTarget = ok)
        }
        if (reply.openMusicOnly) {
            val (ok, msg) = DeviceActionHelper.openMusic(context, null, isAr)
            return OverlayTurnOutcome(text, msg, "Local", nextPendingAfterReply, DictationState(), openedExternalTarget = ok)
        }
        if (reply.websiteToOpen != null) {
            val (ok, msg) = DeviceActionHelper.openWebsite(context, reply.websiteToOpen, isAr)
            return OverlayTurnOutcome(text, msg, "Local", nextPendingAfterReply, DictationState(), openedExternalTarget = ok)
        }
        if (reply.appToLaunch != null) {
            val (ok, msg) = DeviceActionHelper.openAppByName(context, reply.appToLaunch, isAr)
            return OverlayTurnOutcome(text, msg, "Local", nextPendingAfterReply, DictationState(), openedExternalTarget = ok)
        }
        if (reply.webSearchQuery != null) {
            val (ok, msg) = DeviceActionHelper.performWebSearch(context, reply.webSearchQuery, isAr)
            return OverlayTurnOutcome(text, msg, "Local", nextPendingAfterReply, DictationState(), openedExternalTarget = ok)
        }
        if (reply.timerSeconds != null) {
            val (ok, msg) = DeviceActionHelper.setTimer(context, reply.timerSeconds, reply.timerLabel, isAr)
            return OverlayTurnOutcome(text, msg, "Local", nextPendingAfterReply, DictationState(), openedExternalTarget = ok)
        }
        if (reply.alarmHour != null && reply.alarmMinute != null) {
            val (ok, msg) = DeviceActionHelper.setAlarm(context, reply.alarmHour, reply.alarmMinute, reply.alarmLabel, isAr)
            return OverlayTurnOutcome(text, msg, "Local", nextPendingAfterReply, DictationState(), openedExternalTarget = ok)
        }
        if (reply.dialTarget != null) {
            val (ok, msg) = DeviceActionHelper.openDialer(context, reply.dialTarget, isAr)
            return OverlayTurnOutcome(text, msg, "Local", nextPendingAfterReply, DictationState(), openedExternalTarget = ok)
        }
        if (reply.smsTarget != null) {
            val (ok, msg) = DeviceActionHelper.openSms(context, reply.smsTarget, reply.smsBody, isAr)
            return OverlayTurnOutcome(text, msg, "Local", nextPendingAfterReply, DictationState(), openedExternalTarget = ok)
        }
        if (reply.shareText != null) {
            val (ok, msg) = DeviceActionHelper.shareText(context, reply.shareText, isAr)
            return OverlayTurnOutcome(text, msg, "Local", nextPendingAfterReply, DictationState(), openedExternalTarget = ok)
        }
        if (reply.handledByRule || reply.pendingAction != null || reply.clearPending) {
            return OverlayTurnOutcome(text, reply.text, reply.source, nextPendingAfterReply, DictationState(), reply.linkedNoteId)
        }

        // 4. Online API cascade if enabled/hybrid & online (respects private note guard & cloud privacy toggles!)
        val activeModel = modelManager.getModelFile(settings.activeModelFileName)
        val hasLocalModel = llmEngine.isReady || activeModel != null
        val effectiveMode = when {
            settings.aiRoutingMode != AiRoutingMode.LOCAL -> settings.aiRoutingMode
            settings.onlineModeEnabled -> AiRoutingMode.API
            else -> AiRoutingMode.LOCAL
        }
        val activeOnline = onlineProviders.filter { it.enabled && it.apiKey.isNotBlank() && it.modelName.isNotBlank() }
        if (activeOnline.isNotEmpty() &&
            HybridRouter.shouldEscalateToCloud(text, effectiveMode, hasLocalModel) &&
            NetworkUtils.isNetworkAvailable(context)
        ) {
            val allNotes = repository.getAllNotesSync()
            val relevant = MemoryAnalyzer.selectRelevantNotes(allNotes, text, limit = 5)
            if (relevant.none { it.isPrivate }) {
                val safeNotes = allNotes.filter { !it.isPrivate }
                val prompt = if (settings.cloudSendNotesContext) {
                    val memorySummary = MemoryAnalyzer.buildCompactMemoryContext(safeNotes)
                    val memoryBlock = relevant.joinToString("\n") { "- ${it.title} : ${it.content}" }.ifBlank { "Aucune." }
                    "Résumé fiches : $memorySummary\nFiches utiles :\n$memoryBlock\nQuestion : $text"
                } else {
                    "Question : $text"
                }
                val sys = "Tu es ${settings.assistantName}, un assistant vocal Android rapide et concis (1 à 3 phrases max). Style : ${settings.personalityStyle}."
                val cascade = OnlineAiClient.streamChatWithCascade(activeOnline, sys, prompt, enableTools = true) {}
                val success = cascade.success
                if (success != null) {
                    var linkedId = relevant.firstOrNull()?.id
                    var nextPending: PendingAction? = null
                    var lastToolReply: String? = null
                    for (tc in success.toolCalls) {
                        when (val act = OnlineAiClient.validateToolCall(tc, isArabic = isAr)) {
                            is ValidatedLlmAction.CreateNote -> {
                                linkedId = repository.saveNote(
                                    MemoNoteEntity(
                                        title = act.title,
                                        content = act.content,
                                        category = act.category,
                                        colorKey = DefaultCategories.colorKeyFor(act.category),
                                    )
                                )
                                lastToolReply = if (isAr) "تم حفظ « ${act.title} »." else "C’est noté dans « ${act.title} »."
                            }
                            is ValidatedLlmAction.CreateTimer -> {
                                DeviceActionHelper.setTimer(context, act.seconds, act.label, isAr)
                                lastToolReply = if (isAr) "تم ضبط المؤقت." else "Minuteur lancé."
                            }
                            is ValidatedLlmAction.CreateAlarm -> {
                                DeviceActionHelper.setAlarm(context, act.hour, act.minute, act.label, isAr)
                                lastToolReply = if (isAr) "تم ضبط المنبه." else "Alarme réglée."
                            }
                            is ValidatedLlmAction.SuggestReminder -> {
                                nextPending = PendingAction.ConfirmReminder(
                                    title = act.title,
                                    content = act.content,
                                    category = act.category,
                                    reminderAt = act.epochMillis,
                                    formattedDateFr = act.formattedDate,
                                )
                                lastToolReply = if (isAr) {
                                    "تأكيد التذكير « ${act.title} » في ${act.formattedDate}؟"
                                } else {
                                    "Confirmer le rappel « ${act.title} » pour ${act.formattedDate} ?"
                                }
                            }
                            null -> Unit
                        }
                    }
                    return OverlayTurnOutcome(
                        userText = text,
                        replyText = success.text.ifBlank { lastToolReply ?: if (isAr) "تم التنفيذ." else "C’est fait." },
                        source = if (isAr) "سحابة · ${success.providerName}" else "Cloud · ${success.providerName}",
                        nextPending = nextPending,
                        nextDictation = DictationState(),
                        linkedNoteId = linkedId,
                    )
                }
            }
        }

        // 5. Local LLM fallback if available/loaded
        if (hasLocalModel) {
            if (!llmEngine.isReady && activeModel != null) {
                val label = LocalModelCatalog.models.find { it.fileName == activeModel.name }?.displayName
                    ?: activeModel.name.removeSuffix(".litertlm")
                llmEngine.loadModel(activeModel, label)
            }
            if (llmEngine.isReady) {
                val sys = "Tu es ${settings.assistantName}, assistant vocal rapide et naturel. Réponds brièvement."
                val sb = StringBuilder()
                runCatching {
                    llmEngine.streamReply(text, sys, fastMode = settings.fastAnswerMode).collect { chunk ->
                        sb.append(chunk)
                    }
                }
                val answer = sb.toString().trim()
                if (answer.isNotEmpty()) {
                    return OverlayTurnOutcome(
                        userText = text,
                        replyText = answer,
                        source = llmEngine.activeDisplayName ?: "Local",
                        nextPending = null,
                        nextDictation = DictationState(),
                    )
                }
            }
        }

        return OverlayTurnOutcome(text, reply.text, reply.source, nextPendingAfterReply, DictationState(), reply.linkedNoteId)
    }
}
