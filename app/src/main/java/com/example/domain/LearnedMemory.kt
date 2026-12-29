package com.example.domain

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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

    suspend fun removeFact(id: String) = withContext(Dispatchers.IO) {
        val updated = _facts.value.filterNot { it.id == id }
        _facts.value = updated
        saveToDisk(updated)
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        _facts.value = emptyList()
        saveToDisk(emptyList())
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

    fun detect(text: String): Pair<String, String>? {
        val raw = text.trim()
        val norm = FrenchDateParser.normalize(raw)

        // 1. Identity & Name
        val nameMatch = Regex("""\b(je m'appelle|je m appelle|mon nom est|appelle-moi|appelle moi)\s+([a-z\u00C0-\u017F\-]+)""").find(norm)
        if (nameMatch != null) {
            val name = raw.substring(nameMatch.range).split(Regex("""\s+""")).last().replaceFirstChar { it.titlecase() }
            return "L’utilisateur s’appelle $name" to "Identité"
        }

        // 2. Family & Relationships
        if (Regex("""\b(mon fils|ma fille|ma femme|mon mari|mon frere|ma soeur|mon pere|ma mere|mon ami|mon chien|mon chat)\s+s'appelle\s+""").containsMatchIn(norm) ||
            Regex("""\b(mon fils|ma fille|ma femme|mon mari|mon frere|ma soeur|mon pere|ma mere|mon ami|mon chien|mon chat)\s+c'est\s+""").containsMatchIn(norm)
        ) {
            val cleaned = cleanStatement(raw)
            return cleaned to "Entourage"
        }

        // 3. Profession & Work
        if (Regex("""\b(je travaille (comme|chez|dans)|mon travail c'est|mon travail est|mon metier c'est|je suis (developpeur|ingenieur|professeur|medecin|avocat|etudiant|commercial|artisan|designer))\b""").containsMatchIn(norm)) {
            val cleaned = cleanStatement(raw)
            return cleaned to "Travail"
        }

        // 4. Strong Likes / Preferences
        if (Regex("""\b(j'adore|j adore|j'aime beaucoup|je prefere|je raffole de|ma passion c'est|mon plat prefere)\b""").containsMatchIn(norm)) {
            val cleaned = cleanStatement(raw)
            return cleaned to "Préférences"
        }

        // 5. Strong Dislikes / Allergies
        if (Regex("""\b(je deteste|je hais|je n'aime pas|je n aime pas|je ne supporte pas|je suis allergique|j'ai une allergie)\b""").containsMatchIn(norm)) {
            val cleaned = cleanStatement(raw)
            return cleaned to "Habitudes"
        }

        // 6. Residence / Location
        if (Regex("""\b(j'habite a|j habite a|je vis a|je reside a|ma ville c'est)\s+""").containsMatchIn(norm)) {
            val cleaned = cleanStatement(raw)
            return cleaned to "Lieu de vie"
        }

        // Arabic fact detection
        val arNorm = norm.replace('ة', 'ه').replace('ى', 'ي')
        val arName = Regex("""(?:اسمي|انا اسمي|نادني)\s+([\p{L}\-]+)""").find(arNorm)
        if (arName != null) {
            val name = arName.groupValues[1]
            return "اسم المستخدم هو $name" to "Identité"
        }
        if (Regex("""(ابني|ابنتي|زوجتي|زوجي|اخي|اختي|ابي|امي|صديقي)\s+(اسمه|اسمها)""").containsMatchIn(arNorm)) {
            return cleanStatement(raw) to "Entourage"
        }
        if (Regex("""(اعمل ك|اعمل في|وظيفتي|مهنتي|انا مبرمج|انا مهندس|انا طبيب|انا استاذ|انا طالب)""").containsMatchIn(arNorm)) {
            return cleanStatement(raw) to "Travail"
        }
        if (Regex("""(احب كثيرا|اعشق|افضل|هوايتي|طعامي المفضل)""").containsMatchIn(arNorm)) {
            return cleanStatement(raw) to "Préférences"
        }
        if (Regex("""(اكره|لا احب|عندي حساسيه|انا مصاب بحساسيه)""").containsMatchIn(arNorm)) {
            return cleanStatement(raw) to "Habitudes"
        }
        if (Regex("""(اسكن في|اعيش في|اقيم في|مدينتي)""").containsMatchIn(arNorm)) {
            return cleanStatement(raw) to "Lieu de vie"
        }

        return null
    }

    private fun cleanStatement(raw: String): String {
        return raw.trim(' ', '.', '!', '?', '؟', ':')
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }
}
