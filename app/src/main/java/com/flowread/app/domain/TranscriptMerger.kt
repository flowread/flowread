package com.flowread.app.domain

import kotlin.math.abs

/**
 * Joins the text of consecutive recognition sessions.
 *
 * The platform recognizer finalizes after a pause and the app reopens it, but
 * some engines (Soda) then report the audio they already heard again, often
 * from the sentence's first word. Appending that second transcript would show
 * every word twice, so [combine] decides whether the new chunk continues the
 * read or is another attempt at the same speech.
 */
object TranscriptMerger {

    private val whitespace = Regex("\\s+")
    private val nonWord = Regex("[^a-z0-9']")

    /** Overlap-aware join for cumulative partial/final results. */
    fun merge(first: String, second: String): String {
        val a = splitWords(first)
        val b = splitWords(second)
        if (a.isEmpty()) return b.joinToString(" ")
        if (b.isEmpty()) return a.joinToString(" ")

        val limit = minOf(a.size, b.size, MAX_OVERLAP_WORDS)
        for (n in limit downTo 1) {
            if ((0 until n).all { i ->
                    normalize(a[a.size - n + i]) == normalize(b[i])
                }
            ) {
                // Keep the newer wording for the seam (for example the second
                // chunk's punctuation), then append what follows it.
                return (a.dropLast(n) + b).joinToString(" ")
            }
        }
        return (a + b).joinToString(" ")
    }

    /**
     * Adds a recognition chunk to what was already heard.
     *
     * A recognizer sometimes reports the same sentence again from its first
     * word (a repeated attempt or a re-read). Appending that chunk would show
     * every word twice, so when [incoming] re-tells what [existing] already
     * contains, the better-covered attempt wins instead of being appended.
     */
    fun combine(existing: String, incoming: String, target: String): String {
        if (existing.isBlank() && incoming.isBlank()) return ""
        if (existing.isBlank()) return dedupeAttempts(incoming.trim(), target)
        if (incoming.isBlank()) return dedupeAttempts(existing.trim(), target)

        val joined = if (repeatsExisting(existing, incoming, target)) {
            betterAttempt(existing, incoming, target)
        } else {
            merge(existing, incoming)
        }
        return dedupeAttempts(joined, target)
    }

    /** True when [chunk] looks like a fresh attempt at the start of [target]. */
    fun startsAtBeginning(chunk: String, target: String): Boolean {
        val c = splitWords(chunk)
        val t = splitWords(target)
        if (c.size < 2 || t.size < 2) return false
        val n = minOf(3, c.size, t.size)
        return (0 until n).all { i -> similar(c[i], t[i]) }
    }

    fun normalize(word: String): String =
        word.lowercase().replace(nonWord, "")

    /**
     * True when [incoming] re-tells speech that [existing] already holds: it
     * starts over at the target's beginning, repeats the first words, or shares
     * most of its words with what was already heard.
     */
    private fun repeatsExisting(existing: String, incoming: String, target: String): Boolean {
        if (target.isNotBlank() && startsAtBeginning(incoming, target)) return true

        val a = splitWords(existing)
        val b = splitWords(incoming)
        if (a.size < 2 || b.size < 2) return false

        val prefix = minOf(2, a.size, b.size)
        if ((0 until prefix).all { i -> similar(a[i], b[i]) }) return true

        val shared = sharedWords(a, b)
        return shared >= 3 && shared * 100 >= b.size * REPEAT_SHARE_PERCENT
    }

    /** The attempt that matches [target] best; ties go to the longer one. */
    private fun betterAttempt(first: String, second: String, target: String): String {
        val firstCoverage = coverage(first, target)
        val secondCoverage = coverage(second, target)
        return when {
            secondCoverage > firstCoverage -> second.trim()
            firstCoverage > secondCoverage -> first.trim()
            splitWords(second).size >= splitWords(first).size -> second.trim()
            else -> first.trim()
        }
    }

    private fun similar(first: String, second: String): Boolean {
        val a = normalize(first)
        val b = normalize(second)
        if (a.isEmpty() || b.isEmpty()) return false
        if (a == b) return true
        val shorter = minOf(a.length, b.length)
        if (shorter < 2) return false
        if (a.startsWith(b) || b.startsWith(a)) return true
        // Recognition often shortens or extends a word ("open" vs "opened")
        // and swaps vowels ("sun" vs "song", "rose" vs "love"). Two edits are
        // still clearly the same spoken word.
        if (shorter < 3 || abs(a.length - b.length) > 2) return false
        return editDistanceWithin(a, b, 2)
    }

    /** Length of the longest common subsequence of normalized words. */
    private fun coverage(first: String, target: String): Int {
        val a = splitWords(first).map(::normalize).filter { it.isNotEmpty() }
        val b = splitWords(target).map(::normalize).filter { it.isNotEmpty() }
        if (a.isEmpty() || b.isEmpty()) return 0
        val dp = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.indices) {
            for (j in b.indices) {
                dp[i + 1][j + 1] = if (a[i] == b[j]) {
                    dp[i][j] + 1
                } else {
                    maxOf(dp[i][j + 1], dp[i + 1][j])
                }
            }
        }
        return dp[a.size][b.size]
    }

    /** LCS length where two words may differ by a small edit distance. */
    private fun sharedWords(a: List<String>, b: List<String>): Int {
        if (a.isEmpty() || b.isEmpty()) return 0
        val dp = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.indices) {
            for (j in b.indices) {
                dp[i + 1][j + 1] = if (similar(a[i], b[j])) {
                    dp[i][j] + 1
                } else {
                    maxOf(dp[i][j + 1], dp[i + 1][j])
                }
            }
        }
        return dp[a.size][b.size]
    }

    /**
     * Collapses a transcript that contains the start of the target twice, for
     * example "Mia open ... Mia open ...". The better-covered attempt wins.
     */
    private fun dedupeAttempts(text: String, target: String): String {
        val words = splitWords(text)
        val targetWords = splitWords(target)
        if (words.size < 7 || targetWords.size < MATCH_ATTEMPT_WORDS) return text

        var split: Int? = null
        var splitScore = -1
        for (i in 3..words.size - MATCH_ATTEMPT_WORDS) {
            val tail = words.subList(i, words.size)
            if (!looksLikeStart(tail, targetWords)) continue
            val tailScore = coverage(tail.joinToString(" "), target)
            val headScore = coverage(words.subList(0, i).joinToString(" "), target)
            val score = maxOf(tailScore, headScore)
            if (score > splitScore) {
                split = i
                splitScore = score
            }
        }

        val start = split ?: return text
        val head = words.subList(0, start)
        val tail = words.subList(start, words.size)
        if (head.isEmpty() || tail.size < MATCH_ATTEMPT_WORDS) return text
        return betterAttempt(
            head.joinToString(" "),
            tail.joinToString(" "),
            target,
        )
    }

    /** At least two of the first three words resemble the target's opening. */
    private fun looksLikeStart(chunk: List<String>, targetWords: List<String>): Boolean {
        if (chunk.size < MATCH_ATTEMPT_WORDS) return false
        var matches = 0
        for (i in 0 until 3) {
            if (similar(chunk[i], targetWords[i])) matches++
        }
        return matches >= 2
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

    private fun splitWords(text: String): List<String> =
        text.trim().split(whitespace).filter { it.isNotBlank() }

    private const val MAX_OVERLAP_WORDS = 12

    /** Require four matching words before treating text as a repeated attempt. */
    private const val MATCH_ATTEMPT_WORDS = 4

    /** A new chunk sharing this much of its text with the old one repeats it. */
    private const val REPEAT_SHARE_PERCENT = 55
}
