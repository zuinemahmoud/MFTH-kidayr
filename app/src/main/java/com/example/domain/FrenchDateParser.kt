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
    private val DIACRITICS_REGEX = Regex("\\p{M}+")
    private val RELATIVE_HALF_HOUR = Regex("""\bdans\s+une\s+demi[\s-]heure\b""")
    private val RELATIVE_HALF_HOUR_CI = Regex("""\bdans\s+une\s+demi[\s-]heure\b""", RegexOption.IGNORE_CASE)
    private val RELATIVE_ONE_HOUR = Regex("""\bdans\s+(?:une|1)\s+heure\b""")
    private val RELATIVE_ONE_HOUR_CI = Regex("""\bdans\s+(?:une|1)\s+heure\b""", RegexOption.IGNORE_CASE)
    private val RELATIVE_AMOUNT = Regex("""\bdans\s+(\d{1,3})\s*(min(?:ute)?s?|h(?:eure)?s?|jours?)\b""")
    private val APRES_DEMAIN = Regex("""\bapres[\s-]demain\b""")
    private val APRES_DEMAIN_CI = Regex("""\bapr[eè]s[\s-]demain\b""", RegexOption.IGNORE_CASE)
    private val DEMAIN = Regex("""\bdemain\b""")
    private val DEMAIN_CI = Regex("""\bdemain\b""", RegexOption.IGNORE_CASE)
    private val AUJOURDHUI = Regex("""\baujourd[' ]?hui\b""")
    private val AUJOURDHUI_CI = Regex("""\baujourd['’ ]?hui\b""", RegexOption.IGNORE_CASE)
    private val CE_SOIR = Regex("""\bce\s+soir\b""")
    private val CE_SOIR_CI = Regex("""\bce\s+soir\b""", RegexOption.IGNORE_CASE)
    private val CET_APRES_MIDI = Regex("""\bcet\s+apres[\s-]midi\b""")
    private val CET_APRES_MIDI_CI = Regex("""\bcet\s+apr[eè]s[\s-]midi\b""", RegexOption.IGNORE_CASE)
    private val CE_MATIN = Regex("""\bce\s+matin\b""")
    private val CE_MATIN_CI = Regex("""\bce\s+matin\b""", RegexOption.IGNORE_CASE)
    private val NUMERIC_DATE = Regex("""\b(?:le\s+)?(\d{1,2})/(\d{1,2})(?:/(\d{2,4}))?\b""")
    private val MIDI = Regex("""\b(?:a\s+)?midi\b""")
    private val MIDI_CI = Regex("""\b(?:[àa]\s+)?midi\b""", RegexOption.IGNORE_CASE)
    private val MINUIT = Regex("""\b(?:a\s+)?minuit\b""")
    private val MINUIT_CI = Regex("""\b(?:[àa]\s+)?minuit\b""", RegexOption.IGNORE_CASE)
    private val TIME_REGEX = Regex("""\b(?:a|vers)\s+(\d{1,2})\s*(?:h|heures?|:)\s*(\d{1,2})?\b|\b(\d{1,2})\s*h\s*(\d{1,2})?\b""")
    private val TIME_CLEAN_CI = Regex("""\b(?:[àa]|vers)\s+\d{1,2}\s*(?:h|heures?|:)\s*\d{0,2}\b|\b\d{1,2}\s*h\s*\d{0,2}\b""", RegexOption.IGNORE_CASE)
    private val TRAILING_PREP_CI = Regex("""\s+(?:de|pour|à|a|le|la|les)\s*$""", RegexOption.IGNORE_CASE)
    private val LEADING_PREP_CI = Regex("""^(?:de|pour|que)\s+""", RegexOption.IGNORE_CASE)
    private val MULTI_SPACE = Regex("""\s{2,}""")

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
        when {
            RELATIVE_HALF_HOUR.containsMatchIn(normalized) -> {
                cal.add(Calendar.MINUTE, 30)
                cleaned = cleaned.replace(RELATIVE_HALF_HOUR_CI, "")
                return buildResult(cal.timeInMillis, nowMillis, cleaned)
            }
            RELATIVE_ONE_HOUR.containsMatchIn(normalized) -> {
                cal.add(Calendar.HOUR_OF_DAY, 1)
                cleaned = cleaned.replace(RELATIVE_ONE_HOUR_CI, "")
                return buildResult(cal.timeInMillis, nowMillis, cleaned)
            }
            else -> {
                RELATIVE_AMOUNT.find(normalized)?.let { match ->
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
            APRES_DEMAIN.containsMatchIn(normalized) -> {
                cal.add(Calendar.DAY_OF_YEAR, 2)
                dateMatched = true
                cleaned = cleaned.replace(APRES_DEMAIN_CI, "")
            }
            DEMAIN.containsMatchIn(normalized) -> {
                cal.add(Calendar.DAY_OF_YEAR, 1)
                dateMatched = true
                cleaned = cleaned.replace(DEMAIN_CI, "")
            }
            AUJOURDHUI.containsMatchIn(normalized) -> {
                dateMatched = true
                cleaned = cleaned.replace(AUJOURDHUI_CI, "")
            }
            CE_SOIR.containsMatchIn(normalized) -> {
                dateMatched = true
                hour = 19
                cleaned = cleaned.replace(CE_SOIR_CI, "")
            }
            CET_APRES_MIDI.containsMatchIn(normalized) -> {
                dateMatched = true
                hour = 15
                cleaned = cleaned.replace(CET_APRES_MIDI_CI, "")
            }
            CE_MATIN.containsMatchIn(normalized) -> {
                dateMatched = true
                hour = 9
                cleaned = cleaned.replace(CE_MATIN_CI, "")
            }
        }

        // Numeric date: "12/05" or "12/05/2027"
        if (!dateMatched) {
            NUMERIC_DATE.find(normalized)?.let { m ->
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
            MIDI.containsMatchIn(normalized) -> {
                hour = 12
                minute = 0
                timeMatched = true
                cleaned = cleaned.replace(MIDI_CI, "")
            }
            MINUIT.containsMatchIn(normalized) -> {
                hour = 0
                minute = 0
                timeMatched = true
                if (!dateMatched) cal.add(Calendar.DAY_OF_YEAR, 1)
                cleaned = cleaned.replace(MINUIT_CI, "")
            }
            else -> {
                TIME_REGEX.find(normalized)?.let { m ->
                    val hStr = m.groupValues[1].ifEmpty { m.groupValues[3] }
                    val minStr = m.groupValues[2].ifEmpty { m.groupValues[4] }
                    val parsedH = hStr.toIntOrNull()
                    val parsedMin = if (minStr.isEmpty()) 0 else minStr.toIntOrNull()
                    if (parsedH != null && parsedMin != null && parsedH in 0..23 && parsedMin in 0..59) {
                        hour = parsedH
                        minute = parsedMin
                        timeMatched = true
                        cleaned = cleaned.replace(TIME_CLEAN_CI, "")
                    }
                }
            }
        }

        if (!dateMatched && !timeMatched) {
            return parseArabic(original, nowMillis)
        }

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

    private fun parseArabic(original: String, nowMillis: Long): ParsedDateResult? {
        if (!original.any { it in '\u0600'..'\u06FF' }) return null
        val ar = original
            .replace('ة', 'ه')
            .replace('ى', 'ي')
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ً', ' ')
            .replace(Regex("[\\u064B-\\u0652]"), "")
        var cleaned = original
        val cal = Calendar.getInstance(LOCALE_FR).apply {
            timeInMillis = nowMillis
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val arHalfHour = Regex("""بعد\s+(?:نصف|نص)\s+ساع[هة]""")
        val arOneHour = Regex("""بعد\s+(?:ساع[هة]|1\s*ساع[هة])""")
        val arAmount = Regex("""بعد\s+(\d{1,3})\s*(دقيق[هة]|دقائق|دقايق|ساع[هة]|ساعات|يوم|ايام)""")

        when {
            arHalfHour.containsMatchIn(ar) -> {
                cal.add(Calendar.MINUTE, 30)
                cleaned = cleaned.replace(arHalfHour, "")
                return buildResult(cal.timeInMillis, nowMillis, cleaned)
            }
            arAmount.containsMatchIn(ar) -> {
                arAmount.find(ar)?.let { m ->
                    val amount = m.groupValues[1].toIntOrNull() ?: return@let
                    val unit = m.groupValues[2]
                    when {
                        unit.startsWith("دق") -> cal.add(Calendar.MINUTE, amount)
                        unit.startsWith("ساع") -> cal.add(Calendar.HOUR_OF_DAY, amount)
                        else -> cal.add(Calendar.DAY_OF_YEAR, amount)
                    }
                    cleaned = cleaned.replace(arAmount, "")
                    return buildResult(cal.timeInMillis, nowMillis, cleaned)
                }
            }
            arOneHour.containsMatchIn(ar) -> {
                cal.add(Calendar.HOUR_OF_DAY, 1)
                cleaned = cleaned.replace(arOneHour, "")
                return buildResult(cal.timeInMillis, nowMillis, cleaned)
            }
        }

        var dateMatched = false
        var timeMatched = false
        var hour = 9
        var minute = 0

        val arAfterTomorrow = Regex("""بعد\s+(?:غد|غدا|بكر[هة])""")
        val arTomorrow = Regex("""(?:غد|غدا|بكر[هة])""")
        val arToday = Regex("""اليوم""")

        when {
            arAfterTomorrow.containsMatchIn(ar) -> {
                cal.add(Calendar.DAY_OF_YEAR, 2)
                dateMatched = true
                cleaned = cleaned.replace(arAfterTomorrow, "")
            }
            arTomorrow.containsMatchIn(ar) -> {
                cal.add(Calendar.DAY_OF_YEAR, 1)
                dateMatched = true
                cleaned = cleaned.replace(Regex("""(?:غداً?|بكر[هة])"""), "")
            }
            arToday.containsMatchIn(ar) -> {
                dateMatched = true
                cleaned = cleaned.replace(arToday, "")
            }
        }

        val arTime = Regex("""(?:الساع[هة]\s*|ساع[هة]\s*)?(\d{1,2})\s*(?::|h|و)?\s*(\d{1,2})?\s*(صباحا|مساء|ظهرا)?""")
        val hasExplicitClock = Regex("""(?:الساع[هة]|ساع[هة]|\d{1,2}:\d{2})""").containsMatchIn(ar)
        if (hasExplicitClock) {
            arTime.find(ar)?.let { m ->
                val rawH = m.groupValues[1].toIntOrNull()
                val rawMin = m.groupValues[2].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
                val period = m.groupValues[3]
                if (rawH != null && rawH in 0..23 && rawMin in 0..59) {
                    hour = when {
                        period.startsWith("مسا") && rawH in 1..11 -> rawH + 12
                        period.startsWith("ظهر") && rawH in 1..11 -> rawH + 12
                        period.startsWith("صباح") && rawH == 12 -> 0
                        else -> rawH
                    }
                    minute = rawMin
                    timeMatched = true
                    cleaned = cleaned.replace(Regex("""(?:الساع[هة]\s*|ساع[هة]\s*)?\d{1,2}\s*(?::|h)?\s*\d{0,2}\s*(?:صباحاً?|مساءً?|ظهراً?)?"""), "")
                }
            }
        } else if (dateMatched) {
            when {
                ar.contains("مسا") -> {
                    hour = 19
                    cleaned = cleaned.replace(Regex("""مساءً?"""), "")
                }
                ar.contains("ظهر") -> {
                    hour = 12
                    cleaned = cleaned.replace(Regex("""ظهراً?"""), "")
                }
                ar.contains("صباح") -> {
                    hour = 9
                    cleaned = cleaned.replace(Regex("""صباحاً?"""), "")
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
        val finalCleaned = cleaned
            .replace(Regex("""^(?:بـ?|عن|ان|ل)\s+"""), "")
            .replace(MULTI_SPACE, " ")
            .trim(' ', ',', '،', ':', ';', '-', '«', '»')
        return buildResult(cal.timeInMillis, nowMillis, finalCleaned)
    }

    private fun buildResult(epochMillis: Long, nowMillis: Long, rawCleaned: String): ParsedDateResult {
        val cleaned = rawCleaned
            .replace(TRAILING_PREP_CI, "")
            .replace(LEADING_PREP_CI, "")
            .replace(MULTI_SPACE, " ")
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

    fun formatArabicDateTime(epochMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val localeAr = Locale.forLanguageTag("ar")
        val nowCal = Calendar.getInstance(localeAr).apply { timeInMillis = nowMillis }
        val targetCal = Calendar.getInstance(localeAr).apply { timeInMillis = epochMillis }
        val timeStr = String.format(
            Locale.US,
            "%02d:%02d",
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
            0 -> "اليوم الساعة $timeStr"
            1 -> "غداً الساعة $timeStr"
            2 -> "بعد غد الساعة $timeStr"
            else -> {
                val dateFmt = SimpleDateFormat("EEEE d MMMM", localeAr)
                "${dateFmt.format(Date(epochMillis))} الساعة $timeStr"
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
            .replace(DIACRITICS_REGEX, "")
}
