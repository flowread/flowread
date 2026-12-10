package com.flowread.app.ui.editor

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.flowread.app.articleRepository
import com.flowread.app.data.SentenceDraft
import com.flowread.app.domain.SentenceSplitter
import com.flowread.app.readingStatsRepository
import com.flowread.app.translationService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TranslationProgress(
    val done: Int,
    val total: Int,
    val downloadingModel: Boolean,
)

data class EditorUiState(
    val loading: Boolean = false,
    val saving: Boolean = false,
    val editing: Boolean = false,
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
                val article = repository.getArticle(articleId)
                if (article == null) {
                    _state.update {
                        it.copy(loading = false, error = "文章不存在或已被删除")
                    }
                    return@launch
                }
                previousTranslations = article.sentences
                    .associate { sentence -> sentence.text to sentence.translation }
                _state.update {
                    it.copy(
                        loading = false,
                        title = article.article.title,
                        content = article.article.content,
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
        _state.update { it.copy(content = value, error = null) }
    }

    fun onImportedText(text: String, suggestedTitle: String?) {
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
