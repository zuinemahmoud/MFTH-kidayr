package com.example.voice

import java.util.Locale

/**
 * Normalizes assistant replies strictly for spoken TTS output without mutating
 * the rich text displayed in chat bubbles.
 *
 * Strips Markdown, code blocks, URLs, emojis, and decorative symbols, and renders
 * numeric dates and times in natural spoken French or Arabic.
 */
object SpeechTextNormalizer {

    private val FENCED_CODE_REGEX = Regex("```[\\s\\S]*?```")
    private val MARKDOWN_LINK_REGEX = Regex("\\[([^\\]]+)]\\((https?://[^)\\s]+)\\)")
    private val RAW_URL_REGEX = Regex("https?://\\S+|www\\.\\S+", RegexOption.IGNORE_CASE)
    private val INLINE_CODE_REGEX = Regex("`([^`]+)`")
    private val HEADING_PREFIX_REGEX = Regex("(?m)^\\s*#{1,6}\\s*")
    private val QUOTE_PREFIX_REGEX = Regex("(?m)^\\s*>\\s*")
    private val LIST_BULLET_REGEX = Regex("(?m)^\\s*(?:[-*+•]|\\d+[.)])\\s+")
    private val MARKDOWN_CHARS_REGEX = Regex("[*_~`#|]+")
    private val ARROW_REGEX = Regex("\\s*(?:->|=>|→|⇒)\\s*")

    // ISO date: 2027-01-15
    private val ISO_DATE_REGEX = Regex("\\b(20\\d{2})-(0?[1-9]|1[0-2])-(0?[1-9]|[12]\\d|3[01])\\b")
    // Numeric date: 15/01/2027 or 15/01
    private val SLASH_DATE_REGEX = Regex("\\b(0?[1-9]|[12]\\d|3[01])/(0?[1-9]|1[0-2])(?:/(20\\d{2}))?\\b")
    // Time: 14:30, 09:00, 14h30, 9h
    private val TIME_COLON_REGEX = Regex("\\b([01]?\\d|2[0-3]):([0-5]\\d)\\b")
    private val TIME_FR_H_REGEX = Regex("\\b([01]?\\d|2[0-3])\\s*[hH]\\s*([0-5]\\d)?\\b")

    private val MULTI_SPACE_REGEX = Regex("[ \\t]{2,}")
    private val MULTI_DOT_REGEX = Regex("\\.{2,}")
    private val SPACE_BEFORE_PUNCT_REGEX = Regex("\\s+([,.!?;:،؛؟])")

    private val FRENCH_MONTHS = arrayOf(
        "", "janvier", "février", "mars", "avril", "mai", "juin",
        "juillet", "août", "septembre", "octobre", "novembre", "décembre",
    )

    private val ARABIC_MONTHS = arrayOf(
        "", "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
        "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر",
    )

