package com.flowread.app.domain

import java.nio.charset.Charset
import org.junit.Assert.assertEquals
import org.junit.Test

class TextFileDecoderTest {

    @Test
    fun decodesUtf8() {
        assertEquals("流水听读：远程管理。", TextFileDecoder.decode("流水听读：远程管理。".toByteArray()))
    }

    @Test
    fun stripsUtf8Bom() {
        val body = "Hello, world.".toByteArray(Charsets.UTF_8)
        val withBom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + body
        assertEquals("Hello, world.", TextFileDecoder.decode(withBom))
    }

    @Test
    fun fallsBackToGb18030() {
        val bytes = "今天下雨了，我带了伞。".toByteArray(Charset.forName("GB18030"))
        assertEquals("今天下雨了，我带了伞。", TextFileDecoder.decode(bytes))
    }

    @Test
    fun decodesUtf16LittleEndianWithBom() {
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
            "安静的小镇".toByteArray(Charsets.UTF_16LE)
        assertEquals("安静的小镇", TextFileDecoder.decode(bytes))
    }

    @Test
    fun detectsUtf8WhenProbeCutsAMultiByteCharacter() {
        val bytes = "安静的小镇".toByteArray(Charsets.UTF_8)
        // Drop the last byte so the probe ends in the middle of a 3-byte char.
        val probe = bytes.copyOf(bytes.size - 1)
        assertEquals(
            Charsets.UTF_8,
            TextFileDecoder.detectCharset(
                bytes = probe,
                length = probe.size,
                allowTruncated = true,
            ).charset,
        )
    }

    @Test
    fun detectsUtf8ForAsciiProbe() {
        val probe = "Chapter One. It was a bright cold day.".toByteArray(Charsets.US_ASCII)
        assertEquals(
            Charsets.UTF_8,
            TextFileDecoder.detectCharset(probe).charset,
        )
    }
}
