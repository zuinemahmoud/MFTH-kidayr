package com.example.domain

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class ChecklistItem(
    val lineIndex: Int,
    val text: String,
    val isChecked: Boolean,
    val dueDateIso: String? = null,
) {
    val dueDateMs: Long?
        get() = ChecklistHelper.parseIsoDateToMillis(dueDateIso)
}

/**
 * Pure Kotlin helper for markdown-style interactive checklists and dated plans
 * stored inside note content (100% backwards-compatible with plain notes):
 * "- [ ] Acheter du pain"
 * "- [ ] Réserver billet @2027-01-20"
 * "- [x] Lait"
 */
object ChecklistHelper {
    private val CHECK_REGEX = Regex("""^[-*•]\s*\[([ xX])]\s*(.*)$""")
    private val DUE_DATE_REGEX = Regex("""\s*@(\d{4}-\d{2}-\d{2})\s*$""")

    fun hasChecklist(content: String): Boolean =
        content.lineSequence().any { CHECK_REGEX.matches(it.trim()) }

    fun parseItems(content: String): List<ChecklistItem> {
        val result = mutableListOf<ChecklistItem>()
        content.lines().forEachIndexed { index, raw ->
            val match = CHECK_REGEX.matchEntire(raw.trim()) ?: return@forEachIndexed
            val checked = match.groupValues[1].equals("x", ignoreCase = true)
            val rawBody = match.groupValues[2].trim()
            val dateMatch = DUE_DATE_REGEX.find(rawBody)
            val dueIso = dateMatch?.groupValues?.get(1)?.takeIf { parseIsoDateToMillis(it) != null }
            val text = if (dueIso != null && dateMatch != null) {
                rawBody.removeRange(dateMatch.range).trim()
            } else {
                rawBody
            }
            if (text.isNotEmpty()) {
                result.add(
                    ChecklistItem(
                        lineIndex = index,
                        text = text,
                        isChecked = checked,
                        dueDateIso = dueIso,
                    )
                )
            }
        }
        return result
    }

    fun formatStepLine(text: String, isChecked: Boolean, dueDateIso: String? = null): String {
        val box = if (isChecked) "[x]" else "[ ]"
        val cleanDate = dueDateIso?.trim()?.takeIf { parseIsoDateToMillis(it) != null }
        return if (cleanDate != null) "- $box ${text.trim()} @$cleanDate" else "- $box ${text.trim()}"
    }

    fun toggleItemAt(content: String, lineIndex: Int): String {
        val lines = content.lines().toMutableList()
        if (lineIndex !in lines.indices) return content
        val raw = lines[lineIndex].trim()
        val match = CHECK_REGEX.matchEntire(raw) ?: return content
        val nowChecked = !match.groupValues[1].equals("x", ignoreCase = true)
        val rawBody = match.groupValues[2].trim()
        lines[lineIndex] = if (nowChecked) "- [x] $rawBody" else "- [ ] $rawBody"
        return lines.joinToString("\n")
    }

    fun setItemDueDate(content: String, lineIndex: Int, dueDateIso: String?): String {
        val lines = content.lines().toMutableList()
        if (lineIndex !in lines.indices) return content
        val raw = lines[lineIndex].trim()
        val match = CHECK_REGEX.matchEntire(raw) ?: return content
        val isChecked = match.groupValues[1].equals("x", ignoreCase = true)
        val rawBody = match.groupValues[2].trim()
        val dateMatch = DUE_DATE_REGEX.find(rawBody)
        val text = if (dateMatch != null) rawBody.removeRange(dateMatch.range).trim() else rawBody
        lines[lineIndex] = formatStepLine(text = text, isChecked = isChecked, dueDateIso = dueDateIso)
        return lines.joinToString("\n")
    }

    fun removeItemAt(content: String, lineIndex: Int): String {
        val lines = content.lines().toMutableList()
        if (lineIndex !in lines.indices) return content
        lines.removeAt(lineIndex)
        return lines.joinToString("\n")
    }

    fun addItem(content: String, itemText: String, dueDateIso: String? = null): String {
        val clean = itemText.trim()
        if (clean.isEmpty()) return content
        val line = formatStepLine(text = clean, isChecked = false, dueDateIso = dueDateIso)
        return if (content.isBlank()) line else "${content.trimEnd()}\n$line"
    }

    fun convertLinesToChecklist(content: String): String {
        if (content.isBlank()) return "- [ ] "
        return content.lines()
            .filter { it.isNotBlank() }
            .joinToString("\n") { line ->
                val trimmed = line.trim()
                if (CHECK_REGEX.matches(trimmed)) trimmed else "- [ ] ${trimmed.trimStart('-', '*', '•', ' ')}"
            }
    }

    fun progressSummary(content: String): String? {
        val items = parseItems(content)
        if (items.isEmpty()) return null
        val done = items.count { it.isChecked }
        return "$done/${items.size}"
    }

    fun nextDatedStep(content: String): ChecklistItem? =
        parseItems(content)
            .filter { !it.isChecked && it.dueDateIso != null }
            .minByOrNull { it.dueDateIso!! }

    fun isOverdue(item: ChecklistItem, todayIsoStr: String = todayIso()): Boolean {
        val due = item.dueDateIso ?: return false
        return !item.isChecked && due < todayIsoStr
    }

    fun todayIso(nowMs: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))

    fun formatIsoDate(year: Int, monthZeroIndexed: Int, dayOfMonth: Int): String =
        "%04d-%02d-%02d".format(Locale.US, year, monthZeroIndexed + 1, dayOfMonth)

    fun parseIsoDateToMillis(iso: String?, hourOfDay: Int = 9): Long? {
        val clean = iso?.trim() ?: return null
        if (!Regex("""^\d{4}-\d{2}-\d{2}$""").matches(clean)) return null
        val parts = clean.split("-")
        val y = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val d = parts[2].toIntOrNull() ?: return null
        if (m !in 1..12 || d !in 1..31) return null
        val cal = Calendar.getInstance().apply {
            isLenient = false
            set(y, m - 1, d, hourOfDay.coerceIn(0, 23), 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return runCatching { cal.timeInMillis }.getOrNull()
    }
}
