package com.example.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.MemoApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ReminderScheduler.ensureNotificationChannel(context)
                val app = context.applicationContext as MemoApplication
                val repo = app.container.repository
                val futureNotes = repo.getFutureRemindersSync()
                for (note in futureNotes) {
                    val trigger = note.reminderAt ?: continue
                    ReminderScheduler.scheduleReminder(
                        context = context,
                        noteId = note.id,
                        title = note.title,
                        content = note.content,
                        triggerAtMillis = trigger,
                        recurrenceRule = note.recurrenceRule,
                    )
                }
                val prefs = app.container.preferences.settingsFlow.first()
                ReminderScheduler.ensureNotificationChannel(context, prefs.assistantName)
                if (prefs.eveningSummaryEnabled) {
                    ReminderScheduler.scheduleEveningSummary(
                        context,
                        true,
                        prefs.eveningSummaryHour,
                        prefs.eveningSummaryMinute,
                    )
                }
                if (prefs.ritualNotificationEnabled) {
                    ReminderScheduler.scheduleDailyRitual(
                        context,
                        true,
                        prefs.ritualHour,
                        prefs.ritualMinute,
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
