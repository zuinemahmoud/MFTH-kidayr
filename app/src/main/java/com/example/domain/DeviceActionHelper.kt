package com.example.domain

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URLEncoder

object DeviceActionHelper {

    private val COMMON_APP_ALIASES = mapOf(
        "appareil photo" to listOf("camera", "photo", "appareil"),
        "camera" to listOf("camera", "photo"),
        "photos" to listOf("photos", "gallery", "galerie"),
        "galerie" to listOf("gallery", "photos", "galerie"),
        "calculatrice" to listOf("calculator", "calc", "calculatrice"),
        "horloge" to listOf("clock", "alarm", "horloge", "reveil"),
        "reveil" to listOf("clock", "alarm", "horloge", "reveil"),
        "messages" to listOf("messaging", "message", "sms", "mms"),
        "sms" to listOf("messaging", "message", "sms"),
        "telephone" to listOf("dialer", "phone", "telephone", "appels"),
        "appels" to listOf("dialer", "phone", "telephone", "appels"),
        "contacts" to listOf("contacts", "carnet"),
        "parametres" to listOf("settings", "parametres", "reglages"),
        "reglages" to listOf("settings", "parametres", "reglages"),
        "navigateur" to listOf("chrome", "browser", "internet", "firefox"),
        "chrome" to listOf("chrome", "browser"),
        "youtube" to listOf("youtube"),
        "spotify" to listOf("spotify", "musique", "music"),
        "musique" to listOf("spotify", "music", "musique"),
        "play store" to listOf("vending", "playstore", "store"),
        "fichiers" to listOf("files", "documents", "fichiers", "explorer"),
        "maps" to listOf("maps", "plans", "navigation", "waze"),
        "plans" to listOf("maps", "plans"),
        "gmail" to listOf("gmail", "mail", "email"),
        "mail" to listOf("gmail", "mail", "email", "courrier"),
        "الكاميرا" to listOf("camera", "photo", "appareil"),
        "كاميرا" to listOf("camera", "photo"),
        "الصور" to listOf("photos", "gallery", "galerie"),
        "الساعة" to listOf("clock", "alarm", "horloge"),
        "الآلة الحاسبة" to listOf("calculator", "calc"),
        "الحاسبة" to listOf("calculator", "calc"),
        "الرسائل" to listOf("messaging", "message", "sms"),
        "الهاتف" to listOf("dialer", "phone", "telephone"),
        "جهات الاتصال" to listOf("contacts"),
        "الإعدادات" to listOf("settings", "parametres"),
        "اعدادات" to listOf("settings", "parametres"),
        "يوتيوب" to listOf("youtube"),
        "واتساب" to listOf("whatsapp"),
        "كروم" to listOf("chrome", "browser"),
        "المتصفح" to listOf("chrome", "browser", "firefox"),
        "خرائط" to listOf("maps", "plans"),
        "الخرائط" to listOf("maps", "plans"),
        "البريد" to listOf("gmail", "mail", "email"),
        "جيميل" to listOf("gmail", "mail"),
    )

    fun openAppByName(context: Context, rawQuery: String, isArabic: Boolean = false): Pair<Boolean, String> {
        val query = rawQuery.trim().lowercase()
        val normQuery = FrenchDateParser.normalize(query)
        if (normQuery.isBlank()) {
            return false to (if (isArabic) "حدد اسم التطبيق الذي تريد فتحه." else "Précise quelle application tu souhaites ouvrir.")
        }

        val pm = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val resolveInfos = runCatching {
            pm.queryIntentActivities(launcherIntent, 0)
        }.getOrNull().orEmpty()

        if (resolveInfos.isEmpty()) {
            return false to (if (isArabic) "تعذر الوصول إلى تطبيقات الجهاز." else "Impossible d'accéder aux applications de l'appareil.")
        }

        // 1. Direct label match
        for (info in resolveInfos) {
            val label = info.loadLabel(pm).toString()
            val normLabel = FrenchDateParser.normalize(label)
            if (normLabel.equals(normQuery, ignoreCase = true) || normLabel.contains(normQuery) || normQuery.contains(normLabel)) {
                val pkg = info.activityInfo.packageName
                val launch = pm.getLaunchIntentForPackage(pkg)
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launch)
                    return true to (if (isArabic) "أفتح $label." else "J’ouvre $label.")
                }
            }
        }

        // 2. Alias match for standard apps
        val aliases = COMMON_APP_ALIASES[normQuery]
            ?: COMMON_APP_ALIASES.entries.firstOrNull { normQuery.contains(it.key) || query.contains(it.key) }?.value
            ?: emptyList()

        if (aliases.isNotEmpty()) {
            for (info in resolveInfos) {
                val label = info.loadLabel(pm).toString()
                val pkg = info.activityInfo.packageName.lowercase()
                val normLabel = FrenchDateParser.normalize(label)
                if (aliases.any { alias -> normLabel.contains(alias) || pkg.contains(alias) }) {
                    val launch = pm.getLaunchIntentForPackage(info.activityInfo.packageName)
                    if (launch != null) {
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(launch)
                        return true to (if (isArabic) "أفتح $label." else "J’ouvre $label.")
                    }
                }
            }
        }

        return false to (if (isArabic) "لم أجد التطبيق « $rawQuery » على هاتفك." else "Je n’ai pas trouvé l’application « $rawQuery » sur ton téléphone.")
    }

    fun performWebSearch(context: Context, rawQuery: String, isArabic: Boolean = false): Pair<Boolean, String> {
        val query = rawQuery.trim()
        if (query.isBlank()) {
            return false to (if (isArabic) "حدد عبارة البحث." else "Précise ta recherche.")
        }

        return try {
            val intent = Intent(Intent.ACTION_WEB_SEARCH).apply {
                putExtra(SearchManager.QUERY, query)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                true to (if (isArabic) "جاري البحث عن « $query »." else "Je lance la recherche pour « $query ».")
            } else {
                val encoded = URLEncoder.encode(query, "UTF-8")
                val fallback = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
                true to (if (isArabic) "جاري البحث عن « $query »." else "Je lance la recherche pour « $query ».")
            }
        } catch (e: Exception) {
            false to (if (isArabic) "تعذر فتح المتصفح: ${e.localizedMessage ?: "خطأ"}" else "Impossible d’ouvrir le navigateur : ${e.localizedMessage ?: "erreur"}")
        }
    }
}
