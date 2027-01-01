package com.example.domain

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import com.example.data.MemoNoteEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class ProactivityLevel(
    val labelFr: String,
    val labelAr: String,
    val maxPerDay: Int,
) {
    DISCRET("Discret", "هادئ", 1),
    NORMAL("Normal", "عادي", 3),
    BAVARD("Bavard", "نشيط", 6);

    companion object {
        fun fromKey(key: String?): ProactivityLevel =
            entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: NORMAL
    }
}

sealed class ProactiveDecision {
    data object Allow : ProactiveDecision()
    data class Suppress(val reason: String) : ProactiveDecision()
}

/**
 * Pure local policy governing proactive briefs, evening recaps, and gentle nudges
 * so the companion stays helpful without interrupting calls, media, DND, or quiet hours.
 */
object ProactivePolicy {

    fun todayKey(nowMs: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))

    fun isWithinQuietHours(hourOfDay: Int, startHour: Int, endHour: Int): Boolean {
        val h = ((hourOfDay % 24) + 24) % 24
        val start = ((startHour % 24) + 24) % 24
        val end = ((endHour % 24) + 24) % 24
        if (start == end) return false
        return if (start < end) {
            h in start until end
        } else {
            h >= start || h < end
        }
    }

    fun evaluate(
        level: ProactivityLevel,
        sentToday: Int,
        quietHoursEnabled: Boolean,
        quietStartHour: Int,
        quietEndHour: Int,
        nowHour: Int,
        mutedUntilMs: Long,
        nowMs: Long,
        isCallOrMediaActive: Boolean,
        isDndActive: Boolean,
    ): ProactiveDecision {
        if (nowMs < mutedUntilMs) {
            return ProactiveDecision.Suppress("muted")
        }
        if (isCallOrMediaActive) {
            return ProactiveDecision.Suppress("call_or_media")
        }
        if (isDndActive) {
            return ProactiveDecision.Suppress("dnd")
        }
        if (quietHoursEnabled && isWithinQuietHours(nowHour, quietStartHour, quietEndHour)) {
            return ProactiveDecision.Suppress("quiet_hours")
        }
        if (sentToday >= level.maxPerDay) {
            return ProactiveDecision.Suppress("daily_cap")
        }
        return ProactiveDecision.Allow
    }

    /**
     * Checks call/video/music playback and Do Not Disturb without requiring any
     * dangerous runtime permissions.
     */
    fun isDeviceBusy(context: Context): Pair<Boolean, Boolean> {
        val audioBusy = runCatching {
            val am = context.getSystemService(AudioManager::class.java) ?: return@runCatching false
            val inCall = am.mode == AudioManager.MODE_IN_CALL ||
                am.mode == AudioManager.MODE_IN_COMMUNICATION ||
                am.mode == AudioManager.MODE_RINGTONE
            inCall || am.isMusicActive
        }.getOrDefault(false)

        val dndActive = runCatching {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return@runCatching false
            nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
        }.getOrDefault(false)

        return audioBusy to dndActive
    }

    fun buildMorningBrief(
        notes: List<MemoNoteEntity>,
        userName: String,
        isArabic: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): String {
        val active = notes.filter { !it.isDeleted }
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        val year = cal.get(Calendar.YEAR)
        val day = cal.get(Calendar.DAY_OF_YEAR)

        val todayReminders = active.filter { note ->
            val rem = note.reminderAt ?: return@filter false
            val rc = Calendar.getInstance().apply { timeInMillis = rem }
            rc.get(Calendar.YEAR) == year && rc.get(Calendar.DAY_OF_YEAR) == day
        }.sortedBy { it.reminderAt ?: Long.MAX_VALUE }

        val overdueCount = active.count { note ->
            val rem = note.reminderAt ?: return@count false
            rem < nowMs && Calendar.getInstance().apply { timeInMillis = rem }.get(Calendar.DAY_OF_YEAR) != day
        }
        val pinnedCount = active.count { it.isPinned && it.reminderAt == null }
        val hello = if (userName.isNotBlank()) {
            if (isArabic) "صباح الخير يا $userName." else "Bonjour $userName."
        } else {
            if (isArabic) "صباح الخير." else "Bonjour."
        }

        if (todayReminders.isEmpty() && overdueCount == 0 && pinnedCount == 0) {
            return if (isArabic) "$hello يومك خفيف وهادئ اليوم." else "$hello Rien d’urgent prévu aujourd’hui."
        }

        val parts = mutableListOf<String>()
        if (todayReminders.isNotEmpty()) {
            val titles = todayReminders.take(2).joinToString(if (isArabic) "، " else ", ") { it.title }
            parts += if (isArabic) {
                "${todayReminders.size} تذكير اليوم ($titles)"
            } else {
                "${todayReminders.size} rappel(s) aujourd’hui ($titles)"
            }
        }
        if (overdueCount > 0) {
            parts += if (isArabic) "$overdueCount متأخر" else "$overdueCount en retard"
        }
        if (pinnedCount > 0 && todayReminders.isEmpty()) {
            parts += if (isArabic) "$pinnedCount ملاحظة مثبتة" else "$pinnedCount fiche(s) épinglée(s)"
        }
        val sep = if (isArabic) " · " else " · "
        return "$hello ${parts.joinToString(sep)}."
    }

    fun buildEveningRecap(
        notes: List<MemoNoteEntity>,
        isArabic: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): String {
        val active = notes.filter { !it.isDeleted }
        val startOfDay = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val tomorrowStart = startOfDay + 86_400_000L
        val tomorrowEnd = tomorrowStart + 86_400_000L

        val todayNotes = active.filter { it.createdAt >= startOfDay }
        val tomorrowReminders = active.filter { note ->
            val rem = note.reminderAt ?: return@filter false
            rem in tomorrowStart until tomorrowEnd
        }.sortedBy { it.reminderAt ?: Long.MAX_VALUE }

        val todayPart = if (isArabic) {
            if (todayNotes.isEmpty()) "لم تُضف ملاحظات جديدة اليوم."
            else "${todayNotes.size} ملاحظة أُضيفت اليوم (${todayNotes.take(2).joinToString("، ") { it.title }})."
        } else {
            if (todayNotes.isEmpty()) "Aucune nouvelle fiche aujourd’hui."
            else "${todayNotes.size} fiche(s) ajoutée(s) aujourd’hui (${todayNotes.take(2).joinToString(", ") { it.title }})."
        }

        val tomorrowPart = if (tomorrowReminders.isEmpty()) {
            if (isArabic) " لا توجد تذكيرات مجدولة لغد." else " Rien de planifié demain."
        } else {
            val first = tomorrowReminders.first()
            if (isArabic) {
                " غداً: ${tomorrowReminders.size} تذكير، أولها « ${first.title} »."
            } else {
                " Demain : ${tomorrowReminders.size} rappel(s), dont « ${first.title} »."
            }
        }
        return todayPart + tomorrowPart
    }

    fun muteUntilNextMorning(nowMs: Long = System.currentTimeMillis(), wakeHour: Int = 8): Long {
        return Calendar.getInstance().apply {
            timeInMillis = nowMs
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, wakeHour.coerceIn(5, 11))
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
}
