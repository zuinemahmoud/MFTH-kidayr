package com.example.shortcuts

import android.content.Context
import android.content.Intent
import com.example.MainActivity

/**
 * Shared intent actions for Home Screen Widget, Quick Settings Tile,
 * and long-press App Shortcuts.
 */
object MemoLaunchContract {
    const val ACTION_OPEN_LIVE = "com.aistudio.memo.action.OPEN_LIVE"
    const val ACTION_QUICK_DICTATION = "com.aistudio.memo.action.QUICK_DICTATION"
    const val ACTION_NEW_NOTE = "com.aistudio.memo.action.NEW_NOTE"

    fun isSupportedAction(action: String?): Boolean = when (action) {
        ACTION_OPEN_LIVE,
        ACTION_QUICK_DICTATION,
        ACTION_NEW_NOTE,
        -> true
        else -> false
    }

    fun createLaunchIntent(context: Context, action: String): Intent =
        Intent(context, MainActivity::class.java).apply {
            this.action = action
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
}
