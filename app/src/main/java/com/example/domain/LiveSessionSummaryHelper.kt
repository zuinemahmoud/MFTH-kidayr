package com.example.domain

import com.example.data.DefaultCategories
import com.example.data.MemoNoteEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Generates a structured, offline summary note for Fiches when a Live Voice
 * conversation session finishes with one or more exchanges.
 */
object LiveSessionSummaryHelper {

    private val ACTION_TRIGGER_REGEX = Regex(
        """(?i)(?:\b(?:penser à|pense à|il faut|faut que|je dois|on doit|n'oublie pas|oublie pas|acheter|préparer|appeler|envoyer|prendre rdv|rendez-vous|vérifier)\b|(?:يجب أن|لا تنس|لازم|شراء|اتصل|موعد|تجهيز|تحضير|تذكير ب))"""
    )

    fun buildSummaryNote(
        turns: List<Pair<String, String>>,
        isArabic: Boolean,
        assistantName: String,
        hasPrivateTurn: Boolean = false,
        timestampMs: Long = System.currentTimeMillis(),
    ): MemoNoteEntity? {
        val cleanTurns = turns
            .map { (u, a) -> u.trim() to a.trim() }
            .filter { (u, a) -> u.isNotEmpty() || a.isNotEmpty() }
        if (cleanTurns.isEmpty()) return null

        val timeLabel = SimpleDateFormat("HH:mm", Locale.US).format(Date(timestampMs))
        val cleanAssistant = assistantName.trim().ifBlank { if (isArabic) "ميمو" else "Mémo" }

        val title = if (isArabic) {
            "جلسة صوتية · $timeLabel"
        } else {
            "Session vocale · $timeLabel"
        }

        val extractedTasks = linkedSetOf<String>()
        for ((userText, _) in cleanTurns) {
            val trimmed = userText.replace("\n", " ").trim()
            if (trimmed.length in 4..140 && ACTION_TRIGGER_REGEX.containsMatchIn(trimmed)) {
                extractedTasks.add(trimmed)
            }
        }

        val sb = StringBuilder()
        if (isArabic) {
            sb.append("${cleanTurns.size} تبادل(ات) مع $cleanAssistant")
        } else {
            sb.append("${cleanTurns.size} échange(s) avec $cleanAssistant")
        }

        if (extractedTasks.isNotEmpty()) {
            sb.append("\n\n")
            sb.append(if (isArabic) "نقاط للمتابعة :" else "À retenir / actions :")
            extractedTasks.take(5).forEach { task ->
                sb.append("\n- [ ] $task")
            }
        }

        sb.append("\n\n")
        sb.append(if (isArabic) "أبرز ما دار في الجلسة :" else "Moments clés :")
        cleanTurns.takeLast(6).forEach { (userText, replyText) ->
            val userShort = userText.replace("\n", " ").take(110)
            val replyShort = replyText.replace("\n", " ").take(150)
            when {
                userShort.isNotEmpty() && replyShort.isNotEmpty() ->
                    sb.append("\n• « $userShort » → $replyShort")
                userShort.isNotEmpty() ->
                    sb.append("\n• « $userShort »")
                else ->
                    sb.append("\n• $replyShort")
            }
        }

        val category = if (extractedTasks.isNotEmpty()) "Tâches" else "Idées"
        val tags = if (isArabic) "جلسة-صوتية, ملخص" else "session-live, résumé"

        return MemoNoteEntity(
            title = title,
            content = sb.toString().trim(),
            category = category,
            tags = tags,
            createdAt = timestampMs,
            updatedAt = timestampMs,
            isPrivate = hasPrivateTurn,
            colorKey = DefaultCategories.colorKeyFor(category),
        )
    }
}
