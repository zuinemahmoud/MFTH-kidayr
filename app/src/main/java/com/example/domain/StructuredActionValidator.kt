package com.example.domain

import org.json.JSONObject

sealed class ValidatedLlmAction {
    data class CreateNote(val title: String, val content: String, val category: String) : ValidatedLlmAction()
    data class CreateTimer(val seconds: Int, val label: String?) : ValidatedLlmAction()
    data class CreateAlarm(val hour: Int, val minute: Int, val label: String?) : ValidatedLlmAction()
    data class SuggestReminder(
        val title: String,
        val content: String,
        val category: String,
        val epochMillis: Long,
        val formattedDate: String,
    ) : ValidatedLlmAction()
}

data class ParsedStructuredReply(
    val cleanSpokenText: String,
    val action: ValidatedLlmAction?,
    val rejectedReason: String? = null,
)

/**
 * Extracts and strictly validates an optional structured <action>{...}</action> JSON block
 * emitted by a local or cloud LLM before ANY device or database action can run.
 */
object StructuredActionValidator {
    private val ACTION_TAG_REGEX = Regex("""<action>\s*(\{[\s\S]*?\})\s*</action>""", RegexOption.IGNORE_CASE)
    private val ALLOWED_CATEGORIES = setOf("Achats", "Rendez-vous", "Personnes", "Tâches", "Idées", "Divers")

    fun parseAndValidate(
        rawReply: String,
        nowMillis: Long = System.currentTimeMillis(),
        isArabic: Boolean = false,
    ): ParsedStructuredReply {
        val match = ACTION_TAG_REGEX.find(rawReply)
            ?: return ParsedStructuredReply(cleanSpokenText = rawReply.trim(), action = null)

        val cleanText = rawReply.replace(ACTION_TAG_REGEX, " ")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
        val jsonStr = match.groupValues[1].trim()

        return runCatching {
            val obj = JSONObject(jsonStr)
            when (obj.optString("type").trim().lowercase()) {
                "note" -> {
                    val content = obj.optString("content").trim().take(2000)
                    val title = obj.optString("title").trim().take(80)
                        .ifBlank { content.take(40).trim() }
                    if (content.isBlank() || title.isBlank()) {
                        return@runCatching ParsedStructuredReply(cleanText, null, "Note vide ignorée")
                    }
                    val rawCat = obj.optString("category").trim()
                    val category = ALLOWED_CATEGORIES.firstOrNull { it.equals(rawCat, ignoreCase = true) } ?: "Divers"
                    ParsedStructuredReply(cleanText, ValidatedLlmAction.CreateNote(title, content, category))
                }

                "timer" -> {
                    val seconds = obj.optInt("seconds", -1)
                    if (seconds !in 1..86_400) {
                        return@runCatching ParsedStructuredReply(cleanText, null, "Durée minuteur hors limites")
                    }
                    val label = obj.optString("label").trim().take(60).ifBlank { null }
                    ParsedStructuredReply(cleanText, ValidatedLlmAction.CreateTimer(seconds, label))
                }

                "alarm" -> {
                    val hour = obj.optInt("hour", -1)
                    val minute = obj.optInt("minute", -1)
                    if (hour !in 0..23 || minute !in 0..59) {
                        return@runCatching ParsedStructuredReply(cleanText, null, "Heure d’alarme invalide")
                    }
                    val label = obj.optString("label").trim().take(60).ifBlank { null }
                    ParsedStructuredReply(cleanText, ValidatedLlmAction.CreateAlarm(hour, minute, label))
                }

                "reminder" -> {
                    val dateExpr = obj.optString("when").trim()
                    val content = obj.optString("content").trim().take(500)
                    if (dateExpr.isBlank() || content.isBlank()) {
                        return@runCatching ParsedStructuredReply(cleanText, null, "Rappel incomplet")
                    }
                    val parsedDate = FrenchDateParser.parse(dateExpr, nowMillis)
                        ?: return@runCatching ParsedStructuredReply(cleanText, null, "Date de rappel non reconnue")
                    if (parsedDate.epochMillis <= nowMillis) {
                        return@runCatching ParsedStructuredReply(cleanText, null, "Date de rappel dans le passé")
                    }
                    val title = obj.optString("title").trim().take(80).ifBlank { content.take(40).trim() }
                    val rawCat = obj.optString("category").trim()
                    val category = ALLOWED_CATEGORIES.firstOrNull { it.equals(rawCat, ignoreCase = true) } ?: "Rendez-vous"
                    val formatted = if (isArabic) {
                        FrenchDateParser.formatArabicDateTime(parsedDate.epochMillis, nowMillis)
                    } else {
                        parsedDate.formattedFr
                    }
                    ParsedStructuredReply(
                        cleanText,
                        ValidatedLlmAction.SuggestReminder(title, content, category, parsedDate.epochMillis, formatted),
                    )
                }

                else -> ParsedStructuredReply(cleanText, null, "Type d’action inconnu")
            }
        }.getOrElse {
            ParsedStructuredReply(cleanText, null, "JSON d’action invalide")
        }
    }
}
