package com.example.domain

import com.example.data.MemoNoteEntity
import kotlin.math.roundToInt

data class DuplicatePair(
    val noteA: MemoNoteEntity,
    val noteB: MemoNoteEntity,
    val similarityPercent: Int,
)

data class CategorySuggestion(
    val note: MemoNoteEntity,
    val suggestedCategory: String,
    val reasonFr: String,
)

data class ContradictionHint(
    val noteA: MemoNoteEntity,
    val noteB: MemoNoteEntity,
    val reasonFr: String,
)

data class MemoryAuditReport(
    val totalActive: Int,
    val summaryFr: String,
    val duplicates: List<DuplicatePair>,
    val reclassifications: List<CategorySuggestion>,
    val contradictions: List<ContradictionHint>,
)

object MemoryAnalyzer {
    private val STOPWORDS = setOf(
        "les", "des", "une", "est", "que", "qui", "pour", "dans", "sur", "par", "avec",
        "pas", "plus", "mais", "comme", "moi", "toi", "mon", "ton", "son", "mes", "tes",
        "ses", "nos", "vos", "leurs", "aux", "tout", "tous", "chez", "fait", "faire",
        "avoir", "etre", "sont", "cette", "cet", "ces", "aussi", "tres", "bien", "note",
        "fiche", "rappel", "demain", "aujourd", "hui",
    )

    private val PHONE_REGEX = Regex("""(?:\+33|0)[\s.-]?[1-9](?:[\s.-]?\d{2}){4}""")

    /**
     * Compact factual summary injected into the local LLM context window (alongside
     * relevant passages and recent journal turns).
     */
    fun buildCompactMemoryContext(notes: List<MemoNoteEntity>): String {
        val active = notes.filter { !it.isDeleted }
        if (active.isEmpty()) return "La mémoire est actuellement vide."
        val byCat = active.groupingBy { it.category }.eachCount()
            .entries.sortedByDescending { it.value }
            .joinToString(", ") { "${it.key}: ${it.value}" }
        val pinned = active.filter { it.isPinned }.take(4)
            .joinToString(" ; ") { "${it.title} (${FrenchDateParser.formatDayMonth(it.createdAt)})" }
        val upcoming = active.filter { (it.reminderAt ?: 0L) > System.currentTimeMillis() }
            .sortedBy { it.reminderAt }
            .take(3)
            .joinToString(" ; ") { "${it.title} (${FrenchDateParser.formatFrenchDateTime(it.reminderAt!!)})" }

        return buildString {
            append("${active.size} fiche(s) au total ($byCat).")
            if (pinned.isNotEmpty()) append(" Épinglées : $pinned.")
            if (upcoming.isNotEmpty()) append(" Rappels à venir : $upcoming.")
        }
    }

    /**
     * Selects the most relevant notes for a user prompt using normalized token scoring + recency boost.
     */
    fun selectRelevantNotes(notes: List<MemoNoteEntity>, query: String, limit: Int = 6): List<MemoNoteEntity> {
        val active = notes.filter { !it.isDeleted }
        val qTokens = tokenize(query)
        if (qTokens.isEmpty()) {
            return active.sortedWith(compareByDescending<MemoNoteEntity> { it.isPinned }.thenByDescending { it.updatedAt }).take(limit)
        }

        return active
            .map { note ->
                val titleTokens = tokenize(note.title)
                val bodyTokens = tokenize("${note.content} ${note.category} ${note.tags}")
                var score = 0.0
                for (tok in qTokens) {
                    if (tok in titleTokens) score += 3.0
                    if (tok in bodyTokens) score += 1.5
                    if (titleTokens.any { it.startsWith(tok) || tok.startsWith(it) }) score += 1.0
                }
                if (note.isPinned && score > 0) score += 0.5
                note to score
            }
            .filter { it.second > 0.0 }
            .sortedWith(compareByDescending<Pair<MemoNoteEntity, Double>> { it.second }.thenByDescending { it.first.updatedAt })
            .take(limit)
            .map { it.first }
    }

    /**
     * Full non-destructive audit: summary, duplicate candidates, reclassification proposals,
     * and potential contradictions. Modifies NOTHING without user approval!
     */
    fun audit(notes: List<MemoNoteEntity>): MemoryAuditReport {
        val active = notes.filter { !it.isDeleted }
        val duplicates = findDuplicates(active)
        val reclassifications = suggestReclassifications(active)
        val contradictions = findContradictions(active)
        val summary = buildCompactMemoryContext(active)
        return MemoryAuditReport(
            totalActive = active.size,
            summaryFr = summary,
            duplicates = duplicates,
            reclassifications = reclassifications,
            contradictions = contradictions,
        )
    }

