package com.flowread.app.data

import com.flowread.app.data.db.AppDatabase
import com.flowread.app.data.db.ReadingSessionEntity
import com.flowread.app.domain.ReadingRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ReadingStatsRepository(database: AppDatabase) {

    private val dao = database.readingSessionDao()

    fun observeRecords(): Flow<List<ReadingRecord>> =
        dao.observeAll().map { sessions -> sessions.map { it.toRecord() } }

    suspend fun insertSession(session: ReadingSessionEntity): Long = dao.insert(session)

    suspend fun updateSession(session: ReadingSessionEntity) = dao.update(session)

    suspend fun renameArticleSessions(articleId: Long, title: String) =
        dao.renameArticleSessions(articleId, title)

    private fun ReadingSessionEntity.toRecord(): ReadingRecord = ReadingRecord(
        id = id,
        articleId = articleId,
        articleTitle = articleTitle,
        startedAt = startedAt,
        finishedAt = finishedAt,
        totalSentences = totalSentences,
        completedSentences = completedSentences,
        totalWords = totalWords,
        correctWords = correctWords,
        perfectSentences = perfectSentences,
        averageAccuracy = averageAccuracy,
    )
}
