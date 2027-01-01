package com.example.domain

import com.example.data.MemoNoteEntity
import kotlin.math.sqrt

/**
 * Lightweight on-device semantic search combining French concept/synonym expansion
 * and character trigram cosine similarity. Works 100% offline with zero bundled model.
 * Structured as a clean provider boundary ready to accept EmbeddingGemma 2 vectors later.
 */
/**
 * Clean boundary allowing a future on-device dense embedding model (e.g. EmbeddingGemma)
 * to plug in without changing search or RAG callers.
 */
interface LocalEmbeddingProvider {
    fun similarity(query: String, document: String): Double
}

object SemanticSearchEngine {
    private val CONCEPT_CLUSTERS: List<Set<String>> = listOf(
        setOf("medecin", "docteur", "dentiste", "sante", "hopital", "pharmacie", "ordonnance", "clinique", "malade", "rdv",
            "طبيب", "دكتور", "اسنان", "صحه", "مستشفي", "صيدليه", "وصفه", "عياده", "مريض", "موعد"),
        setOf("courses", "acheter", "supermarche", "magasin", "pain", "lait", "legumes", "fruits", "epicerie", "commande", "commander",
            "تسوق", "شراء", "اشتري", "سوبرماركت", "متجر", "خبز", "حليب", "خضار", "فواكه", "بقاله", "طلب"),
        setOf("telephone", "numero", "tel", "portable", "appeler", "contact", "email", "mail", "adresse", "sms",
            "هاتف", "رقم", "جوال", "موبايل", "اتصال", "اتصل", "بريد", "ايميل", "عنوان", "رساله"),
        setOf("argent", "payer", "facture", "banque", "prix", "budget", "euro", "euros", "loyer", "impots", "rembourser",
            "مال", "فلوس", "دفع", "فاتوره", "بنك", "سعر", "ميزانيه", "ايجار", "ضرائب", "دين"),
        setOf("voyage", "train", "vol", "avion", "hotel", "billet", "valise", "vacances", "reservation", "depart",
            "سفر", "رحله", "قطار", "طائره", "فندق", "تذكره", "حقيبه", "عطله", "حجز", "مطار"),
        setOf("idee", "projet", "concept", "invention", "creer", "ecrire", "plan", "inspiration", "prototype",
            "فكره", "مشروع", "مفهوم", "اختراع", "ابتكار", "كتابه", "خطه", "الهام", "نموذج"),
        setOf("travail", "reunion", "bureau", "client", "patron", "collegue", "dossier", "presentation", "rapport",
            "عمل", "شغل", "اجتماع", "مكتب", "عميل", "مدير", "زميل", "ملف", "عرض", "تقرير"),
        setOf("maison", "reparer", "menage", "nettoyer", "ranger", "jardin", "cuisine", "plombier", "electricien",
            "بيت", "منزل", "تصليح", "اصلاح", "تنظيف", "ترتيب", "حديقه", "مطبخ", "سباك", "كهربائي"),
        setOf("anniversaire", "cadeau", "fete", "famille", "ami", "amis", "invitation", "diner", "soiree",
            "ميلاد", "هديه", "حفله", "عائله", "اسره", "صديق", "اصدقاء", "دعوه", "عشاء", "سهره"),
        setOf("sport", "courir", "velo", "natation", "musculation", "salle", "entrainement", "match",
            "رياضه", "جري", "دراجه", "سباحه", "تمرين", "نادي", "تدريب", "مباراه"),
        setOf("livre", "lire", "roman", "film", "serie", "cinema", "musique", "podcast", "recette",
            "كتاب", "قراءه", "روايه", "فيلم", "مسلسل", "سينما", "موسيقي", "بودكاست", "طبخه"),
        setOf("voiture", "garage", "garagiste", "essence", "assurance", "permis", "pneu", "controle",
            "سياره", "كراج", "بنزين", "وقود", "تامين", "رخصه", "اطار", "فحص"),
    )

    private val STOPWORDS = setOf(
        "les", "des", "une", "est", "que", "qui", "pour", "dans", "sur", "par", "avec",
        "pas", "plus", "mais", "comme", "mon", "ton", "son", "mes", "tes", "ses", "nos",
        "vos", "leur", "aux", "tout", "tous", "chez", "fait", "faire", "avoir", "etre",
        "sont", "cette", "cet", "ces", "aussi", "tres", "bien",
        "في", "من", "الي", "على", "علي", "عن", "مع", "هذا", "هذه", "ذلك", "هو", "هي",
        "ان", "كان", "او", "لا", "ما", "كل", "بعد", "قبل", "عند", "بين",
    )

    private val WORD_TO_CLUSTERS: Map<String, IntArray> = buildMap<String, MutableList<Int>> {
        CONCEPT_CLUSTERS.forEachIndexed { idx, cluster ->
            for (word in cluster) {
                getOrPut(word) { mutableListOf() }.add(idx)
            }
        }
    }.mapValues { it.value.toIntArray() }

