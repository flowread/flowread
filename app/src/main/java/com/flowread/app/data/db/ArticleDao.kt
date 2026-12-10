package com.flowread.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ArticleDao {

    @Query(
        """
        SELECT a.id AS id,
               a.title AS title,
               substr(a.content, 1, 200) AS preview,
               a.createdAt AS createdAt,
               a.lastReadAt AS lastReadAt,
               a.readCount AS readCount,
               (SELECT COUNT(*) FROM sentences s WHERE s.articleId = a.id) AS sentenceCount
        FROM articles a
        ORDER BY a.createdAt DESC
        """,
    )
    fun observeArticleRows(): Flow<List<ArticleListRow>>

    @Transaction
    @Query("SELECT * FROM articles WHERE id = :id")
    fun observeArticleWithSentences(id: Long): Flow<ArticleWithSentences?>

    @Transaction
    @Query("SELECT * FROM articles WHERE id = :id")
    suspend fun getArticleWithSentences(id: Long): ArticleWithSentences?

    @Query("SELECT id, title, lastPosition FROM articles WHERE id = :id")
    suspend fun getArticleMeta(id: Long): ArticleMeta?

    @Query("SELECT * FROM sentences WHERE articleId = :id ORDER BY position")
    suspend fun getArticleSentences(id: Long): List<SentenceEntity>

    /**
     * Reader data without the article body: a large book would otherwise be
     * read from SQLite into a second full-size string just to show its title.
     */
    @Transaction
    suspend fun getReadingArticle(id: Long): ReadingArticle? {
        val meta = getArticleMeta(id) ?: return null
        return ReadingArticle(meta, getArticleSentences(id))
    }

    @Query("SELECT title, length(content) AS contentLength FROM articles WHERE id = :id")
    suspend fun getArticleEditorInfo(id: Long): ArticleEditorInfo?

    @Insert
    suspend fun insertArticle(article: ArticleEntity): Long

    @Update
    suspend fun updateArticle(article: ArticleEntity)

    @Query("DELETE FROM articles WHERE id = :id")
    suspend fun deleteArticle(id: Long)

    @Insert
    suspend fun insertSentences(sentences: List<SentenceEntity>)

    @Query("DELETE FROM sentences WHERE articleId = :articleId")
    suspend fun deleteSentences(articleId: Long)

    @Query("UPDATE sentences SET translation = :translation WHERE id = :sentenceId")
    suspend fun updateSentenceTranslation(sentenceId: Long, translation: String)

    @Query("UPDATE articles SET lastReadAt = :time, readCount = readCount + 1 WHERE id = :articleId")
    suspend fun markRead(articleId: Long, time: Long)

    @Query("UPDATE articles SET lastPosition = :position WHERE id = :articleId")
    suspend fun updatePosition(articleId: Long, position: Int)
}
