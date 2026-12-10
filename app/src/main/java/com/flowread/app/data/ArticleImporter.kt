package com.flowread.app.data

import com.flowread.app.domain.SentenceSplitter
import com.flowread.app.translate.TranslationService

data class ImportedArticle(
    val id: Long,
    val title: String,
    val sentenceCount: Int,
    val translatedCount: Int,
    val translationFailed: Boolean,
    /** Sentences left without a translation because the article was very long. */
    val translationSkipped: Int = 0,
)

enum class ImportStage {
    Reading,
    Splitting,
    Translating,
    Saving,
    Done,
}

data class ImportProgress(
    val stage: ImportStage,
    val done: Int = 0,
    val total: Int = 0,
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
     * empty translation that can be filled in later. Very long books stop
     * translating after [translationCharBudget] characters so the import stays
     * bounded instead of translating tens of thousands of sentences.
     */
    suspend fun importText(
        fileName: String?,
        content: String,
        explicitTitle: String? = null,
        translationCharBudget: Int = DEFAULT_TRANSLATION_CHAR_BUDGET,
        onProgress: (ImportProgress) -> Unit = {},
    ): ImportedArticle {
        onProgress(ImportProgress(ImportStage.Splitting))
        val normalized = SentenceSplitter.normalize(content)
        require(normalized.isNotBlank()) { "文件内容为空" }

        val sentences = SentenceSplitter.splitNormalized(normalized)
        require(sentences.isNotEmpty()) { "没有识别到可朗读的句子" }

        val title = sanitizeTitle(explicitTitle)
            ?: titleFromFileName(fileName)
            ?: deriveTitle(sentences.first())
        val drafts = sentences.map { text -> SentenceDraft(text, "") }.toMutableList()

        var translated = 0
        var failed = 0
        var skipped = 0
        val total = drafts.size
        onProgress(ImportProgress(ImportStage.Translating, 0, total))

        val modelReady = runCatching { translation.prepareModel() }.isSuccess
        if (modelReady) {
            var translatedChars = 0
            for (index in drafts.indices) {
                if (translatedChars >= translationCharBudget) {
                    skipped = total - index
                    break
                }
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
                translatedChars += drafts[index].text.length
                if (index % 5 == 0 || index == drafts.lastIndex) {
                    onProgress(ImportProgress(ImportStage.Translating, index + 1, total))
                }
            }
        } else {
            failed = total
        }

        onProgress(ImportProgress(ImportStage.Saving, total, total))
        val id = repository.saveArticle(
            articleId = null,
            title = title,
            content = normalized,
            drafts = drafts,
        )
        onProgress(ImportProgress(ImportStage.Done, total, total))
        return ImportedArticle(
            id = id,
            title = title,
            sentenceCount = drafts.size,
            translatedCount = translated,
            translationFailed = failed > 0 || skipped > 0,
            translationSkipped = skipped,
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

    private companion object {
        const val DEFAULT_TRANSLATION_CHAR_BUDGET = 50_000
    }
}
