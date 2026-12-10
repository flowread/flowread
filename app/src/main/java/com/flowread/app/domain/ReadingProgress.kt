package com.flowread.app.domain

/**
 * Resolves the sentence index a reader should open at.
 *
 * Stored positions come from the database and can be stale — the article may
 * have been edited and now have fewer sentences — so they are clamped to the
 * current article instead of trusting the raw value.
 */
fun resumeIndex(storedPosition: Int, sentenceCount: Int): Int =
    if (sentenceCount <= 0) 0 else storedPosition.coerceIn(0, sentenceCount - 1)
