package com.example

import android.app.Application
import com.example.data.AbbasDatabase
import com.example.data.SettingsStore
import com.example.data.StudioRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AbbasDataStudioApp : Application() {

    lateinit var repository: StudioRepository
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        val db = AbbasDatabase.getInstance(this)
        val settingsStore = SettingsStore(this)
        repository = StudioRepository(this, db, settingsStore)

        // Seed helpful bilingual prompts in local Room DB
        appScope.launch {
            repository.seedDefaultPromptsIfEmpty()
        }

        // Local uncaught exception logging so Abbas can always diagnose issues
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                appScope.launch {
                    repository.logError(
                        where = "Thread: ${thread.name}",
                        whatHappened = throwable.message ?: throwable.javaClass.simpleName,
                        whatToDo = "Reopen the app. Your original files and saved projects remain intact."
                    )
                }
            }
            previousHandler?.uncaughtException(thread, throwable)
        }
    }
}
