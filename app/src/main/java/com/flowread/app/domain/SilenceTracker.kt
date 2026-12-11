package com.flowread.app.domain

/**
 * Keeps track of the most recent moment voice was heard while the microphone is
 * open, and decides when the app may close it again.
 *
 * The rule is simple: the reader is never interrupted while speaking. The
 * recording is only finalized after [silenceTimeoutMs] of continuous silence.
 *
 * All timestamps are monotonic milliseconds (for example
 * `SystemClock.elapsedRealtime()`), so wall-clock changes cannot skew the timer.
 */
class SilenceTracker(
    private val silenceTimeoutMs: Long = DEFAULT_TIMEOUT_MS,
) {

    /** Monotonic timestamp of the most recent voice activity (or listening start). */
    @Volatile
    var lastVoiceAt: Long = 0L
        private set

    /** Starts a new listening window; call once right before opening the mic. */
    fun reset(now: Long) {
        lastVoiceAt = now
    }

    /** Records voice activity; only ever moves the marker forward. */
    fun onVoice(now: Long) {
        if (now > lastVoiceAt) lastVoiceAt = now
    }

    fun silenceFor(now: Long): Long = (now - lastVoiceAt).coerceAtLeast(0L)

    /** True when the reader has been quiet long enough to close the mic. */
    fun shouldStop(now: Long): Boolean = silenceFor(now) >= silenceTimeoutMs

    companion object {
        const val DEFAULT_TIMEOUT_MS = 5_000L
    }
}
