package com.ehan.brainplace

import android.app.Application
import android.content.Context
import com.ehan.brainplace.data.db.AppDatabase
import com.ehan.brainplace.data.download.ModelDownloadManager
import com.ehan.brainplace.data.model.ModelManager
import com.ehan.brainplace.data.settings.SettingsRepository
import com.ehan.brainplace.llm.LlamaEngine

class BrainPlaceApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val database = AppDatabase.get(appContext)
    val settings = SettingsRepository(appContext)
    val downloadManager = ModelDownloadManager(appContext)
    val engine = LlamaEngine(appContext)
    val modelManager = ModelManager(
        context = appContext,
        dao = database.dao(),
        settings = settings,
        downloads = downloadManager,
        engine = engine,
    )
}
