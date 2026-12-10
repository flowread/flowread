package com.flowread.app.domain

import org.junit.Assert.assertTrue
import org.junit.Test

class LargeSplitSanityTest {

    @Test
    fun splitsALargeSingleParagraphWithoutQuadraticCopies() {
        val text = "This is a sample sentence for a very large imported book. "
            .repeat(20_000)
        val startedAt = System.nanoTime()
        val sentences = SentenceSplitter.split(text)
        val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000

        assertTrue("expected many sentences, got ${sentences.size}", sentences.size >= 19_000)
        assertTrue("split took ${elapsedMs}ms", elapsedMs < 10_000)
    }
}
