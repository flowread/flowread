package com.flowread.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextComparerTest {

    private val sentence = "The quick brown fox jumps over the lazy dog."

    @Test
    fun exactReadingScoresHundred() {
        val result = TextComparer.compare(sentence, "the quick brown fox jumps over the lazy dog")
        assertEquals(9, result.totalWords)
        assertEquals(9, result.matchedWords)
        assertEquals(100, result.accuracy)
        assertTrue(result.isPerfect)
    }

    @Test
    fun oneWrongWordIsMarkedRed() {
        val result = TextComparer.compare(
            sentence,
            "the quick brown fox jumps over a lazy dog",
        )
        assertEquals(9, result.totalWords)
        assertEquals(8, result.matchedWords)
        assertEquals(89, result.accuracy)
        val theToken = result.tokens[6]
        assertEquals("the", theToken.normalized)
        assertTrue(!theToken.matched)
    }

    @Test
    fun missingWordsLowerAccuracy() {
        val result = TextComparer.compare(sentence, "the quick brown fox")
        assertEquals(9, result.totalWords)
        assertEquals(4, result.matchedWords)
        assertEquals(44, result.accuracy)
        assertEquals(5, result.tokens.count { it.isWord && !it.matched })
    }

    @Test
    fun expandsContractionsOnBothSides() {
        val result = TextComparer.compare("I don't like it.", "I do not like it")
        assertEquals(4, result.totalWords)
        assertEquals(100, result.accuracy)
    }

    @Test
    fun hyphenatedWordsMatchSeparateWords() {
        val result = TextComparer.compare(
            "A well-known author wrote this.",
            "a well known author wrote this",
        )
        assertEquals(5, result.totalWords)
        assertEquals(100, result.accuracy)
    }

    @Test
    fun smallPluralSlipIsTolerated() {
        val result = TextComparer.compare("The garden is green.", "the gardens is green")
        assertEquals(100, result.accuracy)
    }

    @Test
    fun shortWordsAreNotFuzzyMatched() {
        val result = TextComparer.compare("The cat sat.", "the cut sat")
        assertEquals(2, result.matchedWords)
        assertEquals(67, result.accuracy)
    }

    @Test
    fun punctuationOnlyTokensAreNotCountedAsWords() {
        val result = TextComparer.compare("Hello, world!", "hello world")
        assertEquals(2, result.totalWords)
        assertEquals(100, result.accuracy)
    }

    @Test
    fun extraRecognizedWordsDoNotPenalize() {
        val result = TextComparer.compare("Read this.", "well read this please")
        assertEquals(2, result.totalWords)
        assertEquals(100, result.accuracy)
    }

    @Test
    fun emptyRecognitionScoresZero() {
        val result = TextComparer.compare("Hello world.", "")
        assertEquals(0, result.accuracy)
        assertEquals(0, result.matchedWords)
    }
}
