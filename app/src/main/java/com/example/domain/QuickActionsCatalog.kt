package com.example.domain

enum class QuickActionCategory(
    val id: String,
    val labelFr: String,
    val labelAr: String,
) {
    QUICK("quick", "Actions rapides", "إجراءات سريعة"),
    MEMORY("memory", "Fiches & Mémoire", "الملاحظات والذاكرة"),
    COMPANION("companion", "Compagnon & Bien-être", "الرفيق والراحة"),
    TEMPLATES("templates", "Modèles de fiches", "قوالب الملاحظات"),
}

enum class QuickActionKind {
    SEND_PROMPT,
    OPEN_NEW_NOTE,
    OPEN_VOICE_LIBRARY,
    OPEN_MEMORY_AUDIT,
    CREATE_TEMPLATE_NOTE,
}

data class QuickActionItem(
    val id: String,
    val category: QuickActionCategory,
    val kind: QuickActionKind,
    val titleFr: String,
    val titleAr: String,
    val subtitleFr: String,
    val subtitleAr: String,
    val promptFr: String,
    val promptAr: String,
    val templateTitleFr: String = "",
    val templateTitleAr: String = "",
    val templateContentFr: String = "",
    val templateContentAr: String = "",
    val templateCategory: String = "Tâches",
    val isPinnedOnStrip: Boolean = false,
) {
    fun title(isArabic: Boolean): String = if (isArabic) titleAr else titleFr
    fun subtitle(isArabic: Boolean): String = if (isArabic) subtitleAr else subtitleFr
    fun prompt(isArabic: Boolean): String = if (isArabic) promptAr else promptFr
    fun templateTitle(isArabic: Boolean): String = if (isArabic) templateTitleAr else templateTitleFr
    fun templateContent(isArabic: Boolean): String = if (isArabic) templateContentAr else templateContentFr
}

