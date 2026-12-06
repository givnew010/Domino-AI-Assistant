package com.domino.aiassistant

import android.app.Application
import com.domino.aiassistant.data.database.DominoDatabase
import com.domino.aiassistant.data.preferences.AssistantPreferencesRepository
import com.domino.aiassistant.data.preferences.assistantDataStore
import com.domino.aiassistant.data.repository.DominoRepository

class AppContainer(application: Application) {
    val database: DominoDatabase by lazy {
        DominoDatabase.getInstance(application)
    }

    val preferencesRepository: AssistantPreferencesRepository by lazy {
        AssistantPreferencesRepository(application.assistantDataStore)
    }

    val dominoRepository: DominoRepository by lazy {
        DominoRepository(
            dao = database.dominoDao(),
            preferencesRepository = preferencesRepository
        )
    }
}

class DominoAssistantApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
