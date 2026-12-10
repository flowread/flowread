package com.flowread.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class TranscriptMergerTest {

    @Test
    fun `empty chunks are ignored`() {
        assertEquals("hello world", TranscriptMerger.merge("", "hello world"))
        assertEquals("hello world", TranscriptMerger.merge("hello world", "   "))
        assertEquals("", TranscriptMerger.merge("", ""))
    }

    @Test
    fun `overlapping words are joined once`() {
        assertEquals(
            "The sun rose slowly over the quiet town.",
            TranscriptMerger.merge("The sun rose slowly", "slowly over the quiet town."),
        )
    }

    @Test
    fun `overlap ignores case and punctuation`() {
        assertEquals(
            "Mia opened the window and took a deep breath",
            TranscriptMerger.merge("Mia opened the window.", "window and took a deep breath"),
        )
    }

    @Test
    fun `unrelated chunks are concatenated`() {
        assertEquals(
            "The air smelled of rain fresh grass",
            TranscriptMerger.merge("The air smelled of rain", "fresh grass"),
        )
    }

    @Test
    fun `single repeated word at the seam is not duplicated`() {
        assertEquals(
            "she made a cup of tea",
            TranscriptMerger.merge("she made a cup of tea", "tea"),
        )
    }

    @Test
    fun `long overlap is still detected`() {
        val first = "one two three four five six seven eight nine ten eleven twelve thirteen"
        val second = "ten eleven twelve thirteen fourteen"
        assertEquals(
            "one two three four five six seven eight nine ten eleven twelve thirteen fourteen",
            TranscriptMerger.merge(first, second),
        )
    }
}