    private val TOKEN_SPLIT_REGEX = Regex("[^a-z0-9\\u0600-\\u06FF]+")

    fun search(
        notes: List<MemoNoteEntity>,
        rawQuery: String,
        minScore: Double = 0.14,
        denseProvider: LocalEmbeddingProvider? = null,
    ): List<MemoNoteEntity> = searchWithScores(notes, rawQuery, minScore, denseProvider).map { it.first }

    fun searchWithScores(
        notes: List<MemoNoteEntity>,
        rawQuery: String,
        minScore: Double = 0.14,
        denseProvider: LocalEmbeddingProvider? = null,
    ): List<Pair<MemoNoteEntity, Double>> {
        val query = rawQuery.trim()
        if (query.isEmpty()) return notes.map { it to 0.0 }

        val normalizedQuery = normalizeText(query)
        val qVec = buildVector(normalizedQuery)
        if (qVec.isEmpty()) return emptyList()

        return notes
            .map { note ->
                val rawDoc = "${note.title} ${note.title} ${note.content} ${note.category} ${note.tags}"
                val normalizedDoc = normalizeText(rawDoc)
                val docVec = buildVector(normalizedDoc)
                val lexicalConceptScore = cosineSimilarity(qVec, docVec)
                val denseScore = denseProvider?.similarity(query, rawDoc)?.coerceIn(0.0, 1.0)
                val baseScore = if (denseScore != null) {
                    0.55 * lexicalConceptScore + 0.45 * denseScore
                } else {
                    lexicalConceptScore
                }
                val exactBoost = if (normalizedDoc.contains(normalizedQuery)) 0.35 else 0.0
                note to (baseScore + exactBoost)
            }
            .filter { it.second >= minScore }
            .sortedWith(compareByDescending<Pair<MemoNoteEntity, Double>> { it.second }.thenByDescending { it.first.updatedAt })
    }

    private fun normalizeText(input: String): String =
        FrenchDateParser.normalize(input)
            .replace('ة', 'ه')
            .replace('ى', 'ي')
            .replace('ئ', 'ي')
            .replace('ؤ', 'و')
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')

    private fun buildVector(normalizedText: String): Map<String, Double> {
        val tokens = normalizedText.split(TOKEN_SPLIT_REGEX).filter { it.length >= 2 && it !in STOPWORDS }
        val vec = mutableMapOf<String, Double>()

        for (tok in tokens) {
            val stem = lightStem(tok)
            // Exact word & lightweight stem weight (handles French plurals & Arabic ال prefix)
            vec["w:$tok"] = (vec["w:$tok"] ?: 0.0) + 2.0
            if (stem != tok && stem.length >= 2) {
                vec["w:$stem"] = (vec["w:$stem"] ?: 0.0) + 1.8
            }

            // Concept expansion weight (FR + AR synonyms) via O(1) lookup
            val tokClusters = WORD_TO_CLUSTERS[tok]
            val stemClusters = if (stem != tok) WORD_TO_CLUSTERS[stem] else null
            if (tokClusters != null) {
                for (idx in tokClusters) {
                    val key = "c:$idx"
                    vec[key] = (vec[key] ?: 0.0) + 2.2
                }
            } else if (stemClusters != null) {
                for (idx in stemClusters) {
                    val key = "c:$idx"
                    vec[key] = (vec[key] ?: 0.0) + 2.2
                }
            }

            // Character trigram fuzzy matching (handles conjugations and minor typos)
            if (tok.length >= 3) {
                for (i in 0..tok.length - 3) {
                    val tri = "t:${tok.substring(i, i + 3)}"
                    vec[tri] = (vec[tri] ?: 0.0) + 0.55
                }
            }
        }
        return vec
    }

    private fun lightStem(token: String): String = when {
        token.length >= 4 && token.startsWith("ال") -> token.removePrefix("ال")
        token.length >= 5 && token.endsWith("eaux") -> token.dropLast(1)
        token.length >= 5 && token.endsWith("aux") -> token.dropLast(3) + "al"
        token.length >= 4 && (token.endsWith("es") || token.endsWith("er")) -> token.dropLast(2)
        token.length >= 4 && (token.endsWith("s") || token.endsWith("x")) -> token.dropLast(1)
        else -> token
    }

    private fun cosineSimilarity(a: Map<String, Double>, b: Map<String, Double>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for ((k, va) in a) {
            normA += va * va
            b[k]?.let { vb -> dot += va * vb }
        }
        for (vb in b.values) {
            normB += vb * vb
        }
        if (normA == 0.0 || normB == 0.0) return 0.0
        return dot / (sqrt(normA) * sqrt(normB))
    }
}
