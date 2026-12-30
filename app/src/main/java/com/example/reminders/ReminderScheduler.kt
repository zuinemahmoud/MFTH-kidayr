package com.example.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import java.util.Calendar

object ReminderScheduler {
    const val CHANNEL_ID = "memo_reminders"
    const val ACTION_SNOOZE = "com.example.reminders.ACTION_SNOOZE"
    const val EXTRA_NOTE_ID = "note_id"
    const val EXTRA_TITLE = "title"
    const val EXTRA_CONTENT = "content"
    const val EXTRA_IS_EVENING_SUMMARY = "is_evening_summary"
    const val EXTRA_IS_DAILY_RITUAL = "is_daily_ritual"
    const val EXTRA_IS_SNOOZE_FIRE = "is_snooze_fire"
    const val EXTRA_RECURRENCE_RULE = "recurrence_rule"
    const val SNOOZE_DURATION_MS = 10L * 60L * 1000L

    private const val SNOOZE_REQUEST_OFFSET = 1_000_000
    private const val EVENING_SUMMARY_REQUEST_CODE = 900_001
    private const val DAILY_RITUAL_REQUEST_CODE = 900_002

    fun ensureNotificationChannel(context: Context, assistantName: String = "Mémo") {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val cleanName = assistantName.trim().ifBlank { "Mémo" }
        val channelName = "Rappels $cleanName"
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing != null && existing.name == channelName) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            channelName,
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Notifications de tes rappels locaux et du récapitulatif du soir avec $cleanName."
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    fun canScheduleExactAlarms(context: Context): Boolean {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        }
    }

    fun scheduleReminder(
        context: Context,
        noteId: Long,
        title: String,
        content: String,
        triggerAtMillis: Long,
        recurrenceRule: String = "NONE",
    ): Boolean {
        if (triggerAtMillis <= System.currentTimeMillis()) return false
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return false
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_NOTE_ID, noteId)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_CONTENT, content)
            putExtra(EXTRA_IS_EVENING_SUMMARY, false)
            putExtra(EXTRA_IS_DAILY_RITUAL, false)
            putExtra(EXTRA_RECURRENCE_RULE, recurrenceRule)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            noteId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return try {
            if (canScheduleExactAlarms(context)) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            }
            true
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            false
        }
    }

    fun scheduleSnooze(
        context: Context,
        noteId: Long,
        title: String,
        content: String,
        delayMs: Long = SNOOZE_DURATION_MS,
    ): Boolean {
        val triggerAtMillis = System.currentTimeMillis() + delayMs
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return false
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_NOTE_ID, noteId)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_CONTENT, content)
            putExtra(EXTRA_IS_EVENING_SUMMARY, false)
            putExtra(EXTRA_IS_DAILY_RITUAL, false)
            putExtra(EXTRA_IS_SNOOZE_FIRE, true)
            putExtra(EXTRA_RECURRENCE_RULE, "NONE")
        }
        val pi = PendingIntent.getBroadcast(
            context,
            noteId.toInt() + SNOOZE_REQUEST_OFFSET,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return try {
            if (canScheduleExactAlarms(context)) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            }
            true
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            false
        }
    }

    fun cancelReminder(context: Context, noteId: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, ReminderReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            noteId.toInt(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pi != null) {
            alarmManager.cancel(pi)
            pi.cancel()
        }
        val snoozePi = PendingIntent.getBroadcast(
            context,
            noteId.toInt() + SNOOZE_REQUEST_OFFSET,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (snoozePi != null) {
            alarmManager.cancel(snoozePi)
            snoozePi.cancel()
        }
    }

    fun scheduleEveningSummary(context: Context, enabled: Boolean, hour: Int, minute: Int) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_IS_EVENING_SUMMARY, true)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            EVENING_SUMMARY_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        if (!enabled) {
            alarmManager.cancel(pi)
            return
        }

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
    }

    fun scheduleDailyRitual(context: Context, enabled: Boolean, hour: Int, minute: Int) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_IS_DAILY_RITUAL, true)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            DAILY_RITUAL_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (!enabled) {
            alarmManager.cancel(pi)
            return
        }
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
    }

    fun nextRecurrenceMillis(currentTrigger: Long, recurrenceRule: String): Long? {
        val rule = recurrenceRule.uppercase()
        if (rule != "DAILY" && rule != "WEEKLY") return null
        val cal = Calendar.getInstance().apply { timeInMillis = currentTrigger }
        val now = System.currentTimeMillis()
        val daysStep = if (rule == "WEEKLY") 7 else 1
        do {
            cal.add(Calendar.DAY_OF_YEAR, daysStep)
        } while (cal.timeInMillis <= now)
        return cal.timeInMillis
    }
}
