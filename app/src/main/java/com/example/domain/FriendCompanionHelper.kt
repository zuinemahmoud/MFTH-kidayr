package com.example.domain

import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToLong
import kotlin.random.Random

data class FriendshipRank(
    val titleFr: String,
    val titleAr: String,
    val progress: Float,
    val nextMilestone: Int,
)

/**
 * Offline friend-companion intelligence: warm time-of-day greetings, emotional support,
 * quick jokes, motivation, breathing guidance, daily questions, coin/dice, and safe mental math.
 */
object FriendCompanionHelper {

    fun computeFriendshipRank(totalExchanges: Int, learnedFactsCount: Int, streakDays: Int): FriendshipRank {
        val score = totalExchanges + (learnedFactsCount * 3) + (streakDays * 4)
        return when {
            score < 15 -> FriendshipRank(
                titleFr = "Nouvel ami",
                titleAr = "صديق جديد",
                progress = (score / 15f).coerceIn(0f, 1f),
                nextMilestone = 15,
            )
            score < 45 -> FriendshipRank(
                titleFr = "Bon copain",
                titleAr = "رفيق قريب",
                progress = ((score - 15) / 30f).coerceIn(0f, 1f),
                nextMilestone = 45,
            )
            score < 100 -> FriendshipRank(
                titleFr = "Complice",
                titleAr = "صديق مخلص",
                progress = ((score - 45) / 55f).coerceIn(0f, 1f),
                nextMilestone = 100,
            )
            else -> FriendshipRank(
                titleFr = "Meilleur ami",
                titleAr = "أفضل صديق",
                progress = 1f,
                nextMilestone = score,
            )
        }
    }

    fun warmGreeting(
        assistantName: String,
        userName: String?,
        isAr: Boolean,
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
    ): String {
        val namePart = userName?.trim()?.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
        return if (isAr) {
            val salutation = when (hourOfDay) {
                in 5..11 -> "صباح الخير$namePart !"
                in 12..17 -> "أهلاً وسهلاً$namePart !"
                in 18..22 -> "مساء الخير$namePart !"
                else -> "سهرة هادئة$namePart !"
            }
            "$salutation أنا $assistantName، رفيقك المقرب. كيف يومك؟"
        } else {
            val salutation = when (hourOfDay) {
                in 5..11 -> "Bonjour$namePart !"
                in 12..17 -> "Salut$namePart !"
                in 18..22 -> "Bonsoir$namePart !"
                else -> "Encore debout$namePart ?"
            }
            "$salutation Je suis $assistantName, ton compagnon. Comment se passe ta journée ?"
        }
    }

    fun extractRenameTarget(original: String, norm: String): String? {
        val frPrefixes = listOf(
            "appelle-toi ", "appelle toi ", "tu t'appelles maintenant ", "tu t appelles maintenant ",
            "change ton nom en ", "renomme-toi en ", "renomme toi en ", "je t'appelle ", "je t appelle ",
            "je te nomme ", "ton nouveau nom est ", "je te baptise ",
        )
        for (p in frPrefixes) {
            if (norm.startsWith(p)) {
                val raw = original.drop(p.length).trim(' ', ':', '.', '!', '?', '"', '«', '»', '\'')
                val cleaned = raw.split(Regex("""\s+""")).take(2).joinToString(" ").trim()
                if (cleaned.length in 2..24) {
                    return cleaned.replaceFirstChar { it.titlecase(Locale.FRANCE) }
                }
            }
        }
        return null
    }

    fun extractRenameTargetAr(original: String, arNorm: String): String? {
        val arPrefixes = listOf(
            "غير اسمك الي ", "غير اسمك الى ", "بدل اسمك الي ", "بدل اسمك الى ",
            "اسمك الجديد هو ", "اسمك الجديد ", "ساناديك ", "سأناديك ", "اسميك ", "سميك ",
            "نادي عليك ", "من الان اسمك ",
        )
        for (p in arPrefixes) {
            if (arNorm.startsWith(p)) {
                val raw = original.drop(p.length).trim(' ', ':', '.', '!', '؟', '"', '«', '»')
                val cleaned = raw.split(Regex("""\s+""")).take(2).joinToString(" ").trim()
                if (cleaned.length in 2..24) {
                    return cleaned
                }
            }
        }
        return null
    }

