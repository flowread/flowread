package com.flowread.app.data.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(tableName = "articles")
data class ArticleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val content: String,
    val createdAt: Long,
    val updatedAt: Long,
    val lastReadAt: Long? = null,
    val readCount: Int = 0,
    /** Zero-based sentence index the reader should resume from next time. */
    val lastPosition: Int = 0,
)

@Entity(
    tableName = "sentences",
    foreignKeys = [
        ForeignKey(
            entity = ArticleEntity::class,
            parentColumns = ["id"],
            childColumns = ["articleId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("articleId")],
)
data class SentenceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val articleId: Long,
    val position: Int,
    val text: String,
    val translation: String = "",
)

data class ArticleWithSentences(
    @Embedded val article: ArticleEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "articleId",
    )
    val sentences: List<SentenceEntity>,
)

/**
 * One read-along run of an article. Kept denormalized (title, counts) and
 * without a foreign key so the reading footprint survives article deletion.
 */
@Entity(
    tableName = "reading_sessions",
    indices = [Index("startedAt")],
)
data class ReadingSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val articleId: Long,
    val articleTitle: String,
    val startedAt: Long,
    val finishedAt: Long? = null,
    val totalSentences: Int,
    val completedSentences: Int,
    val totalWords: Int,
    val correctWords: Int,
    val perfectSentences: Int,
    val averageAccuracy: Int,
)

/**
 * Lightweight row for the home list. It deliberately avoids the full article
 * content so a single large book cannot make the list query allocate tens of
 * megabytes on every database change.
 */
data class ArticleListRow(
    val id: Long,
    val title: String,
    val preview: String,
    val createdAt: Long,
    val lastReadAt: Long?,
    val readCount: Int,
    val sentenceCount: Int,
)