    fun findDuplicates(notes: List<MemoNoteEntity>): List<DuplicatePair> {
        val pairs = mutableListOf<DuplicatePair>()
        val tokenMap = notes.associate { it.id to tokenize("${it.title} ${it.content}") }
        for (i in notes.indices) {
            for (j in i + 1 until notes.size) {
                val a = notes[i]
                val b = notes[j]
                val tA = tokenMap[a.id].orEmpty()
                val tB = tokenMap[b.id].orEmpty()
                if (tA.isEmpty() || tB.isEmpty()) continue
                val inter = tA.intersect(tB).size
                val union = tA.union(tB).size
                val jaccard = if (union == 0) 0.0 else inter.toDouble() / union.toDouble()
                val exactTitle = FrenchDateParser.normalize(a.title) == FrenchDateParser.normalize(b.title)
                val score = if (exactTitle) maxOf(jaccard, 0.85) else jaccard
                if (score >= 0.55) {
                    pairs.add(DuplicatePair(a, b, (score * 100.0).roundToInt()))
                }
            }
        }
        return pairs.sortedByDescending { it.similarityPercent }.take(10)
    }

    fun suggestReclassifications(notes: List<MemoNoteEntity>): List<CategorySuggestion> {
        val suggestions = mutableListOf<CategorySuggestion>()
        for (note in notes) {
            if (!note.category.equals("Divers", ignoreCase = true)) continue
            val norm = FrenchDateParser.normalize("${note.title} ${note.content}")
            val guessed = when {
                Regex("""\b(acheter|courses?|lait|pain|fromage|supermarche|pharmacie|commander)\b""").containsMatchIn(norm) ->
                    "Achats" to "mentionne un achat ou des courses"
                Regex("""\b(rdv|rendez-vous|rendez vous|docteur|medecin|dentiste|reunion|vol|train)\b""").containsMatchIn(norm) ->
                    "Rendez-vous" to "ressemble à un rendez-vous"
                Regex("""\b(appeler|numero|tel|telephone|anniversaire|email|mail|habite)\b""").containsMatchIn(norm) ->
                    "Personnes" to "contient une info de contact"
                Regex("""\b(faire|finir|payer|envoyer|reparer|preparer|verifier|faut que|je dois)\b""").containsMatchIn(norm) ->
                    "Tâches" to "décrit une action à réaliser"
                Regex("""\b(idee|projet|concept|essayer|livre|film|recette)\b""").containsMatchIn(norm) ->
                    "Idées" to "ressemble à une idée ou un projet"
                else -> null
            }
            if (guessed != null) {
                suggestions.add(CategorySuggestion(note, guessed.first, guessed.second))
            }
        }
        return suggestions.take(12)
    }

    fun findContradictions(notes: List<MemoNoteEntity>): List<ContradictionHint> {
        val hints = mutableListOf<ContradictionHint>()
        val posPref = Regex("""\b(j['’]aime|je prefere|j['’]adore)\s+([a-z0-9éèêëàâîïôûùç\s]{3,28})""")
        val negPref = Regex("""\b(je n['’]aime pas|je deteste|ne plus manger|allergique)\s+(?:a\s+|au\s+|aux\s+|la\s+|le\s+|les\s+)?([a-z0-9éèêëàâîïôûùç\s]{3,28})""")

        for (i in notes.indices) {
            for (j in i + 1 until notes.size) {
                val a = notes[i]
                val b = notes[j]
                val nA = FrenchDateParser.normalize("${a.title} ${a.content}")
                val nB = FrenchDateParser.normalize("${b.title} ${b.content}")

                // 1. Different phone numbers on overlapping contact/person title
                val phonesA = PHONE_REGEX.findAll(a.content).map { it.value.replace(Regex("[^0-9+]"), "") }.toSet()
                val phonesB = PHONE_REGEX.findAll(b.content).map { it.value.replace(Regex("[^0-9+]"), "") }.toSet()
                val sharedTitleWords = tokenize(a.title).intersect(tokenize(b.title))
                if (phonesA.isNotEmpty() && phonesB.isNotEmpty() && phonesA != phonesB && sharedTitleWords.isNotEmpty()) {
                    hints.add(ContradictionHint(a, b, "Deux numéros de téléphone différents pour « ${sharedTitleWords.first()} »"))
                    continue
                }

                // 2. Positive vs negative preference on same subject token
                val aPos = posPref.find(nA)?.groupValues?.get(2)?.let(::tokenize).orEmpty()
                val bNeg = negPref.find(nB)?.groupValues?.get(2)?.let(::tokenize).orEmpty()
                val bPos = posPref.find(nB)?.groupValues?.get(2)?.let(::tokenize).orEmpty()
                val aNeg = negPref.find(nA)?.groupValues?.get(2)?.let(::tokenize).orEmpty()
                val conflict = aPos.intersect(bNeg).ifEmpty { bPos.intersect(aNeg) }
                if (conflict.isNotEmpty()) {
                    hints.add(ContradictionHint(a, b, "Préférence potentiellement contradictoire autour de « ${conflict.first()} »"))
                }
            }
        }
        return hints.take(8)
    }

    private fun tokenize(input: String): Set<String> =
        FrenchDateParser.normalize(input)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 && it !in STOPWORDS }
            .toSet()
}
