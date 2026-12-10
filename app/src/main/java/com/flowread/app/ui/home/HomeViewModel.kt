package com.flowread.app.ui.home

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.flowread.app.articleImporter
import com.flowread.app.articleRepository
import com.flowread.app.data.ImportStage
import com.flowread.app.data.SentenceDraft
import com.flowread.app.data.TextFileReader
import com.flowread.app.data.db.ArticleListRow
import com.flowread.app.util.toLocalDate
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ArticleItem(
    val id: Long,
    val title: String,
    val preview: String,
    val createdAt: Long,
    val sentenceCount: Int,
    val readCount: Int,
    val lastReadAt: Long?,
)

data class MonthGroup(
    val month: YearMonth,
    val label: String,
    val items: List<ArticleItem>,
)

data class HomeUiState(
    val loading: Boolean = true,
    val items: List<ArticleItem> = emptyList(),
    val groups: List<MonthGroup> = emptyList(),
    val countsByDate: Map<LocalDate, Int> = emptyMap(),
)

data class BatchImportUi(
    val running: Boolean = true,
    val done: Int = 0,
    val total: Int = 0,
    val current: String = "",
    val stage: ImportStage = ImportStage.Reading,
    val stageDone: Int = 0,
    val stageTotal: Int = 0,
    /** Progress within the current file, 0..1. */
    val fileFraction: Float = 0f,
    val imported: Int = 0,
    val failed: Int = 0,
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
) {
    val overallFraction: Float
        get() {
            val files = total.coerceAtLeast(1)
            return ((done + fileFraction) / files).coerceIn(0f, 1f)
        }
}

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = application.articleRepository
    private val importer = application.articleImporter

    private val _batchImport = MutableStateFlow<BatchImportUi?>(null)
    val batchImport = _batchImport.asStateFlow()

    val state = repository.observeRows()
        .map { rows ->
            val items = rows.map { it.toItem() }
            HomeUiState(
                loading = false,
                items = items,
                groups = buildGroups(items),
                countsByDate = items
                    .groupingBy { it.createdAt.toLocalDate() }
                    .eachCount(),
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = HomeUiState(),
        )

    fun deleteArticle(articleId: Long) {
        viewModelScope.launch {
            repository.deleteArticle(articleId)
        }
    }

    fun deleteArticles(articleIds: Collection<Long>) {
        if (articleIds.isEmpty()) return
        viewModelScope.launch {
            articleIds.forEach { id -> runCatching { repository.deleteArticle(id) } }
        }
    }

    /** Imports several picked TXT files, reporting progress in [_batchImport]. */
    fun importUris(uris: List<Uri>) {
        if (uris.isEmpty() || _batchImport.value?.running == true) return
        _batchImport.value = BatchImportUi(total = uris.size)
        viewModelScope.launch {
            var imported = 0
            var failed = 0
            val errors = mutableListOf<String>()
            val warnings = mutableListOf<String>()
            val app = getApplication<Application>()

            for ((index, uri) in uris.withIndex()) {
                val name = withContext(Dispatchers.IO) {
                    TextFileReader.queryDisplayName(app, uri)
                } ?: "文件 ${index + 1}"
                _batchImport.update { current ->
                    current?.copy(
                        done = index,
                        current = name,
                        stage = ImportStage.Reading,
                        stageDone = 0,
                        stageTotal = 0,
                        fileFraction = 0f,
                    )
                }
                val result = runCatching {
                    val text = withContext(Dispatchers.IO) {
                        TextFileReader.read(app, uri) { progress ->
                            val fraction = if (progress.totalBytes > 0) {
                                progress.bytesRead.toFloat() / progress.totalBytes
                            } else {
                                0f
                            }
                            _batchImport.update { current ->
                                current?.copy(
                                    stage = ImportStage.Reading,
                                    fileFraction = (fraction * 0.1f).coerceIn(0f, 0.1f),
                                )
                            }
                        }
                    }
                    withContext(Dispatchers.Default) {
                        importer.importText(name, text) { progress ->
                            val fraction = when (progress.stage) {
                                ImportStage.Splitting -> 0.12f
                                ImportStage.Translating -> if (progress.total > 0) {
                                    0.15f + 0.8f * progress.done / progress.total
                                } else {
                                    0.15f
                                }

                                ImportStage.Saving -> 0.97f
                                ImportStage.Done -> 1f
                                ImportStage.Reading -> 0f
                            }
                            _batchImport.update { current ->
                                current?.copy(
                                    stage = progress.stage,
                                    stageDone = progress.done,
                                    stageTotal = progress.total,
                                    fileFraction = fraction.coerceIn(0f, 1f),
                                )
                            }
                        }
                    }
                }
                result.fold(
                    onSuccess = { article ->
                        imported++
                        when {
                            article.translationSkipped > 0 -> warnings +=
                                "$name：文章较长，已翻译前 ${article.translatedCount} 句，其余可在阅读页补充"

                            article.translationFailed -> warnings +=
                                "$name：部分译文生成失败，可在阅读页补充"
                        }
                    },
                    onFailure = { error ->
                        failed++
                        errors += "$name：${error.message ?: "导入失败"}"
                    },
                )
            }

            _batchImport.update { current ->
                current?.copy(
                    running = false,
                    done = uris.size,
                    current = "",
                    stage = ImportStage.Done,
                    fileFraction = 1f,
                    imported = imported,
                    failed = failed,
                    errors = errors,
                    warnings = warnings,
                )
            }
        }
    }

    fun dismissBatchImport() {
        if (_batchImport.value?.running != true) {
            _batchImport.value = null
        }
    }

    fun addSampleArticle() {
        viewModelScope.launch {
            repository.saveArticle(
                articleId = null,
                title = "A Quiet Morning",
                content = SAMPLE_ARTICLE,
                drafts = SAMPLE_DRAFTS,
            )
        }
    }

    private fun ArticleListRow.toItem(): ArticleItem {
        val compact = preview
            .replace(Regex("\\s+"), " ")
            .trim()
        return ArticleItem(
            id = id,
            title = title,
            preview = compact.take(96),
            createdAt = createdAt,
            sentenceCount = sentenceCount,
            readCount = readCount,
            lastReadAt = lastReadAt,
        )
    }

    private fun buildGroups(items: List<ArticleItem>): List<MonthGroup> =
        items
            .groupBy { YearMonth.from(it.createdAt.toLocalDate()) }
            .entries
            .sortedByDescending { it.key }
            .map { (month, monthItems) ->
                MonthGroup(
                    month = month,
                    label = "${month.year}年${month.monthValue}月",
                    items = monthItems,
                )
            }

    private companion object {
        const val SAMPLE_ARTICLE =
            "The sun rose slowly over the quiet town. " +
                "Mia opened the window and took a deep breath. " +
                "The air smelled of rain and fresh grass. " +
                "She made a cup of tea and sat by the door. " +
                "Today, she decided, would be a good day."

        val SAMPLE_DRAFTS = listOf(
            SentenceDraft(
                "The sun rose slowly over the quiet town.",
                "太阳缓缓升过安静的小镇。",
            ),
            SentenceDraft(
                "Mia opened the window and took a deep breath.",
                "米娅打开窗户，深深吸了一口气。",
            ),
            SentenceDraft(
                "The air smelled of rain and fresh grass.",
                "空气里有雨水和青草的味道。",
            ),
            SentenceDraft(
                "She made a cup of tea and sat by the door.",
                "她泡了一杯茶，坐在门边。",
            ),
            SentenceDraft(
                "Today, she decided, would be a good day.",
                "她决定，今天会是美好的一天。",
            ),
        )
    }
}
