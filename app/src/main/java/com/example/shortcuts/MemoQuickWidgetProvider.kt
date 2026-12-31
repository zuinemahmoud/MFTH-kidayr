package com.example.shortcuts

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R

/**
 * Home screen quick-capture widget providing instant 1-tap access to
 * Live Voice Mode, quick voice dictation, and new note creation.
 */
class MemoQuickWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }

    companion object {
        private const val PREFS_NAME = "memo_widget_prefs"
        private const val KEY_NOTE_COUNT = "note_count"
        private const val KEY_ASSISTANT_NAME = "assistant_name"

        private const val REQ_HOME = 3000
        private const val REQ_LIVE = 3001
        private const val REQ_DICTATE = 3002
        private const val REQ_NEW_NOTE = 3003

        fun syncStats(context: Context, noteCount: Int, assistantName: String) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val cleanName = assistantName.trim().ifBlank { context.getString(R.string.app_name) }
            val changed = prefs.getInt(KEY_NOTE_COUNT, -1) != noteCount ||
                prefs.getString(KEY_ASSISTANT_NAME, null) != cleanName
            if (!changed) return
            prefs.edit()
                .putInt(KEY_NOTE_COUNT, noteCount.coerceAtLeast(0))
                .putString(KEY_ASSISTANT_NAME, cleanName)
                .apply()
            requestRefresh(context)
        }

        fun requestRefresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, MemoQuickWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return
            for (id in ids) {
                updateWidget(context, manager, id)
            }
        }

        private fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
        ) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val noteCount = prefs.getInt(KEY_NOTE_COUNT, 0)
            val assistantName = prefs.getString(KEY_ASSISTANT_NAME, null)
                ?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.app_name)

            val views = RemoteViews(context.packageName, R.layout.widget_memo_quick).apply {
                setTextViewText(R.id.widget_title, assistantName)
                setTextViewText(
                    R.id.widget_subtitle,
                    context.getString(R.string.widget_subtitle_count, noteCount),
                )

                val homeIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                val homePi = PendingIntent.getActivity(
                    context,
                    REQ_HOME,
                    homeIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                setOnClickPendingIntent(R.id.widget_header, homePi)

                val livePi = PendingIntent.getActivity(
                    context,
                    REQ_LIVE,
                    MemoLaunchContract.createLaunchIntent(context, MemoLaunchContract.ACTION_OPEN_LIVE),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                setOnClickPendingIntent(R.id.widget_btn_live, livePi)

                val dictatePi = PendingIntent.getActivity(
                    context,
                    REQ_DICTATE,
                    MemoLaunchContract.createLaunchIntent(context, MemoLaunchContract.ACTION_QUICK_DICTATION),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                setOnClickPendingIntent(R.id.widget_btn_dictate, dictatePi)

                val newNotePi = PendingIntent.getActivity(
                    context,
                    REQ_NEW_NOTE,
                    MemoLaunchContract.createLaunchIntent(context, MemoLaunchContract.ACTION_NEW_NOTE),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                setOnClickPendingIntent(R.id.widget_btn_new_note, newNotePi)
            }

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
