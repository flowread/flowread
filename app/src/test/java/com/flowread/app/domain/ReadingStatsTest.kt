package com.flowread.app.domain

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class ReadingStatsTest {

    private fun at(date: LocalDate, hour: Int = 12): Long =
        date.atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun record(
        id: Long,
        articleId: Long,
        date: LocalDate,
        title: String = "Article $articleId",
        totalSentences: Int = 3,
        completedSentences: Int = 3,
        totalWords: Int = 20,
        correctWords: Int = 18,
        finished: Boolean = true,
    ) = ReadingRecord(
        id = id,
        articleId = articleId,
        articleTitle = title,
        startedAt = at(date),
        finishedAt = if (finished) at(date) + 60_000 else null,
        totalSentences = totalSentences,
        completedSentences = completedSentences,
        totalWords = totalWords,
        correctWords = correctWords,
        perfectSentences = if (correctWords == totalWords) 1 else 0,
        averageAccuracy = if (totalWords == 0) 0 else correctWords * 100 / totalWords,
    )

    @Test
    fun `daily map counts distinct articles sessions and word accuracy`() {
        val date = LocalDate.of(2026, 12, 10)
        val records = listOf(
            record(id = 1, articleId = 10, date = date, totalWords = 20, correctWords = 18),
            record(id = 2, articleId = 10, date = date, totalWords = 10, correctWords = 10),
            record(id = 3, articleId = 11, date = date, totalWords = 10, correctWords = 5),
            record(id = 4, articleId = 11, date = date.minusDays(1), totalWords = 10, correctWords = 8),
        )

        val daily = ReadingStats.dailyMap(records)
        val today = daily.getValue(date)

        assertEquals(2, today.articleCount)
        assertEquals(3, today.sessionCount)
        assertEquals(9, today.sentenceCount)
        assertEquals(40, today.totalWords)
        assertEquals(33, today.correctWords)
        assertEquals(83, today.accuracy)
        assertEquals(1, today.perfectSentences)
        assertEquals(2, daily.size)
    }

    @Test
    fun `streak counts consecutive days and survives an empty today`() {
        val today = LocalDate.of(2026, 12, 10)
        val days = setOf(today, today.minusDays(1), today.minusDays(2), today.minusDays(4))

        assertEquals(3, ReadingStats.streak(days, today))
        assertEquals(2, ReadingStats.streak(setOf(today.minusDays(1), today.minusDays(2)), today))
        assertEquals(0, ReadingStats.streak(setOf(today.minusDays(2)), today))
        assertEquals(0, ReadingStats.streak(emptySet(), today))
    }

    @Test
    fun `article progress aggregates lifetime words and keeps latest title`() {
        val first = LocalDate.of(2026, 12, 8)
        val second = LocalDate.of(2026, 12, 10)
        val records = listOf(
            record(
                id = 1,
                articleId = 10,
                date = first,
                title = "Old title",
                totalWords = 20,
                correctWords = 10,
            ),
            record(
                id = 2,
                articleId = 10,
                date = second,
                title = "New title",
                totalWords = 10,
                correctWords = 10,
            ),
            record(
                id = 3,
                articleId = 11,
                date = first,
                title = "Other",
                totalWords = 10,
                correctWords = 8,
            ),
        )

        val progress = ReadingStats.articleProgress(records)

        assertEquals(2, progress.size)
        val tracked = progress.first()
        assertEquals("New title", tracked.title)
        assertEquals(2, tracked.sessionCount)
        assertEquals(30, tracked.totalWords)
        assertEquals(20, tracked.correctWords)
        assertEquals(67, tracked.accuracy)
        assertEquals(100, tracked.bestAccuracy)
        assertEquals(100, tracked.latestAccuracy)
    }

    @Test
    fun `word accuracy falls back to average when no words recorded`() {
        val record = record(
            id = 1,
            articleId = 1,
            date = LocalDate.of(2026, 12, 10),
            totalWords = 0,
            correctWords = 0,
        )
        assertEquals(0, record.wordAccuracy)

        val manual = record.copy(totalWords = 0, correctWords = 0, averageAccuracy = 75)
        assertEquals(75, manual.wordAccuracy)
    }
}
