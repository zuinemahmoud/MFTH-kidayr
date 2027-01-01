package com.example.domain

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class LearnedFact(
    val id: String = UUID.randomUUID().toString(),
    val fact: String,
    val category: String = "Préférences",
    val createdAt: Long = System.currentTimeMillis(),
)

class LearnedMemoryStore(private val context: Context) {
    private val memoryFile = File(context.filesDir, "learned_memory.json")
    private val mutex = Mutex()
    private val _facts = MutableStateFlow<List<LearnedFact>>(emptyList())
    val facts: StateFlow<List<LearnedFact>> = _facts.asStateFlow()

    init {
        loadFromDisk()
    }

    private fun loadFromDisk() {
        if (!memoryFile.exists()) return
        try {
            val content = memoryFile.readText()
            val array = JSONArray(content)
            val list = mutableListOf<LearnedFact>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    LearnedFact(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        fact = obj.optString("fact", ""),
                        category = obj.optString("category", "Préférences"),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                    )
                )
            }
            _facts.value = list.filter { it.fact.isNotBlank() }
        } catch (_: Exception) {}
    }

    private fun saveToDisk(list: List<LearnedFact>) {
        try {
            val array = JSONArray()
            for (f in list) {
                val obj = JSONObject().apply {
                    put("id", f.id)
                    put("fact", f.fact)
                    put("category", f.category)
                    put("createdAt", f.createdAt)
                }
                array.put(obj)
            }
            val tmpFile = File(context.filesDir, "learned_memory.json.tmp")
            tmpFile.writeText(array.toString())
            if (!tmpFile.renameTo(memoryFile)) {
                memoryFile.writeText(array.toString())
                tmpFile.delete()
            }
        } catch (_: Exception) {}
    }

    suspend fun addFact(factText: String, category: String = "Préférences"): Boolean = withContext(Dispatchers.IO) {
        val clean = factText.trim().replaceFirstChar { it.titlecase() }
        if (clean.length < 3) return@withContext false

        mutex.withLock {
            val current = _facts.value
            val norm = FrenchDateParser.normalize(clean)
            // Avoid duplicate facts
            if (current.any { FrenchDateParser.normalize(it.fact) == norm }) {
                return@withContext false
            }

            val updated = current + LearnedFact(fact = clean, category = category)
            _facts.value = updated
            saveToDisk(updated)
            true
        }
    }

    suspend fun removeFact(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val updated = _facts.value.filterNot { it.id == id }
            _facts.value = updated
            saveToDisk(updated)
        }
    }

    suspend fun updateFact(id: String, newFactText: String, newCategory: String): Boolean = withContext(Dispatchers.IO) {
        val clean = newFactText.trim().replaceFirstChar { it.titlecase() }
        if (clean.length < 3) return@withContext false
        val cleanCategory = newCategory.trim().ifBlank { "Préférences" }
        mutex.withLock {
            val current = _facts.value
            val idx = current.indexOfFirst { it.id == id }
            if (idx < 0) return@withContext false
            val updated = current.toMutableList()
            updated[idx] = updated[idx].copy(fact = clean, category = cleanCategory)
            _facts.value = updated
            saveToDisk(updated)
            true
        }
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        mutex.withLock {
            _facts.value = emptyList()
            saveToDisk(emptyList())
        }
    }

    fun findUserName(): String? {
        val identityFact = _facts.value.lastOrNull { it.category == "Identité" }?.fact ?: return null
        val frMatch = Regex("""s’appelle\s+([\p{L}\-]+)""").find(identityFact)
            ?: Regex("""s'appelle\s+([\p{L}\-]+)""").find(identityFact)
        if (frMatch != null) return frMatch.groupValues[1]
        val arMatch = Regex("""اسم المستخدم هو\s+([\p{L}\-]+)""").find(identityFact)
        return arMatch?.groupValues?.get(1)
    }

    fun buildSummaryPrompt(): String {
        val list = _facts.value
        if (list.isEmpty()) return "Aucun fait particulier appris pour l’instant."
        return list.joinToString("\n") { "• [${it.category}] ${it.fact}" }
    }
}

