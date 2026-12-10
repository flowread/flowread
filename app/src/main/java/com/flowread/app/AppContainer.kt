package com.flowread.app

import android.content.Context
import com.flowread.app.data.ArticleRepository
import com.flowread.app.data.ReadingStatsRepository
import com.flowread.app.data.SettingsRepository
import com.flowread.app.data.db.AppDatabase
import com.flowread.app.translate.TranslationService

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase by lazy { AppDatabase.build(appContext) }
    val articleRepository: ArticleRepository by lazy { ArticleRepository(database) }
    val readingStatsRepository: ReadingStatsRepository by lazy { ReadingStatsRepository(database) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(appContext) }
    val translationService: TranslationService by lazy { TranslationService() }
}