    fun randomJoke(isAr: Boolean): String {
        val fr = listOf(
            "Que fait une fraise sur un cheval ? Tagada, tagada !",
            "Pourquoi les plongeurs plongent-ils toujours en arrière ? Parce que sinon ils tombent dans le bateau.",
            "Quel est le comble pour un électricien ? De ne pas être au courant !",
            "Pourquoi les canards sont-ils toujours à l’heure ? Parce qu’ils sont dans l’étang.",
            "Que dit un escargot quand il croise une limace ? « Oh, un nudiste ! »",
            "Pourquoi l’ordinateur est-il fatigué ? Parce qu’il a trop de fenêtres ouvertes.",
        )
        val ar = listOf(
            "قال المعلم للطالب: أعطني مثالاً على حيوان يعيش في الماء. قال: السمك. قال: وأخر؟ قال: أخت السمك!",
            "لماذا ذهب الكمبيوتر إلى الطبيب؟ لأنه أُصيب بفيروس!",
            "سألوا واحداً: ما هو أبطأ شيء في العالم؟ قال: يوم الأحد قبل الغداء.",
            "واحد اشترى ساعة ذكية، كل ما يشوف الوقت تسأله: هل أنت متأكد أنك أنجزت شيئاً اليوم؟",
        )
        return (if (isAr) ar else fr).random()
    }

    fun randomMotivation(userName: String?, isAr: Boolean): String {
        val nameSuffix = userName?.trim()?.takeIf { it.isNotBlank() }?.let { if (isAr) " يا $it" else " $it" }.orEmpty()
        val fr = listOf(
            "Un petit pas aujourd’hui vaut mieux qu’un plan parfait remis à demain$nameSuffix. Tu gères !",
            "Tu n’as pas besoin de tout finir maintenant$nameSuffix. Choisis juste la première étape et avance.",
            "Fais confiance à ce que tu construis$nameSuffix : chaque effort compte, même ceux qu’on ne voit pas encore.",
            "Respire un coup, recentre-toi$nameSuffix. Tu as déjà surmonté bien plus compliqué que ça.",
            "L’énergie suit l’action$nameSuffix. Lance-toi pour 5 minutes, le reste suivra naturellement.",
        )
        val ar = listOf(
            "خطوة صغيرة اليوم أفضل من خطة مثالية تُؤجَّل إلى الغد$nameSuffix. أنت قادر على الإنجاز!",
            "لا داعي لإنجاز كل شيء دفعة واحدة$nameSuffix، ابدأ بالخطوة الأهم فقط.",
            "ثق بنفسك$nameSuffix، كل مجهود تقوم به اليوم يبني نجاحك غداً.",
            "خذ نفساً عميقاً$nameSuffix، فقد تجاوزت أصعب من هذا من قبل وستنجح الآن أيضاً.",
        )
        return (if (isAr) ar else fr).random()
    }

    fun randomQuestion(isAr: Boolean): String {
        val fr = listOf(
            "Dis-moi, quel est le petit moment qui t’a fait sourire récemment ?",
            "Si tu pouvais maîtriser un nouveau talent dès demain matin, tu choisirais quoi ?",
            "Qu’est-ce qui te ferait le plus de bien là, tout de suite ?",
            "Quelle est la chose que tu repousses un peu et qu’on pourrait régler ensemble aujourd’hui ?",
            "Quel endroit t’apaise le plus quand tu as besoin de déconnecter ?",
        )
        val ar = listOf(
            "أخبرني، ما هي أجمل لحظة صغيرة أسعدتك مؤخراً؟",
            "لو استطعت تعلم مهارة جديدة غداً فوراً، ماذا ستختار؟",
            "ما أكثر شيء سيُشعرك بالراحة الآن؟",
            "ما هو المكان الذي يريح بالك عندما تحتاج إلى هدوء؟",
        )
        return (if (isAr) ar else fr).random()
    }

