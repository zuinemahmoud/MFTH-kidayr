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

        // 1. Direct label match ranked: exact -> startsWith -> contains (ignore 1-char labels)
        val rankedMatch = resolveInfos
            .mapNotNull { info ->
                val label = info.loadLabel(pm).toString()
                val normLabel = FrenchDateParser.normalize(label).trim()
                if (normLabel.isEmpty()) return@mapNotNull null
                val score = when {
                    normLabel == normQuery -> 3
                    normQuery.length >= 2 && normLabel.startsWith(normQuery) -> 2
                    normLabel.length >= 2 && normQuery.startsWith(normLabel) -> 2
                    normQuery.length >= 3 && normLabel.contains(normQuery) -> 1
                    normLabel.length >= 3 && normQuery.contains(normLabel) -> 1
                    else -> 0
                }
                if (score > 0) Triple(info, label, score) else null
            }
            .maxByOrNull { it.third }

        if (rankedMatch != null) {
            val (info, label) = rankedMatch
            if (launchPackageSafely(context, info.activityInfo.packageName)) {
                return true to (if (isArabic) "أفتح $label." else "J’ouvre $label.")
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
                    if (launchPackageSafely(context, info.activityInfo.packageName)) {
                        return true to (if (isArabic) "أفتح $label." else "J’ouvre $label.")
                    }
                }
            }
        }

        return false to (if (isArabic) "لم أجد التطبيق « $rawQuery » على هاتفك." else "Je n’ai pas trouvé l’application « $rawQuery » sur ton téléphone.")
    }

    private fun launchPackageSafely(context: Context, packageName: String): Boolean =
        runCatching {
            val launch = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launch)
            true
        }.getOrDefault(false)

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

    fun setTimer(context: Context, seconds: Int, label: String?, isArabic: Boolean = false): Pair<Boolean, String> {
        val safeSeconds = seconds.coerceAtLeast(1)
        val cleanLabel = label?.trim().orEmpty().ifBlank { if (isArabic) "مؤقت" else "Minuteur" }
        return try {
            val intent = Intent(android.provider.AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(android.provider.AlarmClock.EXTRA_LENGTH, safeSeconds)
                putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, cleanLabel)
                putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                val formatted = formatDuration(safeSeconds, isArabic)
                true to (if (isArabic) "ضبطت مؤقتاً لمدة $formatted." else "Minuteur réglé pour $formatted.")
            } else {
                false to (if (isArabic) "لم أجد تطبيق الساعة على جهازك." else "Aucune application d’horloge disponible pour le minuteur.")
            }
        } catch (e: Exception) {
            false to (if (isArabic) "تعذر ضبط المؤقت: ${e.localizedMessage ?: "خطأ"}" else "Impossible de régler le minuteur : ${e.localizedMessage ?: "erreur"}")
        }
    }

    fun setAlarm(context: Context, hour: Int, minute: Int, label: String?, isArabic: Boolean = false): Pair<Boolean, String> {
        val safeH = hour.coerceIn(0, 23)
        val safeM = minute.coerceIn(0, 59)
        val cleanLabel = label?.trim().orEmpty().ifBlank { if (isArabic) "منبه" else "Réveil" }
        val timeStr = "%02d:%02d".format(java.util.Locale.US, safeH, safeM)
        return try {
            val intent = Intent(android.provider.AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(android.provider.AlarmClock.EXTRA_HOUR, safeH)
                putExtra(android.provider.AlarmClock.EXTRA_MINUTES, safeM)
                putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, cleanLabel)
                putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                true to (if (isArabic) "ضبطت المنبه الساعة $timeStr." else "Alarme réglée pour $timeStr.")
            } else {
                false to (if (isArabic) "لم أجد تطبيق الساعة على جهازك." else "Aucune application d’horloge disponible pour l’alarme.")
            }
        } catch (e: Exception) {
            false to (if (isArabic) "تعذر ضبط المنبه: ${e.localizedMessage ?: "خطأ"}" else "Impossible de régler l’alarme : ${e.localizedMessage ?: "erreur"}")
        }
    }

    fun openDialer(context: Context, rawTarget: String, isArabic: Boolean = false): Pair<Boolean, String> {
        val digits = rawTarget.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
        return try {
            val uri = if (digits.isNotEmpty()) Uri.parse("tel:$digits") else Uri.parse("tel:")
            val intent = Intent(Intent.ACTION_DIAL, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true to if (digits.isNotEmpty()) {
                if (isArabic) "أفتح الهاتف للاتصال بـ $digits." else "J’ouvre le téléphone pour appeler $digits."
            } else {
                if (isArabic) "أفتح تطبيق الهاتف." else "J’ouvre le téléphone."
            }
        } catch (e: Exception) {
            false to (if (isArabic) "تعذر فتح تطبيق الهاتف." else "Impossible d’ouvrir le téléphone.")
        }
    }

    fun openSms(context: Context, rawTarget: String, body: String?, isArabic: Boolean = false): Pair<Boolean, String> {
        val digits = rawTarget.filter { it.isDigit() || it == '+' }
        return try {
            val uri = if (digits.isNotEmpty()) Uri.parse("smsto:$digits") else Uri.parse("smsto:")
            val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
                if (!body.isNullOrBlank()) putExtra("sms_body", body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true to (if (isArabic) "أفتح تطبيق الرسائل." else "J’ouvre les messages.")
        } catch (e: Exception) {
            false to (if (isArabic) "تعذر فتح تطبيق الرسائل." else "Impossible d’ouvrir les messages.")
        }
    }

    fun shareText(context: Context, text: String, isArabic: Boolean = false): Pair<Boolean, String> {
        val clean = text.trim()
        if (clean.isEmpty()) {
            return false to (if (isArabic) "لا يوجد نص للمشاركة." else "Rien à partager pour l’instant.")
        }
        return try {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, clean)
            }
            val chooser = Intent.createChooser(
                send,
                if (isArabic) "مشاركة عبر" else "Partager avec",
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true to (if (isArabic) "أفتح نافذة المشاركة." else "J’ouvre le menu de partage.")
        } catch (e: Exception) {
            false to (if (isArabic) "تعذر فتح نافذة المشاركة." else "Impossible d’ouvrir le partage.")
        }
    }

    fun copyToClipboard(
        context: Context,
        text: String,
        label: String = "Mémo",
        isArabic: Boolean = false,
    ): Pair<Boolean, String> {
        val clean = text.trim()
        if (clean.isEmpty()) {
            return false to (if (isArabic) "لا يوجد نص للنسخ." else "Rien à copier.")
        }
        return runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText(label, clean))
            val preview = if (clean.length <= 50) clean else clean.take(47) + "…"
            true to (if (isArabic) "تم النسخ إلى الحافظة: « $preview »." else "Copié dans le presse-papier : « $preview ».")
        }.getOrElse {
            false to (if (isArabic) "تعذر النسخ إلى الحافظة." else "Impossible d’accéder au presse-papier.")
        }
    }

    fun readClipboard(context: Context, isArabic: Boolean = false): Pair<Boolean, String> {
        return runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            val clip = cm.primaryClip
            val itemText = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
            if (itemText.isEmpty()) {
                false to (if (isArabic) "الحافظة فارغة حالياً." else "Le presse-papier est vide.")
            } else {
                true to itemText
            }
        }.getOrElse {
            false to (if (isArabic) "تعذر قراءة الحافظة." else "Impossible de lire le presse-papier.")
        }
    }

    private val COMMON_WEBSITES = mapOf(
        "youtube" to "https://www.youtube.com",
        "يوتيوب" to "https://www.youtube.com",
        "google" to "https://www.google.com",
        "جوجل" to "https://www.google.com",
        "غوغل" to "https://www.google.com",
        "wikipedia" to "https://fr.wikipedia.org",
        "ويكيبيديا" to "https://ar.wikipedia.org",
        "chatgpt" to "https://chatgpt.com",
        "github" to "https://github.com",
        "facebook" to "https://www.facebook.com",
        "فيسبوك" to "https://www.facebook.com",
        "instagram" to "https://www.instagram.com",
        "انستغرام" to "https://www.instagram.com",
        "tiktok" to "https://www.tiktok.com",
        "تيك توك" to "https://www.tiktok.com",
        "reddit" to "https://www.reddit.com",
        "twitter" to "https://x.com",
        "x" to "https://x.com",
        "netflix" to "https://www.netflix.com",
        "amazon" to "https://www.amazon.fr",
        "linkedin" to "https://www.linkedin.com",
        "gmail" to "https://mail.google.com",
        "twitch" to "https://www.twitch.tv",
        "soundcloud" to "https://soundcloud.com",
        "spotify" to "https://open.spotify.com",
        "deezer" to "https://www.deezer.com",
    )

    fun normalizeWebsiteUrl(rawSite: String): String? {
        val clean = rawSite.trim(' ', '"', '«', '»', '.', '!', '؟')
        if (clean.isEmpty()) return null
        val norm = FrenchDateParser.normalize(clean)
        COMMON_WEBSITES[norm]?.let { return it }
        COMMON_WEBSITES[clean.lowercase()]?.let { return it }
        if (clean.startsWith("https://", ignoreCase = true) || clean.startsWith("http://", ignoreCase = true)) {
            return clean
        }
        val compact = clean.replace(" ", "")
        return if (compact.contains(".") && !compact.contains("..")) {
            "https://$compact"
        } else {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            "https://www.google.com/search?q=$encoded"
        }
    }

    fun openWebsite(context: Context, rawSite: String, isArabic: Boolean = false): Pair<Boolean, String> {
        val url = normalizeWebsiteUrl(rawSite)
            ?: return false to (if (isArabic) "حدد اسم الموقع الإلكتروني." else "Précise le site web à ouvrir.")
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true to (if (isArabic) "أفتح الموقع: $url" else "J’ouvre le site : $url")
        } catch (e: Exception) {
            false to (if (isArabic) "تعذر فتح الموقع: ${e.localizedMessage ?: "خطأ"}" else "Impossible d’ouvrir le site : ${e.localizedMessage ?: "erreur"}")
        }
    }

    fun openMusic(context: Context, query: String? = null, isArabic: Boolean = false): Pair<Boolean, String> {
        val cleanQuery = query?.trim().orEmpty()
        if (cleanQuery.isNotEmpty()) {
            val searchMusicIntent = Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                putExtra(android.provider.MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                putExtra(SearchManager.QUERY, cleanQuery)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (searchMusicIntent.resolveActivity(context.packageManager) != null &&
                runCatching { context.startActivity(searchMusicIntent); true }.getOrDefault(false)
            ) {
                return true to (if (isArabic) "أشغّل موسيقى: « $cleanQuery »." else "Je lance la musique : « $cleanQuery ».")
            }
            // Fallback to opening a music streaming search on YouTube Music / browser if no media search receiver responds
            val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
            val ytMusicIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://music.youtube.com/search?q=$encoded")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(ytMusicIntent); true }.getOrDefault(false)) {
                return true to (if (isArabic) "أبحث عن موسيقى « $cleanQuery »." else "Je lance « $cleanQuery » sur la musique.")
            }
        }

        // Open user's installed music app directly
        val selector = runCatching {
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }.getOrNull()
        if (selector != null && selector.resolveActivity(context.packageManager) != null &&
            runCatching { context.startActivity(selector); true }.getOrDefault(false)
        ) {
            return true to (if (isArabic) "أفتح تطبيق الموسيقى." else "J’ouvre ton lecteur de musique.")
        }

        val knownPackages = listOf(
            "com.spotify.music",
            "com.google.android.apps.youtube.music",
            "deezer.android.app",
            "com.sec.android.app.music",
            "com.apple.android.music",
            "org.videolan.vlc",
        )
        for (pkg in knownPackages) {
            if (launchPackageSafely(context, pkg)) {
                return true to (if (isArabic) "أفتح تطبيق الموسيقى." else "J’ouvre la musique.")
            }
        }

        return openAppByName(context, "musique", isArabic)
    }

    /**
     * Opens the user's Calendar app pre-filled with a plan step or reminder via
     * zero-permission Intent.ACTION_INSERT (no READ_CALENDAR / WRITE_CALENDAR needed).
     */
    fun openCalendarInsert(
        context: Context,
        title: String,
        description: String = "",
        beginTimeMs: Long? = null,
        isArabic: Boolean = false,
    ): Pair<Boolean, String> {
        val cleanTitle = title.trim().ifBlank { if (isArabic) "تذكير" else "Étape de plan" }
        return try {
            val intent = Intent(Intent.ACTION_INSERT).apply {
                data = android.provider.CalendarContract.Events.CONTENT_URI
                putExtra(android.provider.CalendarContract.Events.TITLE, cleanTitle)
                if (description.isNotBlank()) {
                    putExtra(android.provider.CalendarContract.Events.DESCRIPTION, description.trim())
                }
                if (beginTimeMs != null) {
                    putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, beginTimeMs)
                    putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, beginTimeMs + 3_600_000L)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                true to (if (isArabic) "أفتح التقويم لإضافة « $cleanTitle »." else "J’ouvre l’agenda pour « $cleanTitle ».")
            } else {
                false to (if (isArabic) "لم أجد تطبيق تقويم على جهازك." else "Aucune application d’agenda disponible.")
            }
        } catch (e: Exception) {
            false to (if (isArabic) "تعذر فتح التقويم: ${e.localizedMessage ?: "خطأ"}" else "Impossible d’ouvrir l’agenda : ${e.localizedMessage ?: "erreur"}")
        }
    }

    enum class VolumeCommand {
        UP,
        DOWN,
        MUTE,
        UNMUTE,
    }

    /**
     * Toggles the rear camera torch via CameraManager.setTorchMode (zero CAMERA permission required).
     */
    fun setFlashlight(context: Context, enable: Boolean, isArabic: Boolean = false): Pair<Boolean, String> {
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? android.hardware.camera2.CameraManager
                ?: return false to (if (isArabic) "المصباح غير متاح على هذا الجهاز." else "Lampe torche indisponible sur cet appareil.")
            val torchId = cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(android.hardware.camera2.CameraCharacteristics.LENS_FACING)
                hasFlash && facing == android.hardware.camera2.CameraCharacteristics.LENS_FACING_BACK
            } ?: cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id)
                    .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return false to (if (isArabic) "لم يتم العثور على مصباح فلاش." else "Aucun flash détecté sur cet appareil.")

            cm.setTorchMode(torchId, enable)
            true to if (enable) {
                if (isArabic) "تم تشغيل المصباح." else "Lampe allumée."
            } else {
                if (isArabic) "تم إطفاء المصباح." else "Lampe éteinte."
            }
        } catch (e: Exception) {
            false to (if (isArabic) "تعذر التحكم في المصباح: ${e.localizedMessage ?: "خطأ"}" else "Impossible de piloter la lampe : ${e.localizedMessage ?: "erreur"}")
        }
    }

    /**
     * Adjusts media stream volume via AudioManager (zero permissions required).
     */
    fun adjustVolume(context: Context, command: VolumeCommand, isArabic: Boolean = false): Pair<Boolean, String> {
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
                ?: return false to (if (isArabic) "تعذر التحكم في الصوت." else "Contrôle du volume indisponible.")
            when (command) {
                VolumeCommand.UP -> {
                    am.adjustStreamVolume(
                        android.media.AudioManager.STREAM_MUSIC,
                        android.media.AudioManager.ADJUST_RAISE,
                        android.media.AudioManager.FLAG_SHOW_UI,
                    )
                    true to (if (isArabic) "رفعت مستوى الصوت." else "Je monte le volume.")
                }
                VolumeCommand.DOWN -> {
                    am.adjustStreamVolume(
                        android.media.AudioManager.STREAM_MUSIC,
                        android.media.AudioManager.ADJUST_LOWER,
                        android.media.AudioManager.FLAG_SHOW_UI,
                    )
                    true to (if (isArabic) "خفضت مستوى الصوت." else "Je baisse le volume.")
                }
                VolumeCommand.MUTE -> {
                    am.adjustStreamVolume(
                        android.media.AudioManager.STREAM_MUSIC,
                        android.media.AudioManager.ADJUST_MUTE,
                        android.media.AudioManager.FLAG_SHOW_UI,
                    )
                    true to (if (isArabic) "تم كتم الصوت." else "Son coupé.")
                }
                VolumeCommand.UNMUTE -> {
                    am.adjustStreamVolume(
                        android.media.AudioManager.STREAM_MUSIC,
                        android.media.AudioManager.ADJUST_UNMUTE,
                        android.media.AudioManager.FLAG_SHOW_UI,
                    )
                    true to (if (isArabic) "تم إعادة تشغيل الصوت." else "Son rétabli.")
                }
            }
        } catch (e: Exception) {
            false to (if (isArabic) "تعذر تعديل الصوت." else "Impossible de régler le volume.")
        }
    }

    /**
     * Opens turn-by-turn directions or map search via geo: URI (zero location permission required).
     */
    fun openDirections(context: Context, destination: String, isArabic: Boolean = false): Pair<Boolean, String> {
        val clean = destination.trim()
        if (clean.isBlank()) {
            return false to (if (isArabic) "حدد الوجهة المطلوبة." else "Précise ta destination.")
        }
        val encoded = URLEncoder.encode(clean, "UTF-8")
        return try {
            val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (geoIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(geoIntent)
            } else {
                val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=$encoded")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(webIntent)
            }
            true to (if (isArabic) "أفتح المسار نحو « $clean »." else "J’ouvre l’itinéraire vers « $clean ».")
        } catch (e: Exception) {
            false to (if (isArabic) "تعذر فتح الخريطة." else "Impossible d’ouvrir la carte.")
        }
    }

    fun formatDuration(totalSeconds: Int, isArabic: Boolean = false): String {
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        val parts = mutableListOf<String>()
        if (isArabic) {
            if (h > 0) parts += "$h ساعة"
            if (m > 0) parts += "$m دقيقة"
            if (s > 0 || parts.isEmpty()) parts += "$s ثانية"
        } else {
            if (h > 0) parts += "$h h"
            if (m > 0) parts += "$m min"
            if (s > 0 || parts.isEmpty()) parts += "$s s"
        }
        return parts.joinToString(" ")
    }
}
