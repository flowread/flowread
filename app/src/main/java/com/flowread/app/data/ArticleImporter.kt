package com.flowread.app.data

import com.flowread.app.domain.SentenceSplitter
import com.flowread.app.translate.TranslationService

data class ImportedArticle(
    val id: Long,
    val title: String,
    val sentenceCount: Int,
    val translatedCount: Int,
    val translationFailed: Boolean,
)

/**
 * Shared import pipeline for the editor, the batch import on the phone and the
 * remote management server: split -> translate -> store.
 */
class ArticleImporter(
    private val repository: ArticleRepository,
    private val translation: TranslationService,
) {

    /**
     * Imports one text. [explicitTitle] wins when it is not blank, then
     * [fileName] is used as the title, and the first sentence is the fallback.
     *
     * Translation failures do not abort the import; sentences simply get an
     * empty translation that can be filled in later.
     */
    suspend fun importText(
        fileName: String?,
        content: String,
        explicitTitle: String? = null,
    ): ImportedArticle {
        val trimmed = content
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trim()
        require(trimmed.isNotBlank()) { "文件内容为空" }

        val sentences = SentenceSplitter.split(trimmed)
        require(sentences.isNotEmpty()) { "没有识别到可朗读的句子" }

        val title = sanitizeTitle(explicitTitle)
            ?: titleFromFileName(fileName)
            ?: deriveTitle(sentences.first())
        val drafts = sentences.map { text -> SentenceDraft(text, "") }.toMutableList()

        var translated = 0
        var failed = 0
        val modelReady = runCatching { translation.prepareModel() }.isSuccess
        if (modelReady) {
            for (index in drafts.indices) {
                val result = runCatching { translation.translate(drafts[index].text) }
                    .getOrNull()
                    .orEmpty()
                    .trim()
                if (result.isBlank()) {
                    failed++
                } else {
                    drafts[index] = drafts[index].copy(translation = result)
                    translated++
                }
            }
        } else {
            failed = drafts.size
        }

        val id = repository.saveArticle(
            articleId = null,
            title = title,
            content = trimmed,
            drafts = drafts,
        )
        return ImportedArticle(
            id = id,
            title = title,
            sentenceCount = drafts.size,
            translatedCount = translated,
            translationFailed = failed > 0,
        )
    }

    private fun titleFromFileName(fileName: String?): String? {
        val raw = fileName
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            ?.substringBeforeLast('.')
            ?.replace('_', ' ')
            ?: return null
        return sanitizeTitle(raw)
    }

    private fun sanitizeTitle(value: String?): String? {
        val raw = value
            ?.trim()
            ?.replace(Regex("\\s+"), " ")
            ?: return null
        if (raw.isBlank()) return null
        return if (raw.length > 64) raw.take(64) + "…" else raw
    }

    private fun deriveTitle(firstSentence: String): String {
        val cleaned = firstSentence
            .trim()
            .trim('"', '\'', '“', '”', '’')
            .replace(Regex("\\s+"), " ")
        return if (cleaned.length > 32) cleaned.take(32) + "…" else cleaned
    }
}