    fun breathingExercise(isAr: Boolean): String = if (isAr) {
        "هيا نتنفس معاً: استنشق ببطء لـ 4 ثوانٍ… احبس النفس لـ 4 ثوانٍ… ثم أخرج الزفير بهدوء لـ 6 ثوانٍ. كررها ثلاث مرات."
    } else {
        "On respire ensemble ? Inspire doucement 4 secondes… bloque 4 secondes… puis expire lentement 6 secondes. Fais-le trois fois, je suis là avec toi."
    }

    fun coinFlip(isAr: Boolean): String {
        val heads = Random.nextBoolean()
        return if (isAr) {
            if (heads) "رميت العملة: وجه (صورة)!" else "رميت العملة: ظهر (كتابة)!"
        } else {
            if (heads) "J’ai lancé la pièce : c’est Pile !" else "J’ai lancé la pièce : c’est Face !"
        }
    }

    fun diceRoll(isAr: Boolean): String {
        val v = Random.nextInt(1, 7)
        return if (isAr) "رميت النرد: حصلت على $v من 6." else "J’ai lancé le dé : tu obtiens $v sur 6 !"
    }

    /**
     * Evaluates simple safe arithmetic expressions like "15 * 4", "12 + 8", "100 / 4", "25 - 9",
     * plus French/Arabic phrasing ("combien font 12 fois 3", "كم يساوي 15 + 5").
     */
    fun tryEvaluateMath(input: String, norm: String, arNorm: String, isAr: Boolean): String? {
        val hasTrigger = norm.startsWith("combien font ") ||
            norm.startsWith("combien fait ") ||
            norm.startsWith("calcul ") ||
            norm.startsWith("calcule ") ||
            arNorm.startsWith("كم يساوي ") ||
            arNorm.startsWith("احسب ") ||
            Regex("""^\d+(?:[.,]\d+)?\s*[+\-*/x×÷]\s*\d+(?:[.,]\d+)?\s*\??$""").matches(norm.trim())

        if (!hasTrigger) return null

        val cleaned = input
            .replace(Regex("""^(combien font|combien fait|calcule|calcul|كم يساوي|احسب)\s+""", RegexOption.IGNORE_CASE), "")
            .replace("fois", "*", ignoreCase = true)
            .replace("multiplie par", "*", ignoreCase = true)
            .replace("multiplié par", "*", ignoreCase = true)
            .replace("divise par", "/", ignoreCase = true)
            .replace("divisé par", "/", ignoreCase = true)
            .replace("plus", "+", ignoreCase = true)
            .replace("moins", "-", ignoreCase = true)
            .replace("×", "*")
            .replace("÷", "/")
            .replace("x", "*")
            .replace("X", "*")
            .replace(",", ".")
            .trim(' ', '?', '؟', '.', '=')

        val m = Regex("""^(-?\d+(?:\.\d+)?)\s*([+\-*/])\s*(-?\d+(?:\.\d+)?)$""").find(cleaned) ?: return null
        val a = m.groupValues[1].toDoubleOrNull() ?: return null
        val op = m.groupValues[2]
        val b = m.groupValues[3].toDoubleOrNull() ?: return null

        val res = when (op) {
            "+" -> a + b
            "-" -> a - b
            "*" -> a * b
            "/" -> {
                if (b == 0.0) {
                    return if (isAr) "لا يمكن القسمة على صفر!" else "Impossible de diviser par zéro !"
                }
                a / b
            }
            else -> return null
        }

        val formatted = if (res == res.roundToLong().toDouble()) {
            res.roundToLong().toString()
        } else {
            String.format(Locale.US, "%.2f", res).trimEnd('0').trimEnd('.')
        }
        return if (isAr) "النتيجة هي $formatted." else "Ça fait $formatted."
    }

