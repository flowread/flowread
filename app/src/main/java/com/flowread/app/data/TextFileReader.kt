package com.flowread.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.flowread.app.domain.TextFileDecoder
import java.io.BufferedInputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.util.Locale

/** Thrown when a TXT file is larger than the safe import limit. */
class ImportFileTooLargeException(
    val sizeBytes: Long,
    val limitBytes: Long,
) : IllegalArgumentException(
    "文件过大（${TextFileReader.formatSize(sizeBytes)}），" +
        "最大支持 ${TextFileReader.formatSize(limitBytes)}。请拆分后再导入。",
)

data class FileReadProgress(
    val bytesRead: Long,
    val totalBytes: Long,
)

/**
 * Reads TXT files from a content URI.
 *
 * The first chunk is used to detect the encoding, then the stream is decoded
 * chunk by chunk instead of calling `readBytes()`. That keeps memory flat for
 * large books and lets the caller show progress while the file is read.
 */
object TextFileReader {

    /** Files above this size are rejected before their content is loaded. */
    const val MAX_BYTES: Long = 20L * 1024 * 1024

    private const val PROBE_BYTES = 1024 * 1024
    private const val CHAR_BUFFER = 16 * 1024
    private const val INITIAL_CAPACITY_LIMIT = 4 * 1024 * 1024

    fun querySize(context: Context, uri: Uri): Long? = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.SIZE),
            null,
            null,
            null,
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val index = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (index < 0 || cursor.isNull(index)) null else cursor.getLong(index)
        }
    }.getOrNull()

    fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index < 0) null else cursor.getString(index)
        }
    }.getOrNull()

    /**
     * Reads and decodes [uri]. [onProgress] is called while reading, with the
     * byte count so far (and the declared total when the provider exposes it).
     */
    fun read(
        context: Context,
        uri: Uri,
        onProgress: (FileReadProgress) -> Unit = {},
    ): String {
        val declaredSize = querySize(context, uri)?.takeIf { it > 0L }
        if (declaredSize != null && declaredSize > MAX_BYTES) {
            throw ImportFileTooLargeException(declaredSize, MAX_BYTES)
        }

        val raw = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("无法读取文件")

        raw.use { stream ->
            val counting = CountingInputStream(
                BufferedInputStream(stream, PROBE_BYTES * 2),
            )
            val probe = ByteArray(PROBE_BYTES)
            counting.mark(PROBE_BYTES)
            val probeLength = readFully(counting, probe)
            counting.reset()

            val guess = TextFileDecoder.detectCharset(
                bytes = probe,
                length = probeLength,
                allowTruncated = probeLength == PROBE_BYTES,
            )

            repeat(guess.bomBytes) { counting.read() }

            val initialCapacity = when {
                declaredSize == null -> PROBE_BYTES
                declaredSize < INITIAL_CAPACITY_LIMIT -> declaredSize.toInt()
                else -> INITIAL_CAPACITY_LIMIT
            }
            val builder = StringBuilder(initialCapacity)
            InputStreamReader(counting, guess.charset).use { reader ->
                val buffer = CharArray(CHAR_BUFFER)
                onProgress(FileReadProgress(counting.count, declaredSize ?: 0L))
                while (true) {
                    val read = reader.read(buffer)
                    if (read < 0) break
                    builder.append(buffer, 0, read)
                    if (counting.count > MAX_BYTES) {
                        throw ImportFileTooLargeException(counting.count, MAX_BYTES)
                    }
                    onProgress(FileReadProgress(counting.count, declaredSize ?: 0L))
                }
            }
            return builder.toString()
        }
    }

    private fun readFully(input: InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val read = input.read(buffer, total, buffer.size - total)
            if (read < 0) break
            total += read
        }
        return total
    }

    fun formatSize(bytes: Long): String = when {
        bytes >= 1024L * 1024L ->
            String.format(Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)

        bytes >= 1024L -> "${bytes / 1024} KB"
        else -> "$bytes B"
    }

    private class CountingInputStream(input: InputStream) : FilterInputStream(input) {
        var count: Long = 0L
            private set

        override fun read(): Int {
            val value = super.read()
            if (value >= 0) count++
            return value
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val read = super.read(b, off, len)
            if (read > 0) count += read
            return read
        }

        override fun skip(n: Long): Long {
            val skipped = super.skip(n)
            if (skipped > 0) count += skipped
            return skipped
        }

        override fun reset() {
            super.reset()
            count = 0L
        }
    }
}
