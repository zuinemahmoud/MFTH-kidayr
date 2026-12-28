package com.example.domain

import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class ParsedDateResult(
    val epochMillis: Long,
    val formattedFr: String,
    val cleanedText: String,
)

object FrenchDateParser {
    private val LOCALE_FR = Locale.FRANCE

    private val WEEKDAYS = mapOf(
        "lundi" to Calendar.MONDAY,
        "mardi" to Calendar.TUESDAY,
        "mercredi" to Calendar.WEDNESDAY,
        "jeudi" to Calendar.THURSDAY,
        "vendredi" to Calendar.FRIDAY,
        "samedi" to Calendar.SATURDAY,
        "dimanche" to Calendar.SUNDAY,
    )

    private val MONTHS = mapOf(
        "janvier" to Calendar.JANUARY,
        "fevrier" to Calendar.FEBRUARY,
        "mars" to Calendar.MARCH,
        "avril" to Calendar.APRIL,
        "mai" to Calendar.MAY,
        "juin" to Calendar.JUNE,
        "juillet" to Calendar.JULY,
        "aout" to Calendar.AUGUST,
        "septembre" to Calendar.SEPTEMBER,
        "octobre" to Calendar.OCTOBER,
        "novembre" to Calendar.NOVEMBER,
        "decembre" to Calendar.DECEMBER,
    )

