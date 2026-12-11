package com.flowread.app.domain

import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PcmAudioTest {

    @Test
    fun `duration is derived from the sample rate`() {
        assertEquals(0L, PcmAudio.durationMs(0))
        assertEquals(500L, PcmAudio.durationMs(8_000))
        assertEquals(1_000L, PcmAudio.durationMs(16_000))
        assertEquals(90_000L, PcmAudio.durationMs(16_000 * 90))
    }

    @Test
    fun `byte count stays positive for the 90 second cap`() {
        assertEquals(2_880_000, PcmAudio.byteCount(90_000L))
        assertEquals(3_200, PcmAudio.byteCount(100L))
        assertTrue(PcmAudio.byteCount(90_000L) > 0)
    }

    @Test
    fun `silence sits on the floor`() {
        assertEquals(PcmAudio.MIN_DB, PcmAudio.rmsDb(ShortArray(1_600)), 0.001f)
        assertEquals(PcmAudio.MIN_DB, PcmAudio.rmsDb(ByteArray(3_200)), 0.001f)
        assertEquals(PcmAudio.MIN_DB, PcmAudio.rmsDb(ShortArray(0)))
    }

    @Test
    fun `full scale square wave is near zero db`() {
        val samples = ShortArray(1_600) { Short.MAX_VALUE }
        assertTrue(PcmAudio.rmsDb(samples) > -0.1f)
    }

    @Test
    fun `half scale sine is about minus nine db`() {
        val samples = ShortArray(1_600) { index ->
            (16_384.0 * sin(2.0 * PI * 440.0 * index / PcmAudio.SAMPLE_RATE)).toInt().toShort()
        }
        assertEquals(-9.03f, PcmAudio.rmsDb(samples), 0.3f)
    }

    @Test
    fun `little endian bytes decode to signed samples`() {
        val bytes = byteArrayOf(
            0x00, 0x40, // 16384
            0xFF.toByte(), 0x7F, // 32767
            0x00, 0x80.toByte(), // -32768
            0xFF.toByte(), 0xFF.toByte(), // -1
            0x40, // trailing odd byte, ignored
        )
        val samples = PcmAudio.bytesToShorts(bytes)
        assertEquals(4, samples.size)
        assertEquals(16_384.toShort(), samples[0])
        assertEquals(Short.MAX_VALUE, samples[1])
        assertEquals(Short.MIN_VALUE, samples[2])
        assertEquals((-1).toShort(), samples[3])
    }

    @Test
    fun `byte and short rms agree`() {
        val samples = ShortArray(800) { index ->
            (8_000.0 * sin(2.0 * PI * 220.0 * index / PcmAudio.SAMPLE_RATE)).toInt().toShort()
        }
        val bytes = ByteArray(samples.size * 2)
        samples.forEachIndexed { index, sample ->
            val value = sample.toInt()
            bytes[index * 2] = (value and 0xFF).toByte()
            bytes[index * 2 + 1] = ((value shr 8) and 0xFF).toByte()
        }
        assertEquals(PcmAudio.rmsDb(samples), PcmAudio.rmsDb(bytes), 0.01f)
    }
}
