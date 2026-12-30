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
                    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                    val title = if (isAr) {
                        if (hour < 16) "صباح الخير · $companionName" else "مساء الخير · $companionName"
                    } else {
                        if (hour < 16) "Petit coucou du matin · $companionName" else "Petit point du soir · $companionName"
                    }
                    val body = if (isAr) {
                        val hello = if (userName.isNotEmpty()) "كيف حالك اليوم يا $userName؟" else "كيف حالك اليوم؟"
                        if (hour < 16) "$hello شاركني مزاجك لنبدأ اليوم معاً." else "$hello خذ لحظة لتخبرني كيف مضى يومك."
                    } else {
                        val hello = if (userName.isNotEmpty()) "Comment te sens-tu $userName ?" else "Comment te sens-tu ?"
                        if (hour < 16) "$hello Viens faire ton petit check-in du matin." else "$hello Prends une minute pour faire le point sur ta journée."
                    }
                    postNotification(context, 900_002, title, body)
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

                    val startOfDay = Calendar.getInstance().apply {
                        set(Calendar.HOUR_OF_DAY, 0)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }.timeInMillis

                    val todayNotes = app.container.repository.getAllNotesSync()
                        .filter { !it.isDeleted && it.createdAt >= startOfDay }

                    val notifTitle = if (isAr) "ملخص المساء · $companionName" else "Récap du soir · $companionName"
                    val summaryText = if (isAr) {
                        if (todayNotes.isEmpty()) {
                            "لم تُضف ملاحظات جديدة اليوم. أتمنى لك مساءً هادئاً!"
                        } else {
                            "${todayNotes.size} ملاحظة أُضيفت اليوم: ${todayNotes.take(3).joinToString("، ") { it.title }}"
                        }
                    } else {
                        if (todayNotes.isEmpty()) {
                            "Aucune nouvelle fiche aujourd’hui. Passe une douce soirée !"
                        } else {
                            "${todayNotes.size} fiche${if (todayNotes.size > 1) "s" else ""} ajoutée${if (todayNotes.size > 1) "s" else ""} aujourd’hui : ${todayNotes.take(3).joinToString(", ") { it.title }}"
                        }
                    }
                    postNotification(context, 900_001, notifTitle, summaryText)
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
