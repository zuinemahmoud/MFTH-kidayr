package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import com.example.backup.BackupManager
import com.example.data.MemoDatabase
import com.example.data.MemoPreferences
import com.example.data.MemoRepository
import com.example.domain.CommandEngine
import com.example.llm.LocalLlmEngine
import com.example.llm.ModelManager
import com.example.online.OnlineAudioHelper
import com.example.online.OnlineProviderStore
import com.example.reminders.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    val database: MemoDatabase = MemoDatabase.getInstance(application)
    val repository: MemoRepository = MemoRepository(
        noteDao = database.noteDao(),
        journalDao = database.journalDao(),
        categoryDao = database.categoryDao(),
    )
    val preferences: MemoPreferences = MemoPreferences(application)
    val commandEngine: CommandEngine = CommandEngine(repository)
    val backupManager: BackupManager = BackupManager(application, repository)
    val modelManager: ModelManager = ModelManager(application)
    val localLlmEngine: LocalLlmEngine = LocalLlmEngine()
    val onlineProviderStore: OnlineProviderStore = OnlineProviderStore(application)
    val onlineAudioHelper: OnlineAudioHelper = OnlineAudioHelper(application)
    val learnedMemoryStore: com.example.domain.LearnedMemoryStore = com.example.domain.LearnedMemoryStore(application)
}

class MemoApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        ReminderScheduler.ensureNotificationChannel(this)
        appScope.launch {
            container.repository.ensureDefaultCategories()
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
            level == ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        ) {
            container.localLlmEngine.releaseForLowMemory()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        container.localLlmEngine.releaseForLowMemory()
    }
}
