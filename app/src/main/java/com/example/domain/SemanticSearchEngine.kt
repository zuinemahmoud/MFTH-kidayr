package com.example.domain

import com.example.data.MemoNoteEntity
import kotlin.math.sqrt

/**
 * Lightweight on-device semantic search combining French concept/synonym expansion
 * and character trigram cosine similarity. Works 100% offline with zero bundled model.
 * Structured as a clean provider boundary ready to accept EmbeddingGemma 2 vectors later.
 */
object SemanticSearchEngine {
    private val CONCEPT_CLUSTERS: List<Set<String>> = listOf(
        setOf("medecin", "docteur", "dentiste", "sante", "hopital", "pharmacie", "ordonnance", "clinique", "malade", "rdv"),
        setOf("courses", "acheter", "supermarche", "magasin", "pain", "lait", "legumes", "fruits", "epicerie", "commande", "commander"),
        setOf("telephone", "numero", "tel", "portable", "appeler", "contact", "email", "mail", "adresse", "sms"),
        setOf("argent", "payer", "facture", "banque", "prix", "budget", "euro", "euros", "loyer", "impots", "rembourser"),
        setOf("voyage", "train", "vol", "avion", "hotel", "billet", "valise", "vacances", "reservation", "depart"),
        setOf("idee", "projet", "concept", "invention", "creer", "ecrire", "plan", "inspiration", "prototype"),
        setOf("travail", "reunion", "bureau", "client", "patron", "collegue", "dossier", "presentation", "rapport"),
        setOf("maison", "reparer", "menage", "nettoyer", "ranger", "jardin", "cuisine", "plombier", "electricien"),
        setOf("anniversaire", "cadeau", "fete", "famille", "ami", "amis", "invitation", "diner", "soiree"),
        setOf("sport", "courir", "velo", "natation", "musculation", "salle", "entrainement", "match"),
        setOf("livre", "lire", "roman", "film", "serie", "cinema", "musique", "podcast", "recette"),
        setOf("voiture", "garage", "garagiste", "essence", "assurance", "permis", "pneu", "controle"),
    )

    private val STOPWORDS = setOf(
        "les", "des", "une", "est", "que", "qui", "pour", "dans", "sur", "par", "avec",
        "pas", "plus", "mais", "comme", "mon", "ton", "son", "mes", "tes", "ses", "nos",
        "vos", "leur", "aux", "tout", "tous", "chez", "fait", "faire", "avoir", "etre",
        "sont", "cette", "cet", "ces", "aussi", "tres", "bien",
    )

    fun search(notes: List<MemoNoteEntity>, rawQuery: String, minScore: Double = 0.14): List<MemoNoteEntity> {
        val query = rawQuery.trim()
        if (query.isEmpty()) return notes

        val qVec = buildVector(query)
        if (qVec.isEmpty()) return emptyList()

        return notes
            .map { note ->
                val docVec = buildVector("${note.title} ${note.title} ${note.content} ${note.category} ${note.tags}")
                val score = cosineSimilarity(qVec, docVec)
                val exactBoost = if (FrenchDateParser.normalize("${note.title} ${note.content}").contains(FrenchDateParser.normalize(query))) {
                    0.35
                } else {
                    0.0
                }
                note to (score + exactBoost)
            }
            .filter { it.second >= minScore }
            .sortedWith(compareByDescending<Pair<MemoNoteEntity, Double>> { it.second }.thenByDescending { it.first.updatedAt })
            .map { it.first }
    }

    private fun buildVector(text: String): Map<String, Double> {
        val norm = FrenchDateParser.normalize(text)
        val tokens = norm.split(Regex("[^a-z0-9]+")).filter { it.length >= 2 && it !in STOPWORDS }
        val vec = mutableMapOf<String, Double>()

        for (tok in tokens) {
            val stem = lightFrenchStem(tok)
            // Exact word & lightweight stem weight (handles French plurals like cadeau/cadeaux)
            vec["w:$tok"] = (vec["w:$tok"] ?: 0.0) + 2.0
            if (stem != tok && stem.length >= 3) {
                vec["w:$stem"] = (vec["w:$stem"] ?: 0.0) + 1.8
            }

            // Concept expansion weight (allows "médecin" to find "dentiste" or "docteur"!)
            CONCEPT_CLUSTERS.forEachIndexed { idx, cluster ->
                if (tok in cluster || stem in cluster) {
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

    private fun lightFrenchStem(token: String): String = when {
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
