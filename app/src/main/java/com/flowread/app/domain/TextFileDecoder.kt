package com.flowread.app.domain

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Decodes a TXT file without asking the user for an encoding.
 *
 * UTF-8 (with or without BOM) is the common case; older Chinese TXT files are
 * often GBK/GB18030, so those are used as the fallback instead of showing
 * replacement characters.
 */
object TextFileDecoder {

    data class CharsetGuess(
        val charset: Charset,
        /** Bytes occupied by a BOM that the caller must skip before decoding. */
        val bomBytes: Int,
    )

    private val gb18030: Charset =
        runCatching { Charset.forName("GB18030") }.getOrDefault(Charsets.ISO_8859_1)

    fun decode(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val guess = detectCharset(bytes)
        return String(
            bytes,
            guess.bomBytes,
            bytes.size - guess.bomBytes,
            guess.charset,
        )
    }

    /**
     * Guesses the charset from the first bytes of a stream.
     *
     * [allowTruncated] lets a probe end in the middle of a multi-byte character:
     * a few trailing bytes are ignored before the strict UTF-8 check, otherwise
     * a perfectly valid UTF-8 file could be misdetected as GB18030.
     */
    fun detectCharset(
        bytes: ByteArray,
        length: Int = bytes.size,
        allowTruncated: Boolean = false,
    ): CharsetGuess {
        if (length <= 0) return CharsetGuess(Charsets.UTF_8, 0)

        if (length >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return CharsetGuess(Charsets.UTF_8, 3)
        }
        if (length >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return CharsetGuess(Charsets.UTF_16LE, 2)
        }
        if (length >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return CharsetGuess(Charsets.UTF_16BE, 2)
        }

        return if (isValidUtf8(bytes, length, allowTruncated)) {
            CharsetGuess(Charsets.UTF_8, 0)
        } else {
            CharsetGuess(gb18030, 0)
        }
    }

    private fun isValidUtf8(bytes: ByteArray, length: Int, allowTruncated: Boolean): Boolean {
        if (!allowTruncated) {
            return strictDecode(bytes, 0, length, Charsets.UTF_8) != null
        }
        // A probe can cut a 2-4 byte UTF-8 sequence at the end.
        for (trim in 0..3) {
            val checkLength = length - trim
            if (checkLength <= 0) return true
            if (strictDecode(bytes, 0, checkLength, Charsets.UTF_8) != null) {
                return true
            }
        }
        return false
    }

    private fun strictDecode(
        bytes: ByteArray,
        offset: Int,
        length: Int,
        charset: Charset,
    ): String? = try {
        charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes, offset, length))
            .toString()
    } catch (_: CharacterCodingException) {
        null
    }
}
