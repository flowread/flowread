package com.flowread.app.ui.home

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.flowread.app.articleImporter
import com.flowread.app.articleRepository
import com.flowread.app.data.SentenceDraft
import com.flowread.app.data.db.ArticleListRow
import com.flowread.app.domain.TextFileDecoder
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
    val imported: Int = 0,
    val failed: Int = 0,
    val errors: List<String> = emptyList(),
)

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

            for ((index, uri) in uris.withIndex()) {
                val name = withContext(Dispatchers.IO) { queryDisplayName(uri) }
                    ?: "文件 ${index + 1}"
                _batchImport.update { current ->
                    current?.copy(done = index, current = name)
                }
                val result = runCatching {
                    val bytes = withContext(Dispatchers.IO) {
                        getApplication<Application>().contentResolver
                            .openInputStream(uri)
                            ?.use { it.readBytes() }
                    } ?: error("无法读取文件")
                    withContext(Dispatchers.Default) {
                        importer.importText(name, TextFileDecoder.decode(bytes))
                    }
                }
                result.fold(
                    onSuccess = { imported++ },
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
                    imported = imported,
                    failed = failed,
                    errors = errors,
                )
            }
        }
    }

    fun dismissBatchImport() {
        if (_batchImport.value?.running != true) {
            _batchImport.value = null
        }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        getApplication<Application>().contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index < 0) null else cursor.getString(index)
        }
    }.getOrNull()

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
        val compact = article.content
            .replace(Regex("\\s+"), " ")
            .trim()
        return ArticleItem(
            id = article.id,
            title = article.title,
            preview = compact.take(96),
            createdAt = article.createdAt,
            sentenceCount = sentenceCount,
            readCount = article.readCount,
            lastReadAt = article.lastReadAt,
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
