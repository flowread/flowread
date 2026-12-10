package com.flowread.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ReadingProgressTest {

    @Test
    fun `stored position is used as is when it is still inside the article`() {
        assertEquals(1050, resumeIndex(1050, 3000))
        assertEquals(0, resumeIndex(0, 1))
    }

    @Test
    fun `stale position beyond the last sentence is clamped`() {
        assertEquals(9, resumeIndex(42, 10))
    }

    @Test
    fun `negative position falls back to the first sentence`() {
        assertEquals(0, resumeIndex(-5, 10))
    }

    @Test
    fun `empty article always starts at zero`() {
        assertEquals(0, resumeIndex(7, 0))
        assertEquals(0, resumeIndex(0, 0))
    }
}
