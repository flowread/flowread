package com.flowread.app.domain

import com.flowread.app.util.toLocalDate
import java.time.LocalDate
import kotlin.math.roundToInt

/** A persisted read-along run, decoupled from Room for easy testing. */
data class ReadingRecord(
    val id: Long,
    val articleId: Long,
    val articleTitle: String,
    val startedAt: Long,
    val finishedAt: Long?,
    val totalSentences: Int,
    val completedSentences: Int,
    val totalWords: Int,
    val correctWords: Int,
    val perfectSentences: Int,
    val averageAccuracy: Int,
) {
    val isFinished: Boolean get() = finishedAt != null

    val wordAccuracy: Int
        get() = if (totalWords <= 0) averageAccuracy else {
            ((correctWords * 100.0 / totalWords).roundToInt()).coerceIn(0, 100)
        }
}

/** Everything the user did on one calendar day. */
data class DailyReading(
    val date: LocalDate,
    val sessions: List<ReadingRecord>,
) {
    val sessionCount: Int get() = sessions.size
    val sentenceCount: Int get() = sessions.sumOf { it.completedSentences }
    val totalWords: Int get() = sessions.sumOf { it.totalWords }
    val correctWords: Int get() = sessions.sumOf { it.correctWords }
    val perfectSentences: Int get() = sessions.sumOf { it.perfectSentences }
    val articleCount: Int get() = sessions.map { it.articleId }.distinct().size

    val accuracy: Int
        get() = if (totalWords <= 0) {
            if (sessions.isEmpty()) 0 else sessions.map { it.averageAccuracy }.average().roundToInt()
        } else {
            (correctWords * 100.0 / totalWords).roundToInt().coerceIn(0, 100)
        }
}

/** Lifetime numbers for one article, used by the tracking table. */
data class ArticleProgress(
    val articleId: Long,
    val title: String,
    val sessionCount: Int,
    val totalWords: Int,
    val correctWords: Int,
    val bestAccuracy: Int,
    val latestAccuracy: Int,
    val lastReadAt: Long,
) {
    val accuracy: Int
        get() = if (totalWords <= 0) latestAccuracy else {
            (correctWords * 100.0 / totalWords).roundToInt().coerceIn(0, 100)
        }
}

object ReadingStats {

    /** Groups records by the local date on which the session started. */
    fun dailyMap(records: List<ReadingRecord>): Map<LocalDate, DailyReading> =
        records
            .groupBy { it.startedAt.toLocalDate() }
            .mapValues { (date, dayRecords) ->
                DailyReading(
                    date = date,
                    sessions = dayRecords.sortedByDescending { it.startedAt },
                )
            }

    /**
     * Consecutive reading days ending today. If today has no record yet but
     * yesterday does, the streak is still shown (it is not broken until a full
     * day is missed).
     */
    fun streak(days: Set<LocalDate>, today: LocalDate = LocalDate.now()): Int {
        if (days.isEmpty()) return 0
        var cursor = if (today in days) today else today.minusDays(1)
        if (cursor !in days) return 0
        var count = 0
        while (cursor in days) {
            count++
            cursor = cursor.minusDays(1)
        }
        return count
    }

    /** Aggregates all runs per article, most recently read first. */
    fun articleProgress(records: List<ReadingRecord>): List<ArticleProgress> =
        records
            .groupBy { it.articleId }
            .map { (articleId, runs) ->
                val sorted = runs.sortedByDescending { it.startedAt }
                val latest = sorted.first()
                ArticleProgress(
                    articleId = articleId,
                    title = latest.articleTitle,
                    sessionCount = sorted.size,
                    totalWords = sorted.sumOf { it.totalWords },
                    correctWords = sorted.sumOf { it.correctWords },
                    bestAccuracy = sorted.maxOfOrNull { it.wordAccuracy } ?: 0,
                    latestAccuracy = latest.wordAccuracy,
                    lastReadAt = latest.startedAt,
                )
            }
            .sortedByDescending { it.lastReadAt }
}
