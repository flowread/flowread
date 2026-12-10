package com.flowread.app.data

import androidx.room.withTransaction
import com.flowread.app.data.db.AppDatabase
import com.flowread.app.data.db.ArticleEntity
import com.flowread.app.data.db.ArticleEditorInfo
import com.flowread.app.data.db.ArticleListRow
import com.flowread.app.data.db.ArticleWithSentences
import com.flowread.app.data.db.ReadingArticle
import com.flowread.app.data.db.SentenceEntity
import kotlinx.coroutines.flow.Flow

data class SentenceDraft(
    val text: String,
    val translation: String,
)

class ArticleRepository(private val database: AppDatabase) {

    private val dao = database.articleDao()

    fun observeRows(): Flow<List<ArticleListRow>> = dao.observeArticleRows()

    fun observeArticle(articleId: Long): Flow<ArticleWithSentences?> =
        dao.observeArticleWithSentences(articleId)

    suspend fun getArticle(articleId: Long): ArticleWithSentences? =
        dao.getArticleWithSentences(articleId)

    /** Reader payload without the article body; safe for very large books. */
    suspend fun getReadingArticle(articleId: Long): ReadingArticle? =
        dao.getReadingArticle(articleId)

    /** Title and text length only; avoids loading a huge body into the editor. */
    suspend fun getArticleEditorInfo(articleId: Long): ArticleEditorInfo? =
        dao.getArticleEditorInfo(articleId)

    suspend fun saveArticle(
        articleId: Long?,
        title: String,
        content: String,
        drafts: List<SentenceDraft>,
        now: Long = System.currentTimeMillis(),
    ): Long = database.withTransaction {
        val targetId = if (articleId == null) {
            val inserted = dao.insertArticle(
                ArticleEntity(
                    title = title,
                    content = content,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            inserted
        } else {
            val existing = dao.getArticleWithSentences(articleId)?.article
                ?: error("文章不存在")
            val contentChanged = existing.content != content
            dao.updateArticle(
                existing.copy(
                    title = title,
                    content = content,
                    updatedAt = now,
                    lastPosition = if (contentChanged) 0 else existing.lastPosition,
                ),
            )
            dao.deleteSentences(articleId)
            articleId
        }

        dao.insertSentences(
            drafts.mapIndexed { index, draft ->
                SentenceEntity(
                    articleId = targetId,
                    position = index,
                    text = draft.text,
                    translation = draft.translation,
                )
            },
        )
        targetId
    }

    suspend fun deleteArticle(articleId: Long) = dao.deleteArticle(articleId)

    suspend fun updateSentenceTranslation(sentenceId: Long, translation: String) =
        dao.updateSentenceTranslation(sentenceId, translation)

    suspend fun markRead(articleId: Long, time: Long = System.currentTimeMillis()) =
        dao.markRead(articleId, time)

    suspend fun updatePosition(articleId: Long, position: Int) =
        dao.updatePosition(articleId, position)
}