object LearnedFactDetector {
    private val FR_NAME_RAW = Regex(
        """\b(?:je\s+m['’]appelle|mon\s+nom\s+est|appelle[\s-]moi)\s+([\p{L}\-]+)""",
        RegexOption.IGNORE_CASE,
    )
    private val FR_FAMILY_A = Regex("""\b(mon fils|ma fille|ma femme|mon mari|mon frere|ma soeur|mon pere|ma mere|mon ami|mon chien|mon chat)\s+s['’]appelle\s+""")
    private val FR_FAMILY_B = Regex("""\b(mon fils|ma fille|ma femme|mon mari|mon frere|ma soeur|mon pere|ma mere|mon ami|mon chien|mon chat)\s+c['’]est\s+""")
    private val FR_WORK = Regex("""\b(je travaille (comme|chez|dans)|mon travail c['’]est|mon travail est|mon metier c['’]est|je suis (developpeur|ingenieur|professeur|medecin|avocat|etudiant|commercial|artisan|designer))\b""")
    private val FR_LIKES = Regex("""\b(j['’]adore|j adore|j['’]aime beaucoup|je prefere|je raffole de|ma passion c['’]est|mon plat prefere)\b""")
    private val FR_DISLIKES = Regex("""\b(je deteste|je hais|je n['’]aime pas|je n aime pas|je ne supporte pas|je suis allergique|j['’]ai une allergie)\b""")
    private val FR_LOCATION = Regex("""\b(j['’]habite a|j habite a|je vis a|je reside a|ma ville c['’]est)\s+""")
    private val AR_NAME = Regex("""(?:اسمي|انا اسمي|نادني)\s+([\p{L}\-]+)""")
    private val AR_FAMILY = Regex("""(ابني|ابنتي|زوجتي|زوجي|اخي|اختي|ابي|امي|صديقي)\s+(اسمه|اسمها)""")
    private val AR_WORK = Regex("""(اعمل ك|اعمل في|وظيفتي|مهنتي|انا مبرمج|انا مهندس|انا طبيب|انا استاذ|انا طالب)""")
    private val AR_LIKES = Regex("""(احب كثيرا|اعشق|افضل|هوايتي|طعامي المفضل)""")
    private val AR_DISLIKES = Regex("""(اكره|لا احب|عندي حساسيه|انا مصاب بحساسيه)""")
    private val AR_LOCATION = Regex("""(اسكن في|اعيش في|اقيم في|مدينتي)""")

    fun detect(text: String): Pair<String, String>? {
        val raw = text.trim()
        val norm = FrenchDateParser.normalize(raw)

        // 1. Identity & Name (match directly against raw to preserve accents & avoid norm/raw length mismatch)
        val nameMatch = FR_NAME_RAW.find(raw)
        if (nameMatch != null) {
            val captured = nameMatch.groupValues[1].trim()
            if (captured.isNotEmpty()) {
                val name = captured.replaceFirstChar { it.titlecase() }
                return "L’utilisateur s’appelle $name" to "Identité"
            }
        }

        // 2. Family & Relationships
        if (FR_FAMILY_A.containsMatchIn(norm) || FR_FAMILY_B.containsMatchIn(norm)) {
            return cleanStatement(raw) to "Entourage"
        }

        // 3. Profession & Work
        if (FR_WORK.containsMatchIn(norm)) {
            return cleanStatement(raw) to "Travail"
        }

        // 4. Strong Likes / Preferences
        if (FR_LIKES.containsMatchIn(norm)) {
            return cleanStatement(raw) to "Préférences"
        }

        // 5. Strong Dislikes / Allergies
        if (FR_DISLIKES.containsMatchIn(norm)) {
            return cleanStatement(raw) to "Habitudes"
        }

        // 6. Residence / Location
        if (FR_LOCATION.containsMatchIn(norm)) {
            return cleanStatement(raw) to "Lieu de vie"
        }

        // Arabic fact detection
        val arNorm = norm
            .replace('ة', 'ه')
            .replace('ى', 'ي')
            .replace('ئ', 'ي')
            .replace('ؤ', 'و')
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
        val arName = AR_NAME.find(arNorm)
        if (arName != null) {
            val name = arName.groupValues[1]
            return "اسم المستخدم هو $name" to "Identité"
        }
        if (AR_FAMILY.containsMatchIn(arNorm)) {
            return cleanStatement(raw) to "Entourage"
        }
        if (AR_WORK.containsMatchIn(arNorm)) {
            return cleanStatement(raw) to "Travail"
        }
        if (AR_LIKES.containsMatchIn(arNorm)) {
            return cleanStatement(raw) to "Préférences"
        }
        if (AR_DISLIKES.containsMatchIn(arNorm)) {
            return cleanStatement(raw) to "Habitudes"
        }
        if (AR_LOCATION.containsMatchIn(arNorm)) {
            return cleanStatement(raw) to "Lieu de vie"
        }

        return null
    }

    private fun cleanStatement(raw: String): String {
        return raw.trim(' ', '.', '!', '?', '؟', ':')
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }
}
