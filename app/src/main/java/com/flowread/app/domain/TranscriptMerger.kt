package com.flowread.app.domain

/**
 * Joins two recognition chunks that were produced by separate recognizer
 * sessions. The platform recognizer may finalize after a pause, so the app
 * restarts it and keeps reading; the same words often appear at the seam.
 */
object TranscriptMerger {

    private val whitespace = Regex("\\s+")
    private val nonWord = Regex("[^a-z0-9']")

    fun merge(first: String, second: String): String {
        val a = first.trim().split(whitespace).filter { it.isNotBlank() }
        val b = second.trim().split(whitespace).filter { it.isNotBlank() }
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

    fun normalize(word: String): String =
        word.lowercase().replace(nonWord, "")

    private const val MAX_OVERLAP_WORDS = 12
}
