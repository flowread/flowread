package com.flowread.app.ui.stats

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.flowread.app.domain.ArticleProgress
import com.flowread.app.domain.DailyReading
import com.flowread.app.domain.ReadingRecord
import com.flowread.app.domain.ReadingStats
import com.flowread.app.readingStatsRepository
import com.flowread.app.util.toLocalDate
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class StatsUiState(
    val loading: Boolean = true,
    val records: List<ReadingRecord> = emptyList(),
    val daily: Map<LocalDate, DailyReading> = emptyMap(),
    val today: DailyReading? = null,
    val streak: Int = 0,
    val totalSessions: Int = 0,
    val totalArticles: Int = 0,
    val totalWords: Int = 0,
    val correctWords: Int = 0,
    val overallAccuracy: Int = 0,
    val activeDays: Int = 0,
    val articleProgress: List<ArticleProgress> = emptyList(),
)

class StatsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = application.readingStatsRepository

    val state = repository.observeRecords()
        .map { records -> build(records) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = StatsUiState(),
        )

    private fun build(records: List<ReadingRecord>): StatsUiState {
        val todayDate = LocalDate.now()
        val daily = ReadingStats.dailyMap(records)
        val totalWords = records.sumOf { it.totalWords }
        val correctWords = records.sumOf { it.correctWords }
        return StatsUiState(
            loading = false,
            records = records,
            daily = daily,
            today = daily[todayDate],
            streak = ReadingStats.streak(daily.keys, todayDate),
            totalSessions = records.size,
            totalArticles = records.map { it.articleId }.distinct().size,
            totalWords = totalWords,
            correctWords = correctWords,
            overallAccuracy = if (totalWords <= 0) {
                0
            } else {
                (correctWords * 100.0 / totalWords).roundToInt().coerceIn(0, 100)
            },
            activeDays = daily.size,
            articleProgress = ReadingStats.articleProgress(records),
        )
    }
}

/** One column of the trend charts. */
data class ChartDay(
    val date: LocalDate,
    val articles: Int,
    val sessions: Int,
    val accuracy: Int?,
)

fun buildChartDays(
    daily: Map<LocalDate, DailyReading>,
    today: LocalDate,
    range: Int,
): List<ChartDay> = (range - 1 downTo 0).map { back ->
    val date = today.minusDays(back.toLong())
    val day = daily[date]
    ChartDay(
        date = date,
        articles = day?.articleCount ?: 0,
        sessions = day?.sessionCount ?: 0,
        accuracy = if (day == null || day.sessions.isEmpty()) null else day.accuracy,
    )
}
