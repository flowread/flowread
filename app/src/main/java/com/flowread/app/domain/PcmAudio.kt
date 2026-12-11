package com.flowread.app.domain

import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Helpers for the 16 kHz mono PCM16 audio the reader records and hands to the
 * offline recognizer.
 */
object PcmAudio {

    const val SAMPLE_RATE = 16_000

    /** Silence floor: anything quieter is reported as this level. */
    const val MIN_DB = -90f

    private const val FULL_SCALE = 32_768.0

    fun durationMs(sampleCount: Int): Long =
        sampleCount.coerceAtLeast(0) * 1_000L / SAMPLE_RATE

    /** Bytes needed for [durationMs] of 16 kHz mono PCM16 (Long math avoids overflow). */
    fun byteCount(durationMs: Long): Int =
        (SAMPLE_RATE.toLong() * 2 * durationMs / 1_000L).toInt()

    /** Level of a PCM16 block in dBFS: 0 is full scale, -90 is silence. */
    fun rmsDb(samples: ShortArray, length: Int = samples.size): Float {
        val count = length.coerceAtMost(samples.size)
        if (count <= 0) return MIN_DB
        var sum = 0.0
        for (i in 0 until count) {
            val value = samples[i].toDouble()
            sum += value * value
        }
        return dbOf(sqrt(sum / count))
    }

    /** Little-endian PCM16 variant, used on the raw recording buffer. */
    fun rmsDb(bytes: ByteArray, length: Int = bytes.size): Float {
        val count = (length.coerceAtMost(bytes.size)) / 2
        if (count <= 0) return MIN_DB
        var sum = 0.0
        for (i in 0 until count) {
            val low = bytes[i * 2].toInt() and 0xFF
            val high = bytes[i * 2 + 1].toInt()
            val sample = ((high shl 8) or low).toShort().toDouble()
            sum += sample * sample
        }
        return dbOf(sqrt(sum / count))
    }

    /** Converts little-endian PCM16 bytes to samples, ignoring a trailing odd byte. */
    fun bytesToShorts(bytes: ByteArray, length: Int = bytes.size): ShortArray {
        val count = (length.coerceAtMost(bytes.size)) / 2
        val samples = ShortArray(count)
        for (i in 0 until count) {
            val low = bytes[i * 2].toInt() and 0xFF
            val high = bytes[i * 2 + 1].toInt()
            samples[i] = ((high shl 8) or low).toShort()
        }
        return samples
    }

    private fun dbOf(rms: Double): Float {
        if (rms <= 0.0) return MIN_DB
        return (20.0 * log10(rms / FULL_SCALE)).toFloat().coerceIn(MIN_DB, 0f)
    }
}
