package com.flowread.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class SentenceSplitterTest {

    @Test
    fun splitsBasicSentences() {
        val result = SentenceSplitter.split(
            "The sky is blue. The grass is green! Is the sun yellow? Yes.",
        )
        assertEquals(
            listOf(
                "The sky is blue.",
                "The grass is green!",
                "Is the sun yellow?",
                "Yes.",
            ),
            result,
        )
    }

    @Test
    fun keepsTitlesAndAbbreviations() {
        val result = SentenceSplitter.split(
            "Dr. Smith met Mrs. Brown at 3.14 p.m. They talked about the U.S. economy. Then they left.",
        )
        assertEquals(
            listOf(
                "Dr. Smith met Mrs. Brown at 3.14 p.m.",
                "They talked about the U.S. economy.",
                "Then they left.",
            ),
            result,
        )
    }

    @Test
    fun keepsInitialsTogether() {
        val result = SentenceSplitter.split("J. K. Rowling wrote the book. It sold well.")
        assertEquals(
            listOf("J. K. Rowling wrote the book.", "It sold well."),
            result,
        )
    }

    @Test
    fun handlesQuotesAfterTerminalPunctuation() {
        val result = SentenceSplitter.split("He said, \"Hello.\" Then he left.")
        assertEquals(listOf("He said, \"Hello.\"", "Then he left."), result)
    }

    @Test
    fun joinsSoftLineWrapsAndSplitsParagraphs() {
        val result = SentenceSplitter.split(
            "This line wraps\nacross two lines.\n\nA new paragraph starts here.",
        )
        assertEquals(
            listOf(
                "This line wraps across two lines.",
                "A new paragraph starts here.",
            ),
            result,
        )
    }

    @Test
    fun handlesEllipsis() {
        val result = SentenceSplitter.split("Wait... What? Yes!")
        assertEquals(listOf("Wait...", "What?", "Yes!"), result)
    }

    @Test
    fun handlesDottedAbbreviationInsideSentence() {
        val result = SentenceSplitter.split("Use e.g. apples and oranges. That works.")
        assertEquals(listOf("Use e.g. apples and oranges.", "That works."), result)
    }

    @Test
    fun splitsOnSemicolonsButKeepsCommas() {
        val result = SentenceSplitter.split(
            "She bought apples, pears and bananas; he bought tea, milk and sugar.",
        )
        assertEquals(
            listOf(
                "She bought apples, pears and bananas;",
                "he bought tea, milk and sugar.",
            ),
            result,
        )
    }

    @Test
    fun splitsChineseSentencesAndKeepsCommasAndEnumerationCommas() {
        val result = SentenceSplitter.split(
            "今天下雨了，我带了伞；天气很冷，但心里很暖。你带伞了吗？带了！那就好。",
        )
        assertEquals(
            listOf(
                "今天下雨了，我带了伞；",
                "天气很冷，但心里很暖。",
                "你带伞了吗？",
                "带了！",
                "那就好。",
            ),
            result,
        )
    }

    @Test
    fun keepsEnumerationCommasInsideChineseSentence() {
        val result = SentenceSplitter.split("苹果、香蕉、梨都很好吃。他也喜欢。")
        assertEquals(listOf("苹果、香蕉、梨都很好吃。", "他也喜欢。"), result)
    }

    @Test
    fun splitsMixedChineseAndEnglishPunctuation() {
        val result = SentenceSplitter.split("Read this! 然后读这句；最后一句？OK.")
        assertEquals(
            listOf("Read this!", "然后读这句；", "最后一句？", "OK."),
            result,
        )
    }

    @Test
    fun ignoresBlankInput() {
        assertEquals(emptyList<String>(), SentenceSplitter.split("   \n\n  "))
    }

    @Test
    fun normalizesLineEndingsAndRepeatedSpacesInOnePass() {
        val normalized = SentenceSplitter.normalize(
            "  First\t\tline. \r\n\r\nSecond\u00A0line.  ",
        )
        assertEquals("First line.\n\nSecond line.", normalized)
        assertEquals(
            listOf("First line.", "Second line."),
            SentenceSplitter.splitNormalized(normalized),
        )
    }
}