    fun parse(input: String, nowMillis: Long = System.currentTimeMillis()): ParsedDateResult? {
        val original = input.trim()
        val normalized = normalize(original)
        var cleaned = original
        val cal = Calendar.getInstance(LOCALE_FR).apply {
            timeInMillis = nowMillis
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        // 1. Relative durations: "dans 10 minutes", "dans 2 heures", "dans une demi-heure"
        val relativeHalfHour = Regex("""\bdans\s+une\s+demi[\s-]heure\b""")
        val relativeOneHour = Regex("""\bdans\s+(?:une|1)\s+heure\b""")
        val relativeRegex = Regex("""\bdans\s+(\d{1,3})\s*(min(?:ute)?s?|h(?:eure)?s?|jours?)\b""")

        when {
            relativeHalfHour.containsMatchIn(normalized) -> {
                cal.add(Calendar.MINUTE, 30)
                cleaned = cleaned.replace(Regex("""\bdans\s+une\s+demi[\s-]heure\b""", RegexOption.IGNORE_CASE), "")
                return buildResult(cal.timeInMillis, nowMillis, cleaned)
            }
            relativeOneHour.containsMatchIn(normalized) -> {
                cal.add(Calendar.HOUR_OF_DAY, 1)
                cleaned = cleaned.replace(Regex("""\bdans\s+(?:une|1)\s+heure\b""", RegexOption.IGNORE_CASE), "")
                return buildResult(cal.timeInMillis, nowMillis, cleaned)
            }
            else -> {
                relativeRegex.find(normalized)?.let { match ->
                    val amount = match.groupValues[1].toIntOrNull() ?: return@let
                    val unit = match.groupValues[2]
                    when {
                        unit.startsWith("min") -> cal.add(Calendar.MINUTE, amount)
                        unit.startsWith("h") -> cal.add(Calendar.HOUR_OF_DAY, amount)
                        unit.startsWith("jour") -> cal.add(Calendar.DAY_OF_YEAR, amount)
                    }
                    cleaned = cleaned.replace(
                        Regex("""\bdans\s+$amount\s*(?:min(?:ute)?s?|h(?:eure)?s?|jours?)\b""", RegexOption.IGNORE_CASE),
                        ""
                    )
                    return buildResult(cal.timeInMillis, nowMillis, cleaned)
                }
            }
        }

        var dateMatched = false
        var timeMatched = false
        var hour = 9
        var minute = 0

        // 2. Date expressions
        when {
            Regex("""\bapres[\s-]demain\b""").containsMatchIn(normalized) -> {
                cal.add(Calendar.DAY_OF_YEAR, 2)
                dateMatched = true
                cleaned = cleaned.replace(Regex("""\bapr[eè]s[\s-]demain\b""", RegexOption.IGNORE_CASE), "")
            }
            Regex("""\bdemain\b""").containsMatchIn(normalized) -> {
                cal.add(Calendar.DAY_OF_YEAR, 1)
                dateMatched = true
                cleaned = cleaned.replace(Regex("""\bdemain\b""", RegexOption.IGNORE_CASE), "")
            }
            Regex("""\baujourd[' ]?hui\b""").containsMatchIn(normalized) -> {
                dateMatched = true
                cleaned = cleaned.replace(Regex("""\baujourd['’ ]?hui\b""", RegexOption.IGNORE_CASE), "")
            }
            Regex("""\bce\s+soir\b""").containsMatchIn(normalized) -> {
                dateMatched = true
                hour = 19
                cleaned = cleaned.replace(Regex("""\bce\s+soir\b""", RegexOption.IGNORE_CASE), "")
            }
            Regex("""\bcet\s+apres[\s-]midi\b""").containsMatchIn(normalized) -> {
                dateMatched = true
                hour = 15
                cleaned = cleaned.replace(Regex("""\bcet\s+apr[eè]s[\s-]midi\b""", RegexOption.IGNORE_CASE), "")
            }
            Regex("""\bce\s+matin\b""").containsMatchIn(normalized) -> {
                dateMatched = true
                hour = 9
                cleaned = cleaned.replace(Regex("""\bce\s+matin\b""", RegexOption.IGNORE_CASE), "")
            }
        }

        // Numeric date: "12/05" or "12/05/2027"
        if (!dateMatched) {
            Regex("""\b(?:le\s+)?(\d{1,2})/(\d{1,2})(?:/(\d{2,4}))?\b""").find(normalized)?.let { m ->
                val day = m.groupValues[1].toIntOrNull()
                val month = m.groupValues[2].toIntOrNull()
                val yearRaw = m.groupValues[3].toIntOrNull()
                if (day != null && month != null && day in 1..31 && month in 1..12) {
                    val targetYear = when {
                        yearRaw == null -> cal.get(Calendar.YEAR)
                        yearRaw < 100 -> 2000 + yearRaw
                        else -> yearRaw
                    }
                    cal.set(Calendar.YEAR, targetYear)
                    cal.set(Calendar.MONTH, month - 1)
                    cal.set(Calendar.DAY_OF_MONTH, day)
                    if (yearRaw == null && cal.timeInMillis <= nowMillis) {
                        cal.add(Calendar.YEAR, 1)
                    }
                    dateMatched = true
                    cleaned = cleaned.replace(Regex("""\b(?:le\s+)?${m.groupValues[1]}/${m.groupValues[2]}(?:/\d{2,4})?\b""", RegexOption.IGNORE_CASE), "")
                }
            }
        }

        // Month name date: "le 3 janvier"
        if (!dateMatched) {
            val monthNames = MONTHS.keys.joinToString("|")
            Regex("""\b(?:le\s+)?(\d{1,2})(?:er)?\s+($monthNames)(?:\s+(\d{4}))?\b""").find(normalized)?.let { m ->
                val day = m.groupValues[1].toIntOrNull() ?: return@let
                val monthIdx = MONTHS[m.groupValues[2]] ?: return@let
                val yearRaw = m.groupValues[3].toIntOrNull()
                if (day in 1..31) {
                    cal.set(Calendar.MONTH, monthIdx)
                    cal.set(Calendar.DAY_OF_MONTH, day)
                    if (yearRaw != null) {
                        cal.set(Calendar.YEAR, yearRaw)
                    } else if (cal.timeInMillis <= nowMillis) {
                        cal.add(Calendar.YEAR, 1)
                    }
                    dateMatched = true
                    cleaned = cleaned.replace(Regex("""\b(?:le\s+)?\d{1,2}(?:er)?\s+[a-zA-ZéèêëàâîïôûùçÉÈÊËÀÂÎÏÔÛÙÇ]+(?:\s+\d{4})?\b"""), "")
                }
            }
        }

        // Weekday: "lundi", "mardi prochain"
        if (!dateMatched) {
            for ((name, dow) in WEEKDAYS) {
                val pattern = Regex("""\b(?:le\s+)?$name(?:\s+prochain)?\b""")
                if (pattern.containsMatchIn(normalized)) {
                    val todayDow = cal.get(Calendar.DAY_OF_WEEK)
                    var daysAhead = (dow - todayDow + 7) % 7
                    if (daysAhead == 0) daysAhead = 7
                    cal.add(Calendar.DAY_OF_YEAR, daysAhead)
                    dateMatched = true
                    cleaned = cleaned.replace(Regex("""\b(?:le\s+)?$name(?:\s+prochain)?\b""", RegexOption.IGNORE_CASE), "")
                    break
                }
            }
        }

        // 3. Time expressions
        when {
            Regex("""\b(?:a\s+)?midi\b""").containsMatchIn(normalized) -> {
                hour = 12
                minute = 0
                timeMatched = true
                cleaned = cleaned.replace(Regex("""\b(?:[àa]\s+)?midi\b""", RegexOption.IGNORE_CASE), "")
            }
            Regex("""\b(?:a\s+)?minuit\b""").containsMatchIn(normalized) -> {
                hour = 0
                minute = 0
                timeMatched = true
                if (!dateMatched) cal.add(Calendar.DAY_OF_YEAR, 1)
                cleaned = cleaned.replace(Regex("""\b(?:[àa]\s+)?minuit\b""", RegexOption.IGNORE_CASE), "")
            }
            else -> {
                val timeRegex = Regex("""\b(?:a|vers)\s+(\d{1,2})\s*(?:h|heures?|:)\s*(\d{1,2})?\b|\b(\d{1,2})\s*h\s*(\d{1,2})?\b""")
                timeRegex.find(normalized)?.let { m ->
                    val hStr = m.groupValues[1].ifEmpty { m.groupValues[3] }
                    val minStr = m.groupValues[2].ifEmpty { m.groupValues[4] }
                    val parsedH = hStr.toIntOrNull()
                    val parsedMin = if (minStr.isEmpty()) 0 else minStr.toIntOrNull()
                    if (parsedH != null && parsedMin != null && parsedH in 0..23 && parsedMin in 0..59) {
                        hour = parsedH
                        minute = parsedMin
                        timeMatched = true
                        cleaned = cleaned.replace(
                            Regex("""\b(?:[àa]|vers)\s+\d{1,2}\s*(?:h|heures?|:)\s*\d{0,2}\b|\b\d{1,2}\s*h\s*\d{0,2}\b""", RegexOption.IGNORE_CASE),
                            ""
                        )
                    }
                }
            }
        }

        if (!dateMatched && !timeMatched) return null

        cal.set(Calendar.HOUR_OF_DAY, hour)
        cal.set(Calendar.MINUTE, minute)
        if (!dateMatched && cal.timeInMillis <= nowMillis) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        if (dateMatched && !timeMatched && cal.timeInMillis <= nowMillis) {
            cal.add(Calendar.HOUR_OF_DAY, 1)
        }

        return buildResult(cal.timeInMillis, nowMillis, cleaned)
    }

    private fun buildResult(epochMillis: Long, nowMillis: Long, rawCleaned: String): ParsedDateResult {
        val cleaned = rawCleaned
            .replace(Regex("""\s+(?:de|pour|à|a|le|la|les)\s*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""^(?:de|pour|que)\s+""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim(' ', ',', ':', ';', '-', '«', '»')
        return ParsedDateResult(
            epochMillis = epochMillis,
            formattedFr = formatFrenchDateTime(epochMillis, nowMillis),
            cleanedText = cleaned,
        )
    }

    fun formatFrenchDateTime(epochMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val nowCal = Calendar.getInstance(LOCALE_FR).apply { timeInMillis = nowMillis }
        val targetCal = Calendar.getInstance(LOCALE_FR).apply { timeInMillis = epochMillis }
        val timeStr = String.format(
            LOCALE_FR,
            "%dh%02d",
            targetCal.get(Calendar.HOUR_OF_DAY),
            targetCal.get(Calendar.MINUTE),
        )

        val sameYear = nowCal.get(Calendar.YEAR) == targetCal.get(Calendar.YEAR)
        val dayDiff = if (sameYear) {
            targetCal.get(Calendar.DAY_OF_YEAR) - nowCal.get(Calendar.DAY_OF_YEAR)
        } else {
            999
        }

        return when (dayDiff) {
            0 -> "aujourd’hui à $timeStr"
            1 -> "demain à $timeStr"
            2 -> "après-demain à $timeStr"
            else -> {
                val dateFmt = SimpleDateFormat("EEEE d MMMM", LOCALE_FR)
                "${dateFmt.format(Date(epochMillis))} à $timeStr"
            }
        }
    }

    fun formatShortDate(epochMillis: Long): String {
        val fmt = SimpleDateFormat("dd/MM/yyyy 'à' HH:mm", LOCALE_FR)
        return fmt.format(Date(epochMillis))
    }

    fun formatDayMonth(epochMillis: Long): String {
        val fmt = SimpleDateFormat("dd/MM/yyyy", LOCALE_FR)
        return fmt.format(Date(epochMillis))
    }

    fun normalize(input: String): String =
        Normalizer.normalize(input.lowercase(LOCALE_FR), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
}