    fun cleanForSpeech(
        rawText: String,
        isArabic: Boolean,
        newlineReplacement: String = ". ",
    ): String {
        if (rawText.isBlank()) return ""
        val containsAr = isArabic || rawText.any { it in '\u0600'..'\u06FF' }

        var s = rawText
            .replace(FENCED_CODE_REGEX, if (containsAr) " مقطع برمجي " else " un bloc de code ")
            .replace(MARKDOWN_LINK_REGEX) { it.groupValues[1] }
            .replace(RAW_URL_REGEX, if (containsAr) " رابط " else " un lien ")
            .replace(INLINE_CODE_REGEX) { it.groupValues[1] }
            .replace(HEADING_PREFIX_REGEX, "")
            .replace(QUOTE_PREFIX_REGEX, "")
            .replace(LIST_BULLET_REGEX, "")
            .replace(ARROW_REGEX, ", ")
            .replace(MARKDOWN_CHARS_REGEX, "")

        // Remove emojis and non-speech pictographs safely by Unicode code point
        s = stripEmojisAndPictographs(s)

        // Naturalize dates before times
        s = s.replace(ISO_DATE_REGEX) { m ->
            val year = m.groupValues[1].toIntOrNull()
            val month = m.groupValues[2].toIntOrNull() ?: 0
            val day = m.groupValues[3].toIntOrNull() ?: 0
            formatSpokenDate(day, month, year, containsAr)
        }
        s = s.replace(SLASH_DATE_REGEX) { m ->
            val day = m.groupValues[1].toIntOrNull() ?: 0
            val month = m.groupValues[2].toIntOrNull() ?: 0
            val year = m.groupValues[3].toIntOrNull()
            formatSpokenDate(day, month, year, containsAr)
        }

        // Naturalize times
        s = s.replace(TIME_COLON_REGEX) { m ->
            val hour = m.groupValues[1].toIntOrNull() ?: 0
            val min = m.groupValues[2].toIntOrNull() ?: 0
            formatSpokenTime(hour, min, containsAr)
        }
        s = s.replace(TIME_FR_H_REGEX) { m ->
            val hour = m.groupValues[1].toIntOrNull() ?: 0
            val min = m.groupValues[2].toIntOrNull() ?: 0
            formatSpokenTime(hour, min, containsAr)
        }
        if (containsAr) {
            s = s.replace("الساعة الساعة", "الساعة")
        }

        // Naturalize common symbols
        s = s
            .replace("%", if (containsAr) " بالمئة" else " pour cent")
            .replace("€", if (containsAr) " يورو" else " euros")
            .replace("$", if (containsAr) " دولار" else " dollars")
            .replace("&", if (containsAr) " و " else " et ")
            .replace("•", "")
            .replace("«", "")
            .replace("»", "")
            .replace("\r\n", "\n")
            .replace("\n", newlineReplacement)
            .replace(MULTI_DOT_REGEX, ".")
            .replace(SPACE_BEFORE_PUNCT_REGEX) { it.groupValues[1] }
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()

        // Drop leading punctuation left after stripping bullets/emojis
        s = s.trimStart('.', ',', ';', ':', '!', '?', ' ', '،', '؛')
        return s.trim()
    }

    private fun formatSpokenDate(day: Int, month: Int, year: Int?, isArabic: Boolean): String {
        if (month !in 1..12 || day !in 1..31) return ""
        return if (isArabic) {
            val monthName = ARABIC_MONTHS[month]
            if (year != null) "$day $monthName $year" else "$day $monthName"
        } else {
            val monthName = FRENCH_MONTHS[month]
            val dayLabel = if (day == 1) "1er" else day.toString()
            if (year != null) "le $dayLabel $monthName $year" else "le $dayLabel $monthName"
        }
    }

    private fun formatSpokenTime(hour: Int, minute: Int, isArabic: Boolean): String {
        if (isArabic) {
            return if (minute == 0) {
                "الساعة $hour"
            } else {
                "الساعة $hour و$minute دقيقة"
            }
        }
        return when {
            hour == 0 && minute == 0 -> "minuit"
            hour == 0 -> String.format(Locale.FRANCE, "minuit %d", minute)
            hour == 12 && minute == 0 -> "midi"
            hour == 12 -> String.format(Locale.FRANCE, "midi %d", minute)
            minute == 0 -> if (hour == 1) "1 heure" else "$hour heures"
            else -> if (hour == 1) "1 heure $minute" else "$hour heures $minute"
        }
    }

    private fun stripEmojisAndPictographs(input: String): String {
        val sb = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val cp = input.codePointAt(i)
            val charCount = Character.charCount(cp)
            val isEmojiOrSymbol =
                cp in 0x1F000..0x1FAFF ||
                    cp in 0x2600..0x27BF ||
                    cp in 0x2B00..0x2BFF ||
                    cp in 0x2300..0x23FF ||
                    cp in 0x2190..0x21FF ||
                    cp == 0x200D ||
                    cp in 0xFE0E..0xFE0F ||
                    cp in 0x20E3..0x20E3 ||
                    cp in 0xE0020..0xE007F
            if (!isEmojiOrSymbol) {
                sb.appendCodePoint(cp)
            }
            i += charCount
        }
        return sb.toString()
    }
}
