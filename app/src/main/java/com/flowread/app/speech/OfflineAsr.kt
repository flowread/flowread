package com.flowread.app.speech

import android.content.Context
import com.flowread.app.domain.PcmAudio
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.StorageService

/**
 * Offline English recognizer (Vosk, small en-us model bundled in assets).
 *
 * The reader records a sentence first and then calls [transcribe] once with the
 * complete clip. Because no streaming recognizer owns the microphone, engine
 * endpointing can no longer cut a long sentence in half.
 *
 * All methods are safe to call from the main thread: the heavy work is guarded
 * by [mutex], and callers should invoke them on a background dispatcher.
 */
class OfflineAsr(private val context: Context) {

    private var model: Model? = null
    private var failure: String? = null
    private val mutex = Mutex()

    /** Copies the bundled model on first use and loads it. Idempotent. */
    suspend fun prepare() {
        mutex.withLock { loadLocked() }
    }

    /**
     * Transcribes a complete 16 kHz mono PCM16 clip. Returns the plain text
     * (lowercase, no punctuation), or an empty string when nothing was heard.
     */
    suspend fun transcribe(samples: ShortArray): String = mutex.withLock {
        val loaded = loadLocked()
        Recognizer(loaded, PcmAudio.SAMPLE_RATE.toFloat()).use { recognizer ->
            var offset = 0
            while (offset < samples.size) {
                val count = minOf(CHUNK_SAMPLES, samples.size - offset)
                recognizer.acceptWaveForm(samples.copyOfRange(offset, offset + count), count)
                offset += count
            }
            JSONObject(recognizer.finalResult).optString("text").trim()
        }
    }

    fun close() {
        runCatching { model?.close() }
        model = null
    }

    private fun loadLocked(): Model {
        model?.let { return it }
        failure?.let { throw IllegalStateException(it) }

        val loaded = try {
            LibVosk.setLogLevel(LogLevel.WARNINGS)
            // The model ships as assets/model-en-us. StorageService copies it to
            // app storage once and reuses the copy until the bundled uuid changes.
            val path = StorageService.sync(context, MODEL_ASSET, MODEL_TARGET)
            Model(path)
        } catch (error: Exception) {
            val message = "离线识别模型加载失败：${error.message ?: "未知错误"}"
            failure = message
            throw IllegalStateException(message, error)
        }
        model = loaded
        return loaded
    }

    private companion object {
        const val MODEL_ASSET = "model-en-us"
        const val MODEL_TARGET = "speech-model"

        /** 0.25 s at 16 kHz; keeps native calls small without losing context. */
        const val CHUNK_SAMPLES = 4_000
    }
}
