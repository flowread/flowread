package com.flowread.app.domain

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class WordToken(
    val raw: String,
    val normalized: String,
    val isWord: Boolean,
    val matched: Boolean,
)

data class CompareResult(
    val tokens: List<WordToken>,
    val matchedWords: Int,
    val totalWords: Int,
    val accuracy: Int,
    val recognizedText: String,
) {
    val isPerfect: Boolean get() = totalWords > 0 && matchedWords == totalWords
}

/**
 * Compares a recognized transcript with the target sentence.
 *
 * Canonical tokens (lowercase, punctuation stripped, contractions and hyphenated words expanded)
 * are aligned with a longest-common-subsequence pass. A very small edit-distance tolerance absorbs
 * harmless ASR slips (singular/plural, one-letter mishearing) without hiding real mistakes.
 */
object TextComparer {

    private data class DisplayToken(
        val raw: String,
        val normalized: String,
        val canonical: List<String>,
    )

    private val whitespace = Regex("\\s+")

    private val contractionMap = mapOf(
        "don't" to listOf("do", "not"),
        "doesn't" to listOf("does", "not"),
        "didn't" to listOf("did", "not"),
        "can't" to listOf("can", "not"),
        "cannot" to listOf("can", "not"),
        "won't" to listOf("will", "not"),
        "isn't" to listOf("is", "not"),
        "aren't" to listOf("are", "not"),
        "wasn't" to listOf("was", "not"),
        "weren't" to listOf("were", "not"),
        "haven't" to listOf("have", "not"),
        "hasn't" to listOf("has", "not"),
        "hadn't" to listOf("had", "not"),
        "wouldn't" to listOf("would", "not"),
        "shouldn't" to listOf("should", "not"),
        "couldn't" to listOf("could", "not"),
        "mustn't" to listOf("must", "not"),
        "i'm" to listOf("i", "am"),
        "i've" to listOf("i", "have"),
        "i'll" to listOf("i", "will"),
        "i'd" to listOf("i", "would"),
        "you're" to listOf("you", "are"),
        "you've" to listOf("you", "have"),
        "you'll" to listOf("you", "will"),
        "you'd" to listOf("you", "would"),
        "he's" to listOf("he", "is"),
        "she's" to listOf("she", "is"),
        "it's" to listOf("it", "is"),
        "that's" to listOf("that", "is"),
        "what's" to listOf("what", "is"),
        "there's" to listOf("there", "is"),
        "here's" to listOf("here", "is"),
        "we're" to listOf("we", "are"),
        "we've" to listOf("we", "have"),
        "we'll" to listOf("we", "will"),
        "we'd" to listOf("we", "would"),
        "they're" to listOf("they", "are"),
        "they've" to listOf("they", "have"),
        "they'll" to listOf("they", "will"),
        "they'd" to listOf("they", "would"),
        "let's" to listOf("let", "us"),
    )

    fun compare(target: String, recognized: String): CompareResult {
        val displayTokens = target
            .split(whitespace)
            .filter { it.isNotBlank() }
            .map { raw ->
                val cleaned = cleanToken(raw)
                DisplayToken(
                    raw = raw,
                    normalized = cleaned,
                    canonical = canonicalForms(cleaned),
                )
            }

        val recognizedCanonical = recognized
            .split(whitespace)
            .filter { it.isNotBlank() }
            .flatMap { canonicalForms(cleanToken(it)) }

        val flatSource = mutableListOf<Pair<String, Int>>()
        displayTokens.forEachIndexed { sourceIndex, token ->
            token.canonical.forEach { flatSource += it to sourceIndex }
        }

        val matchedFlat = lcsMatched(
            a = flatSource.map { it.first },
            b = recognizedCanonical,
        )

        val sourceMatched = BooleanArray(displayTokens.size) { true }
        flatSource.forEachIndexed { flatIndex, pair ->
            if (!matchedFlat[flatIndex]) {
                sourceMatched[pair.second] = false
            }
        }

        var matchedWords = 0
        var totalWords = 0
        val tokens = displayTokens.mapIndexed { index, token ->
            val isWord = token.canonical.isNotEmpty()
            val matched = !isWord || sourceMatched[index]
            if (isWord) {
                totalWords++
                if (matched) matchedWords++
            }
            WordToken(
                raw = token.raw,
                normalized = token.normalized,
                isWord = isWord,
                matched = matched,
            )
        }

        val accuracy = if (totalWords == 0) {
            0
        } else {
            ((matchedWords.toDouble() / totalWords) * 100.0).roundToInt()
        }

        return CompareResult(
            tokens = tokens,
            matchedWords = matchedWords,
            totalWords = totalWords,
            accuracy = accuracy.coerceIn(0, 100),
            recognizedText = recognized.trim(),
        )
    }

    private fun cleanToken(raw: String): String {
        val lowered = raw
            .lowercase()
            .replace('’', '\'')
            .replace('‘', '\'')
            .replace('“', '"')
            .replace('”', '"')
            .replace('—', '-')
            .replace('–', '-')
            .replace('…', ' ')
        return lowered.trim { char ->
            !char.isLetterOrDigit() && char != '\'' && char != '-'
        }
    }

    private fun canonicalForms(cleaned: String): List<String> {
        if (cleaned.isEmpty()) return emptyList()
        contractionMap[cleaned]?.let { return it }

        val parts = cleaned.split('-').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return emptyList()
        return parts
            .map { part -> part.replace("'", "") }
            .filter { it.isNotEmpty() }
    }

    private fun lcsMatched(a: List<String>, b: List<String>): BooleanArray {
        val matched = BooleanArray(a.size)
        if (a.isEmpty() || b.isEmpty()) return matched

        val dp = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.lastIndex downTo 0) {
            for (j in b.lastIndex downTo 0) {
                dp[i][j] = if (tokensMatch(a[i], b[j])) {
                    dp[i + 1][j + 1] + 1
                } else {
                    max(dp[i + 1][j], dp[i][j + 1])
                }
            }
        }

        var i = 0
        var j = 0
        while (i < a.size && j < b.size) {
            if (tokensMatch(a[i], b[j]) && dp[i][j] == dp[i + 1][j + 1] + 1) {
                matched[i] = true
                i++
                j++
            } else if (dp[i + 1][j] >= dp[i][j + 1]) {
                i++
            } else {
                j++
            }
        }
        return matched
    }

    private fun tokensMatch(a: String, b: String): Boolean {
        if (a == b) return true
        val shorter = min(a.length, b.length)
        if (shorter < 5) return false
        if (abs(a.length - b.length) > 2) return false
        val allowed = if (shorter >= 9) 2 else 1
        return editDistanceWithin(a, b, allowed)
    }

    private fun editDistanceWithin(a: String, b: String, maxDistance: Int): Boolean {
        if (abs(a.length - b.length) > maxDistance) return false

        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)

        for (i in 1..a.length) {
            current[0] = i
            for (j in 1..b.length) {
                val substitution = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(
                    previous[j] + 1,
                    current[j - 1] + 1,
                    previous[j - 1] + substitution,
                )
            }
            val swap = previous
            previous = current
            current = swap
        }
        return previous[b.length] <= maxDistance
    }
}
