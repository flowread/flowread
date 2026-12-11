package com.flowread.app.speech

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.flowread.app.domain.PcmAudio
import java.io.ByteArrayOutputStream
import kotlin.concurrent.thread

/**
 * Records one complete utterance from the moment the mic opens until [stop].
 *
 * Nothing is transcribed while the reader is speaking: the app keeps the whole
 * clip in memory (16 kHz mono PCM16, capped at [MAX_RECORDING_MS]), so a pause
 * mid-sentence can never split or restart the recognition. The samples are
 * handed to [OfflineAsr] only after the reader finishes.
 */
class VoiceRecorder {

    fun interface LevelListener {
        /** Level of the latest chunk in dBFS (-90 silence … 0 full scale). */
        fun onLevel(db: Float)
    }

    private val buffer = ByteArrayOutputStream()
    private var audioRecord: AudioRecord? = null
    private var worker: Thread? = null
    private var listener: LevelListener? = null

    @Volatile
    private var recording = false

    /**
     * Opens the microphone and starts buffering. Returns an error message when
     * the device cannot record, or `null` on success.
     */
    @SuppressLint("MissingPermission")
    fun start(levelListener: LevelListener): String? {
        cancel()
        listener = levelListener

        val minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL, ENCODING)
        if (minBuffer <= 0) {
            return "当前设备不支持 16kHz 录音"
        }

        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                CHANNEL,
                ENCODING,
                maxOf(minBuffer * 2, CHUNK_BYTES * 2),
            )
        } catch (error: Exception) {
            return "无法打开麦克风：${error.message ?: "未知错误"}"
        }

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return "麦克风初始化失败，请检查权限或是否被其他应用占用"
        }

        synchronized(buffer) { buffer.reset() }
        audioRecord = record
        recording = true

        try {
            record.startRecording()
        } catch (error: Exception) {
            recording = false
            audioRecord = null
            runCatching { record.release() }
            return "无法开始录音：${error.message ?: "未知错误"}"
        }

        worker = thread(start = true, isDaemon = true, name = "flowread-recorder") {
            readLoop(record)
        }
        return null
    }

    /** Stops the microphone and returns everything captured so far. */
    fun stop(): ShortArray {
        val samples = finish()
        synchronized(buffer) { buffer.reset() }
        return samples
    }

    /** Stops the microphone and throws the buffered audio away. */
    fun cancel() {
        finish()
        synchronized(buffer) { buffer.reset() }
    }

    private fun finish(): ShortArray {
        recording = false
        val record = audioRecord
        audioRecord = null
        listener = null

        if (record != null) {
            runCatching { record.stop() }
            worker?.let { runCatching { it.join(1_500) } }
            worker = null
            runCatching { record.release() }
        } else {
            worker = null
        }

        val bytes = synchronized(buffer) { buffer.toByteArray() }
        return PcmAudio.bytesToShorts(bytes)
    }

    private fun readLoop(record: AudioRecord) {
        val chunk = ByteArray(CHUNK_BYTES)
        while (recording) {
            val read = try {
                record.read(chunk, 0, chunk.size)
            } catch (error: Exception) {
                break
            }
            if (read <= 0) {
                if (read < 0) break
                continue
            }

            synchronized(buffer) {
                if (buffer.size() < MAX_BYTES) {
                    buffer.write(chunk, 0, minOf(read, MAX_BYTES - buffer.size()))
                }
            }

            listener?.onLevel(PcmAudio.rmsDb(chunk, read))
        }
    }

    private companion object {
        const val SAMPLE_RATE = PcmAudio.SAMPLE_RATE
        const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
        const val ENCODING = AudioFormat.ENCODING_PCM_16BIT

        /** 100 ms chunks keep the meter responsive without flooding the UI. */
        const val CHUNK_BYTES = SAMPLE_RATE / 10 * 2

        const val MAX_RECORDING_MS = 90_000
        val MAX_BYTES = PcmAudio.byteCount(MAX_RECORDING_MS.toLong())
    }
}
