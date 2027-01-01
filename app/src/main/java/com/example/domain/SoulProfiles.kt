package com.example.domain

/**
 * Editable companion personality ("soul") profiles applied in one tap.
 * Generates deterministic prompt directives for local and optional cloud LLMs.
 */
enum class CompanionProfile(
    val labelFr: String,
    val labelAr: String,
    val descFr: String,
    val descAr: String,
    val personalityStyleFr: String,
    val personalityStyleAr: String,
    val psychologyToneFr: String,
    val psychologyToneAr: String,
    val useTutoiement: Boolean,
    val humorLevel: Int,
    val replyLength: Int,
    val fastAnswerMode: Boolean,
) {
    AMI(
        labelFr = "Ami",
        labelAr = "صديق",
        descFr = "Chaleureux, naturel et complice",
        descAr = "دافئ وطبيعي وقريب منك",
        personalityStyleFr = "Chaleureux & concis",
        personalityStyleAr = "ودود ومختصر",
        psychologyToneFr = "Empathique & bienveillant",
        psychologyToneAr = "متعاطف ولطيف",
        useTutoiement = true,
        humorLevel = 1,
        replyLength = 1,
        fastAnswerMode = true,
    ),
    COACH(
        labelFr = "Coach",
        labelAr = "مدرب",
        descFr = "Motivant, structuré et orienté action",
        descAr = "محفز ومنظم ويركز على الإنجاز",
        personalityStyleFr = "Coach motivant",
        personalityStyleAr = "مدرب محفّز",
        psychologyToneFr = "Analytique & structuré",
        psychologyToneAr = "تحليلي ومنظم",
        useTutoiement = true,
        humorLevel = 0,
        replyLength = 1,
        fastAnswerMode = true,
    ),
    ASSISTANT(
        labelFr = "Assistant",
        labelAr = "مساعد",
        descFr = "Pro, clair, précis et discret",
        descAr = "احترافي وواضح ودقيق وهادئ",
        personalityStyleFr = "Direct & pragmatique",
        personalityStyleAr = "مباشر وعملي",
        psychologyToneFr = "Stoïque & posé",
        psychologyToneAr = "رزين ومتزن",
        useTutoiement = false,
        humorLevel = 0,
        replyLength = 0,
        fastAnswerMode = true,
    );

    companion object {
        fun fromKey(key: String?): CompanionProfile =
            entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: AMI
    }
}

object SoulPromptBuilder {

    fun buildDirectives(
        useTutoiement: Boolean,
        humorLevel: Int,
        replyLength: Int,
        isArabic: Boolean,
    ): String {
        val humor = humorLevel.coerceIn(0, 2)
        val length = replyLength.coerceIn(0, 2)
        return if (isArabic) {
            val addressRule = if (useTutoiement) "خاطب المستخدم بأسلوب ودود مباشر وغير رسمي." else "خاطب المستخدم باحترام وأسلوب رسمي مهذب."
            val humorRule = when (humor) {
                0 -> "حافظ على نبرة جادة ومباشرة دون مزاح."
                1 -> "يمكنك إضافة لمسة لطيفة خفيفة عند المناسبة."
                else -> "استخدم روح الدعابة الخفيفة واللطيفة لجعل الحوار ممتعاً."
            }
            val lengthRule = when (length) {
                0 -> "أجب في جملة واحدة قصيرة ومباشرة قدر الإمكان."
                1 -> "أجب في جملتين قصيرتين وواضحتين."
                else -> "أعطِ شرحاً مختصراً ومنظماً في 3 إلى 4 جمل مفيدة."
            }
            "$addressRule $humorRule $lengthRule"
        } else {
            val addressRule = if (useTutoiement) "Tutoie toujours l'utilisateur." else "Vouvoie toujours l'utilisateur avec politesse."
            val humorRule = when (humor) {
                0 -> "Reste sérieux et posé, sans blague."
                1 -> "Glisse parfois une touche d'humour léger si le moment s'y prête."
                else -> "Adopte un ton taquin et plein d'humour léger tout en restant utile."
            }
            val lengthRule = when (length) {
                0 -> "Réponds en 1 phrase très courte et directe."
                1 -> "Réponds en 2 phrases courtes et naturelles."
                else -> "Donne une réponse structurée et utile en 3 à 4 phrases maximum."
            }
            "$addressRule $humorRule $lengthRule"
        }
    }
}
