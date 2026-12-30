package com.example.backup

import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MemoApplication
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

class DailyBackupWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? MemoApplication ?: return Result.failure()
        val settings = app.container.preferences.settingsFlow.first()
        if (!settings.autoBackupEnabled) return Result.success()
        val uriStr = settings.backupFolderUri ?: return Result.success()
        return try {
            val result = app.container.backupManager.exportToFolder(
                Uri.parse(uriStr),
                includeDatedSnapshot = true,
                assistantName = settings.assistantName,
            )
            if (result.success) {
                app.container.preferences.setLastBackupAt(System.currentTimeMillis())
                Result.success()
            } else {
                Result.retry()
            }
        } catch (_: SecurityException) {
            Result.failure()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "memo_daily_auto_backup"

        fun schedule(context: Context, enabled: Boolean) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) {
                wm.cancelUniqueWork(WORK_NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<DailyBackupWorker>(24, TimeUnit.HOURS).build()
            wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
