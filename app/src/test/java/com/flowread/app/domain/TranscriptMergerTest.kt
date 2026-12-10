package com.flowread.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptMergerTest {

    private val target = "Mia opened the window and took a deep breath."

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

    @Test
    fun `a repeat from the sentence start keeps the better attempt`() {
        assertEquals(
            "Mia open the window and took a deep breath",
            TranscriptMerger.combine(
                "Mia open the window and the 230 West",
                "Mia open the window and took a deep breath",
                target,
            ),
        )
    }

    @Test
    fun `a cumulative result does not double the sentence`() {
        assertEquals(
            "Mia open the window and took a deep breath",
            TranscriptMerger.combine(
                "Mia open the window",
                "Mia open the window and took a deep breath",
                target,
            ),
        )
    }

    @Test
    fun `a continuation is appended normally`() {
        assertEquals(
            "Mia open the window and took a deep breath",
            TranscriptMerger.combine("Mia open the window", "and took a deep breath", target),
        )
    }

    @Test
    fun `a short repeat does not replace a better attempt`() {
        assertEquals(
            "Mia open the window and took a deep breath",
            TranscriptMerger.combine("Mia open the window and took a deep breath", "Mia open", target),
        )
    }

    @Test
    fun `a doubled transcript inside one chunk is collapsed`() {
        val doubled =
            "Mia open the window and the 230 West Mia open the window and took a deep breath"
        assertEquals(
            "Mia open the window and took a deep breath",
            TranscriptMerger.combine("", doubled, target),
        )
    }

    @Test
    fun `a re-recognition with different wording is not appended`() {
        assertEquals(
            "the song wrote slowly over the quiet time",
            TranscriptMerger.combine(
                "the song wrote slowly over the quiet time",
                "Tucson road slowly over to quiet time",
                "The sun rose slowly over the quiet town.",
            ),
        )
    }

    @Test
    fun `a longer re-recognition replaces the shorter attempt`() {
        assertEquals(
            "the song go slowly over the quiet time",
            TranscriptMerger.combine(
                "the song go slowly",
                "the song go slowly over the quiet time",
                "The sun rose slowly over the quiet town.",
            ),
        )
    }

    @Test
    fun `a normal sentence is left untouched`() {
        val sentence = "The sun rose slowly over the quiet town"
        assertEquals(
            sentence,
            TranscriptMerger.combine(
                "",
                sentence,
                "The sun rose slowly over the quiet town.",
            ),
        )
    }

    @Test
    fun `fresh attempts are recognized from the first words`() {
        assertTrue(TranscriptMerger.startsAtBeginning("Mia open the window", target))
        assertTrue(
            TranscriptMerger.startsAtBeginning(
                "the sun rose",
                "The sun rose slowly over the quiet town.",
            ),
        )
        assertFalse(
            TranscriptMerger.startsAtBeginning(
                "over the quiet town",
                "The sun rose slowly over the quiet town.",
            ),
        )
        assertFalse(TranscriptMerger.startsAtBeginning("Mia", target))
    }
}
