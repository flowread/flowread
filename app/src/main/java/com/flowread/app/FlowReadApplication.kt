package com.flowread.app

import android.app.Application
import com.flowread.app.data.ArticleImporter
import com.flowread.app.data.ArticleRepository
import com.flowread.app.data.ReadingStatsRepository
import com.flowread.app.data.SettingsRepository
import com.flowread.app.remote.RemoteAdminManager
import com.flowread.app.translate.TranslationService

class FlowReadApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Restart the LAN server when the user had left remote management on.
        container.remoteAdminManager.ensureStarted()
    }
}

val Application.articleRepository: ArticleRepository
    get() = (this as FlowReadApplication).container.articleRepository

val Application.settingsRepository: SettingsRepository
    get() = (this as FlowReadApplication).container.settingsRepository

val Application.readingStatsRepository: ReadingStatsRepository
    get() = (this as FlowReadApplication).container.readingStatsRepository

val Application.translationService: TranslationService
    get() = (this as FlowReadApplication).container.translationService

val Application.articleImporter: ArticleImporter
    get() = (this as FlowReadApplication).container.articleImporter

val Application.remoteAdminManager: RemoteAdminManager
    get() = (this as FlowReadApplication).container.remoteAdminManager
