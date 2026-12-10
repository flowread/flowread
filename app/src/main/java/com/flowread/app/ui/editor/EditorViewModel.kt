package com.flowread.app.ui.editor

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.flowread.app.articleImporter
import com.flowread.app.articleRepository
import com.flowread.app.data.ImportProgress
import com.flowread.app.data.ImportStage
import com.flowread.app.data.ImportedArticle
import com.flowread.app.data.SentenceDraft
import com.flowread.app.data.TextFileReader
import com.flowread.app.domain.SentenceSplitter
import com.flowread.app.readingStatsRepository
import com.flowread.app.translationService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Files above these limits skip the text field and are imported in the background. */
object EditorLimits {
    const val MAX_BYTES = 400_000L
    const val MAX_CHARS = 200_000
}

data class TranslationProgress(
    val done: Int,
    val total: Int,
    val downloadingModel: Boolean,
    val label: String = "",
)

data class EditorUiState(
    val loading: Boolean = false,
    val saving: Boolean = false,
    val editing: Boolean = false,
    val tooLarge: Boolean = false,
    val title: String = "",
    val content: String = "",
    val progress: TranslationProgress? = null,
    val error: String? = null,
    val savedArticleId: Long? = null,
    val savedWarning: String? = null,
)

class EditorViewModel(
    application: Application,
    private val articleId: Long?,
) : AndroidViewModel(application) {

    private val repository = application.articleRepository
    private val statsRepository = application.readingStatsRepository
    private val translation = application.translationService
    private val importer = application.articleImporter

    private val _state = MutableStateFlow(
        EditorUiState(
            loading = articleId != null,
            editing = articleId != null,
        ),
    )
    val state = _state.asStateFlow()

    private var previousTranslations: Map<String, String> = emptyMap()
    private var loaded = articleId == null

    init {
        if (articleId != null) {
            viewModelScope.launch {
                val info = repository.getArticleEditorInfo(articleId)
                if (info == null) {
                    _state.update {
                        it.copy(loading = false, error = "文章不存在或已被删除")
                    }
                    return@launch
                }
                val tooLarge = info.contentLength > EditorLimits.MAX_CHARS
                val article = if (tooLarge) null else repository.getArticle(articleId)
                if (!tooLarge && article == null) {
                    _state.update {
                        it.copy(loading = false, error = "文章不存在或已被删除")
                    }
                    return@launch
                }
                if (article != null) {
                    previousTranslations = article.sentences
                        .associate { sentence -> sentence.text to sentence.translation }
                }
                _state.update {
                    it.copy(
                        loading = false,
                        tooLarge = tooLarge,
                        title = info.title,
                        content = article?.article?.content.orEmpty(),
                        error = if (tooLarge) {
                            "文章超过 ${EditorLimits.MAX_CHARS} 字符，编辑器无法打开。" +
                                "请直接阅读，或删除后拆分重新导入。"
                        } else {
                            it.error
                        },
                    )
                }
                loaded = true
            }
        }
    }

    fun onTitleChange(value: String) {
        _state.update { it.copy(title = value, error = null) }
    }

    fun onContentChange(value: String) {
        if (value.length > EditorLimits.MAX_CHARS) {
            _state.update {
                it.copy(
                    error = "内容超过 ${EditorLimits.MAX_CHARS} 字符，" +
                        "请使用「从文件导入」，大文件会在后台处理。",
                )
            }
            return
        }
        _state.update { it.copy(content = value, error = null) }
    }

    fun onImportedText(text: String, suggestedTitle: String?) {
        if (text.length > EditorLimits.MAX_CHARS) {
            _state.update {
                it.copy(
                    error = "内容超过 ${EditorLimits.MAX_CHARS} 字符，" +
                        "请使用「从文件导入」，大文件会在后台处理。",
                )
            }
            return
        }
        _state.update { current ->
            current.copy(
                content = text,
                title = current.title.ifBlank { suggestedTitle.orEmpty() },
                error = null,
            )
        }
    }

    fun save() {
        val current = _state.value
        if (current.saving) return
        if (current.tooLarge) {
            _state.update { it.copy(error = "文章过长，无法在编辑器中修改。") }
            return
        }
        if (!loaded) return

        val content = current.content.trim()
        if (content.isBlank()) {
            _state.update { it.copy(error = "请输入英文文章内容") }
            return
        }

        viewModelScope.launch {
            _state.update {
                it.copy(
                    saving = true,
                    error = null,
                    progress = null,
                    savedArticleId = null,
                    savedWarning = null,
                )
            }

            val sentences = SentenceSplitter.split(content)
            if (sentences.isEmpty()) {
                _state.update {
                    it.copy(saving = false, error = "没有识别到可朗读的句子，请检查内容")
                }
                return@launch
            }

            val title = current.title.trim().ifBlank { deriveTitle(sentences.first()) }
            val drafts = sentences.map { text ->
                SentenceDraft(
                    text = text,
                    translation = previousTranslations[text].orEmpty(),
                )
            }.toMutableList()

            val missing = drafts
                .mapIndexedNotNull { index, draft ->
                    if (draft.translation.isBlank()) index to draft.text else null
                }

            var failedCount = 0
            if (missing.isNotEmpty()) {
                _state.update {
                    it.copy(
                        progress = TranslationProgress(
                            done = 0,
                            total = missing.size,
                            downloadingModel = true,
                        ),
                    )
                }
                val modelOk = runCatching {
                    translation.prepareModel()
                }.isSuccess

                if (!modelOk) {
                    failedCount = missing.size
                } else {
                    for ((done, entry) in missing.withIndex()) {
                        val (index, text) = entry
                        _state.update {
                            it.copy(
                                progress = TranslationProgress(
                                    done = done,
                                    total = missing.size,
                                    downloadingModel = false,
                                ),
                            )
                        }
                        val translated = runCatching { translation.translate(text) }
                            .getOrNull()
                            .orEmpty()
                            .trim()
                        if (translated.isBlank()) {
                            failedCount++
                        } else {
                            drafts[index] = drafts[index].copy(translation = translated)
                        }
                    }
                }
            }

            runCatching {
                repository.saveArticle(
                    articleId = articleId,
                    title = title,
                    content = content,
                    drafts = drafts,
                )
            }.onSuccess { savedId ->
                if (articleId != null) {
                    runCatching { statsRepository.renameArticleSessions(savedId, title) }
                }
                _state.update {
                    it.copy(
                        saving = false,
                        progress = null,
                        title = title,
                        savedArticleId = savedId,
                        savedWarning = if (failedCount > 0) {
                            "有 $failedCount 句译文生成失败，可在阅读页点击译文手动补充"
                        } else {
                            null
                        },
                    )
                }
            }.onFailure { error ->
                _state.update {
                    it.copy(
                        saving = false,
                        progress = null,
                        error = "保存失败：${error.message ?: "未知错误"}",
                    )
                }
            }
        }
    }

    /**
     * Large files never enter the editor text field. The file is read and
     * imported in the background, then the reader opens the saved article.
     */
    fun importLargeFile(uri: Uri, fileName: String?) {
        if (!canImportLargeFile()) return
        beginImport()
        viewModelScope.launch {
            val result = runCatching {
                val text = withContext(Dispatchers.IO) {
                    TextFileReader.read(getApplication(), uri) { progress ->
                        val percent = if (progress.totalBytes > 0) {
                            (progress.bytesRead * 100 / progress.totalBytes).toInt()
                        } else {
                            -1
                        }
                        _state.update {
                            it.copy(
                                progress = TranslationProgress(
                                    done = 0,
                                    total = 0,
                                    downloadingModel = false,
                                    label = if (percent >= 0) "正在读取文件 $percent%" else "正在读取文件…",
                                ),
                            )
                        }
                    }
                }
                withContext(Dispatchers.Default) {
                    importer.importText(
                        fileName = fileName,
                        content = text,
                        explicitTitle = _state.value.title,
                    ) { progress ->
                        _state.update { it.copy(progress = progress.toTranslationProgress()) }
                    }
                }
            }
            finishImport(result)
        }
    }

    /** Same as [importLargeFile], when the text has already been read. */
    fun importLargeText(text: String, fileName: String?) {
        if (!canImportLargeFile()) return
        beginImport()
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.Default) {
                    importer.importText(
                        fileName = fileName,
                        content = text,
                        explicitTitle = _state.value.title,
                    ) { progress ->
                        _state.update { it.copy(progress = progress.toTranslationProgress()) }
                    }
                }
            }
            finishImport(result)
        }
    }

    private fun canImportLargeFile(): Boolean {
        if (_state.value.saving) return false
        if (articleId != null) {
            _state.update {
                it.copy(error = "文章较大，无法在编辑器中打开。请返回首页使用「批量导入 TXT」。")
            }
            return false
        }
        return true
    }

    private fun beginImport() {
        _state.update {
            it.copy(
                saving = true,
                error = null,
                progress = TranslationProgress(
                    done = 0,
                    total = 0,
                    downloadingModel = false,
                    label = "准备导入…",
                ),
                savedArticleId = null,
                savedWarning = null,
            )
        }
    }

    private fun finishImport(result: Result<ImportedArticle>) {
        result.onSuccess { imported ->
            _state.update {
                it.copy(
                    saving = false,
                    progress = null,
                    title = imported.title.ifBlank { it.title },
                    savedArticleId = imported.id,
                    savedWarning = when {
                        imported.translationSkipped > 0 ->
                            "文章较长，已生成前 ${imported.translatedCount} 句译文，其余可在阅读页点击译文补充"

                        imported.translationFailed ->
                            "有部分译文生成失败，可在阅读页点击译文补充"

                        else -> null
                    },
                )
            }
        }.onFailure { error ->
            _state.update {
                it.copy(
                    saving = false,
                    progress = null,
                    error = "导入失败：${error.message ?: "未知错误"}",
                )
            }
        }
    }

    private fun ImportProgress.toTranslationProgress(): TranslationProgress =
        TranslationProgress(
            done = done,
            total = total,
            downloadingModel = false,
            label = when (stage) {
                ImportStage.Reading -> "正在读取文件…"
                ImportStage.Splitting -> "正在分句…"
                ImportStage.Translating -> if (total > 0) {
                    "正在生成译文 $done/$total…"
                } else {
                    "正在生成译文…"
                }

                ImportStage.Saving -> "正在保存…"
                ImportStage.Done -> "完成"
            },
        )

    fun consumeSaved() {
        _state.update { it.copy(savedArticleId = null, savedWarning = null) }
    }

    private fun deriveTitle(firstSentence: String): String {
        val cleaned = firstSentence
            .trim()
            .trim('"', '\'', '“', '”', '’')
            .replace(Regex("\\s+"), " ")
        return if (cleaned.length > 32) cleaned.take(32) + "…" else cleaned
    }

    class Factory(
        private val application: Application,
        private val articleId: Long?,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            EditorViewModel(application, articleId) as T
    }
}