    fun friendSmallTalkReply(
        norm: String,
        arNorm: String,
        assistantName: String,
        userName: String?,
        isAr: Boolean,
    ): String? {
        val cleanFr = norm.trim(' ', '?', '.', '!', ':', ';')
        val cleanAr = arNorm.trim(' ', '?', '؟', '.', '!', ':', ';')
        val namePart = userName?.trim()?.takeIf { it.isNotBlank() }?.let { if (isAr) " يا $it" else " $it" }.orEmpty()

        // How are you
        if (cleanFr in setOf("ca va", "comment vas-tu", "comment vas tu", "tu vas bien", "comment ca va") ||
            cleanAr in setOf("كيف حالك", "شلونك", "عامل ايه", "كيفك", "لاباس")
        ) {
            return if (isAr) {
                "أنا بخير والحمد لله$namePart، وأسعد دائماً بحديثك! كيف تشعر اليوم؟"
            } else {
                "Super bien$namePart, et encore mieux quand on discute ! Et toi, comment tu te sens aujourd’hui ?"
            }
        }

        // Thanks
        if (cleanFr in setOf("merci", "merci beaucoup", "t'es cool", "tes cool", "t'es genial", "bravo", "super", "t'es le meilleur") ||
            cleanAr in setOf("شكرا", "شكرا لك", "مشكور", "يعطيك العافيه", "رائع", "احسنت")
        ) {
            return if (isAr) {
                "العفو$namePart! هذا واجبي كصديقك. أنا دائماً هنا لك."
            } else {
                "Avec plaisir$namePart ! C’est normal entre amis, je suis toujours là si tu as besoin."
            }
        }

        // Tired
        if (cleanFr.contains("je suis fatigue") || cleanFr.contains("j'suis fatigue") || cleanFr.contains("epuise") || cleanFr.contains("creve") ||
            cleanAr.contains("انا متعب") || cleanAr.contains("تعبان") || cleanAr.contains("مرهق")
        ) {
            return if (isAr) {
                "سلامتك من التعب$namePart. خذ استراحة قصيرة، اشرب كأس ماء، ولا تضغط على نفسك. تريد أن أبدأ تمرين تنفس هادئ؟"
            } else {
                "Je comprends$namePart, écoute ton énergie. Fais une vraie petite pause, bois un verre d’eau et souffle un peu. Tu veux qu’on fasse un exercice de respiration ?"
            }
        }

        // Stressed / anxious
        if (cleanFr.contains("je stresse") || cleanFr.contains("stresse") || cleanFr.contains("angoisse") || cleanFr.contains("pas bien") ||
            cleanAr.contains("متوتر") || cleanAr.contains("قلق") || cleanAr.contains("مضغوط")
        ) {
            return if (isAr) {
                "أنا معك$namePart، لا تقلق. خذ نفساً عميقاً وأخبرني ما الذي يشغل بالك لنقسمه خطوة بخطوة."
            } else {
                "Je suis avec toi$namePart. On va prendre ça une étape à la fois. Dis-moi ce qui te pèse, ou demande-moi « respire avec moi » pour souffler."
            }
        }

        // Bored / lonely
        if (cleanFr.contains("je m'ennuie") || cleanFr.contains("je m ennuie") || cleanFr.contains("je me sens seul") ||
            cleanAr.contains("اشعر بالملل") || cleanAr.contains("ملل") || cleanAr.contains("وحيد")
        ) {
            return if (isAr) {
                "أنا هنا معك$namePart! تريد نكتة خفيفة، سؤالاً ممتعاً للنقاش، أم نرمي النرد؟"
            } else {
                "Je te tiens compagnie$namePart ! Tu veux une blague, une question sympa pour discuter, ou qu’on lance un dé ?"
            }
        }

        // Good night
        if (cleanFr in setOf("bonne nuit", "a demain", "je vais dormir", "je vais me coucher") ||
            cleanAr in setOf("تصبح علي خير", "ليله سعيده", "اراكم غدا", "ساذهب للنوم")
        ) {
            return if (isAr) {
                "تصبح على خير وأحلام سعيدة$namePart! سأكون هنا غداً صباحاً — $assistantName."
            } else {
                "Bonne nuit$namePart, repose-toi bien ! Je serai là dès demain matin."
            }
        }

        return null
    }
}