object QuickActionsCatalog {
    val items: List<QuickActionItem> = listOf(
        // Pinned Quick Strip + Quick Actions
        QuickActionItem(
            id = "timer_5",
            category = QuickActionCategory.QUICK,
            kind = QuickActionKind.SEND_PROMPT,
            titleFr = "Minuteur 5 min",
            titleAr = "مؤقت 5 دقائق",
            subtitleFr = "Lance un minuteur système instantané",
            subtitleAr = "يشغّل مؤقتاً فورياً على الهاتف",
            promptFr = "Minuteur 5 minutes",
            promptAr = "مؤقت 5 دقائق",
            isPinnedOnStrip = true,
        ),
        QuickActionItem(
            id = "shopping_add",
            category = QuickActionCategory.QUICK,
            kind = QuickActionKind.SEND_PROMPT,
            titleFr = "Courses rapides",
            titleAr = "قائمة التسوق",
            subtitleFr = "Ajoute ou consulte ta liste de courses",
            subtitleAr = "أضف عناصر إلى قائمة التسوق",
            promptFr = "Qu’y a-t-il dans ma liste de courses ?",
            promptAr = "ماذا يوجد في قائمة التسوق؟",
            isPinnedOnStrip = true,
        ),
        QuickActionItem(
            id = "new_note",
            category = QuickActionCategory.MEMORY,
            kind = QuickActionKind.OPEN_NEW_NOTE,
            titleFr = "Nouvelle fiche",
            titleAr = "ملاحظة جديدة",
            subtitleFr = "Crée un post-it ou une liste à cocher",
            subtitleAr = "أنشئ ملاحظة أو قائمة مهام",
            promptFr = "",
            promptAr = "",
            isPinnedOnStrip = true,
        ),
        QuickActionItem(
            id = "alarm_morning",
            category = QuickActionCategory.QUICK,
            kind = QuickActionKind.SEND_PROMPT,
            titleFr = "Alarme 7h30",
            titleAr = "منبه 7:30",
            subtitleFr = "Règle une alarme pour demain matin",
            subtitleAr = "اضبط منبهاً للصباح",
            promptFr = "Alarme à 7h30",
            promptAr = "منبه الساعة 7:30",
        ),
        QuickActionItem(
            id = "open_camera",
            category = QuickActionCategory.QUICK,
            kind = QuickActionKind.SEND_PROMPT,
            titleFr = "Ouvrir caméra",
            titleAr = "فتح الكاميرا",
            subtitleFr = "Lance l’appareil photo rapidement",
            subtitleAr = "افتح الكاميرا بسرعة",
            promptFr = "Ouvre l'appareil photo",
            promptAr = "افتح الكاميرا",
        ),
        // Memory & Notes
        QuickActionItem(
            id = "summary_notes",
            category = QuickActionCategory.MEMORY,
            kind = QuickActionKind.SEND_PROMPT,
            titleFr = "Synthèse fiches",
            titleAr = "ملخص الملاحظات",
            subtitleFr = "Résumé intelligent des priorités et rappels",
            subtitleAr = "ملخص ذكي لأهم الملاحظات والمواعيد",
            promptFr = "Fais-moi une synthèse courte de mes fiches et signale les priorités.",
            promptAr = "أعطني ملخصاً قصيراً لملاحظاتي وأبرز الأولويات.",
            isPinnedOnStrip = true,
        ),
        QuickActionItem(
            id = "memory_audit",
            category = QuickActionCategory.MEMORY,
            kind = QuickActionKind.OPEN_MEMORY_AUDIT,
            titleFr = "Audit mémoire",
            titleAr = "تدقيق الذاكرة",
            subtitleFr = "Détecte doublons, classements et contradictions",
            subtitleAr = "اكشف التكرارات والتناقضات ونظّم الملاحظات",
            promptFr = "Analyse mes fiches",
            promptAr = "حلل ملاحظاتي",
        ),
        QuickActionItem(
            id = "voice_library",
            category = QuickActionCategory.QUICK,
            kind = QuickActionKind.OPEN_VOICE_LIBRARY,
            titleFr = "Voix & langues",
            titleAr = "مكتبة الأصوات",
            subtitleFr = "Choisis ou télécharge des voix hors ligne",
            subtitleAr = "اختر أو حمّل أصواتاً دون إنترنت",
            promptFr = "",
            promptAr = "",
            isPinnedOnStrip = true,
        ),
        // Companion & Wellbeing
        QuickActionItem(
            id = "motivate",
            category = QuickActionCategory.COMPANION,
            kind = QuickActionKind.SEND_PROMPT,
            titleFr = "Motive-moi",
            titleAr = "حفّزني",
            subtitleFr = "Un mot positif et énergisant sur mesure",
            subtitleAr = "كلمة تشجيعية دافئة ومُلهمة",
            promptFr = "Motive-moi",
            promptAr = "حفزني بكلمة حلوة",
        ),
        QuickActionItem(
            id = "breathe",
            category = QuickActionCategory.COMPANION,
            kind = QuickActionKind.SEND_PROMPT,
            titleFr = "Pause calme",
            titleAr = "تمرين تنفس",
            subtitleFr = "Exercice rapide de respiration 4-4-4",
            subtitleAr = "تمرين تنفس سريع لتخفيف التوتر",
            promptFr = "Guide-moi dans un exercice de respiration calme en 3 étapes courtes.",
            promptAr = "ساعدني في تمرين تنفس هادئ من 3 خطوات قصيرة.",
        ),
        QuickActionItem(
            id = "joke",
            category = QuickActionCategory.COMPANION,
            kind = QuickActionKind.SEND_PROMPT,
            titleFr = "Petite blague",
            titleAr = "نكتة لطيفة",
            subtitleFr = "Détente rapide avec une touche d’humour",
            subtitleAr = "ابتسامة سريعة بلمسة خفيفة",
            promptFr = "Raconte-moi une blague courte",
            promptAr = "احكي لي نكتة قصيرة",
        ),
        // Reusable Templates -> directly saved & opened in Fiches!
        QuickActionItem(
            id = "tpl_daily_plan",
            category = QuickActionCategory.TEMPLATES,
            kind = QuickActionKind.CREATE_TEMPLATE_NOTE,
            titleFr = "Plan du jour",
            titleAr = "خطة اليوم",
            subtitleFr = "Crée une checklist avec 3 priorités du jour",
            subtitleAr = "قائمة جاهزة بأولويات اليوم",
            promptFr = "",
            promptAr = "",
            templateTitleFr = "Priorités du jour",
            templateTitleAr = "أولويات اليوم",
            templateContentFr = "- [ ] Priorité n°1\n- [ ] Tâche importante\n- [ ] Moment pour moi",
            templateContentAr = "- [ ] الأولوية الأولى\n- [ ] مهمة أساسية\n- [ ] وقت للراحة",
            templateCategory = "Tâches",
        ),
        QuickActionItem(
            id = "tpl_meeting",
            category = QuickActionCategory.TEMPLATES,
            kind = QuickActionKind.CREATE_TEMPLATE_NOTE,
            titleFr = "Notes réunion",
            titleAr = "ملخص اجتماع",
            subtitleFr = "Modèle structuré : Sujet, Décisions, Actions",
            subtitleAr = "قالب منظم: الموضوع، القرارات، الخطوات",
            promptFr = "",
            promptAr = "",
            templateTitleFr = "Compte-rendu réunion",
            templateTitleAr = "محضر اجتماع",
            templateContentFr = "Objet :\n- [ ] Décision clé\n- [ ] Action à suivre",
            templateContentAr = "الموضوع:\n- [ ] القرار الرئيسي\n- [ ] الخطوة التالية",
            templateCategory = "Rendez-vous",
        ),
        QuickActionItem(
            id = "tpl_travel",
            category = QuickActionCategory.TEMPLATES,
            kind = QuickActionKind.CREATE_TEMPLATE_NOTE,
            titleFr = "Checklist voyage",
            titleAr = "حقيبة السفر",
            subtitleFr = "Papiers, chargeurs, trousse et essentiels",
            subtitleAr = "الوثائق، الشواحن، والأساسيات",
            promptFr = "",
            promptAr = "",
            templateTitleFr = "Check-list voyage",
            templateTitleAr = "قائمة السفر",
            templateContentFr = "- [ ] Pièce d'identité / passeport\n- [ ] Chargeur & batterie\n- [ ] Clés & écouteurs\n- [ ] Trousse de toilette",
            templateContentAr = "- [ ] الهوية / جواز السفر\n- [ ] الشاحن والبطارية\n- [ ] المفاتيح والسماعات\n- [ ] المستلزمات الشخصية",
            templateCategory = "Achats",
        ),
    )

    fun stripShortcuts(): List<QuickActionItem> = items.filter { it.isPinnedOnStrip }

    fun filter(category: QuickActionCategory?, query: String, isArabic: Boolean): List<QuickActionItem> {
        val q = query.trim().lowercase()
        return items.filter { item ->
            val matchesCat = category == null || item.category == category
            val matchesQuery = q.isEmpty() ||
                item.title(isArabic).lowercase().contains(q) ||
                item.subtitle(isArabic).lowercase().contains(q) ||
                item.prompt(isArabic).lowercase().contains(q)
            matchesCat && matchesQuery
        }
    }
}
