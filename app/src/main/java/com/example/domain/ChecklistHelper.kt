package com.example.domain

data class ChecklistItem(
    val lineIndex: Int,
    val text: String,
    val isChecked: Boolean,
)

/**
 * Pure Kotlin helper for markdown-style interactive checklists stored inside note content:
 * "- [ ] Acheter du pain" / "- [x] Lait"
 */
object ChecklistHelper {
    private val CHECK_REGEX = Regex("""^[-*•]\s*\[([ xX])]\s*(.*)$""")

    fun hasChecklist(content: String): Boolean =
        content.lineSequence().any { CHECK_REGEX.matches(it.trim()) }

    fun parseItems(content: String): List<ChecklistItem> {
        val result = mutableListOf<ChecklistItem>()
        content.lines().forEachIndexed { index, raw ->
            val match = CHECK_REGEX.matchEntire(raw.trim()) ?: return@forEachIndexed
            val checked = match.groupValues[1].equals("x", ignoreCase = true)
            val text = match.groupValues[2].trim()
            if (text.isNotEmpty()) {
                result.add(ChecklistItem(lineIndex = index, text = text, isChecked = checked))
            }
        }
        return result
    }

    fun toggleItemAt(content: String, lineIndex: Int): String {
        val lines = content.lines().toMutableList()
        if (lineIndex !in lines.indices) return content
        val raw = lines[lineIndex].trim()
        val match = CHECK_REGEX.matchEntire(raw) ?: return content
        val nowChecked = !match.groupValues[1].equals("x", ignoreCase = true)
        val text = match.groupValues[2].trim()
        lines[lineIndex] = if (nowChecked) "- [x] $text" else "- [ ] $text"
        return lines.joinToString("\n")
    }

    fun removeItemAt(content: String, lineIndex: Int): String {
        val lines = content.lines().toMutableList()
        if (lineIndex !in lines.indices) return content
        lines.removeAt(lineIndex)
        return lines.joinToString("\n")
    }

    fun addItem(content: String, itemText: String): String {
        val clean = itemText.trim()
        if (clean.isEmpty()) return content
        val line = "- [ ] $clean"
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
}
