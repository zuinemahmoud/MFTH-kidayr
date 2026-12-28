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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Calendar

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ReminderScheduler.ensureNotificationChannel(context)
        val isSummary = intent.getBooleanExtra(ReminderScheduler.EXTRA_IS_EVENING_SUMMARY, false)

        if (isSummary) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val app = context.applicationContext as MemoApplication
                    val prefs = app.container.preferences.settingsFlow.first()
                    if (!prefs.eveningSummaryEnabled) return@launch

                    val startOfDay = Calendar.getInstance().apply {
                        set(Calendar.HOUR_OF_DAY, 0)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }.timeInMillis

                    val todayNotes = app.container.repository.getAllNotesSync()
                        .filter { !it.isDeleted && it.createdAt >= startOfDay }

                    val summaryText = if (todayNotes.isEmpty()) {
                        "Aucune nouvelle fiche aujourd’hui. Bonne soirée !"
                    } else {
                        "${todayNotes.size} fiche${if (todayNotes.size > 1) "s" else ""} ajoutée${if (todayNotes.size > 1) "s" else ""} aujourd’hui : ${todayNotes.take(3).joinToString(", ") { it.title }}"
                    }
                    postNotification(context, 900_001, "Récapitulatif du soir", summaryText)
                    // Reschedule for tomorrow
                    ReminderScheduler.scheduleEveningSummary(
                        context,
                        true,
                        prefs.eveningSummaryHour,
                        prefs.eveningSummaryMinute,
                    )
                } finally {
                    pendingResult.finish()
                }
            }
            return
        }

        val noteId = intent.getLongExtra(ReminderScheduler.EXTRA_NOTE_ID, 0L)
        val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE) ?: "Rappel Mémo"
        val content = intent.getStringExtra(ReminderScheduler.EXTRA_CONTENT).orEmpty()
        postNotification(context, noteId.toInt(), title, content.ifBlank { "Tu m’as demandé de te rappeler ceci." })
    }

    private fun postNotification(context: Context, id: Int, title: String, content: String) {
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

        val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        NotificationManagerCompat.from(context).notify(id, notification)
    }
}
