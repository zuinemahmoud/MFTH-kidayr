package com.example.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.MemoApplication
import com.example.domain.AppDiagnostics
import com.example.domain.DiagLevel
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
                val app = context.applicationContext as? MemoApplication ?: return@launch
                val repo = app.container.repository
                val now = System.currentTimeMillis()
                val reminderNotes = repo.getAllNotesSync().filter { !it.isDeleted && it.reminderAt != null }
                for (note in reminderNotes) {
                    val trigger = note.reminderAt ?: continue
                    val targetTrigger = when {
                        trigger > now -> trigger
                        note.recurrenceRule == "DAILY" || note.recurrenceRule == "WEEKLY" -> {
                            val next = ReminderScheduler.nextRecurrenceMillis(trigger, note.recurrenceRule) ?: continue
                            repo.saveNote(note.copy(reminderAt = next))
                            next
                        }
                        else -> continue
                    }
                    ReminderScheduler.scheduleReminder(
                        context = context,
                        noteId = note.id,
                        title = note.title,
                        content = note.content,
                        triggerAtMillis = targetTrigger,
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
            } catch (e: Exception) {
                AppDiagnostics.log("Boot", "Erreur replanification rappels: ${e.message}", DiagLevel.ERROR)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
