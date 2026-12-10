package com.flowread.app

import android.content.Context
import com.flowread.app.data.ArticleImporter
import com.flowread.app.data.ArticleRepository
import com.flowread.app.data.ReadingStatsRepository
import com.flowread.app.data.SettingsRepository
import com.flowread.app.data.db.AppDatabase
import com.flowread.app.remote.RemoteAdminManager
import com.flowread.app.translate.TranslationService

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase by lazy { AppDatabase.build(appContext) }
    val articleRepository: ArticleRepository by lazy { ArticleRepository(database) }
    val readingStatsRepository: ReadingStatsRepository by lazy { ReadingStatsRepository(database) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(appContext) }
    val translationService: TranslationService by lazy { TranslationService() }
    val articleImporter: ArticleImporter by lazy {
        ArticleImporter(articleRepository, translationService)
    }
    val remoteAdminManager: RemoteAdminManager by lazy {
        RemoteAdminManager(articleRepository, articleImporter, settingsRepository)
    }
}
