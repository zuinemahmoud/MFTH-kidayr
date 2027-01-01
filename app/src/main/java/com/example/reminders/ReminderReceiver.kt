package com.example.reminders

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.MemoApplication
import com.example.R
import com.example.domain.AppDiagnostics
import com.example.domain.DiagLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Calendar

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val isSummary = intent.getBooleanExtra(ReminderScheduler.EXTRA_IS_EVENING_SUMMARY, false)
        val isDailyRitual = intent.getBooleanExtra(ReminderScheduler.EXTRA_IS_DAILY_RITUAL, false)
        val recurrenceRule = intent.getStringExtra(ReminderScheduler.EXTRA_RECURRENCE_RULE) ?: "NONE"
        val isSnooze = intent.action == ReminderScheduler.ACTION_SNOOZE
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (isSnooze) {
                    val noteId = intent.getLongExtra(ReminderScheduler.EXTRA_NOTE_ID, 0L)
                    val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE).orEmpty().ifBlank { "Rappel" }
                    val content = intent.getStringExtra(ReminderScheduler.EXTRA_CONTENT).orEmpty()
                    NotificationManagerCompat.from(context).cancel(noteId.toInt())
                    ReminderScheduler.scheduleSnooze(context, noteId, title, content)
                    return@launch
                }

                val app = context.applicationContext as? MemoApplication
                val prefs = app?.container?.preferences?.settingsFlow?.first()
                val companionName = prefs?.assistantName?.ifBlank { "Mémo" } ?: "Mémo"
                val userName = prefs?.userDisplayName?.trim().orEmpty()
                val isAr = prefs?.appLanguage?.lowercase()?.startsWith("ar") == true
                ReminderScheduler.ensureNotificationChannel(context, companionName)

                if (isDailyRitual) {
                    if (prefs == null || !prefs.ritualNotificationEnabled) return@launch
                    val nowMs = System.currentTimeMillis()
                    val hour = Calendar.getInstance().apply { timeInMillis = nowMs }.get(Calendar.HOUR_OF_DAY)
                    val todayKey = com.example.domain.ProactivePolicy.todayKey(nowMs)
                    val sentToday = if (prefs.proactiveCountDay == todayKey) prefs.proactiveCountToday else 0
                    val (busy, dnd) = com.example.domain.ProactivePolicy.isDeviceBusy(context)
                    val decision = com.example.domain.ProactivePolicy.evaluate(
                        level = com.example.domain.ProactivityLevel.fromKey(prefs.proactivityLevel),
                        sentToday = sentToday,
                        quietHoursEnabled = prefs.quietHoursEnabled,
                        quietStartHour = prefs.quietStartHour,
                        quietEndHour = prefs.quietEndHour,
                        nowHour = hour,
                        mutedUntilMs = prefs.proactiveMutedUntilMs,
                        nowMs = nowMs,
                        isCallOrMediaActive = busy,
                        isDndActive = dnd,
                    )
                    if (decision is com.example.domain.ProactiveDecision.Allow) {
                        val allNotes = app.container.repository.getAllNotesSync()
                        val body = prefs.preparedBriefText.takeIf { it.isNotBlank() }
                            ?: com.example.domain.ProactivePolicy.buildMorningBrief(allNotes, userName, isAr, nowMs)
                        val title = if (isAr) {
                            "موجز الصباح · $companionName"
                        } else {
                            "Brief du matin · $companionName"
                        }
                        postNotification(context, 900_002, title, body)
                        app.container.preferences.recordProactiveSentToday(todayKey)
                    } else if (decision is com.example.domain.ProactiveDecision.Suppress) {
                        AppDiagnostics.log("Proactif", "Brief du matin différé (${decision.reason})")
                    }
                    ReminderScheduler.scheduleDailyRitual(
                        context = context,
                        enabled = true,
                        hour = prefs.ritualHour,
                        minute = prefs.ritualMinute,
                    )
                    return@launch
                }

                if (isSummary) {
                    if (prefs == null || !prefs.eveningSummaryEnabled) return@launch
                    val nowMs = System.currentTimeMillis()
                    val hour = Calendar.getInstance().apply { timeInMillis = nowMs }.get(Calendar.HOUR_OF_DAY)
                    val todayKey = com.example.domain.ProactivePolicy.todayKey(nowMs)
                    val sentToday = if (prefs.proactiveCountDay == todayKey) prefs.proactiveCountToday else 0
                    val (busy, dnd) = com.example.domain.ProactivePolicy.isDeviceBusy(context)
                    val decision = com.example.domain.ProactivePolicy.evaluate(
                        level = com.example.domain.ProactivityLevel.fromKey(prefs.proactivityLevel),
                        sentToday = sentToday,
                        quietHoursEnabled = prefs.quietHoursEnabled,
                        quietStartHour = prefs.quietStartHour,
                        quietEndHour = prefs.quietEndHour,
                        nowHour = hour,
                        mutedUntilMs = prefs.proactiveMutedUntilMs,
                        nowMs = nowMs,
                        isCallOrMediaActive = busy,
                        isDndActive = dnd,
                    )
                    if (decision is com.example.domain.ProactiveDecision.Allow) {
                        val allNotes = app.container.repository.getAllNotesSync()
                        val notifTitle = if (isAr) "ملخص المساء · $companionName" else "Bilan du soir · $companionName"
                        val summaryText = com.example.domain.ProactivePolicy.buildEveningRecap(allNotes, isAr, nowMs)
                        postNotification(context, 900_001, notifTitle, summaryText)
                        app.container.preferences.recordProactiveSentToday(todayKey)
                    } else if (decision is com.example.domain.ProactiveDecision.Suppress) {
                        AppDiagnostics.log("Proactif", "Bilan du soir différé (${decision.reason})")
                    }
                    ReminderScheduler.scheduleEveningSummary(
                        context,
                        true,
                        prefs.eveningSummaryHour,
                        prefs.eveningSummaryMinute,
                    )
                    return@launch
                }

                val noteId = intent.getLongExtra(ReminderScheduler.EXTRA_NOTE_ID, 0L)
                val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE)
                    ?: if (isAr) "تذكير · $companionName" else "Rappel · $companionName"
                val content = intent.getStringExtra(ReminderScheduler.EXTRA_CONTENT).orEmpty()
                val fallback = if (isAr) "طلبت مني أن أذكّرك بهذا." else "Tu m’as demandé de te rappeler ceci."
                postNotification(
                    context = context,
                    id = noteId.toInt(),
                    title = title,
                    content = content.ifBlank { fallback },
                    snoozeNoteId = noteId,
                    snoozeLabel = if (isAr) "+10 د" else "+10 min",
                )

                val isSnoozeFire = intent.getBooleanExtra(ReminderScheduler.EXTRA_IS_SNOOZE_FIRE, false)
                if (!isSnoozeFire) {
                    val effectiveRule = if (recurrenceRule != "NONE") {
                        recurrenceRule
                    } else {
                        app?.container?.repository?.getNoteById(noteId)?.recurrenceRule ?: "NONE"
                    }
                    if (effectiveRule == "DAILY" || effectiveRule == "WEEKLY") {
                        val repo = app?.container?.repository
                        val note = repo?.getNoteById(noteId)
                        if (note != null && !note.isDeleted) {
                            val base = note.reminderAt ?: System.currentTimeMillis()
                            val next = ReminderScheduler.nextRecurrenceMillis(base, effectiveRule)
                            if (next != null) {
                                repo.saveNote(note.copy(reminderAt = next, recurrenceRule = effectiveRule))
                                ReminderScheduler.scheduleReminder(
                                    context = context,
                                    noteId = note.id,
                                    title = note.title,
                                    content = note.content,
                                    triggerAtMillis = next,
                                    recurrenceRule = effectiveRule,
                                )
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                AppDiagnostics.log("Rappel", "Erreur notification rappel: ${e.message}", DiagLevel.ERROR)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun postNotification(
        context: Context,
        id: Int,
        title: String,
        content: String,
        snoozeNoteId: Long? = null,
        snoozeLabel: String = "+10 min",
    ) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            id,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)

        if (snoozeNoteId != null && snoozeNoteId > 0L) {
            val snoozeIntent = Intent(context, ReminderReceiver::class.java).apply {
                action = ReminderScheduler.ACTION_SNOOZE
                putExtra(ReminderScheduler.EXTRA_NOTE_ID, snoozeNoteId)
                putExtra(ReminderScheduler.EXTRA_TITLE, title)
                putExtra(ReminderScheduler.EXTRA_CONTENT, content)
            }
            val snoozePi = PendingIntent.getBroadcast(
                context,
                snoozeNoteId.toInt() + 2_000_000,
                snoozeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, snoozeLabel, snoozePi)
        }

        NotificationManagerCompat.from(context).notify(id, builder.build())
    }
}
